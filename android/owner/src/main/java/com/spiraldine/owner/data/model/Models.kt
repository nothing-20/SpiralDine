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
    val customerId: String = "",
    val customerPhone: String = "",
    val customerEmail: String = "",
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
    val tenantId: String = "",
    val description: String = "",
    val badgeText: String = "",
    val maxDiscountAmount: Double? = null,
    val startDate: String = "",
    val endDate: String = "",
    val startTime: String = "00:00",
    val endTime: String = "23:59",
    val status: String = "active",
    val globalUsageLimit: Int? = null,
    val redemptionCount: Int = 0,
    val attributedRevenue: Double = 0.0,
    val applicableCategoryIds: List<String> = emptyList(),
    val applicableItemIds: List<String> = emptyList(),
    val placements: List<String> = listOf("restaurant_menu", "cart_suggestion", "home_carousel"),
    val allowStacking: Boolean = false,
    val createdAt: String = "",
    val updatedAt: String = ""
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
    val tenantId: String = "",
    val customerUid: String = "",
    val favoriteRestaurant: String = "",
    val topItems: List<String> = emptyList(),
    val ordersHistory: List<OrderRecord> = emptyList(),
    val reservationsHistory: List<ReservationRecord> = emptyList(),
    val feedbackHistory: List<FeedbackRecord> = emptyList()
)

data class CustomerCrmKpis(
    val totalProfiles: Int = 0,
    val retentionRatePct: Int = 0,
    val averageLifetimeSpend: Double = 0.0,
    val vipFrequentCount: Int = 0
)

object CustomerCrmAggregator {
    private val anonymousNames = setOf("guest diner", "guest", "walk-in guest", "walk-in", "diner guest")
    private const val THIRTY_DAYS_MS = 30L * 24L * 60L * 60L * 1000L

    private class MutableCrmEntry(
        var id: String,
        var customerUid: String = "",
        var name: String,
        var phone: String = "",
        var email: String = "",
        var loyaltyPoints: Int = 0,
        var favoriteRestaurant: String = "",
        var orderCount: Int = 0,
        var totalSpend: Double = 0.0,
        var lastVisit: String = "",
        var lastVisitMs: Long = 0L,
        val orders: MutableList<OrderRecord> = mutableListOf(),
        val reservations: MutableList<ReservationRecord> = mutableListOf(),
        val feedback: MutableList<FeedbackRecord> = mutableListOf()
    )

    fun aggregate(
        rootCustomers: List<CustomerRecord>,
        orders: List<OrderRecord>,
        reservations: List<ReservationRecord> = emptyList(),
        feedback: List<FeedbackRecord> = emptyList(),
        tenantId: String = "",
        nowMs: Long = System.currentTimeMillis()
    ): List<CustomerRecord> {
        val map = LinkedHashMap<String, MutableCrmEntry>()

        rootCustomers.forEach { rc ->
            val key = rc.customerUid.ifBlank { rc.phone.ifBlank { rc.email.ifBlank { rc.id } } }
            if (key.isNotBlank()) {
                map[key] = MutableCrmEntry(
                    id = rc.id.ifBlank { key },
                    customerUid = rc.customerUid,
                    name = rc.name.ifBlank { "Customer" },
                    phone = rc.phone,
                    email = rc.email,
                    loyaltyPoints = rc.loyaltyPoints,
                    favoriteRestaurant = rc.favoriteRestaurant
                )
            }
        }

        orders.forEach { order ->
            if (order.id.startsWith("ORD-SEED") || order.orderNumber.startsWith("ORD-SEED")) return@forEach
            val rawName = order.customerName.trim()
            val lowerName = rawName.lowercase(java.util.Locale.ROOT)
            val isAnon = order.customerId.isBlank() &&
                order.customerPhone.isBlank() &&
                (rawName.isBlank() || lowerName in anonymousNames)
            if (isAnon) return@forEach

            val key = order.customerId.ifBlank {
                order.customerPhone.ifBlank {
                    order.customerEmail.ifBlank { rawName }
                }
            }
            if (key.isBlank()) return@forEach

            val entry = map.getOrPut(key) {
                MutableCrmEntry(
                    id = key,
                    customerUid = order.customerId,
                    name = rawName.ifBlank { "Customer" },
                    phone = order.customerPhone,
                    email = order.customerEmail
                )
            }
            if (entry.name == "Customer" && rawName.isNotBlank()) entry.name = rawName
            if (entry.phone.isBlank() && order.customerPhone.isNotBlank()) entry.phone = order.customerPhone
            if (entry.email.isBlank() && order.customerEmail.isNotBlank()) entry.email = order.customerEmail

            entry.totalSpend += order.total
            entry.orderCount += 1
            entry.orders.add(order)

            val rawDate = order.createdAt.ifBlank { order.paidAt }
            val ms = com.spiraldine.owner.data.util.RevenueCalculator.parseDate(rawDate)?.time ?: 0L
            if (ms > entry.lastVisitMs) {
                entry.lastVisitMs = ms
                entry.lastVisit = rawDate
            } else if (entry.lastVisit.isBlank() && rawDate.isNotBlank()) {
                entry.lastVisit = rawDate
            }
        }

        reservations.forEach { res ->
            val keyCandidates = listOf(res.customerPhone.trim(), res.customerEmail.trim(), res.customerName.trim())
                .filter { it.isNotBlank() }
            val entry = keyCandidates.firstNotNullOfOrNull { cand ->
                map[cand] ?: map.values.firstOrNull {
                    it.phone.equals(cand, true) || it.email.equals(cand, true) || it.name.equals(cand, true)
                }
            }
            if (entry != null) {
                entry.reservations.add(res)
                val ms = com.spiraldine.owner.data.util.RevenueCalculator.parseDate(res.date)?.time ?: 0L
                if (ms > entry.lastVisitMs) {
                    entry.lastVisitMs = ms
                    entry.lastVisit = res.date
                }
            }
        }

        feedback.forEach { fb ->
            val cand = fb.customerName.trim()
            if (cand.isBlank()) return@forEach
            val entry = map[cand] ?: map.values.firstOrNull { it.name.equals(cand, true) }
            entry?.feedback?.add(fb)
        }

        val activeDiners = map.values.filter { entry ->
            entry.orderCount > 0 || entry.reservations.isNotEmpty() || entry.feedback.isNotEmpty()
        }

        return activeDiners.map { c ->
            val visits = c.orderCount
            val spend = c.totalSpend
            val aov = if (visits > 0) kotlin.math.round(spend / visits) else 0.0

            val itemCounts = LinkedHashMap<String, Int>()
            c.orders.forEach { o ->
                o.items.forEach { itm ->
                    val nm = itm.name.trim()
                    if (nm.isNotBlank()) {
                        itemCounts[nm] = (itemCounts[nm] ?: 0) + itm.quantity.coerceAtLeast(1)
                    }
                }
            }
            val topItems = itemCounts.entries
                .sortedByDescending { it.value }
                .take(3)
                .map { it.key }

            val isInactive = c.lastVisitMs > 0L && (nowMs - c.lastVisitMs) > THIRTY_DAYS_MS
            val segment = when {
                isInactive -> "Inactive"
                visits >= 5 || spend > 250.0 -> "Frequent"
                visits >= 2 -> "Returning"
                else -> "New"
            }

            CustomerRecord(
                id = c.id,
                name = c.name,
                phone = c.phone,
                email = c.email,
                totalVisits = visits,
                totalSpend = spend,
                averageOrderValue = aov,
                lastVisit = formatShortDate(c.lastVisit),
                loyaltyPoints = c.loyaltyPoints,
                segment = segment,
                tenantId = tenantId,
                customerUid = c.customerUid,
                favoriteRestaurant = c.favoriteRestaurant,
                topItems = topItems,
                ordersHistory = c.orders.sortedByDescending {
                    com.spiraldine.owner.data.util.RevenueCalculator.parseDate(it.createdAt)?.time ?: 0L
                },
                reservationsHistory = c.reservations,
                feedbackHistory = c.feedback
            )
        }.sortedByDescending { it.totalSpend }
    }

