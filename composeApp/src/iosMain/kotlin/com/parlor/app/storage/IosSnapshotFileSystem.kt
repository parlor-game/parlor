@file:OptIn(
    kotlinx.cinterop.BetaInteropApi::class,
    kotlinx.cinterop.ExperimentalForeignApi::class,
)

package com.parlor.app.storage

import com.parlor.storage.snapshot.FileBackedSnapshotStore
import com.parlor.storage.snapshot.SnapshotProtectionException
import com.parlor.storage.snapshot.SnapshotProtectionUnavailableException
import com.parlor.storage.snapshot.SnapshotFileSystem
import com.parlor.storage.snapshot.isSafeSnapshotFileName
import com.parlor.storage.snapshot.requireSafeSnapshotFileName
import kotlin.concurrent.Volatile
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.ULongVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.CoreCrypto.CCCrypt
import platform.CoreCrypto.CCHmac
import platform.CoreCrypto.kCCAlgorithmAES
import platform.CoreCrypto.kCCBlockSizeAES128
import platform.CoreCrypto.kCCDecrypt
import platform.CoreCrypto.kCCEncrypt
import platform.CoreCrypto.kCCHmacAlgSHA256
import platform.CoreCrypto.kCCKeySizeAES256
import platform.CoreCrypto.kCCOptionPKCS7Padding
import platform.CoreCrypto.kCCSuccess
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSData
import platform.Foundation.NSDataWritingAtomic
import platform.Foundation.NSDataWritingFileProtectionComplete
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSError
import platform.Foundation.NSFileHandle
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileProtectionComplete
import platform.Foundation.NSFileProtectionKey
import platform.Foundation.NSFileType
import platform.Foundation.NSFileTypeDirectory
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.fileHandleForReadingAtPath
import platform.Foundation.writeToFile
import platform.posix.memcpy

/**
 * iOS snapshot storage with device-only key material and authenticated
 * encryption.
 *
 * AES-256-CBC + HMAC-SHA-256 is used as encrypt-then-MAC with independent keys
 * stored in a non-synchronizing, ThisDeviceOnly Keychain item. Files live in
 * Application Support, are excluded from backup, and use complete iOS Data
 * Protection in addition to application-layer encryption.
 */
