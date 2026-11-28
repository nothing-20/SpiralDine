package com.spiraldine.waiter.data.datasource

import com.spiraldine.waiter.data.local.dao.WaiterBillingDao
import com.spiraldine.waiter.data.local.entity.WaiterBillEntity
import com.spiraldine.waiter.data.local.entity.WaiterPaymentEntity
import com.spiraldine.waiter.data.model.WaiterBill
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

open class WaiterBillingLocalDataSource(
    private val billingDao: WaiterBillingDao
) {
    open fun observeBillForTable(tenantId: String, branchId: String, tableId: String): Flow<WaiterBill?> {
        return billingDao.observeBillForTable(tenantId, branchId, tableId).map { it?.toDomain() }
    }

    open suspend fun getBillForTable(tenantId: String, branchId: String, tableId: String): WaiterBill? {
        return billingDao.getBillForTable(tenantId, branchId, tableId)?.toDomain()
    }

    open suspend fun getBillById(tenantId: String, branchId: String, billId: String): WaiterBill? {
        return billingDao.getBillById(tenantId, branchId, billId)?.toDomain()
    }

    open suspend fun saveBill(bill: WaiterBill) {
        billingDao.insertOrUpdateBill(WaiterBillEntity.fromDomain(bill))
    }

    open suspend fun savePayment(payment: WaiterPaymentEntity) {
        billingDao.insertPayment(payment)
    }

    open suspend fun getPaymentsForBill(tenantId: String, branchId: String, billId: String): List<WaiterPaymentEntity> {
        return billingDao.getPaymentsForBill(tenantId, branchId, billId)
    }

    open suspend fun clearBillForTable(tenantId: String, branchId: String, tableId: String) {
        billingDao.clearBillForTable(tenantId, branchId, tableId)
    }

    open suspend fun clearAll() {
        billingDao.clearAll()
    }
}
