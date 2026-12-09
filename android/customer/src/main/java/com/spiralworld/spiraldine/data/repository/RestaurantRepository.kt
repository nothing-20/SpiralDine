package com.spiralworld.spiraldine.data.repository

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.spiralworld.spiraldine.data.model.BusinessHours
import com.spiralworld.spiraldine.data.model.Restaurant
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class RestaurantRepository(
    private val firestoreProvider: () -> FirebaseFirestore = { FirebaseConfig.firestore }
) {
    private val firestore: FirebaseFirestore
        get() = firestoreProvider()

    constructor(firestore: FirebaseFirestore) : this({ firestore })

    fun getRestaurants(): Flow<List<Restaurant>> = callbackFlow {
        // Query the publicly readable "tenants" collection directly, identical to website customer discovery
        val listener = firestore.collection("tenants")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }

                if (snapshot == null || snapshot.isEmpty) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }

                val list = snapshot.documents.mapNotNull { doc ->
                    mapDocumentToRestaurant(doc)
                }

                trySend(list)
            }

        awaitClose { listener.remove() }
    }

    fun getRestaurant(tenantId: String): Flow<Restaurant?> = callbackFlow {
        if (tenantId.isBlank()) {
            trySend(null)
            close()
            return@callbackFlow
        }

        // Query public tenants document first, with resilient fallback to restaurants document
        val listener = firestore.collection("tenants").document(tenantId)
            .addSnapshotListener { doc, _ ->
                if (doc != null && doc.exists()) {
                    val restaurant = mapDocumentToRestaurant(doc)
                    trySend(restaurant)
                } else {
                    firestore.collection("restaurants").document(tenantId).get()
                        .addOnSuccessListener { rDoc ->
                            if (rDoc.exists()) {
                                trySend(mapDocumentToRestaurant(rDoc))
                            } else {
                                trySend(null)
                            }
                        }
                        .addOnFailureListener {
                            trySend(null)
                        }
                }
            }

        awaitClose { listener.remove() }
    }

    suspend fun fetchRestaurant(tenantId: String): Restaurant? {
        if (tenantId.isBlank()) return null
        return try {
            val tenantDoc = firestore.collection("tenants").document(tenantId).get().await()
            if (tenantDoc.exists()) {
                mapDocumentToRestaurant(tenantDoc)
            } else {
                val restDoc = firestore.collection("restaurants").document(tenantId).get().await()
                if (restDoc.exists()) {
                    mapDocumentToRestaurant(restDoc)
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun mapDocumentToRestaurant(doc: DocumentSnapshot): Restaurant? {
        val data = doc.data ?: return null
        val isActive = doc.getBoolean("isActive") ?: (doc.getString("status") != "inactive")
        if (!isActive) return null

        val cuisinesRaw = doc.get("cuisines") as? List<*>
        val cuisinesList = cuisinesRaw?.filterIsInstance<String>()
            ?: doc.getString("cuisine")?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }
            ?: listOf("Multi-Cuisine")

        val addressMap = doc.get("address") as? Map<*, *>
        val locality = doc.getString("locality")
            ?: addressMap?.get("area") as? String
            ?: addressMap?.get("street") as? String
            ?: ""
        val city = doc.getString("city")
            ?: addressMap?.get("city") as? String
            ?: "Hyderabad"

        val fullAddress = doc.getString("fullAddress")
            ?: addressMap?.get("formatted") as? String
            ?: listOfNotNull(locality.ifBlank { null }, city).joinToString(", ")

        // Operating hours & timezone
        val bhMap = doc.get("businessHours") as? Map<*, *>
        val businessHours = if (bhMap != null) {
            val op = bhMap["openingTime"] as? String
            val cl = bhMap["closingTime"] as? String
            val wd = (bhMap["workingDays"] as? List<*>)?.filterIsInstance<String>() ?: emptyList()
            val hs = bhMap["holidaySettings"] as? String
            BusinessHours(op, cl, wd, hs)
        } else null

        val settingsMap = doc.get("settings") as? Map<*, *>
        val timezone = doc.getString("timezone") ?: settingsMap?.get("timezone") as? String

        // Coordinates
        val coordMap = doc.get("coordinates") as? Map<*, *>
        val lat = doc.getDouble("latitude")
            ?: doc.getDouble("lat")
            ?: (coordMap?.get("lat") as? Number)?.toDouble()
            ?: (coordMap?.get("latitude") as? Number)?.toDouble()

        val lon = doc.getDouble("longitude")
            ?: doc.getDouble("lng")
            ?: (coordMap?.get("lng") as? Number)?.toDouble()
            ?: (coordMap?.get("longitude") as? Number)?.toDouble()

        // Pure veg flag
        val isPureVeg = doc.getBoolean("isPureVeg")
            ?: doc.getBoolean("pureVeg")
            ?: (doc.get("dietary") as? Map<*, *>)?.get("isPureVeg") as? Boolean
            ?: cuisinesList.any { it.contains("pure veg", ignoreCase = true) }

        // Dynamic open status calculation
        val calculatedOpen = if (businessHours != null) {
            OperatingHoursEngine.isOpenNow(businessHours, timezone)
        } else {
            doc.getBoolean("isOpen")
        }

        return Restaurant(
            id = doc.id,
            name = doc.getString("name") ?: doc.getString("restaurantName") ?: "Restaurant",
            description = doc.getString("description") ?: "",
            address = fullAddress,
            locality = locality,
            city = city,
            cuisines = cuisinesList,
            rating = doc.getDouble("rating") ?: doc.getDouble("averageRating"), // null if unrated
            reviewCount = (doc.getLong("reviewCount") ?: doc.getLong("totalReviews") ?: 0).toInt(),
            imageUrl = doc.getString("imageUrl") ?: doc.getString("coverImage") ?: "",
            logoUrl = doc.getString("logoUrl") ?: doc.getString("logo") ?: "",
            isOpen = calculatedOpen,
            priceForTwo = (doc.getLong("priceForTwo") ?: doc.getLong("costForTwo"))?.toInt(),
            priceTier = doc.getString("priceTier") ?: doc.getString("priceRange"),
            isPureVeg = isPureVeg,
            businessHours = businessHours,
            timezone = timezone,
            latitude = lat,
            longitude = lon,
            googleMapsUrl = doc.getString("googleMapsUrl"),
            activeOffersCount = (doc.getLong("activeOffersCount") ?: doc.getLong("offersCount") ?: 0).toInt(),
            activeOfferBadge = doc.getString("activeOfferBadge") ?: doc.getString("offerBadge"),
            taxPercent = doc.getDouble("taxPercent")
                ?: doc.getDouble("taxRate")
                ?: (settingsMap?.get("taxRate") as? Number)?.toDouble()
                ?: (settingsMap?.get("taxPercent") as? Number)?.toDouble()
                ?: 5.0,
            serviceChargePercent = doc.getDouble("serviceChargePercent")
                ?: doc.getDouble("serviceFeeRate")
                ?: (settingsMap?.get("serviceChargePercent") as? Number)?.toDouble()
                ?: (settingsMap?.get("serviceFeeRate") as? Number)?.toDouble()
                ?: 5.0,
            phone = doc.getString("phone") ?: "",
            upiId = (doc.getString("upiId")
                ?: doc.getString("upiVpa")
                ?: doc.getString("merchantVpa")
                ?: (settingsMap?.get("upiId") as? String)
                ?: (settingsMap?.get("upiVpa") as? String)
                ?: "").trim(),
            isDemoFallback = false,
            supportsTableBooking = doc.getBoolean("supportsTableBooking") ?: true,
            bookingConfig = run {
                val bookingConfigMap = (settingsMap?.get("bookingConfig") as? Map<*, *>) ?: (doc.get("bookingConfig") as? Map<*, *>)
                val availableTimeSlotsRaw = (doc.get("availableTimeSlots") as? List<*>)
                    ?: (settingsMap?.get("availableTimeSlots") as? List<*>)
                    ?: (bookingConfigMap?.get("availableTimeSlots") as? List<*>)
                val availableSlots = availableTimeSlotsRaw?.filterIsInstance<String>()
                    ?: listOf("12:00 PM", "1:00 PM", "2:00 PM", "7:00 PM", "8:00 PM", "9:00 PM")
                
                val supportedZonesRaw = (doc.get("supportedSeatZones") as? List<*>)
                    ?: (bookingConfigMap?.get("supportedSeatZones") as? List<*>)
                val supportedZones = supportedZonesRaw?.filterIsInstance<String>() ?: emptyList()
                
                val maxG = (doc.getLong("maxGuests")
                    ?: (bookingConfigMap?.get("maxGuests") as? Number)?.toLong()
                    ?: 8L).toInt()
                
                val supportsSeatPref = doc.getBoolean("supportsSeatPreference")
                    ?: (bookingConfigMap?.get("supportsSeatPreference") as? Boolean)
                    ?: false

                com.spiralworld.spiraldine.data.model.BookingConfig(
                    supportsSeatPreference = supportsSeatPref,
                    supportedSeatZones = supportedZones,
                    availableTimeSlots = availableSlots,
                    maxGuests = maxG
                )
            },
            dinerPerks = com.spiralworld.spiraldine.data.model.DinerPerksHelper.resolveDinerPerks(data)
        )
    }
}