internal class IosSnapshotFileSystem(
    private val keychain: IosSnapshotKeychain = IosSnapshotKeychain(),
    private val fileManager: NSFileManager = NSFileManager.defaultManager,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val snapshotKeyReader: () -> ByteArray? = keychain::readExisting,
    private val backupExcluder: (NSURL) -> Unit = ::excludeSnapshotFromBackup,
    private val pathInspector: (String) -> Boolean = { path -> snapshotItemExists(fileManager, path) },
) : SnapshotFileSystem {

    @Volatile
    private var legacyDirectoryConfirmedAbsent: Boolean = false

    /** Resolve the location without creating or qualifying the snapshots directory. */
    private val snapshotDirectoryPath: String by lazy {
        memScoped {
            val error = alloc<ObjCObjectVar<NSError?>>()
            error.value = null
            val root = fileManager.URLForDirectory(
                directory = NSApplicationSupportDirectory,
                inDomain = NSUserDomainMask,
                appropriateForURL = null,
                create = true,
                error = error.ptr,
            ) ?: throw IllegalStateException("Application Support directory unavailable")
            val rootPath = root.path
                ?: throw IllegalStateException("Application Support directory has no path")
            "$rootPath/Parlor/snapshots"
        }
    }

    private val basePath: String by lazy {
        memScoped {
            val directory = snapshotDirectoryPath
            val error = alloc<ObjCObjectVar<NSError?>>()
            val protectionKey = NSFileProtectionKey
                ?: throw IllegalStateException("iOS file-protection key unavailable")
            val completeProtection = NSFileProtectionComplete
                ?: throw IllegalStateException("iOS complete file protection unavailable")
            error.value = null
            if (
                !fileManager.createDirectoryAtPath(
                    path = directory,
                    withIntermediateDirectories = true,
                    attributes = mapOf(protectionKey to completeProtection),
                    error = error.ptr,
                )
            ) {
                throw IllegalStateException("Couldn't create protected snapshot directory")
            }
            backupExcluder(NSURL.fileURLWithPath(directory, isDirectory = true))
            directory
        }
    }

    /** Location used by builds before authenticated storage shipped. */
    private val legacyBasePath: String by lazy {
        memScoped {
            val error = alloc<ObjCObjectVar<NSError?>>()
            error.value = null
            val documents = fileManager.URLForDirectory(
                directory = NSDocumentDirectory,
                inDomain = NSUserDomainMask,
                appropriateForURL = null,
                create = false,
                error = error.ptr,
            ) ?: throw IllegalStateException("Documents directory unavailable")
            val documentsPath = documents.path
                ?: throw IllegalStateException("Documents directory has no path")
            "$documentsPath/snapshots"
        }
    }

    override suspend fun read(name: String): ByteArray? = withContext(dispatcher) {
        requireSafeSnapshotFileName(name)
        readProtectedOrMigrate(name)
    }

    override suspend fun readAuthenticated(name: String): ByteArray? = withContext(dispatcher) {
        requireSafeSnapshotFileName(name)
        readProtectedOrMigrate(name, allowLegacy = false)
    }

    override suspend fun write(name: String, bytes: ByteArray) {
        withContext(dispatcher) {
            requireSafeSnapshotFileName(name)
            if (bytes.size > MAX_PLAINTEXT_SNAPSHOT_BYTES) {
                throw SnapshotProtectionException()
            }
            writeProtected(name, encrypt(name, bytes))
        }
    }

    override suspend fun delete(name: String) {
        withContext(dispatcher) {
            requireSafeSnapshotFileName(name)
            // Discard neither reads secrets nor installs new data. Do not make
            // removal depend on the protection that prevented Retry/Load.
            val path = "$snapshotDirectoryPath/$name"
            deletePathIfPresent(path)
            deleteLegacy(name)
        }
    }

    override suspend fun list(): List<String> = withContext(dispatcher) {
        // Failed migrations remain available for Retry/Discard, but their old
        // plaintext must not retain Documents' default backup eligibility.
        // Protection failure is not an isolated corrupt-record failure.
        val hasLegacyDirectory = legacyDirectoryExists()
        if (hasLegacyDirectory) {
            backupExcluder(NSURL.fileURLWithPath(legacyBasePath, isDirectory = true))
        }
        // listUnfinished() runs on cold start, so upgrade old plaintext even
        // if the user does not open its resume tile. Migrate independently so
        // one damaged legacy record cannot hide every healthy saved game.
        val legacyNames = if (hasLegacyDirectory) {
            listDirectory(legacyBasePath)
                .asSequence()
                .filter(::isSafeSnapshotFileName)
                .filter { it.endsWith(FileBackedSnapshotStore.SUFFIX) }
                .toList()
        } else {
            emptyList()
        }
        migrateSnapshotRecordsIndependently(legacyNames) { readProtectedOrMigrate(it) }
        val protectedNames = listDirectory(basePath).filter(::isSafeSnapshotFileName)
        (legacyNames + protectedNames).distinct()
    }

    private fun readProtectedOrMigrate(name: String, allowLegacy: Boolean = true): ByteArray? {
        if (allowLegacy) excludeLegacyDirectoryFromBackup()
        val path = filePath(name)
        // Only confirmed absence permits legacy fallback; unavailable lookup is opaque IO.
        if (!pathInspector(path)) return if (allowLegacy) migrateLegacy(name) else null

        val protectedBytes = readBytes(path, MAX_PROTECTED_SNAPSHOT_BYTES)
        return when {
            protectedBytes.hasMagic() -> {
                // Current bytes always take precedence; never fall back to
                // legacy after an authentication failure or key unavailability.
                // Keep the already backup-excluded copy on failure/cancellation
                // until a successful read or an explicit Discard can remove it.
                val plaintext = decrypt(name, protectedBytes)
                if (allowLegacy && !legacyDirectoryConfirmedAbsent) deleteLegacy(name)
                plaintext
            }
            allowLegacy && protectedBytes.looksLikeLegacyJson() -> {
                if (protectedBytes.size > MAX_PLAINTEXT_SNAPSHOT_BYTES) {
                    throw SnapshotProtectionException()
                }
                writeProtected(name, encrypt(name, protectedBytes))
                if (!legacyDirectoryConfirmedAbsent) deleteLegacy(name)
                protectedBytes
            }
            else -> throw SnapshotProtectionException()
        }
    }

    /**
     * Bounded one-way upgrade from `Documents/snapshots`.
     *
     * The old plaintext is deleted only after authenticated ciphertext with
     * complete Data Protection has been atomically installed.
     */
    private fun migrateLegacy(name: String): ByteArray? {
        if (!legacyDirectoryExists()) return null
        val legacyPath = "$legacyBasePath/$name"
        if (!pathInspector(legacyPath)) return null
        val plaintext = readBytes(legacyPath, MAX_PLAINTEXT_SNAPSHOT_BYTES)
        if (!plaintext.looksLikeLegacyJson()) throw SnapshotProtectionException()
        writeProtected(name, encrypt(name, plaintext))
        deletePathIfPresent(legacyPath)
        return plaintext
    }

    private fun deleteLegacy(name: String) {
        deletePathIfPresent("$legacyBasePath/$name")
    }

    private fun legacyDirectoryExists(): Boolean {
        if (legacyDirectoryConfirmedAbsent) return false
        val exists = pathInspector(legacyBasePath)
        if (!exists) legacyDirectoryConfirmedAbsent = true
        return exists
    }

    private fun excludeLegacyDirectoryFromBackup() {
        // Reapply on every access while the legacy directory still exists:
        // filesystem operations can recreate the directory or reset its
        // exclusion bit after this instance was made.
        if (legacyDirectoryExists()) {
            backupExcluder(NSURL.fileURLWithPath(legacyBasePath, isDirectory = true))
        }
    }

    private fun readBytes(path: String, maximumBytes: Int): ByteArray {
        return readBoundedSnapshotBytes(path, maximumBytes)
    }

    private fun listDirectory(path: String): List<String> =
        memScoped {
            val error = alloc<ObjCObjectVar<NSError?>>()
            error.value = null
            val contents = fileManager.contentsOfDirectoryAtPath(path, error.ptr)
                ?: throw IllegalStateException("Couldn't list protected snapshots")
            contents
                .mapNotNull { it as? String }
                .filterNot { it.endsWith(".tmp") }
                .filterNot { name -> isDirectoryItem("$path/$name") }
        }

    private fun isDirectoryItem(path: String): Boolean = memScoped {
        val error = alloc<ObjCObjectVar<NSError?>>()
        error.value = null
        val attributes = fileManager.attributesOfItemAtPath(path, error.ptr) ?: return false
        if (error.value != null) return false
        val fileTypeKey = NSFileType ?: return false
        val directoryType = NSFileTypeDirectory ?: return false
        attributes[fileTypeKey] == directoryType
    }

    private fun deletePathIfPresent(path: String) {
        removeSnapshotItemIfPresent(fileManager, path)
    }

    private fun encrypt(name: String, plaintext: ByteArray): ByteArray {
        val keyMaterial = keychain.loadOrCreate()
        val encryptionKey = keyMaterial.copyOfRange(0, AES_KEY_BYTES)
        val macKey = keyMaterial.copyOfRange(AES_KEY_BYTES, IosSnapshotKeychain.KEY_BYTES)
        return try {
            val iv = iosSecureRandomBytes(IV_BYTES)
            val ciphertext = iosAesCbc(kCCEncrypt, encryptionKey, iv, plaintext)
            val header = header()
            val authenticated = header + name.encodeToByteArray() + iv + ciphertext
            val tag = hmacSha256(macKey, authenticated)
            header + iv + ciphertext + tag
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: SnapshotProtectionException) {
            throw failure
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            throw SnapshotProtectionException(cause = failure)
        } finally {
            encryptionKey.fill(0)
            macKey.fill(0)
            keyMaterial.fill(0)
        }
    }

    private fun decrypt(name: String, protectedBytes: ByteArray): ByteArray {
        try {
            var offset = MAGIC.size
            val version = protectedBytes[offset++]
            val ivSize = protectedBytes[offset++].toInt() and UNSIGNED_BYTE_MASK
            if (
                version != FORMAT_VERSION ||
                ivSize != IV_BYTES ||
                protectedBytes.size < offset + ivSize + MAC_BYTES + AES_BLOCK_BYTES
            ) {
                throw SnapshotProtectionException()
            }
            val iv = protectedBytes.copyOfRange(offset, offset + ivSize)
            offset += ivSize
            val ciphertextEnd = protectedBytes.size - MAC_BYTES
            val ciphertext = protectedBytes.copyOfRange(offset, ciphertextEnd)
            val receivedTag = protectedBytes.copyOfRange(ciphertextEnd, protectedBytes.size)
            if (ciphertext.size % AES_BLOCK_BYTES != 0) throw SnapshotProtectionException()

            val keyMaterial = readExistingSnapshotKey() ?: throw SnapshotProtectionException()
            val encryptionKey = keyMaterial.copyOfRange(0, AES_KEY_BYTES)
            val macKey = keyMaterial.copyOfRange(AES_KEY_BYTES, IosSnapshotKeychain.KEY_BYTES)
            return try {
                val authenticated =
                    protectedBytes.copyOfRange(0, MAGIC.size + HEADER_BYTES) +
                        name.encodeToByteArray() +
                        iv +
                        ciphertext
                val expectedTag = hmacSha256(macKey, authenticated)
                try {
                    if (!constantTimeEquals(receivedTag, expectedTag)) {
                        throw SnapshotProtectionException()
                    }
                } finally {
                    expectedTag.fill(0)
                }
                enforceSnapshotPlaintextLimit(
                    iosAesCbc(kCCDecrypt, encryptionKey, iv, ciphertext),
                )
            } finally {
                encryptionKey.fill(0)
                macKey.fill(0)
                keyMaterial.fill(0)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: SnapshotProtectionException) {
            throw failure
        } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
            throw SnapshotProtectionException(cause = failure)
        }
    }

    private fun readExistingSnapshotKey(): ByteArray? = try {
        snapshotKeyReader()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: SnapshotProtectionException) {
        // Invalid/missing key material remains distinct from a failed lookup.
        throw failure
    } catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
        // Keychain unavailability precedes authentication. It cannot prove
        // that the retained ciphertext is corrupt or justify discarding it.
        throw SnapshotProtectionUnavailableException(cause = failure)
    }

    private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray =
        ByteArray(MAC_BYTES).also { mac ->
            key.usePinned { keyPinned ->
                data.usePinned { dataPinned ->
                    mac.usePinned { macPinned ->
                        CCHmac(
                            algorithm = kCCHmacAlgSHA256,
                            key = keyPinned.addressOf(0),
                            keyLength = key.size.toULong(),
                            data = dataPinned.addressOf(0),
                            dataLength = data.size.toULong(),
                            macOut = macPinned.addressOf(0),
                        )
                    }
                }
            }
        }

    private fun writeProtected(name: String, protectedBytes: ByteArray) {
        // filePath(name) ensures basePath is created and verified as excluded
        // from backup; iOS inherits NSURLIsExcludedFromBackupKey from basePath.
        val path = filePath(name)
        val data = protectedBytes.toNSData()
        memScoped {
            val error = alloc<ObjCObjectVar<NSError?>>()
            error.value = null
            val options = NSDataWritingAtomic or NSDataWritingFileProtectionComplete
            if (!data.writeToFile(path, options = options, error = error.ptr)) {
                throw IllegalStateException("Couldn't atomically write protected snapshot")
            }
        }
    }

    private fun filePath(name: String): String = "$basePath/$name"

    private fun header(): ByteArray =
        MAGIC + byteArrayOf(FORMAT_VERSION, IV_BYTES.toByte())

    private fun ByteArray.hasMagic(): Boolean =
        size >= MAGIC.size + HEADER_BYTES && MAGIC.indices.all { this[it] == MAGIC[it] }

    private fun ByteArray.looksLikeLegacyJson(): Boolean =
        firstOrNull { !it.toInt().toChar().isWhitespace() } == '{'.code.toByte()

    private companion object {
        const val UNSIGNED_BYTE_MASK = 0xff
        const val AES_KEY_BYTES = 32
        const val AES_BLOCK_BYTES = 16
        const val IV_BYTES = 16
        const val MAC_BYTES = 32
        const val HEADER_BYTES = 2
        const val MAX_PROTECTED_SNAPSHOT_BYTES = MAX_PLAINTEXT_SNAPSHOT_BYTES + 1024
        const val FORMAT_VERSION: Byte = 1

        val MAGIC: ByteArray = "PARSNAP".encodeToByteArray()
    }
}

