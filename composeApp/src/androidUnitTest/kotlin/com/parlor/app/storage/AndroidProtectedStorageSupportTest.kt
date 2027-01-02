package com.parlor.app.storage

import java.security.Key
import java.security.UnrecoverableKeyException
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame

class AndroidProtectedStorageSupportTest {

    @Test
    fun cachesLoadedSecretKeyPerAliasWithoutReloading() {
        val cache = ConcurrentHashMap<String, SecretKey>()
        val expected = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
        var loads = 0
        var generations = 0
        val lock = Any()

        val first = loadOrCreateCachedKey(
            alias = "snapshot-alias",
            lock = lock,
            cache = cache,
            loadExisting = {
                loads++
                expected
            },
            generate = {
                generations++
                SecretKeySpec(ByteArray(32), "AES")
            },
        )
        val second = loadOrCreateCachedKey(
            alias = "snapshot-alias",
            lock = lock,
            cache = cache,
            loadExisting = {
                loads++
                expected
            },
            generate = {
                generations++
                SecretKeySpec(ByteArray(32), "AES")
            },
        )

        assertSame(expected, first)
        assertSame(expected, second)
        assertEquals(1, loads)
        assertEquals(0, generations)
    }

    @Test
    fun generatesOnceWhenAliasIsAbsentAndCachesResult() {
        val cache = ConcurrentHashMap<String, SecretKey>()
        val generated = SecretKeySpec(ByteArray(32) { 7 }, "AES")
        var loads = 0
        var generations = 0
        val lock = Any()

        val first = loadOrCreateCachedKey(
            alias = "missing-alias",
            lock = lock,
            cache = cache,
            loadExisting = {
                loads++
                null
            },
            generate = {
                generations++
                generated
            },
        )
        val second = loadOrCreateCachedKey(
            alias = "missing-alias",
            lock = lock,
            cache = cache,
            loadExisting = {
                loads++
                null
            },
            generate = {
                generations++
                SecretKeySpec(ByteArray(32), "AES")
            },
        )

        assertSame(generated, first)
        assertSame(generated, second)
        assertEquals(1, loads)
        assertEquals(1, generations)
    }

    @Test
    fun rejectsNonSecretKeyEntryWithoutOverwritingAlias() {
        val cache = ConcurrentHashMap<String, SecretKey>()
        val foreignKey = object : Key {
            override fun getAlgorithm(): String = "RSA"
            override fun getFormat(): String = "X.509"
            override fun getEncoded(): ByteArray = ByteArray(0)
        }
        var generations = 0

        assertFailsWith<IllegalStateException> {
            loadOrCreateCachedKey(
                alias = "foreign-alias",
                lock = Any(),
                cache = cache,
                loadExisting = { foreignKey },
                generate = {
                    generations++
                    SecretKeySpec(ByteArray(32), "AES")
                },
            )
        }
        assertEquals(0, generations)
        assertFalse(cache.containsKey("foreign-alias"))
    }

    @Test
    fun propagatesUnrecoverableKeyWithoutGeneratingReplacement() {
        val cache = ConcurrentHashMap<String, SecretKey>()
        var generations = 0

        assertFailsWith<UnrecoverableKeyException> {
            loadOrCreateCachedKey(
                alias = "broken-alias",
                lock = Any(),
                cache = cache,
                loadExisting = { throw UnrecoverableKeyException("invalidated") },
                generate = {
                    generations++
                    SecretKeySpec(ByteArray(32), "AES")
                },
            )
        }
        assertEquals(0, generations)
        assertFalse(cache.containsKey("broken-alias"))
    }
}
