package com.parlor.app.storage

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

private const val ANDROID_KEY_STORE = "AndroidKeyStore"
private const val AES_KEY_BITS = 256

/**
 * Loads an existing non-exportable AES-256-GCM key from Android Keystore or
 * generates it once under [lock].
 */
internal fun loadOrCreateAesGcmKey(alias: String, lock: Any): SecretKey {
    loadExistingAesGcmKey(alias)?.let { return it }
    synchronized(lock) {
        loadExistingAesGcmKey(alias)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(AES_KEY_BITS)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }
}

private fun loadExistingAesGcmKey(alias: String): SecretKey? {
    val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
    return keyStore.getKey(alias, null) as? SecretKey
}

/**
 * Writes [bytes] to [temporary], fsyncs its descriptor, and moves it over
 * [target], always cleaning up any leftover temporary file.
 */
internal fun atomicWriteFile(temporary: File, target: File, bytes: ByteArray) {
    try {
        FileOutputStream(temporary).use { output ->
            output.write(bytes)
            output.fd.sync()
        }
        try {
            Files.move(
                temporary.toPath(),
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                temporary.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    } finally {
        if (temporary.exists()) temporary.delete()
    }
}