internal fun excludeSnapshotFromBackup(url: NSURL) {
    val key = NSURLIsExcludedFromBackupKey
        ?: throw IllegalStateException("iOS backup-exclusion key unavailable")
    memScoped {
        val error = alloc<ObjCObjectVar<NSError?>>()
        error.value = null
        if (!url.setResourceValue(true, forKey = key, error = error.ptr)) {
            throw IllegalStateException("Couldn't exclude protected snapshot from backup")
        }
        // A new URL avoids accepting a resource value cached by the setter.
        val path = url.path ?: throw IllegalStateException("Snapshot URL has no path")
        error.value = null
        val values = NSURL.fileURLWithPath(path).resourceValuesForKeys(listOf(key), error.ptr)
        if (error.value != null || (values?.get(key) as? NSNumber)?.boolValue != true) {
            throw IllegalStateException("Couldn't verify snapshot backup exclusion")
        }
    }
}

/**
 * Reads at most one byte beyond the accepted limit, so an oversized or
 * attacker-modified file can never make Foundation allocate its full length
 * before Parlor rejects it.
 */
internal fun readBoundedSnapshotBytes(path: String, maximumBytes: Int): ByteArray {
    require(maximumBytes >= 0) { "Snapshot byte limit must be non-negative" }
    val handle = NSFileHandle.fileHandleForReadingAtPath(path)
        ?: throw IllegalStateException("Couldn't open protected snapshot")
    return readOwnedSnapshotHandle(handle, maximumBytes)
}

