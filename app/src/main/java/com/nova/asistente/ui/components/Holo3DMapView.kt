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
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nova.asistente.core.LocationHelper
import com.nova.asistente.data.RouteData
import com.nova.asistente.ui.theme.ArcCyan
import com.nova.asistente.ui.theme.ArcIce
import com.nova.asistente.ui.theme.GoldInk
import com.nova.asistente.ui.theme.HairlineCool
import com.nova.asistente.ui.theme.ReactorGold
import com.nova.asistente.ui.theme.ReactorGoldBright
import com.nova.asistente.ui.theme.SignalMint
import com.nova.asistente.ui.theme.SignalMintBright
import com.nova.asistente.ui.theme.TextMuted
import com.nova.asistente.ui.theme.TextPrimary
import com.nova.asistente.ui.theme.TextSecondary
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Mapa holográfico interactivo en 3D real dentro del dashboard de Vexia:
 * - Proyección perspectiva inclinada sobre plano topográfico con brújula N/E/S/O.
 * - Arrastre táctil para rotar (yaw) e inclinar (pitch) la vista 3D libremente.
 * - Ruta real (OSRM o línea geodésica) elevada en 3D desde tu ubicación GPS hasta el destino.
 * - Paquete energético animado recorriendo el trazado + balizas luminosas verticales.
 */
