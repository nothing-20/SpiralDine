package com.spiralworld.spiraldine

import com.spiralworld.spiraldine.data.model.DinerPerksConfig
import com.spiralworld.spiraldine.data.model.DinerPerksHelper
import com.spiralworld.spiraldine.ui.screens.PlayZoneUrlBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayZoneIntegrationTest {

    @Test
    fun resolveDinerPerks_handlesNestedAndFlatFields() {
        val doc = mapOf<String, Any?>(
            "dinerPerks" to mapOf(
                "wifiEnabled" to true,
                "wifiSsid" to "Paradise_Guest",
                "wifiPassword" to "biryani123",
                "wifiSecurity" to "WPA",
                "instagramHandle" to "@paradise.hyd",
                "playZoneEnabled" to true,
                "enabledGames" to listOf("tic-tac-toe", "food-quiz", "unknown-game")
            )
        )
        val resolved = DinerPerksHelper.resolveDinerPerks(doc)
        assertTrue(resolved.showWifi)
        assertEquals("Paradise_Guest", resolved.wifiSsid)
        assertEquals("biryani123", resolved.wifiPassword)
        assertEquals("WPA", resolved.wifiSecurity)
        assertTrue(resolved.showInstagram)
        assertEquals("@paradise.hyd", resolved.instagramHandle)
        assertEquals("https://www.instagram.com/paradise.hyd/", resolved.instagramUrl)
        assertEquals(listOf("tic-tac-toe", "food-quiz"), resolved.enabledGames)
    }

    @Test
    fun normalizeInstagramInput_rejectsNonInstagramOrUnsafeScheme() {
        val (h1, u1) = DinerPerksHelper.normalizeInstagramInput("javascript:alert(1)")
        val (h2, u2) = DinerPerksHelper.normalizeInstagramInput("https://evil.example.com/user")
        assertEquals("", h1)
        assertEquals("", u1)
        assertEquals("", h2)
        assertEquals("", u2)

        val (h3, u3) = DinerPerksHelper.normalizeInstagramInput("https://instagram.com/spiral_dine/?hl=en")
        assertEquals("@spiral_dine", h3)
        assertEquals("https://www.instagram.com/spiral_dine/", u3)
    }

    @Test
    fun buildWifiQrPayload_escapesSpecialCharactersAndSupportsOpenWifi() {
        val wpa = DinerPerksHelper.buildWifiQrPayload("My;Cafe:WiFi", "p@ss,word\"1", "WPA")
        assertEquals("WIFI:T:WPA;S:My\\;Cafe\\:WiFi;P:p@ss\\,word\\\"1;;", wpa)

        val open = DinerPerksHelper.buildWifiQrPayload("OpenHall", "", "nopass")
        assertEquals("WIFI:T:nopass;S:OpenHall;;", open)
    }

    @Test
    fun playZoneUrlBuilder_buildsExpectedEmbedUrlAndValidatesHosts() {
        val url = PlayZoneUrlBuilder.buildEmbedUrl(
            tenantId = "res-821720",
            tableNumber = "4",
            roomCode = "ab12",
            activeOrderStatus = "preparing"
        )
        assertEquals(
            "https://dine.spiralworld.in/customer/restaurant/res-821720/play-zone?embed=1&table=4&room=AB12&orderStatus=PREPARING",
            url
        )

        assertTrue(PlayZoneUrlBuilder.isTrustedPlayZoneHost("https://dine.spiralworld.in/customer/restaurant/x/play-zone"))
        assertTrue(PlayZoneUrlBuilder.isTrustedPlayZoneHost("https://spiral-dine.vercel.app/customer/restaurant/x/play-zone"))
        assertFalse(PlayZoneUrlBuilder.isTrustedPlayZoneHost("https://www.instagram.com/spiraldine/"))
        assertFalse(PlayZoneUrlBuilder.isTrustedPlayZoneHost("javascript:alert(1)"))
    }

    @Test
    fun resolveDinerPerks_nullInputFallsBackSafely() {
        val defaults = DinerPerksHelper.resolveDinerPerks(null)
        assertFalse(defaults.showWifi)
        assertFalse(defaults.showInstagram)
        assertTrue(defaults.playZoneEnabled)
        assertEquals(DinerPerksConfig.DEFAULT_GAMES, defaults.enabledGames)
    }
}
