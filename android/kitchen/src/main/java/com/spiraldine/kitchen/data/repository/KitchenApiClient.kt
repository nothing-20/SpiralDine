package com.spiraldine.kitchen.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

sealed class KitchenApiResult {
    data class Success(
        val orderId: String,
        val orderItemId: String?,
        val newStatus: String,
        val orderStatus: String?,
        val orderVersion: Long?
    ) : KitchenApiResult()

    data class Conflict409(
        val message: String,
        val currentStatus: String?
    ) : KitchenApiResult()

    data class Unauthorized401(val message: String) : KitchenApiResult()
    data class Forbidden403(val message: String) : KitchenApiResult()
    data class PermanentError(val statusCode: Int, val message: String) : KitchenApiResult()
    data class NetworkError(val message: String, val isRetryable: Boolean = true) : KitchenApiResult()
}

data class WalkInOrderItemInput(
    val itemId: String,
    val name: String,
    val count: Int,
    val notes: String? = null,
    val price: Double = 0.0,
    val isVeg: Boolean = true,
    val station: String? = null
)

sealed class CreateOrderApiResult {
    data class Success(val orderId: String, val kotTicketId: String?) : CreateOrderApiResult()
    data class Unauthorized401(val message: String) : CreateOrderApiResult()
    data class Forbidden403(val message: String) : CreateOrderApiResult()
    data class PermanentError(val statusCode: Int, val message: String) : CreateOrderApiResult()
    data class NetworkError(val message: String) : CreateOrderApiResult()
}

sealed class ReprintApiResult {
    data class Success(
        val orderId: String,
        val ticketId: String,
        val targetStation: String,
        val printJobsCount: Int
    ) : ReprintApiResult()

    data class Error(val statusCode: Int, val message: String) : ReprintApiResult()
    data class NetworkError(val message: String) : ReprintApiResult()
}

