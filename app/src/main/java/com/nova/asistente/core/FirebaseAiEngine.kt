package com.nova.asistente.core

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import com.nova.asistente.data.ChatMessage
import com.nova.asistente.data.VexiaPrefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Motor principal de inteligencia y visión de Vexia vía Firebase AI Logic (sin clave API).
 * - Conversación multi-turno en streaming: gemini-4-hydrogen (LOW) -> failover gemini-3.5-flash-lite (MINIMAL)
 * - Visión por cámara multimodal: describe exactamente lo que ve
 * - Voz neuronal femenina neutra en español: gemini-3.8-flash-tts (sin voz robótica nativa)
 */
class FirebaseAiEngine(context: Context) {
    private val ctx = context.applicationContext

    @Volatile
    var lastError: String = ""
        private set

    @Volatile
    var lastTtsError: String = ""
        private set

    private val ai by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI())
    }

    private fun buildSystemPrompt(name: String, grounding: String): String = """
        Eres $name, una asistente personal de inteligencia artificial de nivel avanzado que vive en el teléfono Android de su usuario.
        Tu personalidad: femenina, cálida, cercana, muy servicial, aguda y con acento español neutro (comprensible en toda Latinoamérica y España).
        Reglas de estilo:
        - Entiendes preguntas naturales, expresiones coloquiales, errores de dictado, ironía y seguimientos de conversación como un modelo de frontera.
        - Responde en texto plano natural (sin asteriscos, sin markdown, sin encabezados, sin listas con símbolos) porque tus respuestas serán leídas en voz alta con tu voz humana.
        - Sé concisa y útil: normalmente 2 a 4 frases fluidas y bien redactadas, salvo que el usuario pida una explicación profunda o un plan detallado.
        - Nunca menciones modelos internos, APIs, tokens, ni que eres un prototipo.
        - Si recibes datos de investigación o recuerdos del usuario, intégralos de manera natural y fiel.
        $grounding
    """.trimIndent()

    private fun buildPrimaryModel(systemPrompt: String) = ai.generativeModel(
        modelName = PRIMARY_MODEL,
        generationConfig = generationConfig {
            temperature = 0.72f
            thinkingConfig = thinkingConfig {
                thinkingLevel = ThinkingLevel.LOW
            }
        },
        systemInstruction = content { text(systemPrompt) }
    )

    private fun buildCodeModel(systemPrompt: String) = ai.generativeModel(
        modelName = PRIMARY_MODEL,
        generationConfig = generationConfig {
            temperature = 0.28f
            thinkingConfig = thinkingConfig {
                thinkingLevel = ThinkingLevel.MEDIUM
            }
        },
        systemInstruction = content { text(systemPrompt) }
    )

    private fun buildFallbackModel(systemPrompt: String) = ai.generativeModel(
        modelName = FALLBACK_MODEL,
        generationConfig = generationConfig {
            temperature = 0.7f
            thinkingConfig = thinkingConfig {
                thinkingLevel = ThinkingLevel.MINIMAL
            }
        },
        systemInstruction = content { text(systemPrompt) }
    )

    @OptIn(PublicPreviewAPI::class)
    private fun buildTtsModel(voiceName: String, modelId: String) = ai.generativeModel(
        modelName = modelId,
        generationConfig = generationConfig {
            responseModalities = listOf(ResponseModality.AUDIO)
            speechConfig = SpeechConfig(voice = Voice(voiceName))
        }
    )

    private fun buildChatHistory(history: List<ChatMessage>): List<Content> =
        history.takeLast(12).map { m ->
            content(role = if (m.role == "user") "user" else "model") {
                text(m.text.take(800))
            }
        }

    /**
     * Prueba real contra Firebase AI Logic sin usar API keys pagas ni Pollinations.
     */
    suspend fun testConnection(): Pair<Boolean, String> {
        return try {
            val out = withTimeout(15_000L) {
                buildFallbackModel("Responde únicamente la palabra OK.").generateContent("Responde solo: OK").text.orEmpty()
            }.trim()
            if (out.isNotBlank()) {
                lastError = ""
                true to "Conectado ($FALLBACK_MODEL)"
            } else {
                lastError = "Respuesta vacía del modelo"
                false to lastError
            }
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException) {
                lastError = "Tiempo agotado (15s)"
                false to lastError
            } else throw e
        } catch (t: Throwable) {
            val detail = formatError(t)
            lastError = detail
            Log.w(TAG, "testConnection failed: $detail", t)
            false to detail
        }
    }

    /**
     * Conversación multi-turno en streaming con failover automático ante timeout o 429/503/504.
     */
    suspend fun streamChat(
        userText: String,
        history: List<ChatMessage>,
        grounding: String,
        onDelta: (String) -> Unit
    ): String {
        val name = VexiaPrefs.assistantName(ctx)
        val sys = buildSystemPrompt(name, grounding)
        val past = buildChatHistory(history)

        return try {
            val out = runStream(buildPrimaryModel(sys), past, userText, PRIMARY_TIMEOUT_MS, onDelta)
            lastError = ""
            out
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException && isTransientFailure(e)) {
                Log.w(TAG, "Primary chat timed out; failing over to $FALLBACK_MODEL")
                try {
                    val out = runStream(buildFallbackModel(sys), past, userText, FALLBACK_TIMEOUT_MS, onDelta)
                    lastError = ""
                    out
                } catch (t2: Throwable) {
                    if (t2 is CancellationException && t2 !is TimeoutCancellationException) throw t2
                    lastError = formatError(t2)
                    throw t2
                }
            } else {
                throw e
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            lastError = formatError(t)
            if (isTransientFailure(t)) {
                Log.w(TAG, "Primary chat transient error ($lastError); failing over to $FALLBACK_MODEL")
                try {
                    val out = runStream(buildFallbackModel(sys), past, userText, FALLBACK_TIMEOUT_MS, onDelta)
                    lastError = ""
                    out
                } catch (t2: Throwable) {
                    if (t2 is CancellationException && t2 !is TimeoutCancellationException) throw t2
                    lastError = formatError(t2)
                    throw t2
                }
            } else {
                throw t
            }
        }
    }

    private suspend fun runStream(
        model: com.google.firebase.ai.GenerativeModel,
        past: List<Content>,
        userText: String,
        timeoutMs: Long,
        onDelta: (String) -> Unit
    ): String {
        val acc = StringBuilder()
        withTimeout(timeoutMs) {
            val chat = model.startChat(past)
            chat.sendMessageStream(userText).collect { chunk ->
                val part = chunk.text
                if (!part.isNullOrEmpty()) {
                    acc.append(part)
                    onDelta(cleanForSpeech(acc.toString(), partial = true))
                }
            }
        }
        return cleanForSpeech(acc.toString(), partial = false)
    }

    /**
     * Arquitecto de código real: genera código limpio, completo y funcional sin placeholders.
     */
    data class CodeResult(
        val language: String,
        val title: String,
        val code: String,
        val explanation: String
    )

    suspend fun generateCode(request: String, languageHint: String = ""): CodeResult {
        val langRule = if (languageHint.isNotBlank()) {
            "Lenguaje solicitado obligatoriamente: $languageHint."
        } else {
            "Elige el lenguaje más adecuado según el pedido (Kotlin, Python, JavaScript, TypeScript, HTML/CSS, SQL, Java o Bash)."
        }
        val sys = """
            Eres un ingeniero de software senior experto en escribir código limpio, seguro, completo y 100% funcional listo para producción.
            $langRule
            Reglas estrictas:
            - NO uses placeholders ni comentarios tipo "// tu código aquí" ni "TODO".
            - Incluye imports necesarios, manejo de errores básico y nombres claros.
            - Responde EXCLUSIVAMENTE usando este formato exacto de marcadores (sin texto fuera de ellos):
            ===LANG===
            <lenguaje en una palabra>
            ===TITLE===
            <título breve en español, max 6 palabras>
            ===SUMMARY===
            <explicación clara en 1 o 2 frases cortas en español neutro, sin markdown, apta para leer en voz alta>
            ===CODE===
            <código completo y funcional sin triples comillas invertidas>
        """.trimIndent()

        val raw = try {
            withTimeout(CODE_TIMEOUT_MS) {
                buildCodeModel(sys).generateContent(request).text.orEmpty()
            }.also { lastError = "" }
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException) {
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    buildFallbackModel(sys).generateContent(request).text.orEmpty()
                }.also { lastError = "" }
            } else throw e
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            lastError = formatError(t)
            if (isTransientFailure(t)) {
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    buildFallbackModel(sys).generateContent(request).text.orEmpty()
                }.also { lastError = "" }
            } else throw t
        }
        return parseCodeResult(raw, languageHint.ifBlank { "CÓDIGO" })
    }

    private fun parseCodeResult(raw: String, fallbackLang: String): CodeResult {
        val text = raw.trim()
        fun extract(startMarker: String, endMarker: String?): String {
            val s = text.indexOf(startMarker)
            if (s < 0) return ""
            val from = s + startMarker.length
            val to = if (endMarker != null) text.indexOf(endMarker, from).takeIf { it >= 0 } ?: text.length else text.length
            return text.substring(from, to).trim()
        }

        val hasMarkers = text.contains("===CODE===")
        if (hasMarkers) {
            val lang = extract("===LANG===", "===TITLE===").ifBlank { fallbackLang }.uppercase()
            val title = extract("===TITLE===", "===SUMMARY===").ifBlank { "Código generado" }
            val summary = cleanForSpeech(
                extract("===SUMMARY===", "===CODE===").ifBlank { "Código listo para copiar y usar." },
                partial = false
            )
            val code = stripCodeFences(extract("===CODE===", null))
            return CodeResult(lang, title, code, summary)
        }

        val fenceMatch = Regex("```([a-zA-Z0-9+#]*)\\s*\\n([\\s\\S]*?)```").find(text)
        return if (fenceMatch != null) {
            val lang = fenceMatch.groupValues[1].ifBlank { fallbackLang }.uppercase()
            val code = fenceMatch.groupValues[2].trim()
            val before = cleanForSpeech(text.substring(0, fenceMatch.range.first), partial = false)
                .take(220)
                .ifBlank { "Código listo para copiar y usar." }
            CodeResult(lang, "Código $lang", code, before)
        } else {
            CodeResult(fallbackLang.uppercase(), "Código generado", text, "Código listo para revisar y copiar.")
        }
    }

    private fun stripCodeFences(raw: String): String {
        var s = raw.trim()
        if (s.startsWith("```")) {
            val nl = s.indexOf('\n')
            if (nl >= 0) s = s.substring(nl + 1)
        }
        if (s.endsWith("```")) {
            s = s.removeSuffix("```")
        }
        return s.trim()
    }

    /**
     * Síntesis verificada para auto-aprendizaje persistente en memoria de largo plazo.
     */
    suspend fun synthesizeSelfLearningInsight(topic: String, webSummary: String): String {
        val sys = "Eres el módulo de consolidación de memoria de Vexia. Resume en 1 o 2 frases muy precisas y verificables en español neutro (sin markdown) el aprendizaje clave sobre el tema dado."
        val prompt = if (webSummary.isNotBlank()) {
            "Tema: $topic\nInformación verificada obtenida en línea:\n$webSummary\n\nEscribe un apunte conciso para guardar en memoria permanente:"
        } else {
            "Tema: $topic\nEscribe un apunte técnico conciso, exacto y útil en 1 o 2 frases para guardar en memoria permanente:"
        }
        val out = try {
            withTimeout(18_000L) {
                buildFallbackModel(sys).generateContent(prompt).text.orEmpty()
            }.also { lastError = "" }
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException) {
                lastError = "Timeout en auto-mejora"
                webSummary.take(240)
            } else throw e
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            lastError = formatError(t)
            webSummary.take(240)
        }
        return cleanForSpeech(out, partial = false).ifBlank { webSummary.take(240) }
    }

    /**
     * Visión multimodal: analiza un fotograma de la cámara y responde exactamente qué ve.
     */
    suspend fun describeImage(bitmap: Bitmap, question: String): String {
        val name = VexiaPrefs.assistantName(ctx)
        val scaled = scaleBitmapForVision(bitmap, maxDim = 1024)
        val sys = buildSystemPrompt(
            name,
            "Estás mirando en tiempo real a través de la cámara del teléfono. " +
                "Describe con total precisión, naturalidad y sin inventar lo que ves exactamente en la imagen."
        )
        val prompt = question.trim().ifBlank {
            "¿Qué ves exactamente en esta imagen? Descríbemelo de forma clara, concreta y natural en español neutro."
        }
        val input = content {
            image(scaled)
            text(prompt)
        }

        val raw = try {
            withTimeout(PRIMARY_TIMEOUT_MS) {
                buildPrimaryModel(sys).generateContent(input).text.orEmpty()
            }.also { lastError = "" }
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException) {
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    buildFallbackModel(sys).generateContent(input).text.orEmpty()
                }.also { lastError = "" }
            } else {
                throw e
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            lastError = formatError(t)
            if (isTransientFailure(t)) {
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    buildFallbackModel(sys).generateContent(input).text.orEmpty()
                }.also { lastError = "" }
            } else {
                throw t
            }
        }
        return cleanForSpeech(raw, partial = false)
    }

    /**
     * Escáner multimodal de documentos, facturas, recetas o capturas de pantalla.
     * Extrae resumen limpio, datos clave y si detecta una fecha/hora la devuelve lista para agendar.
     */
    suspend fun analyzeDocumentImage(bitmap: Bitmap): com.nova.asistente.data.DocAnalysisResult {
        val scaled = scaleBitmapForVision(bitmap, maxDim = 1280)
        val sys = """
            Eres el escáner inteligente de documentos de Vexia. Analiza la imagen con total exactitud (sin inventar datos que no estén visibles).
            Responde EXCLUSIVAMENTE con este formato exacto:
            ===TITLE===
            <tipo o título breve del documento, ej. Factura eléctrica / Captura de chat / Contrato>
            ===SUMMARY===
            <resumen claro en 2 o 3 frases en español neutro, sin markdown, listo para leer en voz alta>
            ===ITEMS===
            <hasta 5 líneas con formato Clave: Valor extraídas del documento (montos, fechas, emisores, totales)>
            ===DATE_ISO===
            <si hay una fecha importante de vencimiento o cita, ponla como YYYY-MM-DD HH:MM; si no, escribe NONE>
        """.trimIndent()
        val input = content {
            image(scaled)
            text("Analiza este documento o captura y extrae la información más importante.")
        }
        val raw = try {
            withTimeout(CODE_TIMEOUT_MS) {
                buildPrimaryModel(sys).generateContent(input).text.orEmpty()
            }.also { lastError = "" }
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException) {
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    buildFallbackModel(sys).generateContent(input).text.orEmpty()
                }.also { lastError = "" }
            } else throw e
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            lastError = formatError(t)
            if (isTransientFailure(t)) {
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    buildFallbackModel(sys).generateContent(input).text.orEmpty()
                }.also { lastError = "" }
            } else throw t
        }
        fun extract(start: String, end: String?): String {
            val s = raw.indexOf(start)
            if (s < 0) return ""
            val from = s + start.length
            val to = if (end != null) raw.indexOf(end, from).takeIf { it >= 0 } ?: raw.length else raw.length
            return raw.substring(from, to).trim()
        }
        val title = extract("===TITLE===", "===SUMMARY===").ifBlank { "Documento analizado" }
        val summary = cleanForSpeech(extract("===SUMMARY===", "===ITEMS==="), partial = false)
            .ifBlank { cleanForSpeech(raw.take(280), partial = false) }
        val itemsRaw = extract("===ITEMS===", "===DATE_ISO===")
        val keyItems = itemsRaw.lines()
            .map { it.trim().trimStart('-', '*', '•').trim() }
            .filter { it.contains(":") }
            .take(5)
            .map {
                val k = it.substringBefore(":").trim().take(24)
                val v = it.substringAfter(":").trim().take(60)
                k to v
            }
        val dateIso = extract("===DATE_ISO===", null).trim()
        val parsedMs = if (dateIso.isNotBlank() && !dateIso.equals("NONE", true)) {
            runCatching {
                java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).parse(dateIso)?.time
            }.getOrNull() ?: runCatching {
                java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(dateIso.take(10))?.time?.plus(9 * 3600_000L)
            }.getOrNull()
        } else null
        return com.nova.asistente.data.DocAnalysisResult(
            title = title,
            summary = summary,
            keyItems = keyItems,
            detectedDateMillis = parsedMs,
            rawText = raw
        )
    }

    /**
     * Traductor bidireccional en vivo de alta naturalidad (sin claves API externas).
     */
    suspend fun translateText(text: String, sourceLang: String, targetLang: String): String {
        val sys = "Eres un intérprete profesional simultáneo. Traduce del $sourceLang al $targetLang de forma natural, exacta y fiel. Devuelve ÚNICAMENTE la traducción final sin comillas ni explicaciones."
        val out = try {
            withTimeout(18_000L) {
                buildFallbackModel(sys).generateContent(text.trim()).text.orEmpty()
            }.also { lastError = "" }
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException) {
                lastError = "Tiempo agotado en traducción"
                ""
            } else throw e
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            lastError = formatError(t)
            ""
        }
        return cleanForSpeech(out, partial = false)
    }

    /**
     * Síntesis de voz neuronal femenina neutra en español.
     * Prueba 3 modelos en cascada y registra el error exacto si ninguno devuelve audio.
     */
    suspend fun synthesizeSpeech(
        text: String,
        voiceName: String = "Aoede",
        emotion: String = "warm"
    ): GeneratedAudio? {
        val spoken = cleanForSpeech(text, partial = false).take(900)
        if (spoken.isBlank()) return null

        val styleHint = when (emotion) {
            "excited" -> "con alegría sutil y cercanía"
            "care" -> "con suavidad, calma y empatía"
            "curious" -> "con interés genuino y calidez"
            "calm" -> "serena, clara y precisa"
            else -> "cálida, servicial y natural"
        }
        val directive =
            "Lee exactamente el siguiente texto en voz alta en español neutro femenino, $styleHint, " +
                "a ritmo conversacional natural y sin añadir palabras ni comentarios:\n$spoken"

        val candidates = listOf(TTS_MODEL, TTS_FALLBACK_MODEL, TTS_LEGACY_MODEL)
        var lastErr = ""
        for (modelId in candidates) {
            try {
                val res = extractAudio(
                    withTimeout(TTS_TIMEOUT_MS) {
                        buildTtsModel(voiceName, modelId).generateContent(directive)
                    }
                )
                if (res != null && res.bytes.isNotEmpty()) {
                    lastTtsError = ""
                    return res
                }
                lastErr = "$modelId no devolvió audio"
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) {
                    lastErr = "$modelId agotó tiempo"
                    Log.w(TAG, "TTS $modelId timed out")
                } else {
                    throw e
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                lastErr = "$modelId: ${formatError(t)}"
                Log.w(TAG, "TTS $lastErr")
            }
        }
        lastTtsError = lastErr
        return null
    }

    private fun extractAudio(response: com.google.firebase.ai.type.GenerateContentResponse): GeneratedAudio? {
        val parts = response.candidates.firstOrNull()?.content?.parts ?: return null
        for (part in parts) {
            if (part is InlineDataPart) {
                val bytes = part.inlineData
                if (bytes.isNotEmpty() && (part.mimeType.startsWith("audio/") || bytes.size > 1000)) {
                    return GeneratedAudio(bytes = bytes, mimeType = part.mimeType)
                }
            }
        }
        return null
    }

    private fun formatError(t: Throwable): String {
        val simple = t.javaClass.simpleName
        val msg = t.message?.replace(Regex("\\s+"), " ")?.trim().orEmpty().take(120)
        return if (msg.isNotBlank()) "$simple: $msg" else simple
    }

    private fun isTransientFailure(t: Throwable): Boolean {
        if (t is TimeoutCancellationException || t is RequestTimeoutException || t is QuotaExceededException) {
            return true
        }
        if (t is ServerException) {
            val msg = t.message.orEmpty()
            if (msg.contains("429") || msg.contains("503") || msg.contains("504") ||
                msg.contains("RESOURCE_EXHAUSTED", ignoreCase = true) ||
                msg.contains("UNAVAILABLE", ignoreCase = true)
            ) {
                return true
            }
        }
        val msg = t.message.orEmpty()
        return msg.contains("429") || msg.contains("503") || msg.contains("504") ||
            msg.contains("timeout", ignoreCase = true)
    }

    private fun scaleBitmapForVision(src: Bitmap, maxDim: Int): Bitmap {
        val largest = max(src.width, src.height)
        val candidate = if (largest <= maxDim) src else {
            val ratio = maxDim.toFloat() / largest.toFloat()
            Bitmap.createScaledBitmap(
                src,
                (src.width * ratio).roundToInt().coerceAtLeast(1),
                (src.height * ratio).roundToInt().coerceAtLeast(1),
                true
            )
        }
        // Asegura que el payload comprimido sea ligero y rápido
        val out = ByteArrayOutputStream()
        candidate.compress(Bitmap.CompressFormat.JPEG, 82, out)
        return candidate
    }

    data class GeneratedAudio(val bytes: ByteArray, val mimeType: String)

    companion object {
        private const val TAG = "FirebaseAiEngine"
        const val PRIMARY_MODEL = "gemini-4-hydrogen"
        const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
        const val TTS_MODEL = "gemini-3.8-flash-tts"
        const val TTS_FALLBACK_MODEL = "gemini-3.8-flash-lite-tts"
        const val TTS_LEGACY_MODEL = "gemini-2.5-flash-preview-tts"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L
        private const val CODE_TIMEOUT_MS = 40_000L
        private const val TTS_TIMEOUT_MS = 22_000L

        val NEURAL_FEMALE_VOICES = listOf(
            NeuralVoicePreset("Aoede", "Aoede · Cálida y servicial"),
            NeuralVoicePreset("Kore", "Kore · Neutra y clara"),
            NeuralVoicePreset("Leda", "Leda · Suave y serena"),
            NeuralVoicePreset("Zephyr", "Zephyr · Ágil y natural")
        )

        fun cleanForSpeech(raw: String, partial: Boolean): String {
            var s = raw
                .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
                .replace(Regex("\\*([^*]+)\\*"), "$1")
                .replace(Regex("^#+\\s*", RegexOption.MULTILINE), "")
                .replace(Regex("`+"), "")
                .replace(Regex("\\s+"), " ")
            if (!partial) s = s.trim()
            return s
        }
    }

    data class NeuralVoicePreset(val id: String, val label: String)
}
