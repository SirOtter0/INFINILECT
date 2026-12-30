#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Smoke-test normal desktop shutdown under X11/XWayland or Windows."""
import argparse
import ctypes as C
from ctypes import wintypes as W
import os
from pathlib import Path
import re
import shutil
import signal
import subprocess
import sys
import tempfile
import time

START_SECONDS = 45
CLOSE_SECONDS = 15
TITLE = "INFINILECT"
DBUS_LAUNCH = Path("/usr/bin/dbus-launch")


def bind(lib, name, result, *args):
    function = getattr(lib, name)
    function.argtypes = args
    function.restype = result
    return function


class XWindowAttributes(C.Structure):
    _fields_ = [
        ("x", C.c_int), ("y", C.c_int), ("width", C.c_int), ("height", C.c_int),
        ("border_width", C.c_int), ("depth", C.c_int), ("visual", C.c_void_p),
        ("root", C.c_ulong), ("class_", C.c_int), ("bit_gravity", C.c_int),
        ("win_gravity", C.c_int), ("backing_store", C.c_int), ("backing_planes", C.c_ulong),
        ("backing_pixel", C.c_ulong), ("save_under", C.c_int), ("colormap", C.c_ulong),
        ("map_installed", C.c_int), ("map_state", C.c_int), ("all_event_masks", C.c_long),
        ("your_event_mask", C.c_long), ("do_not_propagate_mask", C.c_long),
        ("override_redirect", C.c_int), ("screen", C.c_void_p),
    ]


class X11:
    launch_options = {"start_new_session": True}

    def __init__(self):
        x = C.CDLL("libX11.so.6")
        ptr, ulong, integer = C.c_void_p, C.c_ulong, C.c_int
        self.display = bind(x, "XOpenDisplay", ptr, C.c_char_p)(None)
        if not self.display:
            raise RuntimeError("Cannot open X11 display. Run in a graphical session or under xvfb-run.")
        self.close_display = bind(x, "XCloseDisplay", integer, ptr)
        self.root = bind(x, "XDefaultRootWindow", ulong, ptr)(self.display)
        atom = bind(x, "XInternAtom", ulong, ptr, C.c_char_p, integer)
        self.pid_atom = atom(self.display, b"_NET_WM_PID", 0)
        self.protocols = atom(self.display, b"WM_PROTOCOLS", 0)
        self.delete = atom(self.display, b"WM_DELETE_WINDOW", 0)
        self.tree = bind(x, "XQueryTree", integer, ptr, ulong, ptr, ptr, ptr, ptr)
        self.attributes = bind(x, "XGetWindowAttributes", integer, ptr, ulong, ptr)
        self.name = bind(x, "XFetchName", integer, ptr, ulong, ptr)
        self.prop = bind(x, "XGetWindowProperty", integer, ptr, ulong, ulong, C.c_long,
                         C.c_long, integer, ulong, ptr, ptr, ptr, ptr, ptr)
        self.free = bind(x, "XFree", integer, ptr)
        self.send = bind(x, "XSendEvent", integer, ptr, ulong, integer, C.c_long, ptr)
        self.sync = bind(x, "XSync", integer, ptr, integer)
        # A window can disappear between XQueryTree and the next query.
        self.on_error = C.CFUNCTYPE(integer, ptr, ptr)(lambda display, event: 0)
        self.set_error = bind(x, "XSetErrorHandler", ptr, ptr)
        self.previous = self.set_error(self.on_error)

    def attach(self, proc):
        self.pid = proc.pid

    def live(self):
        # The private session survives reparenting when the launcher exits.
        pids = set()
        for path in Path("/proc").iterdir():
            if path.name.isdecimal():
                try:
                    fields = (path / "stat").read_bytes().rsplit(b") ", 1)[1].split()
                except (FileNotFoundError, ProcessLookupError, PermissionError):
                    continue
                if int(fields[3]) == self.pid and fields[0] != b"Z":
                    pids.add(int(path.name))
        return pids

    def owner(self, window):
        kind, fmt, count, rest = C.c_ulong(), C.c_int(), C.c_ulong(), C.c_ulong()
        value = C.POINTER(C.c_ulong)()
        status = self.prop(self.display, window, self.pid_atom, 0, 1, 0, 6,  # XA_CARDINAL
                           C.byref(kind), C.byref(fmt), C.byref(count), C.byref(rest), C.byref(value))
        if value:
            try:
                if status == 0 and kind.value == 6 and fmt.value == 32 and count.value == 1:
                    return value[0]
            finally:
                self.free(value)
        return None

    def find(self, pids, parent=None, depth=0):
        root, above = C.c_ulong(), C.c_ulong()
        children, count = C.POINTER(C.c_ulong)(), C.c_uint()
        if not self.tree(self.display, parent or self.root, C.byref(root), C.byref(above),
                         C.byref(children), C.byref(count)):
            return None
        try:
            # Look through window manager frames for the mapped AWT client.
            for index in range(count.value):
                window = children[index]
                attr = XWindowAttributes()
                if not self.attributes(self.display, window, C.byref(attr)) or attr.map_state != 2:
                    continue
                pid = self.owner(window)
                if pid in pids:
                    title = C.c_char_p()
                    if self.name(self.display, window, C.byref(title)):
                        try:
                            if title.value == TITLE.encode():
                                return window, pid
                        finally:
                            self.free(title)
                if depth < 2:
                    match = self.find(pids, window, depth + 1)
                    if match:
                        return match
        finally:
            if children:
                self.free(children)
        return None

    def request_close(self, window, pid):
        if self.owner(window) != pid:
            raise RuntimeError("X11 window owner changed")
        # XClientMessageEvent in an XEvent (24 native longs on Linux x86_64).
        event = (C.c_long * 24)(33, 0, 1, self.display, window, self.protocols, 32, self.delete, 0)
        if not self.send(self.display, window, 0, 0, C.byref(event)):
            raise RuntimeError("XSendEvent(WM_DELETE_WINDOW) failed")
        self.sync(self.display, 0)

    def check_exit(self):
        pass  # The Linux script execs the JVM launcher in place.

    def cleanup(self):
        for pid in self.live():
            try:
                os.kill(pid, signal.SIGKILL)
            except ProcessLookupError:
                pass

    def close(self):
        self.close_display(self.display)
        self.set_error(self.previous)