    fun computeKpis(customers: List<CustomerRecord>): CustomerCrmKpis {
        val total = customers.size
        val totalRev = customers.sumOf { it.totalSpend }
        val avgSpend = if (total > 0) kotlin.math.round(totalRev / total) else 0.0
        val vipCount = customers.count { it.segment.equals("Frequent", ignoreCase = true) }
        val retentionPct = if (total > 0) {
            kotlin.math.round((customers.count { !it.segment.equals("New", ignoreCase = true) }.toDouble() / total) * 100.0).toInt()
        } else 0
        return CustomerCrmKpis(
            totalProfiles = total,
            retentionRatePct = retentionPct,
            averageLifetimeSpend = avgSpend,
            vipFrequentCount = vipCount
        )
    }

    fun filter(
        customers: List<CustomerRecord>,
        searchQuery: String,
        segmentFilter: String
    ): List<CustomerRecord> {
        val q = searchQuery.trim()
        return customers.filter { cust ->
            val matchQuery = q.isBlank() ||
                cust.name.contains(q, ignoreCase = true) ||
                cust.phone.contains(q, ignoreCase = true) ||
                cust.email.contains(q, ignoreCase = true) ||
                cust.id.contains(q, ignoreCase = true)

            val matchSegment = when (segmentFilter.lowercase(java.util.Locale.ROOT)) {
                "all" -> true
                "frequent", "vip" -> cust.segment.equals("Frequent", ignoreCase = true)
                "returning" -> cust.segment.equals("Returning", ignoreCase = true)
                "new" -> cust.segment.equals("New", ignoreCase = true)
                "inactive" -> cust.segment.equals("Inactive", ignoreCase = true)
                else -> true
            }
            matchQuery && matchSegment
        }
    }

    private fun formatShortDate(raw: String): String {
        if (raw.isBlank()) return "—"
        val parsed = com.spiraldine.owner.data.util.RevenueCalculator.parseDate(raw) ?: return raw.take(10)
        val sdf = java.text.SimpleDateFormat("M/d/yyyy", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("Asia/Kolkata")
        }
        return sdf.format(parsed)
    }
}

data class FeedbackResolutionEntry(
    val action: String = "",
    val by: String = "Owner",
    val timestamp: String = "",
    val notes: String = ""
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
    val isPositive: Boolean = true,
    val status: String = "New", // New, Assigned, In Progress, Resolved, Published
    val assignedTo: String = "",
    val assignedToName: String = "",
    val internalNotes: String = "",
    val resolutionHistory: List<FeedbackResolutionEntry> = emptyList(),
    val submittedAt: String = "",
    val tenantId: String = ""
)

data class FeedbackSummaryKpis(
    val totalReviews: Int = 0,
    val csatPercent: Int = 100,
    val complaintsCount: Int = 0,
    val resolvedCount: Int = 0
)

object FeedbackIntelligenceHelper {
    fun computeKpis(feedbacks: List<FeedbackRecord>): FeedbackSummaryKpis {
        val total = feedbacks.size
        val complaints = feedbacks.count {
            it.isComplaint || it.rating.equals("Poor", true) || it.rating.equals("Complaint", true) || it.rating.equals("Needs Attention", true)
        }
        val positive = feedbacks.count {
            it.isPositive && !it.isComplaint
        }
        val resolved = feedbacks.count { it.status.equals("Resolved", ignoreCase = true) }
        val csat = if (total > 0) kotlin.math.round((positive.toDouble() / total) * 100.0).toInt() else 100
        return FeedbackSummaryKpis(
            totalReviews = total,
            csatPercent = csat,
            complaintsCount = complaints,
            resolvedCount = resolved
        )
    }

    fun filter(
        feedbacks: List<FeedbackRecord>,
        searchQuery: String,
        statusFilter: String,
        categoryFilter: String,
        ratingFilter: String
    ): List<FeedbackRecord> {
        val q = searchQuery.trim()
        return feedbacks.filter { f ->
            val matchSearch = q.isBlank() ||
                f.customerName.contains(q, ignoreCase = true) ||
                f.notes.contains(q, ignoreCase = true) ||
                f.orderId.contains(q, ignoreCase = true) ||
                f.tableNumber.contains(q, ignoreCase = true)

            val matchStatus = statusFilter.equals("all", ignoreCase = true) ||
                f.status.equals(statusFilter, ignoreCase = true)

            val matchCategory = categoryFilter.equals("all", ignoreCase = true) ||
                f.category.equals(categoryFilter, ignoreCase = true)

            val isComp = f.isComplaint || f.rating.equals("Poor", true) || f.rating.equals("Complaint", true) || f.rating.equals("Needs Attention", true)
            val isPos = f.isPositive && !isComp
            val matchRating = when (ratingFilter.lowercase(java.util.Locale.ROOT)) {
                "positive" -> isPos
                "complaint" -> isComp
                else -> true
            }

            matchSearch && matchStatus && matchCategory && matchRating
        }
    }

    fun formatShortDate(raw: String): String {
        if (raw.isBlank()) return "Recent"
        val parsed = com.spiraldine.owner.data.util.RevenueCalculator.parseDate(raw) ?: return raw.take(10)
        val sdf = java.text.SimpleDateFormat("M/d/yyyy", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("Asia/Kolkata")
        }
        return sdf.format(parsed)
    }
}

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
    val status: String = "Published",
    val resolutionStatus: String = "",
    val isTest: Boolean = false
)

