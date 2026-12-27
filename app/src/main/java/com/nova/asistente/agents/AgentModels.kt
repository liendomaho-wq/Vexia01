package com.nova.asistente.agents

enum class AgentRole(val titleEs: String, val shortLabel: String, val description: String) {
    PLANNER(
        "Agente Planificador",
        "PLANIFICADOR",
        "Coordina la misión, decide la estrategia y delega subtareas a los sub-agentes."
    ),
    NEURAL(
        "Sub-Agente Neuronal",
        "RED NEURONAL",
        "Clasifica la intención, estima confianza, emoción y extrae conceptos clave."
    ),
    MEMORY(
        "Sub-Agente Memoria",
        "MEMORIA",
        "Recupera recuerdos relevantes mediante similitud coseno y mantiene el contexto."
    ),
    RESEARCH(
        "Sub-Agente Investigador",
        "INVESTIGADOR",
        "Consulta fuentes gratuitas sin clave (Wikipedia, DuckDuckGo, clima, divisas)."
    ),
    ACTION(
        "Sub-Agente de Sistema",
        "SISTEMA",
        "Ejecuta acciones reales de Android: hardware, alarmas, apps y navegación."
    ),
    CRITIC(
        "Sub-Agente Crítico",
        "CRÍTICO",
        "Verifica coherencia, claridad, tono en español y calidad final de la respuesta."
    )
}

enum class AgentStatus(val labelEs: String) {
    IDLE("LISTO"),
    RUNNING("ACTIVO"),
    DONE("OK"),
    SKIPPED("N/A"),
    ERROR("FALLO")
}

data class AgentSnapshot(
    val role: AgentRole,
    val status: AgentStatus = AgentStatus.IDLE,
    val lastSummary: String = "En espera de instrucciones",
    val lastDurationMs: Long = 0L,
    val tasksCompleted: Int = 0
)

data class TraceStep(
    val tag: String,
    val text: String,
    val done: Boolean = false
)

data class ResearchResult(
    val title: String,
    val summary: String,
    val source: String,
    val url: String = ""
)

data class CriticReport(
    val score: Int,
    val notes: String,
    val approved: Boolean
)