/** Takes exclusive ownership of an open handle, including on invalid input or read failure. */
internal fun readOwnedSnapshotHandle(handle: NSFileHandle, maximumBytes: Int): ByteArray {
    var closeSucceeded = false
    val bytes = try {
        require(maximumBytes >= 0) { "Snapshot byte limit must be non-negative" }
        val data = memScoped {
            val error = alloc<ObjCObjectVar<NSError?>>()
            error.value = null
            // Legacy readDataOfLength raises NSException on I/O errors; those
            // do not become Kotlin exceptions at the Foundation boundary.
            val result = handle.readDataUpToLength(maximumBytes.toULong() + 1uL, error.ptr)
            if (error.value != null || result == null) {
                throw IllegalStateException("Couldn't read protected snapshot")
            }
            result
        }
        if (data.length > maximumBytes.toULong()) throw SnapshotProtectionException()
        data.toByteArray()
    } finally {
        // Do not replace a primary read/validation/cancellation failure with
        // a cleanup error. Report close failure only after a successful read.
        closeSucceeded = memScoped {
            val error = alloc<ObjCObjectVar<NSError?>>()
            error.value = null
            val closed = handle.closeAndReturnError(error.ptr)
            closed && error.value == null
        }
    }
    check(closeSucceeded) { "Couldn't close protected snapshot" }
    return bytes
}

