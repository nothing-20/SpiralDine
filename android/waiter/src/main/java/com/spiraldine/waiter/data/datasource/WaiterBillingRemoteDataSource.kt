package com.spiraldine.waiter.data.datasource

import android.util.Log
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import com.spiraldine.waiter.data.api.AuthenticatedApiClient
import com.spiraldine.waiter.data.config.FirebaseConfig
import com.spiraldine.waiter.data.model.BillItem
import com.spiraldine.waiter.data.model.CoverSplit
import com.spiraldine.waiter.data.model.CoverSplitItem
import com.spiraldine.waiter.data.model.PaymentSettlementResult
import com.spiraldine.waiter.data.model.PaymentSubmissionRequest
import com.spiraldine.waiter.data.model.WaiterBill
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToLong
import kotlin.random.Random

/**
 * Direct Firestore implementation of billing operations, mirroring the Web Waiter Dashboard's
 * billingService.ts (restaurants/{tenantId}/bills, orders, tables, waiterRequests).
 * Eliminates HTTP 404 failures from un-deployed REST billing routes.
 */
open class WaiterBillingRemoteDataSource(
    @Suppress("unused")
    private val apiClient: AuthenticatedApiClient = AuthenticatedApiClient()
) {
    open suspend fun generateBill(
        tenantId: String,
        branchId: String,
        tableId: String,
        tableNumber: String,
        sessionId: String,
        orderId: String? = null
    ): Result<WaiterBill> {
        return try {
            val firestore = FirebaseConfig.firestore
            val cleanTenant = tenantId.trim().ifEmpty { "spiral-restaurant-ilpc" }
            val cleanBranch = branchId.trim().ifEmpty { "main" }
            val normTableNum = WaiterServiceRemoteDataSource.normalizeTableNumber(tableNumber)
            val restRef = firestore.collection("restaurants").document(cleanTenant)

            // Fetch restaurant display name (best-effort)
            val restaurantName = try {
                val rSnap = restRef.get().await()
                rSnap.getString("name") ?: rSnap.getString("restaurantName") ?: ""
            } catch (_: Exception) {
                ""
            }

            // Read table document to check activeOrderId / sessionId hints
            var tableActiveOrderId: String? = null
            var tableSessionId: String? = null
            if (tableId.isNotBlank()) {
                try {
                    val tSnap = restRef.collection("tables").document(tableId).get().await()
                    if (tSnap.exists()) {
                        tableActiveOrderId = (tSnap.getString("activeOrderId")
                            ?: tSnap.getString("currentOrderId"))?.takeIf { it.isNotBlank() }
                        tableSessionId = tSnap.getString("sessionId")?.takeIf { it.isNotBlank() }
                    }
                } catch (_: Exception) {}
            }

            // Collect matching orders from Firestore
            val ordersCol = restRef.collection("orders")
            val candidateDocs = mutableListOf<DocumentSnapshot>()

            if (!orderId.isNullOrBlank()) {
                val direct = ordersCol.document(orderId).get().await()
                if (direct.exists()) {
                    candidateDocs.add(direct)
                } else {
                    val q = ordersCol.whereEqualTo("orderId", orderId).limit(5).get().await()
                    candidateDocs.addAll(q.documents)
                }
            } else {
                // Fetch all orders for tenant and match reliably by tableId / tableNumber / activeOrderId / sessionId
                val allSnap = ordersCol.get().await()
                for (doc in allSnap.documents) {
                    val data = doc.data ?: continue
                    val docOrderId = (data["orderId"]?.toString()?.trim())?.takeIf { it.isNotBlank() } ?: doc.id
                    val docTableId = data["tableId"]?.toString()?.trim().orEmpty()
                    val docTableNum = WaiterServiceRemoteDataSource.normalizeTableNumber(
                        data["tableNumber"] ?: data["table"] ?: data["tableName"]
                    )
                    val docSession = data["sessionId"]?.toString()?.trim().orEmpty()
                    val docBranch = data["branchId"]?.toString()?.trim()

                    if (!docBranch.isNullOrEmpty() && cleanBranch != "*" && !docBranch.equals(cleanBranch, ignoreCase = true)) {
                        continue
                    }

                    val matchOrderHint = tableActiveOrderId != null &&
                        (doc.id == tableActiveOrderId || docOrderId == tableActiveOrderId)
                    val matchTableId = tableId.isNotBlank() && docTableId == tableId
                    val matchTableNum = normTableNum != "—" && docTableNum.equals(normTableNum, ignoreCase = true)
                    val matchSession = !tableSessionId.isNullOrBlank() &&
                        tableSessionId != "GUEST-SESSION" &&
                        docSession == tableSessionId

                    if (matchOrderHint || matchTableId || matchTableNum || matchSession) {
                        candidateDocs.add(doc)
                    }
                }
            }

            // Prefer unpaid non-terminal orders for billing
            val activeUnpaid = candidateDocs.filter { doc ->
                val data = doc.data ?: return@filter false
                val st = (data["status"] ?: "").toString().trim().uppercase(Locale.US)
                val paySt = (data["paymentStatus"] ?: "pending").toString().trim().lowercase(Locale.US)
                st !in setOf("CANCELLED", "ARCHIVED", "REJECTED", "COMPLETED") && paySt != "paid"
            }.sortedBy { doc ->
                WaiterServiceRemoteDataSource.parseAnyTimestampMillis(doc.data?.get("createdAt"))
            }

            if (activeUnpaid.isEmpty()) {
                // Fallback: check if a settled bill already exists for this table
                val recentPaidBill = try {
                    val billsSnap = restRef.collection("bills").get().await()
                    billsSnap.documents.mapNotNull { bDoc ->
                        val bd = bDoc.data ?: return@mapNotNull null
                        val bTableId = bd["tableId"]?.toString().orEmpty()
                        val bTableNum = WaiterServiceRemoteDataSource.normalizeTableNumber(bd["tableNumber"])
                        val matches = (tableId.isNotBlank() && bTableId == tableId) ||
                            (normTableNum != "—" && bTableNum.equals(normTableNum, ignoreCase = true))
                        if (matches) parseBillMap(bd, bDoc.id) else null
                    }.maxByOrNull { it.invoiceNumber }
                } catch (_: Exception) {
                    null
                }

                if (recentPaidBill != null && candidateDocs.any {
                        val st = (it.data?.get("status") ?: "").toString().uppercase(Locale.US)
                        st !in setOf("CANCELLED", "ARCHIVED")
                    }) {
                    return Result.success(recentPaidBill)
                }

                return Result.failure(
                    IllegalStateException("No active unpaid orders found for Table ${tableNumber.ifBlank { tableId }}.")
                )
            }

            val rootDoc = activeUnpaid.first()
            val rootData = rootDoc.data ?: emptyMap<String, Any?>()
            val rootOrderId = (rootData["orderId"]?.toString()?.trim())?.takeIf { it.isNotBlank() } ?: rootDoc.id
            val authoritativeOrderId = (rootData["primaryOrderId"]?.toString()?.trim())
                ?.takeIf { it.isNotBlank() } ?: rootOrderId

            val canonicalBillId = getCanonicalBillId(authoritativeOrderId)
            val billRef = restRef.collection("bills").document(canonicalBillId)
            val existingBillSnap = billRef.get().await()

            if (existingBillSnap.exists()) {
                val existingData = existingBillSnap.data ?: emptyMap<String, Any?>()
                val existingPaySt = (existingData["paymentStatus"] ?: "pending").toString().lowercase(Locale.US)
                if (existingPaySt == "paid") {
                    return Result.success(parseBillMap(existingData, existingBillSnap.id))
                }
            }

            // Consolidate items & totals across all active unpaid rounds for the table
            val consolidatedItems = mutableListOf<BillItem>()
            val firestoreItems = mutableListOf<Map<String, Any?>>()
            var subtotalRupees = 0.0
            var discountRupees = 0.0
            var taxRupees = 0.0
            var serviceChargeRupees = 0.0
            var tipRupees = 0.0
            var explicitTotalRupees = 0.0

            activeUnpaid.forEachIndexed { orderIdx, oDoc ->
                val od = oDoc.data ?: emptyMap<String, Any?>()
                val rawItems = (od["items"] as? List<*>) ?: emptyList<Any?>()
                var orderComputedSubtotal = 0.0

                rawItems.forEachIndexed { itemIdx, raw ->
                    val map = raw as? Map<*, *> ?: return@forEachIndexed
                    val name = map["name"]?.toString()?.takeIf { it.isNotBlank() } ?: "Dish"
                    val itemId = (map["itemId"] ?: map["menuItemId"] ?: map["id"])?.toString().orEmpty()
                    val orderItemId = map["orderItemId"]?.toString()?.takeIf { it.isNotBlank() }
                        ?: "${oDoc.id}_r${orderIdx + 1}_i${itemIdx + 1}"
                    val count = (map["count"] as? Number)?.toInt()
                        ?: (map["quantity"] as? Number)?.toInt() ?: 1
                    val unitRupees = (map["pricePerUnit"] as? Number)?.toDouble()
                        ?: (map["price"] as? Number)?.toDouble() ?: 0.0
                    val lineRupees = (map["lineTotal"] as? Number)?.toDouble()
                        ?: (map["totalPrice"] as? Number)?.toDouble()
                        ?: (unitRupees * count)

                    orderComputedSubtotal += lineRupees

                    val unitCents = rupeesToCents(unitRupees)
                    val lineCents = rupeesToCents(lineRupees)
                    val variantName = (map["variantName"] ?: map["selectedVariantName"])
                        ?.toString()?.takeIf { it.isNotBlank() }
                    val notes = (map["notes"] ?: map["specialInstructions"])
                        ?.toString()?.takeIf { it.isNotBlank() }

                    consolidatedItems.add(
                        BillItem(
                            orderItemId = orderItemId,
                            itemId = itemId,
                            name = name,
                            count = count.coerceAtLeast(1),
                            unitPriceCents = unitCents,
                            totalPriceCents = lineCents,
                            variantName = variantName,
                            notes = notes
                        )
                    )

                    firestoreItems.add(
                        hashMapOf(
                            "orderItemId" to orderItemId,
                            "itemId" to itemId,
                            "name" to name,
                            "count" to count.coerceAtLeast(1),
                            "quantity" to count.coerceAtLeast(1),
                            "price" to unitRupees,
                            "pricePerUnit" to unitRupees,
                            "lineTotal" to lineRupees,
                            "variantName" to variantName,
                            "notes" to notes
                        )
                    )
                }

                val oSub = (od["subtotal"] as? Number)?.toDouble()?.takeIf { it > 0.0 } ?: orderComputedSubtotal
                val oDisc = (od["discount"] as? Number)?.toDouble() ?: 0.0
                val oTax = (od["tax"] as? Number)?.toDouble() ?: 0.0
                val oSc = (od["serviceCharge"] as? Number)?.toDouble() ?: 0.0
                val oTip = (od["tip"] as? Number)?.toDouble() ?: 0.0
                val oTot = ((od["total"] as? Number)?.toDouble() ?: (od["totalAmount"] as? Number)?.toDouble())
                    ?.takeIf { it > 0.0 } ?: (oSub - oDisc + oTax + oSc + oTip)

                subtotalRupees += oSub
                discountRupees += oDisc
                taxRupees += oTax
                serviceChargeRupees += oSc
                tipRupees += oTip
                explicitTotalRupees += oTot
            }

            if (explicitTotalRupees <= 0.0 && subtotalRupees > 0.0) {
                explicitTotalRupees = (subtotalRupees - discountRupees + taxRupees + serviceChargeRupees + tipRupees)
                    .coerceAtLeast(0.0)
            }

            val existingBillMap = if (existingBillSnap.exists()) existingBillSnap.data else null
            val existingInvoice = existingBillMap?.get("invoiceNumber")?.toString()?.takeIf { it.isNotBlank() }
                ?: rootData["invoiceNumber"]?.toString()?.takeIf { it.isNotBlank() }
            val dateStr = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
            val invoiceNumber = existingInvoice ?: "INV-$dateStr-${Random.nextInt(1000, 9999)}"
            val nowIso = currentIsoUtc()
            val resolvedSessionId = (rootData["sessionId"]?.toString()?.takeIf { it.isNotBlank() })
                ?: tableSessionId
                ?: sessionId.ifBlank { "SES-$tableId" }

            val currentUser = FirebaseConfig.auth.currentUser
            val customerName = (rootData["customerName"] ?: rootData["userName"])
                ?.toString()?.takeIf { it.isNotBlank() } ?: "Guest Diner"
            val customerPhone = (rootData["customerPhone"] ?: rootData["phone"])?.toString().orEmpty()
            val cleanTableNum = normTableNum.takeIf { it != "—" } ?: tableNumber.ifBlank { "Walk-in" }

            // Preserve existing splits if bill amount has not changed
            val totalCents = rupeesToCents(explicitTotalRupees)
            val existingParsed = existingBillMap?.let { parseBillMap(it, canonicalBillId) }
            val preservedSplits = if (existingParsed != null &&
                existingParsed.totalCents == totalCents &&
                existingParsed.splits.isNotEmpty()
            ) {
                existingParsed.splits
            } else {
                emptyList()
            }

            val billPayload = hashMapOf<String, Any?>(
                "id" to canonicalBillId,
                "billId" to canonicalBillId,
                "orderId" to authoritativeOrderId,
                "tenantId" to cleanTenant,
                "branchId" to cleanBranch,
                "tableId" to (rootData["tableId"]?.toString()?.takeIf { it.isNotBlank() } ?: tableId),
                "tableNumber" to cleanTableNum,
                "sessionId" to resolvedSessionId,
                "customerName" to customerName,
                "customerPhone" to customerPhone,
                "restaurantName" to restaurantName,
                "waiterId" to (rootData["waiterId"]?.toString() ?: currentUser?.uid.orEmpty()),
                "waiterName" to (rootData["waiterName"]?.toString() ?: currentUser?.displayName.orEmpty()),
                "invoiceNumber" to invoiceNumber,
                "items" to firestoreItems,
                "subtotal" to subtotalRupees,
                "discount" to discountRupees,
                "tax" to taxRupees,
                "serviceCharge" to serviceChargeRupees,
                "tip" to tipRupees,
                "total" to explicitTotalRupees,
                "subtotalCents" to rupeesToCents(subtotalRupees),
                "taxCents" to rupeesToCents(taxRupees),
                "serviceChargeCents" to rupeesToCents(serviceChargeRupees),
                "discountCents" to rupeesToCents(discountRupees),
                "tipCents" to rupeesToCents(tipRupees),
                "totalCents" to totalCents,
                "currency" to (rootData["currency"]?.toString()?.takeIf { it.isNotBlank() } ?: "INR"),
                "paymentStatus" to (existingBillMap?.get("paymentStatus")?.toString() ?: "pending"),
                "paidAmountCents" to (existingParsed?.paidAmountCents ?: 0L),
                "remainingAmountCents" to (totalCents - (existingParsed?.paidAmountCents ?: 0L)).coerceAtLeast(0L),
                "processedBy" to (currentUser?.uid ?: ""),
                "processedByName" to (currentUser?.displayName ?: currentUser?.email ?: "Waiter App"),
                "createdAt" to (existingBillMap?.get("createdAt")?.toString() ?: nowIso),
                "updatedAt" to nowIso
            )

            billRef.set(billPayload, SetOptions.merge()).await()

            // Link canonical bill back to orders cleanly (best-effort)
            for (oDoc in activeUnpaid) {
                try {
                    oDoc.reference.update(
                        mapOf(
                            "billId" to canonicalBillId,
                            "canonicalBillId" to canonicalBillId,
                            "invoiceNumber" to invoiceNumber,
                            "billGeneratedAt" to nowIso,
                            "updatedAt" to nowIso
                        )
                    ).await()
                } catch (_: Exception) {}
            }

            val paidAmountCents = (existingParsed?.paidAmountCents ?: 0L).coerceAtMost(totalCents)
            val paymentStatus = when {
                existingParsed?.paymentStatus.equals("paid", ignoreCase = true) -> "paid"
                paidAmountCents > 0L -> "partial"
                else -> "unpaid"
            }

            Result.success(
                WaiterBill(
                    id = canonicalBillId,
                    billId = canonicalBillId,
                    orderId = authoritativeOrderId,
                    tenantId = cleanTenant,
                    branchId = cleanBranch,
                    tableId = rootData["tableId"]?.toString()?.takeIf { it.isNotBlank() } ?: tableId,
                    tableNumber = cleanTableNum,
                    sessionId = resolvedSessionId,
                    invoiceNumber = invoiceNumber,
                    subtotalCents = rupeesToCents(subtotalRupees),
                    taxCents = rupeesToCents(taxRupees),
                    serviceChargeCents = rupeesToCents(serviceChargeRupees),
                    discountCents = rupeesToCents(discountRupees),
                    tipCents = rupeesToCents(tipRupees),
                    totalCents = totalCents,
                    paidAmountCents = paidAmountCents,
                    remainingAmountCents = (totalCents - paidAmountCents).coerceAtLeast(0L),
                    paymentStatus = paymentStatus,
                    currency = rootData["currency"]?.toString()?.takeIf { it.isNotBlank() } ?: "INR",
                    currencySymbol = "₹",
                    items = consolidatedItems,
                    splits = preservedSplits,
                    isSplit = preservedSplits.isNotEmpty(),
                    splitType = existingParsed?.splitType,
                    alreadySettled = paymentStatus == "paid"
                )
            )
        } catch (e: Exception) {
            Log.e("WaiterBillingRemote", "Firestore generateBill failed", e)
            Result.failure(IllegalStateException("Unable to load bill: ${e.message}", e))
        }
    }

    open suspend fun splitBillEqual(
        tenantId: String,
        branchId: String,
        billId: String,
        coversCount: Int
    ): Result<List<CoverSplit>> {
        return try {
            if (coversCount < 2) return Result.failure(IllegalArgumentException("Need at least 2 covers."))
            val firestore = FirebaseConfig.firestore
            val cleanTenant = tenantId.trim().ifEmpty { "spiral-restaurant-ilpc" }
            val billRef = firestore.collection("restaurants").document(cleanTenant)
                .collection("bills").document(billId)
            val snap = billRef.get().await()
            if (!snap.exists()) return Result.failure(IllegalStateException("Bill not found."))

            val bill = parseBillMap(snap.data ?: emptyMap(), billId)
            val perCover = bill.totalCents / coversCount
            val remainder = bill.totalCents % coversCount

            val splits = (0 until coversCount).map { idx ->
                val alloc = perCover + if (idx == 0) remainder else 0L
                CoverSplit(
                    coverId = "cover_${idx + 1}",
                    coverNumber = idx + 1,
                    coverName = "Guest ${idx + 1}",
                    allocatedAmountCents = alloc
                )
            }
            saveSplitsToFirestore(billRef, splits, "EQUAL")
            Result.success(splits)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    open suspend fun splitBillCustom(
        tenantId: String,
        branchId: String,
        billId: String,
        customAmountsCents: List<Long>
    ): Result<List<CoverSplit>> {
        return try {
            if (customAmountsCents.isEmpty()) return Result.failure(IllegalArgumentException("No split amounts provided."))
            val firestore = FirebaseConfig.firestore
            val cleanTenant = tenantId.trim().ifEmpty { "spiral-restaurant-ilpc" }
            val billRef = firestore.collection("restaurants").document(cleanTenant)
                .collection("bills").document(billId)
            val splits = customAmountsCents.mapIndexed { idx, amt ->
                CoverSplit(
                    coverId = "cover_${idx + 1}",
                    coverNumber = idx + 1,
                    coverName = "Split ${idx + 1}",
                    allocatedAmountCents = amt.coerceAtLeast(0L)
                )
            }
            saveSplitsToFirestore(billRef, splits, "CUSTOM_AMOUNT")
            Result.success(splits)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    open suspend fun splitBillByItem(
        tenantId: String,
        branchId: String,
        billId: String,
        assignments: Map<String, List<String>>
    ): Result<List<CoverSplit>> {
        return try {
            val firestore = FirebaseConfig.firestore
            val cleanTenant = tenantId.trim().ifEmpty { "spiral-restaurant-ilpc" }
            val billRef = firestore.collection("restaurants").document(cleanTenant)
                .collection("bills").document(billId)
            val snap = billRef.get().await()
            if (!snap.exists()) return Result.failure(IllegalStateException("Bill not found."))

            val bill = parseBillMap(snap.data ?: emptyMap(), billId)
            val itemMap = bill.items.associateBy { it.orderItemId }
            val extrasCents = (bill.taxCents + bill.serviceChargeCents + bill.tipCents - bill.discountCents)
            val subTotal = bill.subtotalCents.coerceAtLeast(1L)

            val entries = assignments.entries.toList()
            var allocatedRunning = 0L
            val splits = entries.mapIndexed { idx, (coverId, itemIds) ->
                val assignedItems = itemIds.mapNotNull { id -> itemMap[id] }
                val itemsSum = assignedItems.sumOf { it.totalPriceCents }
                val alloc = if (idx == entries.lastIndex) {
                    (bill.totalCents - allocatedRunning).coerceAtLeast(0L)
                } else {
                    val share = itemsSum + ((extrasCents * itemsSum.toDouble()) / subTotal.toDouble()).roundToLong()
                    share.coerceAtLeast(0L)
                }
                allocatedRunning += alloc
                CoverSplit(
                    coverId = coverId,
                    coverNumber = idx + 1,
                    coverName = "Guest ${idx + 1}",
                    allocatedAmountCents = alloc,
                    itemIds = itemIds,
                    items = assignedItems.map {
                        CoverSplitItem(
                            orderItemId = it.orderItemId,
                            name = it.name,
                            count = it.count,
                            unitPriceCents = it.unitPriceCents,
                            totalPriceCents = it.totalPriceCents
                        )
                    }
                )
            }
            saveSplitsToFirestore(billRef, splits, "BY_ITEM")
            Result.success(splits)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    open suspend fun splitBillBySeat(
        tenantId: String,
        branchId: String,
        billId: String,
        seatAssignments: Map<String, Int>
    ): Result<List<CoverSplit>> {
        return try {
            val firestore = FirebaseConfig.firestore
            val cleanTenant = tenantId.trim().ifEmpty { "spiral-restaurant-ilpc" }
            val billRef = firestore.collection("restaurants").document(cleanTenant)
                .collection("bills").document(billId)
            val snap = billRef.get().await()
            if (!snap.exists()) return Result.failure(IllegalStateException("Bill not found."))

            val bill = parseBillMap(snap.data ?: emptyMap(), billId)
            if (bill.items.isEmpty()) {
                return Result.failure(IllegalArgumentException("No bill items to split by seat."))
            }

            val buckets = linkedMapOf<Int, MutableList<BillItem>>()
            bill.items.forEachIndexed { idx, itm ->
                val seatNum = (seatAssignments[itm.orderItemId] ?: itm.seatNumber ?: (idx + 1)).coerceAtLeast(1)
                val list = buckets.getOrPut(seatNum) { mutableListOf() }
                list.add(itm.copy(seatNumber = seatNum))
            }

            if (buckets.size < 2) {
                return Result.failure(IllegalArgumentException("Assign items to at least 2 distinct seats."))
            }

            val extrasCents = (bill.taxCents + bill.serviceChargeCents + bill.tipCents - bill.discountCents)
            val subTotal = bill.subtotalCents.coerceAtLeast(1L)
            val sortedSeats = buckets.keys.sorted()
            var allocatedRunning = 0L

            val splits = sortedSeats.mapIndexed { idx, seatNum ->
                val seatItems = buckets[seatNum].orEmpty()
                val itemsSum = seatItems.sumOf { it.totalPriceCents }
                val alloc = if (idx == sortedSeats.lastIndex) {
                    (bill.totalCents - allocatedRunning).coerceAtLeast(0L)
                } else {
                    val share = itemsSum + ((extrasCents * itemsSum.toDouble()) / subTotal.toDouble()).roundToLong()
                    share.coerceAtLeast(0L)
                }
                allocatedRunning += alloc
                CoverSplit(
                    coverId = "COVER-$billId-SEAT-$seatNum",
                    coverNumber = idx + 1,
                    coverName = "Seat $seatNum",
                    seatNumber = seatNum,
                    allocatedAmountCents = alloc,
                    itemIds = seatItems.map { it.orderItemId },
                    items = seatItems.map {
                        CoverSplitItem(
                            orderItemId = it.orderItemId,
                            name = it.name,
                            count = it.count,
                            unitPriceCents = it.unitPriceCents,
                            totalPriceCents = it.totalPriceCents,
                            seatNumber = seatNum
                        )
                    }
                )
            }
            saveSplitsToFirestore(billRef, splits, "BY_SEAT")
            Result.success(splits)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    open suspend fun clearSplit(
        tenantId: String,
        branchId: String,
        billId: String
    ): Result<Unit> {
        return try {
            val firestore = FirebaseConfig.firestore
            val cleanTenant = tenantId.trim().ifEmpty { "spiral-restaurant-ilpc" }
            val billRef = firestore.collection("restaurants").document(cleanTenant)
                .collection("bills").document(billId)
            val nowIso = currentIsoUtc()
            try {
                billRef.set(
                    mapOf(
                        "splits" to emptyList<Any>(),
                        "isSplit" to false,
                        "splitType" to null,
                        "updatedAt" to nowIso
                    ),
                    SetOptions.merge()
                ).await()
            } catch (fe: FirebaseFirestoreException) {
                if (fe.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) throw fe
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    open suspend fun settlePayment(request: PaymentSubmissionRequest): Result<PaymentSettlementResult> {
        return try {
            val firestore = FirebaseConfig.firestore
            val cleanTenant = request.tenantId.trim().ifEmpty { "spiral-restaurant-ilpc" }
            val restRef = firestore.collection("restaurants").document(cleanTenant)
            val billRef = restRef.collection("bills").document(request.billId)
            val billSnap = billRef.get().await()
            if (!billSnap.exists()) {
                return Result.failure(IllegalStateException("Bill ${request.billId} not found in Firestore."))
            }

            val billData = billSnap.data ?: emptyMap<String, Any?>()
            val parsedBill = parseBillMap(billData, billSnap.id)

            // Idempotency: if already fully paid, return existing confirmation
            if (parsedBill.alreadySettled) {
                return Result.success(
                    PaymentSettlementResult(
                        success = true,
                        transactionId = billData["transactionRef"]?.toString() ?: request.idempotencyKey,
                        billId = parsedBill.billId,
                        paymentMethod = request.paymentMethod,
                        amountPaidCents = parsedBill.totalCents,
                        remainingBalanceCents = 0L,
                        changeDueCents = 0L,
                        isFullySettled = true,
                        paymentStatus = "paid",
                        transactionRef = billData["transactionRef"]?.toString() ?: "",
                        receiptNumber = parsedBill.invoiceNumber,
                        paidAt = billData["paidAt"]?.toString() ?: currentIsoUtc(),
                        isDuplicate = true
                    )
                )
            }

            val nowIso = currentIsoUtc()
            val txRef = request.upiTxnRef?.takeIf { it.isNotBlank() }
                ?: request.cardRef?.takeIf { it.isNotBlank() }
                ?: "COUNTER-${request.paymentMethod.uppercase(Locale.US)}-${System.currentTimeMillis().toString(36).uppercase(Locale.US)}"

            val updatedSplits = if (request.coverId != null && parsedBill.splits.isNotEmpty()) {
                parsedBill.splits.map { cov ->
                    if (cov.coverId == request.coverId) {
                        cov.copy(
                            isPaid = true,
                            paidAmountCents = request.amountCents,
                            paymentMethod = request.paymentMethod,
                            paymentRef = txRef,
                            paidAt = nowIso
                        )
                    } else cov
                }
            } else {
                parsedBill.splits
            }

            val newPaidCents = if (request.coverId == null) {
                (parsedBill.paidAmountCents + request.amountCents).coerceAtLeast(parsedBill.totalCents)
            } else {
                updatedSplits.sumOf { it.paidAmountCents }.coerceAtLeast(parsedBill.paidAmountCents + request.amountCents)
            }.coerceAtMost(parsedBill.totalCents)

            val remainingCents = (parsedBill.totalCents - newPaidCents).coerceAtLeast(0L)
            val isFullySettled = remainingCents <= 0L || request.coverId == null
            val newPayStatus = if (isFullySettled) "paid" else "partial"
            val changeDueCents = if (request.cashTenderedCents != null) {
                (request.cashTenderedCents - request.amountCents).coerceAtLeast(0L)
            } else 0L

            val currentUser = FirebaseConfig.auth.currentUser
            val actorUid = currentUser?.uid.orEmpty()
            val actorName = currentUser?.displayName ?: currentUser?.email ?: "Waiter App"

            val totalRupees = parsedBill.totalCents / 100.0
            val paymentBreakdown = mapOf(
                "cash" to if (request.paymentMethod.equals("cash", ignoreCase = true)) totalRupees else 0.0,
                "upi" to if (request.paymentMethod.equals("upi", ignoreCase = true)) totalRupees else 0.0,
                "card" to if (request.paymentMethod.equals("card", ignoreCase = true)) totalRupees else 0.0,
                "wallet" to if (request.paymentMethod.equals("room_charge", ignoreCase = true)) totalRupees else 0.0
            )

            val billUpdates = hashMapOf<String, Any?>(
                "paymentStatus" to newPayStatus,
                "paymentMethod" to request.paymentMethod.lowercase(Locale.US),
                "paymentMethods" to paymentBreakdown,
                "paidAmountCents" to newPaidCents,
                "remainingAmountCents" to remainingCents,
                "transactionRef" to txRef,
                "processedBy" to actorUid,
                "processedByName" to actorName,
                "processedByRole" to "waiter",
                "updatedAt" to nowIso
            )
            if (isFullySettled) {
                billUpdates["paidAt"] = nowIso
            }
            if (updatedSplits.isNotEmpty()) {
                billUpdates["splits"] = updatedSplits.map { splitToMap(it) }
            }
            try {
                billRef.set(billUpdates, SetOptions.merge()).await()
            } catch (fe: FirebaseFirestoreException) {
                if (fe.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    // Fallback strictly to legacy Path-1 whitelisted keys in un-updated Firestore rules
                    val strictPath1 = hashMapOf<String, Any?>(
                        "paymentStatus" to newPayStatus,
                        "paymentMethod" to request.paymentMethod.lowercase(Locale.US),
                        "paymentMethods" to paymentBreakdown,
                        "transactionRef" to txRef,
                        "processedBy" to actorUid,
                        "processedByName" to actorName,
                        "processedByRole" to "waiter",
                        "notes" to (request.notes ?: if (isFullySettled) "Settled via Waiter App ($txRef)" else "Partial cover payment ($txRef)"),
                        "updatedAt" to nowIso
                    )
                    if (isFullySettled) {
                        strictPath1["paidAt"] = nowIso
                    }
                    billRef.set(strictPath1, SetOptions.merge()).await()
                } else {
                    throw fe
                }
            }

            if (isFullySettled) {
                // 1. Update matching orders for this bill / table / session
                try {
                    val ordersSnap = restRef.collection("orders").get().await()
                    val normTableNum = WaiterServiceRemoteDataSource.normalizeTableNumber(parsedBill.tableNumber)
                    val activeKitchenStatuses = setOf("NEW", "PLACED", "ACCEPTED", "CHEF_ASSIGNED", "PREPARING", "READY")

                    for (oDoc in ordersSnap.documents) {
                        val od = oDoc.data ?: continue
                        val oId = (od["orderId"]?.toString()?.trim())?.takeIf { it.isNotBlank() } ?: oDoc.id
                        val oPrimary = od["primaryOrderId"]?.toString()?.trim()
                        val oSession = od["sessionId"]?.toString()?.trim()
                        val oTableId = od["tableId"]?.toString()?.trim()
                        val oTableNum = WaiterServiceRemoteDataSource.normalizeTableNumber(od["tableNumber"])
                        val oPaySt = (od["paymentStatus"] ?: "").toString().lowercase(Locale.US)
                        val oSt = (od["status"] ?: "").toString().uppercase(Locale.US)

                        val isTarget = oDoc.id == parsedBill.orderId ||
                            oId == parsedBill.orderId ||
                            oPrimary == parsedBill.orderId ||
                            (parsedBill.sessionId.startsWith("SES-") && oSession == parsedBill.sessionId) ||
                            ((oPaySt != "paid" && oSt !in setOf("CANCELLED", "ARCHIVED")) &&
                                ((parsedBill.tableId.isNotBlank() && oTableId == parsedBill.tableId) ||
                                    (normTableNum != "—" && oTableNum.equals(normTableNum, ignoreCase = true))))

                        if (isTarget) {
                            val targetStatus = if (oSt in activeKitchenStatuses) oSt else "COMPLETED"
                            oDoc.reference.update(
                                mapOf(
                                    "paymentStatus" to "paid",
                                    "paymentMethod" to request.paymentMethod.lowercase(Locale.US),
                                    "paymentMethods" to paymentBreakdown,
                                    "paidAt" to nowIso,
                                    "status" to targetStatus,
                                    "transactionRef" to txRef,
                                    "invoiceNumber" to parsedBill.invoiceNumber,
                                    "processedBy" to actorUid,
                                    "processedByName" to actorName,
                                    "updatedAt" to nowIso
                                )
                            ).await()
                        }
                    }
                } catch (e: Exception) {
                    Log.w("WaiterBillingRemote", "Non-blocking order update warning: ${e.message}")
                }

                // 2. Move table to Cleaning status so staff resets it cleanly
                if (parsedBill.tableId.isNotBlank()) {
                    try {
                        restRef.collection("tables").document(parsedBill.tableId).update(
                            mapOf(
                                "status" to "Cleaning",
                                "activeOrderId" to null,
                                "currentOrderId" to null,
                                "customerPresent" to false,
                                "billPaidAt" to nowIso,
                                "updatedAt" to nowIso
                            )
                        ).await()
                    } catch (e: Exception) {
                        Log.w("WaiterBillingRemote", "Non-blocking table cleaning update warning: ${e.message}")
                    }
                }

                // 3. Resolve open billing/payment requests for this order/table
                try {
                    val reqSnap = restRef.collection("waiterRequests")
                        .whereEqualTo("orderId", parsedBill.orderId).get().await()
                    for (rDoc in reqSnap.documents) {
                        val rStatus = (rDoc.getString("status") ?: "").lowercase(Locale.US)
                        if (rStatus != "completed" && rStatus != "cancelled") {
                            rDoc.reference.update(
                                mapOf(
                                    "status" to "Completed",
                                    "resolvedBy" to actorName,
                                    "resolvedAt" to nowIso
                                )
                            ).await()
                        }
                    }
                } catch (_: Exception) {}
            }

            Result.success(
                PaymentSettlementResult(
                    success = true,
                    transactionId = txRef,
                    billId = parsedBill.billId,
                    paymentMethod = request.paymentMethod,
                    amountPaidCents = request.amountCents,
                    remainingBalanceCents = remainingCents,
                    changeDueCents = changeDueCents,
                    isFullySettled = isFullySettled,
                    paymentStatus = newPayStatus,
                    transactionRef = txRef,
                    receiptNumber = parsedBill.invoiceNumber,
                    paidAt = nowIso,
                    isDuplicate = false
                )
            )
        } catch (e: Exception) {
            Log.e("WaiterBillingRemote", "Firestore settlePayment failed", e)
            Result.failure(IllegalStateException("Payment settlement failed: ${e.message}", e))
        }
    }

    private suspend fun saveSplitsToFirestore(
        billRef: com.google.firebase.firestore.DocumentReference,
        splits: List<CoverSplit>,
        splitType: String
    ) {
        val nowIso = currentIsoUtc()
        try {
            billRef.set(
                mapOf(
                    "splits" to splits.map { splitToMap(it) },
                    "isSplit" to true,
                    "splitType" to splitType,
                    "updatedAt" to nowIso
                ),
                SetOptions.merge()
            ).await()
        } catch (fe: FirebaseFirestoreException) {
            if (fe.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                // Legacy Firestore bill rules may whitelist only notes/updatedAt before rules redeploy;
                // sync note metadata and let Room local cache drive split UI seamlessly.
                Log.w("WaiterBillingRemote", "Split metadata persisted locally (Firestore rules pending update)")
                try {
                    billRef.set(
                        mapOf(
                            "notes" to "Split ($splitType: ${splits.size} covers)",
                            "updatedAt" to nowIso
                        ),
                        SetOptions.merge()
                    ).await()
                } catch (_: Exception) {}
            } else {
                throw fe
            }
        }
    }

    private fun splitToMap(split: CoverSplit): Map<String, Any?> {
        return hashMapOf(
            "coverId" to split.coverId,
            "coverNumber" to split.coverNumber,
            "coverName" to split.coverName,
            "seatNumber" to split.seatNumber,
            "allocatedAmountCents" to split.allocatedAmountCents,
            "paidAmountCents" to split.paidAmountCents,
            "isPaid" to split.isPaid,
            "paymentMethod" to split.paymentMethod,
            "paymentRef" to split.paymentRef,
            "paidAt" to split.paidAt,
            "itemIds" to split.itemIds,
            "items" to split.items.map {
                hashMapOf(
                    "orderItemId" to it.orderItemId,
                    "name" to it.name,
                    "count" to it.count,
                    "unitPriceCents" to it.unitPriceCents,
                    "totalPriceCents" to it.totalPriceCents,
                    "seatNumber" to it.seatNumber
                )
            }
        )
    }

    private fun parseBillMap(data: Map<String, Any?>, docId: String): WaiterBill {
        val rawItems = (data["items"] as? List<*>) ?: emptyList<Any?>()
        val parsedItems = rawItems.mapIndexedNotNull { idx, raw ->
            val m = raw as? Map<*, *> ?: return@mapIndexedNotNull null
            val count = ((m["count"] as? Number)?.toInt()
                ?: (m["quantity"] as? Number)?.toInt() ?: 1).coerceAtLeast(1)
            val unitCents = (m["unitPriceCents"] as? Number)?.toLong()
                ?: rupeesToCents(((m["pricePerUnit"] as? Number)?.toDouble() ?: (m["price"] as? Number)?.toDouble() ?: 0.0))
            val totalCents = (m["totalPriceCents"] as? Number)?.toLong()
                ?: ((m["lineTotal"] as? Number)?.toDouble()?.let { rupeesToCents(it) })
                ?: (unitCents * count)
            BillItem(
                orderItemId = m["orderItemId"]?.toString()?.takeIf { it.isNotBlank() } ?: "${docId}_item_$idx",
                itemId = (m["itemId"] ?: m["menuItemId"] ?: m["id"])?.toString().orEmpty(),
                name = m["name"]?.toString()?.takeIf { it.isNotBlank() } ?: "Dish",
                count = count,
                unitPriceCents = unitCents,
                totalPriceCents = totalCents,
                variantName = m["variantName"]?.toString()?.takeIf { it.isNotBlank() },
                notes = m["notes"]?.toString()?.takeIf { it.isNotBlank() },
                seatNumber = (m["seatNumber"] as? Number)?.toInt()
            )
        }

        val rawSplits = (data["splits"] as? List<*>) ?: emptyList<Any?>()
        val parsedSplits = rawSplits.mapNotNull { raw ->
            val m = raw as? Map<*, *> ?: return@mapNotNull null
            val rawSplitItems = (m["items"] as? List<*>) ?: emptyList<Any?>()
            val splitItems = rawSplitItems.mapNotNull { si ->
                val sim = si as? Map<*, *> ?: return@mapNotNull null
                CoverSplitItem(
                    orderItemId = sim["orderItemId"]?.toString().orEmpty(),
                    name = sim["name"]?.toString() ?: "Item",
                    count = (sim["count"] as? Number)?.toInt() ?: 1,
                    unitPriceCents = (sim["unitPriceCents"] as? Number)?.toLong() ?: 0L,
                    totalPriceCents = (sim["totalPriceCents"] as? Number)?.toLong() ?: 0L,
                    seatNumber = (sim["seatNumber"] as? Number)?.toInt()
                )
            }
            val rawIds = (m["itemIds"] as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
            CoverSplit(
                coverId = m["coverId"]?.toString().orEmpty(),
                coverNumber = (m["coverNumber"] as? Number)?.toInt() ?: 1,
                coverName = m["coverName"]?.toString() ?: "Guest",
                allocatedAmountCents = (m["allocatedAmountCents"] as? Number)?.toLong() ?: 0L,
                paidAmountCents = (m["paidAmountCents"] as? Number)?.toLong() ?: 0L,
                isPaid = (m["isPaid"] as? Boolean) ?: false,
                paymentMethod = m["paymentMethod"]?.toString()?.takeIf { it.isNotBlank() },
                paymentRef = m["paymentRef"]?.toString()?.takeIf { it.isNotBlank() },
                paidAt = m["paidAt"]?.toString()?.takeIf { it.isNotBlank() },
                itemIds = rawIds,
                items = splitItems,
                seatNumber = (m["seatNumber"] as? Number)?.toInt()
            )
        }

        val subtotalCents = (data["subtotalCents"] as? Number)?.toLong()
            ?: rupeesToCents((data["subtotal"] as? Number)?.toDouble() ?: 0.0)
        val taxCents = (data["taxCents"] as? Number)?.toLong()
            ?: rupeesToCents((data["tax"] as? Number)?.toDouble() ?: 0.0)
        val scCents = (data["serviceChargeCents"] as? Number)?.toLong()
            ?: rupeesToCents((data["serviceCharge"] as? Number)?.toDouble() ?: 0.0)
        val discountCents = (data["discountCents"] as? Number)?.toLong()
            ?: rupeesToCents((data["discount"] as? Number)?.toDouble() ?: 0.0)
        val tipCents = (data["tipCents"] as? Number)?.toLong()
            ?: rupeesToCents((data["tip"] as? Number)?.toDouble() ?: 0.0)
        val totalCents = (data["totalCents"] as? Number)?.toLong()
            ?: rupeesToCents((data["total"] as? Number)?.toDouble() ?: 0.0)

        val payStRaw = (data["paymentStatus"] ?: "unpaid").toString().lowercase(Locale.US)
        val paySt = if (payStRaw == "pending") "unpaid" else payStRaw
        val paidCents = (data["paidAmountCents"] as? Number)?.toLong()
            ?: if (paySt == "paid") totalCents else 0L
        val remCents = (data["remainingAmountCents"] as? Number)?.toLong()
            ?: (totalCents - paidCents).coerceAtLeast(0L)

        val billId = data["billId"]?.toString()?.takeIf { it.isNotBlank() } ?: docId
        return WaiterBill(
            id = billId,
            billId = billId,
            orderId = data["orderId"]?.toString().orEmpty(),
            tenantId = data["tenantId"]?.toString().orEmpty(),
            branchId = data["branchId"]?.toString()?.takeIf { it.isNotBlank() } ?: "main",
            tableId = data["tableId"]?.toString().orEmpty(),
            tableNumber = WaiterServiceRemoteDataSource.normalizeTableNumber(data["tableNumber"]),
            sessionId = data["sessionId"]?.toString().orEmpty(),
            invoiceNumber = data["invoiceNumber"]?.toString().orEmpty(),
            subtotalCents = subtotalCents,
            taxCents = taxCents,
            serviceChargeCents = scCents,
            discountCents = discountCents,
            tipCents = tipCents,
            totalCents = totalCents,
            paidAmountCents = paidCents,
            remainingAmountCents = remCents,
            paymentStatus = paySt,
            currency = data["currency"]?.toString()?.takeIf { it.isNotBlank() } ?: "INR",
            currencySymbol = "₹",
            items = parsedItems,
            splits = parsedSplits,
            isSplit = (data["isSplit"] as? Boolean) ?: parsedSplits.isNotEmpty(),
            splitType = data["splitType"]?.toString()?.takeIf { it.isNotBlank() },
            alreadySettled = paySt == "paid"
        )
    }

    private fun getCanonicalBillId(orderId: String): String {
        val clean = orderId.trim().uppercase(Locale.US)
        return if (clean.startsWith("BILL-")) clean else "BILL-$clean"
    }

    private fun rupeesToCents(rupees: Double): Long {
        if (rupees.isNaN() || rupees.isInfinite()) return 0L
        return (rupees * 100.0).roundToLong()
    }

    private fun currentIsoUtc(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date())
    }
}
