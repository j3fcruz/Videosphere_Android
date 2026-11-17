# Vault playback — physical-device test procedure (F-03)

**Status: NOT VERIFIED.** Nothing in this repository shows that LibVLC can play through
`StorageManager.openProxyFileDescriptor`. This document is the procedure that decides it. There is deliberately **no
plaintext fallback** (decrypting to a cache file would defeat the vault); if the procedure fails, the correct result is
"vault playback does not work yet", to be fixed by changing the engine hand-off, not by weakening storage.

## What is already prepared in code
- `VaultRepositoryImpl.openPlaintextDescriptor` serves decrypted bytes on demand through a proxy fd, and records
  per-session counters in `ProxyReadStats` (reads, bytes, errors, EOF reads, non-sequential reads, backward seeks,
  max offset, plain size, last error class). Counters never contain keys, names or content.
- Debug builds log one line when the descriptor is released: `adb logcat -s VaultProxy`.
- `VaultProxyDescriptorTest` (data, androidTest) checks the **Android side only**: correct plaintext, random access,
  EOF and size through the proxy fd, without LibVLC.

## Procedure (arm64 phone, Android 10+; repeat on one Android 8/9 device if available)
1. Install the debug universal APK. Prepare files: `tools/generate_samples.sh`, then pick `mp4_h264_aac.mp4`,
   an MKV and a 1 GB+ file if possible; copy to the device (`adb push` to `/sdcard/Movies/`).
2. Run `.\gradlew.bat :data:connectedDebugAndroidTest --tests "*VaultProxyDescriptorTest"` (needs a device).
   Record pass/fail. If this fails, stop: the Android proxy-fd mechanism itself is the problem.
3. In the app: Vault → create vault → `+` → import the MP4. Keep `adb logcat -s VaultProxy:D AndroidRuntime:E` open.
4. Tap the item. Record: does video render, does audio play, does it start within ~3 s?
5. Seek forward, backward, to the end; pause/resume; rotate; enter PiP; background and return.
6. Close the player. Read the `VaultProxy …` log line. Interpret:
   - `errors>0` → read the `lastError` class; exceptions are mapped to EIO for LibVLC.
   - `reads=0` → LibVLC never read from the descriptor (it may have rejected the fd before opening — look for
     `libvlc`/`VLC` errors in logcat).
   - `backSeeks=0` while seeking worked → LibVLC is using its own cache; fine. `backSeeks>0` with errors=0 → random
     access works.
7. Repeat steps 3–6 with the MKV and the large file; note memory (`adb shell dumpsys meminfo com.patronhubdevs.videosphere.debug`).
8. Screenshot check (F-02): during vault playback take a screenshot and open Recents — both must be blank/black.
9. Lock vault → player behaviour while locked; kill the app mid-import and relaunch → unlock → confirm recovery
   (`VaultRecoveryInstrumentedTest` covers the logic).

## Recording results
Add one row per device/file to this table. Only mark PASS when it was observed on that device.

| Date | Device / Android | File | Renders | Audio | Seek | Errors in log | Result |
|---|---|---|---|---|---|---|---|
| — | — | — | — | — | — | — | NOT RUN |

## If LibVLC cannot read the proxy fd
Do not add a cache-file fallback. Options to evaluate, all keeping plaintext off disk: (a) hand LibVLC a
`libvlc_media_open_cb` custom-callback media (needs API support not exposed in the 3.6.0 Java wrapper — verify with
`tools/dump_libvlc_api.ps1`); (b) a loopback-free in-process data source if a different engine is acceptable;
(c) document that vault playback is unsupported on that device class.
