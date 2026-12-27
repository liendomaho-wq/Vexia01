package com.nova.asistente.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nova.asistente.data.BrainMode
import com.nova.asistente.data.OrbPhase
import com.nova.asistente.data.RoutineItem
import com.nova.asistente.data.VexiaUiState
import com.nova.asistente.neural.NeuralIntent
import com.nova.asistente.ui.components.AckSubtitleBubble
import com.nova.asistente.ui.components.ActionCardView
import com.nova.asistente.ui.components.BootSequence
import com.nova.asistente.ui.components.ChamferShape
import com.nova.asistente.ui.components.FlowMapStage
import com.nova.asistente.ui.components.HudBackdrop
import com.nova.asistente.ui.components.HudIconButton
import com.nova.asistente.ui.components.PulseIndicator
import com.nova.asistente.ui.components.ReactiveOrb
import com.nova.asistente.ui.components.ReasoningTraceView
import com.nova.asistente.ui.components.VisionOverlay
import com.nova.asistente.ui.theme.ArcCyan
import com.nova.asistente.ui.theme.GoldInk
import com.nova.asistente.ui.theme.HairlineCool
import com.nova.asistente.ui.theme.HairlineGold
import com.nova.asistente.ui.theme.ReactorGold
import com.nova.asistente.ui.theme.ReactorGoldBright
import com.nova.asistente.ui.theme.ReactorGoldDeep
import com.nova.asistente.ui.theme.SignalMint
import com.nova.asistente.ui.theme.SignalMintBright
import com.nova.asistente.ui.theme.SignalRed
import com.nova.asistente.ui.theme.SignalRose
import com.nova.asistente.ui.theme.TextMuted
import com.nova.asistente.ui.theme.TextPrimary
import com.nova.asistente.ui.theme.TextSecondary

