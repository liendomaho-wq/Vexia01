package com.nova.asistente.neural

import android.content.Context
import com.nova.asistente.data.MemoryItem
import com.nova.asistente.data.VexiaPrefs
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.random.Random

/** Clases de intención que clasifica la red neuronal local de Vexia. */
enum class NeuralIntent(val labelEs: String) {
    CONVERSATION("Conversación"),
    RESEARCH_FACT("Investigación"),
    PLAN_STRATEGY("Planificación"),
    ACTION_DEVICE("Control del equipo"),
    ACTION_COMM("Comunicación"),
    ACTION_TIME("Tiempo y alarmas"),
    MEMORY_SAVE("Guardar memoria"),
    MEMORY_QUERY("Consultar memoria"),
    MATH_CALC("Cálculo exacto"),
    WEATHER_FX("Clima y divisas"),
    EMOTIONAL_SUPPORT("Apoyo emocional"),
    SYSTEM_HELP("Guía y sistema")
}

data class NeuralPrediction(
    val topIntent: NeuralIntent,
    val confidence: Float,
    val topProbabilities: List<Pair<NeuralIntent, Float>>,
    val emotion: String,
    val concepts: List<String>,
    val embeddingNorm: Float,
    val complexityScore: Float,
    val needsResearch: Boolean,
    val needsPlanning: Boolean,
    val trainingSamples: Int
)

data class NeuralTelemetry(
    val architecture: String,
    val totalParameters: Int,
    val learnedSamples: Int,
    val lastIntent: String,
    val lastConfidence: Float,
    val lastEmotion: String,
    val lastTop3: List<Pair<String, Float>>,
    val avgActivation: Float
)

/**
 * Red neuronal real en el dispositivo (MLP 64 -> 32 -> 16 -> 12 con ReLU + Softmax)
 * escrita en Kotlin puro, sin librerías pesadas ni claves de API.
 * Incluye aprendizaje continuo por retropropagación (SGD) y ranking semántico de recuerdos.
 */
class VexiaNeuralNet(private val ctx: Context) {
    private val inDim = 64
    private val h1Dim = 32
    private val h2Dim = 16
    private val outDim = NeuralIntent.entries.size

    private var w1 = Array(h1Dim) { FloatArray(inDim) }
    private var b1 = FloatArray(h1Dim)
    private var w2 = Array(h2Dim) { FloatArray(h1Dim) }
    private var b2 = FloatArray(h2Dim)
    private var w3 = Array(outDim) { FloatArray(h2Dim) }
    private var b3 = FloatArray(outDim)

    @Volatile
    private var initialized = false
    @Volatile
    var learnedSamples: Int = 0
        private set
    @Volatile
    private var lastTelemetry = NeuralTelemetry(
        architecture = "MLP 64 → 32 → 16 → 12",
        totalParameters = inDim * h1Dim + h1Dim + h1Dim * h2Dim + h2Dim + h2Dim * outDim + outDim,
        learnedSamples = 0,
        lastIntent = "Conversación",
        lastConfidence = 0f,
        lastEmotion = "warm",
        lastTop3 = emptyList(),
        avgActivation = 0f
    )

