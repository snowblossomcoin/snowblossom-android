package org.snowblossom.android.data

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.io.ByteArrayOutputStream
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec

/**
 * Manages a non-exportable AES-256-GCM master key in Android Keystore
 * (preferring StrongBox hardware security module when available, falling back to TEE).
 *
 * Ciphertext wire format:
 *   [4-byte magic "SBE1"] [1-byte IV len (12)] [12-byte IV] [AES-GCM ciphertext + 16-byte tag]
 */
object HardwareVaultKeyManager {
    private const val KEYSTORE_TYPE = "AndroidKeyStore"
    private const val KEY_ALIAS = "snowblossom_device_vault_aes256_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128

    val MAGIC_HEADER: ByteArray = byteArrayOf('S'.code.toByte(), 'B'.code.toByte(), 'E'.code.toByte(), '1'.code.toByte())

    @Synchronized
    fun getOrCreateMasterKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_TYPE).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        // Prefer StrongBox dedicated HSM on Android 9+ if hardware supports it
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                return generateKey(useStrongBox = true)
            } catch (_: StrongBoxUnavailableException) {
                // Fall back to TEE-backed Android Keystore
            } catch (_: Throwable) {
                // Some devices throw ProviderException instead of StrongBoxUnavailableException
            }
        }
        return generateKey(useStrongBox = false)
    }

    private fun generateKey(useStrongBox: Boolean): SecretKey {
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_TYPE)
        val builder = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)

        if (useStrongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            builder.setIsStrongBoxBacked(true)
        }

        keyGenerator.init(builder.build())
        return keyGenerator.generateKey()
    }

    fun isEncryptedBlob(bytes: ByteArray): Boolean {
        if (bytes.size < MAGIC_HEADER.size + 1 + 12 + 16) return false
        for (i in MAGIC_HEADER.indices) {
            if (bytes[i] != MAGIC_HEADER[i]) return false
        }
        return true
    }

    fun encrypt(plaintext: ByteArray): ByteArray {
        val key = getOrCreateMasterKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        require(iv.size in 1..255) { "Unexpected IV length: ${iv.size}" }
        val ciphertext = cipher.doFinal(plaintext)

        val out = ByteArrayOutputStream(MAGIC_HEADER.size + 1 + iv.size + ciphertext.size)
        out.write(MAGIC_HEADER)
        out.write(iv.size)
        out.write(iv)
        out.write(ciphertext)
        return out.toByteArray()
    }

    fun decrypt(blob: ByteArray): ByteArray {
        require(isEncryptedBlob(blob)) { "Not a valid SnowBlossom Device Vault encrypted blob" }
        val ivLen = blob[MAGIC_HEADER.size].toInt() and 0xFF
        val ivStart = MAGIC_HEADER.size + 1
        val cipherStart = ivStart + ivLen
        require(blob.size > cipherStart + 16) { "Truncated encrypted wallet file" }

        val iv = blob.copyOfRange(ivStart, cipherStart)
        val ciphertext = blob.copyOfRange(cipherStart, blob.size)

        val key = getOrCreateMasterKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    fun getSecurityLevelDescription(): String {
        return runCatching {
            val key = getOrCreateMasterKey()
            val factory = SecretKeyFactory.getInstance(key.algorithm, KEYSTORE_TYPE)
            val info = factory.getKeySpec(key, KeyInfo::class.java) as KeyInfo
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                when (info.securityLevel) {
                    KeyProperties.SECURITY_LEVEL_STRONGBOX -> "Hardware StrongBox (Dedicated HSM)"
                    KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> "Hardware TEE (Trusted Execution Environment)"
                    KeyProperties.SECURITY_LEVEL_SOFTWARE -> "Software Keystore (Emulator / Legacy Device)"
                    else -> "Android Keystore (level=${info.securityLevel})"
                }
            } else {
                @Suppress("DEPRECATION")
                if (info.isInsideSecureHardware) {
                    "Hardware Keystore (TEE / StrongBox)"
                } else {
                    "Software Keystore"
                }
            }
        }.getOrElse { "Unavailable (${it.message})" }
    }
}
