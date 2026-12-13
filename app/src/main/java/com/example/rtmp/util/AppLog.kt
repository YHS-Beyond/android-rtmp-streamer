package com.example.rtmp.util

import android.util.Log
import com.example.rtmp.BuildConfig

/**
 * Single logging seam: debug builds print, release builds stay silent. Swapping in a crash
 * reporter later only requires changing this file.
 */
object AppLog {

    fun i(tag: String, message: String) {
        if (BuildConfig.DEBUG) Log.i(tag, message)
    }

    fun w(tag: String, message: String, error: Throwable? = null) {
        if (BuildConfig.DEBUG) Log.w(tag, message, error)
    }

    fun e(tag: String, message: String, error: Throwable? = null) {
        if (BuildConfig.DEBUG) Log.e(tag, message, error)
    }
}
