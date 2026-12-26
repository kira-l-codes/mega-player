package com.kiralcodes.megaplayer.data

/** What a key check came back with, in the four states a person can act on. */
enum class KeyCheck {
    /** The service answered and accepted the key. */
    OK,

    /** The service answered and refused the key: wrong, expired or revoked. */
    REJECTED,

    /** Nothing came back at all: the phone has no usable connection right now. */
    NO_ANSWER,

    /** There is no key to check yet. */
    MISSING
}
