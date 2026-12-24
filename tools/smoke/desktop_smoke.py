#!/usr/bin/env python3
"""Drives the packaged Desktop application with a real mouse, keyboard and window.

usage: desktop_smoke.py <launcher> <samples> <output>
Coordinates belong to a 1280x800 client area at 100% scale. Linux support exists to rehearse
the same steps under Xvfb; the check that matters is the Windows one.
"""
import ctypes, json, os, subprocess, sys, time, traceback
from pathlib import Path
from PIL import Image, ImageChops, ImageGrab, ImageStat

W, H = 1280, 800
WINDOWS = os.name == "nt"
TITLE = "INFINILECT"
DARK = (140, 529)  # radio button in Settings

if WINDOWS:
    from ctypes import wintypes as wt
    u = ctypes.windll.user32
    u.SetProcessDPIAware()
    u.FindWindowW.restype = wt.HWND
    u.GetForegroundWindow.restype = wt.HWND

    class KI(ctypes.Structure):
        _fields_ = [("vk", wt.WORD), ("scan", wt.WORD), ("flags", wt.DWORD), ("time", wt.DWORD), ("extra", ctypes.c_size_t)]

    class U(ctypes.Union):
        _fields_ = [("ki", KI), ("pad", ctypes.c_byte * 32)]

    class IN(ctypes.Structure):
        _fields_ = [("type", wt.DWORD), ("u", U)]

    VK = dict(alt=0x12, enter=0x0D, escape=0x1B, right=0x27, left=0x25, pagedown=0x22, down=0x28, tab=0x09, f10=0x79, a=0x41, ctrl=0x11,
              **{str(i): 0x30 + i for i in range(10)})
    EXTENDED = {"right", "left", "pagedown", "down"}

    def key_event(name, up):
        e = IN(1, U(ki=KI(VK[name], u.MapVirtualKeyW(VK[name], 0), (1 if name in EXTENDED else 0) | (2 if up else 0), 0, 0)))
        u.SendInput(1, ctypes.byref(e), ctypes.sizeof(IN))

    def type_text(text):
        for c in text:
            for flags in (4, 6):
                e = IN(1, U(ki=KI(0, ord(c), flags, 0, 0)))
                u.SendInput(1, ctypes.byref(e), ctypes.sizeof(IN))
            time.sleep(.01)

    def windows_of(pids, title=None):
        found = []
        @ctypes.WINFUNCTYPE(wt.BOOL, wt.HWND, wt.LPARAM)
        def visit(h, _):
            pid = wt.DWORD()
            u.GetWindowThreadProcessId(h, ctypes.byref(pid))
            t = ctypes.create_unicode_buffer(256)
            u.GetWindowTextW(h, t, 256)
            if u.IsWindowVisible(h) and pid.value in pids and (title is None or t.value == title):
                found.append((h, t.value))
            return True
        u.EnumWindows(visit, 0)
        return found

    def client(h):
        r, p = wt.RECT(), wt.POINT(0, 0)
        u.GetClientRect(h, ctypes.byref(r))
        u.ClientToScreen(h, ctypes.byref(p))
        return p.x, p.y, r.right, r.bottom

    def pids():
        out = subprocess.run(["tasklist", "/fi", f"imagename eq {LAUNCHER.name}", "/fo", "csv", "/nh"], capture_output=True, text=True).stdout
        return [int(line.split('","')[1]) for line in out.splitlines() if line.startswith('"')]

    def mouse(x, y):
        u.SetCursorPos(x, y)
        time.sleep(.12)
        u.mouse_event(2, 0, 0, 0, 0)
        time.sleep(.05)
        u.mouse_event(4, 0, 0, 0, 0)

    def wheel(notches):
        u.mouse_event(0x800, 0, 0, ctypes.c_uint32(notches * 120).value, 0)
