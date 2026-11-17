#!/usr/bin/env bash
# Generates a synthetic codec/container sample set with ffmpeg for the device test matrix.
# Output: samples/generated/*  and samples/generated/MANIFEST.csv (probed with ffprobe, not assumed).
# Usage: tools/generate_samples.sh [outdir]
# NOTE: samples are synthetic test patterns. They prove decoder/container support only; they do NOT prove
# behaviour on real-world files (odd profiles, broken indexes, DRM). Add real files for release testing.
set -u
OUT="${1:-$(dirname "$0")/../samples/generated}"
mkdir -p "$OUT"; OUT="$(cd "$OUT" && pwd)"
DUR=5
V="-f lavfi -i testsrc2=size=320x240:rate=25:duration=$DUR"
V43="-f lavfi -i testsrc2=size=352x288:rate=25:duration=$DUR"   # CIF: required by H.263 / MPEG-2 DVD-ish sizes
A="-f lavfi -i sine=frequency=440:duration=$DUR:sample_rate=48000"
FAILED=()

gen() { # name  inputs  codec-args...
  local name="$1" inputs="$2"; shift 2
  # shellcheck disable=SC2086
  if ffmpeg -hide_banner -loglevel error -y $inputs "$@" "$OUT/$name" 2>"$OUT/.err.$name"; then rm -f "$OUT/.err.$name"
  else echo "FAILED: $name ($(tail -1 "$OUT/.err.$name"))"; FAILED+=("$name"); rm -f "$OUT/$name"; fi
}

H264="-c:v libx264 -preset veryfast -pix_fmt yuv420p"
HEVC="-c:v libx265 -preset veryfast -pix_fmt yuv420p -x265-params log-level=error"

# --- video codec x container ---------------------------------------------------------------
gen mp4_h264_aac.mp4        "$V $A" $H264 -c:a aac -shortest
gen mp4_h264_high10.mp4     "$V $A" -c:v libx264 -preset veryfast -pix_fmt yuv420p10le -profile:v high10 -c:a aac -shortest   # Hi10P: many HW decoders reject it
gen mp4_hevc_aac.mp4        "$V $A" $HEVC -tag:v hvc1 -c:a aac -shortest
gen mp4_hevc_main10.mp4     "$V $A" -c:v libx265 -preset veryfast -pix_fmt yuv420p10le -x265-params log-level=error -tag:v hvc1 -c:a aac -shortest
gen mp4_av1_aac.mp4         "$V $A" -c:v libsvtav1 -preset 10 -pix_fmt yuv420p -c:a aac -shortest
gen mp4_mpeg4_aac.mp4       "$V $A" -c:v mpeg4 -c:a aac -shortest
gen mkv_h264_ac3.mkv        "$V $A" $H264 -c:a ac3 -shortest
gen mkv_hevc_eac3.mkv       "$V $A" $HEVC -c:a eac3 -shortest
gen mkv_vp9_opus.mkv        "$V $A" -c:v libvpx-vp9 -deadline realtime -cpu-used 8 -c:a libopus -shortest
gen mkv_av1_opus.mkv        "$V $A" -c:v libsvtav1 -preset 10 -c:a libopus -shortest
gen mkv_vp8_vorbis.mkv      "$V $A" -c:v libvpx -deadline realtime -c:a libvorbis -shortest
gen mkv_h264_flac.mkv       "$V $A" $H264 -c:a flac -shortest
gen mkv_h264_dts.mkv        "$V $A" $H264 -c:a dca -strict -2 -ar 48000 -shortest
gen avi_xvid_mp3.avi        "$V $A" -c:v libxvid -vtag XVID -c:a libmp3lame -shortest
gen avi_divx_mp3.avi        "$V $A" -c:v mpeg4 -vtag DIVX -c:a libmp3lame -shortest
gen mov_h264_aac.mov        "$V $A" $H264 -c:a aac -shortest
gen wmv_wmv2_wmav2.wmv      "$V $A" -c:v wmv2 -c:a wmav2 -shortest
gen asf_wmv2_wmav2.asf      "$V $A" -c:v wmv2 -c:a wmav2 -shortest
gen flv_flv_mp3.flv         "$V $A" -c:v flv -c:a libmp3lame -ar 44100 -shortest
gen flv_h264_aac.flv        "$V $A" $H264 -c:a aac -shortest
gen webm_vp8_vorbis.webm    "$V $A" -c:v libvpx -deadline realtime -c:a libvorbis -shortest
gen webm_vp9_opus.webm      "$V $A" -c:v libvpx-vp9 -deadline realtime -cpu-used 8 -c:a libopus -shortest
gen webm_av1_opus.webm      "$V $A" -c:v libsvtav1 -preset 10 -c:a libopus -shortest
gen mpeg_mpeg2_mp2.mpeg     "$V43 $A" -c:v mpeg2video -c:a mp2 -f mpeg -shortest
gen mpg_mpeg2_mp2.mpg       "$V43 $A" -c:v mpeg2video -c:a mp2 -f mpeg -shortest
gen vob_mpeg2_ac3.vob       "$V43 $A" -c:v mpeg2video -c:a ac3 -f vob -shortest
gen ts_h264_aac.ts          "$V $A" $H264 -c:a aac -f mpegts -shortest
gen mts_h264_ac3.mts        "$V $A" $H264 -c:a ac3 -f mpegts -shortest
gen m2ts_h264_ac3.m2ts      "$V $A" $H264 -c:a ac3 -f mpegts -shortest
gen ts_mpeg2_mp2.ts         "$V43 $A" -c:v mpeg2video -c:a mp2 -f mpegts -shortest
gen 3gp_h263_aac.3gp        "$V43 $A" -c:v h263 -c:a aac -ar 44100 -ac 1 -f 3gp -shortest
gen 3gp_h264_aac.3gp        "$V $A" $H264 -c:a aac -f 3gp -shortest
gen ogv_theora_vorbis.ogv   "$V $A" -c:v libtheora -c:a libvorbis -shortest

