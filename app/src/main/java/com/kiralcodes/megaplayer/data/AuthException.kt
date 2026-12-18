package com.kiralcodes.megaplayer.data

import java.io.IOException

/** The server answered but refused the login. */
class AuthException(message: String) : IOException(message)
