package com.nova.asistente.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nova.asistente.data.ChatMessage
import com.nova.asistente.data.OrbPhase
import com.nova.asistente.ui.components.ChamferShape
import com.nova.asistente.ui.components.HudBackdrop
import com.nova.asistente.ui.components.PulseIndicator
import com.nova.asistente.ui.components.ReactiveOrb
import com.nova.asistente.ui.theme.ArcCyan
import com.nova.asistente.ui.theme.HairlineCool
import com.nova.asistente.ui.theme.ReactorGold
import com.nova.asistente.ui.theme.ReactorGoldBright
import com.nova.asistente.ui.theme.SignalMintBright
import com.nova.asistente.ui.theme.SignalRed
import com.nova.asistente.ui.theme.SignalRose
import com.nova.asistente.ui.theme.TextMuted
import com.nova.asistente.ui.theme.TextPrimary
import com.nova.asistente.ui.theme.TextSecondary

/** Pantalla completa de conversación por voz continua (Modo Live). */
@Composable
fun LiveModeOverlay(
    assistantName: String,
    phase: OrbPhase,
    rmsLevel: Float,
    muted: Boolean,
    partialTranscript: String,
    lines: List<ChatMessage>,
    onToggleMute: () -> Unit,
    onOpenType: () -> Unit,
    onClose: () -> Unit
) {
    val listState = rememberLazyListState()
    LaunchedEffect(lines.size) {
        if (lines.isNotEmpty()) listState.animateScrollToItem(lines.lastIndex)
    }

    val stateLabel = when {
        muted -> "MICRÓFONO EN SILENCIO"
        phase == OrbPhase.LISTENING -> "TE ESCUCHO…"
        phase == OrbPhase.THINKING -> "PENSANDO…"
        phase == OrbPhase.SPEAKING -> "HABLANDO…"
        else -> "EN ESPERA · TOCA PARA HABLAR"
    }

    val inf = rememberInfiniteTransition(label = "eq")
    val bar1 by inf.animateFloat(0.3f, 1f, infiniteRepeatable(tween(420, easing = LinearEasing), RepeatMode.Reverse), label = "b1")
    val bar2 by inf.animateFloat(0.5f, 0.95f, infiniteRepeatable(tween(340, easing = LinearEasing), RepeatMode.Reverse), label = "b2")
    val bar3 by inf.animateFloat(0.25f, 0.9f, infiniteRepeatable(tween(500, easing = LinearEasing), RepeatMode.Reverse), label = "b3")

    Box(modifier = Modifier.fillMaxSize().testTag("live_overlay")) {
        HudBackdrop(accent = if (muted) SignalRose else ArcCyan)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Cabecera Live
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PulseIndicator(color = ReactorGold)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${assistantName.uppercase()} · LIVE",
                        style = MaterialTheme.typography.titleSmall,
                        color = ReactorGoldBright,
                        letterSpacing = 3.sp
                    )
                }
                IconButton(onClick = onClose, modifier = Modifier.testTag("live_close_button")) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cerrar Live", tint = TextSecondary)
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Orbe central grande
            ReactiveOrb(
                phase = if (muted) OrbPhase.IDLE else phase,
                rmsLevel = if (muted) 0f else rmsLevel,
                size = 220.dp,
                onClick = onToggleMute
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Mini ecualizador
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.height(22.dp)
            ) {
                val active = !muted && (phase == OrbPhase.LISTENING || phase == OrbPhase.SPEAKING)
                listOf(bar1, bar2, bar3, bar2, bar1).forEach { v ->
                    Box(
                        modifier = Modifier
                            .width(3.5.dp)
                            .height(if (active) (20f * v).dp else 4.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(Brush.verticalGradient(listOf(SignalMintBright, ArcCyan)))
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stateLabel,
                style = MaterialTheme.typography.titleSmall,
                color = if (!muted && phase == OrbPhase.LISTENING) SignalMintBright else TextMuted,
                letterSpacing = 2.6.sp
            )

            if (partialTranscript.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "“$partialTranscript”",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ArcCyan
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Transcripción viva
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                items(lines.takeLast(14), key = { it.id }) { line ->
                    val isUser = line.role == "user"
                    val shape = ChamferShape(10.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(if (isUser) Color(0x88161108) else Color(0xB30B111B))
                            .border(
                                1.dp,
                                if (isUser) ReactorGold.copy(alpha = 0.34f) else HairlineCool,
                                shape
                            )
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Column {
                            Text(
                                text = if (isUser) "TÚ" else assistantName.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isUser) ReactorGoldBright else ArcCyan
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = line.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Controles Live
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 18.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Top
            ) {
                LiveCircleControl(
                    icon = if (muted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                    label = if (muted) "Silenciado" else "Micrófono",
                    bg = if (muted) SignalRose.copy(alpha = 0.2f) else Color(0xD20C121C),
                    border = if (muted) SignalRose.copy(alpha = 0.55f) else HairlineCool,
                    tint = if (muted) SignalRose else TextPrimary,
                    testTag = "live_mute_button",
                    onClick = onToggleMute
                )
                LiveCircleControl(
                    icon = Icons.Rounded.CallEnd,
                    label = "Colgar",
                    bg = SignalRed,
                    border = Color.Transparent,
                    tint = Color.White,
                    testTag = "live_end_button",
                    onClick = onClose
                )
                LiveCircleControl(
                    icon = Icons.Rounded.Keyboard,
                    label = "Escribir",
                    bg = Color(0xD20C121C),
                    border = HairlineCool,
                    tint = TextPrimary,
                    testTag = "live_type_button",
                    onClick = onOpenType
                )
            }
        }
    }
}

@Composable
private fun LiveCircleControl(
    icon: ImageVector,
    label: String,
    bg: Color,
    border: Color,
    tint: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .clip(CircleShape)
                .background(bg)
                .border(1.dp, border, CircleShape)
                .clickable(onClick = onClick)
                .testTag(testTag),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(24.dp))
        }
        Spacer(modifier = Modifier.height(7.dp))
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted
        )
    }
}
