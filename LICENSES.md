# Licences and distribution audit

> **Audit status: NOT PERFORMED.** The authoring environment could not download LibVLC or any dependency, so no AAR, POM, native library or licence file was inspected. Everything below is either (a) a procedure to run on the first connected build or (b) general knowledge explicitly labelled *unverified*. Do not ship until the checklist at the bottom is complete. This is engineering guidance, not legal advice; have counsel review the LGPL approach before release.

## This project
Licence of VideoSphere's own source: **not chosen here** (owner's decision). Do not copy code from the VLC for Android *application* (GPL) into this repository. This project contains no VLC application code; it only calls the public LibVLC Java API.

## LibVLC (playback engine)
- *Unverified from memory:* libvlc/libvlccore are LGPL-2.1-or-later, while the VLC applications are GPL. Confirm in the artifact's POM and on videolan.org for the exact version used.
- The AAR bundles many native libraries (VLC modules and third-party decoders such as FFmpeg/libavcodec, dav1d, etc.). **Each one has its own licence and the build may be configured LGPL or GPL.** A GPL-only module inside the AAR would change what you may ship. This must be checked per `.so`, not assumed.
- **LGPL obligations to satisfy (verify each):**
  1. Ship the LGPL text and copyright notices with the app (a licences screen/page; Settings -> About currently shows a short notice only - extend it with the full text from the artifact).
  2. Link dynamically - LibVLC is used as a separate `.so`; do not statically merge it.
  3. Let users replace the library and run the modified app. For an Android app this practically means either publishing VideoSphere's source/build files (simplest) or providing relinkable object files; `jniLibs.useLegacyPackaging = true` keeps native libs as separate extractable files. **Counsel should confirm** which route you use.
  4. Provide or offer the corresponding source of the exact LibVLC build you ship (link to the matching VideoLAN source tag, or host a copy).
  5. Do not restrict reverse engineering for debugging modifications in your EULA.

## Other dependencies (all *unverified*; expected Apache-2.0)
Kotlin & kotlinx.coroutines, AndroidX (Core, Activity, Lifecycle, Navigation, DataStore, Room), Jetpack Compose + Material 3 + Material Icons Extended, Hilt/Dagger. Generate the authoritative list with `./gradlew :app:dependencies --configuration releaseRuntimeClasspath` and read each POM. No analytics/ads/crash SDKs are present (and none must be added).

## Codecs and patents
The app bundles **no codecs of its own**. Software decoders arrive inside LibVLC; hardware decoders are the device's. Patent licensing for formats such as H.264/HEVC/AAC/AC-3/DTS/MPEG-2 can apply to distributors in some jurisdictions; this is a business/legal question that this repository does not resolve. AV1/VP8/VP9/Opus/Vorbis/FLAC are generally royalty-free (*unverified*). DRM-protected content is not supported and no DRM is circumvented.

## Test tooling
`tools/generate_samples.sh` uses a locally installed ffmpeg (which may include GPL encoders such as x264/x265) to create synthetic test patterns. The generated samples are git-ignored, are not part of the app, and contain no third-party content.

## Google Play checklist (all UNVERIFIED - read the live policy pages)
- **Target API level** must meet Play's current requirement (`vs.targetSdk`, currently set to 36 without verification).
- **Photo & video permissions policy:** `READ_MEDIA_VIDEO` requires a justification/declaration; a library-browsing player may qualify as core functionality, but apps with only one-off access are steered to the system picker. The app also works with no permission via the folder picker. Compliance is **unconfirmed**.
- **Foreground service:** declared type `mediaPlayback` (+ `FOREGROUND_SERVICE_MEDIA_PLAYBACK`); complete Play Console's foreground-service declaration.
- **Data safety form:** collects/shares nothing (no network permission). Confirm after the merged-manifest check.
- **64-bit:** `arm64-v8a` is included via LibVLC (confirm in the AAR). Upload an **AAB**.
- Content rating, privacy-policy URL (still needed even with no collection), and signing via Play App Signing.

## Mandatory checklist before release
- [ ] Resolve LibVLC artifact; record exact version + source URL.
- [ ] `unzip -l libvlc-all-*.aar`; list every `jni/<abi>/*.so`; identify licence of each (`strings`, upstream project, build flags); confirm **no GPL-only code**.
- [ ] Add full licence texts + third-party notices to the app (About -> Licences).
- [ ] Decide and document the LGPL relinking route (counsel).
- [ ] Re-run `tools/check_merged_manifest.sh` on the release manifest.
- [ ] Complete Play Console declarations listed above.
