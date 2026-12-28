# Third-Party Notices

AegisLoc is an independently maintained project derived from [Tomorisuki2333/AeroLoc](https://github.com/Tomorisuki2333/AeroLoc). It retains the applicable upstream copyright and license obligations.

AegisLoc itself is licensed under the GNU General Public License v3.0 (see [LICENSE](LICENSE)), Copyright (C) 2026 Tomorisuki2333.

AegisLoc uses the following third-party components. Each keeps its own license and copyright; the full texts are available in the linked upstream repositories and, for the components listed in the APK, under `META-INF/` inside the APK.

| Component | Use | License | Upstream |
|---|---|---|---|
| libxposed API 102 | Modern Xposed module API (compileOnly) | Apache-2.0 | https://github.com/libxposed/api |
| libxposed service 102 | Module <-> framework service, RemotePreferences (bundled) | Apache-2.0 | https://github.com/libxposed/service |
| Google Places SDK for Android 6.1.0 | Optional Google Places Text Search (New) (bundled) | Google Maps Platform Terms of Service | https://developers.google.com/maps/documentation/places/android-sdk |
| AndroidX (Compose UI/Foundation/Material3/Animation, Core KTX, Activity, Lifecycle, DynamicAnimation) | App framework (bundled) | Apache-2.0 | https://developer.android.com/jetpack/androidx |
| Kotlin standard library, kotlinx.coroutines | Language runtime (bundled) | Apache-2.0 | https://github.com/JetBrains/kotlin, https://github.com/Kotlin/kotlinx.coroutines |
| JUnit 4 / org.json / kotlinx-coroutines-test | Unit tests only, not shipped | JUnit: EPL-1.0; org.json: see https://github.com/stleary/JSON-java; coroutines-test: Apache-2.0 | - |

## Notes

- Google Maps Platform is optional and uses the network at runtime. Google Roadmap tiles are served by the Map Tiles API; place search is provided by Places API (New) through the Places SDK for Android. A Google Cloud project with billing enabled and the relevant APIs enabled is required.
- Google API keys are entered by the user at runtime and are not bundled in the APK, committed to this repository, or included in exported configuration. Apply API restrictions appropriate for each service and follow Google's key security guidance.
- Google Roadmap must retain the Google Maps logo and the dynamic attribution returned by the Map Tiles API. Google tiles are not included in AegisLoc's offline data or long-term cache. Requests and data remain subject to the [Google Maps Platform Terms of Service](https://cloud.google.com/maps-platform/terms/), [Map Tiles API policies](https://developers.google.com/maps/documentation/tile/policies), and [Places SDK attribution requirements](https://developers.google.com/maps/documentation/places/android-sdk/policies).
- Map data from OpenStreetMap, AMap, Tencent Map, Baidu Map, Google Maps Platform and the Nominatim / AMap / Tencent / Baidu WebService search APIs is fetched over the network at runtime and is not distributed with AegisLoc. Follow each provider's usage policies and attribution requirements.
- Test-only dependencies are not part of the distributed APK.
