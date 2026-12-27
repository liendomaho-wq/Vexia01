package com.nova.asistente.system

import android.app.Notification
import android.app.RemoteInput
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.nova.asistente.core.NovaBrain
import com.nova.asistente.data.CommsSummary
import com.nova.asistente.data.NotificationPreview
import java.util.concurrent.ConcurrentHashMap

/**
 * Lector y respondedor real de notificaciones para que Vexia pueda:
 * - Leer avisos y correos recientes (Gmail, Outlook, Yahoo, etc.)
 * - Responder directamente usando el RemoteInput nativo de cada notificación
 */
class NovaNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        isConnected = true
        refreshCache()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        sbn?.let {
            indexNotification(it)
            maybeTriggerHeadsetRead(it)
        }
    }

    private fun maybeTriggerHeadsetRead(sbn: StatusBarNotification) {
        if (!com.nova.asistente.data.VexiaPrefs.autoReadHeadset(this)) return
        val pkg = sbn.packageName.lowercase()
        val isChat = pkg.contains("whatsapp") || pkg.contains("telegram") ||
            pkg.contains("messaging") || pkg.contains("mms") || pkg.contains("sms")
        if (!isChat) return
        if (!com.nova.asistente.core.BluetoothHelper.inspectHeadset(this).connected) return
        val entry = cached[sbn.key] ?: return
        val now = System.currentTimeMillis()
        if (now - lastAutoReadMs < 4_000L) return
        lastAutoReadMs = now
        val line = "Mensaje de ${entry.app}. ${entry.title.ifBlank { "Contacto" }} dice: ${entry.text.take(140)}"
        autoReadCallback?.invoke(line)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        sbn?.key?.let { cached.remove(it) }
    }

    override fun onListenerDisconnected() {
        isConnected = false
        instance = null
        cached.clear()
        super.onListenerDisconnected()
    }

    private fun refreshCache() {
        val arr = runCatching { activeNotifications }.getOrNull() ?: return
        cached.clear()
        arr.forEach { indexNotification(it) }
    }

    private fun indexNotification(sbn: StatusBarNotification) {
        val notif = sbn.notification ?: return
        val extras = notif.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty().trim()
        if (title.isBlank() && text.isBlank()) return

        val replyAction = notif.actions?.firstOrNull { action ->
            action.remoteInputs?.isNotEmpty() == true && action.actionIntent != null
        }
        val remoteInput = replyAction?.remoteInputs?.firstOrNull()
        val appLabel = friendlyAppName(sbn.packageName)

        cached[sbn.key] = CachedEntry(
            key = sbn.key,
            packageName = sbn.packageName,
            app = appLabel,
            title = title,
            text = text,
            postTime = sbn.postTime,
            replyAction = replyAction,
            remoteInput = remoteInput
        )
    }

    private data class CachedEntry(
        val key: String,
        val packageName: String,
        val app: String,
        val title: String,
        val text: String,
        val postTime: Long,
        val replyAction: Notification.Action?,
        val remoteInput: RemoteInput?
    )

    companion object {
        @Volatile
        var isConnected: Boolean = false
            private set

        @Volatile
        private var instance: NovaNotificationListener? = null

        @Volatile
        var autoReadCallback: ((String) -> Unit)? = null

        @Volatile
        private var lastAutoReadMs: Long = 0L

        private val cached = ConcurrentHashMap<String, CachedEntry>()

        private val EMAIL_PACKAGES = setOf(
            "com.google.android.gm",
            "com.microsoft.office.outlook",
            "com.yahoo.mobile.client.android.mail",
            "com.android.email",
            "ch.protonmail.android",
            "me.bluemail.mail",
            "com.fsck.k9"
        )

        private fun friendlyAppName(pkg: String): String = when {
            pkg == "com.google.android.gm" -> "Gmail"
            pkg == "com.microsoft.office.outlook" -> "Outlook"
            pkg.contains("whatsapp", true) -> "WhatsApp"
            pkg.contains("telegram", true) -> "Telegram"
            pkg.contains("instagram", true) -> "Instagram"
            pkg.contains("messaging", true) || pkg.contains("mms", true) -> "Mensajes"
            else -> pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
        }

        fun recentNotifications(limit: Int = 12): List<NotificationPreview> {
            val svc = instance ?: return emptyList()
            runCatching { svc.refreshCache() }
            return cached.values
                .sortedByDescending { it.postTime }
                .take(limit)
                .map {
                    NotificationPreview(
                        app = it.app,
                        title = it.title,
                        text = it.text,
                        time = it.postTime,
                        canReply = it.replyAction != null && it.remoteInput != null,
                        isEmail = it.packageName in EMAIL_PACKAGES || it.packageName.contains("mail", true)
                    )
                }
        }

        fun unreadEmails(limit: Int = 10): List<NotificationPreview> {
            val svc = instance ?: return emptyList()
            runCatching { svc.refreshCache() }
            return cached.values
                .filter { it.packageName in EMAIL_PACKAGES || it.packageName.contains("mail", true) }
                .sortedByDescending { it.postTime }
                .take(limit)
                .map {
                    NotificationPreview(
                        app = it.app,
                        title = it.title,
                        text = it.text,
                        time = it.postTime,
                        canReply = it.replyAction != null && it.remoteInput != null,
                        isEmail = true
                    )
                }
        }

        /** Clasificación real de mensajes (WhatsApp, Telegram, SMS, Correo) y llamadas perdidas vía NotificationListener. */
        fun messageBreakdown(): CommsSummary {
            val svc = instance ?: return CommsSummary(connected = false)
            runCatching { svc.refreshCache() }
            var wa = 0
            var tg = 0
            var sms = 0
            var mail = 0
            var missed = 0
            var other = 0
            val missedDetails = mutableListOf<String>()
            val samples = mutableListOf<Pair<String, String>>()

            val sorted = cached.values.sortedByDescending { it.postTime }
            for (entry in sorted) {
                val pkg = entry.packageName.lowercase()
                val textAll = "${entry.title} ${entry.text}".lowercase()
                val isMissedCall = textAll.contains("llamada perdida") ||
                    textAll.contains("missed call") ||
                    textAll.contains("llamadas perdidas") ||
                    (pkg.contains("dialer") || pkg.contains("telecom") || pkg.contains("incallui")) && textAll.contains("perdida")

                when {
                    isMissedCall -> {
                        missed++
                        missedDetails.add("${entry.title.ifBlank { entry.app }}: ${entry.text.take(60)}")
                    }
                    pkg.contains("whatsapp") -> {
                        wa++
                        if (samples.size < 6) samples.add("WhatsApp · ${entry.title}" to entry.text.take(70))
                    }
                    pkg.contains("telegram") -> {
                        tg++
                        if (samples.size < 6) samples.add("Telegram · ${entry.title}" to entry.text.take(70))
                    }
                    pkg.contains("messaging") || pkg.contains("mms") || pkg.contains("sms") -> {
                        sms++
                        if (samples.size < 6) samples.add("SMS · ${entry.title}" to entry.text.take(70))
                    }
                    entry.packageName in EMAIL_PACKAGES || pkg.contains("mail") -> {
                        mail++
                        if (samples.size < 6) samples.add("${entry.app} · ${entry.title}" to entry.text.take(70))
                    }
                    else -> other++
                }
            }
            return CommsSummary(
                connected = true,
                whatsapp = wa,
                telegram = tg,
                sms = sms,
                emails = mail,
                missedCalls = missed,
                other = other,
                missedCallDetails = missedDetails.take(4),
                messageSamples = samples
            )
        }

        /**
         * Envía una respuesta real usando el RemoteInput de la notificación coincidente.
         * Si [target] es vacío o "ultimo", responde al aviso respondible más reciente.
         */
        fun replyTo(target: String, message: String): Pair<Boolean, String> {
            val svc = instance ?: return false to "Activa el acceso a notificaciones en Ajustes para poder responder."
            if (message.isBlank()) return false to "Dime qué mensaje quieres enviar."
            runCatching { svc.refreshCache() }

            val normTarget = NovaBrain.norm(target)
            val replyable = cached.values
                .filter { it.replyAction != null && it.remoteInput != null }
                .sortedByDescending { it.postTime }

            if (replyable.isEmpty()) {
                return false to "No hay ninguna notificación activa que permita responder ahora mismo."
            }

            val chosen = if (normTarget.isBlank() || normTarget in listOf("ultimo", "ultima", "el ultimo", "la ultima", "mensaje")) {
                replyable.first()
            } else {
                replyable.firstOrNull {
                    NovaBrain.norm(it.title).contains(normTarget) ||
                        NovaBrain.norm(it.app).contains(normTarget)
                } ?: return false to "No encontré una notificación de «$target» con opción de respuesta."
            }

            return runCatching {
                val action = chosen.replyAction!!
                val ri = chosen.remoteInput!!
                val fill = Intent()
                val bundle = Bundle().apply { putCharSequence(ri.resultKey, message) }
                RemoteInput.addResultsToIntent(arrayOf(ri), fill, bundle)
                action.actionIntent.send(svc, 0, fill)
                true to "Listo, le respondí a ${chosen.title.ifBlank { chosen.app }}: «$message»."
            }.getOrElse {
                false to "No pude enviar la respuesta a ${chosen.title.ifBlank { chosen.app }}."
            }
        }

        fun clearAll(): Boolean {
            val svc = instance ?: return false
            return runCatching {
                svc.cancelAllNotifications()
                cached.clear()
                true
            }.getOrDefault(false)
        }
    }
}
