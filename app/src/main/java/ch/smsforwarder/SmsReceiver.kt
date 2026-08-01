package ch.smsforwarder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager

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

        val data = Data.Builder()
            .putString("sender", sender)
            .putString("body", body)
            .putLong("receivedAt", System.currentTimeMillis())
            .putInt("subscriptionId", subscriptionId)
            .build()
        WorkManager.getInstance(context).enqueue(
            OneTimeWorkRequestBuilder<ForwardWorker>().setInputData(data).build()
        )
    }
}
