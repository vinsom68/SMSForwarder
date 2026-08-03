package ch.smsforwarder

import org.bouncycastle.bcpg.ArmoredOutputStream
import org.bouncycastle.bcpg.CompressionAlgorithmTags
import org.bouncycastle.bcpg.SymmetricKeyAlgorithmTags
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.openpgp.PGPCompressedData
import org.bouncycastle.openpgp.PGPCompressedDataGenerator
import org.bouncycastle.openpgp.PGPEncryptedDataGenerator
import org.bouncycastle.openpgp.PGPLiteralData
import org.bouncycastle.openpgp.PGPLiteralDataGenerator
import org.bouncycastle.openpgp.PGPPublicKey
import org.bouncycastle.openpgp.PGPPublicKeyRingCollection
import org.bouncycastle.openpgp.PGPUtil
import org.bouncycastle.openpgp.operator.jcajce.JcaKeyFingerprintCalculator
import org.bouncycastle.openpgp.operator.jcajce.JcePGPDataEncryptorBuilder
import org.bouncycastle.openpgp.operator.jcajce.JcePublicKeyKeyEncryptionMethodGenerator
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Date

object OpenPgp {
    private val provider = BouncyCastleProvider()

    fun validatePublicKey(armoredKey: String): String {
        val key = encryptionKey(armoredKey)
        return key.fingerprint.joinToString("") { "%02X".format(it) }
    }

    fun encryptToArmored(plaintext: String, armoredKey: String): String {
        val key = encryptionKey(armoredKey)
        val result = ByteArrayOutputStream()
        val armor = ArmoredOutputStream(result)
        try {
            val encrypted = PGPEncryptedDataGenerator(
                JcePGPDataEncryptorBuilder(SymmetricKeyAlgorithmTags.AES_256)
                    .setWithIntegrityPacket(true)
                    .setSecureRandom(SecureRandom())
                    .setProvider(provider)
            ).apply {
                addMethod(JcePublicKeyKeyEncryptionMethodGenerator(key).setProvider(provider))
            }
            val encryptedOut = encrypted.open(armor, ByteArray(64 * 1024))
            try {
                val compressed = PGPCompressedDataGenerator(CompressionAlgorithmTags.ZIP)
                val compressedOut = compressed.open(encryptedOut)
                try {
                    val bytes = plaintext.toByteArray(StandardCharsets.UTF_8)
                    val literal = PGPLiteralDataGenerator()
                    val literalOut = literal.open(
                        compressedOut,
                        PGPLiteralData.UTF8,
                        "sms.txt",
                        bytes.size.toLong(),
                        Date()
                    )
                    try {
                        literalOut.write(bytes)
                    } finally {
                        literalOut.close()
                        literal.close()
                    }
                } finally {
                    compressedOut.close()
                    compressed.close()
                }
            } finally {
                encryptedOut.close()
                encrypted.close()
            }
        } finally {
            armor.close()
        }
        return result.toString(StandardCharsets.US_ASCII.name())
    }

    private fun encryptionKey(armoredKey: String): PGPPublicKey {
        require(armoredKey.contains("-----BEGIN PGP PUBLIC KEY BLOCK-----")) {
            "Paste an armored PGP public key"
        }
        val decoded = PGPUtil.getDecoderStream(
            ByteArrayInputStream(armoredKey.toByteArray(StandardCharsets.US_ASCII))
        )
        val rings = PGPPublicKeyRingCollection(decoded, JcaKeyFingerprintCalculator())
        val candidates = rings.keyRings.asSequence()
            .flatMap { it.publicKeys.asSequence() }
            .filter { it.isEncryptionKey && !it.isRevoked }
            .toList()
        return candidates.firstOrNull { !it.isMasterKey }
            ?: candidates.firstOrNull()
            ?: throw IllegalArgumentException("The public key has no usable encryption key")
    }
}
