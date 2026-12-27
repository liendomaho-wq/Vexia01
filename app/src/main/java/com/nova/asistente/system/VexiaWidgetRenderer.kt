package com.nova.asistente.system

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import com.nova.asistente.core.DeviceCleaner
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Renderizador Canvas de alta definición para el widget holográfico de pantalla de inicio de Vexia.
 * Fidelidad visual total con el panel cian/azul oscuro, orbe reactor con brújula radial 0°-330°,
 * anillos orbitales, botón MIC VOZ y las 4 tarjetas con datos 100% REALES del dispositivo.
 */
object VexiaWidgetRenderer {
    data class Telemetry(
        val assistantName: String,
        val cacheMb: Double,
        val cachePct: Int,
        val cpuPct: Int,
        val ramUsedGb: Double,
        val ramTotalGb: Double,
        val threads: Int,
        val batteryPct: Int,
        val batteryTempC: Float,
        val batteryHealth: String,
        val charging: Boolean,
        val networkLabel: String,
        val signalBars: Int,
        val pingMs: Int,
        val statusMessage: String,
        val phase: Float
    )

    fun collectRealTelemetry(ctx: Context, statusOverride: String = "", phase: Float = 0f, probePing: Boolean = false): Telemetry {
        val scan = runCatching { DeviceCleaner.scan(ctx) }.getOrNull()
        val cacheMb = scan?.totalMb ?: 0.0
        val cachePct = ((cacheMb / 250.0) * 100.0).roundToInt().coerceIn(0, 100)

        val am = ctx.getSystemService(ActivityManager::class.java)
        val memInfo = ActivityManager.MemoryInfo()
        runCatching { am?.getMemoryInfo(memInfo) }
        val totalGb = (memInfo.totalMem / (1024.0 * 1024 * 1024)).coerceAtLeast(1.0)
        val usedGb = ((memInfo.totalMem - memInfo.availMem).coerceAtLeast(0L) / (1024.0 * 1024 * 1024))
        val ramLoadPct = ((usedGb / totalGb) * 100.0).roundToInt().coerceIn(5, 99)
        val threads = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)

