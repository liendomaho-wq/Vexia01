package com.nova.asistente.core

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.lang.ref.WeakReference
import java.util.Locale

/**
 * Motor de escucha robusto para Android:
 * - Crea el SpeechRecognizer con el contexto de Activity cuando existe (evita fallos OEM).
 * - Usa extras Long correctos para tiempos de silencio (evita cortes instantáneos).
 * - Destruye y recrea el reconocedor tras errores de cliente, ocupado, audio o servidor.
 * - Intenta reconocimiento on-device en Android 12+ ante errores de red.
 * - Ofrece fallback automático al diálogo nativo RecognizerIntent cuando el inline falla.
 */
class SttEngine(context: Context) {
    interface Listener {
        fun onReady()
        fun onPartial(text: String)
        fun onRms(level: Float)
        fun onFinal(text: String)
        fun onError(code: String, hint: String)
        fun onListening(listening: Boolean)
        fun onFallbackToSystem(reason: String)
    }

    private val appCtx = context.applicationContext
    private var activityRef: WeakReference<Activity>? = null
    private val main = Handler(Looper.getMainLooper())
    private var rec: SpeechRecognizer? = null
    private var listener: Listener? = null
    private var wantContinuous = false
    private var listening = false
    private var gotAnyResult = false
    private var useOnDevice = false
    private var smoothedRms = 0f
    private val accumulated = StringBuilder()
    private var lang = "es-ES"
    private var emptyRestarts = 0
    private var consecutiveHardErrors = 0
    private var pendingRestart: Runnable? = null
    @Volatile
    private var userStopped = false
    @Volatile
    private var fallbackFiredForTurn = false

    fun attachActivity(activity: Activity?) {
        activityRef = activity?.let { WeakReference(it) }
    }

    fun setListener(l: Listener?) { listener = l }
    fun setLanguage(language: String) { if (language.isNotBlank()) lang = language }
    fun setContinuous(c: Boolean) { wantContinuous = c }
    fun isListening(): Boolean = listening

    private fun activeContext(): Context = activityRef?.get()?.takeIf { !it.isFinishing && !it.isDestroyed } ?: appCtx

