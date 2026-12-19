package com.evervault.sdk.core

import com.evervault.sdk.core.keys.CageKey
import io.ktor.client.HttpClient
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal class HttpKeysLoader(private val url: String) {
    private var activeTask: kotlinx.coroutines.Deferred<CageKey>? = null
    private var cachedKey: CageKey? = null

    private val httpClient = HttpClient {
        defaultRequest {
            header(HttpHeaders.ContentType, "application/json")
        }
    }

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun loadKeys(): CageKey {
        activeTask?.let {
            return it.await()
        }

        val task = coroutineScope {
            async {
                cachedKey?.let {
                    activeTask = null
                    return@async it
                }

                try {
                    val result = fetchKeys()
                    activeTask = null
                    return@async result
                } catch (error: Error) {
                    activeTask = null
                    throw error
                }
            }
        }

        activeTask = task

        return task.await()
    }

    private suspend fun fetchKeys(): CageKey {

        val response: HttpResponse = httpClient.get(url)

        if (response.status != HttpStatusCode.OK) {
            throw Error("Failed to fetch keys. Status code: ${response.status}")
        }

        val responseBody = response.bodyAsText()
        val cageKeyBody = json.decodeFromString<CageKeyBody>(responseBody)
        return CageKey(
            ecdhP256Key = cageKeyBody.ecdhP256Key,
            ecdhP256KeyUncompressed = cageKeyBody.ecdhP256KeyUncompressed,
            isDebugMode = response.headers["X-Evervault-Inputs-Debug-Mode"] == "true",
            ecdhP384Key = cageKeyBody.ecdhP384Key,
            ecdhP384KeyUncompressed = cageKeyBody.ecdhP384KeyUncompressed
        )
    }
}

@Serializable
private data class CageKeyBody(
    val ecdhP256Key: String? = null,
    val ecdhP256KeyUncompressed: String? = null,
    val ecdhP384Key: String? = null,
    val ecdhP384KeyUncompressed: String? = null
)
