package com.spiraldine.waiter.data.model

import org.json.JSONArray
import org.json.JSONObject

enum class ShiftStatus {
    OPEN,
    ON_BREAK,
    CLOSED;

    companion object {
        fun fromString(value: String): ShiftStatus {
            return when (value.trim().uppercase()) {
                "ON_BREAK", "BREAK" -> ON_BREAK
                "CLOSED", "ENDED" -> CLOSED
                else -> OPEN
            }
        }
    }
}

enum class ClosingRequestStatus {
    PENDING,
    APPROVED,
    REJECTED,
    CLOSED;

    companion object {
        fun fromString(value: String): ClosingRequestStatus {
            return when (value.trim().lowercase()) {
                "approved" -> APPROVED
                "rejected" -> REJECTED
                "closed" -> CLOSED
                else -> PENDING
            }
        }
    }
}

data class ShiftBreak(
    val startTime: String,
    val endTime: String? = null
) {
    fun toJson(): JSONObject {
        val obj = JSONObject()
        obj.put("startTime", startTime)
        if (endTime != null) obj.put("endTime", endTime)
        return obj
    }

    companion object {
        fun fromJson(json: JSONObject): ShiftBreak {
            return ShiftBreak(
                startTime = json.optString("startTime"),
                endTime = json.optString("endTime").takeIf { it.isNotBlank() }
            )
        }

        fun parseList(jsonString: String): List<ShiftBreak> {
            if (jsonString.isBlank()) return emptyList()
            return try {
                val array = JSONArray(jsonString)
                val list = mutableListOf<ShiftBreak>()
                for (i in 0 until array.length()) {
                    list.add(fromJson(array.getJSONObject(i)))
                }
                list
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun serializeList(breaks: List<ShiftBreak>): String {
            val array = JSONArray()
            breaks.forEach { array.put(it.toJson()) }
            return array.toString()
        }
    }
}

data class WaiterShift(
    val shiftId: String,
    val tenantId: String,
    val branchId: String,
    val staffId: String,
    val staffName: String,
    val role: String = "waiter",
    val status: ShiftStatus = ShiftStatus.OPEN,
    val startTime: String,
    val endTime: String? = null,
    val breaks: List<ShiftBreak> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class ShiftClosingReport(
    val tablesServed: Int = 0,
    val ordersDelivered: Int = 0,
    val revenueCents: Long = 0L,
    val cashTotalCents: Long = 0L,
    val cardTotalCents: Long = 0L,
    val upiTotalCents: Long = 0L,
    val tipsCents: Long = 0L,
    val completedTasks: Int = 0,
    val pendingTasks: Int = 0,
    val incidents: Int = 0,
    val avgServiceTime: String = "—"
)

data class ShiftClosingRequest(
    val requestId: String,
    val tenantId: String,
    val staffId: String,
    val staffName: String,
    val role: String = "waiter",
    val status: ClosingRequestStatus = ClosingRequestStatus.PENDING,
    val createdAt: String,
    val notes: String = "",
    val reviewedBy: String? = null,
    val reviewNotes: String? = null,
    val report: ShiftClosingReport = ShiftClosingReport()
)

data class TableHandoverItem(
    val handoverId: String,
    val handoverBy: String,
    val handoverByName: String,
    val handoverTo: String,
    val handoverToName: String,
    val handoverTime: String,
    val status: String = "Pending", // "Pending", "Accepted", "Rejected"
    val tablesCount: Int = 0,
    val ordersCount: Int = 0,
    val tableIds: List<String> = emptyList(),
    val handoverReason: String = ""
) {
    companion object {
        fun parseStringList(jsonString: String): List<String> {
            if (jsonString.isBlank()) return emptyList()
            return try {
                val array = JSONArray(jsonString)
                val list = mutableListOf<String>()
                for (i in 0 until array.length()) {
                    list.add(array.getString(i))
                }
                list
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun serializeStringList(items: List<String>): String {
            val array = JSONArray()
            items.forEach { array.put(it) }
            return array.toString()
        }
    }
}

data class ShiftColleague(
    val id: String,
    val name: String,
    val role: String
)

data class ShiftStatusResponse(
    val activeShift: WaiterShift?,
    val closingRequest: ShiftClosingRequest?,
    val incomingHandovers: List<TableHandoverItem>,
    val outgoingHandovers: List<TableHandoverItem>,
    val colleagues: List<ShiftColleague>
)

