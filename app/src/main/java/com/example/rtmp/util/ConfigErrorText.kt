package com.example.rtmp.util

import androidx.annotation.StringRes
import com.example.rtmp.R
import com.example.rtmp.stream.ConfigError

/** Maps a configuration problem to its user-facing message. */
@StringRes
fun ConfigError.messageRes(): Int = when (this) {
    ConfigError.MISSING_SERVER -> R.string.error_missing_server
    ConfigError.BAD_SCHEME -> R.string.error_bad_scheme
    ConfigError.WHITESPACE -> R.string.error_whitespace
    ConfigError.NOTHING_ENABLED -> R.string.error_nothing_enabled
}
