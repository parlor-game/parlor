package com.parlor.app.storage

import android.content.Context
import com.parlor.storage.secure.SecureKeyValueBacking
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.UUID
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

/**
 * Small device-bound secret store for resumable-session credentials.
 *
 * Values are encrypted with a non-exportable Android Keystore AES-256 key and
 * written atomically beneath [Context.getNoBackupFilesDir]. The logical key is
 * authenticated as GCM associated data, so ciphertext cannot be moved between
 * records. This backing deliberately supports only small, filename-safe keys
 * and values; it is not a general file store.
 */
internal class AndroidSecureKeyValueBacking(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : SecureKeyValueBacking {
    private val applicationContext = context.applicationContext

    private val baseDir: File by lazy {
        File(applicationContext.noBackupFilesDir, DIRECTORY).also { directory ->
            if (!directory.exists() && !directory.mkdirs()) {
                error("Couldn't create secure credential directory")
            }
            check(directory.isDirectory) { "Secure credential path is not a directory" }
        }
    }

    override suspend fun put(key: String, value: ByteArray) = withContext(ioDispatcher) {
        requireValidKey(key)
        require(value.size <= MAX_VALUE_BYTES) { "Secure value exceeds $MAX_VALUE_BYTES bytes" }
        atomicWrite(fileFor(key), encrypt(key, value))
    }

    override suspend fun get(key: String): ByteArray? = withContext(ioDispatcher) {
        requireValidKey(key)
        val file = fileFor(key)
        if (!file.exists()) return@withContext null
        check(file.isFile && file.length() <= MAX_PROTECTED_BYTES) {
            "Invalid secure credential record"
        }
        decrypt(key, file.readBytes())
    }

    override suspend fun remove(key: String) = withContext(ioDispatcher) {
        requireValidKey(key)
        val file = fileFor(key)
        if (file.exists() && !file.delete()) {
            error("Couldn't remove secure credential record")
        }
        val temporary = temporaryFileFor(key)
        if (temporary.exists() && !temporary.delete()) {
            error("Couldn't remove temporary credential record")
        }
    }

    private fun fileFor(key: String): File = File(baseDir, "$key.bin")

    private fun temporaryFileFor(key: String): File = File(baseDir, "$key.tmp")

    private fun encrypt(key: String, plaintext: ByteArray): ByteArray {
        val (nonce, ciphertext) = withCachedAesGcmKey(KEY_ALIAS, keyLock) { secretKey ->
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            cipher.updateAAD(associatedData(key))
            val encrypted = cipher.doFinal(plaintext)
            cipher.iv to encrypted
        }
        check(nonce.size == GCM_NONCE_BYTES)
        return ByteArray(MAGIC.size + HEADER_BYTES + nonce.size + ciphertext.size).also { output ->
            var offset = 0
            MAGIC.copyInto(output, offset)
            offset += MAGIC.size
            output[offset++] = FORMAT_VERSION
            output[offset++] = nonce.size.toByte()
            nonce.copyInto(output, offset)
            offset += nonce.size
            ciphertext.copyInto(output, offset)
        }
    }

    private fun decrypt(key: String, protectedBytes: ByteArray): ByteArray {
        try {
            require(protectedBytes.size >= MAGIC.size + HEADER_BYTES + GCM_NONCE_BYTES + GCM_TAG_BYTES)
            require(MAGIC.indices.all { protectedBytes[it] == MAGIC[it] })
            var offset = MAGIC.size
            require(protectedBytes[offset++] == FORMAT_VERSION)
            val nonceSize = protectedBytes[offset++].toInt() and UNSIGNED_BYTE_MASK
            require(nonceSize == GCM_NONCE_BYTES)
            require(
                hasCompleteGcmPayload(
                    recordSize = protectedBytes.size,
                    payloadOffset = offset,
                    nonceBytes = nonceSize,
                    tagBytes = GCM_TAG_BYTES,
                ),
            )
            val nonce = protectedBytes.copyOfRange(offset, offset + nonceSize)
            offset += nonceSize
            val ciphertext = protectedBytes.copyOfRange(offset, protectedBytes.size)
            val plaintext = withCachedAesGcmKey(KEY_ALIAS, keyLock) { secretKey ->
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    secretKey,
                    GCMParameterSpec(GCM_TAG_BITS, nonce),
                )
                cipher.updateAAD(associatedData(key))
                cipher.doFinal(ciphertext)
            }
            return plaintext.also {
                require(it.size <= MAX_VALUE_BYTES)
            }
        } catch (failure: AEADBadTagException) {
            throw IllegalStateException("Secure credential authentication failed", failure)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: IllegalStateException) {
            throw failure
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            throw IllegalStateException("Secure credential record is invalid", failure)
        }
    }

    private fun atomicWrite(target: File, bytes: ByteArray) {
        val temporary = File(baseDir, "${target.name}.${UUID.randomUUID()}.tmp")
        atomicWriteFile(temporary, target, bytes)
    }

    private fun associatedData(key: String): ByteArray =
        MAGIC + key.toByteArray(StandardCharsets.UTF_8)

    private fun requireValidKey(key: String) {
        require(key.length in 1..MAX_KEY_LENGTH && key.all(::isSafeKeyCharacter)) {
            "Secure-storage key is invalid"
        }
    }

    private fun isSafeKeyCharacter(character: Char): Boolean =
        character.isLetterOrDigit() || character == '.' || character == '_' || character == '-'

    private companion object {
        const val DIRECTORY = "secure-credentials"
        const val KEY_ALIAS = "com.parlor.app.secure-credentials.aes-gcm.v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val UNSIGNED_BYTE_MASK = 0xff
        const val GCM_NONCE_BYTES = 12
        const val GCM_TAG_BYTES = 16
        const val GCM_TAG_BITS = GCM_TAG_BYTES * 8
        const val HEADER_BYTES = 2
        const val MAX_KEY_LENGTH = 64
        const val MAX_VALUE_BYTES = 16 * 1024
        const val MAX_PROTECTED_BYTES = MAX_VALUE_BYTES + 1024
        const val FORMAT_VERSION: Byte = 1
        val MAGIC: ByteArray = "PARSEC1".toByteArray(StandardCharsets.US_ASCII)
        val keyLock = Any()
    }
}
