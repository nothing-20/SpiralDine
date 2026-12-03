package com.spiraldine.waiter.order

import com.spiraldine.waiter.data.model.CartItem
import com.spiraldine.waiter.data.model.TableCart
import com.spiraldine.waiter.data.model.WaiterMenuAddon
import com.spiraldine.waiter.data.model.WaiterMenuItem
import com.spiraldine.waiter.data.model.WaiterMenuVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CartManagementTest {

    private val baseItem = WaiterMenuItem(
        id = "item_biryani",
        tenantId = "rest_001",
        branchId = "branch_001",
        name = "Hyderabadi Dum Biryani",
        description = "Spicy lamb and basmati rice",
        categoryId = "cat_mains",
        categoryName = "Main Course",
        priceCents = 35000L, // 350.00
        discountPriceCents = null,
        imageUrl = null,
        preparationTimeMinutes = 20,
        isVeg = false,
        isAvailable = true,
        isPublished = true,
        isBestSeller = true,
        isRecommended = true,
        spiceLevel = "spicy",
        tags = listOf("non-veg", "bestseller"),
        station = "hot_kitchen",
        preparationMethod = "fresh",
        availableServings = null,
        lowStockThreshold = null,
        autoUnavailable = true,
        showServingsToStaff = true,
        allowRefill = true,
        updatedAt = System.currentTimeMillis()
    )

    private val halfPortionVariant = WaiterMenuVariant(
        id = "var_half",
        tenantId = "rest_001",
        itemId = "item_biryani",
        name = "Half Portion",
        priceCents = 20000L,
        priceOffsetCents = null,
        isAvailable = true
    )

    private val raitaAddon = WaiterMenuAddon(
        id = "addon_raita",
        tenantId = "rest_001",
        itemId = null,
        name = "Extra Burani Raita",
        priceCents = 5000L,
        isAvailable = true,
        isGlobal = true,
        applicableItems = emptyList()
    )

    private val salanAddon = WaiterMenuAddon(
        id = "addon_salan",
        tenantId = "rest_001",
        itemId = null,
        name = "Extra Mirchi Ka Salan",
        priceCents = 3000L,
        isAvailable = true,
        isGlobal = true,
        applicableItems = emptyList()
    )

    @Test
    fun testBaseItemPriceCalculation() {
        val cartItem = CartItem(
            cartItemId = "cart_1",
            item = baseItem,
            quantity = 2
        )
        assertEquals(35000L, cartItem.unitPriceCents)
        assertEquals(70000L, cartItem.lineTotalCents)
    }

    @Test
    fun testVariantAndAddonPriceAccumulation() {
        val cartItem = CartItem(
            cartItemId = "cart_2",
            item = baseItem,
            selectedVariant = halfPortionVariant,
            selectedAddons = listOf(raitaAddon, salanAddon),
            quantity = 3,
            notes = "Serve piping hot"
        )
        // Unit price = 20000 (variant) + 5000 (raita) + 3000 (salan) = 28000 cents (280.00)
        assertEquals(28000L, cartItem.unitPriceCents)
        // Line total = 28000 * 3 = 84000 cents (840.00)
        assertEquals(84000L, cartItem.lineTotalCents)
    }

    @Test
    fun testCartSubtotalAndTotalCount() {
        val item1 = CartItem(
            cartItemId = "cart_1",
            item = baseItem,
            quantity = 2
        ) // 70000 cents

        val item2 = CartItem(
            cartItemId = "cart_2",
            item = baseItem,
            selectedVariant = halfPortionVariant,
            selectedAddons = listOf(raitaAddon),
            quantity = 1
        ) // 25000 cents

        val cart = TableCart(
            tenantId = "rest_001",
            branchId = "branch_001",
            tableId = "tbl_10",
            tableNumber = "10",
            sessionId = "SES-20261120-TBL10",
            items = listOf(item1, item2)
        )

        assertEquals(3, cart.totalCount)
        assertEquals(95000L, cart.estimatedSubtotalCents)
        assertFalse(cart.isEmpty)
    }

    @Test(expected = IllegalArgumentException::class)
    fun testQuantityCannotBeZero() {
        CartItem(
            cartItemId = "cart_invalid",
            item = baseItem,
            quantity = 0
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun testQuantityCannotExceedMaxLimit() {
        CartItem(
            cartItemId = "cart_invalid",
            item = baseItem,
            quantity = 101
        )
    }

    @Test
    fun testAddonsSerialization() {
        val cartItem = CartItem(
            cartItemId = "cart_addons",
            item = baseItem,
            selectedAddons = listOf(raitaAddon, salanAddon)
        )
        val json = cartItem.serializeAddonsJson()
        assertTrue(json.contains("addon_raita"))
        assertTrue(json.contains("addon_salan"))
        assertTrue(json.contains("5000"))
    }
}