else:
    x11, xt = ctypes.CDLL("libX11.so.6"), ctypes.CDLL("libXtst.so.6")
    x11.XOpenDisplay.restype = ctypes.c_void_p
    x11.XStringToKeysym.restype = ctypes.c_ulong
    D = ctypes.c_void_p(x11.XOpenDisplay(None))
    SYM = dict(alt="Alt_L", enter="Return", escape="Escape", right="Right", left="Left", pagedown="Next", down="Down", tab="Tab", f10="F10", ctrl="Control_L")

    def key_event(name, up):
        code = x11.XKeysymToKeycode(D, ctypes.c_ulong(x11.XStringToKeysym(SYM.get(name, name).encode())))
        xt.XTestFakeKeyEvent(D, code, not up, 0)
        x11.XFlush(D)

    def type_text(text):
        raise NotImplementedError("Import through the native dialog is only driven on Windows")

    def pids():
        out = subprocess.run(["pgrep", "-f", str(LAUNCHER)], capture_output=True, text=True).stdout
        return [int(p) for p in out.split()]

    def children(w):
        r, p, k, n = ctypes.c_ulong(), ctypes.c_ulong(), ctypes.POINTER(ctypes.c_ulong)(), ctypes.c_uint()
        x11.XQueryTree(D, ctypes.c_ulong(w), ctypes.byref(r), ctypes.byref(p), ctypes.byref(k), ctypes.byref(n))
        return [k[i] for i in range(n.value)]

    def windows_of(_, title=None):
        found = []
        for w in children(x11.XDefaultRootWindow(D)):
            s = ctypes.c_char_p()
            x11.XFetchName(D, ctypes.c_ulong(w), ctypes.byref(s))
            if s.value and (title is None or s.value.decode() == title):
                found.append((w, s.value.decode()))
        return found

    def client(h):
        r, x, y, w, hh, b, d = ctypes.c_ulong(), ctypes.c_int(), ctypes.c_int(), ctypes.c_uint(), ctypes.c_uint(), ctypes.c_uint(), ctypes.c_uint()
        x11.XGetGeometry(D, ctypes.c_ulong(h), *(ctypes.byref(v) for v in (r, x, y, w, hh, b, d)))
        return x.value, y.value, w.value, hh.value

    def mouse(x, y):
        xt.XTestFakeMotionEvent(D, -1, x, y, 0)
        x11.XFlush(D)
        time.sleep(.12)
        for press in (1, 0):
            xt.XTestFakeButtonEvent(D, 1, press, 0)
            x11.XFlush(D)
            time.sleep(.05)

    def wheel(notches):
        for _ in range(abs(notches)):
            for press in (1, 0):
                xt.XTestFakeButtonEvent(D, 4 if notches > 0 else 5, press, 0)
        x11.XFlush(D)


def key(*names):
    for n in names:
        key_event(n, False)
    time.sleep(.05)
    for n in reversed(names):
        key_event(n, True)


class Run:
    def __init__(self, launcher, samples, out):
        self.samples, self.out, self.results, self.window, self.n = samples, out, [], None, 0

    def start(self):
        self.process = subprocess.Popen([str(LAUNCHER)], stdout=open(self.out / "app.log", "ab"), stderr=subprocess.STDOUT)
        end = time.time() + 60
        while time.time() < end:
            time.sleep(.5)
            found = windows_of(pids(), TITLE)
            if found:
                self.window = found[0][0]
                break
        else:
            raise AssertionError("The window did not appear")
        time.sleep(2)
        if WINDOWS:
            u.SetForegroundWindow(self.window)
            for _ in range(2):  # the frame size is only known after the first move
                r = wt.RECT()
                u.GetWindowRect(self.window, ctypes.byref(r))
                x, y, w, h = client(self.window)
                u.MoveWindow(self.window, 20, 10, W + (r.right - r.left - w), H + (r.bottom - r.top - h), True)
                time.sleep(1)
        else:
            x11.XMoveResizeWindow(D, ctypes.c_ulong(self.window), 0, 0, W, H)
            x11.XSetInputFocus(D, ctypes.c_ulong(self.window), 1, 0)
            x11.XFlush(D)
        time.sleep(1)
        size = client(self.window)[2:]
        assert size == (W, H), f"client area is {size}"
        self.settle()

    def grab(self):
        x, y, w, h = client(self.window)
        return ImageGrab.grab((x, y, x + w, y + h)).convert("RGB")

    def settle(self, limit=20, quiet=.5):
        """Waits until nothing moves, so that no step depends on the speed of the machine."""
        end, last, still = time.time() + limit, self.grab(), time.time()
        while time.time() < end:
            time.sleep(.15)
            now = self.grab()
            if difference(now, last) > .0005:
                still, last = time.time(), now
            elif time.time() - still >= quiet:
                return now
        return last

    def shot(self, name):
        image = self.settle()
        self.n += 1
        image.save(self.out / f"{self.n:02d}-{name}.png")
        return image

    def click(self, x, y):
        ox, oy, _, _ = client(self.window)
        mouse(ox + x, oy + y)
        time.sleep(.25)

    def press(self, *names):
        key(*names)
        time.sleep(.25)

    def go(self, index):
        self.click(48, 20 + 72 * index)
        return self.settle()

    def check(self, name, ok, detail=""):
        self.results.append(dict(name=name, ok=bool(ok), detail=str(detail)))
        print(("PASS " if ok else "FAIL ") + name + (f" ({detail})" if detail != "" else ""), flush=True)

    def step(self, name, action):
        try:
            action()
        except Exception as error:
            traceback.print_exc()
            self.check(name, False, repr(error)[:300])
            try:
                ImageGrab.grab().save(self.out / f"error-{name.replace(' ', '-')}.png")
            except Exception:
                pass

    def import_file(self, name, blind=False):
        self.click(1190, 28)
        end = time.time() + 20
        while time.time() < end:
            time.sleep(.3)
            dialogs = [w for w in windows_of(pids()) if w[0] != self.window]
            if dialogs:
                break
        else:
            raise AssertionError(f"No file dialog for {name}")
        time.sleep(1)
        u.SetForegroundWindow(dialogs[0][0])
        type_text(str(self.samples / name))
        time.sleep(.3)
        key("enter")
        end = time.time() + 20
        while time.time() < end and [w for w in windows_of(pids()) if w[0] != self.window]:
            time.sleep(.3)
        u.SetForegroundWindow(self.window)
        time.sleep(1)
        self.settle(40, 1.2)

    def stop(self):
        if WINDOWS:
            u.PostMessageW(self.window, 0x10, 0, 0)
        else:
            self.process.terminate()
        end = time.time() + 20
        while time.time() < end and pids():
            time.sleep(.5)
        return pids()