/** Pantalla principal limpia MARK · HUD fiel a Vexia 3.1.0 con arranque reactor, orbe 3D, agentes, guía y mapa espacial. */
@Composable
fun VexiaMainScreen(
    state: VexiaUiState,
    onBootFinished: () -> Unit,
    onOrbOrSpeakClick: () -> Unit,
    onOpenType: () -> Unit,
    onCloseType: () -> Unit,
    onSendInstruction: (String) -> Unit,
    onOpenChat: () -> Unit,
    onCloseChat: () -> Unit,
    onOpenAgents: () -> Unit,
    onCloseAgents: () -> Unit,
    onOpenGuide: () -> Unit,
    onCloseGuide: () -> Unit,
    onOpenSettings: () -> Unit,
    onCloseSettings: () -> Unit,
    onOpenLive: () -> Unit,
    onCloseLive: () -> Unit,
    onToggleLiveMute: () -> Unit,
    onOpenVision: () -> Unit,
    onCloseVision: () -> Unit,
    onVisionCaptured: (android.graphics.Bitmap) -> Unit,
    onBackToOrb: () -> Unit,
    onQuickAppClick: (String) -> Unit,
    onFeedbackReply: (Boolean) -> Unit,
    onReinforceIntent: (NeuralIntent) -> Unit,
    onLaunchSystemMic: () -> Unit,
    onOpenMicSettings: () -> Unit,
    onSelectVoice: (String) -> Unit,
    onSelectNeuralVoice: (String) -> Unit,
    onTestVoice: () -> Unit,
    onRateChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onToggleUiSounds: (Boolean) -> Unit,
    onToggleLiveContinuous: (Boolean) -> Unit,
    onRefreshDiagnostics: () -> Unit,
    onTestMic: () -> Unit,
    onTestNet: () -> Unit,
    onSaveEndpoint: (String, String, String) -> Unit,
    onTestEndpoint: () -> Unit,
    onPickModel: () -> Unit,
    onRequestAssistantRole: () -> Unit,
    onToggleFloatOrb: (Boolean) -> Unit,
    onToggleOnlineAi: (Boolean) -> Unit,
    onTestCloud: () -> Unit,
    onToggleGuardian: (Boolean) -> Unit,
    onRequestPerm: (String) -> Unit,
    onAllowAskCard: () -> Unit,
    onDismissAskCard: () -> Unit,
    onClearMemory: () -> Unit,
    onClearHistory: () -> Unit,
    onSaveName: (String) -> Unit,
    onOpenCodeStudio: () -> Unit = {},
    onCloseCodeStudio: () -> Unit = {},
    onGenerateCode: (String, String) -> Unit = { _, _ -> },
    onCopyCode: (String) -> Unit = {},
    onShareCode: (String) -> Unit = {},
    onToggleHandsFree: (Boolean) -> Unit = {},
    onRunCleaner: () -> Unit = {},
    onPinWidget: () -> Unit = {},
    onAcceptWidgetPrompt: () -> Unit = {},
    onDismissWidgetPrompt: () -> Unit = {},
    onActionCardButton: (String) -> Unit = {},
    onOpenAppInfo: () -> Unit = {},
    onOpenRoutines: () -> Unit = {},
    onCloseRoutines: () -> Unit = {},
    onRunRoutine: (RoutineItem) -> Unit = {},
    onAddRoutine: (String, String, Int, Boolean, Boolean, Int, Int, Boolean) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onDeleteRoutine: (String) -> Unit = {},
    onOpenScanner: () -> Unit = {},
    onCloseScanner: () -> Unit = {},
    onPickScanPhoto: () -> Unit = {},
    onPickScanPdf: () -> Unit = {},
    onAddScannedDate: (String, Long) -> Unit = { _, _ -> },
    onOpenTranslator: () -> Unit = {},
    onCloseTranslator: () -> Unit = {},
    onSwapTranslatorLangs: () -> Unit = {},
    onSelectTranslatorTarget: (String) -> Unit = {},
    onTranslateText: (String) -> Unit = {},
    onSpeakText: (String) -> Unit = {},
    onToggleBiometric: (Boolean) -> Unit = {},
    onExportBackup: () -> Unit = {},
    onToggleAutoReadHeadset: (Boolean) -> Unit = {}
) {
    val inStage = state.showWorkflowBar || state.showActionStage
    val isOrbDocked = inStage || state.phase == OrbPhase.SPEAKING ||
        (state.phase == OrbPhase.THINKING && state.streamingSubtitle.isNotBlank())
    val anyOverlay = state.showVisionOverlay || state.showCodeStudio || state.showRoutinesSheet ||
        state.showDocScanner || state.showTranslator || state.showLiveOverlay || state.showSettingsSheet ||
        state.showChatSheet || state.showTypeSheet || state.showAgentsSheet ||
        state.showGuideSheet || state.askRequest != null || state.widgetPromptVisible || inStage

    BackHandler(enabled = anyOverlay) {
        when {
            state.askRequest != null -> onDismissAskCard()
            state.showVisionOverlay -> onCloseVision()
            state.showCodeStudio -> onCloseCodeStudio()
            state.showRoutinesSheet -> onCloseRoutines()
            state.showDocScanner -> onCloseScanner()
            state.showTranslator -> onCloseTranslator()
            state.showTypeSheet -> onCloseType()
            state.showGuideSheet -> onCloseGuide()
            state.showAgentsSheet -> onCloseAgents()
            state.showChatSheet -> onCloseChat()
            state.showSettingsSheet -> onCloseSettings()
            state.showLiveOverlay -> onCloseLive()
            inStage -> onBackToOrb()
        }
    }

    val stageAccent = when (state.phase) {
        OrbPhase.LISTENING -> SignalMint
        OrbPhase.SPEAKING -> SignalRose
        OrbPhase.ACTION -> ReactorGold
        else -> ArcCyan
    }

    Box(modifier = Modifier.fillMaxSize()) {
        HudBackdrop(accent = stageAccent)

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 580.dp)
                .align(Alignment.Center)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            val containerW = maxWidth
            val containerH = maxHeight
            val orbTargetSize = if (isOrbDocked) 58.dp else (containerW * 0.72f).coerceIn(220.dp, 296.dp)
            val animOrbSize by animateDpAsState(
                targetValue = orbTargetSize,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow),
                label = "orb_size"
            )
            val targetOrbX = if (isOrbDocked) {
                containerW - 58.dp - 54.dp
            } else {
                (containerW - orbTargetSize) / 2f
            }
            val targetOrbY = if (isOrbDocked) {
                4.dp
            } else {
                (containerH * 0.42f - orbTargetSize / 2f).coerceAtLeast(66.dp)
            }
            val animOrbX by animateDpAsState(
                targetValue = targetOrbX,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow),
                label = "orb_x"
            )
            val animOrbY by animateDpAsState(
                targetValue = targetOrbY,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow),
                label = "orb_y"
            )
            val dockHaloAlpha by animateFloatAsState(
                targetValue = if (isOrbDocked) 1f else 0f,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "dock_halo"
            )

            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Cabecera limpia MARK · HUD (deja espacio a la derecha para el orbe acoplado)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .padding(start = 18.dp, end = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = if (inStage) {
                            Modifier.minimumInteractiveComponentSize().clickable(onClick = onBackToOrb)
                        } else Modifier
                    ) {
                        PulseIndicator(
                            color = when (state.brainMode) {
                                BrainMode.LOCAL_LLM, BrainMode.CLOUD, BrainMode.ENDPOINT -> SignalMint
                                BrainMode.LOCAL_CORE -> ReactorGold
                            }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = state.assistantName.uppercase(),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            letterSpacing = 3.6.sp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        if (!isOrbDocked) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0x1F44C8FF))
                                    .border(1.dp, HairlineCool, RoundedCornerShape(6.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = state.brainMode.label.uppercase(),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp),
                                    color = ArcCyan
                                )
                            }
                        }
                    }
                    HudIconButton(
                        icon = Icons.Rounded.Settings,
                        contentDescription = "Centro de mando y ajustes",
                        testTag = "btn_settings",
                        onClick = onOpenSettings,
                        active = state.showSettingsSheet
                    )
                }

                if (!inStage) {
                    // Espacio del orbe protagonista + subtítulo conversacional limpio (vuelve al diseño anterior)
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 22.dp, vertical = 10.dp)
                        ) {
                            // Traza de pensamiento flotante (#trace)
                            ReasoningTraceView(
                                steps = state.traceSteps,
                                visible = state.showTrace
                            )

                            if (state.streamingSubtitle.isNotBlank()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                AckSubtitleBubble(text = state.streamingSubtitle)
                            } else if (state.ackSubtitle.isNotBlank()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                AckSubtitleBubble(text = state.ackSubtitle)
                            } else if (state.partialTranscript.isNotBlank()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "“${state.partialTranscript}”",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SignalMintBright,
                                    textAlign = TextAlign.Center
                                )
                            } else if (state.subtitleText.isNotBlank()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                AckSubtitleBubble(text = state.subtitleText)
                            }
                        }
                    }

                // Controles inferiores fieles: estado -> HABLAR biselado dorado -> ESCRIBIR INSTRUCCIÓN | LIVE
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = state.statusText.uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (state.phase == OrbPhase.LISTENING) SignalMintBright else TextMuted,
                        letterSpacing = 2.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(16.dp))

                    val speakShape = ChamferShape(14.dp)
                    val speakBg = when (state.phase) {
                        OrbPhase.LISTENING -> Brush.linearGradient(listOf(Color(0xFF9CF3D2), Color(0xFF2FBF8F)))
                        OrbPhase.SPEAKING -> Brush.linearGradient(listOf(Color(0xFFFFC2C4), SignalRed))
                        else -> Brush.linearGradient(listOf(Color(0xFFFFE0A8), ReactorGold, ReactorGoldDeep))
                    }
                    val speakInk = if (state.phase == OrbPhase.SPEAKING) Color(0xFF2A0507) else GoldInk
                    val speakLabel = when (state.phase) {
                        OrbPhase.LISTENING -> "ESCUCHANDO…"
                        OrbPhase.SPEAKING -> "DETENER"
                        OrbPhase.THINKING -> "PENSANDO…"
                        else -> "HABLAR"
                    }

                    Box(
                        modifier = Modifier
                            .shadow(18.dp, speakShape, ambientColor = ReactorGold.copy(alpha = 0.4f), spotColor = ReactorGold.copy(alpha = 0.4f))
                            .clip(speakShape)
                            .background(speakBg)
                            .border(1.dp, Color(0x80FFD79A), speakShape)
                            .clickable(onClick = onOrbOrSpeakClick)
                            .padding(horizontal = 42.dp, vertical = 16.dp)
                            .testTag("btn_speak"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (state.phase == OrbPhase.SPEAKING) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                contentDescription = speakLabel,
                                tint = speakInk,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = speakLabel,
                                style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp, letterSpacing = 2.4.sp),
                                color = speakInk
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable(onClick = onOpenType)
                                .padding(horizontal = 10.dp, vertical = 10.dp)
                                .testTag("btn_type")
                        ) {
                            Text(
                                text = "ESCRIBIR INSTRUCCIÓN",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = TextSecondary
                            )
                        }
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(16.dp)
                                .background(ReactorGold.copy(alpha = 0.35f))
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(99.dp))
                                .background(Brush.linearGradient(listOf(ReactorGold.copy(alpha = 0.14f), ArcCyan.copy(alpha = 0.08f))))
                                .border(1.dp, HairlineGold, RoundedCornerShape(99.dp))
                                .clickable(onClick = onOpenLive)
                                .padding(horizontal = 14.dp, vertical = 9.dp)
                                .testTag("btn_live")
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.GraphicEq,
                                    contentDescription = "Live",
                                    tint = ReactorGoldBright,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "LIVE",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = ReactorGoldBright
                                )
                            }
                        }
                    }
                }
            } else {
                // ESCENARIO 3D AMPLIO PARA ACCIONES (el orbe vuela solo a la esquina superior derecha)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (state.showActionStage && state.activeActionCard != null) {
                        ActionCardView(
                            data = state.activeActionCard,
                            onQuickAppClick = onQuickAppClick,
                            onCopyCode = onCopyCode,
                            onShareCode = onShareCode,
                            onActionButton = onActionCardButton
                        )
                    }
                    if (state.showWorkflowBar && state.flowNodes.isNotEmpty()) {
                        FlowMapStage(
                            elapsedSec = state.flowElapsedSec,
                            nodes = state.flowNodes,
                            label = state.workflowLabel
                        )
                    }
                    // Feedback rápido para entrenar la red neuronal local (SGD)
                    if (state.lastPrediction != null && state.lastUserQuery.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0x660B111C))
                                .border(1.dp, HairlineCool.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                                .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Red: ${state.lastPrediction.topIntent.labelEs} · ${(state.lastPrediction.confidence * 100).toInt()}%" +
                                    (state.lastCriticReport?.let { " · Crítico ${it.score}" } ?: ""),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                                color = TextMuted,
                                modifier = Modifier.weight(1f)
                            )
                            Row {
                                IconButton(
                                    onClick = { onFeedbackReply(true) },
                                    modifier = Modifier.testTag("btn_feedback_up")
                                ) {
                                    Icon(Icons.Rounded.ThumbUp, contentDescription = "Buena clasificación", tint = SignalMint, modifier = Modifier.size(16.dp))
                                }
                                IconButton(
                                    onClick = { onFeedbackReply(false) },
                                    modifier = Modifier.testTag("btn_feedback_down")
                                ) {
                                    Icon(Icons.Rounded.ThumbDown, contentDescription = "Corregir clasificación", tint = ReactorGold, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }

                // Barra inferior de seguimiento
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x1478AADC))
                            .border(1.dp, HairlineCool, RoundedCornerShape(8.dp))
                            .clickable(onClick = onBackToOrb)
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .testTag("btn_back_orb")
                    ) {
                        Text("VOLVER", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Brush.linearGradient(listOf(ReactorGoldBright, ReactorGoldDeep)))
                            .clickable(onClick = onOrbOrSpeakClick)
                            .padding(vertical = 12.dp)
                            .testTag("btn_follow_speak"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Mic, contentDescription = null, tint = GoldInk, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (state.phase == OrbPhase.LISTENING) "ESCUCHANDO…" else "SEGUIR HABLANDO",
                                style = MaterialTheme.typography.labelSmall,
                                color = GoldInk
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x1478AADC))
                            .border(1.dp, HairlineCool, RoundedCornerShape(8.dp))
                            .clickable(onClick = onOpenType)
                            .testTag("btn_follow_type"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Keyboard, contentDescription = "Escribir", tint = TextSecondary, modifier = Modifier.size(18.dp))
                    }
                }
            }
            }

            // Orbe único animado: reposa al centro y vuela con física spring a la esquina superior derecha al responder/ejecutar
            Box(
                modifier = Modifier
                    .offset(x = animOrbX, y = animOrbY)
                    .size(animOrbSize),
                contentAlignment = Alignment.Center
            ) {
                if (dockHaloAlpha > 0.01f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(99.dp))
                            .background(Color(0x66061221).copy(alpha = 0.42f * dockHaloAlpha))
                            .border(1.dp, ArcCyan.copy(alpha = 0.42f * dockHaloAlpha), RoundedCornerShape(99.dp))
                    )
                }
                ReactiveOrb(
                    phase = state.phase,
                    rmsLevel = state.rmsLevel,
                    size = animOrbSize,
                    onClick = {
                        if (inStage) onBackToOrb() else onOrbOrSpeakClick()
                    }
                )
            }
        }

        // Overlays y hojas
        AnimatedVisibility(visible = state.showVisionOverlay, enter = fadeIn(), exit = fadeOut()) {
            VisionOverlay(
                status = state.visionStatus,
                caption = state.visionCaption,
                busy = state.visionBusy,
                onCapture = onVisionCaptured,
                onClose = onCloseVision
            )
        }

        AnimatedVisibility(visible = state.showLiveOverlay, enter = fadeIn(), exit = fadeOut()) {
            LiveModeOverlay(
                assistantName = state.assistantName,
                phase = state.phase,
                rmsLevel = state.rmsLevel,
                muted = state.liveMuted,
                partialTranscript = state.partialTranscript,
                lines = state.liveLines,
                onToggleMute = onToggleLiveMute,
                onOpenType = onOpenType,
                onClose = onCloseLive
            )
        }

        AnimatedVisibility(
            visible = state.showAgentsSheet,
            enter = fadeIn() + slideInVertically { it / 6 },
            exit = fadeOut() + slideOutVertically { it / 6 }
        ) {
            AgentsSheet(
                agents = state.agentSnapshots,
                telemetry = state.neuralTelemetry,
                lastUserQuery = state.lastUserQuery,
                onReinforceIntent = onReinforceIntent,
                onDismiss = onCloseAgents
            )
        }

        AnimatedVisibility(
            visible = state.showGuideSheet,
            enter = fadeIn() + slideInVertically { it / 6 },
            exit = fadeOut() + slideOutVertically { it / 6 }
        ) {
            UserGuideSheet(
                assistantName = state.assistantName,
                micHint = state.micDiagnosticHint,
                onTryCommand = { cmd ->
                    onCloseGuide()
                    onSendInstruction(cmd)
                },
                onLaunchSystemMic = onLaunchSystemMic,
                onOpenMicSettings = onOpenMicSettings,
                onDismiss = onCloseGuide
            )
        }

        AnimatedVisibility(
            visible = state.showChatSheet,
            enter = fadeIn() + slideInVertically { it / 6 },
            exit = fadeOut() + slideOutVertically { it / 6 }
        ) {
            ChatSheet(
                assistantName = state.assistantName,
                messages = state.history,
                onDismiss = onCloseChat,
                onSend = onSendInstruction,
                onOpenLive = {
                    onCloseChat()
                    onOpenLive()
                }
            )
        }

        AnimatedVisibility(
            visible = state.showTypeSheet,
            enter = fadeIn() + slideInVertically { it / 5 },
            exit = fadeOut() + slideOutVertically { it / 5 }
        ) {
            TypeSheet(
                onDismiss = onCloseType,
                onSend = {
                    onCloseType()
                    onSendInstruction(it)
                },
                onOpenLive = {
                    onCloseType()
                    onOpenLive()
                }
            )
        }

        AnimatedVisibility(
            visible = state.showCodeStudio,
            enter = fadeIn() + slideInVertically { it / 6 },
            exit = fadeOut() + slideOutVertically { it / 6 }
        ) {
            CodeStudioSheet(
                busy = state.codeStudioBusy,
                result = state.codeStudioResult,
                onGenerate = onGenerateCode,
                onCopyCode = onCopyCode,
                onShareCode = onShareCode,
                onDismiss = onCloseCodeStudio
            )
        }

        AnimatedVisibility(
            visible = state.showRoutinesSheet,
            enter = fadeIn() + slideInVertically { it / 6 },
            exit = fadeOut() + slideOutVertically { it / 6 }
        ) {
            RoutinesSheet(
                routines = state.routines,
                onRunRoutine = onRunRoutine,
                onAddRoutine = onAddRoutine,
                onDeleteRoutine = onDeleteRoutine,
                onDismiss = onCloseRoutines
            )
        }

        AnimatedVisibility(
            visible = state.showDocScanner,
            enter = fadeIn() + slideInVertically { it / 6 },
            exit = fadeOut() + slideOutVertically { it / 6 }
        ) {
            DocScannerSheet(
                busy = state.docScannerBusy,
                result = state.docScanResult,
                onPickPhoto = onPickScanPhoto,
                onPickPdf = onPickScanPdf,
                onCopySummary = onCopyCode,
                onAddDetectedDate = onAddScannedDate,
                onDismiss = onCloseScanner
            )
        }

        AnimatedVisibility(
            visible = state.showTranslator,
            enter = fadeIn() + slideInVertically { it / 6 },
            exit = fadeOut() + slideOutVertically { it / 6 }
        ) {
            TranslatorSheet(
                sourceLang = state.translatorSourceLang,
                targetLang = state.translatorTargetLang,
                busy = state.translatorBusy,
                output = state.translatorOutput,
                onSwap = onSwapTranslatorLangs,
                onSelectTargetLang = onSelectTranslatorTarget,
                onTranslate = onTranslateText,
                onSpeakOutput = onSpeakText,
                onCopyOutput = onCopyCode,
                onDismiss = onCloseTranslator
            )
        }

        AnimatedVisibility(
            visible = state.showSettingsSheet,
            enter = fadeIn() + slideInVertically { it / 6 },
            exit = fadeOut() + slideOutVertically { it / 6 }
        ) {
            SettingsSheet(
                state = state,
                onDismiss = onCloseSettings,
                onSelectNeuralVoice = onSelectNeuralVoice,
                onTestVoice = onTestVoice,
                onToggleHandsFree = onToggleHandsFree,
                onToggleFloatOrb = onToggleFloatOrb,
                onRequestPerm = onRequestPerm,
                onSaveName = onSaveName,
                onOpenVision = onOpenVision,
                onOpenCodeStudio = onOpenCodeStudio,
                onOpenGuide = onOpenGuide,
                onRunCleaner = onRunCleaner,
                onPinWidget = onPinWidget,
                onClearHistory = onClearHistory,
                onOpenRoutines = onOpenRoutines,
                onOpenScanner = onOpenScanner,
                onOpenTranslator = onOpenTranslator,
                onToggleBiometric = onToggleBiometric,
                onExportBackup = onExportBackup,
                onToggleAutoReadHeadset = onToggleAutoReadHeadset
            )
        }

        if (state.widgetPromptVisible) {
            WidgetInviteDialog(
                assistantName = state.assistantName,
                onAccept = onAcceptWidgetPrompt,
                onDismiss = onDismissWidgetPrompt
            )
        }

        state.askRequest?.let { req ->
            AskPermissionCard(
                request = req,
                onAllow = onAllowAskCard,
                onDismiss = onDismissAskCard,
                onOpenAppInfo = onOpenAppInfo
            )
        }

        // Toast HUD flotante
        AnimatedVisibility(
            visible = !state.toastMessage.isNullOrBlank(),
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 64.dp, start = 20.dp, end = 20.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(ChamferShape(10.dp))
                    .background(Color(0xF2101826))
                    .border(1.dp, HairlineGold, ChamferShape(10.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Text(
                    text = state.toastMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = ReactorGoldBright
                )
            }
        }

        // Secuencia de arranque reactor al abrir
        if (state.showBoot) {
            BootSequence(
                assistantName = state.assistantName,
                onFinished = onBootFinished
            )
        }
    }
}

