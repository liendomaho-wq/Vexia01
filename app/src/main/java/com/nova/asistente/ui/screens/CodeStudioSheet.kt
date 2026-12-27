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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nova.asistente.data.ActionCardData
import com.nova.asistente.ui.components.ActionCardView
import com.nova.asistente.ui.components.ChamferShape
import com.nova.asistente.ui.components.HudPanel
import com.nova.asistente.ui.theme.ArcCyan
import com.nova.asistente.ui.theme.ArcIce
import com.nova.asistente.ui.theme.GoldInk
import com.nova.asistente.ui.theme.HairlineCool
import com.nova.asistente.ui.theme.ReactorGold
import com.nova.asistente.ui.theme.ReactorGoldBright
import com.nova.asistente.ui.theme.ReactorGoldDeep
import com.nova.asistente.ui.theme.TextMuted
import com.nova.asistente.ui.theme.TextPrimary
import com.nova.asistente.ui.theme.TextSecondary

/** Estudio holográfico de código real: genera, explica, copia y comparte código funcional. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CodeStudioSheet(
    busy: Boolean,
    result: ActionCardData?,
    onGenerate: (prompt: String, language: String) -> Unit,
    onCopyCode: (String) -> Unit,
    onShareCode: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val languages = listOf("Kotlin", "Python", "JavaScript", "HTML/CSS", "SQL", "Bash")
    var prompt by remember { mutableStateOf("") }
    var selectedLang by remember { mutableStateOf("Kotlin") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xC2030509))
            .clickable(onClick = onDismiss)
            .imePadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.BottomCenter
    ) {
        HudPanel(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .padding(horizontal = 10.dp, vertical = 10.dp)
                .clickable(enabled = false) {}
                .testTag("code_studio_sheet"),
            cut = 18.dp,
            borderColor = ArcCyan.copy(alpha = 0.55f)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 6.dp, top = 12.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Code,
                            contentDescription = null,
                            tint = ArcIce,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "ESTUDIO DE CÓDIGO",
                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
                                color = ArcIce,
                                letterSpacing = 2.4.sp
                            )
                            Text(
                                text = "Arquitecto real · código limpio y funcional",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("btn_close_code_studio")) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cerrar estudio de código", tint = TextMuted)
                    }
                }
                HorizontalDivider(color = ArcCyan.copy(alpha = 0.25f))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "LENGUAJE",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = ReactorGoldBright,
                        letterSpacing = 2.sp
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        languages.forEach { lang ->
                            val selected = selectedLang == lang
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) ArcCyan.copy(alpha = 0.22f) else Color(0x0D78AADC))
                                    .border(1.dp, if (selected) ArcIce else HairlineCool, RoundedCornerShape(8.dp))
                                    .clickable { selectedLang = lang }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                    .testTag("lang_chip_${lang.lowercase()}")
                            ) {
                                Text(
                                    text = lang,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        fontFamily = FontFamily.Monospace
                                    ),
                                    color = if (selected) ArcIce else TextSecondary
                                )
                            }
                        }
                    }

                    Text(
                        text = "¿QUÉ NECESITAS PROGRAMAR?",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = ReactorGoldBright,
                        letterSpacing = 2.sp
                    )
                    OutlinedTextField(
                        value = prompt,
                        onValueChange = { prompt = it },
                        minLines = 3,
                        maxLines = 6,
                        placeholder = {
                            Text(
                                "Ej.: Un cliente HTTP con reintentos y manejo de errores JSON en $selectedLang",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted
                            )
                        },
                        textStyle = MaterialTheme.typography.bodySmall.copy(color = TextPrimary),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ArcIce,
                            unfocusedBorderColor = HairlineCool,
                            focusedContainerColor = Color(0xE6080C13),
                            unfocusedContainerColor = Color(0xE6080C13),
                            cursorColor = ArcIce
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().testTag("code_prompt_input")
                    )

                    val examples = listOf(
                        "Validador de correo con regex",
                        "API REST rápida de tareas",
                        "Script para renombrar archivos"
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        examples.forEach { ex ->
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0x14F0B24A))
                                    .border(1.dp, ReactorGold.copy(alpha = 0.28f), RoundedCornerShape(8.dp))
                                    .clickable { prompt = ex }
                                    .padding(horizontal = 10.dp, vertical = 7.dp)
                            ) {
                                Text(ex, style = MaterialTheme.typography.bodySmall, color = ReactorGoldBright)
                            }
                        }
                    }

                    val btnShape = ChamferShape(10.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clip(btnShape)
                            .background(
                                if (busy || prompt.isBlank()) Brush.linearGradient(listOf(Color(0xFF1F2B3D), Color(0xFF16202F)))
                                else Brush.linearGradient(listOf(ReactorGoldBright, ReactorGold, ReactorGoldDeep))
                            )
                            .border(1.dp, if (busy) HairlineCool else ReactorGoldBright.copy(alpha = 0.6f), btnShape)
                            .clickable(enabled = !busy && prompt.isNotBlank()) {
                                onGenerate(prompt.trim(), selectedLang)
                            }
                            .padding(vertical = 14.dp)
                            .testTag("btn_generate_code"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (busy) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = ArcIce,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "COMPILANDO SOLUCIÓN…",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                                    color = ArcIce,
                                    letterSpacing = 1.8.sp
                                )
                            }
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = GoldInk, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "GENERAR CÓDIGO",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                                    color = GoldInk,
                                    letterSpacing = 2.sp
                                )
                            }
                        }
                    }

                    if (result != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        ActionCardView(
                            data = result,
                            onQuickAppClick = {},
                            onCopyCode = onCopyCode,
                            onShareCode = onShareCode
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                }
            }
        }
    }
}
