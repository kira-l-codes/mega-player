package com.kiralcodes.megaplayer.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/** One IPTV subscription on this phone. The password stays on the device. */
data class Account(
    val id: String,
    val server: String,
    val username: String,
    val password: String,
    val label: String,
    val expiresAt: Long?,
    val addedAt: Long
)

/**
 * The accounts on this phone, with one of them active.
 *
 * Every account keeps its own catalogue, favourites and resume positions; the id is the same hash
 * of server and username that names the saved catalogue folder, so the two always agree.
 */
class AccountStore(context: Context) {

    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("mega_player_accounts", Context.MODE_PRIVATE)

    fun accounts(): List<Account> {
        migrate()
        val raw = prefs.getString(KEY_ACCOUNTS, null) ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val out = ArrayList<Account>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val server = item.optString("server").trim()
            val username = item.optString("username").trim()
            if (server.isEmpty() || username.isEmpty()) continue
            out.add(
                Account(
                    id = item.optString("id").ifBlank { idFor(server, username) },
                    server = server,
                    username = username,
                    password = item.optString("password"),
                    label = item.optString("label").ifBlank { username },
                    expiresAt = item.optLong("expires", 0L).takeIf { it > 0 },
                    addedAt = item.optLong("added", 0L)
                )
            )
        }
        return out
    }

    fun active(): Account? {
        val list = accounts()
        if (list.isEmpty()) return null
        val id = prefs.getString(KEY_ACTIVE, null)
        return list.firstOrNull { it.id == id } ?: list.first()
    }

    val isLoggedIn: Boolean get() = active() != null

    fun setActive(id: String) {
        prefs.edit().putString(KEY_ACTIVE, id).apply()
    }

    fun save(account: Account) {
        val list = accounts().toMutableList()
        val index = list.indexOfFirst { it.id == account.id }
        if (index >= 0) list[index] = account else list.add(account)
        write(list)
        if (prefs.getString(KEY_ACTIVE, null).isNullOrBlank()) setActive(account.id)
    }

    fun remove(id: String) {
        val list = accounts().filterNot { it.id == id }
        write(list)
        if (prefs.getString(KEY_ACTIVE, null) == id) {
            if (list.isEmpty()) {
                prefs.edit().remove(KEY_ACTIVE).apply()
            } else {
                setActive(list.first().id)
            }
        }
    }

    private fun write(list: List<Account>) {
        val array = JSONArray()
        for (account in list) {
            array.put(
                JSONObject()
                    .put("id", account.id)
                    .put("server", account.server)
                    .put("username", account.username)
                    .put("password", account.password)
                    .put("label", account.label)
                    .put("expires", account.expiresAt ?: 0L)
                    .put("added", account.addedAt)
            )
        }
        prefs.edit().putString(KEY_ACCOUNTS, array.toString()).apply()
    }

    /** 0.3.1 and earlier kept a single login in its own file; it becomes the first account. */
    private fun migrate() {
        if (prefs.contains(KEY_ACCOUNTS)) return
        val old = app.getSharedPreferences("mega_player_session", Context.MODE_PRIVATE)
        val server = old.getString("server", null)
        val username = old.getString("username", null)
        val password = old.getString("password", null)
        if (server.isNullOrBlank() || username.isNullOrBlank() || password.isNullOrBlank()) {
            prefs.edit().putString(KEY_ACCOUNTS, "[]").apply()
            return
        }
        val account = Account(
            id = idFor(server, username),
            server = server,
            username = username,
            password = password,
            label = username,
            expiresAt = null,
            addedAt = System.currentTimeMillis()
        )
        write(listOf(account))
        setActive(account.id)
        old.edit().clear().apply()
    }

    companion object {
        private const val KEY_ACCOUNTS = "accounts"
        private const val KEY_ACTIVE = "active"

        fun idFor(server: String, username: String): String {
            val digest = MessageDigest.getInstance("SHA-1")
                .digest("$server|$username".toByteArray())
            return digest.joinToString("") { "%02x".format(it) }.take(16)
        }

        fun initial(label: String): String =
            label.trim().firstOrNull()?.toString()?.uppercase() ?: "?"
    }
}
