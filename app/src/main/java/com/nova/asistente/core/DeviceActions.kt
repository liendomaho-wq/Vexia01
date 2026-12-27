package com.nova.asistente.core

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.app.role.RoleManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import android.speech.SpeechRecognizer
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.nova.asistente.data.ActionCardData
import com.nova.asistente.data.DiagnosticItem
import com.nova.asistente.data.PermItem
import com.nova.asistente.data.VexiaPrefs
import com.nova.asistente.engine.NativeLlm
import com.nova.asistente.system.NovaAccessibilityService
import com.nova.asistente.system.NovaNotificationListener
import com.nova.asistente.system.ReminderReceiver
import org.json.JSONObject
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.DecimalFormat
import java.util.Calendar
import java.util.Locale

/** Acciones reales de Android que Vexia ejecuta desde voz o texto. */
class DeviceActions(private val ctx: Context) {

    fun hasPerm(perm: String): Boolean =
        ContextCompat.checkSelfPermission(ctx, perm) == PackageManager.PERMISSION_GRANTED

    fun hasNetwork(): Boolean {
        return runCatching {
            val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return false
            val net = cm.activeNetwork
            if (net != null) {
                val caps = cm.getNetworkCapabilities(net)
                if (caps != null && (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN))
                ) return true
            }
            @Suppress("DEPRECATION")
            cm.activeNetworkInfo?.isConnected == true
        }.getOrDefault(false)
    }

    fun probeInternet(): Pair<Boolean, String> {
        return try {
            val conn = (URL("https://clients3.google.com/generate_204").openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 5_000
                requestMethod = "GET"
                instanceFollowRedirects = false
            }
            val code = conn.responseCode
            conn.disconnect()
            if (code in 200..399) true to "Internet real conectado (HTTP $code)"
            else false to "Red responde HTTP $code"
        } catch (t: Throwable) {
            false to "Sin salida HTTP: ${t.javaClass.simpleName}"
        }
    }

    fun isDefaultAssistant(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val rm = ctx.getSystemService(RoleManager::class.java)
                rm?.isRoleHeld(RoleManager.ROLE_ASSISTANT) == true
            }.getOrDefault(false)
        } else false
    }

    fun permissionsList(): List<PermItem> = listOf(
        PermItem("mic", "Micrófono", "Para escucharte en el orbe y modo Live", hasPerm(Manifest.permission.RECORD_AUDIO)),
        PermItem("notifications", "Notificaciones", "Para avisarte recordatorios y presencia", Build.VERSION.SDK_INT < 33 || hasPerm(Manifest.permission.POST_NOTIFICATIONS)),
        PermItem("contacts", "Contactos", "Para llamar o escribir a quien menciones", hasPerm(Manifest.permission.READ_CONTACTS)),
        PermItem("calendar", "Calendario", "Para leer tu agenda, detectar conflictos y agendar", hasPerm(Manifest.permission.READ_CALENDAR)),
        PermItem("location", "Ubicación GPS", "Mapa 3D en vivo, rutas reales y clima local", hasPerm(Manifest.permission.ACCESS_FINE_LOCATION) || hasPerm(Manifest.permission.ACCESS_COARSE_LOCATION)),
        PermItem("bluetooth", "Auriculares Bluetooth", "Ver batería real de tus audífonos y leer mensajes", BluetoothHelper.hasConnectPerm(ctx)),
        PermItem("phone", "Teléfono", "Para iniciar llamadas cuando lo pidas", hasPerm(Manifest.permission.CALL_PHONE)),
        PermItem("camera", "Cámara / Visión", "Para ver a través de tu cámara y linterna", hasPerm(Manifest.permission.CAMERA)),
        PermItem("overlay", "Burbuja flotante", "Mostrar el orbe sobre otras apps", Settings.canDrawOverlays(ctx)),
        PermItem("accessibility", "Control de pantalla", "Pulsar botones y enviar mensajes automáticamente", NovaAccessibilityService.isRunning),
        PermItem("notifAccess", "Notificaciones / Correo", "Leer y responder mensajes y correos", NovaNotificationListener.isConnected)
    )

    fun diagnostics(ttsReady: Boolean, voiceCount: Int, aiStatus: String = "Listo"): List<DiagnosticItem> = listOf(
        DiagnosticItem("Micrófono", if (hasPerm(Manifest.permission.RECORD_AUDIO)) "Permitido" else "Pendiente", hasPerm(Manifest.permission.RECORD_AUDIO)),
        DiagnosticItem("Reconocimiento voz", if (SpeechRecognizer.isRecognitionAvailable(ctx)) "Disponible" else "No disponible", SpeechRecognizer.isRecognitionAvailable(ctx)),
        DiagnosticItem("IA en línea (Gemini)", aiStatus, !aiStatus.startsWith("Error") && !aiStatus.startsWith("Sin")),
        DiagnosticItem("Voz neuronal", if (hasNetwork()) "Femenina neutra" else if (ttsReady) "Respaldo ($voiceCount)" else "Sin red", hasNetwork() || ttsReady),
        DiagnosticItem("Cámara (Visión)", if (hasPerm(Manifest.permission.CAMERA)) "Permitida" else "Pendiente", hasPerm(Manifest.permission.CAMERA)),
        DiagnosticItem("Control de pantalla", if (NovaAccessibilityService.isRunning) "Activo" else "Opcional", NovaAccessibilityService.isRunning),
        DiagnosticItem("Notificaciones / Correo", if (NovaNotificationListener.isConnected) "Activo" else "Opcional", NovaNotificationListener.isConnected),
        DiagnosticItem("Red del teléfono", if (hasNetwork()) "Conectado" else "Sin red", hasNetwork()),
        DiagnosticItem("Android", "API ${Build.VERSION.SDK_INT} · ${Build.MANUFACTURER}", true)
    )

    fun batteryCard(): ActionCardData {
        val intent = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100 / scale) else 0
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val tempC = (intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        return ActionCardData(
            label = "ENERGÍA",
            title = "Estado de la batería",
            bigValue = "$pct%",
            subtitle = if (charging) "Cargando ahora mismo" else "En descarga",
            progress = pct / 100f,
            items = listOf(
                "Estado" to if (charging) "Cargando" else "Batería",
                "Temperatura" to String.format(Locale.US, "%.1f °C", tempC)
            ),
            accentKind = if (pct <= 20) "rose" else if (charging) "mint" else "gold"
        )
    }

    fun deviceInfoCard(): ActionCardData {
        val stat = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
        val freeGb = stat?.let { it.availableBytes / (1024.0 * 1024 * 1024) } ?: 0.0
        val totalGb = stat?.let { it.totalBytes / (1024.0 * 1024 * 1024) } ?: 0.0
        val fmt = DecimalFormat("0.0")
        return ActionCardData(
            label = "DISPOSITIVO",
            title = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}",
            bigValue = "Android ${Build.VERSION.RELEASE}",
            subtitle = "API ${Build.VERSION.SDK_INT} · ${Build.SUPPORTED_ABIS.firstOrNull().orEmpty()}",
            progress = if (totalGb > 0) ((totalGb - freeGb) / totalGb).toFloat().coerceIn(0f, 1f) else null,
            items = listOf(
                "Libre" to "${fmt.format(freeGb)} GB",
                "Total" to "${fmt.format(totalGb)} GB",
                "Motor nativo" to if (NativeLlm.isAvailable()) "Disponible" else "No cargado"
            ),
            accentKind = "cyan"
        )
    }

    fun setTorch(on: Boolean): Boolean {
        return runCatching {
            val cm = ctx.getSystemService(CameraManager::class.java) ?: return false
            val camId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return false
            cm.setTorchMode(camId, on)
            true
        }.getOrDefault(false)
    }

    fun setVolume(mode: String, levelPct: Int?): Pair<Int, String> {
        val am = ctx.getSystemService(AudioManager::class.java) ?: return 0 to "Sin audio"
        val stream = when (mode) {
            "alarm" -> AudioManager.STREAM_ALARM
            "ring" -> AudioManager.STREAM_RING
            else -> AudioManager.STREAM_MUSIC
        }
        val max = am.getStreamMaxVolume(stream).coerceAtLeast(1)
        val cur = am.getStreamVolume(stream)
        val target = when {
            levelPct != null -> (max * levelPct.coerceIn(0, 100) / 100)
            mode == "up" -> (cur + 2).coerceAtMost(max)
            mode == "down" -> (cur - 2).coerceAtLeast(0)
            mode == "mute" -> 0
            else -> cur
        }
        runCatching { am.setStreamVolume(stream, target, AudioManager.FLAG_SHOW_UI) }
        val pct = (target * 100 / max)
        return pct to "Volumen ajustado al $pct%"
    }

    fun mediaAction(action: String) {
        val key = when (action) {
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "prev" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        val am = ctx.getSystemService(AudioManager::class.java) ?: return
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
    }

    fun setAlarm(hour: Int, minute: Int, label: String): Boolean {
        return runCatching {
            val i = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
                putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
                putExtra(AlarmClock.EXTRA_MESSAGE, label)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(i)
            true
        }.getOrDefault(false)
    }

    fun setTimer(seconds: Int, label: String): Boolean {
        return runCatching {
            val i = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, seconds.coerceAtLeast(1))
                putExtra(AlarmClock.EXTRA_MESSAGE, label)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(i)
            true
        }.getOrDefault(false)
    }

    fun scheduleReminder(text: String, triggerAtMillis: Long): Boolean {
        return runCatching {
            val am = ctx.getSystemService(AlarmManager::class.java) ?: return false
            val i = Intent(ctx, ReminderReceiver::class.java).apply { putExtra("text", text) }
            val pi = PendingIntent.getBroadcast(
                ctx,
                (triggerAtMillis % 100000).toInt(),
                i,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            }
            true
        }.getOrDefault(false)
    }

    fun installedApps(): List<Pair<String, String>> {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return runCatching {
            pm.queryIntentActivities(intent, 0)
                .map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
                .distinctBy { it.second }
                .sortedBy { it.first.lowercase(Locale.ROOT) }
        }.getOrDefault(emptyList())
    }

    fun openApp(query: String): Boolean {
        val q = NovaBrain.norm(query)
        if (q.isBlank()) return false
        val apps = installedApps()
        val match = apps.firstOrNull { NovaBrain.norm(it.first) == q }
            ?: apps.firstOrNull { NovaBrain.norm(it.first).contains(q) }
            ?: return false
        return runCatching {
            val launch = ctx.packageManager.getLaunchIntentForPackage(match.second) ?: return false
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(launch)
            true
        }.getOrDefault(false)
    }

    fun openUrl(url: String): Boolean {
        val safeUrl = if (url.startsWith("http://") || url.startsWith("https://")) url else "https://$url"
        return runCatching {
            val i = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
            true
        }.getOrDefault(false)
    }

    fun searchContacts(query: String): List<Pair<String, String>> {
        if (!hasPerm(Manifest.permission.READ_CONTACTS)) return emptyList()
        val q = NovaBrain.norm(query)
        val out = mutableListOf<Pair<String, String>>()
        runCatching {
            ctx.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { c ->
                while (c.moveToNext() && out.size < 20) {
                    val name = c.getString(0).orEmpty()
                    val num = c.getString(1).orEmpty()
                    if (name.isBlank()) continue
                    if (q.isEmpty() || NovaBrain.norm(name).contains(q)) {
                        out.add(name to num)
                    }
                }
            }
        }
        return out
    }

    fun dial(number: String): Boolean {
        return runCatching {
            val i = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
            true
        }.getOrDefault(false)
    }

    fun sendSms(number: String, body: String): Boolean {
        return runCatching {
            val i = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")).apply {
                putExtra("sms_body", body)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(i)
            true
        }.getOrDefault(false)
    }

    fun openWhatsApp(text: String): Boolean {
        val url = "https://wa.me/?text=${URLEncoder.encode(text, "UTF-8")}"
        return openUrl(url)
    }

    /** Abre directamente el chat de WhatsApp de un contacto con el texto prellenado. */
    fun openWhatsAppToNumber(rawNumber: String, text: String): Boolean {
        val digits = rawNumber.filter { it.isDigit() }
        if (digits.length < 7) return openWhatsApp(text)
        val encoded = URLEncoder.encode(text, "UTF-8")
        val waUri = Uri.parse("https://api.whatsapp.com/send?phone=$digits&text=$encoded")
        val pkgs = listOf("com.whatsapp", "com.whatsapp.w4b")
        for (pkg in pkgs) {
            val ok = runCatching {
                val i = Intent(Intent.ACTION_VIEW, waUri).apply {
                    setPackage(pkg)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(i)
                true
            }.getOrDefault(false)
            if (ok) return true
        }
        return openUrl("https://api.whatsapp.com/send?phone=$digits&text=$encoded")
    }

    /** Abre búsqueda directa en YouTube. */
    fun searchYouTube(query: String): Boolean {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val appIntent = Intent(Intent.ACTION_SEARCH).apply {
            setPackage("com.google.android.youtube")
            putExtra("query", query)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            ctx.startActivity(appIntent)
            true
        }.getOrElse {
            openUrl("https://www.youtube.com/results?search_query=$encoded")
        }
    }

    fun openEmailApp(): Boolean {
        val candidates = listOf(
            "com.google.android.gm",
            "com.microsoft.office.outlook",
            "com.yahoo.mobile.client.android.mail",
            "ch.protonmail.android",
            "com.android.email"
        )
        for (pkg in candidates) {
            val launch = runCatching { ctx.packageManager.getLaunchIntentForPackage(pkg) }.getOrNull()
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return runCatching {
                    ctx.startActivity(launch)
                    true
                }.getOrDefault(false)
            }
        }
        return runCatching {
            val i = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_APP_EMAIL)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(i)
            true
        }.getOrDefault(false)
    }

    fun composeEmail(to: String, subject: String, body: String): Boolean {
        return runCatching {
            val mailto = if (to.isNotBlank()) "mailto:${Uri.encode(to)}" else "mailto:"
            val i = Intent(Intent.ACTION_SENDTO, Uri.parse(mailto)).apply {
                if (to.isNotBlank()) putExtra(Intent.EXTRA_EMAIL, arrayOf(to))
                if (subject.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, subject)
                if (body.isNotBlank()) putExtra(Intent.EXTRA_TEXT, body)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(i)
            true
        }.getOrDefault(false)
    }

    fun shareText(text: String) {
        runCatching {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            val chooser = Intent.createChooser(send, "Compartir con").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(chooser)
        }
    }

    fun copyToClipboard(text: String) {
        val cm = ctx.getSystemService(ClipboardManager::class.java) ?: return
        cm.setPrimaryClip(ClipData.newPlainText("Vexia", text))
    }

    fun openSystemSettings(key: String) {
        val intent = when (key) {
            "overlay" -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
            "accessibility" -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            "notifAccess", "notificationAccess" -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            "wifi" -> Intent(Settings.ACTION_WIFI_SETTINGS)
            "bluetooth" -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            "display" -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
            "sound" -> Intent(Settings.ACTION_SOUND_SETTINGS)
            "location" -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            "airplane" -> Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
            "battery" -> Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            "tts" -> Intent("com.android.settings.TTS_SETTINGS")
            "assistant" -> Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)
            "app", "mic" -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
            else -> Intent(Settings.ACTION_SETTINGS)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(intent) }
    }

    /** Paneles rápidos oficiales de Android 10+ (sin permisos extra). */
    fun openSettingsPanel(panel: String): Boolean {
        val action = when {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q -> return false
            panel == "internet" -> Settings.Panel.ACTION_INTERNET_CONNECTIVITY
            panel == "wifi" -> Settings.Panel.ACTION_WIFI
            panel == "volume" -> Settings.Panel.ACTION_VOLUME
            panel == "nfc" -> Settings.Panel.ACTION_NFC
            else -> Settings.Panel.ACTION_INTERNET_CONNECTIVITY
        }
        return runCatching {
            ctx.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }

    fun fetchWeatherByCoords(lat: Double, lon: Double, placeLabel: String): ActionCardData? {
        return try {
            val weatherUrl = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,relative_humidity_2m,wind_speed_10m,weather_code&timezone=auto"
            val wRaw = getHttp(weatherUrl) ?: return null
            val cur = JSONObject(wRaw).getJSONObject("current")
            val temp = cur.optDouble("temperature_2m")
            val hum = cur.optInt("relative_humidity_2m")
            val wind = cur.optDouble("wind_speed_10m")
            val code = cur.optInt("weather_code")
            ActionCardData(
                label = "CLIMA GPS · EN VIVO",
                title = placeLabel.ifBlank { "Tu ubicación actual" },
                bigValue = "${DecimalFormat("0.#").format(temp)}°C",
                subtitle = weatherCodeEs(code),
                items = listOf(
                    "Humedad" to "$hum%",
                    "Viento" to "${DecimalFormat("0.#").format(wind)} km/h",
                    "Coordenadas" to String.format(Locale.US, "%.4f, %.4f", lat, lon)
                ),
                accentKind = "cyan",
                visualKind = "radar"
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun fetchWeather(cityQuery: String): ActionCardData? {
        return try {
            val city = cityQuery.ifBlank { "Madrid" }
            val geoUrl = "https://geocoding-api.open-meteo.com/v1/search?name=${URLEncoder.encode(city, "UTF-8")}&count=1&language=es"
            val geoRaw = getHttp(geoUrl) ?: return null
            val first = JSONObject(geoRaw).optJSONArray("results")?.optJSONObject(0) ?: return null
            val lat = first.getDouble("latitude")
            val lon = first.getDouble("longitude")
            val name = first.optString("name", city)
            val country = first.optString("country", "")
            val weatherUrl = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,relative_humidity_2m,wind_speed_10m,weather_code&timezone=auto"
            val wRaw = getHttp(weatherUrl) ?: return null
            val cur = JSONObject(wRaw).getJSONObject("current")
            val temp = cur.optDouble("temperature_2m")
            val hum = cur.optInt("relative_humidity_2m")
            val wind = cur.optDouble("wind_speed_10m")
            val code = cur.optInt("weather_code")
            ActionCardData(
                label = "CLIMA · EN VIVO",
                title = listOf(name, country).filter { it.isNotBlank() }.joinToString(", "),
                bigValue = "${DecimalFormat("0.#").format(temp)}°C",
                subtitle = weatherCodeEs(code),
                items = listOf(
                    "Humedad" to "$hum%",
                    "Viento" to "${DecimalFormat("0.#").format(wind)} km/h"
                ),
                accentKind = "cyan",
                visualKind = "radar"
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun fetchCurrency(amount: Double, from: String, to: String): ActionCardData? {
        return try {
            val url = "https://open.er-api.com/v6/latest/${from.uppercase(Locale.ROOT)}"
            val raw = getHttp(url) ?: return null
            val rates = JSONObject(raw).getJSONObject("rates")
            val rate = rates.getDouble(to.uppercase(Locale.ROOT))
            val result = amount * rate
            val fmt = DecimalFormat("#,##0.##")
            ActionCardData(
                label = "CAMBIO DE DIVISA",
                title = "${fmt.format(amount)} ${from.uppercase()} → ${to.uppercase()}",
                bigValue = "${fmt.format(result)} ${to.uppercase()}",
                subtitle = "1 ${from.uppercase()} = ${DecimalFormat("0.####").format(rate)} ${to.uppercase()}",
                accentKind = "gold"
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun getHttp(url: String): String? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 9_000
            readTimeout = 12_000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "Vexia/3.1 (Android)")
        }
        return try {
            if (conn.responseCode !in 200..299) null
            else conn.inputStream.bufferedReader(Charsets.UTF_8).use(BufferedReader::readText)
        } finally {
            conn.disconnect()
        }
    }

    private fun weatherCodeEs(code: Int): String = when (code) {
        0 -> "Cielo despejado"
        1, 2 -> "Parcialmente nublado"
        3 -> "Nublado"
        45, 48 -> "Niebla"
        51, 53, 55 -> "Llovizna"
        61, 63, 65 -> "Lluvia"
        71, 73, 75 -> "Nieve"
        80, 81, 82 -> "Chubascos"
        95, 96, 99 -> "Tormenta"
        else -> "Condiciones estables"
    }

    fun parseTime(instruction: String): Pair<Int, Int>? {
        val m = Regex("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm|a\\.m\\.|p\\.m\\.)?", RegexOption.IGNORE_CASE).find(instruction)
            ?: return null
        var h = m.groupValues[1].toIntOrNull() ?: return null
        val min = m.groupValues[2].toIntOrNull() ?: 0
        val mer = m.groupValues[3].lowercase(Locale.ROOT)
        if (mer.startsWith("p") && h < 12) h += 12
        if (mer.startsWith("a") && h == 12) h = 0
        return if (h in 0..23 && min in 0..59) h to min else null
    }

    fun parseSeconds(instruction: String): Int? {
        val low = NovaBrain.norm(instruction)
        val n = Regex("(\\d+)").find(low)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        return when {
            low.contains("hora") -> n * 3600
            low.contains("minuto") -> n * 60
            else -> n
        }
    }

    fun nextTriggerMillis(hour: Int, minute: Int): Long {
        val c = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        return c.timeInMillis
    }
}
