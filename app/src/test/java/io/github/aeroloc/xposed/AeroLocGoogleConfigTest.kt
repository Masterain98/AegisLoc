package io.github.aeroloc.xposed

import io.github.aeroloc.xposed.model.SearchProvider
import io.github.aeroloc.xposed.model.TileProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AeroLocGoogleConfigTest {
    @Test
    fun googleTileProviderUsesWgs84AndMigratesAliases() {
        assertFalse(TileProvider.GOOGLE_ROADMAP.usesGcj02)
        assertEquals(TileProvider.GOOGLE_ROADMAP, TileProvider.fromPersistedId("google"))
        assertEquals(TileProvider.GOOGLE_ROADMAP, TileProvider.fromPersistedId("google_maps"))
        assertEquals(TileProvider.GOOGLE_ROADMAP, TileProvider.fromPersistedId("GOOGLE_ROADMAP"))
    }

    @Test
    fun googleSearchProviderMigratesAliases() {
        assertFalse(SearchProvider.GOOGLE.gcj02)
        assertEquals(SearchProvider.GOOGLE, SearchProvider.fromPersistedValue("google"))
        assertEquals(SearchProvider.GOOGLE, SearchProvider.fromPersistedValue("google_places"))
    }
}
