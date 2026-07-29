package com.smsreader.telegram

import android.content.Context
import java.text.SimpleDateFormat
import java.util.*

object SessionManager {
    private const val PREFS = "sms_bot_prefs"
    private const val KEY_CURRENT_USER = "current_user_id"
    private const val KEY_LAST_LOGIN_DATE = "last_login_date"


    fun getCurrentUser(context: Context): String? {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_CURRENT_USER, null)
    }

    fun saveLogin(context: Context, userId: String) {
        val today = SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date())
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_CURRENT_USER, userId)
            .putString(KEY_LAST_LOGIN_DATE, today)
            .apply()
    }

    fun logout(context: Context) {
        val userId = getCurrentUser(context)
        if (userId != null) {
            FirebaseManager.clearForceLogout(userId)
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(KEY_CURRENT_USER)
            .remove(KEY_LAST_LOGIN_DATE)
            .apply()
    }

    fun needsMidnightLogout(context: Context): Boolean {
        val lastLoginDate = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LAST_LOGIN_DATE, null) ?: return true
        val today = SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date())
        return lastLoginDate != today
    }

    fun checkAndAutoLogout(context: Context): Boolean {
        if (needsMidnightLogout(context)) {
            logout(context)
            return true
        }
        return false
    }

    fun isAdmin(context: Context, userId: String): Boolean {
        return userId.equals("admin", ignoreCase = true)
    }
}
