package com.kiralcodes.megaplayer.ui

import java.util.concurrent.ConcurrentHashMap

/**
 * What Home has already worked out for the section, kept in memory for the moment he taps it.
 *
 * Opening the section used to repeat the whole job: read the catalogue off the disk, clean all of
 * it, ask all eight lists again. On a large catalogue that is seconds of work to show what the
 * screen he just left was already showing. Home fills this in as it goes; the section draws from
 * it at once and only then asks the network for anything that has gone stale.
 */
class TrendSnapshot(val key: String, val index: TrendIndex) {

    /** Each provider's row, as Home matched it. */
    val rows = ConcurrentHashMap<String, TrendRow>()
}

object TrendSession {

    @Volatile
    private var current: TrendSnapshot? = null

    /** One shelf serves one account in one language; anything else has to be built again. */
    fun key(accountKey: String, language: String) = "$accountKey|$language"

    fun get(key: String): TrendSnapshot? = current?.takeIf { it.key == key }

    fun put(snapshot: TrendSnapshot) {
        current = snapshot
    }

    fun clear() {
        current = null
    }
}