data class CampaignRecord(
    val id: String = "",
    val name: String = "",
    val description: String = "",
    val targetAudience: String = "All Diners",
    val discountType: String = "percentage", // percentage, flat
    val discountValue: Double = 15.0,
    val promoCode: String = "",
    val minSpend: Double = 20.0,
    val startDate: String = "",
    val endDate: String = "",
    val status: String = "active", // active, paused, ended, draft, archived
    val redemptionsCount: Int = 0,
    val tenantId: String = "",
    val restaurantId: String = "",
    val restaurantName: String = "",
    val revenueGenerated: Double = 0.0,
    val totalDiscountGiven: Double = 0.0,
    val createdAt: String = "",
    val updatedAt: String = ""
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
    val tenantId: String = "",
    val assignedTo: String = "",
    val resolvedAt: String = "",
    val relatedEntityType: String = "",
    val relatedEntityPath: String = ""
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
        var foodCount = 0
        var serviceSum = 0.0
        var serviceCount = 0
        var cleanSum = 0.0
        var cleanCount = 0
        var ambienceSum = 0.0
        var ambienceCount = 0
        var repeatYes = 0
        var pending = 0

        reviews.forEach { rev ->
            val score = rev.rating.coerceIn(1, 5)
            counts[score] = (counts[score] ?: 0) + 1
            ratingSum += score

            if (rev.foodQuality in 1..5) {
                foodSum += rev.foodQuality
                foodCount++
            }
            if (rev.serviceSpeed in 1..5) {
                serviceSum += rev.serviceSpeed
                serviceCount++
            }
            if (rev.cleanliness in 1..5) {
                cleanSum += rev.cleanliness
                cleanCount++
            }
            if (rev.ambience in 1..5) {
                ambienceSum += rev.ambience
                ambienceCount++
            }

            if (rev.revisitIntention.equals("Yes", true) || rev.wouldRecommend) {
                repeatYes++
            }
            val isUnresolvedComplaint = rev.isComplaint && !rev.status.equals("Resolved", true)
            val isPendingStatus = rev.status.equals("New", true) ||
                rev.status.equals("Assigned", true) ||
                rev.resolutionStatus.equals("Pending", true)
            if (isUnresolvedComplaint || isPendingStatus) {
                pending++
            }
        }

        val pcts = counts.mapValues { (_, c) -> Math.round((c.toDouble() / total) * 100.0).toInt() }
        fun round1(sum: Double, count: Int) = if (count > 0) Math.round((sum / count) * 10.0) / 10.0 else 0.0
        val avgRating = round1(ratingSum, total)

        return ReviewSummaryMetrics(
            totalReviews = total,
            averageRating = avgRating,
            repeatRatePct = Math.round((repeatYes.toDouble() / total) * 100.0).toInt(),
            pendingReviewsCount = pending,
            starCounts = counts,
            starPercentages = pcts,
            avgFood = if (foodCount > 0) round1(foodSum, foodCount) else avgRating,
            avgService = if (serviceCount > 0) round1(serviceSum, serviceCount) else avgRating,
            avgCleanliness = if (cleanCount > 0) round1(cleanSum, cleanCount) else avgRating,
            avgAmbience = if (ambienceCount > 0) round1(ambienceSum, ambienceCount) else avgRating
        )
    }

    fun isTestReview(rev: ReviewRecord): Boolean {
        val commentLower = rev.comments.trim().lowercase()
        val orderUpper = rev.orderId.trim().uppercase()
        return rev.isTest ||
            commentLower == "super" ||
            commentLower == "test" ||
            commentLower == "testing" ||
            orderUpper == "ORD-OAPZGOG" ||
            orderUpper == "OAPZGOG" ||
            rev.id.startsWith("REV-") ||
            rev.customerName.startsWith("Customer ") ||
            commentLower.contains("stunning hospitality and gorgeous fresh flavors")
    }

    fun effectiveDisplayName(rev: ReviewRecord): String {
        return if (rev.isAnonymous) "Anonymous Customer" else rev.customerName.ifBlank { "Guest Diner" }
    }

    fun formatOrderId(orderId: String): String {
        return orderId.trim().replace(Regex("^ORD-", RegexOption.IGNORE_CASE), "")
    }

    fun formatTableLabel(tableNumber: String): String {
        val trimmed = tableNumber.trim()
        if (trimmed.isBlank() || trimmed.equals("Walk-in", ignoreCase = true)) return ""
        return trimmed.replace(Regex("^TBL-", RegexOption.IGNORE_CASE), "")
    }

    fun validCommentOrNull(rawComment: String): String? {
        val trimmed = rawComment.trim()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase()
        if (lower.contains("no additional comments") || lower.contains("feedback registered without")) {
            return null
        }
        return trimmed
    }

    fun filterAndSort(
        reviews: List<ReviewRecord>,
        searchQuery: String,
        selectedStarFilter: Int,
        sortBy: String
    ): List<ReviewRecord> {
        val q = searchQuery.trim().lowercase()
        val filtered = reviews.filter { rev ->
            val matchesStar = selectedStarFilter == 0 || rev.rating == selectedStarFilter
            val matchesSearch = if (q.isBlank()) {
                true
            } else {
                val matchesComment = rev.comments.lowercase().contains(q)
                val matchesOrder = rev.orderId.lowercase().contains(q)
                val matchesTable = rev.tableNumber.lowercase().contains(q)
                val matchesName = !rev.isAnonymous && rev.customerName.lowercase().contains(q)
                matchesComment || matchesOrder || matchesTable || matchesName
            }
            matchesStar && matchesSearch
        }
        return when (sortBy) {
            "oldest" -> filtered.sortedBy { it.createdAt }
            "highest" -> filtered.sortedWith(compareByDescending<ReviewRecord> { it.rating }.thenByDescending { it.createdAt })
            "lowest" -> filtered.sortedWith(compareBy<ReviewRecord> { it.rating }.thenByDescending { it.createdAt })
            else -> filtered.sortedByDescending { it.createdAt }
        }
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

data class PromotionsSummary(
    val totalOffers: Int,
    val activeNow: Int,
    val scheduledCount: Int,
    val draftsCount: Int,
    val totalRedemptions: Int,
    val attributedSales: Double
)

object PromotionsHelper {
    val OFFER_TYPES: List<Pair<String, String>> = listOf(
        "percentage" to "Percentage Discount (%)",
        "fixed_amount" to "Fixed Amount Discount (₹)",
        "bogo" to "Buy 1 Get 1 Free (BOGO)",
        "coupon_code" to "Coupon Code Discount",
        "item_specific" to "Item-Specific Discount",
        "category_specific" to "Category-Specific Discount",
        "restaurant_wide" to "Restaurant-Wide Offer"
    )

    val STATUS_FILTER_OPTIONS: List<Pair<String, String>> = listOf(
        "all" to "All Statuses",
        "active" to "Active Only",
        "paused" to "Paused Only",
        "draft" to "Drafts",
        "scheduled" to "Scheduled",
        "expired" to "Expired"
    )

    val TYPE_FILTER_OPTIONS: List<Pair<String, String>> = listOf(
        "all" to "All Types",
        "percentage" to "Percentage Off",
        "fixed_amount" to "Fixed Amount (₹)",
        "bogo" to "Buy 1 Get 1",
        "coupon_code" to "Coupon Codes",
        "item_specific" to "Item Specific",
        "category_specific" to "Category Specific",
        "restaurant_wide" to "Store-Wide"
    )

    val PLACEMENT_OPTIONS: List<Pair<String, String>> = listOf(
        "restaurant_menu" to "Restaurant Menu Banner",
        "cart_suggestion" to "Cart 1-Click Coupon Tray",
        "home_carousel" to "Customer Home Carousel",
        "food_card" to "Food Dish Cards"
    )

    fun resolveTimestampMs(dateStr: String, timeStr: String, defaultTime: String = "00:00"): Long? {
        if (dateStr.isBlank()) return null
        return try {
            val sdfUtc = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }
            if (dateStr.contains("T") && dateStr.length >= 19) {
                sdfUtc.parse(dateStr.take(19))?.time
            } else {
                val ymd = dateStr.take(10)
                val cleanTime = timeStr.ifBlank { defaultTime }
                val parts = cleanTime.split(":")
                val hh = parts.getOrNull(0)?.padStart(2, '0') ?: "00"
                val mm = parts.getOrNull(1)?.padStart(2, '0') ?: "00"
                val localSdf = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
                localSdf.parse("${ymd}T$hh:$mm:00")?.time
            }
        } catch (_: Exception) {
            null
        }
    }

    fun isPromotionActive(promo: PromotionRecord, nowMs: Long = System.currentTimeMillis()): Boolean {
        val statusLower = promo.status.lowercase()
        if (statusLower != "active" && !promo.active) return false
        if (statusLower == "paused" || statusLower == "draft" || statusLower == "expired" || statusLower == "archived" || statusLower == "scheduled") {
            return false
        }
        val startMs = resolveTimestampMs(promo.startDate, promo.startTime, "00:00")
        if (startMs != null && nowMs < startMs) return false
        val endMs = resolveTimestampMs(promo.endDate, promo.endTime, "23:59")
        if (endMs != null && nowMs > endMs) return false
        val limit = promo.globalUsageLimit
        if (limit != null && limit > 0 && promo.redemptionCount >= limit) return false
        return true
    }

    fun isScheduled(promo: PromotionRecord, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (promo.status.equals("scheduled", ignoreCase = true)) return true
        val startMs = resolveTimestampMs(promo.startDate, promo.startTime, "00:00")
        return startMs != null && startMs > nowMs
    }

    fun isExpired(promo: PromotionRecord, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (promo.status.equals("expired", ignoreCase = true)) return true
        val endMs = resolveTimestampMs(promo.endDate, promo.endTime, "23:59")
        return endMs != null && endMs < nowMs
    }

    fun effectiveStatusLabel(promo: PromotionRecord, nowMs: Long = System.currentTimeMillis()): String {
        if (isPromotionActive(promo, nowMs)) return "Active"
        val lower = promo.status.lowercase()
        return when {
            lower == "paused" -> "Paused"
            lower == "draft" -> "Draft"
            lower == "scheduled" || isScheduled(promo, nowMs) -> "Scheduled"
            else -> "Expired"
        }
    }

    fun computeSummary(promotions: List<PromotionRecord>, nowMs: Long = System.currentTimeMillis()): PromotionsSummary {
        var active = 0
        var scheduled = 0
        var drafts = 0
        var redemptions = 0
        var sales = 0.0
        promotions.forEach { p ->
            if (isPromotionActive(p, nowMs)) active++
            if (isScheduled(p, nowMs)) scheduled++
            if (p.status.equals("draft", ignoreCase = true)) drafts++
            redemptions += p.redemptionCount
            sales += p.attributedRevenue
        }
        return PromotionsSummary(
            totalOffers = promotions.size,
            activeNow = active,
            scheduledCount = scheduled,
            draftsCount = drafts,
            totalRedemptions = redemptions,
            attributedSales = sales
        )
    }

    fun filter(
        promotions: List<PromotionRecord>,
        searchQuery: String,
        statusFilter: String,
        typeFilter: String,
        nowMs: Long = System.currentTimeMillis()
    ): List<PromotionRecord> {
        val q = searchQuery.trim().lowercase()
        return promotions.filter { p ->
            val matchesQuery = q.isBlank() ||
                p.title.lowercase().contains(q) ||
                p.code.lowercase().contains(q) ||
                p.description.lowercase().contains(q)
            val matchesStatus = when (statusFilter.lowercase()) {
                "active" -> isPromotionActive(p, nowMs)
                "paused" -> p.status.equals("paused", ignoreCase = true)
                "draft" -> p.status.equals("draft", ignoreCase = true)
                "scheduled" -> isScheduled(p, nowMs)
                "expired" -> isExpired(p, nowMs)
                else -> true
            }
            val matchesType = typeFilter.equals("all", ignoreCase = true) ||
                p.discountType.equals(typeFilter, ignoreCase = true)
            matchesQuery && matchesStatus && matchesType
        }
    }

    fun formatTypeValueLabel(promo: PromotionRecord): String {
        val valInt = promo.discountValue.toInt()
        val valStr = if (promo.discountValue == valInt.toDouble()) valInt.toString() else String.format(java.util.Locale.US, "%.2f", promo.discountValue)
        return when (promo.discountType.lowercase()) {
            "percentage" -> "$valStr% OFF"
            "fixed_amount" -> "₹$valStr FLAT OFF"
            "bogo" -> "BUY 1 GET 1"
            "fixed_price_combo" -> "Combo @ ₹$valStr"
            "coupon_code", "coupon" -> "$valStr% OFF with Code"
            "item_specific", "item_discount" -> "$valStr% OFF Selected Items"
            "category_specific", "category_discount" -> "$valStr% OFF Category"
            "restaurant_wide" -> "$valStr% Store-Wide"
            else -> "$valStr% OFF"
        }
    }
}

