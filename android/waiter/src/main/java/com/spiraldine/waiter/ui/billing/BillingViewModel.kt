package com.spiraldine.waiter.ui.billing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.spiraldine.waiter.data.model.CoverSplit
import com.spiraldine.waiter.data.model.PaymentMethod
import com.spiraldine.waiter.data.model.PaymentSettlementResult
import com.spiraldine.waiter.data.model.PaymentSubmissionRequest
import com.spiraldine.waiter.data.model.SplitType
import com.spiraldine.waiter.data.model.WaiterBill
import com.spiraldine.waiter.data.model.WaiterTable
import com.spiraldine.waiter.data.repository.WaiterBillingRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

sealed class BillingUiState {
    data class Loading(val message: String = "Generating table bill...") : BillingUiState()

    data class Content(
        val bill: WaiterBill,
        val selectedCoverId: String? = null,
        val activePaymentMethod: PaymentMethod = PaymentMethod.CASH,
        val cashTenderedInput: String = "",
        val upiRefInput: String = "",
        val cardRefInput: String = "",
        val cardLast4Input: String = "",
        val cardTypeInput: String = "Credit Card",
        val roomNumberInput: String = "",
        val guestNameInput: String = "",
        val notesInput: String = "",
        val isSubmitting: Boolean = false,
        val isSplitting: Boolean = false,
        val splitMode: SplitType? = null,
        val equalCoversCount: Int = 2,
        val errorMessage: String? = null,
        val settlementSuccess: PaymentSettlementResult? = null
    ) : BillingUiState() {
        val activeCover: CoverSplit?
            get() = bill.splits.find { it.coverId == selectedCoverId }

        val payableAmountCents: Long
            get() = activeCover?.remainingAmountCents ?: bill.remainingAmountCents

        val cashTenderedCents: Long?
            get() = cashTenderedInput.trim().toDoubleOrNull()?.let { (it * 100).toLong() }

        val changeDueCents: Long
            get() {
                val tendered = cashTenderedCents ?: return 0L
                return (tendered - payableAmountCents).coerceAtLeast(0L)
            }

        val isCashTenderSufficient: Boolean
            get() {
                if (activePaymentMethod != PaymentMethod.CASH) return true
                val tendered = cashTenderedCents ?: return false
                return tendered >= payableAmountCents
            }
    }

    data class Error(val message: String) : BillingUiState()
}

