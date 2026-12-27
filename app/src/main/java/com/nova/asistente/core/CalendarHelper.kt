package com.nova.asistente.core

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.nova.asistente.data.AgendaSlot
import com.nova.asistente.data.AgendaSnapshot
import com.nova.asistente.data.ScheduleConflict
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Integración real con el Calendario de Android (CalendarContract):
 * - Lectura detallada de eventos próximos con hora de fin y ubicación.
 * - Detección matemática real de conflictos/solapamientos entre eventos.
 * - Búsqueda del próximo hueco libre para reprogramar o agendar sin choques.
 * - Creación directa de eventos por voz/texto con verificación previa de conflictos.
 */
object CalendarHelper {
    data class CalEvent(
        val id: Long = 0L,
        val title: String,
        val startMillis: Long,
        val endMillis: Long = startMillis + 60 * 60_000L,
        val location: String = ""
    ) {
        fun formattedTime(): String {
            val fmt = SimpleDateFormat("EEE d MMM · h:mm a", Locale("es"))
            return fmt.format(Date(startMillis))
        }

        fun formattedRange(): String {
            val tf = SimpleDateFormat("h:mm a", Locale("es"))
            return "${tf.format(Date(startMillis))} – ${tf.format(Date(endMillis))}"
        }

        fun formattedDay(): String =
            SimpleDateFormat("EEE d MMM", Locale("es")).format(Date(startMillis)).replaceFirstChar { it.uppercase() }
    }

