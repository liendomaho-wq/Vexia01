package com.nova.asistente.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nova.asistente.data.OrbPhase
import com.nova.asistente.ui.theme.ArcCyan
import com.nova.asistente.ui.theme.ArcIce
import com.nova.asistente.ui.theme.ArcPlasma
import com.nova.asistente.ui.theme.ReactorGold
import com.nova.asistente.ui.theme.ReactorGoldBright
import com.nova.asistente.ui.theme.SignalMint
import com.nova.asistente.ui.theme.SignalRose
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private data class OrbitalDust(
    val angle: Float,
    val radiusMul: Float,
    val sizePx: Float,
    val speed: Float,
    val alpha: Float,
    val ringIndex: Int, // 0 = tilted gold ring A, 1 = tilted gold ring B
    val zOffset: Float
)

private data class HaloNode(
    val baseAngle: Float,
    val distMul: Float,
    val sizePx: Float,
    val speed: Float,
    val isGold: Boolean,
    val isWhite: Boolean,
    val phase: Float
)

/**
 * Núcleo visual rediseñado fiel a la identidad de Vexia:
 * - Núcleo de plasma azul eléctrico incandescente con filamentos/relámpagos animados
 * - Esfera energética exterior translúcida en oro ámbar luminoso
 * - Dos anillos orbitales inclinados de polvo estelar dorado (al frente y detrás del núcleo)
 * - Nodos flotantes dorados y cian en el espacio intermedio
 * - Aros calibradores HUD cian segmentados, escuadras doradas gruesas y ticks de brújula
 * - Reactivo al audio real, arrastrar para girar anillos y tocar para onda expansiva
 */
