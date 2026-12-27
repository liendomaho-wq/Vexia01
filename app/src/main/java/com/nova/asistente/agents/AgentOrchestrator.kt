package com.nova.asistente.agents

import com.nova.asistente.data.MemoryItem
import com.nova.asistente.neural.NeuralPrediction
import com.nova.asistente.neural.VexiaNeuralNet
import org.json.JSONObject
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Orquestador autónomo de agentes y sub-agentes de Vexia.
 * Coordina: Planificador -> Red Neuronal -> Memoria -> Investigador (internet gratis sin API) -> Crítico.
 */
class AgentOrchestrator(private val neuralNet: VexiaNeuralNet) {

    fun initialSnapshots(): List<AgentSnapshot> =
        AgentRole.entries.map { AgentSnapshot(role = it) }

    /** Sub-Agente de Investigación: fuentes reales gratuitas sin clave API. */
    fun runResearchSubAgent(query: String, concepts: List<String>): ResearchResult? {
        val topic = cleanTopic(query).ifBlank { concepts.joinToString(" ") }
        if (topic.length < 3) return null

        // 1. Wikipedia en español (búsqueda + resumen)
        fetchWikipediaEs(topic)?.let { return it }

        // 2. DuckDuckGo Instant Answer (sin clave API)
        fetchDuckDuckGo(topic)?.let { return it }

        return null
    }

    /** Sub-Agente de Memoria: recupera recuerdos con similitud coseno. */
    fun runMemorySubAgent(query: String, memories: List<MemoryItem>): List<Pair<MemoryItem, Float>> {
        return neuralNet.rankMemories(query, memories, topK = 5)
    }

    /** Sub-Agente Crítico: evalúa calidad, grounding, claridad y tono de la respuesta. */
    fun runCriticSubAgent(
        query: String,
        answer: String,
        research: ResearchResult?,
        prediction: NeuralPrediction
    ): CriticReport {
        val clean = answer.trim()
        var score = 62
        val notes = mutableListOf<String>()

        if (clean.length in 25..780) {
            score += 14
            notes.add("extensión óptima")
        } else if (clean.length < 25) {
            score -= 10
            notes.add("respuesta breve")
        }
        if (research != null && clean.isNotBlank()) {
            score += 16
            notes.add("respaldado por ${research.source}")
        }
        if (prediction.concepts.any { clean.lowercase().contains(it) }) {
            score += 8
            notes.add("alineado al tema")
        }
        if (!clean.contains("ERROR", ignoreCase = true) && !clean.contains("<think>")) {
            score += 4
        }
        val finalScore = score.coerceIn(0, 100)
        val summary = if (notes.isEmpty()) "tono claro y natural" else notes.joinToString(" · ")
        return CriticReport(
            score = finalScore,
            notes = summary,
            approved = finalScore >= 60
        )
    }

    fun cleanTopic(raw: String): String {
        return VexiaNeuralNet.normText(raw)
            .replace(
                Regex("^(oye|bueno|ok|vale|hola|hey|dime|por favor)\\s+"),
                ""
            )
            .replace(
                Regex("^(quien (es|fue|era)|que es|que son|que significa|que fue|cuentame (sobre|de)|hablame (sobre|de)|informacion (sobre|de)|busca (informacion )?(sobre|de)?|dime (sobre|algo de)|explicame (que es|sobre)?|definicion de|historia de|de que trata|que se sabe de|en que consiste|como funciona|investiga (sobre)?|capital de|donde (esta|queda))\\s+"),
                ""
            )
            .replace(Regex("^(el|la|los|las|un|una)\\s+"), "")
            .replace(Regex("[¿?¡!.,;:]+$"), "")
            .trim()
    }

    private fun fetchWikipediaEs(topic: String): ResearchResult? {
        return try {
            val encoded = URLEncoder.encode(topic, "UTF-8")
            val searchRaw = getHttp(
                "https://es.wikipedia.org/w/api.php?action=query&list=search&srsearch=$encoded&srlimit=1&format=json"
            ) ?: return null
            val firstTitle = JSONObject(searchRaw)
                .optJSONObject("query")
                ?.optJSONArray("search")
                ?.optJSONObject(0)
                ?.optString("title")
                .orEmpty()
            if (firstTitle.isBlank()) return null

            val titleEnc = URLEncoder.encode(firstTitle.replace(" ", "_"), "UTF-8")
            val sumRaw = getHttp("https://es.wikipedia.org/api/rest_v1/page/summary/$titleEnc")
                ?: return null
            val sum = JSONObject(sumRaw)
            val extract = sum.optString("extract").trim()
            if (extract.length < 20) return null
            val shortText = trimSentences(extract, maxSentences = 3, maxChars = 420)
            val url = sum.optJSONObject("content_urls")
                ?.optJSONObject("desktop")
                ?.optString("page")
                .orEmpty()
            ResearchResult(
                title = sum.optString("title", firstTitle),
                summary = shortText,
                source = "Wikipedia",
                url = url
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun fetchDuckDuckGo(topic: String): ResearchResult? {
        return try {
            val enc = URLEncoder.encode(topic, "UTF-8")
            val raw = getHttp("https://api.duckduckgo.com/?q=$enc&format=json&no_html=1&skip_disambig=1")
                ?: return null
            val j = JSONObject(raw)
            val abs = j.optString("AbstractText").trim()
            if (abs.length < 20) return null
            ResearchResult(
                title = j.optString("Heading", topic),
                summary = trimSentences(abs, maxSentences = 3, maxChars = 400),
                source = j.optString("AbstractSource", "DuckDuckGo").ifBlank { "DuckDuckGo" },
                url = j.optString("AbstractURL")
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun trimSentences(text: String, maxSentences: Int, maxChars: Int): String {
        val parts = text.replace(Regex("\\s+"), " ")
            .split(Regex("(?<=[.!?…])\\s+"))
            .filter { it.isNotBlank() }
        val sb = StringBuilder()
        for (i in parts.indices) {
            if (i >= maxSentences) break
            val candidate = if (sb.isEmpty()) parts[i] else "$sb ${parts[i]}"
            if (candidate.length > maxChars && sb.isNotEmpty()) break
            sb.setLength(0)
            sb.append(candidate)
        }
        return sb.toString().ifBlank { text.take(maxChars) }
    }

    private fun getHttp(url: String): String? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 7_500
            readTimeout = 9_500
            requestMethod = "GET"
            setRequestProperty("User-Agent", "Vexia/3.1 (Android; MultiAgent)")
        }
        return try {
            if (conn.responseCode !in 200..299) null
            else conn.inputStream.bufferedReader(Charsets.UTF_8).use(BufferedReader::readText)
        } finally {
            conn.disconnect()
        }
    }
}
