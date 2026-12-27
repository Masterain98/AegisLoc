package io.github.aeroloc.xposed.hook

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CaptureRequest
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import android.location.OnNmeaMessageListener
import android.net.wifi.WifiManager
import android.os.SystemClock
import android.util.Log
import io.github.aeroloc.xposed.model.CoordTransform
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

internal object PixelCameraHooks {
    private const val TAG = "AeroLoc.PixelCamera"
    private const val CAMERA_VERSION_CODE = 69858666L // 11.3.038.1034874806.21
    private const val MAX_FIX_AGE_MS = 15_000L
    private val maxFixAgeNanos = TimeUnit.MILLISECONDS.toNanos(MAX_FIX_AGE_MS)
    private val receiverMatchNanos = TimeUnit.SECONDS.toNanos(2)
    private val wifiScanLimit = WifiLookupRateLimit()
    private val wifiQueryLimit = WifiLookupRateLimit()

    private data class SatelliteFix(val location: Location, val utcSecond: String?)
    private data class SatelliteAccuracy(val horizontal: GnssNmea.HorizontalAccuracy, val receivedAtNanos: Long)

    private class GpsSession(val owner: Any, val manager: LocationManager) {
        @Volatile var latest: SatelliteFix? = null
        @Volatile var receiverAccuracy: SatelliteAccuracy? = null
        @Volatile var providerFix: Location? = null
        var gpsRegistered = false
        var wifiLookup: PixelCameraWifiLookup? = null
        var wifiLookupUnavailable = false

        // Coordinates come from NMEA. The framework fix contributes accuracy when it matches those coordinates.
        val gpsRequest = LocationListener { location ->
            providerFix = location.takeIf {
                it.provider == LocationManager.GPS_PROVIDER && !it.isMock && it.hasAccuracy() &&
                    it.accuracy.isFinite() && it.accuracy > 0f
            }?.let { Location(it) }
        }
        val nmeaListener = OnNmeaMessageListener { message, timestamp ->
            val lines = message.lineSequence()
            val now = SystemClock.elapsedRealtimeNanos()
            lines.firstNotNullOfOrNull(GnssNmea::parseHorizontalAccuracy)?.let {
                receiverAccuracy = SatelliteAccuracy(it, now)
            }
            val fix = lines.mapNotNull(GnssNmea::parseFix).maxByOrNull { it.altitude != null }
                ?: return@OnNmeaMessageListener
            val previous = latest?.location
            if (fix.altitude == null && previous?.hasAltitude() == true &&
                now - previous.elapsedRealtimeNanos in 0..TimeUnit.MILLISECONDS.toNanos(750)
            ) return@OnNmeaMessageListener
            val wallTime = System.currentTimeMillis()
            val location = Location(LocationManager.GPS_PROVIDER).apply {
                latitude = fix.latitude
                longitude = fix.longitude
                fix.altitude?.let { altitude = it }
                time = timestamp.takeIf { it in (wallTime - MAX_FIX_AGE_MS)..(wallTime + 2_000L) } ?: wallTime
                elapsedRealtimeNanos = now
            }
            latest = SatelliteFix(location, fix.utcSecond)
        }
        var reportedFix: Boolean? = null
    }

    @Volatile
    private var session: GpsSession? = null

