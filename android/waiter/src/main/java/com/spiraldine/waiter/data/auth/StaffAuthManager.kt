package com.spiraldine.waiter.data.auth

import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.spiraldine.waiter.data.config.FirebaseConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Handles Firebase Authentication for restaurant floor staff.
 */
class StaffAuthManager(
    private val authProvider: () -> FirebaseAuth = { FirebaseConfig.auth }
) {
    val currentUser: FirebaseUser?
        get() = try {
            authProvider().currentUser
        } catch (_: Exception) {
            null
        }

    val currentUid: String?
        get() = currentUser?.uid

    suspend fun loginWithEmail(email: String, password: String): Result<FirebaseUser> = withContext(Dispatchers.IO) {
        val cleanEmail = email.trim()
        val cleanPassword = password.trim()

        if (cleanEmail.isBlank() || cleanPassword.isBlank()) {
            return@withContext Result.failure(
                IllegalArgumentException("Email and password must not be empty.")
            )
        }

        try {
            val auth = authProvider()
            val result = Tasks.await(auth.signInWithEmailAndPassword(cleanEmail, cleanPassword))
            val user = result.user ?: throw IllegalStateException("Firebase returned null user upon login.")
            Result.success(user)
        } catch (e: Throwable) {
            Result.failure(if (e is Exception) e else RuntimeException(e))
        }
    }

    suspend fun getIdToken(forceRefresh: Boolean = false): Result<String> = withContext(Dispatchers.IO) {
        val user = currentUser ?: return@withContext Result.failure(
            IllegalStateException("No authenticated user found.")
        )

        try {
            val tokenResult = Tasks.await(user.getIdToken(forceRefresh))
            val token = tokenResult.token ?: throw IllegalStateException("ID token was null.")
            Result.success(token)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun signOut() {
        try {
            authProvider().signOut()
        } catch (_: Exception) {}
    }
}
