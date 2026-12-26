# SPDX-License-Identifier: GPL-3.0-or-later
"""Linux launcher and packaging regression tests, independent of the GUI."""
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import tarfile
import tempfile
import unittest
from unittest.mock import patch
import zipfile

import package_linux


class LinuxPackageTest(unittest.TestCase):
    def test_untracked_source_refused_even_when_git_hides_it(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            subprocess.run(["git", "init", "--quiet"], cwd=root, check=True)
            subprocess.run(["git", "config", "status.showUntrackedFiles", "no"], cwd=root, check=True)
            source = root / "app/src/commonMain/kotlin/X.kt"
            source.parent.mkdir(parents=True)
            source.write_text("class X\n")
            with patch.object(package_linux, "ROOT", root):
                with self.assertRaisesRegex(ValueError, "untracked"):
                    package_linux.source_info()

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


class AppImageTest(unittest.TestCase):
    base = "INFINILECT-0.1.0-linux-x86_64"
    commit = "1234567890" * 4

    def write(self, path, data, mode=0o600):
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(data)
        path.chmod(mode)
        return path

    def setUp(self):
        tmp = tempfile.TemporaryDirectory(prefix="Linux à ")
        self.addCleanup(tmp.cleanup)
        root = self.root = Path(tmp.name)
        build = self.build = root / "desktopApp/build"
        image = self.image = build / "compose/binaries/main/app/desktopApp"
        app = self.app = image / "lib/app"
        paths = patch.multiple(package_linux, ROOT=root, BUILD=build, IMAGE=image, APP=app)
        paths.start()
        self.addCleanup(paths.stop)
        self.archive = build / "distributions" / (self.base + ".tar.gz")
        self.write(root / "tools/INFINILECT", b"script", 0o700)
        for name in ("LICENSE", "THIRD_PARTY_NOTICES.md"):
            self.write(root / name, b"notice")
        for name in package_linux.NOTICES:
            self.write(root / "third-party" / name, b"notice")
        self.write(root / "desktopApp/src/main/resources/icons/book.png", b"icon")
        self.write(image / "lib/desktopApp.png", b"icon")
        self.write(app / ".jpackage.xml", b"state")
        (app / "resources").mkdir(mode=0o700)

        # Only the external tool outputs are synthetic. Run the real inventory and tar writer.
        jdk = root / "jdk"
        env = patch.dict(os.environ, JAVA_HOME=str(jdk), GRADLE_USER_HOME=str(root / "gradle-home"), FAKE_STATUS="",
                         PATH=f"{root}/bin:{os.environ['PATH']}")
        env.start()
        self.addCleanup(env.stop)
        self.write(root / "bin/git", f"""#!/bin/sh
case "$1" in
    status) printf '%s' "$FAKE_STATUS" ;;
    rev-parse) echo {self.commit} ;;
    *) exit 1 ;;
esac
""".encode(), 0o700)
        self.write(jdk / "release", b'JAVA_VERSION="21.0.13.1"\nIMPLEMENTOR_VERSION="Temurin-21.0.13.1+2"\n')
        self.write(jdk / "bin/jlink", b"""#!/bin/sh
while [ "$#" -gt 1 ]; do
    if [ "$1" = --output ]; then exec cp -R "$JAVA_HOME/reference" "$2"; fi
    shift
done
exit 1
""", 0o700)
        self.runtime = build / "compose/tmp/main/runtime"
        self.references = [jdk / "reference", self.runtime, image / "lib/runtime"]
        for directory in self.references:
            self.write(directory / "legal/java.base/LICENSE", b"license")
            self.write(directory / "lib/modules", b"modules")
            self.write(directory / "release", b'JAVA_VERSION="21.0.13.1"\n')
        (jdk / "jmods").mkdir()
        with zipfile.ZipFile(jdk / "jmods/jdk.jpackage.jmod", "w") as jar:
            for src, dst in [("jpackageapplauncher", "bin/desktopApp"),
                             ("libjpackageapplauncheraux.so", "lib/libapplauncher.so")]:
                jar.writestr("classes/jdk/jpackage/internal/resources/" + src, src.encode())
                self.write(image / dst, src.encode(), 0o700)

        jars = []
        for module, name in [("desktopApp", "desktopApp"), ("app", "app-desktop"), ("core", "core-jvm")]:
            output = root / module / "build/libs" / f"{name}-0.1.0.jar"
            output.parent.mkdir(parents=True)
            with zipfile.ZipFile(output, "w") as jar:
                jar.writestr("icons/book.png", b"icon")
                jar.writestr("module", name)
            jars.append(shutil.copy(output, app / f"{output.stem}-{'a' * 31}.jar"))
        self.own = jars[1]

        artifacts = []

        def record(group, name, version, path):
            checksum = hashlib.sha256(path.read_bytes()).hexdigest()
            artifacts.append(f'<component group="{group}" name="{name}" version="{version}">'
                             f'<artifact name="{name}-{version}.jar"><sha256 value="{checksum}"/>'
                             '</artifact></component>')

        for i, size in enumerate([28, 32]):
            path = self.write(app / f"runtime-desktop-1.0-{'b' * size}.jar", bytes([i]))
            record(f"group{i}", "runtime-desktop", "1.0", path)
            jars.append(path)
        self.dependency = path
        self.other = self.write(app / "other-1.0.jar", b"other")
        record("example", "other", "1.0", self.other)
        jars.append(self.other)

        skiko = "skiko-awt-runtime-linux-x64"
        cache = root / "gradle-home/caches/modules-2/files-2.1/org.jetbrains.skiko" / skiko / "0.150.1/key"
        cache.mkdir(parents=True)
        self.upstream = cache / f"{skiko}-0.150.1.jar"
        self.native = self.write(app / "libskiko-linux-x64.so", b"native")
        self.sidecar = self.write(app / "libskiko-linux-x64.so.sha256", package_linux.digest(self.native).encode())
        with zipfile.ZipFile(self.upstream, "w") as jar:
            jar.write(self.native, self.native.name)
        record("org.jetbrains.skiko", skiko, "0.150.1", self.upstream)
        self.stub = app / f"{skiko}-0.150.1-{'c' * 32}.jar"
        with zipfile.ZipFile(self.stub, "w") as jar:
            jar.writestr("META-INF/", b"")
            jar.writestr("META-INF/MANIFEST.MF", b"Manifest-Version: 1.0\n")
        jars.append(self.stub)
        self.cfg = app / "desktopApp.cfg"
        self.cfg.write_text("".join(f"app.classpath=$APPDIR/{p.name}\n" for p in jars)
                            + "java-options=-Djpackage.app-version=0.1.0\n")
        metadata = ('<verification-metadata xmlns="https://schema.gradle.org/dependency-verification">'
                    '<components>' + "".join(artifacts) + '</components></verification-metadata>')
        self.write(root / "gradle/verification-metadata.xml", metadata.encode())

    def test_archive_metadata_and_order(self):
        package_linux.main()
        self.assertEqual(self.archive.read_bytes()[4:8], bytes(4))
        with tarfile.open(self.archive) as tar:
            self.assertEqual(tar.getnames(), sorted(tar.getnames()))
            for member in tar:
                self.assertEqual((member.uid, member.gid, member.mtime, member.uname, member.gname),
                                 (0, 0, 0, "", ""))
                executable = member.name.endswith(("/INFINILECT", "/bin/desktopApp", "/libapplauncher.so"))
                self.assertEqual(member.mode, 0o755 if executable or member.isdir() else 0o644, member.name)
            self.assertTrue(tar.getmember(self.base + "/lib/app/resources").isdir())
            self.assertNotIn(self.base + "/lib/app/" + self.stub.name, tar.getnames())
            cfg = tar.extractfile(self.base + "/lib/app/desktopApp.cfg").read()
            self.assertNotIn(self.stub.name.encode(), cfg)
            self.assertIn(self.dependency.name.encode(), cfg)
            for name in package_linux.NOTICES:
                self.assertIn(self.base + "/third-party/" + name, tar.getnames())
        self.assertEqual(self.archive.with_suffix(".gz.sha256").read_text(),
                         f"{hashlib.sha256(self.archive.read_bytes()).hexdigest()}  {self.archive.name}\n")

    def test_source(self):
        package_linux.main()
        with tarfile.open(self.archive) as tar:
            source = tar.extractfile(self.base + "/SOURCE").read().decode()
            self.assertIn(self.commit, source)
            self.assertIn("https://github.com/SirOtter0/INFINILECT", source)
            self.assertIn("jdk-21.0.13.1+2", source)

    def test_dirty_tracked_tree(self):
        with patch.dict(os.environ, FAKE_STATUS=" M LICENSE"):
            with self.assertRaisesRegex(ValueError, "tracked|dirty"):
                package_linux.main()
        self.assertFalse(self.archive.exists())

    def test_byte_identical_runs(self):
        package_linux.main()
        first = self.archive.read_bytes()
        os.utime(self.native, (12345, 12345))
        self.native.chmod(0o644)
        renamed = self.stub.rename(self.stub.with_name(self.stub.name.replace("c" * 32, "d" * 31)))
        self.cfg.write_text(self.cfg.read_text().replace(self.stub.name, renamed.name))
        package_linux.main()
        self.assertEqual(self.archive.read_bytes(), first)

    def test_hard_links(self):
        package_linux.main()
        first = self.archive.read_bytes()
        notice = self.root / "THIRD_PARTY_NOTICES.md"
        notice.unlink()
        notice.hardlink_to(self.root / "LICENSE")
        package_linux.main()
        with tarfile.open(self.archive) as tar:
            self.assertFalse(any(member.islnk() for member in tar))
        self.assertEqual(self.archive.read_bytes(), first)

    def test_extra_file(self):
        (self.app / "resources/key.pem").write_text("extra")
        with self.assertRaisesRegex(ValueError, "inventory"):
            package_linux.inventory()

    def test_link_and_special_file(self):
        path = self.app / "resources/extra"
        path.symlink_to("dangling")
        with self.assertRaisesRegex(ValueError, "link or special"):
            package_linux.inventory()
        path.unlink()
        os.mkfifo(path)
        with self.assertRaisesRegex(ValueError, "link or special"):
            package_linux.inventory()

    def test_missing_runtime_license(self):
        for directory in self.references:
            (directory / "legal/java.base/LICENSE").unlink()
        with self.assertRaisesRegex(ValueError, "runtime license"):
            package_linux.inventory()

    def test_tampered_runtime_and_compose_copy(self):
        for directory in self.references[1:]:
            (directory / "lib/modules").write_bytes(b"edited")
        with self.assertRaisesRegex(ValueError, "runtime"):
            package_linux.inventory()

    def test_tampered_launchers(self):
        for name in ("bin/desktopApp", "lib/libapplauncher.so"):
            with self.subTest(name=name):
                path = self.image / name
                original = path.read_bytes()
                path.write_bytes(b"other")
                with self.assertRaisesRegex(ValueError, name):
                    package_linux.inventory()
                path.write_bytes(original)

    def test_tampered_dependency_jar(self):
        # A reviewed hash under the wrong artifact name must fail.
        self.dependency.write_bytes(self.other.read_bytes())
        with self.assertRaisesRegex(ValueError, self.dependency.name):
            package_linux.inventory()

    def test_duplicate_dependency_in_place_of_same_named_artifact(self):
        first = self.app / f"runtime-desktop-1.0-{'b' * 28}.jar"
        self.dependency.write_bytes(first.read_bytes())
        with self.assertRaisesRegex(ValueError, "duplicate"):
            package_linux.inventory()

    def test_unexpected_classpath_entry(self):
        self.cfg.write_text(self.cfg.read_text() + "app.classpath=$APPDIR/../other.jar\n")
        with self.assertRaisesRegex(ValueError, "classpath"):
            package_linux.inventory()

    def test_tampered_own_jar(self):
        self.own.write_bytes(b"modified")
        with self.assertRaisesRegex(ValueError, self.own.name):
            package_linux.inventory()

    def test_native_checksum(self):
        self.native.write_bytes(b"modified")
        with self.assertRaisesRegex(ValueError, "Skiko"):
            package_linux.inventory()

    def test_bad_sidecar(self):
        self.sidecar.write_text("0" * 64)
        with self.assertRaisesRegex(ValueError, "Skiko"):
            package_linux.inventory()

    def test_tampered_native_and_sidecar(self):
        self.native.write_bytes(b"modified")
        self.sidecar.write_text(package_linux.digest(self.native))
        with self.assertRaisesRegex(ValueError, "Skiko"):
            package_linux.inventory()

    def test_tampered_cache_jar(self):
        with zipfile.ZipFile(self.upstream, "a") as jar:
            jar.writestr("extra", b"extra")
        with self.assertRaisesRegex(ValueError, "Skiko"):
            package_linux.inventory()

    def test_unlisted_notice(self):
        (self.root / "third-party/new-LICENSE.txt").write_text("extra")
        with self.assertRaisesRegex(ValueError, "new-LICENSE"):
            package_linux.inventory()

    def test_missing_notice(self):
        (self.root / "third-party/Apache-2.0.txt").unlink()
        with self.assertRaisesRegex(ValueError, "Apache-2.0"):
            package_linux.inventory()

    def test_invalid_version(self):
        cfg = self.cfg.read_text()
        for version in ("0.2.0-rc1", "unknown", ""):
            with self.subTest(version=version):
                self.cfg.write_text(cfg.replace("app-version=0.1.0", "app-version=" + version))
                with self.assertRaisesRegex(ValueError, "version"):
                    package_linux.inventory()

    def test_missing_resources(self):
        (self.app / "resources").rmdir()
        with self.assertRaisesRegex(ValueError, "resources"):
            package_linux.main()

    def test_missing_stub(self):
        self.stub.unlink()
        self.cfg.write_text(self.cfg.read_text().replace(f"app.classpath=$APPDIR/{self.stub.name}\n", ""))
        with self.assertRaisesRegex(ValueError, "Skiko"):
            package_linux.main()

    def test_missing_stub_still_on_classpath(self):
        self.stub.unlink()
        with self.assertRaisesRegex(ValueError, "Skiko"):
            package_linux.inventory()


if __name__ == "__main__":
    unittest.main(buffer=True)
