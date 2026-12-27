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
import android.os.Bundle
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
    private const val CAMERA_VERSION_CODE = HookConfigSnapshot.PIXEL_CAMERA_VERSION_CODE // 11.3.038.1034874806.21
    private const val FRAMEWORK_GPS_FALLBACK_KEY = "aeroloc_framework_gps_fallback"
    private const val FRAMEWORK_NETWORK_FALLBACK_KEY = "aeroloc_framework_network_fallback"
    private const val MAX_FIX_AGE_MS = 15_000L
    private val maxFixAgeNanos = TimeUnit.MILLISECONDS.toNanos(MAX_FIX_AGE_MS)
    private val receiverMatchNanos = TimeUnit.SECONDS.toNanos(2)
    private val wifiScanLimit = WifiLookupRateLimit()
    private val wifiQueryLimit = WifiLookupRateLimit()

    private data class SatelliteFix(val location: Location, val utcSecond: String?)
    private data class SatelliteAccuracy(val horizontal: GnssNmea.HorizontalAccuracy, val receivedAtNanos: Long)

    internal enum class GpsRegistrationAction {
        NONE,
        START,
        STOP
    }

    private class GpsSession(val owner: Any, val manager: LocationManager) {
        @Volatile var latest: SatelliteFix? = null
        @Volatile var receiverAccuracy: SatelliteAccuracy? = null
        @Volatile var providerFix: Location? = null
        @Volatile var networkFix: Location? = null
        var gpsRegistered = false
        var networkRegistered = false
        var wifiLookup: PixelCameraWifiLookup? = null
        var wifiLookupUnavailable = false

        // NMEA is preferred. A fresh, non-mock framework GPS fix covers devices whose HAL omits NMEA sentences.
        val gpsRequest = LocationListener { location ->
            val now = SystemClock.elapsedRealtimeNanos()
            providerFix = location.takeIf { isFreshFrameworkGps(it, now) }?.let { Location(it) }
        }
        val networkRequest = LocationListener { location ->
            val now = SystemClock.elapsedRealtimeNanos()
            networkFix = location.takeIf { isFreshFrameworkNetwork(it, now) }?.let { Location(it) }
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
        var reportedFrameworkFix: Boolean? = null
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
            val applyLocation = metadata.getDeclaredMethod("c", data).apply { isAccessible = true }
            val constructor = data.getDeclaredConstructor().apply { isAccessible = true }
            val doubleType = Double::class.javaPrimitiveType!!
            val setAltitude = data.getDeclaredMethod("b", doubleType).apply { isAccessible = true }
            val setAccuracy = data.getDeclaredMethod("c", doubleType).apply { isAccessible = true }
            val setLatitude = data.getDeclaredMethod("d", doubleType).apply { isAccessible = true }
            val setLongitude = data.getDeclaredMethod("e", doubleType).apply { isAccessible = true }
            val setMethod = data.getDeclaredMethod("f", String::class.java).apply { isAccessible = true }
            val setTimestamp = data.getDeclaredMethod("g", Long::class.javaPrimitiveType!!).apply { isAccessible = true }
            val lastReportedSource = AtomicReference<String?>(null)
            val nativeHookSeen = AtomicBoolean(false)
            HookSpec("aeroloc:pixelCamera:shotMetadata", applyLocation, XposedInterface.Hooker { chain ->
                if (nativeHookSeen.compareAndSet(false, true)) {
                    logger(Log.INFO, TAG, "Pixel Camera native metadata hook entered")
                }
                if (!isActive()) return@Hooker chain.proceed()
                val fix = runCatching(getFix).getOrNull() ?: return@Hooker null
                val wifiFix = fix.provider == LocationManager.NETWORK_PROVIDER
                val locationData = runCatching {
                    constructor.newInstance().also {
                        if (fix.hasAltitude()) setAltitude.invoke(it, fix.altitude)
                        if (fix.hasAccuracy()) setAccuracy.invoke(it, fix.accuracy.toDouble())
                        setLatitude.invoke(it, fix.latitude)
                        setLongitude.invoke(it, fix.longitude)
                        setMethod.invoke(it, processingMethodFor(fix.provider))
                        setTimestamp.invoke(it, fix.time / 1_000)
                    }
                }.getOrElse {
                    logger(Log.WARN, TAG, "Pixel Camera native metadata update failed: ${it.javaClass.simpleName}")
                    return@Hooker null
                }
                val result = chain.proceed(arrayOf(locationData))
                val frameworkFix = fix.extras?.getBoolean(FRAMEWORK_GPS_FALLBACK_KEY, false) == true
                val frameworkNetworkFix = fix.extras?.getBoolean(FRAMEWORK_NETWORK_FALLBACK_KEY, false) == true
                val source = when {
                    wifiFix && !frameworkFix && !frameworkNetworkFix -> "BeaconDB Wi-Fi"
                    frameworkNetworkFix -> "framework network"
                    frameworkFix -> "framework GPS"
                    else -> "NMEA satellite"
                }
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
        val jpegHookSeen = AtomicBoolean(false)
        val jpegSpec = HookSpec("aeroloc:pixelCamera:jpegMetadata", setRequestKey, XposedInterface.Hooker { chain ->
            if (!isActive() || chain.args[0] != CaptureRequest.JPEG_GPS_LOCATION || chain.args[1] == null) {
                return@Hooker chain.proceed()
            }
            if (jpegHookSeen.compareAndSet(false, true)) {
                logger(Log.INFO, TAG, "Pixel Camera JPEG GPS metadata hook entered")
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
        if (!moduleIsActive() || !config.usesPixelCameraGps(HookConfigSnapshot.PIXEL_CAMERA_PACKAGE) || !cameraActive) {
            stopGps(owner)
            return null
        }
        val manager = context.getSystemService(LocationManager::class.java) ?: run {
            stopGps(owner)
            return null
        }
        if (!manager.isLocationEnabled) {
            stopGps(owner)
            return null
        }
        val current = session?.takeIf { it.owner === owner } ?: run {
            stopGps()
            GpsSession(owner, manager).also { next ->
                session = next
                if (isAnyLocationProviderEnabled(manager)) startGps(next, context, logger)
            }
        }

        val gpsProviderEnabled = runCatching {
            current.manager.isProviderEnabled(LocationManager.GPS_PROVIDER)
        }.getOrDefault(false)
        val networkProviderEnabled = runCatching {
            isNetworkLocationProviderEnabled(current.manager)
        }.getOrDefault(false)
        if ((gpsProviderEnabled && !current.gpsRegistered) ||
            (networkProviderEnabled && !current.networkRegistered)
        ) {
            startGps(current, context, logger)
        }
        if (!gpsProviderEnabled && current.gpsRegistered) {
            unregisterGpsProvider(current)
        }
        if (!networkProviderEnabled && current.networkRegistered) {
            unregisterNetworkProvider(current)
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
        val frameworkGps = current.providerFix?.takeIf { isFreshFrameworkGps(it, now) }
        val frameworkNetwork = current.networkFix?.takeIf { isFreshFrameworkNetwork(it, now) }
        val hasFix = satellite != null
        if (current.reportedFix != hasFix) {
            current.reportedFix = hasFix
            logger(Log.INFO, TAG, "Pixel Camera photo metadata NMEA fix available=$hasFix")
        }
        val hasFrameworkGps = frameworkGps != null
        if (current.reportedFrameworkFix != hasFrameworkGps) {
            current.reportedFrameworkFix = hasFrameworkGps
            logger(Log.INFO, TAG, "Pixel Camera framework GPS fallback available=$hasFrameworkGps")
        }
        val wifi = current.wifiLookup?.currentLocation(TimeUnit.NANOSECONDS.toMillis(now))
            ?.takeIf { config.usesPixelCameraWifi() }
        if (satellite == null) {
            frameworkGps?.let {
                return Location(it).apply {
                    provider = LocationManager.GPS_PROVIDER
                    extras = Bundle(extras ?: Bundle()).apply {
                        putBoolean(FRAMEWORK_GPS_FALLBACK_KEY, true)
                    }
                }
            }
            frameworkNetwork?.let {
                return Location(it).apply {
                    extras = Bundle(extras ?: Bundle()).apply {
                        putBoolean(FRAMEWORK_NETWORK_FALLBACK_KEY, true)
                    }
                }
            }
            return wifi
        }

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

    internal fun processingMethodFor(provider: String?): String = provider ?: LocationManager.GPS_PROVIDER

    internal fun isFreshFrameworkGps(location: Location, nowNanos: Long): Boolean =
        isFreshFrameworkGps(
            provider = location.provider,
            isMock = location.isMock,
            hasAccuracy = location.hasAccuracy(),
            accuracy = location.accuracy,
            latitude = location.latitude,
            longitude = location.longitude,
            elapsedRealtimeNanos = location.elapsedRealtimeNanos,
            nowNanos = nowNanos
        )

    internal fun isFreshFrameworkGps(
        provider: String?,
        isMock: Boolean,
        hasAccuracy: Boolean,
        accuracy: Float,
        latitude: Double,
        longitude: Double,
        elapsedRealtimeNanos: Long,
        nowNanos: Long
    ): Boolean =
        isFrameworkGpsProvider(provider) && !isMock && hasAccuracy && accuracy.isFinite() && accuracy > 0f &&
            latitude.isFinite() && longitude.isFinite() && latitude in -90.0..90.0 && longitude in -180.0..180.0 &&
            nowNanos - elapsedRealtimeNanos in 0..maxFixAgeNanos

    internal fun isFrameworkGpsProvider(provider: String?): Boolean =
        provider == LocationManager.GPS_PROVIDER || provider == "gps_hardware"

    internal fun isFreshFrameworkNetwork(location: Location, nowNanos: Long): Boolean =
        isFreshFrameworkNetwork(
            provider = location.provider,
            isMock = location.isMock,
            hasAccuracy = location.hasAccuracy(),
            accuracy = location.accuracy,
            latitude = location.latitude,
            longitude = location.longitude,
            elapsedRealtimeNanos = location.elapsedRealtimeNanos,
            nowNanos = nowNanos
        )

    internal fun isFreshFrameworkNetwork(
        provider: String?,
        isMock: Boolean,
        hasAccuracy: Boolean,
        accuracy: Float,
        latitude: Double,
        longitude: Double,
        elapsedRealtimeNanos: Long,
        nowNanos: Long
    ): Boolean =
        (provider == LocationManager.NETWORK_PROVIDER || provider == "fused") && !isMock && hasAccuracy &&
            accuracy.isFinite() && accuracy > 0f && latitude.isFinite() && longitude.isFinite() &&
            latitude in -90.0..90.0 && longitude in -180.0..180.0 &&
            nowNanos - elapsedRealtimeNanos in 0..TimeUnit.SECONDS.toNanos(30)

    private fun isAnyLocationProviderEnabled(manager: LocationManager): Boolean =
        runCatching {
            manager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                isNetworkLocationProviderEnabled(manager)
        }.getOrDefault(false)

    private fun isNetworkLocationProviderEnabled(manager: LocationManager): Boolean =
        manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) ||
            manager.isProviderEnabled("fused")

    internal fun gpsRegistrationAction(providerEnabled: Boolean, gpsRegistered: Boolean): GpsRegistrationAction =
        when {
            providerEnabled && !gpsRegistered -> GpsRegistrationAction.START
            !providerEnabled && gpsRegistered -> GpsRegistrationAction.STOP
            else -> GpsRegistrationAction.NONE
        }

    private fun distanceMeters(a: Location, b: Location): Double =
        CoordTransform.haversineMeters(a.latitude, a.longitude, b.latitude, b.longitude)

    @SuppressLint("MissingPermission")
    private fun startGps(session: GpsSession, context: Context, logger: (Int, String, String) -> Unit) {
        val gpsRequest = LocationRequest.Builder(1_000).setQuality(LocationRequest.QUALITY_HIGH_ACCURACY).build()
        val networkRequest = LocationRequest.Builder(5_000)
            .setQuality(LocationRequest.QUALITY_BALANCED_POWER_ACCURACY)
            .build()
        val gpsEnabled = runCatching { session.manager.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)
        val networkProvider = runCatching {
            listOf(LocationManager.NETWORK_PROVIDER, "fused")
                .firstOrNull { session.manager.isProviderEnabled(it) }
        }.getOrNull()
        if (gpsEnabled && !session.gpsRegistered) {
            runCatching {
                check(session.manager.addNmeaListener(context.mainExecutor, session.nmeaListener))
                session.manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, gpsRequest, context.mainExecutor, session.gpsRequest)
                session.gpsRegistered = true
            }.onFailure {
                runCatching { session.manager.removeNmeaListener(session.nmeaListener) }
                logger(Log.WARN, TAG, "Pixel Camera GNSS request failed: ${it.javaClass.simpleName}")
            }
        }
        if (networkProvider != null && !session.networkRegistered) {
            runCatching {
                session.manager.requestLocationUpdates(networkProvider, networkRequest, context.mainExecutor, session.networkRequest)
                session.networkRegistered = true
            }.onFailure {
                logger(Log.WARN, TAG, "Pixel Camera network location request failed: ${it.javaClass.simpleName}")
            }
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
        if (current.gpsRegistered || current.networkRegistered) unregisterGps(current)
    }

    private fun stopWifi(session: GpsSession) {
        session.wifiLookup?.close()
        session.wifiLookup = null
        session.wifiLookupUnavailable = false
    }

    private fun unregisterGps(session: GpsSession) {
        unregisterGpsProvider(session)
        unregisterNetworkProvider(session)
    }

    private fun unregisterGpsProvider(session: GpsSession) {
        runCatching { session.manager.removeNmeaListener(session.nmeaListener) }
        runCatching { session.manager.removeUpdates(session.gpsRequest) }
        session.gpsRegistered = false
    }

    private fun unregisterNetworkProvider(session: GpsSession) {
        runCatching { session.manager.removeUpdates(session.networkRequest) }
        session.networkRegistered = false
    }

    @Suppress("DEPRECATION")
    private fun isSupportedCamera(context: Context): Boolean {
        val packageName = HookConfigSnapshot.PIXEL_CAMERA_PACKAGE
        return context.packageName == packageName && runCatching {
            context.packageManager.getPackageInfo(packageName, 0).longVersionCode == CAMERA_VERSION_CODE
        }.getOrDefault(false)
    }
}
