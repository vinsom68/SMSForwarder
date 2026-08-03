# SMS to Email

An Android 8.0+ app that automatically forwards every SMS received by any active SIM through an
SMTP server.

## Features

- Receives single-part and multipart SMS messages.
- Includes the sender, received time, message text, and SIM subscription ID when Android provides it.
- Sends email automatically in a durable WorkManager job.
- Retries temporary network and SMTP server failures.
- Supports mandatory STARTTLS (normally port 587) or implicit TLS/SSL (normally port 465).
- Encrypts the SMTP password with a non-exportable key in Android Keystore.
- Optionally encrypts SMS content on receipt using the recipient's OpenPGP public key and sends
  standards-compatible PGP/MIME (including automatic decryption in Proton Mail).
- Provides a test-email button.

Signal, WhatsApp, webhook, and manual email-compose forwarding have been removed.

## Build

```bash
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. The build requires JDK 17
or newer and Android SDK 35.

## Configure

1. Install and open the app.
2. Grant SMS and phone-state permissions.
3. Enter the SMTP hostname, port, username, password/app password, sender, and recipient.
4. Leave implicit TLS unchecked for STARTTLS/port 587, or enable it for TLS/port 465.
5. Tap **Save and send test email**.
6. Enable automatic forwarding and save.

### Optional Proton Mail end-to-end encryption

1. In Proton Mail, export the public key for the exact recipient address from **Settings → All
   settings → Encryption and keys**.
2. Enable **End-to-end encrypt for Proton Mail (OpenPGP)** in this app and paste the complete
   armored public key block.
3. Save and send a test email. Proton Mail should decrypt it automatically.

Encryption happens before the SMS is placed in WorkManager's persistent queue. If encryption fails,
the app does not send a plaintext fallback. Email routing metadata remains visible, so encrypted
messages use a generic subject that does not reveal the SMS sender.

Gmail, Outlook, and many other providers reject ordinary account passwords from SMTP clients.
Use an app password where supported. The SMTP server must present a certificate valid for its
hostname; insecure plaintext SMTP and invalid certificates are rejected.

Some Android vendor ROMs aggressively suspend background apps. If delivery is delayed, exempt the
app from that vendor's battery/background restrictions.

## Platform note

Google Play restricts use of SMS permissions. This utility may need to be distributed privately or
qualify for an allowed SMS-permission use case. Sideloading does not remove Android's runtime
permission requirement.
