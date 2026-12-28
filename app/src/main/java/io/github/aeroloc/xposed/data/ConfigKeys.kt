package io.github.aeroloc.xposed.data

object ConfigKeys {
    const val GMS_PACKAGE = "com.google.android.gms"
    const val PREFS_GROUP = "aeroloc_config"
    const val LOCAL_UI_PREFS = "aeroloc_local_ui"

    // Atomic revisioned JSON packet keys (v1)
    const val KEY_CONFIG_SNAPSHOT = "config_snapshot_v1"
    const val KEY_LIVE_PACKET = "live_packet_v1"

    // Local fallback conflict-resolution key
    const val KEY_PENDING_LOCAL_SYNC = "pending_local_sync"

    // Legacy individual keys (retained for backward-compatible read fallback only)
    const val KEY_ENABLED = "enabled"
    const val KEY_LAT = "latitude"
    const val KEY_LNG = "longitude"
    const val KEY_ALT = "altitude"
    const val KEY_ACCURACY = "accuracy"
    const val KEY_SPEED = "speed"
    const val KEY_BEARING = "bearing"
    const val KEY_JITTER_ENABLED = "jitter_enabled"
    const val KEY_TARGET_PACKAGES = "target_packages"
    const val KEY_GMS_PASSTHROUGH_PACKAGES = "gms_passthrough_packages"
    const val KEY_BLOCK_CELL_INFO = "block_cell_info"
    const val KEY_BLOCK_WIFI_SCAN = "block_wifi_scan"
    const val KEY_BLOCK_NMEA = "block_nmea"
    const val KEY_SPOOF_SYSTEM_NLP = "spoof_system_nlp"
    const val KEY_PIXEL_CAMERA_REAL_GPS = "pixel_camera_real_gps"
    const val KEY_PIXEL_CAMERA_WIFI_ASSIST = "pixel_camera_wifi_assist"
    const val KEY_APP_OVERRIDE_PREFIX = "app_override_"

    // Local UI-only keys
    const val KEY_COORD_SYSTEM = "coord_system"
    const val KEY_TILE_PROVIDER = "tile_provider"
    const val KEY_FAVORITES_JSON = "favorites_json"
    const val KEY_WAYPOINTS_JSON = "waypoints_json"
    const val KEY_SPEED_MPS = "route_speed_mps"
    const val KEY_LOOP_MODE = "route_loop_mode"
    const val KEY_JOYSTICK_OPACITY = "joystick_opacity"
    const val KEY_JOYSTICK_SIZE = "joystick_size"
    const val KEY_DARK_MODE_OVERRIDE = "dark_mode_override" // -1 = system, 0 = light, 1 = dark
    const val KEY_DEFAULT_SEARCH_PROVIDER = "default_search_provider"
    const val KEY_AMAP_API_KEY = "amap_api_key"
    const val KEY_TENCENT_API_KEY = "tencent_api_key"
    const val KEY_BAIDU_API_KEY = "baidu_api_key"

    // Google Maps Platform runtime credentials. These are local UI settings and are
    // intentionally excluded from the shared Xposed config snapshot/remote prefs.
    const val KEY_GOOGLE_MAPS_API_KEY = "google_maps_api_key"
    const val KEY_GOOGLE_PLACES_API_KEY = "google_places_api_key"
    const val KEY_GOOGLE_SHARED_KEY_MODE = "google_shared_key_mode"

    // Encrypted-at-rest variants used by the repository's Android Keystore wrapper.
    const val KEY_GOOGLE_MAPS_API_KEY_SECURE = "google_maps_api_key_secure"
    const val KEY_GOOGLE_PLACES_API_KEY_SECURE = "google_places_api_key_secure"
    const val GOOGLE_KEYSTORE_ALIAS = "aeroloc_google_api_keys"
    const val LOCAL_UI_SCHEMA_VERSION = 2
    const val KEY_LOCAL_UI_SCHEMA_VERSION = "local_ui_schema_version"

    // Default location: Beijing (39.9042, 116.4074) as a neutral recognizable WGS-84 point
    const val DEFAULT_LAT = 39.904200
    const val DEFAULT_LNG = 116.407400
    const val DEFAULT_ALT = 43.5
    const val DEFAULT_ACCURACY = 5.0f
}
