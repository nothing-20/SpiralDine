package com.spiraldine.owner.data.model

data class OrderItemRecord(
    val orderItemId: String = "",
    val name: String = "",
    val quantity: Int = 1,
    val price: Double = 0.0,
    val notes: String = "",
    val seatNumber: Int? = null
)

data class OwnerCoverSplitItem(
    val orderItemId: String = "",
    val name: String = "",
    val count: Int = 1,
    val unitPriceCents: Long = 0L,
    val totalPriceCents: Long = 0L,
    val seatNumber: Int? = null
)

data class OwnerCoverSplit(
    val coverId: String = "",
    val coverNumber: Int = 1,
    val coverName: String = "",
    val seatNumber: Int? = null,
    val allocatedAmountCents: Long = 0L,
    val paidAmountCents: Long = 0L,
    val isPaid: Boolean = false,
    val paymentMethod: String? = null,
    val itemIds: List<String> = emptyList(),
    val items: List<OwnerCoverSplitItem> = emptyList()
)

data class OrderRecord(
    val id: String = "",
    val orderNumber: String = "",
    val invoiceNumber: String = "",
    val tableNumber: String = "",
    val diningOption: String = "Dine-In",
    val customerName: String = "Guest Diner",
    val waiterName: String = "",
    val status: String = "PENDING",
    val items: List<OrderItemRecord> = emptyList(),
    val subtotal: Double = 0.0,
    val tax: Double = 0.0,
    val serviceCharge: Double = 0.0,
    val roundOff: Double = 0.0,
    val discount: Double = 0.0,
    val discountLabel: String = "",
    val total: Double = 0.0,
    val paymentMethod: String = "UPI / Counter",
    val paymentStatus: String = "pending",
    val paymentBreakdown: Map<String, Double> = emptyMap(),
    val isSplit: Boolean = false,
    val splitType: String? = null,
    val splits: List<OwnerCoverSplit> = emptyList(),
    val createdAt: String = "",
    val paidAt: String = "",
    val reprintCount: Int = 0,
    val tenantId: String = "",
    val branchId: String = "main"
)

data class ReservationRecord(
    val id: String = "",
    val customerName: String = "Guest Diner",
    val customerPhone: String = "",
    val customerEmail: String = "",
    val date: String = "",
    val time: String = "",
    val guests: Int = 2,
    val tableNumber: String = "",
    val tableId: String = "",
    val assignedTableId: String = "",
    val assignedTableNumber: String = "",
    val assignedWaiterId: String = "",
    val assignedWaiterName: String = "",
    val seatingPreference: String = "Indoor",
    val specialNotes: String = "",
    val status: String = "Pending", // Pending, Modified, Confirmed, Arrived, Seated, Completed, Rejected, Cancelled
    val createdAt: String = "",
    val tenantId: String = "",
    val branchId: String = "main"
)

data class MenuItemRecord(
    val id: String = "",
    val name: String = "",
    val description: String = "",
    val category: String = "Mains",
    val categoryId: String = "",
    val price: Double = 0.0,
    val discountPrice: Double? = null,
    val type: String = "veg",
    val prepTime: Int = 15,
    val spiceLevel: String = "none",
    val productionMode: String = "On Demand",
    val defaultBatchSize: Int = 50,
    val availableServings: Int = 50,
    val lowStockThreshold: Int = 10,
    val autoUnavailable: Boolean = true,
    val showServingsToStaff: Boolean = true,
    val allowRefill: Boolean = true,
    val preparationMethod: String = "fresh",
    val image: String = "",
    val available: Boolean = true,
    val isPublished: Boolean = true,
    val isBestSeller: Boolean = false,
    val isRecommended: Boolean = false,
    val tenantId: String = ""
)

data class CategoryRecord(
    val id: String = "",
    val name: String = "",
    val description: String = "",
    val order: Int = 1,
    val itemCount: Int = 0,
    val image: String = "",
    val isActive: Boolean = true,
    val tenantId: String = ""
)

data class MenuVariantRecord(
    val id: String = "",
    val itemId: String = "",
    val itemName: String = "",
    val name: String = "Regular",
    val price: Double = 0.0,
    val priceOffset: Double = 0.0,
    val isAvailable: Boolean = true,
    val tenantId: String = ""
)

data class MenuAddonRecord(
    val id: String = "",
    val itemId: String = "",
    val name: String = "",
    val price: Double = 0.0,
    val isAvailable: Boolean = true,
    val isGlobal: Boolean = true,
    val applicableItems: List<String> = emptyList(),
    val tenantId: String = ""
)

data class ComboItemRecord(
    val itemId: String = "",
    val itemName: String = "",
    val quantity: Int = 1
)

data class MenuComboRecord(
    val id: String = "",
    val name: String = "",
    val description: String = "",
    val price: Double = 0.0,
    val items: List<ComboItemRecord> = emptyList(),
    val image: String = "",
    val isAvailable: Boolean = true,
    val isPublished: Boolean = true,
    val tenantId: String = ""
)

data class FloorRecord(
    val id: String = "",
    val name: String = "Ground Floor",
    val level: Int = 0,
    val tenantId: String = ""
)

data class SectionRecord(
    val id: String = "",
    val name: String = "Main Dining",
    val floorId: String = "",
    val tenantId: String = ""
)

data class FloorPlanElementRecord(
    val id: String = "",
    val type: String = "entrance",
    val label: String = "ENTRANCE",
    val subLabel: String = "MAIN DOOR",
    val xPct: Double = 88.0,
    val yPct: Double = 22.0,
    val wPct: Double = 6.0,
    val hPct: Double = 18.0,
    val rotation: Double = 0.0
)

data class FloorPlanLayoutRecord(
    val floorKey: String = "",
    val canvasWidth: Double = 1000.0,
    val canvasHeight: Double = 700.0,
    val elements: List<FloorPlanElementRecord> = emptyList(),
    val tablePctPositions: Map<String, Pair<Double, Double>> = emptyMap()
)