# --- HDR10-signalled stream (synthetic: correct signalling, not real mastered HDR) -----------
gen mkv_hevc_hdr10_synthetic.mkv "$V $A" -c:v libx265 -preset veryfast -pix_fmt yuv420p10le \
  -x265-params "log-level=error:colorprimaries=bt2020:transfer=smpte2084:colormatrix=bt2020nc:master-display=G(13250,34500)B(7500,3000)R(34000,16000)WP(15635,16450)L(10000000,1):max-cll=1000,400" \
  -c:a aac -shortest

# --- tracks & embedded subtitles ----------------------------------------------------------------
printf '1\n00:00:00,500 --> 00:00:02,000\nHello from SRT\n\n2\n00:00:02,500 --> 00:00:04,500\nSecond line\n' > "$OUT/sub_en.srt"
printf '1\n00:00:00,500 --> 00:00:02,000\nBonjour\n\n2\n00:00:02,500 --> 00:00:04,500\nDeuxieme ligne\n' > "$OUT/sub_fr.srt"
gen mkv_multi_audio_subs.mkv "$V $A -f lavfi -i sine=frequency=880:duration=$DUR:sample_rate=48000 -i $OUT/sub_en.srt -i $OUT/sub_fr.srt" \
  $H264 -c:a aac -c:s srt -map 0:v -map 1:a -map 2:a -map 3 -map 4 -metadata:s:a:0 language=eng -metadata:s:a:1 language=fra \
  -metadata:s:s:0 language=eng -metadata:s:s:1 language=fra -shortest
gen mp4_movtext.mp4 "$V $A -i $OUT/sub_en.srt" $H264 -c:a aac -c:s mov_text -map 0:v -map 1:a -map 2 -shortest

# --- external subtitle fixtures matched to mp4_h264_aac.mp4 -------------------------------------
cp "$OUT/sub_en.srt" "$OUT/mp4_h264_aac.srt"
cp "$OUT/sub_en.srt" "$OUT/mp4_h264_aac.en.srt"
ffmpeg -hide_banner -loglevel error -y -i "$OUT/sub_en.srt" "$OUT/mp4_h264_aac.ass" 2>/dev/null || echo "FAILED: ass fixture"
ffmpeg -hide_banner -loglevel error -y -i "$OUT/sub_en.srt" "$OUT/mp4_h264_aac.vtt" 2>/dev/null || echo "FAILED: vtt fixture"
printf '<SAMI>\n<BODY>\n<SYNC Start=500><P Class=ENCC>Hello from SMI\n<SYNC Start=2000><P Class=ENCC>&nbsp;\n</BODY>\n</SAMI>\n' > "$OUT/mp4_h264_aac.smi"
printf '{12}{50}Hello from MicroDVD SUB\n{60}{110}Second line\n' > "$OUT/mp4_h264_aac.sub"
cp "$OUT/sub_en.srt" "$OUT/Moviesequel.srt"     # must NOT match mp4_h264_aac.mp4