open class KitchenApiClient(
    private val baseUrl: String = "https://dine.spiralworld.in"
) {

    open suspend fun updateItemStatus(
        tenantId: String,
        orderId: String,
        orderItemId: String,
        status: String,
        ifMatchStatus: String?,
        reason: String? = null,
        idToken: String
    ): KitchenApiResult = withContext(Dispatchers.IO) {
        val endpointUrl = "$baseUrl/api/orders/$orderId/items/$orderItemId/status"
        try {
            val url = URL(endpointUrl)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "PATCH"
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Authorization", "Bearer $idToken")
                doOutput = true
                connectTimeout = 10000
                readTimeout = 15000
            }

            val payload = JSONObject().apply {
                put("tenantId", tenantId)
                put("status", status)
                if (!ifMatchStatus.isNullOrBlank()) {
                    put("ifMatchStatus", ifMatchStatus)
                }
                if (!reason.isNullOrBlank()) {
                    put("reason", reason)
                }
            }

            OutputStreamWriter(conn.outputStream, "UTF-8").use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val responseCode = conn.responseCode
            val responseText = readResponse(conn)

            when (responseCode) {
                200, 201 -> {
                    val json = JSONObject(responseText)
                    KitchenApiResult.Success(
                        orderId = if (json.has("orderId")) json.getString("orderId") else orderId,
                        orderItemId = if (json.has("orderItemId")) json.getString("orderItemId") else orderItemId,
                        newStatus = if (json.has("newStatus")) json.getString("newStatus") else status,
                        orderStatus = if (json.has("orderStatus")) json.getString("orderStatus") else null,
                        orderVersion = if (json.has("orderVersion")) json.optLong("orderVersion") else null
                    )
                }
                409 -> {
                    val json = try { JSONObject(responseText) } catch (_: Exception) { JSONObject() }
                    KitchenApiResult.Conflict409(
                        message = if (json.has("error")) json.getString("error") else "Status conflict (409)",
                        currentStatus = if (json.has("currentStatus")) json.getString("currentStatus") else null
                    )
                }
                401 -> KitchenApiResult.Unauthorized401("Unauthorized: $responseText")
                403 -> KitchenApiResult.Forbidden403("Forbidden: $responseText")
                in 400..499 -> KitchenApiResult.PermanentError(responseCode, "Client error $responseCode: $responseText")
                in 500..599 -> KitchenApiResult.NetworkError("Server error $responseCode: $responseText", isRetryable = true)
                else -> KitchenApiResult.NetworkError("Unexpected response code: $responseCode")
            }
        } catch (e: Exception) {
            KitchenApiResult.NetworkError("Network error: ${e.message}", isRetryable = true)
        }
    }

    open suspend fun createWalkInOrder(
        tenantId: String,
        branchId: String,
        tableNumber: String,
        tableName: String? = null,
        diningOption: String = "dine_in",
        customerName: String? = null,
        phone: String? = null,
        items: List<WalkInOrderItemInput>,
        kitchenNotes: String? = null,
        idToken: String
    ): CreateOrderApiResult = withContext(Dispatchers.IO) {
        val endpointUrl = "$baseUrl/api/orders/create"
        try {
            val url = URL(endpointUrl)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Authorization", "Bearer $idToken")
                doOutput = true
                connectTimeout = 10000
                readTimeout = 15000
            }

            val itemsArray = JSONArray()
            items.forEach { item ->
                val obj = JSONObject().apply {
                    put("itemId", item.itemId)
                    put("name", item.name)
                    put("count", item.count)
                    put("price", item.price)
                    put("isVeg", item.isVeg)
                    if (!item.notes.isNullOrBlank()) put("notes", item.notes)
                    if (!item.station.isNullOrBlank()) put("station", item.station)
                }
                itemsArray.put(obj)
            }

            val payload = JSONObject().apply {
                put("tenantId", tenantId)
                put("branchId", branchId)
                put("tableNumber", tableNumber)
                if (!tableName.isNullOrBlank()) put("tableName", tableName)
                put("orderType", diningOption)
                if (!customerName.isNullOrBlank()) put("customerName", customerName)
                if (!phone.isNullOrBlank()) put("phone", phone)
                put("items", itemsArray)
                if (!kitchenNotes.isNullOrBlank()) put("specialInstructions", kitchenNotes)
            }

            OutputStreamWriter(conn.outputStream, "UTF-8").use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val responseCode = conn.responseCode
            val responseText = readResponse(conn)

            when (responseCode) {
                200, 201 -> {
                    val json = JSONObject(responseText)
                    val orderId = if (json.has("orderId")) json.getString("orderId") else ""
                    val kotTicketId = if (json.has("kotTicketId") && !json.isNull("kotTicketId")) json.getString("kotTicketId") else null
                    CreateOrderApiResult.Success(orderId, kotTicketId)
                }
                401 -> CreateOrderApiResult.Unauthorized401("Unauthorized: $responseText")
                403 -> CreateOrderApiResult.Forbidden403("Forbidden: $responseText")
                in 400..499 -> CreateOrderApiResult.PermanentError(responseCode, "Client error $responseCode: $responseText")
                else -> CreateOrderApiResult.NetworkError("Server error $responseCode: $responseText")
            }
        } catch (e: Exception) {
            CreateOrderApiResult.NetworkError("Network error: ${e.message}")
        }
    }

    open suspend fun updateBulkItemStatus(
        tenantId: String,
        orderId: String,
        orderItemIds: List<String>,
        status: String,
        idToken: String
    ): KitchenApiResult = withContext(Dispatchers.IO) {
        val endpointUrl = "$baseUrl/api/orders/$orderId/items/bulk-status"
        try {
            val url = URL(endpointUrl)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "PATCH"
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Authorization", "Bearer $idToken")
                doOutput = true
                connectTimeout = 10000
                readTimeout = 15000
            }

            val itemIdsArray = JSONArray()
            orderItemIds.forEach { itemIdsArray.put(it) }

            val payload = JSONObject().apply {
                put("tenantId", tenantId)
                put("status", status)
                put("orderItemIds", itemIdsArray)
            }

            OutputStreamWriter(conn.outputStream, "UTF-8").use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val responseCode = conn.responseCode
            val responseText = readResponse(conn)

            when (responseCode) {
                200, 201 -> {
                    val json = JSONObject(responseText)
                    KitchenApiResult.Success(
                        orderId = if (json.has("orderId")) json.getString("orderId") else orderId,
                        orderItemId = null,
                        newStatus = status,
                        orderStatus = if (json.has("orderStatus")) json.getString("orderStatus") else null,
                        orderVersion = if (json.has("orderVersion")) json.optLong("orderVersion") else null
                    )
                }
                409 -> {
                    val json = try { JSONObject(responseText) } catch (_: Exception) { JSONObject() }
                    KitchenApiResult.Conflict409(
                        message = if (json.has("error")) json.getString("error") else "Bulk status conflict (409)",
                        currentStatus = null
                    )
                }
                401 -> KitchenApiResult.Unauthorized401("Unauthorized: $responseText")
                403 -> KitchenApiResult.Forbidden403("Forbidden: $responseText")
                in 400..499 -> KitchenApiResult.PermanentError(responseCode, "Client error $responseCode: $responseText")
                in 500..599 -> KitchenApiResult.NetworkError("Server error $responseCode: $responseText", isRetryable = true)
                else -> KitchenApiResult.NetworkError("Unexpected response code: $responseCode")
            }
        } catch (e: Exception) {
            KitchenApiResult.NetworkError("Network error: ${e.message}", isRetryable = true)
        }
    }

    open suspend fun reprintKot(
        tenantId: String,
        orderId: String,
        ticketId: String? = null,
        station: String = "ALL",
        reason: String? = null,
        idToken: String
    ): ReprintApiResult = withContext(Dispatchers.IO) {
        try {
            val url = URL("$baseUrl/api/orders/$orderId/kot/reprint")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8000
                readTimeout = 8000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $idToken")
            }

            val payload = JSONObject().apply {
                put("tenantId", tenantId)
                if (!ticketId.isNullOrBlank()) put("ticketId", ticketId)
                put("station", station)
                if (!reason.isNullOrBlank()) put("reason", reason)
            }

            OutputStreamWriter(conn.outputStream, "UTF-8").use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val responseCode = conn.responseCode
            val responseText = readResponse(conn)

            when (responseCode) {
                200, 201 -> {
                    val json = JSONObject(responseText)
                    ReprintApiResult.Success(
                        orderId = if (json.has("orderId")) json.getString("orderId") else orderId,
                        ticketId = if (json.has("ticketId")) json.getString("ticketId") else (ticketId ?: ""),
                        targetStation = if (json.has("targetStation")) json.getString("targetStation") else station,
                        printJobsCount = if (json.has("printJobsCount")) json.getInt("printJobsCount") else 1
                    )
                }
                in 400..499 -> {
                    val json = try { JSONObject(responseText) } catch (_: Exception) { JSONObject() }
                    val msg = if (json.has("error")) json.getString("error") else responseText
                    ReprintApiResult.Error(responseCode, msg)
                }
                else -> ReprintApiResult.NetworkError("Server error $responseCode: $responseText")
            }
        } catch (e: Exception) {
            ReprintApiResult.NetworkError("Network error: ${e.message}")
        }
    }

    private fun readResponse(conn: HttpURLConnection): String {
        val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        if (stream == null) return ""
        return BufferedReader(InputStreamReader(stream, "UTF-8")).use { reader ->
            val builder = StringBuilder()
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                builder.append(line).append('\n')
            }
            builder.toString().trim()
        }
    }
}
