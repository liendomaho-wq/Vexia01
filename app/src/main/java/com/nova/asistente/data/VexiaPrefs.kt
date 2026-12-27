package com.nova.asistente.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** Almacén persistente de preferencias, memoria e historial de Vexia. */
object VexiaPrefs {
    private const val FILE = "vexia_prefs"

    private fun sp(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun get(context: Context, key: String, def: String = ""): String =
        runCatching { sp(context).getString(key, def) ?: def }.getOrDefault(def)

    fun set(context: Context, key: String, value: String) {
        runCatching { sp(context).edit().putString(key, value).apply() }
    }

    fun getBool(context: Context, key: String, def: Boolean = false): Boolean =
        runCatching { sp(context).getBoolean(key, def) }.getOrDefault(def)

    fun setBool(context: Context, key: String, value: Boolean) {
        runCatching { sp(context).edit().putBoolean(key, value).apply() }
    }

    fun getFloat(context: Context, key: String, def: Float): Float =
        runCatching { get(context, key, def.toString()).toFloat() }.getOrDefault(def)

    fun assistantName(context: Context): String = get(context, "assistant_name", "Vexia").ifBlank { "Vexia" }
    fun setAssistantName(context: Context, name: String) = set(context, "assistant_name", name.trim().ifBlank { "Vexia" })

    fun llmEndpoint(context: Context): String = get(context, "llm_endpoint", "").trim()
    fun llmKey(context: Context): String = get(context, "llm_key", "").trim()
    fun llmModel(context: Context): String = get(context, "llm_model", "").trim()
    fun modelPath(context: Context): String = get(context, "model_path", "").trim()

    fun voiceId(context: Context): String = get(context, "voice_id", "")
    fun voiceRate(context: Context): Float = getFloat(context, "voice_rate", 1.0f).coerceIn(0.7f, 1.35f)
    fun voicePitch(context: Context): Float = getFloat(context, "voice_pitch", 1.06f).coerceIn(0.8f, 1.4f)

    fun uiSounds(context: Context): Boolean = getBool(context, "ui_sounds", true)
    fun liveContinuous(context: Context): Boolean = getBool(context, "live_continuous", true)
    fun onlineAiEnabled(context: Context): Boolean = getBool(context, "online_ai", true)
    fun floatOrb(context: Context): Boolean = getBool(context, "float_orb", false)
    fun guardian(context: Context): Boolean = getBool(context, "guardian", false)
    fun handsFree(context: Context): Boolean = getBool(context, "hands_free", false)
    fun widgetPrompted(context: Context): Boolean = getBool(context, "widget_prompted", false)
    fun biometricEnabled(context: Context): Boolean = getBool(context, "biometric_enabled", false)
    fun autoReadHeadset(context: Context): Boolean = getBool(context, "auto_read_headset", false)

    fun loadHistory(context: Context): List<ChatMessage> {
        val raw = get(context, "history_json", "[]")
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val text = o.optString("text", "")
                    if (text.isBlank()) continue
                    add(
                        ChatMessage(
                            id = o.optLong("id", System.currentTimeMillis() + i),
                            role = o.optString("role", "assistant"),
                            text = text,
                            source = o.optString("source", ""),
                            timestamp = o.optLong("ts", System.currentTimeMillis())
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveHistory(context: Context, items: List<ChatMessage>) {
        val trimmed = items.takeLast(80)
        val arr = JSONArray()
        for (m in trimmed) {
            arr.put(
                JSONObject()
                    .put("id", m.id)
                    .put("role", m.role)
                    .put("text", m.text)
                    .put("source", m.source)
                    .put("ts", m.timestamp)
            )
        }
        set(context, "history_json", arr.toString())
    }

    fun loadMemories(context: Context): List<MemoryItem> {
        val raw = get(context, "memory_json", "[]")
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val elem = arr.get(i)
                    if (elem is JSONObject) {
                        val t = elem.optString("text", "").trim()
                        if (t.isNotEmpty()) {
                            add(
                                MemoryItem(
                                    id = elem.optLong("id", System.currentTimeMillis() + i),
                                    text = t,
                                    createdAt = elem.optLong("ts", System.currentTimeMillis())
                                )
                            )
                        }
                    } else if (elem is String && elem.isNotBlank()) {
                        add(MemoryItem(id = System.currentTimeMillis() + i, text = elem.trim()))
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveMemories(context: Context, items: List<MemoryItem>) {
        val arr = JSONArray()
        for (m in items.takeLast(120)) {
            arr.put(
                JSONObject()
                    .put("id", m.id)
                    .put("text", m.text)
                    .put("ts", m.createdAt)
            )
        }
        set(context, "memory_json", arr.toString())
    }
}
