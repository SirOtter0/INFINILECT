# SPDX-License-Identifier: GPL-3.0-or-later
"""Portable archive policy tests plus opt-in experiments on actual build results."""
import hashlib
from pathlib import Path
import re
import stat
import sys
import tempfile
import unittest
from unittest.mock import patch
import warnings
import zipfile

import check_android as android
import package_desktop as desktop
from distribution import LAUNCHER_VERSION, ROOT, VERSION, commit, digest, notices, reviewed_artifacts

REAL = "--artifacts" in sys.argv
if REAL:
    sys.argv.remove("--artifacts")


class ReviewTest(unittest.TestCase):
    def test_only_reviewed_windows_import_libraries_are_omitted(self):
        keep = {"runtime/bin/server/jvm.dll", "runtime/bin/jawt.dll", "runtime/legal/java.base/LICENSE"}
        inputs = dict.fromkeys(keep | {"runtime/lib/jvm.lib", "runtime/lib/jawt.lib"})
        with self.assertRaisesRegex(ValueError, "unreviewed.lib"):
            desktop.omit_windows_import_libraries({**inputs, "runtime/lib/unreviewed.lib": None})
        desktop.omit_windows_import_libraries(inputs)
        self.assertEqual(set(inputs), keep)

    def test_windows_icu_data_is_verified_against_skiko(self):
        with tempfile.TemporaryDirectory() as temp:
            app = Path(temp)
            dll = "skiko-windows-x64.dll"
            files = (dll, dll + ".sha256", "icudtl.dat")
            (app / dll).write_bytes(b"native")
            (app / files[1]).write_bytes(digest(app / dll).encode())
            (app / files[2]).write_bytes(b"ICU data")
            with zipfile.ZipFile(app / "runtime.jar", "w") as jar:
                jar.writestr("META-INF/", b"")
                jar.writestr("META-INF/MANIFEST.MF", b"Manifest-Version: 1.0\r\n\r\n")
                for name in files:
                    jar.write(app / name, name)
            with zipfile.ZipFile(app / "runtime.jar") as jar:
                desktop.check_skiko_payload(jar, app, dll, files)
                (app / files[2]).write_bytes(b"altered!")
                with self.assertRaisesRegex(ValueError, "icudtl.dat"):
                    desktop.check_skiko_payload(jar, app, dll, files)

    def test_scoped_texts_and_hashes(self):
        for platform in ("windows", "linux", "android"):
            with self.subTest(platform=platform):
                names = {path.name for path in notices(ROOT, platform).values()}
                self.assertTrue({"LICENSE", "IbarraRealNova-OFL-1.1.txt", "SofiaSans-OFL-1.1.txt",
                                 "Apache-2.0.txt", "slf4j-license.txt"} <= names)
                self.assertFalse({"hamcrest-license.txt", "junit-license.txt", "kxml2-MIT.txt"} & names)
                for name in ("d3d12ma-LICENSE.txt", "khronos-SPIRV.txt"):
                    self.assertEqual(platform == "windows", name in names)
                for name in ("freetype-FTL.txt", "freetype-fthash.txt", "freetype-zlib.txt",
                             "dng_sdk-NOTICE.txt", "piex-LICENSE.txt"):
                    self.assertEqual(platform == "linux", name in names)
                for name in ("skia-license.txt", "skia-config-LICENSE.txt", "harfbuzz-COPYING.txt", "temurin-NOTICE.txt",
                             "icu-LICENSE.txt", "chromium-LICENSE.txt", "libpng-LICENSE.txt",
                             "expat-COPYING.txt", "libjpeg-turbo-LICENSE.txt", "libwebp-COPYING-PATENTS.txt",
                             "wuffs-LICENSE.txt", "zlib-LICENSE.txt", "pdfbox-NOTICE.txt"):
                    self.assertEqual(platform != "android", name in names)
                self.assertEqual(platform == "android", "network-transport-NOTICE.txt" in names)

    def test_runtime_inputs_are_reviewed_separately_from_test_tools(self):
        for system in ("windows", "linux", "android"):
            inputs = reviewed_artifacts(ROOT, system).values()
            self.assertEqual(len(inputs), 100 if system == "android" else 73)
            self.assertFalse(any(re.search(r"junit|hamcrest|kxml2|mock-engine|kotlin-test", a.component) for a in inputs))
            self.assertEqual(system == "android", any(a.filename == "foxlet-v0.5.0.aar" for a in inputs))
            self.assertEqual(system != "android", any(a.filename == "pdfbox-3.0.8.jar" for a in inputs))
            self.assertEqual(system != "android", any(f"skiko-awt-runtime-{system}-x64" in a.filename for a in inputs))

    def test_windows_jpackage_config(self):
        with tempfile.TemporaryDirectory() as temp, patch.multiple(
                desktop, APP=Path(temp), WINDOWS=True, NEWLINE="\r\n", SEPARATOR="\\"):
            cfg = Path(temp) / "desktopApp.cfg"
            # The blank separator in the JDK 21 Windows output is a literal LF.
            data = ("[Application]\r\napp.classpath=$APPDIR\\first.jar\r\napp.mainclass=org.infinilect.app.MainKt\r\n"
                    "app.classpath=$APPDIR\\other.jar\r\n\n[JavaOptions]\r\n"
                    f"java-options=-Djpackage.app-version={LAUNCHER_VERSION}\r\n"
                    "java-options=-Dcompose.application.resources.dir=$APPDIR\\resources\r\n"
                    "java-options=-Dcompose.application.configure.swing.globals=true\r\n"
                    "java-options=-Dskiko.library.path=$APPDIR\r\n").encode()
            cfg.write_bytes(data)
            self.assertEqual(desktop.launcher_config(), (VERSION, ["first.jar", "other.jar"]))
            for altered in (data + b"java-options=-javaagent:extra.jar\r\n", data.replace(b"other.jar", b"..\\other.jar")):
                cfg.write_bytes(altered)
                with self.assertRaises(ValueError):
                    desktop.launcher_config()


