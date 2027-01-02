package com.parlor.app.storage

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.InvalidKeyException
import java.security.Key
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

private const val ANDROID_KEY_STORE = "AndroidKeyStore"
private const val AES_KEY_BITS = 256

private val cachedAesGcmKeys = ConcurrentHashMap<String, SecretKey>()

/**
 * Loads an existing non-exportable AES-256-GCM key handle from Android Keystore
 * (cached per alias in memory) or generates it once under [lock].
 */
internal fun loadOrCreateAesGcmKey(alias: String, lock: Any): SecretKey =
    loadOrCreateCachedKey(
        alias = alias,
        lock = lock,
        cache = cachedAesGcmKeys,
        loadExisting = ::loadExistingAesGcmKey,
        generate = ::generateAesGcmKey,
    )

internal fun evictCachedAesGcmKey(alias: String) {
    cachedAesGcmKeys.remove(alias)
}

/**
 * Runs [block] with the cached Android Keystore [SecretKey] handle for [alias],
 * evicting the cached handle on key-invalidation exceptions and retrying once
 * on transient [InvalidKeyException] handle staleness.
 */
internal inline fun <T> withCachedAesGcmKey(
    alias: String,
    lock: Any,
    block: (SecretKey) -> T,
): T {
    val key = loadOrCreateAesGcmKey(alias, lock)
    return try {
        block(key)
    } catch (failure: KeyPermanentlyInvalidatedException) {
        evictCachedAesGcmKey(alias)
        throw failure
    } catch (failure: UnrecoverableKeyException) {
        evictCachedAesGcmKey(alias)
        throw failure
    } catch (failure: InvalidKeyException) {
        evictCachedAesGcmKey(alias)
        val refreshed = loadOrCreateAesGcmKey(alias, lock)
        if (refreshed === key) throw failure
        block(refreshed)
    }
}

internal fun loadOrCreateCachedKey(
    alias: String,
    lock: Any,
    cache: ConcurrentHashMap<String, SecretKey>,
    loadExisting: (String) -> Key?,
    generate: (String) -> SecretKey,
): SecretKey {
    cache[alias]?.let { return it }
    synchronized(lock) {
        cache[alias]?.let { return it }
        val existing = try {
            loadExisting(alias)
        } catch (failure: UnrecoverableKeyException) {
            cache.remove(alias)
            throw failure
        }
        val resolved = when (existing) {
            null -> generate(alias)
            is SecretKey -> existing
            else -> throw IllegalStateException("Android Keystore alias does not hold a SecretKey")
        }
        cache[alias] = resolved
        return resolved
    }
}

private fun loadExistingAesGcmKey(alias: String): Key? {
    val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
    return keyStore.getKey(alias, null)
}

private fun generateAesGcmKey(alias: String): SecretKey {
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
