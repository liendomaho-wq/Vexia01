package com.nova.asistente.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import com.nova.asistente.data.RoutineItem
import com.nova.asistente.ui.components.HudPanel
import com.nova.asistente.ui.theme.ArcCyan
import com.nova.asistente.ui.theme.ArcIce
import com.nova.asistente.ui.theme.GoldInk
import com.nova.asistente.ui.theme.HairlineCool
import com.nova.asistente.ui.theme.ReactorGold
import com.nova.asistente.ui.theme.ReactorGoldBright
import com.nova.asistente.ui.theme.SignalMintBright
import com.nova.asistente.ui.theme.SignalRose
import com.nova.asistente.ui.theme.TextMuted
import com.nova.asistente.ui.theme.TextPrimary
import com.nova.asistente.ui.theme.TextSecondary

/** Panel holográfico para ejecutar, crear y borrar Rutinas automáticas reales. */
@Composable
fun RoutinesSheet(
    routines: List<RoutineItem>,
    onRunRoutine: (RoutineItem) -> Unit,
    onAddRoutine: (name: String, trigger: String, volumePct: Int, clean: Boolean, briefing: Boolean, hour: Int, minute: Int, useGeofence: Boolean) -> Unit,
    onDeleteRoutine: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var creating by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var trigger by remember { mutableStateOf("") }
    var volumeText by remember { mutableStateOf("50") }
    var timeText by remember { mutableStateOf("") }
    var cleanChecked by remember { mutableStateOf(false) }
    var briefingChecked by remember { mutableStateOf(true) }
    var geofenceChecked by remember { mutableStateOf(false) }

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
                .fillMaxHeight(0.82f)
                .padding(10.dp)
                .clickable(enabled = false) {}
                .testTag("routines_sheet"),
            cut = 18.dp,
            borderColor = ArcCyan.copy(alpha = 0.5f)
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
                        text = "RUTINAS INTELIGENTES",
                        style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
                        color = ArcIce,
                        letterSpacing = 2.4.sp
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { creating = !creating }, modifier = Modifier.testTag("btn_toggle_create_routine")) {
                            Icon(Icons.Rounded.Add, contentDescription = "Nueva rutina", tint = ReactorGoldBright)
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.testTag("btn_close_routines")) {
                            Icon(Icons.Rounded.Close, contentDescription = "Cerrar rutinas", tint = TextMuted)
                        }
                    }
                }
                HorizontalDivider(color = HairlineCool.copy(alpha = 0.7f))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (creating) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0x88071222))
                                .border(1.dp, ReactorGold.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("NUEVA RUTINA", style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = ReactorGoldBright)
                            RoutineInput(name, { name = it }, "Nombre (ej. Modo Estudio)")
                            RoutineInput(trigger, { trigger = it }, "Frase de voz (ej. modo estudio)")
                            RoutineInput(volumeText, { volumeText = it.filter { c -> c.isDigit() }.take(3) }, "Volumen % (0-100)")
                            RoutineInput(timeText, { timeText = it.filter { c -> c.isDigit() || c == ':' }.take(5) }, "Hora diaria opcional (ej. 08:00)")
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = briefingChecked,
                                    onCheckedChange = { briefingChecked = it },
                                    colors = CheckboxDefaults.colors(checkedColor = ArcCyan, checkmarkColor = Color(0xFF04131E))
                                )
                                Text("Incluir Briefing diario", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = cleanChecked,
                                    onCheckedChange = { cleanChecked = it },
                                    colors = CheckboxDefaults.colors(checkedColor = SignalMintBright, checkmarkColor = Color(0xFF04131E))
                                )
                                Text("Limpiar caché/residuales", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = geofenceChecked,
                                    onCheckedChange = { geofenceChecked = it },
                                    colors = CheckboxDefaults.colors(checkedColor = ReactorGoldBright, checkmarkColor = Color(0xFF04131E))
                                )
                                Text("Activar en mi ubicación GPS actual (250 m)", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Brush.linearGradient(listOf(ReactorGoldBright, ReactorGold)))
                                    .clickable {
                                        if (name.isNotBlank()) {
                                            val vol = volumeText.toIntOrNull()?.coerceIn(0, 100) ?: -1
                                            val tParts = timeText.trim().split(":")
                                            val parsedH = tParts.getOrNull(0)?.toIntOrNull()?.takeIf { it in 0..23 } ?: -1
                                            val parsedM = tParts.getOrNull(1)?.toIntOrNull()?.takeIf { it in 0..59 } ?: 0
                                            onAddRoutine(
                                                name.trim(),
                                                trigger.trim().ifBlank { name.trim().lowercase() },
                                                vol,
                                                cleanChecked,
                                                briefingChecked,
                                                parsedH,
                                                parsedM,
                                                geofenceChecked
                                            )
                                            name = ""; trigger = ""; timeText = ""; geofenceChecked = false; creating = false
                                        }
                                    }
                                    .padding(vertical = 11.dp)
                                    .testTag("btn_save_routine"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("GUARDAR RUTINA", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = GoldInk)
                            }
                        }
                    }

                    Text(
                        text = "Toca ▶ para ejecutar al instante o di su frase por voz.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )

                    routines.forEach { r ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0x8808111E))
                                .border(1.dp, ArcCyan.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(r.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = TextPrimary)
                                Text(
                                    text = "Voz: «${r.triggerPhrase}»",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, fontFamily = FontFamily.Monospace),
                                    color = ReactorGoldBright
                                )
                                Text(r.summary, style = MaterialTheme.typography.bodySmall, color = TextMuted)
                                if (r.scheduledHour in 0..23 || r.geofenceLat != null) {
                                    val extra = buildList {
                                        if (r.scheduledHour in 0..23) add(String.format("Hora %02d:%02d", r.scheduledHour, r.scheduledMinute))
                                        if (r.geofenceLat != null) add("GPS ${r.geofenceLabel.ifBlank { "${r.geofenceRadiusM}m" }}")
                                    }.joinToString(" · ")
                                    Text(
                                        text = extra,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, fontFamily = FontFamily.Monospace),
                                        color = ArcIce
                                    )
                                }
                            }
                            IconButton(onClick = { onRunRoutine(r) }) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Ejecutar ${r.name}", tint = SignalMintBright)
                            }
                            IconButton(onClick = { onDeleteRoutine(r.id) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Eliminar ${r.name}", tint = SignalRose.copy(alpha = 0.8f), modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RoutineInput(value: String, onValueChange: (String) -> Unit, placeholder: String) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        placeholder = { Text(placeholder, style = MaterialTheme.typography.bodySmall, color = TextMuted) },
        textStyle = MaterialTheme.typography.bodySmall.copy(color = TextPrimary),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = ArcCyan,
            unfocusedBorderColor = HairlineCool,
            focusedContainerColor = Color(0xDD040810),
            unfocusedContainerColor = Color(0xDD040810),
            cursorColor = ArcIce
        ),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth()
    )
}