data class TableRecord(
    val id: String = "",
    val tableNumber: String = "",
    val tableName: String = "",
    val floor: String = "Ground Floor",
    val section: String = "Main Dining",
    val capacity: Int = 4,
    val shape: String = "square", // square, circle, rectangle
    val positionX: Double = 0.0,
    val positionY: Double = 0.0,
    val notes: String = "",
    val status: String = "AVAILABLE", // AVAILABLE, OCCUPIED, RESERVED, CLEANING, DISABLED
    val qrCodeId: String = "",
    val isActive: Boolean = true,
    val tenantId: String = ""
)

data class StaffRecord(
    val id: String = "",
    val name: String = "",
    val email: String = "",
    val phone: String = "",
    val role: String = "waiter", // waiter, kitchen, manager, cashier, reception, admin
    val department: String = "Service",
    val active: Boolean = true,
    val status: String = "active", // invited, active, suspended, archived
    val invitedAt: String = "",
    val activationToken: String = "",
    val tenantId: String = ""
)

data class ShiftRecord(
    val id: String = "",
    val shiftNumber: String = "",
    val openedBy: String = "Owner",
    val openedByName: String = "Owner",
    val openedAt: String = "",
    val closedAt: String? = null,
    val status: String = "OPEN", // OPEN, CLOSED
    val openingCash: Double = 0.0,
    val expectedClosingCash: Double = 0.0,
    val actualClosingCash: Double = 0.0,
    val cashDifference: Double = 0.0,
    val cashSales: Double = 0.0,
    val upiSales: Double = 0.0,
    val cardSales: Double = 0.0,
    val walletSales: Double = 0.0,
    val totalRefunds: Double = 0.0,
    val totalDiscounts: Double = 0.0,
    val totalComplimentaryValue: Double = 0.0,
    val totalSales: Double = 0.0,
    val ordersCount: Int = 0,
    val notes: String = "",
    val tenantId: String = ""
)

data class ShiftLiveBalances(
    val cashSales: Double = 0.0,
    val upiSales: Double = 0.0,
    val cardSales: Double = 0.0,
    val walletSales: Double = 0.0,
    val totalRefunds: Double = 0.0,
    val totalDiscounts: Double = 0.0,
    val totalComplimentaryValue: Double = 0.0,
    val expectedClosingCash: Double = 0.0
)

object ShiftBalancesCalculator {
    fun calculate(
        shift: ShiftRecord?,
        transactions: List<TransactionRecord>,
        refunds: List<RefundRecord>
    ): ShiftLiveBalances {
        if (shift == null) return ShiftLiveBalances()
        val openMs = parseIsoMillis(shift.openedAt)

        var cash = 0.0
        var upi = 0.0
        var card = 0.0
        var wallet = 0.0
        var discounts = 0.0

        transactions.forEach { tx ->
            val txMs = parseIsoMillis(tx.orderTime)
            if (openMs == 0L || txMs >= openMs) {
                if (tx.paymentBreakdown.isNotEmpty()) {
                    cash += tx.paymentBreakdown["cash"] ?: 0.0
                    upi += tx.paymentBreakdown["upi"] ?: 0.0
                    card += tx.paymentBreakdown["card"] ?: 0.0
                    wallet += tx.paymentBreakdown["wallet"] ?: 0.0
                } else if (tx.paymentStatus.equals("paid", true)) {
                    when {
                        tx.paymentMethod.contains("upi", true) -> upi += tx.total
                        tx.paymentMethod.contains("card", true) -> card += tx.total
                        tx.paymentMethod.contains("wallet", true) -> wallet += tx.total
                        else -> cash += tx.total
                    }
                }
                discounts += tx.discount
            }
        }

        val shiftRefunds = refunds.filter { rf ->
            val rfMs = parseIsoMillis(rf.createdAt)
            openMs == 0L || rfMs >= openMs
        }
        val totalRefunds = shiftRefunds.sumOf { it.amount }
        val expectedClosing = (shift.openingCash + cash - totalRefunds).coerceAtLeast(0.0)

        return ShiftLiveBalances(
            cashSales = cash,
            upiSales = upi,
            cardSales = card,
            walletSales = wallet,
            totalRefunds = totalRefunds,
            totalDiscounts = discounts,
            totalComplimentaryValue = shift.totalComplimentaryValue,
            expectedClosingCash = expectedClosing
        )
    }

    private fun parseIsoMillis(raw: String): Long {
        if (raw.isBlank()) return 0L
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd HH:mm:ss"
        )
        for (p in patterns) {
            try {
                val sdf = java.text.SimpleDateFormat(p, java.util.Locale.US).apply {
                    timeZone = java.util.TimeZone.getTimeZone("UTC")
                }
                return sdf.parse(raw)?.time ?: continue
            } catch (_: Exception) {}
        }
        return 0L
    }
}

data class PeakBillingSlot(
    val hourLabel: String,
    val count: Int,
    val isPeak: Boolean = false
)

data class SalesSummaryDistribution(
    val cash: Double = 0.0,
    val upi: Double = 0.0,
    val card: Double = 0.0,
    val wallet: Double = 0.0,
    val total: Double = 0.0,
    val peakSlots: List<PeakBillingSlot> = emptyList()
)

