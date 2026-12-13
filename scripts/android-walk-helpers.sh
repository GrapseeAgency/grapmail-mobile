#!/usr/bin/env bash
# Shared emulator-walk helpers — sourced by android-walk.sh and debug scripts.
# Requires: adb on PATH, OUT set to the output dir, PKG set to the package.

# ── viewport facts: the walk must pass on any phone/tablet size, so every
#    coordinate is derived from density and screen size, never hardcoded ──
SW=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | head -1 | cut -d x -f1 | tr -d '\r')
SH=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | head -1 | cut -d x -f2 | tr -d '\r')
DENS=$(adb shell wm density | grep -oE '[0-9]+' | tail -1 | tr -d '\r')
SW=${SW:-1080}; SH=${SH:-2400}; DENS=${DENS:-420}
# Counters the defences below report through. Declared here because the walk runs
# under `set -u`, and a counter first read inside an error path is exactly the
# unbound parameter that once took every device down at the walk's first tap.
FOREGROUND_LOSSES=${FOREGROUND_LOSSES:-0}
SNAP_MISS=${SNAP_MISS:-0}
dp() { echo $(( $1 * DENS / 160 )); }   # dp → px at this density
CX=$((SW / 2))                           # content center x

scroll_bounds() { # y-range of the largest scrollable node — swipes outside
                  # it land on the pinned bottom bar and scroll nothing
  dump_xml || true
  python3 - "$OUT/.ui.xml" "$SH" <<'PY'
import re, sys
xml = open(sys.argv[1], encoding="utf-8", errors="ignore").read()
sh = int(sys.argv[2])
best = None
for m in re.finditer(r'<node[^>]*>', xml):
    a = dict(re.findall(r'(\w[\w-]*)="([^"]*)"', m.group(0)))
    if a.get('scrollable') == 'true':
        bm = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", a.get('bounds', ''))
        if bm:
            y1, y2 = int(bm.group(2)), int(bm.group(4))
            if not best or (y2 - y1) > (best[1] - best[0]):
                best = (y1, y2)
if not best: best = (int(sh * 0.28), int(sh * 0.72))
print(best[0], best[1])
PY
}

scroll_up() { # nudge the page down (content up) INSIDE the scrollable body
  read -r Y1 Y2 <<< "$(scroll_bounds)"
  adb shell input swipe $CX $((Y1 + (Y2 - Y1) * 3 / 4)) $CX $((Y1 + (Y2 - Y1) / 6)) 350
  sleep 1
}

scroll_to_top() { # fling back to the page start — searches that scrolled
                  # past a target must be able to find it again
  read -r Y1 Y2 <<< "$(scroll_bounds)"
  for _ in 1 2 3; do
    adb shell input swipe $CX $((Y1 + (Y2 - Y1) / 5)) $CX $((Y1 + (Y2 - Y1) * 4 / 5)) 200
  done
  sleep 1
}


# The notification shade is not an activity, so `ensure_foreground` cannot see it
# and a screenshot taken while it is down shows quick settings over the app — and
# still passes a gate that only asks whether a file exists. One walk frame named
# for the move sheet was exactly that: a pull-down from a scroll retry, captured
# and counted. Collapse it before every frame, and say so when it was in the way.
collapse_shade() {
  # Sent unconditionally. The previous version asked `dumpsys statusbar` whether
  # the shade was down and collapsed only when its answer matched
  # `mShadeOpen=true|shadeOpen=true` — spellings that move between Android
  # versions — and a whole run proved the failure mode: every mailbox frame in
  # the artifact was the notification shade, ~117 KB of SystemUI repeated
  # twenty-three times, while 107 assertions timed out. The predicate said the
  # shade was up, so the collapse never ran, and nothing was reported, because a
  # defence that does nothing silently is not a defence. `cmd statusbar collapse`
  # is a no-op when the shade is already closed, so asking is cheaper than
  # guessing — and when dumpsys disagrees with reality that is said out loud
  # instead of trusted.
  local state
  state=$(adb shell dumpsys statusbar 2>/dev/null | tr '\n' ' ')
  adb shell cmd statusbar collapse >/dev/null 2>&1 || true
  case "$state" in
    *hadeOpen=true*|*SHADE_OPEN*|*"mState=2"*)
      echo "  [shade] dumpsys says the shade is down — collapsed" >&2 ;;
  esac
  sleep 1
}

