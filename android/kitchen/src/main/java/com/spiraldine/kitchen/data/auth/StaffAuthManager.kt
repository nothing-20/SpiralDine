package com.spiraldine.kitchen.data.auth

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.spiraldine.kitchen.data.repository.FirebaseConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await

open class StaffAuthManager(
    private val authProvider: () -> FirebaseAuth? = {
        try { FirebaseConfig.auth } catch (_: Exception) { null }
    }
) {
    private val auth: FirebaseAuth? by lazy { authProvider() }
    private val _currentUser = MutableStateFlow<FirebaseUser?>(try { auth?.currentUser } catch (_: Exception) { null })
    val currentUser: StateFlow<FirebaseUser?> = _currentUser.asStateFlow()

    private val authListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        _currentUser.value = firebaseAuth.currentUser
    }

    init {
        try {
            auth?.addAuthStateListener(authListener)
        } catch (_: Exception) {}
    }

    suspend fun signInWithEmail(email: String, pass: String): Result<FirebaseUser> {
        val activeAuth = auth ?: return Result.failure(IllegalStateException("Firebase Auth unavailable."))
        return try {
            val authResult = activeAuth.signInWithEmailAndPassword(email.trim(), pass).await()
            val user = authResult.user ?: throw IllegalStateException("Firebase returned null authenticated user.")
            _currentUser.value = user
            Result.success(user)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    open suspend fun getIdToken(forceRefresh: Boolean = false): String? {
        return try {
            auth?.currentUser?.getIdToken(forceRefresh)?.await()?.token
        } catch (_: Exception) {
            null
        }
    }

    fun signOut() {
        try {
            auth?.signOut()
        } catch (_: Exception) {}
        _currentUser.value = null
    }
}
