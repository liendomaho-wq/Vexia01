package com.nova.asistente.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nova.asistente.agents.TraceStep
import com.nova.asistente.ui.theme.ArcCyan
import com.nova.asistente.ui.theme.ArcIndigo
import com.nova.asistente.ui.theme.HairlineCool
import com.nova.asistente.ui.theme.HairlineGold
import com.nova.asistente.ui.theme.PanelDark
import com.nova.asistente.ui.theme.PanelDeep
import com.nova.asistente.ui.theme.ReactorGold
import com.nova.asistente.ui.theme.ReactorGoldBright
import com.nova.asistente.ui.theme.SignalMint
import com.nova.asistente.ui.theme.SignalMintBright
import com.nova.asistente.ui.theme.TextPrimary
import com.nova.asistente.ui.theme.TextSecondary
import com.nova.asistente.ui.theme.VoidBlack
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Forma biselada icónica del sistema visual MARK · HUD. */
class ChamferShape(private val cut: Dp = 14.dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val c = with(density) { cut.toPx() }.coerceAtMost(size.minDimension / 2f)
        val path = Path().apply {
            moveTo(c, 0f)
            lineTo(size.width, 0f)
            lineTo(size.width, size.height - c)
            lineTo(size.width - c, size.height)
            lineTo(0f, size.height)
            lineTo(0f, c)
            close()
        }
        return Outline.Generic(path)
    }
}

private data class DustParticle(
    val x: Float,
    val y: Float,
    val r: Float,
    val speed: Float,
    val phase: Float,
    val isGold: Boolean
)

/** Fondo atmosférico MARK · HUD con auroras suaves, polvo sináptico en movimiento, scanlines y escuadras doradas. */
@Composable
fun HudBackdrop(modifier: Modifier = Modifier, accent: Color = ArcCyan) {
    val dust = remember {
        val rng = Random(2049)
        List(28) { i ->
            DustParticle(
                x = rng.nextFloat(),
                y = rng.nextFloat(),
                r = 1.4f + rng.nextFloat() * 2.2f,
                speed = 0.008f + rng.nextFloat() * 0.014f,
                phase = rng.nextFloat() * 6.28f,
                isGold = i % 3 == 0
            )
        }
    }

    val inf = rememberInfiniteTransition(label = "hud_bg")
    val drift by inf.animateFloat(
        initialValue = 0f,
        targetValue = 6.28318f,
        animationSpec = infiniteRepeatable(tween(24000, easing = LinearEasing)),
        label = "bg_drift"
    )

    Canvas(modifier = modifier.fillMaxSize().background(VoidBlack)) {
        val w = size.width
        val h = size.height

        // Viñeta cósmica azul profundo tipo cabina HUD
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF0A1F33), Color(0xFF050E1B), VoidBlack),
                center = Offset(w * 0.5f, h * 0.42f),
                radius = maxOf(w, h) * 0.88f
            ),
            radius = maxOf(w, h) * 0.88f,
            center = Offset(w * 0.5f, h * 0.42f)
        )

        // Ejes de mira finos verticales y horizontales
        drawLine(ArcCyan.copy(alpha = 0.06f), Offset(w * 0.5f, 0f), Offset(w * 0.5f, h), strokeWidth = 1f)
        drawLine(ArcCyan.copy(alpha = 0.05f), Offset(0f, h * 0.44f), Offset(w, h * 0.44f), strokeWidth = 1f)

        // Aurora superior reactiva al estado (plasma azul)
        val topCx = w * (0.5f + sin(drift) * 0.05f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(accent.copy(alpha = 0.14f), Color.Transparent),
                center = Offset(topCx, h * 0.16f),
                radius = w * 0.92f
            ),
            radius = w * 0.92f,
            center = Offset(topCx, h * 0.16f)
        )
        // Resplandor ámbar cálido diagonal opuesto (equilibrio oro/plasma)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(ReactorGold.copy(alpha = 0.09f), Color.Transparent),
                center = Offset(w * 0.18f, h * 0.72f),
                radius = w * 0.62f
            ),
            radius = w * 0.62f,
            center = Offset(w * 0.18f, h * 0.72f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(ArcIndigo.copy(alpha = 0.10f), SignalMint.copy(alpha = 0.03f), Color.Transparent),
                center = Offset(w * 0.88f, h * 0.84f),
                radius = w * 0.64f
            ),
            radius = w * 0.64f,
            center = Offset(w * 0.88f, h * 0.84f)
        )

        // Polvo estelar dorado y cian en deriva lenta
        val pts = dust.map { p ->
            val px = ((p.x + sin(drift + p.phase) * 0.016f).coerceIn(0f, 1f)) * w
            val py = ((p.y - (drift / 6.28318f) * p.speed * 18f + 10f) % 1f) * h
            Triple(Offset(px, py), p.r, p.isGold)
        }
        for (i in pts.indices) {
            val (pos, r, isGold) = pts[i]
            val col = if (isGold) ReactorGold else ArcCyan
            drawCircle(color = col.copy(alpha = if (isGold) 0.34f else 0.28f), radius = r, center = pos)
        }

        // Líneas de escaneo HUD muy sutiles
        val step = 14f
        var y = 0f
        while (y < h) {
            drawLine(
                color = Color(0x0557D2FF),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1f
            )
            y += step
        }

        // Escuadras de esquina calibradas cian/oro
        val pad = 16.dp.toPx()
        val arm = 18.dp.toPx()
        val bracketGold = ReactorGold.copy(alpha = 0.42f)
        val bracketCyan = ArcCyan.copy(alpha = 0.34f)
        val stroke = 1.6.dp.toPx()
        drawLine(bracketGold, Offset(pad, pad), Offset(pad + arm, pad), stroke, StrokeCap.Square)
        drawLine(bracketCyan, Offset(pad, pad), Offset(pad, pad + arm), stroke, StrokeCap.Square)
        drawLine(bracketGold, Offset(w - pad, h - pad), Offset(w - pad - arm, h - pad), stroke, StrokeCap.Square)
        drawLine(bracketCyan, Offset(w - pad, h - pad), Offset(w - pad, h - pad - arm), stroke, StrokeCap.Square)
    }
}

