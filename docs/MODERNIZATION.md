# KidTube 2.0 — modernization plan

Scope: Android only (phones/tablets + Android TV / Fire TV), package `com.kidstv.app`, Kotlin.
No iOS, desktop, web or watch versions.

## Goals

1. **Ad-free playback of any video.** Replace the YouTube IFrame/WebView player (shows ads, refuses
   videos with embedding disabled) with our own Media3/ExoPlayer player fed by our own extraction.
2. **Download any video**, including "made for kids" ones that NewPipe alone refuses today.
3. **Keep every kid-safety rule**: parents' PIN, numbered channels, the child only sees what parents
   added, no YouTube search/recommendations/comments for the child.
4. **Senior-grade codebase**: current toolchain, modules, DI, unidirectional data flow, tests, lint, CI.
5. **No data loss**: v1.3.1 (release-signed) updates in place; Room migrations keep channels, videos,
   history and downloads.

## Toolchain (latest stable, Nov 2026)

| | Today | Target |
|---|---|---|
| Gradle / AGP | 8.11.1 / 8.9.1 | 9.9.2 / 9.5.2 (built-in Kotlin) |
| Kotlin / KSP | 2.1.20 | 2.4.21 / KSP2 |
| Compose BOM | 2025.02.00 | 2026.11.01 |
| compile/target SDK | 36 / 35 | 37 / 36 (min stays 26) |
| Media3 | 1.5.1 | 1.11.1 (+ session, dash, hls) |
| Room | 2.7.1 | 2.8.5 (KSP, exported schemas, migration tests) |
| DI | manual singletons | Hilt 2.60.1 (+ hilt-work, hilt-navigation-compose) |
| Settings/PIN | SharedPreferences | DataStore 1.3.0 (PIN hash stays PBKDF2/salted) |
| Navigation | hand-rolled state | Navigation Compose 2.10 type-safe routes |
| Images | Coil 2.7 | Coil 3.6 |
| OkHttp | 4.12 | 5.5 |
| Downloads | custom thread manager | WorkManager 2.12 (foreground, resumable, constraints) |
| TV UI | phone Material on TV | `androidx.tv:tv-material` 1.1 for the TV shell |

Static analysis: Android Lint (warnings as errors on new code, baseline for the rest) + ktlint via
Spotless. Baseline Profile module for startup/scroll performance. R8 on for release.

## Module layout

```
build-logic/              convention plugins (android app/library, compose, hilt, room, test)
app/                      Application, MainActivity, nav graph, phone vs TV entry
core/model/               pure Kotlin models (Video, Channel, Download, Playback…)
core/common/              dispatchers, Result, time/format utils
core/database/            Room DB, DAOs, entities, migrations 1→N, schema JSON
core/datastore/           parental settings, PIN, preferences (DataStore)
core/youtube/             extraction: NewPipeExtractor + app-client fallback (ported from
                          Ultratube's android/media PlayerFallback/Catalog, typed models,
                          no JSONObject at the API surface), search, stream resolution
core/player/              Media3 ExoPlayer + MediaSessionService, merged DASH video+audio,
                          local files, kid controls, external display/Cast-free mirroring
core/download/            WorkManager downloader, mux (Media3 Transformer/MediaMuxer), storage quota
core/data/                repositories (single source of truth = Room), recommender
core/designsystem/        theme tokens, KidTube logo, shared components (phone + TV)
core/network/             local server (NanoHTTPD) + NSD for the Parents' panel and TV remote
feature/kid-home/         child's home, channels, guide
feature/watch/            player screen, mini-player, fullscreen, queue
feature/parents/          PIN gate, parent search, add/download, likes & insights, settings
feature/tv-remote/        connect to TV, TV-only mode, Parents' panel QR
baselineprofile/          macrobenchmark + baseline profile generator
```

Each feature: `Route` (stateful, ViewModel) + `Screen` (stateless, previewable) + `UiState`/`UiEvent`,
ViewModels expose `StateFlow`, repositories expose `Flow`. The current 1,018-line `KidsTvViewModel` and
2,346-line `MobileAppShell` are split along these lines.

## Playback and extraction

- `StreamResolver` tries NewPipe first; on "unavailable"/age/kids restrictions it asks the YouTube
  iOS/Android app clients (direct URLs) — same technique that works in Ultratube today.
- Player gets separate video + audio (DASH) merged in ExoPlayer, up to 1080p on Wi-Fi / 480p on
  mobile data (setting), HLS for live. Resolved URLs cached until they expire (~6 h).
- Downloaded file always wins over streaming. Failed resolution shows a friendly kid-safe error
  and skips to the next video after a few seconds (current behaviour on TV).
- Kid controls stay: no seeking, big pause, "Episode X of N", queue when paused, landscape fullscreen.

## Testing

- Unit: repositories, recommender, stream selection, URL parsing, PIN, ViewModels (Turbine, coroutines-test).
- Room migration tests from the real v1.3.1 schema.
- Robolectric for DataStore/WorkManager; extractor live tests behind `KIDTUBE_LIVE_TESTS=true`.
- Compose UI tests for the PIN gate and kid player controls.
- CI: lint + ktlint + unit tests + assembleRelease on every PR; release on tags.

## Delivery

Branch `modernize/v2`, small commits per step (toolchain → modules/DI → data → extraction/player →
downloads → features → TV → tests/CI), PR into `main`, release **v2.0.0** signed with the existing
release key (updates v1.3.1 in place).

Risk: YouTube changes break extraction from time to time; the client list in `core/youtube` is the one
place to update (same as Ultratube).