data class MarketingSummary(
    val activeCampaigns: Int,
    val totalRedemptions: Int,
    val revenueGenerated: Double,
    val discountGiven: Double
)

object MarketingCampaignHelper {
    val STATUS_FILTER_OPTIONS: List<Pair<String, String>> = listOf(
        "all" to "All Statuses",
        "active" to "Active",
        "paused" to "Paused",
        "ended" to "Ended",
        "draft" to "Draft"
    )

    val AUDIENCE_OPTIONS: List<Pair<String, String>> = listOf(
        "All Diners" to "All Diners",
        "New Customers" to "New Customers Only",
        "Returning Customers" to "Returning Customers",
        "Inactive Diners (30+ Days)" to "Inactive Diners (30+ Days)",
        "High Spenders / VIP" to "High Spenders / VIP"
    )

    fun computeSummary(campaigns: List<CampaignRecord>): MarketingSummary {
        var active = 0
        var redemptions = 0
        var rev = 0.0
        var discount = 0.0
        campaigns.forEach { c ->
            if (c.status.equals("active", ignoreCase = true)) active++
            redemptions += c.redemptionsCount
            rev += c.revenueGenerated
            discount += c.totalDiscountGiven
        }
        return MarketingSummary(
            activeCampaigns = active,
            totalRedemptions = redemptions,
            revenueGenerated = rev,
            discountGiven = discount
        )
    }