@Composable
fun ReactiveOrb(
    phase: OrbPhase,
    rmsLevel: Float,
    size: Dp,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isMini = size <= 96.dp

    val plasmaCore by animateColorAsState(
        targetValue = when (phase) {
            OrbPhase.LISTENING -> SignalMint
            OrbPhase.SPEAKING -> ArcCyan
            OrbPhase.THINKING -> ArcIce
            OrbPhase.ACTION -> ArcCyan
            OrbPhase.IDLE -> ArcCyan
        },
        animationSpec = tween(380),
        label = "plasma_core"
    )
    val plasmaMid by animateColorAsState(
        targetValue = when (phase) {
            OrbPhase.LISTENING -> ArcCyan
            OrbPhase.SPEAKING -> ArcPlasma
            OrbPhase.THINKING -> ArcPlasma
            OrbPhase.ACTION -> ArcPlasma
            OrbPhase.IDLE -> ArcPlasma
        },
        animationSpec = tween(380),
        label = "plasma_mid"
    )
    val shellGold by animateColorAsState(
        targetValue = when (phase) {
            OrbPhase.SPEAKING -> ReactorGoldBright
            OrbPhase.LISTENING -> ReactorGold
            OrbPhase.ACTION -> ReactorGoldBright
            else -> ReactorGold
        },
        animationSpec = tween(380),
        label = "shell_gold"
    )

    // Partículas de los anillos inclinados dorados (Saturno de energía)
    val orbitalDust = remember(isMini) {
        val rng = Random(8412)
        val count = if (isMini) 34 else 148
        List(count) { i ->
            val ringIdx = if (i % 3 == 0) 1 else 0
            val rMul = if (ringIdx == 0) 0.96f + rng.nextFloat() * 0.14f else 0.78f + rng.nextFloat() * 0.12f
            OrbitalDust(
                angle = rng.nextFloat() * (2f * PI).toFloat(),
                radiusMul = rMul,
                sizePx = (if (isMini) 1.0f else 1.2f) + rng.nextFloat() * (if (isMini) 1.3f else 2.8f),
                speed = (if (ringIdx == 0) 0.34f else -0.24f) + (rng.nextFloat() - 0.5f) * 0.08f,
                alpha = 0.38f + rng.nextFloat() * 0.58f,
                ringIndex = ringIdx,
                zOffset = (rng.nextFloat() - 0.5f) * 0.05f
            )
        }
    }

    // Puntos luminosos flotantes entre la esfera dorada y el caliper HUD
    val haloNodes = remember(isMini) {
        val rng = Random(5129)
        val count = if (isMini) 10 else 44
        List(count) { i ->
            HaloNode(
                baseAngle = rng.nextFloat() * (2f * PI).toFloat(),
                distMul = 0.50f + rng.nextFloat() * 0.30f,
                sizePx = (if (isMini) 1.4f else 2.0f) + rng.nextFloat() * (if (isMini) 1.4f else 4.2f),
                speed = (0.09f + rng.nextFloat() * 0.14f) * (if (i % 2 == 0) 1f else -1f),
                isGold = i % 3 != 0,
                isWhite = i % 9 == 0,
                phase = rng.nextFloat() * 6.28f
            )
        }
    }

    var time by remember { mutableFloatStateOf(0f) }
    var tiltAngle by remember { mutableFloatStateOf(-0.29f) } // ~ -16.6 grados como la referencia
    var userYaw by remember { mutableFloatStateOf(0f) }
    var velYaw by remember { mutableFloatStateOf(0f) }
    val ripples = remember { mutableStateListOf<Float>() }

    LaunchedEffect(phase) {
        var prev = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val dt = ((now - prev) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
            prev = now
            val speedMul = when (phase) {
                OrbPhase.THINKING -> 2.1f
                OrbPhase.SPEAKING -> 1.65f
                OrbPhase.LISTENING -> 1.35f
                OrbPhase.ACTION -> 1.45f
                OrbPhase.IDLE -> 1.0f
            }
            time += dt * speedMul
            userYaw += velYaw * dt
            velYaw *= 0.94f
            if (kotlin.math.abs(velYaw) < 0.003f) velYaw = 0f

            var i = ripples.lastIndex
            while (i >= 0) {
                ripples[i] += dt * 1.55f
                if (ripples[i] > 1.3f) ripples.removeAt(i)
                i--
            }
        }
    }

    var lastTapMs by remember { mutableLongStateOf(0L) }
    var lastDragEndMs by remember { mutableLongStateOf(0L) }

    val interactionMod = if (onClick != null) {
        modifier
            .size(size)
            .testTag("orb_button")
            .semantics {
                contentDescription = "Núcleo interactivo de Vexia"
                role = Role.Button
            }
            .pointerInput(isMini) {
                detectTapGestures(
                    onTap = {
                        val now = System.currentTimeMillis()
                        if (now - lastTapMs < 500L || now - lastDragEndMs < 350L) return@detectTapGestures
                        lastTapMs = now
                        if (ripples.size < 4) ripples.add(0f)
                        onClick()
                    }
                )
            }
            .let { m ->
                if (!isMini) {
                    m.pointerInput(Unit) {
                        detectDragGestures(
                            onDragEnd = { lastDragEndMs = System.currentTimeMillis() },
                            onDragCancel = { lastDragEndMs = System.currentTimeMillis() }
                        ) { change, drag ->
                            lastDragEndMs = System.currentTimeMillis()
                            change.consume()
                            velYaw += drag.x * 0.012f
                            userYaw += drag.x * 0.005f
                            tiltAngle = (tiltAngle + drag.y * 0.003f).coerceIn(-0.62f, 0.35f)
                        }
                    }
                } else m
            }
    } else {
        modifier.size(size)
    }

    Box(modifier = interactionMod, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = this.size.width / 2f
            val cy = this.size.height / 2f
            val baseR = this.size.minDimension * 0.44f
            val activeAudio = phase == OrbPhase.LISTENING || phase == OrbPhase.SPEAKING
            val rmsBoost = 1f + rmsLevel.coerceIn(0f, 1f) * (if (activeAudio) 0.18f else 0.06f)
            val breath = 1f + sin(time * (if (activeAudio) 4.2f else 1.7f)) * 0.032f

            val shellR = baseR * 0.43f * breath * rmsBoost
            val plasmaR = shellR * 0.72f
            val hudRingR = baseR * 0.80f
            val tickRingR = baseR * 0.90f

            // 0. Ejes de mira muy finos (crosshair de referencia)
            if (!isMini) {
                drawLine(
                    color = ArcCyan.copy(alpha = 0.09f),
                    start = Offset(cx, 0f),
                    end = Offset(cx, this.size.height),
                    strokeWidth = 1f
                )
                drawLine(
                    color = ArcCyan.copy(alpha = 0.09f),
                    start = Offset(0f, cy),
                    end = Offset(this.size.width, cy),
                    strokeWidth = 1f
                )
            }

            // 1. Halo atmosférico cósmico dual (oro cálido diagonal + azul plasma central)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        plasmaCore.copy(alpha = 0.28f),
                        shellGold.copy(alpha = 0.16f),
                        plasmaMid.copy(alpha = 0.06f),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy),
                    radius = baseR * 1.18f
                ),
                radius = baseR * 1.18f,
                center = Offset(cx, cy)
            )

            // 2. Mitad TRASERA de los anillos orbitales inclinados de polvo dorado
            drawTiltedGoldRings(
                cx = cx,
                cy = cy,
                baseR = baseR * breath,
                tilt = tiltAngle,
                time = time,
                userYaw = userYaw,
                dust = orbitalDust,
                frontHalf = false,
                gold = shellGold,
                goldBright = ReactorGoldBright,
                isMini = isMini
            )

            // 3. Anillos calibradores HUD exteriores (cian segmentado + brackets dorados gruesos + ticks)
            val rotSlow = (time * 9f + userYaw * 24f) % 360f
            val rotRev = (-time * 6.5f - userYaw * 18f) % 360f

            // Arco principal cian fino continuo tenue
            drawCircle(
                color = plasmaCore.copy(alpha = 0.26f),
                radius = hudRingR * 0.96f,
                center = Offset(cx, cy),
                style = Stroke(width = (baseR * 0.008f).coerceAtLeast(1f))
            )

            // Arco cian luminoso principal (segmentado estilo mira de precisión)
            val hudTL = Offset(cx - hudRingR, cy - hudRingR)
            val hudSz = Size(hudRingR * 2f, hudRingR * 2f)
            val segW = (baseR * 0.022f).coerceAtLeast(1.6f)
            for (s in 0 until 4) {
                drawArc(
                    color = plasmaCore.copy(alpha = if (s % 2 == 0) 0.86f else 0.56f),
                    startAngle = rotSlow * 0.35f + s * 90f - 28f,
                    sweepAngle = if (s % 2 == 0) 68f else 54f,
                    useCenter = false,
                    topLeft = hudTL,
                    size = hudSz,
                    style = Stroke(width = segW, cap = StrokeCap.Butt)
                )
            }

            // Brackets dorados gruesos en cuadrantes exteriores (idénticos a la referencia)
            val bracketR = hudRingR * 1.04f
            val bracketTL = Offset(cx - bracketR, cy - bracketR)
            val bracketSz = Size(bracketR * 2f, bracketR * 2f)
            val bracketStroke = (baseR * 0.032f).coerceAtLeast(2.2f)
            val bracketStarts = floatArrayOf(118f, 302f, 20f)
            val bracketSweeps = floatArrayOf(46f, 44f, 28f)
            for (k in bracketStarts.indices) {
                drawArc(
                    color = shellGold.copy(alpha = 0.92f),
                    startAngle = bracketStarts[k] + rotRev * 0.18f,
                    sweepAngle = bracketSweeps[k],
                    useCenter = false,
                    topLeft = bracketTL,
                    size = bracketSz,
                    style = Stroke(width = bracketStroke, cap = StrokeCap.Butt)
                )
            }

            // Ticks de brújula cian alrededor del anillo exterior
            if (!isMini) {
                val tickCount = 60
                for (i in 0 until tickCount) {
                    val ang = (i * (360f / tickCount) + rotSlow * 0.2f) * PI / 180.0
                    val major = i % 5 == 0
                    val tLen = if (major) baseR * 0.056f else baseR * 0.028f
                    val r0 = tickRingR - tLen * 0.35f
                    val r1 = tickRingR + tLen * 0.65f
                    val col = if (i % 15 == 0) ReactorGoldBright else plasmaCore
                    drawLine(
                        color = col.copy(alpha = if (major) 0.72f else 0.30f),
                        start = Offset(cx + cos(ang).toFloat() * r0, cy + sin(ang).toFloat() * r0),
                        end = Offset(cx + cos(ang).toFloat() * r1, cy + sin(ang).toFloat() * r1),
                        strokeWidth = if (major) 2.1f else 1.1f
                    )
                }

                // Arcos exteriores muy finos flotantes
                val outerArcR = baseR * 1.01f
                val outerTL = Offset(cx - outerArcR, cy - outerArcR)
                val outerSz = Size(outerArcR * 2f, outerArcR * 2f)
                for (s in 0 until 6) {
                    drawArc(
                        color = plasmaCore.copy(alpha = 0.34f),
                        startAngle = rotRev * 0.4f + s * 60f,
                        sweepAngle = 24f,
                        useCenter = false,
                        topLeft = outerTL,
                        size = outerSz,
                        style = Stroke(width = 1.4f, cap = StrokeCap.Round)
                    )
                }
            }

            // 4. Puntos luminosos dorados/cian suspendidos entre esfera y anillo HUD
            haloNodes.forEach { node ->
                val a = node.baseAngle + time * node.speed + userYaw * 0.6f
                val wobble = sin(time * 2.1f + node.phase) * 0.025f
                val dist = baseR * (node.distMul + wobble)
                val px = cx + cos(a) * dist
                val py = cy + sin(a) * dist
                val twinkle = 0.65f + 0.35f * sin(time * 3.4f + node.phase)
                val col = when {
                    node.isWhite -> Color.White
                    node.isGold -> if (node.phase > 3.14f) ReactorGoldBright else shellGold
                    else -> plasmaCore
                }
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(col.copy(alpha = 0.52f * twinkle), Color.Transparent),
                        center = Offset(px, py),
                        radius = node.sizePx * 2.2f
                    ),
                    radius = node.sizePx * 2.2f,
                    center = Offset(px, py)
                )
                drawCircle(
                    color = col.copy(alpha = 0.94f * twinkle),
                    radius = node.sizePx * 0.72f,
                    center = Offset(px, py)
                )
            }

            // 5. Esfera energética exterior translúcida DORADA
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        shellGold.copy(alpha = 0.14f),
                        shellGold.copy(alpha = 0.34f),
                        ReactorGoldBright.copy(alpha = 0.52f),
                        shellGold.copy(alpha = 0.18f),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy),
                    radius = shellR * 1.18f
                ),
                radius = shellR * 1.18f,
                center = Offset(cx, cy)
            )
            // Halo Fresnel dorado bordeado
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.Transparent,
                        shellGold.copy(alpha = 0.42f),
                        ReactorGoldBright.copy(alpha = 0.88f)
                    ),
                    center = Offset(cx, cy),
                    radius = shellR
                ),
                radius = shellR,
                center = Offset(cx, cy)
            )
            drawCircle(
                color = ReactorGoldBright.copy(alpha = 0.78f),
                radius = shellR,
                center = Offset(cx, cy),
                style = Stroke(width = (baseR * 0.018f).coerceAtLeast(1.4f))
            )

            // 6. Núcleo interior de PLASMA AZUL ELÉCTRICO con filamentos/relámpagos
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White,
                        ArcIce,
                        plasmaCore.copy(alpha = 0.94f),
                        plasmaMid.copy(alpha = 0.78f),
                        plasmaMid.copy(alpha = 0.25f),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy),
                    radius = plasmaR * 1.24f
                ),
                radius = plasmaR * 1.24f,
                center = Offset(cx, cy)
            )

            // Borde del núcleo azul eléctrico
            drawCircle(
                color = ArcIce.copy(alpha = 0.72f),
                radius = plasmaR,
                center = Offset(cx, cy),
                style = Stroke(width = (baseR * 0.013f).coerceAtLeast(1.1f))
            )

            // Filamentos de relámpago animados dentro de la esfera de plasma
            val boltCount = if (isMini) 6 else 14
            val jitterBoost = if (activeAudio) (1.25f + rmsLevel * 1.3f) else 1.0f
            for (b in 0 until boltCount) {
                val seedAng = b * (2f * PI.toFloat() / boltCount) + sin(time * 0.9f + b * 1.3f) * 0.22f
                val path = Path()
                path.moveTo(cx, cy)
                val segs = if (isMini) 3 else 5
                for (s in 1..segs) {
                    val frac = s / segs.toFloat()
                    val r = plasmaR * frac * 0.98f
                    val wobble = sin(time * (7.5f + b * 0.6f) + s * 2.9f + b * 1.7f) * 0.24f * jitterBoost * (1f - frac * 0.3f)
                    val a = seedAng + wobble
                    path.lineTo(cx + cos(a) * r, cy + sin(a) * r)
                }
                drawPath(
                    path = path,
                    color = if (b % 3 == 0) Color.White.copy(alpha = 0.88f) else ArcIce.copy(alpha = 0.64f),
                    style = Stroke(
                        width = if (b % 3 == 0) (baseR * 0.012f).coerceAtLeast(1.0f) else (baseR * 0.008f).coerceAtLeast(0.8f),
                        cap = StrokeCap.Round
                    )
                )
            }

            // Punto incandescente central (core flare)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White, ArcIce.copy(alpha = 0.85f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = plasmaR * 0.42f
                ),
                radius = plasmaR * 0.42f,
                center = Offset(cx, cy)
            )

            // 7. Mitad DELANTERA de los anillos orbitales inclinados dorados (cruza por delante de la esfera)
            drawTiltedGoldRings(
                cx = cx,
                cy = cy,
                baseR = baseR * breath,
                tilt = tiltAngle,
                time = time,
                userYaw = userYaw,
                dust = orbitalDust,
                frontHalf = true,
                gold = shellGold,
                goldBright = ReactorGoldBright,
                isMini = isMini
            )

            // 8. Arco indicador animado cuando habla o piensa
            if (phase == OrbPhase.THINKING || phase == OrbPhase.SPEAKING || phase == OrbPhase.LISTENING) {
                val indR = hudRingR * 1.09f
                val indTL = Offset(cx - indR, cy - indR)
                val indSz = Size(indR * 2f, indR * 2f)
                val indColor = when (phase) {
                    OrbPhase.LISTENING -> SignalMint
                    OrbPhase.SPEAKING -> ReactorGoldBright
                    else -> ArcIce
                }
                drawArc(
                    color = indColor.copy(alpha = 0.90f),
                    startAngle = (time * 95f) % 360f,
                    sweepAngle = 72f,
                    useCenter = false,
                    topLeft = indTL,
                    size = indSz,
                    style = Stroke(width = (baseR * 0.022f).coerceAtLeast(1.8f), cap = StrokeCap.Round)
                )
            }

            // 9. Ondas expansivas al tocar
            ripples.forEach { prog ->
                val rr = shellR + prog * baseR * 0.72f
                val a = (1f - prog / 1.3f).coerceIn(0f, 1f) * 0.75f
                drawCircle(
                    color = (if (prog < 0.5f) ReactorGoldBright else plasmaCore).copy(alpha = a),
                    radius = rr,
                    center = Offset(cx, cy),
                    style = Stroke(width = (3.0f * (1f - prog * 0.65f)).coerceAtLeast(1f))
                )
            }
        }
    }
}

