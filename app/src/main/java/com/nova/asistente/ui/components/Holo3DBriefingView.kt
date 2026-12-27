package com.nova.asistente.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CallMissed
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nova.asistente.data.BriefingSnapshot
import com.nova.asistente.ui.theme.ArcCyan
import com.nova.asistente.ui.theme.ArcIce
import com.nova.asistente.ui.theme.ArcViolet
import com.nova.asistente.ui.theme.HairlineCool
import com.nova.asistente.ui.theme.ReactorGold
import com.nova.asistente.ui.theme.ReactorGoldBright
import com.nova.asistente.ui.theme.SignalMint
import com.nova.asistente.ui.theme.SignalMintBright
import com.nova.asistente.ui.theme.SignalRose
import com.nova.asistente.ui.theme.TextMuted
import com.nova.asistente.ui.theme.TextPrimary
import com.nova.asistente.ui.theme.TextSecondary

/**
 * Dashboard holográfico interactivo en 3D para «Buenos días» / Briefing diario.
 * El usuario puede inclinar todo el panel en perspectiva 3D con el dedo y consultar en vivo:
 * Clima GPS, Agenda y conflictos, WhatsApp, Telegram, SMS, Correo, Llamadas perdidas y Batería.
 */
@Composable
fun Holo3DBriefingView(
    briefing: BriefingSnapshot,
    onAction: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var tiltX by remember { mutableFloatStateOf(4f) }
    var tiltY by remember { mutableFloatStateOf(-4f) }

    val inf = rememberInfiniteTransition(label = "briefing_pulse")
    val pulse by inf.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                detectDragGestures { change, drag ->
                    change.consume()
                    tiltY = (tiltY + drag.x * 0.08f).coerceIn(-16f, 16f)
                    tiltX = (tiltX - drag.y * 0.08f).coerceIn(-12f, 14f)
                }
            }
            .graphicsLayer {
                cameraDistance = 16f * density
                rotationX = tiltX
                rotationY = tiltY
            }
            .testTag("holo_3d_briefing"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Fila 1: Clima real + Batería
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BriefingTile(
                icon = Icons.Rounded.WbSunny,
                label = "CLIMA REAL",
                value = briefing.weatherTemp.ifBlank { "GPS N/D" },
                sub = briefing.weatherDesc.ifBlank { briefing.weatherPlace },
                accent = ArcIce,
                modifier = Modifier.weight(1.3f)
            )
            BriefingTile(
                icon = if (briefing.batteryCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                label = "ENERGÍA",
                value = "${briefing.batteryPct}%",
                sub = if (briefing.batteryCharging) "Cargando" else "En uso",
                accent = if (briefing.batteryPct <= 20) SignalRose else SignalMintBright,
                modifier = Modifier.weight(1f)
            )
        }

        // Fila 2: Agenda + Conflictos
        val agAccent = if (briefing.conflictCount > 0) SignalRose else ReactorGoldBright
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Brush.horizontalGradient(listOf(agAccent.copy(alpha = 0.14f), Color(0xAA060E1C))))
                .border(1.dp, agAccent.copy(alpha = if (briefing.conflictCount > 0) 0.72f * pulse else 0.36f), RoundedCornerShape(12.dp))
                .clickable { onAction("cmd:lee mi agenda") }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = agAccent, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = if (briefing.conflictCount > 0) "AGENDA · ${briefing.conflictCount} CONFLICTO(S)"
                        else "AGENDA · ${briefing.agendaCount} EVENTO(S)",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold),
                        color = agAccent,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = if (briefing.nextEventTitle.isNotBlank()) "${briefing.nextEventTitle} (${briefing.nextEventTime})"
                        else "Sin eventos próximos pendientes",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary,
                        maxLines = 1
                    )
                }
            }
            Text("3D ›", style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = agAccent)
        }

        // Fila 3: Desglose real de mensajes (WhatsApp / Telegram / SMS / Correo)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xAA060E1C))
                .border(1.dp, ArcCyan.copy(alpha = 0.32f), RoundedCornerShape(12.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "COMUNICACIONES EN VIVO",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold),
                    color = ArcIce,
                    letterSpacing = 1.2.sp
                )
                Text(
                    text = if (briefing.comms.connected) "ACTIVO" else "PERMISO OFF",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontFamily = FontFamily.Monospace),
                    color = if (briefing.comms.connected) SignalMintBright else SignalRose
                )
            }
            if (!briefing.comms.connected) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .background(SignalRose.copy(alpha = 0.14f))
                        .border(1.dp, SignalRose.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                        .clickable { onAction("ask_notif_access") }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "ACTIVAR ACCESO PARA CONTAR WHATSAPP, TELEGRAM, SMS Y LLAMADAS",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontFamily = FontFamily.Monospace),
                        color = SignalRose
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MiniCountPill(Icons.Rounded.Chat, "WhatsApp", briefing.comms.whatsapp, SignalMintBright, Modifier.weight(1f))
                    MiniCountPill(Icons.Rounded.Chat, "Telegram", briefing.comms.telegram, ArcIce, Modifier.weight(1f))
                    MiniCountPill(Icons.Rounded.Sms, "SMS", briefing.comms.sms, ReactorGoldBright, Modifier.weight(1f))
                    MiniCountPill(Icons.Rounded.Email, "Correo", briefing.comms.emails, ArcViolet, Modifier.weight(1f))
                }
                if (briefing.comms.missedCalls > 0) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(SignalRose.copy(alpha = 0.18f))
                            .border(1.dp, SignalRose.copy(alpha = 0.55f * pulse), RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.CallMissed, contentDescription = null, tint = SignalRose, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "${briefing.comms.missedCalls} llamada${if (briefing.comms.missedCalls == 1) "" else "s"} perdida${if (briefing.comms.missedCalls == 1) "" else "s"}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace),
                            color = SignalRose
                        )
                    }
                }
            }
        }

        // Fila 4: Acciones rápidas
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QuickChip("VER AGENDA 3D", ArcCyan, Modifier.weight(1f)) { onAction("cmd:lee mi agenda") }
            QuickChip("LIMPIAR", ReactorGold, Modifier.weight(1f)) { onAction("run_cleaner") }
        }
        Text(
            text = "Desliza sobre el panel para inclinar en 3D",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp, fontFamily = FontFamily.Monospace),
            color = TextMuted,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
    }
}

