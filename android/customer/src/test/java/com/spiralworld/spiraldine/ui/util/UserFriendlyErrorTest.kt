package com.spiralworld.spiraldine.ui.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class UserFriendlyErrorTest {

    @Test
    fun masksRawFirebaseAndFirestorePermissions() {
        val msg = UserFriendlyError.from(
            RuntimeException("PERMISSION_DENIED: Missing or insufficient permissions on restaurants/t1/orders"),
            "Unable to load your order right now."
        )
        assertEquals("Unable to load your order right now.", msg)
        assertFalse(msg.contains("PERMISSION_DENIED"))
        assertFalse(msg.contains("restaurants/t1"))
    }

    @Test
    fun masksTechnicalExceptionsAndStackTraces() {
        val raw = "java.lang.NullPointerException: Attempt to invoke virtual method on null object\n\tat com.spiralworld.Test.run(Test.kt:12)"
        val msg = UserFriendlyError.sanitize(raw, "Something went wrong. Please try again.")
        assertEquals("Something went wrong. Please try again.", msg)
        assertTrue(UserFriendlyError.isTechnicalMessage(raw))
    }

    @Test
    fun masksCameraXAndSdkDiagnostics() {
        val msg = UserFriendlyError.sanitize(
            "androidx.camera.core.CameraUnavailableException: Camera 0 disabled by policy",
            "Unable to start camera scanner."
        )
        assertEquals("Unable to start camera scanner.", msg)
    }

    @Test
    fun mapsNetworkExceptionsToFriendlyConnectivityMessage() {
        val unknownHost = UserFriendlyError.from(UnknownHostException("Unable to resolve host firestore.googleapis.com"))
        val timeout = UserFriendlyError.from(SocketTimeoutException("connect timed out"))
        val io = UserFriendlyError.from(IOException("Connection reset by peer"))

        val expected = "Unable to connect right now. Please check your internet connection and try again."
        assertEquals(expected, unknownHost)
        assertEquals(expected, timeout)
        assertEquals(expected, io)
    }

    @Test
    fun preservesCleanHumanReadableValidationMessages() {
        val couponMsg = UserFriendlyError.from(
            IllegalStateException("Minimum order of ₹200 is required for SAVE20."),
            "Coupon not applicable."
        )
        assertEquals("Minimum order of ₹200 is required for SAVE20.", couponMsg)

        val passMsg = UserFriendlyError.from(
            IllegalArgumentException("Password must be at least 6 characters long."),
            "Invalid password."
        )
        assertEquals("Password must be at least 6 characters long.", passMsg)
    }

    @Test
    fun handlesNullAndBlankWithFallback() {
        assertEquals("Fallback message.", UserFriendlyError.from(null, "Fallback message."))
        assertEquals("Fallback message.", UserFriendlyError.sanitize("   ", "Fallback message."))
    }
}
