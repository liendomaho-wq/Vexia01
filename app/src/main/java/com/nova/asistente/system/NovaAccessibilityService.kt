package com.nova.asistente.system

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.nova.asistente.core.NovaBrain

/**
 * Servicio de accesibilidad real de Vexia para leer pantalla, pulsar botones por texto/ID,
 * hacer scroll, escribir en campos enfocados, enviar mensajes de WhatsApp automáticamente
 * y ejecutar gestos globales.
 */
class NovaAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        isRunning = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Si hay un envío automático pendiente en WhatsApp, intentarlo en cuanto cargue la ventana
        val pending = pendingAutoSendPkg
        if (pending != null && event?.packageName?.toString()?.contains("whatsapp", ignoreCase = true) == true) {
            val now = System.currentTimeMillis()
            if (now <= pendingAutoSendUntil) {
                if (tryClickWhatsAppSend()) {
                    pendingAutoSendPkg = null
                    pendingAutoSendCallback?.invoke(true)
                    pendingAutoSendCallback = null
                }
            } else {
                pendingAutoSendPkg = null
                pendingAutoSendCallback?.invoke(false)
                pendingAutoSendCallback = null
            }
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        isRunning = false
        instance = null
        super.onDestroy()
    }

    companion object {
        private val main = Handler(Looper.getMainLooper())

        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        private var instance: NovaAccessibilityService? = null

        @Volatile
        private var pendingAutoSendPkg: String? = null

        @Volatile
        private var pendingAutoSendUntil: Long = 0L

        @Volatile
        private var pendingAutoSendCallback: ((Boolean) -> Unit)? = null

        /** Programa la pulsación automática del botón Enviar al abrirse un chat de WhatsApp. */
        fun armWhatsAppAutoSend(onResult: (Boolean) -> Unit) {
            if (!isRunning) {
                onResult(false)
                return
            }
            pendingAutoSendPkg = "whatsapp"
            pendingAutoSendUntil = System.currentTimeMillis() + 8_500L
            pendingAutoSendCallback = onResult

            // Reintentos escalonados en el hilo principal por si no se dispara un evento extra
            val delays = listOf(1200L, 2100L, 3200L, 4500L, 6200L)
            delays.forEach { delay ->
                main.postDelayed({
                    if (pendingAutoSendPkg == null) return@postDelayed
                    if (tryClickWhatsAppSend()) {
                        pendingAutoSendPkg = null
                        val cb = pendingAutoSendCallback
                        pendingAutoSendCallback = null
                        cb?.invoke(true)
                    } else if (System.currentTimeMillis() > pendingAutoSendUntil) {
                        pendingAutoSendPkg = null
                        val cb = pendingAutoSendCallback
                        pendingAutoSendCallback = null
                        cb?.invoke(false)
                    }
                }, delay)
            }
        }

        private fun tryClickWhatsAppSend(): Boolean {
            val svc = instance ?: return false
            val root = runCatching { svc.rootInActiveWindow }.getOrNull() ?: return false
            val pkg = root.packageName?.toString().orEmpty()
            if (!pkg.contains("whatsapp", ignoreCase = true)) return false

            val viewIds = listOf(
                "com.whatsapp:id/send",
                "com.whatsapp.w4b:id/send"
            )
            for (id in viewIds) {
                val found = runCatching { root.findAccessibilityNodeInfosByViewId(id) }.getOrNull()
                val btn = found?.firstOrNull { it.isClickable || it.parent?.isClickable == true }
                if (btn != null) {
                    val ok = clickNodeOrParent(btn)
                    if (ok) return true
                }
            }

            // Respaldo por contentDescription ("Enviar" / "Send")
            val sendNode = findMatchingExact(root, setOf("enviar", "send"), 0)
            if (sendNode != null && clickNodeOrParent(sendNode)) return true

            // Último respaldo geométrico: botón circular inferior derecho dentro de WhatsApp
            val dm = svc.resources.displayMetrics
            val rect = Rect()
            val candidate = findBottomRightSendCandidate(root, dm.widthPixels, dm.heightPixels, rect, 0)
            return candidate != null && clickNodeOrParent(candidate)
        }

        private fun clickNodeOrParent(node: AccessibilityNodeInfo): Boolean {
            var cursor: AccessibilityNodeInfo? = node
            var hops = 0
            while (cursor != null && hops < 5) {
                if (cursor.isClickable) {
                    if (runCatching { cursor.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)) {
                        return true
                    }
                }
                cursor = cursor.parent
                hops++
            }
            return runCatching { node.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
        }

        private fun findMatchingExact(node: AccessibilityNodeInfo?, targets: Set<String>, depth: Int): AccessibilityNodeInfo? {
            if (node == null || depth > 18) return null
            val desc = NovaBrain.norm(node.contentDescription?.toString().orEmpty())
            val txt = NovaBrain.norm(node.text?.toString().orEmpty())
            if (desc in targets || txt in targets) return node
            for (i in 0 until node.childCount) {
                val found = findMatchingExact(node.getChild(i), targets, depth + 1)
                if (found != null) return found
            }
            return null
        }

        private fun findBottomRightSendCandidate(
            node: AccessibilityNodeInfo?,
            screenW: Int,
            screenH: Int,
            rect: Rect,
            depth: Int
        ): AccessibilityNodeInfo? {
            if (node == null || depth > 18) return null
            if (node.isClickable && node.className?.toString()?.contains("ImageButton", true) == true) {
                node.getBoundsInScreen(rect)
                if (rect.left > screenW * 0.72f && rect.top > screenH * 0.45f) {
                    return node
                }
            }
            for (i in 0 until node.childCount) {
                val found = findBottomRightSendCandidate(node.getChild(i), screenW, screenH, rect, depth + 1)
                if (found != null) return found
            }
            return null
        }

        fun readVisibleText(): String {
            val svc = instance ?: return ""
            val root = runCatching { svc.rootInActiveWindow }.getOrNull() ?: return ""
            val out = mutableListOf<String>()
            collect(root, out, 0)
            return out.distinct().take(32).joinToString(" · ")
        }

        private fun collect(node: AccessibilityNodeInfo?, out: MutableList<String>, depth: Int) {
            if (node == null || depth > 14 || out.size >= 45) return
            if (!node.isPassword) {
                val txt = node.text?.toString()?.trim().orEmpty()
                val desc = node.contentDescription?.toString()?.trim().orEmpty()
                if (txt.length in 2..140) out.add(txt)
                else if (desc.length in 2..100) out.add(desc)
            }
            for (i in 0 until node.childCount) {
                collect(node.getChild(i), out, depth + 1)
            }
        }

        fun clickByText(query: String): Boolean {
            val svc = instance ?: return false
            val root = runCatching { svc.rootInActiveWindow }.getOrNull() ?: return false
            val target = NovaBrain.norm(query)
            if (target.isBlank()) return false

            val node = findMatchingNode(root, target, 0) ?: return false
            return clickNodeOrParent(node)
        }

        private fun findMatchingNode(
            node: AccessibilityNodeInfo?,
            normQuery: String,
            depth: Int
        ): AccessibilityNodeInfo? {
            if (node == null || depth > 16) return null
            val txt = NovaBrain.norm(node.text?.toString().orEmpty())
            val desc = NovaBrain.norm(node.contentDescription?.toString().orEmpty())
            if (txt == normQuery || desc == normQuery ||
                (txt.isNotEmpty() && txt.contains(normQuery)) ||
                (desc.isNotEmpty() && desc.contains(normQuery))
            ) {
                return node
            }
            for (i in 0 until node.childCount) {
                val found = findMatchingNode(node.getChild(i), normQuery, depth + 1)
                if (found != null) return found
            }
            return null
        }

        fun typeIntoFocused(text: String): Boolean {
            val svc = instance ?: return false
            val root = runCatching { svc.rootInActiveWindow }.getOrNull() ?: return false
            val target = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                ?: findEditableNode(root, 0)
                ?: return false
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            return runCatching {
                target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            }.getOrDefault(false)
        }

        private fun findEditableNode(node: AccessibilityNodeInfo?, depth: Int): AccessibilityNodeInfo? {
            if (node == null || depth > 16) return null
            if (node.isEditable) return node
            for (i in 0 until node.childCount) {
                val found = findEditableNode(node.getChild(i), depth + 1)
                if (found != null) return found
            }
            return null
        }

        fun scroll(direction: String): Boolean {
            val svc = instance ?: return false
            val metrics = svc.resources.displayMetrics
            val cx = metrics.widthPixels * 0.5f
            val h = metrics.heightPixels.toFloat()
            val (startY, endY) = when (direction.lowercase()) {
                "up", "arriba" -> h * 0.30f to h * 0.78f
                else -> h * 0.78f to h * 0.28f
            }
            val path = Path().apply {
                moveTo(cx, startY)
                lineTo(cx, endY)
            }
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0L, 320L))
                .build()
            return runCatching { svc.dispatchGesture(gesture, null, null) }.getOrDefault(false)
        }

        fun tapPercent(xPct: Float, yPct: Float): Boolean {
            val svc = instance ?: return false
            val metrics = svc.resources.displayMetrics
            val x = (metrics.widthPixels * xPct.coerceIn(0.02f, 0.98f))
            val y = (metrics.heightPixels * yPct.coerceIn(0.02f, 0.98f))
            val path = Path().apply { moveTo(x, y) }
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0L, 80L))
                .build()
            return runCatching { svc.dispatchGesture(gesture, null, null) }.getOrDefault(false)
        }

        fun globalAction(name: String): Boolean {
            val svc = instance ?: return false
            val action = when (name.lowercase()) {
                "back", "atras" -> GLOBAL_ACTION_BACK
                "home", "inicio" -> GLOBAL_ACTION_HOME
                "recents", "recientes" -> GLOBAL_ACTION_RECENTS
                "notifications", "notificaciones" -> GLOBAL_ACTION_NOTIFICATIONS
                "quicksettings", "rapido" -> GLOBAL_ACTION_QUICK_SETTINGS
                "lock", "bloquear" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) GLOBAL_ACTION_LOCK_SCREEN else return false
                else -> GLOBAL_ACTION_BACK
            }
            return runCatching { svc.performGlobalAction(action) }.getOrDefault(false)
        }
    }
}
