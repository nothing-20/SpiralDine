package com.spiraldine.printbridge.sync

import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.spiraldine.printbridge.data.EnqueueResult
import com.spiraldine.printbridge.data.PrintJobRepository
import com.spiraldine.printbridge.model.KotItem
import com.spiraldine.printbridge.model.KotTicket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

import android.util.Log
import kotlinx.coroutines.SupervisorJob

/**
 * Real-time listener for canonical SpiralDine Kitchen Order Tickets.
 *
 * Requirements addressed:
 * - Subscribes strictly to restaurants/{tenantId}/kitchenTickets
 * - Guarantees tenant isolation
 * - Avoids reprinting historical tickets when starting up
 * - Idempotently enqueues new tickets using deterministic identifiers
 * - Handles supplementary KOT rounds cleanly
 * - Clean listener removal on teardown
 */
class KotFirestoreListener(
    private val tenantId: String,
    private val printJobRepository: PrintJobRepository,
    private val firestoreProvider: () -> FirebaseFirestore = { FirebaseFirestore.getInstance() },
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
    private val onSyncStateChanged: (SyncState) -> Unit = {}
) {

    sealed interface SyncState {
        data object Listening : SyncState
        data class Error(val message: String) : SyncState
        data object Stopped : SyncState
    }


    private var ticketsRegistration: ListenerRegistration? = null
    private var printJobsRegistration: ListenerRegistration? = null
    private val listenerStartTimeMs: Long = System.currentTimeMillis()

    fun start() {
        if (ticketsRegistration != null || printJobsRegistration != null) {
            Log.d(TAG, "Listener already active for tenant: $tenantId")
            return
        }

        try {
            val firestore = firestoreProvider()
            val ticketsPath = "restaurants/$tenantId/kitchenTickets"
            val printJobsPath = "restaurants/$tenantId/printJobs"
            Log.i(TAG, "Starting KotFirestoreListener on $ticketsPath and $printJobsPath")

            onSyncStateChanged(SyncState.Listening)

            // 1. Primary Listener: Kitchen Order Tickets (Fallback / Legacy & Direct KOT generation)
            val ticketsRef = firestore
                .collection("restaurants")
                .document(tenantId)
                .collection("kitchenTickets")

            ticketsRegistration = ticketsRef.addSnapshotListener { snapshot, error ->
                if (error != null) {
                    val errMsg = error.localizedMessage ?: "Firestore listener error"
                    Log.e(TAG, "Firestore snapshot listener ERROR for $ticketsPath: $errMsg", error)
                    onSyncStateChanged(SyncState.Error(errMsg))
                    return@addSnapshotListener
                }

                if (snapshot == null || snapshot.isEmpty) {
                    return@addSnapshotListener
                }

                scope.launch {
                    try {
                        for (change in snapshot.documentChanges) {
                            if (change.type == DocumentChange.Type.ADDED || change.type == DocumentChange.Type.MODIFIED) {
                                processDocumentChange(change.document)
                            }
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Unexpected error processing snapshot changes on $ticketsPath: ${e.message}", e)
                    }
                }
            }

            // 2. Canonical Listener: Print Jobs Collection (Multi-station routing & legitimate reprints)
            val printJobsRef = firestore
                .collection("restaurants")
                .document(tenantId)
                .collection("printJobs")

            printJobsRegistration = printJobsRef.addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "PrintJobs listener non-fatal notice for $printJobsPath: ${error.localizedMessage}")
                    return@addSnapshotListener
                }

                if (snapshot == null || snapshot.isEmpty) {
                    return@addSnapshotListener
                }

                scope.launch {
                    try {
                        for (change in snapshot.documentChanges) {
                            if (change.type == DocumentChange.Type.ADDED || change.type == DocumentChange.Type.MODIFIED) {
                                processPrintJobDocumentChange(change.document)
                            }
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Unexpected error processing printJob changes on $printJobsPath: ${e.message}", e)
                    }
                }
            }
        } catch (e: Exception) {
            val errMsg = e.localizedMessage ?: "Failed to start listener"
            Log.e(TAG, "Failed to register listeners for $tenantId: $errMsg", e)
            onSyncStateChanged(SyncState.Error(errMsg))
        }
    }

    suspend fun processDocumentChange(doc: DocumentSnapshot) {
        try {
            val docId = doc.id
            val ticket = parseKitchenTicket(doc)
            if (ticket == null) {
                Log.w(
                    TAG,
                    "REJECTED ticket doc $docId: parseKitchenTicket returned null (orderId=${doc.getString("orderId")}, items count=${(doc.get("items") as? List<*>)?.size})"
                )
                return
            }

            val printStatus = doc.getString("printStatus") ?: "unprinted"
            if (!shouldEnqueueTicket(ticket.createdAt, printStatus, listenerStartTimeMs)) {
                Log.i(TAG, "SKIPPED historical printed ticket: ${ticket.ticketId} (createdAt=${ticket.createdAt}, printStatus=$printStatus)")
                return
            }

            // Idempotent Queue Enqueue
            val result = printJobRepository.enqueueKot(ticket)
            when (result) {
                is EnqueueResult.Enqueued -> {
                    Log.i(
                        TAG,
                        "SUCCESS ENQUEUED: Job ${result.job.jobId} (Ticket: ${result.job.ticketNumber}, Order: ${result.job.orderId}) inserted into persistent Room queue with status PENDING"
                    )
                }
                is EnqueueResult.AlreadyQueued -> {
                    Log.d(TAG, "ALREADY QUEUED: Job ${result.existingJob.jobId} already exists in Room queue (status=${result.existingJob.status})")
                }
                is EnqueueResult.ReprintEnqueued -> {
                    Log.i(TAG, "REPRINT ENQUEUED: Reprint job ${result.job.jobId} inserted into Room queue")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error processing document change for doc ${doc.id}: ${e.message}", e)
        }
    }

    suspend fun processPrintJobDocumentChange(doc: DocumentSnapshot) {
        try {
            val status = doc.getString("status") ?: "PENDING"
            if (status != "PENDING") {
                return
            }

            val createdAt = doc.getString("createdAt") ?: ""
            if (!shouldEnqueueTicket(createdAt, status, listenerStartTimeMs)) {
                Log.i(TAG, "SKIPPED historical print job: ${doc.id} (createdAt=$createdAt, status=$status)")
                return
            }

            val data = doc.data ?: return
            val ticket = parsePrintJobTicketData(data, doc.id) ?: return
            val jobId = doc.getString("jobId") ?: doc.id

            val result = printJobRepository.enqueuePrintJob(jobId, ticket)
            when (result) {
                is EnqueueResult.Enqueued -> {
                    Log.i(TAG, "SUCCESS ENQUEUED PRINT JOB: $jobId (Ticket: ${ticket.ticketNumber})")
                }
                is EnqueueResult.AlreadyQueued -> {
                    Log.d(TAG, "ALREADY QUEUED PRINT JOB: $jobId")
                }
                is EnqueueResult.ReprintEnqueued -> {
                    Log.i(TAG, "REPRINT ENQUEUED PRINT JOB: $jobId")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error processing printJob document change for doc ${doc.id}: ${e.message}", e)
        }
    }

    fun stop() {
        Log.i(TAG, "Stopping KotFirestoreListener on restaurants/$tenantId")
        ticketsRegistration?.remove()
        ticketsRegistration = null
        printJobsRegistration?.remove()
        printJobsRegistration = null
        onSyncStateChanged(SyncState.Stopped)
    }

    /**
     * Maps Firestore document to canonical Kotlin KotTicket domain model.
     */
    fun parseKitchenTicket(doc: DocumentSnapshot): KotTicket? {
        val data = doc.data ?: emptyMap<String, Any>()
        return parseKitchenTicketData(data, doc.id)
    }

    companion object {
        private const val TAG = "KotFirestoreListener"
        // Lookback tolerance window for cold recovery (5 minutes)
        const val MAX_COLD_RECOVERY_WINDOW_MS = 5 * 60 * 1000L

        /**
         * Decides whether a ticket from Firestore should be enqueued.
         * Protects against historical reprint floods when starting the service.
         */
        fun shouldEnqueueTicket(
            createdAtIso: String,
            printStatus: String,
            listenerStartTimeMs: Long,
            lookbackWindowMs: Long = MAX_COLD_RECOVERY_WINDOW_MS
        ): Boolean {
            val createdAtMillis = parseIsoTimestamp(createdAtIso)
            val isHistorical = createdAtMillis < (listenerStartTimeMs - lookbackWindowMs)
            if (isHistorical && printStatus == "printed") {
                return false
            }
            return true
        }

        /**
         * Maps Firestore map data into KotTicket domain model.
         */
        fun parseKitchenTicketData(data: Map<String, Any?>, fallbackId: String): KotTicket? {
            val ticketId = (data["id"] as? String)?.takeIf { it.isNotBlank() } ?: fallbackId
            val orderId = data["orderId"] as? String ?: return null

            val ticketNumber = data["ticketNumber"] as? String ?: "KOT #0"
            val tableNumber = data["tableNumber"] as? String ?: "Walk-in"
            val tableName = data["tableName"] as? String
            val orderType = (data["source"] as? String)?.replace("_", " ")?.uppercase() ?: "DINE-IN"
            val serverName = data["waiterName"] as? String
            val customerName = data["customerName"] as? String
            val round = ((data["round"] as? Number)?.toInt()) ?: 1
            val isSupplementary = (data["isSupplementary"] as? Boolean) ?: (round > 1)
            val station = data["station"] as? String ?: "Main Kitchen"
            val createdAt = data["createdAt"] as? String ?: ""

            val rawItems = data["items"] as? List<*> ?: emptyList<Any>()
            val itemsList = mutableListOf<KotItem>()

            for ((idx, rawItem) in rawItems.withIndex()) {
                if (rawItem is Map<*, *>) {
                    val itemId = rawItem["itemId"]?.toString() ?: "item-$idx"
                    val name = rawItem["name"]?.toString() ?: "Item"
                    val count = (rawItem["count"] as? Number)?.toInt() ?: 1
                    val notes = rawItem["notes"]?.toString()
                    val itemStation = rawItem["station"]?.toString()

                    itemsList.add(
                        KotItem(
                            itemId = itemId,
                            name = name,
                            quantity = count,
                            notes = notes,
                            station = itemStation
                        )
                    )
                }
            }

            if (itemsList.isEmpty()) {
                return null
            }

            return KotTicket(
                ticketId = ticketId,
                ticketNumber = ticketNumber,
                orderId = orderId,
                tableNumber = tableNumber,
                tableName = tableName,
                orderType = orderType,
                serverName = serverName,
                customerName = customerName,
                round = round,
                isSupplementary = isSupplementary,
                primaryStation = station,
                items = itemsList,
                createdAt = createdAt
            )
        }

        /**
         * Maps Firestore map data from canonical printJobs collection into KotTicket domain model.
         */
        fun parsePrintJobTicketData(data: Map<String, Any?>, fallbackId: String): KotTicket? {
            val jobId = (data["jobId"] as? String) ?: (data["id"] as? String) ?: fallbackId
            val ticketId = (data["ticketId"] as? String)?.takeIf { it.isNotBlank() } ?: jobId
            val orderId = data["orderId"] as? String ?: return null

            val ticketNumber = data["ticketNumber"] as? String ?: "KOT #0"
            val tableNumber = data["tableNumber"] as? String ?: "Walk-in"
            val tableName = data["tableName"] as? String
            val orderType = "DINE-IN"
            val customerName = data["customerName"] as? String
            val round = ((data["round"] as? Number)?.toInt()) ?: 1
            val isSupplementary = (data["isSupplementary"] as? Boolean) ?: (round > 1)
            val station = data["station"] as? String ?: "ALL"
            val createdAt = data["createdAt"] as? String ?: ""
            val printType = data["printType"] as? String ?: "INITIAL"
            val attemptNumber = ((data["attemptNumber"] as? Number)?.toInt()) ?: 1
            val isReprint = printType == "REPRINT" || attemptNumber > 1
            val reprintCount = if (isReprint) (attemptNumber - 1).coerceAtLeast(1) else 0

            val rawItems = data["items"] as? List<*> ?: emptyList<Any>()
            val itemsList = mutableListOf<KotItem>()

            for ((idx, rawItem) in rawItems.withIndex()) {
                if (rawItem is Map<*, *>) {
                    val itemId = rawItem["itemId"]?.toString() ?: rawItem["orderItemId"]?.toString() ?: "item-$idx"
                    val name = rawItem["name"]?.toString() ?: "Item"
                    val count = (rawItem["count"] as? Number)?.toInt() ?: 1
                    val notes = rawItem["notes"]?.toString()
                    val itemStation = rawItem["station"]?.toString()

                    itemsList.add(
                        KotItem(
                            itemId = itemId,
                            name = name,
                            quantity = count,
                            notes = notes,
                            station = itemStation
                        )
                    )
                }
            }

            if (itemsList.isEmpty()) {
                return null
            }

            return KotTicket(
                ticketId = ticketId,
                ticketNumber = ticketNumber,
                orderId = orderId,
                tableNumber = tableNumber,
                tableName = tableName,
                orderType = orderType,
                serverName = null,
                customerName = customerName,
                round = round,
                isSupplementary = isSupplementary,
                primaryStation = station,
                items = itemsList,
                createdAt = createdAt,
                isReprint = isReprint,
                reprintCount = reprintCount
            )
        }

        fun parseIsoTimestamp(iso: String): Long {
            if (iso.isBlank()) return 0L
            return try {
                val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                sdf.parse(iso.take(19))?.time ?: 0L
            } catch (_: Exception) {
                0L
            }
        }
    }
}
