from pathlib import Path
from playwright.sync_api import sync_playwright
from PIL import Image,ImageDraw
import json, base64
p=Path("Onboarding_Scenes")
out=Path("preview")
out.mkdir(exist_ok=True)
names=["GrapMail_Sanctuary_Reveal.html","GrapMail_Scene02_ScreenerGate.html","GrapMail_Scene03_TameTheClutter.html","GrapMail_Scene04_ChooseYourRhythm.html","GrapMail_Scene05_YourInboxIsYoursAgain.html"]
vendor=base64.b64encode((p/"three.min.js").read_bytes()).decode()
report=[]
with sync_playwright() as pw:
    browser=pw.chromium.launch(executable_path="/usr/bin/google-chrome",headless=True,args=["--no-sandbox","--enable-webgl","--ignore-gpu-blocklist","--use-gl=angle","--use-angle=swiftshader","--enable-unsafe-swiftshader","--disable-dev-shm-usage"])
    for i,name in enumerate(names,1):
        page=browser.new_page(viewport={"width":440,"height":560},device_scale_factor=1,reduced_motion="reduce")
        errors=[]
        page.on("pageerror",lambda e: errors.append(str(e)))
        html=(p/name).read_text().replace('src="three.min.js"', 'src="data:text/javascript;base64,'+vendor+'"')
        rendered=html.replace("</head>","<style>:root{--grapmail-native-background:#020817}</style></head>",1)
        page.set_content(rendered,wait_until="load",timeout=90000)
        page.wait_for_function("!!window.GrapMail3D",timeout=45000)
        info=page.evaluate("({revision:GrapMail3D.revision,webgl:GrapMail3D.webgl,meshes:GrapMail3D.meshes,duration:GrapMail3D.duration,render:GrapMail3D.renderer,caption:document.getElementById('caption').textContent})")
        page.evaluate("GrapMail3D.seek(GrapMail3D.duration)")
        page.screenshot(path=str(out/f"final{i}.png"))
        if i==4:
            im=Image.open(out/"final4.png").convert("RGB")
            pale=sum(1 for r,g,b in im.crop((35,45,250,370)).getdata() if r>180 and g>180 and b>180)
            assert pale>8000, "Phone light-mode screen is occluded"
        page.evaluate("GrapMail3D.seek(GrapMail3D.duration*.4)")
        page.screenshot(path=str(out/f"mid{i}.png"))
        page.evaluate("GrapMail3D.seek(GrapMail3D.duration)")
        if i==2:
            page.click("#accept")
            page.screenshot(path=str(out/"accepted.png"))
            assert "Two messages" in page.locator("#caption").inner_text()
            page.click("#replay")
            page.click("#decline")
            assert "one message" in page.locator("#caption").inner_text()
            page.screenshot(path=str(out/"declined.png"))
        if i==3:
            page.click("#snooze")
            assert "return tomorrow" in page.locator("#caption").inner_text()
            page.click("#unsubscribe")
            assert "Future newsletters stopped" in page.locator("#caption").inner_text()
        if i==4:
            page.click("#theme")
            page.click("#alerts")
            assert "Priority alert delivered" in page.locator("#caption").inner_text()
            page.click("#alerts")
            assert "silently" in page.locator("#caption").inner_text()
        if i==5:
            page.evaluate("window.sent=[];window.ReactNativeWebView={postMessage:m=>sent.push(JSON.parse(m))}")
            page.click("#open")
            page.click("#open")
            assert page.evaluate("sent.length===1&&sent[0].type==='grapmail:open-mailbox'")
        report.append({"scene":i,**info,"errors":errors})
        assert not errors, errors
        page.close()
        small=browser.new_page(viewport={"width":240,"height":306},device_scale_factor=1,reduced_motion="reduce")
        small.set_content(rendered,wait_until="load",timeout=90000)
        small.wait_for_function("!!window.GrapMail3D")
        if i!=1:
            assert small.evaluate("document.getElementById(\"caption\").getBoundingClientRect().bottom <= document.getElementById(\"controls\").getBoundingClientRect().top"), "Compact caption overlaps controls"
        small.screenshot(path=str(out/f"small{i}.png"))
        small.close()
        (out/f"scene{i}.html").write_text(html)
        print(json.dumps(report[-1]),flush=True)
    browser.close()
(out/"report.json").write_text(json.dumps(report,indent=2))
for prefix in ["final","mid","small"]:
    ims=[Image.open(out/f"{prefix}{i}.png").convert("RGB") for i in range(1,6)]
    w,h=308,392
    if prefix=="small":w,h=240,306
    im=Image.new("RGB",(w*5,h+28),"#020817")
    d=ImageDraw.Draw(im)
    for j,img in enumerate(ims):
        im.paste(img.resize((w,h),Image.Resampling.LANCZOS),(w*j,0))
        d.text((w*j+10,h+8),["Address","Screener","Subscriptions","Rhythm","Ready"][j],fill="#dce9fa")
    im.save(out/f"{prefix}_contact.png")
