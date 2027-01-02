package com.parlor.content.datasource

import com.parlor.content.schema.CaseSummary
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.GameId
import com.parlor.core.result.NetworkError
import com.parlor.core.result.Result
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class OfflineRemoteCaseDataSourceTest {

    @Test
    fun bundled_only_policy_reports_remote_as_unreachable() = runTest {
        val source = OfflineRemoteCaseDataSource()

        assertEquals(
            Result.Failure(NetworkError.Unreachable),
            source.listCases(GameId("whodunit")),
        )
        assertEquals(
            Result.Failure(NetworkError.Unreachable),
            source.fetchCase(CaseId("last-dinner")),
        )
    }

    @Test
    fun ktor_source_maps_non_success_status_before_deserializing_error_body() = runTest {
        suspend fun fetch(status: HttpStatusCode): Result<*, NetworkError> {
            val client = HttpClient(MockEngine { respond("not-json", status = status) })
            return try {
                KtorRemoteCaseDataSource(client, "https://content.test")
                    .fetchCase(CaseId("missing"))
            } finally {
                client.close()
            }
        }

        assertEquals(
            Result.Failure(NetworkError.Unauthorized),
            fetch(HttpStatusCode.Unauthorized),
        )
        assertEquals(
            Result.Failure(NetworkError.Server(503)),
            fetch(HttpStatusCode.ServiceUnavailable),
        )
    }

    @Test
    fun ktor_source_propagates_structured_cancellation() = runTest {
        val client = HttpClient(
            MockEngine {
                throw CancellationException("request cancelled")
            },
        )
        val source = KtorRemoteCaseDataSource(client, "https://content.test")

        try {
            assertFailsWith<CancellationException> {
                source.fetchCase(CaseId("cancelled"))
            }
            assertFailsWith<CancellationException> {
                source.listCases(GameId("whodunit"))
            }
        } finally {
            client.close()
        }
    }

    @Test
    fun ktor_source_rejects_oversized_chunked_bodies_before_json_decode() = runTest {
        val client = HttpClient(
            MockEngine {
                respond(ByteReadChannel(ByteArray(MAX_CASE_RESPONSE_BYTES + 1) { 'x'.code.toByte() }))
            },
        )
        val source = KtorRemoteCaseDataSource(client, "https://content.test")

        try {
            assertEquals(
                Result.Failure(NetworkError.Serialization("response exceeds byte limit")),
                source.fetchCase(CaseId("oversized")),
            )
        } finally {
            client.close()
        }
    }

    @Test
    fun ktor_source_rejects_malformed_utf8_before_json_interpretation() = runTest {
        val malformed = byteArrayOf(
            '{'.code.toByte(),
            '"'.code.toByte(),
            'x'.code.toByte(),
            '"'.code.toByte(),
            ':'.code.toByte(),
            '"'.code.toByte(),
            0xC3.toByte(),
            '"'.code.toByte(),
            '}'.code.toByte(),
        )
        val client = HttpClient(MockEngine { respond(ByteReadChannel(malformed)) })
        val source = KtorRemoteCaseDataSource(client, "https://content.test")

        try {
            assertEquals(
                Result.Failure(NetworkError.Serialization("response is not valid UTF-8")),
                source.fetchCase(CaseId("malformed")),
            )
        } finally {
            client.close()
        }
    }

    @Test
    fun ktor_source_does_not_convert_fatal_errors_into_network_failures() = runTest {
        val client = HttpClient(MockEngine { throw AssertionError("fatal adapter bug") })
        val source = KtorRemoteCaseDataSource(client, "https://content.test")

        try {
            assertFailsWith<AssertionError> {
                source.fetchCase(CaseId("fatal"))
            }
        } finally {
            client.close()
        }
    }

    @Test
    fun ktor_source_rejects_path_unsafe_ids_before_request() = runTest {
        val client = HttpClient(MockEngine { error("request must not be made") })
        val source = KtorRemoteCaseDataSource(client, "https://content.test")
        try {
            assertEquals(
                Result.Failure(NetworkError.Serialization("invalid case id")),
                source.fetchCase(CaseId("../secrets")),
            )
            assertEquals(
                Result.Failure(NetworkError.Serialization("invalid game id")),
                source.listCases(GameId("../whodunit")),
            )
        } finally {
            client.close()
        }
    }

    @Test
    fun ktor_source_validates_https_base_url_and_normalizes_trailing_slash() = runTest {
        val client = HttpClient(
            MockEngine { request ->
                assertEquals("https://content.test/games/whodunit/cases", request.url.toString())
                respond("[]", status = HttpStatusCode.OK)
            },
        )
        try {
            assertFailsWith<IllegalArgumentException> {
                KtorRemoteCaseDataSource(client, "http://content.test")
            }
            assertFailsWith<IllegalArgumentException> {
                KtorRemoteCaseDataSource(client, "https://")
            }
            val source = KtorRemoteCaseDataSource(client, "https://content.test///")
            assertEquals(Result.Success(emptyList<CaseSummary>()), source.listCases(GameId("whodunit")))
        } finally {
            client.close()
        }
    }

    @Test
    fun ktor_source_rejects_deeply_nested_json_and_oversized_content_length() = runTest {
        val deep = "[".repeat(4_096) + "0" + "]".repeat(4_096)
        val deepClient = HttpClient(MockEngine { respond(deep, status = HttpStatusCode.OK) })
        try {
            val source = KtorRemoteCaseDataSource(deepClient, "https://content.test")
            assertEquals(
                Result.Failure(NetworkError.Serialization("response exceeds JSON nesting limit")),
                source.fetchCase(CaseId("nested")),
            )
        } finally {
            deepClient.close()
        }

        val oversizedHeaderClient = HttpClient(
            MockEngine {
                respond(
                    content = ByteReadChannel(byteArrayOf('{'.code.toByte(), '}'.code.toByte())),
                    status = HttpStatusCode.OK,
                    headers = headersOf(
                        HttpHeaders.ContentLength,
                        (MAX_CASE_RESPONSE_BYTES + 1).toString(),
                    ),
                )
            },
        )
        try {
            val source = KtorRemoteCaseDataSource(oversizedHeaderClient, "https://content.test")
            assertEquals(
                Result.Failure(NetworkError.Serialization("response exceeds byte limit")),
                source.fetchCase(CaseId("too-big")),
            )
        } finally {
            oversizedHeaderClient.close()
        }
    }
}
