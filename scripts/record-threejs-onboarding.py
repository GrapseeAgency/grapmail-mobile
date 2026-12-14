from pathlib import Path
from playwright.sync_api import sync_playwright
import hashlib, json, math, subprocess, tempfile, time

root=Path.cwd()
out=root/"recordings"
out.mkdir(exist_ok=True)
fps=15
names=["GrapMail_Sanctuary_Reveal.html","GrapMail_Scene02_ScreenerGate.html","GrapMail_Scene03_TameTheClutter.html","GrapMail_Scene04_ChooseYourRhythm.html","GrapMail_Scene05_YourInboxIsYoursAgain.html"]
report=[]
with sync_playwright() as pw:
    browser=pw.chromium.launch(executable_path="/usr/bin/google-chrome",headless=True,args=["--no-sandbox","--enable-webgl","--ignore-gpu-blocklist","--use-gl=angle","--use-angle=swiftshader","--enable-unsafe-swiftshader","--disable-dev-shm-usage"])
    for i,name in enumerate(names,1):
        raw=(root/"Onboarding_Scenes"/name).read_bytes()
        assert raw==(root/f"android/app/src/main/assets/onboarding/onboarding_scene_{i}.html").read_bytes()==(root/f"ios/GrapMail/onboarding/onboarding_scene_{i}.html").read_bytes()
        page=browser.new_page(viewport={"width":360,"height":458},device_scale_factor=1,reduced_motion="reduce",color_scheme="dark")
        errors=[]
        page.on("pageerror",lambda e:errors.append(str(e)))
        page.route("http://**/*",lambda route:route.abort())
        page.route("https://**/*",lambda route:route.abort())
        source=raw.decode("utf-8").replace("</head>","<style>:root{--grapmail-native-background:#020817}</style></head>",1)
        page.set_content(source,wait_until="load",timeout=90000)
        deadline=time.monotonic()+45
        while time.monotonic()<deadline and not page.evaluate("!!window.GrapMail3D && GrapMail3D.renderer.calls>0"):
            page.wait_for_timeout(100)
        assert page.evaluate("!!window.GrapMail3D && GrapMail3D.renderer.calls>0"),"WebGL initialization failed"
        duration=page.evaluate("GrapMail3D.duration")
        with tempfile.TemporaryDirectory() as folder:
            d=Path(folder)
            n=0
            def capture(seconds):
                global n
                for k in range(math.ceil(seconds*fps)+1):
                    t=min(seconds,k/fps)
                    page.evaluate("(t)=>GrapMail3D.seek(t)",t)
                    page.screenshot(path=str(d/f"{n:05d}.png"),timeout=30000)
                    n+=1
            capture(duration)
            if i==2:
                # Demonstrate the actual sender decision after the introduction.
                page.click("#accept")
                capture(2.5)
                assert "Two messages" in page.locator("#caption").inner_text()
            page.screenshot(path=str(out/f"scene-{i}-final.png"))
            subprocess.run(["ffmpeg","-hide_banner","-loglevel","error","-y","-framerate",str(fps),"-i",str(d/"%05d.png"),"-vf","tpad=stop_mode=clone:stop_duration=1.2","-an","-c:v","libx264","-preset","fast","-crf","20","-pix_fmt","yuv420p","-movflags","+faststart",str(out/f"scene-{i}.mp4")],check=True)
        assert not errors,errors
        report.append({"scene":i,"sha256":hashlib.sha256(raw).hexdigest(),"webgl":page.evaluate("GrapMail3D.webgl"),"frames":n,"fps":fps,"caption":page.locator("#caption").inner_text()})
        print(json.dumps(report[-1]),flush=True)
        page.close()
    browser.close()
(out/"report.json").write_text(json.dumps(report,indent=2))
