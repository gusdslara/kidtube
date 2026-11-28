# Third-party notices

KidTube bundles the following open-source components in its APK. Their full license texts are
distributed with each artifact (Maven Central / Google Maven / JitPack) and at the links below.

| Component | Used for | License |
|---|---|---|
| [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) v0.27.1 | Parent-side YouTube search and downloads without an API key | GPL-3.0 |
| [Jetpack Compose, Material 3, AndroidX core/lifecycle/activity](https://developer.android.com/jetpack/androidx) | UI | Apache-2.0 |
| [AndroidX Room](https://developer.android.com/jetpack/androidx/releases/room) | Local database | Apache-2.0 |
| [AndroidX Media3 / ExoPlayer](https://github.com/androidx/media) | Playback of downloaded and local videos | Apache-2.0 |
| [AndroidX WebKit](https://developer.android.com/jetpack/androidx/releases/webkit) | Embedded YouTube player | Apache-2.0 |
| [OkHttp](https://github.com/square/okhttp) | HTTP client | Apache-2.0 |
| [Coil](https://github.com/coil-kt/coil) | Thumbnails | Apache-2.0 |
| [ZXing](https://github.com/zxing/zxing) | QR code for the Parents' panel | Apache-2.0 |
| [NanoHTTPD](https://github.com/NanoHttpd/nanohttpd) | Local web server for the Parents' panel | BSD-3-Clause |
| [Kotlin, kotlinx.coroutines](https://github.com/Kotlin/kotlinx.coroutines) | Language runtime | Apache-2.0 |
| [desugar_jdk_libs](https://github.com/google/desugar_jdk_libs) | `java.nio`/`java.time` on older Android | GPL-2.0 with Classpath Exception |

Because NewPipeExtractor is GPL-3.0, KidTube as a whole is distributed under **GPL-3.0** (see `LICENSE`).

Streaming playback uses the official **YouTube embedded player** (IFrame Player API), subject to the
[YouTube Terms of Service](https://www.youtube.com/t/terms).

## Trademarks

YouTube, YouTube Kids, Google, Android and Android TV are trademarks of Google LLC; Fire TV is a
trademark of Amazon; Roku is a trademark of Roku, Inc.; Smart View is a trademark of Samsung.
KidTube is an independent project and is **not affiliated with, endorsed or sponsored by** any of them.
