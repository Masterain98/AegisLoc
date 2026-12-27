package io.github.aeroloc.xposed.model

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.time.format.DateTimeParseException

/** A short-lived session returned by the Google Map Tiles API for roadmap tiles. */
data class GoogleRoadmapSession(
    val token: String,
    val expiryEpochSeconds: Long,
    val tileWidth: Int = 256,
    val tileHeight: Int = 256
)

/** A rectangle and the highest zoom level for which imagery is available in it. */
data class GoogleViewportRect(
    val maxZoom: Int,
    val north: Double,
    val south: Double,
    val east: Double,
    val west: Double
)

typealias GoogleViewportMaxZoomRect = GoogleViewportRect
typealias GoogleMaxZoomRect = GoogleViewportRect

/** Dynamic attribution and imagery limits returned for a map viewport. */
data class GoogleViewportInfo(
    val copyright: String,
    val maxZoomRects: List<GoogleViewportRect>
)

/** HTTP client for Google Maps Platform 2D Roadmap tiles and viewport metadata. */
class GoogleMapTilesClient {
    private var configuredApiKey = ""
    private var session: GoogleRoadmapSession? = null

    /** Clears the in-memory token and its associated key. */
    fun clearSession() {
        configuredApiKey = ""
        session = null
    }

    /** Creates and remembers a roadmap session for this renderer instance. */
    suspend fun createSession(
        apiKey: String,
        language: String = "zh-CN",
        region: String = "CN"
    ): Result<GoogleRoadmapSession> {
        val result = createRoadmapSession(apiKey, language, region)
        if (result.isSuccess) {
            configuredApiKey = apiKey.trim()
            session = result.getOrNull()
        }
        return result
    }

    /** Returns a URL for a remembered session, or null until createSession succeeds. */
    fun roadmapTileUrl(z: Int, x: Int, y: Int): String? {
        val key = configuredApiKey
        val current = session
        if (key.isBlank() || current == null) return null
        return runCatching { buildRoadmapTileUrl(key, current, z, x, y) }.getOrNull()
    }

    /** Fetches dynamic attribution for the currently remembered renderer session. */
    suspend fun fetchViewport(
        zoom: Int,
        north: Double,
        south: Double,
        east: Double,
        west: Double
    ): Result<GoogleViewportInfo> {
        val key = configuredApiKey
        val current = session
        if (key.isBlank() || current == null) {
            return Result.failure(GoogleMapTilesException(0, "Google Map Tiles session is not ready"))
        }
        return Companion.fetchViewport(key, current, zoom, north, south, east, west)
    }

