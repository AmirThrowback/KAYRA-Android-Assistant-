package com.kayra.assistant

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.kayra.assistant.audio.KayraState
import com.kayra.assistant.audio.KayraThemePreset
import com.kayra.assistant.audio.KayraThemes
import com.kayra.assistant.audio.TranscriptMessage
import com.kayra.assistant.service.KayraCallScreeningService
import com.kayra.assistant.service.KayraVoiceService
import com.kayra.assistant.ui.theme.KayraIconicOrb

class MainActivity : ComponentActivity() {

    private var voiceService by mutableStateOf<KayraVoiceService?>(null)
    private var isBound = false

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as KayraVoiceService.LocalBinder
            voiceService = binder.getService()
            isBound = true
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            voiceService = null
            isBound = false
        }
    }

    override fun onStart() {
        super.onStart()
        val intent = Intent(this, KayraVoiceService::class.java)
        bindService(intent, connection, Context.BIND_AUTO_CREATE)
    }

    override fun onStop() {
        if (isBound) {
            unbindService(connection)
            isBound = false
        }
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            KayraAssistantScreen(service = voiceService)
        }
    }
}

@Composable
fun KayraAssistantScreen(service: KayraVoiceService?) {
    val context = LocalContext.current
    var activeTheme by remember { mutableStateOf(KayraThemes.CyberCyan) }
    var showConfigSheet by remember { mutableStateOf(false) }
    var apiKeyInput by remember {
        mutableStateOf(
            context.getSharedPreferences("kayra_prefs", Context.MODE_PRIVATE)
                .getString("api_key", "") ?: ""
        )
    }
    var selectedVoice by remember { mutableStateOf("Aoede") }
    var busyGuard by remember { mutableStateOf(KayraCallScreeningService.isBusyModeEnabled) }
    var textCommand by remember { mutableStateOf("") }

    val state by service?.realtimeClient?.state?.collectAsState() ?: remember { mutableStateOf(KayraState.IDLE) }
    val amplitude by service?.audioEngine?.amplitude?.collectAsState() ?: remember { mutableStateOf(0.08f) }
    val transcripts by service?.transcripts?.collectAsState() ?: remember { mutableStateOf(emptyList()) }

    val permissions = remember {
        buildList {
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.SEND_SMS)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted[Manifest.permission.RECORD_AUDIO] == true) {
            val svcIntent = Intent(context, KayraVoiceService::class.java)
            ContextCompat.startForegroundService(context, svcIntent)
            service?.startSession(apiKeyInput.ifBlank { null }, selectedVoice)
        }
    }

    fun toggleVoiceSession() {
        if (state == KayraState.IDLE) {
            val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            if (hasMic) {
                val svcIntent = Intent(context, KayraVoiceService::class.java)
                ContextCompat.startForegroundService(context, svcIntent)
                service?.startSession(apiKeyInput.ifBlank { null }, selectedVoice)
            } else {
                permLauncher.launch(permissions)
            }
        } else {
            service?.stopSession()
        }
    }

    val primary = Color(activeTheme.primaryHex)
    val bgBrush = Brush.verticalGradient(
        colors = listOf(Color(activeTheme.bgTopHex), Color(activeTheme.bgBottomHex))
    )

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(bgBrush)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Iconic Header Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(if (state == KayraState.IDLE) Color.Gray else primary)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "KAYRA",
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 4.sp
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Theme Switcher Dots
                    KayraThemes.all.forEach { preset ->
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color(preset.primaryHex))
                                .border(
                                    width = if (preset.id == activeTheme.id) 2.dp else 0.dp,
                                    color = Color.White,
                                    shape = CircleShape
                                )
                                .clickable { activeTheme = preset }
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    IconButton(
                        onClick = { showConfigSheet = !showConfigSheet },
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.08f))
                    ) {
                        Icon(Icons.Rounded.Tune, contentDescription = "Settings", tint = Color.White)
                    }
                }
            }

            // Collapsible Setup & Device Permissions Deck
            if (showConfigSheet) {
                Spacer(Modifier.height(12.dp))
                GlassCard(primary = primary) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("GEMINI REALTIME API KEY", color = primary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        OutlinedTextField(
                            value = apiKeyInput,
                            onValueChange = { apiKeyInput = it },
                            placeholder = { Text("AIzaSy...", color = Color.White.copy(alpha = 0.4f)) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = primary,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.2f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Aoede", "Kore", "Puck", "Charon").forEach { v ->
                                FilterChip(
                                    selected = selectedVoice == v,
                                    onClick = { selectedVoice = v },
                                    label = { Text(v, fontSize = 12.sp) }
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Accessibility", color = Color.White, fontSize = 11.sp)
                            }
                            OutlinedButton(
                                onClick = {
                                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Notif Reply", color = Color.White, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Central Living Sonic Orb
            KayraIconicOrb(
                state = state,
                amplitude = amplitude,
                theme = activeTheme,
                onToggleSession = { toggleVoiceSession() }
            )

            // Live Status Pill
            Surface(
                shape = CircleShape,
                color = Color.White.copy(alpha = 0.08f),
                border = androidx.compose.foundation.BorderStroke(1.dp, primary.copy(alpha = 0.4f))
            ) {
                Text(
                    text = when (state) {
                        KayraState.IDLE -> "TAP ORB TO AWAKEN KAYRA"
                        KayraState.CONNECTING -> "ESTABLISHING NEURAL LINK..."
                        KayraState.LISTENING -> "LISTENING • FULL DUPLEX"
                        KayraState.THINKING -> "PROCESSING..."
                        KayraState.SPEAKING -> "SPEAKING • INTERRUPT ANYTIME"
                    },
                    color = primary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.5.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            Spacer(Modifier.height(14.dp))

            // Quick Autonomous Action Chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActionPill(
                    icon = Icons.Rounded.PhoneDisabled,
                    label = if (busyGuard) "Call Guard: ON" else "Call Guard: OFF",
                    active = busyGuard,
                    primary = primary,
                    modifier = Modifier.weight(1f)
                ) {
                    busyGuard = !busyGuard
                    KayraCallScreeningService.isBusyModeEnabled = busyGuard
                }
                ActionPill(
                    icon = Icons.Rounded.Bolt,
                    label = "Interrupt",
                    active = state == KayraState.SPEAKING,
                    primary = primary,
                    modifier = Modifier.weight(1f)
                ) {
                    service?.audioEngine?.interruptAndFlush()
                }
            }

            Spacer(Modifier.height(12.dp))

            // Live Activity & Transcript Stream
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(transcripts, key = { it.id }) { msg ->
                    TranscriptBubble(msg = msg, primary = primary)
                }
            }

            Spacer(Modifier.height(8.dp))

            // Silent Text Command Bar (for noisy environments)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                    .padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                androidx.compose.foundation.text.BasicTextField(
                    value = textCommand,
                    onValueChange = { textCommand = it },
                    singleLine = true,
                    textStyle = LocalTextStyle.current.copy(color = Color.White, fontSize = 14.sp),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (textCommand.isEmpty()) {
                            Text("Command KAYRA silently...", color = Color.White.copy(alpha = 0.4f), fontSize = 14.sp)
                        }
                        inner()
                    }
                )
                IconButton(
                    onClick = {
                        if (textCommand.isNotBlank()) {
                            service?.realtimeClient?.sendTextPrompt(textCommand)
                            textCommand = ""
                        }
                    },
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(primary)
                ) {
                    Icon(Icons.Rounded.ArrowUpward, contentDescription = "Send", tint = Color.Black)
                }
            }
        }
    }
}

@Composable
private fun GlassCard(primary: Color, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, primary.copy(alpha = 0.3f), RoundedCornerShape(20.dp))
            .padding(14.dp)
    ) {
        content()
    }
}

@Composable
private fun ActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    primary: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) primary.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.06f))
            .border(
                1.dp,
                if (active) primary else Color.White.copy(alpha = 0.12f),
                RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = if (active) primary else Color.White, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun TranscriptBubble(msg: TranscriptMessage, primary: Color) {
    val isKayra = msg.speaker == "KAYRA"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (isKayra) Color.White.copy(alpha = 0.06f) else primary.copy(alpha = 0.14f))
            .padding(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = msg.speaker,
                color = if (isKayra) primary else Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            )
            msg.actionBadge?.let { badge ->
                Text(
                    text = badge,
                    color = Color.Black,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(primary)
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(text = msg.text, color = Color.White.copy(alpha = 0.92f), fontSize = 13.sp, lineHeight = 18.sp)
    }
}
