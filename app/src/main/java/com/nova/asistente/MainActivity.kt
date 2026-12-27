package com.nova.asistente

import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nova.asistente.ui.screens.VexiaMainScreen
import com.nova.asistente.ui.theme.VexiaTheme

class MainActivity : ComponentActivity() {
    private val vm: VexiaViewModel by viewModels()

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> vm.onPermissionResult(granted) }

    private val speechLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        val matches = if (res.resultCode == RESULT_OK) {
            res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
        } else null
        vm.onSystemSpeechResult(matches)
    }

    private val modelPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { vm.importLocalModel(it) } }

    private val roleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { vm.refreshStatus() }

    private val photoPickerLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> uri?.let { vm.scanDocumentUri(it, isPdf = false) } }

    private val pdfPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { vm.scanDocumentUri(it, isPdf = true) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Inicializar Firebase App Check antes de acceder al ViewModel o setContent
        com.nova.asistente.core.configureAppCheck(this, intent)
        enableEdgeToEdge()
        vm.attachActivity(this)
        vm.bindPermissionLauncher { perm -> permLauncher.launch(perm) }
        vm.bindSystemSpeechLauncher { intent -> speechLauncher.launch(intent) }

        handleIncomingIntent(intent)

        setContent {
            VexiaTheme {
                val state by vm.state.collectAsStateWithLifecycle()
                VexiaMainScreen(
                    state = state,
                    onBootFinished = vm::onBootFinished,
                    onOrbOrSpeakClick = vm::onOrbOrSpeakClick,
                    onOpenType = { vm.setShowTypeSheet(true) },
                    onCloseType = { vm.setShowTypeSheet(false) },
                    onSendInstruction = vm::handleUserInstruction,
                    onOpenChat = { vm.setShowChatSheet(true) },
                    onCloseChat = { vm.setShowChatSheet(false) },
                    onOpenAgents = { vm.setShowAgentsSheet(true) },
                    onCloseAgents = { vm.setShowAgentsSheet(false) },
                    onOpenGuide = { vm.setShowGuideSheet(true) },
                    onCloseGuide = { vm.setShowGuideSheet(false) },
                    onOpenSettings = { vm.setShowSettingsSheet(true) },
                    onCloseSettings = { vm.setShowSettingsSheet(false) },
                    onOpenLive = vm::openLive,
                    onCloseLive = vm::closeLive,
                    onToggleLiveMute = vm::toggleLiveMute,
                    onOpenVision = vm::openVision,
                    onCloseVision = vm::closeVision,
                    onVisionCaptured = vm::analyzeVisionBitmap,
                    onBackToOrb = vm::backToOrb,
                    onQuickAppClick = vm::openQuickApp,
                    onFeedbackReply = vm::feedbackLastReply,
                    onReinforceIntent = vm::reinforceIntent,
                    onLaunchSystemMic = { vm.launchSystemMic() },
                    onOpenMicSettings = vm::openMicSettings,
                    onSelectVoice = vm::selectVoice,
                    onSelectNeuralVoice = vm::selectNeuralVoice,
                    onTestVoice = vm::testVoice,
                    onRateChange = vm::updateRate,
                    onPitchChange = vm::updatePitch,
                    onToggleUiSounds = vm::toggleUiSounds,
                    onToggleLiveContinuous = vm::toggleLiveContinuous,
                    onRefreshDiagnostics = vm::refreshStatus,
                    onTestMic = vm::testMic,
                    onTestNet = vm::testNet,
                    onSaveEndpoint = vm::saveEndpoint,
                    onTestEndpoint = vm::testEndpoint,
                    onPickModel = { modelPicker.launch(arrayOf("*/*")) },
                    onRequestAssistantRole = ::requestAssistantRole,
                    onToggleFloatOrb = vm::toggleFloatOrb,
                    onToggleOnlineAi = vm::toggleOnlineAi,
                    onTestCloud = vm::testCloud,
                    onToggleGuardian = vm::toggleGuardian,
                    onRequestPerm = vm::requestPerm,
                    onAllowAskCard = vm::allowAskCard,
                    onDismissAskCard = vm::dismissAskCard,
                    onClearMemory = vm::clearMemories,
                    onClearHistory = vm::clearHistory,
                    onSaveName = vm::saveAssistantName,
                    onOpenCodeStudio = vm::openCodeStudio,
                    onCloseCodeStudio = vm::closeCodeStudio,
                    onGenerateCode = vm::generateCodeInStudio,
                    onCopyCode = vm::copyText,
                    onShareCode = vm::shareText,
                    onToggleHandsFree = vm::toggleHandsFree,
                    onRunCleaner = vm::runDeviceCleaner,
                    onPinWidget = vm::pinHomeWidget,
                    onAcceptWidgetPrompt = vm::acceptWidgetPrompt,
                    onDismissWidgetPrompt = vm::dismissWidgetPrompt,
                    onActionCardButton = vm::handleActionCardButton,
                    onOpenAppInfo = vm::openAppInfoForRestricted,
                    onOpenRoutines = { vm.setShowRoutinesSheet(true) },
                    onCloseRoutines = { vm.setShowRoutinesSheet(false) },
                    onRunRoutine = vm::runRoutine,
                    onAddRoutine = vm::addRoutine,
                    onDeleteRoutine = vm::deleteRoutine,
                    onOpenScanner = { vm.setShowDocScanner(true) },
                    onCloseScanner = { vm.setShowDocScanner(false) },
                    onPickScanPhoto = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onPickScanPdf = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                    onAddScannedDate = vm::addScannedDate,
                    onOpenTranslator = { vm.setShowTranslator(true) },
                    onCloseTranslator = { vm.setShowTranslator(false) },
                    onSwapTranslatorLangs = vm::swapTranslatorLangs,
                    onSelectTranslatorTarget = vm::selectTranslatorTarget,
                    onTranslateText = vm::translateInSheet,
                    onSpeakText = vm::speakPlainText,
                    onToggleBiometric = vm::toggleBiometric,
                    onExportBackup = vm::exportBackup,
                    onToggleAutoReadHeadset = vm::toggleAutoReadHeadset
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        when {
            intent.getBooleanExtra("vexia_wake_greet", false) -> {
                intent.removeExtra("vexia_wake_greet")
                vm.handleWakeGreeting()
            }
            !intent.getStringExtra("vexia_command").isNullOrBlank() -> {
                val cmd = intent.getStringExtra("vexia_command").orEmpty()
                intent.removeExtra("vexia_command")
                vm.handleUserInstruction(cmd, fromVoice = true)
            }
            intent.getBooleanExtra("vexia_listen", false) -> {
                intent.removeExtra("vexia_listen")
                vm.startListening(continuous = false)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        vm.attachActivity(this)
        vm.onResume()
    }

    override fun onPause() {
        vm.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        vm.attachActivity(null)
        super.onDestroy()
    }

    private fun requestAssistantRole() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_ASSISTANT) && !rm.isRoleHeld(RoleManager.ROLE_ASSISTANT)) {
                runCatching { roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT)) }
                    .onFailure { vm.actions.openSystemSettings("assistant") }
                return
            }
        }
        vm.actions.openSystemSettings("assistant")
    }
}
