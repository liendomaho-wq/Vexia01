package com.nova.asistente.core

import android.content.Context
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.nova.asistente.data.VexiaPrefs
import com.nova.asistente.data.VoiceOption
import java.util.Locale

/** Motor de voz de Vexia: TextToSpeech del sistema + clips MP3 propios en assets/voice/. */
class TtsEngine(context: Context) : TextToSpeech.OnInitListener {
    interface Listener {
        fun onReady(engineName: String, voiceCount: Int)
        fun onSpeechStart(text: String)
        fun onSpeechEnd()
    }

    private val ctx = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    private var listener: Listener? = null
    private var clipPlayer: MediaPlayer? = null
    private var gen = 0
    private var lastEndCallback: (() -> Unit)? = null

    init {
        tts = runCatching { TextToSpeech(ctx, this) }.getOrNull()
    }

    fun setListener(l: Listener?) { listener = l }

    override fun onInit(status: Int) {
        ready = (status == TextToSpeech.SUCCESS)
        if (ready) {
            val engine = tts
            runCatching {
                engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        main.post {
                            listener?.onSpeechEnd()
                            val cb = lastEndCallback
                            lastEndCallback = null
                            cb?.invoke()
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        main.post {
                            listener?.onSpeechEnd()
                            val cb = lastEndCallback
                            lastEndCallback = null
                            cb?.invoke()
                        }
                    }
                })
                val selected = VexiaPrefs.voiceId(ctx)
                if (selected.isNotBlank()) applyVoice(selected)
                else {
                    val best = pickDefaultSpanishVoice()
                    if (best != null) engine?.voice = best
                    else engine?.language = Locale("es", "ES")
                }
            }
        }
        main.post {
            listener?.onReady(engineLabel(), availableVoices().size)
        }
    }

    fun isReady(): Boolean = ready

    fun engineLabel(): String = runCatching {
        if (!ready) "Voz no disponible"
        else tts?.defaultEngine?.substringAfterLast('.')?.replaceFirstChar { it.uppercase() } ?: "TTS del sistema"
    }.getOrDefault("TTS del sistema")

    fun availableVoices(): List<VoiceOption> {
        if (!ready) return emptyList()
        val list = runCatching { tts?.voices?.toList().orEmpty() }.getOrDefault(emptyList())
        val spanish = list.filter { it.locale.language.equals("es", ignoreCase = true) }
        val pool = if (spanish.isNotEmpty()) spanish else list.take(20)
        return pool.sortedBy { it.name }.map { v ->
            val region = v.locale.displayCountry.ifBlank { v.locale.displayLanguage }
            val quality = if (v.quality >= Voice.QUALITY_HIGH) " · HD" else ""
            VoiceOption(
                id = v.name,
                label = "${v.name.substringAfterLast('-').ifBlank { v.locale.displayName }}$quality ($region)",
                locale = v.locale.toLanguageTag()
            )
        }
    }

    private fun pickDefaultSpanishVoice(): Voice? {
        val list = runCatching { tts?.voices?.toList().orEmpty() }.getOrDefault(emptyList())
        val es = list.filter { it.locale.language.equals("es", ignoreCase = true) }
        return es.sortedWith(
            compareByDescending<Voice> { !it.isNetworkConnectionRequired }
                .thenByDescending { it.quality }
        ).firstOrNull()
    }

    fun applyVoice(voiceId: String) {
        if (!ready) return
        val match = runCatching { tts?.voices?.firstOrNull { it.name == voiceId } }.getOrNull()
        if (match != null) runCatching { tts?.voice = match }
    }

    fun speak(text: String, emotion: String = "warm", onDone: (() -> Unit)? = null) {
        val clean = text.trim()
        if (clean.isEmpty()) {
            onDone?.invoke()
            return
        }
        stop()
        val baseRate = VexiaPrefs.voiceRate(ctx)
        val basePitch = VexiaPrefs.voicePitch(ctx)
        val (rateMod, pitchMod) = when (emotion) {
            "excited" -> 1.06f to 1.06f
            "care" -> 0.92f to 0.95f
            "curious" -> 1.0f to 1.05f
            "calm" -> 0.96f to 0.98f
            else -> 1.0f to 1.0f
        }
        if (!ready || tts == null) {
            listener?.onSpeechStart(clean)
            main.postDelayed({
                listener?.onSpeechEnd()
                onDone?.invoke()
            }, (clean.length * 36L).coerceIn(700L, 4500L))
            return
        }
        val currentGen = ++gen
        lastEndCallback = {
            if (gen == currentGen) onDone?.invoke()
        }
        runCatching {
            tts?.setSpeechRate((baseRate * rateMod).coerceIn(0.65f, 1.5f))
            tts?.setPitch((basePitch * pitchMod).coerceIn(0.75f, 1.45f))
            listener?.onSpeechStart(clean)
            tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "vx_$currentGen")
        }.onFailure {
            listener?.onSpeechEnd()
            onDone?.invoke()
        }
    }

    /** Reproduce un clip de voz pregrabado de Vexia (assets/voice/<name>.mp3). */
    fun playCue(name: String, onDone: (() -> Unit)? = null) {
        if (!VexiaPrefs.uiSounds(ctx)) {
            onDone?.invoke()
            return
        }
        stopClip()
        try {
            val afd = ctx.assets.openFd("voice/$name.mp3")
            val mp = MediaPlayer()
            clipPlayer = mp
            mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            afd.close()
            mp.prepare()
            mp.setOnCompletionListener {
                stopClip()
                onDone?.invoke()
            }
            mp.setOnErrorListener { _, _, _ ->
                stopClip()
                onDone?.invoke()
                true
            }
            mp.start()
        } catch (_: Throwable) {
            onDone?.invoke()
        }
    }

    private fun stopClip() {
        runCatching {
            clipPlayer?.stop()
            clipPlayer?.release()
        }
        clipPlayer = null
    }

    fun isSpeaking(): Boolean = (clipPlayer != null) || runCatching { tts?.isSpeaking == true }.getOrDefault(false)

    fun stop() {
        gen++
        lastEndCallback = null
        stopClip()
        runCatching { tts?.stop() }
        listener?.onSpeechEnd()
    }

    fun shutdown() {
        stop()
        runCatching { tts?.shutdown() }
        tts = null
        ready = false
    }
}
