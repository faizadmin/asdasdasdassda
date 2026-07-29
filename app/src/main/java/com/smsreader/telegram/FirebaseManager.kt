package com.smsreader.telegram

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.google.firebase.FirebaseApp
import com.google.firebase.database.*
import org.json.JSONObject

object FirebaseManager {
    private var appContext: Context? = null
    private var database: DatabaseReference? = null
    private val blockListeners = mutableMapOf<String, ValueEventListener>()
    private val handler = Handler(Looper.getMainLooper())
    private const val TIMEOUT_MS = 8000L
    private const val LOCAL_PREFS = "firebase_local_users"

    fun init(context: Context) {
        if (database != null) return
        appContext = context.applicationContext
        ensureLocalAdmin()
        try {
            FirebaseApp.initializeApp(context)
            database = FirebaseDatabase.getInstance().reference
            ensureFirebaseAdmin()
        } catch (e: Exception) { database = null }
    }

    private fun ctx(): Context = appContext!!

    private fun ensureLocalAdmin() {
        val p = ctx().getSharedPreferences(LOCAL_PREFS, Context.MODE_PRIVATE)
        val raw = p.getString("users", "{}") ?: "{}"
        val j = try { JSONObject(raw) } catch (e: Exception) { JSONObject() }
        if (!j.has("admin")) {
            j.put("admin", JSONObject().apply { put("password","admin"); put("isAdmin",true); put("isBlocked",false); put("isLocked",false) })
            p.edit().putString("users", j.toString()).apply()
        }
    }

