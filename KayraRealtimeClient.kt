package com.kayra.assistant.network

import android.util.Base64
import com.kayra.assistant.audio.DuplexAudioEngine
import com.kayra.assistant.audio.KayraState
import com.kayra.assistant.tools.KayraToolRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class KayraRealtimeClient(
    private val apiKey: String,
    private val audioEngine: DuplexAudioEngine,
    private val toolRegistry: KayraToolRegistry,
    private val onTranscript: (speaker: String, text: String, badge: String?) -> Unit
) {
    private val client = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private var webSocket: WebSocket? = null
    private var micJob: Job? = null
    private var playbackJob: Job? = null

    private val _state = MutableStateFlow(KayraState.IDLE)
    val state: StateFlow<KayraState> = _state

    fun connect(scope: CoroutineScope, voiceName: String = "Aoede") {
        if (_state.value != KayraState.IDLE) return
        _state.value = KayraState.CONNECTING

        playbackJob = audioEngine.startPlaybackLoop(scope)

        val wsUrl =
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1alpha.GenerativeService.BidiGenerateContent?key=$apiKey"
        val request = Request.Builder().url(wsUrl).build()

        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                sendSetupFrame(ws, voiceName)
                _state.value = KayraState.LISTENING
                startMicStreaming(scope, ws)
            }

            override fun onMessage(ws: WebSocket, text: String) {
                handleServerJson(ws, text)
            }

            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                onTranscript("KAYRA", "Connection error: ${t.message ?: "Check API Key / Network"}", "OFFLINE")
                disconnect()
            }

            override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                disconnect()
            }
        })
    }

    private fun sendSetupFrame(ws: WebSocket, voiceName: String) {
        val setup = JSONObject().apply {
            put("setup", JSONObject().apply {
                put("model", "models/gemini-2.0-flash-exp")
                put("generationConfig", JSONObject().apply {
                    put("responseModalities", JSONArray().put("AUDIO"))
                    put("speechConfig", JSONObject().apply {
                        put("voiceConfig", JSONObject().apply {
                            put("prebuiltVoiceConfig", JSONObject().apply {
                                put("voiceName", voiceName)
                            })
                        })
                    })
                })
                put("systemInstruction", JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().put(
                        "text",
                        "You are KAYRA, an ultra-responsive, witty, intelligent personal AI voice assistant living on Android. " +
                        "Keep spoken answers concise, natural, and crisp—never ramble. When interrupted, stop immediately and adapt. " +
                        "Use your device tools whenever the user asks to open apps, screen calls, reply to messages, or tap on-screen elements."
                    )))
                })
                put("tools", toolRegistry.getToolDeclarationsJson())
            })
        }
        ws.send(setup.toString())
    }

    private fun startMicStreaming(scope: CoroutineScope, ws: WebSocket) {
        micJob = scope.launch(Dispatchers.IO) {
            audioEngine.captureMicFrames(
                isAssistantSpeaking = { _state.value == KayraState.SPEAKING },
                onBargeInDetected = {
                    // Instant local audio flush on barge-in
                    audioEngine.interruptAndFlush()
                    _state.value = KayraState.LISTENING
                }
            ).collect { pcmFrame ->
                val b64 = Base64.encodeToString(pcmFrame, Base64.NO_WRAP)
                val payload = JSONObject().apply {
                    put("realtimeInput", JSONObject().apply {
                        put("mediaChunks", JSONArray().put(JSONObject().apply {
                            put("mimeType", "audio/pcm;rate=16000")
                            put("data", b64)
                        }))
                    })
                }
                ws.send(payload.toString())
            }
        }
    }

    private fun handleServerJson(ws: WebSocket, raw: String) {
        val root = JSONObject(raw)

        // Handle Tool Calls from Model
        root.optJSONObject("toolCall")?.let { toolCall ->
            val calls = toolCall.optJSONArray("functionCalls") ?: return@let
            val responses = JSONArray()
            for (i in 0 until calls.length()) {
                val call = calls.getJSONObject(i)
                val id = call.optString("id")
                val name = call.optString("name")
                val args = call.optJSONObject("args") ?: JSONObject()

                val result = toolRegistry.executeTool(name, args)
                onTranscript("KAYRA", "Executed $name", name.uppercase())

                responses.put(JSONObject().apply {
                    put("id", id)
                    put("name", name)
                    put("response", result)
                })
            }
            val toolReply = JSONObject().put("toolResponse", JSONObject().put("functionResponses", responses))
            ws.send(toolReply.toString())
            return
        }

        // Handle Audio & Text Output Parts
        val serverContent = root.optJSONObject("serverContent") ?: return
        if (serverContent.optBoolean("interrupted", false)) {
            audioEngine.interruptAndFlush()
            _state.value = KayraState.LISTENING
            return
        }

        val modelTurn = serverContent.optJSONObject("modelTurn")
        val parts = modelTurn?.optJSONArray("parts")
        if (parts != null) {
            for (i in 0 until parts.length()) {
                val part = parts.getJSONObject(i)
                part.optString("text").takeIf { it.isNotBlank() }?.let { txt ->
                    onTranscript("KAYRA", txt, null)
                }
                part.optJSONObject("inlineData")?.let { inline ->
                    val mime = inline.optString("mimeType")
                    if (mime.startsWith("audio/pcm")) {
                        _state.value = KayraState.SPEAKING
                        val pcmBytes = Base64.decode(inline.getString("data"), Base64.DEFAULT)
                        audioEngine.enqueueAudioOutput(pcmBytes)
                    }
                }
            }
        }

        if (serverContent.optBoolean("turnComplete", false)) {
            _state.value = KayraState.LISTENING
        }
    }

    fun sendTextPrompt(text: String) {
        val ws = webSocket ?: return
        onTranscript("YOU", text, null)
        _state.value = KayraState.THINKING
        val msg = JSONObject().apply {
            put("clientContent", JSONObject().apply {
                put("turns", JSONArray().put(JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().put(JSONObject().put("text", text)))
                }))
                put("turnComplete", true)
            })
        }
        ws.send(msg.toString())
    }

    fun disconnect() {
        micJob?.cancel()
        playbackJob?.cancel()
        audioEngine.interruptAndFlush()
        runCatching { webSocket?.close(1000, "Session ended") }
        webSocket = null
        _state.value = KayraState.IDLE
    }
}
