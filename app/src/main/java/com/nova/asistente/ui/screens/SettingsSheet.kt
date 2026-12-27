package com.nova.asistente.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.RemoveRedEye
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nova.asistente.core.FirebaseAiEngine
import com.nova.asistente.data.VexiaUiState
import com.nova.asistente.ui.components.HudPanel
import com.nova.asistente.ui.theme.ArcCyan
import com.nova.asistente.ui.theme.ArcIce
import com.nova.asistente.ui.theme.GoldInk
import com.nova.asistente.ui.theme.HairlineCool
import com.nova.asistente.ui.theme.HairlineGold
import com.nova.asistente.ui.theme.ReactorGold
import com.nova.asistente.ui.theme.ReactorGoldBright
import com.nova.asistente.ui.theme.SignalMint
import com.nova.asistente.ui.theme.SignalMintBright
import com.nova.asistente.ui.theme.TextMuted
import com.nova.asistente.ui.theme.TextPrimary
import com.nova.asistente.ui.theme.TextSecondary
import java.util.Locale

/** Panel de Ajustes limpio y esencial: solo lo realmente relevante para el usuario. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsSheet(
    state: VexiaUiState,
    onDismiss: () -> Unit,
    onSelectNeuralVoice: (String) -> Unit,
    onTestVoice: () -> Unit,
    onToggleHandsFree: (Boolean) -> Unit,
    onToggleFloatOrb: (Boolean) -> Unit,
    onRequestPerm: (String) -> Unit,
    onSaveName: (String) -> Unit,
    onOpenVision: () -> Unit,
    onOpenCodeStudio: () -> Unit,
    onOpenGuide: () -> Unit,
    onRunCleaner: () -> Unit,
    onPinWidget: () -> Unit,
    onClearHistory: () -> Unit,
    onOpenRoutines: () -> Unit = {},
    onOpenScanner: () -> Unit = {},
    onOpenTranslator: () -> Unit = {},
    onToggleBiometric: (Boolean) -> Unit = {},
    onExportBackup: () -> Unit = {},
    onToggleAutoReadHeadset: (Boolean) -> Unit = {}
) {
    var assistantName by remember(state.assistantName) { mutableStateOf(state.assistantName) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB8030509))
            .clickable(onClick = onDismiss)
            .imePadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.BottomCenter
    ) {
        HudPanel(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.84f)
                .padding(horizontal = 10.dp, vertical = 10.dp)
                .clickable(enabled = false) {}
                .testTag("settings_sheet"),
            cut = 18.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 6.dp, top = 12.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = state.assistantName.uppercase(),
                        style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
                        color = ReactorGoldBright,
                        letterSpacing = 2.8.sp
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("btn_close_settings")) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cerrar ajustes", tint = TextMuted)
                    }
                }
                HorizontalDivider(color = HairlineCool.copy(alpha = 0.7f))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // 1. HERRAMIENTAS ESENCIALES
                    SettingsGroup("HERRAMIENTAS") {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HubActionTile(
                                icon = Icons.Rounded.RemoveRedEye,
                                label = "Visión",
                                accent = SignalMintBright,
                                testTag = "btn_hub_vision",
                                onClick = {
                                    onDismiss()
                                    onOpenVision()
                                }
                            )
                            HubActionTile(
                                icon = Icons.Rounded.Code,
                                label = "Código",
                                accent = ArcIce,
                                testTag = "btn_hub_code",
                                onClick = {
                                    onDismiss()
                                    onOpenCodeStudio()
                                }
                            )
                            HubActionTile(
                                icon = Icons.Rounded.CleaningServices,
                                label = "Limpiar",
                                accent = ReactorGoldBright,
                                testTag = "btn_hub_clean",
                                onClick = {
                                    onDismiss()
                                    onRunCleaner()
                                }
                            )
                            HubActionTile(
                                icon = Icons.Rounded.Widgets,
                                label = if (state.widgetInstalled) "Widget activo" else "Widget inicio",
                                accent = ArcCyan,
                                testTag = "btn_hub_widget",
                                onClick = {
                                    onDismiss()
                                    onPinWidget()
                                }
                            )
                            HubActionTile(
                                icon = Icons.Rounded.AutoAwesome,
                                label = "Rutinas",
                                accent = ReactorGoldBright,
                                testTag = "btn_hub_routines",
                                onClick = {
                                    onDismiss()
                                    onOpenRoutines()
                                }
                            )
                            HubActionTile(
                                icon = Icons.Rounded.DocumentScanner,
                                label = "Escáner",
                                accent = SignalMintBright,
                                testTag = "btn_hub_scanner",
                                onClick = {
                                    onDismiss()
                                    onOpenScanner()
                                }
                            )
                            HubActionTile(
                                icon = Icons.Rounded.Translate,
                                label = "Traductor",
                                accent = ArcIce,
                                testTag = "btn_hub_translator",
                                onClick = {
                                    onDismiss()
                                    onOpenTranslator()
                                }
                            )
                            HubActionTile(
                                icon = Icons.Rounded.HelpOutline,
                                label = "Guía",
                                accent = ReactorGold,
                                testTag = "btn_hub_guide",
                                onClick = {
                                    onDismiss()
                                    onOpenGuide()
                                }
                            )
                        }
                    }

                    // 2. VOZ Y MANOS LIBRES
                    SettingsGroup("MANOS LIBRES Y VOZ") {
                        SettingsSwitchRow(
                            title = "Manos libres («${state.assistantName}…»)",
                            desc = "Di «${state.assistantName}, ¿estás ahí?» y te respondo al instante con sonido",
                            checked = state.handsFreeEnabled,
                            onCheckedChange = onToggleHandsFree
                        )
                        SettingsSwitchRow(
                            title = "Burbuja flotante",
                            desc = "Acceso rápido sobre otras aplicaciones",
                            checked = state.floatOrbEnabled,
                            onCheckedChange = onToggleFloatOrb
                        )
                        val btDesc = when {
                            !state.bluetoothInfo.permissionGranted -> "Permite Bluetooth para leer batería y mensajes"
                            state.bluetoothInfo.connected -> {
                                val bat = if (state.bluetoothInfo.batteryPct in 0..100) " · ${state.bluetoothInfo.batteryPct}%" else ""
                                "Conectado: ${state.bluetoothInfo.deviceName.ifBlank { "Auricular" }}$bat"
                            }
                            else -> "Lee WhatsApp, Telegram o SMS al conectar audífonos"
                        }
                        SettingsSwitchRow(
                            title = "Leer mensajes con audífonos",
                            desc = btDesc,
                            checked = state.autoReadHeadset,
                            onCheckedChange = onToggleAutoReadHeadset
                        )
                        HorizontalDivider(color = HairlineCool.copy(alpha = 0.45f), modifier = Modifier.padding(vertical = 4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Voz femenina neutra",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = TextPrimary
                            )
                            HudPillButton("Probar", onClick = onTestVoice, testTag = "btn_test_voice")
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FirebaseAiEngine.NEURAL_FEMALE_VOICES.forEach { preset ->
                                val selected = state.neuralVoiceName.equals(preset.id, ignoreCase = true)
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (selected) ReactorGold.copy(alpha = 0.22f) else Color(0x0D78AADC))
                                        .border(1.dp, if (selected) ReactorGoldBright else HairlineCool, RoundedCornerShape(8.dp))
                                        .clickable { onSelectNeuralVoice(preset.id) }
                                        .padding(horizontal = 12.dp, vertical = 9.dp)
                                        .testTag("neural_voice_${preset.id.lowercase(Locale.ROOT)}")
                                ) {
                                    Text(
                                        text = preset.label.substringBefore(" · "),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal),
                                        color = if (selected) ReactorGoldBright else TextSecondary
                                    )
                                }
                            }
                        }
                    }

                    // 3. PERMISOS ESENCIALES
                    SettingsGroup("PERMISOS") {
                        state.permissions.forEach { p ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                    Text(p.title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = TextPrimary)
                                    Text(p.description, style = MaterialTheme.typography.bodySmall, color = TextMuted)
                                }
                                if (p.granted) {
                                    Text("ACTIVO", style = MaterialTheme.typography.labelSmall, color = SignalMint)
                                } else {
                                    HudPillButton("Permitir", onClick = { onRequestPerm(p.key) })
                                }
                            }
                        }
                    }

                    // 4. SEGURIDAD E IDENTIDAD
                    SettingsGroup("SEGURIDAD E IDENTIDAD") {
                        SettingsSwitchRow(
                            title = "Bloqueo biométrico",
                            desc = "Pedir huella, rostro o PIN en acciones sensibles",
                            checked = state.biometricEnabled,
                            onCheckedChange = onToggleBiometric
                        )
                        HorizontalDivider(color = HairlineCool.copy(alpha = 0.45f), modifier = Modifier.padding(vertical = 4.dp))
                        HudTextField(assistantName, { assistantName = it }, "Vexia")
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HudPillButton("Guardar", onClick = { onSaveName(assistantName) }, testTag = "btn_save_name")
                            HudPillButton("Respaldar", muted = true, onClick = onExportBackup, testTag = "btn_export_backup")
                            HudPillButton("Limpiar chat", muted = true, onClick = onClearHistory)
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }
        }
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x660B111C))
            .border(1.dp, HairlineCool.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
            color = ReactorGold.copy(alpha = 0.88f),
            letterSpacing = 2.2.sp
        )
        Spacer(modifier = Modifier.height(2.dp))
        content()
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    desc: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = TextPrimary)
            Text(desc, style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = GoldInk,
                checkedTrackColor = ReactorGold,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = Color(0xFF141C2B)
            )
        )
    }
}

@Composable
private fun HudPillButton(
    text: String,
    onClick: () -> Unit,
    muted: Boolean = false,
    testTag: String? = null
) {
    val mod = Modifier
        .minimumInteractiveComponentSize()
        .clip(RoundedCornerShape(8.dp))
        .background(if (muted) Color(0x0D78AADC) else ReactorGold.copy(alpha = 0.14f))
        .border(1.dp, if (muted) HairlineCool else HairlineGold, RoundedCornerShape(8.dp))
        .clickable(onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 10.dp)
        .let { if (testTag != null) it.testTag(testTag) else it }
    Box(modifier = mod, contentAlignment = Alignment.Center) {
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = if (muted) TextSecondary else ReactorGoldBright
        )
    }
}

@Composable
private fun HudTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        placeholder = { Text(placeholder, style = MaterialTheme.typography.bodySmall, color = TextMuted) },
        textStyle = MaterialTheme.typography.bodySmall.copy(color = TextPrimary),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = ReactorGold,
            unfocusedBorderColor = HairlineCool,
            focusedContainerColor = Color(0xE6080C13),
            unfocusedContainerColor = Color(0xE6080C13),
            cursorColor = ReactorGoldBright
        ),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun HubActionTile(
    icon: ImageVector,
    label: String,
    accent: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .background(accent.copy(alpha = 0.12f))
            .border(1.dp, accent.copy(alpha = 0.38f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag(testTag)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace
                ),
                color = TextPrimary
            )
        }
    }
}
