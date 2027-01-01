#!/usr/bin/env bash
set -euo pipefail

python=${1:?Provide Python with Pillow installed}
package=com.grapsee.grapmail
# Native display geometry only: reset any wm size/density override an earlier
# step in the same emulator session may have left (the release-job caller sets
# one before this script runs). The welcome walk, which captures this app's
# WebView on the same emulator family, never overrides geometry, and every
# onboarding failure to date either forced 320x740@160 or ran under a forced
# 360x800 skin - runtime-resized geometry is one of the confounds this removes.
adb shell wm size reset
adb shell wm density reset
adb shell cmd uimode night yes
adb shell 'settings put secure theme_customization_overlay_packages "{\"android.theme.customization.system_palette\":\"e5c500\",\"android.theme.customization.theme_style\":\"VIBRANT\",\"android.theme.customization.color_source\":\"preset\"}"'
mkdir -p screenshots-release
# Fresh log buffer for this walk; dumped to the diagnostics artifact on failure.
adb logcat -c || true

have_ffmpeg=false
if command -v ffmpeg >/dev/null 2>&1; then
    have_ffmpeg=true
fi

# The unchanged artwork/accent check: the central crop must contain at least
# 120 pixels painted with the emulator's yellow system accent.
passes_accent_check() {
    "$python" - "$1" <<'PY'
import sys
from PIL import Image

with Image.open(sys.argv[1]) as image:
    width, height = image.size
    # Exclude the native wordmark, heading and footer. The central crop must
    # contain artwork painted with the emulator's yellow accent.
    art = image.convert("HSV").crop((30, int(height * .20), width - 30, int(height * .50)))
    gold = sum(10 <= h <= 52 and s >= 65 and v >= 65 for h, s, v in art.getdata())
    sys.exit(0 if gold >= 120 else 1)
PY
}

for scene in {1..5}; do
    adb shell am force-stop "$package"
    adb shell am start -W -n "$package/.MainActivity" --es gmSnapshot "onboarding-$scene"
    frame="screenshots-release/onboarding-$scene.png"
    temporary_frame="${frame}.tmp"
    record="screenshots-release/record-$scene.mp4"
    temporary_record_png="${frame}.tmp-rec.png"
    painted=false
    # First frame on the SwiftShader emulator is slow by construction: the
    # themed 931 KB page loads async, then PMREM environment generation and
    # physical-material shader compilation run before anything presents.
    # 25 polls (success breaks early) cover that latency without weakening
    # the check - a frame either paints the accent or it does not.
    #
    # Two capture stacks per poll: screencap first, then a screenrecord of
    # the same display. Probe evidence (renderer draw calls > 0, caption set
    # in the DOM, context alive) with screencap showing only the WebView
    # backdrop at every geometry/GPU mode means the WebGL presentation is
    # dropped by the screencap path on this emulator, not by the app. The
    # mirrored-virtual-display recording composites the display differently;
    # it was never actually inspected before (the mp4 was excluded from the
    # failure upload, and the failure-path record asked for 720x1600 on a
    # 320x740 display). Record at native size, extract a frame, and run the
    # identical check on it. The mp4 is kept either way as evidence.
    for attempt in {1..25}; do
        sleep 3
        # On google_apis the launcher can take foreground back while the
        # snapshot host is loading. Re-assert our activity before each
        # capture (a home-screen frame can never satisfy the artwork check,
        # but a transient launcher overlay must not burn the whole budget).
        if ! adb shell dumpsys activity activities 2>/dev/null | grep -q "mResumedActivity.*$package/.MainActivity"; then
            adb shell am start -W -n "$package/.MainActivity" --es gmSnapshot "onboarding-$scene" >/dev/null 2>&1 || true
            sleep 2
        fi
        if ! timeout --kill-after=3s 20s adb exec-out screencap -p > "$temporary_frame" || [[ ! -s "$temporary_frame" ]]; then
            echo "Onboarding scene $scene: capture attempt $attempt did not produce a frame" >&2
            rm -f "$temporary_frame"
            continue
        fi
        if passes_accent_check "$temporary_frame"; then
            mv "$temporary_frame" "$frame"
            painted=true
            echo "Onboarding scene $scene painted with the system accent"
            break
        fi
        mv "$temporary_frame" "$frame"
        if [[ "$have_ffmpeg" == "true" ]]; then
            if adb shell screenrecord --time-limit 3 "/sdcard/gm-rec-$scene.mp4" >/dev/null 2>&1 \
                && adb pull "/sdcard/gm-rec-$scene.mp4" "$record" >/dev/null 2>&1 \
                && [[ -s "$record" ]]; then
                # screenrecord on this emulator produces a single frame
                # (nb_frames=1, duration=N/A); seek past 0 would discard it.
                # Extract the first frame with -update so a 1-frame mp4 works.
                if ffmpeg -loglevel error -y -i "$record" -frames:v 1 -update 1 "$temporary_record_png" \
                    && [[ -s "$temporary_record_png" ]] \
                    && passes_accent_check "$temporary_record_png"; then
                    mv "$temporary_record_png" "$frame"
                    painted=true
                    echo "Onboarding scene $scene painted with the system accent (screenrecord frame)"
                    break
                fi
                rm -f "$temporary_record_png"
            fi
        fi
    done
    if ! "$painted"; then
        echo "::error::No usable frame passed the artwork and system accent check for onboarding scene $scene"
        # Why is the WebGL canvas empty? The filtered logcat (JS console on
        # debuggable builds, Chromium/EGL/GPU errors everywhere) is the
        # difference between guessing and knowing - keep it with the frames.
        adb logcat -d -v brief 2>/dev/null | grep -E "chromium|CONSOLE|WebGL|EGL|GLES|gpu|GPU|AndroidRuntime|cr_|viz|OpenGLRenderer|hwui|BufferQueue|GrapMail" > "screenshots-release/logcat-scene$scene.txt" || true
        tail -n 100 "screenshots-release/logcat-scene$scene.txt" || true
        # Presentation-stack evidence: is the WebView a dropped HWC overlay
        # in capture, and does a mirrored-virtual-display recording (which
        # composites every layer) show what screencap cannot? The recording
        # from the polls above is already in screenshots-release; refresh it
        # at the display's native size (no --size upscale) if it is missing.
        adb shell dumpsys SurfaceFlinger > "screenshots-release/surfaceflinger-$scene.txt" 2>/dev/null || true
        adb shell dumpsys gfxinfo "$package" > "screenshots-release/gfxinfo-$scene.txt" 2>/dev/null || true
        adb shell screencap -p /sdcard/gm-shell-cap.png && adb pull /sdcard/gm-shell-cap.png "screenshots-release/shellcap-$scene.png" >/dev/null 2>&1 || true
        if [[ ! -s "$record" ]]; then
            adb shell screenrecord --time-limit 3 "/sdcard/gm-rec-$scene.mp4" >/dev/null 2>&1 && adb pull "/sdcard/gm-rec-$scene.mp4" "$record" >/dev/null 2>&1 || true
        fi
        exit 1
    fi
done
