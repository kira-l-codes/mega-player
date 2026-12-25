package com.kiralcodes.megaplayer.data

import android.content.Context

/**
 * The fanart.tv key, when its owner has pasted one into Settings. It lives in the app's own
 * settings storage rather than in the build, so a published APK carries no key at all and an
 * update keeps whatever the owner entered. Empty means the outside source is simply off.
 */
class FanartKeyStore(context: Context) {

    private val prefs =
        context.applicationContext.getSharedPreferences("fanart", Context.MODE_PRIVATE)

    var key: String
        get() = prefs.getString("key", "").orEmpty().trim()
        set(value) {
            prefs.edit().putString("key", value.trim()).apply()
        }
}
