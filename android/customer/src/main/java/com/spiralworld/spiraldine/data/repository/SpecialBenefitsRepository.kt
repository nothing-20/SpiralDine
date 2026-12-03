package com.spiralworld.spiraldine.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class SpecialBenefitEligibility(
    val eligible: Boolean = false,
    val discountPercentage: Double = 0.0,
    val title: String? = null,
    val benefitId: String? = null,
    val reason: String? = null
)

/**
 * Evaluates active Special Membership Benefits in Firestore (`specialBenefits` collection)
 * with zero-trust phone/email/uid matching matching the web clientSpecialBenefitsService.
 */
class SpecialBenefitsRepository(
    private val firestoreProvider: () -> FirebaseFirestore = { FirebaseConfig.firestore }
) {
    private val firestore: FirebaseFirestore
        get() = firestoreProvider()

    constructor(firestore: FirebaseFirestore) : this({ firestore })

    suspend fun checkEligibility(
        uid: String?,
        email: String?,
        phone: String?,
        tenantId: String
    ): SpecialBenefitEligibility {
        if (uid.isNullOrBlank() && email.isNullOrBlank() && phone.isNullOrBlank()) {
            return SpecialBenefitEligibility(eligible = false, reason = "Guest diner session.")
        }

        val normEmail = email?.trim()?.lowercase(Locale.US).orEmpty()
        val normPhone = normalizePhone(phone)
        val nowMs = System.currentTimeMillis()

        return try {
            val snap = firestore.collection("specialBenefits")
                .whereEqualTo("status", "active")
                .get()
                .await()

            if (snap.isEmpty) {
                return SpecialBenefitEligibility(eligible = false, reason = "No active benefit plans.")
            }

            var matchedDoc: com.google.firebase.firestore.DocumentSnapshot? = null
            for (doc in snap.documents) {
                val memberUid = doc.getString("memberUid").orEmpty()
                if (!uid.isNullOrBlank() && memberUid == uid) {
                    matchedDoc = doc
                    break
                }

                val bPhone = normalizePhone(doc.getString("memberPhone"))
                if (normPhone.isNotBlank() && bPhone.isNotBlank()) {
                    val bCore = bPhone.removePrefix("+91")
                    val uCore = normPhone.removePrefix("+91")
                    if (bPhone == normPhone || bCore == uCore || bPhone.endsWith(normPhone)) {
                        matchedDoc = doc
                        break
                    }
                }

                val bEmail = doc.getString("memberEmail")?.trim()?.lowercase(Locale.US).orEmpty()
                if (normEmail.isNotBlank() && bEmail.isNotBlank() && bEmail == normEmail) {
                    matchedDoc = doc
                    break
                }
            }

            if (matchedDoc == null) {
                return SpecialBenefitEligibility(eligible = false, reason = "No matching membership benefit.")
            }

            // Date window checks
            val startStr = matchedDoc.getString("startDate")
            if (!startStr.isNullOrBlank()) {
                val startMs = parseIsoDate(startStr)
                if (startMs != null && nowMs < startMs) {
                    return SpecialBenefitEligibility(eligible = false, reason = "Benefit not yet active.")
                }
            }

            val expiryStr = matchedDoc.getString("expiryDate")
            if (!expiryStr.isNullOrBlank()) {
                val expiryMs = parseIsoDate(expiryStr)
                if (expiryMs != null && nowMs > expiryMs) {
                    return SpecialBenefitEligibility(eligible = false, reason = "Membership benefit expired.")
                }
            }

            // Restaurant scope check
            val scope = matchedDoc.getString("scope") ?: "all_restaurants"
            if (scope == "selected_restaurants" && tenantId.isNotBlank()) {
                val applicable = (matchedDoc.get("applicableTenantIds") as? List<*>)
                    ?.filterIsInstance<String>() ?: emptyList()
                if (!applicable.contains(tenantId)) {
                    return SpecialBenefitEligibility(eligible = false, reason = "Not applicable at this restaurant.")
                }
            }

            // Usage cap check
            val maxUsage = matchedDoc.getLong("maxUsageTotal")?.toInt()
            val redemptionCount = matchedDoc.getLong("redemptionCount")?.toInt() ?: 0
            if (maxUsage != null && maxUsage > 0 && redemptionCount >= maxUsage) {
                return SpecialBenefitEligibility(eligible = false, reason = "Membership usage limit reached.")
            }

            val pct = FirestoreFieldParser.safeDouble(matchedDoc, "discountPercentage", "discountPercent", "percentage")
            if (pct <= 0.0) {
                return SpecialBenefitEligibility(eligible = false, reason = "No discount configured.")
            }

            val label = matchedDoc.getString("title")
                ?: matchedDoc.getString("tierName")
                ?: matchedDoc.getString("benefitName")
                ?: "Member Benefit (${pct.toInt()}% OFF)"

            SpecialBenefitEligibility(
                eligible = true,
                discountPercentage = pct,
                title = label,
                benefitId = matchedDoc.id
            )
        } catch (_: Exception) {
            SpecialBenefitEligibility(eligible = false, reason = "Unable to check member benefits.")
        }
    }

    companion object {
        fun normalizePhone(phone: String?): String {
            if (phone.isNullOrBlank()) return ""
            val digits = phone.replace("[\\s\\-()]".toRegex(), "").trim()
            if (digits.isBlank()) return ""
            return when {
                digits.startsWith("+") -> digits
                digits.startsWith("0") && digits.length == 11 -> "+91${digits.substring(1)}"
                digits.length == 10 -> "+91$digits"
                else -> "+$digits"
            }
        }

        private fun parseIsoDate(isoStr: String): Long? {
            val formats = listOf(
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd"
            )
            for (pattern in formats) {
                try {
                    val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }
                    val date = sdf.parse(isoStr)
                    if (date != null) return date.time
                } catch (_: Exception) {}
            }
            return null
        }
    }
}