    fun filter(
        campaigns: List<CampaignRecord>,
        searchQuery: String,
        statusFilter: String,
        restaurantFilter: String = "all"
    ): List<CampaignRecord> {
        val q = searchQuery.trim().lowercase()
        return campaigns.filter { c ->
            val matchesQuery = q.isBlank() ||
                c.name.lowercase().contains(q) ||
                c.promoCode.lowercase().contains(q) ||
                c.description.lowercase().contains(q)
            val matchesStatus = statusFilter.equals("all", ignoreCase = true) ||
                c.status.equals(statusFilter, ignoreCase = true)
            val matchesRest = restaurantFilter.equals("all", ignoreCase = true) ||
                (c.restaurantId.ifBlank { c.tenantId }).equals(restaurantFilter, ignoreCase = true)
            matchesQuery && matchesStatus && matchesRest
        }
    }
}

data class AlertCenterSummary(
    val totalLogged: Int,
    val criticalPending: Int,
    val unreadAlerts: Int,
    val resolvedCount: Int,
    val expiryCount: Int
)

object AlertCenterHelper {
    val STATUS_FILTER_OPTIONS: List<Pair<String, String>> = listOf(
        "unresolved" to "Pending / Unresolved",
        "unread" to "Unread Only",
        "resolved" to "Resolved",
        "all" to "All Alerts"
    )

    val CATEGORY_FILTER_OPTIONS: List<String> = listOf(
        "all", "Critical", "Operations", "Inventory", "Finance", "Customers", "Staff", "System"
    )

    val SEVERITY_FILTER_OPTIONS: List<Pair<String, String>> = listOf(
        "all" to "All Severities",
        "critical" to "Critical",
        "warning" to "Warning",
        "info" to "Info"
    )

    fun isExpiryAlert(alert: AlertRecord): Boolean {
        val src = alert.source.lowercase()
        val title = alert.title.lowercase()
        val msg = alert.message.lowercase()
        return src.contains("expiry") ||
            title.contains("expired") ||
            msg.contains("expired") ||
            msg.contains("shelf-life")
    }

    fun computeSummary(alerts: List<AlertRecord>): AlertCenterSummary {
        var critical = 0
        var unread = 0
        var resolved = 0
        var expiry = 0
        alerts.forEach { a ->
            if (a.severity.equals("critical", ignoreCase = true) && !a.resolved) critical++
            if (!a.read) unread++
            if (a.resolved) resolved++
            if (isExpiryAlert(a)) expiry++
        }
        return AlertCenterSummary(
            totalLogged = alerts.size,
            criticalPending = critical,
            unreadAlerts = unread,
            resolvedCount = resolved,
            expiryCount = expiry
        )
    }

    fun filter(
        alerts: List<AlertRecord>,
        searchQuery: String,
        statusFilter: String,
        categoryFilter: String,
        severityFilter: String
    ): List<AlertRecord> {
        val q = searchQuery.trim().lowercase()
        return alerts.filter { a ->
            val matchesQuery = q.isBlank() ||
                a.title.lowercase().contains(q) ||
                a.message.lowercase().contains(q) ||
                a.source.lowercase().contains(q)
            val matchesStatus = when (statusFilter.lowercase()) {
                "unread" -> !a.read
                "resolved" -> a.resolved
                "unresolved" -> !a.resolved
                else -> true
            }
            val matchesCategory = categoryFilter.equals("all", ignoreCase = true) ||
                a.category.equals(categoryFilter, ignoreCase = true)
            val matchesSeverity = severityFilter.equals("all", ignoreCase = true) ||
                a.severity.equals(severityFilter, ignoreCase = true)
            matchesQuery && matchesStatus && matchesCategory && matchesSeverity
        }
    }
}

data class ReportTablePayload(
    val type: String,
    val title: String,
    val period: String,
    val headers: List<String>,
    val rows: List<List<String>>,
    val summary: ReportSummaryRecord
)

object BusinessReportsBuilder {
    val REPORT_OPTIONS: List<Pair<String, String>> = listOf(
        "sales" to "Sales Report",
        "restaurant" to "Restaurant & Branches",
        "orders" to "Order Report",
        "inventory" to "Inventory Report",
        "customers" to "Customer Report",
        "staff" to "Staff Report",
        "reservations" to "Reservation Report",
        "feedback" to "Feedback Report",
        "payments" to "Payment Report",
        "discounts" to "Discount Report",
        "cancellations" to "Cancellation Report",
        "tax" to "Tax Report"
    )

    val DATE_RANGE_PRESETS: List<Pair<String, String>> = listOf(
        "today" to "Today",
        "yesterday" to "Yesterday",
        "7days" to "Last 7 Days",
        "month" to "This Month",
        "last_month" to "Last Month",
        "custom" to "Custom"
    )

