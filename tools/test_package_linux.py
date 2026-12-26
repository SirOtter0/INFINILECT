# SPDX-License-Identifier: GPL-3.0-or-later
"""Linux launcher and packaging regression tests, independent of the GUI."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from unittest.mock import patch
import zipfile

import package_linux


class LinuxPackageTest(unittest.TestCase):
    def test_launcher_sets_hint_only_for_wayland(self):
        with tempfile.TemporaryDirectory(prefix="Linux à ") as tmp:
            root = Path(tmp)
            launcher = root / "INFINILECT"
            shutil.copy(package_linux.ROOT / "tools/INFINILECT", launcher)
            binary = root / "bin/desktopApp"
            binary.parent.mkdir()
            binary.write_text('#!/bin/sh\necho "${_JAVA_AWT_WM_NONREPARENTING-unset}:$#:$1"\n')
            binary.chmod(0o755)
            for env, expected in [
                ({"XDG_SESSION_TYPE": "wayland"}, "1"),
                ({"WAYLAND_DISPLAY": "wayland-0"}, "1"),
                ({"XDG_SESSION_TYPE": "x11"}, "unset"),
                ({}, "unset"),
            ]:
                with self.subTest(env=env):
                    result = subprocess.check_output([launcher, "a b"], env=env, text=True)
                    self.assertEqual(result, f"{expected}:1:a b\n")

    def test_only_manifest_stub_may_be_omitted(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            stub = root / "skiko-awt-runtime-linux-x64-digest.jar"
            cfg = root / "original.cfg"
            cfg.write_text(f"app.classpath=$APPDIR/{stub.name}\napp.classpath=$APPDIR/keep.jar\n")
            entries = {"lib/app/desktopApp.cfg": cfg, f"lib/app/{stub.name}": stub}
            with patch.object(package_linux, "APP", root):
                with zipfile.ZipFile(stub, "w") as jar:
                    jar.writestr("META-INF/", b"")
                    jar.writestr("META-INF/MANIFEST.MF", b"Manifest-Version: 1.0\r\n\r\n")
                output = entries.copy()
                package_linux.omit_empty_skiko_jar(output, tmp)
                self.assertEqual(list(output), ["lib/app/desktopApp.cfg"])
                self.assertEqual(output["lib/app/desktopApp.cfg"].read_text(), "app.classpath=$APPDIR/keep.jar\n")
                with zipfile.ZipFile(stub, "a") as jar:
                    jar.writestr("payload", b"must be preserved")
                with self.assertRaises(ValueError):
                    package_linux.omit_empty_skiko_jar(entries, tmp)


if __name__ == "__main__":
    unittest.main()
