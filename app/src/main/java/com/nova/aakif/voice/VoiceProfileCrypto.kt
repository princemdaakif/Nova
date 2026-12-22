package com.nova.aakif.voice

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object VoiceProfileCrypto {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "nova_voice_profile_aes256"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val IV_LEN_BYTES = 12

    fun profileFile(context: Context): File {
        val dir = File(context.filesDir, "secure").apply { mkdirs() }
        return File(dir, "voice_profile.enc")
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    fun encryptToFile(file: File, plaintext: ByteArray): Result<Unit> = runCatching {
        file.parentFile?.mkdirs()
        val key = getOrCreateKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext)

        val out = ByteBuffer.allocate(4 + iv.size + ciphertext.size)
            .order(ByteOrder.BIG_ENDIAN)
            .putInt(iv.size)
            .put(iv)
            .put(ciphertext)
            .array()

        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeBytes(out)
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
    }

    fun decryptFromFile(file: File): Result<ByteArray> = runCatching {
        if (!file.exists() || file.length() < 16L) {
            error("No encrypted voice profile present.")
        }
        val raw = file.readBytes()
        val buf = ByteBuffer.wrap(raw).order(ByteOrder.BIG_ENDIAN)
        val ivLen = buf.int
        if (ivLen != IV_LEN_BYTES && ivLen !in 12..16) {
            error("Corrupted voice profile header.")
        }
        if (buf.remaining() <= ivLen) {
            error("Corrupted voice profile payload.")
        }
        val iv = ByteArray(ivLen)
        buf.get(iv)
        val ciphertext = ByteArray(buf.remaining())
        buf.get(ciphertext)

        val key = getOrCreateKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.doFinal(ciphertext)
    }

    fun deleteProfileFile(file: File) {
        if (file.exists()) {
            // Overwrite bytes before removing from app-private storage
            runCatching {
                val len = file.length().coerceAtMost(256_000L).toInt()
                if (len > 0) file.writeBytes(ByteArray(len))
            }
            file.delete()
        }
    }
}