# app_in_foreground — is OUR activity the one on screen, by any of the three
# spellings the frameworks use? Checked against `dumpsys activity activities`
# (topResumedActivity / mResumedActivity / ResumedActivity:) and
# `dumpsys window` (mCurrentFocus / mFocusedApp), because a single grep is how
# the shade check above went wrong: one spelling, one version, silent when it
# does not match.
app_in_foreground() {
  local f
  f=$(adb shell dumpsys activity activities 2>/dev/null;
     adb shell dumpsys window 2>/dev/null | grep -i "mCurrentFocus\|mFocusedApp")
  case "$f" in *"$PKG"*) return 0 ;; esac
  return 1
}

# anr_in_view <dump-file> — is a system "isn't responding" dialog on screen?
#
# Reads the dump `find_nodes` has already written, so this costs no extra
# capture. `dismiss_anr` used to run only inside `shot()`, which means a dialog
# that appeared *between* two screenshots was never seen by the code doing the
# waiting: one run spent eighty minutes failing every single assertion from
# 'Create Account' onward while a "Pixel Launcher isn't responding" dialog covered
# the screen, and every dump it saved proved the dialog was there. A wait loop is
# the only place that can notice and recover.
anr_in_view() {
  # Resolve the path ONCE. Writing the default in the test and then referring to
  # `$1` again for the grep means the no-argument call — the only way the wait
  # loops actually call it — expands an unbound parameter, and this script runs
  # under `set -u`, so the reference is fatal. Passing a path in a test is not the
  # same as exercising the call site: this exact mistake took every device down at
  # the first tap of the walk.
  local f="${1:-$OUT/.ui.xml}"
  [ -f "$f" ] && grep -q "isn't responding" "$f"
}


# Cold swiftshader boots occasionally ANR system_server; the dialog covers
# everything. Dismiss with "Wait" whenever present.
dismiss_anr() {
  W="$(find_nodes "n.get('text')=='Wait'" | head -1)"
  if [ -n "$W" ]; then
    # Diagnostics go to stderr, not stdout. `wait_nodes` and `wait_overlay` print
    # the coordinates a caller captures with `$( )`, and `dismiss_anr` is now
    # called from inside them — so a progress line written to stdout becomes the
    # returned value. That is how one run fed "[anr] dismissing system dialog" to
    # `adb shell input tap` nine times and then tried to add "dismissing" to a
    # pixel coordinate. Anything a helper says for the human's benefit must not
    # share a stream with what it says for the caller.
    echo "  [anr] dismissing system dialog" >&2
    adb shell input tap $W
    sleep 3
  fi
}

ensure_foreground() {
  if app_in_foreground; then return 0; fi
  echo "  [foreground] $PKG is not the on-screen activity — relaunching" >&2
  # `-W` prints Status/Activity/Error, and `>/dev/null` was throwing it away. The
  # run this matters to ended with the Pixel launcher on screen and our activity
  # never once visible, and the one command that could have said WHY — "Error:
  # Activity class {com.grapsee.grapmail/com.grapsee.grapmail.MainActivity} does
  # not exist", or a permission or install failure — was silenced by the helper
  # meant to recover from it. Keep the output; a recovery that cannot explain
  # itself is not a recovery.
  local launched
  # `--es gmNoTips 1`, like every launch in android-walk.sh: no first-time
  # feature tip over the screen the walk is about to photograph.
  launched=$(adb shell am start -W -n "$PKG/.MainActivity" --es gmNoTips 1 2>&1 | tr -d '\r' | head -6)
  echo "  [foreground] am start — $(echo "$launched" | tr '\n' ' ')" >&2
  sleep 4
  if app_in_foreground; then return 0; fi
  # Loud, and counted. A run that could not get its own app on screen continued
  # for another hour and a half photographing SystemUI; the point of saying it
  # here is that the walk stops being interesting before it stops being useful.
  FOREGROUND_LOSSES=$((FOREGROUND_LOSSES + 1))
  echo "  [foreground] STILL not on screen after relaunch ($FOREGROUND_LOSSES)" >&2
  return 1
}

