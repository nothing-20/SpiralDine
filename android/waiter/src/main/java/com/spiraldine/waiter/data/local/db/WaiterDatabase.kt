package com.spiraldine.waiter.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.spiraldine.waiter.data.local.converter.TableConverters
import com.spiraldine.waiter.data.local.dao.WaiterAlertDao
import com.spiraldine.waiter.data.local.dao.WaiterBillingDao
import com.spiraldine.waiter.data.local.dao.WaiterMenuDao
import com.spiraldine.waiter.data.local.dao.WaiterOrderDao
import com.spiraldine.waiter.data.local.dao.WaiterShiftDao
import com.spiraldine.waiter.data.local.dao.WaiterTableDao
import com.spiraldine.waiter.data.local.entity.WaiterAddonEntity
import com.spiraldine.waiter.data.local.entity.WaiterAlertEntity
import com.spiraldine.waiter.data.local.entity.WaiterBillEntity
import com.spiraldine.waiter.data.local.entity.WaiterCartItemEntity
import com.spiraldine.waiter.data.local.entity.WaiterCategoryEntity
import com.spiraldine.waiter.data.local.entity.WaiterComboEntity
import com.spiraldine.waiter.data.local.entity.WaiterHandoverEntity
import com.spiraldine.waiter.data.local.entity.WaiterMenuItemEntity
import com.spiraldine.waiter.data.local.entity.WaiterOrderSubmissionEntity
import com.spiraldine.waiter.data.local.entity.WaiterPaymentEntity
import com.spiraldine.waiter.data.local.entity.WaiterShiftEntity
import com.spiraldine.waiter.data.local.entity.WaiterTableEntity
import com.spiraldine.waiter.data.local.entity.WaiterVariantEntity

/**
 * Dedicated Room database for the Waiter application.
 * Manages local caching of authorized structural table data, authoritative menu data,
 * table carts, order submissions, billing/payment workflows, service alerts, and shifts.
 */
