package com.smsreader.telegram

import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.smsreader.telegram.databinding.ActivityAdminDashboardBinding

class AdminDashboardActivity : AppCompatActivity() {
    private lateinit var binding: ActivityAdminDashboardBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAdminDashboardBinding.inflate(layoutInflater)
        setContentView(binding.root)
        if (SessionManager.getCurrentUser(this)?.let { !SessionManager.isAdmin(this, it) } != false) { toast("Access Denied!"); finish(); return }
        binding.btnAddUser.setOnClickListener { showAddUserDialog() }
        binding.btnBack.setOnClickListener { finish() }
        loadUsers()
    }

    override fun onResume() { super.onResume(); loadUsers() }

    private fun loadUsers() {
        FirebaseManager.getAllUsers { users ->
            runOnUiThread {
                binding.tvAdminTitle.text = "👑 Admin Panel — Total: ${users.size}"
                binding.usersContainer.removeAllViews()
                users.forEach { (uid, data) -> addUserCard(uid, data) }
            }
        }
    }

    private fun addUserCard(userId: String, data: Map<String, Any>) {
        val isA = data["isAdmin"] as? Boolean ?: false
        val isB = data["isBlocked"] as? Boolean ?: false
        val isL = data["isLocked"] as? Boolean ?: false
        val em = when { isB -> "🚫"; isL -> "🔒"; isA -> "👑"; else -> "✅" }
        val st = when { isB -> "BLOCKED"; isL -> "LOCKED"; isA -> "ADMIN"; else -> "ACTIVE" }

        val card = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(12, 10, 12, 10); setBackgroundColor(0xFF161B22.toInt()); (layoutParams as? LinearLayout.LayoutParams)?.bottomMargin = 6 }
        card.addView(TextView(this).apply { text = "$em $userId ($st)"; setTextColor(if (isB) 0xFFF78166.toInt() else 0xFFC9D1D9.toInt()); textSize = 12f; layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) })
        if (isA) { binding.usersContainer.addView(card); return }

        addBtn(card, if (isB) "✅" else "🚫") { FirebaseManager.setBlocked(userId, !isB) { e -> runOnUiThread { if (e != null) toast(e) else { toast(if (!isB) "🚫 Blocked!" else "✅ Unblocked!"); loadUsers() } } } }
        addBtn(card, if (isL) "🔓" else "🔒") { FirebaseManager.setLocked(userId, !isL) { e -> runOnUiThread { if (e != null) toast(e) else { toast(if (!isL) "🔒 Locked!" else "🔓 Unlocked!"); loadUsers() } } } }
        addBtn(card, "⬅️") { AlertDialog.Builder(this).setTitle("Force Logout").setMessage("'$userId' logout?").setPositiveButton("Haan") { d, _ -> FirebaseManager.forceLogoutUser(userId) { e -> runOnUiThread { if (e != null) toast(e) else toast("⬅️ Done!") } }; d.dismiss() }.setNegativeButton("Nahi") { d, _ -> d.dismiss() }.show() }
        addBtn(card, "🗑") { AlertDialog.Builder(this).setTitle("Delete").setMessage("'$userId' delete?").setPositiveButton("Haan") { d, _ -> FirebaseManager.deleteUser(userId) { e -> runOnUiThread { if (e != null) toast(e) else { toast("🗑 Deleted!"); loadUsers() } } }; d.dismiss() }.setNegativeButton("Nahi") { d, _ -> d.dismiss() }.show() }
        binding.usersContainer.addView(card)
    }

    private fun addBtn(p: LinearLayout, t: String, o: () -> Unit) { p.addView(TextView(this).apply { text = t; textSize = 15f; setPadding(6, 2, 6, 2); setOnClickListener { o() } }) }

    private fun showAddUserDialog() {
        val l = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 20, 40, 10) }
        val e1 = EditText(this).apply { hint = "User ID"; setTextColor(0xFFC9D1D9.toInt()); setHintTextColor(0xFF484F58.toInt()); setBackgroundColor(0xFF161B22.toInt()); setPadding(20, 14, 20, 14) }
        val e2 = EditText(this).apply { hint = "Password"; setTextColor(0xFFC9D1D9.toInt()); setHintTextColor(0xFF484F58.toInt()); setBackgroundColor(0xFF161B22.toInt()); setPadding(20, 14, 20, 14); inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD }
        l.addView(e1); l.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 10) }); l.addView(e2)
        AlertDialog.Builder(this).setTitle("➕ Add User").setView(l).setPositiveButton("Add") { d, _ -> val id = e1.text.toString().trim(); val pass = e2.text.toString().trim(); if (id.isBlank() || pass.isBlank()) toast("ID/Pass daalo!") else FirebaseManager.addUser(id, pass) { e -> runOnUiThread { if (e != null) toast(e) else { toast("✅ '$id' added!"); loadUsers() } } }; d.dismiss() }.setNegativeButton("Cancel") { d, _ -> d.dismiss() }.show()
    }

    private fun toast(m: String) { Toast.makeText(this, m, Toast.LENGTH_SHORT).show() }
}
