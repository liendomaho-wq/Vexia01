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
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Escenario holográfico 3D en tiempo real (proyección perspectiva real x,y,z -> pantalla)
 * adaptado a cada tipo de acción de Vexia para ofrecer una respuesta visual futurista fluida a 60fps.
 */
@Composable
fun Holo3DActionVisual(
    kind: String,
    accent: Color,
    accentBright: Color,
    label: String = "",
    modifier: Modifier = Modifier
) {
    val inf = rememberInfiniteTransition(label = "holo3d_$kind")
    val phase by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rot_phase"
    )
    val pulse by inf.animateFloat(
        initialValue = 0.65f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    var userYaw by remember { mutableFloatStateOf(0f) }
    var userPitch by remember { mutableFloatStateOf(0f) }

    val badge = when (kind) {
        "energy" -> "NÚCLEO 3D // ENERGÍA"
        "shield" -> "ESCUDO 3D // OPTIMIZACIÓN"
        "comms" -> "ENLACE 3D // TRANSMISIÓN"
        "code" -> "MATRIZ 3D // ARQUITECTURA"
        "chrono" -> "GIROSCOPIO 3D // TIEMPO"
        "neural3d" -> "RED NEURONAL 3D // VOZ"
        else -> "RADAR 3D // TELEMETRÍA"
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(142.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.16f), Color(0xFF040912), Color(0xFF02050B))
                )
            )
            .border(1.dp, accent.copy(alpha = 0.34f), RoundedCornerShape(12.dp))
            .pointerInput(Unit) {
                detectDragGestures { change, drag ->
                    change.consume()
                    userYaw += drag.x * 0.01f
                    userPitch = (userPitch + drag.y * 0.008f).coerceIn(-0.9f, 0.9f)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.52f
            val scale = size.minDimension * 0.38f
            val activePhase = phase + userYaw

            // Rejilla de horizonte 3D tenue
            drawFloorGrid(cx, cy + scale * 0.72f, size.width, accent.copy(alpha = 0.14f), activePhase)

            when (kind) {
                "energy" -> drawEnergyReactor3D(cx, cy, scale, activePhase, pulse, accent, accentBright)
                "shield" -> drawShieldOcta3D(cx, cy, scale, activePhase, pulse, accent, accentBright)
                "comms" -> drawCommsWave3D(cx, cy, scale, activePhase, pulse, accent, accentBright)
                "code" -> drawCodeCube3D(cx, cy, scale, activePhase, pulse, accent, accentBright)
                "chrono" -> drawChronoGyro3D(cx, cy, scale, activePhase, pulse, accent, accentBright)
                "neural3d" -> drawNeuralMesh3D(cx, cy, scale, activePhase, userPitch, pulse, accent, accentBright)
                else -> drawRadarGlobe3D(cx, cy, scale, activePhase, pulse, accent, accentBright)
            }
        }

        // Micro etiqueta HUD superior
        Text(
            text = if (label.isNotBlank()) label else badge,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 8.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            ),
            color = accentBright.copy(alpha = 0.85f),
            letterSpacing = 1.6.sp,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(horizontal = 10.dp, vertical = 7.dp)
        )
        Text(
            text = "3D LIVE",
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 7.5.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            ),
            color = accentBright.copy(alpha = pulse),
            letterSpacing = 1.3.sp,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(horizontal = 10.dp, vertical = 7.dp)
        )
    }
}

private data class P3(val x: Float, val y: Float, val z: Float)

private fun rotY(p: P3, a: Float): P3 {
    val c = cos(a); val s = sin(a)
    return P3(p.x * c + p.z * s, p.y, -p.x * s + p.z * c)
}

private fun rotX(p: P3, a: Float): P3 {
    val c = cos(a); val s = sin(a)
    return P3(p.x, p.y * c - p.z * s, p.y * s + p.z * c)
}

private fun proj(p: P3, cx: Float, cy: Float, scale: Float, fov: Float = 3.2f): Offset {
    val denom = (fov + p.z).coerceAtLeast(0.8f)
    val k = fov / denom
    return Offset(cx + p.x * scale * k, cy + p.y * scale * k)
}

