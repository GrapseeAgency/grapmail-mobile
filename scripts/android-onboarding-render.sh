#!/usr/bin/env bash
set -euo pipefail

python=${1:?Provide Python with Pillow installed}
package=com.grapsee.grapmail
# No wm size/density override: resizing the virtual display at runtime
# leaves the WebView's composited surface presenting only its backdrop
# on this emulator (probe: renderer.calls>0, caption in DOM, screen
# shows uniform background). The skin's native geometry captures fine.
# adb shell wm size 320x740
# adb shell wm density 160
adb shell cmd uimode night yes
adb shell 'settings put secure theme_customization_overlay_packages "{\"android.theme.customization.system_palette\":\"e5c500\",\"android.theme.customization.theme_style\":\"VIBRANT\",\"android.theme.customization.color_source\":\"preset\"}"'
mkdir -p screenshots-release
# Fresh log buffer for this walk; dumped to the diagnostics artifact on failure.
adb logcat -c || true

for scene in {1..5}; do
    adb shell am force-stop "$package"
    adb shell am start -W -n "$package/.MainActivity" --es gmSnapshot "onboarding-$scene"
    frame="screenshots-release/onboarding-$scene.png"
    temporary_frame="${frame}.tmp"
    painted=false
    # First frame on the SwiftShader emulator is slow by construction: the
    # themed 931 KB page loads async, then PMREM environment generation and
    # physical-material shader compilation run before anything presents.
    # 25 x 3s of polling (success breaks early) covers that latency without
    # weakening the check - a frame either paints the accent or it does not.
    for attempt in {1..25}; do
        sleep 3
        if ! timeout --kill-after=3s 20s adb exec-out screencap -p > "$temporary_frame" || [[ ! -s "$temporary_frame" ]]; then
            echo "Onboarding scene $scene: capture attempt $attempt did not produce a frame" >&2
            rm -f "$temporary_frame"
            continue
        fi
        if "$python" - "$temporary_frame" <<'PY'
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
        then
            mv "$temporary_frame" "$frame"
            painted=true
            echo "Onboarding scene $scene painted with the system accent"
            break
        fi
        mv "$temporary_frame" "$frame"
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
        # composites every layer) show what screencap cannot?
        adb shell dumpsys SurfaceFlinger > "screenshots-release/surfaceflinger-$scene.txt" 2>/dev/null || true
        adb shell dumpsys gfxinfo "$package" > "screenshots-release/gfxinfo-$scene.txt" 2>/dev/null || true
        adb shell screencap -p /sdcard/gm-shell-cap.png && adb pull /sdcard/gm-shell-cap.png "screenshots-release/shellcap-$scene.png" >/dev/null 2>&1 || true
        adb shell screenrecord --time-limit 3 --size 720x1600 "/sdcard/gm-rec-$scene.mp4" >/dev/null 2>&1 && adb pull "/sdcard/gm-rec-$scene.mp4" "screenshots-release/record-$scene.mp4" >/dev/null 2>&1 || true
        exit 1
    fi
done
