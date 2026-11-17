# Codec & container compatibility

> **Read this first.** VideoSphere does **not** claim universal compatibility.
> Support depends on the codec *profile* inside a file, the device SoC (for hardware decoding), the LibVLC build in use, and DRM.
> **No file in this matrix has been played on a physical device yet.** The "Device result" column is `NOT TESTED` until
> `tools/push_samples.sh` + `CompatibilityMatrixTest` have been run on real hardware and the CSV it writes has been reviewed.
> Never replace `NOT TESTED` with a guess.

## How this matrix is produced

1. `tools/generate_samples.sh` creates synthetic 5-second clips with ffmpeg and probes each one with `ffprobe` (columns 2-5 below are **probe output, not assumptions**).
2. `tools/push_samples.sh` copies them to a device; `CompatibilityMatrixTest` (media-engine, instrumented) plays each in **Automatic** and **Software** decoder mode and writes `matrix_<model>_api<N>.csv`.
3. Results from at least one low-end and one flagship device must be pasted into the *Device result* columns with the device model and Android version.

Synthetic test patterns prove container/decoder support only. They say nothing about odd real-world files (VFR, broken indexes, unusual profiles).

## Sample matrix (sample generation verified; playback NOT TESTED)

| Sample | Container (ffprobe) | Video | Audio | Device result (Auto) | Device result (SW) | Notes |
|---|---|---|---|---|---|---|
| `3gp_h263_aac.3gp` | mov | h263 | aac | NOT TESTED | NOT TESTED | H.263 legacy. |
| `3gp_h264_aac.3gp` | mov | h264 (High) | aac | NOT TESTED | NOT TESTED |  |
| `asf_wmv2_wmav2.asf` | asf | wmv2 | wmav2 | NOT TESTED | NOT TESTED | Legacy. |
| `audio_aac.m4a` | mov | - | aac | NOT TESTED | NOT TESTED |  |
| `audio_ac3.ac3` | ac3 | - | ac3 | NOT TESTED | NOT TESTED |  |
| `audio_eac3.eac3` | eac3 | - | eac3 | NOT TESTED | NOT TESTED |  |
| `audio_flac.flac` | flac | - | flac | NOT TESTED | NOT TESTED |  |
| `audio_mp3.mp3` | mp3 | - | mp3 | NOT TESTED | NOT TESTED |  |
| `audio_opus.opus` | ogg | - | opus | NOT TESTED | NOT TESTED |  |
| `audio_vorbis.ogg` | ogg | - | vorbis | NOT TESTED | NOT TESTED |  |
| `audio_wav.wav` | wav | - | pcm_s16le | NOT TESTED | NOT TESTED |  |
| `avi_divx_mp3.avi` | avi | mpeg4 (Simple Profile) | mp3 | NOT TESTED | NOT TESTED |  |
| `avi_xvid_mp3.avi` | avi | mpeg4 (Simple Profile) | mp3 | NOT TESTED | NOT TESTED |  |
| `bad_corrupt_middle.mp4` | mov | h264 (High) | aac | NOT TESTED | NOT TESTED | Header valid, payload damaged: may play with glitches. |
| `bad_random_data.mkv` | unprobeable | (damaged on purpose) | (damaged on purpose) | NOT TESTED | NOT TESTED |  |
| `bad_truncated_half.mp4` | unprobeable | (damaged on purpose) | (damaged on purpose) | NOT TESTED | NOT TESTED | Partial download (moov atom missing): expected to fail with a clear error. |
| `bad_truncated_header.mp4` | unprobeable | (damaged on purpose) | (damaged on purpose) | NOT TESTED | NOT TESTED |  |
| `bad_zero_bytes.mp4` | unprobeable | (damaged on purpose) | (damaged on purpose) | NOT TESTED | NOT TESTED |  |
| `flv_flv_mp3.flv` | flv | flv1 | mp3 | NOT TESTED | NOT TESTED |  |
| `flv_h264_aac.flv` | flv | h264 (High) | aac | NOT TESTED | NOT TESTED |  |
| `m2ts_h264_ac3.m2ts` | mpegts | h264 (High) | ac3 | NOT TESTED | NOT TESTED |  |
| `mkv_av1_opus.mkv` | matroska | av1 (Main) | opus | NOT TESTED | NOT TESTED | See AV1 note. |
| `mkv_h264_ac3.mkv` | matroska | h264 (High) | ac3 | NOT TESTED | NOT TESTED |  |
| `mkv_h264_dts.mkv` | matroska | h264 (High) | dts | NOT TESTED | NOT TESTED | DTS is software-decoded by LibVLC; passthrough not implemented. |
| `mkv_h264_flac.mkv` | matroska | h264 (High) | flac | NOT TESTED | NOT TESTED |  |
| `mkv_hevc_eac3.mkv` | matroska | hevc (Main) | eac3 | NOT TESTED | NOT TESTED | E-AC-3 software decode; Atmos objects are not rendered. |
| `mkv_hevc_hdr10_synthetic.mkv` | matroska | hevc (Main 10) | aac | NOT TESTED | NOT TESTED | HDR10 signalling only (synthetic). Whether HDR output engages is device/engine dependent and UNVERIFIED. |
| `mkv_multi_audio_subs.mkv` | matroska | h264 (High) | aac | NOT TESTED | NOT TESTED | 2 audio + 2 embedded SRT tracks; used for track-selection tests. |
| `mkv_vp8_vorbis.mkv` | matroska | vp8 | vorbis | NOT TESTED | NOT TESTED |  |
| `mkv_vp9_opus.mkv` | matroska | vp9 (Profile 0) | opus | NOT TESTED | NOT TESTED |  |
| `mov_h264_aac.mov` | mov | h264 (High) | aac | NOT TESTED | NOT TESTED |  |
| `mp4_av1_aac.mp4` | mov | av1 (Main) | aac | NOT TESTED | NOT TESTED | AV1 hardware decode only on newer SoCs; otherwise software (dav1d) - can be slow at high resolutions. |
| `mp4_h264_aac.mp4` | mov | h264 (High) | aac | NOT TESTED | NOT TESTED |  |
| `mp4_h264_high10.mp4` | mov | h264 (High 10) | aac | NOT TESTED | NOT TESTED | Hi10P: most phone hardware decoders reject it; expect software fallback. |
| `mp4_hevc_aac.mp4` | mov | hevc (Main) | aac | NOT TESTED | NOT TESTED |  |
| `mp4_hevc_main10.mp4` | mov | hevc (Main 10) | aac | NOT TESTED | NOT TESTED | 10-bit HEVC: hardware support varies by SoC. |
| `mp4_movtext.mp4` | mov | h264 (High) | aac | NOT TESTED | NOT TESTED |  |
| `mp4_mpeg4_aac.mp4` | mov | mpeg4 (Simple Profile) | aac | NOT TESTED | NOT TESTED |  |
| `mpeg_mpeg2_mp2.mpeg` | mpeg | mpeg2video (Main) | mp2 | NOT TESTED | NOT TESTED |  |
| `mpg_mpeg2_mp2.mpg` | mpeg | mpeg2video (Main) | mp2 | NOT TESTED | NOT TESTED |  |
| `mts_h264_ac3.mts` | mpegts | h264 (High) | ac3 | NOT TESTED | NOT TESTED |  |
| `ogv_theora_vorbis.ogv` | ogg | theora | vorbis | NOT TESTED | NOT TESTED |  |
| `partial_download.ts` | mpegts | h264 (High) | aac | NOT TESTED | NOT TESTED | TS tolerates truncation: expected to play what exists. |
| `ts_h264_aac.ts` | mpegts | h264 (High) | aac | NOT TESTED | NOT TESTED |  |
| `ts_mpeg2_mp2.ts` | mpegts | mpeg2video (Main) | mp2 | NOT TESTED | NOT TESTED |  |
| `vob_mpeg2_ac3.vob` | mpeg | mpeg2video (Main) | ac3 | NOT TESTED | NOT TESTED |  |
| `webm_av1_opus.webm` | matroska | av1 (Main) | opus | NOT TESTED | NOT TESTED | See AV1 note. |
| `webm_vp8_vorbis.webm` | matroska | vp8 | vorbis | NOT TESTED | NOT TESTED |  |
| `webm_vp9_opus.webm` | matroska | vp9 (Profile 0) | opus | NOT TESTED | NOT TESTED |  |
| `wmv_wmv2_wmav2.wmv` | asf | wmv2 | wmav2 | NOT TESTED | NOT TESTED | Legacy WMV2; WMV3/VC-1 not generated here (no encoder). |

