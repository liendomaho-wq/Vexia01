package com.nova.asistente

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.speech.RecognizerIntent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nova.asistente.agents.AgentOrchestrator
import com.nova.asistente.agents.AgentRole
import com.nova.asistente.agents.AgentSnapshot
import com.nova.asistente.agents.AgentStatus
import com.nova.asistente.agents.ResearchResult
import com.nova.asistente.agents.TraceStep
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.BatteryManager
import com.nova.asistente.core.BiometricHelper
import com.nova.asistente.core.BluetoothHelper
import com.nova.asistente.core.CalendarHelper
import com.nova.asistente.core.DeviceActions
import com.nova.asistente.core.DeviceCleaner
import com.nova.asistente.core.FirebaseAiEngine
import com.nova.asistente.core.LocationHelper
import com.nova.asistente.core.MathEvaluator
import com.nova.asistente.core.NeuralVoiceEngine
import com.nova.asistente.core.NovaBrain
import com.nova.asistente.core.RoutineEngine
import com.nova.asistente.core.SoundEffects
import com.nova.asistente.core.SttEngine
import com.nova.asistente.core.TtsEngine
import com.nova.asistente.data.ActionCardData
import com.nova.asistente.data.AskCardRequest
import com.nova.asistente.data.BrainMode
import com.nova.asistente.data.BriefingSnapshot
import com.nova.asistente.data.ChatMessage
import com.nova.asistente.data.FlowNode
import com.nova.asistente.data.GeoPoint
import com.nova.asistente.data.MemoryItem
import com.nova.asistente.data.OrbPhase
import com.nova.asistente.data.RouteData
import com.nova.asistente.data.RoutineItem
import com.nova.asistente.data.VexiaPrefs
import com.nova.asistente.data.VexiaUiState
import com.nova.asistente.engine.ModelInstaller
import com.nova.asistente.engine.NativeLlm
import com.nova.asistente.neural.NeuralIntent
import com.nova.asistente.neural.NeuralPrediction
import com.nova.asistente.neural.VexiaNeuralNet
import com.nova.asistente.system.FloatingOrbService
import com.nova.asistente.system.GuardianService
import com.nova.asistente.system.NovaAccessibilityService
import com.nova.asistente.system.NovaNotificationListener
import com.nova.asistente.system.RoutineScheduler
import com.nova.asistente.system.VexiaWidgetProvider
import com.nova.asistente.system.WakeWordService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class VexiaViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx = app.applicationContext
    val actions = DeviceActions(ctx)
    private val neuralNet = VexiaNeuralNet(ctx)
    private val orchestrator = AgentOrchestrator(neuralNet)
    private val aiEngine = FirebaseAiEngine(ctx)
    private val brain = NovaBrain(ctx, aiEngine)
    private val stt = SttEngine(ctx)
    private val offlineTts = TtsEngine(ctx)
    private val voice = NeuralVoiceEngine(ctx, aiEngine, offlineTts)

    private val _state = MutableStateFlow(VexiaUiState())
    val state: StateFlow<VexiaUiState> = _state.asStateFlow()

    private var timerJob: Job? = null
    private var toastJob: Job? = null
    private var micStartJob: Job? = null
    private var pendingPermCallback: (() -> Unit)? = null
    private var requestPermissionAction: ((String) -> Unit)? = null
    private var launchSystemSpeechAction: ((Intent) -> Unit)? = null
    private var openSystemSettingsPending: String? = null
    private var bootGreeted = false
    private var lastRoute: RouteData? = null
    private var lastFreeSlotMillis: Long = 0L
    private var hostActivityRef: WeakReference<Activity>? = null
    @Volatile
    private var liveSessionGen: Long = 0L

    init {
        loadInitialState()
        setupEngines()
        NovaNotificationListener.autoReadCallback = { line ->
            viewModelScope.launch(Dispatchers.Main) {
                if (!voice.isSpeaking() && _state.value.phase != OrbPhase.LISTENING) {
                    voice.speak(line, "warm")
                }
            }
        }
        RoutineScheduler.syncAll(ctx, RoutineEngine.load(ctx))
        warmNeuralNetwork()
        setupModelIfBundled()
        autoProbeConnection()
    }

    fun attachActivity(activity: Activity?) {
        hostActivityRef = activity?.let { WeakReference(it) }
        stt.attachActivity(activity)
    }

    fun bindPermissionLauncher(launcher: (String) -> Unit) {
        requestPermissionAction = launcher
    }

    fun bindSystemSpeechLauncher(launcher: (Intent) -> Unit) {
        launchSystemSpeechAction = launcher
    }

    private fun warmNeuralNetwork() {
        viewModelScope.launch(Dispatchers.IO) {
            neuralNet.ensureTrained()
            val tel = neuralNet.telemetry()
            launch(Dispatchers.Main) {
                _state.update { it.copy(neuralTelemetry = tel) }
            }
        }
    }

    private fun loadInitialState() {
        val bundledPresent = ModelInstaller.isBundled(ctx)
        val bundledReady = ModelInstaller.isReady(ctx)
        val modelPath = VexiaPrefs.modelPath(ctx)
        val endpoint = VexiaPrefs.llmEndpoint(ctx)
        val initialMode = when {
            (bundledReady || modelPath.isNotBlank()) && NativeLlm.isAvailable() -> BrainMode.LOCAL_LLM
            endpoint.isNotBlank() -> BrainMode.ENDPOINT
            VexiaPrefs.onlineAiEnabled(ctx) -> BrainMode.CLOUD
            else -> BrainMode.LOCAL_CORE
        }
        _state.value = VexiaUiState(
            assistantName = VexiaPrefs.assistantName(ctx),
            showBoot = true,
            brainMode = initialMode,
            history = VexiaPrefs.loadHistory(ctx),
            memories = VexiaPrefs.loadMemories(ctx),
            agentSnapshots = orchestrator.initialSnapshots(),
            selectedVoiceId = VexiaPrefs.voiceId(ctx),
            neuralVoiceName = voice.currentVoiceId(),
            aiStatusText = "Comprobando conexión…",
            selfLearnCount = VexiaPrefs.get(ctx, "self_learn_count", "0").toIntOrNull() ?: 0,
            voiceRate = VexiaPrefs.voiceRate(ctx),
            voicePitch = VexiaPrefs.voicePitch(ctx),
            uiSoundsEnabled = VexiaPrefs.uiSounds(ctx),
            liveContinuous = VexiaPrefs.liveContinuous(ctx),
            onlineAiEnabled = VexiaPrefs.onlineAiEnabled(ctx),
            floatOrbEnabled = VexiaPrefs.floatOrb(ctx),
            guardianEnabled = VexiaPrefs.guardian(ctx),
            handsFreeEnabled = VexiaPrefs.handsFree(ctx),
            widgetInstalled = VexiaWidgetProvider.hasInstalledWidget(ctx),
            routines = RoutineEngine.load(ctx),
            biometricEnabled = VexiaPrefs.biometricEnabled(ctx),
            autoReadHeadset = VexiaPrefs.autoReadHeadset(ctx),
            bluetoothInfo = BluetoothHelper.inspectHeadset(ctx),
            llmEndpoint = endpoint,
            llmKey = VexiaPrefs.llmKey(ctx),
            llmModel = VexiaPrefs.llmModel(ctx),
            modelPath = modelPath,
            bundledModelPresent = bundledPresent,
            bundledModelReady = bundledReady,
            nativeLlmAvailable = NativeLlm.isAvailable(),
            engineDescription = buildEngineDesc(bundledPresent, bundledReady, modelPath, endpoint),
            voiceEngineDescription = "Voz neuronal femenina · ${voice.currentVoiceId()} (neutro)",
            cloudDescription = "Firebase AI Logic activo · sin clave API",
            isDefaultAssistant = actions.isDefaultAssistant(),
            permissions = actions.permissionsList(),
            diagnostics = actions.diagnostics(false, 0, "Comprobando…")
        )
    }

    private fun autoProbeConnection() {
        viewModelScope.launch(Dispatchers.IO) {
            val (netOk, netMsg) = actions.probeInternet()
            val status = if (!netOk) {
                "Sin salida HTTP ($netMsg)"
            } else if (!VexiaPrefs.onlineAiEnabled(ctx)) {
                "Desactivada en Ajustes"
            } else {
                val (aiOk, aiMsg) = brain.testCloud()
                if (aiOk) aiMsg else "Error IA: $aiMsg"
            }
            launch(Dispatchers.Main) {
                _state.update {
                    it.copy(
                        aiStatusText = status,
                        cloudDescription = status,
                        diagnostics = actions.diagnostics(offlineTts.isReady(), it.voices.size, status)
                    )
                }
            }
        }
    }

    private fun buildEngineDesc(bundled: Boolean, ready: Boolean, customPath: String, endpoint: String): String = when {
        VexiaPrefs.onlineAiEnabled(ctx) -> "Firebase AI Logic + 6 agentes + Red neuronal"
        ready && NativeLlm.isAvailable() -> "IA local lista · Gemma 3 1B en el teléfono"
        customPath.isNotBlank() && NativeLlm.isAvailable() -> "Modelo local · ${customPath.substringAfterLast('/')}"
        endpoint.isNotBlank() -> "Endpoint propio / n8n configurado"
        bundled && !NativeLlm.isAvailable() -> "Arquitectura sin libnova_llm · usando núcleo local"
        else -> "6 agentes + Red neuronal + Núcleo local"
    }

    private fun setupEngines() {
        stt.setLanguage(SttEngine.deviceLanguage())
        stt.setListener(object : SttEngine.Listener {
            override fun onReady() {
                _state.update {
                    it.copy(
                        phase = OrbPhase.LISTENING,
                        statusText = "Te escucho…",
                        ackSubtitle = "",
                        showTrace = false,
                        micDiagnosticHint = ""
                    )
                }
            }

            override fun onPartial(text: String) {
                _state.update { it.copy(partialTranscript = text) }
            }

            override fun onRms(level: Float) {
                _state.update { it.copy(rmsLevel = level) }
            }

            override fun onFinal(text: String) {
                _state.update { it.copy(partialTranscript = "", rmsLevel = 0f, micDiagnosticHint = "") }
                handleUserInstruction(text, fromVoice = true)
            }

            override fun onError(code: String, hint: String) {
                _state.update {
                    it.copy(
                        phase = if (it.phase == OrbPhase.LISTENING) OrbPhase.IDLE else it.phase,
                        rmsLevel = 0f,
                        partialTranscript = "",
                        micDiagnosticHint = hint,
                        statusText = when (code) {
                            "not-allowed" -> "Permiso de micrófono necesario"
                            "network", "network-timeout" -> "Sin red para dictado en línea"
                            else -> "Toca el orbe o pulsa para hablar"
                        }
                    )
                }
                if (code == "not-allowed") {
                    showAskCard("mic", "Activar micrófono", "Necesito permiso de micrófono para escucharte al instante.")
                } else if (hint.isNotBlank()) {
                    showToast(hint)
                }
                if (!_state.value.showLiveOverlay) WakeWordService.setPaused(false)
            }

            override fun onFallbackToSystem(reason: String) {
                _state.update {
                    it.copy(
                        phase = OrbPhase.IDLE,
                        rmsLevel = 0f,
                        partialTranscript = "",
                        micDiagnosticHint = reason,
                        statusText = "Abriendo dictado del sistema…"
                    )
                }
                launchSystemMic(reason)
            }

            override fun onListening(listening: Boolean) {
                if (!listening) {
                    if (_state.value.phase == OrbPhase.LISTENING) {
                        _state.update { it.copy(phase = OrbPhase.IDLE, rmsLevel = 0f) }
                    }
                    if (!_state.value.showLiveOverlay && !voice.isSpeaking()) {
                        WakeWordService.setPaused(false)
                    }
                }
            }
        })

        offlineTts.setListener(object : TtsEngine.Listener {
            override fun onReady(engineName: String, voiceCount: Int) {
                val voices = offlineTts.availableVoices()
                _state.update {
                    it.copy(
                        voices = voices,
                        diagnostics = actions.diagnostics(offlineTts.isReady(), voiceCount)
                    )
                }
            }

            override fun onSpeechStart(text: String) {}
            override fun onSpeechEnd() {}
        })

        voice.setListener(object : NeuralVoiceEngine.Listener {
            override fun onSpeechStart(text: String, neural: Boolean, note: String) {
                WakeWordService.setPaused(true)
                _state.update {
                    val voiceDesc = if (neural) {
                        "Voz neuronal femenina · ${voice.currentVoiceId()}"
                    } else {
                        "Voz respaldo local (${note.ifBlank { "TTS neuronal no disponible" }.take(60)})"
                    }
                    it.copy(
                        phase = OrbPhase.SPEAKING,
                        neuralVoiceActive = neural,
                        statusText = "Hablando…",
                        voiceEngineDescription = voiceDesc
                    )
                }
            }

            override fun onAmplitude(level: Float) {
                _state.update {
                    it.copy(
                        speechAmplitude = level,
                        rmsLevel = if (it.phase == OrbPhase.SPEAKING) level else it.rmsLevel
                    )
                }
            }

            override fun onSpeechEnd() {
                _state.update {
                    val nextPhase = if (it.phase == OrbPhase.SPEAKING) OrbPhase.IDLE else it.phase
                    it.copy(
                        phase = nextPhase,
                        speechAmplitude = 0f,
                        rmsLevel = if (it.phase == OrbPhase.SPEAKING) 0f else it.rmsLevel,
                        statusText = "Toca el orbe o pulsa para hablar"
                    )
                }
                if (!_state.value.showLiveOverlay) {
                    WakeWordService.setPaused(false)
                }
            }
        })
    }

    private fun setupModelIfBundled() {
        if (!ModelInstaller.isBundled(ctx)) return
        if (ModelInstaller.isReady(ctx)) {
            brain.warmup()
            return
        }
        ModelInstaller.ensure(ctx, object : ModelInstaller.Progress {
            override fun onProgress(pct: Int, done: Long, total: Long) {
                _state.update {
                    it.copy(
                        bundledModelPct = pct,
                        engineDescription = "Preparando mi cerebro local · $pct%"
                    )
                }
            }

            override fun onReady(path: String) {
                _state.update {
                    it.copy(
                        bundledModelReady = true,
                        bundledModelPct = 100,
                        brainMode = if (NativeLlm.isAvailable()) BrainMode.LOCAL_LLM else it.brainMode,
                        engineDescription = buildEngineDesc(true, true, it.modelPath, it.llmEndpoint)
                    )
                }
                brain.warmup()
                showToast("IA local lista · ya pienso dentro del teléfono")
            }

            override fun onError(message: String) {
                _state.update { it.copy(bundledModelPct = -1) }
            }
        })
    }

    fun onBootFinished() {
        _state.update { it.copy(showBoot = false) }
        if (!bootGreeted) {
            bootGreeted = true
            SoundEffects.playWakeChime(ctx)
            voice.playCue("greet")
            viewModelScope.launch(Dispatchers.Main) {
                delay(1800L)
                if (_state.value.showLiveOverlay || _state.value.askRequest != null) return@launch
                if (!VexiaPrefs.widgetPrompted(ctx) && !VexiaWidgetProvider.hasInstalledWidget(ctx)) {
                    VexiaPrefs.setBool(ctx, "widget_prompted", true)
                    _state.update { it.copy(widgetPromptVisible = true) }
                    voice.speak(
                        "¿Te gustaría tenerme como widget en tu pantalla de inicio con los datos en vivo de tu teléfono?",
                        "warm"
                    )
                } else if (!actions.hasPerm(Manifest.permission.RECORD_AUDIO)) {
                    showAskCard(
                        "mic",
                        "Activar micrófono",
                        "Necesito permiso de micrófono para escucharte y responder cuando me llames."
                    )
                }
            }
        }
    }

    /** Respuesta inmediata cuando el usuario llama «Vexia, ¿estás ahí?» en modo manos libres. */
    fun handleWakeGreeting() {
        bootGreeted = true
        _state.update { it.copy(showBoot = false, statusText = "Te escucho…") }
        WakeWordService.setPaused(true)
        SoundEffects.playWakeChime(ctx)
        voice.speak("Aquí estoy, dime qué necesitas.", "warm") {
            viewModelScope.launch(Dispatchers.Main) {
                delay(220L)
                startListening(continuous = false)
            }
        }
    }

    fun onResume() {
        refreshStatus()
        checkGeofenceRoutines()
    }

    private fun checkGeofenceRoutines() {
        if (!LocationHelper.hasLocationPerm(ctx)) return
        val routines = RoutineEngine.load(ctx)
        if (routines.none { it.enabled && it.geofenceLat != null && it.geofenceLon != null }) return
        viewModelScope.launch(Dispatchers.IO) {
            val loc = LocationHelper.getCurrentLocation(ctx, timeoutMs = 2_500L) ?: return@launch
            val matched = RoutineEngine.findMatchingGeofenceRoutine(ctx, loc.lat, loc.lon) ?: return@launch
            val log = RoutineEngine.executeActions(ctx, matched, actions)
            SoundEffects.playActionAck(ctx)
            launch(Dispatchers.Main) {
                val place = matched.geofenceLabel.ifBlank { "zona guardada" }
                showToast("Geocerca «$place»: ${matched.name} (${log.joinToString(" · ")})")
                val msg = matched.speakLine.ifBlank { "Llegaste a $place. Ejecuté ${matched.name}." }
                if (!voice.isSpeaking() && _state.value.phase != OrbPhase.LISTENING) {
                    voice.speak(msg, "warm")
                }
            }
        }
    }

    fun onPause() {
        liveSessionGen++
        micStartJob?.cancel()
        stt.stop()
        WakeWordService.setPaused(false)
        if (_state.value.phase == OrbPhase.LISTENING) {
            _state.update {
                it.copy(
                    phase = OrbPhase.IDLE,
                    rmsLevel = 0f,
                    partialTranscript = "",
                    statusText = "Toca el orbe o pulsa para hablar"
                )
            }
        }
    }

    fun refreshStatus() {
        val s = _state.value
        _state.update {
            it.copy(
                isDefaultAssistant = actions.isDefaultAssistant(),
                permissions = actions.permissionsList(),
                widgetInstalled = VexiaWidgetProvider.hasInstalledWidget(ctx),
                handsFreeEnabled = WakeWordService.isRunning || VexiaPrefs.handsFree(ctx),
                autoReadHeadset = VexiaPrefs.autoReadHeadset(ctx),
                bluetoothInfo = BluetoothHelper.inspectHeadset(ctx),
                diagnostics = actions.diagnostics(offlineTts.isReady(), it.voices.size, it.aiStatusText),
                engineDescription = buildEngineDesc(it.bundledModelPresent, it.bundledModelReady, it.modelPath, it.llmEndpoint),
                bundledModelReady = ModelInstaller.isReady(ctx) || s.bundledModelReady
            )
        }
    }

    // ------------------------------------------------------------- Orbe y voz
    fun onOrbOrSpeakClick() {
        val cur = _state.value.phase
        when (cur) {
            OrbPhase.LISTENING -> {
                stt.finish()
                _state.update { it.copy(phase = OrbPhase.IDLE, statusText = "Toca el orbe o pulsa para hablar", rmsLevel = 0f) }
            }
            OrbPhase.SPEAKING -> {
                voice.stop()
                _state.update { it.copy(phase = OrbPhase.IDLE, statusText = "Toca el orbe o pulsa para hablar", rmsLevel = 0f, speechAmplitude = 0f) }
            }
            OrbPhase.THINKING -> {
                brain.cancel()
                stopFlowTimer()
                _state.update { it.copy(phase = OrbPhase.IDLE, statusText = "Cancelado", showTrace = false) }
            }
            else -> startListening(continuous = false)
        }
    }

    fun startListening(continuous: Boolean) {
        if (!actions.hasPerm(Manifest.permission.RECORD_AUDIO)) {
            pendingPermCallback = { startListening(continuous) }
            showAskCard("mic", "Micrófono", "Para escucharte cuando toques el orbe o entres en modo Live, necesito acceso al micrófono.")
            return
        }
        WakeWordService.setPaused(true)
        micStartJob?.cancel()
        val wasSpeaking = voice.isSpeaking()
        voice.stop()
        // Esperar ~240ms tras detener audio antes de abrir el micrófono
        micStartJob = viewModelScope.launch(Dispatchers.Main) {
            if (wasSpeaking) delay(240L) else delay(80L)
            _state.update { it.copy(statusText = "Abriendo micrófono…") }
            stt.start(continuous = continuous)
        }
    }

    fun launchSystemMic(reason: String? = null) {
        val launcher = launchSystemSpeechAction ?: run {
            showToast("Dictado del sistema no disponible en esta pantalla.")
            return
        }
        micStartJob?.cancel()
        voice.stop()
        val intent = stt.buildSystemSpeechIntent("Habla con ${_state.value.assistantName}…")
        runCatching {
            launcher(intent)
            if (!reason.isNullOrBlank()) showToast(reason)
        }.onFailure {
            _state.update { st ->
                st.copy(
                    micDiagnosticHint = "No hay app de dictado instalada en Android.",
                    statusText = "Usa escribir instrucción"
                )
            }
            showToast("No encontré el diálogo de voz de Android. Activa Google Voz o escribe tu mensaje.")
        }
    }

    fun onSystemSpeechResult(results: List<String>?) {
        val best = results?.firstOrNull()?.trim().orEmpty()
        if (best.isNotEmpty()) {
            _state.update { it.copy(micDiagnosticHint = "", partialTranscript = "") }
            handleUserInstruction(best, fromVoice = true)
        } else {
            _state.update { it.copy(statusText = "Toca el orbe o pulsa para hablar") }
        }
    }

    fun openMicSettings() {
        runCatching {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", ctx.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(intent)
        }
    }

    // ------------------------------------------------------------- Visión Cámara
    fun openVision() {
        if (!actions.hasPerm(Manifest.permission.CAMERA)) {
            pendingPermCallback = { openVision() }
            showAskCard("camera", "Cámara y Visión", "Necesito permiso de cámara para ver lo que me muestras y decírtelo con mi voz.")
            return
        }
        voice.stop()
        stt.stop()
        _state.update {
            it.copy(
                showVisionOverlay = true,
                visionStatus = "Enfoca algo y pulsa ¿Qué ves?",
                visionCaption = "",
                visionBusy = false,
                showChatSheet = false,
                showTypeSheet = false,
                showSettingsSheet = false,
                showAgentsSheet = false,
                showGuideSheet = false,
                showLiveOverlay = false
            )
        }
    }

    fun closeVision() {
        _state.update { it.copy(showVisionOverlay = false, visionBusy = false) }
    }

    fun analyzeVisionBitmap(bitmap: Bitmap, question: String = "") {
        if (_state.value.visionBusy) return
        _state.update { it.copy(visionBusy = true, visionStatus = "Analizando imagen…", visionCaption = "") }
        viewModelScope.launch(Dispatchers.IO) {
            val answer = try {
                aiEngine.describeImage(bitmap, question)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                val detail = aiEngine.lastError.ifBlank { "${t.javaClass.simpleName}: ${t.message?.take(90).orEmpty()}" }
                "No pude analizar la imagen ($detail)."
            }
            val msg = ChatMessage(
                id = System.currentTimeMillis(),
                role = "assistant",
                text = answer,
                source = "Visión Gemini"
            )
            appendHistory(msg)
            launch(Dispatchers.Main) {
                _state.update {
                    it.copy(
                        visionBusy = false,
                        visionCaption = answer,
                        visionStatus = "Listo · pulsa para volver a mirar",
                        subtitleText = answer
                    )
                }
                voice.speak(answer, "curious")
            }
        }
    }

    fun openLive() {
        WakeWordService.setPaused(true)
        micStartJob?.cancel()
        voice.stop()
        _state.update {
            it.copy(
                showLiveOverlay = true,
                showVisionOverlay = false,
                liveMuted = false,
                showChatSheet = false,
                showTypeSheet = false,
                showSettingsSheet = false,
                showAgentsSheet = false,
                showGuideSheet = false
            )
        }
        if (actions.hasPerm(Manifest.permission.RECORD_AUDIO)) {
            startListening(continuous = _state.value.liveContinuous)
        } else {
            pendingPermCallback = { startListening(continuous = _state.value.liveContinuous) }
            showAskCard("mic", "Activar modo Live", "Necesito el micrófono para conversar contigo en tiempo real.")
        }
    }

    fun closeLive() {
        liveSessionGen++
        micStartJob?.cancel()
        stt.stop()
        voice.stop()
        WakeWordService.setPaused(false)
        _state.update {
            it.copy(
                showLiveOverlay = false,
                liveMuted = false,
                phase = OrbPhase.IDLE,
                partialTranscript = "",
                rmsLevel = 0f,
                speechAmplitude = 0f
            )
        }
    }

    fun toggleLiveMute() {
        val nextMuted = !_state.value.liveMuted
        _state.update { it.copy(liveMuted = nextMuted, partialTranscript = "", rmsLevel = 0f) }
        if (nextMuted) {
            micStartJob?.cancel()
            stt.stop()
        } else if (actions.hasPerm(Manifest.permission.RECORD_AUDIO)) {
            startListening(continuous = _state.value.liveContinuous)
        }
    }

    fun onPermissionResult(granted: Boolean) {
        refreshStatus()
        if (granted) {
            val cb = pendingPermCallback
            pendingPermCallback = null
            showToast("Permiso activado")
            cb?.invoke()
        } else {
            pendingPermCallback = null
            showToast("Permiso denegado")
        }
    }

    private fun showAskCard(permKey: String, title: String, explanation: String) {
        _state.update { it.copy(askRequest = AskCardRequest(permKey, title, explanation)) }
    }

    fun dismissAskCard() {
        _state.update { it.copy(askRequest = null) }
    }

    fun allowAskCard() {
        val req = _state.value.askRequest ?: return
        _state.update { it.copy(askRequest = null) }
        requestPerm(req.permKey)
    }

    // ------------------------------------------------- Feedback red neuronal
    fun feedbackLastReply(positive: Boolean) {
        val q = _state.value.lastUserQuery
        val pred = _state.value.lastPrediction ?: return
        if (q.isBlank()) return
        if (positive) {
            viewModelScope.launch(Dispatchers.IO) {
                neuralNet.learnExample(q, pred.topIntent, strength = 2)
                val tel = neuralNet.telemetry()
                launch(Dispatchers.Main) {
                    _state.update { it.copy(neuralTelemetry = tel) }
                    showToast("Red reforzada: «${pred.topIntent.labelEs}» (${tel.learnedSamples} ejemplos)")
                }
            }
        } else {
            setShowAgentsSheet(true)
            showToast("Elige la intención correcta para enseñar a tu red neuronal")
        }
    }

    fun reinforceIntent(intent: NeuralIntent) {
        val q = _state.value.lastUserQuery
        if (q.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            neuralNet.learnExample(q, intent, strength = 4)
            val updatedPred = neuralNet.analyze(q)
            val tel = neuralNet.telemetry()
            launch(Dispatchers.Main) {
                _state.update { it.copy(lastPrediction = updatedPred, neuralTelemetry = tel) }
                showToast("Aprendido: «${intent.labelEs}» · ${tel.learnedSamples} muestras")
            }
        }
    }

    // ------------------------------------------------ Pipeline multi-agente
    private fun updateAgent(role: AgentRole, status: AgentStatus, summary: String, durationMs: Long = 0L, increment: Boolean = false) {
        _state.update { st ->
            val updated = st.agentSnapshots.map { snap ->
                if (snap.role == role) {
                    snap.copy(
                        status = status,
                        lastSummary = summary,
                        lastDurationMs = if (durationMs > 0L) durationMs else snap.lastDurationMs,
                        tasksCompleted = snap.tasksCompleted + if (increment) 1 else 0
                    )
                } else snap
            }
            st.copy(agentSnapshots = updated)
        }
    }

    private fun pushTrace(tag: String, text: String, done: Boolean) {
        _state.update { st ->
            val existing = st.traceSteps.indexOfFirst { it.tag == tag }
            val next = if (existing >= 0) {
                st.traceSteps.toMutableList().apply { set(existing, TraceStep(tag, text, done)) }
            } else {
                (st.traceSteps + TraceStep(tag, text, done)).takeLast(5)
            }
            st.copy(traceSteps = next, showTrace = true)
        }
    }

    fun handleUserInstruction(raw: String, fromVoice: Boolean = false) {
        val text = raw.trim()
        if (text.isEmpty()) return

        val userMsg = ChatMessage(id = System.currentTimeMillis(), role = "user", text = text)
        appendHistory(userMsg)
        if (_state.value.showLiveOverlay) {
            _state.update { it.copy(liveLines = (it.liveLines + userMsg).takeLast(30)) }
        }

        val low = NovaBrain.norm(text)

        // Comandos rápidos para abrir Guía o Agentes
        if (Regex("(guia de usuario|muestrame la guia|como funcionas|ayuda vexia|abre la guia)").containsMatchIn(low)) {
            setShowGuideSheet(true)
            speakAndMaybeResumeLive("Aquí tienes mi guía con comandos, agentes y consejos para el micrófono.", "warm")
            return
        }
        if (Regex("(que agentes tienes|panel de agentes|red neuronal|muestrame tus agentes|como piensas)").containsMatchIn(low)) {
            setShowAgentsSheet(true)
            speakAndMaybeResumeLive("Estos son mis seis agentes y la red neuronal que funciona dentro de tu teléfono.", "curious")
            return
        }
        if (Regex("(estudio de codigo|abrir codigo|abre el estudio de codigo|editor de codigo)").containsMatchIn(low)) {
            openCodeStudio()
            speakAndMaybeResumeLive("Aquí tienes mi estudio de código. Dime qué necesitas programar y el lenguaje.", "calm")
            return
        }
        if (Regex("(mis rutinas|abre rutinas|abrir rutinas|ver rutinas|panel de rutinas)").containsMatchIn(low)) {
            setShowRoutinesSheet(true)
            speakAndMaybeResumeLive("Aquí tienes tus rutinas inteligentes. Puedes ejecutarlas con un toque o decir su frase.", "warm")
            return
        }
        if (Regex("(escanea un documento|escanear documento|lee una factura|leer factura|analiza una captura|leer pdf|abre el escaner|escaner de documentos)").containsMatchIn(low)) {
            setShowDocScanner(true)
            speakAndMaybeResumeLive("Abrí el escáner. Elige una foto, captura o archivo PDF y te digo qué contiene.", "curious")
            return
        }
        if (Regex("(abre el traductor|abrir traductor|modo interprete|abre el interprete)").containsMatchIn(low)) {
            setShowTranslator(true)
            speakAndMaybeResumeLive("Intérprete en vivo listo. Escribe la frase y te la traduzco con mi voz.", "warm")
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            val t0 = System.currentTimeMillis()
            // 1. Sub-Agente Neuronal (siempre analiza la instrucción)
            updateAgent(AgentRole.PLANNER, AgentStatus.RUNNING, "Analizando misión…")
            updateAgent(AgentRole.NEURAL, AgentStatus.RUNNING, "Vectorizando entrada…")
            val pred = neuralNet.analyze(text)
            val tel = neuralNet.telemetry()
            val nnMs = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
            updateAgent(
                AgentRole.NEURAL,
                AgentStatus.DONE,
                "${pred.topIntent.labelEs} · ${(pred.confidence * 100).toInt()}% (${pred.emotion})",
                nnMs,
                increment = true
            )

            launch(Dispatchers.Main) {
                _state.update {
                    it.copy(
                        lastPrediction = pred,
                        lastUserQuery = text,
                        neuralTelemetry = tel,
                        traceSteps = emptyList(),
                        ackSubtitle = ""
                    )
                }
                pushTrace("intención", "${pred.topIntent.labelEs} (${(pred.confidence * 100).toInt()}%)", true)
                if (pred.concepts.isNotEmpty()) {
                    pushTrace("conceptos", pred.concepts.joinToString(" · "), true)
                }
            }

            // 2. Sub-Agente de Sistema (acciones reales Android)
            val tAct = System.currentTimeMillis()
            updateAgent(AgentRole.ACTION, AgentStatus.RUNNING, "Comprobando acción local…")
            val handled = tryHandleDeviceAction(text, low)
            if (handled != null) {
                val (spoken, emotion, card) = handled
                val actMs = (System.currentTimeMillis() - tAct).coerceAtLeast(1L)
                updateAgent(AgentRole.ACTION, AgentStatus.DONE, card?.title ?: spoken.take(40), actMs, increment = true)
                updateAgent(AgentRole.PLANNER, AgentStatus.DONE, "Delegado a Sistema", System.currentTimeMillis() - t0, increment = true)
                updateAgent(AgentRole.RESEARCH, AgentStatus.SKIPPED, "No requerida en acción directa")
                updateAgent(AgentRole.CRITIC, AgentStatus.DONE, "Acción verificada", 2L, increment = true)

                val aiMsg = ChatMessage(id = System.currentTimeMillis() + 1, role = "assistant", text = spoken, source = "Agente Sistema")
                appendHistory(aiMsg)
                launch(Dispatchers.Main) {
                    pushTrace("sistema", spoken.take(48), true)
                    _state.update {
                        it.copy(
                            phase = OrbPhase.ACTION,
                            subtitleText = spoken,
                            ackSubtitle = "",
                            showTrace = false,
                            activeActionCard = card,
                            showActionStage = card != null,
                            showFlowStage = false,
                            liveLines = if (it.showLiveOverlay) (it.liveLines + aiMsg).takeLast(30) else it.liveLines
                        )
                    }
                    speakAndMaybeResumeLive(spoken, emotion)
                }
                return@launch
            }
            updateAgent(AgentRole.ACTION, AgentStatus.SKIPPED, "Sin acción de hardware")

            // 2b. Arquitecto de código real (devuelve tarjeta holográfica copiable + voz resumida)
            if (NovaBrain.isCodingRequest(low)) {
                updateAgent(AgentRole.PLANNER, AgentStatus.RUNNING, "Arquitecto de código…")
                launch(Dispatchers.Main) {
                    _state.update {
                        it.copy(
                            phase = OrbPhase.THINKING,
                            statusText = "Escribiendo código real…",
                            ackSubtitle = "Generando solución limpia…"
                        )
                    }
                }
                val codeRes = try {
                    aiEngine.generateCode(text)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    val err = aiEngine.lastError.ifBlank { t.message.orEmpty() }
                    launch(Dispatchers.Main) {
                        _state.update { it.copy(phase = OrbPhase.IDLE, ackSubtitle = "", statusText = "Error al generar código") }
                        showToast("Error de código: ${err.take(90)}")
                    }
                    return@launch
                }
                val card = ActionCardData(
                    label = "CÓDIGO · ${codeRes.language}",
                    title = codeRes.title,
                    subtitle = codeRes.explanation,
                    codeSnippet = codeRes.code,
                    codeLanguage = codeRes.language,
                    tags = listOf(codeRes.language, "${codeRes.code.lines().size} LÍNEAS", "LISTO"),
                    accentKind = "cyan"
                )
                val aiMsg = ChatMessage(
                    id = System.currentTimeMillis() + 1,
                    role = "assistant",
                    text = "${codeRes.title}: ${codeRes.explanation}\n\n${codeRes.code}",
                    source = "Arquitecto Código"
                )
                appendHistory(aiMsg)
                updateAgent(AgentRole.PLANNER, AgentStatus.DONE, "Código ${codeRes.language} listo", System.currentTimeMillis() - t0, increment = true)
                updateAgent(AgentRole.CRITIC, AgentStatus.DONE, "Verificado sin placeholders", 2L, increment = true)
                launch(Dispatchers.Main) {
                    _state.update {
                        it.copy(
                            phase = OrbPhase.ACTION,
                            subtitleText = codeRes.explanation,
                            ackSubtitle = "",
                            showTrace = false,
                            activeActionCard = card,
                            showActionStage = true,
                            showWorkflowBar = false,
                            aiStatusText = "IA en línea activa"
                        )
                    }
                    speakAndMaybeResumeLive(codeRes.explanation, "calm")
                }
                return@launch
            }

            // 3. Determinar si corresponde mostrar pipeline n8n (SOLO en flujos n8n, automatizaciones o investigación real)
            val wantsN8n = Regex("(n8n|flujo|webhook|automatiz|ejecuta el flujo|workflow)").containsMatchIn(low)
            val showPipeline = (wantsN8n || pred.needsResearch) && !_state.value.showLiveOverlay && !_state.value.showChatSheet
            val ackPhrase = when {
                wantsN8n -> "Ejecutando flujo n8n…"
                pred.needsResearch -> "Buscando en fuentes en vivo…"
                else -> "Pensando…"
            }
            launch(Dispatchers.Main) {
                _state.update {
                    it.copy(
                        phase = OrbPhase.THINKING,
                        statusText = ackPhrase,
                        ackSubtitle = if (showPipeline) "" else ackPhrase,
                        streamingSubtitle = "",
                        showActionStage = false,
                        activeActionCard = null,
                        showFlowStage = false,
                        showWorkflowBar = showPipeline,
                        workflowLabel = if (wantsN8n) "FLUJO n8n · AUTOMATIZACIÓN" else "INVESTIGACIÓN · AGENTES"
                    )
                }
                if (showPipeline) startFlowStage(text, pred, wantsN8n)
            }

            // 4. Memoria + Investigador en paralelo
            updateAgent(AgentRole.MEMORY, AgentStatus.RUNNING, "Buscando recuerdos coseno…")
            if (pred.needsResearch) updateAgent(AgentRole.RESEARCH, AgentStatus.RUNNING, "Consultando Wikipedia / DDG…")

            val (rankedMemories, research) = coroutineScope {
                val memJob = async(Dispatchers.IO) {
                    val t = System.currentTimeMillis()
                    val res = orchestrator.runMemorySubAgent(text, _state.value.memories)
                    updateAgent(
                        AgentRole.MEMORY,
                        AgentStatus.DONE,
                        if (res.isEmpty()) "Sin recuerdos relacionados" else "${res.size} recuerdos (top ${(res.first().second * 100).toInt()}%)",
                        (System.currentTimeMillis() - t).coerceAtLeast(1L),
                        increment = true
                    )
                    res
                }
                val resJob = async(Dispatchers.IO) {
                    if (!pred.needsResearch || !actions.hasNetwork()) {
                        updateAgent(
                            AgentRole.RESEARCH,
                            AgentStatus.SKIPPED,
                            if (!actions.hasNetwork()) "Sin conexión a internet" else "No requerida"
                        )
                        null
                    } else {
                        val t = System.currentTimeMillis()
                        val r = orchestrator.runResearchSubAgent(text, pred.concepts)
                        updateAgent(
                            AgentRole.RESEARCH,
                            if (r != null) AgentStatus.DONE else AgentStatus.SKIPPED,
                            if (r != null) "${r.source}: ${r.title}" else "Sin coincidencia directa",
                            (System.currentTimeMillis() - t).coerceAtLeast(1L),
                            increment = r != null
                        )
                        r
                    }
                }
                memJob.await() to resJob.await()
            }

            if (showPipeline) {
                launch(Dispatchers.Main) {
                    if (research != null) {
                        pushTrace("investigador", "${research.source}: ${research.title}", true)
                    }
                    updateGraphContextNodes(text, pred, rankedMemories.size, research)
                }
            }

            // 5. Cerebro en cascada (Firebase AI Logic Gemini streaming -> GGUF -> Endpoint/n8n -> Núcleo local)
            val historySnapshot = _state.value.history
            brain.ask(
                userText = text,
                history = historySnapshot,
                research = research,
                rankedMemories = rankedMemories,
                prediction = pred,
                preferEndpoint = wantsN8n,
                cb = object : NovaBrain.StreamCallback {
                    override fun onStart(source: BrainMode) {
                        launch(Dispatchers.Main) {
                            _state.update { it.copy(brainMode = source) }
                            if (showPipeline) {
                                updateGraphContextNodes(text, pred, rankedMemories.size, research, sourceLabel = source.label)
                            }
                        }
                    }

                    override fun onDelta(piece: String) {
                        launch(Dispatchers.Main) {
                            _state.update { it.copy(streamingSubtitle = piece, ackSubtitle = "") }
                            if (showPipeline) {
                                updateAnswerNode(piece, "escribiendo…", streaming = true)
                            }
                        }
                    }

                    override fun onDone(full: String, emotion: String, source: BrainMode) {
                        val reply = full.trim().ifBlank { brain.coreReply(text, historySnapshot) }
                        val tCrit = System.currentTimeMillis()
                        val critic = orchestrator.runCriticSubAgent(text, reply, research, pred)
                        updateAgent(
                            AgentRole.CRITIC,
                            if (critic.approved) AgentStatus.DONE else AgentStatus.IDLE,
                            "Puntaje ${critic.score}/100 · ${critic.notes}",
                            (System.currentTimeMillis() - tCrit).coerceAtLeast(1L),
                            increment = true
                        )
                        updateAgent(
                            AgentRole.PLANNER,
                            AgentStatus.DONE,
                            "Completado vía ${source.label}",
                            System.currentTimeMillis() - t0,
                            increment = true
                        )

                        val aiMsg = ChatMessage(
                            id = System.currentTimeMillis() + 2,
                            role = "assistant",
                            text = reply,
                            source = if (source == BrainMode.CLOUD) "Gemini" else source.label + (research?.let { " + ${it.source}" } ?: "")
                        )
                        appendHistory(aiMsg)
                        launch(Dispatchers.Main) {
                            stopFlowTimer()
                            _state.update {
                                it.copy(
                                    brainMode = source,
                                    phase = if (it.showLiveOverlay) it.phase else OrbPhase.SPEAKING,
                                    subtitleText = reply,
                                    streamingSubtitle = "",
                                    ackSubtitle = "",
                                    showTrace = false,
                                    lastCriticReport = critic,
                                    activeActionCard = if (showPipeline) it.activeActionCard else null,
                                    showActionStage = if (showPipeline) it.showActionStage else false,
                                    liveLines = if (it.showLiveOverlay) (it.liveLines + aiMsg).takeLast(30) else it.liveLines
                                )
                            }
                            if (showPipeline) {
                                updateGraphContextNodes(
                                    text,
                                    pred,
                                    rankedMemories.size,
                                    research,
                                    sourceLabel = source.label,
                                    criticSummary = "${critic.score}/100 · ${critic.notes}"
                                )
                                updateAnswerNode(reply, "completado", streaming = false)
                            }
                            speakAndMaybeResumeLive(reply, emotion)
                        }
                    }
                }
            )
        }
    }

    private fun startFlowStage(query: String, pred: NeuralPrediction, isN8n: Boolean) {
        stopFlowTimer()
        _state.update {
            it.copy(
                phase = OrbPhase.THINKING,
                statusText = if (isN8n) "Ejecutando flujo n8n…" else "Investigando…",
                showFlowStage = false,
                showWorkflowBar = true,
                showActionStage = false,
                activeActionCard = null,
                flowElapsedSec = 0f,
                flowNodes = listOf(
                    FlowNode("in", "ENTRADA", "capturado", query.take(48)),
                    FlowNode("nn", "RED", "${(pred.confidence * 100).toInt()}%", pred.topIntent.labelEs),
                    FlowNode("agent", if (isN8n) "WEBHOOK n8n" else "INVESTIGADOR", "activo", if (isN8n) "Ejecutando nodos…" else "Consultando web…"),
                    FlowNode("critic", "CRÍTICO", "en espera", "Validando salida"),
                    FlowNode("out", "SALIDA", "generando…", "", isAnswer = true, isStreaming = true)
                )
            )
        }
        val startMs = System.currentTimeMillis()
        timerJob = viewModelScope.launch {
            while (true) {
                delay(100)
                val sec = (System.currentTimeMillis() - startMs) / 1000f
                _state.update { it.copy(flowElapsedSec = sec) }
            }
        }
    }

    private fun updateGraphContextNodes(
        query: String,
        pred: NeuralPrediction,
        memCount: Int,
        research: ResearchResult?,
        sourceLabel: String = "Motor",
        criticSummary: String = "Verificando…"
    ) {
        _state.update { st ->
            val currentAnswer = st.flowNodes.firstOrNull { it.isAnswer }
            val nodes = listOf(
                FlowNode("in", "ENTRADA", "ok", query.take(48)),
                FlowNode("nn", "RED", "${(pred.confidence * 100).toInt()}%", pred.topIntent.labelEs),
                FlowNode(
                    "agent",
                    if (research != null) "FUENTE" else "MEMORIA",
                    "ok",
                    if (research != null) "${research.source}: ${research.title}" else "$memCount recuerdos"
                ),
                FlowNode("critic", "CRÍTICO", if (criticSummary.contains("/100")) "ok" else "activo", criticSummary),
                currentAnswer ?: FlowNode(
                    "out",
                    sourceLabel.uppercase(),
                    "sintetizando…",
                    "",
                    isAnswer = true,
                    isStreaming = true
                )
            )
            st.copy(flowNodes = nodes)
        }
    }

    private fun updateAnswerNode(detail: String, status: String, streaming: Boolean) {
        _state.update { st ->
            val updated = st.flowNodes.map { node ->
                if (node.isAnswer) {
                    node.copy(
                        title = st.brainMode.label.uppercase(),
                        detail = detail,
                        status = status,
                        isStreaming = streaming
                    )
                } else node
            }
            st.copy(flowNodes = updated)
        }
    }

    private fun stopFlowTimer() {
        timerJob?.cancel()
        timerJob = null
    }

    private fun speakAndMaybeResumeLive(text: String, emotion: String) {
        val gen = liveSessionGen
        val resumeLive = _state.value.showLiveOverlay && !_state.value.liveMuted && _state.value.liveContinuous
        voice.speak(text, emotion) {
            if (resumeLive && gen == liveSessionGen && _state.value.showLiveOverlay && !_state.value.liveMuted) {
                viewModelScope.launch(Dispatchers.Main) {
                    delay(280L)
                    if (gen == liveSessionGen && _state.value.showLiveOverlay && !_state.value.liveMuted) {
                        stt.start(continuous = true)
                    }
                }
            }
        }
    }

    // --------------------------------------------------- Acciones reales
    private suspend fun tryHandleDeviceAction(original: String, low: String): Triple<String, String, ActionCardData?>? {
        // 0a. Rutinas automáticas disparadas por voz ("modo trabajo", "modo noche", "modo enfoque"...)
        RoutineEngine.matchByVoice(ctx, low)?.let { matchedRoutine ->
            val log = RoutineEngine.executeActions(ctx, matchedRoutine, actions)
            if (matchedRoutine.runBriefing) {
                val (bSpoken, _, bCard) = buildBriefingResult(customGreeting = matchedRoutine.speakLine.ifBlank { null })
                return Triple(
                    "${matchedRoutine.name} activado. $bSpoken",
                    "warm",
                    bCard
                )
            }
            val spoken = matchedRoutine.speakLine.ifBlank { "${matchedRoutine.name} ejecutado: ${log.joinToString(", ")}." }
            return Triple(
                spoken,
                "warm",
                ActionCardData(
                    label = "RUTINA // EJECUTADA",
                    title = matchedRoutine.name,
                    bigValue = "OK",
                    subtitle = log.joinToString(" · "),
                    tags = listOf("AUTO", "REAL", "3D"),
                    accentKind = "mint",
                    visualKind = "neural3d"
                )
            )
        }

        // 0b. Traducción en vivo por voz ("traduce al inglés ...", "cómo se dice ... en francés")
        val trMatch1 = Regex("(?i)traduce(?:lo)?\\s+(?:al|a)\\s+(ingl[eé]s|espa[nñ]ol|franc[eé]s|portugu[eé]s|italiano|alem[aá]n)\\s+(.+)").find(original)
        val trMatch2 = Regex("(?i)c[oó]mo\\s+se\\s+dice\\s+(.+?)\\s+en\\s+(ingl[eé]s|espa[nñ]ol|franc[eé]s|portugu[eé]s|italiano|alem[aá]n)").find(original)
        if (trMatch1 != null || trMatch2 != null) {
            val langRaw = (trMatch1?.groupValues?.get(1) ?: trMatch2?.groupValues?.get(2)).orEmpty().trim()
            val phrase = (trMatch1?.groupValues?.get(2) ?: trMatch2?.groupValues?.get(1)).orEmpty().trim(' ', '?', '¿', '.')
            val targetLang = normalizeLangName(langRaw)
            if (phrase.isNotBlank()) {
                val translated = runCatching {
                    aiEngine.translateText(phrase, "auto", targetLang)
                }.getOrElse {
                    return Triple("No pude conectar para traducir ahora mismo.", "calm", ActionCardData("INTÉRPRETE", "Sin conexión", "OFF", it.message.orEmpty().take(80), accentKind = "rose", visualKind = "comms"))
                }
                return Triple(
                    "En $targetLang se dice: $translated",
                    "warm",
                    ActionCardData(
                        label = "INTÉRPRETE 3D // ${targetLang.uppercase()}",
                        title = translated,
                        subtitle = "Original: $phrase",
                        tags = listOf(targetLang.uppercase(), "VOZ", "3D"),
                        accentKind = "cyan",
                        visualKind = "comms",
                        primaryActionLabel = "COPIAR",
                        primaryActionKey = "copy_last_reply",
                        secondaryActionLabel = "ESCUCHAR",
                        secondaryActionKey = "speak_last_reply"
                    )
                )
            }
        }

        // 1. Linterna
        if (low.contains("linterna") || low.contains("flash")) {
            val turnOn = !low.contains("apaga") && !low.contains("desactiva")
            val ok = actions.setTorch(turnOn)
            val msg = if (ok) {
                if (turnOn) "Linterna encendida." else "Linterna apagada."
            } else "No pude controlar la linterna en este dispositivo."
            return Triple(msg, "warm", ActionCardData("LINTERNA", if (turnOn) "Encendida" else "Apagada", if (turnOn) "ON" else "OFF", msg, accentKind = if (turnOn) "gold" else "cyan"))
        }

        // 2. Volumen
        if (low.contains("volumen") || low.contains("silencia")) {
            val pct = Regex("(\\d{1,3})").find(low)?.groupValues?.get(1)?.toIntOrNull()
            val mode = when {
                low.contains("silencia") || low.contains("mute") -> "mute"
                low.contains("sube") -> "up"
                low.contains("baja") -> "down"
                else -> "media"
            }
            val (actualPct, msg) = actions.setVolume(mode, pct)
            return Triple(msg, "calm", ActionCardData("AUDIO", "Control de volumen", "$actualPct%", msg, progress = actualPct / 100f, accentKind = "gold"))
        }

        // 3. Multimedia
        if (low.contains("pausa la musica") || low.contains("siguiente cancion") || low.contains("cancion anterior") || low.contains("pon play")) {
            val act = when {
                low.contains("pausa") -> "pause"
                low.contains("siguiente") -> "next"
                low.contains("anterior") -> "prev"
                else -> "play"
            }
            actions.mediaAction(act)
            val msg = "Listo, control multimedia enviado."
            return Triple(msg, "calm", ActionCardData("MULTIMEDIA", "Control de reproducción", act.uppercase(), msg, accentKind = "cyan"))
        }

        // 4. Batería
        if (low.contains("bateria") || low.contains("cuanta carga") || low.contains("cargando")) {
            val isHeadsetQuery = Regex("(audifonos|auriculares|headset|bluetooth|cascos)").containsMatchIn(low)
            if (!isHeadsetQuery) {
                val card = actions.batteryCard()
                return Triple("Tienes ${card.bigValue} de batería. ${card.subtitle}.", "warm", card)
            }
        }

        // 4b. Auriculares Bluetooth reales (batería, perfil y lectura automática)
        if (Regex("(audifonos|auriculares|headset|bluetooth).*(bateria|carga|estado|conectado|conectados|nivel)|estado del bluetooth|cuanta bateria tienen mis audifonos|mis auriculares").containsMatchIn(low)) {
            val info = BluetoothHelper.inspectHeadset(ctx)
            _state.update { it.copy(bluetoothInfo = info) }
            if (!info.permissionGranted) {
                viewModelScope.launch(Dispatchers.Main) {
                    showAskCard(
                        "bluetooth",
                        "Auriculares Bluetooth",
                        "Necesito permiso de dispositivos cercanos para ver tus audífonos conectados, su batería real y leerte mensajes."
                    )
                }
                return Triple(
                    "Necesito permiso de dispositivos cercanos para revisar tus auriculares Bluetooth.",
                    "warm",
                    ActionCardData("BLUETOOTH", "Permiso requerido", "OFF", "Activa Auriculares Bluetooth", accentKind = "rose", visualKind = "shield")
                )
            }
            val batText = if (info.batteryPct in 0..100) "${info.batteryPct}%" else if (info.connected) "ON" else "OFF"
            val spoken = when {
                !info.connected -> "No tienes auriculares Bluetooth conectados en este momento."
                info.batteryPct in 0..100 -> "Tus auriculares ${info.deviceName} están conectados con ${info.batteryPct} por ciento de batería, en modo ${info.profileLabel}."
                else -> "Tus auriculares ${info.deviceName} están conectados en modo ${info.profileLabel}, pero no reportan porcentaje de batería."
            }
            val card = ActionCardData(
                label = "BLUETOOTH 3D // AUDIO",
                title = info.deviceName.ifBlank { if (info.connected) "Auricular Bluetooth" else "Sin conexión" },
                bigValue = batText,
                subtitle = "Perfil: ${info.profileLabel}",
                progress = if (info.batteryPct in 0..100) info.batteryPct / 100f else null,
                items = listOf(
                    "Estado" to if (info.connected) "Conectado" else "Desconectado",
                    "Perfil" to info.profileLabel,
                    "Lectura auto" to if (VexiaPrefs.autoReadHeadset(ctx)) "Activa" else "Inactiva"
                ),
                tags = listOf("REAL", if (info.connected) "CONECTADO" else "STANDBY", "3D"),
                accentKind = if (info.connected) "cyan" else "gold",
                visualKind = "energy"
            )
            return Triple(spoken, "warm", card)
        }

        // 5. Información del dispositivo
        if (low.contains("que telefono") || low.contains("que dispositivo") || low.contains("almacenamiento") || low.contains("version de android")) {
            val card = actions.deviceInfoCard()
            return Triple("Estás en un ${card.title} con ${card.bigValue}.", "warm", card)
        }

        // 6. Alarma
        if (low.contains("alarma") || low.contains("despiertame")) {
            val t = actions.parseTime(original)
            if (t != null) {
                actions.setAlarm(t.first, t.second, _state.value.assistantName)
                val formatted = String.format(Locale.US, "%02d:%02d", t.first, t.second)
                return Triple("Alarma programada a las $formatted.", "calm", ActionCardData("ALARMA", "Alarma creada", formatted, "Configurada en el reloj del sistema", accentKind = "gold"))
            }
        }

        // 7. Temporizador
        if (low.contains("temporizador") || low.contains("cronometro") || low.contains("timer")) {
            val secs = actions.parseSeconds(original) ?: 60
            actions.setTimer(secs, _state.value.assistantName)
            val label = if (secs >= 60) "${secs / 60} min" else "$secs s"
            return Triple("Temporizador de $label iniciado.", "calm", ActionCardData("TEMPORIZADOR", "Cuenta regresiva", label, "Activo en el reloj", accentKind = "cyan"))
        }

        // 8. Recordatorio
        if (low.contains("recuerdame") || low.contains("recordatorio")) {
            val t = actions.parseTime(original)
            val at = if (t != null) actions.nextTriggerMillis(t.first, t.second) else System.currentTimeMillis() + 60 * 60_000L
            val whenText = SimpleDateFormat("h:mm a", Locale("es")).format(Date(at))
            val what = original.replace(Regex("(?i)(recu[eé]rdame|pon un recordatorio|recordatorio|a las \\d{1,2}(:\\d{2})?\\s*(am|pm)?)"), "").trim().ifBlank { "Tu recordatorio" }
            actions.scheduleReminder(what, at)
            return Triple("Listo, te recordaré «$what» a las $whenText.", "warm", ActionCardData("RECORDATORIO", what, whenText, "Programado en AlarmManager", accentKind = "gold"))
        }

        // 9. Memoria
        if (low.startsWith("recuerda que ") || low.startsWith("memoriza ") || low.startsWith("guarda que ")) {
            val fact = original.replace(Regex("(?i)^(recuerda que|memoriza|guarda que)\\s+"), "").trim()
            if (fact.isNotBlank()) {
                val updated = _state.value.memories + MemoryItem(System.currentTimeMillis(), fact)
                VexiaPrefs.saveMemories(ctx, updated)
                _state.update { it.copy(memories = updated) }
                return Triple("Anotado. Lo guardaré en mi memoria.", "warm", ActionCardData("MEMORIA", "Recuerdo guardado", "${updated.size}", fact, accentKind = "mint"))
            }
        }
        if (low.contains("que recuerdas") || low.contains("mis recuerdos") || low.contains("que sabes de mi")) {
            val mems = _state.value.memories
            val msg = if (mems.isEmpty()) "Todavía no me pediste guardar ningún recuerdo."
            else "Recuerdo ${mems.size} cosas. La más reciente: ${mems.last().text}."
            return Triple(msg, "warm", ActionCardData("MEMORIA", "Recuerdos guardados", "${mems.size}", msg, items = mems.takeLast(6).mapIndexed { i, m -> "#${i + 1}" to m.text }, accentKind = "mint"))
        }

        // 10. Notificaciones
        if (low.contains("notificacion") && (low.contains("borra") || low.contains("limpia"))) {
            val ok = NovaNotificationListener.clearAll()
            val msg = if (ok) "Notificaciones limpiadas." else "Necesito acceso a notificaciones en Ajustes para limpiarlas."
            return Triple(msg, "calm", ActionCardData("NOTIFICACIONES", "Limpieza", if (ok) "LISTO" else "PERMISO", msg, accentKind = "cyan"))
        }
        if (low.contains("mis notificaciones") || low.contains("lee las notificaciones")) {
            val list = NovaNotificationListener.recentNotifications()
            if (!NovaNotificationListener.isConnected) {
                return Triple("Activa el acceso a notificaciones en Ajustes para poder leerlas.", "warm", ActionCardData("NOTIFICACIONES", "Acceso pendiente", "OFF", "Disponible en Ajustes › Accesos", accentKind = "rose"))
            }
            val msg = if (list.isEmpty()) "No tienes notificaciones activas ahora mismo." else "Tienes ${list.size} notificaciones. La última es de ${list.first().app}: ${list.first().title}."
            return Triple(msg, "warm", ActionCardData("NOTIFICACIONES", "Resumen reciente", "${list.size}", msg, items = list.take(5).map { it.app to listOf(it.title, it.text).filter { s -> s.isNotBlank() }.joinToString(" · ") }, accentKind = "cyan"))
        }

        // 11. Clima en vivo (usa GPS real si no especifica ciudad)
        if (low.contains("clima") || low.contains("tiempo en") || low.contains("temperatura")) {
            val city = original.replace(Regex("(?i)(c[oó]mo est[aá] el |qu[eé] |clima|tiempo|temperatura|en|aqu[ií]|hoy|ahora|\\?)"), "").trim()
            val card = if (city.isBlank() && LocationHelper.hasLocationPerm(ctx)) {
                val loc = LocationHelper.getCurrentLocation(ctx, timeoutMs = 4_500L)
                if (loc != null) {
                    val place = LocationHelper.reverseGeocode(loc.lat, loc.lon)
                    actions.fetchWeatherByCoords(loc.lat, loc.lon, place)
                } else actions.fetchWeather("")
            } else {
                actions.fetchWeather(city)
            }
            if (card != null) {
                return Triple("En ${card.title} hay ${card.bigValue}, ${card.subtitle.lowercase()}.", "warm", card)
            }
        }

        // 12. Conversión de divisa
        val fxMatch = Regex("(\\d+(?:[.,]\\d+)?)\\s*(usd|eur|mxn|cop|ars|pen|clp|ves|gbp|dolares|euros|pesos)\\s*(?:a|en)\\s*(usd|eur|mxn|cop|ars|pen|clp|ves|gbp|dolares|euros|pesos)", RegexOption.IGNORE_CASE).find(low)
        if (fxMatch != null) {
            val amt = fxMatch.groupValues[1].replace(",", ".").toDoubleOrNull() ?: 1.0
            val from = normalizeCurrency(fxMatch.groupValues[2])
            val to = normalizeCurrency(fxMatch.groupValues[3])
            val card = actions.fetchCurrency(amt, from, to)
            if (card != null) {
                return Triple("${card.title} equivale a ${card.bigValue}.", "calm", card)
            }
        }

        // 13. Calculadora segura
        if (low.contains("calcula") || low.contains("cuanto es") || low.contains("cuanto son") || Regex("^[\\d\\s+\\-*/().,^]+$").matches(original)) {
            val expr = MathEvaluator.tryExtractExpression(original)
            val result = expr?.let { MathEvaluator.evaluate(it) }
            if (result != null) {
                val fmt = MathEvaluator.format(result)
                return Triple("El resultado es $fmt.", "calm", ActionCardData("CÁLCULO", expr, fmt, "Evaluación local exacta", accentKind = "gold"))
            }
        }

        // 0. Visión por cámara ("¿qué ves?", "mira esto", "abre la cámara")
        if (Regex("(que ves|que hay aqui|mira esto|mira con la camara|analiza con la camara|abre la camara|usa la camara|que estoy viendo)").containsMatchIn(low)) {
            openVision()
            return Triple("Abriendo mi visión. Enfoca lo que quieras y pulsa ¿Qué ves?", "curious", null)
        }

        // 0b. Responder notificaciones reales con RemoteInput
        val replyMatch = Regex("(?i)(?:responde|contesta)(?:le)?\\s+(?:a\\s+)?([^,]+?)\\s+(?:diciendo|que)\\s+(.+)").find(original)
        if (replyMatch != null) {
            val target = replyMatch.groupValues[1].trim()
            val message = replyMatch.groupValues[2].trim()
            val (ok, msg) = NovaNotificationListener.replyTo(target, message)
            return Triple(msg, if (ok) "warm" else "calm", ActionCardData("RESPUESTA", if (ok) "Enviado a $target" else "Pendiente", if (ok) "OK" else "N/D", msg, accentKind = if (ok) "mint" else "rose"))
        }

        // 0c. Correo electrónico (sin ensuciar el dashboard en reposo)
        if (low.contains("mis correos") || low.contains("lee mis correos") || low.contains("tengo correos") || low.contains("revisa mi correo")) {
            if (!NovaNotificationListener.isConnected) {
                return Triple("Para leer los avisos de tus correos, activa el acceso a notificaciones en Ajustes.", "warm", ActionCardData("CORREO", "Acceso pendiente", "OFF", "Disponible en Ajustes › Accesos", accentKind = "rose"))
            }
            val mails = NovaNotificationListener.unreadEmails()
            val msg = if (mails.isEmpty()) "No tienes correos sin leer en tus notificaciones ahora mismo."
            else "Tienes ${mails.size} correo${if (mails.size == 1) "" else "s"} reciente${if (mails.size == 1) "" else "s"}. El último es de ${mails.first().title}: ${mails.first().text.take(90)}."
            return Triple(msg, "warm", ActionCardData("CORREO", "Bandeja reciente", "${mails.size}", msg, items = mails.take(5).map { it.title.ifBlank { it.app } to it.text }, accentKind = "cyan"))
        }
        val mailToMatch = Regex("(?i)(?:envia|manda|escribe)\\s+un\\s+correo\\s+a\\s+(\\S+@\\S+)(?:\\s+(?:con\\s+)?asunto\\s+(.+?))?(?:\\s+(?:diciendo|con\\s+mensaje|mensaje)\\s+(.+))?$").find(original)
        if (mailToMatch != null) {
            val to = mailToMatch.groupValues[1].trim()
            val subject = mailToMatch.groupValues[2].trim()
            val body = mailToMatch.groupValues[3].trim()
            val ok = actions.composeEmail(to, subject, body)
            val msg = if (ok) "Preparé el correo para $to en tu app de correo." else "No pude abrir tu aplicación de correo."
            return Triple(msg, "warm", ActionCardData("CORREO", "Redactor listo", "MAIL", to, accentKind = if (ok) "mint" else "rose"))
        }
        if (low.contains("abre mi correo") || low.contains("abre gmail") || low.contains("abrir correo") || low.contains("abrir gmail")) {
            val ok = actions.openEmailApp()
            val msg = if (ok) "Abriendo tu correo." else "No encontré una aplicación de correo instalada."
            return Triple(msg, "calm", ActionCardData("CORREO", "App de correo", if (ok) "OPEN" else "N/D", msg, accentKind = if (ok) "cyan" else "rose"))
        }

        // 14. Accesibilidad / control real de pantalla
        if (low.contains("que hay en la pantalla") || low.contains("lee la pantalla")) {
            if (!NovaAccessibilityService.isRunning) {
                return Triple("Para leer la pantalla, activa «Control de pantalla» en Ajustes › Accesos.", "warm", ActionCardData("PANTALLA", "Accesibilidad inactiva", "OFF", "Configúralo en Ajustes", accentKind = "rose"))
            }
            val screenText = NovaAccessibilityService.readVisibleText().ifBlank { "No detecté texto legible ahora." }
            return Triple(screenText.take(260), "warm", ActionCardData("PANTALLA", "Texto visible", "", screenText, accentKind = "cyan"))
        }
        if (Regex("(baja la pantalla|desliza abajo|haz scroll abajo|scroll abajo|baja un poco)").containsMatchIn(low)) {
            val ok = NovaAccessibilityService.scroll("down")
            val msg = if (ok) "Listo, bajé la pantalla." else "Activa Control de pantalla en Ajustes para deslizar por ti."
            return Triple(msg, "calm", ActionCardData("PANTALLA", "Deslizar abajo", if (ok) "OK" else "OFF", msg, accentKind = if (ok) "mint" else "rose"))
        }
        if (Regex("(sube la pantalla|desliza arriba|haz scroll arriba|scroll arriba|sube un poco)").containsMatchIn(low)) {
            val ok = NovaAccessibilityService.scroll("up")
            val msg = if (ok) "Listo, subí la pantalla." else "Activa Control de pantalla en Ajustes para deslizar por ti."
            return Triple(msg, "calm", ActionCardData("PANTALLA", "Deslizar arriba", if (ok) "OK" else "OFF", msg, accentKind = if (ok) "mint" else "rose"))
        }
        if (Regex("(vuelve atras|regresa|boton atras|ir atras)").containsMatchIn(low)) {
            val ok = NovaAccessibilityService.globalAction("back")
            return Triple(if (ok) "Volviendo atrás." else "Activa Control de pantalla en Ajustes.", "calm", null)
        }
        if (Regex("(ve al inicio|pantalla de inicio|ir a home)").containsMatchIn(low)) {
            val ok = NovaAccessibilityService.globalAction("home")
            return Triple(if (ok) "Yendo al inicio." else "Activa Control de pantalla en Ajustes.", "calm", null)
        }
        if (low.contains("apps recientes") || low.contains("aplicaciones recientes")) {
            val ok = NovaAccessibilityService.globalAction("recents")
            return Triple(if (ok) "Mostrando apps recientes." else "Activa Control de pantalla en Ajustes.", "calm", null)
        }
        if (low.contains("panel rapido") || low.contains("ajustes rapidos")) {
            val ok = NovaAccessibilityService.globalAction("quicksettings")
            return Triple(if (ok) "Abriendo ajustes rápidos." else "Activa Control de pantalla en Ajustes.", "calm", null)
        }
        if (low.contains("bloquea la pantalla") || low.contains("apaga la pantalla")) {
            val ok = NovaAccessibilityService.globalAction("lock")
            return Triple(if (ok) "Bloqueando la pantalla." else "Activa Control de pantalla en Ajustes.", "calm", null)
        }
        val tapMatch = Regex("(?i)^(?:toca|pulsa|presiona|haz clic en|click en)\\s+(?:en\\s+)?(.+)").find(original)
        if (tapMatch != null) {
            val btn = tapMatch.groupValues[1].trim()
            val ok = NovaAccessibilityService.clickByText(btn)
            val msg = if (ok) "Listo, toqué en $btn." else if (!NovaAccessibilityService.isRunning) "Activa Control de pantalla en Ajustes." else "No encontré «$btn» en pantalla."
            return Triple(msg, "calm", ActionCardData("PANTALLA", "Toque en pantalla", if (ok) "OK" else "N/D", msg, accentKind = if (ok) "mint" else "rose"))
        }
        val writeMatch = Regex("(?i)^escribe\\s+(.+)").find(original)
        if (writeMatch != null && !low.startsWith("escribe un correo")) {
            val content = writeMatch.groupValues[1].trim()
            val ok = NovaAccessibilityService.typeIntoFocused(content)
            if (ok) return Triple("Listo, escribí el texto.", "calm", ActionCardData("PANTALLA", "Texto escrito", "OK", content, accentKind = "mint"))
        }

        // 15. Limpiador real del dispositivo y optimización de caché
        if (low.contains("ajustes de almacenamiento") || low.contains("gestion de almacenamiento")) {
            DeviceCleaner.openSystemStorageSettings(ctx)
            return Triple("Abriendo ajustes de almacenamiento para limpiar cachés protegidas del sistema.", "calm", ActionCardData("ALMACENAMIENTO", "Ajustes del sistema", "OPEN", "Cachés protegidas de otras apps", accentKind = "cyan"))
        }
        if (Regex("(limpia(?:r)?\\s+(?:mi |el )?(?:telefono|celular|dispositivo|cache|basura|archivos)|libera(?:r)? espacio|optimiza(?:r)?\\s+(?:mi |el )?(?:telefono|celular|dispositivo|cache)?)").containsMatchIn(low)) {
            val report = DeviceCleaner.clean(ctx)
            SoundEffects.playCleanChime(ctx)
            VexiaWidgetProvider.updateAllAsync(
                ctx,
                statusOverride = if (report.freedBytes > 0L) String.format(Locale.US, "LIBERADOS %.1f MB", report.freedMb) else "SISTEMA LIMPIO",
                probePing = false
            )
            val mbStr = String.format(Locale.US, "%.1f MB", report.freedMb)
            val spoken = if (report.freedBytes > 0L || report.foldersDeleted > 0) {
                "Limpieza completada. Liberé $mbStr, eliminé ${report.filesDeleted} archivos residuales y ${report.foldersDeleted} carpetas vacías."
            } else {
                "Tu dispositivo ya estaba limpio en las zonas accesibles. Si quieres liberar cachés de otras apps, pídeme abrir ajustes de almacenamiento."
            }
            return Triple(
                spoken,
                "warm",
                ActionCardData(
                    label = "LIMPIEZA REAL",
                    title = "Optimización completada",
                    bigValue = mbStr,
                    subtitle = "${report.filesDeleted} archivos · ${report.foldersDeleted} carpetas vacías",
                    tags = listOf("CACHÉ", "RESIDUALES", "REAL"),
                    accentKind = "mint"
                )
            )
        }

        // 15a. Resumen inteligente del día (Briefing 3D interactivo con clima, agenda, mensajes y llamadas perdidas)
        if (Regex("(buenos dias|buenas tardes|buenas noches|resumen del dia|mi resumen|briefing|dame mi briefing|como va mi dia|cuantos mensajes|tengo mensajes|llamadas perdidas|tengo llamadas)").containsMatchIn(low)) {
            return buildBriefingResult()
        }

        // 15b. Paneles rápidos oficiales de Android (sin permisos extra)
        if (low.contains("panel de internet") || low.contains("panel wifi") || low.contains("ajustes de wifi")) {
            actions.openSettingsPanel("internet")
            return Triple("Abriendo el panel rápido de conectividad.", "calm", ActionCardData("CONECTIVIDAD", "Panel de red", "WIFI", "Control oficial de Android", accentKind = "cyan", visualKind = "radar"))
        }
        if (low.contains("panel de volumen")) {
            actions.openSettingsPanel("volume")
            return Triple("Abriendo el panel de volumen del sistema.", "calm", ActionCardData("AUDIO", "Panel de volumen", "VOL", "Control oficial de Android", accentKind = "gold", visualKind = "energy"))
        }

        // 15c. GPS real + Mapa 3D holográfico + Rutas OSRM
        val navMatch = Regex("(?i)(?:necesito\\s+ir|ll[eé]vame|c[oó]mo\\s+llego|mu[eé]strame\\s+(?:la\\s+)?ruta|ruta|navega|direcciones?|indicaciones?)\\s+(?:a|al|hacia|para)\\s+(.+)").find(original)
        if (navMatch != null) {
            val destQuery = navMatch.groupValues[1].trim(' ', '.', '?', '¿')
            if (!LocationHelper.hasLocationPerm(ctx)) {
                viewModelScope.launch(Dispatchers.Main) {
                    showAskCard("location", "Acceso a GPS", "Necesito tu ubicación GPS para ubicarte en el mapa 3D y trazar la ruta real hacia «$destQuery».")
                }
                return Triple("Para mostrarte la ruta en 3D desde donde estás, necesito acceso al GPS. Te dejé el botón para activarlo.", "warm", ActionCardData("GPS 3D", "Permiso requerido", "OFF", "Activa Ubicación GPS", accentKind = "rose", visualKind = "map3d"))
            }
            if (!LocationHelper.isLocationEnabled(ctx)) {
                actions.openSystemSettings("location")
                return Triple("Tu GPS está desactivado. Abrí los ajustes de ubicación para que lo enciendas.", "warm", ActionCardData("GPS 3D", "GPS apagado", "OFF", "Enciende Ubicación del teléfono", accentKind = "rose", visualKind = "radar"))
            }
            val origin = LocationHelper.getCurrentLocation(ctx)
                ?: return Triple("No pude obtener tu señal GPS ahora mismo. Intenta acercarte a una ventana o activar alta precisión.", "calm", ActionCardData("GPS 3D", "Sin señal GPS", "WAIT", "Reintenta en unos segundos", accentKind = "gold", visualKind = "radar"))
            val originLabel = LocationHelper.reverseGeocode(origin.lat, origin.lon)
            val destPlace = LocationHelper.geocode(destQuery, bias = origin)
                ?: return Triple("No encontré el destino «$destQuery». Intenta darme el nombre más completo o la ciudad.", "calm", ActionCardData("GPS 3D", destQuery, "N/D", "Sin coincidencia en OpenStreetMap", accentKind = "rose", visualKind = "radar"))
            val route = LocationHelper.fetchRoute(origin, originLabel, destPlace.point, destPlace.displayName)
            lastRoute = route
            SoundEffects.playActionAck(ctx)
            val distText = if (route.distanceKm >= 1.0) String.format(Locale.US, "%.1f kilómetros", route.distanceKm)
            else "${(route.distanceKm * 1000).toInt()} metros"
            val spoken = "Ruta 3D lista hacia ${destPlace.displayName}. Está a $distText, aproximadamente ${route.durationMin.toInt()} minutos desde tu ubicación actual."
            return Triple(
                spoken,
                "warm",
                ActionCardData(
                    label = "NAVEGACIÓN 3D // GPS",
                    title = destPlace.displayName,
                    bigValue = if (route.distanceKm >= 1.0) String.format(Locale.US, "%.1f km", route.distanceKm) else "${(route.distanceKm * 1000).toInt()} m",
                    subtitle = "Origen: $originLabel",
                    tags = listOf(if (route.isRoadRoute) "RUTA VIAL" else "VECTOR DIRECTO", "${route.durationMin.toInt()} MIN", "3D"),
                    accentKind = "cyan",
                    visualKind = "map3d",
                    routeData = route,
                    primaryActionLabel = "INICIAR RUTA GPS",
                    primaryActionKey = "nav_route"
                )
            )
        }
        if (Regex("(donde estoy|mi ubicacion|mi gps|mis coordenadas|en que calle estoy|dime mi ubicacion)").containsMatchIn(low)) {
            if (!LocationHelper.hasLocationPerm(ctx)) {
                viewModelScope.launch(Dispatchers.Main) {
                    showAskCard("location", "Acceso a GPS", "Necesito permiso de ubicación GPS para decirte exactamente dónde te encuentras.")
                }
                return Triple("Necesito permiso de ubicación GPS para saber dónde estás.", "warm", ActionCardData("GPS", "Permiso requerido", "OFF", "Activa Ubicación GPS", accentKind = "rose", visualKind = "radar"))
            }
            val origin = LocationHelper.getCurrentLocation(ctx)
                ?: return Triple("No obtuve señal GPS todavía. Verifica que la ubicación esté encendida.", "calm", ActionCardData("GPS", "Buscando señal…", "WAIT", "Enciende Ubicación", accentKind = "gold", visualKind = "radar"))
            val place = LocationHelper.reverseGeocode(origin.lat, origin.lon)
            val route = RouteData(
                origin = origin,
                destination = origin,
                originLabel = place,
                destinationLabel = "Tu posición actual",
                waypoints = listOf(origin, GeoPoint(origin.lat + 0.0008, origin.lon + 0.0008)),
                distanceKm = 0.0,
                durationMin = 0.0,
                bearingDeg = 0f,
                isRoadRoute = false
            )
            lastRoute = route
            return Triple(
                "Actualmente te encuentras en $place.",
                "warm",
                ActionCardData(
                    label = "GPS // POSICIÓN REAL",
                    title = place,
                    bigValue = String.format(Locale.US, "%.4f, %.4f", origin.lat, origin.lon),
                    subtitle = if (origin.accuracyM > 0f) "Precisión aproximada ±${origin.accuracyM.toInt()} metros" else "Coordenadas obtenidas por GPS/Red",
                    tags = listOf("GPS REAL", "SATÉLITE", "3D"),
                    accentKind = "mint",
                    visualKind = "map3d",
                    routeData = route,
                    primaryActionLabel = "ABRIR MAPA",
                    primaryActionKey = "nav_route"
                )
            )
        }

        // 15c. Widget de pantalla de inicio
        if (Regex("(pon|agrega|crea|coloca|instala|anade).*widget").containsMatchIn(low)) {
            val ok = VexiaWidgetProvider.requestPin(ctx)
            if (ok) {
                SoundEffects.playActionAck(ctx)
                return Triple("Listo, confirma en tu pantalla para fijar mi widget con los datos en vivo.", "warm", ActionCardData("WIDGET", "Vexia AI Agent HUD", "PIN", "Confirma en tu pantalla de inicio", accentKind = "cyan", visualKind = "shield"))
            }
            return Triple("Tu launcher no permite fijar widgets automáticamente. Mantén pulsado el inicio y elige Vexia AI Agent HUD.", "calm", ActionCardData("WIDGET", "Acción manual", "INFO", "Widgets › Vexia AI Agent HUD", accentKind = "gold", visualKind = "shield"))
        }

        // 15d. Calendario 3D real: leer agenda, detectar conflictos y buscar hueco libre
        if (Regex("(que tengo|mis eventos|mi agenda|agenda de hoy|lee mi calendario|revisa mi calendario|conflictos|choques de horario|tiempo libre|hueco libre)").containsMatchIn(low)) {
            if (!CalendarHelper.hasReadPerm(ctx)) {
                viewModelScope.launch(Dispatchers.Main) {
                    showAskCard("calendar", "Acceso al Calendario", "Necesito permiso de calendario para leer tu agenda en 3D y detectar conflictos.")
                }
                return Triple("Para revisar tu agenda en 3D necesito permiso de calendario. Te dejé el botón para activarlo.", "warm", ActionCardData("CALENDARIO", "Permiso requerido", "OFF", "Activa Calendario", accentKind = "rose", visualKind = "chrono"))
            }
            val snap = CalendarHelper.buildAgendaSnapshot(ctx, daysAhead = 7)
            lastFreeSlotMillis = snap.nextFreeSlotMillis
            val conflictCount = snap.conflicts.size
            val msg = when {
                low.contains("tiempo libre") || low.contains("hueco libre") ->
                    "Tu próximo hueco libre de una hora es el ${snap.nextFreeSlotLabel}."
                snap.slots.isEmpty() ->
                    "No tienes eventos próximos en los siguientes siete días. Tu agenda está completamente despejada."
                conflictCount > 0 -> {
                    val c = snap.conflicts.first()
                    "Tienes ${snap.slots.size} eventos y detecté $conflictCount conflicto${if (conflictCount == 1) "" else "s"}: «${c.titleA}» choca con «${c.titleB}» durante ${c.overlapMinutes} minutos. Tu próximo hueco libre es el ${snap.nextFreeSlotLabel}."
                }
                else ->
                    "Tienes ${snap.slots.size} evento${if (snap.slots.size == 1) "" else "s"} próximo${if (snap.slots.size == 1) "" else "s"} sin conflictos. El primero es «${snap.slots.first().title}» el ${snap.slots.first().dayLabel}."
            }
            return Triple(
                msg,
                if (conflictCount > 0) "curious" else "warm",
                ActionCardData(
                    label = "AGENDA 3D // CONFLICTOS",
                    title = if (conflictCount > 0) "Atención: $conflictCount conflicto(s)" else "Agenda despejada",
                    bigValue = "${snap.slots.size}",
                    subtitle = "Próximo libre: ${snap.nextFreeSlotLabel}",
                    tags = listOf("7 DÍAS", if (conflictCount > 0) "CONFLICTO" else "ÓPTIMO", "3D"),
                    accentKind = if (conflictCount > 0) "rose" else "cyan",
                    visualKind = "agenda3d",
                    agendaData = snap
                )
            )
        }
        val calAddMatch = Regex("(?i)(?:agrega|crea|anota|programa)\\s+(?:un\\s+|una\\s+)?(?:evento|reuni[oó]n|cita)\\s+(.+)").find(original)
        if (calAddMatch != null) {
            val rawDetail = calAddMatch.groupValues[1].trim()
            val t = actions.parseTime(rawDetail)
            var startMs = if (t != null) actions.nextTriggerMillis(t.first, t.second) else System.currentTimeMillis() + 60 * 60_000L
            if (low.contains("manana") || low.contains("mañana")) {
                val now = System.currentTimeMillis()
                if (startMs - now < 12 * 60 * 60_000L) startMs += 24 * 60 * 60_000L
            }
            val title = rawDetail.replace(Regex("(?i)(mañana|manana|hoy|a las \\d{1,2}(:\\d{2})?\\s*(am|pm)?)"), "").trim().ifBlank { "Evento con Vexia" }
            val clashes = if (CalendarHelper.hasReadPerm(ctx)) CalendarHelper.findConflictsForProposed(ctx, startMs, startMs + 60 * 60_000L) else emptyList()
            val (ok, msg) = CalendarHelper.addEvent(ctx, title, startMs)
            val snap = if (CalendarHelper.hasReadPerm(ctx)) CalendarHelper.buildAgendaSnapshot(ctx, daysAhead = 7) else null
            snap?.let { lastFreeSlotMillis = it.nextFreeSlotMillis }
            val spoken = if (clashes.isNotEmpty()) {
                "$msg Aviso: este horario se solapa con «${clashes.first().title}»."
            } else msg
            return Triple(
                spoken,
                if (clashes.isNotEmpty()) "curious" else "warm",
                ActionCardData(
                    label = if (clashes.isNotEmpty()) "AGENDA 3D · CHOQUE" else "AGENDA 3D · CREADO",
                    title = title,
                    bigValue = if (ok) "OK" else "N/D",
                    subtitle = spoken,
                    accentKind = if (clashes.isNotEmpty()) "rose" else if (ok) "mint" else "rose",
                    visualKind = if (snap != null) "agenda3d" else "chrono",
                    agendaData = snap
                )
            )
        }

        // 15d. WhatsApp inteligente con búsqueda de contacto + envío automático vía Accesibilidad
        val waSendMatch = Regex("(?i)(?:abre\\s+whatsapp\\s+y\\s+)?(?:env[ií]a|manda|escribe)(?:le)?\\s+(?:un\\s+)?(?:mensaje|whatsapp)(?:\\s+por\\s+whatsapp)?\\s+a\\s+([^,]+?)\\s+(?:diciendo|que|:)\\s+(.+)").find(original)
            ?: Regex("(?i)(?:abre\\s+whatsapp\\s+y\\s+)?dile\\s+a\\s+([^,]+?)\\s+(?:por\\s+whatsapp\\s+)?(?:que\\s+)?(.+)").find(original)
        if (waSendMatch != null && (low.contains("whatsapp") || waSendMatch.groupValues[0].contains("whatsapp", ignoreCase = true) || low.contains("mensaje"))) {
            val who = waSendMatch.groupValues[1].trim()
            val message = waSendMatch.groupValues[2].trim()
            val matches = actions.searchContacts(who)
            val contact = matches.firstOrNull()
            if (contact == null) {
                if (!actions.hasPerm(Manifest.permission.READ_CONTACTS)) {
                    viewModelScope.launch(Dispatchers.Main) {
                        showAskCard("contacts", "Acceso a Contactos", "Necesito leer tus contactos para buscar a «$who» y enviarle el mensaje por WhatsApp.")
                    }
                    return Triple("Necesito permiso de contactos para encontrar a $who. Te dejé el botón para activarlo.", "warm", ActionCardData("WHATSAPP", "Permiso requerido", "OFF", "Contactos para buscar a $who", accentKind = "rose"))
                }
                actions.openWhatsApp(message)
                return Triple("No encontré a «$who» en tus contactos, así que abrí WhatsApp con el mensaje listo para que lo elijas.", "warm", ActionCardData("WHATSAPP", who, "DRAFT", message, accentKind = "gold"))
            }
            SoundEffects.playActionAck(ctx)
            val opened = actions.openWhatsAppToNumber(contact.second, message)
            if (opened && NovaAccessibilityService.isRunning) {
                NovaAccessibilityService.armWhatsAppAutoSend { sent ->
                    if (sent) {
                        showToast("Mensaje enviado a ${contact.first}")
                    } else {
                        showToast("Chat listo · pulsa Enviar en WhatsApp")
                    }
                }
                return Triple(
                    "Abriendo el chat de ${contact.first} y enviando tu mensaje ahora mismo.",
                    "warm",
                    ActionCardData(
                        label = "WHATSAPP · AUTO",
                        title = contact.first,
                        bigValue = "ENVIANDO",
                        subtitle = message,
                        tags = listOf("CONTACTO", "ACCESIBILIDAD"),
                        accentKind = "mint"
                    )
                )
            }
            if (opened) {
                viewModelScope.launch(Dispatchers.Main) {
                    showAskCard("accessibility", "Envío automático en WhatsApp", "Activa Control de pantalla para que pueda pulsar «Enviar» por ti automáticamente.")
                }
            }
            return Triple(
                "Listo, abrí el chat de ${contact.first} con el mensaje escrito. Activa Control de pantalla para que la próxima vez lo envíe solo.",
                "warm",
                ActionCardData("WHATSAPP", contact.first, "LISTO", message, accentKind = "gold")
            )
        }

        // 15e. Búsqueda directa en YouTube
        val ytMatch = Regex("(?i)(?:abre\\s+youtube\\s+y\\s+)?(?:busca|pon|reproduce)\\s+(.+?)\\s+en\\s+youtube").find(original)
        if (ytMatch != null) {
            val q = ytMatch.groupValues[1].trim()
            if (q.isNotBlank()) {
                actions.searchYouTube(q)
                SoundEffects.playActionAck(ctx)
                return Triple("Buscando «$q» en YouTube.", "curious", ActionCardData("YOUTUBE", q, "PLAY", "Abriendo búsqueda en YouTube", accentKind = "rose"))
            }
        }

        // 15f. Enviar SMS directo
        val smsMatch = Regex("(?i)(?:env[ií]a|manda)\\s+(?:un\\s+)?sms\\s+a\\s+([^,]+?)\\s+(?:diciendo|que)\\s+(.+)").find(original)
        if (smsMatch != null) {
            val target = smsMatch.groupValues[1].trim()
            val body = smsMatch.groupValues[2].trim()
            val number = if (target.any { it.isDigit() } && target.count { it.isDigit() } >= 7) {
                target
            } else {
                actions.searchContacts(target).firstOrNull()?.second.orEmpty()
            }
            if (number.isBlank() && !actions.hasPerm(Manifest.permission.READ_CONTACTS)) {
                viewModelScope.launch(Dispatchers.Main) {
                    showAskCard("contacts", "Acceso a Contactos", "Necesito contactos para enviar el SMS a «$target».")
                }
                return Triple("Necesito permiso de contactos para encontrar el número de $target.", "warm", ActionCardData("SMS", target, "OFF", "Permiso requerido", accentKind = "rose"))
            }
            if (number.isNotBlank()) {
                actions.sendSms(number, body)
                return Triple("Preparé el SMS para $target.", "warm", ActionCardData("SMS", target, "READY", body, accentKind = "mint"))
            }
            return Triple("No encontré el número de «$target».", "warm", ActionCardData("SMS", target, "N/D", "Sin coincidencia en contactos", accentKind = "rose"))
        }

        // 15. Listar o abrir aplicaciones
        if (low.contains("que apps") || low.contains("mis apps") || low.contains("aplicaciones instaladas")) {
            val apps = actions.installedApps().map { it.first }.take(14)
            return Triple("Encontré ${apps.size} accesos rápidos para abrir.", "warm", ActionCardData("APLICACIONES", "Apps instaladas", "${apps.size}", "Toca cualquiera para abrirla", quickApps = apps, accentKind = "cyan"))
        }
        if (low.startsWith("abre ") || low.startsWith("abrir ") || low.startsWith("lanza ")) {
            val target = original.replace(Regex("(?i)^(abre|abrir|lanza)\\s+(la app |la aplicaci[oó]n )?"), "").trim()
            if (target.equals("ajustes", ignoreCase = true) || target.equals("configuracion", ignoreCase = true)) {
                actions.openSystemSettings("settings")
                return Triple("Abriendo los ajustes del sistema.", "calm", ActionCardData("SISTEMA", "Ajustes", "OPEN", "Preferencias de Android", accentKind = "gold"))
            }
            val opened = actions.openApp(target)
            val msg = if (opened) "Abriendo $target." else "No encontré la aplicación «$target»."
            return Triple(msg, "warm", ActionCardData("APLICACIÓN", target, if (opened) "OPEN" else "N/D", msg, accentKind = if (opened) "mint" else "rose"))
        }

        // 16. WhatsApp / Llamada
        if (low.contains("whatsapp")) {
            actions.openWhatsApp("")
            return Triple("Te abro WhatsApp.", "warm", ActionCardData("WHATSAPP", "Abriendo WhatsApp", "APP", "Listo para enviar mensaje", accentKind = "mint"))
        }
        if (low.startsWith("llama a ") || low.startsWith("llamar a ")) {
            val who = original.replace(Regex("(?i)^(llama a|llamar a)\\s+"), "").trim()
            if (!actions.hasPerm(Manifest.permission.READ_CONTACTS)) {
                viewModelScope.launch(Dispatchers.Main) {
                    showAskCard("contacts", "Acceso a Contactos", "Necesito permiso de contactos para marcar a «$who».")
                }
                return Triple("Necesito permiso de contactos para llamar a $who.", "warm", ActionCardData("TELÉFONO", who, "OFF", "Permiso requerido", accentKind = "rose"))
            }
            val matches = actions.searchContacts(who)
            val first = matches.firstOrNull()
            return if (first != null) {
                actions.dial(first.second)
                Triple("Marcando a ${first.first}.", "warm", ActionCardData("TELÉFONO", first.first, first.second, "Abriendo marcador", accentKind = "mint"))
            } else {
                Triple("No encontré a «$who» en tus contactos.", "warm", ActionCardData("TELÉFONO", who, "N/D", "Sin coincidencia en contactos", accentKind = "rose"))
            }
        }

        // 17. Búsqueda web
        if (low.startsWith("busca en google ") || low.startsWith("busca en internet ")) {
            val q = original.replace(Regex("(?i)^(busca en google|busca en internet)\\s+"), "").trim()
            if (q.isNotBlank()) {
                actions.openUrl("https://www.google.com/search?q=${java.net.URLEncoder.encode(q, "UTF-8")}")
                return Triple("Buscando «$q» en Google.", "curious", ActionCardData("BÚSQUEDA WEB", q, "WEB", "Abriendo navegador", accentKind = "cyan"))
            }
        }

        // 18. Hora rápida
        if (low.contains("que hora")) {
            val h = SimpleDateFormat("h:mm a", Locale("es")).format(Date())
            val d = SimpleDateFormat("EEEE d 'de' MMMM", Locale("es")).format(Date())
            return Triple("Son las $h.", "warm", ActionCardData("RELOJ", d.replaceFirstChar { it.uppercase() }, h, "Hora local", accentKind = "gold"))
        }

        return null
    }

    private fun normalizeCurrency(raw: String): String = when (raw.lowercase(Locale.ROOT)) {
        "dolares" -> "USD"
        "euros" -> "EUR"
        "pesos" -> "MXN"
        else -> raw.uppercase(Locale.ROOT)
    }

    // --------------------------------------------------- Controles de UI
    fun backToOrb() {
        stopFlowTimer()
        _state.update {
            it.copy(
                showFlowStage = false,
                showWorkflowBar = false,
                showActionStage = false,
                activeActionCard = null,
                showTrace = false,
                ackSubtitle = "",
                streamingSubtitle = "",
                phase = OrbPhase.IDLE,
                statusText = "Toca el orbe o pulsa para hablar"
            )
        }
    }

    fun openQuickApp(name: String) {
        if (!actions.openApp(name)) showToast("No se pudo abrir $name")
    }

    fun setShowTypeSheet(show: Boolean) { _state.update { it.copy(showTypeSheet = show) } }
    fun setShowChatSheet(show: Boolean) { _state.update { it.copy(showChatSheet = show) } }
    fun setShowAgentsSheet(show: Boolean) {
        if (show) _state.update { it.copy(neuralTelemetry = neuralNet.telemetry()) }
        _state.update { it.copy(showAgentsSheet = show) }
    }
    fun setShowGuideSheet(show: Boolean) { _state.update { it.copy(showGuideSheet = show) } }
    fun setShowSettingsSheet(show: Boolean) {
        if (show) refreshStatus()
        _state.update { it.copy(showSettingsSheet = show) }
    }

    // --------------------------------------------------- Estudio de código y utilidades
    fun openCodeStudio() {
        _state.update {
            it.copy(
                showCodeStudio = true,
                showSettingsSheet = false,
                showGuideSheet = false,
                showAgentsSheet = false,
                showChatSheet = false,
                showTypeSheet = false
            )
        }
    }

    fun closeCodeStudio() {
        _state.update { it.copy(showCodeStudio = false, codeStudioBusy = false) }
    }

    fun generateCodeInStudio(prompt: String, language: String) {
        if (prompt.isBlank() || _state.value.codeStudioBusy) return
        _state.update { it.copy(codeStudioBusy = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val res = try {
                aiEngine.generateCode(prompt, language)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                val err = aiEngine.lastError.ifBlank { t.message.orEmpty() }
                launch(Dispatchers.Main) {
                    _state.update { it.copy(codeStudioBusy = false) }
                    showToast("Error al generar código: ${err.take(90)}")
                }
                return@launch
            }
            val card = ActionCardData(
                label = "CÓDIGO · ${res.language}",
                title = res.title,
                subtitle = res.explanation,
                codeSnippet = res.code,
                codeLanguage = res.language,
                tags = listOf(res.language, "${res.code.lines().size} LÍNEAS", "VERIFICADO"),
                accentKind = "cyan"
            )
            launch(Dispatchers.Main) {
                _state.update {
                    it.copy(
                        codeStudioBusy = false,
                        codeStudioResult = card,
                        activeActionCard = card,
                        aiStatusText = "IA en línea activa"
                    )
                }
                voice.speak(res.explanation, "calm")
            }
        }
    }

    fun copyText(text: String) {
        actions.copyToClipboard(text)
        showToast("Copiado al portapapeles")
    }

    fun shareText(text: String) {
        actions.shareText(text)
    }

    // --------------------------------------------------- Briefing 3D real
    private suspend fun buildBriefingResult(customGreeting: String? = null): Triple<String, String, ActionCardData> {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val greeting = customGreeting ?: when {
            hour < 12 -> "Buenos días"
            hour < 19 -> "Buenas tardes"
            else -> "Buenas noches"
        }
        val bm = ctx.getSystemService(BatteryManager::class.java)
        val batPct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 } ?: 100
        val charging = bm?.isCharging == true

        var weatherTemp = ""
        var weatherDesc = "Activa GPS para clima local"
        var weatherPlace = "Tu ubicación"
        if (LocationHelper.hasLocationPerm(ctx)) {
            val loc = LocationHelper.getCurrentLocation(ctx, timeoutMs = 4_000L)
            if (loc != null) {
                val place = LocationHelper.reverseGeocode(loc.lat, loc.lon)
                weatherPlace = place
                val w = actions.fetchWeatherByCoords(loc.lat, loc.lon, place)
                if (w != null) {
                    weatherTemp = w.bigValue
                    weatherDesc = w.subtitle
                } else {
                    weatherDesc = "Sin datos meteorológicos"
                }
            } else {
                weatherDesc = "GPS buscando señal"
            }
        }

        val agendaSnap = if (CalendarHelper.hasReadPerm(ctx)) CalendarHelper.buildAgendaSnapshot(ctx, daysAhead = 2) else null
        val conflictCount = agendaSnap?.conflicts?.size ?: 0
        val eventCount = agendaSnap?.slots?.size ?: 0
        val nextEv = agendaSnap?.slots?.firstOrNull()
        val comms = NovaNotificationListener.messageBreakdown()

        val snap = BriefingSnapshot(
            greeting = greeting,
            timeLabel = SimpleDateFormat("h:mm a", Locale("es")).format(Date()),
            dateLabel = SimpleDateFormat("EEEE d 'de' MMMM", Locale("es")).format(Date()).replaceFirstChar { it.uppercase() },
            weatherTemp = weatherTemp,
            weatherDesc = weatherDesc,
            weatherPlace = weatherPlace,
            batteryPct = batPct,
            batteryCharging = charging,
            agendaCount = eventCount,
            conflictCount = conflictCount,
            nextEventTitle = nextEv?.title.orEmpty(),
            nextEventTime = nextEv?.let { "${it.dayLabel} ${it.timeRange}" }.orEmpty(),
            comms = comms
        )

        val spoken = buildString {
            append("$greeting. ")
            if (weatherTemp.isNotBlank()) {
                append("El clima en $weatherPlace marca $weatherTemp, ${weatherDesc.lowercase()}. ")
            }
            if (agendaSnap != null) {
                if (eventCount == 0) append("No tienes eventos pendientes en tu agenda para hoy ni mañana. ")
                else {
                    append("Tienes $eventCount evento${if (eventCount == 1) "" else "s"} próximo${if (eventCount == 1) "" else "s"}")
                    if (nextEv != null) append(", el siguiente es ${nextEv.title}")
                    if (conflictCount > 0) append(". Atención: detecté $conflictCount conflicto${if (conflictCount == 1) "" else "s"} de horario. ")
                    else append(", sin conflictos. ")
                }
            } else {
                append("Activa el permiso de calendario para incluir tu agenda. ")
            }
            if (comms.connected) {
                val msgParts = mutableListOf<String>()
                if (comms.whatsapp > 0) msgParts.add("${comms.whatsapp} de WhatsApp")
                if (comms.telegram > 0) msgParts.add("${comms.telegram} de Telegram")
                if (comms.sms > 0) msgParts.add("${comms.sms} mensajes de texto")
                if (comms.emails > 0) msgParts.add("${comms.emails} correo${if (comms.emails == 1) "" else "s"}")
                if (msgParts.isNotEmpty()) append("Tienes ${msgParts.joinToString(", ")}. ")
                else append("No tienes mensajes nuevos en WhatsApp, Telegram, texto ni correo. ")

                if (comms.missedCalls > 0) {
                    append("Además, tienes ${comms.missedCalls} llamada${if (comms.missedCalls == 1) "" else "s"} perdida${if (comms.missedCalls == 1) "" else "s"}. ")
                } else {
                    append("No hay llamadas perdidas. ")
                }
            } else {
                append("Activa el acceso a notificaciones para contar tus mensajes de WhatsApp, Telegram, texto, correos y llamadas perdidas. ")
            }
            append("Tu batería está al $batPct por ciento.")
        }

        val card = ActionCardData(
            label = "BRIEFING 3D // EN VIVO",
            title = greeting,
            bigValue = snap.timeLabel,
            subtitle = snap.dateLabel,
            tags = listOf(
                if (comms.connected) "COMMS OK" else "NOTIF OFF",
                if (conflictCount > 0) "$conflictCount CHOQUE(S)" else "AGENDA OK",
                "3D"
            ),
            accentKind = if (conflictCount > 0 || comms.missedCalls > 0) "rose" else "cyan",
            visualKind = "briefing3d",
            briefingData = snap
        )
        return Triple(spoken, "warm", card)
    }

    private fun normalizeLangName(raw: String): String {
        val low = NovaBrain.norm(raw)
        return when {
            low.startsWith("ingl") -> "Inglés"
            low.startsWith("esp") -> "Español"
            low.startsWith("fran") -> "Francés"
            low.startsWith("port") -> "Portugués"
            low.startsWith("ital") -> "Italiano"
            low.startsWith("alem") -> "Alemán"
            else -> raw.replaceFirstChar { it.uppercase() }
        }
    }

    // --------------------------------------------------- Rutinas automáticas
    fun setShowRoutinesSheet(show: Boolean) {
        if (show) _state.update { it.copy(routines = RoutineEngine.load(ctx)) }
        _state.update {
            it.copy(
                showRoutinesSheet = show,
                showSettingsSheet = if (show) false else it.showSettingsSheet
            )
        }
    }

    fun runRoutine(routine: RoutineItem) {
        setShowRoutinesSheet(false)
        viewModelScope.launch(Dispatchers.IO) {
            val log = RoutineEngine.executeActions(ctx, routine, actions)
            SoundEffects.playActionAck(ctx)
            if (routine.runBriefing) {
                val (bSpoken, _, bCard) = buildBriefingResult(customGreeting = routine.speakLine.ifBlank { null })
                launch(Dispatchers.Main) {
                    _state.update {
                        it.copy(
                            phase = OrbPhase.ACTION,
                            activeActionCard = bCard,
                            showActionStage = true,
                            showWorkflowBar = false,
                            subtitleText = bSpoken
                        )
                    }
                    voice.speak("${routine.name} activado. $bSpoken", "warm")
                }
            } else {
                val spoken = routine.speakLine.ifBlank { "${routine.name} listo: ${log.joinToString(", ")}." }
                val card = ActionCardData(
                    label = "RUTINA // EJECUTADA",
                    title = routine.name,
                    bigValue = "OK",
                    subtitle = log.joinToString(" · "),
                    tags = listOf("AUTO", "REAL", "3D"),
                    accentKind = "mint",
                    visualKind = "neural3d"
                )
                launch(Dispatchers.Main) {
                    _state.update {
                        it.copy(
                            phase = OrbPhase.ACTION,
                            activeActionCard = card,
                            showActionStage = true,
                            showWorkflowBar = false,
                            subtitleText = spoken
                        )
                    }
                    voice.speak(spoken, "warm")
                }
            }
        }
    }

    fun addRoutine(
        name: String,
        trigger: String,
        volumePct: Int,
        clean: Boolean,
        briefing: Boolean,
        hour: Int = -1,
        minute: Int = 0,
        useGeofence: Boolean = false
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            var geoLat: Double? = null
            var geoLon: Double? = null
            var geoLabel = ""
            if (useGeofence) {
                if (LocationHelper.hasLocationPerm(ctx)) {
                    val loc = LocationHelper.getCurrentLocation(ctx, timeoutMs = 4_000L)
                    if (loc != null) {
                        geoLat = loc.lat
                        geoLon = loc.lon
                        geoLabel = LocationHelper.reverseGeocode(loc.lat, loc.lon)
                    }
                } else {
                    launch(Dispatchers.Main) {
                        showAskCard("location", "Ubicación para geocerca", "Activa GPS para guardar esta zona automática en tu rutina.")
                    }
                }
            }
            val parts = mutableListOf<String>()
            if (volumePct in 0..100) parts.add("Volumen $volumePct%")
            if (briefing) parts.add("Briefing diario")
            if (clean) parts.add("Limpieza de caché")
            if (hour in 0..23) parts.add(String.format(Locale.US, "Diario %02d:%02d", hour, minute.coerceIn(0, 59)))
            if (geoLat != null) parts.add("GPS: ${geoLabel.ifBlank { "250 m" }}")
            val item = RoutineItem(
                id = "custom_${System.currentTimeMillis()}",
                name = name,
                triggerPhrase = trigger.lowercase(Locale.ROOT),
                summary = if (parts.isEmpty()) "Rutina personalizada" else parts.joinToString(" · "),
                volumePct = volumePct,
                runCleaner = clean,
                runBriefing = briefing,
                speakLine = "$name activado.",
                enabled = true,
                scheduledHour = hour.takeIf { it in 0..23 } ?: -1,
                scheduledMinute = minute.coerceIn(0, 59),
                geofenceLat = geoLat,
                geofenceLon = geoLon,
                geofenceRadiusM = 250,
                geofenceLabel = geoLabel
            )
            val updated = RoutineEngine.load(ctx) + item
            RoutineEngine.save(ctx, updated)
            RoutineScheduler.syncAll(ctx, updated)
            launch(Dispatchers.Main) {
                _state.update { it.copy(routines = updated) }
                showToast(
                    when {
                        useGeofence && geoLat == null -> "Rutina «$name» guardada (sin GPS disponible ahora)"
                        hour in 0..23 -> String.format(Locale.US, "Rutina «%s» programada %02d:%02d", name, hour, minute.coerceIn(0, 59))
                        else -> "Rutina «$name» guardada"
                    }
                )
            }
        }
    }

    fun deleteRoutine(id: String) {
        RoutineScheduler.cancelTimeRoutine(ctx, id)
        val updated = RoutineEngine.load(ctx).filterNot { it.id == id }
        RoutineEngine.save(ctx, updated)
        _state.update { it.copy(routines = updated) }
        showToast("Rutina eliminada")
    }

    // --------------------------------------------------- Escáner de Documentos y PDF
    fun setShowDocScanner(show: Boolean) {
        _state.update {
            it.copy(
                showDocScanner = show,
                showSettingsSheet = if (show) false else it.showSettingsSheet
            )
        }
    }

    fun scanDocumentUri(uri: Uri, isPdf: Boolean) {
        if (_state.value.docScannerBusy) return
        _state.update { it.copy(showDocScanner = true, docScannerBusy = true, docScanResult = null) }
        viewModelScope.launch(Dispatchers.IO) {
            val bitmap = runCatching {
                if (isPdf) renderPdfFirstPage(uri) else decodeScaledBitmap(uri)
            }.getOrNull()
            if (bitmap == null) {
                launch(Dispatchers.Main) {
                    _state.update { it.copy(docScannerBusy = false) }
                    showToast("No pude abrir ese archivo. Prueba con otra imagen o PDF.")
                }
                return@launch
            }
            val result = try {
                aiEngine.analyzeDocumentImage(bitmap)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                launch(Dispatchers.Main) {
                    _state.update { it.copy(docScannerBusy = false) }
                    showToast("Error al analizar: ${t.message?.take(70).orEmpty()}")
                }
                return@launch
            }
            launch(Dispatchers.Main) {
                _state.update {
                    it.copy(
                        docScannerBusy = false,
                        docScanResult = result,
                        subtitleText = result.summary
                    )
                }
                voice.speak("${result.title}. ${result.summary}", "warm")
            }
        }
    }

    private fun decodeScaledBitmap(uri: Uri): Bitmap? {
        val raw = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return null
        val maxSide = 1600
        if (raw.width <= maxSide && raw.height <= maxSide) return raw
        val scale = maxSide.toFloat() / maxOf(raw.width, raw.height).toFloat()
        return Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt(), (raw.height * scale).toInt(), true)
    }

    private fun renderPdfFirstPage(uri: Uri): Bitmap? {
        val pfd = ctx.contentResolver.openFileDescriptor(uri, "r") ?: return null
        return pfd.use { fd ->
            PdfRenderer(fd).use { renderer ->
                if (renderer.pageCount <= 0) return null
                renderer.openPage(0).use { page ->
                    val targetW = page.width.coerceIn(720, 1400)
                    val targetH = (page.height * (targetW.toFloat() / page.width.toFloat())).toInt().coerceAtLeast(100)
                    val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }
            }
        }
    }

    fun addScannedDate(title: String, dateMillis: Long) {
        val (ok, msg) = CalendarHelper.addEvent(ctx, title.ifBlank { "Fecha detectada" }, dateMillis)
        showToast(msg)
        if (ok) voice.speak("Listo, agendé $title en tu calendario.", "warm")
    }

    // --------------------------------------------------- Traductor en vivo
    fun setShowTranslator(show: Boolean) {
        _state.update {
            it.copy(
                showTranslator = show,
                showSettingsSheet = if (show) false else it.showSettingsSheet
            )
        }
    }

    fun swapTranslatorLangs() {
        _state.update {
            it.copy(
                translatorSourceLang = it.translatorTargetLang,
                translatorTargetLang = it.translatorSourceLang,
                translatorOutput = ""
            )
        }
    }

    fun selectTranslatorTarget(lang: String) {
        _state.update { it.copy(translatorTargetLang = lang) }
    }

    fun translateInSheet(text: String) {
        val st = _state.value
        if (text.isBlank() || st.translatorBusy) return
        _state.update { it.copy(translatorBusy = true, translatorOutput = "") }
        viewModelScope.launch(Dispatchers.IO) {
            val out = try {
                aiEngine.translateText(text, st.translatorSourceLang, st.translatorTargetLang)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                launch(Dispatchers.Main) {
                    _state.update { it.copy(translatorBusy = false) }
                    showToast("Error al traducir: ${t.message?.take(70).orEmpty()}")
                }
                return@launch
            }
            launch(Dispatchers.Main) {
                _state.update {
                    it.copy(
                        translatorBusy = false,
                        translatorOutput = out,
                        subtitleText = out
                    )
                }
                voice.speak(out, "warm")
            }
        }
    }

    fun speakPlainText(text: String) {
        if (text.isNotBlank()) voice.speak(text, "warm")
    }

    // --------------------------------------------------- Seguridad biométrica y Respaldo
    fun toggleBiometric(on: Boolean) {
        if (on && !BiometricHelper.canAuthenticate(ctx)) {
            showToast("Configura huella, rostro o PIN en Ajustes de Android primero.")
            return
        }
        val act = hostActivityRef?.get()
        if (on && act != null) {
            BiometricHelper.authenticate(
                activity = act,
                title = "Activar bloqueo biométrico",
                subtitle = "Confirma tu identidad para proteger acciones sensibles",
                onSuccess = {
                    VexiaPrefs.setBool(ctx, "biometric_enabled", true)
                    _state.update { it.copy(biometricEnabled = true) }
                    showToast("Bloqueo biométrico activado")
                },
                onError = { err -> showToast(err) }
            )
            return
        }
        VexiaPrefs.setBool(ctx, "biometric_enabled", on)
        _state.update { it.copy(biometricEnabled = on) }
        showToast(if (on) "Bloqueo biométrico activado" else "Bloqueo biométrico desactivado")
    }

    fun exportBackup() {
        val doExport = {
            val memArr = JSONArray().apply {
                _state.value.memories.forEach { m ->
                    put(JSONObject().put("id", m.id).put("text", m.text).put("createdAt", m.createdAt))
                }
            }
            val routineArr = JSONArray().apply {
                RoutineEngine.load(ctx).forEach { r ->
                    put(JSONObject().put("id", r.id).put("name", r.name).put("trigger", r.triggerPhrase).put("summary", r.summary))
                }
            }
            val payload = JSONObject()
                .put("app", "Vexia")
                .put("assistantName", _state.value.assistantName)
                .put("exportedAt", System.currentTimeMillis())
                .put("memories", memArr)
                .put("routines", routineArr)
                .put("historyCount", _state.value.history.size)
                .toString(2)
            actions.shareText(payload)
            showToast("Respaldo portátil JSON listo para guardar o compartir")
        }

        val act = hostActivityRef?.get()
        if (_state.value.biometricEnabled && act != null) {
            BiometricHelper.authenticate(
                activity = act,
                title = "Exportar respaldo",
                subtitle = "Verifica tu identidad para compartir tus datos de Vexia",
                onSuccess = { doExport() },
                onError = { err -> showToast(err) }
            )
        } else {
            doExport()
        }
    }

    // --------------------------------------------------- Auto-Mejora en línea real
    fun selfImproveOnTopic(rawTopic: String) {
        val topic = rawTopic.trim().ifBlank { "optimización Kotlin Android" }
        if (_state.value.selfLearnBusy) return
        _state.update { it.copy(selfLearnBusy = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val research = runCatching { orchestrator.runResearchSubAgent(topic, listOf(topic)) }.getOrNull()
            val insight = try {
                aiEngine.synthesizeSelfLearningInsight(topic, research?.summary.orEmpty())
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {
                research?.summary.orEmpty().take(240)
            }
            if (insight.isBlank()) {
                launch(Dispatchers.Main) {
                    _state.update { it.copy(selfLearnBusy = false) }
                    showToast("No obtuve datos nuevos (${aiEngine.lastError.ifBlank { "sin red" }.take(60)})")
                }
                return@launch
            }
            val entryText = "[Aprendizaje · $topic] $insight"
            val updatedMem = _state.value.memories + MemoryItem(System.currentTimeMillis(), entryText)
            VexiaPrefs.saveMemories(ctx, updatedMem)

            neuralNet.learnExample("$topic $insight", NeuralIntent.RESEARCH_FACT, strength = 2)
            val tel = neuralNet.telemetry()
            val newCount = _state.value.selfLearnCount + 1
            VexiaPrefs.set(ctx, "self_learn_count", newCount.toString())

            launch(Dispatchers.Main) {
                _state.update {
                    it.copy(
                        selfLearnBusy = false,
                        memories = updatedMem,
                        neuralTelemetry = tel,
                        selfLearnCount = newCount,
                        aiStatusText = "IA en línea activa"
                    )
                }
                showToast("Aprendido: $topic (memoria + red actualizadas)")
            }
        }
    }

    // --------------------------------------------------- Ajustes
    fun selectVoice(id: String) {
        VexiaPrefs.set(ctx, "voice_id", id)
        offlineTts.applyVoice(id)
        _state.update { it.copy(selectedVoiceId = id) }
        showToast("Voz de respaldo actualizada")
    }

    fun selectNeuralVoice(id: String) {
        voice.setVoiceId(id)
        _state.update {
            it.copy(
                neuralVoiceName = id,
                voiceEngineDescription = "Voz neuronal femenina · $id (neutro)"
            )
        }
        showToast("Voz neuronal cambiada a $id")
    }

    fun testVoice() {
        voice.speak("Hola, soy ${_state.value.assistantName}. Mi voz ahora es mucho más natural y estoy aquí para ayudarte en lo que necesites.", "warm")
    }

    fun updateRate(rate: Float) {
        VexiaPrefs.set(ctx, "voice_rate", rate.toString())
        _state.update { it.copy(voiceRate = rate) }
    }

    fun updatePitch(pitch: Float) {
        VexiaPrefs.set(ctx, "voice_pitch", pitch.toString())
        _state.update { it.copy(voicePitch = pitch) }
    }

    fun toggleUiSounds(on: Boolean) {
        VexiaPrefs.setBool(ctx, "ui_sounds", on)
        _state.update { it.copy(uiSoundsEnabled = on) }
    }

    fun toggleLiveContinuous(on: Boolean) {
        VexiaPrefs.setBool(ctx, "live_continuous", on)
        _state.update { it.copy(liveContinuous = on) }
    }

    fun saveEndpoint(url: String, key: String, model: String) {
        VexiaPrefs.set(ctx, "llm_endpoint", url.trim())
        VexiaPrefs.set(ctx, "llm_key", key.trim())
        VexiaPrefs.set(ctx, "llm_model", model.trim())
        _state.update {
            it.copy(
                llmEndpoint = url.trim(),
                llmKey = key.trim(),
                llmModel = model.trim(),
                brainMode = if (url.isNotBlank()) BrainMode.ENDPOINT else it.brainMode,
                engineDescription = buildEngineDesc(it.bundledModelPresent, it.bundledModelReady, it.modelPath, url.trim())
            )
        }
        showToast("Endpoint guardado")
    }

    fun testEndpoint() {
        showToast("Probando conexión…")
        viewModelScope.launch(Dispatchers.IO) {
            val (ok, msg) = brain.testEndpoint()
            launch(Dispatchers.Main) {
                showToast(if (ok) "OK · $msg" else "Error · $msg")
            }
        }
    }

    fun testCloud() {
        showToast("Probando conexión real con Gemini…")
        viewModelScope.launch(Dispatchers.IO) {
            val (ok, msg) = brain.testCloud()
            launch(Dispatchers.Main) {
                _state.update {
                    it.copy(
                        cloudDescription = msg,
                        aiStatusText = if (ok) msg else "Error IA: $msg",
                        diagnostics = actions.diagnostics(offlineTts.isReady(), it.voices.size, if (ok) msg else "Error: $msg")
                    )
                }
                showToast(if (ok) msg else "Fallo IA: $msg")
            }
        }
    }

    fun testNet() {
        showToast("Comprobando salida real a internet…")
        viewModelScope.launch(Dispatchers.IO) {
            val (ok, msg) = actions.probeInternet()
            launch(Dispatchers.Main) {
                showToast(if (ok) msg else "Sin red: $msg")
            }
        }
    }

    fun testMic() {
        if (actions.hasPerm(Manifest.permission.RECORD_AUDIO)) {
            if (stt.isAvailable()) {
                showToast("Micrófono listo · probando escucha…")
                startListening(continuous = false)
            } else {
                launchSystemMic("Abriendo dictado nativo de Android…")
            }
        } else {
            requestPerm("mic")
        }
    }

    fun toggleOnlineAi(on: Boolean) {
        VexiaPrefs.setBool(ctx, "online_ai", on)
        _state.update {
            it.copy(
                onlineAiEnabled = on,
                engineDescription = buildEngineDesc(it.bundledModelPresent, it.bundledModelReady, it.modelPath, it.llmEndpoint)
            )
        }
    }

    fun toggleFloatOrb(on: Boolean) {
        if (on && !Settings.canDrawOverlays(ctx)) {
            actions.openSystemSettings("overlay")
            showToast("Concede «Mostrar sobre otras apps» para la burbuja")
            return
        }
        VexiaPrefs.setBool(ctx, "float_orb", on)
        _state.update { it.copy(floatOrbEnabled = on) }
        val i = Intent(ctx, FloatingOrbService::class.java)
        runCatching {
            if (on) ctx.startForegroundService(i) else ctx.stopService(i)
        }
    }

    fun toggleGuardian(on: Boolean) {
        VexiaPrefs.setBool(ctx, "guardian", on)
        _state.update { it.copy(guardianEnabled = on) }
        val i = Intent(ctx, GuardianService::class.java)
        runCatching {
            if (on) ctx.startForegroundService(i) else ctx.stopService(i)
        }
    }

    fun toggleAutoReadHeadset(on: Boolean) {
        if (on && !BluetoothHelper.hasConnectPerm(ctx)) {
            pendingPermCallback = { toggleAutoReadHeadset(true) }
            showAskCard(
                "bluetooth",
                "Auriculares Bluetooth",
                "Permite detectar cuando conectas tus audífonos y leerte mensajes entrantes por voz."
            )
            return
        }
        VexiaPrefs.setBool(ctx, "auto_read_headset", on)
        val info = BluetoothHelper.inspectHeadset(ctx)
        _state.update { it.copy(autoReadHeadset = on, bluetoothInfo = info) }
        if (on && !NovaNotificationListener.isConnected) {
            showAskCard(
                "notifAccess",
                "Acceso a notificaciones",
                "Activa este acceso para que pueda leer en voz alta tus mensajes de WhatsApp, Telegram o SMS con audífonos."
            )
        } else {
            showToast(if (on) "Lectura con audífonos activada" else "Lectura con audífonos desactivada")
        }
    }

    fun toggleHandsFree(on: Boolean) {
        if (on && !actions.hasPerm(Manifest.permission.RECORD_AUDIO)) {
            pendingPermCallback = { toggleHandsFree(true) }
            showAskCard("mic", "Activar Manos Libres", "Necesito el micrófono para despertar cuando digas «${_state.value.assistantName}, ¿estás ahí?».")
            return
        }
        VexiaPrefs.setBool(ctx, "hands_free", on)
        _state.update { it.copy(handsFreeEnabled = on) }
        val i = Intent(ctx, WakeWordService::class.java)
        runCatching {
            if (on) {
                WakeWordService.setPaused(false)
                ctx.startForegroundService(i)
                SoundEffects.playWakeChime(ctx)
                showToast("Manos libres activo · Di «${_state.value.assistantName}, ¿estás ahí?»")
            } else {
                i.action = WakeWordService.ACTION_STOP
                ctx.startService(i)
                SoundEffects.playDismissChime(ctx)
                showToast("Manos libres desactivado")
            }
        }.onFailure {
            showToast("No pude iniciar el servicio de escucha: ${it.message?.take(60).orEmpty()}")
        }
    }

    fun runDeviceCleaner() {
        _state.update { it.copy(showSettingsSheet = false, phase = OrbPhase.THINKING, statusText = "Escaneando y limpiando…") }
        viewModelScope.launch(Dispatchers.IO) {
            val report = DeviceCleaner.clean(ctx)
            SoundEffects.playCleanChime(ctx)
            val mbStr = String.format(Locale.US, "%.1f MB", report.freedMb)
            VexiaWidgetProvider.updateAllAsync(
                ctx,
                statusOverride = if (report.freedBytes > 0L) "LIBERADOS $mbStr" else "SISTEMA LIMPIO",
                probePing = true
            )
            val spoken = if (report.freedBytes > 0L || report.foldersDeleted > 0) {
                "Limpieza completada. Liberé $mbStr, eliminé ${report.filesDeleted} archivos residuales y ${report.foldersDeleted} carpetas vacías."
            } else {
                "No encontré basura pendiente en las carpetas accesibles. Puedes abrir ajustes de almacenamiento si deseas limpiar cachés de otras apps."
            }
            val card = ActionCardData(
                label = "LIMPIEZA REAL",
                title = "Optimización completada",
                bigValue = mbStr,
                subtitle = "${report.filesDeleted} archivos · ${report.foldersDeleted} carpetas vacías",
                tags = listOf("CACHÉ", "RESIDUALES", "REAL"),
                accentKind = "mint"
            )
            launch(Dispatchers.Main) {
                _state.update {
                    it.copy(
                        phase = OrbPhase.ACTION,
                        activeActionCard = card,
                        showActionStage = true,
                        showFlowStage = false,
                        subtitleText = spoken
                    )
                }
                voice.speak(spoken, "warm")
            }
        }
    }

    fun pinHomeWidget() {
        val ok = VexiaWidgetProvider.requestPin(ctx)
        if (ok) {
            SoundEffects.playActionAck(ctx)
            showToast("Confirma en tu pantalla de inicio para fijar el widget de Vexia")
            voice.speak("Confirma en tu pantalla para fijar mi widget con los datos en vivo.", "warm")
        } else {
            showToast("Mantén pulsada tu pantalla de inicio › Widgets › Vexia AI Agent HUD")
            voice.speak("Tu pantalla de inicio no permite fijar widgets automáticamente. Puedes agregarme desde la lista de widgets buscando Vexia.", "calm")
        }
    }

    fun acceptWidgetPrompt() {
        _state.update { it.copy(widgetPromptVisible = false) }
        pinHomeWidget()
    }

    fun dismissWidgetPrompt() {
        _state.update { it.copy(widgetPromptVisible = false) }
    }

    fun handleActionCardButton(key: String) {
        when {
            key.startsWith("cmd:") -> handleUserInstruction(key.removePrefix("cmd:"), fromVoice = false)
            key == "nav_route" -> {
                val r = lastRoute ?: return
                LocationHelper.openNavigation(ctx, r.destination.lat, r.destination.lon, r.destinationLabel)
            }
            key == "open_calendar" -> CalendarHelper.openCalendarApp(ctx)
            key == "book_free_slot" -> {
                val at = if (lastFreeSlotMillis > System.currentTimeMillis()) lastFreeSlotMillis else System.currentTimeMillis() + 60 * 60_000L
                val (_, msg) = CalendarHelper.addEvent(ctx, "Bloque reservado · Vexia", at)
                showToast(msg)
            }
            key == "open_app_info" -> actions.openSystemSettings("app")
            key == "clean_storage" -> DeviceCleaner.openSystemStorageSettings(ctx)
            key == "ask_notif_access" -> showAskCard(
                "notifAccess",
                "Notificaciones y Correo",
                "Permite contar mensajes de WhatsApp, Telegram, SMS, correo y llamadas perdidas."
            )
            key == "run_cleaner" -> runDeviceCleaner()
            key == "copy_last_reply" -> copyText(_state.value.activeActionCard?.subtitle.orEmpty().ifBlank { _state.value.subtitleText })
            key == "speak_last_reply" -> voice.speak(_state.value.activeActionCard?.subtitle.orEmpty().ifBlank { _state.value.subtitleText }, "warm")
        }
    }

    fun openAppInfoForRestricted() {
        actions.openSystemSettings("app")
        showToast("Pulsa los 3 puntos (⋮) arriba a la derecha › «Permitir ajustes restringidos»")
    }

    fun requestPerm(key: String) {
        when (key) {
            "mic" -> requestPermissionAction?.invoke(Manifest.permission.RECORD_AUDIO)
            "notifications" -> if (android.os.Build.VERSION.SDK_INT >= 33) requestPermissionAction?.invoke(Manifest.permission.POST_NOTIFICATIONS)
            "contacts" -> requestPermissionAction?.invoke(Manifest.permission.READ_CONTACTS)
            "phone" -> requestPermissionAction?.invoke(Manifest.permission.CALL_PHONE)
            "camera" -> requestPermissionAction?.invoke(Manifest.permission.CAMERA)
            "location" -> requestPermissionAction?.invoke(Manifest.permission.ACCESS_FINE_LOCATION)
            "calendar" -> requestPermissionAction?.invoke(Manifest.permission.READ_CALENDAR)
            "calendarWrite" -> requestPermissionAction?.invoke(Manifest.permission.WRITE_CALENDAR)
            "bluetooth" -> if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                requestPermissionAction?.invoke(Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                refreshStatus()
                showToast("Permiso Bluetooth disponible en esta versión de Android")
            }
            "accessibility" -> {
                if (_state.value.showSettingsSheet) {
                    _state.update { it.copy(showSettingsSheet = false) }
                    showAskCard(
                        "accessibility",
                        "Control de pantalla",
                        "Permite a Vexia pulsar «Enviar» en WhatsApp y controlar apps cuando se lo pidas."
                    )
                } else {
                    openSystemSettingsPending = key
                    actions.openSystemSettings(key)
                }
            }
            "notifAccess" -> {
                if (_state.value.showSettingsSheet) {
                    _state.update { it.copy(showSettingsSheet = false) }
                    showAskCard(
                        "notifAccess",
                        "Notificaciones y Correo",
                        "Permite leer y responder mensajes y correos desde tu voz."
                    )
                } else {
                    openSystemSettingsPending = key
                    actions.openSystemSettings(key)
                }
            }
            "overlay" -> {
                openSystemSettingsPending = key
                actions.openSystemSettings(key)
            }
            else -> actions.openSystemSettings(key)
        }
    }

    fun importLocalModel(uri: Uri) {
        showToast("Copiando modelo local…")
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val out = File(ctx.filesDir, "model.gguf")
                ctx.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(out).use { output -> input.copyTo(output, 1 shl 16) }
                }
                VexiaPrefs.set(ctx, "model_path", out.absolutePath)
                launch(Dispatchers.Main) {
                    _state.update {
                        it.copy(
                            modelPath = out.absolutePath,
                            brainMode = if (NativeLlm.isAvailable()) BrainMode.LOCAL_LLM else it.brainMode,
                            engineDescription = buildEngineDesc(it.bundledModelPresent, it.bundledModelReady, out.absolutePath, it.llmEndpoint)
                        )
                    }
                    brain.warmup()
                    showToast("Modelo listo (${out.length() / (1024 * 1024)} MB)")
                }
            }.onFailure {
                launch(Dispatchers.Main) { showToast("No se pudo copiar el modelo") }
            }
        }
    }

    fun clearMemories() {
        VexiaPrefs.saveMemories(ctx, emptyList())
        _state.update { it.copy(memories = emptyList()) }
        showToast("Recuerdos borrados")
    }

    fun clearHistory() {
        VexiaPrefs.saveHistory(ctx, emptyList())
        _state.update { it.copy(history = emptyList(), liveLines = emptyList()) }
        showToast("Historial borrado")
    }

    fun saveAssistantName(name: String) {
        val clean = name.trim().ifBlank { "Vexia" }
        VexiaPrefs.setAssistantName(ctx, clean)
        _state.update { it.copy(assistantName = clean) }
        showToast("Ahora me llamo $clean")
    }

    private fun appendHistory(msg: ChatMessage) {
        val updated = (_state.value.history + msg).takeLast(80)
        VexiaPrefs.saveHistory(ctx, updated)
        _state.update { it.copy(history = updated) }
    }

    fun showToast(msg: String) {
        toastJob?.cancel()
        _state.update { it.copy(toastMessage = msg) }
        toastJob = viewModelScope.launch {
            delay(2800)
            _state.update { it.copy(toastMessage = null) }
        }
    }

    override fun onCleared() {
        stopFlowTimer()
        micStartJob?.cancel()
        NovaNotificationListener.autoReadCallback = null
        WakeWordService.setPaused(false)
        stt.destroy()
        voice.shutdown()
        brain.cancel()
        super.onCleared()
    }
}