class ZipTest(unittest.TestCase):
    def setUp(self):
        work = tempfile.TemporaryDirectory()
        self.addCleanup(work.cleanup)
        self.root = Path(work.name)
        self.archive = self.root / "portable.zip"
        license = self.root / "NOTICE"
        license.write_bytes(b"Reviewed")
        self.entries = {"NOTICE": license, "app/resources": self.root}

    def write(self, entries):
        desktop.write_zip(self.archive, "base", entries)

    def verify(self):
        return desktop.verify_contents(self.archive, "base", self.entries)

    def test_repeatable_zip_with_only_expected_bytes(self):
        self.write(self.entries)
        before = digest(self.archive)
        self.assertEqual(self.verify(), {"base/NOTICE": digest(self.entries["NOTICE"])})
        self.write(dict(reversed(list(self.entries.items()))))
        self.assertEqual(before, digest(self.archive))

    def test_unexpected_and_unsafe_paths(self):
        for name in ("notice", "../LICENSE", "app/token.env", "app/new.jar", "app\\other", "app/file:stream"):
            with self.subTest(name=name), self.assertRaisesRegex(ValueError, "Unexpected or duplicate"):
                self.write({**self.entries, name: self.entries["NOTICE"]})
                self.verify()

    def test_metadata_symlink_and_duplicate(self):
        for kind in ("link", "duplicate", "comment"):
            with self.subTest(kind=kind):
                self.write(self.entries)
                with zipfile.ZipFile(self.archive, "a") as out:
                    if kind == "comment":
                        out.comment = b"unexpected"
                    else:
                        info = zipfile.ZipInfo("base/NOTICE")
                        info.create_system = 3
                        info.external_attr = ((stat.S_IFLNK if kind == "link" else stat.S_IFREG) | 0o644) << 16
                        with warnings.catch_warnings():
                            warnings.simplefilter("ignore", UserWarning)
                            out.writestr(info, b"Reviewed")
                with self.assertRaisesRegex(ValueError, "metadata|duplicate|comment"):
                    self.verify()

    def test_android_rejects_unlisted_container_data(self):
        agent = f"INFINILECT/{VERSION} (+https://github.com/SirOtter0/INFINILECT/issues)"
        with zipfile.ZipFile(self.archive, "w") as out:
            out.writestr("classes.dex", agent)
        original = self.archive.read_bytes()
        expected = {"classes.dex": hashlib.sha256(agent.encode()).hexdigest()}
        self.assertEqual(android.check_entries(self.archive, expected), expected)
        stale = agent.replace(VERSION, "0.1.1")
        for agents in (stale, agent + stale):
            with self.subTest(agents=agents), zipfile.ZipFile(self.archive, "w") as out:
                out.writestr("classes.dex", agents)
            with self.subTest(agents=agents), self.assertRaisesRegex(ValueError, "User-Agent"):
                android.check_entries(self.archive, {"classes.dex": hashlib.sha256(agents.encode()).hexdigest()})
        for data in (b"prefix" + original, original + b"trailing data"):
            self.archive.write_bytes(data)
            with self.assertRaisesRegex(ValueError, "APK container"):
                android.check_entries(self.archive, expected)


