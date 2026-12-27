package com.nova.asistente.system

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import com.nova.asistente.MainActivity
import com.nova.asistente.R
import com.nova.asistente.data.VexiaPrefs
import kotlin.math.abs

/** Burbuja flotante del orbe de Vexia sobre otras aplicaciones. */
class FloatingOrbService : Service() {
    private var wm: WindowManager? = null
    private var orbView: View? = null

    @SuppressLint("ClickableViewAccessibility")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundSilent()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (orbView != null) return START_STICKY
        wm = getSystemService(WindowManager::class.java)
        val density = resources.displayMetrics.density
        val sizePx = (58 * density).toInt()
        val view = ImageView(this).apply {
            setImageResource(R.drawable.nova_logo)
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#0A1220"))
                setStroke((2 * density).toInt(), Color.parseColor("#F0B24A"))
            }
            clipToOutline = true
            elevation = 16f
            contentDescription = "Abrir ${VexiaPrefs.assistantName(this@FloatingOrbService)}"
        }
        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (24 * density).toInt()
            y = (220 * density).toInt()
        }
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        view.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX
                    downY = ev.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (ev.rawX - downX).toInt()
                    val dy = (ev.rawY - downY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) moved = true
                    params.x = startX + dx
                    params.y = startY + dy
                    runCatching { wm?.updateViewLayout(view, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        val open = Intent(this, MainActivity::class.java).apply {
                            action = Intent.ACTION_ASSIST
                            putExtra("vexia_listen", true)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        runCatching { startActivity(open) }
                    }
                    true
                }
                else -> false
            }
        }
        runCatching {
            wm?.addView(view, params)
            orbView = view
        }.onFailure {
            stopSelf()
        }
        return START_STICKY
    }

    private fun startForegroundSilent() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Burbuja flotante", NotificationManager.IMPORTANCE_MIN)
            )
        }
        val notif = Notification.Builder(this, CHANNEL)
            .setContentTitle("${VexiaPrefs.assistantName(this)} · Burbuja activa")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .build()
        runCatching { startForeground(NOTIF_ID, notif) }
    }

    override fun onDestroy() {
        orbView?.let { runCatching { wm?.removeView(it) } }
        orbView = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL = "vexia_orb"
        private const val NOTIF_ID = 4042
    }
}
