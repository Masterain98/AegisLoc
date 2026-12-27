package io.github.aeroloc.xposed.hook

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.SystemClock
import android.util.Log
import io.github.aeroloc.xposed.BuildConfig
import java.io.IOException
import java.io.InputStream
import java.net.URL
import java.util.concurrent.ForkJoinPool
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection

internal class WifiLookupRateLimit {
    private var lastAttemptMs = -30_000L

    @Synchronized
    fun isReady(nowMs: Long): Boolean = nowMs - lastAttemptMs >= 30_000L

    @Synchronized
    fun take(nowMs: Long): Boolean {
        if (!isReady(nowMs)) return false
        lastAttemptMs = nowMs
        return true
    }

    @Synchronized
    fun lastAttempt(): Long = lastAttemptMs

    @Synchronized
    fun restoreLastAttempt(attemptMs: Long) {
        lastAttemptMs = maxOf(lastAttemptMs, attemptMs)
    }
}

internal class PixelCameraWifiLookup(
    private val context: Context,
    private val wifi: WifiManager,
    private val scanLimit: WifiLookupRateLimit,
    private val queryLimit: WifiLookupRateLimit,
    private val cameraAllowsLookup: () -> Boolean,
    private val logger: (Int, String, String) -> Unit
) : AutoCloseable {
    private data class Fix(val estimate: BeaconDbWifi.Estimate, val observedAtMs: Long, val observedAtWallMs: Long)

    private companion object {
        const val PREFERRED_SCAN_AGE_MS = 15_000L
        const val SCAN_WAIT_MS = 5_000L
    }

    private val worker = ScheduledThreadPoolExecutor(1) { task ->
        Thread(task, "AeroLoc-Photo-WiFi").apply { isDaemon = true }
    }
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val lock = Any()
    private var registered = false
    private var connection: HttpsURLConnection? = null
    private var lastStatus: String? = null
    private var waitingForScanUntilMs = 0L
    @Volatile private var closed = false
    @Volatile private var latest: Fix? = null

    private val scanCallback = object : WifiManager.ScanResultsCallback() {
        override fun onScanResultsAvailable() = refresh(allowScan = false)
    }

    init {
        worker.scheduleWithFixedDelay({ refresh(allowScan = true) }, 3, 5, TimeUnit.SECONDS)
    }

    fun currentLocation(nowMs: Long): Location? {
        val fix = latest ?: return null
        if (closed || !BeaconDbWifi.isFresh(fix.observedAtMs, nowMs) || !hasInternetRoute()) return null
        return Location(LocationManager.NETWORK_PROVIDER).apply {
            latitude = fix.estimate.latitude
            longitude = fix.estimate.longitude
            accuracy = fix.estimate.accuracyMeters
            elapsedRealtimeNanos = TimeUnit.MILLISECONDS.toNanos(fix.observedAtMs)
            time = fix.observedAtWallMs
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun refresh(allowScan: Boolean) {
        try {
            if (!canQuery()) {
                latest = null
                return
            }
            registerScanCallback()
            if (!queryLimit.isReady(SystemClock.elapsedRealtime())) return
            val now = SystemClock.elapsedRealtime()
            if (!allowScan) waitingForScanUntilMs = 0L
            if (now < waitingForScanUntilMs) return
            val request = BeaconDbWifi.request(wifi.scanResults.map { result ->
                BeaconDbWifi.Observation(result.SSID, result.BSSID, result.level, result.timestamp / 1_000)
            }, now)
            val freshScanPreferred = request == null || now - request.oldestObservationMs > PREFERRED_SCAN_AGE_MS
            if (allowScan && freshScanPreferred && canQuery() && scanLimit.take(now) &&
                runCatching { wifi.startScan() }.getOrDefault(false)
            ) {
                waitingForScanUntilMs = now + SCAN_WAIT_MS
                report("waiting for usable Wi-Fi scan results")
                return
            }
            if (request == null) {
                report("fewer than two eligible Wi-Fi access points")
                return
            }
            if (!canQuery() || !queryLimit.take(now)) return
            val result = try {
                lookup(request) ?: return
            } catch (error: IOException) {
                latest = null
                report("BeaconDB connection failed (${error.javaClass.simpleName})")
                return
            }
            val receivedAtMs = SystemClock.elapsedRealtime()
            if (!canQuery()) return
            val estimate = (result as? BeaconDbWifi.LookupResult.Located)?.estimate
            if (estimate != null && !BeaconDbWifi.isFresh(request.oldestObservationMs, receivedAtMs)) {
                report("BeaconDB fix arrived after the Wi-Fi scan expired")
                return
            }
            synchronized(lock) {
                if (closed) return
                latest = estimate?.let {
                    val observationWallTime = System.currentTimeMillis() - (receivedAtMs - request.oldestObservationMs)
                    Fix(it, request.oldestObservationMs, observationWallTime)
                }
            }
            report("${resultStatus(result)} (${request.accessPointCount} APs)")
        } catch (_: Exception) {
            if (!closed) {
                latest = null
                report("Wi-Fi scan or BeaconDB lookup unavailable")
            }
        }
    }

    private fun resultStatus(result: BeaconDbWifi.LookupResult): String = when (result) {
        is BeaconDbWifi.LookupResult.Located -> "BeaconDB fix accepted, radius ${result.estimate.accuracyMeters} m"
        is BeaconDbWifi.LookupResult.AccuracyTooLow ->
            "BeaconDB declined: radius ${result.accuracyMeters} m exceeds ${BeaconDbWifi.MAX_ACCURACY_METERS.toInt()} m"
        is BeaconDbWifi.LookupResult.HttpFailure -> "BeaconDB HTTP ${result.status}"
        BeaconDbWifi.LookupResult.NoMatch -> "BeaconDB HTTP 404: no usable Wi-Fi match"
        BeaconDbWifi.LookupResult.DisallowedFallback -> "BeaconDB declined: network fallback"
        BeaconDbWifi.LookupResult.InvalidResponse -> "BeaconDB declined: invalid response"
    }

    private fun canQuery(): Boolean {
        if (closed || !cameraAllowsLookup() ||
            context.checkSelfPermission(Manifest.permission.ACCESS_WIFI_STATE) != PackageManager.PERMISSION_GRANTED
        ) return false
        val process = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(process)
        val visible = process.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND ||
            process.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
        return visible && hasInternetRoute()
    }

    private fun hasInternetRoute(): Boolean = runCatching {
        val manager = connectivity ?: return false
        val network = manager.activeNetwork ?: return false
        manager.getNetworkCapabilities(network)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    private fun registerScanCallback() {
        synchronized(lock) {
            if (!closed && !registered) {
                // Periodic reads also cover devices where callback registration fails.
                registered = runCatching { wifi.registerScanResultsCallback(worker, scanCallback) }.isSuccess
            }
        }
    }

    private fun lookup(request: BeaconDbWifi.Request): BeaconDbWifi.LookupResult? {
        val http = URL(BeaconDbWifi.ENDPOINT).openConnection() as HttpsURLConnection
        try {
            synchronized(lock) {
                if (closed) return null
                connection = http
            }
            http.instanceFollowRedirects = false
            http.requestMethod = "POST"
            http.connectTimeout = 4_000
            http.readTimeout = 4_000
            http.useCaches = false
            http.doOutput = true
            http.setRequestProperty("Content-Type", "application/json")
            http.setRequestProperty("User-Agent", "AeroLoc/${BuildConfig.VERSION_NAME} (+https://github.com/Tomorisuki2333/AeroLoc)")
            val bytes = request.body.toByteArray(Charsets.UTF_8)
            http.setFixedLengthStreamingMode(bytes.size)
            if (!canQuery()) return null
            http.outputStream.use { it.write(bytes) }
            val status = http.responseCode
            val body = when (status) {
                200 -> readResponse(http.inputStream) ?: return BeaconDbWifi.LookupResult.InvalidResponse
                404 -> http.errorStream?.let(::readResponse).orEmpty()
                else -> ""
            }
            return BeaconDbWifi.parseResult(status, body)
        } finally {
            synchronized(lock) { if (connection === http) connection = null }
            http.disconnect()
        }
    }

    private fun readResponse(input: InputStream): String? = input.bufferedReader(Charsets.UTF_8).use { reader ->
        val result = StringBuilder()
        val buffer = CharArray(1_024)
        var count = reader.read(buffer)
        while (count >= 0) {
            if (result.length + count > 8_192) return null
            result.append(buffer, 0, count)
            count = reader.read(buffer)
        }
        result.toString()
    }

    private fun report(status: String) {
        if (lastStatus == status || closed) return
        lastStatus = status
        logger(Log.INFO, "AeroLoc.PixelCamera", "Pixel Camera photo metadata: $status")
    }

    override fun close() {
        val (unregister, activeConnection) = synchronized(lock) {
            if (closed) return
            closed = true
            latest = null
            (registered to connection).also {
                registered = false
                connection = null
            }
        }
        worker.shutdownNow()
        if (unregister) runCatching { wifi.unregisterScanResultsCallback(scanCallback) }
        if (activeConnection != null) ForkJoinPool.commonPool().execute { runCatching { activeConnection.disconnect() } }
    }
}
