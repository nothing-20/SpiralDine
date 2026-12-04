package com.spiralworld.spiraldine.ui.util

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Translates technical exceptions (Firebase Auth/Firestore, network failures, HTTP/SDK strings,
 * and runtime errors) into clear, polite customer-facing messages so stack traces and raw
 * diagnostic strings are never shown directly to diners.
 */
object UserFriendlyError {

    private val networkKeywords = listOf(
        "network error",
        "network connection unavailable",
        "unable to resolve host",
        "failed to connect",
        "connection refused",
        "connection reset",
        "sockettimeout",
        "timeout",
        "timed out",
        "no address associated",
        "offline",
        "econnrefused",
        "enotfound"
    )

    private val technicalIndicators = listOf(
        "firebase",
        "firestore",
        "permission_denied",
        "permission-denied",
        "missing or insufficient permissions",
        "exception",
        "nullpointer",
        "illegalstate",
        "illegalargument",
        "indexoutofbounds",
        "classcast",
        "kotlin.",
        "java.",
        "kotlinx.",
        "androidx.",
        "camerax",
        "setdoc",
        "invalid data",
        "http 4",
        "http 5",
        "server returned",
        "bearer ",
        "id token",
        "token expired",
        "password",
        "secret",
        "stack",
        "error:"
    )

    fun from(
        throwable: Throwable?,
        fallback: String = "Something went wrong. Please try again."
    ): String {
        if (throwable == null) return fallback

        return when (throwable) {
            is FirebaseAuthRecentLoginRequiredException ->
                "For your security, please sign in again before completing this action."
            is FirebaseAuthUserCollisionException ->
                "This email address is already registered to an existing account. Please sign in instead."
            is FirebaseAuthWeakPasswordException ->
                "Password is too weak. Please use at least 6 characters."
            is FirebaseAuthInvalidCredentialsException ->
                "Invalid email format or incorrect password."
            is FirebaseAuthInvalidUserException ->
                "No account found with this email. Please sign up first."
            is FirebaseAuthException ->
                mapAuthCode(throwable.errorCode, throwable.message, fallback)
            is FirebaseNetworkException,
            is UnknownHostException,
            is ConnectException,
            is SocketTimeoutException,
            is IOException ->
                "Unable to connect right now. Please check your internet connection and try again."
            is FirebaseFirestoreException -> when (throwable.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    "This action is not available right now. Please try again or contact restaurant staff."
                FirebaseFirestoreException.Code.UNAVAILABLE,
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                    "Unable to connect right now. Please check your internet connection and try again."
                FirebaseFirestoreException.Code.NOT_FOUND ->
                    "The requested record could not be found. It may have been updated."
                FirebaseFirestoreException.Code.ABORTED ->
                    "Could not complete right now. Please try again."
                else -> sanitize(throwable.message, fallback)
            }
            else -> sanitize(throwable.message, fallback)
        }
    }

    fun sanitize(
        rawMessage: String?,
        fallback: String = "Something went wrong. Please try again."
    ): String {
        val trimmed = rawMessage?.trim().orEmpty()
        if (trimmed.isBlank()) return fallback

        val lower = trimmed.lowercase()

        if (networkKeywords.any { lower.contains(it) }) {
            return "Unable to connect right now. Please check your internet connection and try again."
        }

        if (lower.contains("too many") || lower.contains("too_many_attempts")) {
            return "Too many attempts right now. Please wait a moment and try again."
        }

        if (lower.contains("recent login") || lower.contains("requires-recent-login")) {
            return "For your security, please sign in again before completing this action."
        }

        if (isTechnicalMessage(trimmed)) {
            return fallback
        }

        return trimmed
    }

    fun isTechnicalMessage(message: String): Boolean {
        val trimmed = message.trim()
        if (trimmed.isBlank()) return true
        if (trimmed.length > 180) return true
        if (trimmed.contains('\n') || trimmed.startsWith("{") || trimmed.startsWith("[")) return true

        val lower = trimmed.lowercase()
        // Allow clear user-facing validation phrases about passwords
        if (lower.startsWith("password must") || lower.startsWith("password is too weak")) {
            return false
        }
        return technicalIndicators.any { lower.contains(it) }
    }

    private fun mapAuthCode(code: String?, rawMessage: String?, fallback: String): String {
        return when (code?.uppercase()) {
            "ERROR_INVALID_CREDENTIAL",
            "ERROR_WRONG_PASSWORD" ->
                "Incorrect email or password. Please check your details and try again."
            "ERROR_USER_NOT_FOUND" ->
                "No account found with this email. Please sign up first."
            "ERROR_EMAIL_ALREADY_IN_USE" ->
                "An account with this email already exists. Please sign in instead."
            "ERROR_WEAK_PASSWORD" ->
                "Password is too weak. Please use at least 6 characters."
            "ERROR_INVALID_EMAIL" ->
                "Please enter a valid email address."
            "ERROR_TOO_MANY_REQUESTS" ->
                "Too many attempts right now. Please wait a moment and try again."
            "ERROR_REQUIRES_RECENT_LOGIN" ->
                "For your security, please sign in again before completing this action."
            "ERROR_USER_DISABLED" ->
                "This account is currently unavailable. Please contact support."
            "ERROR_NETWORK_REQUEST_FAILED" ->
                "Unable to connect right now. Please check your internet connection and try again."
            else -> sanitize(rawMessage, fallback)
        }
    }
}
