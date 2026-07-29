package com.smsreader.telegram

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.smsreader.telegram.databinding.ActivityLoginBinding

class LoginActivity : AppCompatActivity() {
    private lateinit var binding: ActivityLoginBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)
        FirebaseManager.init(this)

        val currentUser = SessionManager.getCurrentUser(this)
        if (currentUser != null && !SessionManager.needsMidnightLogout(this)) {
            FirebaseManager.login(currentUser, "") { e -> if (e == null) proceedToMain(currentUser) else SessionManager.logout(this) }
            return
        } else if (currentUser != null) { SessionManager.logout(this); toast("🌙 Raat 12 baje!") }

        binding.btnLogin.setOnClickListener {
            val uid = binding.etUserId.text.toString().trim(); val pass = binding.etPassword.text.toString().trim()
            binding.btnLogin.isEnabled = false; binding.btnLogin.text = "⏳ Checking..."
            FirebaseManager.login(uid, pass) { e ->
                runOnUiThread {
                    binding.btnLogin.isEnabled = true; binding.btnLogin.text = "🔓 LOGIN"
                    if (e != null) toast(e) else { SessionManager.saveLogin(this, uid); toast("✅ Login!"); proceedToMain(uid) }
                }
            }
        }

        binding.btnAdminPanel.setOnClickListener {
            val uid = binding.etUserId.text.toString().trim(); val pass = binding.etPassword.text.toString().trim()
            binding.btnAdminPanel.isEnabled = false
            FirebaseManager.login(uid, pass) { e ->
                runOnUiThread {
                    binding.btnAdminPanel.isEnabled = true
                    if (e != null) toast("Admin: $e")
                    else if (!SessionManager.isAdmin(this, uid)) { toast("Sirf Admin!"); SessionManager.logout(this) }
                    else { SessionManager.saveLogin(this, uid); startActivity(Intent(this, AdminDashboardActivity::class.java)) }
                }
            }
        }
    }

    override fun onResume() { super.onResume(); if (SessionManager.checkAndAutoLogout(this)) toast("🌙 Raat 12 baje!") }
    private fun toast(m: String) { Toast.makeText(this, m, Toast.LENGTH_LONG).show() }
    private fun proceedToMain(uid: String) { startActivity(Intent(this, MainActivity::class.java).apply { putExtra("user_id", uid); flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK }); finish() }
}