/** CommonCrypto wrapper that passes a null input pointer for an empty payload. */
internal fun iosAesCbc(
    operation: UInt,
    key: ByteArray,
    iv: ByteArray,
    input: ByteArray,
): ByteArray = memScoped {
    val output = ByteArray(input.size + kCCBlockSizeAES128.toInt())
    val moved = alloc<ULongVar>()
    moved.value = 0u
    val status = key.usePinned { keyPinned ->
        iv.usePinned { ivPinned ->
            input.usePinned { inputPinned ->
                output.usePinned { outputPinned ->
                    CCCrypt(
                        op = operation,
                        alg = kCCAlgorithmAES,
                        options = kCCOptionPKCS7Padding,
                        key = keyPinned.addressOf(0),
                        keyLength = kCCKeySizeAES256.toULong(),
                        iv = ivPinned.addressOf(0),
                        dataIn = if (input.isEmpty()) null else inputPinned.addressOf(0),
                        dataInLength = input.size.toULong(),
                        dataOut = outputPinned.addressOf(0),
                        dataOutAvailable = output.size.toULong(),
                        dataOutMoved = moved.ptr,
                    )
                }
            }
        }
    }
    if (status != kCCSuccess) {
        output.fill(0)
        throw SnapshotProtectionException()
    }
    output.copyOf(moved.value.toInt()).also { output.fill(0) }
}

private fun constantTimeEquals(first: ByteArray, second: ByteArray): Boolean {
    var difference = first.size xor second.size
    val size = minOf(first.size, second.size)
    for (index in 0 until size) {
        difference = difference or (first[index].toInt() xor second[index].toInt())
    }
    return difference == 0
}

private fun NSData.toByteArray(): ByteArray {
    val length = this.length.toInt()
    if (length == 0) return ByteArray(0)
    return ByteArray(length).also { result ->
        result.usePinned { pinned ->
            memcpy(pinned.addressOf(0), this.bytes, this.length)
        }
    }
}

private fun ByteArray.toNSData(): NSData {
    if (isEmpty()) return NSData.create(bytes = null, length = 0u)
    return usePinned { pinned ->
        NSData.create(bytes = pinned.addressOf(0), length = size.toULong())
    }
}
