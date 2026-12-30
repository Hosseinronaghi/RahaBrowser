"""Exercise the minified APK on an ephemeral Android emulator."""
import re, subprocess, time, threading, wave, http.server, tempfile, os
import xml.etree.ElementTree as ET

pkg = "com.raha.browser.tv.qa"
def adb(*args):
    return subprocess.check_output(["adb",*args],text=True,timeout=30)
def check(name, focused=False):
    for _ in range(6):
        time.sleep(.15)
        try:
            adb("shell","uiautomator","dump","/sdcard/raha.xml")
            root=ET.fromstring(adb("exec-out","cat","/sdcard/raha.xml"))
            nodes=[n for n in root.iter() if n.get("resource-id","").endswith("/"+name)]
            if nodes and (not focused or nodes[0].get("focused")=="true"):
                print("Verified",name,"focus" if focused else "")
                return nodes[0]
        except (ET.ParseError,subprocess.CalledProcessError):
            pass
    print(adb("exec-out","cat","/sdcard/raha.xml")[:1400])
    print(adb("logcat","-b","crash","-d")[-2500:])
    raise AssertionError(name)
with tempfile.TemporaryDirectory() as folder:
    os.chdir(folder)
    with wave.open("audio.wav","w") as w:
        w.setparams((1,2,16000,0,"NONE","not compressed"))
        w.writeframes(bytes(16000*2*90))
    server=http.server.ThreadingHTTPServer(("127.0.0.1",0),http.server.SimpleHTTPRequestHandler)
    threading.Thread(target=server.serve_forever,daemon=True).start()
    adb("reverse","tcp:8910","tcp:"+str(server.server_port))
    component=pkg+"/com.raha.browser.tv.MainActivity"
    adb("shell","am","start","-W","-n",component)
    def key(code): adb("shell","input","keyevent",str(code))
    def capture(name):
        with open(os.path.join(os.environ.get("RUNNER_TEMP",folder),name+".png"),"wb") as screenshot:
            subprocess.run(["adb","exec-out","screencap","-p"],stdout=screenshot,check=True)
    check("webContainer")
    time.sleep(1)
    capture("home")
    key(82)
    check("desktopButton",True)
    capture("tools")
    key(4)
    check("webContainer")
    adb("shell","am","start","-W","-n",component,"-a","android.intent.action.VIEW","-d","http://127.0.0.1:8910/audio.wav")
    time.sleep(3)
    print([x for x in adb("shell","dumpsys","window").splitlines() if "mCurrentFocus" in x])
    adb("shell","input","keyevent","23")
    # Capture the focused native view immediately; UIAutomator waits for an idle accessibility tree,
    # which the playing time counter and auto-hide timer can prevent.
    for _ in range(3):
        top=adb("shell","dumpsys","activity","top")
        rows=[l.strip() for l in top.splitlines() if "id/raha_play" in l]
        if any(re.search(r" V[^ ]+ [.R]F",x) for x in rows):break
        time.sleep(.08)
    print("Play focus",rows)
    if not any(re.search(r" V[^ ]+ [.R]F",x) for x in rows):
        print([x for x in top.splitlines() if "mCurrentFocus" in x or "id/raha_" in x or "ACTIVITY " in x][-20:])
        adb("shell","input","keyevent","4")
        adb("shell","input","keyevent","23")
        check("raha_play",True)
    print("Verified raha_play focus")
    capture("player")
    adb("shell","input","keyevent","23")
    adb("shell","input","keyevent","86")
    check("webContainer")
    assert "FATAL EXCEPTION" not in adb("logcat","-b","crash","-d")