object SalesSummaryCalculator {
    fun calculate(
        transactions: List<TransactionRecord>,
        timeZone: java.util.TimeZone = java.util.TimeZone.getTimeZone("Asia/Kolkata")
    ): SalesSummaryDistribution {
        var cash = 0.0
        var upi = 0.0
        var card = 0.0
        var wallet = 0.0

        val hourCounts = IntArray(8)
        val slotStarts = listOf(9, 11, 13, 15, 17, 19, 21, 23)

        transactions.forEach { tx ->
            val bdCash = tx.paymentBreakdown["cash"] ?: 0.0
            val bdUpi = tx.paymentBreakdown["upi"] ?: 0.0
            val bdCard = tx.paymentBreakdown["card"] ?: 0.0
            val bdWallet = tx.paymentBreakdown["wallet"] ?: 0.0
            val bdSum = bdCash + bdUpi + bdCard + bdWallet

            if (bdSum > 0.0) {
                cash += bdCash
                upi += bdUpi
                card += bdCard
                wallet += bdWallet
            } else {
                when {
                    tx.paymentMethod.contains("upi", true) -> upi += tx.total
                    tx.paymentMethod.contains("card", true) -> card += tx.total
                    tx.paymentMethod.contains("wallet", true) -> wallet += tx.total
                    else -> cash += tx.total
                }
            }

            val parsedDate = com.spiraldine.owner.data.util.RevenueCalculator.parseDate(tx.orderTime)
            if (parsedDate != null) {
                val cal = java.util.Calendar.getInstance(timeZone).apply { time = parsedDate }
                val hour = cal.get(java.util.Calendar.HOUR_OF_DAY)
                slotStarts.forEachIndexed { idx, startHour ->
                    val matches = if (startHour == 23) (hour == 23 || hour == 0) else (hour >= startHour && hour < startHour + 2)
                    if (matches) {
                        hourCounts[idx]++
                    }
                }
            }
        }

        val maxCount = hourCounts.maxOrNull() ?: 0
        val slots = slotStarts.mapIndexed { idx, startHour ->
            val endHour = (startHour + 2) % 24
            val endLabel = if (endHour == 1) "01:00" else "$endHour:00"
            val count = hourCounts[idx]
            PeakBillingSlot(
                hourLabel = "$startHour:00 - $endLabel",
                count = count,
                isPeak = maxCount > 0 && count == maxCount
            )
        }

        return SalesSummaryDistribution(
            cash = cash,
            upi = upi,
            card = card,
            wallet = wallet,
            total = cash + upi + card + wallet,
            peakSlots = slots
        )
    }
}

data class RefundRecord(
    val id: String = "",
    val orderId: String = "",
    val invoiceNumber: String = "",
    val tableNumber: String = "",
    val transactionId: String = "",
    val amount: Double = 0.0,
    val reason: String = "",
    val type: String = "full", // full, partial, void
    val status: String = "COMPLETED",
    val createdAt: String = "",
    val processedBy: String = "Owner",
    val tenantId: String = ""
)

data class InventoryIngredientRecord(
    val id: String = "",
    val name: String = "",
    val category: String = "Vegetables", // Vegetables, Meat, Dairy, Dry Goods, Beverages, Spices, Bakery, Other
    val currentStock: Double = 0.0,
    val minStock: Double = 5.0,
    val maxStock: Double = 50.0,
    val reorderLevel: Double = 10.0,
    val unit: String = "kg", // kg, g, liters, ml, pieces, packs
    val purchaseCost: Double = 0.0,
    val supplierId: String = "",
    val supplierName: String = "",
    val storageLocation: String = "Pantry", // Fridge, Freezer, Pantry, Dry Storage, Bar, Kitchen Shelf
    val expiryDate: String = "",
    val tenantId: String = ""
)

data class InventoryRecipeIngredient(
    val ingredientId: String = "",
    val ingredientName: String = "",
    val quantity: Double = 0.0,
    val unit: String = "g"
)

data class InventoryRecipeRecord(
    val id: String = "",
    val menuItemId: String = "",
    val menuItemName: String = "",
    val yield: Int = 1,
    val version: String = "v1.0",
    val ingredients: List<InventoryRecipeIngredient> = emptyList(),
    val costPerServing: Double = 0.0,
    val tenantId: String = ""
)

data class StockMovementRecord(
    val id: String = "",
    val ingredientId: String = "",
    val ingredientName: String = "",
    val change: Double = 0.0,
    val type: String = "ADJUSTMENT", // purchase, consumption, waste, adjustment, manual_correction
    val reason: String = "",
    val timestamp: String = "",
    val performedBy: String = "Owner",
    val tenantId: String = "",
    val unit: String = "kg",
    val unitPricePaise: Long = 0L,
    val totalValuePaise: Long = 0L
)

data class SupplierRecord(
    val id: String = "",
    val name: String = "",
    val contactPerson: String = "",
    val email: String = "",
    val phone: String = "",
    val category: String = "General",
    val leadTimeDays: Int = 2,
    val active: Boolean = true,
    val tenantId: String = "",
    val companyName: String = "",
    val address: String = "",
    val gstNumber: String = "",
    val paymentTerms: String = "Net 15",
    val deliverySchedule: String = "Weekly",
    val rating: Int = 5,
    val notes: String = ""
)

data class GoodsReceiptRecord(
    val id: String = "",
    val receiptNumber: String = "",
    val poId: String = "",
    val poNumber: String = "",
    val supplierId: String = "",
    val supplierName: String = "",
    val totalReceivedValuePaise: Long = 0L,
    val invoiceNumber: String = "",
    val notes: String = "",
    val receivedBy: String = "",
    val receivedAt: String = "",
    val tenantId: String = ""
)

data class WasteLogRecord(
    val id: String = "",
    val ingredientId: String = "",
    val ingredientName: String = "",
    val quantity: Double = 0.0,
    val unit: String = "kg",
    val reason: String = "Spoilage", // Spoilage, Expired, Damaged, Spill, Preparation Loss
    val notes: String = "",
    val cost: Double = 0.0,
    val timestamp: String = "",
    val tenantId: String = ""
)

data class PurchaseSuggestionRecord(
    val ingredientId: String = "",
    val ingredientName: String = "",
    val currentStock: Double = 0.0,
    val reorderLevel: Double = 10.0,
    val maxStock: Double = 50.0,
    val suggestedQuantity: Double = 40.0,
    val unit: String = "kg",
    val estimatedCost: Double = 0.0
)

data class PromotionRecord(
    val id: String = "",
    val title: String = "",
    val code: String = "",
    val discountType: String = "percentage",
    val discountValue: Double = 15.0,
    val minOrder: Double = 25.0,
    val active: Boolean = true,
    val tenantId: String = ""
)

data class HealthDimensionRecord(
    val id: String = "",
    val title: String = "",
    val score: Int? = null,
    val weight: Int = 20,
    val status: String = "available", // "available" or "insufficient_data"
    val explanation: String = "",
    val metrics: Map<String, String> = emptyMap()
)

data class UserProfile(
    val uid: String = "",
    val email: String = "",
    val displayName: String = "",
    val role: String = "owner",
    val tenantId: String = "",
    val branchId: String = "main",
    val restaurantName: String = "",
    val photoUrl: String? = null,
    val isVerified: Boolean = true
)