@Composable
private fun WidgetInviteDialog(
    assistantName: String,
    onAccept: () -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xBC02050B))
            .clickable(onClick = onDismiss)
            .padding(22.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .clip(ChamferShape(16.dp))
                .background(Color(0xF50A1422))
                .border(1.5.dp, ArcCyan.copy(alpha = 0.65f), ChamferShape(16.dp))
                .clickable(enabled = false) {}
                .padding(20.dp)
                .testTag("widget_invite_dialog")
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "WIDGET · $assistantName".uppercase(),
                    style = MaterialTheme.typography.titleSmall,
                    color = ArcCyan,
                    letterSpacing = 2.4.sp
                )
                Text(
                    text = "¿Te gustaría tenerme en tu pantalla de inicio?",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary
                )
                Text(
                    text = "Mostraré mi orbe holográfico con voz rápida, optimizador real de caché, RAM, batería térmica y estado de red en vivo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0x1878AADC))
                            .border(1.dp, HairlineCool, RoundedCornerShape(10.dp))
                            .clickable(onClick = onDismiss)
                            .padding(vertical = 12.dp)
                            .testTag("btn_widget_later"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("AHORA NO", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1.2f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Brush.linearGradient(listOf(ArcCyan, Color(0xFF0EA5E9))))
                            .clickable(onClick = onAccept)
                            .padding(vertical = 12.dp)
                            .testTag("btn_widget_accept"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("SÍ, AGREGAR", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = Color(0xFF04131E))
                    }
                }
            }
        }
    }
}