# --- audio-only (audio codec coverage) ---------------------------------------------------------
gen audio_aac.m4a  "$A" -c:a aac
gen audio_mp3.mp3  "$A" -c:a libmp3lame
gen audio_flac.flac "$A" -c:a flac
gen audio_opus.opus "$A" -c:a libopus
gen audio_vorbis.ogg "$A" -c:a libvorbis
gen audio_wav.wav  "$A" -c:a pcm_s16le
gen audio_ac3.ac3  "$A" -c:a ac3
gen audio_eac3.eac3 "$A" -c:a eac3

# --- damaged inputs: player must fail gracefully, never crash ------------------------------------
if [ -f "$OUT/mp4_h264_aac.mp4" ]; then
  SZ=$(stat -c %s "$OUT/mp4_h264_aac.mp4")
  head -c $((SZ / 2)) "$OUT/mp4_h264_aac.mp4" > "$OUT/bad_truncated_half.mp4"            # partial download (moov at end -> unplayable)
  head -c 2048 "$OUT/mp4_h264_aac.mp4" > "$OUT/bad_truncated_header.mp4"
  { head -c $((SZ / 3)) "$OUT/mp4_h264_aac.mp4"; head -c 4096 /dev/urandom; tail -c +$((SZ / 3 + 4097)) "$OUT/mp4_h264_aac.mp4"; } > "$OUT/bad_corrupt_middle.mp4"
fi
: > "$OUT/bad_zero_bytes.mp4"
head -c 65536 /dev/urandom > "$OUT/bad_random_data.mkv"
if [ -f "$OUT/ts_h264_aac.ts" ]; then
  SZ=$(stat -c %s "$OUT/ts_h264_aac.ts"); head -c $((SZ * 6 / 10)) "$OUT/ts_h264_aac.ts" > "$OUT/partial_download.ts"   # TS tolerates truncation
fi

# --- probe everything (ground truth for CODEC_COMPATIBILITY.md) -----------------------------------
MAN="$OUT/MANIFEST.csv"
echo "file,bytes,container,video_codec,video_profile,pix_fmt,audio_codec,duration_s,probe_ok" > "$MAN"
for f in "$OUT"/*; do
  b=$(basename "$f"); case "$b" in MANIFEST.csv|*.srt|*.ass|*.vtt|*.smi|*.sub|.err.*) continue;; esac
  j=$(ffprobe -v error -show_entries format=format_name -of default=nw=1:nk=1 "$f" 2>/dev/null)
  if [ -n "$j" ] && [ -s "$f" ]; then
    fmt=$(ffprobe -v error -show_entries format=format_name -of default=nw=1:nk=1 "$f" 2>/dev/null | head -1)
    dur=$(ffprobe -v error -show_entries format=duration -of default=nw=1:nk=1 "$f" 2>/dev/null | head -1)
    v=$(ffprobe -v error -select_streams v:0 -show_entries stream=codec_name,profile,pix_fmt -of csv=p=0 "$f" 2>/dev/null | head -1)
    a=$(ffprobe -v error -select_streams a:0 -show_entries stream=codec_name -of csv=p=0 "$f" 2>/dev/null | head -1)
    IFS=',' read -r vc vp pf <<<"$v"
    echo "$b,$(stat -c %s "$f"),\"$fmt\",${vc:-},\"${vp:-}\",${pf:-},${a:-},${dur:-},yes" >> "$MAN"
  else
    echo "$b,$(stat -c %s "$f" 2>/dev/null || echo 0),,,,,,,no" >> "$MAN"
  fi
done

echo "Generated $(grep -c ',yes$' "$MAN") probe-clean files, $(grep -c ',no$' "$MAN") unprobeable (expected: bad_* files)."
[ ${#FAILED[@]} -gt 0 ] && { echo "Generation failures (${#FAILED[@]}): ${FAILED[*]}"; exit 1; }
exit 0