class ThreadEntry(C.Structure):
    _fields_ = [(name, W.DWORD) for name in
                ("size", "usage", "tid", "owner", "priority", "delta", "flags")]


class JobPids(C.Structure):
    _fields_ = [("assigned", W.DWORD), ("count", W.DWORD), ("ids", C.c_size_t * 256)]


class Windows:
    # Assign the suspended launcher to a job before it can spawn a JVM.
    launch_options = {"creationflags": 0x00000004}  # CREATE_SUSPENDED

    def __init__(self):
        kernel = C.WinDLL("kernel32", use_last_error=True)
        user = C.WinDLL("user32", use_last_error=True)
        handle, ptr, dword, boolean = W.HANDLE, C.c_void_p, W.DWORD, W.BOOL
        self.callback = C.WINFUNCTYPE(boolean, W.HWND, W.LPARAM)
        self.enum = bind(user, "EnumWindows", boolean, self.callback, W.LPARAM)
        self.visible = bind(user, "IsWindowVisible", boolean, W.HWND)
        self.owner = bind(user, "GetWindowThreadProcessId", dword, W.HWND, C.POINTER(dword))
        self.title = bind(user, "GetWindowTextW", C.c_int, W.HWND, W.LPWSTR, C.c_int)
        self.post = bind(user, "PostMessageW", boolean, W.HWND, W.UINT, W.WPARAM, W.LPARAM)
        self.open_process = bind(kernel, "OpenProcess", handle, dword, boolean, dword)
        self.exit_code = bind(kernel, "GetExitCodeProcess", boolean, handle, C.POINTER(dword))
        self.release = bind(kernel, "CloseHandle", boolean, handle)
        self.snapshot = bind(kernel, "CreateToolhelp32Snapshot", handle, dword, dword)
        self.first = bind(kernel, "Thread32First", boolean, handle, ptr)
        self.next = bind(kernel, "Thread32Next", boolean, handle, ptr)
        self.open_thread = bind(kernel, "OpenThread", handle, dword, boolean, dword)
        self.resume = bind(kernel, "ResumeThread", dword, handle)
        self.assign = bind(kernel, "AssignProcessToJobObject", boolean, handle, handle)
        self.query = bind(kernel, "QueryInformationJobObject", boolean, handle, C.c_int, ptr, dword, ptr)
        self.terminate = bind(kernel, "TerminateJobObject", boolean, handle, W.UINT)
        self.job = bind(kernel, "CreateJobObjectW", handle, ptr, W.LPCWSTR)(None, None)
        if not self.job:
            raise C.WinError(C.get_last_error())
        self.jvm = None

    def attach(self, proc):
        # PROCESS_SET_QUOTA | PROCESS_TERMINATE
        launcher = self.open_process(0x101, False, proc.pid)
        if not launcher:
            raise C.WinError(C.get_last_error())
        try:
            if not self.assign(self.job, launcher):
                raise C.WinError(C.get_last_error())
        finally:
            self.release(launcher)
        snapshot = self.snapshot(4, 0)  # TH32CS_SNAPTHREAD
        if snapshot == C.c_void_p(-1).value:
            raise C.WinError(C.get_last_error())
        try:
            entry = ThreadEntry(C.sizeof(ThreadEntry))
            more = self.first(snapshot, C.byref(entry))
            while more:
                if entry.owner == proc.pid:
                    thread = self.open_thread(2, False, entry.tid)  # THREAD_SUSPEND_RESUME
                    if not thread:
                        raise C.WinError(C.get_last_error())
                    try:
                        if self.resume(thread) == 0xFFFFFFFF:
                            raise C.WinError(C.get_last_error())
                        return
                    finally:
                        self.release(thread)
                more = self.next(snapshot, C.byref(entry))
            raise RuntimeError("Cannot find the suspended launcher's initial thread")
        finally:
            self.release(snapshot)

    def live(self):
        info = JobPids()
        if not self.query(self.job, 3, C.byref(info), C.sizeof(info), None):
            raise C.WinError(C.get_last_error())
        return set(info.ids[:info.count])

    def find(self, pids):
        matches = []

        @self.callback
        def visit(hwnd, data):
            pid = W.DWORD()
            self.owner(hwnd, C.byref(pid))
            if pid.value in pids and self.visible(hwnd):
                title = C.create_unicode_buffer(256)
                self.title(hwnd, title, len(title))
                if title.value == TITLE:
                    matches.append((hwnd, pid.value))
            return True

        if not self.enum(visit, 0):
            raise C.WinError(C.get_last_error())
        return matches[0] if matches else None

    def request_close(self, window, pid):
        self.jvm = self.open_process(0x1000, False, pid)  # PROCESS_QUERY_LIMITED_INFORMATION
        if not self.jvm:
            raise C.WinError(C.get_last_error())
        owner = W.DWORD()
        self.owner(window, C.byref(owner))
        if owner.value != pid or pid not in self.live():
            raise RuntimeError("Windows window owner changed")
        if not self.post(window, 0x0010, 0, 0):  # WM_CLOSE
            raise C.WinError(C.get_last_error())

    def check_exit(self):
        code = W.DWORD()
        if not self.exit_code(self.jvm, C.byref(code)):
            raise C.WinError(C.get_last_error())
        if code.value:
            raise RuntimeError(f"Window process exited with code {code.value}")

    def cleanup(self):
        if not self.terminate(self.job, 1):
            raise C.WinError(C.get_last_error())

    def close(self):
        if self.jvm:
            self.release(self.jvm)
        self.release(self.job)


