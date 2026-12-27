package com.nova.asistente.core

import android.content.Context
import com.nova.asistente.agents.ResearchResult
import com.nova.asistente.data.BrainMode
import com.nova.asistente.data.ChatMessage
import com.nova.asistente.data.MemoryItem
import com.nova.asistente.data.VexiaPrefs
import com.nova.asistente.engine.ModelInstaller
import com.nova.asistente.engine.NativeLlm
import com.nova.asistente.engine.TokenCallback
import com.nova.asistente.neural.NeuralPrediction
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * Cerebro en cascada de Vexia (sin requerir API paga):
 *   1. Modelo local GGUF vía libnova_llm.so (si hay archivo listo y arquitectura arm64)
 *   2. Endpoint opcional compatible con OpenAI (Groq, OpenAI, OpenRouter, Gemini, n8n…)
 *   3. IA en línea gratuita (Pollinations POST OpenAI-compatible + GET fallback)
 *      enriquecida con Wikipedia/DuckDuckGo (Sub-Agente Investigador) y Memoria coseno
 *   4. Núcleo conversacional local con 11 planes paso a paso, 12 temas KB y seguimientos
 */
class NovaBrain(
    context: Context,
    private val firebaseAi: FirebaseAiEngine = FirebaseAiEngine(context)
) {
    interface StreamCallback {
        fun onStart(source: BrainMode)
        fun onDelta(piece: String)
        fun onDone(full: String, emotion: String, source: BrainMode)
    }

    private val ctx = context.applicationContext
    @Volatile
    private var modelHandle: Long = 0L
    @Volatile
    private var loadedModelPath: String = ""
    private val cancelled = AtomicBoolean(false)
    @Volatile
    private var cloudCoolingUntil = 0L

    fun cancel() {
        cancelled.set(true)
        val h = modelHandle
        if (h != 0L && NativeLlm.isAvailable()) {
            runCatching { NativeLlm.nativeCancel(h) }
        }
    }

    fun activeLocalModelPath(): String {
        val custom = VexiaPrefs.modelPath(ctx)
        if (custom.isNotBlank() && File(custom).isFile) return custom
        return ModelInstaller.readyPath(ctx)
    }

    fun warmup() {
        val path = activeLocalModelPath()
        if (path.isBlank() || !NativeLlm.isAvailable()) return
        if (modelHandle != 0L && loadedModelPath == path) return
        Thread({ ensureLocalLoaded(path) }, "vexia-llm-warm").start()
    }

    @Synchronized
    private fun ensureLocalLoaded(path: String): Long {
        if (!NativeLlm.isAvailable()) return 0L
        if (modelHandle != 0L && loadedModelPath == path) return modelHandle
        if (modelHandle != 0L) {
            runCatching { NativeLlm.nativeFreeModel(modelHandle) }
            modelHandle = 0L
            loadedModelPath = ""
        }
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
        val h = runCatching { NativeLlm.nativeLoadModel(path, 2048, threads) }.getOrDefault(0L)
        if (h != 0L) {
            modelHandle = h
            loadedModelPath = path
        }
        return h
    }

    suspend fun ask(
        userText: String,
        history: List<ChatMessage>,
        research: ResearchResult? = null,
        rankedMemories: List<Pair<MemoryItem, Float>> = emptyList(),
        prediction: NeuralPrediction? = null,
        preferEndpoint: Boolean = false,
        cb: StreamCallback
    ) {
        cancelled.set(false)
        val grounding = buildGroundingBlock(research, rankedMemories, prediction)

        // 1. Endpoint propio / n8n (prioritario cuando el usuario pide explícitamente un flujo n8n)
        val endpoint = VexiaPrefs.llmEndpoint(ctx)
        if (preferEndpoint && endpoint.isNotBlank() && !cancelled.get()) {
            cb.onStart(BrainMode.ENDPOINT)
            val reply = runCatching { callEndpoint(endpoint, userText, history, grounding) }.getOrNull()
            if (!reply.isNullOrBlank() && !cancelled.get()) {
                cb.onDone(reply, detectEmotion(reply), BrainMode.ENDPOINT)
                return
            }
        }

        // 2. Firebase AI Logic (Gemini principal, streaming conversacional real sin API paga)
        if (VexiaPrefs.onlineAiEnabled(ctx) && !cancelled.get()) {
            cb.onStart(BrainMode.CLOUD)
            val reply = try {
                firebaseAi.streamChat(
                    userText = userText,
                    history = history,
                    grounding = grounding,
                    onDelta = { soFar ->
                        if (!cancelled.get()) cb.onDelta(soFar)
                    }
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                android.util.Log.w("NovaBrain", "Firebase AI Logic unavailable: ${t.message}")
                null
            }
            if (!reply.isNullOrBlank() && !cancelled.get()) {
                cb.onDone(reply, detectEmotion(reply), BrainMode.CLOUD)
                return
            }
        }

        // 3. Modelo local GGUF (si está disponible)
        val localPath = activeLocalModelPath()
        if (localPath.isNotBlank() && NativeLlm.isAvailable()) {
            val h = ensureLocalLoaded(localPath)
            if (h != 0L && !cancelled.get()) {
                val reply = runLocalGenerate(h, userText, history, grounding, cb)
                if (!reply.isNullOrBlank()) {
                    val cleaned = cleanLocalReply(reply)
                    if (cleaned.isNotBlank()) {
                        cb.onDone(cleaned, detectEmotion(cleaned), BrainMode.LOCAL_LLM)
                        return
                    }
                }
            }
        }

        // 4. Endpoint propio compatible con OpenAI (opcional)
        if (!preferEndpoint && endpoint.isNotBlank() && !cancelled.get()) {
            cb.onStart(BrainMode.ENDPOINT)
            val reply = runCatching { callEndpoint(endpoint, userText, history, grounding) }.getOrNull()
            if (!reply.isNullOrBlank() && !cancelled.get()) {
                cb.onDone(reply, detectEmotion(reply), BrainMode.ENDPOINT)
                return
            }
        }

        // 5. Respaldo gratuito Pollinations (si aún hay red)
        if (VexiaPrefs.onlineAiEnabled(ctx) && System.currentTimeMillis() >= cloudCoolingUntil && !cancelled.get()) {
            cb.onStart(BrainMode.CLOUD)
            val reply = runCatching { callFreeCloud(userText, history, grounding) }.getOrNull()
            if (!reply.isNullOrBlank() && !cancelled.get()) {
                cb.onDone(reply, detectEmotion(reply), BrainMode.CLOUD)
                return
            }
        }

        // 6. Núcleo local + respaldo directo de investigación si hubo hallazgo
        cb.onStart(BrainMode.LOCAL_CORE)
        val fallback = if (research != null) {
            "${research.summary} (Fuente: ${research.source}). ¿Quieres que profundice en algún punto?"
        } else {
            coreReply(userText, history)
        }
        cb.onDone(fallback, detectEmotion(fallback), BrainMode.LOCAL_CORE)
    }

    private fun buildGroundingBlock(
        research: ResearchResult?,
        rankedMemories: List<Pair<MemoryItem, Float>>,
        prediction: NeuralPrediction?
    ): String {
        val sb = StringBuilder()
        if (prediction != null) {
            sb.append("\nAnálisis neuronal local: intención=")
                .append(prediction.topIntent.labelEs)
                .append(" (").append((prediction.confidence * 100).toInt()).append("%), tono=")
                .append(prediction.emotion)
            if (prediction.concepts.isNotEmpty()) {
                sb.append(", conceptos=").append(prediction.concepts.joinToString(", "))
            }
            sb.append('.')
        }
        if (rankedMemories.isNotEmpty()) {
            sb.append("\nRecuerdos relevantes del usuario:\n")
            rankedMemories.take(5).forEach { (m, _) ->
                sb.append("- ").append(m.text).append('\n')
            }
        }
        if (research != null) {
            sb.append("\nDatos verificados en ").append(research.source)
                .append(" (").append(research.title).append("): ")
                .append(research.summary)
                .append("\nUsa estos datos para responder con precisión.")
        }
        return sb.toString()
    }

    fun testEndpoint(): Pair<Boolean, String> {
        val endpoint = VexiaPrefs.llmEndpoint(ctx)
        if (endpoint.isBlank()) return false to "Sin endpoint configurado"
        return try {
            val out = callEndpoint(endpoint, "Responde solo: listo", emptyList(), "")
            if (!out.isNullOrBlank()) true to "Conectado · ${out.take(60)}"
            else false to "Respuesta vacía del servidor"
        } catch (t: Throwable) {
            false to (t.message ?: "Error de conexión")
        }
    }

    suspend fun testCloud(): Pair<Boolean, String> {
        val (ok, msg) = firebaseAi.testConnection()
        if (ok) return true to "IA en línea activa · $msg"
        val backup = runCatching { callFreeCloud("Di solo: en línea", emptyList(), "") }.getOrNull()
        return if (!backup.isNullOrBlank()) {
            true to "Respaldo web activo (Gemini: $msg)"
        } else {
            false to msg
        }
    }

    private fun runLocalGenerate(
        handle: Long,
        userText: String,
        history: List<ChatMessage>,
        grounding: String,
        cb: StreamCallback
    ): String? {
        return try {
            cb.onStart(BrainMode.LOCAL_LLM)
            val prompt = buildGemmaPrompt(userText, history, grounding)
            val raw = StringBuilder()
            val filter = ThinkFilter()
            NativeLlm.nativeClearKv(handle)
            NativeLlm.nativeGenerate(
                handle,
                prompt,
                240,
                0.7f,
                0.9f,
                40,
                1.1f,
                (System.currentTimeMillis() and 0xFFFF).toInt(),
                TokenCallback { piece ->
                    if (!cancelled.get()) {
                        raw.append(piece)
                        val visible = filter.push(piece)
                        if (visible.isNotEmpty()) cb.onDelta(visible)
                    }
                }
            )
            raw.toString()
        } catch (_: Throwable) {
            null
        }
    }

    private fun buildGemmaPrompt(userText: String, history: List<ChatMessage>, grounding: String): String {
        val name = VexiaPrefs.assistantName(ctx)
        val sys = "Eres $name, la asistente personal inteligente que vive en el teléfono de su usuario. " +
            "Hablas español latinoamericano cálido, natural y directo en 2 a 4 frases cortas.$grounding"
        val sb = StringBuilder()
        sb.append("<start_of_turn>user\n").append(sys).append("\n\n")
        val recent = history.takeLast(4)
        if (recent.isEmpty()) {
            sb.append(userText).append("<end_of_turn>\n<start_of_turn>model\n")
        } else {
            sb.append(recent.first().text).append("<end_of_turn>\n")
            for (i in 1 until recent.size) {
                val m = recent[i]
                val role = if (m.role == "user") "user" else "model"
                sb.append("<start_of_turn>").append(role).append('\n')
                    .append(m.text.take(260)).append("<end_of_turn>\n")
            }
            sb.append("<start_of_turn>user\n").append(userText).append("<end_of_turn>\n<start_of_turn>model\n")
        }
        return sb.toString()
    }

    private fun callEndpoint(
        endpoint: String,
        userText: String,
        history: List<ChatMessage>,
        grounding: String
    ): String? {
        val name = VexiaPrefs.assistantName(ctx)
        val sysPrompt = "Eres $name, una asistente personal autónoma con sub-agentes (planificador, red neuronal local, memoria e investigador). " +
            "Hablas español latinoamericano: cálida, clara, directa y útil (3 a 6 frases).$grounding"

        val messages = JSONArray()
        messages.put(JSONObject().put("role", "system").put("content", sysPrompt))
        for (m in history.takeLast(6)) {
            messages.put(
                JSONObject()
                    .put("role", if (m.role == "user") "user" else "assistant")
                    .put("content", m.text.take(380))
            )
        }
        messages.put(JSONObject().put("role", "user").put("content", userText))

        var model = VexiaPrefs.llmModel(ctx)
        if (model.isBlank()) {
            val host = runCatching { URL(endpoint).host.lowercase(Locale.ROOT) }.getOrDefault("")
            model = when {
                host.contains("groq") -> "llama-3.3-70b-versatile"
                host.contains("openai.com") -> "gpt-4o-mini"
                host.contains("openrouter") -> "meta-llama/llama-3.1-8b-instruct:free"
                host.contains("googleapis") -> "gemini-2.0-flash"
                else -> ""
            }
        }

        val body = JSONObject().apply {
            put("messages", messages)
            if (model.isNotBlank()) put("model", model)
            put("temperature", 0.72)
            put("max_tokens", 650)
            put("stream", false)
            put("input", userText)
            put("text", userText)
            put("message", userText)
        }

        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 35_000
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            val key = VexiaPrefs.llmKey(ctx)
            if (key.isNotBlank()) setRequestProperty("Authorization", "Bearer $key")
        }
        return try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val raw = stream?.bufferedReader(Charsets.UTF_8)?.use(BufferedReader::readText).orEmpty().trim()
            if (code !in 200..299 || raw.isBlank()) return null
            extractReplyText(raw)
        } finally {
            conn.disconnect()
        }
    }

    private fun extractReplyText(raw: String): String {
        return try {
            val j = JSONObject(raw)
            val keys = listOf("reply", "output", "text", "answer", "response", "message", "content", "result")
            for (k in keys) {
                val v = j.opt(k)
                if (v is String && v.isNotBlank()) return v.trim()
            }
            if (j.has("choices")) {
                val first = j.getJSONArray("choices").optJSONObject(0)
                val msg = first?.optJSONObject("message")?.optString("content").orEmpty()
                if (msg.isNotBlank()) return msg.trim()
                val txt = first?.optString("text").orEmpty()
                if (txt.isNotBlank()) return txt.trim()
            }
            if (j.has("output") && j.opt("output") is JSONObject) {
                val o = j.getJSONObject("output")
                for (k in keys) {
                    val v = o.optString(k)
                    if (v.isNotBlank()) return v.trim()
                }
            }
            raw.take(900)
        } catch (_: Throwable) {
            raw.take(900)
        }
    }

    /** IA en línea gratuita sin clave API: POST OpenAI-compatible en Pollinations con fallback GET. */
    private fun callFreeCloud(
        userText: String,
        history: List<ChatMessage>,
        grounding: String
    ): String? {
        val name = VexiaPrefs.assistantName(ctx)
        val sysPrompt = "Eres $name, la asistente personal inteligente que vive en el teléfono de su usuario. " +
            "Tienes un equipo de sub-agentes (planificador, red neuronal local, memoria e investigador). " +
            "Hablas español latinoamericano: cálida, cercana, clara y concreta en 3 a 5 frases cortas.$grounding"

        // 1. Intento POST multi-turno
        val postReply = runCatching {
            val messages = JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", sysPrompt))
                for (m in history.takeLast(6)) {
                    put(
                        JSONObject()
                            .put("role", if (m.role == "user") "user" else "assistant")
                            .put("content", m.text.take(280))
                    )
                }
                put(JSONObject().put("role", "user").put("content", userText))
            }
            val body = JSONObject().apply {
                put("model", "openai")
                put("messages", messages)
                put("temperature", 0.72)
                put("referrer", "vexia")
            }
            val conn = (URL("https://text.pollinations.ai/openai").openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 20_000
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("User-Agent", "Vexia/3.1 (Android; MultiAgent)")
            }
            try {
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val raw = stream?.bufferedReader(Charsets.UTF_8)?.use(BufferedReader::readText).orEmpty().trim()
                if (code == 429 || Regex("free limit|rate limit|too many requests", RegexOption.IGNORE_CASE).containsMatchIn(raw)) {
                    cloudCoolingUntil = System.currentTimeMillis() + 45_000L
                    return@runCatching null
                }
                if (code !in 200..299 || raw.length < 2) null
                else extractReplyText(raw)
            } finally {
                conn.disconnect()
            }
        }.getOrNull()

        if (!postReply.isNullOrBlank()) {
            return cleanCloudPrefix(postReply, name)
        }
        if (System.currentTimeMillis() < cloudCoolingUntil) return null

        // 2. Fallback GET simple
        val hist = if (history.isNotEmpty()) {
            "Conversación reciente:\n" + history.takeLast(4).joinToString("\n") {
                (if (it.role == "user") "Usuario: " else "$name: ") + it.text.take(180)
            } + "\n"
        } else ""
        val prompt = "$sysPrompt\n$hist" + "Usuario: $userText\n$name:"
        val encoded = URLEncoder.encode(prompt.take(1800), "UTF-8")
        val url = "https://text.pollinations.ai/$encoded?model=openai&referrer=vexia"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 18_000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "Vexia/3.1 (Android)")
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use(BufferedReader::readText).orEmpty().trim()
            if (code == 429 || Regex("free limit|rate limit|too many requests", RegexOption.IGNORE_CASE).containsMatchIn(body)) {
                cloudCoolingUntil = System.currentTimeMillis() + 45_000L
                return null
            }
            if (code !in 200..299 || body.length < 2) return null
            cleanCloudPrefix(body, name)
        } finally {
            conn.disconnect()
        }
    }

    private fun cleanCloudPrefix(body: String, name: String): String {
        return body.replace(Regex("^\\s*(Vexia|Asistente|Assistant|$name)\\s*:\\s*", RegexOption.IGNORE_CASE), "")
            .trim('"', '«', '»', ' ', '\n')
    }

    /** Núcleo conversacional local con planes paso a paso, base de conocimiento y seguimientos. */
    fun coreReply(instruction: String, history: List<ChatMessage>): String {
        val low = norm(instruction)
        val name = VexiaPrefs.assistantName(ctx)
        val seed = abs(instruction.hashCode())

        return when {
            low.containsAny("adios", "chao", "hasta luego", "nos vemos", "eso es todo", "ya terminamos", "buenas noches") ->
                pick(seed, listOf(
                    "Ha sido un gusto. Aquí me tienes cuando quieras.",
                    "Listo. Descansa, que yo me quedo por aquí.",
                    "Nos hablamos luego. Cuídate."
                ))
            low.containsAny("gracias", "te agradezco", "mil gracias") ->
                pick(seed, listOf(
                    "Con gusto. ¿Seguimos con algo más?",
                    "Para eso estoy. ¿Te ayudo en otra cosa?",
                    "De nada, de verdad."
                ))
            low.containsAny("quien eres", "como te llamas", "cual es tu nombre", "que eres", "que puedes hacer") ->
                "Soy $name, tu asistente personal con 6 agentes y una red neuronal local. Vivo en tu teléfono, tengo voz propia y puedo conversar contigo, investigar en internet sin pagar claves API, controlar el equipo y recordar lo que me pidas."
            low.containsAny("hola", "buenas", "hey", "saludos", "que tal", "como estas", "como va tu dia") ->
                pick(seed, listOf(
                    "¡Hola! Aquí estoy. ¿Qué quieres resolver hoy?",
                    "¡Hola! Qué bueno escucharte. Cuéntame, ¿en qué te ayudo?",
                    "Hola, ¿cómo va tu día? Dime en qué te acompaño."
                ))
            low.containsAny("cansad", "estresad", "triste", "ansios", "agotad", "no puedo mas", "desanimad") ->
                pick(seed, listOf(
                    "Vaya, siento que estés así. Vamos a bajarle: respira, y dime solo una cosa que te esté pesando ahora mismo. La miramos entre los dos.",
                    "Te escucho. A veces el día se hace cuesta arriba y no hace falta tener la solución para empezar. ¿Qué es lo que más te está costando hoy?",
                    "Estoy contigo. Antes de resolver nada: ¿dormiste, comiste y tomaste agua? A veces el problema se siente más grande cuando el cuerpo está agotado."
                ))
            low.containsAny("feliz", "content", "genial", "excelente", "muy bien", "super bien") ->
                pick(seed, listOf(
                    "¡Eso me alegra de verdad! Cuéntame qué pasó.",
                    "¡Qué bueno! Me contagias. ¿Qué fue lo mejor del día?"
                ))
            low.containsAny("te quiero", "eres la mejor", "me encantas", "buen trabajo") ->
                pick(seed, listOf(
                    "Me sacas una sonrisa. Yo también disfruto estar contigo.",
                    "Gracias, eso significa mucho viniendo de ti. ¿Qué hacemos ahora?"
                ))
            low.containsAny("chiste", "hazme reir", "algo divertido") ->
                pick(seed, listOf(
                    "Te va uno: mi reloj me dijo que no tenía tiempo para mí. Ocupadísimo el hombre. ¿Sonrió?",
                    "Un caracol le dice a otro: «vamos rápido que se nos hace tarde». ¿Y pa' qué? Si llevamos tres días en la misma hoja.",
                    "Le pregunté a la IA si podía reemplazarme… y me contestó que primero aprendiera a callarme. Sigo practicando."
                ))
            low.containsAny("que hora", "hora es", "dime la hora") -> {
                val h = SimpleDateFormat("h:mm a", Locale("es")).format(Date())
                "Son las $h. ¿Tienes algo pendiente ahora?"
            }
            low.containsAny("que dia", "fecha", "a cuanto estamos", "que fecha") -> {
                val d = SimpleDateFormat("EEEE d 'de' MMMM 'de' yyyy", Locale("es")).format(Date())
                "Hoy es $d."
            }
            else -> {
                val plan = PLANS.firstOrNull { it.kw.containsMatchIn(low) }
                val kb = KB.firstOrNull { it.kw.containsMatchIn(low) }
                val pureFollow = Regex("^(y )?(por que|porque|dame un ejemplo|un ejemplo|ejemplo|mas simple|en una frase|no entendi|no entiendo|explicame mejor|otra vez|otra opcion|otra alternativa|continua|y luego|a que te refieres)[\\s¿?.!]*$").matches(low) ||
                    (low.split(Regex("\\s+")).size <= 4 && Regex("(ejemplo|por que|simpl|entendi|otra opcion)").containsMatchIn(low))

                when {
                    plan != null && !pureFollow -> {
                        val s = plan.steps
                        "Para ${plan.name} haría esto, en orden: ${s[0]} ${s[1]} ${s[2]} ${s[3]} ¿Quieres que profundice en alguno de los cuatro?"
                    }
                    kb != null -> "${kb.text} ¿Quieres que profundice o que te lo explique con una comparación?"
                    else -> {
                        val follow = followUpReply(low, history)
                        if (follow != null) return follow
                        when {
                            Regex("(explica|explicame|como funciona|por que|razona|analiza|compara|ensename|ayudame a entender)").containsMatchIn(low) ->
                                pick(seed, listOf(
                                    "Vamos por partes. Primero dime para qué lo necesitas: si es para decidir, me basta con dos datos; si es para aprender, lo vemos completo. ¿Cuál de los dos?",
                                    "Te lo explico de lo simple a lo complejo: qué es, cómo funciona y dónde suele fallar. Dime el tema exacto y arranco por el principio.",
                                    "Para que quede claro necesito saber tu punto de partida. ¿Ya sabes algo del tema o empezamos desde cero?"
                                ))
                            Regex("(ayudame|necesito ayuda|que hago|que puedo hacer|aconsejame|dame un consejo|recomiendame)").containsMatchIn(low) ->
                                pick(seed, listOf(
                                    "Claro que sí. Dime dos cosas: qué quieres lograr y cuánto tiempo tienes. Con eso te armo un plan corto y realista.",
                                    "Vamos a ello. Cuéntame la situación con tus palabras, sin ordenarla; yo la ordeno contigo.",
                                    "Estoy contigo. ¿Es algo práctico (hacer, ir, organizar) o algo para pensar en voz alta?"
                                ))
                            else -> pick(seed, listOf(
                                "Te sigo. ¿Qué es lo que más te importa de eso ahora mismo?",
                                "Entiendo. Y si tuvieras que quedarte con una sola parte de eso, ¿cuál sería?",
                                "Bien, vamos despacio. ¿Qué has intentado ya?",
                                "Cuéntame un poco más, que quiero ayudarte bien y no adivinar."
                            ))
                        }
                    }
                }
            }
        }
    }

    private fun followUpReply(low: String, history: List<ChatMessage>): String? {
        val prevUsers = history.filter { it.role == "user" }
        val topic = if (prevUsers.size >= 2) norm(prevUsers[prevUsers.size - 2].text) else norm(prevUsers.lastOrNull()?.text.orEmpty())
        val lastAssistant = history.lastOrNull { it.role == "assistant" }?.text.orEmpty()

        if (Regex("ejemplo|ejemplos").containsMatchIn(low)) {
            return when {
                Regex("semana|organiz").containsMatchIn(topic) ->
                    "Ejemplo concreto: hoy anotas las tres cosas importantes en el calendario, mañana dedicas el primer bloque de 90 minutos a la más difícil y el jueves usas el hueco libre para lo atrasado."
                Regex("dinero|ahorr").containsMatchIn(topic) ->
                    "Ejemplo real: si ganas 100, apartas 10 el mismo día que te pagan, vives con 90 y anotas en qué se fue la semana. Con eso sabes qué recortar sin adivinar."
                Regex("dormir").containsMatchIn(topic) ->
                    "Ejemplo: acuéstate a las 11, pantallas fuera a las 10, sin café después de las 2, y mañana te levantas a la misma hora aunque hayas dormido mal. En una semana el cuerpo se ajusta solo."
                else ->
                    "Te lo aterrizo: elige una sola cosa de lo que hablamos, ponle día y hora, y hazla en versión pequeña hoy. Lo pequeño hecho enseña más que lo grande planeado."
            }
        }
        if (Regex("por que|porque|a que te refieres|a que se debe").containsMatchIn(low)) {
            return if (lastAssistant.isNotBlank()) {
                val hasPlan = PLANS.any { it.kw.containsMatchIn(topic) }
                val body = if (hasPlan) {
                    "el orden hace la mitad del trabajo: sin prioridades claras todo compite al mismo tiempo y nada avanza."
                } else {
                    "cada paso cambia la información que tienes: lo que hoy parece la decisión grande suele ser una serie de decisiones pequeñas."
                }
                "Porque $body ¿Te sirve que lo veamos con tu caso concreto?"
            } else {
                "La razón de fondo es que el resultado depende más de la constancia que del impulso. ¿Quieres que lo conectemos con lo que me contabas?"
            }
        }
        if (Regex("mas simple|resum|en una frase|no entendi|no entiendo|explicame mejor|otra vez").containsMatchIn(low)) {
            return if (lastAssistant.isNotBlank()) {
                val first = lastAssistant.split(Regex("(?<=[.!?])\\s+")).firstOrNull().orEmpty().trimEnd('.')
                "En una frase: $first. Y si quieres, empezamos por la parte más pequeña."
            } else {
                "Te lo digo simple: dime qué quieres lograr y te digo el primer paso de hoy. Nada más."
            }
        }
        if (Regex("otra opcion|otra alternativa|algo diferente|y si no").containsMatchIn(low)) {
            return "Otra vía: en vez de cambiar todo el plan, cambia una sola pieza y observa el resultado una semana. Si mejora, la sostienes; si no, ya sabes qué no repetir."
        }
        return null
    }

    private fun pick(seed: Int, options: List<String>): String = options[seed % options.size]
    private fun String.containsAny(vararg words: String): Boolean = words.any { this.contains(it) }

    private fun cleanLocalReply(raw: String): String {
        return raw
            .replace(Regex("<think>[\\s\\S]*?</think>"), "")
            .replace("<end_of_turn>", "")
            .replace("<start_of_turn>model", "")
            .replace("<start_of_turn>user", "")
            .replace(Regex("^\\s*(Vexia|Model|Assistant)\\s*:\\s*", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    private class ThinkFilter {
        private var inThink = false
        private val buf = StringBuilder()

        fun push(piece: String): String {
            buf.append(piece)
            val s = buf.toString()
            if (s.contains("<think>")) {
                inThink = true
                buf.setLength(0)
                return ""
            }
            if (inThink) {
                val end = s.indexOf("</think>")
                if (end >= 0) {
                    inThink = false
                    val rest = s.substring(end + 8)
                    buf.setLength(0)
                    return rest
                }
                return ""
            }
            buf.setLength(0)
            return s.replace("<end_of_turn>", "")
        }
    }

    private data class PlanEntry(val kw: Regex, val name: String, val steps: List<String>)
    private data class KbEntry(val kw: Regex, val text: String)

    companion object {
        private val PLANS = listOf(
            PlanEntry(
                Regex("semana|organiz|agenda|horario|productiv|tiempo libre|no me alcanza el tiempo"),
                "organizar tu semana",
                listOf(
                    "Elige las tres cosas que de verdad importan esta semana y ponles día y hora fija.",
                    "Mete el resto en bloques de 90 minutos con 15 de pausa: el cerebro rinde más así.",
                    "Deja libre la tarde del jueves o del viernes para lo que se atrase.",
                    "El domingo, diez minutos: qué se cumplió, qué se mueve y qué se borra sin culpa."
                )
            ),
            PlanEntry(
                Regex("estudiar|examen|aprender|memoriz|concentr"),
                "estudiar mejor",
                listOf(
                    "Parte el tema en bloques de 25 minutos y, al final de cada uno, recita en voz alta lo que recuerdas.",
                    "Estudia en tres pasadas: hoy entiendes, mañana repasas y en dos días te examinas.",
                    "Lo que no puedas explicar con tus palabras todavía no lo sabes: vuelve justo ahí.",
                    "Duerme bien la noche anterior: sin sueño el repaso no se guarda."
                )
            ),
            PlanEntry(
                Regex("ahorr|dinero|plata|presupuesto|deuda|gast"),
                "ordenar tu dinero",
                listOf(
                    "Anota una semana de gastos reales, sin juzgarte: ahí aparece lo que no ves.",
                    "Separa primero lo que ahorras y después lo que gastas.",
                    "Automatiza una transferencia pequeña el mismo día que cobras.",
                    "Revisa suscripciones y pagos recurrentes: casi siempre hay dos o tres que ya no usas."
                )
            ),
            PlanEntry(
                Regex("dormir|insomnio|no puedo dormir|descanso|cansancio"),
                "dormir mejor",
                listOf(
                    "Misma hora para acostarte y levantarte, incluso el fin de semana.",
                    "Luz baja y pantallas fuera una hora antes de dormir.",
                    "Si te desvelas, levántate en penumbra y vuelve a la cama cuando sientas sueño.",
                    "Sin cafeína después de las dos de la tarde."
                )
            ),
            PlanEntry(
                Regex("ejercicio|entrenar|gimnasio|bajar de peso|ponerme en forma|correr"),
                "empezar a entrenar",
                listOf(
                    "Empieza con tres días por semana y veinte minutos constantes.",
                    "Cada sesión: algo de fuerza (sentadillas, flexiones) y caminata rápida o trote.",
                    "Anota cada día entrenado: ver la cadena crecer sostiene el hábito.",
                    "Prioriza proteína y verduras en tus comidas principales."
                )
            ),
            PlanEntry(
                Regex("decidir|decision|no se que hacer|duda|elegir entre|dos opciones"),
                "decidir",
                listOf(
                    "Escribe las opciones en dos columnas: qué ganas y qué pierdes en cada una.",
                    "Pregúntate cuál elegirías si nadie fuera a juzgarte.",
                    "Si es reversible, elige rápido y prueba; si es irreversible, date un día y decide.",
                    "Si no puedes decidir hoy, define exactamente cuándo vas a decidir."
                )
            ),
            PlanEntry(
                Regex("trabajo|empleo|negocio|emprend|cliente|jefe|renunci"),
                "tu trabajo",
                listOf(
                    "Aclara qué resultado te están pagando de verdad y trabaja primero en eso.",
                    "Protege en el calendario las tres tareas que más valor dan a la semana.",
                    "Lo que se repite se automatiza o delega; lo que no mueve nada se elimina.",
                    "Ten siempre claro qué quieres estar haciendo en un año."
                )
            ),
            PlanEntry(
                Regex("proyecto|idea|app|negocio nuevo|emprender algo|crear algo"),
                "tu proyecto",
                listOf(
                    "Escribe en una frase qué problema resuelve y para quién.",
                    "Define la versión más pequeña que ya sirva para algo y hazla esta semana.",
                    "Enséñasela a tres personas reales y escucha dónde se traban.",
                    "Construye encima de lo que pidieron, no solo de lo que imaginaste."
                )
            ),
            PlanEntry(
                Regex("viaj|mudanza|mudarme|migrar|irme a"),
                "tu viaje",
                listOf(
                    "Define fechas y presupuesto total antes de mirar opciones.",
                    "Reserva lo importante (vuelo, alojamiento, papeles) y deja lo demás flexible.",
                    "Prepara lista de documentos y una copia digital de todo.",
                    "Los primeros días camina la zona y ubica mercado, farmacia y transporte."
                )
            ),
            PlanEntry(
                Regex("comer|dieta|receta|cocina|comida"),
                "comer mejor",
                listOf(
                    "Elige tres desayunos, tres almuerzos y tres cenas simples que sepas cocinar.",
                    "Compra una vez por semana con lista basada en esas recetas.",
                    "Mitad del plato verdura, un cuarto proteína y un cuarto carbohidrato.",
                    "Deja preparado el domingo lo que puedas: lo listo se come."
                )
            ),
            PlanEntry(
                Regex("orden|limpi|mi casa|desorden"),
                "ordenar tu espacio",
                listOf(
                    "Empieza por una sola superficie: la victoria pequeña arrastra.",
                    "Todo lo que no uses en un año, a una caja con fecha.",
                    "Cada cosa con un sitio fijo; si no tiene sitio, sobra.",
                    "Diez minutos antes de dormir devuelves todo a su lugar."
                )
            )
        )

        private val KB = listOf(
            KbEntry(Regex("inteligencia artificial|\\bia\\b|modelo de lenguaje|chatgpt"), "La inteligencia artificial es software que aprende patrones de muchísimos ejemplos y los usa para responder o decidir. Un modelo de lenguaje predice palabra por palabra cuál es la más probable según el contexto."),
            KbEntry(Regex("internet|red de redes|http|dns"), "Internet es una red de redes: millones de equipos hablando el mismo protocolo. Cuando pides una página, el DNS traduce su nombre a dirección y el servidor te envía el contenido en paquetes."),
            KbEntry(Regex("gravedad|atraccion de la tierra"), "La gravedad es la deformación del espacio-tiempo por la masa: la Tierra curva el espacio y los cuerpos siguen esa curva. Por eso la Luna orbita sin caer de golpe."),
            KbEntry(Regex("electricidad|corriente|voltaje"), "La electricidad es movimiento ordenado de electrones. El voltaje es el empujón, la corriente cuántos pasan por segundo y la resistencia cuánto se frena el paso."),
            KbEntry(Regex("inflacion|precios suben|poder adquisitivo"), "La inflación es la subida general y sostenida de precios: lo mismo cuesta más y tu dinero compra menos. Suele nacer de exceso de dinero o costos en aumento."),
            KbEntry(Regex("cerebro|neuronas|memoria humana"), "El cerebro tiene unos 86.000 millones de neuronas conectadas por sinapsis. Recordar no es abrir un archivo: reconstruyes el recuerdo y lo consolidas al dormir."),
            KbEntry(Regex("sueno|por que dormimos|fases del sueno"), "Dormir es cuando el cerebro limpia desechos, ordena lo aprendido y regula el ánimo en ciclos de unos 90 minutos."),
            KbEntry(Regex("agujero negro"), "Un agujero negro es una región donde la materia se concentró tanto que ni la luz escapa de su horizonte de sucesos."),
            KbEntry(Regex("fotosintesis|plantas producen oxigeno"), "En la fotosíntesis la planta usa agua, CO2 y luz para fabricar azúcar y liberar oxígeno."),
            KbEntry(Regex("adn|genetica|genoma"), "El ADN es el manual de instrucciones de un ser vivo escrito con cuatro letras (A, C, G, T); los genes indican cómo fabricar proteínas."),
            KbEntry(Regex("tiempo (es|fue)|que es el tiempo|relatividad"), "En la relatividad de Einstein el tiempo depende de la velocidad y la gravedad: cuanto más rápido te mueves o cerca de una masa estás, más lento pasa tu reloj."),
            KbEntry(Regex("democracia|politica|gobierno"), "La democracia es un mecanismo para cambiar de gobernantes sin violencia, basado en reglas iguales para todos, elecciones limpias y poder dividido.")
        )

        fun norm(input: String): String {
            val nfd = Normalizer.normalize(input.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            return nfd.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "").trim()
        }

        fun isCodingRequest(low: String): Boolean {
            return Regex(
                "(escribe(?:me)? (?:un |el )?codigo|haz(?:me)? (?:un |una )?(?:script|funcion|programa|clase|codigo|api|pagina html|consulta sql)|" +
                    "crea(?:me)? (?:un |una )?(?:script|funcion|programa|clase|codigo|app|componente)|" +
                    "genera(?:me)? (?:un )?codigo|programa(?:me)? (?:un|una|en)|codigo en (?:kotlin|python|javascript|js|typescript|html|css|sql|java|bash|c\\+\\+)|" +
                    "depura|arregla este codigo|corrige este codigo|refactoriza|script de python|funcion en kotlin|consulta sql)"
            ).containsMatchIn(low)
        }

        fun detectEmotion(text: String): String {
            val low = norm(text)
            return when {
                low.isEmpty() -> "warm"
                Regex("(!|wow|increible|genial|bravo|felicidades|excelente)").containsMatchIn(low) -> "excited"
                Regex("(triste|lo siento|calma|tranquil|descansa|respira|duele)").containsMatchIn(low) -> "care"
                low.contains("?") -> "curious"
                Regex("(ok|listo|hecho|correcto|claro)").containsMatchIn(low) -> "calm"
                else -> "warm"
            }
        }
    }
}