## Targets with NO generated sample

| Target | Why | What is needed |
|---|---|---|
| **RMVB / RealMedia (RV40, RA)** | ffmpeg has an `rm` muxer but **no RealVideo encoder**, so a genuine RMVB cannot be synthesised here. | Supply real `.rmvb` files. LibVLC has RealMedia demuxing, but support for RV30/RV40 depends on the build and is **UNVERIFIED**. |
| WMV3 / VC-1 / WMA Pro | No encoder in this ffmpeg. | Real files. |
| MPEG-1, DivX 3 (MS-MPEG4v3), Xvid in MKV | Not generated. | Add to the script if needed. |
| Dolby Vision, HDR10+ | Needs real mastered material. | Real files; DV profile 5/7 usually degrades to its base layer or fails. |
| TrueHD, DTS-HD MA, Atmos objects | No encoder. | Real files; expect core-only or no decode. |
| ISO/BluRay/DVD folders, protected media | Out of scope. | - |

## Subtitles

| Format | Fixture | Status |
|---|---|---|
| SRT | `mp4_h264_aac.srt`, `.en.srt` | Auto-match logic unit-tested (`SubtitleMatcher`); engine load asserted on device test (**not yet run**) |
| ASS/SSA | `mp4_h264_aac.ass` | Load recorded by `EnginePlaybackTest` (not yet run) |
| WebVTT | `mp4_h264_aac.vtt` | same |
| SAMI (.smi) | `mp4_h264_aac.smi` | same |
| MicroDVD (.sub) | `mp4_h264_aac.sub` | same. `.sub/.idx` VobSub pairs need the `.idx` and are not generated |
| Embedded (SRT in MKV, mov_text in MP4) | `mkv_multi_audio_subs.mkv`, `mp4_movtext.mp4` | same |

