package com.nova.asistente.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nova.asistente.data.AgendaSnapshot
import com.nova.asistente.ui.theme.ArcCyan
import com.nova.asistente.ui.theme.ArcIce
import com.nova.asistente.ui.theme.ReactorGold
import com.nova.asistente.ui.theme.ReactorGoldBright
import com.nova.asistente.ui.theme.SignalMint
import com.nova.asistente.ui.theme.SignalMintBright
import com.nova.asistente.ui.theme.SignalRose
import com.nova.asistente.ui.theme.TextMuted
import com.nova.asistente.ui.theme.TextPrimary
import com.nova.asistente.ui.theme.TextSecondary

/**
 * Línea temporal holográfica en 3D para Agenda y Detección de Conflictos:
 * Muestra eventos reales con rotación de profundidad 3D, arcos pulsantes cuando existen
 * solapamientos y sugerencia automática del próximo hueco libre.
 */
@Composable
fun Holo3DAgendaView(
    agenda: AgendaSnapshot,
    onOpenCalendar: () -> Unit,
    onBookFreeSlot: () -> Unit,
    modifier: Modifier = Modifier
) {
    val inf = rememberInfiniteTransition(label = "holo_agenda_3d")
    val pulse by inf.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "conflict_pulse"
    )
    val hasConflicts = agenda.conflicts.isNotEmpty()
    val statusColor = if (hasConflicts) SignalRose else SignalMintBright

    Column(
        modifier = modifier.fillMaxWidth().testTag("holo_3d_agenda"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Panel superior con diagnóstico 3D de conflictos
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(statusColor.copy(alpha = 0.11f))
                .border(1.dp, statusColor.copy(alpha = if (hasConflicts) 0.65f * pulse + 0.2f else 0.42f), RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(
                    imageVector = if (hasConflicts) Icons.Rounded.WarningAmber else Icons.Rounded.EventAvailable,
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = if (hasConflicts) "${agenda.conflicts.size} CONFLICTO${if (agenda.conflicts.size == 1) "" else "S"} DETECTADO${if (agenda.conflicts.size == 1) "" else "S"}"
                        else "AGENDA OPTIMIZADA · SIN CONFLICTOS",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        ),
                        color = statusColor,
                        letterSpacing = 1.1.sp
                    )
                    Text(
                        text = if (hasConflicts) {
                            val c = agenda.conflicts.first()
                            "«${c.titleA}» choca con «${c.titleB}» (${c.overlapMinutes} min)"
                        } else {
                            "Próximo hueco libre: ${agenda.nextFreeSlotLabel}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 2
                    )
                }
            }
        }

        // Tarjetas de eventos en perspectiva 3D escalonada
        if (agenda.slots.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x55060E1A))
                    .border(1.dp, ArcCyan.copy(alpha = 0.24f), RoundedCornerShape(12.dp))
                    .padding(18.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Sin eventos próximos en los siguientes 7 días.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                agenda.slots.take(6).forEachIndexed { idx, slot ->
                    val accent = if (slot.isConflict) SignalRose else if (idx == 0) ReactorGoldBright else ArcCyan
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                cameraDistance = 14f * density
                                rotationX = 6f - idx * 1.1f
                                translationX = (idx * 3f)
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Columna vertebral láser vertical
                        Box(modifier = Modifier.width(22.dp), contentAlignment = Alignment.Center) {
                            Canvas(modifier = Modifier.size(width = 20.dp, height = 56.dp)) {
                                drawLine(
                                    color = accent.copy(alpha = 0.4f),
                                    start = Offset(size.width / 2f, 0f),
                                    end = Offset(size.width / 2f, size.height),
                                    strokeWidth = 2f,
                                    cap = StrokeCap.Round
                                )
                                drawCircle(
                                    color = accent.copy(alpha = if (slot.isConflict) pulse else 0.9f),
                                    radius = if (slot.isConflict) 6.5f else 4.8f,
                                    center = Offset(size.width / 2f, size.height / 2f)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        // Tarjeta de cristal flotante en 3D
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(accent.copy(alpha = 0.14f), Color(0x99060E1A))
                                    )
                                )
                                .border(
                                    1.dp,
                                    accent.copy(alpha = if (slot.isConflict) 0.72f * pulse + 0.18f else 0.34f),
                                    RoundedCornerShape(10.dp)
                                )
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = slot.dayLabel.uppercase(),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontFamily = FontFamily.Monospace),
                                    color = accent,
                                    letterSpacing = 1.sp
                                )
                                if (slot.isConflict) {
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(SignalRose.copy(alpha = 0.24f))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "CHOQUE",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace),
                                            color = SignalRose
                                        )
                                    }
                                } else {
                                    Text(
                                        text = slot.timeRange,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontFamily = FontFamily.Monospace),
                                        color = TextMuted
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = slot.title,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = TextPrimary,
                                maxLines = 1
                            )
                            if (slot.location.isNotBlank() || slot.isConflict) {
                                Text(
                                    text = if (slot.isConflict) "${slot.timeRange}${if (slot.location.isNotBlank()) " · ${slot.location}" else ""}"
                                    else slot.location,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                                    color = TextSecondary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        // Botones de acción rápida
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1.3f)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Brush.linearGradient(listOf(ArcCyan, Color(0xFF0EA5E9))))
                    .clickable(onClick = onBookFreeSlot)
                    .padding(vertical = 11.dp, horizontal = 12.dp)
                    .testTag("btn_agenda_book_free"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "USAR HUECO LIBRE",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = Color(0xFF04131E),
                    letterSpacing = 1.sp
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x1878AADC))
                    .border(1.dp, ReactorGold.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                    .clickable(onClick = onOpenCalendar)
                    .padding(vertical = 11.dp, horizontal = 10.dp)
                    .testTag("btn_agenda_open_app"),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CalendarMonth, contentDescription = "Abrir calendario", tint = ReactorGoldBright, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("ABRIR", style = MaterialTheme.typography.labelSmall, color = ReactorGoldBright)
                }
            }
        }
    }
}