shot() {
  local i
  dismiss_anr
  collapse_shade
  ensure_foreground
  for i in 1 2 3; do
    adb exec-out screencap -p > "$OUT/$1.png"
    local size
    size=$(stat -c %s "$OUT/$1.png" 2>/dev/null || echo 0)
    # The floor exists to catch a blank capture, and 40 KB caught nothing here:
    # the shade is a perfectly detailed 117 KB screen. Byte size cannot tell a
    # real screen from someone else's UI, so the foreground check above is what
    # has to carry it — and when that check has already failed, a frame is
    # recorded as suspect instead of shipped as evidence.
    [ "$size" -gt 40000 ] && break
    sleep 3   # blank capture: activity still recreating — wait and retry
  done
  if [ "$FOREGROUND_LOSSES" -gt 0 ] && ! app_in_foreground; then
    echo "  ↳ $1.png ($(stat -c %s "$OUT/$1.png") bytes) SUSPECT: app not foreground" >&2
  else
    echo "  ↳ $1.png ($(stat -c %s "$OUT/$1.png") bytes)"
  fi
}

dump_xml() {
  local i
  for i in 1 2 3 4 5; do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb pull /sdcard/ui.xml "$OUT/.ui.xml" >/dev/null 2>&1
    [ -s "$OUT/.ui.xml" ] && return 0
    sleep 3   # ANR windows clear after a few seconds — keep the cadence gentle
  done
  return 1
}

# ── node finders ────────────────────────────────────────────────────────────
# find_nodes <python-filter-expression on node dict>  → prints "x y" per match
find_nodes() {
  dump_xml || return 1
  python3 - "$OUT/.ui.xml" "$1" <<'PY' | tr -d '\r'
import re, sys, os
import html
xml = open(sys.argv[1], encoding="utf-8", errors="ignore").read()
filt = sys.argv[2]
miny = int(os.environ.get("MINY", "0"))
for m in re.finditer(r'<node[^>]*/?>', xml):
    tag = m.group(0)
    # Unescape, or every label containing an ampersand is invisible to the walk.
    # uiautomator writes `text="Sort &amp; filter"`; the attribute is pulled out by
    # regex rather than an XML parser, so the raw entity lands in the dict and a
    # predicate written as 'Sort & filter' can never match — not on a broken screen,
    # ever. Every run of this walk has reported the sort sheet as failing to open
    # while its own dump shows the sheet on screen with its title drawn.
    attrs = {k: html.unescape(v) for k, v in re.findall(r'(\w[\w-]*)="([^"]*)"', tag)}
    try:
        if eval(filt, {}, {"n": attrs}):
            b = attrs.get("bounds", "")
            bm = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", b)
            if bm:
                y1 = int(bm.group(2))
                if y1 >= miny:
                    x = (int(bm.group(1)) + int(bm.group(3))) // 2
                    y = (y1 + int(bm.group(4))) // 2
                    print(x, y)
    except Exception:
        pass
PY
}