    fun hasReadPerm(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun hasWritePerm(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun upcomingEvents(ctx: Context, daysAhead: Int = 7, limit: Int = 20): List<CalEvent> {
        if (!hasReadPerm(ctx)) return emptyList()
        val now = System.currentTimeMillis() - 15 * 60_000L
        val end = now + daysAhead * 24L * 60L * 60L * 1000L
        val out = mutableListOf<CalEvent>()
        runCatching {
            val projection = arrayOf(
                CalendarContract.Events._ID,
                CalendarContract.Events.TITLE,
                CalendarContract.Events.DTSTART,
                CalendarContract.Events.DTEND,
                CalendarContract.Events.EVENT_LOCATION,
                CalendarContract.Events.ALL_DAY
            )
            val sel = "${CalendarContract.Events.DTSTART} >= ? AND ${CalendarContract.Events.DTSTART} <= ? AND ${CalendarContract.Events.DELETED} = 0"
            val args = arrayOf(now.toString(), end.toString())
            ctx.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                projection,
                sel,
                args,
                "${CalendarContract.Events.DTSTART} ASC"
            )?.use { c ->
                while (c.moveToNext() && out.size < limit) {
                    val id = c.getLong(0)
                    val title = c.getString(1)?.trim().orEmpty()
                    val start = c.getLong(2)
                    val rawEnd = c.getLong(3)
                    val loc = c.getString(4)?.trim().orEmpty()
                    val allDay = c.getInt(5) == 1
                    // Omitir eventos de día completo para el detector de choques por hora, o asignar 1h si rawEnd inválido
                    val safeEnd = if (rawEnd > start && !allDay) rawEnd else if (allDay) start else start + 60 * 60_000L
                    if (title.isNotBlank()) out.add(CalEvent(id, title, start, safeEnd, loc))
                }
            }
        }
        return out
    }

    /** Construye el snapshot 3D completo de agenda con detección real de conflictos y próximo hueco libre. */
    fun buildAgendaSnapshot(ctx: Context, daysAhead: Int = 7): AgendaSnapshot {
        val events = upcomingEvents(ctx, daysAhead = daysAhead, limit = 18)
        val conflicts = mutableListOf<ScheduleConflict>()
        val conflictingIds = mutableSetOf<Int>()

        for (i in events.indices) {
            val a = events[i]
            if (a.endMillis <= a.startMillis) continue
            for (j in i + 1 until events.size) {
                val b = events[j]
                if (b.endMillis <= b.startMillis) continue
                // Como están ordenados por inicio, si b empieza después de que termina a, podemos cortar
                if (b.startMillis >= a.endMillis) break
                val overlapStart = maxOf(a.startMillis, b.startMillis)
                val overlapEnd = minOf(a.endMillis, b.endMillis)
                val overlapMin = ((overlapEnd - overlapStart) / 60_000L).toInt()
                if (overlapMin > 0) {
                    conflictingIds.add(i)
                    conflictingIds.add(j)
                    conflicts.add(ScheduleConflict(a.title, b.title, overlapMin, a.formattedDay()))
                }
            }
        }

        val slots = events.mapIndexed { idx, ev ->
            AgendaSlot(
                title = ev.title,
                dayLabel = ev.formattedDay(),
                timeRange = if (ev.endMillis > ev.startMillis) ev.formattedRange() else "Todo el día",
                location = ev.location,
                startMillis = ev.startMillis,
                endMillis = ev.endMillis,
                isConflict = idx in conflictingIds
            )
        }

        val freeStart = findNextFreeSlot(events, durationMinutes = 60)
        val freeLabel = SimpleDateFormat("EEE d MMM · h:mm a", Locale("es")).format(Date(freeStart))
        return AgendaSnapshot(
            slots = slots,
            conflicts = conflicts,
            nextFreeSlotMillis = freeStart,
            nextFreeSlotLabel = freeLabel
        )
    }

    /** Verifica si un evento propuesto choca con algún evento existente del calendario. */
    fun findConflictsForProposed(ctx: Context, startMillis: Long, endMillis: Long): List<CalEvent> {
        val events = upcomingEvents(ctx, daysAhead = 30, limit = 60)
        return events.filter { ev ->
            ev.endMillis > ev.startMillis && startMillis < ev.endMillis && endMillis > ev.startMillis
        }
    }

    /** Encuentra el próximo bloque libre de `durationMinutes` dentro de horario diurno (08:00 - 21:00). */
    fun findNextFreeSlot(existing: List<CalEvent>, durationMinutes: Int = 60): Long {
        val durMs = durationMinutes * 60_000L
        val cal = Calendar.getInstance().apply {
            val min = get(Calendar.MINUTE)
            val roundUp = if (min <= 30) 30 else 60
            set(Calendar.MINUTE, roundUp % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (roundUp == 60) add(Calendar.HOUR_OF_DAY, 1)
            if (get(Calendar.HOUR_OF_DAY) < 8) set(Calendar.HOUR_OF_DAY, 8)
            if (get(Calendar.HOUR_OF_DAY) >= 21) {
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, 8)
                set(Calendar.MINUTE, 0)
            }
        }

        repeat(48) {
            val start = cal.timeInMillis
            val end = start + durMs
            val busy = existing.any { ev ->
                ev.endMillis > ev.startMillis && start < ev.endMillis && end > ev.startMillis
            }
            if (!busy && cal.get(Calendar.HOUR_OF_DAY) in 8..20) {
                return start
            }
            cal.add(Calendar.MINUTE, 30)
            if (cal.get(Calendar.HOUR_OF_DAY) >= 21) {
                cal.add(Calendar.DAY_OF_YEAR, 1)
                cal.set(Calendar.HOUR_OF_DAY, 8)
                cal.set(Calendar.MINUTE, 0)
            }
        }
        return System.currentTimeMillis() + 2 * 60 * 60_000L
    }

    fun addEvent(ctx: Context, title: String, startMillis: Long, durationMinutes: Int = 60): Pair<Boolean, String> {
        if (hasWritePerm(ctx)) {
            val calId = primaryCalendarId(ctx)
            if (calId != null) {
                val values = ContentValues().apply {
                    put(CalendarContract.Events.DTSTART, startMillis)
                    put(CalendarContract.Events.DTEND, startMillis + durationMinutes * 60_000L)
                    put(CalendarContract.Events.TITLE, title)
                    put(CalendarContract.Events.CALENDAR_ID, calId)
                    put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
                }
                val uri = runCatching {
                    ctx.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
                }.getOrNull()
                if (uri != null) {
                    val whenStr = SimpleDateFormat("EEE d MMM 'a las' h:mm a", Locale("es")).format(Date(startMillis))
                    return true to "Evento «$title» guardado para el $whenStr."
                }
            }
        }
        // Respaldo: abrir el creador nativo del calendario prellenado
        val opened = runCatching {
            val i = Intent(Intent.ACTION_INSERT).apply {
                data = CalendarContract.Events.CONTENT_URI
                putExtra(CalendarContract.Events.TITLE, title)
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, startMillis + durationMinutes * 60_000L)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(i)
            true
        }.getOrDefault(false)
        return if (opened) {
            true to "Abrí tu calendario con «$title» listo para confirmar."
        } else {
            false to "No pude abrir tu calendario. Concede permiso de Calendario en Ajustes."
        }
    }

    fun openCalendarApp(ctx: Context): Boolean = runCatching {
        val i = Intent(Intent.ACTION_VIEW).apply {
            data = android.net.Uri.parse("content://com.android.calendar/time/${System.currentTimeMillis()}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(i)
        true
    }.getOrDefault(false)

    private fun primaryCalendarId(ctx: Context): Long? {
        return runCatching {
            ctx.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                arrayOf(CalendarContract.Calendars._ID),
                "${CalendarContract.Calendars.VISIBLE} = 1",
                null,
                "${CalendarContract.Calendars.IS_PRIMARY} DESC"
            )?.use { c ->
                if (c.moveToFirst()) c.getLong(0) else null
            }
        }.getOrNull()
    }
}