    private fun computeBounds(
        preset: String,
        customStart: String,
        customEnd: String,
        nowMs: Long
    ): Pair<Long, Long> {
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = nowMs }
        fun startOfDay(c: java.util.Calendar): Long {
            c.set(java.util.Calendar.HOUR_OF_DAY, 0)
            c.set(java.util.Calendar.MINUTE, 0)
            c.set(java.util.Calendar.SECOND, 0)
            c.set(java.util.Calendar.MILLISECOND, 0)
            return c.timeInMillis
        }
        fun endOfDay(c: java.util.Calendar): Long {
            c.set(java.util.Calendar.HOUR_OF_DAY, 23)
            c.set(java.util.Calendar.MINUTE, 59)
            c.set(java.util.Calendar.SECOND, 59)
            c.set(java.util.Calendar.MILLISECOND, 999)
            return c.timeInMillis
        }
        return when (preset.lowercase()) {
            "today" -> {
                val s = java.util.Calendar.getInstance().apply { timeInMillis = nowMs }
                val e = java.util.Calendar.getInstance().apply { timeInMillis = nowMs }
                startOfDay(s) to endOfDay(e)
            }
            "yesterday" -> {
                val s = java.util.Calendar.getInstance().apply { timeInMillis = nowMs; add(java.util.Calendar.DAY_OF_MONTH, -1) }
                val e = java.util.Calendar.getInstance().apply { timeInMillis = nowMs; add(java.util.Calendar.DAY_OF_MONTH, -1) }
                startOfDay(s) to endOfDay(e)
            }
            "7days", "this week" -> {
                val s = java.util.Calendar.getInstance().apply { timeInMillis = nowMs; add(java.util.Calendar.DAY_OF_MONTH, -7) }
                startOfDay(s) to nowMs
            }
            "last_month", "last month" -> {
                val s = java.util.Calendar.getInstance().apply {
                    timeInMillis = nowMs
                    add(java.util.Calendar.MONTH, -1)
                    set(java.util.Calendar.DAY_OF_MONTH, 1)
                }
                val e = java.util.Calendar.getInstance().apply {
                    timeInMillis = nowMs
                    set(java.util.Calendar.DAY_OF_MONTH, 1)
                    add(java.util.Calendar.DAY_OF_MONTH, -1)
                }
                startOfDay(s) to endOfDay(e)
            }
            "custom" -> {
                val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                val sMs = customStart.trim().take(10).takeIf { it.isNotBlank() }?.let { runCatching { sdf.parse(it)?.time }.getOrNull() }
                val eMs = customEnd.trim().take(10).takeIf { it.isNotBlank() }?.let {
                    runCatching {
                        val c = java.util.Calendar.getInstance().apply { time = sdf.parse(it)!! }
                        endOfDay(c)
                    }.getOrNull()
                }
                (sMs ?: 0L) to (eMs ?: nowMs)
            }
            else -> { // "month" / "This Month"
                val s = (cal.clone() as java.util.Calendar).apply { set(java.util.Calendar.DAY_OF_MONTH, 1) }
                startOfDay(s) to nowMs
            }
        }
    }

    private fun parseDateMs(raw: String): Long? {
        val clean = raw.trim()
        if (clean.isBlank()) return null
        return try {
            if (clean.length >= 19 && clean.contains("T")) {
                java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply {
                    timeZone = java.util.TimeZone.getTimeZone("UTC")
                }.parse(clean.take(19))?.time
            } else {
                java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(clean.take(10))?.time
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun isWithinBounds(dateStr: String, bounds: Pair<Long, Long>): Boolean {
        if (dateStr.isBlank()) return true
        val ms = parseDateMs(dateStr) ?: return true
        return ms in bounds.first..bounds.second
    }

    private fun shortDate(dateStr: String): String {
        if (dateStr.isBlank()) return "N/A"
        val ms = parseDateMs(dateStr) ?: return dateStr.take(10)
        return java.text.SimpleDateFormat("M/d/yyyy", java.util.Locale.US).format(java.util.Date(ms))
    }

    private fun shortDateTime(dateStr: String): String {
        if (dateStr.isBlank()) return "N/A"
        val ms = parseDateMs(dateStr) ?: return dateStr.take(16)
        return java.text.SimpleDateFormat("M/d/yyyy, h:mm a", java.util.Locale.US).format(java.util.Date(ms))
    }

    private fun fmtPaise(paise: Double): String {
        return com.spiraldine.owner.data.util.RevenueCalculator.formatPaise(paise)
    }

    private fun fmtRupees(rupees: Double): String {
        return com.spiraldine.owner.data.util.RevenueCalculator.formatInr(rupees)
    }

    fun build(
        type: String,
        periodPreset: String,
        orders: List<OrderRecord>,
        restaurants: List<RestaurantDetailRecord>,
        branches: List<BranchRecord>,
        inventory: List<InventoryIngredientRecord>,
        staffList: List<StaffRecord>,
        reservations: List<ReservationRecord>,
        feedbacks: List<FeedbackRecord>,
        transactions: List<TransactionRecord>,
        customStart: String = "",
        customEnd: String = "",
        nowMs: Long = System.currentTimeMillis()
    ): ReportTablePayload {
        val bounds = computeBounds(periodPreset, customStart, customEnd, nowMs)
        val filteredOrders = orders.filter { isWithinBounds(it.createdAt, bounds) }
        val totalGross = filteredOrders.sumOf { it.total }
        val totalTax = filteredOrders.sumOf { it.tax }
        val totalDiscount = filteredOrders.sumOf { it.discount }
        val totalNet = maxOf(0.0, totalGross - totalTax)

        val (title, headers, rows) = when (type.lowercase()) {
            "sales" -> Triple(
                "Sales Performance Report",
                listOf("ORDER ID", "DATE", "CUSTOMER", "TABLE", "SUBTOTAL", "TAX", "DISCOUNT", "TOTAL", "PAYMENT STATUS"),
                filteredOrders.map { o ->
                    listOf(
                        o.id.ifBlank { o.orderNumber },
                        shortDate(o.createdAt),
                        o.customerName.ifBlank { "Walk-in" },
                        o.tableNumber.ifBlank { "-" },
                        fmtPaise(o.subtotal),
                        fmtPaise(o.tax),
                        fmtPaise(o.discount),
                        fmtPaise(o.total),
                        o.paymentStatus.ifBlank { "paid" }
                    )
                }
            )
            "restaurant" -> {
                val outRows = mutableListOf<List<String>>()
                restaurants.forEach { r ->
                    outRows.add(
                        listOf(
                            r.id,
                            r.name.ifBlank { "Main Restaurant" },
                            r.city.ifBlank { "Hyderabad" },
                            r.planTier.uppercase().ifBlank { "PRO" },
                            r.status.uppercase().ifBlank { "ACTIVE" },
                            r.phone.ifBlank { "-" },
                            shortDate(r.createdAt)
                        )
                    )
                    val childBranches = branches.filter { it.tenantId.isBlank() || it.tenantId == r.id }
                    childBranches.forEachIndexed { idx, b ->
                        val prefix = if (idx == childBranches.lastIndex) "└── " else "├── "
                        outRows.add(
                            listOf(
                                b.id,
                                "$prefix${b.name.ifBlank { "Branch" }}",
                                b.city.ifBlank { r.city.ifBlank { "Hyderabad" } },
                                "BRANCH",
                                if (b.isActive) "ACTIVE" else "INACTIVE",
                                b.phone.ifBlank { r.phone.ifBlank { "-" } },
                                "-"
                            )
                        )
                    }
                }
                Triple(
                    "Restaurant & Branch Report",
                    listOf("RESTAURANT / BRANCH ID", "NAME", "CITY", "TIER / TYPE", "STATUS", "PHONE", "CREATED DATE"),
                    outRows
                )
            }
            "orders" -> Triple(
                "Order Processing & Fulfillment Report",
                listOf("ORDER ID", "DATE", "CUSTOMER", "TABLE", "ITEMS COUNT", "STATUS", "TOTAL"),
                filteredOrders.map { o ->
                    listOf(
                        o.id.ifBlank { o.orderNumber },
                        shortDateTime(o.createdAt),
                        o.customerName.ifBlank { "Guest" },
                        o.tableNumber.ifBlank { "-" },
                        o.items.size.toString(),
                        o.status.ifBlank { "COMPLETED" },
                        fmtPaise(o.total)
                    )
                }
            )
            "inventory" -> Triple(
                "Inventory & Stock Valuation Report",
                listOf("ITEM NAME", "CATEGORY", "CURRENT STOCK", "UNIT", "REORDER LEVEL", "UNIT COST", "STOCK STATUS"),
                inventory.map { i ->
                    val status = when {
                        i.currentStock <= 0 -> "Out of Stock"
                        i.currentStock <= i.minStock || i.currentStock <= i.reorderLevel -> "Low Stock"
                        else -> "Optimal"
                    }
                    listOf(
                        i.name,
                        i.category.ifBlank { "Kitchen Goods" },
                        i.currentStock.toString(),
                        i.unit.ifBlank { "units" },
                        i.reorderLevel.toString(),
                        fmtRupees(i.purchaseCost),
                        status
                    )
                }
            )
            "customers" -> {
                data class Acc(val name: String, val phone: String, var orders: Int = 0, var spendPaise: Double = 0.0)
                val map = LinkedHashMap<String, Acc>()
                orders.forEach { o ->
                    val key = o.customerPhone.ifBlank { o.customerName.ifBlank { "Walk-in" } }
                    val acc = map.getOrPut(key) { Acc(o.customerName.ifBlank { key }, o.customerPhone.ifBlank { "-" }) }
                    acc.orders += 1
                    acc.spendPaise += o.total
                }
                Triple(
                    "Customer Spend & Loyalty Report",
                    listOf("CUSTOMER NAME", "CONTACT PHONE", "TOTAL ORDERS", "ESTIMATED SPEND", "LOYALTY POINTS"),
                    map.values.map { c ->
                        val rupees = c.spendPaise / 100.0
                        listOf(
                            c.name,
                            c.phone,
                            c.orders.toString(),
                            fmtRupees(rupees),
                            Math.round(rupees * 0.1).toString()
                        )
                    }
                )
            }
            "staff" -> Triple(
                "Staff Roster & Payroll Alignment Report",
                listOf("EMPLOYEE ID", "FULL NAME", "ROLE", "DEPARTMENT", "EMAIL", "STATUS", "INVITED DATE"),
                staffList.map { s ->
                    listOf(
                        s.id,
                        s.name,
                        s.role.uppercase().ifBlank { "STAFF" },
                        s.department.ifBlank { "Service" },
                        s.email.ifBlank { "-" },
                        s.status.uppercase().ifBlank { "ACTIVE" },
                        shortDate(s.invitedAt)
                    )
                }
            )
            "reservations" -> Triple(
                "Table Reservations Report",
                listOf("RESERVATION ID", "CUSTOMER NAME", "PHONE", "DATE", "TIME", "GUESTS", "TABLE", "STATUS"),
                reservations.filter { isWithinBounds(it.date.ifBlank { it.createdAt }, bounds) }.map { r ->
                    listOf(
                        r.id,
                        r.customerName,
                        r.customerPhone.ifBlank { "-" },
                        r.date.ifBlank { "-" },
                        r.time.ifBlank { "-" },
                        r.guests.toString(),
                        r.tableNumber.ifBlank { "Auto" },
                        r.status.ifBlank { "Confirmed" }
                    )
                }
            )
            "feedback" -> Triple(
                "Guest Feedback & Rating Report",
                listOf("FEEDBACK ID", "CUSTOMER", "RATING", "CATEGORY", "COMMENTS", "STATUS", "DATE"),
                feedbacks.filter { isWithinBounds(it.submittedAt, bounds) }.map { f ->
                    listOf(
                        f.id,
                        f.customerName.ifBlank { "Guest" },
                        f.rating.ifBlank { "Good" },
                        f.category.ifBlank { "General" },
                        f.notes.ifBlank { "-" },
                        f.status.ifBlank { "Resolved" },
                        shortDate(f.submittedAt)
                    )
                }
            )
            "payments" -> {
                val txRows = if (transactions.isNotEmpty()) {
                    transactions.filter { isWithinBounds(it.orderTime, bounds) }.map { t ->
                        listOf(
                            t.id.ifBlank { t.orderId },
                            shortDateTime(t.orderTime),
                            fmtRupees(t.total),
                            t.paymentMethod.uppercase().ifBlank { "CARD / UPI" },
                            "Primary Gateway",
                            t.paymentStatus.uppercase().ifBlank { "SUCCESS" }
                        )
                    }
                } else {
                    filteredOrders.map { o ->
                        listOf(
                            o.id.ifBlank { o.orderNumber },
                            shortDateTime(o.createdAt),
                            fmtPaise(o.total),
                            o.paymentMethod.uppercase().ifBlank { "CARD / UPI" },
                            "Primary Gateway",
                            o.paymentStatus.uppercase().ifBlank { "SUCCESS" }
                        )
                    }
                }
                Triple(
                    "Payment Gateways & Settlement Report",
                    listOf("TRANSACTION REF", "DATE", "AMOUNT", "METHOD", "GATEWAY / POS", "STATUS"),
                    txRows
                )
            }
            "discounts" -> Triple(
                "Discounts & Promotional Vouchers Report",
                listOf("ORDER ID", "CUSTOMER", "DATE", "ORIGINAL AMOUNT", "DISCOUNT DEDUCTED", "NET PAID"),
                filteredOrders.filter { it.discount > 0.0 }.map { o ->
                    val orig = if (o.subtotal > 0.0) o.subtotal else o.total + o.discount
                    listOf(
                        o.id.ifBlank { o.orderNumber },
                        o.customerName.ifBlank { "Guest" },
                        shortDate(o.createdAt),
                        fmtPaise(orig),
                        fmtPaise(o.discount),
                        fmtPaise(o.total)
                    )
                }
            )
            "cancellations" -> {
                val cancelOrders = filteredOrders.filter { it.status.equals("CANCELLED", ignoreCase = true) }.map { o ->
                    listOf(
                        o.id.ifBlank { o.orderNumber },
                        "Order Cancellation",
                        o.customerName.ifBlank { "Guest" },
                        shortDate(o.createdAt),
                        "Diner cancelled before prep",
                        fmtPaise(o.total)
                    )
                }
                val cancelRes = reservations.filter {
                    it.status.equals("Cancelled", ignoreCase = true) && isWithinBounds(it.date.ifBlank { it.createdAt }, bounds)
                }.map { r ->
                    listOf(
                        r.id,
                        "Reservation Cancellation",
                        r.customerName,
                        r.date.ifBlank { "-" },
                        "Diner cancelled booking",
                        "₹0.00"
                    )
                }
                Triple(
                    "Order & Booking Cancellations Report",
                    listOf("RECORD ID", "TYPE", "CUSTOMER", "DATE", "REASON", "IMPACT VALUE"),
                    cancelOrders + cancelRes
                )
            }
            "tax" -> Triple(
                "Statutory Tax & GST Compliance Report",
                listOf("ORDER ID", "DATE", "TAXABLE SUBTOTAL", "APPLICABLE TAX (5%)", "GROSS TOTAL"),
                filteredOrders.map { o ->
                    listOf(
                        o.id.ifBlank { o.orderNumber },
                        shortDate(o.createdAt),
                        fmtPaise(o.subtotal),
                        fmtPaise(o.tax),
                        fmtPaise(o.total)
                    )
                }
            )
            else -> Triple("Business Report", emptyList(), emptyList())
        }

        val periodLabel = DATE_RANGE_PRESETS.firstOrNull { it.first.equals(periodPreset, true) }?.second ?: periodPreset
        val summary = ReportSummaryRecord(
            type = type,
            title = title,
            period = periodLabel,
            totalGross = totalGross,
            totalNet = totalNet,
            totalTax = totalTax,
            totalDiscount = totalDiscount,
            totalOrders = filteredOrders.size,
            recordsCount = rows.size,
            generatedAt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(java.util.Date(nowMs))
        )
        return ReportTablePayload(
            type = type,
            title = title,
            period = periodLabel,
            headers = headers,
            rows = rows,
            summary = summary
        )
    }

    fun toCsvString(headers: List<String>, rows: List<List<String>>): String {
        fun esc(cell: String): String = "\"${cell.replace("\"", "\"\"")}\""
        val lines = buildList {
            add(headers.joinToString(",") { esc(it) })
            rows.forEach { r -> add(r.joinToString(",") { esc(it) }) }
        }
        return "\uFEFF" + lines.joinToString("\r\n")
    }

    fun toExcelXmlString(title: String, headers: List<String>, rows: List<List<String>>): String {
        fun escXml(s: String): String = s
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
        val headerXml = headers.joinToString("") {
            "<Cell ss:StyleID=\"HeaderStyle\"><Data ss:Type=\"String\">${escXml(it)}</Data></Cell>"
        }
        val rowsXml = rows.joinToString("") { r ->
            val cells = r.joinToString("") { "<Cell><Data ss:Type=\"String\">${escXml(it)}</Data></Cell>" }
            "<Row>$cells</Row>"
        }
        val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        return """
            <?xml version="1.0" encoding="UTF-8"?>
            <?mso-application progid="Excel.Sheet"?>
            <Workbook xmlns="urn:schemas-microsoft-com:office:spreadsheet"
             xmlns:ss="urn:schemas-microsoft-com:office:spreadsheet">
             <Styles>
              <Style ss:ID="HeaderStyle">
               <Font ss:FontName="Calibri" ss:Size="11" ss:Color="#FFFFFF" ss:Bold="1"/>
               <Interior ss:Color="#12352D" ss:Pattern="Solid"/>
              </Style>
              <Style ss:ID="TitleStyle">
               <Font ss:FontName="Calibri" ss:Size="14" ss:Color="#12352D" ss:Bold="1"/>
              </Style>
             </Styles>
             <Worksheet ss:Name="${escXml(title.take(30))}">
              <Table>
               <Row ss:Height="24"><Cell ss:StyleID="TitleStyle"><Data ss:Type="String">${escXml(title)} - Exported on $today</Data></Cell></Row>
               <Row ss:Height="20">$headerXml</Row>
               $rowsXml
              </Table>
             </Worksheet>
            </Workbook>
        """.trimIndent()
    }

    fun toPrintableHtml(payload: ReportTablePayload): String {
        fun escHtml(s: String): String = s
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
        val ths = payload.headers.joinToString("") {
            "<th style=\"padding:8px 10px;text-align:left;background:#12352D;color:#FFFFFF;font-size:10px;text-transform:uppercase;border-bottom:2px solid #C9533B;\">${escHtml(it)}</th>"
        }
        val trs = payload.rows.mapIndexed { idx, row ->
            val bg = if (idx % 2 == 0) "#FFFFFF" else "#F9F8F5"
            val tds = row.joinToString("") {
                "<td style=\"padding:7px 10px;font-size:11px;color:#17202A;border-bottom:1px solid #E5E7EB;\">${escHtml(it)}</td>"
            }
            "<tr style=\"background:$bg;\">$tds</tr>"
        }.joinToString("")
        return """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>${escHtml(payload.title)}</title></head>
            <body style="font-family:sans-serif;padding:16px;color:#17202A;">
              <h2 style="margin:0 0 4px 0;color:#12352D;">${escHtml(payload.title)}</h2>
              <p style="margin:0 0 14px 0;font-size:12px;color:#6B7280;">Period: ${escHtml(payload.period)} &middot; ${payload.rows.size} records &middot; Generated ${escHtml(payload.summary.generatedAt)}</p>
              <table style="width:100%;border-collapse:collapse;">
                <thead><tr>$ths</tr></thead>
                <tbody>$trs</tbody>
              </table>
            </body>
            </html>
        """.trimIndent()
    }
}

