# SPDX-License-Identifier: GPL-3.0-or-later
"""Check Linux session cleanup without starting a display or signalling a real PID."""
from pathlib import Path
import signal
import tempfile
import unittest
from unittest.mock import Mock, patch

import test_desktop_close as smoke


class LinuxCloseTest(unittest.TestCase):
    autolaunch = ["dbus-launch", "--autolaunch", "a" * 32, "--binary-syntax", "--close-stderr"]

    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.helper = self.root / "dbus-launch"
        self.helper.touch()
        self.live = set()

    def survivor(self, pid, executable, argv):
        process = self.root / str(pid)
        process.mkdir()
        executable.touch()
        (process / "exe").symlink_to(executable)
        (process / "cmdline").write_bytes(("\0".join(argv) + "\0").encode())
        self.live.add(pid)

    def wait(self, bus="", responds=True):
        desktop = smoke.X11.__new__(smoke.X11)
        desktop.live = self.live.copy
        launcher = Mock()
        launcher.poll.return_value = 0
        with patch.object(smoke, "DBUS_LAUNCH", self.helper), patch.object(smoke, "Path", return_value=self.root), \
                patch.dict(smoke.os.environ, DBUS_SESSION_BUS_ADDRESS=bus), patch.object(smoke.os, "kill") as kill, \
                patch.object(smoke.time, "sleep"), patch.object(smoke.time, "monotonic", side_effect=[0, 1, 2, 16]):
            if responds:
                kill.side_effect = lambda pid, sig: self.live.remove(pid)
            smoke.wait_exit(desktop, launcher)
            kill.assert_called_once_with(42, signal.SIGTERM)

    def test_autolauncher_must_actually_exit(self):
        self.survivor(42, self.helper, self.autolaunch)
        with self.assertRaisesRegex(RuntimeError, "live PIDs"):
            self.wait(responds=False)
        self.wait()
        self.assertFalse(self.live)

    def test_application_survivors_still_fail_even_with_helper_argv(self):
        self.survivor(42, self.helper, self.autolaunch)
        self.survivor(43, self.root / "desktopApp", ["desktopApp", "--pdf-worker"])
        self.survivor(44, self.root / "desktopApp", self.autolaunch)
        with self.assertRaisesRegex(RuntimeError, "live PIDs"):
            self.wait()
        self.assertEqual(self.live, {43, 44})

    def test_existing_bus_and_other_invocations_are_untouched(self):
        self.survivor(42, self.helper, self.autolaunch)
        with self.assertRaisesRegex(RuntimeError, "live PIDs"):
            self.wait(bus="unix:path=/fixture")
        (self.root / "42/cmdline").write_bytes(b"dbus-launch\0--sh-syntax\0")
        with self.assertRaisesRegex(RuntimeError, "live PIDs"):
            self.wait()
        self.assertEqual(self.live, {42})


if __name__ == "__main__":
    unittest.main()
