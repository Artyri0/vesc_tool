"""Capture all tabs on a connected phone or CI emulator. Never writes VESC settings."""
import argparse
import re
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path

PACKAGE = "com.openmi.ride"


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--serial", required=True)
    parser.add_argument("--ci-pixel", action="store_true", help="Allow fixed navigation coordinates on the test AVD")
    parser.add_argument("--output", type=Path, default=Path("build/screens"))
    args = parser.parse_args()
    if args.ci_pixel and not args.serial.startswith("emulator-"):
        parser.error("--ci-pixel requires an emulator")
    out = args.output
    out.mkdir(parents=True, exist_ok=True)

    def adb(*command, binary=False):
        result = subprocess.check_output(["adb", "-s", args.serial, *command], timeout=30)
        return result if binary else result.decode(errors="replace").strip()

    def screen():
        path = "/data/local/tmp/openmi-ui.xml"
        try:
            adb("shell", "uiautomator", "dump", path)
            data = adb("exec-out", "cat", path)
        finally:
            adb("shell", "rm", "-f", path)
        if "<hierarchy" not in data or "</hierarchy>" not in data:
            return []
        return list(ET.fromstring(data[data.index("<hierarchy"):data.index("</hierarchy>") + 12]).iter("node"))

    def find(label):
        for _ in range(2 if args.ci_pixel else 5):
            nodes = screen()
            for node in nodes:
                if node.get("package") != PACKAGE:
                    continue
                if any(label == item.strip() for k in ("text", "content-desc") for item in re.split("[,\\n]", node.get(k, ""))):
                    x, y, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
                    return str((x + right) // 2), str((y + bottom) // 2)
            time.sleep(1)
        if args.ci_pixel:
            print("No accessibility match", label, [(n.get("text"), n.get("content-desc"), n.get("bounds")) for n in nodes if n.get("text") or n.get("content-desc")][-12:])
            return None
        raise RuntimeError(f"Missing UI element: {label}")

    def capture(name):
        if not args.ci_pixel and not any(node.get("package") == PACKAGE for node in screen()):
            raise RuntimeError("App is no longer in the foreground")
        png = adb("exec-out", "screencap", "-p", binary=True)
        assert png.startswith(b"\x89PNG")
        (out / f"{name}.png").write_bytes(png)
        print("Captured", name, len(png), flush=True)

    since = adb("shell", "date", "+%s.000")
    print(adb("shell", "am", "start", "-W", "-n", PACKAGE + "/.MainActivity"))
    time.sleep(7 if args.ci_pixel else 3)
    pid = adb("shell", "pidof", PACKAGE).split()[0]

    def log(*command):
        return adb("logcat", "-d", "-T", since, "--pid=" + pid, *command)

    try:
        maps_ok = False
        for tab, label in [("Start", "Tools"), ("RT Data", "ODOMETER"), ("Map 3D", "Open CSV"), ("BMS", "PACK"), ("Config", "Current & Duty")]:
            if tab != "Start" or not args.ci_pixel:
                target = find(tab)
                if target is None:
                    # AVD only, 1080 x 2400 at 420 dpi. Five equally sized toolbar slots.
                    target = ({"RT Data": "388", "Map 3D": "540", "BMS": "692", "Config": "845"}[tab], "2232")
                adb("shell", "input", "tap", *target)
                time.sleep(2)
            if not args.ci_pixel and tab != "Start":
                find(label)
            if tab == "Map 3D":
                for _ in range(25):
                    if "Base map features rendered" in log("-s", "OpenMiMap"):
                        maps_ok = True
                        break
                    time.sleep(1)
                time.sleep(2)
            capture(tab.replace(" ", ""))
            if tab in ("BMS", "Config"):
                width, height = map(int, re.findall(r"(\d+)x(\d+)", adb("shell", "wm", "size"))[-1])
                x = str(width // 2)
                for _ in range(4):
                    adb("shell", "input", "swipe", x, str(height * 3 // 4), x, str(height // 4), "350")
                time.sleep(1)
                capture(tab + "-bottom")
        if args.ci_pixel:
            print(adb("shell", "dumpsys", "window", "displays").split("mCurrentFocus=")[-1][:100])
            print("\n".join(line for line in log().splitlines() if any(tag in line.lower() for tag in ("mbgl", "maplibre", "egl", "openmimap", "androidruntime")) and "http" not in line)[-3200:])
        if not maps_ok:
            raise RuntimeError("No base map render confirmation")
    finally:
        crashes = log("-b", "crash")
        (out / "crash.log").write_text(crashes)
        print(log("-s", "OpenMiMap"))
        print("Crash buffer:", crashes or "empty")
        if crashes or pid not in adb("shell", "pidof", PACKAGE).split():
            raise RuntimeError("VESC Tool MI crashed or restarted")


if __name__ == "__main__":
    main()