wait_nodes() { # wait_nodes <filter> [count] → prints first match.
               # A missed node may simply be below the fold on a small screen:
               # every third attempt scrolls the page down once (harmless
               # overscroll when the content already fits).
  local want="${2:-1}" pos="" n=0 anrs=0
  for _ in $(seq 1 25); do
    pos="$(find_nodes "$1" | head -"$want" | tail -1)"
    [ -n "$pos" ] && { echo "$pos"; return 0; }
    # A system dialog over the app makes every predicate false at once; dismiss it,
    # bring our own activity back to the front, and keep waiting rather than
    # failing the run for something the OS caused.
    #
    # Bounded, though. Recovery is not free — a tap, a 3s wait and a fresh dump —
    # and `continue` skips the scroll that would otherwise advance the search, so on
    # a launcher that ANRs every few seconds an unbounded loop spends the whole
    # job budget here and gets cut off by the timeout. Six recoveries is generous
    # for a transient dialog; past that the walk reports the miss it would have
    # reported anyway, and says so.
    if anr_in_view; then
      anrs=$((anrs + 1))
      if [ "$anrs" -le 6 ]; then dismiss_anr; ensure_foreground; continue; fi
      echo "  [anr] system dialog persisting through 6 recoveries — searching on" >&2
    fi
    n=$((n + 1))
    # A shade that drifted down over the app makes every predicate false at once
    # and never leaves on its own — relaunching the activity under it changes
    # nothing. Collapse it on a cadence, unconditionally: collapsing a closed
    # shade is a no-op, and the spellings that would let this ask first move
    # between Android versions.
    if [ $((n % 5)) -eq 0 ]; then collapse_shade; ensure_foreground; fi
    # scroll down while searching; once pinned at the bottom, rewind to the
    # top so the next sweep re-scans from the start
    if [ $((n % 8)) -eq 0 ]; then scroll_to_top; elif [ $((n % 3)) -eq 0 ]; then scroll_up; fi
    sleep 1.5
  done
  echo "TIMEOUT: $1" >&2
  [ -f "$OUT/.ui.xml" ] && cp "$OUT/.ui.xml" "$OUT/timeout-$(date +%s%3N).xml"
  return 1
}

# wait_overlay <filter> → prints first match, WITHOUT ever touching the screen.
#
# `wait_nodes` scrolls while it searches, which is right for a list row that may
# be below the fold and wrong for anything that a swipe can dismiss. A bottom
# sheet is exactly that: the sheet opened, the first dump caught it mid-animation
# and did not see its title, the retry swiped, and the sheet closed. The walk then
# reported "the sheet never opened" about a sheet it had just shut itself — and on
# the mailbox home the BACK that follows pops the root, so the run ended up
# measuring a screen the walk had destroyed. iOS never had this failure because
# `waitForExistence` does not gesture.
#
# Use this for sheets, dialogs and the drawer. It still retries, so a slow
# transition is not a failure.
wait_overlay() {
  local want="${2:-1}" pos="" n=0
  for _ in $(seq 1 20); do
    pos="$(find_nodes "$1" | head -"$want" | tail -1)"
    [ -n "$pos" ] && { echo "$pos"; return 0; }
    anr_in_view && { dismiss_anr; ensure_foreground; }
    n=$((n + 1))
    # Same shade poison as wait_nodes: an overlay wait must also collapse the
    # shade on a cadence or a drifted-down shade fails every remaining leg.
    if [ $((n % 5)) -eq 0 ]; then collapse_shade; ensure_foreground; fi
    sleep 1
  done
  echo "TIMEOUT (overlay): $1" >&2
  [ -f "$OUT/.ui.xml" ] && cp "$OUT/.ui.xml" "$OUT/timeout-$(date +%s%3N).xml"
  return 1
}


keyboard_shown() {
  adb shell dumpsys input_method 2>/dev/null | grep -q "mInputShown=true"
}

dismiss_keyboard() {
  # ESC (111) is ignored by this IME: on pixel_c the keyboard stayed up
  # through tap_text's dismiss, the Gender/Next nodes never composed
  # above it, and wait_nodes' scroll swipes landed on the IME itself —
  # five byte-identical timeout dumps while the app sat alive on step 2.
  # BACK is the key Android dispatches to a shown IME to hide it, and it
  # is only sent while the keyboard is still up, so it cannot be read
  # as Back-navigation by the app.
  keyboard_shown || return 0
  adb shell input keyevent 111 >/dev/null 2>&1 || true
  sleep 0.8
  if keyboard_shown; then
    adb shell input keyevent 4 >/dev/null 2>&1 || true
    sleep 0.8
  fi
}

tap_xy() {
  [ -n "${1:-}" ] || return 1
  adb shell input tap $1
  sleep 1.2
}

