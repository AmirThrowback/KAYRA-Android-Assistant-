package com.kayra.assistant.audio

enum class KayraState {
    IDLE,
    CONNECTING,
    LISTENING,
    THINKING,
    SPEAKING
}

data class KayraThemePreset(
    val id: String,
    val name: String,
    val primaryHex: Long,
    val secondaryHex: Long,
    val glowHex: Long,
    val bgTopHex: Long,
    val bgBottomHex: Long
)

object KayraThemes {
    val CyberCyan = KayraThemePreset(
        id = "cyber_cyan",
        name = "Aether Cyan",
        primaryHex = 0xFF00F5D4,
        secondaryHex = 0xFF00BBF9,
        glowHex = 0xFF3A86FF,
        bgTopHex = 0xFF050811,
        bgBottomHex = 0xFF0B132B
    )
    val SolarGold = KayraThemePreset(
        id = "solar_gold",
        name = "Nova Gold",
        primaryHex = 0xFFFFBE0B,
        secondaryHex = 0xFFFB5607,
        glowHex = 0xFFFF006E,
        bgTopHex = 0xFF0F0805,
        bgBottomHex = 0xFF1F1108
    )
    val NebulaViolet = KayraThemePreset(
        id = "nebula_violet",
        name = "Nebula Pulse",
        primaryHex = 0xFFC77DFF,
        secondaryHex = 0xFF7B2CBF,
        glowHex = 0xFFE0AAFF,
        bgTopHex = 0xFF090412,
        bgBottomHex = 0xFF160A2C
    )
    val all = listOf(CyberCyan, SolarGold, NebulaViolet)
}

data class TranscriptMessage(
    val id: Long = System.nanoTime(),
    val speaker: String, // "YOU" or "KAYRA"
    val text: String,
    val actionBadge: String? = null
)