class BillingViewModel(
    val tenantId: String,
    val branchId: String,
    val table: WaiterTable,
    private val billingRepository: WaiterBillingRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<BillingUiState>(BillingUiState.Loading())
    val uiState: StateFlow<BillingUiState> = _uiState.asStateFlow()

    init {
        loadBill()
    }

    fun loadBill() {
        _uiState.value = BillingUiState.Loading("Generating table bill...")
        viewModelScope.launch {
            val result = billingRepository.fetchOrGenerateBill(
                tenantId = tenantId,
                branchId = branchId,
                tableId = table.id,
                tableNumber = table.tableNumber,
                sessionId = table.sessionId ?: "SES-${table.id}",
                orderId = null
            )

            result.fold(
                onSuccess = { bill ->
                    val defaultTender = if (bill.remainingAmountCents > 0) {
                        String.format("%.2f", bill.remainingAmountCents / 100.0)
                    } else ""

                    _uiState.value = BillingUiState.Content(
                        bill = bill,
                        cashTenderedInput = defaultTender
                    )
                },
                onFailure = { err ->
                    _uiState.value = BillingUiState.Error(err.message ?: "Failed to load bill.")
                }
            )
        }
    }

    fun selectPaymentMethod(method: PaymentMethod) {
        _uiState.update { current ->
            if (current is BillingUiState.Content) {
                current.copy(activePaymentMethod = method, errorMessage = null)
            } else current
        }
    }

    fun selectCover(coverId: String?) {
        _uiState.update { current ->
            if (current is BillingUiState.Content) {
                val targetCover = current.bill.splits.find { it.coverId == coverId }
                val targetPayable = targetCover?.remainingAmountCents ?: current.bill.remainingAmountCents
                val defaultTender = if (targetPayable > 0) String.format("%.2f", targetPayable / 100.0) else ""
                current.copy(
                    selectedCoverId = coverId,
                    cashTenderedInput = defaultTender,
                    errorMessage = null
                )
            } else current
        }
    }

    fun setCashTendered(input: String) {
        _uiState.update { current ->
            if (current is BillingUiState.Content) {
                current.copy(cashTenderedInput = input, errorMessage = null)
            } else current
        }
    }

    fun setUpiRef(ref: String) {
        _uiState.update { current ->
            if (current is BillingUiState.Content) {
                current.copy(upiRefInput = ref, errorMessage = null)
            } else current
        }
    }

    fun setCardDetails(ref: String, last4: String) {
        _uiState.update { current ->
            if (current is BillingUiState.Content) {
                current.copy(cardRefInput = ref, cardLast4Input = last4, errorMessage = null)
            } else current
        }
    }

    fun setCardType(type: String) {
        _uiState.update { current ->
            if (current is BillingUiState.Content) {
                current.copy(cardTypeInput = type, errorMessage = null)
            } else current
        }
    }

    fun setQuickCashAmount(amountCents: Long) {
        val formatted = String.format(java.util.Locale.US, "%.2f", amountCents / 100.0)
        _uiState.update { current ->
            if (current is BillingUiState.Content) {
                current.copy(cashTenderedInput = formatted, errorMessage = null)
            } else current
        }
    }

    fun setRoomDetails(roomNumber: String, guestName: String) {
        _uiState.update { current ->
            if (current is BillingUiState.Content) {
                current.copy(roomNumberInput = roomNumber, guestNameInput = guestName, errorMessage = null)
            } else current
        }
    }

    fun setNotes(notes: String) {
        _uiState.update { current ->
            if (current is BillingUiState.Content) {
                current.copy(notesInput = notes)
            } else current
        }
    }

    fun clearError() {
        _uiState.update { current ->
            if (current is BillingUiState.Content) {
                current.copy(errorMessage = null)
            } else current
        }
    }

    fun splitBillEqual(coversCount: Int) {
        val current = _uiState.value as? BillingUiState.Content ?: return
        _uiState.value = current.copy(isSplitting = true, errorMessage = null)

        viewModelScope.launch {
            val result = billingRepository.splitBillEqual(
                tenantId = tenantId,
                branchId = branchId,
                tableId = table.id,
                billId = current.bill.billId,
                coversCount = coversCount
            )

            result.fold(
                onSuccess = { splits ->
                    val updatedBill = current.bill.copy(splits = splits, isSplit = true, splitType = "EQUAL")
                    val firstCover = splits.firstOrNull { !it.isPaid }
                    _uiState.value = current.copy(
                        bill = updatedBill,
                        selectedCoverId = firstCover?.coverId,
                        isSplitting = false,
                        splitMode = SplitType.EQUAL,
                        equalCoversCount = coversCount
                    )
                },
                onFailure = { err ->
                    _uiState.value = current.copy(
                        isSplitting = false,
                        errorMessage = err.message ?: "Equal split failed."
                    )
                }
            )
        }
    }

    fun splitBillCustom(amountsCents: List<Long>) {
        val current = _uiState.value as? BillingUiState.Content ?: return
        _uiState.value = current.copy(isSplitting = true, errorMessage = null)

        viewModelScope.launch {
            val result = billingRepository.splitBillCustom(
                tenantId = tenantId,
                branchId = branchId,
                tableId = table.id,
                billId = current.bill.billId,
                customAmountsCents = amountsCents
            )

            result.fold(
                onSuccess = { splits ->
                    val updatedBill = current.bill.copy(splits = splits, isSplit = true, splitType = "CUSTOM_AMOUNT")
                    val firstCover = splits.firstOrNull { !it.isPaid }
                    _uiState.value = current.copy(
                        bill = updatedBill,
                        selectedCoverId = firstCover?.coverId,
                        isSplitting = false,
                        splitMode = SplitType.CUSTOM_AMOUNT
                    )
                },
                onFailure = { err ->
                    _uiState.value = current.copy(
                        isSplitting = false,
                        errorMessage = err.message ?: "Custom split failed."
                    )
                }
            )
        }
    }

    fun splitBillByItem(assignments: Map<String, List<String>>) {
        val current = _uiState.value as? BillingUiState.Content ?: return
        _uiState.value = current.copy(isSplitting = true, errorMessage = null)

        viewModelScope.launch {
            val result = billingRepository.splitBillByItem(
                tenantId = tenantId,
                branchId = branchId,
                tableId = table.id,
                billId = current.bill.billId,
                assignments = assignments
            )

            result.fold(
                onSuccess = { splits ->
                    val updatedBill = current.bill.copy(splits = splits, isSplit = true, splitType = "BY_ITEM")
                    val firstCover = splits.firstOrNull { !it.isPaid }
                    _uiState.value = current.copy(
                        bill = updatedBill,
                        selectedCoverId = firstCover?.coverId,
                        isSplitting = false,
                        splitMode = SplitType.BY_ITEM
                    )
                },
                onFailure = { err ->
                    _uiState.value = current.copy(
                        isSplitting = false,
                        errorMessage = err.message ?: "By-Item split failed."
                    )
                }
            )
        }
    }

    fun splitBillBySeat(seatAssignments: Map<String, Int>) {
        val current = _uiState.value as? BillingUiState.Content ?: return
        _uiState.value = current.copy(isSplitting = true, errorMessage = null)

        viewModelScope.launch {
            val result = billingRepository.splitBillBySeat(
                tenantId = tenantId,
                branchId = branchId,
                tableId = table.id,
                billId = current.bill.billId,
                seatAssignments = seatAssignments
            )

            result.fold(
                onSuccess = { splits ->
                    val updatedBill = current.bill.copy(splits = splits, isSplit = true, splitType = "BY_SEAT")
                    val firstCover = splits.firstOrNull { !it.isPaid }
                    _uiState.value = current.copy(
                        bill = updatedBill,
                        selectedCoverId = firstCover?.coverId,
                        isSplitting = false,
                        splitMode = SplitType.BY_SEAT
                    )
                },
                onFailure = { err ->
                    _uiState.value = current.copy(
                        isSplitting = false,
                        errorMessage = err.message ?: "Seat-wise split failed."
                    )
                }
            )
        }
    }

    fun clearSplit() {
        val current = _uiState.value as? BillingUiState.Content ?: return
        _uiState.value = current.copy(isSplitting = true, errorMessage = null)

        viewModelScope.launch {
            val result = billingRepository.clearSplit(
                tenantId = tenantId,
                branchId = branchId,
                tableId = table.id,
                billId = current.bill.billId
            )

            result.fold(
                onSuccess = {
                    val updatedBill = current.bill.copy(splits = emptyList(), isSplit = false, splitType = null)
                    _uiState.value = current.copy(
                        bill = updatedBill,
                        selectedCoverId = null,
                        isSplitting = false,
                        splitMode = null
                    )
                },
                onFailure = { err ->
                    _uiState.value = current.copy(
                        isSplitting = false,
                        errorMessage = err.message ?: "Unable to clear split."
                    )
                }
            )
        }
    }

    fun settlePayment() {
        val current = _uiState.value as? BillingUiState.Content ?: return
        val payable = current.payableAmountCents

        if (payable <= 0L) {
            _uiState.value = current.copy(errorMessage = "Outstanding balance is zero. Bill is already settled.")
            return
        }

        // Method validations
        if (current.activePaymentMethod == PaymentMethod.CASH) {
            val tendered = current.cashTenderedCents ?: 0L
            if (tendered < payable) {
                _uiState.value = current.copy(errorMessage = "Tendered cash must be at least the payable amount.")
                return
            }
        } else if (current.activePaymentMethod == PaymentMethod.ROOM_CHARGE) {
            if (current.roomNumberInput.isBlank()) {
                _uiState.value = current.copy(errorMessage = "Room Number is required for Hotel Room Charge.")
                return
            }
        }

        _uiState.value = current.copy(isSubmitting = true, errorMessage = null)

        val idempotencyKey = "IDEMP-SETTLE-${current.bill.billId}-${current.selectedCoverId ?: "FULL"}-${System.currentTimeMillis()}-${UUID.randomUUID().toString().take(6)}"

        val request = PaymentSubmissionRequest(
            tenantId = tenantId,
            branchId = branchId,
            billId = current.bill.billId,
            coverId = current.selectedCoverId,
            amountCents = payable,
            paymentMethod = current.activePaymentMethod.id,
            cashTenderedCents = if (current.activePaymentMethod == PaymentMethod.CASH) current.cashTenderedCents else null,
            upiTxnRef = if (current.activePaymentMethod == PaymentMethod.UPI) current.upiRefInput.takeIf { it.isNotBlank() } else null,
            cardRef = if (current.activePaymentMethod == PaymentMethod.CARD) current.cardRefInput.takeIf { it.isNotBlank() } else null,
            cardLast4 = if (current.activePaymentMethod == PaymentMethod.CARD) current.cardLast4Input.takeIf { it.isNotBlank() } else null,
            roomNumber = if (current.activePaymentMethod == PaymentMethod.ROOM_CHARGE) current.roomNumberInput.trim() else null,
            guestName = if (current.activePaymentMethod == PaymentMethod.ROOM_CHARGE) current.guestNameInput.trim().takeIf { it.isNotBlank() } else null,
            idempotencyKey = idempotencyKey,
            notes = current.notesInput.takeIf { it.isNotBlank() } ?: when (current.activePaymentMethod) {
                PaymentMethod.CASH -> "Cash collected at table by waiter"
                PaymentMethod.UPI -> "UPI QR payment verified by waiter"
                PaymentMethod.CARD -> "${current.cardTypeInput} EDC payment confirmed by waiter"
                PaymentMethod.ROOM_CHARGE -> "Room charge"
            }
        )

        viewModelScope.launch {
            val result = billingRepository.settlePayment(
                tableId = table.id,
                tableNumber = table.tableNumber,
                request = request
            )

            result.fold(
                onSuccess = { res ->
                    // Update current bill state
                    val updatedSplits = current.bill.splits.map { cov ->
                        if (cov.coverId == current.selectedCoverId) {
                            cov.copy(isPaid = true, paidAmountCents = payable)
                        } else cov
                    }
                    val updatedBill = current.bill.copy(
                        remainingAmountCents = res.remainingBalanceCents,
                        paymentStatus = res.paymentStatus,
                        splits = updatedSplits,
                        alreadySettled = res.isFullySettled
                    )
                    _uiState.value = current.copy(
                        bill = updatedBill,
                        isSubmitting = false,
                        settlementSuccess = res
                    )
                },
                onFailure = { err ->
                    _uiState.value = current.copy(
                        isSubmitting = false,
                        errorMessage = err.message ?: "Payment settlement failed."
                    )
                }
            )
        }
    }
}
