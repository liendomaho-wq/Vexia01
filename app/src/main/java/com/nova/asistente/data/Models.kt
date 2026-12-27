package com.nova.asistente.data

import com.nova.asistente.agents.AgentSnapshot
import com.nova.asistente.agents.CriticReport
import com.nova.asistente.agents.TraceStep
import com.nova.asistente.neural.NeuralPrediction
import com.nova.asistente.neural.NeuralTelemetry

enum class OrbPhase {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING,
    ACTION
}

enum class BrainMode(val label: String) {
    LOCAL_LLM("IA local"),
    ENDPOINT("Endpoint propio"),
    CLOUD("IA gratuita"),
    LOCAL_CORE("Núcleo local")
}

data class ChatMessage(
    val id: Long,
    val role: String, // "user" | "assistant"
    val text: String,
    val source: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

data class MemoryItem(
    val id: Long,
    val text: String,
    val createdAt: Long = System.currentTimeMillis()
)

data class FlowNode(
    val id: String,
    val title: String,
    val status: String,
    val detail: String,
    val isAnswer: Boolean = false,
    val isStreaming: Boolean = false
)

data class GeoPoint(
    val lat: Double,
    val lon: Double,
    val accuracyM: Float = 0f
)

data class RouteData(
    val origin: GeoPoint,
    val destination: GeoPoint,
    val originLabel: String,
    val destinationLabel: String,
    val waypoints: List<GeoPoint>,
    val distanceKm: Double,
    val durationMin: Double,
    val bearingDeg: Float,
    val isRoadRoute: Boolean = true
)

data class AgendaSlot(
    val title: String,
    val dayLabel: String,
    val timeRange: String,
    val location: String = "",
    val startMillis: Long = 0L,
    val endMillis: Long = 0L,
    val isConflict: Boolean = false
)

data class ScheduleConflict(
    val titleA: String,
    val titleB: String,
    val overlapMinutes: Int,
    val dayLabel: String
)

data class AgendaSnapshot(
    val slots: List<AgendaSlot>,
    val conflicts: List<ScheduleConflict>,
    val nextFreeSlotMillis: Long,
    val nextFreeSlotLabel: String
)

data class CommsSummary(
    val connected: Boolean = false,
    val whatsapp: Int = 0,
    val telegram: Int = 0,
    val sms: Int = 0,
    val emails: Int = 0,
    val missedCalls: Int = 0,
    val other: Int = 0,
    val missedCallDetails: List<String> = emptyList(),
    val messageSamples: List<Pair<String, String>> = emptyList()
) {
    val totalMessages: Int get() = whatsapp + telegram + sms
}

data class BriefingSnapshot(
    val greeting: String,
    val timeLabel: String,
    val dateLabel: String,
    val weatherTemp: String,
    val weatherDesc: String,
    val weatherPlace: String,
    val batteryPct: Int,
    val batteryCharging: Boolean,
    val agendaCount: Int,
    val conflictCount: Int,
    val nextEventTitle: String,
    val nextEventTime: String,
    val comms: CommsSummary
)

data class RoutineItem(
    val id: String,
    val name: String,
    val triggerPhrase: String,
    val summary: String,
    val volumePct: Int = -1, // -1 = no cambiar
    val torchOn: Boolean? = null,
    val openApp: String = "",
    val runCleaner: Boolean = false,
    val runBriefing: Boolean = false,
    val speakLine: String = "",
    val enabled: Boolean = true,
    val scheduledHour: Int = -1, // -1 = solo manual/voz
    val scheduledMinute: Int = 0,
    val geofenceLat: Double? = null,
    val geofenceLon: Double? = null,
    val geofenceRadiusM: Int = 250,
    val geofenceLabel: String = ""
)

data class BluetoothHeadsetInfo(
    val connected: Boolean = false,
    val permissionGranted: Boolean = false,
    val deviceName: String = "",
    val batteryPct: Int = -1, // -1 = no reportado por el dispositivo
    val profileLabel: String = "Desconectado"
)

data class DocAnalysisResult(
    val title: String,
    val summary: String,
    val keyItems: List<Pair<String, String>> = emptyList(),
    val detectedDateMillis: Long? = null,
    val rawText: String = ""
)

data class ActionCardData(
    val label: String,
    val title: String,
    val bigValue: String = "",
    val subtitle: String = "",
    val progress: Float? = null,
    val items: List<Pair<String, String>> = emptyList(),
    val tags: List<String> = emptyList(),
    val quickApps: List<String> = emptyList(),
    val codeSnippet: String = "",
    val codeLanguage: String = "",
    val accentKind: String = "gold", // "gold" | "mint" | "cyan" | "rose"
    val visualKind: String = "", // "map3d" | "agenda3d" | "briefing3d" | "neural3d" | "radar" | "energy" | "shield" | "comms" | "code" | "chrono"
    val routeData: RouteData? = null,
    val agendaData: AgendaSnapshot? = null,
    val briefingData: BriefingSnapshot? = null,
    val primaryActionLabel: String = "",
    val primaryActionKey: String = "",
    val secondaryActionLabel: String = "",
    val secondaryActionKey: String = ""
)

data class VoiceOption(
    val id: String,
    val label: String,
    val locale: String
)

data class DiagnosticItem(
    val title: String,
    val value: String,
    val ok: Boolean
)

data class PermItem(
    val key: String,
    val title: String,
    val description: String,
    val granted: Boolean
)

data class AskCardRequest(
    val permKey: String,
    val title: String,
    val explanation: String
)

data class NotificationPreview(
    val app: String,
    val title: String,
    val text: String,
    val time: Long,
    val canReply: Boolean = false,
    val isEmail: Boolean = false
)

data class VexiaUiState(
    val assistantName: String = "Vexia",
    val showBoot: Boolean = true,
    val phase: OrbPhase = OrbPhase.IDLE,
    val brainMode: BrainMode = BrainMode.LOCAL_CORE,
    val statusText: String = "Toca el orbe o pulsa para hablar",
    val subtitleText: String = "",
    val ackSubtitle: String = "",
    val rmsLevel: Float = 0f,
    val partialTranscript: String = "",
    val showFlowStage: Boolean = false,
    val showActionStage: Boolean = false,
    val flowElapsedSec: Float = 0f,
    val flowNodes: List<FlowNode> = emptyList(),
    val traceSteps: List<TraceStep> = emptyList(),
    val showTrace: Boolean = false,
    val activeActionCard: ActionCardData? = null,
    val showTypeSheet: Boolean = false,
    val showChatSheet: Boolean = false,
    val showSettingsSheet: Boolean = false,
    val showAgentsSheet: Boolean = false,
    val showGuideSheet: Boolean = false,
    val showCodeStudio: Boolean = false,
    val codeStudioBusy: Boolean = false,
    val codeStudioResult: ActionCardData? = null,
    val showRoutinesSheet: Boolean = false,
    val routines: List<RoutineItem> = emptyList(),
    val showDocScanner: Boolean = false,
    val docScannerBusy: Boolean = false,
    val docScanResult: DocAnalysisResult? = null,
    val showTranslator: Boolean = false,
    val translatorBusy: Boolean = false,
    val translatorOutput: String = "",
    val translatorSourceLang: String = "Español",
    val translatorTargetLang: String = "Inglés",
    val biometricEnabled: Boolean = false,
    val autoReadHeadset: Boolean = false,
    val bluetoothInfo: BluetoothHeadsetInfo = BluetoothHeadsetInfo(),
    val showLiveOverlay: Boolean = false,
    val showVisionOverlay: Boolean = false,
    val visionStatus: String = "Enfoca algo y pregúntame qué veo",
    val visionCaption: String = "",
    val visionBusy: Boolean = false,
    val showWorkflowBar: Boolean = false,
    val workflowLabel: String = "FLUJO n8n · AGENTES",
    val speechAmplitude: Float = 0f,
    val neuralVoiceName: String = "Aoede",
    val neuralVoiceActive: Boolean = true,
    val aiStatusText: String = "Comprobando…",
    val selfLearnBusy: Boolean = false,
    val selfLearnCount: Int = 0,
    val streamingSubtitle: String = "",
    val liveMuted: Boolean = false,
    val liveLines: List<ChatMessage> = emptyList(),
    val history: List<ChatMessage> = emptyList(),
    val memories: List<MemoryItem> = emptyList(),
    val agentSnapshots: List<AgentSnapshot> = emptyList(),
    val neuralTelemetry: NeuralTelemetry? = null,
    val lastPrediction: NeuralPrediction? = null,
    val lastUserQuery: String = "",
    val lastCriticReport: CriticReport? = null,
    val voices: List<VoiceOption> = emptyList(),
    val selectedVoiceId: String = "",
    val voiceRate: Float = 1.0f,
    val voicePitch: Float = 1.06f,
    val uiSoundsEnabled: Boolean = true,
    val liveContinuous: Boolean = true,
    val onlineAiEnabled: Boolean = true,
    val floatOrbEnabled: Boolean = false,
    val guardianEnabled: Boolean = false,
    val handsFreeEnabled: Boolean = false,
    val widgetPromptVisible: Boolean = false,
    val widgetInstalled: Boolean = false,
    val llmEndpoint: String = "",
    val llmKey: String = "",
    val llmModel: String = "",
    val modelPath: String = "",
    val bundledModelPresent: Boolean = false,
    val bundledModelReady: Boolean = false,
    val bundledModelPct: Int = -1,
    val nativeLlmAvailable: Boolean = false,
    val engineDescription: String = "Comprobando…",
    val voiceEngineDescription: String = "Comprobando…",
    val cloudDescription: String = "IA gratuita sin clave API",
    val micDiagnosticHint: String = "",
    val isDefaultAssistant: Boolean = false,
    val diagnostics: List<DiagnosticItem> = emptyList(),
    val permissions: List<PermItem> = emptyList(),
    val askRequest: AskCardRequest? = null,
    val toastMessage: String? = null
)
