package com.spiraldine.waiter.data.api

import com.spiraldine.waiter.data.auth.StaffAuthManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * Foundation for authenticated Bearer token API requests to SpiralDine serverless backend.
 */
open class AuthenticatedApiClient(
    private val authManager: StaffAuthManager = StaffAuthManager(),
    private val baseUrl: String = "https://dine.spiralworld.in"
) {
    open suspend fun get(path: String): Result<String> = makeRequest("GET", path, null)

    open suspend fun post(path: String, jsonBody: String): Result<String> = makeRequest("POST", path, jsonBody)

    private suspend fun makeRequest(
        method: String,
        path: String,
        body: String?
    ): Result<String> = withContext(Dispatchers.IO) {
        val tokenResult = authManager.getIdToken(forceRefresh = false)
        if (tokenResult.isFailure) {
            return@withContext Result.failure(
                tokenResult.exceptionOrNull() ?: SecurityException("Unable to acquire Firebase ID token.")
            )
        }

        val token = tokenResult.getOrThrow()
        val urlString = if (path.startsWith("http")) path else "$baseUrl$path"

        var connection: HttpURLConnection? = null
        try {
            val url = URL(urlString)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = method
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                connectTimeout = 15_000
                readTimeout = 15_000

                if (body != null && (method == "POST" || method == "PUT" || method == "PATCH")) {
                    doOutput = true
                    outputStream.use { os ->
                        os.write(body.toByteArray(Charsets.UTF_8))
                    }
                }
            }

            val responseCode = connection.responseCode
            val stream = if (responseCode in 200..299) connection.inputStream else connection.errorStream
            val responseText = stream?.let { BufferedReader(InputStreamReader(it)).use { r -> r.readText() } } ?: ""

            if (responseCode in 200..299) {
                Result.success(responseText)
            } else {
                Result.failure(
                    ApiException(
                        statusCode = responseCode,
                        message = "API request failed with HTTP $responseCode: $responseText",
                        responseBody = responseText
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            connection?.disconnect()
        }
    }
}

class ApiException(
    val statusCode: Int,
    override val message: String,
    val responseBody: String? = null
) : Exception(message)
