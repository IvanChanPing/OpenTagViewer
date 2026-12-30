import os, shlex, subprocess, sys, time, urllib.request

OUT = "live-log"
os.makedirs(OUT, exist_ok=True)


def adb(*args, check=False):
    result = subprocess.run(["adb", *args], capture_output=True, text=True)
    if check and result.returncode:
        raise SystemExit(f"adb {args}: {result.stdout}{result.stderr}")
    return result.stdout


BOX = os.environ["LIVE_BOX"]


def upload(path, name):
    subprocess.run(["curl", "-sf", "-m", "30", "-o", "/dev/null", "-F", f"file=@{path};filename={name}", f"{BOX}/vol-upload/upload"])


def command():
    """The one pending action as (number, adb arguments)."""
    try:
        with urllib.request.urlopen(f"{BOX}/trackers/static/emucmd-otvgl.txt?t={time.time()}", timeout=10) as r:
            number, _, rest = r.read().decode().strip().partition(" ")
            return int(number), shlex.split(rest)
    except (OSError, ValueError):
        return 0, []


def answer(number, text):
    adb("wait-for-device")
    time.sleep(1.5)
    with open("s.png", "wb") as image:
        image.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
    for _ in range(4):
        adb("shell", "rm", "-f", "/sdcard/s.xml")  # a failed dump must never show the previous screen
        adb("shell", "uiautomator", "dump", "/sdcard/s.xml")
        xml = adb("exec-out", "cat", "/sdcard/s.xml")
        if "<node" in xml:
            break
        time.sleep(1)
    for name, body in (("s.xml", xml), ("s.txt", text)):
        with open(name, "w") as f:
            f.write(body)
    for ext in ("png", "xml", "txt"):  # txt last: it tells the other end that the answer is complete
        upload(f"s.{ext}", f"emulive-otvgl-{number}.{ext}")
    os.makedirs("live-out", exist_ok=True)
    os.replace("s.png", f"live-out/{number}.png")
    os.replace("s.xml", f"live-out/{number}.xml")


def main():
    last = command()[0]  # ignore anything left over from an earlier session
    adb("wait-for-device")
    # "Boot completed" comes seconds before shared storage accepts files (run 51734494443), so try a real one.
    for _ in range(120):
        if "ok" in adb("shell", "mkdir -p /sdcard/Pictures && touch /sdcard/Pictures/ready.tmp && rm /sdcard/Pictures/ready.tmp && echo ok"):
            break
        time.sleep(1)
    else:
        raise SystemExit("shared storage never accepted a file")
    for apk in sys.argv[1:]:
        adb("install", "-r", apk, check=True)
    print("READY, waiting for actions", flush=True)
    with open("ready.txt", "w") as f:
        f.write(f"baseline {last}\n")
    upload("ready.txt", "emulive-otvgl-ready.txt")
    heard = time.time()
    while time.time() - heard < 900:
        number, args = command()
        if number <= last:
            time.sleep(1)
            continue
        last, heard = number, time.time()
        print(f"{time.strftime('%T')} adb {' '.join(args)}", flush=True)
        if args == ["quit"]:
            answer(number, "bye")
            break
        done = subprocess.run(["adb", *args], capture_output=True, text=True, timeout=120)
        answer(number, (done.stdout + done.stderr)[-20000:])


try:
    main()
finally:
    with open(f"{OUT}/logcat.txt", "w") as log:
        log.write(adb("logcat", "-d"))
