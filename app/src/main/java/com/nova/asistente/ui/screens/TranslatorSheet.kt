package com.nova.asistente.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VolumeUp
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
import com.nova.asistente.ui.components.HudPanel
import com.nova.asistente.ui.theme.ArcCyan
import com.nova.asistente.ui.theme.ArcIce
import com.nova.asistente.ui.theme.GoldInk
import com.nova.asistente.ui.theme.HairlineCool
import com.nova.asistente.ui.theme.ReactorGold
import com.nova.asistente.ui.theme.ReactorGoldBright
import com.nova.asistente.ui.theme.SignalMintBright
import com.nova.asistente.ui.theme.TextMuted
import com.nova.asistente.ui.theme.TextPrimary
import com.nova.asistente.ui.theme.TextSecondary

/** Traductor bidireccional en vivo con voz neuronal femenina y selección rápida de idiomas. */
@Composable
fun TranslatorSheet(
    sourceLang: String,
    targetLang: String,
    busy: Boolean,
    output: String,
    onSwap: () -> Unit,
    onSelectTargetLang: (String) -> Unit,
    onTranslate: (String) -> Unit,
    onSpeakOutput: (String) -> Unit,
    onCopyOutput: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val langs = listOf("Inglés", "Español", "Francés", "Portugués", "Italiano", "Alemán")
    var input by remember { mutableStateOf("") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xBC030509))
            .clickable(onClick = onDismiss)
            .imePadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.BottomCenter
    ) {
        HudPanel(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.8f)
                .padding(10.dp)
                .clickable(enabled = false) {}
                .testTag("translator_sheet"),
            cut = 18.dp,
            borderColor = ReactorGold.copy(alpha = 0.5f)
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
                        text = "INTÉRPRETE EN VIVO",
                        style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
                        color = ReactorGoldBright,
                        letterSpacing = 2.4.sp
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("btn_close_translator")) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cerrar traductor", tint = TextMuted)
                    }
                }
                HorizontalDivider(color = HairlineCool.copy(alpha = 0.7f))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0x8808111E))
                            .border(1.dp, HairlineCool, RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(sourceLang.uppercase(), style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace), color = ArcIce)
                        IconButton(onClick = onSwap, modifier = Modifier.testTag("btn_swap_langs")) {
                            Icon(Icons.Rounded.SwapHoriz, contentDescription = "Intercambiar idiomas", tint = ReactorGoldBright)
                        }
                        Text(targetLang.uppercase(), style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace), color = SignalMintBright)
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        langs.forEach { lang ->
                            val selected = lang == targetLang
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) ArcCyan.copy(alpha = 0.22f) else Color(0x1478AADC))
                                    .border(1.dp, if (selected) ArcIce else HairlineCool, RoundedCornerShape(8.dp))
                                    .clickable { onSelectTargetLang(lang) }
                                    .padding(horizontal = 11.dp, vertical = 8.dp)
                            ) {
                                Text(lang, style = MaterialTheme.typography.labelSmall, color = if (selected) ArcIce else TextSecondary)
                            }
                        }
                    }

                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        minLines = 3,
                        maxLines = 5,
                        placeholder = { Text("Escribe la frase en $sourceLang…", style = MaterialTheme.typography.bodySmall, color = TextMuted) },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ArcCyan,
                            unfocusedBorderColor = HairlineCool,
                            focusedContainerColor = Color(0xDD040810),
                            unfocusedContainerColor = Color(0xDD040810),
                            cursorColor = ArcIce
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().testTag("translator_input")
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Brush.linearGradient(listOf(ReactorGoldBright, ReactorGold)))
                            .clickable(enabled = !busy && input.isNotBlank()) { onTranslate(input.trim()) }
                            .padding(vertical = 12.dp)
                            .testTag("btn_translate"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (busy) {
                            CircularProgressIndicator(color = GoldInk, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        } else {
                            Text("TRADUCIR Y ESCUCHAR", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = GoldInk, letterSpacing = 1.2.sp)
                        }
                    }

                    if (output.isNotBlank()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0x99060E1C))
                                .border(1.dp, SignalMintBright.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "TRADUCCIÓN · $targetLang".uppercase(),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = SignalMintBright
                            )
                            Text(output, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(ArcCyan.copy(alpha = 0.16f))
                                        .clickable { onSpeakOutput(output) }
                                        .padding(vertical = 9.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.VolumeUp, contentDescription = "Escuchar", tint = ArcIce, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("ESCUCHAR", style = MaterialTheme.typography.labelSmall, color = ArcIce)
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0x1478AADC))
                                        .clickable { onCopyOutput(output) }
                                        .padding(vertical = 9.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copiar", tint = TextPrimary, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("COPIAR", style = MaterialTheme.typography.labelSmall, color = TextPrimary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
