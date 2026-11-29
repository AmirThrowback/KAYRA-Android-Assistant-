# KAYRA — Iconic Full-Duplex AI Voice & Device Assistant (Android / Kotlin)

## Project Structure
- `MainActivity.kt` — Jetpack Compose UI featuring the **Living Sonic Orb**, 3 color themes (*Aether Cyan*, *Nova Gold*, *Nebula Pulse*), live transcripts, Call Guard toggle, and silent text input.
- `KayraOrbCanvas.kt` — Custom 60fps harmonic fluid waveform + gyroscopic energy arcs driven by live microphone & TTS RMS amplitude.
- `DuplexAudioEngine.kt` — 16kHz PCM capture with hardware `AcousticEchoCanceler` + `NoiseSuppressor`, local energy VAD for `<60ms` barge-in interruption, and 24kHz `PERFORMANCE_MODE_LOW_LATENCY` `AudioTrack` output.
- `KayraRealtimeClient.kt` — Full-duplex WebSocket client for Gemini Multimodal Live API (`BidiGenerateContent`) with automatic tool dispatch.
- `KayraToolRegistry.kt` — Built-in voice tools (`open_app`, `toggle_busy_call_guard`, `reply_latest_notification`, `send_sms`, `tap_screen_element`).
- `KayraVoiceService.kt` — Android 14+ `microphone` Foreground Service with `PARTIAL_WAKE_LOCK` and persistent notification controls.
- `KayraCallScreeningService.kt` — Rejects incoming calls when Busy Guard is enabled and sends an automated SMS reply.
- `KayraNotificationListener.kt` — Captures active notifications (`RemoteInput`) to reply silently to WhatsApp, Instagram, and messages.
- `KayraAccessibilityService.kt` — Traverses active window nodes to click buttons/labels by voice command.

## Quick Setup in Android Studio
1. Extract `KAYRA-Android-Assistant.zip` and open the folder in **Android Studio**.
2. Sync Gradle (JDK 17, Compile SDK 35).
3. Run on a physical Android device (Android 10+ / API 29+).
4. Tap the **Tune (Settings)** icon in the top-right corner of the app, paste your **Gemini API Key**, and optionally grant **Accessibility** and **Notification Access**.
5. Tap the glowing **KAYRA Orb** to start talking. Speak over KAYRA at any time to test instant barge-in interruption.
