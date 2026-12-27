package com.nova.asistente.core

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.nova.asistente.data.VexiaPrefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/**
 * Motor de voz principal de Vexia: reproduce audio neuronal humano femenino (neutro, servicial)
 * generado por Gemini TTS vía Firebase AI Logic. Solo usa TTS nativo de Android como último
 * recurso sin conexión a internet.
 */
class NeuralVoiceEngine(
    context: Context,
    private val aiEngine: FirebaseAiEngine,
    private val offlineFallback: TtsEngine
) {
    interface Listener {
        fun onSpeechStart(text: String, neural: Boolean, note: String = "")
        fun onAmplitude(level: Float)
        fun onSpeechEnd()
    }

    private val ctx = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var listener: Listener? = null
    private var speakJob: Job? = null
    private var currentTrack: AudioTrack? = null
    private var currentPlayer: MediaPlayer? = null
    private val speaking = AtomicBoolean(false)
    private val stopRequested = AtomicBoolean(false)

    fun setListener(l: Listener) {
        listener = l
    }

    fun isSpeaking(): Boolean = speaking.get() || offlineFallback.isSpeaking()

    fun playCue(name: String) {
        offlineFallback.playCue(name)
    }

    fun currentVoiceId(): String {
        val saved = VexiaPrefs.get(ctx, "neural_voice_id", "Aoede")
        return saved.ifBlank { "Aoede" }
    }

    fun setVoiceId(id: String) {
        VexiaPrefs.set(ctx, "neural_voice_id", id.ifBlank { "Aoede" })
    }

    fun speak(text: String, emotion: String = "warm", onDone: (() -> Unit)? = null) {
        val clean = FirebaseAiEngine.cleanForSpeech(text, partial = false)
        if (clean.isBlank()) {
            onDone?.invoke()
            return
        }
        stop()
        stopRequested.set(false)

        speakJob = scope.launch {
            val voice = currentVoiceId()
            val generated = try {
                aiEngine.synthesizeSpeech(clean, voiceName = voice, emotion = emotion)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "Neural voice unavailable: ${t.message}")
                null
            }

            if (stopRequested.get()) return@launch

            if (generated != null && generated.bytes.isNotEmpty()) {
                speaking.set(true)
                main.post { listener?.onSpeechStart(clean, true, "") }
                try {
                    playGeneratedAudio(generated.bytes, generated.mimeType)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e(TAG, "Audio playback failed", t)
                } finally {
                    speaking.set(false)
                    main.post {
                        listener?.onAmplitude(0f)
                        listener?.onSpeechEnd()
                    }
                }
                if (!stopRequested.get()) {
                    main.post { onDone?.invoke() }
                }
            } else if (!stopRequested.get()) {
                val reason = aiEngine.lastTtsError.ifBlank { "TTS neuronal no disponible" }
                Log.w(TAG, "Falling back to local voice: $reason")
                main.post {
                    listener?.onSpeechStart(clean, false, reason)
                    offlineFallback.speak(clean, emotion) {
                        listener?.onAmplitude(0f)
                        listener?.onSpeechEnd()
                        onDone?.invoke()
                    }
                }
            }
        }
    }

    private fun playGeneratedAudio(bytes: ByteArray, mimeType: String) {
        if (isEncodedContainer(bytes, mimeType)) {
            playEncodedBytes(bytes, mimeType)
        } else {
            val rate = parseSampleRate(mimeType) ?: 24_000
            playPcm16Mono(bytes, rate)
        }
    }

    private fun isEncodedContainer(bytes: ByteArray, mimeType: String): Boolean {
        if (mimeType.contains("wav", true) || mimeType.contains("mp3", true) ||
            mimeType.contains("mpeg", true) || mimeType.contains("ogg", true) ||
            mimeType.contains("mp4", true) || mimeType.contains("m4a", true)
        ) return true
        if (bytes.size >= 4) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            val b2 = bytes[2].toInt() and 0xFF
            val b3 = bytes[3].toInt() and 0xFF
            if (b0 == 'R'.code && b1 == 'I'.code && b2 == 'F'.code && b3 == 'F'.code) return true
            if (b0 == 'I'.code && b1 == 'D'.code && b2 == '3'.code) return true
            if (b0 == 0xFF && (b1 and 0xE0) == 0xE0) return true
            if (b0 == 'O'.code && b1 == 'g'.code && b2 == 'g'.code && b3 == 'S'.code) return true
        }
        return false
    }

    private fun parseSampleRate(mimeType: String): Int? {
        val m = Regex("rate=(\\d{4,6})", RegexOption.IGNORE_CASE).find(mimeType) ?: return null
        return m.groupValues[1].toIntOrNull()?.takeIf { it in 8_000..48_000 }
    }

    private fun playPcm16Mono(pcm: ByteArray, sampleRate: Int) {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        currentTrack = track
        try {
            track.play()
            val chunkSize = 2400 // ~50ms a 24kHz mono 16-bit
            var offset = 0
            while (offset < pcm.size && !stopRequested.get()) {
                val len = (pcm.size - offset).coerceAtMost(chunkSize)
                val written = track.write(pcm, offset, len)
                if (written < 0) break
                val amp = computeRms(pcm, offset, len)
                main.post { listener?.onAmplitude(amp) }
                offset += len
            }
            if (!stopRequested.get()) {
                runCatching { track.stop() }
                // Espera breve a que el buffer termine de salir
                val tailMs = ((minBuf.toLong() * 500L) / sampleRate.toLong()).coerceIn(60L, 260L)
                Thread.sleep(tailMs)
            }
        } finally {
            currentTrack = null
            runCatching {
                track.flush()
                track.release()
            }
        }
    }

    private fun playEncodedBytes(bytes: ByteArray, mimeType: String) {
        val ext = when {
            mimeType.contains("mp3", true) || mimeType.contains("mpeg", true) -> "mp3"
            mimeType.contains("ogg", true) -> "ogg"
            else -> "wav"
        }
        val tmp = File(ctx.cacheDir, "vexia_neural_${System.currentTimeMillis()}.$ext")
        FileOutputStream(tmp).use { it.write(bytes) }
        val doneLock = Object()
        val finished = AtomicBoolean(false)

        val mp = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            setDataSource(tmp.absolutePath)
            setOnCompletionListener {
                finished.set(true)
                synchronized(doneLock) { doneLock.notifyAll() }
            }
            setOnErrorListener { _, _, _ ->
                finished.set(true)
                synchronized(doneLock) { doneLock.notifyAll() }
                true
            }
            prepare()
            start()
        }
        currentPlayer = mp

        try {
            var phase = 0f
            while (!finished.get() && !stopRequested.get()) {
                // Pulso armónico suave para el anillo del orbe mientras reproduce MediaPlayer
                phase += 0.45f
                val pulse = (0.35f + 0.42f * kotlin.math.abs(kotlin.math.sin(phase))).coerceIn(0.1f, 0.9f)
                main.post { listener?.onAmplitude(pulse) }
                synchronized(doneLock) { doneLock.wait(65L) }
            }
        } finally {
            currentPlayer = null
            runCatching { mp.stop() }
            runCatching { mp.release() }
            runCatching { tmp.delete() }
        }
    }

    private fun computeRms(pcm: ByteArray, offset: Int, len: Int): Float {
        if (len < 2) return 0f
        val samples = len / 2
        var sumSq = 0.0
        val bb = ByteBuffer.wrap(pcm, offset, samples * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until samples) {
            val s = bb.short.toDouble() / 32768.0
            sumSq += s * s
        }
        val rms = sqrt(sumSq / samples)
        return (rms * 3.4).toFloat().coerceIn(0f, 1f)
    }

    fun stop() {
        stopRequested.set(true)
        speakJob?.cancel()
        speakJob = null
        currentTrack?.let {
            runCatching {
                it.pause()
                it.flush()
                it.stop()
            }
        }
        currentPlayer?.let {
            runCatching { it.stop() }
        }
        offlineFallback.stop()
        if (speaking.getAndSet(false)) {
            main.post {
                listener?.onAmplitude(0f)
                listener?.onSpeechEnd()
            }
        }
    }

    fun shutdown() {
        stop()
        offlineFallback.shutdown()
    }

    companion object {
        private const val TAG = "NeuralVoiceEngine"
    }
}
