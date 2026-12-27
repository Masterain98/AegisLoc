package io.github.aeroloc.xposed

import io.github.aeroloc.xposed.model.MapProjection
import io.github.aeroloc.xposed.model.TileProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleMapProjectionTest {
    @Test
    fun roadmapUsesWgs84ProjectionAndProviderBounds() {
        val provider = TileProvider.GOOGLE_ROADMAP
        val world = MapProjection.wgs84ToWorldCss(39.9042, 116.4074, 12.0, provider)
        val roundTrip = MapProjection.worldCssToWgs84(world.x, world.y, 12.0, provider)

        assertEquals(39.9042, roundTrip.lat, 1e-7)
        assertEquals(116.4074, roundTrip.lng, 1e-7)
        assertEquals(0, MapProjection.minZoom(provider))
        assertEquals(22, MapProjection.maxZoom(provider))
    }

    @Test
    fun roadmapUrlRequiresSessionClientAndAttributionIsProviderSpecific() {
        val provider = TileProvider.GOOGLE_ROADMAP

        assertNull(MapProjection.buildTileUrl(provider, 12, 3374, 1545))
        assertTrue(MapProjection.attributionFor(provider).contains("Google"))
    }
}
