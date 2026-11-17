# Architecture

Clean Architecture + MVVM, four Gradle modules (not the 13 in the original brief - see decision below).

```
app ──► data ──► core ◄── media-engine
 └────────────────►│            ▲
 └─────────────────────────────┘
```
`core` depends on nothing Android. `media-engine` and `data` implement interfaces declared in `core`. `app` wires everything with Hilt.

## Key decisions
- **Engine behind an interface.** `core.engine.PlayerEngine` + `PlayerState` (a `StateFlow`). UI and `PlaybackCoordinator` never import LibVLC. `LibVlcPlayerEngine` is the sole implementation; tests use a `FakePlayerEngine` *test double of the interface* (not a playback implementation and not shipped).
- **`PlaybackCoordinator` (core, pure Kotlin)** owns the queue, resume, A-B repeat, sleep timer, history writes, subtitle auto-load and the **one-shot software decoder fallback** (`DecoderFallbackPolicy`): only in *Automatic* mode, only once per media, never in *Hardware only*.
- **`PlaybackSession` (app singleton)** owns the single live playback so it outlives `PlayerActivity` (PiP, rotation via `configChanges`, opt-in background audio). `PlayerActivity` closes the session on back/close; leaving with Home keeps it only when background audio is enabled.
- **Sources.** `content://` URIs are opened by the app as file descriptors (`SourceResolverImpl`) and handed to LibVLC as `DescriptorSource`; LibVLC is never asked to resolve `content://` itself. Descriptors are closed via `onClose` when the engine releases.
- **Library.** MediaStore for the default scan, SAF trees for user-chosen folders. One scan at startup + manual refresh; there is no background watcher or service. SAF metadata (duration) is read lazily in batches of 25; unreadable files are marked `-1` so they are not retried forever. Search/sort/hidden filtering are done in SQL (`VideoQueryBuilder`, parameter-bound, LIKE-escaped).
- **Large libraries.** Lists are `LazyColumn`/`LazyVerticalGrid` with stable keys; thumbnails decode with a 3-way semaphore, 1/8-heap LRU + 200 MB disk cache. Paging 3 was deliberately **not** added: queries return entity rows only (no blobs); revisit if profiling shows list materialisation cost at very large scale. This is **unmeasured**.
- **Vault.** Passphrase -> PBKDF2-HMAC-SHA256 (600k) -> KEK wraps a random 256-bit DEK; the result is wrapped again by an Android Keystore AES key. Files use chunked AES-256-GCM (64 KiB chunks, per-chunk nonce + AAD binding index and size) so playback can seek and tampering/truncation/reordering is detected. Playback decrypts on demand through `StorageManager.openProxyFileDescriptor` - no plaintext is written to disk and no thumbnails are generated for vault items. Names are stored encrypted. Vault playback is never recorded in history.
  - *Deviation from preferred defaults:* Argon2id was not used because it needs a native-library dependency; PBKDF2 ships with the platform. Argon2 can replace the KDF later (the key file has a version byte).
  - *Limitations (documented, not hidden):* originals are **not** deleted on import (data-loss safety); flash storage and filesystem journaling make true secure erase impossible - "delete" removes the encrypted file, and *Erase vault* destroys the key (crypto-erase); the DEK lives in memory while unlocked and the JVM cannot guarantee zeroisation; the vault does not auto-lock on a timer yet.
- **Settings** via DataStore Preferences; `SettingsRepository.current` is a `StateFlow` so the non-suspending coordinator can read a snapshot.
- **No destructive Room migrations**; schema export is on.

## Module decision
The brief asked for 13 modules; the follow-up brief said not to create modules to inflate structure. Four modules enforce the boundaries that matter (pure logic / engine / persistence / UI). Feature modules (`feature-*`) would add Gradle configuration time and cross-module plumbing without isolating anything not already isolated by packages. Splitting later is mechanical.

## Threading
`PlayerEngine` methods are main-thread only (LibVLC events are re-posted to the main looper). Repositories use `Dispatchers.IO`. The PBKDF2 derivation runs on `Dispatchers.Default`.
