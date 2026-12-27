package io.github.aeroloc.xposed

import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Status
import com.google.android.gms.maps.model.LatLng
import com.google.android.libraries.places.api.model.Place
import io.github.aeroloc.xposed.model.PlaceSearchResult
import io.github.aeroloc.xposed.model.PlaceSearcher
import io.github.aeroloc.xposed.model.SearchProvider
import io.github.aeroloc.xposed.model.SearchSource
import io.github.aeroloc.xposed.model.TileProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaceSearcherGoogleTest {

    @Test
    fun googleSource_prefersGoogleTileAndKey() {
        assertEquals(
            SearchSource.GOOGLE,
            PlaceSearcher.resolveSource(
                tileProvider = TileProvider.GOOGLE_ROADMAP,
                defaultProvider = SearchProvider.TENCENT,
                amapKey = "",
                tencentKey = "tencent-key",
                googlePlacesKey = "google-key"
            )
        )
        assertEquals(
            SearchSource.GOOGLE,
            PlaceSearcher.resolveSource(
                tileProvider = TileProvider.AMAP_STANDARD,
                defaultProvider = SearchProvider.GOOGLE,
                amapKey = "",
                tencentKey = "",
                googlePlacesKey = "google-key"
            )
        )
    }

    @Test
    fun googleMissingKey_isActionable() {
        val message = PlaceSearcher.missingKeyMessage(
            SearchSource.GOOGLE,
            amapKey = "",
            tencentKey = "",
            googlePlacesKey = ""
        )
        assertTrue(message.orEmpty().contains("Google Places"))
    }

    @Test
    fun googlePlaceMapping_usesWgs84DirectlyAndKeepsAttribution() {
        val place = Place.builder()
            .setDisplayName("Googleplex")
            .setFormattedAddress("1600 Amphitheatre Parkway")
            .setLocation(LatLng(37.4220001, -122.0840575))
            .setAttributions(listOf("© Google"))
            .build()

        val result = PlaceSearcher.mapGooglePlaces(listOf(place))
        assertTrue(result is PlaceSearchResult.Success)
        val item = (result as PlaceSearchResult.Success).items.single()
        assertEquals(37.4220001, item.lat, 1e-12)
        assertEquals(-122.0840575, item.lng, 1e-12)
        assertEquals(listOf("© Google"), item.attributions)
        assertTrue(item.displayName.contains("Googleplex"))
        assertTrue(item.displayName.contains("1600 Amphitheatre Parkway"))
    }

    @Test
    fun googlePlaceMapping_skipsPlacesWithoutValidLocation() {
        val missingLocation = Place.builder().setDisplayName("No coordinates").build()

        val result = PlaceSearcher.mapGooglePlaces(listOf(missingLocation))
        assertEquals(emptyList<Any>(), (result as PlaceSearchResult.Success).items)
    }

    @Test
    fun googleErrors_mapKeyQuotaAndConfigurationStatuses() {
        val invalidKey = PlaceSearcher.googleErrorMessage(ApiException(Status(9011)))
        val quota = PlaceSearcher.googleErrorMessage(ApiException(Status(9010)))
        val invalidRequest = PlaceSearcher.googleErrorMessage(ApiException(Status(9012)))
        assertTrue(invalidKey.contains("Key"))
        assertTrue(quota.contains("配额"))
        assertTrue(invalidRequest.contains("参数"))
    }

    @Test
    fun googleRequestBuilder_acceptsWgs84Bias() {
        val request = PlaceSearcher.buildGoogleTextSearchRequest("coffee", 37.42, -122.08)
        assertEquals("coffee", request.textQuery)
        assertEquals(6, request.maxResultCount)
        assertEquals(3, request.placeFields.size)
    }
}
