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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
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
import com.nova.asistente.data.AskCardRequest
import com.nova.asistente.ui.components.HudPanel
import com.nova.asistente.ui.theme.ArcCyan
import com.nova.asistente.ui.theme.ArcIce
import com.nova.asistente.ui.theme.GoldInk
import com.nova.asistente.ui.theme.HairlineCool
import com.nova.asistente.ui.theme.ReactorGold
import com.nova.asistente.ui.theme.ReactorGoldBright
import com.nova.asistente.ui.theme.ReactorGoldDeep
import com.nova.asistente.ui.theme.SignalMintBright
import com.nova.asistente.ui.theme.TextMuted
import com.nova.asistente.ui.theme.TextPrimary
import com.nova.asistente.ui.theme.TextSecondary

/**
 * Tarjeta de solicitud de permiso propia de Vexia al estilo MARK · HUD.
 * Para permisos protegidos de Android 13+ («Ajustes restringidos»: Accesibilidad y Notificaciones),
 * muestra el procedimiento oficial de 2 pasos con botones directos para desbloquearlo legítimamente.
 */
@Composable
fun AskPermissionCard(
    request: AskCardRequest,
    onAllow: () -> Unit,
    onDismiss: () -> Unit,
    onOpenAppInfo: () -> Unit = {}
) {
    val isRestricted = request.permKey == "accessibility" || request.permKey == "notifAccess"

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x9E030509))
            .clickable(onClick = onDismiss)
            .navigationBarsPadding(),
        contentAlignment = Alignment.BottomCenter
    ) {
        HudPanel(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 16.dp)
                .clickable(enabled = false) {},
            cut = 18.dp,
            borderColor = if (isRestricted) ArcCyan.copy(alpha = 0.58f) else ReactorGold.copy(alpha = 0.5f)
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(Brush.radialGradient(listOf(Color.White, ArcCyan)))
                    )
                    Spacer(modifier = Modifier.width(9.dp))
                    Text(
                        text = if (isRestricted) "DESBLOQUEO OFICIAL ANDROID 13+" else "SOLICITUD DE ACCESO",
                        style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Monospace),
                        color = if (isRestricted) ArcIce else ReactorGold.copy(alpha = 0.88f),
                        letterSpacing = 2.0.sp
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(request.title, style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
                Spacer(modifier = Modifier.height(6.dp))
                Text(request.explanation, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)

                if (isRestricted) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0x88060E1B))
                            .border(1.dp, ArcCyan.copy(alpha = 0.3f), RoundedCornerShape(10.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Si Android muestra «Ajuste restringido por seguridad», no es un error de Vexia — es el candado de apps instaladas fuera de Play Store. Desbloquéalo en 10 segundos:",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                        StepLine("1", "Toca «1. INFO APP» → pulsa los 3 puntos (⋮) arriba a la derecha → «Permitir ajustes restringidos».", ArcIce)
                        StepLine("2", "Regresa y toca «2. ACTIVAR» → elige «Vexia» y enciende el interruptor.", SignalMintBright)
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0x2238BDF8))
                                .border(1.dp, ArcCyan.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                                .clickable(onClick = onOpenAppInfo)
                                .padding(vertical = 12.dp, horizontal = 8.dp)
                                .testTag("btn_perm_app_info"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "1. INFO APP",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace),
                                color = ArcIce
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Brush.linearGradient(listOf(ReactorGoldBright, ReactorGoldDeep)))
                                .clickable(onClick = onAllow)
                                .padding(vertical = 12.dp, horizontal = 8.dp)
                                .testTag("btn_perm_activate_restricted"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "2. ACTIVAR",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace),
                                color = GoldInk
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clickable(onClick = onDismiss)
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("USAR SIN ESTE PERMISO", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    }
                } else {
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0x1478AADC))
                                .border(1.dp, HairlineCool, RoundedCornerShape(10.dp))
                                .clickable(onClick = onDismiss)
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("AHORA NO", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Brush.linearGradient(listOf(ReactorGoldBright, ReactorGoldDeep)))
                                .clickable(onClick = onAllow)
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("PERMITIR", style = MaterialTheme.typography.labelLarge, color = GoldInk)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepLine(num: String, text: String, color: Color) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(color.copy(alpha = 0.2f))
                .border(1.dp, color.copy(alpha = 0.6f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = num,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace),
                color = color
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = TextPrimary,
            modifier = Modifier.weight(1f)
        )
    }
}