data class RestaurantOverview(
    val name: String = "SpiralDine Restaurant",
    val branch: String = "Main Dining",
    val isOpen: Boolean = true,
    val todaySales: Double = 0.0,
    val todayOrders: Int = 0,
    val pendingOrders: Int = 0,
    val completedOrders: Int = 0,
    val businessHealthScore: Int = 85,
    val businessHealthMax: Int = 100,
    val businessHealthLabel: String = "Healthy",
    val businessHealthCoverage: Int = 80,
    val businessHealthTrend: String = "Stable",
    val currentFY: String = "2026-27",
    val annualNetRevenue: Double = 0.0,
    val annualOrdersCount: Int = 0,
    val annualAvgMonthly: Double = 0.0,
    val healthDimensions: List<HealthDimensionRecord> = emptyList(),
    val email: String = "",
    val logoUrl: String? = null,
    val address: String = "",
    val gstNumber: String = "",
    val fssaiNumber: String = ""
)

sealed interface TenantResolutionState {
    object Idle : TenantResolutionState
    object Loading : TenantResolutionState
    data class Resolved(val tenantId: String, val restaurantName: String, val branchId: String? = null) : TenantResolutionState
    data class NoTenantAssigned(val uid: String) : TenantResolutionState
    data class Error(val message: String) : TenantResolutionState
    object NotAuthenticated : TenantResolutionState
}

data class BranchRecord(
    val id: String = "main",
    val name: String = "Main Dining",
    val code: String = "",
    val address: String = "",
    val city: String = "",
    val phone: String = "",
    val managerName: String = "",
    val tablesCount: Int = 10,
    val isDefault: Boolean = true,
    val isActive: Boolean = true,
    val tenantId: String = ""
)

data class RestaurantDetailRecord(
    val id: String = "",
    val name: String = "SpiralDine Bistro",
    val address: String = "",
    val city: String = "",
    val phone: String = "",
    val cuisine: String = "Multicuisine",
    val planTier: String = "pro",
    val status: String = "active", // active, suspended, inactive
    val isOpen: Boolean = true,
    val managerId: String = "",
    val managerName: String = "Unassigned",
    val tableCount: Int = 0,
    val staffCount: Int = 0,
    val todaySales: Double = 0.0,
    val todayOrders: Int = 0,
    val ownerUid: String = "",
    val createdAt: String = "",
    val updatedAt: String = ""
)

data class RestaurantPortfolioKpis(
    val totalLocations: Int = 0,
    val activeCount: Int = 0,
    val totalOrders: Int = 0,
    val managedTables: Int = 0
)

object RestaurantPortfolioHelper {
    fun filter(
        restaurants: List<RestaurantDetailRecord>,
        searchQuery: String,
        statusFilter: String,
        locationFilter: String
    ): List<RestaurantDetailRecord> {
        val q = searchQuery.trim()
        return restaurants.filter { r ->
            val matchQuery = q.isBlank() ||
                r.name.contains(q, ignoreCase = true) ||
                r.city.contains(q, ignoreCase = true) ||
                r.id.contains(q, ignoreCase = true) ||
                r.cuisine.contains(q, ignoreCase = true)

            val matchStatus = when (statusFilter.lowercase(java.util.Locale.ROOT)) {
                "active" -> r.status.isBlank() || r.status.equals("active", ignoreCase = true)
                "suspended", "inactive" -> r.status.equals("suspended", ignoreCase = true) || r.status.equals("inactive", ignoreCase = true)
                else -> true
            }

            val matchLocation = locationFilter.isBlank() ||
                locationFilter.equals("all", ignoreCase = true) ||
                r.city.equals(locationFilter, ignoreCase = true)

            matchQuery && matchStatus && matchLocation
        }
    }

    fun computeKpis(restaurants: List<RestaurantDetailRecord>): RestaurantPortfolioKpis {
        return RestaurantPortfolioKpis(
            totalLocations = restaurants.size,
            activeCount = restaurants.count { it.status.isBlank() || it.status.equals("active", ignoreCase = true) },
            totalOrders = restaurants.sumOf { it.todayOrders },
            managedTables = restaurants.sumOf { it.tableCount }
        )
    }

    fun monogramInitial(name: String): String {
        val ch = name.trim().firstOrNull { it.isLetterOrDigit() } ?: 'R'
        return ch.uppercaseChar().toString()
    }
}

data class BranchTransferRecord(
    val id: String = "",
    val sourceRestaurantId: String = "",
    val sourceRestaurantName: String = "Main Dining",
    val destRestaurantId: String = "",
    val destRestaurantName: String = "Downtown Branch",
    val itemId: String = "",
    val itemName: String = "Ingredient",
    val quantity: Double = 10.0,
    val unit: String = "kg",
    val requesterName: String = "Kitchen Lead",
    val approverName: String = "",
    val status: String = "Requested", // Requested, Approved, Dispatched, Received, Completed, Rejected
    val notes: String = "",
    val dispatchedAt: String = "",
    val receivedAt: String = "",
    val createdAt: String = "",
    val tenantId: String = ""
)

data class CustomerRecord(
    val id: String = "",
    val name: String = "Guest Diner",
    val phone: String = "",
    val email: String = "",
    val totalVisits: Int = 1,
    val totalSpend: Double = 0.0,
    val averageOrderValue: Double = 0.0,
    val lastVisit: String = "",
    val loyaltyPoints: Int = 0,
    val segment: String = "New", // New, Returning, Frequent, Inactive
    val tenantId: String = ""
)

data class FeedbackRecord(
    val id: String = "",
    val customerName: String = "Guest Diner",
    val rating: String = "Good",
    val category: String = "Food", // Food, Service, Cleanliness, Ambience, Waiting Time, Other
    val notes: String = "",
    val orderId: String = "",
    val tableNumber: String = "",
    val isComplaint: Boolean = false,
    val status: String = "New", // New, Assigned, In Progress, Resolved
    val assignedToName: String = "",
    val internalNotes: String = "",
    val submittedAt: String = "",
    val tenantId: String = ""
)