@Composable
private fun BriefingTile(
    icon: ImageVector,
    label: String,
    value: String,
    sub: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.14f), Color(0xAA060E1C))))
            .border(1.dp, accent.copy(alpha = 0.34f), RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontFamily = FontFamily.Monospace),
                color = accent,
                letterSpacing = 1.sp
            )
        }
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold),
            color = TextPrimary,
            maxLines = 1
        )
        Text(
            text = sub,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
            color = TextSecondary,
            maxLines = 1
        )
    }
}

@Composable
private fun MiniCountPill(
    icon: ImageVector,
    label: String,
    count: Int,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = if (count > 0) 0.16f else 0.06f))
            .border(1.dp, color.copy(alpha = if (count > 0) 0.45f else 0.18f), RoundedCornerShape(8.dp))
            .padding(vertical = 7.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = label, tint = color, modifier = Modifier.size(14.dp))
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold),
            color = if (count > 0) TextPrimary else TextMuted
        )
        Text(
            text = label.take(6).uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 6.8.sp, fontFamily = FontFamily.Monospace),
            color = TextSecondary,
            maxLines = 1
        )
    }
}

@Composable
private fun QuickChip(label: String, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(9.dp))
            .background(color.copy(alpha = 0.13f))
            .border(1.dp, color.copy(alpha = 0.38f), RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold),
            color = TextPrimary,
            maxLines = 1
        )
    }
}