private fun DrawScope.drawFloorGrid(cx: Float, yBase: Float, w: Float, color: Color, phase: Float) {
    val lines = 5
    for (i in 0..lines) {
        val t = i.toFloat() / lines
        val y = yBase - t * 24f
        drawLine(color.copy(alpha = color.alpha * (1f - t * 0.65f)), Offset(w * 0.1f, y), Offset(w * 0.9f, y), strokeWidth = 1f)
    }
    val drift = ((phase / (2f * PI.toFloat())) * 1f) % 1f
    for (i in -4..4) {
        val topX = cx + (i + (drift - 0.5f) * 0.25f) * (w * 0.05f)
        val botX = cx + (i + (drift - 0.5f) * 0.25f) * (w * 0.14f)
        drawLine(color.copy(alpha = color.alpha * 0.8f), Offset(topX, yBase - 24f), Offset(botX, yBase + 6f), strokeWidth = 1f)
    }
}

private fun DrawScope.drawRadarGlobe3D(
    cx: Float, cy: Float, scale: Float, phase: Float, pulse: Float, accent: Color, bright: Color
) {
    // Meridianos y paralelos esféricos en 3D
    val steps = 28
    for (latIdx in -2..2) {
        val lat = latIdx * 0.42f
        val r = cos(lat)
        val y = sin(lat)
        val path = Path()
        for (i in 0..steps) {
            val lon = (i.toFloat() / steps) * (2f * PI.toFloat())
            val p = rotX(rotY(P3(r * cos(lon), y, r * sin(lon)), phase), 0.42f)
            val o = proj(p, cx, cy, scale)
            if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
        }
        drawPath(path, accent.copy(alpha = if (latIdx == 0) 0.72f else 0.34f), style = Stroke(width = if (latIdx == 0) 2.1f else 1.2f))
    }
    for (lonIdx in 0..3) {
        val lon = lonIdx * (PI.toFloat() / 4f)
        val path = Path()
        for (i in 0..steps) {
            val lat = (i.toFloat() / steps) * (2f * PI.toFloat())
            val p = rotX(rotY(P3(cos(lat) * cos(lon), sin(lat), cos(lat) * sin(lon)), phase), 0.42f)
            val o = proj(p, cx, cy, scale)
            if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
        }
        drawPath(path, accent.copy(alpha = 0.28f), style = Stroke(width = 1.2f))
    }
    // Satélite en órbita inclinada
    val sat = rotX(rotY(P3(1.38f * cos(phase * 1.8f), 0.15f * sin(phase * 2f), 1.38f * sin(phase * 1.8f)), 0.6f), 0.55f)
    val satO = proj(sat, cx, cy, scale)
    drawCircle(bright.copy(alpha = 0.25f), radius = 12f * pulse, center = satO)
    drawCircle(bright, radius = 4.5f, center = satO)
    // Núcleo central
    drawCircle(bright.copy(alpha = 0.18f * pulse), radius = scale * 0.42f, center = Offset(cx, cy))
    drawCircle(bright, radius = 5f, center = Offset(cx, cy))
}

private fun DrawScope.drawEnergyReactor3D(
    cx: Float, cy: Float, scale: Float, phase: Float, pulse: Float, accent: Color, bright: Color
) {
    // 3 anillos concéntricos girando en ejes distintos
    val segs = 32
    val radii = listOf(1.18f, 0.88f, 0.56f)
    val tilts = listOf(0.55f to phase, -0.75f to -phase * 1.4f, 0.35f to phase * 2.1f)
    radii.forEachIndexed { idx, r ->
        val (tx, ry) = tilts[idx]
        val path = Path()
        for (i in 0..segs) {
            val a = (i.toFloat() / segs) * (2f * PI.toFloat())
            val p = rotX(rotY(P3(cos(a) * r, sin(a) * r, 0f), ry), tx)
            val o = proj(p, cx, cy, scale)
            if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
        }
        drawPath(
            path,
            if (idx == 0) accent.copy(alpha = 0.72f) else bright.copy(alpha = 0.82f),
            style = Stroke(width = if (idx == 2) 3.2f else 2.2f, cap = StrokeCap.Round)
        )
    }
    // Pulsos radiales
    for (i in 0 until 8) {
        val a = phase * 0.8f + i * (PI.toFloat() / 4f)
        val p1 = proj(rotX(rotY(P3(cos(a) * 0.6f, sin(a) * 0.6f, 0f), phase * 0.5f), 0.3f), cx, cy, scale)
        val p2 = proj(rotX(rotY(P3(cos(a) * 1.25f, sin(a) * 1.25f, 0f), phase * 0.5f), 0.3f), cx, cy, scale)
        drawLine(bright.copy(alpha = 0.5f * pulse), p1, p2, strokeWidth = 2f)
    }
    drawCircle(
        Brush.radialGradient(listOf(Color.White, bright, accent.copy(alpha = 0.1f)), Offset(cx, cy), scale * 0.55f),
        radius = scale * 0.45f * pulse,
        center = Offset(cx, cy)
    )
}