    fun buildSpecs(
        classLoader: ClassLoader,
        configState: HookConfigState,
        moduleIsActive: () -> Boolean,
        logger: (Int, String, String) -> Unit
    ): List<HookSpec> = runCatching {
        // This provider supplies the Location objects consumed by the capture metadata pipeline.
        val provider = classLoader.loadClass("obf")
        val contextField = provider.getDeclaredField("a").apply { isAccessible = true }
        val settingsField = provider.getDeclaredField("f").apply { isAccessible = true }
        val activeField = provider.getDeclaredField("j").apply { isAccessible = true }
        val saveLocationKey = classLoader.loadClass("rgo").getDeclaredField("a").apply { isAccessible = true }
        val readSetting = settingsField.type.getDeclaredMethod("b", classLoader.loadClass("rgl"))
            .apply { isAccessible = true }
        val current = provider.getDeclaredMethod("d")
        val cached = provider.getDeclaredMethod("e")
        val optionalLocation = current.returnType.getDeclaredMethod("i", Any::class.java).apply { isAccessible = true }
        val futureType = classLoader.loadClass("zvp")
        val completedFuture = classLoader.loadClass("zvl").getDeclaredConstructor(Any::class.java)
            .apply { isAccessible = true }
        val currentFuture = provider.getDeclaredMethod("g", futureType)
        val start = provider.getDeclaredMethod("h")
        val stop = provider.getDeclaredMethod("b")
        check(contextField.type == Context::class.java && activeField.type == Boolean::class.javaPrimitiveType)
        check(current.returnType.name == "ymt")
        check(optionalLocation.returnType == current.returnType && cached.returnType == current.returnType)
        check(currentFuture.returnType == futureType && futureType.isAssignableFrom(completedFuture.declaringClass))
        val supportedCameraSeen = AtomicBoolean(false)

        fun isActive(): Boolean = moduleIsActive() &&
            configState.snapshot.usesPixelCameraGps(HookConfigSnapshot.PIXEL_CAMERA_PACKAGE)

        fun cameraContext(owner: Any?): Context? {
            if (owner == null || !isActive()) return null
            val context = contextField.get(owner) as? Context ?: return null
            if (!isSupportedCamera(context)) return null
            supportedCameraSeen.set(true)
            return context
        }

        fun canSaveLocation(owner: Any, context: Context): Boolean = runCatching {
            context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED &&
                readSetting.invoke(settingsField.get(owner), saveLocationKey.get(null)) == true
        }.getOrDefault(false)

        fun photoLocation(owner: Any, context: Context): Location? {
            if (!canSaveLocation(owner, context)) {
                stopGps(owner)
                return null
            }
            return runCatching {
                readPhotoLocation(owner, context, activeField.getBoolean(owner), configState, moduleIsActive, logger) {
                    moduleIsActive() && configState.snapshot.usesPixelCameraWifi() && canSaveLocation(owner, context) &&
                        context.getSystemService(LocationManager::class.java)?.isLocationEnabled == true
                }
            }.getOrNull()
        }

        fun metadataLocation(): Location? {
            val owner = session?.owner ?: return null
            val context = cameraContext(owner) ?: return null
            return photoLocation(owner, context)
        }

        val directSpecs = listOf(current, cached).map { method ->
            HookSpec("aeroloc:pixelCamera:photoLocation:${method.name}", method, XposedInterface.Hooker { chain ->
                val owner = chain.thisObject ?: return@Hooker chain.proceed()
                val context = cameraContext(owner) ?: return@Hooker chain.proceed()
                optionalLocation.invoke(null, photoLocation(owner, context))
            })
        }
        directSpecs + listOf(
            HookSpec("aeroloc:pixelCamera:photoLocationFuture", currentFuture, XposedInterface.Hooker { chain ->
                val owner = chain.thisObject ?: return@Hooker chain.proceed()
                val context = cameraContext(owner) ?: return@Hooker chain.proceed()
                completedFuture.newInstance(photoLocation(owner, context))
            }),
            HookSpec("aeroloc:pixelCamera:startGps", start, XposedInterface.Hooker { chain ->
                val result = chain.proceed()
                val owner = chain.thisObject ?: return@Hooker result
                cameraContext(owner)?.let { photoLocation(owner, it) }
                result
            }),
            HookSpec("aeroloc:pixelCamera:stopGps", stop, XposedInterface.Hooker { chain ->
                try {
                    chain.proceed()
                } finally {
                    chain.thisObject?.let { stopGps(it) }
                }
            })
        ) + captureMetadataSpecs(classLoader, logger, { isActive() && supportedCameraSeen.get() }, ::metadataLocation)
    }.getOrElse {
        logger(Log.WARN, TAG, "Unsupported Pixel Camera photo location provider: ${it.message}")
        emptyList()
    }

