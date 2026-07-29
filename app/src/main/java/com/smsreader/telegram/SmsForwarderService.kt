package com.smsreader.telegram

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class SmsForwarderService : Service() {

    companion object {
        const val TAG = "SmsForwarderService"
        const val CHANNEL_ID = "sms_forwarder_channel"
        const val NOTIFICATION_ID = 2001
    }

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "SMS Forwarder", NotificationManager.IMPORTANCE_LOW
            ).apply { description = "SMS to Telegram forwarding" }
            getSystemService(NotificationManager::class.java)!!.createNotificationChannel(channel)
        }
        Log.d(TAG, "Service created")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d(TAG, "onStartCommand called")

        // START_FOREGROUND: show notification immediately
        try {
            startForeground(NOTIFICATION_ID, makeNotification("Waiting for SMS..."))
        } catch (e: Exception) {
            Log.e(TAG, "startForeground failed", e)
        }

        intent?.let {
            val sender = it.getStringExtra(SmsReceiver.EXTRA_SENDER) ?: "Unknown"
            val message = it.getStringExtra(SmsReceiver.EXTRA_MESSAGE) ?: ""
            val isTest = it.getBooleanExtra("is_test", false)

            DebugLog.add(this, "📤 Forwarding: $sender — ${message.take(25)}...")
            updateNotification("📤 Sending to Telegram... ($sender)")

            val prefs = getSharedPreferences("sms_bot_prefs", Context.MODE_PRIVATE)
            val botToken = prefs.getString("bot_token", "") ?: ""
            val chatId = prefs.getString("chat_id", "") ?: ""

            if (botToken.isBlank() || chatId.isBlank()) {
                DebugLog.add(this, "❌ Config missing — Token/Chat ID set nahi hai")
                updateNotification("❌ Set Token & Chat ID in app")
                stopSelf()
                return START_NOT_STICKY
            }

            // Plain text — no Markdown to avoid parse errors
            val text = "📩 New SMS\n\n📱 From: $sender\n\n💬 Message:\n$message"

            Thread {
                try {
                    val url = URL("https://api.telegram.org/bot$botToken/sendMessage")
                    val conn = url.openConnection() as HttpURLConnection
                    conn.requestMethod = "POST"
                    conn.doOutput = true
                    conn.connectTimeout = 15000
                    conn.readTimeout = 15000
                    conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")

                    val params = "chat_id=$chatId&text=${URLEncoder.encode(text, "UTF-8")}"
                    conn.outputStream.use { it.write(params.toByteArray()) }

                    val code = conn.responseCode
                    val body = if (code in 200..299)
                        conn.inputStream.bufferedReader().readText()
                    else
                        conn.errorStream?.bufferedReader()?.readText() ?: "no body"
                    conn.disconnect()

                    Log.d(TAG, "API [$code]: ${body.take(100)}")

                    if (code == 200) {
                        DebugLog.add(this, "✅ OK → Telegram! $sender")
                        updateNotification("✅ Sent: $sender — ${message.take(25)}...")
                    } else {
                        val err = "❌ API $code: ${body.take(50)}"
                        DebugLog.add(this, err)
                        updateNotification(err.take(80))
                        Log.e(TAG, err)
                    }
                } catch (e: Exception) {
                    val err = "❌ Net: ${e.message?.take(40)}"
                    DebugLog.add(this, err)
                    updateNotification(err.take(80))
                    Log.e(TAG, "API failed", e)
                }
            }.start()
        }

        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun makeNotification(text: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("📩 SMS → Telegram")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(text: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, makeNotification(text))
    }
}
