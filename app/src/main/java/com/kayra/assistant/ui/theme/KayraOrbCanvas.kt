package com.kayra.assistant.ui.theme

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.kayra.assistant.audio.KayraState
import com.kayra.assistant.audio.KayraThemePreset
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun KayraIconicOrb(
    state: KayraState,
    amplitude: Float,
    theme: KayraThemePreset,
    onToggleSession: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primary = Color(theme.primaryHex)
    val secondary = Color(theme.secondaryHex)
    val glow = Color(theme.glowHex)

    val smoothAmp by animateFloatAsState(
        targetValue = if (state == KayraState.IDLE) 0.08f else amplitude.coerceIn(0.08f, 1.0f),
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 320f),
        label = "orb_amp"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "kayra_orb_loop")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )
    val ringRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (state == KayraState.THINKING) 2400 else 11000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring_rot"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(270.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggleSession
            )
    ) {
        Canvas(modifier = Modifier.size(270.dp)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = size.minDimension * 0.27f
            val dynamicRadius = baseRadius * (1f + smoothAmp * 0.34f)

            // 1. Deep Ambient Radial Aura
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primary.copy(alpha = 0.38f + smoothAmp * 0.25f),
                        glow.copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = size.minDimension * 0.49f
                ),
                radius = size.minDimension * 0.49f,
                center = center
            )

            // 2. Gyroscopic Energy Arcs
            rotate(degrees = ringRotation, pivot = center) {
                val arcRadius = dynamicRadius * 1.38f
                drawArc(
                    brush = Brush.sweepGradient(listOf(Color.Transparent, primary, secondary, Color.Transparent)),
                    startAngle = 0f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(center.x - arcRadius, center.y - arcRadius),
                    size = androidx.compose.ui.geometry.Size(arcRadius * 2, arcRadius * 2),
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )
                drawArc(
                    brush = Brush.sweepGradient(listOf(Color.Transparent, glow, primary, Color.Transparent)),
                    startAngle = 195f,
                    sweepAngle = 115f,
                    useCenter = false,
                    topLeft = Offset(center.x - arcRadius * 1.12f, center.y - arcRadius * 1.12f),
                    size = androidx.compose.ui.geometry.Size(arcRadius * 2.24f, arcRadius * 2.24f),
                    style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // 3. Organic Harmonic Fluid Blob
            val fluidPath = Path()
            val points = 96
            for (i in 0..points) {
                val theta = (i.toFloat() / points) * (2f * PI).toFloat()
                val harmonic1 = sin(theta * 3f + phase) * (8.dp.toPx() * smoothAmp)
                val harmonic2 = cos(theta * 5f - phase * 1.6f) * (5.dp.toPx() * smoothAmp)
                val r = dynamicRadius + harmonic1 + harmonic2
                val x = center.x + r * cos(theta)
                val y = center.y + r * sin(theta)
                if (i == 0) fluidPath.moveTo(x, y) else fluidPath.lineTo(x, y)
            }
            fluidPath.close()

            drawPath(
                path = fluidPath,
                brush = Brush.linearGradient(
                    colors = listOf(primary, secondary, glow),
                    start = Offset(center.x - dynamicRadius, center.y - dynamicRadius),
                    end = Offset(center.x + dynamicRadius, center.y + dynamicRadius)
                )
            )

            // 4. Inner Specular Core
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.85f),
                        primary.copy(alpha = 0.35f),
                        Color.Transparent
                    ),
                    center = Offset(center.x - dynamicRadius * 0.25f, center.y - dynamicRadius * 0.25f),
                    radius = dynamicRadius * 0.85f
                ),
                radius = dynamicRadius * 0.82f,
                center = center,
                blendMode = BlendMode.Screen
            )
        }
    }
}
