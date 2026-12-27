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
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nova.asistente.data.FlowNode
import com.nova.asistente.ui.theme.ArcCyan
import com.nova.asistente.ui.theme.HairlineCool
import com.nova.asistente.ui.theme.HairlineGold
import com.nova.asistente.ui.theme.ReactorGold
import com.nova.asistente.ui.theme.ReactorGoldBright
import com.nova.asistente.ui.theme.SignalMint
import com.nova.asistente.ui.theme.SignalMintBright
import com.nova.asistente.ui.theme.TextMuted
import com.nova.asistente.ui.theme.TextPrimary
import com.nova.asistente.ui.theme.TextSecondary
import java.util.Locale

/**
 * Pipeline horizontal luminoso estilo n8n / flujo de agentes.
 * Se muestra ÚNICAMENTE cuando se ejecuta una automatización n8n, webhook o investigación multi-paso
 * (nunca durante una conversación normal, para mantener el HUD limpio estilo Jarvis).
 */
@Composable
fun FlowMapStage(
    elapsedSec: Float,
    nodes: List<FlowNode>,
    label: String = "FLUJO n8n · EN EJECUCIÓN",
    modifier: Modifier = Modifier
) {
    val inf = rememberInfiniteTransition(label = "n8n_pipeline")
    val pulseT by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing)),
        label = "pulse_t"
    )
    val caretAlpha by inf.animateFloat(
        initialValue = 1f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(520), RepeatMode.Reverse),
        label = "caret"
    )

    val pipelineNodes = nodes.filter { !it.isAnswer }
    val answerNode = nodes.firstOrNull { it.isAnswer }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(ChamferShape(14.dp))
            .background(Color(0xCC060A12))
            .border(1.dp, HairlineCool.copy(alpha = 0.7f), ChamferShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 12.dp)
            .testTag("flow_stage")
    ) {
        // Cabecera compacta del pipeline
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (answerNode?.isStreaming == true) SignalMintBright else ReactorGoldBright)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = label.uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                    color = ReactorGoldBright,
                    letterSpacing = 1.8.sp
                )
            }
            Text(
                text = String.format(Locale.US, "%.1fs", elapsedSec),
                style = MaterialTheme.typography.labelSmall,
                color = ArcCyan
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Carril horizontal de nodos conectados por láseres luminosos
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically
        ) {
            pipelineNodes.forEachIndexed { idx, node ->
                val accent = when (idx % 4) {
                    0 -> ArcCyan
                    1 -> ReactorGold
                    2 -> SignalMint
                    else -> ReactorGoldBright
                }
                val isDone = node.status.equals("ok", true) || node.status.equals("capturado", true) || node.status.contains("%")
                PipelineNodePill(
                    node = node,
                    accent = accent,
                    active = node.isStreaming || !isDone
                )
                if (idx < pipelineNodes.lastIndex) {
                    LaserConnector(
                        color = accent,
                        packetT = (pulseT + idx * 0.22f) % 1f
                    )
                }
            }
        }

        // Resultado final si ya existe
        if (answerNode != null && (answerNode.detail.isNotBlank() || answerNode.isStreaming)) {
            Spacer(modifier = Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Brush.linearGradient(listOf(Color(0xE0101826), Color(0xEC080E18))))
                    .border(
                        1.dp,
                        if (answerNode.isStreaming) ArcCyan.copy(alpha = 0.7f) else HairlineGold.copy(alpha = 0.75f),
                        RoundedCornerShape(10.dp)
                    )
                    .padding(12.dp)
            ) {
                val caret = if (answerNode.isStreaming && caretAlpha > 0.5f) " ▍" else ""
                Text(
                    text = answerNode.detail.ifBlank { "Ejecutando pasos del flujo…" } + caret,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )
            }
        }
    }
}

@Composable
private fun PipelineNodePill(
    node: FlowNode,
    accent: Color,
    active: Boolean
) {
    Column(
        modifier = Modifier
            .width(126.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xF00B1220))
            .border(1.dp, accent.copy(alpha = if (active) 0.85f else 0.42f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = node.title.uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(if (active) SignalMintBright else accent.copy(alpha = 0.7f))
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = node.detail.ifBlank { node.status },
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.5.sp, lineHeight = 13.sp),
            color = TextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = node.status.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp),
            color = if (active) SignalMintBright else TextMuted,
            maxLines = 1
        )
    }
}

@Composable
private fun LaserConnector(color: Color, packetT: Float) {
    Canvas(
        modifier = Modifier
            .width(26.dp)
            .height(14.dp)
    ) {
        val y = size.height / 2f
        drawLine(
            color = color.copy(alpha = 0.45f),
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round
        )
        val px = size.width * packetT
        drawCircle(color = color, radius = 3.2.dp.toPx(), center = Offset(px, y))
        drawCircle(color = Color.White, radius = 1.4.dp.toPx(), center = Offset(px, y))
    }
}