def windows_prerequisites(system32):
    for name in ("ucrtbase", "msvcp140", "vcruntime140", "vcruntime140_1"):
        dll = system32 / (name + ".dll")
        if not dll.is_file() or not dll.stat().st_size:
            raise RuntimeError(f"Missing {dll}. See WINDOWS.txt for Windows Update and the official x64 installer")
        print(f"Found system {dll}", flush=True)


def environment(profile):
    env = os.environ.copy()
    if sys.platform == "linux":
        env.setdefault("XAUTHORITY", str(Path.home() / ".Xauthority"))
    if sys.platform == "win32":
        # No toolchain or third-party runtime on the search path.
        # Windows normalizes os.environ keys to uppercase. Its copy is a
        # regular dict, so lookups there are case-sensitive.
        system = Path(env["SYSTEMROOT"])
        env["PATH"] = os.pathsep.join(map(str, (system / "System32", system)))
        env.pop("JAVA_HOME", None)
    for name in ("HOME", "XDG_DATA_HOME", "XDG_CACHE_HOME", "XDG_CONFIG_HOME",
                 "USERPROFILE", "APPDATA", "LOCALAPPDATA"):
        directory = profile / name
        directory.mkdir()
        env[name] = str(directory)
    env["JAVA_TOOL_OPTIONS"] = f'-Duser.home="{Path(env["HOME"]).as_posix()}"'
    return env