data class ReviewRecord(
    val id: String = "",
    val customerName: String = "Guest Diner",
    val rating: Int = 5,
    val comments: String = "",
    val orderId: String = "",
    val diningOption: String = "Dine-In",
    val foodQuality: Int = 5,
    val serviceSpeed: Int = 5,
    val ambience: Int = 5,
    val wouldRecommend: Boolean = true,
    val createdAt: String = "",
    val tenantId: String = "",
    val cleanliness: Int = 5,
    val tableNumber: String = "",
    val revisitIntention: String = "Yes",
    val isAnonymous: Boolean = false,
    val isComplaint: Boolean = false,
    val status: String = "Published"
)

data class CampaignRecord(
    val id: String = "",
    val name: String = "",
    val description: String = "",
    val targetAudience: String = "All Diners", // All Diners, New Customers, Returning Customers, Inactive Diners, VIP
    val discountType: String = "percentage", // percentage, flat
    val discountValue: Double = 15.0,
    val promoCode: String = "",
    val minSpend: Double = 20.0,
    val startDate: String = "",
    val endDate: String = "",
    val status: String = "Active", // Active, Paused, Completed
    val redemptionsCount: Int = 0,
    val tenantId: String = ""
)

data class AlertRecord(
    val id: String = "",
    val title: String = "System Alert",
    val message: String = "",
    val category: String = "Operations", // Critical, Operations, Inventory, Finance, Customers, Staff, System
    val severity: String = "warning", // critical, warning, info
    val source: String = "Operational Watcher",
    val read: Boolean = false,
    val resolved: Boolean = false,
    val assignedToName: String = "",
    val createdAt: String = "",
    val tenantId: String = ""
)

data class AuditLogRecord(
    val id: String = "",
    val action: String = "",
    val module: String = "",
    val actorName: String = "System",
    val actorRole: String = "owner",
    val description: String = "",
    val status: String = "success", // success, warning, failure
    val ipAddress: String = "",
    val timestamp: String = "",
    val tenantId: String = ""
)

data class ReportSummaryRecord(
    val type: String = "sales",
    val title: String = "Sales Summary Report",
    val period: String = "This Month",
    val totalGross: Double = 0.0,
    val totalNet: Double = 0.0,
    val totalTax: Double = 0.0,
    val totalDiscount: Double = 0.0,
    val totalOrders: Int = 0,
    val recordsCount: Int = 0,
    val generatedAt: String = ""
)

data class AutomationRuleRecord(
    val id: String = "",
    val name: String = "",
    val description: String = "",
    val triggerEvent: String = "ORDER_COMPLETED",
    val actionType: String = "NOTIFY",
    val enabled: Boolean = true,
    val lastRun: String = "",
    val executionCount: Int = 0,
    val tenantId: String = ""
)

data class AutomationScheduleRecord(
    val id: String = "",
    val name: String = "",
    val cronExpression: String = "0 22 * * *",
    val taskType: String = "DAILY_BRIEF",
    val active: Boolean = true,
    val lastRunAt: String = "",
    val nextRunAt: String = "",
    val tenantId: String = ""
)

data class AutomationLogRecord(
    val id: String = "",
    val ruleId: String = "",
    val ruleName: String = "",
    val triggerType: String = "SCHEDULE",
    val status: String = "SUCCESS", // SUCCESS, FAILURE, SKIPPED
    val message: String = "",
    val executionTimeMs: Long = 0L,
    val timestamp: String = "",
    val tenantId: String = ""
)

data class DailyBriefRecord(
    val id: String = "",
    val date: String = "",
    val revenueTodayPaise: Long = 0L,
    val ordersCount: Int = 0,
    val topDish: String = "Special Biryani",
    val criticalAlertsCount: Int = 0,
    val summaryMarkdown: String = "",
    val generatedAt: String = "",
    val tenantId: String = ""
)

data class BusinessGoalRecord(
    val id: String = "",
    val title: String = "",
    val type: String = "revenue", // revenue, csat, waste, prep_time
    val targetValue: Double = 0.0,
    val currentValue: Double = 0.0,
    val unit: String = "₹",
    val deadline: String = "",
    val status: String = "on_track", // on_track, at_risk, completed
    val tenantId: String = ""
)

data class StrategyPlanRecord(
    val id: String = "",
    val title: String = "",
    val goalId: String = "",
    val category: String = "Growth",
    val actionItems: List<String> = emptyList(),
    val status: String = "active", // active, completed, paused
    val estimatedImpact: String = "+15% MoM",
    val tenantId: String = ""
)

data class AIRecommendationRecord(
    val id: String = "",
    val title: String = "",
    val description: String = "",
    val category: String = "revenue", // revenue, inventory, kitchen, dining
    val impactScore: Int = 85,
    val priority: String = "high", // high, medium, low
    val actionLabel: String = "Apply Recommendation",
    val isImplemented: Boolean = false,
    val createdAt: String = "",
    val tenantId: String = ""
)

data class ShiftClosingReportRecord(
    val tablesServed: Int = 0,
    val ordersDelivered: Int = 0,
    val revenue: Double = 0.0,
    val cashTotal: Double = 0.0,
    val cardTotal: Double = 0.0,
    val upiTotal: Double = 0.0,
    val tips: Double = 0.0,
    val completedTasks: Int = 0,
    val pendingTasks: Int = 0,
    val incidents: Int = 0,
    val avgServiceTime: String = ""
)

data class ShiftClosingRequestRecord(
    val id: String = "",
    val tenantId: String = "",
    val staffId: String = "",
    val staffName: String = "",
    val staffEmail: String = "",
    val role: String = "waiter",
    val status: String = "pending", // pending, approved, rejected, closed
    val createdAt: String = "",
    val notes: String = "",
    val reviewedBy: String? = null,
    val reviewedAt: String? = null,
    val reviewNotes: String = "",
    val closedAt: String? = null,
    val report: ShiftClosingReportRecord = ShiftClosingReportRecord()
)

data class PurchaseOrderItemRecord(
    val ingredientId: String = "",
    val ingredientName: String = "",
    val unit: String = "kg",
    val quantity: Double = 0.0,
    val unitPricePaise: Long = 0L,
    val taxRate: Double = 0.0,
    val lineTotalPaise: Long = 0L,
    val receivedQuantity: Double = 0.0,
    val notes: String = ""
)

