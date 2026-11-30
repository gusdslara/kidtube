# Third-party notices

KidTube bundles the following open-source components in its APK. Their full license texts are
distributed with each artifact (Maven Central / Google Maven / JitPack) and at the links below.

| Component | Used for | License |
|---|---|---|
| [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) v0.27.1 | YouTube search, video pages and stream extraction without an API key | GPL-3.0 |
| [Jetpack Compose, Material 3, AndroidX core/lifecycle/activity](https://developer.android.com/jetpack/androidx) | UI | Apache-2.0 |
| [AndroidX Room](https://developer.android.com/jetpack/androidx/releases/room), [DataStore](https://developer.android.com/jetpack/androidx/releases/datastore) | Local database, parental settings | Apache-2.0 |
| [AndroidX WorkManager](https://developer.android.com/jetpack/androidx/releases/work) | Background, resumable downloads | Apache-2.0 |
| [Dagger Hilt](https://github.com/google/dagger), AndroidX Hilt | Dependency injection | Apache-2.0 |
| [kotlinx.serialization](https://github.com/Kotlin/kotlinx.serialization) | JSON for the app-client fallback | Apache-2.0 |
| [AndroidX Media3 / ExoPlayer](https://github.com/androidx/media) (exoplayer, hls, okhttp, session, ui) | All playback: streams, downloads, device videos; media keys | Apache-2.0 |
| [AndroidX WebKit](https://developer.android.com/jetpack/androidx/releases/webkit) | Hosts YouTube's player for "made for kids" videos (SABR session, IFrame fallback) | Apache-2.0 |
| [OkHttp](https://github.com/square/okhttp) | HTTP client | Apache-2.0 |
| [googlevideo](https://github.com/LuanRT/googlevideo) (ported, not bundled) | SABR protocol: message field numbers and the request loop of `SabrMedia` | MIT |
| [Coil](https://github.com/coil-kt/coil) | Thumbnails | Apache-2.0 |
| [ZXing](https://github.com/zxing/zxing) | QR code for the Parents' panel | Apache-2.0 |
| [NanoHTTPD](https://github.com/NanoHttpd/nanohttpd) | Local web server for the Parents' panel | BSD-3-Clause |
| [Kotlin, kotlinx.coroutines](https://github.com/Kotlin/kotlinx.coroutines) | Language runtime | Apache-2.0 |
| [desugar_jdk_libs](https://github.com/google/desugar_jdk_libs) | `java.nio`/`java.time` on older Android | GPL-2.0 with Classpath Exception |

Because NewPipeExtractor is GPL-3.0, KidTube as a whole is distributed under **GPL-3.0** (see `LICENSE`).

Since 2.0 KidTube plays the streams it extracts itself (NewPipeExtractor, plus YouTube's iOS/Android
app clients for videos NewPipe cannot play) with Media3. Videos whose plain streams YouTube serves only in
part ("made for kids" ones) are streamed over SABR with the session of YouTube's own mobile player,
opened briefly in a hidden WebView. When that fails they play in YouTube's IFrame embedded player. Parents are responsible for complying with the terms of the services they use.

## Trademarks

YouTube, YouTube Kids, Google, Android and Android TV are trademarks of Google LLC; Fire TV is a
trademark of Amazon; Roku is a trademark of Roku, Inc.; Smart View is a trademark of Samsung.
KidTube is an independent project and is **not affiliated with, endorsed or sponsored by** any of them.
