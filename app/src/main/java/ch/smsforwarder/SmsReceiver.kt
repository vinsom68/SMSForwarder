package ch.smsforwarder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.Date

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val prefs = ForwardingConfig.prefs(context)
        if (!prefs.getBoolean("enabled", false)) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isEmpty()) return
        val sender = messages.first().displayOriginatingAddress.orEmpty()
        val body = messages.joinToString("") { it.displayMessageBody.orEmpty() }
        val subscriptionId = sequenceOf("subscription", "subscription_id", "android.telephony.extra.SUBSCRIPTION_INDEX")
            .mapNotNull { key -> intent.extras?.get(key) as? Int }
            .firstOrNull() ?: -1

        val pgpEnabled = prefs.getBoolean("pgp_enabled", false)
        val queuedBody = if (pgpEnabled) {
            val publicKey = prefs.getString("pgp_public_key", "").orEmpty()
            val sim = if (subscriptionId >= 0) {
                "Subscription ID: $subscriptionId"
            } else {
                "Subscription ID: unavailable"
            }
            val plaintext = """
                SMS sender: $sender
                Received: ${Date()}
                $sim

                $body
            """.trimIndent()
            try {
                OpenPgp.encryptToArmored(plaintext, publicKey)
            } catch (_: Exception) {
                // Encryption is fail-closed: never fall back to forwarding plaintext.
                return
            }
        } else body
        val data = Data.Builder()
            .putString("body", queuedBody)
            .putBoolean("pgpEncrypted", pgpEnabled)
            .apply {
                if (!pgpEnabled) {
                    putString("sender", sender)
                    putLong("receivedAt", System.currentTimeMillis())
                    putInt("subscriptionId", subscriptionId)
                }
            }.build()
        WorkManager.getInstance(context).enqueue(
            OneTimeWorkRequestBuilder<ForwardWorker>().setInputData(data).build()
        )
    }
}
