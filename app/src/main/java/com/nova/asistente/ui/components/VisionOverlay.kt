package com.nova.asistente.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RemoveRedEye
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nova.asistente.ui.theme.ArcCyan
import com.nova.asistente.ui.theme.GoldInk
import com.nova.asistente.ui.theme.HairlineCool
import com.nova.asistente.ui.theme.HairlineGold
import com.nova.asistente.ui.theme.ReactorGold
import com.nova.asistente.ui.theme.ReactorGoldBright
import com.nova.asistente.ui.theme.SignalMintBright
import com.nova.asistente.ui.theme.TextPrimary
import com.nova.asistente.ui.theme.TextSecondary

/**
 * Visor en vivo de Cámara con retícula holográfica estilo Jarvis.
 * Permite que Vexia vea a través de la cámara y responda con voz humana exactamente lo que ve.
 */
@Composable
fun VisionOverlay(
    status: String,
    caption: String,
    busy: Boolean,
    autoCaptureSignal: Int = 0,
    onCapture: (Bitmap) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }

    val inf = rememberInfiniteTransition(label = "vision_hud")
    val scanY by inf.animateFloat(
        initialValue = 0.18f,
        targetValue = 0.82f,
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Reverse),
        label = "scan_y"
    )
    val rot by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(14000, easing = LinearEasing)),
        label = "reticle_rot"
    )

    fun triggerCapture() {
        val cap = imageCapture ?: return
        val executor = ContextCompat.getMainExecutor(context)
        cap.takePicture(
            executor,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val bmp = runCatching { imageProxyToBitmap(image) }.getOrNull()
                    image.close()
                    if (bmp != null) onCapture(bmp)
                }

                override fun onError(exception: ImageCaptureException) {
                    Log.e("VisionOverlay", "Capture failed", exception)
                }
            }
        )
    }

    LaunchedEffect(lensFacing, previewView) {
        val pv = previewView ?: return@LaunchedEffect
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            runCatching {
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = pv.surfaceProvider
                }
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()
                val selector = CameraSelector.Builder()
                    .requireLensFacing(lensFacing)
                    .build()
                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, selector, preview, capture)
                imageCapture = capture
            }.onFailure {
                Log.e("VisionOverlay", "CameraX bind error", it)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    LaunchedEffect(autoCaptureSignal) {
        if (autoCaptureSignal > 0 && imageCapture != null && !busy) {
            triggerCapture()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                ProcessCameraProvider.getInstance(context).get().unbindAll()
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("vision_overlay")
    ) {
        AndroidView(
            factory = { ctx ->
                PreviewView(ctx).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    previewView = this
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Capa holográfica de escaneo tipo Jarvis
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h / 2f
            val r = size.minDimension * 0.28f

            // Oscurecimiento sutil perimetral
            drawRect(color = Color(0x38040810))

            // Línea de escaneo vertical
            val ly = h * scanY
            drawLine(
                color = (if (busy) ReactorGoldBright else ArcCyan).copy(alpha = 0.45f),
                start = Offset(w * 0.10f, ly),
                end = Offset(w * 0.90f, ly),
                strokeWidth = 2.dp.toPx()
            )

            // Retícula circular central giratoria
            val arcTL = Offset(cx - r, cy - r)
            val arcSize = androidx.compose.ui.geometry.Size(r * 2, r * 2)
            for (i in 0 until 4) {
                drawArc(
                    color = (if (busy) ReactorGoldBright else ArcCyan).copy(alpha = 0.72f),
                    startAngle = rot + i * 90f,
                    sweepAngle = 42f,
                    useCenter = false,
                    topLeft = arcTL,
                    size = arcSize,
                    style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Corchetes de esquina
            val padX = w * 0.10f
            val padY = h * 0.18f
            val corner = 26.dp.toPx()
            val bracketCol = ReactorGold.copy(alpha = 0.75f)
            val stroke = 2.4.dp.toPx()
            // Top-left
            drawLine(bracketCol, Offset(padX, padY), Offset(padX + corner, padY), stroke)
            drawLine(bracketCol, Offset(padX, padY), Offset(padX, padY + corner), stroke)
            // Top-right
            drawLine(bracketCol, Offset(w - padX, padY), Offset(w - padX - corner, padY), stroke)
            drawLine(bracketCol, Offset(w - padX, padY), Offset(w - padX, padY + corner), stroke)
            // Bottom-left
            drawLine(bracketCol, Offset(padX, h - padY), Offset(padX + corner, h - padY), stroke)
            drawLine(bracketCol, Offset(padX, h - padY), Offset(padX, h - padY - corner), stroke)
            // Bottom-right
            drawLine(bracketCol, Offset(w - padX, h - padY), Offset(w - padX - corner, h - padY), stroke)
            drawLine(bracketCol, Offset(w - padX, h - padY), Offset(w - padX, h - padY - corner), stroke)
        }

        // Barra superior
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color(0xB8060B14))
                    .border(1.dp, HairlineCool, RoundedCornerShape(99.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (busy) ReactorGoldBright else SignalMintBright)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (busy) "ANALIZANDO…" else "VISIÓN EN VIVO",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextPrimary,
                    letterSpacing = 1.8.sp
                )
            }
            Row {
                IconButton(
                    onClick = {
                        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                            CameraSelector.LENS_FACING_FRONT
                        } else {
                            CameraSelector.LENS_FACING_BACK
                        }
                    },
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0xB8060B14))
                        .testTag("btn_vision_switch")
                ) {
                    Icon(Icons.Rounded.Cameraswitch, contentDescription = "Cambiar cámara", tint = TextPrimary)
                }
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0xB8060B14))
                        .testTag("btn_vision_close")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cerrar visión", tint = TextPrimary)
                }
            }
        }

        // Subtítulo inferior + botón ¿Qué ves?
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (caption.isNotBlank() || status.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(ChamferShape(14.dp))
                        .background(Color(0xCC060A12))
                        .border(1.dp, if (caption.isNotBlank()) HairlineGold else HairlineCool, ChamferShape(14.dp))
                        .padding(14.dp)
                ) {
                    Text(
                        text = caption.ifBlank { status },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (caption.isNotBlank()) TextPrimary else TextSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
            }

            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(ChamferShape(14.dp))
                    .background(if (busy) Color(0xCC1E293B) else ReactorGold)
                    .border(1.dp, Color(0x99FFD79A), ChamferShape(14.dp))
                    .clickable(enabled = !busy) { triggerCapture() }
                    .padding(horizontal = 28.dp, vertical = 14.dp)
                    .testTag("btn_vision_capture"),
                contentAlignment = Alignment.Center
            ) {
                if (busy) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = ReactorGoldBright,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "OBSERVANDO…",
                            style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 2.sp),
                            color = ReactorGoldBright
                        )
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.RemoveRedEye, contentDescription = "¿Qué ves?", tint = GoldInk, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "¿QUÉ VES?",
                            style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 2.2.sp, fontWeight = FontWeight.Bold),
                            color = GoldInk
                        )
                    }
                }
            }
        }
    }
}

private fun imageProxyToBitmap(image: ImageProxy): Bitmap {
    val buffer = image.planes[0].buffer
    val bytes = ByteArray(buffer.remaining())
    buffer.get(bytes)
    val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        ?: error("No se pudo decodificar la imagen de cámara")
    val rotation = image.imageInfo.rotationDegrees.toFloat()
    if (rotation == 0f) return raw
    val m = Matrix().apply { postRotate(rotation) }
    return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
}
