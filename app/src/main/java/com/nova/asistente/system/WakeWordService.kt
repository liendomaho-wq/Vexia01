package com.nova.asistente.system

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.nova.asistente.MainActivity
import com.nova.asistente.core.NovaBrain
import com.nova.asistente.core.SoundEffects
import com.nova.asistente.core.SttEngine
import com.nova.asistente.data.VexiaPrefs

/**
 * Servicio real de Manos Libres («Vexia, ¿estás ahí?»).
 * Escucha en segundo plano usando SpeechRecognizer (priorizando reconocimiento local en Android 12+),
 * reproduce el sonido robótico/sci-fi al oír su nombre y despierta a Vexia al instante
 * o ejecuta directamente la instrucción dictada.
 * Se pausa automáticamente cuando la pantalla principal está escuchando para evitar choques de micrófono.
 */
class WakeWordService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var running = false
    private var restarting = false
    private var lastWakeAt = 0L

    private val restartRunnable = Runnable {
        restarting = false
        if (running && !pausedByUi) {
            startCycle()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            stopSelf()
            return START_NOT_STICKY
        }

        startMicForeground()
        if (!running) {
            running = true
            isRunning = true
            if (!pausedByUi) scheduleRestart(300L)
        }
        return START_STICKY
    }

    private fun startMicForeground() {
        val name = VexiaPrefs.assistantName(this)
        val nm = getSystemService(NotificationManager::class.java)
        if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "$name · Manos libres", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Escucha continua cuando activas el modo manos libres «$name»"
                    setShowBadge(false)
                }
            )
        }
        val open = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_ASSIST
            putExtra("vexia_listen", true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val openPi = PendingIntent.getActivity(
            this, 41, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, WakeWordService::class.java).apply { action = ACTION_STOP }
        val stopPi = PendingIntent.getService(
            this, 42, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = Notification.Builder(this, CHANNEL)
            .setContentTitle("$name · Manos libres activo")
            .setContentText("Di «$name, ¿estás ahí?» cuando me necesites")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(openPi)
            .addAction(Notification.Action.Builder(null, "Pausar", stopPi).build())
            .setOngoing(true)
            .build()

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(NOTIF_ID, notif)
            }
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        if (restarting || !running || pausedByUi) return
        restarting = true
        main.removeCallbacks(restartRunnable)
        main.postDelayed(restartRunnable, delayMs)
    }

    private fun destroyRecognizer() {
        runCatching {
            recognizer?.setRecognitionListener(null)
            recognizer?.cancel()
            recognizer?.destroy()
        }
        recognizer = null
    }

    private fun startCycle() {
        if (!running || pausedByUi) return
        destroyRecognizer()

        val canOnDevice = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(this) }.getOrDefault(false)
        val canCloud = runCatching { SpeechRecognizer.isRecognitionAvailable(this) }.getOrDefault(false)
        if (!canOnDevice && !canCloud) {
            scheduleRestart(5000L)
            return
        }

        val rec = runCatching {
            if (canOnDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
            } else {
                SpeechRecognizer.createSpeechRecognizer(this)
            }
        }.getOrNull() ?: run {
            scheduleRestart(4000L)
            return
        }
        recognizer = rec

        rec.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}

            override fun onError(error: Int) {
                destroyRecognizer()
                val delay = when (error) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                        stopSelf()
                        return
                    }
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                    SpeechRecognizer.ERROR_CLIENT,
                    SpeechRecognizer.ERROR_AUDIO -> 1800L
                    SpeechRecognizer.ERROR_NETWORK,
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> 2600L
                    else -> 800L
                }
                scheduleRestart(delay)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val best = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (best.isNotBlank()) checkWakePhrase(best, isPartial = true)
            }

            override fun onResults(results: Bundle?) {
                val best = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                val woke = if (best.isNotBlank()) checkWakePhrase(best, isPartial = false) else false
                destroyRecognizer()
                scheduleRestart(if (woke) 2400L else 650L)
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val lang = SttEngine.deviceLanguage()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, canOnDevice)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 2)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)
        }
        runCatching { rec.startListening(intent) }
            .onFailure {
                destroyRecognizer()
                scheduleRestart(3000L)
            }
    }

    private fun checkWakePhrase(rawText: String, isPartial: Boolean): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastWakeAt < 2500L) return false

        val low = NovaBrain.norm(rawText)
        val assistantNorm = NovaBrain.norm(VexiaPrefs.assistantName(this)).ifBlank { "vexia" }
        val wakeVariants = listOf(assistantNorm, "vexia", "bexia", "vesia", "vecia", "feccia").distinct()
        val matched = wakeVariants.firstOrNull { low.contains(it) } ?: return false

        // Evitar despertar a mitad de una oración parcial cuando el usuario aún sigue hablando la orden
        val after = low.substringAfter(matched).trim(' ', ',', '.', '¿', '?', '¡', '!')
        val isJustCalling = after.isBlank() || Regex("^(estas ahi|esta ahi|me escuchas|hola|buenas|dime|oyes|despierta|activa|lista|aqui)$").matches(after)
        if (isPartial && !isJustCalling) return false

        lastWakeAt = now
        SoundEffects.playWakeChime(this)

        val rawAfter = Regex("(?i).*?(?:$matched|vexia|bexia|vesia|vecia)[,\\s¿?¡!]*").replaceFirst(rawText.trim(), "").trim()
        val launch = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_ASSIST
            if (isJustCalling || rawAfter.length < 3) {
                putExtra("vexia_wake_greet", true)
            } else {
                putExtra("vexia_command", rawAfter)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        runCatching { startActivity(launch) }
        return true
    }

    override fun onDestroy() {
        running = false
        isRunning = false
        main.removeCallbacks(restartRunnable)
        destroyRecognizer()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL = "vexia_handsfree"
        private const val NOTIF_ID = 4049
        const val ACTION_STOP = "com.nova.asistente.ACTION_STOP_WAKEWORD"

        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        var pausedByUi: Boolean = false
            private set

        fun setPaused(paused: Boolean) {
            pausedByUi = paused
        }
    }
}
