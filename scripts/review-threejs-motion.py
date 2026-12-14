"""Render the exact assets using WebGL and test genuine time-driven motion."""
from pathlib import Path
from playwright.sync_api import sync_playwright
from PIL import Image, ImageChops, ImageStat
from io import BytesIO
import hashlib, json, math, subprocess, sys, tempfile, time

i=int(sys.argv[1])
names=["GrapMail_Sanctuary_Reveal.html","GrapMail_Scene02_ScreenerGate.html","GrapMail_Scene03_TameTheClutter.html","GrapMail_Scene04_ChooseYourRhythm.html","GrapMail_Scene05_YourInboxIsYoursAgain.html"]
root=Path.cwd()
out=root/"recordings"
out.mkdir(exist_ok=True)
raw=(root/"Onboarding_Scenes"/names[i-1]).read_bytes()
assert raw==(root/f"android/app/src/main/assets/onboarding/onboarding_scene_{i}.html").read_bytes()==(root/f"ios/GrapMail/onboarding/onboarding_scene_{i}.html").read_bytes()
source=raw.decode("utf-8").replace("</head>","<style>:root{--grapmail-native-background:#020817}</style></head>",1)
fps=20
def difference(a,b):
    return sum(ImageStat.Stat(ImageChops.difference(a.convert("RGB"),b.convert("RGB"))).mean)/3
with sync_playwright() as pw:
    browser=pw.chromium.launch(executable_path="/usr/bin/google-chrome",headless=True,args=["--no-sandbox","--enable-webgl","--ignore-gpu-blocklist","--use-gl=angle","--use-angle=swiftshader","--enable-unsafe-swiftshader","--disable-dev-shm-usage"])
    page=browser.new_page(viewport={"width":360,"height":458},device_scale_factor=1,reduced_motion="reduce",color_scheme="dark")
    errors=[]
    page.on("pageerror",lambda e:errors.append(str(e)))
    page.route("http://**/*",lambda r:r.abort())
    page.route("https://**/*",lambda r:r.abort())
    page.set_content(source,wait_until="load",timeout=90000)
    def wait(expr,seconds=45):
        deadline=time.monotonic()+seconds
        while time.monotonic()<deadline:
            if page.evaluate(expr):return
            page.wait_for_timeout(100)
        raise AssertionError(expr)
    wait("!!window.GrapMail3D && GrapMail3D.renderer.calls>0")
    assert page.evaluate("GrapMail3D.revision==='160'")
    duration=page.evaluate("GrapMail3D.duration")
    # Even when the system disables autoplay, explicit replay must really advance time.
    page.click("#replay")
    wait("GrapMail3D.playing && GrapMail3D.time>0",6)
    t1=page.evaluate("GrapMail3D.time")
    a=Image.open(BytesIO(page.locator("#viewport").screenshot())).convert("RGB")
    page.wait_for_timeout(850)
    t2=page.evaluate("GrapMail3D.time")
    b=Image.open(BytesIO(page.locator("#viewport").screenshot())).convert("RGB")
    live_difference=difference(a,b)
    assert t2>t1 and live_difference>.25,(t1,t2,live_difference)
    page.evaluate("GrapMail3D.seek(0)")
    with tempfile.TemporaryDirectory() as folder:
        d=Path(folder);n=0;changed=0;last=None;motion_sum=0
        area=page.locator("#viewport").bounding_box()
        crop=(math.ceil(area["x"]),math.ceil(area["y"]),math.floor(area["x"]+area["width"]),math.floor(area["y"]+area["height"]))
        def capture(seconds):
            global n,changed,last,motion_sum
            for k in range(math.ceil(seconds*fps)+1):
                t=min(seconds,k/fps)
                page.evaluate("(t)=>GrapMail3D.seek(t)",t)
                data=page.screenshot(path=str(d/f"{n:05d}.png"),timeout=30000)
                im=Image.open(BytesIO(data)).convert("RGB").crop(crop)
                if last is not None:
                    delta=difference(im,last)
                    changed+=delta>.10
                    motion_sum+=delta
                last=im;n+=1
        capture(duration)
        page.screenshot(path=str(out/f"scene-{i}-final.png"))
        if i==2:
            page.click("#accept");capture(page.evaluate("GrapMail3D.actionDuration"))
            assert "Two messages" in page.locator("#caption").inner_text()
            page.screenshot(path=str(out/"accepted.png"))
            page.click("#replay");page.evaluate("GrapMail3D.seek(GrapMail3D.duration)")
            page.click("#decline")
            assert "one message" in page.locator("#caption").inner_text()
            page.screenshot(path=str(out/"declined.png"))
        elif i==3:
            page.click("#snooze");assert "return tomorrow" in page.locator("#caption").inner_text()
            page.click("#unsubscribe");assert "Future newsletters stopped" in page.locator("#caption").inner_text()
        elif i==4:
            page.click("#theme")
            page.click("#alerts");assert "Priority alert delivered" in page.locator("#caption").inner_text()
            page.click("#alerts");assert "silently" in page.locator("#caption").inner_text()
        elif i==5:
            page.evaluate("window.sent=[];window.ReactNativeWebView={postMessage:m=>sent.push(JSON.parse(m))}")
            page.click("#open");page.click("#open");assert page.evaluate("sent.length===1&&sent[0].scene===5")
        assert changed>=n*.50, f"Scene {i}: only {changed}/{n} artwork frames move"
        subprocess.run(["ffmpeg","-hide_banner","-loglevel","error","-y","-framerate",str(fps),"-i",str(d/"%05d.png"),"-vf","tpad=stop_mode=clone:stop_duration=0.7","-an","-c:v","libx264","-preset","fast","-crf","19","-pix_fmt","yuv420p","-movflags","+faststart",str(out/f"scene-{i}.mp4")],check=True)
        # Rendered storyboard, using the actual animation frames.
        from PIL import ImageDraw
        frames=list(sorted(d.glob("*.png")))
        sheet=Image.new("RGB",(180*6,229),"#020817")
        for j in range(6):
            im=Image.open(frames[round(j*(len(frames)-1)/5)]).convert("RGB").resize((180,229))
            sheet.paste(im,(180*j,0))
        sheet.save(out/f"scene-{i}-motion.png")
    assert not errors,errors
    info={"scene":i,"sha256":hashlib.sha256(raw).hexdigest(),"webgl":page.evaluate("GrapMail3D.webgl"),"frames":n,"moving_artwork_frames":changed,"mean_artwork_delta":round(motion_sum/max(1,n-1),3),"live_delta":round(live_difference,3),"fps":fps}
    print(json.dumps(info),flush=True)
    (out/f"scene-{i}.json").write_text(json.dumps(info,indent=2))
    browser.close()