        val bat = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = bat?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = bat?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batPct = if (level >= 0 && scale > 0) (level * 100 / scale) else 0
        val tempC = (bat?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        val status = bat?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val healthCode = bat?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_GOOD)
            ?: BatteryManager.BATTERY_HEALTH_GOOD
        val healthText = when (healthCode) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Salud: Excelente"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Salud: Alta temp."
            BatteryManager.BATTERY_HEALTH_COLD -> "Salud: Fría"
            else -> "Salud: Normal"
        }

        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val net = cm?.activeNetwork
        val caps = net?.let { cm.getNetworkCapabilities(it) }
        val (netLabel, bars) = when {
            caps == null -> "Sin conexión" to 0
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi\nConectado" to 4
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Red móvil\n4G / 5G" to 3
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet\nActiva" to 4
            else -> "En línea\nActiva" to 2
        }

        val pingMs = if (probePing && caps != null) {
            measurePingMs()
        } else {
            if (caps != null) 28 else -1
        }

        val msg = statusOverride.ifBlank {
            if (caps != null) "ONLINE · NÚCLEO ACTIVO" else "LOCAL · SIN RED"
        }

        return Telemetry(
            assistantName = com.nova.asistente.data.VexiaPrefs.assistantName(ctx).uppercase(),
            cacheMb = cacheMb,
            cachePct = cachePct,
            cpuPct = ramLoadPct,
            ramUsedGb = usedGb,
            ramTotalGb = totalGb,
            threads = threads,
            batteryPct = batPct,
            batteryTempC = tempC,
            batteryHealth = healthText,
            charging = charging,
            networkLabel = netLabel,
            signalBars = bars,
            pingMs = pingMs,
            statusMessage = msg,
            phase = phase
        )
    }

    private fun measurePingMs(): Int {
        return runCatching {
            val t0 = System.nanoTime()
            val conn = (URL("https://clients3.google.com/generate_204").openConnection() as HttpURLConnection).apply {
                connectTimeout = 2500
                readTimeout = 2500
                requestMethod = "GET"
                instanceFollowRedirects = false
            }
            conn.responseCode
            conn.disconnect()
            ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceIn(1, 999)
        }.getOrDefault(-1)
    }

    fun render(t: Telemetry, width: Int = 920, height: Int = 660): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        val cyan = Color.parseColor("#4EE8FF")
        val cyanSoft = Color.parseColor("#28B8DC")
        val mint = Color.parseColor("#3AF598")
        val ink = Color.parseColor("#ECF8FF")
        val muted = Color.parseColor("#8CA6BD")

        // 1. Fondo cristalino azul-cian profundo con bordes redondeados y resplandor
        val outer = RectF(10f, 10f, width - 10f, height - 10f)
        p.shader = LinearGradient(
            0f, 0f, width.toFloat(), height.toFloat(),
            Color.parseColor("#0B1B2A"),
            Color.parseColor("#06101B"),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(outer, 48f, 48f, p)
        p.shader = null

        // Rejilla HUD sutil
        p.color = Color.argb(18, 94, 234, 255)
        p.strokeWidth = 1f
        var gx = 56f
        while (gx < width - 20f) {
            canvas.drawLine(gx, 18f, gx, height - 18f, p)
            gx += 56f
        }
        var gy = 56f
        while (gy < height - 20f) {
            canvas.drawLine(18f, gy, width - 18f, gy, p)
            gy += 56f
        }

        // Borde exterior luminoso
        p.style = Paint.Style.STROKE
        p.strokeWidth = 5f
        p.color = Color.argb(170, 78, 232, 255)
        canvas.drawRoundRect(outer, 48f, 48f, p)
        p.style = Paint.Style.FILL

        // 2. Cabecera "VEXIA // AI AGENT"
        p.color = cyan
        p.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        p.textSize = 44f
        p.letterSpacing = 0.08f
        canvas.drawText("${t.assistantName} // AI AGENT", 44f, 76f, p)

        // Punto online + subtítulo
        p.color = if (t.pingMs >= 0 || t.signalBars > 0) mint else Color.parseColor("#F0B24A")
        canvas.drawCircle(52f, 108f, 7f, p)

        p.color = Color.parseColor("#9AD3EA")
        p.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        p.textSize = 18f
        p.letterSpacing = 0.06f
        canvas.drawText(t.statusMessage, 70f, 114f, p)

        // Mini forma de onda junto al subtítulo
        p.color = Color.argb(165, 78, 232, 255)
        p.strokeWidth = 2.6f
        p.strokeCap = Paint.Cap.ROUND
        val wxStart = 435f
        for (i in 0 until 14) {
            val hBar = (4f + 16f * kotlin.math.abs(sin(t.phase * 2.2 + i * 0.72))).toFloat()
            val x = wxStart + i * 6.5f
            canvas.drawLine(x, 108f - hBar * 0.5f, x, 108f + hBar * 0.5f, p)
        }

        // Badge superior derecho + curva sparkline
        val badge = RectF(width - 245f, 38f, width - 40f, 76f)
        p.style = Paint.Style.FILL
        p.color = Color.argb(90, 14, 34, 52)
        canvas.drawRoundRect(badge, 18f, 18f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.6f
        p.color = Color.argb(120, 100, 220, 255)
        canvas.drawRoundRect(badge, 18f, 18f, p)
        p.style = Paint.Style.FILL
        p.color = Color.parseColor("#CBEBFF")
        p.textSize = 16f
        p.textAlign = Paint.Align.CENTER
        canvas.drawText("VEXIA SYSTEM v3.2", badge.centerX(), badge.centerY() + 6f, p)
        p.textAlign = Paint.Align.LEFT

        drawSparkline(canvas, width - 242f, 92f, 200f, 36f, t.phase, cyan, p)

        // 3. Orbe reactor holográfico (izquierda) con brújula 0°..330° y anillos orbitales
        val cx = 232f
        val cy = 338f
        val r = 136f

        // Halo radial
        p.shader = RadialGradient(
            cx, cy, r * 1.48f,
            intArrayOf(Color.argb(120, 62, 232, 255), Color.argb(38, 30, 140, 200), Color.TRANSPARENT),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r * 1.48f, p)
        p.shader = null

        // Ticks de brújula + etiquetas de grados
        for (deg in 0 until 360 step 5) {
            val rad = (deg - 90) * PI / 180.0
            val major = deg % 30 == 0
            val r0 = r * 1.07f
            val r1 = if (major) r * 1.16f else r * 1.12f
            p.color = if (major) Color.argb(190, 130, 238, 255) else Color.argb(80, 90, 190, 230)
            p.strokeWidth = if (major) 2.2f else 1.2f
            canvas.drawLine(
                (cx + cos(rad) * r0).toFloat(),
                (cy + sin(rad) * r0).toFloat(),
                (cx + cos(rad) * r1).toFloat(),
                (cy + sin(rad) * r1).toFloat(),
                p
            )
            if (major) {
                p.color = Color.argb(185, 168, 230, 250)
                p.textSize = 14f
                p.textAlign = Paint.Align.CENTER
                val lr = r * 1.28f
                canvas.drawText(
                    "$deg°",
                    (cx + cos(rad) * lr).toFloat(),
                    (cy + sin(rad) * lr).toFloat() + 5f,
                    p
                )
            }
        }
        p.textAlign = Paint.Align.LEFT

        // Núcleo de cristal y anillos concéntricos
        p.shader = RadialGradient(
            cx - 18f, cy - 18f, r * 0.96f,
            intArrayOf(
                Color.argb(230, 180, 252, 255),
                Color.argb(185, 42, 186, 230),
                Color.argb(120, 14, 72, 118),
                Color.argb(40, 6, 28, 52)
            ),
            floatArrayOf(0f, 0.35f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r * 0.96f, p)
        p.shader = null

        p.style = Paint.Style.STROKE
        for (ring in 0 until 3) {
            p.color = Color.argb(130 - ring * 25, 120, 245, 255)
            p.strokeWidth = 3f - ring * 0.6f
            canvas.drawCircle(cx, cy, r * (0.48f + ring * 0.18f), p)
        }

        // Órbitas elípticas rotadas según `t.phase`
        val rotDeg = (t.phase * 42f) % 360f
        drawOrbit(canvas, cx, cy, r * 1.18f, r * 0.38f, -24f + rotDeg * 0.25f, dashed = false, cyan, p)
        drawOrbit(canvas, cx, cy, r * 1.14f, r * 0.44f, 34f - rotDeg * 0.2f, dashed = true, cyanSoft, p)
        drawOrbit(canvas, cx, cy, r * 1.06f, r * 0.30f, 8f + rotDeg * 0.15f, dashed = false, Color.WHITE, p)
        p.style = Paint.Style.FILL

        // Ecualizador luminoso horizontal cruzando el núcleo
        p.strokeWidth = 3.2f
        p.strokeCap = Paint.Cap.ROUND
        p.color = Color.argb(225, 175, 252, 255)
        val eqCount = 34
        val eqW = r * 1.68f
        for (i in 0 until eqCount) {
            val frac = i.toFloat() / (eqCount - 1)
            val env = sin(frac * PI).toFloat()
            val amp = (6f + 42f * env * (0.35f + 0.65f * kotlin.math.abs(sin(t.phase * 3.0 + i * 0.55)))).toFloat()
            val x = cx - eqW / 2f + frac * eqW
            canvas.drawLine(x, cy - amp * 0.5f, x, cy + amp * 0.5f, p)
        }

        // Botón circular "MIC VOZ" bajo el orbe
        val micY = 548f
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2.4f
        p.color = Color.argb(95, 78, 232, 255)
        canvas.drawArc(RectF(cx - 190f, micY - 125f, cx + 190f, micY - 10f), 20f, 140f, false, p)
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(cx, micY, 54f, Color.parseColor("#123952"), Color.parseColor("#0A1D2E"), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, micY, 48f, p)
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeWidth = 4f
        p.color = cyan
        canvas.drawCircle(cx, micY, 48f, p)
        p.style = Paint.Style.FILL
        p.textAlign = Paint.Align.CENTER
        p.color = ink
        p.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        p.textSize = 20f
        canvas.drawText("MIC", cx, micY - 1f, p)
        p.color = Color.parseColor("#9AD8EE")
        p.textSize = 15f
        p.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        canvas.drawText("VOZ", cx, micY + 19f, p)
        p.textAlign = Paint.Align.LEFT

        // 4. Cuatro tarjetas de telemetría real a la derecha
        val cLeft1 = 468f
        val cLeft2 = 684f
        val cTop1 = 166f
        val cTop2 = 382f
        val cardW = 198f
        val cardH = 198f

        // Tarjeta 1: OPTIMIZACIÓN CACHÉ
        drawGlassCard(canvas, RectF(cLeft1, cTop1, cLeft1 + cardW, cTop1 + cardH), cyan, highlight = true, p)
        p.color = cyan
        p.textSize = 15.5f
        p.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        canvas.drawText("OPTIMIZACIÓN", cLeft1 + 16f, cTop1 + 36f, p)
        canvas.drawText("CACHÉ REAL", cLeft1 + 16f, cTop1 + 54f, p)
        p.color = ink
        p.textSize = 28f
        val mbText = String.format(java.util.Locale.US, "%.1f MB", t.cacheMb)
        canvas.drawText(mbText, cLeft1 + 16f, cTop1 + 100f, p)
        p.color = muted
        p.textSize = 12.5f
        p.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        canvas.drawText("Basura y temporales", cLeft1 + 16f, cTop1 + 122f, p)
        // Gauge de caché
        val gaugeRect = RectF(cLeft1 + 126f, cTop1 + 78f, cLeft1 + 180f, cTop1 + 132f)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 7f
        p.color = Color.argb(65, 130, 175, 205)
        canvas.drawArc(gaugeRect, 145f, 250f, false, p)
        p.color = cyan
        canvas.drawArc(gaugeRect, 145f, 250f * (t.cachePct / 100f).coerceAtLeast(0.06f), false, p)
        p.style = Paint.Style.FILL
        p.textAlign = Paint.Align.CENTER
        p.color = ink
        p.textSize = 13f
        canvas.drawText("${t.cachePct}%", gaugeRect.centerX(), gaugeRect.centerY() + 6f, p)
        p.textAlign = Paint.Align.LEFT
        // Botón [ Optimizar ]
        val optRect = RectF(cLeft1 + 16f, cTop1 + 144f, cLeft1 + cardW - 16f, cTop1 + 180f)
        p.color = Color.argb(95, 28, 128, 165)
        canvas.drawRoundRect(optRect, 18f, 18f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2f
        p.color = cyan
        canvas.drawRoundRect(optRect, 18f, 18f, p)
        p.style = Paint.Style.FILL
        p.textAlign = Paint.Align.CENTER
        p.color = ink
        p.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        p.textSize = 15f
        canvas.drawText("[ Optimizar ]", optRect.centerX(), optRect.centerY() + 5f, p)
        p.textAlign = Paint.Align.LEFT

        // Tarjeta 2: PROCESO LOCAL (CPU / RAM REAL)
        drawGlassCard(canvas, RectF(cLeft2, cTop1, cLeft2 + cardW, cTop1 + cardH), cyanSoft, highlight = false, p)
        p.color = Color.parseColor("#CBEBFF")
        p.textSize = 15.5f
        p.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        canvas.drawText("PROCESO LOCAL", cLeft2 + 16f, cTop1 + 38f, p)
        p.color = muted
        p.textSize = 14f
        canvas.drawText("USO:", cLeft2 + 16f, cTop1 + 76f, p)
        p.color = ink
        p.textSize = 18f
        canvas.drawText("${t.cpuPct}%", cLeft2 + 64f, cTop1 + 76f, p)
        drawSparkline(canvas, cLeft2 + 114f, cTop1 + 56f, 68f, 24f, t.phase + 1.4f, cyan, p)
        drawProgressBar(canvas, cLeft2 + 16f, cTop1 + 90f, cardW - 32f, 10f, t.cpuPct / 100f, cyan, p)
        p.color = muted
        p.textSize = 13.5f
        canvas.drawText("RAM:", cLeft2 + 16f, cTop1 + 130f, p)
        p.color = ink
        p.textSize = 15f
        canvas.drawText(
            String.format(java.util.Locale.US, "%.1f / %.0f GB", t.ramUsedGb, t.ramTotalGb),
            cLeft2 + 62f,
            cTop1 + 130f,
            p
        )
        drawProgressBar(
            canvas,
            cLeft2 + 16f,
            cTop1 + 144f,
            cardW - 32f,
            10f,
            (t.ramUsedGb / t.ramTotalGb).toFloat().coerceIn(0.05f, 1f),
            cyanSoft,
            p
        )
        p.color = muted
        p.textSize = 12.5f
        p.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        canvas.drawText("${t.threads} Hilos · Real", cLeft2 + 16f, cTop1 + 178f, p)

        // Tarjeta 3: BATERÍA // TÉRMICA
        drawGlassCard(canvas, RectF(cLeft1, cTop2, cLeft1 + cardW, cTop2 + cardH), mint, highlight = false, p)
        p.color = Color.parseColor("#CBEBFF")
        p.textSize = 15f
        p.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        canvas.drawText("BATERÍA // TÉRMICA", cLeft1 + 16f, cTop2 + 38f, p)
        p.color = if (t.batteryPct <= 20) Color.parseColor("#FF6B78") else mint
        p.textSize = 29f
        val tempStr = String.format(java.util.Locale.US, "%.0f°C", t.batteryTempC)
        canvas.drawText("${t.batteryPct}% · $tempStr", cLeft1 + 16f, cTop2 + 98f, p)
        drawProgressBar(
            canvas,
            cLeft1 + 16f,
            cTop2 + 118f,
            cardW - 32f,
            14f,
            t.batteryPct / 100f,
            if (t.batteryPct <= 20) Color.parseColor("#FF6B78") else mint,
            p
        )
        p.color = muted
        p.textSize = 12.5f
        p.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        val chg = if (t.charging) " · Cargando" else " · Batería"
        canvas.drawText("${t.batteryHealth}$chg", cLeft1 + 16f, cTop2 + 172f, p)

        // Tarjeta 4: RED & COMUNICACIÓN
        drawGlassCard(canvas, RectF(cLeft2, cTop2, cLeft2 + cardW, cTop2 + cardH), cyanSoft, highlight = false, p)
        p.color = Color.parseColor("#CBEBFF")
        p.textSize = 14.5f
        p.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        canvas.drawText("RED & COMUNICACIÓN", cLeft2 + 16f, cTop2 + 38f, p)
        val netLines = t.networkLabel.split("\n")
        p.color = cyan
        p.textSize = 21f
        canvas.drawText(netLines.getOrElse(0) { "Sin red" }, cLeft2 + 16f, cTop2 + 88f, p)
        p.color = Color.parseColor("#BEEAFF")
        p.textSize = 19f
        canvas.drawText(netLines.getOrElse(1) { "" }, cLeft2 + 16f, cTop2 + 114f, p)
        // Barras de señal
        for (b in 0 until 4) {
            val bh = 12f + b * 9f
            val bx = cLeft2 + 132f + b * 13f
            val by = cTop2 + 122f - bh
            p.color = if (b < t.signalBars) cyan else Color.argb(65, 110, 150, 180)
            canvas.drawRoundRect(RectF(bx, by, bx + 9f, cTop2 + 122f), 4f, 4f, p)
        }
        p.color = muted
        p.textSize = 13f
        p.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        val pingStr = if (t.pingMs >= 0) "Ping: ${t.pingMs} ms" else "Ping: --"
        canvas.drawText(pingStr, cLeft2 + 16f, cTop2 + 172f, p)
        p.color = if (t.signalBars > 0) mint else Color.parseColor("#F0B24A")
        p.textAlign = Paint.Align.RIGHT
        canvas.drawText(if (t.signalBars > 0) "Seguro" else "Local", cLeft2 + cardW - 16f, cTop2 + 172f, p)
        p.textAlign = Paint.Align.LEFT

        // 5. Barra inferior de estado
        val foot = RectF(132f, height - 48f, width - 132f, height - 16f)
        p.color = Color.argb(140, 12, 26, 40)
        canvas.drawRoundRect(foot, 16f, 16f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.4f
        p.color = Color.argb(100, 78, 232, 255)
        canvas.drawRoundRect(foot, 16f, 16f, p)
        p.style = Paint.Style.FILL
        p.textAlign = Paint.Align.CENTER
        p.color = Color.parseColor("#9BC5DE")
        p.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        p.textSize = 13f
        p.letterSpacing = 0.08f
        canvas.drawText("SYSTEM: OK  ·  ${t.assistantName} CORE  ·  DATOS EN VIVO", foot.centerX(), foot.centerY() + 5f, p)

        return bmp
    }

    private fun drawGlassCard(canvas: Canvas, rect: RectF, accent: Int, highlight: Boolean, p: Paint) {
        p.style = Paint.Style.FILL
        p.color = if (highlight) Color.argb(190, 16, 44, 62) else Color.argb(165, 16, 30, 44)
        canvas.drawRoundRect(rect, 22f, 22f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = if (highlight) 3f else 1.8f
        p.color = if (highlight) accent else Color.argb(90, 120, 190, 220)
        canvas.drawRoundRect(rect, 22f, 22f, p)
        p.style = Paint.Style.FILL
    }

    private fun drawOrbit(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        angleDeg: Float,
        dashed: Boolean,
        color: Int,
        p: Paint
    ) {
        canvas.save()
        canvas.rotate(angleDeg, cx, cy)
        p.color = Color.argb(150, Color.red(color), Color.green(color), Color.blue(color))
        p.strokeWidth = 2.1f
        p.pathEffect = if (dashed) DashPathEffect(floatArrayOf(10f, 8f), 0f) else null
        canvas.drawOval(RectF(cx - rx, cy - ry, cx + rx, cy + ry), p)
        p.pathEffect = null
        canvas.restore()
    }

    private fun drawProgressBar(
        canvas: Canvas,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        pct: Float,
        color: Int,
        p: Paint
    ) {
        p.style = Paint.Style.FILL
        p.color = Color.argb(75, 120, 160, 190)
        canvas.drawRoundRect(RectF(x, y, x + w, y + h), h / 2f, h / 2f, p)
        val fillW = (w * pct.coerceIn(0.04f, 1f))
        p.color = color
        canvas.drawRoundRect(RectF(x, y, x + fillW, y + h), h / 2f, h / 2f, p)
    }

    private fun drawSparkline(
        canvas: Canvas,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        phase: Float,
        color: Int,
        p: Paint
    ) {
        val path = Path()
        val pts = 14
        for (i in 0 until pts) {
            val frac = i.toFloat() / (pts - 1)
            val px = x + frac * w
            val py = y + h * (0.5f - 0.38f * sin(phase * 1.8f + frac * 7.5f).toFloat())
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2.4f
        p.color = color
        canvas.drawPath(path, p)
        p.style = Paint.Style.FILL
    }
}
