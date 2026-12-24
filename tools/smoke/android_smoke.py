#!/usr/bin/env python3
"""Drives the installed Android application through adb and the accessibility tree.

usage: android_smoke.py <apk> <samples> <output> [language]
Elements are found by their real localized labels, so the check also covers accessibility names.
"""
import io, json, re, subprocess, sys, time, traceback
import xml.etree.ElementTree as ET
from pathlib import Path
from PIL import Image, ImageStat

APP = "org.infinilect.app"
RES = Path(__file__).resolve().parents[2] / "app/src/commonMain/composeResources"


def adb(*args, check=False, timeout=60, binary=False):
    p = subprocess.run(["adb", *args], capture_output=True, timeout=timeout)
    if check and p.returncode:
        raise AssertionError(f"adb {args[:3]}: {p.stderr.decode()[-300:]} {p.stdout.decode()[-300:]}")
    return p.stdout if binary else p.stdout.decode("utf-8", "replace")


def shell(command, **kw):
    return adb("shell", command, **kw)


class Node:
    def __init__(self, e):
        self.text, self.desc = e.get("text", ""), e.get("content-desc", "")
        self.package, self.kind = e.get("package", ""), e.get("class", "")
        self.clickable, self.scrollable = e.get("clickable") == "true", e.get("scrollable") == "true"
        self.box = tuple(map(int, re.findall(r"-?\d+", e.get("bounds", "[0,0][0,0]"))))
        self.center = ((self.box[0] + self.box[2]) // 2, (self.box[1] + self.box[3]) // 2)
        self.area = max(0, self.box[2] - self.box[0]) * max(0, self.box[3] - self.box[1])


class Run:
    def __init__(self, samples, out, language):
        self.samples, self.out, self.results, self.n, self.language = samples, out, [], 0, language
        names = RES / ("values" if language == "en" else f"values-{language}") / "strings.xml"
        self.strings = {e.get("name"): (e.text or "").replace("\\'", "'").replace('\\"', '"') for e in ET.parse(names).getroot().iter("string")}
        self.size = tuple(map(int, re.findall(r"(\d+)x(\d+)", shell("wm size"))[-1]))

    def s(self, name, *values):
        text = self.strings[name]
        for i, v in enumerate(values, 1):
            text = text.replace(f"%{i}$s", str(v))
        return text

    def nodes(self):
        for _ in range(6):
            raw = adb("exec-out", "uiautomator dump /dev/tty", timeout=40)
            start, end = raw.find("<?xml"), raw.rfind("</hierarchy>")
            if start >= 0 and end > 0:
                self.raw = raw[start:end + 12]
                return [Node(e) for e in ET.fromstring(self.raw).iter("node")]
            time.sleep(.7)
        raise AssertionError("The accessibility tree is not available: " + raw[-200:])

    def find(self, *labels, limit=15, package=None):
        end = time.time() + limit
        while True:
            hits = [n for n in self.nodes() if n.area > 0 and (n.text in labels or n.desc in labels) and (package is None or n.package == package)]
            if hits:
                return min(hits, key=lambda n: n.area)
            if time.time() > end:
                raise AssertionError(f"Not on screen: {labels}")
            time.sleep(.5)

    def has(self, *labels, limit=4):
        try:
            return self.find(*labels, limit=limit)
        except AssertionError:
            return None

    def tap(self, *labels, **kw):
        node = self.find(*labels, **kw)
        self.touch(*node.center)
        return node

    def touch(self, x, y, wait=.8):
        shell(f"input tap {x} {y}")
        time.sleep(wait)

    def middle(self, wait=1.2):
        w, h = self.screen()
        self.touch(w // 2, h // 2, wait)

    def screen(self):
        return Image.open(io.BytesIO(adb("exec-out", "screencap -p", binary=True))).size

    def image(self):
        return Image.open(io.BytesIO(adb("exec-out", "screencap -p", binary=True))).convert("RGB")

    def shot(self, name, wait=1.0):
        time.sleep(wait)
        self.n += 1
        image = self.image()
        image.save(self.out / f"{self.n:02d}-{name}.png")
        return image

    def go(self, destination):
        self.tap(self.s("navigate_to", self.s(destination)))
        time.sleep(1)

    def page(self, limit=15):
        """Page number the reader announces to accessibility services."""
        pattern = re.compile(re.escape(self.s("ui_page_1_s_of_2_s")).replace(re.escape("%1$s"), r"(\d+)").replace(re.escape("%2$s"), r"\d+"))
        end = time.time() + limit
        while time.time() < end:
            for n in self.nodes():
                m = pattern.search(n.desc) or pattern.search(n.text)
                if m and n.area:
                    return int(m.group(1))
            time.sleep(.5)
        raise AssertionError("No comic page is announced")

    def check(self, name, ok, detail=""):
        self.results.append(dict(name=name, ok=bool(ok), detail=str(detail)))
        print(("PASS " if ok else "FAIL ") + name + (f" ({detail})" if detail != "" else ""), flush=True)

    def step(self, name, action):
        try:
            action()
        except Exception as error:
            traceback.print_exc()
            self.check(name, False, repr(error)[:300])
            slug = name.replace(" ", "-")
            try:
                self.image().save(self.out / f"error-{slug}.png")
                (self.out / f"error-{slug}.xml").write_text(getattr(self, "raw", ""), encoding="utf-8")
            except Exception:
                pass

    def launch(self):
        shell(f"am start -W -n {APP}/.MainActivity")
        time.sleep(2)

    def home(self):
        """Back at the application shell from wherever a failed step left the device."""
        for _ in range(5):
            if self.has(self.s("navigate_to", self.s("home")), limit=2):
                return
            shell("input keyevent 4")
            time.sleep(1)
        shell(f"am force-stop {APP}")
        self.launch()

    def pick(self, name):
        """Looks for a file in the folder the system picker shows, scrolling down to its end."""
        w, h = self.size
        last = None
        for _ in range(8):
            nodes = self.nodes()
            hits = [n for n in nodes if n.text == name and n.area]
            if hits:
                self.touch(*hits[0].center, wait=2)
                return True
            seen = [n.text for n in nodes if n.text]
            if seen == last:
                break
            last = seen
            shell(f"input swipe {w // 2} {h * 3 // 4} {w // 2} {h * 2 // 5} 400")
            time.sleep(.8)
        return False

    def reveal(self, *labels):
        """Scrolls the current list until an element is on screen."""
        w, h = self.size
        for _ in range(6):
            hit = self.has(*labels, limit=1)
            if hit:
                return hit
            shell(f"input swipe {w // 2} {h * 3 // 4} {w // 2} {h * 2 // 5} 400")
            time.sleep(1)
        raise AssertionError(f"Not in the list: {labels}")

    def import_file(self, name):
        self.tap(self.s("import_file"))
        end = time.time() + 20
        while time.time() < end and not any("documentsui" in n.package for n in self.nodes()):
            time.sleep(.5)
        if not self.pick(name):
            drawer = self.find("Show roots", limit=6)
            self.touch(*drawer.center)
            # The toolbar behind the drawer can carry the same title, higher on the screen.
            rows = [n for n in self.nodes() if n.text == "Downloads" and n.area]
            self.touch(*max(rows, key=lambda n: n.center[1]).center, wait=2)
            if not self.pick(name):
                raise AssertionError(f"{name} is not listed by the document picker")
        end = time.time() + 60
        while time.time() < end:
            nodes = self.nodes()
            if any(n.package == APP for n in nodes) and not any(self.s("ui_importing") in (n.text, n.desc) or self.s("navigate_to", self.s("home")) in (n.text, n.desc) for n in nodes):
                time.sleep(1)
                return
            if any(n.text == self.s("ui_import_could_not_finish") for n in nodes):
                raise AssertionError(f"{name} was rejected")
            time.sleep(1)
        raise AssertionError(f"{name} did not open")


def light(image):
    w, h = image.size
    return ImageStat.Stat(image.crop((w // 3, h // 12, w * 2 // 3, h // 9)).convert("L")).mean[0]


def main(apk, samples, out, language):
    out.mkdir(parents=True, exist_ok=True)
    level = int(shell("getprop ro.build.version.sdk").strip())
    adb("install", "-r", str(apk), check=True, timeout=180)
    for f in sorted(samples.iterdir()):
        adb("push", str(f), f"/sdcard/Download/{f.name}", check=True)
        shell(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d 'file:///sdcard/Download/{f.name.replace(' ', '%20')}'")
    if level >= 30:
        shell("content call --method scan_volume --uri content://media --arg external_primary")
    if level >= 33:
        shell(f"cmd locale set-app-locales {APP} --locales {language}")
    else:
        language = "en"  # per-application languages do not exist before Android 13
    for scale in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"):
        shell(f"settings put global {scale} 0")
    shell("settings put system accelerometer_rotation 0; settings put system user_rotation 0; logcat -c")
    r = Run(samples, out, language)
    r.level = level
    print(f"API {level}, language {language}, screen {r.size}")
    memory = {}

    def start():
        r.launch()
        r.find(r.s("navigate_to", r.s("home")), limit=60)
        r.shot("home-empty")
        later = r.has(r.s("set_up_later"))
        if later:
            r.touch(*later.center)
        r.check("The application starts on Home", True)
    r.step("start", start)

    def comic():
        r.import_file("Marea alta.cbz")
        r.check("A comic opens after import", r.page() == 1)
        r.shot("comic")
        w, h = r.size
        r.touch(w * 9 // 10, h // 2, 1.5)
        r.check("A tap on the right side turns the page", r.page() == 2, r.page())
        shell(f"input swipe {w * 8 // 10} {h // 2} {w * 2 // 10} {h // 2} 200")
        time.sleep(1.5)
        r.check("A swipe turns the page", r.page() == 3, r.page())
        r.middle()
        r.shot("comic-controls")
        r.tap(r.s("ui_reading_mode"))
        labels = [r.s("ui_single_page"), r.s("ui_double_page")]
        r.shot("comic-sheet")
        boxes = [r.has(l) for l in labels]
        r.check("Page layouts are on screen without dragging the sheet", all(b and b.box[3] <= h for b in boxes))
        r.tap(r.s("ui_double_page"))
        time.sleep(1.5)
        r.shot("comic-double")
        r.tap(r.s("ui_reading_mode"))
        r.tap(r.s("ui_single_page"))
        time.sleep(1.5)
        shell("settings put system user_rotation 1")
        time.sleep(3)
        memory["page"] = r.page()
        r.shot("comic-landscape")
        shell("settings put system user_rotation 0")
        time.sleep(3)
        r.check("Rotation keeps the comic page", r.page() == memory["page"], memory["page"])
        shell("input keyevent 4")
        time.sleep(1.5)
        r.check("Back first hides the comic controls", not r.has(r.s("ui_reading_mode"), limit=1) and r.page() == memory["page"])
        shell("input keyevent 4")
        time.sleep(1.5)
        r.check("Back then leaves the comic", r.has(r.s("navigate_to", r.s("home")), limit=8))
    r.step("comic", comic)
    r.home()

    def epub():
        r.import_file("Moby-Dick.epub")
        w, h = r.size
        first = r.shot("epub")
        shell(f"input swipe {w // 2} {h * 3 // 4} {w // 2} {h // 4} 500")
        r.check("The EPUB scrolls", list(first.getdata())[::997] != list(r.shot("epub-scrolled").getdata())[::997])
        r.middle()
        r.shot("epub-controls")
        r.check("EPUB controls are announced", r.has(r.s("contents")) and r.has(r.s("next")))
        shell("input keyevent 4")
        time.sleep(1.5)
        r.home()
    r.step("epub", epub)
    r.home()

    def text():
        r.import_file("El cuervo.txt")
        r.shot("text")
        r.check("The text reader shows its title", r.has("El cuervo"))
        r.home()
    r.step("text", text)
    r.home()

    def pdf():
        r.import_file("Cuaderno de campo.pdf")
        r.check("The PDF opens on its first page", r.has("1 / 4", limit=20))
        r.shot("pdf")
        r.tap(r.s("next"))
        r.check("Next turns the PDF page", r.has("2 / 4", limit=10))
        r.shot("pdf-page-2")
        r.home()
    r.step("pdf", pdf)
    r.home()

    def shelf():
        for name in ("Frankenstein.epub", "Don Quijote.epub", "Veinte mil leguas.epub", "Hormiga 9.cbz", "Gato de tejado.cbz", "Kilometro cero.cbz"):
            r.import_file(name)
            r.home()
    r.step("shelf", shelf)
    r.home()

    def destinations():
        r.go("library")
        r.shot("library", 2.5)
        r.touch(*r.reveal(r.s("ui_cover_for_1_s", "Marea alta")).center)
        r.shot("details", 2)
        r.check("Details offer to continue", r.has(r.s("continue_reading")))
        r.tap(r.s("close"))
        for name in ("history", "search", "settings"):
            r.go(name)
            r.shot(name, 1.5)
        r.go("home")
        r.shot("home", 2)
        r.check("Every destination opens", True)
    r.step("destinations", destinations)
    r.home()

    def dark():
        r.go("settings")
        if not r.has(r.s("dark")):
            w, h = r.size
            shell(f"input swipe {w // 2} {h * 3 // 4} {w // 2} {h // 2} 400")
        r.tap(r.s("dark"))
        r.go("home")
        image = r.shot("home-dark", 2)
        r.check("The dark theme applies", light(image) < 60, round(light(image)))
        r.go("library")
        r.shot("library-dark", 2)
    r.step("dark theme", dark)
    r.home()

    def started():
        """Publications Home offers to continue, as announced to accessibility services."""
        titles = ("Marea alta", "Moby-Dick", "Cuaderno de campo", "El cuervo")
        labels = {r.s("ui_continue_1_s", t): t for t in titles}
        w, h = r.size
        found = set()
        for _ in range(3):
            nodes = [n for n in r.nodes() if n.area and n.desc in labels]
            found |= {labels[n.desc] for n in nodes}
            if not nodes:
                break
            y = nodes[0].center[1]
            shell(f"input swipe {w * 8 // 10} {y} {w * 3 // 10} {y} 300")
            time.sleep(.8)
        return sorted(found)

    def restart():
        r.go("home")
        memory["continue"] = started()
        shell("input keyevent 3")
        time.sleep(1.5)
        shell(f"am force-stop {APP}")
        r.launch()
        r.find(r.s("navigate_to", r.s("home")), limit=60)
        image = r.shot("home-restarted", 2)
        r.check("The theme survives a restart", light(image) < 60, round(light(image)))
        after = started()
        r.check("Continue reading shows the same publications after a restart", after == memory["continue"], f"{after}, before {memory['continue']}")
        r.go("library")
        r.touch(*r.reveal(r.s("ui_cover_for_1_s", "Marea alta")).center)
        r.tap(r.s("continue_reading"))
        time.sleep(3)
        page = r.page()
        r.shot("comic-resumed")
        r.check("The comic resumes on the same page after a restart", page == memory.get("page"), f"{page}, before {memory.get('page')}")
        r.home()
    r.step("restart", restart)

    crashes = shell("logcat -b crash -d")
    (out / "crash.log").write_text(crashes, encoding="utf-8")
    (out / "logcat.log").write_text(shell("logcat -d -v time", timeout=120)[-3_000_000:], encoding="utf-8")
    r.check("No crash was logged", APP not in crashes)
    failed = [x for x in r.results if not x["ok"]]
    (out / "results.json").write_text(json.dumps(r.results, indent=1, ensure_ascii=False), encoding="utf-8")
    print(f"{len(r.results) - len(failed)} passed, {len(failed)} failed")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main(Path(sys.argv[1]), Path(sys.argv[2]), Path(sys.argv[3]), sys.argv[4] if len(sys.argv) > 4 else "es"))
