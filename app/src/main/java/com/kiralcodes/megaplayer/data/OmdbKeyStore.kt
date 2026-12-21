package com.kiralcodes.megaplayer.data

import android.content.Context

/**
 * The OMDb key, when its owner has pasted one into Settings. It lives in the app's own settings
 * storage rather than in the build, so a published APK carries no key and an update keeps whatever
 * the owner entered. Empty means the outside source is simply off.
 */
class OmdbKeyStore(context: Context) {

    private val prefs =
        context.applicationContext.getSharedPreferences("omdb", Context.MODE_PRIVATE)

    var key: String
        get() = prefs.getString("key", "").orEmpty().trim()
        set(value) {
            prefs.edit().putString("key", value.trim()).apply()
        }
}
