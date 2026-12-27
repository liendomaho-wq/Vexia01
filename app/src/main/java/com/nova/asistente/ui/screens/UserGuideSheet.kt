package com.nova.asistente.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.RemoveRedEye
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.nova.asistente.ui.theme.HairlineGold
import com.nova.asistente.ui.theme.ReactorGold
import com.nova.asistente.ui.theme.ReactorGoldBright
import com.nova.asistente.ui.theme.SignalMint
import com.nova.asistente.ui.theme.SignalMintBright
import com.nova.asistente.ui.theme.TextMuted
import com.nova.asistente.ui.theme.TextPrimary
import com.nova.asistente.ui.theme.TextSecondary

/** Guía holográfica estilo Jarvis con brackets animados, categorías y comandos tocables. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UserGuideSheet(
    assistantName: String,
    micHint: String,
    onTryCommand: (String) -> Unit,
    onLaunchSystemMic: () -> Unit,
    onOpenMicSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val infinite = rememberInfiniteTransition(label = "guide_holo")
    val sweep by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "guide_sweep"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xC2030509))
            .clickable(onClick = onDismiss)
            .navigationBarsPadding(),
        contentAlignment = Alignment.BottomCenter
    ) {
        HudPanel(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.9f)
                .padding(horizontal = 10.dp, vertical = 10.dp)
                .clickable(enabled = false) {}
                .testTag("guide_sheet"),
            cut = 18.dp,
            borderColor = ArcCyan.copy(alpha = 0.5f)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Barrido holográfico superior
                Canvas(modifier = Modifier.fillMaxWidth().height(4.dp)) {
                    val w = size.width
                    val seg = w * 0.36f
                    val x = -seg + (w + seg * 2f) * sweep
                    drawLine(
                        brush = Brush.horizontalGradient(
                            listOf(Color.Transparent, ArcIce, ReactorGoldBright, Color.Transparent),
                            startX = x,
                            endX = x + seg
                        ),
                        start = Offset(0f, 1.dp.toPx()),
                        end = Offset(w, 1.dp.toPx()),
                        strokeWidth = 2.4.dp.toPx()
                    )
                }

                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 6.dp, top = 14.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "MANUAL HOLOGRÁFICO · ${assistantName.uppercase()}",
                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
                                color = ReactorGoldBright,
                                letterSpacing = 2.2.sp
                            )
                            Text(
                                text = "Protocolos reales · toca cualquier comando para probarlo",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted
                            )
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.testTag("btn_close_guide")) {
                            Icon(Icons.Rounded.Close, contentDescription = "Cerrar guía", tint = TextMuted)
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
                        HoloGuideCard(
                            code = "MOD-01",
                            icon = Icons.Rounded.GraphicEq,
                            title = "MANOS LIBRES, VOZ Y ORBE",
                            accent = ReactorGoldBright,
                            bullets = listOf(
                                "Activa «Manos libres» en el engranaje: di «Vexia, ¿estás ahí?» y te responderé con sonido futurista y mi voz.",
                                "También puedes decirme tu orden seguida: «Vexia, limpia mi teléfono» o «Vexia, abre WhatsApp»."
                            ),
                            commands = listOf("Pon el widget en mi pantalla", "Qué hora es", "Cuánta batería tengo"),
                            onTryCommand = onTryCommand
                        )

                        HoloGuideCard(
                            code = "MOD-02",
                            icon = Icons.Rounded.Code,
                            title = "ARQUITECTO DE CÓDIGO REAL",
                            accent = ArcIce,
                            bullets = listOf(
                                "Escribe o dicta pedidos en Kotlin, Python, JS, HTML o SQL.",
                                "Tarjetas holográficas con código real, Copiar y Compartir."
                            ),
                            commands = listOf(
                                "Escribe código en Python para ordenar una lista",
                                "Abre el estudio de código"
                            ),
                            onTryCommand = onTryCommand
                        )

                        HoloGuideCard(
                            code = "MOD-03",
                            icon = Icons.Rounded.RemoveRedEye,
                            title = "VISIÓN Y LIMPIEZA REAL",
                            accent = SignalMintBright,
                            bullets = listOf(
                                "Abre Visión desde el engranaje o pregunta «¿Qué ves?» para analizar tu cámara.",
                                "Usa «Limpia mi teléfono» para borrar caché, basura temporal y carpetas vacías reales."
                            ),
                            commands = listOf("¿Qué ves?", "Limpia mi teléfono", "Enciende la linterna"),
                            onTryCommand = onTryCommand
                        )

                        HoloGuideCard(
                            code = "MOD-04",
                            icon = Icons.Rounded.TouchApp,
                            title = "WHATSAPP, APPS Y CALENDARIO",
                            accent = ArcCyan,
                            bullets = listOf(
                                "Con «Control de pantalla» activo, abro WhatsApp y presiono Enviar automáticamente por ti.",
                                "Leo y agrego eventos reales a tu calendario de Android."
                            ),
                            commands = listOf("Qué tengo en mi calendario", "Baja la pantalla", "Qué apps tengo"),
                            onTryCommand = onTryCommand
                        )

                        HoloGuideCard(
                            code = "MOD-05",
                            icon = Icons.Rounded.Email,
                            title = "NOTIFICACIONES & CORREO",
                            accent = ReactorGoldBright,
                            bullets = listOf(
                                "Activa «Notificaciones / Correo» en Ajustes › Accesos para leer avisos y responder con RemoteInput.",
                                "Redacta y abre tu app de correo sin llenar el dashboard en reposo."
                            ),
                            commands = listOf("Lee mis notificaciones", "Mis correos", "Abre mi correo"),
                            onTryCommand = onTryCommand
                        )

                        HoloGuideCard(
                            code = "MOD-06",
                            icon = Icons.Rounded.Psychology,
                            title = "AUTO-APRENDIZAJE & RED NEURONAL",
                            accent = SignalMintBright,
                            bullets = listOf(
                                "Los botones 👍 / 👎 entrenan la red neuronal MLP local en tu teléfono.",
                                "Desde el engranaje usa «Auto-Mejora en línea» para investigar un tema en Wikipedia + Gemini y guardarlo en memoria permanente."
                            ),
                            commands = listOf("Recuerda que me gusta el café", "Qué recuerdas"),
                            onTryCommand = onTryCommand
                        )

                        HoloGuideCard(
                            code = "MOD-07",
                            icon = Icons.Rounded.Hub,
                            title = "PIPELINE n8n & INVESTIGACIÓN",
                            accent = ArcIce,
                            bullets = listOf(
                                "El mapa horizontal n8n solo se muestra cuando pides un flujo n8n o una investigación real.",
                                "Las charlas normales mantienen el orbe despejado al estilo Jarvis."
                            ),
                            commands = listOf("Quién fue Nikola Tesla", "Ejecuta el flujo n8n de resumen"),
                            onTryCommand = onTryCommand
                        )

                        // Diagnóstico de micrófono y red
                        HoloGuideCard(
                            code = "DIAG-08",
                            icon = Icons.Rounded.Mic,
                            title = "MICRÓFONO Y CONEXIÓN EN ANDROID",
                            accent = ReactorGoldBright,
                            bullets = buildList {
                                if (micHint.isNotBlank()) add("Último aviso del mic: $micHint")
                                add("Si el reconocimiento integrado falla en tu equipo, prueba el Dictado del sistema.")
                                add("Revisa el estado real de Gemini e Internet en Ajustes › Diagnóstico.")
                            },
                            commands = emptyList(),
                            onTryCommand = onTryCommand
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(ReactorGold)
                                        .clickable(onClick = onLaunchSystemMic)
                                        .padding(vertical = 10.dp, horizontal = 8.dp)
                                        .testTag("btn_guide_system_mic"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.Mic, contentDescription = null, tint = GoldInk, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            "PROBAR DICTADO",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            color = GoldInk
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0x1678AADC))
                                        .border(1.dp, HairlineCool, RoundedCornerShape(8.dp))
                                        .clickable(onClick = onOpenMicSettings)
                                        .padding(vertical = 10.dp, horizontal = 8.dp)
                                        .testTag("btn_guide_mic_settings"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.Settings, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            "PERMISOS APP",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            color = TextSecondary
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HoloGuideCard(
    code: String,
    icon: ImageVector,
    title: String,
    accent: Color,
    bullets: List<String>,
    commands: List<String>,
    onTryCommand: (String) -> Unit,
    extra: (@Composable () -> Unit)? = null
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x7008101E))
            .border(1.dp, accent.copy(alpha = 0.34f), RoundedCornerShape(12.dp))
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val b = 12.dp.toPx()
            val sw = 1.6.dp.toPx()
            val c = accent.copy(alpha = 0.7f)
            drawLine(c, Offset(2f, b), Offset(2f, 2f), sw)
            drawLine(c, Offset(2f, 2f), Offset(b, 2f), sw)
            drawLine(c, Offset(size.width - b, size.height - 2f), Offset(size.width - 2f, size.height - 2f), sw)
            drawLine(c, Offset(size.width - 2f, size.height - 2f), Offset(size.width - 2f, size.height - b), sw)
        }
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        ),
                        color = accent,
                        letterSpacing = 1.6.sp
                    )
                }
                Text(
                    text = code,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 8.sp,
                        fontFamily = FontFamily.Monospace
                    ),
                    color = accent.copy(alpha = 0.65f)
                )
            }
            bullets.forEach { line ->
                Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "▸",
                        style = MaterialTheme.typography.bodySmall,
                        color = accent,
                        modifier = Modifier.padding(end = 8.dp, top = 1.dp)
                    )
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.8.sp, lineHeight = 17.sp),
                        color = TextSecondary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            if (commands.isNotEmpty()) {
                Spacer(modifier = Modifier.height(2.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    commands.forEach { cmd ->
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .background(accent.copy(alpha = 0.1f))
                                .border(1.dp, accent.copy(alpha = 0.34f), RoundedCornerShape(8.dp))
                                .clickable { onTryCommand(cmd) }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = accent, modifier = Modifier.size(12.dp))
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = cmd,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = TextPrimary
                                )
                            }
                        }
                    }
                }
            }
            if (extra != null) {
                Spacer(modifier = Modifier.height(4.dp))
                extra()
            }
        }
    }
}