    private fun captureMetadataSpecs(
        classLoader: ClassLoader,
        logger: (Int, String, String) -> Unit,
        isActive: () -> Boolean,
        getFix: () -> Location?
    ): List<HookSpec> {
        val nativeSpec = runCatching {
            val data = classLoader.loadClass("com.google.googlex.gcam.LocationData")
            val metadata = classLoader.loadClass("com.google.googlex.gcam.ClientShotMetadata")
            val applyLocation = metadata.getDeclaredMethod("c", data)
            val constructor = data.getDeclaredConstructor()
            val doubleType = Double::class.javaPrimitiveType!!
            val setAltitude = data.getDeclaredMethod("b", doubleType)
            val setAccuracy = data.getDeclaredMethod("c", doubleType)
            val setLatitude = data.getDeclaredMethod("d", doubleType)
            val setLongitude = data.getDeclaredMethod("e", doubleType)
            val setMethod = data.getDeclaredMethod("f", String::class.java)
            val setTimestamp = data.getDeclaredMethod("g", Long::class.javaPrimitiveType!!)
            val lastReportedSource = AtomicReference<String?>(null)
            HookSpec("aeroloc:pixelCamera:shotMetadata", applyLocation, XposedInterface.Hooker { chain ->
                if (!isActive()) return@Hooker chain.proceed()
                val fix = runCatching(getFix).getOrNull() ?: return@Hooker null
                val wifiFix = fix.provider == LocationManager.NETWORK_PROVIDER
                val locationData = runCatching {
                    constructor.newInstance().also {
                        if (fix.hasAltitude()) setAltitude.invoke(it, fix.altitude)
                        if (fix.hasAccuracy()) setAccuracy.invoke(it, fix.accuracy.toDouble())
                        setLatitude.invoke(it, fix.latitude)
                        setLongitude.invoke(it, fix.longitude)
                        setMethod.invoke(it, if (wifiFix) "WLAN" else LocationManager.GPS_PROVIDER)
                        setTimestamp.invoke(it, fix.time / 1_000)
                    }
                }.getOrElse {
                    logger(Log.WARN, TAG, "Pixel Camera native metadata update failed: ${it.javaClass.simpleName}")
                    return@Hooker null
                }
                val result = chain.proceed(arrayOf(locationData))
                val source = if (wifiFix) "BeaconDB Wi-Fi" else "satellite"
                if (lastReportedSource.getAndSet(source) != source) {
                    logger(Log.INFO, TAG, "Pixel Camera photo metadata applied $source fix to native capture")
                }
                result
            })
        }.getOrElse {
            logger(Log.WARN, TAG, "Pixel Camera native metadata hook unavailable: ${it.message}")
            null
        }

        val setRequestKey = CaptureRequest.Builder::class.java.getMethod("set", CaptureRequest.Key::class.java, Any::class.java)
        val jpegSpec = HookSpec("aeroloc:pixelCamera:jpegMetadata", setRequestKey, XposedInterface.Hooker { chain ->
            if (!isActive() || chain.args[0] != CaptureRequest.JPEG_GPS_LOCATION || chain.args[1] == null) {
                return@Hooker chain.proceed()
            }
            chain.proceed(arrayOf(CaptureRequest.JPEG_GPS_LOCATION, runCatching(getFix).getOrNull()))
        })
        return listOfNotNull(nativeSpec, jpegSpec)
    }

    fun collectCaptureCallers(classLoader: ClassLoader): List<Method> = listOf(
        Triple("mwt", "A", 2), Triple("ozd", "b", 6), Triple("lqp", "b", 20), Triple("hir", "d", 1),
        Triple("obf", "c", 0), Triple("obf", "f", 0)
    ).mapNotNull { (owner, name, parameterCount) ->
        runCatching {
            classLoader.loadClass(owner).declaredMethods.singleOrNull { it.name == name && it.parameterCount == parameterCount }
        }.getOrNull()
    }

    @SuppressLint("MissingPermission")
    @Synchronized
    private fun readPhotoLocation(
        owner: Any,
        context: Context,
        cameraActive: Boolean,
        configState: HookConfigState,
        moduleIsActive: () -> Boolean,
        logger: (Int, String, String) -> Unit,
        canLookupWifi: () -> Boolean
    ): Location? {
        val config = configState.snapshot
        if (!moduleIsActive() || !config.usesPixelCameraGps(HookConfigSnapshot.PIXEL_CAMERA_PACKAGE)) return null
        if (!cameraActive) return null
        val manager = context.getSystemService(LocationManager::class.java) ?: return null
        if (!manager.isLocationEnabled) {
            stopGps(owner)
            return null
        }
        val current = session?.takeIf { it.owner === owner } ?: run {
            stopGps()
            GpsSession(owner, manager).also { next ->
                session = next
                if (manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) startGps(next, context, logger)
            }
        }

        if (config.usesPixelCameraWifi() && current.wifiLookup == null && !current.wifiLookupUnavailable) {
            val appContext = context.applicationContext ?: context
            current.wifiLookup = runCatching {
                val wifi = appContext.getSystemService(WifiManager::class.java) ?: return@runCatching null
                PixelCameraWifiLookup(
                    appContext, wifi, wifiScanLimit, wifiQueryLimit, canLookupWifi, logger
                )
            }.getOrNull()
            if (current.wifiLookup == null) {
                current.wifiLookupUnavailable = true
                logger(Log.WARN, TAG, "Pixel Camera Wi-Fi lookup unavailable for this session")
            }
        }

        val now = SystemClock.elapsedRealtimeNanos()
        val satellite = current.latest?.takeIf { now - it.location.elapsedRealtimeNanos in 0..maxFixAgeNanos }
        val hasFix = satellite != null
        if (current.reportedFix != hasFix) {
            current.reportedFix = hasFix
            logger(Log.INFO, TAG, "Pixel Camera photo metadata NMEA fix available=$hasFix")
        }
        val wifi = current.wifiLookup?.currentLocation(TimeUnit.NANOSECONDS.toMillis(now))
            ?.takeIf { config.usesPixelCameraWifi() }
        if (satellite == null) return wifi

        val receiverAccuracy = current.receiverAccuracy?.takeIf {
            it.horizontal.utcSecond == satellite.utcSecond &&
                abs(it.receivedAtNanos - satellite.location.elapsedRealtimeNanos) <= receiverMatchNanos
        }?.horizontal?.meters
        val satelliteAccuracy = receiverAccuracy ?: current.providerFix?.takeIf {
            now - it.elapsedRealtimeNanos in 0..maxFixAgeNanos &&
                abs(it.elapsedRealtimeNanos - satellite.location.elapsedRealtimeNanos) <= receiverMatchNanos &&
                distanceMeters(it, satellite.location) <= 15.0
        }?.accuracy
        if (wifi != null && preferWifi(satelliteAccuracy, wifi.accuracy, distanceMeters(satellite.location, wifi))) return wifi
        return Location(satellite.location).apply { satelliteAccuracy?.let { accuracy = it } }
    }