    fun ensureTrained() {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            if (!loadWeights()) {
                initXavierWeights()
                trainOnBootstrapDataset()
                saveWeights()
            }
            initialized = true
        }
    }

    private fun initXavierWeights() {
        val rng = Random(42_310)
        val s1 = sqrt(2f / inDim)
        val s2 = sqrt(2f / h1Dim)
        val s3 = sqrt(2f / h2Dim)
        for (i in 0 until h1Dim) {
            b1[i] = 0.01f
            for (j in 0 until inDim) w1[i][j] = (rng.nextFloat() * 2f - 1f) * s1
        }
        for (i in 0 until h2Dim) {
            b2[i] = 0.01f
            for (j in 0 until h1Dim) w2[i][j] = (rng.nextFloat() * 2f - 1f) * s2
        }
        for (i in 0 until outDim) {
            b3[i] = 0f
            for (j in 0 until h2Dim) w3[i][j] = (rng.nextFloat() * 2f - 1f) * s3
        }
    }

    private fun trainOnBootstrapDataset() {
        val dataset = bootstrapDataset()
        val lr = 0.085f
        repeat(18) {
            for ((phrase, intent) in dataset) {
                val x = vectorize(phrase)
                backpropStep(x, intent.ordinal, lr)
            }
        }
        learnedSamples = dataset.size
    }

    /** Clasifica una frase del usuario y genera métricas completas de activación neuronal. */
    fun analyze(text: String): NeuralPrediction {
        ensureTrained()
        val x = vectorize(text)
        val (h1, h2, probs) = forward(x)

        val indexed = probs.mapIndexed { idx, p -> NeuralIntent.entries[idx] to p }
            .sortedByDescending { it.second }
        val top = indexed.first()
        val concepts = extractConcepts(text)
        val emotion = inferEmotion(text, top.first)
        val norm = sqrt(x.fold(0f) { acc, v -> acc + v * v })
        val wordsCount = normText(text).split(Regex("\\s+")).count { it.isNotBlank() }
        val complexity = ((wordsCount / 14f) * 0.55f + (concepts.size / 6f) * 0.45f).coerceIn(0.08f, 1f)

        val low = normText(text)
        val needsResearch = top.first == NeuralIntent.RESEARCH_FACT ||
            Regex("(quien (es|fue)|que es|que son|definicion|historia de|cuando (nacio|fue)|donde (esta|queda)|capital de|como funciona|noticias|actual)").containsMatchIn(low)
        val needsPlanning = top.first == NeuralIntent.PLAN_STRATEGY ||
            complexity > 0.62f ||
            Regex("(plan|pasos|estrategia|compar|organiza|analiza|proyecto|ayudame a decidir)").containsMatchIn(low)

        val avgAct = (h1.average().toFloat() + h2.average().toFloat()) * 0.5f
        lastTelemetry = lastTelemetry.copy(
            learnedSamples = learnedSamples,
            lastIntent = top.first.labelEs,
            lastConfidence = top.second,
            lastEmotion = emotion,
            lastTop3 = indexed.take(3).map { it.first.labelEs to it.second },
            avgActivation = avgAct
        )

        return NeuralPrediction(
            topIntent = top.first,
            confidence = top.second,
            topProbabilities = indexed.take(4),
            emotion = emotion,
            concepts = concepts,
            embeddingNorm = norm,
            complexityScore = complexity,
            needsResearch = needsResearch,
            needsPlanning = needsPlanning,
            trainingSamples = learnedSamples
        )
    }

    /** Aprendizaje en línea (SGD) cuando el usuario confirma o corrige la clasificación. */
    fun learnExample(text: String, intent: NeuralIntent, strength: Int = 3) {
        ensureTrained()
        val x = vectorize(text)
        synchronized(this) {
            repeat(strength.coerceIn(1, 6)) {
                backpropStep(x, intent.ordinal, 0.06f)
            }
            learnedSamples += 1
            lastTelemetry = lastTelemetry.copy(learnedSamples = learnedSamples)
            saveWeights()
        }
    }

    fun telemetry(): NeuralTelemetry {
        ensureTrained()
        return lastTelemetry
    }

    /** Ordena recuerdos por similitud coseno usando los vectores semánticos locales. */
    fun rankMemories(query: String, memories: List<MemoryItem>, topK: Int = 5): List<Pair<MemoryItem, Float>> {
        if (memories.isEmpty()) return emptyList()
        val qVec = vectorize(query)
        return memories.map { m ->
            m to cosineSimilarity(qVec, vectorize(m.text))
        }.sortedByDescending { it.second }
            .filterIndexed { idx, pair -> idx == 0 || pair.second > 0.12f }
            .take(topK)
    }

    private fun forward(x: FloatArray): Triple<FloatArray, FloatArray, FloatArray> {
        val h1 = FloatArray(h1Dim)
        for (i in 0 until h1Dim) {
            var sum = b1[i]
            val row = w1[i]
            for (j in 0 until inDim) sum += row[j] * x[j]
            h1[i] = max(0f, sum)
        }
        val h2 = FloatArray(h2Dim)
        for (i in 0 until h2Dim) {
            var sum = b2[i]
            val row = w2[i]
            for (j in 0 until h1Dim) sum += row[j] * h1[j]
            h2[i] = max(0f, sum)
        }
        val logits = FloatArray(outDim)
        var maxLogit = Float.NEGATIVE_INFINITY
        for (i in 0 until outDim) {
            var sum = b3[i]
            val row = w3[i]
            for (j in 0 until h2Dim) sum += row[j] * h2[j]
            logits[i] = sum
            if (sum > maxLogit) maxLogit = sum
        }
        val probs = FloatArray(outDim)
        var expSum = 0f
        for (i in 0 until outDim) {
            val e = exp((logits[i] - maxLogit).coerceIn(-30f, 30f))
            probs[i] = e
            expSum += e
        }
        val inv = if (expSum > 1e-8f) 1f / expSum else 1f / outDim
        for (i in 0 until outDim) probs[i] *= inv
        return Triple(h1, h2, probs)
    }

    private fun backpropStep(x: FloatArray, targetIdx: Int, lr: Float) {
        val (h1, h2, probs) = forward(x)
        val dOut = FloatArray(outDim) { i -> probs[i] - if (i == targetIdx) 1f else 0f }

        val dH2 = FloatArray(h2Dim)
        for (i in 0 until outDim) {
            val g = dOut[i]
            b3[i] -= lr * g
            val row = w3[i]
            for (j in 0 until h2Dim) {
                dH2[j] += row[j] * g
                row[j] -= lr * g * h2[j]
            }
        }
        for (j in 0 until h2Dim) if (h2[j] <= 0f) dH2[j] = 0f

        val dH1 = FloatArray(h1Dim)
        for (i in 0 until h2Dim) {
            val g = dH2[i]
            if (g == 0f) continue
            b2[i] -= lr * g
            val row = w2[i]
            for (j in 0 until h1Dim) {
                dH1[j] += row[j] * g
                row[j] -= lr * g * h1[j]
            }
        }
        for (j in 0 until h1Dim) if (h1[j] <= 0f) dH1[j] = 0f

        for (i in 0 until h1Dim) {
            val g = dH1[i]
            if (g == 0f) continue
            b1[i] -= lr * g
            val row = w1[i]
            for (j in 0 until inDim) {
                if (x[j] != 0f) row[j] -= lr * g * x[j]
            }
        }
    }

    /** Vectorizador híbrido de palabras, prefijos semánticos y bigramas de caracteres (64 dim). */
    fun vectorize(text: String): FloatArray {
        val v = FloatArray(inDim)
        val clean = normText(text)
        val tokens = clean.replace(Regex("[^a-z0-9ñ+\\-*/ ]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() && it !in STOP_WORDS }

        val features = mutableListOf<String>()
        for (tok in tokens) {
            features.add("w:$tok")
            if (tok.length >= 4) features.add("p:${tok.take(4)}")
            if (tok.length >= 5) features.add("s:${tok.take(5)}")
        }
        for (i in 0 until tokens.size - 1) {
            features.add("b:${tokens[i]}_${tokens[i + 1]}")
        }
        if (Regex("[0-9]+\\s*[+\\-*/x×÷^]\\s*[0-9]+").containsMatchIn(clean)) features.add("sig:math")
        if (text.contains("?")) features.add("sig:question")
        if (Regex("\\d{1,2}:\\d{2}").containsMatchIn(clean)) features.add("sig:clock")

        for (f in features) {
            val h = f.hashCode()
            val idx = abs(h) % inDim
            val sign = if ((h ushr 16) and 1 == 0) 1f else -1f
            v[idx] += sign
        }
        // Normalización L2 + compresión logarítmica tipo TF
        var sumSq = 0f
        for (i in 0 until inDim) {
            if (v[i] != 0f) {
                val s = if (v[i] > 0f) 1f else -1f
                v[i] = s * (1f + ln(1f + abs(v[i])))
            }
            sumSq += v[i] * v[i]
        }
        val norm = sqrt(sumSq)
        if (norm > 1e-6f) {
            for (i in 0 until inDim) v[i] /= norm
        }
        return v
    }

    private fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        var dot = 0f
        var na = 0f
        var nb = 0f
        for (i in a.indices) {
            dot += a[i] * b[i]
            na += a[i] * a[i]
            nb += b[i] * b[i]
        }
        val denom = sqrt(na * nb)
        return if (denom > 1e-6f) (dot / denom).coerceIn(0f, 1f) else 0f
    }

    fun extractConcepts(text: String): List<String> =
        normText(text)
            .replace(Regex("[^a-z0-9ñ ]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length > 3 && it !in STOP_WORDS }
            .distinct()
            .take(5)

    private fun inferEmotion(text: String, intent: NeuralIntent): String {
        val low = normText(text)
        return when {
            intent == NeuralIntent.EMOTIONAL_SUPPORT ||
                Regex("(triste|cansad|estresad|ansios|agotad|mal|preocup|miedo|duele)").containsMatchIn(low) -> "care"
            Regex("(!|genial|excelente|increible|bravo|feliz|content|gracias|me encanta)").containsMatchIn(low) -> "excited"
            intent == NeuralIntent.RESEARCH_FACT || low.contains("?") -> "curious"
            Regex("(calma|tranquil|listo|ok|silencio|pausa|apaga)").containsMatchIn(low) -> "calm"
            else -> "warm"
        }
    }

    private fun saveWeights() {
        runCatching {
            val root = JSONObject().apply {
                put("v", 1)
                put("samples", learnedSamples)
                put("w1", matrixToJson(w1))
                put("b1", arrayToJson(b1))
                put("w2", matrixToJson(w2))
                put("b2", arrayToJson(b2))
                put("w3", matrixToJson(w3))
                put("b3", arrayToJson(b3))
            }
            VexiaPrefs.set(ctx, "neural_weights_v1", root.toString())
        }
    }

    private fun loadWeights(): Boolean {
        val raw = VexiaPrefs.get(ctx, "neural_weights_v1", "")
        if (raw.isBlank()) return false
        return runCatching {
            val o = JSONObject(raw)
            if (o.optInt("v", 0) != 1) return false
            val nw1 = jsonToMatrix(o.getJSONArray("w1"), h1Dim, inDim) ?: return false
            val nb1 = jsonToArray(o.getJSONArray("b1"), h1Dim) ?: return false
            val nw2 = jsonToMatrix(o.getJSONArray("w2"), h2Dim, h1Dim) ?: return false
            val nb2 = jsonToArray(o.getJSONArray("b2"), h2Dim) ?: return false
            val nw3 = jsonToMatrix(o.getJSONArray("w3"), outDim, h2Dim) ?: return false
            val nb3 = jsonToArray(o.getJSONArray("b3"), outDim) ?: return false
            w1 = nw1; b1 = nb1; w2 = nw2; b2 = nb2; w3 = nw3; b3 = nb3
            learnedSamples = o.optInt("samples", 0)
            true
        }.getOrDefault(false)
    }

    private fun matrixToJson(m: Array<FloatArray>): JSONArray {
        val arr = JSONArray()
        for (row in m) arr.put(arrayToJson(row))
        return arr
    }

    private fun arrayToJson(a: FloatArray): JSONArray {
        val arr = JSONArray()
        for (v in a) arr.put(v.toDouble())
        return arr
    }

    private fun jsonToMatrix(arr: JSONArray, rows: Int, cols: Int): Array<FloatArray>? {
        if (arr.length() != rows) return null
        return Array(rows) { i ->
            jsonToArray(arr.getJSONArray(i), cols) ?: return null
        }
    }

    private fun jsonToArray(arr: JSONArray, size: Int): FloatArray? {
        if (arr.length() != size) return null
        return FloatArray(size) { i -> arr.getDouble(i).toFloat() }
    }

    companion object {
        private val STOP_WORDS = setOf(
            "el", "la", "los", "las", "un", "una", "unos", "unas", "de", "del", "al", "en",
            "con", "por", "para", "que", "es", "son", "ser", "esta", "este", "esto", "como",
            "cuando", "donde", "mi", "tu", "su", "me", "te", "se", "lo", "le", "les", "nos",
            "si", "no", "mas", "muy", "pero", "ya", "hay", "todo", "toda", "favor", "puedes"
        )

        fun normText(s: String): String {
            val nfd = Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            return nfd.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "").trim()
        }

        private fun bootstrapDataset(): List<Pair<String, NeuralIntent>> = listOf(
            // Conversación
            "hola" to NeuralIntent.CONVERSATION,
            "buenas tardes vexia" to NeuralIntent.CONVERSATION,
            "como estas hoy" to NeuralIntent.CONVERSATION,
            "quien eres" to NeuralIntent.CONVERSATION,
            "cuentame un chiste" to NeuralIntent.CONVERSATION,
            "gracias por ayudarme" to NeuralIntent.CONVERSATION,
            "adios hasta luego" to NeuralIntent.CONVERSATION,
            "como te llamas" to NeuralIntent.CONVERSATION,
            "que tal tu dia" to NeuralIntent.CONVERSATION,
            // Investigación
            "quien fue albert einstein" to NeuralIntent.RESEARCH_FACT,
            "que es la inteligencia artificial" to NeuralIntent.RESEARCH_FACT,
            "historia de venezuela" to NeuralIntent.RESEARCH_FACT,
            "definicion de fotosintesis" to NeuralIntent.RESEARCH_FACT,
            "como funciona un agujero negro" to NeuralIntent.RESEARCH_FACT,
            "explicame que es el adn" to NeuralIntent.RESEARCH_FACT,
            "capital de japon" to NeuralIntent.RESEARCH_FACT,
            "donde queda machu picchu" to NeuralIntent.RESEARCH_FACT,
            "investiga sobre energia solar" to NeuralIntent.RESEARCH_FACT,
            "busca informacion de python" to NeuralIntent.RESEARCH_FACT,
            // Planificación
            "ayudame a organizar mi semana" to NeuralIntent.PLAN_STRATEGY,
            "como puedo estudiar mejor para un examen" to NeuralIntent.PLAN_STRATEGY,
            "dame un plan para ahorrar dinero" to NeuralIntent.PLAN_STRATEGY,
            "estrategia para empezar un negocio" to NeuralIntent.PLAN_STRATEGY,
            "pasos para crear una aplicacion" to NeuralIntent.PLAN_STRATEGY,
            "compara dos opciones para decidir" to NeuralIntent.PLAN_STRATEGY,
            "que me recomiendas para dormir mejor" to NeuralIntent.PLAN_STRATEGY,
            "como empezar a entrenar en casa" to NeuralIntent.PLAN_STRATEGY,
            "planifica un viaje con presupuesto" to NeuralIntent.PLAN_STRATEGY,
            "analiza las ventajas y desventajas" to NeuralIntent.PLAN_STRATEGY,
            // Control del dispositivo
            "enciende la linterna" to NeuralIntent.ACTION_DEVICE,
            "apaga el flash" to NeuralIntent.ACTION_DEVICE,
            "sube el volumen" to NeuralIntent.ACTION_DEVICE,
            "baja el brillo de pantalla" to NeuralIntent.ACTION_DEVICE,
            "pausa la musica" to NeuralIntent.ACTION_DEVICE,
            "abre youtube" to NeuralIntent.ACTION_DEVICE,
            "cuanta bateria tengo" to NeuralIntent.ACTION_DEVICE,
            "que telefono tengo" to NeuralIntent.ACTION_DEVICE,
            "abre ajustes de wifi" to NeuralIntent.ACTION_DEVICE,
            "activa bluetooth" to NeuralIntent.ACTION_DEVICE,
            "que hay en la pantalla" to NeuralIntent.ACTION_DEVICE,
            "mis aplicaciones instaladas" to NeuralIntent.ACTION_DEVICE,
            // Comunicación
            "llama a mama" to NeuralIntent.ACTION_COMM,
            "abre whatsapp" to NeuralIntent.ACTION_COMM,
            "manda un mensaje sms" to NeuralIntent.ACTION_COMM,
            "envia un correo" to NeuralIntent.ACTION_COMM,
            "comparte este texto" to NeuralIntent.ACTION_COMM,
            "lee mis notificaciones" to NeuralIntent.ACTION_COMM,
            "borra las notificaciones" to NeuralIntent.ACTION_COMM,
            // Tiempo y alarmas
            "pon una alarma a las 7 am" to NeuralIntent.ACTION_TIME,
            "despiertame a las 6:30" to NeuralIntent.ACTION_TIME,
            "temporizador de 10 minutos" to NeuralIntent.ACTION_TIME,
            "recuerdame tomar agua en 30 minutos" to NeuralIntent.ACTION_TIME,
            "que hora es" to NeuralIntent.ACTION_TIME,
            "que dia es hoy" to NeuralIntent.ACTION_TIME,
            // Memoria guardar
            "recuerda que mi cumpleanos es en mayo" to NeuralIntent.MEMORY_SAVE,
            "memoriza este dato importante" to NeuralIntent.MEMORY_SAVE,
            "guarda que prefiero el cafe sin azucar" to NeuralIntent.MEMORY_SAVE,
            "no olvides que tengo reunion el lunes" to NeuralIntent.MEMORY_SAVE,
            // Memoria consultar
            "que recuerdas de mi" to NeuralIntent.MEMORY_QUERY,
            "muestrame mis recuerdos" to NeuralIntent.MEMORY_QUERY,
            "que sabes sobre mi" to NeuralIntent.MEMORY_QUERY,
            "tu memoria guardada" to NeuralIntent.MEMORY_QUERY,
            // Cálculo
            "calcula 25 por 14" to NeuralIntent.MATH_CALC,
            "cuanto es 150 entre 6" to NeuralIntent.MATH_CALC,
            "cuanto son 48 mas 92" to NeuralIntent.MATH_CALC,
            "25 * 4 + 10" to NeuralIntent.MATH_CALC,
            "resta 500 menos 135" to NeuralIntent.MATH_CALC,
            // Clima y divisas
            "como esta el clima en caracas" to NeuralIntent.WEATHER_FX,
            "temperatura hoy en madrid" to NeuralIntent.WEATHER_FX,
            "va a llover hoy" to NeuralIntent.WEATHER_FX,
            "cuanto vale el dolar en bolivares" to NeuralIntent.WEATHER_FX,
            "convierte 100 usd a eur" to NeuralIntent.WEATHER_FX,
            "tasa de cambio del euro" to NeuralIntent.WEATHER_FX,
            // Apoyo emocional
            "estoy muy cansado y estresado" to NeuralIntent.EMOTIONAL_SUPPORT,
            "me siento triste hoy" to NeuralIntent.EMOTIONAL_SUPPORT,
            "tengo ansiedad y no puedo dormir" to NeuralIntent.EMOTIONAL_SUPPORT,
            "estoy feliz y emocionado" to NeuralIntent.EMOTIONAL_SUPPORT,
            "necesito calma y un consejo" to NeuralIntent.EMOTIONAL_SUPPORT,
            // Ayuda / sistema
            "muestrame la guia de usuario" to NeuralIntent.SYSTEM_HELP,
            "estado de mis permisos" to NeuralIntent.SYSTEM_HELP,
            "hazte mi asistente predeterminada" to NeuralIntent.SYSTEM_HELP,
            "activa la burbuja flotante" to NeuralIntent.SYSTEM_HELP,
            "que agentes tienes activos" to NeuralIntent.SYSTEM_HELP,
            "como funciona tu red neuronal" to NeuralIntent.SYSTEM_HELP
        )
    }
}
