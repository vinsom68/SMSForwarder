package ch.smsforwarder

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.Date
import java.util.Properties
import javax.mail.Authenticator
import javax.mail.Message
import javax.mail.PasswordAuthentication
import javax.mail.Session
import javax.mail.Transport
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage
import javax.mail.internet.MimeBodyPart
import javax.mail.internet.MimeMultipart

class ForwardWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val prefs = ForwardingConfig.prefs(applicationContext)
        val isTest = inputData.getBoolean("test", false)
        if (!isTest && !prefs.getBoolean("enabled", false)) return Result.success()

        val host = prefs.getString("smtp_host", "").orEmpty()
        val port = prefs.getInt("smtp_port", 587)
        val username = prefs.getString("smtp_username", "").orEmpty()
        val password = SecretStore.getPassword(applicationContext) ?: return Result.failure()
        val from = prefs.getString("from_address", "").orEmpty()
        val recipient = prefs.getString("recipient", "").orEmpty()
        val implicitSsl = prefs.getBoolean("implicit_ssl", false)
        if (host.isBlank() || username.isBlank() || from.isBlank() || recipient.isBlank()) {
            return Result.failure()
        }

        return try {
            val properties = Properties().apply {
                put("mail.smtp.auth", "true")
                put("mail.smtp.host", host)
                put("mail.smtp.port", port.toString())
                put("mail.smtp.connectiontimeout", "15000")
                put("mail.smtp.timeout", "20000")
                put("mail.smtp.writetimeout", "20000")
                put("mail.smtp.ssl.checkserveridentity", "true")
                if (implicitSsl) {
                    put("mail.smtp.ssl.enable", "true")
                } else {
                    put("mail.smtp.starttls.enable", "true")
                    put("mail.smtp.starttls.required", "true")
                }
            }
            val session = Session.getInstance(properties, object : Authenticator() {
                override fun getPasswordAuthentication() = PasswordAuthentication(username, password)
            })
            val sender = inputData.getString("sender").orEmpty()
            val receivedAt = inputData.getLong("receivedAt", System.currentTimeMillis())
            val subscriptionId = inputData.getInt("subscriptionId", -1)
            val pgpEncrypted = inputData.getBoolean("pgpEncrypted", false)
            val sim = if (subscriptionId >= 0) {
                "Subscription ID: $subscriptionId"
            } else {
                "Subscription ID: unavailable"
            }
            val subject = if (pgpEncrypted) {
                if (isTest) "Encrypted SMS Forwarder test" else "Encrypted SMS"
            } else if (isTest) "SMS Forwarder test" else "SMS from $sender"
            val text = if (pgpEncrypted) {
                inputData.getString("body").orEmpty()
            } else if (isTest) {
                inputData.getString("body").orEmpty()
            } else {
                """
                SMS sender: $sender
                Received: ${Date(receivedAt)}
                $sim

                ${inputData.getString("body").orEmpty()}
                """.trimIndent()
            }
            val message = MimeMessage(session).apply {
                setFrom(InternetAddress(from))
                setRecipient(Message.RecipientType.TO, InternetAddress(recipient))
                setSubject(subject, Charsets.UTF_8.name())
                if (pgpEncrypted) {
                    setContent(pgpMultipart(text))
                } else {
                    setText(text, Charsets.UTF_8.name())
                }
                sentDate = Date()
            }
            Transport.send(message)
            Result.success()
        } catch (_: javax.mail.AuthenticationFailedException) {
            Result.failure()
        } catch (_: javax.mail.SendFailedException) {
            Result.failure()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private fun pgpMultipart(armoredCiphertext: String): MimeMultipart {
        val version = MimeBodyPart().apply {
            setText("Version: 1\r\n", Charsets.US_ASCII.name())
            setHeader("Content-Type", "application/pgp-encrypted")
        }
        val encrypted = MimeBodyPart().apply {
            setText(armoredCiphertext, Charsets.US_ASCII.name())
            setHeader("Content-Type", "application/octet-stream; name=encrypted.asc")
            setHeader("Content-Disposition", "inline; filename=encrypted.asc")
        }
        return MimeMultipart("encrypted; protocol=\"application/pgp-encrypted\"").apply {
            addBodyPart(version)
            addBodyPart(encrypted)
        }
    }
}