private fun DrawScope.drawTiltedGoldRings(
    cx: Float,
    cy: Float,
    baseR: Float,
    tilt: Float,
    time: Float,
    userYaw: Float,
    dust: List<OrbitalDust>,
    frontHalf: Boolean,
    gold: Color,
    goldBright: Color,
    isMini: Boolean
) {
    val cosT = cos(tilt)
    val sinT = sin(tilt)

    // Líneas elípticas finas doradas (anillos de energía principales)
    val radii = if (isMini) floatArrayOf(0.96f) else floatArrayOf(0.84f, 1.02f)
    val squash = if (isMini) floatArrayOf(0.32f) else floatArrayOf(0.28f, 0.30f)

    for (rIdx in radii.indices) {
        val rx = baseR * radii[rIdx]
        val ry = baseR * radii[rIdx] * squash[rIdx]
        val steps = if (isMini) 24 else 48
        val startIdx = if (frontHalf) 0 else steps
        val endIdx = if (frontHalf) steps else steps * 2
        val ringPath = Path()
        var started = false
        for (s in startIdx..endIdx) {
            val theta = (s.toFloat() / steps.toFloat()) * PI.toFloat()
            val lx = cos(theta) * rx
            val ly = sin(theta) * ry
            val px = cx + lx * cosT - ly * sinT
            val py = cy + lx * sinT + ly * cosT
            if (!started) {
                ringPath.moveTo(px, py)
                started = true
            } else {
                ringPath.lineTo(px, py)
            }
        }
        drawPath(
            path = ringPath,
            color = (if (rIdx == 0) goldBright else gold).copy(alpha = if (frontHalf) 0.62f else 0.30f),
            style = Stroke(
                width = if (rIdx == 0) (baseR * 0.011f).coerceAtLeast(1.0f) else (baseR * 0.008f).coerceAtLeast(0.8f),
                cap = StrokeCap.Round
            )
        )
    }

    // Polvo estelar dorado y cometas a lo largo de la elipse inclinada
    dust.forEach { d ->
        val theta = d.angle + time * d.speed + userYaw * 0.8f
        val sinTh = sin(theta)
        val isFront = sinTh >= 0f
        if (isFront != frontHalf) return@forEach

        val rx = baseR * d.radiusMul
        val ry = baseR * d.radiusMul * (if (d.ringIndex == 0) 0.30f else 0.27f)
        val lx = cos(theta) * rx
        val ly = sinTh * ry + d.zOffset * baseR
        val px = cx + lx * cosT - ly * sinT
        val py = cy + lx * sinT + ly * cosT
        val depthBoost = if (frontHalf) 1.0f else 0.52f
        val twinkle = 0.72f + 0.28f * sin(time * 4.2f + d.angle * 3f)
        drawCircle(
            color = (if (d.sizePx > 3.1f) goldBright else gold).copy(alpha = (d.alpha * depthBoost * twinkle).coerceIn(0f, 0.95f)),
            radius = d.sizePx * (if (frontHalf) 1.05f else 0.78f),
            center = Offset(px, py)
        )
    }

    // Nodo cometa brillante sobre el anillo frontal
    if (frontHalf && !isMini) {
        val cAng = (time * 0.52f + userYaw) % (2f * PI.toFloat())
        if (sin(cAng) >= 0f) {
            val rx = baseR * 1.02f
            val ry = baseR * 0.30f
            val lx = cos(cAng) * rx
            val ly = sin(cAng) * ry
            val px = cx + lx * cosT - ly * sinT
            val py = cy + lx * sinT + ly * cosT
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White, goldBright.copy(alpha = 0.85f), Color.Transparent),
                    center = Offset(px, py),
                    radius = 12f
                ),
                radius = 12f,
                center = Offset(px, py)
            )
            drawCircle(color = Color.White, radius = 3.2f, center = Offset(px, py))
        }
    }
}
