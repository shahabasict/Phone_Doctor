package com.example.phonedoctor.core

import android.util.Log
import com.example.phonedoctor.BuildConfig

/**
 * Structured logcat lines under the tag "PDTEST". The device test scripts in
 * testing/scripts grep these lines, so keep the event names stable.
 * Format: `<event> key=value key=value`
 */
object PdLog {
    const val TAG = "PDTEST"

    fun i(event: String, vararg kv: Pair<String, Any?>) {
        Log.i(TAG, format(event, kv))
    }

    fun w(event: String, vararg kv: Pair<String, Any?>) {
        Log.w(TAG, format(event, kv))
    }

    /** High-frequency logs (per sample) are only emitted in debug builds. */
    fun d(event: String, vararg kv: Pair<String, Any?>) {
        if (BuildConfig.DEBUG) Log.d(TAG, format(event, kv))
    }

    fun format(event: String, kv: Array<out Pair<String, Any?>>): String = buildString {
        append(event)
        kv.forEach { (k, v) -> append(' ').append(k).append('=').append(v) }
    }
}
