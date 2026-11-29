package com.kayra.assistant.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.kayra.assistant.BuildConfig
import com.kayra.assistant.MainActivity
import com.kayra.assistant.audio.DuplexAudioEngine
import com.kayra.assistant.audio.TranscriptMessage
import com.kayra.assistant.network.KayraRealtimeClient
import com.kayra.assistant.tools.KayraToolRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

class KayraVoiceService : Service() {

    inner class LocalBinder : Binder() {
        fun getService(): KayraVoiceService = this@KayraVoiceService
    }

    private val binder = LocalBinder()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wakeLock: PowerManager.WakeLock? = null

    lateinit var audioEngine: DuplexAudioEngine
        private set
    lateinit var realtimeClient: KayraRealtimeClient
        private set

    private val _transcripts = MutableStateFlow<List<TranscriptMessage>>(
        listOf(
            TranscriptMessage(
                speaker = "KAYRA",
                text = "Systems online. Tap the orb or speak anytime—interrupt me mid-sentence whenever you want."
            )
        )
    )
    val transcripts: StateFlow<List<TranscriptMessage>> = _transcripts

    override fun onCreate() {
        super.onCreate()
        audioEngine = DuplexAudioEngine()
        val tools = KayraToolRegistry(applicationContext)
        val savedKey = getSharedPreferences("kayra_prefs", Context.MODE_PRIVATE)
            .getString("api_key", BuildConfig.GEMINI_API_KEY) ?: BuildConfig.GEMINI_API_KEY

        realtimeClient = KayraRealtimeClient(
            apiKey = savedKey,
            audioEngine = audioEngine,
            toolRegistry = tools
        ) { speaker, text, badge ->
            _transcripts.update { list ->
                (list + TranscriptMessage(speaker = speaker, text = text, actionBadge = badge)).takeLast(30)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSession()
            stopSelf()
            return START_NOT_STICKY
        }

        createNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
        return START_STICKY
    }

    fun startSession(apiKeyOverride: String? = null, voiceName: String = "Aoede") {
        if (!apiKeyOverride.isNullOrBlank()) {
            getSharedPreferences("kayra_prefs", Context.MODE_PRIVATE)
                .edit().putString("api_key", apiKeyOverride.trim()).apply()
            val tools = KayraToolRegistry(applicationContext)
            realtimeClient = KayraRealtimeClient(
                apiKey = apiKeyOverride.trim(),
                audioEngine = audioEngine,
                toolRegistry = tools
            ) { speaker, text, badge ->
                _transcripts.update { list ->
                    (list + TranscriptMessage(speaker = speaker, text = text, actionBadge = badge)).takeLast(30)
                }
            }
        }
        acquireWakeLock()
        realtimeClient.connect(serviceScope, voiceName)
    }

    fun stopSession() {
        realtimeClient.disconnect()
        releaseWakeLock()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Kayra::VoiceSessionLock").apply {
            acquire(30 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        if (wakeLock?.isHeld == true) {
            wakeLock?.release()
        }
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "KAYRA Live Voice",
            NotificationManager.IMPORTANCE_LOW
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 1, Intent(this, KayraVoiceService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("KAYRA AI Active")
            .setContentText("Full-duplex voice & device assistant listening")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Mute & Stop", stopIntent)
            .setOngoing(true)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onDestroy() {
        stopSession()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "kayra_voice_channel"
        const val NOTIF_ID = 1001
        const val ACTION_STOP = "com.kayra.assistant.ACTION_STOP"
    }
}
