package com.spiralworld.spiraldine.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class SpecialBenefitEligibility(
    val eligible: Boolean = false,
    val discountPercentage: Double = 0.0,
    val title: String? = null,
    val benefitId: String? = null,
    val reason: String? = null
)

/**
 * Evaluates active Special Membership Benefits strictly via the trusted SpiralDine server API
 * (`/api/special-benefits/eligibility`), preventing client-side collection scans or self-binding.
 */
class SpecialBenefitsRepository(
    @Suppress("UNUSED_PARAMETER")
    private val firestoreProvider: () -> FirebaseFirestore = { FirebaseConfig.firestore },
    private val apiBaseUrl: String = "https://dine.spiralworld.in"
) {
    constructor(firestore: FirebaseFirestore) : this({ firestore })

    suspend fun checkEligibility(
        uid: String?,
        email: String?,
        phone: String?,
        tenantId: String,
        subtotal: Double = 0.0
    ): SpecialBenefitEligibility = withContext(Dispatchers.IO) {
        if (uid.isNullOrBlank() && email.isNullOrBlank() && phone.isNullOrBlank()) {
            return@withContext SpecialBenefitEligibility(eligible = false, reason = "Guest diner session.")
        }

        val currentUser = try {
            FirebaseAuth.getInstance().currentUser
        } catch (_: Exception) {
            null
        }
        if (currentUser == null || currentUser.isAnonymous) {
            return@withContext SpecialBenefitEligibility(
                eligible = false,
                reason = "Sign in with a verified account to apply membership benefits."
            )
        }

        val idToken = try {
            currentUser.getIdToken(false).await()?.token
        } catch (_: Exception) {
            null
        }
        if (idToken.isNullOrBlank()) {
            return@withContext SpecialBenefitEligibility(
                eligible = false,
                reason = "Authentication required to check membership benefits."
            )
        }

        var conn: HttpURLConnection? = null
        try {
            val url = URL("$apiBaseUrl/api/special-benefits/eligibility")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $idToken")
                connectTimeout = 10000
                readTimeout = 10000
                doOutput = true
            }

            val payload = JSONObject().apply {
                put("tenantId", tenantId.trim())
                put("subtotal", subtotal)
            }

            OutputStreamWriter(conn.outputStream).use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let { s -> BufferedReader(InputStreamReader(s)).use { it.readText() } } ?: "{}"
            val json = try {
                JSONObject(body)
            } catch (_: Exception) {
                JSONObject()
            }

            if (status !in 200..299) {
                val errReason = json.optString("error").takeIf { it.isNotBlank() }
                    ?: "Eligibility check failed (HTTP $status)."
                return@withContext SpecialBenefitEligibility(eligible = false, reason = errReason)
            }

            val eligible = json.optBoolean("eligible", false)
            if (!eligible) {
                return@withContext SpecialBenefitEligibility(
                    eligible = false,
                    reason = json.optString("reason").takeIf { it.isNotBlank() }
                        ?: "No matching membership benefit."
                )
            }

            val pct = json.optDouble("discountPercentage", 0.0)
            val label = json.optString("label").takeIf { it.isNotBlank() }
                ?: "Member Benefit (${pct.toInt()}% OFF)"
            val benefitId = json.optString("benefitId").takeIf { it.isNotBlank() }

            SpecialBenefitEligibility(
                eligible = true,
                discountPercentage = pct,
                title = label,
                benefitId = benefitId
            )
        } catch (_: Exception) {
            SpecialBenefitEligibility(eligible = false, reason = "Unable to check member benefits.")
        } finally {
            conn?.disconnect()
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
    }
}