@Composable
fun Holo3DMapView(
    route: RouteData,
    onStartNavigation: () -> Unit,
    modifier: Modifier = Modifier
) {
    var yaw by remember { mutableFloatStateOf(-0.35f) }
    var pitch by remember { mutableFloatStateOf(0.88f) }

    val inf = rememberInfiniteTransition(label = "holo_map_3d")
    val traveler by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "route_pulse"
    )
    val beaconPulse by inf.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "beacon_pulse"
    )

    // Normalizar los puntos GPS reales a coordenadas locales 3D [-1.05, 1.05]
    val normPoints = remember(route.waypoints) {
        val pts = route.waypoints
        val minLat = pts.minOf { it.lat }
        val maxLat = pts.maxOf { it.lat }
        val minLon = pts.minOf { it.lon }
        val maxLon = pts.maxOf { it.lon }
        val cLat = (minLat + maxLat) * 0.5
        val cLon = (minLon + maxLon) * 0.5
        val span = max(max(maxLat - minLat, maxLon - minLon), 0.0025)
        pts.map { p ->
            val nx = ((p.lon - cLon) / span * 1.95).toFloat()
            val nz = (-(p.lat - cLat) / span * 1.95).toFloat()
            Triple(nx, 0f, nz)
        }
    }

    // Prismas holográficos decorativos ubicados a los lados del corredor real (estilo ciudad HUD)
    val cityBeacons = remember(normPoints) {
        val list = mutableListOf<Triple<Float, Float, Float>>() // x, z, height
        val step = (normPoints.size / 6).coerceAtLeast(1)
        for (i in 0 until normPoints.size step step) {
            val pt = normPoints[i]
            val seed = ((i * 73 + 17) % 100) / 100f
            val side = if (i % 2 == 0) 1f else -1f
            list.add(Triple(pt.first + side * (0.28f + seed * 0.22f), pt.third + (seed - 0.5f) * 0.25f, 0.14f + seed * 0.34f))
        }
        list
    }

    Column(
        modifier = modifier.fillMaxWidth().testTag("holo_3d_map"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(238.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF040A16), Color(0xFF061529), Color(0xFF03070F))
                    )
                )
                .border(1.2.dp, ArcCyan.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                .pointerInput(Unit) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        yaw += drag.x * 0.008f
                        pitch = (pitch + drag.y * 0.005f).coerceIn(0.42f, 1.28f)
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width * 0.5f
                val cy = size.height * 0.58f
                val scale = size.minDimension * 0.48f
                val cosY = cos(yaw); val sinY = sin(yaw)
                val cosP = cos(pitch); val sinP = sin(pitch)

                fun project(x: Float, y: Float, z: Float): Offset {
                    val rx = x * cosY + z * sinY
                    val rz1 = -x * sinY + z * cosY
                    val ry = y * cosP - rz1 * sinP
                    val rz = y * sinP + rz1 * cosP
                    val fov = 3.8f
                    val k = fov / (fov + rz).coerceAtLeast(1.0f)
                    return Offset(cx + rx * scale * k, cy - ry * scale * k)
                }

                // 1. Rejilla topográfica 3D
                val gridExtent = 1.45f
                val gridSteps = 8
                for (i in -gridSteps..gridSteps) {
                    val v = (i.toFloat() / gridSteps) * gridExtent
                    val alpha = if (i == 0) 0.34f else 0.14f
                    drawLine(ArcCyan.copy(alpha = alpha), project(-gridExtent, 0f, v), project(gridExtent, 0f, v), strokeWidth = if (i == 0) 1.6f else 1f)
                    drawLine(ArcCyan.copy(alpha = alpha), project(v, 0f, -gridExtent), project(v, 0f, gridExtent), strokeWidth = if (i == 0) 1.6f else 1f)
                }

                // 2. Anillo radar exterior en el plano XZ
                val radarPath = Path()
                for (i in 0..40) {
                    val a = (i.toFloat() / 40f) * 6.28318f
                    val o = project(cos(a) * 1.32f, 0f, sin(a) * 1.32f)
                    if (i == 0) radarPath.moveTo(o.x, o.y) else radarPath.lineTo(o.x, o.y)
                }
                drawPath(radarPath, ArcCyan.copy(alpha = 0.25f), style = Stroke(width = 1.2f))

                // 3. Bloques/marcadores de relieve holográfico
                cityBeacons.forEach { (bx, bz, bh) ->
                    val w = 0.08f
                    val b0 = project(bx - w, 0f, bz - w)
                    val b1 = project(bx + w, 0f, bz - w)
                    val b2 = project(bx + w, 0f, bz + w)
                    val b3 = project(bx - w, 0f, bz + w)
                    val t0 = project(bx - w, bh, bz - w)
                    val t1 = project(bx + w, bh, bz - w)
                    val t2 = project(bx + w, bh, bz + w)
                    val t3 = project(bx - w, bh, bz + w)
                    val c = ArcCyan.copy(alpha = 0.28f)
                    drawLine(c, b0, t0, 1f); drawLine(c, b1, t1, 1f); drawLine(c, b2, t2, 1f); drawLine(c, b3, t3, 1f)
                    drawLine(ArcIce.copy(alpha = 0.42f), t0, t1, 1.2f)
                    drawLine(ArcIce.copy(alpha = 0.42f), t1, t2, 1.2f)
                    drawLine(ArcIce.copy(alpha = 0.42f), t2, t3, 1.2f)
                    drawLine(ArcIce.copy(alpha = 0.42f), t3, t0, 1.2f)
                }

                // 4. Sombra de la ruta en el plano del suelo + Ruta elevada 3D luminosa
                if (normPoints.size >= 2) {
                    val groundPath = Path()
                    val airPath = Path()
                    normPoints.forEachIndexed { i, p ->
                        val g = project(p.first, 0.01f, p.third)
                        val a = project(p.first, 0.14f, p.third)
                        if (i == 0) {
                            groundPath.moveTo(g.x, g.y)
                            airPath.moveTo(a.x, a.y)
                        } else {
                            groundPath.lineTo(g.x, g.y)
                            airPath.lineTo(a.x, a.y)
                        }
                    }
                    drawPath(groundPath, ArcCyan.copy(alpha = 0.28f), style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(airPath, ArcCyan.copy(alpha = 0.42f), style = Stroke(width = 9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(
                        airPath,
                        Brush.linearGradient(listOf(SignalMintBright, ArcIce, ReactorGoldBright)),
                        style = Stroke(width = 3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )

                    // Paquete de energía viajando por la ruta real
                    val fIdx = traveler * (normPoints.size - 1)
                    val i0 = fIdx.toInt().coerceIn(0, normPoints.size - 1)
                    val i1 = (i0 + 1).coerceIn(0, normPoints.size - 1)
                    val frac = fIdx - i0
                    val px = normPoints[i0].first + (normPoints[i1].first - normPoints[i0].first) * frac
                    val pz = normPoints[i0].third + (normPoints[i1].third - normPoints[i0].third) * frac
                    val pulsePt = project(px, 0.16f, pz)
                    drawCircle(Color.White.copy(alpha = 0.35f), radius = 14f, center = pulsePt)
                    drawCircle(ArcIce, radius = 6f, center = pulsePt)
                    drawCircle(Color.White, radius = 2.8f, center = pulsePt)
                }

                // 5. Baliza Origen ("TÚ" - GPS Real)
                val start = normPoints.first()
                val sBase = project(start.first, 0f, start.third)
                val sTop = project(start.first, 0.56f, start.third)
                drawCircle(SignalMint.copy(alpha = 0.35f * beaconPulse), radius = 18f * beaconPulse, center = sBase, style = Stroke(width = 2.2f))
                drawLine(Brush.verticalGradient(listOf(SignalMintBright, SignalMint.copy(alpha = 0.1f))), sBase, sTop, strokeWidth = 3f)
                drawCircle(SignalMintBright, radius = 6f, center = sTop)
                drawCircle(Color.White, radius = 2.5f, center = sTop)

                // 6. Baliza Destino (Octaedro rotativo + haz vertical)
                val end = normPoints.last()
                val eBase = project(end.first, 0f, end.third)
                val eTop = project(end.first, 0.72f, end.third)
                drawCircle(ReactorGold.copy(alpha = 0.4f * beaconPulse), radius = 22f * beaconPulse, center = eBase, style = Stroke(width = 2.4f))
                drawLine(Brush.verticalGradient(listOf(ReactorGoldBright, ReactorGold.copy(alpha = 0.12f))), eBase, eTop, strokeWidth = 3.2f)
                val diamond = Path().apply {
                    moveTo(eTop.x, eTop.y - 11f)
                    lineTo(eTop.x + 8f, eTop.y)
                    lineTo(eTop.x, eTop.y + 11f)
                    lineTo(eTop.x - 8f, eTop.y)
                    close()
                }
                drawPath(diamond, ReactorGoldBright)
                drawPath(diamond, Color.White.copy(alpha = 0.8f), style = Stroke(width = 1.4f))
            }

            // Etiquetas HUD sobre el mapa 3D
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (route.isRoadRoute) "RUTA VIAL 3D · OSRM" else "VECTOR GPS 3D · DIRECTO",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 8.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    ),
                    color = ArcIce,
                    letterSpacing = 1.4.sp
                )
                Text(
                    text = "RUMBO ${LocationHelper.compassLabel(route.bearingDeg)}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 8.sp,
                        fontFamily = FontFamily.Monospace
                    ),
                    color = ReactorGoldBright
                )
            }

            // Leyenda inferior
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(Color(0x9902060D))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "● TÚ  →  ◆ ${route.destinationLabel.take(26)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, fontFamily = FontFamily.Monospace),
                    color = TextSecondary,
                    maxLines = 1
                )
                Text(
                    text = "Arrastra para rotar",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp),
                    color = TextMuted
                )
            }
        }

        // Métricas reales + Botones de acción
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GeoStatBox(
                label = "DISTANCIA",
                value = if (route.distanceKm >= 1.0) String.format(Locale.US, "%.1f km", route.distanceKm)
                else "${(route.distanceKm * 1000).toInt()} m",
                color = ArcIce,
                modifier = Modifier.weight(1f)
            )
            GeoStatBox(
                label = "TIEMPO EST.",
                value = "${route.durationMin.toInt()} min",
                color = ReactorGoldBright,
                modifier = Modifier.weight(1f)
            )
            GeoStatBox(
                label = "GPS REAL",
                value = if (route.origin.accuracyM > 0f) "±${route.origin.accuracyM.toInt()} m" else "OK",
                color = SignalMintBright,
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1.4f)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Brush.linearGradient(listOf(ReactorGoldBright, ReactorGold)))
                    .clickable(onClick = onStartNavigation)
                    .padding(vertical = 12.dp, horizontal = 14.dp)
                    .testTag("btn_start_navigation"),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Navigation, contentDescription = "Iniciar ruta", tint = GoldInk, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "INICIAR RUTA GPS",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = GoldInk,
                        letterSpacing = 1.1.sp
                    )
                }
            }
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x1838BDF8))
                    .border(1.dp, HairlineCool, RoundedCornerShape(10.dp))
                    .clickable {
                        yaw = -0.35f
                        pitch = 0.88f
                    }
                    .padding(vertical = 12.dp, horizontal = 14.dp)
                    .testTag("btn_reset_map_3d"),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.MyLocation, contentDescription = "Centrar vista 3D", tint = ArcIce, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun GeoStatBox(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(Color(0x88060D18))
            .border(1.dp, color.copy(alpha = 0.28f), RoundedCornerShape(9.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp, fontFamily = FontFamily.Monospace),
            color = TextMuted,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold),
            color = TextPrimary,
            maxLines = 1
        )
    }
}