data class BranchTransfersSummary(
    val totalTransfers: Int,
    val pendingApproval: Int,
    val inTransit: Int,
    val completed: Int
)

object BranchTransfersHelper {
    val STATUS_FILTER_OPTIONS: List<Pair<String, String>> = listOf(
        "all" to "All Statuses",
        "Requested" to "Requested",
        "Approved" to "Approved",
        "Dispatched" to "Dispatched",
        "Completed" to "Completed",
        "Rejected" to "Rejected"
    )

    fun computeSummary(transfers: List<BranchTransferRecord>): BranchTransfersSummary {
        var pending = 0
        var inTransit = 0
        var completed = 0
        transfers.forEach { t ->
            when {
                t.status.equals("Requested", ignoreCase = true) -> pending++
                t.status.equals("Dispatched", ignoreCase = true) -> inTransit++
                t.status.equals("Completed", ignoreCase = true) ||
                    t.status.equals("Received", ignoreCase = true) -> completed++
            }
        }
        return BranchTransfersSummary(
            totalTransfers = transfers.size,
            pendingApproval = pending,
            inTransit = inTransit,
            completed = completed
        )
    }

    fun filter(
        transfers: List<BranchTransferRecord>,
        searchQuery: String,
        statusFilter: String,
        branchFilter: String = "all"
    ): List<BranchTransferRecord> {
        val q = searchQuery.trim().lowercase()
        return transfers.filter { t ->
            val matchesQuery = q.isBlank() ||
                t.itemName.lowercase().contains(q) ||
                t.sourceRestaurantName.lowercase().contains(q) ||
                t.destRestaurantName.lowercase().contains(q) ||
                t.id.lowercase().contains(q)
            val matchesStatus = statusFilter.equals("all", ignoreCase = true) ||
                (statusFilter.equals("Completed", ignoreCase = true) &&
                    (t.status.equals("Completed", ignoreCase = true) || t.status.equals("Received", ignoreCase = true))) ||
                t.status.equals(statusFilter, ignoreCase = true)
            val matchesBranch = branchFilter.equals("all", ignoreCase = true) ||
                t.sourceRestaurantId == branchFilter ||
                t.destRestaurantId == branchFilter
            matchesQuery && matchesStatus && matchesBranch
        }
    }
}