tap_text() { # close the keyboard FIRST, then locate — coordinates captured
              # with the IME open go stale the moment it closes.
              # Exact text match wins ("Day" must not hit "Birthday (Required)",
              # which contains "day" and precedes it in document order);
              # substring match is the fallback for long labels.
  dismiss_keyboard
  sleep 0.6
  local pos
  pos="$(find_nodes "n.get('text','').lower()=='${1,,}' or n.get('content-desc','').lower()=='${1,,}'" | head -1)"
  [ -z "$pos" ] && pos="$(wait_nodes "'${1,,}'.lower() in (n.get('text','')+' '+n.get('content-desc','')).lower()")"
  [ -n "$pos" ] || return 1
  adb shell input tap $pos
  sleep 1.4
}

type_into() { # type_into <field label> <value> — the label may sit on the
              # EditText itself OR on its semantics wrapper View (Compose
              # moves the content-desc between node levels as the field's
              # internals change). Resolve by containment, and VERIFY the
              # field took focus before typing: a tap that lands during the
              # 320ms step transition misses silently and the old code then
              # typed into nothing.
  local label="$1" value="$2" pos="" i
  for i in $(seq 1 10); do
    dump_xml || true
    pos="$(LABEL="$label" python3 - "$OUT/.ui.xml" <<'PY' | head -1
import re, sys, os
xml = open(sys.argv[1], encoding="utf-8", errors="ignore").read()
label = os.environ["LABEL"]
nodes = []
for m in re.finditer(r'<node[^>]*>', xml):
    nodes.append(dict(re.findall(r'(\w[\w-]*)="([^"]*)"', m.group(0))))
def b(a):
    bm = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", a.get("bounds", ""))
    return tuple(map(int, bm.groups())) if bm else None
edit = [a for a in nodes if "EditText" in a.get("class", "")
        and (a.get("content-desc") == label or a.get("text") == label)]
if edit:
    x = b(edit[0]); print((x[0]+x[2])//2, (x[1]+x[3])//2); sys.exit(0)
for a in nodes:
    if a.get("content-desc") == label:
        wb = b(a)
        if not wb: continue
        for e in nodes:
            if "EditText" in e.get("class", ""):
                eb = b(e)
                # center-in-wrapper, not strict containment: on dense
                # screens the wrapper's bottom padding clips away and
                # containment never holds
                if eb and wb[0] <= (eb[0]+eb[2])//2 <= wb[2] and wb[1] <= (eb[1]+eb[3])//2 <= wb[3]:
                    print((eb[0]+eb[2])//2, (eb[1]+eb[3])//2); sys.exit(0)
PY
)"
    [ -n "$pos" ] || { if [ $((i % 8)) -eq 0 ]; then scroll_to_top; elif [ $((i % 2)) -eq 0 ]; then scroll_up; fi; sleep 1.5; continue; }
    adb shell input tap $pos
    sleep 1
    # A dialog from the system steals the tap: the field is found, the tap is
    # delivered, and nothing takes focus — which reads as a broken form field on
    # one device and as a passing run on the other two. Recover and retry the same
    # iteration rather than spending the whole loop on a screen we cannot see.
    if ! keyboard_shown && anr_in_view; then dismiss_anr; ensure_foreground; continue; fi
    # Focus proof: the IME coming up IS the focus event. The dump-based check
    # alone fails on short screens where the focused field scrolls behind
    # the keyboard and vanishes from the visible-node dump.
    if keyboard_shown; then
      adb shell input text "$value"
      sleep 0.7
      dismiss_keyboard
      sleep 0.5
      return 0
    fi
    if dump_xml && python3 - "$OUT/.ui.xml" <<'PY'
import re, sys
xml = open(sys.argv[1], encoding="utf-8", errors="ignore").read()
for m in re.finditer(r'<node[^>]*>', xml):
    a = dict(re.findall(r'(\w[\w-]*)="([^"]*)"', m.group(0)))
    if "EditText" in a.get("class", "") and a.get("focused") == "true":
        sys.exit(0)
sys.exit(1)
PY
    then
      adb shell input text "$value"
      sleep 0.7
      dismiss_keyboard
      sleep 0.5
      return 0
    fi
    sleep 1
  done
  echo "TIMEOUT: field '$label' never focused" >&2
  return 1
}

# ── platform-surface helpers: the things a screenshot cannot show ──────────
#
# The mailbox screens are proved by photographs. The platform surfaces —
# a job the system scheduled, a notification the system holds, a permission
# the system granted, a haptic the view accepted — are proved by asking the
# system and the running app what they actually did, which is what these are
# for. Each one reads a real answer out of a real service; none of them
# reports success when the answer is missing.

log_reset() { adb logcat -c >/dev/null 2>&1 || true; }

# log_wait <pattern> [tries] — print the first logcat line matching <pattern>.
#
# Cleared before the action that should produce the line, so a match cannot be
# an echo of an earlier leg. Retries rather than one fixed sleep: a background
# worker's own timing is not the walk's to guess.
log_wait() {
  local want="$1" tries="${2:-12}" line="" i
  for i in $(seq 1 "$tries"); do
    line="$(adb logcat -d 2>/dev/null | grep -E "$want" | tail -1 | tr -d '\r')"
    [ -n "$line" ] && { echo "$line"; return 0; }
    sleep 1
  done
  echo "TIMEOUT: no logcat line matching $want" >&2
  adb logcat -d 2>/dev/null | grep -E "GrapMailPoll|GrapMailHaptics|WM-SystemJobService" \
    | tail -12 >&2
  return 1
}

# sys_summary <line> — put a fact on the run page, not only in the log.
#
# The platform leg's whole purpose is to say which surfaces were observed by
# this run. A person reading the run must not have to open a raw log to find
# out that the notification was NOT provable today, so the same sentence goes
# to the step summary when the runner offers one. Outside CI it is a no-op.
sys_summary() {
  [ -n "${GITHUB_STEP_SUMMARY:-}" ] && printf '%s\n' "$1" >> "$GITHUB_STEP_SUMMARY"
  echo "  · $1"
}

# type_into_tag <resource-id> <value> — the field is named by its testTag, not
# by the label beside it. The compose fields the platform leg fills carry tags
# (`mail-to`), and their labels are shared with other rows on other screens.
type_into_tag() {
  # Type ONCE into the tag-named field and return. There is no dump-based text
  # verification here, deliberately: the To row's contacts-search UI removes
  # the field rows from the accessibility tree the moment the field holds
  # text, so "the field is absent from the dump" is the search UI working, not
  # the typing failing — one run proved the text had landed three times over
  # while the check kept reading an absent field. The verification for these
  # fields is the send's own outcome: the receipt appears only when the
  # recipient the composer holds is a real, deliverable address, and the walk
  # fails loudly when it is not.
  #
  # The clear-first is what makes one pass enough: a field that already holds
  # text would have the new text appended to it, and a multiplied recipient is
  # a send that can only fail.
  local tag="$1" value="$2" pos="" clears=0
  dismiss_keyboard
  pos="$(find_nodes "n.get('resource-id','').rsplit('/',1)[-1]=='$tag'" | head -1)"
  if [ -z "$pos" ]; then
    echo "TIMEOUT: field '$tag' not on screen to type into" >&2
    return 1
  fi
  adb shell input tap $pos
  sleep 1.2
  if ! keyboard_shown && anr_in_view; then dismiss_anr; ensure_foreground; fi
  # The device shell splits `input text` on spaces (a sentence body would
  # arrive as its first word only); %s is the documented space escape and the
  # field receives the real spaces back.
  # The remote command is quoted on the DEVICE shell: the body sentence once
  # contained an apostrophe, and the unquoted form made /system/bin/sh answer
  # "no closing quote" — the whole input command failed, the composer stayed
  # empty, and the send refused a body-less message. Inside the device's own
  # double quotes the apostrophe is inert, %s keeps meaning space for `input`,
  # and no value this walk types carries a double quote, a dollar or a
  # backtick.
  adb shell "input text \"${value// /%s}\""
  sleep 1
  dismiss_keyboard
  sleep 0.6
  return 0
}
