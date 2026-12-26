package com.example.phonedoctor.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.annotation.CallSuper

/**
 * Hilt injects @AndroidEntryPoint receivers inside a generated onReceive, so subclasses must
 * call super.onReceive(). BroadcastReceiver.onReceive is abstract in Kotlin source, hence
 * this concrete no-op base (the standard Hilt workaround).
 */
abstract class HiltBroadcastReceiver : BroadcastReceiver() {
    @CallSuper
    override fun onReceive(context: Context, intent: Intent) {}
}