    internal fun preferWifi(satelliteAccuracy: Float?, wifiAccuracy: Float, separationMeters: Double): Boolean =
        satelliteAccuracy != null && satelliteAccuracy.isFinite() && satelliteAccuracy > 0f &&
            wifiAccuracy.isFinite() && wifiAccuracy > 0f && wifiAccuracy <= satelliteAccuracy * 0.8f &&
            separationMeters in 0.0..(satelliteAccuracy.toDouble() + wifiAccuracy)

    private fun distanceMeters(a: Location, b: Location): Double =
        CoordTransform.haversineMeters(a.latitude, a.longitude, b.latitude, b.longitude)

    @SuppressLint("MissingPermission")
    private fun startGps(session: GpsSession, context: Context, logger: (Int, String, String) -> Unit) {
        val request = LocationRequest.Builder(1_000).setQuality(LocationRequest.QUALITY_HIGH_ACCURACY).build()
        runCatching {
            check(session.manager.addNmeaListener(context.mainExecutor, session.nmeaListener))
            session.manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, request, context.mainExecutor, session.gpsRequest)
            session.gpsRegistered = true
        }.onFailure {
            unregisterGps(session)
            logger(Log.WARN, TAG, "Pixel Camera GNSS request failed: ${it.javaClass.simpleName}")
        }
    }

    @Synchronized
    fun onConfigChanged(config: HookConfigSnapshot) {
        if (!config.usesPixelCameraGps(HookConfigSnapshot.PIXEL_CAMERA_PACKAGE)) stopGps()
        else if (!config.usesPixelCameraWifi()) session?.let { stopWifi(it) }
    }

    fun writeWifiRateLimits(out: HashMap<String, Any?>) {
        out["pixel_camera_wifi_scan_ms"] = wifiScanLimit.lastAttempt()
        out["pixel_camera_wifi_query_ms"] = wifiQueryLimit.lastAttempt()
    }

    fun restoreWifiRateLimits(saved: Map<*, *>) {
        (saved["pixel_camera_wifi_scan_ms"] as? Long)?.let(wifiScanLimit::restoreLastAttempt)
        (saved["pixel_camera_wifi_query_ms"] as? Long)?.let(wifiQueryLimit::restoreLastAttempt)
    }

    @Synchronized
    fun stopGps(owner: Any? = null) {
        val current = session ?: return
        if (owner != null && current.owner !== owner) return
        session = null
        stopWifi(current)
        if (current.gpsRegistered) unregisterGps(current)
    }

    private fun stopWifi(session: GpsSession) {
        session.wifiLookup?.close()
        session.wifiLookup = null
        session.wifiLookupUnavailable = false
    }

    private fun unregisterGps(session: GpsSession) {
        runCatching { session.manager.removeNmeaListener(session.nmeaListener) }
        runCatching { session.manager.removeUpdates(session.gpsRequest) }
    }

    @Suppress("DEPRECATION")
    private fun isSupportedCamera(context: Context): Boolean {
        val packageName = HookConfigSnapshot.PIXEL_CAMERA_PACKAGE
        return context.packageName == packageName && runCatching {
            context.packageManager.getPackageInfo(packageName, 0).longVersionCode == CAMERA_VERSION_CODE
        }.getOrDefault(false)
    }
}