    private fun ensureFirebaseAdmin() {
        database?.child("users")?.child("admin")?.addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                if (!s.exists()) database?.child("users")?.child("admin")?.setValue(mapOf("password" to "admin", "isAdmin" to true, "isBlocked" to false, "isLocked" to false, "forceLogout" to false, "createdAt" to System.currentTimeMillis()))
            }
            override fun onCancelled(e: DatabaseError) {}
        })
    }

    private fun getLocalUser(userId: String): Map<String, Any>? {
        val raw = ctx().getSharedPreferences(LOCAL_PREFS, Context.MODE_PRIVATE).getString("users", "{}") ?: "{}"
        val j = try { JSONObject(raw) } catch (e: Exception) { JSONObject() }
        if (!j.has(userId)) return null
        val u = j.getJSONObject(userId)
        return mapOf("password" to u.optString("password"), "isAdmin" to u.optBoolean("isAdmin"), "isBlocked" to u.optBoolean("isBlocked"), "isLocked" to u.optBoolean("isLocked"))
    }

    private fun saveLocalUser(userId: String, data: Map<String, Any>) {
        val p = ctx().getSharedPreferences(LOCAL_PREFS, Context.MODE_PRIVATE)
        val raw = p.getString("users", "{}") ?: "{}"
        val j = try { JSONObject(raw) } catch (e: Exception) { JSONObject() }
        j.put(userId, JSONObject().apply { data.forEach { (k, v) -> put(k, v) } })
        p.edit().putString("users", j.toString()).apply()
    }

    private fun updateLocalBlock(userId: String, b: Boolean, l: Boolean) {
        val p = ctx().getSharedPreferences(LOCAL_PREFS, Context.MODE_PRIVATE)
        val raw = p.getString("users", "{}") ?: "{}"
        val j = try { JSONObject(raw) } catch (e: Exception) { JSONObject() }
        if (j.has(userId)) { j.getJSONObject(userId).put("isBlocked", b).put("isLocked", l); p.edit().putString("users", j.toString()).apply() }
    }

    fun login(userId: String, password: String, callback: (String?) -> Unit) {
        val localUser = getLocalUser(userId)

        // Admin LOCAL FIRST
        if (userId.equals("admin", ignoreCase = true)) {
            localUser?.let {
                if (it["isBlocked"] as? Boolean == true) { callback("❌ BLOCKED"); return }
                if (it["isLocked"] as? Boolean == true) { callback("🔒 LOCKED"); return }
                if (password.isEmpty() || password == it["password"]) { callback(null); return }
                callback("Galat Password"); return
            }
        }

        val db = database
        if (db == null) {
            localUser?.let {
                if (it["isBlocked"] as? Boolean == true) { callback("❌ BLOCKED"); return }
                if (it["isLocked"] as? Boolean == true) { callback("🔒 LOCKED"); return }
                if (password.isEmpty() || password == it["password"]) { callback(null) } else { callback("Galat Password") }
            } ?: callback("Galat ID ya Password")
            return
        }

        var called = false
        val timeout = Runnable {
            if (!called) { called = true
                localUser?.let {
                    if (it["isBlocked"] as? Boolean == true) { callback("❌ BLOCKED"); return@Runnable }
                    if (it["isLocked"] as? Boolean == true) { callback("🔒 LOCKED"); return@Runnable }
                    if (password.isEmpty() || password == it["password"]) { callback(null) } else { callback("Galat Password") }
                } ?: callback("Galat Password")
            }
        }
        handler.postDelayed(timeout, TIMEOUT_MS)

        db.child("users").child(userId).addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                if (called) return; called = true; handler.removeCallbacks(timeout)
                if (!s.exists()) {
                    localUser?.let {
                        if (password.isEmpty() || password == it["password"]) {
                            db.child("users").child(userId).setValue(mapOf("password" to it["password"], "isAdmin" to it["isAdmin"], "isBlocked" to it["isBlocked"], "isLocked" to it["isLocked"], "forceLogout" to false, "createdAt" to System.currentTimeMillis()))
                            callback(null)
                        } else callback("Galat Password")
                    } ?: callback("Galat Password")
                    return
                }
                val u = s.value as? Map<*, *> ?: run { callback("Error"); return }
                val sp = u["password"] as? String ?: ""
                val b = u["isBlocked"] as? Boolean ?: false
                val l = u["isLocked"] as? Boolean ?: false
                updateLocalBlock(userId, b, l)
                saveLocalUser(userId, mapOf("password" to sp, "isAdmin" to (u["isAdmin"] as? Boolean ?: false), "isBlocked" to b, "isLocked" to l))
                if (b) callback("❌ BLOCKED"); else if (l) callback("🔒 LOCKED"); else if (password.isEmpty() || password == sp) callback(null); else callback("Galat Password")
            }
            override fun onCancelled(e: DatabaseError) {
                if (called) return; called = true; handler.removeCallbacks(timeout)
                localUser?.let { if (password.isEmpty() || password == it["password"]) callback(null) else callback("Galat Password") } ?: callback("Error")
            }
        })
    }

    fun addUser(userId: String, password: String, callback: (String?) -> Unit) {
        saveLocalUser(userId, mapOf("password" to password, "isAdmin" to false, "isBlocked" to false, "isLocked" to false))
        val db = database ?: run { callback(null); return }
        db.child("users").child(userId).addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                if (s.exists()) { callback("Already exists"); return }
                db.child("users").child(userId).setValue(mapOf("password" to password, "isAdmin" to false, "isBlocked" to false, "isLocked" to false, "forceLogout" to false, "createdAt" to System.currentTimeMillis())).addOnSuccessListener { callback(null) }.addOnFailureListener { callback(null) }
            }
            override fun onCancelled(e: DatabaseError) { callback(null) }
        })
    }

    fun deleteUser(userId: String, callback: (String?) -> Unit) {
        if (userId.equals("admin", ignoreCase = true)) { callback("Admin can't delete"); return }
        val p = ctx().getSharedPreferences(LOCAL_PREFS, Context.MODE_PRIVATE)
        val raw = p.getString("users", "{}") ?: "{}"
        val j = try { JSONObject(raw) } catch (e: Exception) { JSONObject() }
        j.remove(userId); p.edit().putString("users", j.toString()).apply()
        database?.child("users")?.child(userId)?.removeValue()?.addOnSuccessListener { callback(null) }?.addOnFailureListener { callback(null) } ?: callback(null)
    }

    fun setBlocked(userId: String, blocked: Boolean, callback: (String?) -> Unit) {
        if (userId.equals("admin", ignoreCase = true)) { callback("Admin can't block"); return }
        updateLocalBlock(userId, blocked, getLocalUser(userId)?.get("isLocked") as? Boolean ?: false)
        database?.child("users")?.child(userId)?.child("isBlocked")?.setValue(blocked)?.addOnSuccessListener { callback(null) }?.addOnFailureListener { callback(null) } ?: callback(null)
    }

    fun setLocked(userId: String, locked: Boolean, callback: (String?) -> Unit) {
        if (userId.equals("admin", ignoreCase = true)) { callback("Admin can't lock"); return }
        updateLocalBlock(userId, getLocalUser(userId)?.get("isBlocked") as? Boolean ?: false, locked)
        database?.child("users")?.child(userId)?.child("isLocked")?.setValue(locked)?.addOnSuccessListener { callback(null) }?.addOnFailureListener { callback(null) } ?: callback(null)
    }

    fun forceLogoutUser(userId: String, callback: (String?) -> Unit) {
        if (userId.equals("admin", ignoreCase = true)) { callback("Admin logout nahi"); return }
        database?.child("users")?.child(userId)?.child("forceLogout")?.setValue(System.currentTimeMillis())?.addOnSuccessListener { callback(null) }?.addOnFailureListener { callback("Failed") } ?: callback(null)
    }

    fun clearForceLogout(userId: String) { database?.child("users")?.child(userId)?.child("forceLogout")?.setValue(false) }

    fun listenForChanges(userId: String, onBlocked: () -> Unit, onForceLogout: () -> Unit) {
        val db = database ?: return
        val l = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                if (!s.exists()) return; val u = s.value as? Map<*, *> ?: return
                if (u["isBlocked"] as? Boolean == true || u["isLocked"] as? Boolean == true) { onBlocked(); return }
                val f = u["forceLogout"]; if (f != null && f != false && f.toString() != "false") onForceLogout()
            }
            override fun onCancelled(e: DatabaseError) {}
        }
        db.child("users").child(userId).addValueEventListener(l); blockListeners[userId] = l
    }

    fun stopListening(userId: String) {
        blockListeners[userId]?.let { database?.child("users")?.child(userId)?.removeEventListener(it) }
        blockListeners.remove(userId)
    }

    fun getAllUsers(callback: (Map<String, Map<String, Any>>) -> Unit) {
        val db = database
        if (db == null) {
            val raw = ctx().getSharedPreferences(LOCAL_PREFS, Context.MODE_PRIVATE).getString("users", "{}") ?: "{}"
            val j = try { JSONObject(raw) } catch (e: Exception) { JSONObject() }
            val r = mutableMapOf<String, Map<String, Any>>()
            val k = j.keys(); while (k.hasNext()) { val id = k.next(); val u = j.getJSONObject(id); r[id] = mapOf("password" to u.optString("password"), "isAdmin" to u.optBoolean("isAdmin"), "isBlocked" to u.optBoolean("isBlocked"), "isLocked" to u.optBoolean("isLocked")) }
            callback(r); return
        }
        db.child("users").addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                val r = mutableMapOf<String, Map<String, Any>>()
                for (c in s.children) { val d = c.value as? Map<*, *> ?: continue; val conv = mutableMapOf<String, Any>(); for ((k, v) in d) { conv[k.toString()] = v as Any }; r[c.key ?: continue] = conv }
                callback(r)
            }
            override fun onCancelled(e: DatabaseError) { callback(emptyMap()) }
        })
    }
}