Auto-detection of subtitle files next to a video only works where Android lets the app list the folder, i.e. **folders the user added through the folder picker (Storage Access Framework)**. Scoped storage hides `.srt` files from MediaStore, so videos found only through MediaStore get no auto-detected subtitles; use *Load subtitle file...* in the player.

## Known limitations (design-level, not test results)

- **DRM:** Widevine/PlayReady/FairPlay-protected files are not decodable. VideoSphere does not circumvent DRM.
- **Hardware decoding:** depends on the device's `MediaCodec` implementations. *Automatic* mode retries once in software after a failure; *Hardware only* never falls back and reports the error.
- **HDR:** the app does not tone-map or enable HDR output itself. Whether an HDR10 stream is shown in HDR is decided by LibVLC/the display pipeline and is **UNVERIFIED**.
- **Audio passthrough** (DTS/AC-3/E-AC-3 to an AV receiver) is not implemented; those codecs are decoded to PCM.
- **Seek preview thumbnails** on the seek bar are **not implemented** (the requirement said "where practical"; it was not practical without a second decoder instance).
- **Frame-by-frame** stepping uses LibVLC `nextFrame()`; works while paused on seekable local files, accuracy varies by codec.
- **Subtitle style** (size/colour/bold/margin) is applied through LibVLC instance options, so it takes effect from the **next video opened**, not live. Option names are **UNVERIFIED** against the LibVLC version in use.
- **Network streams** are not supported: the app declares no `INTERNET` permission by design.
- **Vault playback** uses an Android proxy file descriptor that decrypts on demand; compatibility with LibVLC is **UNVERIFIED** (see TESTING.md).
- Non-seekable `content://` providers (some cloud-backed document providers) may not play because playback needs a seekable descriptor.