private fun DrawScope.drawShieldOcta3D(
    cx: Float, cy: Float, scale: Float, phase: Float, pulse: Float, accent: Color, bright: Color
) {
    val verts = listOf(
        P3(0f, -1.15f, 0f),
        P3(0.95f, 0f, 0f),
        P3(0f, 0f, 0.95f),
        P3(-0.95f, 0f, 0f),
        P3(0f, 0f, -0.95f),
        P3(0f, 1.15f, 0f)
    ).map { proj(rotX(rotY(it, phase), 0.38f), cx, cy, scale) }

    val edges = listOf(
        0 to 1, 0 to 2, 0 to 3, 0 to 4,
        5 to 1, 5 to 2, 5 to 3, 5 to 4,
        1 to 2, 2 to 3, 3 to 4, 4 to 1
    )
    edges.forEach { (a, b) ->
        drawLine(accent.copy(alpha = 0.72f), verts[a], verts[b], strokeWidth = 2.4f, cap = StrokeCap.Round)
    }
    verts.forEach { v ->
        drawCircle(bright.copy(alpha = 0.25f), radius = 8f * pulse, center = v)
        drawCircle(bright, radius = 3.2f, center = v)
    }
    // Anillo orbital de escaneo
    val scanY = sin(phase * 1.5f) * 0.75f
    val r = (1.1f - kotlin.math.abs(scanY) * 0.55f)
    val ring = Path()
    for (i in 0..24) {
        val a = (i.toFloat() / 24f) * (2f * PI.toFloat())
        val o = proj(rotX(rotY(P3(cos(a) * r, scanY, sin(a) * r), phase), 0.38f), cx, cy, scale)
        if (i == 0) ring.moveTo(o.x, o.y) else ring.lineTo(o.x, o.y)
    }
    drawPath(ring, bright.copy(alpha = 0.9f), style = Stroke(width = 2f))
}

private fun DrawScope.drawCodeCube3D(
    cx: Float, cy: Float, scale: Float, phase: Float, pulse: Float, accent: Color, bright: Color
) {
    val s = 0.76f
    val corners = listOf(
        P3(-s, -s, -s), P3(s, -s, -s), P3(s, s, -s), P3(-s, s, -s),
        P3(-s, -s, s), P3(s, -s, s), P3(s, s, s), P3(-s, s, s)
    )
    val inner = corners.map { P3(it.x * 0.52f, it.y * 0.52f, it.z * 0.52f) }
    val pOut = corners.map { proj(rotX(rotY(it, phase), 0.45f), cx, cy, scale) }
    val pIn = inner.map { proj(rotX(rotY(it, -phase * 1.5f), 0.35f), cx, cy, scale) }
    val edges = listOf(
        0 to 1, 1 to 2, 2 to 3, 3 to 0,
        4 to 5, 5 to 6, 6 to 7, 7 to 4,
        0 to 4, 1 to 5, 2 to 6, 3 to 7
    )
    edges.forEach { (a, b) ->
        drawLine(accent.copy(alpha = 0.65f), pOut[a], pOut[b], strokeWidth = 2.0f)
        drawLine(bright.copy(alpha = 0.8f), pIn[a], pIn[b], strokeWidth = 1.6f)
    }
    for (i in 0 until 8) {
        drawLine(accent.copy(alpha = 0.25f * pulse), pOut[i], pIn[i], strokeWidth = 1.1f)
        drawCircle(bright, radius = 2.8f, center = pOut[i])
    }
}

private fun DrawScope.drawCommsWave3D(
    cx: Float, cy: Float, scale: Float, phase: Float, pulse: Float, accent: Color, bright: Color
) {
    // 5 planos de ondas armónicas en perspectiva
    for (row in -2..2) {
        val z = row * 0.36f
        val path = Path()
        for (i in 0..26) {
            val t = i.toFloat() / 26f
            val x = (t - 0.5f) * 3.1f
            val y = sin(t * 9f - phase * 2.4f + row * 0.7f) * 0.32f + row * 0.14f
            val o = proj(rotX(P3(x, y, z), 0.32f), cx, cy, scale)
            if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
        }
        val alpha = 0.85f - kotlin.math.abs(row) * 0.18f
        drawPath(path, (if (row == 0) bright else accent).copy(alpha = alpha), style = Stroke(width = if (row == 0) 2.8f else 1.8f, cap = StrokeCap.Round))
    }
    // Anillos de transmisión expandiéndose
    val ringR = 0.35f + ((phase / (2f * PI.toFloat())) * 1.15f)
    drawCircle(
        color = bright.copy(alpha = (1f - (ringR - 0.35f) / 1.15f).coerceIn(0f, 0.7f)),
        radius = scale * ringR,
        center = Offset(cx, cy),
        style = Stroke(width = 1.8f)
    )
    drawCircle(bright.copy(alpha = pulse), radius = 5f, center = Offset(cx, cy))
}

