package com.nova.asistente.core

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.nova.asistente.data.VexiaPrefs
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Efectos de sonido robóticos futuristas sintetizados en tiempo real (PCM 16-bit mono).
 * Sin dependencias de archivos MP3 externos: funcionan siempre y con latencia mínima.
 */
object SoundEffects {
    private const val SAMPLE_RATE = 24_000

    /** Sonido característico robótico/sci-fi cuando el usuario llama «Vexia, ¿estás ahí?». */
    fun playWakeChime(ctx: Context) {
        if (!VexiaPrefs.uiSounds(ctx)) return
        playSequence(
            listOf(
                Tone(freq = 587.33, endFreq = 880.0, durationMs = 95, gain = 0.28),
                Tone(freq = 1174.66, endFreq = 1318.5, durationMs = 115, gain = 0.24)
            ),
            gapMs = 24
        )
    }

    /** Confirmación suave y tecnológica al ejecutar una acción (ej. enviar mensaje, abrir app). */
    fun playActionAck(ctx: Context) {
        if (!VexiaPrefs.uiSounds(ctx)) return
        playSequence(
            listOf(
                Tone(freq = 659.25, endFreq = 987.77, durationMs = 80, gain = 0.20)
            )
        )
    }

    /** Barrido ascendente cristalino al completar una limpieza real del dispositivo. */
    fun playCleanChime(ctx: Context) {
        if (!VexiaPrefs.uiSounds(ctx)) return
        playSequence(
            listOf(
                Tone(freq = 440.0, endFreq = 660.0, durationMs = 70, gain = 0.20),
                Tone(freq = 660.0, endFreq = 1046.5, durationMs = 110, gain = 0.24),
                Tone(freq = 1046.5, endFreq = 1567.98, durationMs = 130, gain = 0.18)
            ),
            gapMs = 18
        )
    }

    /** Aviso discreto al desactivar escucha o cerrar modo. */
    fun playDismissChime(ctx: Context) {
        if (!VexiaPrefs.uiSounds(ctx)) return
        playSequence(
            listOf(
                Tone(freq = 523.25, endFreq = 349.23, durationMs = 90, gain = 0.16)
            )
        )
    }

    private data class Tone(
        val freq: Double,
        val endFreq: Double,
        val durationMs: Int,
        val gain: Double
    )

    private fun playSequence(tones: List<Tone>, gapMs: Int = 12) {
        Thread({
            val samples = mutableListOf<Short>()
            val gapSamples = (SAMPLE_RATE * gapMs) / 1000
            tones.forEachIndexed { idx, t ->
                val count = (SAMPLE_RATE * t.durationMs) / 1000
                var phase = 0.0
                for (i in 0 until count) {
                    val progress = i.toDouble() / count.coerceAtLeast(1)
                    val curFreq = t.freq + (t.endFreq - t.freq) * progress
                    phase += 2.0 * PI * curFreq / SAMPLE_RATE
                    val attack = (i / 180.0).coerceAtMost(1.0)
                    val decay = exp(-progress * 3.2)
                    // Mezcla de fundamental + armónico sutil para timbre cibernético limpio
                    val wave = sin(phase) * 0.78 + sin(phase * 2.0) * 0.22
                    val s = (wave * t.gain * attack * decay * Short.MAX_VALUE).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    samples.add(s.toShort())
                }
                if (idx < tones.lastIndex) {
                    repeat(gapSamples) { samples.add(0) }
                }
            }
            val pcm = ShortArray(samples.size) { samples[it] }
            val bytes = pcm.size * 2
            runCatching {
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(bytes.coerceAtLeast(2048))
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(pcm, 0, pcm.size)
                track.play()
                val sleepMs = (pcm.size * 1000L / SAMPLE_RATE) + 80L
                Thread.sleep(sleepMs)
                track.stop()
                track.release()
            }
        }, "vexia-sfx").start()
    }
}