data class PurchaseOrderRecord(
    val id: String = "",
    val poNumber: String = "",
    val tenantId: String = "",
    val supplierId: String = "",
    val supplierName: String = "",
    val supplierPhone: String = "",
    val supplierEmail: String = "",
    val items: List<PurchaseOrderItemRecord> = emptyList(),
    val status: String = "DRAFT", // DRAFT, SENT, CONFIRMED, PARTIALLY_RECEIVED, DELIVERED, RECEIVED, CANCELLED
    val subtotalPaise: Long = 0L,
    val taxTotalPaise: Long = 0L,
    val deliveryChargePaise: Long = 0L,
    val grandTotalPaise: Long = 0L,
    val expectedDeliveryDate: String = "",
    val internalNotes: String = "",
    val createdAt: String = "",
    val createdByName: String = "Owner"
)

data class PurchaseOrderTotals(
    val normalizedItems: List<PurchaseOrderItemRecord>,
    val subtotalPaise: Long,
    val taxTotalPaise: Long,
    val deliveryChargePaise: Long,
    val grandTotalPaise: Long
)

object PurchaseOrderCalculator {
    fun calculateTotals(
        items: List<PurchaseOrderItemRecord>,
        deliveryChargePaise: Long = 0L
    ): PurchaseOrderTotals {
        var subtotal = 0L
        var taxTotal = 0L
        val normalized = items.map { item ->
            val qty = item.quantity.coerceAtLeast(0.0)
            val unitPrice = item.unitPricePaise.coerceAtLeast(0L)
            val lineTotal = Math.round(qty * unitPrice.toDouble())
            val taxRate = item.taxRate.coerceAtLeast(0.0)
            val lineTax = Math.round(lineTotal.toDouble() * (taxRate / 100.0))
            subtotal += lineTotal
            taxTotal += lineTax
            item.copy(
                quantity = qty,
                unitPricePaise = unitPrice,
                lineTotalPaise = lineTotal
            )
        }
        val safeDelivery = deliveryChargePaise.coerceAtLeast(0L)
        return PurchaseOrderTotals(
            normalizedItems = normalized,
            subtotalPaise = subtotal,
            taxTotalPaise = taxTotal,
            deliveryChargePaise = safeDelivery,
            grandTotalPaise = subtotal + taxTotal + safeDelivery
        )
    }
}

data class WalkInOrderTotals(
    val subtotalPaise: Double,
    val taxPaise: Double,
    val totalPaise: Double
)

object WalkInOrderCalculator {
    fun calculateTotals(
        itemPricesAndCounts: List<Pair<Double, Int>>,
        taxRatePercent: Double = 5.0
    ): WalkInOrderTotals {
        val subtotal = itemPricesAndCounts.sumOf { (pricePaise, qty) ->
            pricePaise.coerceAtLeast(0.0) * qty.coerceAtLeast(0)
        }
        val tax = Math.round(subtotal * (taxRatePercent.coerceAtLeast(0.0) / 100.0)).toDouble()
        return WalkInOrderTotals(
            subtotalPaise = subtotal,
            taxPaise = tax,
            totalPaise = subtotal + tax
        )
    }
}

data class InventoryAnalyticsSummary(
    val kitchenStockValuePaise: Long,
    val valuedItemsCount: Int,
    val unvaluedItemsCount: Int,
    val criticalCount: Int,
    val lowCount: Int,
    val outOfStockCount: Int,
    val wasteCostPaise: Double,
    val monthlyPurchasesPaise: Long,
    val monthlyReceiptsCount: Int,
    val annualPurchasesPaise: Long,
    val annualReceiptsCount: Int,
    val annualYoyChangePct: Int?,
    val fyLabel: String,
    val todayConsumptionUnits: Double,
    val todayConsumptionValuePaise: Double,
    val accuracyStatus: String,
    val adjustmentsCount: Int,
    val turnoverRatio: Double
)

object InventoryAnalyticsCalculator {
    private fun parseIsoMillis(raw: String): Long? {
        if (raw.isBlank()) return null
        return try {
            java.time.Instant.parse(raw).toEpochMilli()
        } catch (_: Exception) {
            try {
                java.time.LocalDate.parse(raw.take(10))
                    .atStartOfDay(java.time.ZoneId.of("Asia/Kolkata"))
                    .toInstant()
                    .toEpochMilli()
            } catch (_: Exception) {
                null
            }
        }
    }

    fun calculatePurchasesForPeriod(
        receipts: List<GoodsReceiptRecord>,
        movements: List<StockMovementRecord>,
        startMs: Long,
        endMs: Long
    ): Pair<Long, Int> {
        if (receipts.isNotEmpty()) {
            val matching = receipts.filter { r ->
                val t = parseIsoMillis(r.receivedAt)
                t != null && t in startMs..endMs
            }
            val total = matching.sumOf { it.totalReceivedValuePaise }
            return total to matching.size
        }
        val matchingMvts = movements.filter { m ->
            val t = parseIsoMillis(m.timestamp)
            m.type.equals("purchase", true) && t != null && t in startMs..endMs
        }
        val total = matchingMvts.sumOf { m ->
            if (m.totalValuePaise > 0L) m.totalValuePaise
            else Math.round(kotlin.math.abs(m.change) * m.unitPricePaise.toDouble())
        }
        return total to matchingMvts.size
    }

