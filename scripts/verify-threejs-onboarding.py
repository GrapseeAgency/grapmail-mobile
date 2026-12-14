"""Exercise the exact shipped 3D assets without network access."""
from pathlib import Path
from playwright.sync_api import sync_playwright
from PIL import Image
import hashlib
import json
import time

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "onboarding-webgl"
OUT.mkdir(exist_ok=True)
NAMES = [
    "GrapMail_Sanctuary_Reveal.html",
    "GrapMail_Scene02_ScreenerGate.html",
    "GrapMail_Scene03_TameTheClutter.html",
    "GrapMail_Scene04_ChooseYourRhythm.html",
    "GrapMail_Scene05_YourInboxIsYoursAgain.html",
]

def wait(page, expression, timeout=45):
    # wait_for_function internally evaluates strings, which the production CSP
    # forbids. CDP evaluate does not require loosening the document's CSP.
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        if page.evaluate(expression):
            return
        page.wait_for_timeout(100)
    raise AssertionError(f"Timed out: {expression}; {page.locator('#caption').inner_text()}")

def load(page, source, background="#020817"):
    errors = []
    page.on("pageerror", lambda error: errors.append(str(error)))
    page.route("http://**/*", lambda route: route.abort())
    page.route("https://**/*", lambda route: route.abort())
    page.set_content(source.replace("</head>", f"<style>:root{{--grapmail-native-background:{background}}}</style></head>", 1),
                     wait_until="load", timeout=90000)
    return errors

report = []
with sync_playwright() as pw:
    browser = pw.chromium.launch(executable_path="/usr/bin/google-chrome", headless=True,
        args=["--no-sandbox", "--enable-webgl", "--ignore-gpu-blocklist", "--use-gl=angle",
              "--use-angle=swiftshader", "--enable-unsafe-swiftshader", "--disable-dev-shm-usage"])
    for number, name in enumerate(NAMES, 1):
        path = ROOT / "Onboarding_Scenes" / name
        data = path.read_bytes()
        android = ROOT / f"android/app/src/main/assets/onboarding/onboarding_scene_{number}.html"
        ios = ROOT / f"ios/GrapMail/onboarding/onboarding_scene_{number}.html"
        assert data == android.read_bytes() == ios.read_bytes(), f"Asset drift: {name}"
        source = data.decode("utf-8")
        page = browser.new_page(viewport={"width": 226, "height": 288},
                                reduced_motion="reduce", color_scheme="dark")
        errors = load(page, source)
        wait(page, "window.GrapMail3D && GrapMail3D.renderer.calls>0")
        info = page.evaluate("()=>({revision:GrapMail3D.revision,webgl:GrapMail3D.webgl,"
                             "meshes:GrapMail3D.meshes,time:GrapMail3D.time,duration:GrapMail3D.duration})")
        assert info["revision"] == "160" and info["time"] == info["duration"] and info["meshes"] > 0
        for button in page.locator("#controls button").all():
            rect = button.bounding_box()
            assert rect["height"] >= 44 and rect["y"] + rect["height"] <= 288
        if number != 1:
            assert page.evaluate("document.querySelector('#caption').getBoundingClientRect().bottom <= document.querySelector('#controls').getBoundingClientRect().top")
        page.screenshot(path=str(OUT / f"small-{number}.png"))
        page.set_viewport_size({"width": 440, "height": 560})
        page.evaluate("GrapMail3D.seek(GrapMail3D.duration*.4)")
        page.screenshot(path=str(OUT / f"mid-{number}.png"))
        page.evaluate("GrapMail3D.seek(GrapMail3D.duration)")
        page.screenshot(path=str(OUT / f"final-{number}.png"))
        if number == 4:
            with Image.open(OUT / "final-4.png") as image:
                pale = sum(r>180 and g>180 and b>180 for r,g,b in image.convert("RGB").crop((35,45,250,370)).getdata())
                assert pale > 8000, "Light-mode screen is occluded"
        if number == 2:
            page.click("#accept")
            assert "Two messages" in page.locator("#caption").inner_text()
            page.click("#replay")
            page.click("#decline")
            assert "one message" in page.locator("#caption").inner_text()
        elif number == 3:
            page.click("#snooze")
            assert "return tomorrow" in page.locator("#caption").inner_text()
            page.click("#unsubscribe")
            assert "Future newsletters stopped" in page.locator("#caption").inner_text()
        elif number == 4:
            page.click("#theme")
            page.click("#alerts")
            assert "Priority alert delivered" in page.locator("#caption").inner_text()
            page.click("#alerts")
            assert "silently" in page.locator("#caption").inner_text()
        elif number == 5:
            page.evaluate("window.sent=[];window.ReactNativeWebView={postMessage:m=>sent.push(JSON.parse(m))}")
            page.click("#open")
            page.click("#open")
            assert page.evaluate("sent.length===1 && sent[0].type==='grapmail:open-mailbox' && sent[0].scene===5")
        page.evaluate("GrapMail3D.setHostActive(false)")
        frame = page.evaluate("GrapMail3D.renderer.frame")
        page.set_viewport_size({"width": 330, "height": 420})
        page.wait_for_timeout(200)
        assert page.evaluate("GrapMail3D.renderer.frame") == frame, "Inactive film drew a frame"
        page.evaluate("GrapMail3D.setHostActive(true)")
        wait(page, f"GrapMail3D.renderer.frame>{frame}")
        if number == 2:
            page.evaluate("window.lossExt=document.querySelector('canvas').getContext(GrapMail3D.webgl===2?'webgl2':'webgl').getExtension('WEBGL_lose_context');window.lossExt.loseContext()")
            wait(page, "GrapMail3D.contextLost")
            assert page.locator("#fallback").is_visible()
            page.wait_for_timeout(1200)
            page.evaluate("window.lossExt.restoreContext()")
            wait(page, "!GrapMail3D.contextLost && GrapMail3D.renderer.calls>0")
            assert "one message" in page.locator("#caption").inner_text()
            assert page.locator("#accept").is_disabled()
            page.screenshot(path=str(OUT / "restored-2.png"))
        page.evaluate("GrapMail3D.dispose()")
        assert page.locator("#viewport canvas").count() == 0
        assert not errors, errors
        report.append({"scene": number, "sha256": hashlib.sha256(data).hexdigest(), **info})
        print(json.dumps(report[-1]), flush=True)
        page.close()

    # Exercise the real fallback and WKWebView-shaped bridge without a GL context.
    page = browser.new_page(viewport={"width": 226, "height": 288})
    source = (ROOT / "Onboarding_Scenes" / NAMES[-1]).read_text()
    source = source.replace("<script src=", """<script>
      const originalGetContext=HTMLCanvasElement.prototype.getContext;
      HTMLCanvasElement.prototype.getContext=function(kind,...args){
        if(kind.startsWith('webgl')||kind==='experimental-webgl')return null;
        return originalGetContext.call(this,kind,...args)
      };
      </script><script src=""", 1)
    errors = load(page, source)
    assert page.locator("#fallback").is_visible()
    assert page.locator("#open").is_enabled()
    page.evaluate("window.webkit={messageHandlers:{grapmail:{postMessage:x=>window.iosCallback=x}}}")
    page.click("#open")
    assert page.evaluate("window.iosCallback.scene===5 && window.iosCallback.type==='grapmail:open-mailbox'")
    assert not errors, errors
    page.close()
    browser.close()
(OUT / "report.json").write_text(json.dumps(report, indent=2))