    companion object {
        private const val API_ROOT = "https://tile.googleapis.com/v1"
        private const val CREATE_SESSION_PATH = "$API_ROOT/createSession"
        // Google currently serves viewport metadata from the legacy tile/v1 path.
        private const val VIEWPORT_PATH = "https://tile.googleapis.com/tile/v1/viewport"
        private const val TILE_PATH = "$API_ROOT/2dtiles"
        private const val CONNECT_TIMEOUT_MS = 8_000
        private const val READ_TIMEOUT_MS = 8_000

        /** Creates a roadmap session token for the requested language and region. */
        suspend fun createRoadmapSession(
            apiKey: String,
            language: String = "zh-CN",
            region: String = "CN"
        ): Result<GoogleRoadmapSession> = withContext(Dispatchers.IO) {
            try {
                val key = requireApiKey(apiKey)
                val safeLanguage = requireNonBlank(language, "language")
                val safeRegion = requireNonBlank(region, "region")
                val endpoint = "$CREATE_SESSION_PATH?key=${encode(key)}"
                val request = JSONObject()
                    .put("mapType", "roadmap")
                    .put("language", safeLanguage)
                    .put("region", safeRegion)
                    .toString()
                Result.success(parseRoadmapSessionResponse(requestJson(endpoint, "POST", request)))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                Result.failure(error)
            }
        }

        /** Builds the URL for one session-scoped Roadmap tile. */
        fun buildRoadmapTileUrl(
            apiKey: String,
            session: GoogleRoadmapSession,
            z: Int,
            x: Int,
            y: Int
        ): String {
            val key = requireApiKey(apiKey)
            require(session.token.isNotBlank()) { "Google Map Tiles session token must not be blank" }
            require(z >= 0) { "Tile zoom must be non-negative" }
            require(x >= 0) { "Tile x must be non-negative" }
            require(y >= 0) { "Tile y must be non-negative" }
            require(z <= 30) { "Tile zoom is too large" }
            val worldTiles = 1L shl z
            require(x.toLong() < worldTiles) { "Tile x is outside the zoom range" }
            require(y.toLong() < worldTiles) { "Tile y is outside the zoom range" }
            return "$TILE_PATH/$z/$x/$y?session=${encode(session.token)}&key=${encode(key)}"
        }

        /** Retrieves attribution and per-area maximum zoom levels for a viewport. */
        suspend fun fetchViewport(
            apiKey: String,
            session: GoogleRoadmapSession,
            zoom: Int,
            north: Double,
            south: Double,
            east: Double,
            west: Double
        ): Result<GoogleViewportInfo> = withContext(Dispatchers.IO) {
            try {
                val key = requireApiKey(apiKey)
                require(session.token.isNotBlank()) { "Google Map Tiles session token must not be blank" }
                require(zoom >= 0) { "Viewport zoom must be non-negative" }
                requireLatitude(north, "north")
                requireLatitude(south, "south")
                requireLongitude(east, "east")
                requireLongitude(west, "west")
                require(north >= south) { "Viewport north must be greater than or equal to south" }
                val query = listOf(
                    "session" to session.token,
                    "key" to key,
                    "zoom" to zoom.toString(),
                    "north" to north.toString(),
                    "south" to south.toString(),
                    "east" to east.toString(),
                    "west" to west.toString()
                ).joinToString("&") { (name, value) -> "$name=${encode(value)}" }
                Result.success(parseViewportResponse(requestJson("$VIEWPORT_PATH?$query", "GET")))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                Result.failure(error)
            }
        }

        /** Parses a createSession response. Kept internal for deterministic unit tests. */
        internal fun parseRoadmapSessionResponse(body: String): GoogleRoadmapSession {
            val json = JSONObject(body)
            val token = json.optString("session").trim()
            require(token.isNotEmpty()) { "Google Map Tiles response did not include a session token" }
            val expiry = parseExpiry(json.opt("expiry"))
            val tileWidth = json.optInt("tileWidth", 256).takeIf { it > 0 } ?: 256
            val tileHeight = json.optInt("tileHeight", 256).takeIf { it > 0 } ?: 256
            return GoogleRoadmapSession(token, expiry, tileWidth, tileHeight)
        }

        /** Parses a viewport response. Kept internal for deterministic unit tests. */
        internal fun parseViewportResponse(body: String): GoogleViewportInfo {
            val json = JSONObject(body)
            val rects = mutableListOf<GoogleViewportRect>()
            val values = json.optJSONArray("maxZoomRects") ?: JSONArray()
            for (index in 0 until values.length()) {
                val rectangle = values.optJSONObject(index) ?: continue
                val maxZoom = rectangle.optInt("maxZoom", Int.MIN_VALUE)
                val north = rectangle.optDouble("north", Double.NaN)
                val south = rectangle.optDouble("south", Double.NaN)
                val east = rectangle.optDouble("east", Double.NaN)
                val west = rectangle.optDouble("west", Double.NaN)
                if (maxZoom == Int.MIN_VALUE || !north.isFinite() || !south.isFinite() ||
                    !east.isFinite() || !west.isFinite()
                ) continue
                rects += GoogleViewportRect(maxZoom, north, south, east, west)
            }
            return GoogleViewportInfo(json.optString("copyright", "").trim(), rects.toList())
        }

        private fun requestJson(url: String, method: String, body: String? = null): String {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                useCaches = false
                setRequestProperty("Accept", "application/json")
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
            }
            try {
                if (body != null) connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val responseBody = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                if (status !in 200..299) throw GoogleMapTilesException(status, mapHttpError(status, responseBody))
                return responseBody
            } finally {
                connection.disconnect()
            }
        }

        private fun parseExpiry(value: Any?): Long {
            when (value) {
                is Number -> return value.toLong().also { require(it > 0) { "Google Map Tiles expiry must be positive" } }
                is String -> {
                    val raw = value.trim()
                    raw.toLongOrNull()?.let {
                        require(it > 0) { "Google Map Tiles expiry must be positive" }
                        return it
                    }
                    try {
                        return Instant.parse(raw).epochSecond
                    } catch (_: DateTimeParseException) {
                    }
                }
            }
            throw IllegalArgumentException("Google Map Tiles response did not include a valid expiry")
        }

        private fun mapHttpError(status: Int, body: String): String {
            val apiStatus = runCatching { JSONObject(body).optJSONObject("error")?.optString("status").orEmpty() }
                .getOrDefault("")
            return when {
                status == 401 || status == 403 || apiStatus == "PERMISSION_DENIED" ->
                    "Google Map Tiles API key is invalid or forbidden"
                status == 404 || apiStatus == "NOT_FOUND" -> "Google Map Tiles session is expired or invalid"
                status == 429 || apiStatus == "RESOURCE_EXHAUSTED" -> "Google Map Tiles quota or rate limit exceeded"
                status in 500..599 -> "Google Map Tiles service is temporarily unavailable"
                else -> "Google Map Tiles request was rejected"
            }
        }

        private fun requireApiKey(value: String): String = requireNonBlank(value, "apiKey")

        private fun requireNonBlank(value: String, name: String): String = value.trim().also {
            require(it.isNotEmpty()) { "Google Map Tiles $name must not be blank" }
        }

        private fun requireLatitude(value: Double, name: String) {
            require(value.isFinite() && value in -90.0..90.0) { "Viewport $name must be between -90 and 90" }
        }

        private fun requireLongitude(value: Double, name: String) {
            require(value.isFinite() && value in -180.0..180.0) { "Viewport $name must be between -180 and 180" }
        }

        private fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())
    }
}

/** HTTP failure from the Google Map Tiles API, with credentials omitted from the message. */
class GoogleMapTilesException(val httpStatus: Int, reason: String) : IOException(
    "Google Map Tiles HTTP $httpStatus: $reason"
)