def wait_window(desktop, proc):
    since = time.monotonic()
    deadline = since + START_SECONDS
    candidate = None
    while time.monotonic() < deadline:
        status = proc.poll()
        live = desktop.live()
        if status not in (0, None) or (status is not None and not live):
            raise RuntimeError(f"Launcher exited before close request (code {status}, live PIDs {live})")
        match = desktop.find(live)
        if match != candidate:
            candidate, since = match, time.monotonic()
        # Let AWT finish mapping the main window and installing its listeners.
        if candidate and time.monotonic() - since >= 1:
            return candidate
        time.sleep(0.1)
    raise RuntimeError(f"No visible {TITLE} window for PIDs {desktop.live()} within {START_SECONDS}s")


def stop_dbus_autolauncher(pid):
    # Under Xvfb libdbus can leave its X11 bus monitor in our private session.
    # Verify the executable independently of argv, which any process can set.
    process = Path("/proc") / str(pid)
    try:
        if not (process / "exe").samefile(DBUS_LAUNCH):
            return
        args = (process / "cmdline").read_bytes().split(b"\0")[1:]
        if (len(args) == 5 and args[0] == b"--autolaunch" and re.fullmatch(b"[0-9a-f]{32}", args[1])
                and args[2:] == [b"--binary-syntax", b"--close-stderr", b""]):
            os.kill(pid, signal.SIGTERM)
    except (FileNotFoundError, ProcessLookupError, PermissionError):
        # A vanished or unreadable PID still goes through the normal exit check.
        return


def wait_exit(desktop, proc):
    deadline = time.monotonic() + CLOSE_SECONDS
    inspected = set()
    while time.monotonic() < deadline:
        status = proc.poll()
        if status not in (0, None):
            raise RuntimeError(f"Launcher exited with code {status}")
        if status == 0:
            live = desktop.live()
            if not live:
                desktop.check_exit()
                return
            if isinstance(desktop, X11) and not os.environ.get("DBUS_SESSION_BUS_ADDRESS"):
                for pid in live - inspected:
                    stop_dbus_autolauncher(pid)
                    inspected.add(pid)
        time.sleep(0.05)
    raise RuntimeError(f"Close exceeded {CLOSE_SECONDS}s (launcher code {proc.poll()}, live PIDs {desktop.live()})")


