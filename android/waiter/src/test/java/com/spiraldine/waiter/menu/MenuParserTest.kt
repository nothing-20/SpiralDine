package com.spiraldine.waiter.menu

import com.spiraldine.waiter.data.model.MenuParser
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MenuParserTest {

    @Test
    fun testFullMenuSnapshotParsing() {
        val json = JSONObject().apply {
            put("success", true)
            put("tenantId", "tenant_xyz")
            put("branchId", "branch_main")
            put("syncedAt", 1716200000000L)

            put("categories", JSONArray().apply {
                put(JSONObject().apply {
                    put("id", "CAT-01")
                    put("name", "Starters")
                    put("description", "Crispy bites")
                    put("displayOrder", 1)
                    put("isActive", true)
                    put("imageUrl", "https://cdn.test/cat.jpg")
                })
            })

            put("items", JSONArray().apply {
                put(JSONObject().apply {
                    put("id", "ITEM-01")
                    put("name", "Paneer Tikka")
                    put("description", "Spicy marinated cottage cheese")
                    put("categoryId", "CAT-01")
                    put("categoryName", "Starters")
                    put("priceCents", 1250)
                    put("discountPriceCents", 1000)
                    put("preparationTimeMinutes", 15)
                    put("isVeg", true)
                    put("isAvailable", true)
                    put("isPublished", true)
                    put("isBestSeller", true)
                    put("isRecommended", false)
                    put("spiceLevel", "medium")
                    put("tags", JSONArray().apply {
                        put("Vegetarian")
                        put("Chef Special")
                    })
                    put("station", "Grill")
                    put("preparationMethod", "fresh")
                })
            })

            put("variants", JSONArray().apply {
                put(JSONObject().apply {
                    put("id", "VAR-01")
                    put("itemId", "ITEM-01")
                    put("name", "Half Portion")
                    put("priceCents", 750)
                    put("isAvailable", true)
                })
            })

            put("addons", JSONArray().apply {
                put(JSONObject().apply {
                    put("id", "ADD-01")
                    put("itemId", "ITEM-01")
                    put("name", "Mint Chutney")
                    put("priceCents", 50)
                    put("isAvailable", true)
                    put("isGlobal", false)
                })
            })

            put("combos", JSONArray().apply {
                put(JSONObject().apply {
                    put("id", "COMBO-01")
                    put("name", "Tikka Combo")
                    put("description", "Paneer Tikka + Bread")
                    put("priceCents", 1500)
                    put("isAvailable", true)
                    put("isPublished", true)
                    put("items", JSONArray().apply {
                        put(JSONObject().apply {
                            put("itemId", "ITEM-01")
                            put("itemName", "Paneer Tikka")
                            put("quantity", 1)
                        })
                    })
                })
            })
        }

        val snapshot = MenuParser.parseMenuSnapshot(
            rawJson = json.toString(),
            expectedTenantId = "tenant_xyz",
            expectedBranchId = "branch_main"
        )

        assertEquals("tenant_xyz", snapshot.tenantId)
        assertEquals("branch_main", snapshot.branchId)
        assertEquals(1, snapshot.categories.size)
        assertEquals("CAT-01", snapshot.categories[0].id)
        assertEquals(1, snapshot.items.size)
        val item = snapshot.items[0]
        assertEquals("ITEM-01", item.id)
        assertEquals(1250L, item.priceCents)
        assertEquals(1000L, item.discountPriceCents)
        assertEquals(1000L, item.effectivePriceCents)
        assertTrue(item.isVeg)
        assertEquals(2, item.tags.size)

        assertEquals(1, snapshot.variants.size)
        assertEquals(750L, snapshot.variants[0].priceCents)

        assertEquals(1, snapshot.addons.size)
        assertEquals(50L, snapshot.addons[0].priceCents)

        assertEquals(1, snapshot.combos.size)
        assertEquals(1500L, snapshot.combos[0].priceCents)
        assertEquals(1, snapshot.combos[0].items.size)

        // Convert to Room entities
        val entities = MenuParser.toEntities(snapshot)
        assertEquals(1, entities.categories.size)
        assertEquals(1, entities.items.size)
        assertEquals(1, entities.variants.size)
        assertEquals(1, entities.addons.size)
        assertEquals(1, entities.combos.size)
    }

    @Test
    fun testLegacyFieldAliasesAndFallbacks() {
        val itemJson = JSONObject().apply {
            put("id", "ITEM-LEGACY")
            put("name", "Legacy Soup")
            put("price", 800) // Fallback price field
            put("veg", true) // Fallback veg alias
            put("available", true) // Fallback available alias
            put("published", true) // Fallback published alias
            put("image", "https://img.test/soup.jpg") // Fallback image alias
            put("prepTime", 20) // Fallback prepTime alias
            put("bestseller", true) // Fallback bestseller alias
        }

        val item = MenuParser.parseMenuItem(itemJson, "tenant_1", "main")
        assertNotNull(item)
        assertEquals(800L, item!!.priceCents)
        assertTrue(item.isVeg)
        assertTrue(item.isAvailable)
        assertTrue(item.isPublished)
        assertTrue(item.isBestSeller)
        assertEquals(20, item.preparationTimeMinutes)
        assertEquals("https://img.test/soup.jpg", item.imageUrl)
    }

    @Test
    fun testInvalidPricesRejected() {
        val zeroPriceJson = JSONObject().apply {
            put("id", "ITEM-ZERO")
            put("name", "Free Item")
            put("priceCents", 0)
        }
        assertNull(MenuParser.parseMenuItem(zeroPriceJson, "tenant_1", "main"))

        val negPriceJson = JSONObject().apply {
            put("id", "ITEM-NEG")
            put("name", "Negative Price")
            put("priceCents", -500)
        }
        assertNull(MenuParser.parseMenuItem(negPriceJson, "tenant_1", "main"))
    }

    @Test
    fun testServerFailureThrowsException() {
        val failedJson = JSONObject().apply {
            put("success", false)
            put("error", "Branch unauthorized")
        }

        try {
            MenuParser.parseMenuSnapshot(failedJson.toString(), "tenant_1", "main")
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertEquals("Branch unauthorized", e.message)
        }
    }

    @Test
    fun testCurrencyAndSymbolParsing() {
        val json = JSONObject().apply {
            put("success", true)
            put("tenantId", "tenant_inr")
            put("branchId", "branch_main")
            put("currency", "AED")
            put("currencySymbol", "AED")
            put("categories", JSONArray())
            put("items", JSONArray())
        }

        val snapshot = MenuParser.parseMenuSnapshot(json.toString(), "tenant_inr", "branch_main")
        assertEquals("AED", snapshot.currency)
        assertEquals("AED", snapshot.currencySymbol)
    }

    @Test
    fun testIncompleteMenuResponseThrowsException() {
        // Payload has counts indicating 5 items, but items array is empty (network truncation)
        val truncatedJson = JSONObject().apply {
            put("success", true)
            put("tenantId", "tenant_inr")
            put("branchId", "branch_main")
            put("counts", JSONObject().apply {
                put("items", 5)
            })
            put("categories", JSONArray())
            put("items", JSONArray())
        }

        try {
            MenuParser.parseMenuSnapshot(truncatedJson.toString(), "tenant_inr", "branch_main")
            fail("Expected IllegalStateException for incomplete payload")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("Incomplete menu response"))
        }
    }
}
