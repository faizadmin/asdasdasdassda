package com.smsreader.telegram

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.provider.Telephony
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.smsreader.telegram.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private var inboxRead = false
    private var currentUserId = ""

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { perms ->
        if (perms.values.all { it }) toast("✅ All permissions!") else toast("⚠️ Settings → Permissions")
        showPermStatus()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        currentUserId = intent.getStringExtra("user_id") ?: SessionManager.getCurrentUser(this) ?: ""

        FirebaseManager.login(currentUserId, "") { error ->
            runOnUiThread {
                if (error != null) { toast(error); SessionManager.logout(this); goToLogin() }
                else {
                    setupApp()
                    FirebaseManager.listenForChanges(currentUserId,
                        { runOnUiThread { toast("❌ BLOCKED!"); SessionManager.logout(this); FirebaseManager.stopListening(currentUserId); goToLogin() } },
                        { runOnUiThread { toast("⬅ Force Logout!"); FirebaseManager.clearForceLogout(currentUserId); SessionManager.logout(this); FirebaseManager.stopListening(currentUserId); goToLogin() } }
                    )
                }
            }
        }
    }

    private fun setupApp() {
        val prefs = getSharedPreferences("sms_bot_prefs", Context.MODE_PRIVATE)
        val token = getSharedPreferences("user_$currentUserId", Context.MODE_PRIVATE).getString("bot_token", null) ?: prefs.getString("bot_token", "") ?: ""
        val chatId = getSharedPreferences("user_$currentUserId", Context.MODE_PRIVATE).getString("chat_id", null) ?: prefs.getString("chat_id", "") ?: ""
        binding.etBotToken.setText(token); binding.etChatId.setText(chatId)
        updateStatus(token, chatId); setupTargetSpinner(); refreshLogs(); showPermStatus()
        binding.btnAdminPanel.visibility = if (SessionManager.isAdmin(this, currentUserId)) View.VISIBLE else View.GONE
        binding.btnCheckPerms.setOnClickListener { showPermStatus(); requestPerms() }
        binding.btnOpenSettings.setOnClickListener { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply { data = Uri.parse("package:$packageName") }) }
        binding.btnSave.setOnClickListener {
            val t = binding.etBotToken.text.toString().trim(); val c = binding.etChatId.text.toString().trim()
            if (t.isBlank() || c.isBlank()) { toast("Token aur Chat ID daalo!"); return@setOnClickListener }
            prefs.edit().putString("bot_token", t).putString("chat_id", c).apply()
            getSharedPreferences("user_$currentUserId", Context.MODE_PRIVATE).edit().putString("bot_token", t).putString("chat_id", c).apply()
            updateStatus(t, c); DebugLog.add(this, "💾 Saved"); toast("✅ Saved!"); requestPerms()
        }
        binding.btnTest.setOnClickListener {
            val t = binding.etBotToken.text.toString().trim(); val c = binding.etChatId.text.toString().trim()
            if (t.isBlank() || c.isBlank()) { toast("Pehle Token/Chat ID save karo!"); return@setOnClickListener }
            val i = Intent(this, SmsForwarderService::class.java).apply { putExtra(SmsReceiver.EXTRA_SENDER, "TEST"); putExtra(SmsReceiver.EXTRA_MESSAGE, "Test"); putExtra("is_test", true) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(i) else startService(i)
            toast("🧪 Test bhej rahe..."); binding.root.postDelayed({ refreshLogs() }, 2000)
        }
        binding.btnRefreshLogs.setOnClickListener { refreshLogs() }
        binding.btnClearLogs.setOnClickListener { DebugLog.clear(this); refreshLogs() }
        binding.btnLogout.setOnClickListener { FirebaseManager.stopListening(currentUserId); SessionManager.logout(this); goToLogin() }
        binding.btnAdminPanel.setOnClickListener { startActivity(Intent(this, AdminDashboardActivity::class.java)) }
        if (token.isNotBlank() && chatId.isNotBlank()) requestPerms()
    }

    override fun onResume() {
        super.onResume()
        if (SessionManager.checkAndAutoLogout(this)) { toast("🌙 Raat 12 baje!"); FirebaseManager.stopListening(currentUserId); goToLogin(); return }
        refreshLogs(); showPermStatus(); if (!inboxRead) readOldSms()
    }

    override fun onDestroy() { super.onDestroy(); FirebaseManager.stopListening(currentUserId) }
    private fun goToLogin() { startActivity(Intent(this, LoginActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK }); finish() }
    private fun toast(m: String) { Toast.makeText(this, m, Toast.LENGTH_LONG).show() }

    private fun readOldSms() {
        inboxRead = true; DebugLog.add(this, "━━━━━━━━"); refreshLogs()
        Thread {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) { runOnUiThread { DebugLog.add(this, "❌ No READ_SMS"); refreshLogs() }; return@Thread }
            try {
                val c = contentResolver.query(Telephony.Sms.Inbox.CONTENT_URI, arrayOf("address", "body"), null, null, "date DESC")
                var cnt = 0; val p = mutableListOf<String>()
                if (c != null) { cnt = c.count; var i = 0; while (c.moveToNext() && i < 5) { p.add("  [${i+1}] ${c.getString(0)?:"?"} — ${(c.getString(1)?:"").take(25)}"); i++ }; c.close() }
                runOnUiThread { DebugLog.add(this, "📋 Inbox: $cnt SMS"); p.forEach { DebugLog.add(this, it) }; DebugLog.add(this, "⏳ Waiting..."); refreshLogs() }
            } catch (e: Exception) { runOnUiThread { DebugLog.add(this, "❌ ${e.message?.take(30)}"); refreshLogs() } }
        }.start()
    }

    private fun showPermStatus() {
        val s = ContextCompat.checkSelfPermission(this, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
        val r = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
        val n = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        binding.tvPermStatus.text = "📋 ${if(s)"✅" else "❌"} RECEIVE | ${if(r)"✅" else "❌"} READ | ${if(n)"✅" else "❌"} NOTIF"
    }

    private fun setupTargetSpinner() {
        val targets = arrayOf("📱 Bot DM", "👥 Group", "📢 Channel")
        val hints = arrayOf("getUpdates API se Chat ID lo", "Bot ko Group me add karo", "Bot ko Channel Admin banao")
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, targets)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.spinnerTarget.adapter = adapter
        val p = getSharedPreferences("sms_bot_prefs", Context.MODE_PRIVATE)
        val pos = p.getInt("target_pos", 0); binding.spinnerTarget.setSelection(pos); binding.tvTargetHint.text = hints[pos]
        binding.spinnerTarget.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(par: AdapterView<*>?, v: View?, pos: Int, id: Long) { binding.tvTargetHint.text = hints[pos]; getSharedPreferences("sms_bot_prefs", Context.MODE_PRIVATE).edit().putInt("target_pos", pos).apply() }
            override fun onNothingSelected(par: AdapterView<*>?) {}
        }
    }

    private fun refreshLogs() { binding.tvDebugLogs.text = DebugLog.get(this) }
    private fun updateStatus(t: String, c: String) { binding.tvStatus.text = if (t.isNotBlank() && c.isNotBlank()) "🟢 ACTIVE" else "🔴 SETUP REQUIRED" }

    private fun requestPerms() {
        val perms = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECEIVE_SMS) != PackageManager.PERMISSION_GRANTED) perms.add(Manifest.permission.RECEIVE_SMS)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) perms.add(Manifest.permission.READ_SMS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) perms.add(Manifest.permission.POST_NOTIFICATIONS)
        if (perms.isNotEmpty()) permLauncher.launch(perms.toTypedArray())
    }
}
