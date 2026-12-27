package io.github.aeroloc.xposed

import android.location.LocationManager
import io.github.aeroloc.xposed.hook.BeaconDbWifi
import io.github.aeroloc.xposed.hook.GnssNmea
import io.github.aeroloc.xposed.hook.PixelCameraHooks
import io.github.aeroloc.xposed.hook.WifiLookupRateLimit
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BeaconDbWifiTest {
    @Test
    fun requestIncludesOnlyRecentDistinctWifiAccessPointsThatPermitLocationLookup() {
        val now = 90_000L
        val request = BeaconDbWifi.request(listOf(
            BeaconDbWifi.Observation("north", "10:20:30:40:50:60", -45, 80_000),
            BeaconDbWifi.Observation("north", "10:20:30:40:50:60", -55, 85_000),
            BeaconDbWifi.Observation("east", "10:20:30:40:AB:CD", -60, 70_000),
            BeaconDbWifi.Observation("opted_out_noMap", "10:20:30:40:50:61", -30, 80_000),
            BeaconDbWifi.Observation("", "10:20:30:40:50:62", -30, 80_000),
            BeaconDbWifi.Observation("old", "10:20:30:40:50:63", -30, 58_000),
            BeaconDbWifi.Observation("randomized", "12:20:30:40:50:64", -30, 80_000),
            BeaconDbWifi.Observation("future", "10:20:30:40:50:65", -30, 90_001)
        ), now)!!

        val body = JSONObject(request.body)
        assertFalse(body.getBoolean("considerIp"))
        assertFalse(body.getJSONObject("fallbacks").getBoolean("ipf"))
        val accessPoints = body.getJSONArray("wifiAccessPoints")
        assertEquals(2, request.accessPointCount)
        assertEquals(2, accessPoints.length())
        assertEquals("10:20:30:40:50:60", accessPoints.getJSONObject(0).getString("macAddress"))
        assertEquals(-45, accessPoints.getJSONObject(0).getInt("signalStrength"))
        assertEquals("10:20:30:40:ab:cd", accessPoints.getJSONObject(1).getString("macAddress"))
        assertEquals(setOf("macAddress", "signalStrength"), accessPoints.getJSONObject(0).keys().asSequence().toSet())
        assertEquals(70_000L, request.oldestObservationMs)
        assertTrue(BeaconDbWifi.isFresh(request.oldestObservationMs, 100_000))
        assertFalse(BeaconDbWifi.isFresh(request.oldestObservationMs, 100_001))
        assertNull(BeaconDbWifi.request(listOf(BeaconDbWifi.Observation("single", "10:20:30:40:50:60", -50, now)), now))
    }

    @Test
    fun requestIncludesMoreEligibleAccessPointsInDenseIndoorScans() {
        val now = 90_000L
        val observations = (1..30).map { index ->
            val bssid = "10:20:30:40:50:${index.toString(16).padStart(2, '0')}"
            BeaconDbWifi.Observation("AP $index", bssid, -30 - index, now)
        }
        val request = BeaconDbWifi.request(observations, now)!!
        val accessPoints = JSONObject(request.body).getJSONArray("wifiAccessPoints")
        assertEquals(24, request.accessPointCount)
        assertEquals(24, accessPoints.length())
        assertEquals("10:20:30:40:50:18", accessPoints.getJSONObject(23).getString("macAddress"))
    }

    @Test
    fun resultDistinguishesNoCoverageFromAnInaccurateOrInvalidFix() {
        val response = """{"location":{"lat":35.0,"lng":139.0},"accuracy":100}"""
        assertEquals(BeaconDbWifi.LookupResult.Located(BeaconDbWifi.Estimate(35.0, 139.0, 100f)), BeaconDbWifi.parseResult(200, response))
        assertEquals(BeaconDbWifi.LookupResult.AccuracyTooLow(100.01), BeaconDbWifi.parseResult(200, response.replace("100", "100.01")))
        assertEquals(BeaconDbWifi.LookupResult.InvalidResponse, BeaconDbWifi.parseResult(200, response.replace("100", "0")))
        assertEquals(BeaconDbWifi.LookupResult.InvalidResponse, BeaconDbWifi.parseResult(200, response.replace("139.0", "181.0")))
        assertEquals(BeaconDbWifi.LookupResult.DisallowedFallback, BeaconDbWifi.parseResult(200, response.dropLast(1) + ",\"fallback\":\"ipf\"}"))
        assertEquals(BeaconDbWifi.LookupResult.InvalidResponse, BeaconDbWifi.parseResult(200, "{}"))
        assertEquals(
            BeaconDbWifi.LookupResult.NoMatch,
            BeaconDbWifi.parseResult(404, """{"error":{"code":404,"errors":[{"reason":"notFound"}]}}""")
        )
        assertEquals(BeaconDbWifi.LookupResult.HttpFailure(404), BeaconDbWifi.parseResult(404, "not a BeaconDB error"))
        assertEquals(BeaconDbWifi.LookupResult.HttpFailure(503), BeaconDbWifi.parseResult(503, response))
    }

    @Test
    fun scanningAndLookupHaveIndependentThrottlesThatSurviveAHotReload() {
        val scan = WifiLookupRateLimit()
        val lookup = WifiLookupRateLimit()
        assertTrue(scan.take(42_000))
        assertFalse(scan.take(42_001))
        assertTrue(lookup.take(42_001))
        val reloadedLookup = WifiLookupRateLimit()
        reloadedLookup.restoreLastAttempt(lookup.lastAttempt())
        assertFalse(reloadedLookup.take(72_000))
        assertTrue(reloadedLookup.take(72_001))
    }

    @Test
    fun wifiCanImproveAnUncertainSatelliteFixOnlyWhenTheirEstimatesAgree() {
        assertTrue(PixelCameraHooks.preferWifi(satelliteAccuracy = 80f, wifiAccuracy = 40f, separationMeters = 60.0))
        assertFalse(PixelCameraHooks.preferWifi(satelliteAccuracy = 8f, wifiAccuracy = 40f, separationMeters = 20.0))
        assertFalse(PixelCameraHooks.preferWifi(satelliteAccuracy = 80f, wifiAccuracy = 75f, separationMeters = 10.0))
        assertFalse(PixelCameraHooks.preferWifi(satelliteAccuracy = 80f, wifiAccuracy = 40f, separationMeters = 121.0))
        assertFalse(PixelCameraHooks.preferWifi(satelliteAccuracy = null, wifiAccuracy = 40f, separationMeters = 10.0))
    }

    @Test
    fun metadataProcessingMethodPreservesGcamProviderValues() {
        assertEquals(LocationManager.GPS_PROVIDER, PixelCameraHooks.processingMethodFor(LocationManager.GPS_PROVIDER))
        assertEquals(LocationManager.NETWORK_PROVIDER, PixelCameraHooks.processingMethodFor(LocationManager.NETWORK_PROVIDER))
        assertEquals(LocationManager.GPS_PROVIDER, PixelCameraHooks.processingMethodFor(null))
    }

    @Test
    fun freshFrameworkGpsIsAcceptedWhenNmeaHasNotArrived() {
        val now = 5_000_000_000L
        assertTrue(PixelCameraHooks.isFreshFrameworkGps(
            provider = LocationManager.GPS_PROVIDER,
            isMock = false,
            hasAccuracy = true,
            accuracy = 12f,
            latitude = 37.0,
            longitude = -122.0,
            elapsedRealtimeNanos = now - 1_000_000_000L,
            nowNanos = now
        ))
        assertTrue(PixelCameraHooks.isFrameworkGpsProvider("gps_hardware"))
        assertFalse(PixelCameraHooks.isFrameworkGpsProvider(LocationManager.NETWORK_PROVIDER))
        assertFalse(PixelCameraHooks.isFreshFrameworkGps(
            provider = LocationManager.GPS_PROVIDER,
            isMock = true,
            hasAccuracy = true,
            accuracy = 12f,
            latitude = 37.0,
            longitude = -122.0,
            elapsedRealtimeNanos = now - 1_000_000_000L,
            nowNanos = now
        ))
    }

    @Test
    fun freshFrameworkNetworkAcceptsOnlyNonMockNetworkOrFusedLocations() {
        val now = 5_000_000_000L
        assertTrue(PixelCameraHooks.isFreshFrameworkNetwork(
            provider = LocationManager.NETWORK_PROVIDER,
            isMock = false,
            hasAccuracy = true,
            accuracy = 50f,
            latitude = 32.0,
            longitude = 118.0,
            elapsedRealtimeNanos = now - 1_000_000_000L,
            nowNanos = now
        ))
        assertTrue(PixelCameraHooks.isFreshFrameworkNetwork(
            provider = "fused",
            isMock = false,
            hasAccuracy = true,
            accuracy = 20f,
            latitude = 32.0,
            longitude = 118.0,
            elapsedRealtimeNanos = now - 1_000_000_000L,
            nowNanos = now
        ))
        assertFalse(PixelCameraHooks.isFreshFrameworkNetwork(
            provider = LocationManager.NETWORK_PROVIDER,
            isMock = true,
            hasAccuracy = true,
            accuracy = 50f,
            latitude = 32.0,
            longitude = 118.0,
            elapsedRealtimeNanos = now - 1_000_000_000L,
            nowNanos = now
        ))
    }

    @Test
    fun gpsRegistrationRestartsAfterProviderRecoveryAndStopsWhenProviderDisappears() {
        assertEquals(
            PixelCameraHooks.GpsRegistrationAction.START,
            PixelCameraHooks.gpsRegistrationAction(providerEnabled = true, gpsRegistered = false)
        )
        assertEquals(
            PixelCameraHooks.GpsRegistrationAction.STOP,
            PixelCameraHooks.gpsRegistrationAction(providerEnabled = false, gpsRegistered = true)
        )
        assertEquals(
            PixelCameraHooks.GpsRegistrationAction.NONE,
            PixelCameraHooks.gpsRegistrationAction(providerEnabled = true, gpsRegistered = true)
        )
        assertEquals(
            PixelCameraHooks.GpsRegistrationAction.NONE,
            PixelCameraHooks.gpsRegistrationAction(providerEnabled = false, gpsRegistered = false)
        )
    }

    @Test
    fun receiverReportsHorizontalUncertaintyForTheSameFixTime() {
        val gps = GnssNmea.parseFix("\$GNGGA,182141.000,4404.14,N,12118.86,W,1")!!
        val accuracy = GnssNmea.parseHorizontalAccuracy("\$GNGST,182141.00,15.5,15.3,7.2,21.8,30,40,0.8")!!
        assertEquals(gps.utcSecond, accuracy.utcSecond)
        assertEquals(50f, accuracy.meters)
        assertNull(GnssNmea.parseHorizontalAccuracy("\$GNGST,182141.00,15.5,15.3,7.2,21.8,-30,40,0.8"))
    }
}
