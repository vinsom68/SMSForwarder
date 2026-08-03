package ch.smsforwarder

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Patterns
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import ch.smsforwarder.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private val permissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { updateStatus() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        load()

        binding.grantButton.setOnClickListener {
            permissions.launch(
                arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_PHONE_STATE)
            )
        }
        binding.saveButton.setOnClickListener {
            if (save()) Toast.makeText(this, "SMTP settings saved", Toast.LENGTH_SHORT).show()
        }
        binding.testButton.setOnClickListener {
            if (save()) {
                val pgpEnabled = binding.pgpSwitch.isChecked
                val testBody = if (pgpEnabled) {
                    OpenPgp.encryptToArmored(
                        "SMTP and OpenPGP are configured correctly.",
                        binding.publicKeyInput.text?.toString().orEmpty()
                    )
                } else "SMTP is configured correctly."
                val data = Data.Builder()
                    .putString("sender", "SMS Forwarder")
                    .putString("body", testBody)
                    .putBoolean("pgpEncrypted", pgpEnabled)
                    .putLong("receivedAt", System.currentTimeMillis())
                    .putInt("subscriptionId", -1)
                    .putBoolean("test", true)
                    .build()
                WorkManager.getInstance(this).enqueue(
                    OneTimeWorkRequestBuilder<ForwardWorker>().setInputData(data).build()
                )
                Toast.makeText(this, "Test email queued", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun load() {
        val p = ForwardingConfig.prefs(this)
        binding.enabledSwitch.isChecked = p.getBoolean("enabled", false)
        binding.hostInput.setText(p.getString("smtp_host", ""))
        binding.portInput.setText(p.getInt("smtp_port", 587).toString())
        binding.usernameInput.setText(p.getString("smtp_username", ""))
        binding.fromInput.setText(p.getString("from_address", ""))
        binding.recipientInput.setText(p.getString("recipient", ""))
        binding.sslSwitch.isChecked = p.getBoolean("implicit_ssl", false)
        binding.pgpSwitch.isChecked = p.getBoolean("pgp_enabled", false)
        binding.publicKeyInput.setText(p.getString("pgp_public_key", ""))
        if (SecretStore.getPassword(this) != null) {
            binding.passwordLayout.hint = "SMTP password (saved; leave blank to keep)"
        }
        updateStatus()
    }

    private fun save(): Boolean {
        clearErrors()
        val host = binding.hostInput.text?.toString()?.trim().orEmpty()
        val port = binding.portInput.text?.toString()?.toIntOrNull()
        val username = binding.usernameInput.text?.toString()?.trim().orEmpty()
        val password = binding.passwordInput.text?.toString().orEmpty()
        val from = binding.fromInput.text?.toString()?.trim().orEmpty()
        val recipient = binding.recipientInput.text?.toString()?.trim().orEmpty()
        val pgpEnabled = binding.pgpSwitch.isChecked
        val publicKey = binding.publicKeyInput.text?.toString()?.trim().orEmpty()

        var valid = true
        if (host.isBlank() || host.contains("://")) {
            binding.hostLayout.error = "Enter a hostname such as smtp.example.com"
            valid = false
        }
        if (port == null || port !in 1..65535) {
            binding.portLayout.error = "Enter a valid port"
            valid = false
        }
        if (username.isBlank()) {
            binding.usernameLayout.error = "Enter the SMTP username"
            valid = false
        }
        if (password.isBlank() && SecretStore.getPassword(this) == null) {
            binding.passwordLayout.error = "Enter the SMTP password"
            valid = false
        }
        if (!Patterns.EMAIL_ADDRESS.matcher(from).matches()) {
            binding.fromLayout.error = "Enter a valid sender address"
            valid = false
        }
        if (!Patterns.EMAIL_ADDRESS.matcher(recipient).matches()) {
            binding.recipientLayout.error = "Enter a valid recipient address"
            valid = false
        }
        if (pgpEnabled) {
            try {
                OpenPgp.validatePublicKey(publicKey)
            } catch (e: Exception) {
                binding.publicKeyLayout.error = e.message ?: "Invalid OpenPGP public key"
                valid = false
            }
        }
        if (!valid) return false

        ForwardingConfig.prefs(this).edit()
            .putBoolean("enabled", binding.enabledSwitch.isChecked)
            .putString("smtp_host", host)
            .putInt("smtp_port", port!!)
            .putString("smtp_username", username)
            .putString("from_address", from)
            .putString("recipient", recipient)
            .putBoolean("implicit_ssl", binding.sslSwitch.isChecked)
            .putBoolean("pgp_enabled", pgpEnabled)
            .putString("pgp_public_key", publicKey)
            .apply()
        if (password.isNotBlank()) {
            SecretStore.savePassword(this, password)
            binding.passwordInput.text?.clear()
            binding.passwordLayout.hint = "SMTP password (saved; leave blank to keep)"
        }
        updateStatus()
        return true
    }

    private fun clearErrors() {
        binding.hostLayout.error = null
        binding.portLayout.error = null
        binding.usernameLayout.error = null
        binding.passwordLayout.error = null
        binding.fromLayout.error = null
        binding.recipientLayout.error = null
        binding.publicKeyLayout.error = null
    }

    private fun updateStatus() {
        val sms = ContextCompat.checkSelfPermission(this, Manifest.permission.RECEIVE_SMS) ==
            PackageManager.PERMISSION_GRANTED
        binding.statusText.text = if (sms) {
            "Status: ready to forward incoming SMS automatically."
        } else {
            "Status: grant SMS permission before forwarding can work."
        }
    }
}
