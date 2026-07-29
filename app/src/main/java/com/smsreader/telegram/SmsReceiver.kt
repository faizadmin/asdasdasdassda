package com.smsreader.telegram

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Telephony
import android.telephony.SmsMessage
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class SmsReceiver : BroadcastReceiver() {

    companion object {
        const val TAG = "SmsReceiver"
        const val EXTRA_SENDER = "extra_sender"
        const val EXTRA_MESSAGE = "extra_message"
        const val CHANNEL_ID = "sms_receiver_channel"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS)
            != PackageManager.PERMISSION_GRANTED) return

        val messages: Array<SmsMessage> = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isEmpty()) return

        val sms = messages[0]
        val sender = sms.displayOriginatingAddress ?: "Unknown"
        val messageBody = sms.displayMessageBody ?: ""

        Log.d(TAG, "SMS: $sender — ${messageBody.take(40)}")
        DebugLog.add(context, "📩 NEW SMS: $sender — ${messageBody.take(30)}...")

        // Show notification
        showSmsNotification(context, sender, messageBody)

        // Forward directly (no service needed)
        val pending = goAsync()
        Thread {
            try {
                sendToTelegram(context, sender, messageBody)
            } finally {
                pending.finish()
            }
        }.start()
    }

    private fun sendToTelegram(context: Context, sender: String, message: String) {
        val prefs = context.getSharedPreferences("sms_bot_prefs", Context.MODE_PRIVATE)
        val botToken = prefs.getString("bot_token", "") ?: ""
        val chatId = prefs.getString("chat_id", "") ?: ""

        if (botToken.isBlank() || chatId.isBlank()) {
            DebugLog.add(context, "❌ Config missing — Bot Token/Chat ID set nahi hai")
            return
        }

        val text = "📩 New SMS\n\n📱 From: $sender\n\n💬 Message:\n$message"

        try {
            val url = URL("https://api.telegram.org/bot$botToken/sendMessage")
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 10000
            conn.readTimeout = 10000
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")

            val params = "chat_id=$chatId&text=${URLEncoder.encode(text, "UTF-8")}"
            conn.outputStream.use { it.write(params.toByteArray()) }

            val code = conn.responseCode
            val body = if (code in 200..299)
                conn.inputStream.bufferedReader().readText()
            else
                conn.errorStream?.bufferedReader()?.readText() ?: ""
            conn.disconnect()

            Log.d(TAG, "API [$code]: ${body.take(100)}")

            if (code == 200) {
                DebugLog.add(context, "✅ Forwarded to Telegram! $sender")
            } else {
                DebugLog.add(context, "❌ API $code: ${body.take(50)}")
            }
        } catch (e: Exception) {
            DebugLog.add(context, "❌ Net: ${e.message?.take(40)}")
            Log.e(TAG, "API failed", e)
        }
    }

    private fun showSmsNotification(context: Context, sender: String, text: String) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID, "SMS Alerts", NotificationManager.IMPORTANCE_HIGH
                )
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.createNotificationChannel(channel)
            }

            val openIntent = PendingIntent.getActivity(
                context, 0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setContentTitle("📩 SMS from $sender")
                .setContentText(text.take(60))
                .setSmallIcon(android.R.drawable.ic_dialog_email)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(openIntent)
                .build()

            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify((System.currentTimeMillis() % 10000).toInt(), notification)
        } catch (e: Exception) {
            Log.e(TAG, "Notify failed", e)
        }
    }
}
