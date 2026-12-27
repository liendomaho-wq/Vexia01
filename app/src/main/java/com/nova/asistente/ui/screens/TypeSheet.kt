package com.nova.asistente.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nova.asistente.ui.components.HudPanel
import com.nova.asistente.ui.theme.GoldInk
import com.nova.asistente.ui.theme.HairlineCool
import com.nova.asistente.ui.theme.HairlineGold
import com.nova.asistente.ui.theme.ReactorGold
import com.nova.asistente.ui.theme.ReactorGoldBright
import com.nova.asistente.ui.theme.ReactorGoldDeep
import com.nova.asistente.ui.theme.TextMuted
import com.nova.asistente.ui.theme.TextPrimary

/** Hoja inferior rápida para escribir una nueva instrucción o saltar al modo Live. */
@Composable
fun TypeSheet(
    onDismiss: () -> Unit,
    onSend: (String) -> Unit,
    onOpenLive: () -> Unit
) {
    var input by remember { mutableStateOf("") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xA6030509))
            .clickable(onClick = onDismiss)
            .imePadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.BottomCenter
    ) {
        HudPanel(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp)
                .clickable(enabled = false) {}
                .testTag("type_sheet"),
            cut = 18.dp
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "NUEVA INSTRUCCIÓN",
                        style = MaterialTheme.typography.titleSmall,
                        color = ReactorGoldBright,
                        letterSpacing = 2.6.sp
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("btn_close_type")) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cerrar", tint = TextMuted)
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xEB080C13))
                        .border(1.dp, HairlineCool, RoundedCornerShape(10.dp))
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .background(ReactorGold.copy(alpha = 0.1f))
                            .border(1.dp, HairlineGold, RoundedCornerShape(8.dp))
                            .clickable(onClick = onOpenLive)
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                            .testTag("type_live_button")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.GraphicEq,
                                contentDescription = "Modo Live",
                                tint = ReactorGoldBright,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("LIVE", style = MaterialTheme.typography.labelSmall, color = ReactorGoldBright)
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f).padding(vertical = 8.dp)) {
                        if (input.isEmpty()) {
                            Text(
                                "Escribe tu instrucción…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextMuted
                            )
                        }
                        BasicTextField(
                            value = input,
                            onValueChange = { input = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = TextPrimary),
                            cursorBrush = SolidColor(ReactorGoldBright),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = {
                                val t = input.trim()
                                if (t.isNotEmpty()) {
                                    onSend(t)
                                    input = ""
                                }
                            }),
                            modifier = Modifier.fillMaxWidth().testTag("type_input")
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(42.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Brush.linearGradient(listOf(ReactorGoldBright, ReactorGoldDeep)))
                            .clickable {
                                val t = input.trim()
                                if (t.isNotEmpty()) {
                                    onSend(t)
                                    input = ""
                                }
                            }
                            .testTag("type_send_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Enviar",
                            tint = GoldInk,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