def hot_spot_dump(pid, log):
    # A portable image may be run without a JDK on PATH. Only signal a JVM
    # with a registered SIGQUIT handler, never a native launcher.
    process = Path("/proc") / str(pid)
    if b"libjvm.so" not in (process / "maps").read_bytes():
        return
    for line in (process / "status").read_text().splitlines():
        if line.startswith("SigCgt:") and int(line.split()[1], 16) & (1 << (signal.SIGQUIT - 1)):
            offset = log.stat().st_size
            os.kill(pid, signal.SIGQUIT)
            deadline = time.monotonic() + 2
            with log.open("rb") as stream:
                stream.seek(offset)
                while time.monotonic() < deadline:
                    if b"JNI global" in stream.read():
                        break
                    time.sleep(0.05)
            return


def diagnose(desktop, proc, owner, log):
    try:
        live = desktop.live()
    except OSError as error:
        print(f"Cannot enumerate children: {error}", file=sys.stderr)
        live = set()
    if proc.poll() is None:
        live.add(proc.pid)
    jcmd = shutil.which("jcmd")
    for pid in sorted(live, key=lambda p: p != owner):
        print(f"Thread dump for PID {pid}", file=sys.stderr, flush=True)
        if jcmd:
            try:
                subprocess.run([jcmd, str(pid), "Thread.print", "-l"], timeout=8, check=True)
                continue
            except (OSError, subprocess.SubprocessError) as error:
                print(f"jcmd failed: {error}", file=sys.stderr)
        else:
            print("jcmd unavailable", file=sys.stderr)
        if sys.platform == "linux" and pid in desktop.live():
            try:
                hot_spot_dump(pid, log)
            except OSError as error:
                print(f"SIGQUIT dump failed: {error}", file=sys.stderr)
    with log.open("rb") as stream:
        stream.seek(max(0, log.stat().st_size - 32768))
        print(stream.read().decode(errors="replace"), file=sys.stderr)


def run_once(app, profile):
    desktop = Windows() if sys.platform == "win32" else X11()
    log = profile / "application.log"
    try:
        with log.open("wb") as output:
            proc = subprocess.Popen([app], env=environment(profile), stdout=output,
                                    stderr=subprocess.STDOUT, **desktop.launch_options)
        owner = None
        try:
            desktop.attach(proc)
            window, owner = wait_window(desktop, proc)
            start = time.monotonic()
            desktop.request_close(window, owner)
            wait_exit(desktop, proc)
            print(f"PID {owner} exited 0 in {time.monotonic() - start:.2f}s, no children", flush=True)
        except BaseException as error:
            print(f"Close failed (launcher {proc.pid}, window PID {owner}): {error}", file=sys.stderr)
            try:
                diagnose(desktop, proc, owner, log)
            finally:
                # Only a failed test may terminate its own private session or job.
                try:
                    desktop.cleanup()
                finally:
                    if proc.poll() is None:
                        proc.kill()
                    proc.wait(timeout=5)
            raise
    finally:
        desktop.close()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("executable", type=Path)
    parser.add_argument("repetitions", type=int)
    args = parser.parse_args()
    if sys.platform not in ("linux", "win32"):
        parser.error("Requires Linux with X11 or Windows")
    if args.repetitions < 1:
        parser.error("Repetitions must be positive")
    app = args.executable.resolve()
    if not app.is_file() or not os.access(app, os.X_OK):
        parser.error(f"Cannot execute {app}")
    if sys.platform == "win32" and (app.parent / "WINDOWS.txt").is_file():
        windows_prerequisites(Path(os.environ["SystemRoot"]) / "System32")
    for number in range(1, args.repetitions + 1):
        print(f"Close {number}/{args.repetitions} - {app}", flush=True)
        with tempfile.TemporaryDirectory(prefix="infinilect-close-") as tmp:
            run_once(app, Path(tmp))


if __name__ == "__main__":
    try:
        main()
    except (OSError, RuntimeError, subprocess.SubprocessError) as error:
        raise SystemExit(f"Desktop smoke test failed: {error}") from None