private fun DrawScope.drawChronoGyro3D(
    cx: Float, cy: Float, scale: Float, phase: Float, pulse: Float, accent: Color, bright: Color
) {
    val segs = 36
    // Aro exterior calibrado con marcas de reloj en 3D
    for (i in 0 until 12) {
        val a = (i.toFloat() / 12f) * (2f * PI.toFloat())
        val p1 = proj(rotX(rotY(P3(cos(a) * 1.02f, sin(a) * 1.02f, 0f), 0.25f * sin(phase)), 0.35f), cx, cy, scale)
        val p2 = proj(rotX(rotY(P3(cos(a) * 1.2f, sin(a) * 1.2f, 0f), 0.25f * sin(phase)), 0.35f), cx, cy, scale)
        drawLine(bright.copy(alpha = if (i % 3 == 0) 0.95f else 0.45f), p1, p2, strokeWidth = if (i % 3 == 0) 3f else 1.5f)
    }
    // 2 giroscopios rotando
    listOf(phase to 0.55f, -phase * 1.5f to -0.65f).forEachIndexed { idx, (ry, rx) ->
        val path = Path()
        val r = if (idx == 0) 1.0f else 0.68f
        for (i in 0..segs) {
            val a = (i.toFloat() / segs) * (2f * PI.toFloat())
            val o = proj(rotX(rotY(P3(cos(a) * r, sin(a) * r, 0f), ry), rx), cx, cy, scale)
            if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
        }
        drawPath(path, (if (idx == 0) accent else bright).copy(alpha = 0.8f), style = Stroke(width = 2.2f))
    }
    // Aguja 3D luminosa
    val hand = proj(rotX(rotY(P3(cos(-phase) * 0.78f, sin(-phase) * 0.78f, 0f), 0.25f * sin(phase)), 0.35f), cx, cy, scale)
    drawLine(bright, Offset(cx, cy), hand, strokeWidth = 2.8f, cap = StrokeCap.Round)
    drawCircle(bright.copy(alpha = 0.3f * pulse), radius = 10f, center = Offset(cx, cy))
    drawCircle(Color.White, radius = 4f, center = Offset(cx, cy))
}

private fun DrawScope.drawNeuralMesh3D(
    cx: Float, cy: Float, scale: Float, phase: Float, userPitch: Float, pulse: Float, accent: Color, bright: Color
) {
    // Constelación neuronal 3D (esfera Fibonacci de nodos conectados)
    val count = 18
    val golden = 2.3999632f
    val nodes = List(count) { i ->
        val y = 1f - (i.toFloat() / (count - 1)) * 2f
        val r = kotlin.math.sqrt((1f - y * y).coerceAtLeast(0f))
        val theta = golden * i
        val raw = P3(cos(theta) * r * 1.05f, y * 1.05f, sin(theta) * r * 1.05f)
        proj(rotX(rotY(raw, phase), 0.32f + userPitch), cx, cy, scale)
    }
    for (i in 0 until count) {
        val next = (i + 1) % count
        val skip = (i + 4) % count
        drawLine(accent.copy(alpha = 0.34f), nodes[i], nodes[next], strokeWidth = 1.4f)
        drawLine(bright.copy(alpha = 0.24f * pulse), nodes[i], nodes[skip], strokeWidth = 1.0f)
    }
    nodes.forEachIndexed { idx, p ->
        val hot = (idx % 3 == 0)
        drawCircle((if (hot) bright else accent).copy(alpha = 0.24f * pulse), radius = if (hot) 9f else 6f, center = p)
        drawCircle(if (hot) Color.White else bright, radius = if (hot) 3.4f else 2.2f, center = p)
    }
    drawCircle(
        Brush.radialGradient(listOf(Color.White.copy(alpha = 0.8f), bright.copy(alpha = 0.4f), Color.Transparent), Offset(cx, cy), scale * 0.5f),
        radius = scale * 0.48f * pulse,
        center = Offset(cx, cy)
    )
}
