package com.smsreader.telegram

import android.content.Context
import android.content.SharedPreferences
import java.text.SimpleDateFormat
import java.util.*

object DebugLog {
    private const val PREFS = "sms_bot_prefs"
    private const val KEY = "debug_logs"
    private const val SEP = "|||"
    private const val MAX = 30

    fun add(context: Context, message: String) {
        val prefs: SharedPreferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY, "") ?: ""

        val sdf = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        val entry = "[${sdf.format(Date())}] $message"

        val logs = if (existing.isEmpty()) mutableListOf()
        else existing.split(SEP).toMutableList()

        logs.add(entry)
        while (logs.size > MAX) logs.removeAt(0)

        prefs.edit().putString(KEY, logs.joinToString(SEP)).apply()
    }

    fun get(context: Context): String {
        val prefs: SharedPreferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY, "") ?: ""
        if (raw.isEmpty()) return "No logs yet..."
        return raw.split(SEP).joinToString("\n")
    }

    fun clear(context: Context) {
        val prefs: SharedPreferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY, "").apply()
    }
}
