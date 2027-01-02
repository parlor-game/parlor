package com.parlor.app.storage

import com.parlor.storage.snapshot.SnapshotFileSystem
import com.parlor.storage.snapshot.SnapshotProtectionException
import com.parlor.storage.snapshot.SnapshotProtectionUnavailableException
import com.parlor.storage.snapshot.isSafeSnapshotFileName
import com.parlor.storage.snapshot.requireSafeSnapshotFileName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileOutputStream
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.WRITE
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermissions
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Desktop development snapshot storage.
 *
 * Snapshots use AES-256-GCM with a random per-install key kept outside the
 * snapshot directory. On POSIX filesystems the key, lockfile, and snapshot
 * directories are owner-accessible only. Desktop is not a first-release target:
 * without an OS credential-store integration, another process running as the
 * same user can still read the key. This is materially safer than plaintext but
 * not equivalent to Android Keystore or iOS Keychain.
 */
class DesktopSnapshotFileSystem(
    private val baseDir: Path = Path.of(System.getProperty("user.home"), ".parlor", "snapshots"),
    private val keyPath: Path = baseDir.resolveSibling(KEY_FILE_NAME),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    eagerlyCreateDirectory: Boolean = true,
) : SnapshotFileSystem {

    private data class CachedDesktopKey(
        val key: SecretKey,
        val lastModifiedMillis: Long,
        val size: Long,
    )

    @Volatile
    private var cachedKey: CachedDesktopKey? = null

    init {
        if (eagerlyCreateDirectory) {
            ensureOwnerOnlyDirectory(baseDir)
        }
    }

    override suspend fun read(name: String): ByteArray? = withContext(ioDispatcher) {
        readProtectedOrMigrate(name, allowLegacy = true)
    }

    override suspend fun readAuthenticated(name: String): ByteArray? = withContext(ioDispatcher) {
        readProtectedOrMigrate(name, allowLegacy = false)
    }

    private fun readProtectedOrMigrate(name: String, allowLegacy: Boolean): ByteArray? {
        requireSafeSnapshotFileName(name)
        val path = baseDir.resolve(name)
        if (!Files.exists(path)) return null
        if (!Files.isRegularFile(path) || Files.size(path) > MAX_PROTECTED_SNAPSHOT_BYTES) {
            throw SnapshotProtectionException()
        }
        val protectedBytes = Files.readAllBytes(path)
        return when {
            protectedBytes.hasMagic() -> decrypt(name, protectedBytes)
            allowLegacy && protectedBytes.looksLikeLegacyJson() -> {
                if (protectedBytes.size > MAX_PLAINTEXT_SNAPSHOT_BYTES) {
                    throw SnapshotProtectionException()
                }
                atomicWrite(path, encrypt(name, protectedBytes))
                protectedBytes
            }
            else -> throw SnapshotProtectionException()
        }
    }

    override suspend fun write(name: String, bytes: ByteArray) {
        withContext(ioDispatcher) {
            requireSafeSnapshotFileName(name)
            if (bytes.size > MAX_PLAINTEXT_SNAPSHOT_BYTES) {
                throw SnapshotProtectionException()
            }
            val target = baseDir.resolve(name)
            atomicWrite(target, encrypt(name, bytes))
        }
    }

    override suspend fun delete(name: String) {
        withContext(ioDispatcher) {
            requireSafeSnapshotFileName(name)
            Files.deleteIfExists(baseDir.resolve(name))
            Files.deleteIfExists(baseDir.resolve("$name.tmp"))
        }
    }

    override suspend fun list(): List<String> = withContext(ioDispatcher) {
        if (!Files.isDirectory(baseDir)) return@withContext emptyList()
        Files.list(baseDir).use { stream ->
            stream
                .filter { Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS) }
                .map { it.fileName.toString() }
                .filter(::isSafeSnapshotFileName)
                .filter { !it.endsWith(".tmp") }
                .toList()
        }
    }

    private fun encrypt(name: String, plaintext: ByteArray): ByteArray {
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, snapshotKey())
            cipher.updateAAD(aad(name))
            val ciphertext = cipher.doFinal(plaintext)
            val iv = cipher.iv
            check(iv.size == GCM_IV_BYTES)
            return ByteArray(MAGIC.size + HEADER_BYTES + iv.size + ciphertext.size).also { result ->
                var offset = 0
                MAGIC.copyInto(result, offset)
                offset += MAGIC.size
                result[offset++] = FORMAT_VERSION
                result[offset++] = iv.size.toByte()
                iv.copyInto(result, offset)
                offset += iv.size
                ciphertext.copyInto(result, offset)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: SnapshotProtectionException) {
            throw failure
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            throw SnapshotProtectionUnavailableException(cause = failure)
        }
    }

    private fun decrypt(name: String, protectedBytes: ByteArray): ByteArray {
        try {
            var offset = MAGIC.size
            val version = protectedBytes[offset++]
            val ivSize = protectedBytes[offset++].toInt() and UNSIGNED_BYTE_MASK
            if (
                version != FORMAT_VERSION ||
                ivSize != GCM_IV_BYTES ||
                !hasCompleteGcmPayload(
                    recordSize = protectedBytes.size,
                    payloadOffset = offset,
                    nonceBytes = ivSize,
                    tagBytes = GCM_TAG_BYTES,
                )
            ) {
                throw SnapshotProtectionException()
            }
            val iv = protectedBytes.copyOfRange(offset, offset + ivSize)
            offset += ivSize
            val ciphertext = protectedBytes.copyOfRange(offset, protectedBytes.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, snapshotKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(aad(name))
            return enforceSnapshotPlaintextLimit(cipher.doFinal(ciphertext))
        } catch (failure: AEADBadTagException) {
            throw SnapshotProtectionException(cause = failure)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: SnapshotProtectionException) {
            throw failure
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            throw SnapshotProtectionUnavailableException(cause = failure)
        }
    }

    private fun snapshotKey(): SecretKey {
        val current = cachedKey
        if (current != null && isCachedKeyFresh(current)) {
            return current.key
        }
        return loadOrRefreshSnapshotKey()
    }

    private fun isCachedKeyFresh(cached: CachedDesktopKey): Boolean = try {
        val attributes = Files.readAttributes(keyPath, BasicFileAttributes::class.java)
        attributes.isRegularFile &&
            attributes.size() == cached.size &&
            attributes.lastModifiedTime().toMillis() == cached.lastModifiedMillis
    } catch (_: IOException) {
        false
    }

    @Synchronized
    private fun loadOrRefreshSnapshotKey(): SecretKey {
        val existing = cachedKey
        if (existing != null && isCachedKeyFresh(existing)) {
            return existing.key
        }
        if (Files.exists(keyPath)) return keyFromDiskAndCache()

        keyPath.parent?.let(::ensureOwnerOnlyDirectory)
        val lockPath = keyPath.resolveSibling("$KEY_FILE_NAME.lock")
        openOwnerOnlyLockChannel(lockPath).use { channel ->
            channel.lock().use {
                if (Files.exists(keyPath)) return keyFromDiskAndCache()
                createSnapshotKey()
            }
        }
        return keyFromDiskAndCache()
    }

    private fun createSnapshotKey() {
        val keyBytes = ByteArray(KEY_BYTES).also(SecureRandom()::nextBytes)
        val temporaryKey = keyPath.resolveSibling("$KEY_FILE_NAME.${UUID.randomUUID()}.tmp")
        try {
            createOwnerOnlyFile(temporaryKey)
            FileOutputStream(temporaryKey.toFile()).use { output ->
                output.write(keyBytes)
                output.fd.sync()
            }
            try {
                Files.move(temporaryKey, keyPath, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporaryKey, keyPath)
            }
        } finally {
            Files.deleteIfExists(temporaryKey)
            keyBytes.fill(0)
        }
    }

    private fun keyFromDiskAndCache(): SecretKey {
        val attributes = Files.readAttributes(keyPath, BasicFileAttributes::class.java)
        val keyBytes = Files.readAllBytes(keyPath)
        if (keyBytes.size != KEY_BYTES) {
            keyBytes.fill(0)
            cachedKey = null
            throw SnapshotProtectionException()
        }
        return try {
            val secretKey = SecretKeySpec(keyBytes, "AES")
            cachedKey = CachedDesktopKey(
                key = secretKey,
                lastModifiedMillis = attributes.lastModifiedTime().toMillis(),
                size = attributes.size(),
            )
            secretKey
        } finally {
            keyBytes.fill(0)
        }
    }

    private fun ensureOwnerOnlyDirectory(directory: Path) {
        if (Files.isDirectory(directory)) return
        if (isPosixFileSystem()) {
            Files.createDirectories(
                directory,
                PosixFilePermissions.asFileAttribute(OWNER_ONLY_DIR_PERMISSIONS),
            )
        } else {
            Files.createDirectories(directory)
        }
    }

    private fun openOwnerOnlyLockChannel(lockPath: Path): FileChannel =
        if (isPosixFileSystem()) {
            FileChannel.open(
                lockPath,
                setOf(CREATE, WRITE),
                PosixFilePermissions.asFileAttribute(OWNER_ONLY_FILE_PERMISSIONS),
            )
        } else {
            FileChannel.open(lockPath, CREATE, WRITE)
        }

    private fun createOwnerOnlyFile(path: Path) {
        Files.deleteIfExists(path)
        if (isPosixFileSystem()) {
            Files.createFile(path, PosixFilePermissions.asFileAttribute(OWNER_ONLY_FILE_PERMISSIONS))
        } else {
            Files.createFile(path)
        }
    }

    private fun isPosixFileSystem(): Boolean =
        FileSystems.getDefault().supportedFileAttributeViews().contains("posix")

    private fun aad(name: String): ByteArray =
        MAGIC + name.toByteArray(StandardCharsets.UTF_8)

    private fun atomicWrite(target: Path, protectedBytes: ByteArray) {
        ensureOwnerOnlyDirectory(baseDir)
        val tmp = baseDir.resolve("${target.fileName}.${UUID.randomUUID()}.tmp")
        try {
            createOwnerOnlyFile(tmp)
            FileOutputStream(tmp.toFile()).use { output ->
                output.write(protectedBytes)
                output.fd.sync()
            }
            try {
                Files.move(
                    tmp,
                    target,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(tmp)
        }
    }

    private fun ByteArray.hasMagic(): Boolean =
        size >= MAGIC.size + HEADER_BYTES && MAGIC.indices.all { this[it] == MAGIC[it] }

    private fun ByteArray.looksLikeLegacyJson(): Boolean =
        firstOrNull { !it.toInt().toChar().isWhitespace() } == '{'.code.toByte()

    private companion object {
        const val KEY_FILE_NAME = "snapshot-key-v1.bin"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val UNSIGNED_BYTE_MASK = 0xff
        const val KEY_BYTES = 32
        const val GCM_IV_BYTES = 12
        const val GCM_TAG_BYTES = 16
        const val GCM_TAG_BITS = GCM_TAG_BYTES * 8
        const val HEADER_BYTES = 2
        const val MAX_PROTECTED_SNAPSHOT_BYTES = MAX_PLAINTEXT_SNAPSHOT_BYTES + 1024
        const val FORMAT_VERSION: Byte = 1

        val MAGIC: ByteArray = "PARSNAP".toByteArray(StandardCharsets.US_ASCII)
        val OWNER_ONLY_FILE_PERMISSIONS: Set<PosixFilePermission> = setOf(
            PosixFilePermission.OWNER_READ,
            PosixFilePermission.OWNER_WRITE,
        )
        val OWNER_ONLY_DIR_PERMISSIONS: Set<PosixFilePermission> = setOf(
            PosixFilePermission.OWNER_READ,
            PosixFilePermission.OWNER_WRITE,
            PosixFilePermission.OWNER_EXECUTE,
        )
    }
}
