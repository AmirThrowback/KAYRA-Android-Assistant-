package com.kayra.assistant.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sqrt

class DuplexAudioEngine(
    private val sampleRateIn: Int = 16_000,
    private val sampleRateOut: Int = 24_000
) {
    private var aec: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var audioTrack: AudioTrack? = null
    private val playbackQueue = Channel<ByteArray>(Channel.UNLIMITED)

    private val _amplitude = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = _amplitude

    private var consecutiveSpeechFrames = 0

    @SuppressLint("MissingPermission")
    fun captureMicFrames(
        isAssistantSpeaking: () -> Boolean,
        onBargeInDetected: () -> Unit
    ): Flow<ByteArray> = flow {
        val frameBytes = (sampleRateIn / 50) * 2 // 20ms frame @ 16kHz 16-bit mono = 640 bytes
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRateIn,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            sampleRateIn,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuf, frameBytes * 4)
        )

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return@flow
        }

        if (AcousticEchoCanceler.isAvailable()) {
            aec = AcousticEchoCanceler.create(recorder.audioSessionId)?.apply { enabled = true }
        }
        if (NoiseSuppressor.isAvailable()) {
            noiseSuppressor = NoiseSuppressor.create(recorder.audioSessionId)?.apply { enabled = true }
        }

        recorder.startRecording()
        val buffer = ByteArray(frameBytes)

        try {
            while (currentCoroutineContext().isActive) {
                val read = recorder.read(buffer, 0, buffer.size)
                if (read > 0) {
                    val rms = calculateNormalizedRms(buffer, read)
                    if (!isAssistantSpeaking()) {
                        _amplitude.value = (rms * 4.5f).coerceIn(0.05f, 1.0f)
                    }

                    // Local Energy VAD for instant (<60ms) barge-in interruption
                    val threshold = if (isAssistantSpeaking()) 0.085f else 0.035f
                    if (rms > threshold) {
                        consecutiveSpeechFrames++
                        if (isAssistantSpeaking() && consecutiveSpeechFrames >= 3) {
                            consecutiveSpeechFrames = 0
                            onBargeInDetected()
                        }
                    } else {
                        consecutiveSpeechFrames = 0
                    }

                    emit(buffer.copyOf(read))
                } else if (read < 0) {
                    break
                }
            }
        } finally {
            aec?.release()
            aec = null
            noiseSuppressor?.release()
            noiseSuppressor = null
            runCatching { recorder.stop() }
            recorder.release()
        }
    }.flowOn(Dispatchers.IO)

    fun startPlaybackLoop(scope: CoroutineScope): Job = scope.launch(Dispatchers.IO) {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRateOut,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRateOut)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()

        audioTrack = track
        track.play()

        try {
            for (chunk in playbackQueue) {
                val rms = calculateNormalizedRms(chunk, chunk.size)
                _amplitude.value = (rms * 5.0f).coerceIn(0.12f, 1.0f)
                track.write(chunk, 0, chunk.size)
            }
        } finally {
            runCatching { track.stop() }
            track.release()
            audioTrack = null
        }
    }

    fun enqueueAudioOutput(pcmBytes: ByteArray) {
        playbackQueue.trySend(pcmBytes)
    }

    fun interruptAndFlush() {
        while (playbackQueue.tryReceive().isSuccess) { /* Drain buffered audio */ }
        audioTrack?.let { track ->
            runCatching {
                track.pause()
                track.flush()
                track.play()
            }
        }
        _amplitude.value = 0.08f
    }

    private fun calculateNormalizedRms(pcm16: ByteArray, length: Int): Float {
        var sum = 0.0
        var samples = 0
        var i = 0
        while (i + 1 < length) {
            val sample = ((pcm16[i + 1].toInt() shl 8) or (pcm16[i].toInt() and 0xFF)).toShort()
            val norm = sample / 32768.0
            sum += norm * norm
            samples++
            i += 2
        }
        return if (samples == 0) 0f else sqrt(sum / samples).toFloat()
    }
}
