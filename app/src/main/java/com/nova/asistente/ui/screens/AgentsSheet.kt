package com.nova.asistente.ui.screens

import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nova.asistente.agents.AgentRole
import com.nova.asistente.agents.AgentSnapshot
import com.nova.asistente.agents.AgentStatus
import com.nova.asistente.neural.NeuralIntent
import com.nova.asistente.neural.NeuralTelemetry
import com.nova.asistente.ui.components.HudPanel
import com.nova.asistente.ui.theme.ArcCyan
import com.nova.asistente.ui.theme.ArcIndigo
import com.nova.asistente.ui.theme.HairlineCool
import com.nova.asistente.ui.theme.HairlineGold
import com.nova.asistente.ui.theme.ReactorGold
import com.nova.asistente.ui.theme.ReactorGoldBright
import com.nova.asistente.ui.theme.SignalMint
import com.nova.asistente.ui.theme.SignalMintBright
import com.nova.asistente.ui.theme.SignalRose
import com.nova.asistente.ui.theme.TextMuted
import com.nova.asistente.ui.theme.TextPrimary
import com.nova.asistente.ui.theme.TextSecondary
import kotlin.math.sin

/** Panel MARK · HUD de Agentes, Sub-Agentes y Red Neuronal local (64→32→16→12). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AgentsSheet(
    agents: List<AgentSnapshot>,
    telemetry: NeuralTelemetry?,
    lastUserQuery: String,
    onReinforceIntent: (NeuralIntent) -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB8030509))
            .clickable(onClick = onDismiss)
            .navigationBarsPadding(),
        contentAlignment = Alignment.BottomCenter
    ) {
        HudPanel(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .padding(horizontal = 10.dp, vertical = 10.dp)
                .clickable(enabled = false) {}
                .testTag("agents_sheet"),
            cut = 18.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 12.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "AGENTES Y RED NEURONAL",
                            style = MaterialTheme.typography.titleSmall,
                            color = ReactorGoldBright,
                            letterSpacing = 2.4.sp
                        )
                        Text(
                            text = "6 unidades autónomas · 100% en tu teléfono",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("btn_close_agents")) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cerrar panel de agentes", tint = TextMuted)
                    }
                }
                HorizontalDivider(color = HairlineCool.copy(alpha = 0.7f))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Tarjeta visual de la Red Neuronal MLP 64->32->16->12
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x8808101C))
                            .border(1.dp, HairlineGold, RoundedCornerShape(12.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Psychology, contentDescription = null, tint = ArcCyan, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = telemetry?.architecture ?: "MLP 64 → 32 → 16 → 12",
                                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp, letterSpacing = 1.sp),
                                    color = TextPrimary
                                )
                            }
                            Text(
                                text = "${telemetry?.learnedSamples ?: 0} EJEMPLOS",
                                style = MaterialTheme.typography.labelSmall,
                                color = SignalMintBright
                            )
                        }

                        NeuralTopologyVisualizer(
                            activation = telemetry?.avgActivation ?: 0.35f
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            NeuralMetricPill("PARÁMETROS", "${telemetry?.totalParameters ?: 2812}", ReactorGoldBright)
                            NeuralMetricPill("INTENCIÓN", telemetry?.lastIntent ?: "Conversación", ArcCyan)
                            NeuralMetricPill("CONFIANZA", "${((telemetry?.lastConfidence ?: 0f) * 100).toInt()}%", SignalMintBright)
                        }

                        // Top-3 probabilidades softmax
                        val top3 = telemetry?.lastTop3.orEmpty()
                        if (top3.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "DISTRIBUCIÓN SOFTMAX",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                                    color = TextMuted
                                )
                                top3.forEach { (label, prob) ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                            color = TextSecondary,
                                            modifier = Modifier.width(126.dp),
                                            maxLines = 1
                                        )
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(6.dp)
                                                .clip(RoundedCornerShape(99.dp))
                                                .background(Color(0x2838BDF8))
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(prob.coerceIn(0.03f, 1f))
                                                    .fillMaxHeight()
                                                    .clip(RoundedCornerShape(99.dp))
                                                    .background(ArcCyan)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "${(prob * 100).toInt()}%",
                                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp),
                                            color = TextPrimary
                                        )
                                    }
                                }
                            }
                        }

                        // Entrenamiento / refuerzo rápido sobre la última frase
                        if (lastUserQuery.isNotBlank()) {
                            HorizontalDivider(color = HairlineCool.copy(alpha = 0.45f))
                            Text(
                                text = "CORREGIR O REFORZAR: “${lastUserQuery.take(52)}”",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                                color = ReactorGold
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(
                                    NeuralIntent.RESEARCH_FACT,
                                    NeuralIntent.PLAN_STRATEGY,
                                    NeuralIntent.ACTION_DEVICE,
                                    NeuralIntent.MEMORY_SAVE,
                                    NeuralIntent.CONVERSATION
                                ).forEach { intent ->
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0x1438BDF8))
                                            .border(1.dp, HairlineCool, RoundedCornerShape(8.dp))
                                            .clickable { onReinforceIntent(intent) }
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = intent.labelEs,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                                            color = TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Lista de los 6 agentes y sub-agentes
                    Text(
                        text = "EQUIPO DE AGENTES",
                        style = MaterialTheme.typography.titleSmall,
                        color = ReactorGold.copy(alpha = 0.88f),
                        letterSpacing = 2.4.sp
                    )
                    agents.forEach { snap ->
                        AgentCard(snap)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun NeuralMetricPill(label: String, value: String, color: Color) {
    Column {
        Text(text = label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp), color = TextMuted)
        Text(text = value, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = color)
    }
}

@Composable
private fun NeuralTopologyVisualizer(activation: Float) {
    val inf = rememberInfiniteTransition(label = "nn_vis")
    val pulse by inf.animateFloat(
        initialValue = 0f,
        targetValue = 6.28318f,
        animationSpec = infiniteRepeatable(tween(3400, easing = LinearEasing)),
        label = "nn_pulse"
    )
    val layers = listOf(6, 5, 4, 3)

    Canvas(modifier = Modifier.fillMaxWidth().height(92.dp)) {
        val w = size.width
        val h = size.height
        val padX = 24.dp.toPx()
        val stepX = (w - padX * 2) / (layers.size - 1)

        val nodesByLayer = layers.mapIndexed { li, count ->
            val x = padX + li * stepX
            List(count) { ni ->
                val y = if (count == 1) h / 2f else 12.dp.toPx() + (h - 24.dp.toPx()) * ni / (count - 1)
                Offset(x, y)
            }
        }

        // Conexiones entre capas
        for (li in 0 until nodesByLayer.lastIndex) {
            val aLayer = nodesByLayer[li]
            val bLayer = nodesByLayer[li + 1]
            aLayer.forEachIndexed { ai, p0 ->
                bLayer.forEachIndexed { bi, p1 ->
                    val wave = ((sin(pulse + li * 0.9f + ai * 0.7f - bi * 0.5f) + 1f) * 0.5f)
                    val alpha = (0.08f + wave * 0.24f * (0.6f + activation)).coerceIn(0.06f, 0.42f)
                    val col = when (li) {
                        0 -> ArcCyan
                        1 -> ArcIndigo
                        else -> ReactorGold
                    }
                    drawLine(col.copy(alpha = alpha), p0, p1, strokeWidth = 1.1.dp.toPx())
                }
            }
        }

        // Nodos neuronales
        nodesByLayer.forEachIndexed { li, layer ->
            val col = when (li) {
                0 -> ArcCyan
                1 -> ArcIndigo
                2 -> ReactorGold
                else -> SignalMint
            }
            layer.forEachIndexed { ni, pt ->
                val glow = ((sin(pulse * 1.3f + li + ni * 0.8f) + 1f) * 0.5f)
                drawCircle(col.copy(alpha = 0.28f + glow * 0.28f), radius = 6.5.dp.toPx(), center = pt)
                drawCircle(Color.White.copy(alpha = 0.85f), radius = 2.6.dp.toPx(), center = pt)
            }
        }
    }
}

@Composable
private fun AgentCard(snapshot: AgentSnapshot) {
    val icon: ImageVector = when (snapshot.role) {
        AgentRole.PLANNER -> Icons.Rounded.Hub
        AgentRole.NEURAL -> Icons.Rounded.Psychology
        AgentRole.MEMORY -> Icons.Rounded.Memory
        AgentRole.RESEARCH -> Icons.Rounded.Public
        AgentRole.ACTION -> Icons.Rounded.Tune
        AgentRole.CRITIC -> Icons.Rounded.Verified
    }
    val statusColor = when (snapshot.status) {
        AgentStatus.RUNNING -> ArcCyan
        AgentStatus.DONE -> SignalMintBright
        AgentStatus.ERROR -> SignalRose
        AgentStatus.SKIPPED -> TextMuted
        AgentStatus.IDLE -> ReactorGoldBright
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x660B111C))
            .border(1.dp, if (snapshot.status == AgentStatus.RUNNING) ArcCyan.copy(alpha = 0.65f) else HairlineCool.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(statusColor.copy(alpha = 0.14f))
                .border(1.dp, statusColor.copy(alpha = 0.4f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = snapshot.role.titleEs, tint = statusColor, modifier = Modifier.size(18.dp))
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = snapshot.role.titleEs,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = TextPrimary
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(statusColor.copy(alpha = 0.14f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = snapshot.status.labelEs,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                        color = statusColor
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(text = snapshot.role.description, style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp), color = TextMuted)
            Spacer(modifier = Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = ReactorGold, modifier = Modifier.size(12.dp))
                Text(
                    text = snapshot.lastSummary,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = TextSecondary,
                    modifier = Modifier.weight(1f)
                )
                if (snapshot.tasksCompleted > 0 || snapshot.lastDurationMs > 0) {
                    Text(
                        text = "${snapshot.tasksCompleted} · ${snapshot.lastDurationMs}ms",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                        color = TextMuted
                    )
                }
            }
        }
    }
}