    fun calculateSummary(
        ingredients: List<InventoryIngredientRecord>,
        movements: List<StockMovementRecord>,
        wasteLogs: List<WasteLogRecord>,
        goodsReceipts: List<GoodsReceiptRecord>,
        selectedFyStartYear: Int,
        nowMillis: Long = System.currentTimeMillis()
    ): InventoryAnalyticsSummary {
        var stockValue = 0L
        var valued = 0
        var unvalued = 0
        var critical = 0
        var low = 0
        var out = 0

        for (ing in ingredients) {
            val s = ing.currentStock
            val m = ing.minStock.coerceAtLeast(0.0)
            val r = ing.reorderLevel.coerceAtLeast(m)
            when {
                s <= 0.0 -> out++
                s <= m -> critical++
                s <= r -> low++
            }
            if (s > 0.0) {
                if (ing.purchaseCost > 0.0) {
                    valued++
                    stockValue += Math.round(s * ing.purchaseCost)
                } else {
                    unvalued++
                }
            }
        }

        val wasteCost = wasteLogs.sumOf { it.cost.coerceAtLeast(0.0) }
        val zone = java.time.ZoneId.of("Asia/Kolkata")
        val nowZdt = java.time.Instant.ofEpochMilli(nowMillis).atZone(zone)
        val todayLocalDate = nowZdt.toLocalDate()

        val monthStartMs = nowZdt.withDayOfMonth(1).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
        val monthEndMs = nowZdt.withDayOfMonth(nowZdt.toLocalDate().lengthOfMonth()).toLocalDate()
            .plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L
        val (monthlyPurchases, monthlyCount) = calculatePurchasesForPeriod(goodsReceipts, movements, monthStartMs, monthEndMs)

        val fyStartMs = java.time.LocalDate.of(selectedFyStartYear, 4, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        val fyEndMs = java.time.LocalDate.of(selectedFyStartYear + 1, 4, 1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L
        val (annualPurchases, annualCount) = calculatePurchasesForPeriod(goodsReceipts, movements, fyStartMs, fyEndMs)

        val prevFyStartMs = java.time.LocalDate.of(selectedFyStartYear - 1, 4, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        val prevFyEndMs = java.time.LocalDate.of(selectedFyStartYear, 4, 1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L
        val (prevAnnualPurchases, _) = calculatePurchasesForPeriod(goodsReceipts, movements, prevFyStartMs, prevFyEndMs)

        val yoyPct = if (prevAnnualPurchases > 0L) {
            Math.round(((annualPurchases - prevAnnualPurchases).toDouble() / prevAnnualPurchases.toDouble()) * 100.0).toInt()
        } else null

        val ingById = ingredients.associateBy { it.id }
        val todayConsumptions = movements.filter { m ->
            if (!m.type.equals("consumption", true)) return@filter false
            val t = parseIsoMillis(m.timestamp) ?: return@filter false
            java.time.Instant.ofEpochMilli(t).atZone(zone).toLocalDate() == todayLocalDate
        }
        val todayUnits = todayConsumptions.sumOf { kotlin.math.abs(it.change) }
        val todayVal = todayConsumptions.sumOf { m ->
            val unitCost = ingById[m.ingredientId]?.purchaseCost ?: m.unitPricePaise.toDouble()
            Math.round(kotlin.math.abs(m.change) * unitCost).toDouble()
        }

        val adjustmentsCount = movements.count {
            it.type.equals("adjustment", true) || it.type.equals("manual_correction", true)
        }
        val auditVerified = adjustmentsCount > 0 || movements.isNotEmpty()
        val accuracyPct = maxOf(70, 100 - adjustmentsCount * 2)
        val accuracyStatus = if (!auditVerified) "Unverified" else "$accuracyPct%"

        val rawTurnover = if (stockValue > 0L) {
            ((wasteCost + kotlin.math.abs(todayVal) * 30.0) / stockValue.toDouble())
        } else 0.0
        val turnoverRatio = Math.round(rawTurnover * 100.0) / 100.0

        val fyLabel = "FY $selectedFyStartYear–${(selectedFyStartYear + 1).toString().takeLast(2)}"

        return InventoryAnalyticsSummary(
            kitchenStockValuePaise = stockValue,
            valuedItemsCount = valued,
            unvaluedItemsCount = unvalued,
            criticalCount = critical,
            lowCount = low,
            outOfStockCount = out,
            wasteCostPaise = wasteCost,
            monthlyPurchasesPaise = monthlyPurchases,
            monthlyReceiptsCount = monthlyCount,
            annualPurchasesPaise = annualPurchases,
            annualReceiptsCount = annualCount,
            annualYoyChangePct = yoyPct,
            fyLabel = fyLabel,
            todayConsumptionUnits = todayUnits,
            todayConsumptionValuePaise = todayVal,
            accuracyStatus = accuracyStatus,
            adjustmentsCount = adjustmentsCount,
            turnoverRatio = turnoverRatio
        )
    }
}

data class ReviewSummaryMetrics(
    val totalReviews: Int,
    val averageRating: Double,
    val repeatRatePct: Int,
    val pendingReviewsCount: Int,
    val starCounts: Map<Int, Int>,
    val starPercentages: Map<Int, Int>,
    val avgFood: Double,
    val avgService: Double,
    val avgCleanliness: Double,
    val avgAmbience: Double
)

object ReviewSummaryCalculator {
    fun calculate(reviews: List<ReviewRecord>): ReviewSummaryMetrics {
        if (reviews.isEmpty()) {
            val emptyCounts = (1..5).associateWith { 0 }
            return ReviewSummaryMetrics(
                totalReviews = 0,
                averageRating = 0.0,
                repeatRatePct = 0,
                pendingReviewsCount = 0,
                starCounts = emptyCounts,
                starPercentages = emptyCounts,
                avgFood = 0.0,
                avgService = 0.0,
                avgCleanliness = 0.0,
                avgAmbience = 0.0
            )
        }

        val total = reviews.size
        val counts = mutableMapOf(5 to 0, 4 to 0, 3 to 0, 2 to 0, 1 to 0)
        var ratingSum = 0.0
        var foodSum = 0.0
        var serviceSum = 0.0
        var cleanSum = 0.0
        var ambienceSum = 0.0
        var repeatYes = 0
        var pending = 0

        reviews.forEach { rev ->
            val score = rev.rating.coerceIn(1, 5)
            counts[score] = (counts[score] ?: 0) + 1
            ratingSum += score
            foodSum += rev.foodQuality.coerceIn(1, 5)
            serviceSum += rev.serviceSpeed.coerceIn(1, 5)
            cleanSum += rev.cleanliness.coerceIn(1, 5)
            ambienceSum += rev.ambience.coerceIn(1, 5)

            if (rev.revisitIntention.equals("Yes", true) || rev.wouldRecommend) {
                repeatYes++
            }
            val isUnresolvedComplaint = rev.isComplaint && !rev.status.equals("Resolved", true)
            val isPendingStatus = rev.status.equals("New", true) || rev.status.equals("Assigned", true)
            if (isUnresolvedComplaint || isPendingStatus) {
                pending++
            }
        }

        val pcts = counts.mapValues { (_, c) -> Math.round((c.toDouble() / total) * 100.0).toInt() }
        fun round1(sum: Double) = Math.round((sum / total) * 10.0) / 10.0

        return ReviewSummaryMetrics(
            totalReviews = total,
            averageRating = round1(ratingSum),
            repeatRatePct = Math.round((repeatYes.toDouble() / total) * 100.0).toInt(),
            pendingReviewsCount = pending,
            starCounts = counts,
            starPercentages = pcts,
            avgFood = round1(foodSum),
            avgService = round1(serviceSum),
            avgCleanliness = round1(cleanSum),
            avgAmbience = round1(ambienceSum)
        )
    }

    fun isTestReview(rev: ReviewRecord): Boolean {
        val commentLower = rev.comments.trim().lowercase()
        val orderUpper = rev.orderId.trim().uppercase()
        return commentLower == "super" ||
            commentLower == "test" ||
            orderUpper == "ORD-OAPZGOG" ||
            orderUpper == "OAPZGOG" ||
            rev.id.startsWith("REV-")
    }
}

data class StaffInviteResult(
    val success: Boolean,
    val employeeId: String = "",
    val fullName: String = "",
    val email: String = "",
    val role: String = "waiter",
    val activationLink: String = "",
    val token: String = "",
    val emailSent: Boolean = false,
    val emailError: String? = null
)

object StaffInviteHelper {
    val ROLE_OPTIONS: List<Pair<String, String>> = listOf(
        "waiter" to "Waiter / Service Staff",
        "kitchen" to "Kitchen / Chef Staff",
        "manager" to "Branch Manager",
        "cashier" to "Cashier Desk",
        "reception" to "Receptionist",
        "admin" to "Administrator"
    )

    private val VALID_ROLES = setOf("waiter", "kitchen", "manager", "cashier", "reception", "admin", "owner")
    private val EMAIL_REGEX = Regex("^\\S+@\\S+\\.\\S+$")

    fun roleLabel(role: String): String {
        val norm = role.trim().lowercase()
        return ROLE_OPTIONS.firstOrNull { it.first == norm }?.second
            ?: norm.replaceFirstChar { it.uppercaseChar() }.ifBlank { "Staff" }
    }

    fun validateInviteInput(
        fullName: String,
        email: String,
        phone: String,
        role: String
    ): String? {
        val trimmedName = fullName.trim()
        val trimmedEmail = email.trim().lowercase()
        val trimmedPhone = phone.trim()
        val trimmedRole = role.trim().lowercase()

        if (trimmedName.length < 2) {
            return "Full name must be at least 2 characters."
        }
        if (trimmedEmail.isBlank() || !EMAIL_REGEX.matches(trimmedEmail)) {
            return "Please enter a valid email address."
        }
        if (trimmedPhone.isBlank()) {
            return "Phone number is required."
        }
        if (trimmedRole !in VALID_ROLES) {
            return "Assigned role is required."
        }
        return null
    }

    fun resolveDepartment(role: String, department: String): String {
        val trimmed = department.trim()
        if (trimmed.isNotBlank()) return trimmed
        return if (role.trim().lowercase() == "kitchen") "Kitchen" else "Service"
    }

    fun generateSecureToken(): String {
        val bytes = ByteArray(32)
        java.security.SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun buildStaffActivationLink(
        token: String,
        email: String,
        employeeId: String,
        origin: String = "https://dine.spiralworld.in"
    ): String {
        val encToken = java.net.URLEncoder.encode(token.trim(), "UTF-8")
        val encEmail = java.net.URLEncoder.encode(email.trim().lowercase(), "UTF-8")
        val encId = java.net.URLEncoder.encode(employeeId.trim(), "UTF-8")
        return "${origin.trimEnd('/')}/staff/activate?token=$encToken&email=$encEmail&id=$encId"
    }
}

object SettlementQrHelper {
    fun buildVerificationUrl(
        tenantId: String,
        orderId: String,
        invoiceNumber: String,
        origin: String = "https://dine.spiralworld.in"
    ): String {
        val base = origin.trimEnd('/')
        val cleanTenant = tenantId.trim()
        val cleanOrder = orderId.trim()
        val cleanInv = invoiceNumber.trim()
        return if (cleanTenant.isNotBlank() && cleanOrder.isNotBlank()) {
            val encTenant = java.net.URLEncoder.encode(cleanTenant, "UTF-8")
            val encOrder = java.net.URLEncoder.encode(cleanOrder, "UTF-8")
            val encInv = java.net.URLEncoder.encode(cleanInv, "UTF-8")
            "$base/verify-invoice?tenant=$encTenant&order=$encOrder&inv=$encInv"
        } else {
            val encInv = java.net.URLEncoder.encode(cleanInv, "UTF-8")
            "$base/verify-invoice?inv=$encInv"
        }
    }

    /**
     * Generates ARGB pixel matrix for a real ISO/IEC 18004 QR code via ZXing.
     */
    fun encodeQrPixels(content: String, size: Int = 240): Pair<Int, IntArray>? {
        if (content.isBlank() || size <= 0) return null
        return try {
            val hints = mapOf(
                com.google.zxing.EncodeHintType.MARGIN to 1,
                com.google.zxing.EncodeHintType.ERROR_CORRECTION to com.google.zxing.qrcode.decoder.ErrorCorrectionLevel.M
            )
            val matrix = com.google.zxing.qrcode.QRCodeWriter().encode(
                content,
                com.google.zxing.BarcodeFormat.QR_CODE,
                size,
                size,
                hints
            )
            val w = matrix.width
            val h = matrix.height
            val pixels = IntArray(w * h)
            for (y in 0 until h) {
                val offset = y * w
                for (x in 0 until w) {
                    pixels[offset + x] = if (matrix.get(x, y)) 0xFF18201D.toInt() else 0xFFFFFFFF.toInt()
                }
            }
            w to pixels
        } catch (_: Exception) {
            null
        }
    }
}





