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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nova.asistente.data.ActionCardData
import com.nova.asistente.ui.theme.ArcCyan
import com.nova.asistente.ui.theme.ArcIce
import com.nova.asistente.ui.theme.HairlineCool
import com.nova.asistente.ui.theme.ReactorGold
import com.nova.asistente.ui.theme.ReactorGoldBright
import com.nova.asistente.ui.theme.SignalMint
import com.nova.asistente.ui.theme.SignalMintBright
import com.nova.asistente.ui.theme.SignalRose
import com.nova.asistente.ui.theme.TextMuted
import com.nova.asistente.ui.theme.TextPrimary
import com.nova.asistente.ui.theme.TextSecondary

/** Tarjeta holográfica estilo Jarvis con brackets HUD, barrido láser, gauge radial y bloque de código copiable. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ActionCardView(
    data: ActionCardData,
    onQuickAppClick: (String) -> Unit,
    onCopyCode: (String) -> Unit = {},
    onShareCode: (String) -> Unit = {},
    onActionButton: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val accent = when (data.accentKind) {
        "mint" -> SignalMint
        "cyan" -> ArcCyan
        "rose" -> SignalRose
        else -> ReactorGold
    }
    val accentBright = when (data.accentKind) {
        "mint" -> SignalMintBright
        "cyan" -> ArcIce
        "rose" -> SignalRose
        else -> ReactorGoldBright
    }

    val infinite = rememberInfiniteTransition(label = "hud_scan")
    val scanPos by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "scan_pos"
    )
    val pulseAlpha by infinite.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    val statusPill = when (data.accentKind) {
        "rose" -> "PENDIENTE"
        "mint" -> "EJECUTADO · OK"
        "cyan" -> "EN VIVO"
        else -> "ACTIVO"
    }

    val resolvedVisual = data.visualKind.ifBlank {
        val lbl = data.label.lowercase()
        when {
            data.routeData != null -> "map3d"
            data.agendaData != null -> "agenda3d"
            lbl.contains("código") || lbl.contains("codigo") -> "code"
            lbl.contains("limpieza") || lbl.contains("almacenamiento") || lbl.contains("seguridad") || lbl.contains("permiso") -> "shield"
            lbl.contains("bater") || lbl.contains("energ") || lbl.contains("linterna") || lbl.contains("audio") || lbl.contains("dispositivo") -> "energy"
            lbl.contains("alarma") || lbl.contains("temporizador") || lbl.contains("recordatorio") || lbl.contains("reloj") || lbl.contains("calendario") -> "chrono"
            lbl.contains("whatsapp") || lbl.contains("sms") || lbl.contains("teléf") || lbl.contains("telef") || lbl.contains("respuesta") || lbl.contains("multimedia") -> "comms"
            else -> "radar"
        }
    }

    HudPanel(
        modifier = modifier.fillMaxWidth().testTag("action_card"),
        cut = 16.dp,
        borderColor = accent.copy(alpha = 0.48f)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            // Capa holográfica: brackets de esquina, cuadrícula tenue y láser superior
            Canvas(modifier = Modifier.matchParentSize()) {
                val w = size.width
                val h = size.height
                val b = 18.dp.toPx()
                val stroke = 1.8.dp.toPx()

                // Rejilla de escaneo muy sutil
                val step = 28.dp.toPx()
                var gx = step
                while (gx < w) {
                    drawLine(
                        color = accent.copy(alpha = 0.035f),
                        start = Offset(gx, 0f),
                        end = Offset(gx, h),
                        strokeWidth = 1f
                    )
                    gx += step
                }

                // Barrido láser horizontal en el borde superior
                val beamW = w * 0.34f
                val beamX = -beamW + (w + beamW * 2f) * scanPos
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, accentBright.copy(alpha = 0.9f), Color.Transparent),
                        startX = beamX,
                        endX = beamX + beamW
                    ),
                    start = Offset(0f, 1.dp.toPx()),
                    end = Offset(w, 1.dp.toPx()),
                    strokeWidth = 2.6.dp.toPx()
                )

                // Brackets holográficos en esquinas
                val bracketColor = accentBright.copy(alpha = 0.72f)
                // Arriba-izquierda
                drawLine(bracketColor, Offset(4f, b), Offset(4f, 4f), strokeWidth = stroke)
                drawLine(bracketColor, Offset(4f, 4f), Offset(b, 4f), strokeWidth = stroke)
                // Arriba-derecha
                drawLine(bracketColor, Offset(w - b, 4f), Offset(w - 4f, 4f), strokeWidth = stroke)
                drawLine(bracketColor, Offset(w - 4f, 4f), Offset(w - 4f, b), strokeWidth = stroke)
                // Abajo-izquierda
                drawLine(bracketColor, Offset(4f, h - b), Offset(4f, h - 4f), strokeWidth = stroke)
                drawLine(bracketColor, Offset(4f, h - 4f), Offset(b, h - 4f), strokeWidth = stroke)
                // Abajo-derecha
                drawLine(bracketColor, Offset(w - b, h - 4f), Offset(w - 4f, h - 4f), strokeWidth = stroke)
                drawLine(bracketColor, Offset(w - 4f, h - 4f), Offset(w - 4f, h - b), strokeWidth = stroke)
            }

            Column(modifier = Modifier.padding(18.dp)) {
                // Cabecera HUD con indicador de estado holográfico
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Canvas(modifier = Modifier.size(8.dp)) {
                            drawCircle(color = accentBright.copy(alpha = pulseAlpha))
                        }
                        Spacer(modifier = Modifier.width(7.dp))
                        Text(
                            text = data.label.uppercase(),
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
                            color = accentBright.copy(alpha = 0.92f),
                            letterSpacing = 2.2.sp
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(accent.copy(alpha = 0.14f))
                            .border(1.dp, accent.copy(alpha = 0.42f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = statusPill,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 8.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            ),
                            color = accentBright,
                            letterSpacing = 1.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Cuerpo principal: título/valor + gauge radial opcional
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = if (data.progress != null) 12.dp else 0.dp)) {
                        Text(
                            text = data.title,
                            style = MaterialTheme.typography.headlineSmall,
                            color = TextPrimary
                        )
                        if (data.bigValue.isNotBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = data.bigValue,
                                style = MaterialTheme.typography.displaySmall.copy(
                                    fontSize = 34.sp,
                                    fontFamily = FontFamily.Monospace
                                ),
                                color = accentBright,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (data.subtitle.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = data.subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        }
                    }

                    if (data.progress != null) {
                        HoloRadialGauge(
                            progress = data.progress.coerceIn(0f, 1f),
                            accent = accent,
                            accentBright = accentBright
                        )
                    }
                }

                // Escenario holográfico 3D dedicado para CADA acción de Vexia
                Spacer(modifier = Modifier.height(12.dp))
                when {
                    resolvedVisual == "map3d" && data.routeData != null -> {
                        Holo3DMapView(
                            route = data.routeData,
                            onStartNavigation = { onActionButton(data.primaryActionKey.ifBlank { "nav_route" }) }
                        )
                    }
                    resolvedVisual == "agenda3d" && data.agendaData != null -> {
                        Holo3DAgendaView(
                            agenda = data.agendaData,
                            onOpenCalendar = { onActionButton("open_calendar") },
                            onBookFreeSlot = { onActionButton("book_free_slot") }
                        )
                    }
                    resolvedVisual == "briefing3d" && data.briefingData != null -> {
                        Holo3DBriefingView(
                            briefing = data.briefingData,
                            onAction = onActionButton
                        )
                    }
                    else -> {
                        Holo3DActionVisual(
                            kind = resolvedVisual,
                            accent = accent,
                            accentBright = accentBright
                        )
                    }
                }

                // Telemetría monoespaciada HUD
                if (data.items.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x55060B14))
                            .border(1.dp, accent.copy(alpha = 0.2f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Column {
                            data.items.forEachIndexed { idx, (k, v) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Text(
                                        text = k.uppercase(),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                        color = TextMuted,
                                        modifier = Modifier.weight(0.4f)
                                    )
                                    Text(
                                        text = v,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontFamily = FontFamily.Monospace
                                        ),
                                        color = TextPrimary,
                                        modifier = Modifier.weight(0.6f)
                                    )
                                }
                                if (idx < data.items.lastIndex) {
                                    HorizontalDivider(color = HairlineCool.copy(alpha = 0.45f))
                                }
                            }
                        }
                    }
                }

                // Bloque de código holográfico con Copiar y Compartir
                if (data.codeSnippet.isNotBlank()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xEE040810))
                            .border(1.dp, ArcCyan.copy(alpha = 0.42f), RoundedCornerShape(10.dp))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0x2438BDF8))
                                .padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.Code,
                                    contentDescription = null,
                                    tint = ArcIce,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = data.codeLanguage.ifBlank { "CODE" }.uppercase(),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = ArcIce,
                                    letterSpacing = 1.6.sp
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(ArcCyan.copy(alpha = 0.14f))
                                        .border(1.dp, ArcCyan.copy(alpha = 0.38f), RoundedCornerShape(6.dp))
                                        .clickable { onCopyCode(data.codeSnippet) }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                        .testTag("btn_copy_code"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copiar código", tint = ArcIce, modifier = Modifier.size(13.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("COPIAR", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontFamily = FontFamily.Monospace), color = ArcIce)
                                    }
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(ReactorGold.copy(alpha = 0.12f))
                                        .border(1.dp, ReactorGold.copy(alpha = 0.38f), RoundedCornerShape(6.dp))
                                        .clickable { onShareCode(data.codeSnippet) }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                        .testTag("btn_share_code"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.Share, contentDescription = "Compartir código", tint = ReactorGoldBright, modifier = Modifier.size(13.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("COMPARTIR", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontFamily = FontFamily.Monospace), color = ReactorGoldBright)
                                    }
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(12.dp)
                        ) {
                            Text(
                                text = data.codeSnippet,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.5.sp
                                ),
                                color = Color(0xFFD7ECFF)
                            )
                        }
                    }
                }

                if (data.tags.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        data.tags.forEach { tag ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(accent.copy(alpha = 0.12f))
                                    .border(1.dp, accent.copy(alpha = 0.36f), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 9.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = tag.uppercase(),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = accentBright
                                )
                            }
                        }
                    }
                }

                if (data.quickApps.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        data.quickApps.forEach { appName ->
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0x1878AADC))
                                    .border(1.dp, accent.copy(alpha = 0.34f), RoundedCornerShape(8.dp))
                                    .clickable { onQuickAppClick(appName) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = appName,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = TextPrimary
                                )
                            }
                        }
                    }
                }

                // Botones de acción holográficos opcionales (excepto cuando mapa/agenda/briefing ya los incluyen)
                val showCustomButtons = (data.primaryActionLabel.isNotBlank() || data.secondaryActionLabel.isNotBlank()) &&
                    resolvedVisual != "map3d" && resolvedVisual != "agenda3d" && resolvedVisual != "briefing3d"
                if (showCustomButtons) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (data.primaryActionLabel.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .weight(1.2f)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Brush.linearGradient(listOf(accentBright, accent)))
                                    .clickable { onActionButton(data.primaryActionKey) }
                                    .padding(horizontal = 12.dp, vertical = 11.dp)
                                    .testTag("action_card_primary_btn"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = data.primaryActionLabel.uppercase(),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = Color(0xFF061018),
                                    letterSpacing = 1.sp
                                )
                            }
                        }
                        if (data.secondaryActionLabel.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0x1A78AADC))
                                    .border(1.dp, accent.copy(alpha = 0.42f), RoundedCornerShape(10.dp))
                                    .clickable { onActionButton(data.secondaryActionKey) }
                                    .padding(horizontal = 12.dp, vertical = 11.dp)
                                    .testTag("action_card_secondary_btn"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = data.secondaryActionLabel.uppercase(),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = TextPrimary,
                                    letterSpacing = 0.8.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HoloRadialGauge(
    progress: Float,
    accent: Color,
    accentBright: Color
) {
    Box(
        modifier = Modifier.size(72.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(72.dp)) {
            val stroke = 5.5.dp.toPx()
            val inset = stroke / 2f + 2.dp.toPx()
            val sz = Size(size.width - inset * 2f, size.height - inset * 2f)
            val tl = Offset(inset, inset)
            // Pista interior discontinua
            drawArc(
                color = HairlineCool.copy(alpha = 0.5f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = tl,
                size = sz,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            // Arco luminoso
            drawArc(
                brush = Brush.sweepGradient(listOf(accent, accentBright, accent)),
                startAngle = -90f,
                sweepAngle = 360f * progress.coerceIn(0.02f, 1f),
                useCenter = false,
                topLeft = tl,
                size = sz,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
        Text(
            text = "${(progress * 100).toInt()}%",
            style = MaterialTheme.typography.labelMedium.copy(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            ),
            color = accentBright
        )
    }
}
