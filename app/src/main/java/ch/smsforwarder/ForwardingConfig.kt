package ch.smsforwarder

import android.content.Context

object ForwardingConfig {
    private const val PREFS = "forwarding"

    fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