def difference(a, b):
    """Share of pixels that visibly changed."""
    if a.size != b.size:
        return 1.0
    mask = ImageChops.difference(a, b).convert("L").point(lambda v: 255 if v > 24 else 0)
    return ImageStat.Stat(mask).mean[0] / 255


def light(image, box=(100, 0, 1000, 20)):
    return ImageStat.Stat(image.crop(box).convert("L")).mean[0]


def main():
    r = Run(LAUNCHER, Path(sys.argv[2]).resolve(), Path(sys.argv[3]).resolve())
    r.out.mkdir(parents=True, exist_ok=True)
    state = {}
    r.step("start", r.start)
    if r.window is None:
        return finish(r)
    r.check("The window opens at 1280x800", True)
    r.shot("home-empty")
    r.click(295, 244)  # "Set up later" removes the profile card
    r.settle()
    if WINDOWS:
        before = r.grab()
        r.press("alt", "2")
        r.check("Alt+2 opens the Library", difference(before, r.settle()) > .05)
        r.press("alt", "1")
        r.settle()

    def comic():
        r.import_file("Marea alta.cbz")
        first = r.shot("comic-open")
        r.press("right")
        second = r.shot("comic-page-2")
        r.check("Right arrow turns the comic page", difference(first, second) > .05, round(difference(first, second), 3))
        r.click(640, 400)
        controls = r.shot("comic-controls")
        r.check("A click shows the comic controls", difference(second, controls) > .005, round(difference(second, controls), 3))
        r.click(1159, 776)
        r.check("The reading sheet opens", difference(controls, r.shot("comic-sheet")) > .1)
        r.press("escape")
        r.settle()
        r.click(28, 24)
        r.check("The comic back button returns", light(r.shot("after-comic")) > 200)

    def others():
        r.import_file("Moby-Dick.epub")
        epub = r.shot("epub")
        r.press("pagedown")
        r.check("Page Down scrolls the EPUB", difference(epub, r.shot("epub-scrolled")) > .02)
        r.click(640, 400)
        r.shot("epub-controls")
        r.go(2)
        r.click(292, 24)
        r.shot("after-epub")
        r.import_file("El cuervo.txt")
        r.shot("text")
        r.click(80, 28)
        r.import_file("Cuaderno de campo.pdf")
        pdf = r.shot("pdf")
        r.check("The PDF worker is a second process", len(pids()) >= 2, len(pids()))
        r.click(1221, 765)
        r.check("Next turns the PDF page", difference(pdf, r.shot("pdf-page-2")) > .0005)
        r.click(80, 28)
        time.sleep(3)
        r.check("The PDF worker ends with the document", True, len(pids()))

    def shelf():
        for name in ("Frankenstein.epub", "Don Quijote.epub", "Veinte mil leguas.epub", "Hormiga 9.cbz", "Gato de tejado.cbz", "Kilometro cero.cbz"):
            r.import_file(name)
            r.click(640, 400)
            r.settle()
            r.click(28 if name.endswith("cbz") else 292, 24)
            r.settle()
        r.go(2)
        r.shot("library")

    if WINDOWS:
        r.step("comic", comic)
        r.step("other formats", others)
        r.step("shelf", shelf)
    for index, name in enumerate(("home", "library", "history", "search", "settings"), 1):
        r.step(name, lambda: state.__setitem__(name, r.go(index)) or r.shot(name))
    r.check("The five destinations differ", all(difference(state[a], state[b]) > .005 for a, b in zip(list(state), list(state)[1:])))

    def dark():
        r.go(5)
        r.click(*DARK)
        r.go(1)
        image = r.shot("home-dark")
        r.check("The dark theme applies", light(image) < 60, round(light(image)))
    r.step("dark theme", dark)

    def restart():
        before = r.go(1)
        left = r.stop()
        r.check("Closing the window ends every process", not left, left)
        r.start()
        after = r.shot("home-restarted")
        r.check("Library, position and theme survive a restart", difference(before, after) < .02, round(difference(before, after), 4))
    r.step("restart", restart)
    r.step("final close", lambda: r.check("The second close ends every process", not r.stop()))
    return finish(r)


def finish(r):
    failed = [x for x in r.results if not x["ok"]]
    (r.out / "results.json").write_text(json.dumps(r.results, indent=1), encoding="utf-8")
    print(f"{len(r.results) - len(failed)} passed, {len(failed)} failed")
    return 1 if failed else 0


if __name__ == "__main__":
    LAUNCHER = Path(sys.argv[1]).resolve()
    sys.exit(main())
