package io.github.aeroloc.xposed

import io.github.aeroloc.xposed.model.GoogleMapTilesClient
import io.github.aeroloc.xposed.model.GoogleRoadmapSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleMapTilesClientTest {
    @Test
    fun buildRoadmapTileUrl_usesSessionAndEscapesCredentials() {
        val session = GoogleRoadmapSession("session+/token", 1_900_000_000L)
        val url = GoogleMapTilesClient.buildRoadmapTileUrl("key+/value", session, 3, 4, 5)

        assertEquals(
            "https://tile.googleapis.com/v1/2dtiles/3/4/5?session=session%2B%2Ftoken&key=key%2B%2Fvalue",
            url
        )
    }

    @Test
    fun parseRoadmapSessionResponse_supportsEpochAndTileDimensions() {
        val session = GoogleMapTilesClient.parseRoadmapSessionResponse(
            """
            {"session":"abc123","expiry":"1900000000","tileWidth":512,"tileHeight":256}
            """.trimIndent()
        )

        assertEquals("abc123", session.token)
        assertEquals(1_900_000_000L, session.expiryEpochSeconds)
        assertEquals(512, session.tileWidth)
        assertEquals(256, session.tileHeight)
    }

    @Test
    fun parseRoadmapSessionResponse_supportsRfc3339Expiry() {
        val session = GoogleMapTilesClient.parseRoadmapSessionResponse(
            """{"session":"abc123","expiry":"2030-01-02T03:04:05Z"}"""
        )

        assertEquals(1_893_553_445L, session.expiryEpochSeconds)
    }

    @Test
    fun parseViewportResponse_keepsCopyrightAndValidRects() {
        val viewport = GoogleMapTilesClient.parseViewportResponse(
            """
            {
              "copyright":"Map data ©2026",
              "maxZoomRects":[
                {"maxZoom":19,"north":90,"south":-90,"east":180,"west":-180},
                {"maxZoom":14,"north":84.375,"south":-84.375,"east":180,"west":-180},
                {"maxZoom":12,"north":null,"south":0,"east":1,"west":0}
              ]
            }
            """.trimIndent()
        )

        assertEquals("Map data ©2026", viewport.copyright)
        assertEquals(2, viewport.maxZoomRects.size)
        assertEquals(19, viewport.maxZoomRects.first().maxZoom)
        assertEquals(-84.375, viewport.maxZoomRects[1].south, 0.0)
    }

    @Test
    fun instanceClient_returnsNullUntilSessionCreatedOrCleared() {
        val client = GoogleMapTilesClient()
        assertTrue(client.roadmapTileUrl(0, 0, 0) == null)
        client.clearSession()
        assertTrue(client.roadmapTileUrl(0, 0, 0) == null)
    }
}