@Database(
    entities = [
        WaiterTableEntity::class,
        WaiterCategoryEntity::class,
        WaiterMenuItemEntity::class,
        WaiterVariantEntity::class,
        WaiterAddonEntity::class,
        WaiterComboEntity::class,
        WaiterCartItemEntity::class,
        WaiterOrderSubmissionEntity::class,
        WaiterBillEntity::class,
        WaiterPaymentEntity::class,
        WaiterAlertEntity::class,
        WaiterShiftEntity::class,
        WaiterHandoverEntity::class
    ],
    version = 6,
    exportSchema = false
)
@TypeConverters(TableConverters::class)
abstract class WaiterDatabase : RoomDatabase() {
    abstract fun tableDao(): WaiterTableDao
    abstract fun menuDao(): WaiterMenuDao
    abstract fun orderDao(): WaiterOrderDao
    abstract fun billingDao(): WaiterBillingDao
    abstract fun alertDao(): WaiterAlertDao
    abstract fun shiftDao(): WaiterShiftDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // waiter_menu_categories
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `waiter_menu_categories` (
                        `tenantId` TEXT NOT NULL,
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `displayOrder` INTEGER NOT NULL,
                        `isActive` INTEGER NOT NULL,
                        `imageUrl` TEXT,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`tenantId`, `id`)
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_waiter_menu_categories_tenantId_displayOrder` ON `waiter_menu_categories` (`tenantId`, `displayOrder`)")

                // waiter_menu_items
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `waiter_menu_items` (
                        `tenantId` TEXT NOT NULL,
                        `id` TEXT NOT NULL,
                        `branchId` TEXT,
                        `name` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `categoryId` TEXT NOT NULL,
                        `categoryName` TEXT NOT NULL,
                        `priceCents` INTEGER NOT NULL,
                        `discountPriceCents` INTEGER,
                        `imageUrl` TEXT,
                        `preparationTimeMinutes` INTEGER NOT NULL,
                        `isVeg` INTEGER NOT NULL,
                        `isAvailable` INTEGER NOT NULL,
                        `isPublished` INTEGER NOT NULL,
                        `isBestSeller` INTEGER NOT NULL,
                        `isRecommended` INTEGER NOT NULL,
                        `spiceLevel` TEXT NOT NULL,
                        `tagsJson` TEXT NOT NULL,
                        `station` TEXT,
                        `preparationMethod` TEXT NOT NULL,
                        `availableServings` INTEGER,
                        `lowStockThreshold` INTEGER,
                        `autoUnavailable` INTEGER NOT NULL,
                        `showServingsToStaff` INTEGER NOT NULL,
                        `allowRefill` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `lastSyncedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`tenantId`, `id`)
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_waiter_menu_items_tenantId_categoryId` ON `waiter_menu_items` (`tenantId`, `categoryId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_waiter_menu_items_tenantId_isAvailable` ON `waiter_menu_items` (`tenantId`, `isAvailable`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_waiter_menu_items_tenantId_isVeg` ON `waiter_menu_items` (`tenantId`, `isVeg`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_waiter_menu_items_tenantId_name` ON `waiter_menu_items` (`tenantId`, `name`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_waiter_menu_items_tenantId_branchId` ON `waiter_menu_items` (`tenantId`, `branchId`)")

                // waiter_menu_variants
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `waiter_menu_variants` (
                        `tenantId` TEXT NOT NULL,
                        `id` TEXT NOT NULL,
                        `itemId` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `priceCents` INTEGER NOT NULL,
                        `priceOffsetCents` INTEGER,
                        `isAvailable` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`tenantId`, `id`)
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_waiter_menu_variants_tenantId_itemId` ON `waiter_menu_variants` (`tenantId`, `itemId`)")

                // waiter_menu_addons
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `waiter_menu_addons` (
                        `tenantId` TEXT NOT NULL,
                        `id` TEXT NOT NULL,
                        `itemId` TEXT,
                        `name` TEXT NOT NULL,
                        `priceCents` INTEGER NOT NULL,
                        `isAvailable` INTEGER NOT NULL,
                        `isGlobal` INTEGER NOT NULL,
                        `applicableItemsJson` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`tenantId`, `id`)
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_waiter_menu_addons_tenantId_itemId` ON `waiter_menu_addons` (`tenantId`, `itemId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_waiter_menu_addons_tenantId_isGlobal` ON `waiter_menu_addons` (`tenantId`, `isGlobal`)")

                // waiter_menu_combos
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `waiter_menu_combos` (
                        `tenantId` TEXT NOT NULL,
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `priceCents` INTEGER NOT NULL,
                        `itemsJson` TEXT NOT NULL,
                        `isAvailable` INTEGER NOT NULL,
                        `isPublished` INTEGER NOT NULL,
                        `imageUrl` TEXT,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`tenantId`, `id`)
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_waiter_menu_combos_tenantId_isAvailable` ON `waiter_menu_combos` (`tenantId`, `isAvailable`)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // waiter_cart_items
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `waiter_cart_items` (
                        `tenantId` TEXT NOT NULL,
                        `branchId` TEXT NOT NULL,
                        `tableId` TEXT NOT NULL,
                        `cartItemId` TEXT NOT NULL,
                        `itemId` TEXT NOT NULL,
                        `itemName` TEXT NOT NULL,
                        `quantity` INTEGER NOT NULL,
                        `variantId` TEXT,
                        `variantName` TEXT,
                        `variantPriceCents` INTEGER,
                        `selectedAddonsJson` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `unitPriceCents` INTEGER NOT NULL,
                        `station` TEXT,
                        `isVeg` INTEGER NOT NULL,
                        `imageUrl` TEXT,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`tenantId`, `branchId`, `tableId`, `cartItemId`)
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_waiter_cart_items_tenantId_branchId_tableId` ON `waiter_cart_items` (`tenantId`, `branchId`, `tableId`)")

                // waiter_order_submissions
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `waiter_order_submissions` (
                        `tenantId` TEXT NOT NULL,
                        `branchId` TEXT NOT NULL,
                        `idempotencyKey` TEXT NOT NULL,
                        `tableId` TEXT NOT NULL,
                        `tableNumber` TEXT NOT NULL,
                        `sessionId` TEXT NOT NULL,
                        `targetOrderId` TEXT NOT NULL,
                        `payloadJson` TEXT NOT NULL,
                        `submissionState` TEXT NOT NULL,
                        `orderSequence` INTEGER NOT NULL,
                        `isAdditionalOrder` INTEGER NOT NULL,
                        `confirmedOrderId` TEXT,
                        `confirmedKotId` TEXT,
                        `totalCents` INTEGER NOT NULL,
                        `errorMessage` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`tenantId`, `branchId`, `idempotencyKey`)
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_waiter_order_submissions_tenantId_branchId_tableId` ON `waiter_order_submissions` (`tenantId`, `branchId`, `tableId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_waiter_order_submissions_tenantId_branchId_submissionState` ON `waiter_order_submissions` (`tenantId`, `branchId`, `submissionState`)")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // waiter_bills
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `waiter_bills` (
                        `tenantId` TEXT NOT NULL,
                        `branchId` TEXT NOT NULL,
                        `tableId` TEXT NOT NULL,
                        `billId` TEXT NOT NULL,
                        `orderId` TEXT NOT NULL,
                        `sessionId` TEXT NOT NULL,
                        `tableNumber` TEXT NOT NULL,
                        `invoiceNumber` TEXT NOT NULL,
                        `subtotalCents` INTEGER NOT NULL,
                        `taxCents` INTEGER NOT NULL,
                        `serviceChargeCents` INTEGER NOT NULL,
                        `discountCents` INTEGER NOT NULL,
                        `tipCents` INTEGER NOT NULL,
                        `totalCents` INTEGER NOT NULL,
                        `paidAmountCents` INTEGER NOT NULL,
                        `remainingAmountCents` INTEGER NOT NULL,
                        `paymentStatus` TEXT NOT NULL,
                        `currency` TEXT NOT NULL,
                        `currencySymbol` TEXT NOT NULL,
                        `itemsJson` TEXT NOT NULL,
                        `splitsJson` TEXT NOT NULL,
                        `isSplit` INTEGER NOT NULL,
                        `splitType` TEXT,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`tenantId`, `branchId`, `tableId`, `billId`)
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_waiter_bills_tenantId_branchId_tableId` ON `waiter_bills` (`tenantId`, `branchId`, `tableId`)")

                // waiter_payments
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `waiter_payments` (
                        `tenantId` TEXT NOT NULL,
                        `branchId` TEXT NOT NULL,
                        `idempotencyKey` TEXT NOT NULL,
                        `billId` TEXT NOT NULL,
                        `tableId` TEXT NOT NULL,
                        `tableNumber` TEXT NOT NULL,
                        `coverId` TEXT,
                        `paymentMethod` TEXT NOT NULL,
                        `amountCents` INTEGER NOT NULL,
                        `cashTenderedCents` INTEGER,
                        `changeDueCents` INTEGER,
                        `transactionRef` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `errorMessage` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`tenantId`, `branchId`, `idempotencyKey`)
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_waiter_payments_tenantId_branchId_billId` ON `waiter_payments` (`tenantId`, `branchId`, `billId`)")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // waiter_service_alerts
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `waiter_service_alerts` (
                        `tenantId` TEXT NOT NULL,
                        `branchId` TEXT NOT NULL,
                        `alertId` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `alertType` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `tableId` TEXT NOT NULL,
                        `tableNumber` TEXT NOT NULL,
                        `orderId` TEXT,
                        `description` TEXT NOT NULL,
                        `priority` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `readyAt` INTEGER,
                        `claimedBy` TEXT,
                        `claimedById` TEXT,
                        `claimedAt` INTEGER,
                        `itemsJson` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`tenantId`, `branchId`, `alertId`)
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_waiter_service_alerts_tenantId_branchId_status` ON `waiter_service_alerts` (`tenantId`, `branchId`, `status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_waiter_service_alerts_tenantId_branchId_category` ON `waiter_service_alerts` (`tenantId`, `branchId`, `category`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_waiter_service_alerts_tenantId_branchId_tableId` ON `waiter_service_alerts` (`tenantId`, `branchId`, `tableId`)")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // waiter_shifts
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `waiter_shifts` (
                        `tenantId` TEXT NOT NULL,
                        `branchId` TEXT NOT NULL,
                        `shiftId` TEXT NOT NULL,
                        `staffId` TEXT NOT NULL,
                        `staffName` TEXT NOT NULL,
                        `role` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `startTime` TEXT NOT NULL,
                        `endTime` TEXT,
                        `breaksJson` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`tenantId`, `branchId`, `shiftId`)
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_waiter_shifts_tenantId_branchId_staffId` ON `waiter_shifts` (`tenantId`, `branchId`, `staffId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_waiter_shifts_tenantId_branchId_status` ON `waiter_shifts` (`tenantId`, `branchId`, `status`)")

                // waiter_handovers
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `waiter_handovers` (
                        `tenantId` TEXT NOT NULL,
                        `branchId` TEXT NOT NULL,
                        `handoverId` TEXT NOT NULL,
                        `handoverBy` TEXT NOT NULL,
                        `handoverByName` TEXT NOT NULL,
                        `handoverTo` TEXT NOT NULL,
                        `handoverToName` TEXT NOT NULL,
                        `handoverTime` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `tablesCount` INTEGER NOT NULL,
                        `ordersCount` INTEGER NOT NULL,
                        `tableIdsJson` TEXT NOT NULL,
                        `handoverReason` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`tenantId`, `branchId`, `handoverId`)
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_waiter_handovers_tenantId_branchId_status` ON `waiter_handovers` (`tenantId`, `branchId`, `status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_waiter_handovers_tenantId_branchId_handoverTo` ON `waiter_handovers` (`tenantId`, `branchId`, `handoverTo`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_waiter_handovers_tenantId_branchId_handoverBy` ON `waiter_handovers` (`tenantId`, `branchId`, `handoverBy`)")
            }
        }
    }
}
