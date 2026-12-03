package com.spiralworld.spiraldine.data.repository

import android.util.Log
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.spiralworld.spiraldine.data.model.Addon
import com.spiralworld.spiraldine.data.model.MenuCategory
import com.spiralworld.spiraldine.data.model.MenuItem
import com.spiralworld.spiraldine.data.model.Promotion
import com.spiralworld.spiraldine.data.model.Variant
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

class MenuRepository(
    private val firestoreProvider: () -> FirebaseFirestore = { FirebaseConfig.firestore }
) {
    private val firestore: FirebaseFirestore
        get() = firestoreProvider()

    constructor(firestore: FirebaseFirestore) : this({ firestore })

    fun getCategories(tenantId: String): Flow<List<MenuCategory>> = callbackFlow {
        if (tenantId.isBlank()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val listener = firestore.collection("restaurants").document(tenantId)
            .collection("menu").document("default")
            .collection("categories")
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null || snapshot.isEmpty) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }

                val list = snapshot.documents.mapNotNull { doc ->
                    try {
                        parseCategoryDocument(doc)
                    } catch (e: Exception) {
                        Log.w("MenuRepository", "Skipping malformed category document ${doc.id}: ${e.message}")
                        null
                    }
                }.sortedBy { it.displayOrder }

                trySend(list)
            }

        awaitClose { listener.remove() }
    }

    fun getMenuItems(tenantId: String): Flow<List<MenuItem>> = callbackFlow {
        if (tenantId.isBlank()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val listener = firestore.collection("restaurants").document(tenantId)
            .collection("menu").document("default")
            .collection("items")
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null || snapshot.isEmpty) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }

                val items = snapshot.documents.mapNotNull { doc ->
                    try {
                        parseMenuItemDocument(doc)
                    } catch (e: Exception) {
                        Log.w("MenuRepository", "Skipping malformed menu item document ${doc.id}: ${e.message}")
                        null
                    }
                }

                trySend(items)
            }

        awaitClose { listener.remove() }
    }

    fun getPromotions(tenantId: String): Flow<List<Promotion>> = callbackFlow {
        if (tenantId.isBlank()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val listener = firestore.collection("restaurants").document(tenantId)
            .collection("promotions")
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null || snapshot.isEmpty) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }

                val list = snapshot.documents.mapNotNull { doc ->
                    try {
                        parsePromotionDocument(doc)
                    } catch (e: Exception) {
                        Log.w("MenuRepository", "Skipping malformed promotion document ${doc.id}: ${e.message}")
                        null
                    }
                }

                trySend(list)
            }

        awaitClose { listener.remove() }
    }

    companion object {
        fun parseCategoryDocument(doc: DocumentSnapshot): MenuCategory {
            return MenuCategory(
                id = doc.id,
                name = FirestoreFieldParser.safeString(doc, "name", fallback = "Category"),
                displayOrder = FirestoreFieldParser.safeInt(doc, "displayOrder", fallback = 0)
            )
        }

        fun parseMenuItemData(id: String, data: Map<String, Any?>): MenuItem? {
            val rawPub = data["isPublished"] ?: data["published"]
            val rawStatus = data["status"] as? String
            val isPublished = when (rawPub) {
                is Boolean -> rawPub
                is String -> !rawPub.equals("false", ignoreCase = true)
                is Number -> rawPub.toInt() != 0
                null -> !rawStatus.equals("unpublished", ignoreCase = true) && !rawStatus.equals("draft", ignoreCase = true)
                else -> true
            }
            if (!isPublished) return null

            val variantsRaw = data["variants"] as? List<*>
            val variants = variantsRaw?.mapNotNull { v ->
                val vm = v as? Map<*, *> ?: return@mapNotNull null
                val vPrice = when (val p = vm["price"]) {
                    is Number -> p.toDouble()
                    is String -> p.toDoubleOrNull() ?: 0.0
                    else -> 0.0
                }
                val vAvail = when (val a = vm["isAvailable"]) {
                    is Boolean -> a
                    is String -> !a.equals("false", ignoreCase = true)
                    is Number -> a.toInt() != 0
                    else -> true
                }
                Variant(
                    id = vm["id"]?.toString() ?: "",
                    name = vm["name"]?.toString() ?: "",
                    price = vPrice,
                    isAvailable = vAvail
                )
            } ?: emptyList()

            val addonsRaw = data["addons"] as? List<*>
            val addons = addonsRaw?.mapNotNull { a ->
                val am = a as? Map<*, *> ?: return@mapNotNull null
                val aPrice = when (val p = am["price"]) {
                    is Number -> p.toDouble()
                    is String -> p.toDoubleOrNull() ?: 0.0
                    else -> 0.0
                }
                val aAvail = when (val av = am["isAvailable"]) {
                    is Boolean -> av
                    is String -> !av.equals("false", ignoreCase = true)
                    is Number -> av.toInt() != 0
                    else -> true
                }
                Addon(
                    id = am["id"]?.toString() ?: "",
                    name = am["name"]?.toString() ?: "",
                    price = aPrice,
                    isAvailable = aAvail
                )
            } ?: emptyList()

            val price = FirestoreFieldParser.safeDouble(data, "price", "cost", fallback = 0.0)
            val discountPriceRaw = FirestoreFieldParser.safeDouble(data, "discountPrice", fallback = -1.0)
            val discountPrice = if (discountPriceRaw > 0) discountPriceRaw else null

            val (prepTimeString, prepTimeMins) = FirestoreFieldParser.parsePreparationTime(data)

            val rawVeg = data["isVeg"] ?: data["veg"] ?: data["vegetarian"]
            val foodType = data["foodType"]?.toString()
            val isVeg = when {
                rawVeg is Boolean -> rawVeg
                rawVeg is String -> rawVeg.equals("true", ignoreCase = true) || rawVeg.equals("veg", ignoreCase = true)
                rawVeg is Number -> rawVeg.toInt() == 1
                foodType != null -> foodType.equals("veg", ignoreCase = true)
                else -> false
            }

            val rawAvail = data["isAvailable"] ?: data["available"]
            val isAvailable = when (rawAvail) {
                is Boolean -> rawAvail
                is String -> !rawAvail.equals("false", ignoreCase = true) && !rawAvail.equals("sold_out", ignoreCase = true)
                is Number -> rawAvail.toInt() != 0
                null -> true
                else -> true
            }

            return MenuItem(
                id = id,
                name = FirestoreFieldParser.safeString(data, "name", fallback = "Dish"),
                description = FirestoreFieldParser.safeString(data, "description"),
                price = price,
                discountPrice = discountPrice,
                categoryId = FirestoreFieldParser.safeString(data, "categoryId"),
                category = FirestoreFieldParser.safeString(data, "category", fallback = "Mains"),
                isVeg = isVeg,
                imageUrl = FirestoreFieldParser.safeString(data, "imageUrl", "image"),
                isAvailable = isAvailable,
                isPublished = isPublished,
                preparationTime = prepTimeString,
                preparationTimeMinutes = prepTimeMins,
                variants = variants,
                addons = addons
            )
        }

        fun parseMenuItemDocument(doc: DocumentSnapshot): MenuItem? {
            val data = try { doc.data } catch (_: Exception) { null }
            if (data != null) {
                return parseMenuItemData(doc.id, data)
            }

            val rawPub = try { doc.get("isPublished") ?: doc.get("published") } catch (_: Exception) { null }
            val rawStatus = try { doc.get("status") as? String } catch (_: Exception) { null }
            val isPublished = when (rawPub) {
                is Boolean -> rawPub
                is String -> !rawPub.equals("false", ignoreCase = true)
                is Number -> rawPub.toInt() != 0
                null -> !rawStatus.equals("unpublished", ignoreCase = true) && !rawStatus.equals("draft", ignoreCase = true)
                else -> true
            }
            if (!isPublished) return null

            val variantsRaw = try { doc.get("variants") as? List<*> } catch (_: Exception) { null }
            val variants = variantsRaw?.mapNotNull { v ->
                val vm = v as? Map<*, *> ?: return@mapNotNull null
                val vPrice = when (val p = vm["price"]) {
                    is Number -> p.toDouble()
                    is String -> p.toDoubleOrNull() ?: 0.0
                    else -> 0.0
                }
                val vAvail = when (val a = vm["isAvailable"]) {
                    is Boolean -> a
                    is String -> !a.equals("false", ignoreCase = true)
                    is Number -> a.toInt() != 0
                    else -> true
                }
                Variant(
                    id = vm["id"]?.toString() ?: "",
                    name = vm["name"]?.toString() ?: "",
                    price = vPrice,
                    isAvailable = vAvail
                )
            } ?: emptyList()

            val addonsRaw = try { doc.get("addons") as? List<*> } catch (_: Exception) { null }
            val addons = addonsRaw?.mapNotNull { a ->
                val am = a as? Map<*, *> ?: return@mapNotNull null
                val aPrice = when (val p = am["price"]) {
                    is Number -> p.toDouble()
                    is String -> p.toDoubleOrNull() ?: 0.0
                    else -> 0.0
                }
                val aAvail = when (val av = am["isAvailable"]) {
                    is Boolean -> av
                    is String -> !av.equals("false", ignoreCase = true)
                    is Number -> av.toInt() != 0
                    else -> true
                }
                Addon(
                    id = am["id"]?.toString() ?: "",
                    name = am["name"]?.toString() ?: "",
                    price = aPrice,
                    isAvailable = aAvail
                )
            } ?: emptyList()

            val price = FirestoreFieldParser.safeDouble(doc, "price", "cost", fallback = 0.0)
            val discountPriceRaw = FirestoreFieldParser.safeDouble(doc, "discountPrice", fallback = -1.0)
            val discountPrice = if (discountPriceRaw > 0) discountPriceRaw else null

            val (prepTimeString, prepTimeMins) = FirestoreFieldParser.parsePreparationTime(doc)

            val rawVeg = try { doc.get("isVeg") ?: doc.get("veg") ?: doc.get("vegetarian") } catch (_: Exception) { null }
            val foodType = try { doc.get("foodType")?.toString() } catch (_: Exception) { null }
            val isVeg = when {
                rawVeg is Boolean -> rawVeg
                rawVeg is String -> rawVeg.equals("true", ignoreCase = true) || rawVeg.equals("veg", ignoreCase = true)
                rawVeg is Number -> rawVeg.toInt() == 1
                foodType != null -> foodType.equals("veg", ignoreCase = true)
                else -> false
            }

            val rawAvail = try { doc.get("isAvailable") ?: doc.get("available") } catch (_: Exception) { null }
            val isAvailable = when (rawAvail) {
                is Boolean -> rawAvail
                is String -> !rawAvail.equals("false", ignoreCase = true) && !rawAvail.equals("sold_out", ignoreCase = true)
                is Number -> rawAvail.toInt() != 0
                null -> true
                else -> true
            }

            return MenuItem(
                id = doc.id,
                name = FirestoreFieldParser.safeString(doc, "name", fallback = "Dish"),
                description = FirestoreFieldParser.safeString(doc, "description"),
                price = price,
                discountPrice = discountPrice,
                categoryId = FirestoreFieldParser.safeString(doc, "categoryId"),
                category = FirestoreFieldParser.safeString(doc, "category", fallback = "Mains"),
                isVeg = isVeg,
                imageUrl = FirestoreFieldParser.safeString(doc, "imageUrl", "image"),
                isAvailable = isAvailable,
                isPublished = isPublished,
                preparationTime = prepTimeString,
                preparationTimeMinutes = prepTimeMins,
                variants = variants,
                addons = addons
            )
        }

        fun parsePromotionDocument(doc: DocumentSnapshot): Promotion? {
            val status = FirestoreFieldParser.safeString(doc, "status", fallback = "active").lowercase()
            if (status != "active") return null

            val placementsRaw = try { doc.get("placements") as? List<*> } catch (_: Exception) { null }
            val placements = placementsRaw?.filterIsInstance<String>()
                ?: listOf(FirestoreFieldParser.safeString(doc, "placement", fallback = "restaurant_menu"))

            val applicableItemIds = (try { doc.get("applicableItemIds") as? List<*> } catch (_: Exception) { null })
                ?.filterIsInstance<String>() ?: emptyList()
            val applicableCategoryIds = (try { doc.get("applicableCategoryIds") as? List<*> } catch (_: Exception) { null })
                ?.filterIsInstance<String>() ?: emptyList()

            val type = FirestoreFieldParser.safeString(doc, "type", "discountType", fallback = "percentage")
            val value = FirestoreFieldParser.safeDouble(doc, "value", "percentage", fallback = 0.0)
            val discountVal = FirestoreFieldParser.safeDouble(doc, "discountValue", "value", fallback = value)
            val code = FirestoreFieldParser.safeString(doc, "code", "couponCode", fallback = "")
            val couponCode = FirestoreFieldParser.safeString(doc, "couponCode", "code", fallback = code)

            val startDate = FirestoreFieldParser.safeString(doc, "startDate", "validFrom").takeIf { it.isNotBlank() }
            val endDate = FirestoreFieldParser.safeString(doc, "endDate", "validUntil", "expiryDate").takeIf { it.isNotBlank() }
            val globalLimit = try { doc.getLong("globalUsageLimit")?.toInt() } catch (_: Exception) { null }
            val redemptionCount = FirestoreFieldParser.safeInt(doc, "redemptionCount", fallback = 0)

            return Promotion(
                id = doc.id,
                name = FirestoreFieldParser.safeString(doc, "name", "title", fallback = "Offer"),
                description = FirestoreFieldParser.safeString(doc, "description"),
                type = type,
                value = value,
                discountValue = discountVal,
                code = code,
                couponCode = couponCode,
                badgeText = FirestoreFieldParser.safeString(doc, "badgeText"),
                minOrderSubtotal = FirestoreFieldParser.safeDouble(doc, "minOrderSubtotal", "minOrderValue", fallback = 0.0),
                minOrderValue = FirestoreFieldParser.safeDouble(doc, "minOrderValue", "minOrderSubtotal", fallback = 0.0),
                maxDiscountAmount = FirestoreFieldParser.safeDouble(doc, "maxDiscountAmount", "maxDiscount", fallback = 0.0),
                placements = placements,
                applicableItemIds = applicableItemIds,
                applicableCategoryIds = applicableCategoryIds,
                status = status,
                startDate = startDate,
                endDate = endDate,
                globalUsageLimit = globalLimit,
                redemptionCount = redemptionCount
            )
        }
    }
}
