package com.spiraldine.waiter.data.datasource

import android.util.Log
import com.google.firebase.firestore.ListenerRegistration
import com.spiraldine.waiter.data.config.FirebaseConfig
import com.spiraldine.waiter.data.model.LiveOrdersSnapshot
import com.spiraldine.waiter.data.model.WaiterLiveOrder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Real-time Firestore listener for active tenant orders, mirroring Web Waiter's useWaiterData().
 */
class WaiterLiveOrdersManager {
    private val _snapshot = MutableStateFlow(LiveOrdersSnapshot())
    val snapshot: StateFlow<LiveOrdersSnapshot> = _snapshot.asStateFlow()

    private var listenerRegistration: ListenerRegistration? = null
    private var activeTenant: String? = null
    private var activeBranch: String? = null

    @Synchronized
    fun startObserving(tenantId: String, branchId: String) {
        val cleanTenant = tenantId.trim().ifEmpty { "spiral-restaurant-ilpc" }
        val cleanBranch = branchId.trim().ifEmpty { "main" }

        if (listenerRegistration != null && activeTenant == cleanTenant && activeBranch == cleanBranch) {
            return
        }

        stopObserving()
        activeTenant = cleanTenant
        activeBranch = cleanBranch

        try {
            val firestore = FirebaseConfig.firestore
            val ordersCol = firestore.collection("restaurants").document(cleanTenant).collection("orders")
            val scopedQuery = if (cleanBranch == "*" || cleanBranch.equals("all", ignoreCase = true)) {
                ordersCol
            } else {
                ordersCol.whereEqualTo("branchId", cleanBranch)
            }
            listenerRegistration = scopedQuery.addSnapshotListener { querySnap, error ->
                if (error != null) {
                    Log.w("WaiterLiveOrdersMgr", "Real-time orders sync notice: ${error.message}")
                    return@addSnapshotListener
                }
                if (querySnap == null) return@addSnapshotListener

                val parsed = querySnap.documents.mapNotNull { doc ->
                    val data = doc.data ?: return@mapNotNull null
                    WaiterLiveOrder.parseFromFirestore(
                        data = data,
                        docId = doc.id,
                        tenantId = cleanTenant,
                        branchId = cleanBranch,
                        includeArchived = true
                    )
                }.sortedByDescending { it.createdAtMillis }

                _snapshot.value = LiveOrdersSnapshot.fromOrders(parsed)
            }
        } catch (t: Throwable) {
            Log.w("WaiterLiveOrdersMgr", "Unable to start orders listener: ${t.message}")
        }
    }

    @Synchronized
    fun stopObserving() {
        try {
            listenerRegistration?.remove()
        } catch (_: Throwable) {}
        listenerRegistration = null
        activeTenant = null
        activeBranch = null
    }
}