@unittest.skipUnless(REAL, "use --artifacts after building Desktop and Android release")
class RealMutationTest(unittest.TestCase):
    def test_portable(self):
        with tempfile.TemporaryDirectory() as temp:
            base, entries, _ = desktop.prepared_entries(temp)
            filename = base + (".zip" if desktop.WINDOWS else ".tar.gz")
            # Establish the clean control against the same trusted inputs.
            desktop.verify_contents(desktop.BUILD / "distributions" / filename, base, entries)
            archive = Path(temp) / filename
            write = desktop.write_zip if desktop.WINDOWS else desktop.write_tar

            def reject(changed, message):
                write(archive, base, changed)
                with self.assertRaisesRegex(ValueError, message) as caught:
                    desktop.verify_contents(archive, base, entries)
                print("Rejected", filename, caught.exception)

            missing = dict(entries)
            del missing["third-party/harfbuzz-COPYING.txt"]
            reject(missing, "Missing archive members.*harfbuzz")
            altered = Path(temp) / "changed"
            changes = ["third-party/icu-LICENSE.txt", "COMPONENTS.tsv", desktop.RUNTIME + "/legal/java.base/LICENSE"]
            if desktop.WINDOWS:
                changes.append("app/icudtl.dat")
                name = "runtime/lib/jvm.lib"
                reject({**entries, name: desktop.IMAGE / name}, "Unexpected.*jvm.lib")
            for name in changes:
                data = entries[name].read_bytes()
                altered.write_bytes(bytes([data[0] ^ 1]) + data[1:])
                reject({**entries, name: altered}, "checksum mismatch.*" + re.escape(name))
            reject({**entries, desktop.APP_DIR + "/unreviewed.jar": entries["LICENSE"]}, "Unexpected.*unreviewed")

    def test_unsigned_apk(self):
        expected = android.expected_payload(commit(ROOT))
        android.check_entries(android.DEFAULT_APK, expected)
        with tempfile.TemporaryDirectory() as temp, zipfile.ZipFile(android.DEFAULT_APK) as source:
            target = Path(temp) / "mutation.apk"
            target.write_bytes(android.DEFAULT_APK.read_bytes() + b"unreviewed data")
            with self.assertRaisesRegex(ValueError, "APK container") as caught:
                android.check_entries(target, expected)
            print("Rejected APK", caught.exception)
            for name, operation in (("assets/licenses/SofiaSans-OFL-1.1.txt", "remove"),
                                    ("assets/licenses/slf4j-license.txt", "change"),
                                    ("lib/arm64-v8a/libfoxlet.so", "change"),
                                    ("classes2.dex", "change"),
                                    ("AndroidManifest.xml", "change"),
                                    ("assets/extra.dat", "insert")):
                with self.subTest(name=name), zipfile.ZipFile(target, "w") as out:
                    for member in source.namelist():
                        if name == member and operation == "remove":
                            continue
                        data = source.read(member)
                        if name == member and operation == "change":
                            data = bytes([data[0] ^ 1]) + data[1:]
                        out.writestr(member, data)
                    if operation == "insert":
                        out.writestr(name, b"unexpected")
                with self.assertRaisesRegex(ValueError, re.escape(name)) as caught:
                    android.check_entries(target, expected)
                print("Rejected APK", caught.exception)


if __name__ == "__main__":
    unittest.main()
