package com.kiralcodes.megaplayer.data

import android.content.Context

/**
 * Remembers the signed-in account on the phone.
 *
 * The password has to be kept to reopen streams after a restart; it never leaves the
 * device. See DECISIONS.md for why this is plain storage in 0.1.0.
 */
class SessionStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("mega_player_session", Context.MODE_PRIVATE)

    val server: String? get() = prefs.getString(KEY_SERVER, null)
    val username: String? get() = prefs.getString(KEY_USERNAME, null)
    val password: String? get() = prefs.getString(KEY_PASSWORD, null)

    val isLoggedIn: Boolean
        get() = !server.isNullOrBlank() && !username.isNullOrBlank() && !password.isNullOrBlank()

    fun save(server: String, username: String, password: String) {
        prefs.edit()
            .putString(KEY_SERVER, server)
            .putString(KEY_USERNAME, username)
            .putString(KEY_PASSWORD, password)
            .apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val KEY_SERVER = "server"
        const val KEY_USERNAME = "username"
        const val KEY_PASSWORD = "password"
    }
}