/** Panel HUD biselado con línea luminosa superior y borde dorado. */
@Composable
fun HudPanel(
    modifier: Modifier = Modifier,
    cut: Dp = 16.dp,
    borderColor: Color = HairlineGold,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = ChamferShape(cut)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Brush.verticalGradient(listOf(PanelDark, PanelDeep)))
            .border(1.dp, borderColor, shape)
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            drawLine(
                brush = Brush.horizontalGradient(
                    listOf(
                        Color.Transparent,
                        ReactorGold.copy(alpha = 0.85f),
                        ArcCyan.copy(alpha = 0.65f),
                        Color.Transparent
                    )
                ),
                start = Offset(0f, 1.dp.toPx()),
                end = Offset(size.width, 1.dp.toPx()),
                strokeWidth = 1.6.dp.toPx()
            )
            val c = 10.dp.toPx()
            val sw = 1.4.dp.toPx()
            val gc = ReactorGoldBright.copy(alpha = 0.55f)
            drawLine(gc, Offset(size.width - c, 1f), Offset(size.width - 1f, 1f), sw)
            drawLine(gc, Offset(size.width - 1f, 1f), Offset(size.width - 1f, c), sw)
            drawLine(gc, Offset(1f, size.height - c), Offset(1f, size.height - 1f), sw)
            drawLine(gc, Offset(1f, size.height - 1f), Offset(c, size.height - 1f), sw)
        }
        content()
    }
}

/** Botón de icono superior con estética HUD y área táctil accesible de 48.dp. */
@Composable
fun HudIconButton(
    icon: ImageVector,
    contentDescription: String,
    testTag: String,
    onClick: () -> Unit,
    active: Boolean = false
) {
    val border = if (active) ReactorGold.copy(alpha = 0.60f) else HairlineCool
    val tint = if (active) ReactorGoldBright else TextSecondary
    IconButton(
        onClick = onClick,
        modifier = Modifier.testTag(testTag)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Brush.verticalGradient(listOf(Color(0xE6101824), Color(0xF2080C13))))
                .border(1.dp, border, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/** Indicador de pulso vivo para la cabecera y burbuja de respuesta. */
@Composable
fun PulseIndicator(color: Color = SignalMint, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val alpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Reverse),
        label = "pulse_alpha"
    )
    Canvas(modifier = modifier.size(10.dp)) {
        drawCircle(color = color.copy(alpha = alpha * 0.45f), radius = size.minDimension * 0.5f)
        drawCircle(color = color.copy(alpha = alpha), radius = size.minDimension * 0.28f)
    }
}

/** Traza flotante de razonamiento (#trace) con borde izquierdo cian/oro/menta. */
@Composable
fun ReasoningTraceView(
    steps: List<TraceStep>,
    visible: Boolean,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible && steps.isNotEmpty(),
        enter = fadeIn() + slideInVertically { it / 3 },
        exit = fadeOut(),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().testTag("reasoning_trace"),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            steps.takeLast(4).forEach { step ->
                val accent = if (step.done) SignalMint else ArcCyan
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp))
                        .background(Color(0x99080E18))
                        .border(1.dp, accent.copy(alpha = 0.24f), RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp))
                        .padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .size(width = 3.dp, height = 22.dp)
                            .background(accent)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = step.tag.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
                        color = if (step.done) SignalMintBright else ReactorGoldBright
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = step.text,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        color = TextSecondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/** Burbuja biselada de subtítulo vivo (#ack-subtitle) con punto menta pulsante. */
@Composable
fun AckSubtitleBubble(
    text: String,
    modifier: Modifier = Modifier
) {
    val shape = ChamferShape(10.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xDC0D1420), Color(0xEB070B12))))
            .border(1.dp, HairlineCool, shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PulseIndicator(color = SignalMint)
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
            modifier = Modifier.weight(1f)
        )
    }
}
