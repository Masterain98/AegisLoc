package io.github.aeroloc.xposed.hook

import io.github.aeroloc.xposed.model.CoordValidator
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

internal object BeaconDbWifi {
    const val ENDPOINT = "https://api.beacondb.net/v1/geolocate"
    const val OBSERVATION_MAX_AGE_MS = 30_000L
    const val MAX_ACCURACY_METERS = 100.0
    private const val MAX_ACCESS_POINTS = 24
    private val bssidFormat = Regex("[0-9a-f]{2}(?::[0-9a-f]{2}){5}")

    data class Observation(
        val ssid: String?,
        val bssid: String?,
        val signalStrength: Int,
        val observedAtMs: Long
    )

    data class Request(val body: String, val oldestObservationMs: Long, val accessPointCount: Int)

    data class Estimate(val latitude: Double, val longitude: Double, val accuracyMeters: Float)

    sealed interface LookupResult {
        data class Located(val estimate: Estimate) : LookupResult
        data class AccuracyTooLow(val accuracyMeters: Double) : LookupResult
        data class HttpFailure(val status: Int) : LookupResult
        data object NoMatch : LookupResult
        data object DisallowedFallback : LookupResult
        data object InvalidResponse : LookupResult
    }

    fun request(observations: List<Observation>, nowMs: Long): Request? {
        val accessPoints = JSONArray()
        val included = HashSet<String>()
        var oldestObservationMs = nowMs
        for (observation in observations.sortedByDescending { it.signalStrength }) {
            val ssid = observation.ssid?.removeSurrounding("\"")
            if (ssid.isNullOrBlank() || ssid == "<unknown ssid>" || ssid.endsWith("_nomap", ignoreCase = true)) continue
            if (observation.signalStrength !in -127..-1 || !isFresh(observation.observedAtMs, nowMs)) continue
            val bssid = observation.bssid?.lowercase(Locale.ROOT) ?: continue
            if (!bssidFormat.matches(bssid) || bssid == "00:00:00:00:00:00") continue
            val firstOctet = bssid.take(2).toInt(16)
            if ((firstOctet and 0x03) != 0 || !included.add(bssid)) continue

            accessPoints.put(JSONObject().put("macAddress", bssid).put("signalStrength", observation.signalStrength))
            oldestObservationMs = minOf(oldestObservationMs, observation.observedAtMs)
            if (accessPoints.length() == MAX_ACCESS_POINTS) break
        }
        if (accessPoints.length() < 2) return null
        val body = JSONObject()
            .put("considerIp", false)
            .put("fallbacks", JSONObject().put("ipf", false))
            .put("wifiAccessPoints", accessPoints)
        return Request(body.toString(), oldestObservationMs, accessPoints.length())
    }

    fun parseResult(status: Int, response: String): LookupResult {
        if (status == 404) {
            val noMatch = runCatching {
                val errors = JSONObject(response).optJSONObject("error")?.optJSONArray("errors")
                errors?.optJSONObject(0)?.optString("reason") == "notFound"
            }.getOrDefault(false)
            if (noMatch) return LookupResult.NoMatch
        }
        if (status != 200) return LookupResult.HttpFailure(status)
        return runCatching {
            val parsed = JSONObject(response)
            if (!parsed.isNull("fallback")) return LookupResult.DisallowedFallback
            val location = parsed.optJSONObject("location") ?: return LookupResult.InvalidResponse
            val latitude = (location.opt("lat") as? Number)?.toDouble() ?: return LookupResult.InvalidResponse
            val longitude = (location.opt("lng") as? Number)?.toDouble() ?: return LookupResult.InvalidResponse
            val accuracy = (parsed.opt("accuracy") as? Number)?.toDouble() ?: return LookupResult.InvalidResponse
            if (!CoordValidator.isValidLat(latitude) || !CoordValidator.isValidLng(longitude) ||
                !accuracy.isFinite() || accuracy.toFloat() <= 0f
            ) return LookupResult.InvalidResponse
            if (accuracy > MAX_ACCURACY_METERS) return LookupResult.AccuracyTooLow(accuracy)
            LookupResult.Located(Estimate(latitude, longitude, accuracy.toFloat()))
        }.getOrDefault(LookupResult.InvalidResponse)
    }

    fun isFresh(observedAtMs: Long, nowMs: Long): Boolean =
        observedAtMs > 0 && nowMs - observedAtMs in 0..OBSERVATION_MAX_AGE_MS
}