    fun isAvailable(): Boolean {
        val c = activeContext()
        return runCatching { SpeechRecognizer.isRecognitionAvailable(c) }.getOrDefault(false) ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(c) }.getOrDefault(false))
    }

    private fun destroyRecognizerOnly() {
        runCatching {
            rec?.setRecognitionListener(null)
            rec?.cancel()
            rec?.destroy()
        }
        rec = null
    }

    private fun build(forceRecreate: Boolean = false) {
        if (forceRecreate) destroyRecognizerOnly()
        if (rec != null) return

        val c = activeContext()
        val canCloud = runCatching { SpeechRecognizer.isRecognitionAvailable(c) }.getOrDefault(false)
        val canOnDevice = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(c) }.getOrDefault(false)

        rec = runCatching {
            when {
                useOnDevice && canOnDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                    SpeechRecognizer.createOnDeviceSpeechRecognizer(c)
                canCloud ->
                    SpeechRecognizer.createSpeechRecognizer(c)
                canOnDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                    useOnDevice = true
                    SpeechRecognizer.createOnDeviceSpeechRecognizer(c)
                }
                else -> null
            }
        }.getOrNull()

        rec?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                listening = true
                gotAnyResult = false
                emptyRestarts = 0
                consecutiveHardErrors = 0
                listener?.onListening(true)
                listener?.onReady()
            }

            override fun onBeginningOfSpeech() {}

            override fun onRmsChanged(rmsdB: Float) {
                val raw = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                smoothedRms = smoothedRms * 0.55f + raw * 0.45f
                listener?.onRms(smoothedRms)
            }

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                listening = false
                listener?.onListening(false)
            }

            override fun onError(error: Int) {
                listening = false
                smoothedRms = 0f
                listener?.onListening(false)
                // Si el usuario detuvo o cerró, nunca reiniciar ni abrir diálogo del sistema
                if (userStopped) return
                val code = mapError(error)

                // Si hubo error de red y el dispositivo soporta reconocimiento local, reintenta una sola vez on-device
                if ((error == SpeechRecognizer.ERROR_NETWORK || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT) &&
                    !useOnDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(activeContext()) }.getOrDefault(false)
                ) {
                    useOnDevice = true
                    destroyRecognizerOnly()
                    restart(240L, continuous = wantContinuous)
                    return
                }

                // En modo continuo, tolerar silencios SOLO si no fue detenido manualmente
                if (wantContinuous && !userStopped && (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)) {
                    emptyRestarts++
                    if (emptyRestarts > 12) {
                        wantContinuous = false
                        listener?.onError(code, "Pausa por silencio prolongado")
                        return
                    }
                    restart(520L, continuous = true)
                    return
                }

                // Si el servicio está ocupado, en error de cliente, audio o servidor: reconstruir
                val needsRecreate = error == SpeechRecognizer.ERROR_CLIENT ||
                    error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                    error == SpeechRecognizer.ERROR_SERVER ||
                    error == SpeechRecognizer.ERROR_AUDIO
                if (needsRecreate) {
                    destroyRecognizerOnly()
                    consecutiveHardErrors++
                }

                if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                    wantContinuous = false
                    listener?.onError("not-allowed", "Concede permiso de micrófono en Android.")
                    return
                }

                // Solo abrir diálogo nativo una vez si fue un toque explícito (no continuo) y no ha fallado antes en este turno
                if (!wantContinuous && !userStopped && !fallbackFiredForTurn && consecutiveHardErrors == 1 && (
                        error == SpeechRecognizer.ERROR_AUDIO ||
                        error == SpeechRecognizer.ERROR_CLIENT ||
                        error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                        error == SpeechRecognizer.ERROR_SERVER
                    )
                ) {
                    fallbackFiredForTurn = true
                    listener?.onFallbackToSystem(errorHint(code))
                    return
                }

                wantContinuous = false
                listener?.onError(code, errorHint(code))
            }

            override fun onResults(results: Bundle?) {
                listening = false
                smoothedRms = 0f
                listener?.onListening(false)
                if (userStopped) return
                val texts = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val best = texts?.firstOrNull().orEmpty().trim()
                if (best.isNotEmpty()) {
                    gotAnyResult = true
                    accumulated.append(best).append(' ')
                }
                val full = accumulated.toString().trim()
                accumulated.setLength(0)
                if (full.isNotEmpty()) {
                    // En modo continuo esperamos a que termine la respuesta antes de volver a escuchar
                    listener?.onFinal(full)
                } else if (wantContinuous && !userStopped) {
                    restart(420L, continuous = true)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val texts = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val partial = texts?.firstOrNull().orEmpty().trim()
                if (partial.isNotBlank()) {
                    gotAnyResult = true
                    listener?.onPartial(partial)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
    }

    private fun mapError(e: Int): String = when (e) {
        SpeechRecognizer.ERROR_AUDIO -> "audio"
        SpeechRecognizer.ERROR_CLIENT -> "client"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "not-allowed"
        SpeechRecognizer.ERROR_NETWORK -> "network"
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "network-timeout"
        SpeechRecognizer.ERROR_NO_MATCH -> "no-match"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "busy"
        SpeechRecognizer.ERROR_SERVER -> "server"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "speech-timeout"
        else -> "unknown"
    }

    private fun errorHint(code: String): String = when (code) {
        "audio" -> "Otro proceso ocupa el micrófono; usando dictado del sistema."
        "client" -> "El reconocedor integrado se reinició; usando dictado del sistema."
        "busy" -> "El servicio de voz estaba ocupado; usando dictado del sistema."
        "server" -> "El servidor de voz no respondió; intentando diálogo nativo."
        "network", "network-timeout" -> "Sin red para reconocimiento en línea."
        "no-match" -> "No te escuché claro. Toca HABLAR e intenta de nuevo."
        "speech-timeout" -> "No detecté voz. Toca HABLAR cuando quieras."
        "not-allowed" -> "Falta permiso de micrófono."
        else -> "No se pudo iniciar el micrófono integrado."
    }

    private fun cancelPendingRestart() {
        pendingRestart?.let { main.removeCallbacks(it) }
        pendingRestart = null
    }

    private fun restart(delayMs: Long, continuous: Boolean) {
        cancelPendingRestart()
        val r = Runnable {
            pendingRestart = null
            if (wantContinuous && !userStopped) start(continuous)
        }
        pendingRestart = r
        main.postDelayed(r, delayMs)
    }

    fun buildSystemSpeechIntent(prompt: String = "Habla con Vexia…"): Intent {
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, activeContext().packageName)
        }
    }

    fun start(continuous: Boolean = false) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { start(continuous) }
            return
        }
        cancelPendingRestart()
        userStopped = false
        fallbackFiredForTurn = false
        wantContinuous = continuous
        accumulated.setLength(0)

        if (!isAvailable()) {
            listening = false
            listener?.onFallbackToSystem("Sin servicio SpeechRecognizer directo · abriendo dictado del sistema.")
            return
        }

        // Siempre recrear si quedó atascado en escucha o tras error previo
        if (listening) {
            destroyRecognizerOnly()
            listening = false
        }
        build(forceRecreate = consecutiveHardErrors > 0)

        val recognizer = rec ?: run {
            listening = false
            listener?.onFallbackToSystem("No se pudo crear el reconocedor integrado.")
            return
        }
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang)
                putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, activeContext().packageName)
                // Android exige Long (no Int) en estos extras
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1100L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1200L)
            }
            recognizer.startListening(intent)
            listening = true
            listener?.onListening(true)
        } catch (_: Throwable) {
            listening = false
            destroyRecognizerOnly()
            listener?.onFallbackToSystem("Falló el inicio directo del micrófono · abriendo dictado del sistema.")
        }
    }

    fun finish() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { finish() }
            return
        }
        cancelPendingRestart()
        userStopped = true
        wantContinuous = false
        listening = false
        smoothedRms = 0f
        runCatching { rec?.stopListening() }
        runCatching { rec?.cancel() }
        listener?.onListening(false)
    }

    fun stop() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { stop() }
            return
        }
        cancelPendingRestart()
        userStopped = true
        wantContinuous = false
        listening = false
        smoothedRms = 0f
        runCatching { rec?.stopListening() }
        runCatching { rec?.cancel() }
        listener?.onListening(false)
    }

    fun destroy() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { destroy() }
            return
        }
        stop()
        destroyRecognizerOnly()
        activityRef = null
    }

    companion object {
        fun deviceLanguage(): String {
            val l = Locale.getDefault()
            return if (l.language.equals("es", ignoreCase = true) && l.country.isNotBlank()) {
                "${l.language}-${l.country}"
            } else {
                "es-ES"
            }
        }
    }
}
