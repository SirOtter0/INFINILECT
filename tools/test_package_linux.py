# SPDX-License-Identifier: GPL-3.0-or-later
"""Linux launcher and packaging regression tests, independent of the GUI."""
import hashlib
import os
from pathlib import Path
import re
import shutil
import subprocess
import tarfile
import tempfile
import unittest
from unittest.mock import patch
import zipfile

import package_desktop as package_linux
from distribution import ANDROID_LICENSES, FONTS, LAUNCHER_VERSION, ROOT, STRINGS, VERSION, notices, prepared_string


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
    base = f"INFINILECT-{VERSION}-linux-x86_64"
    commit = "1234567890" * 4
    executables = ("INFINILECT", "bin/desktopApp", "lib/libapplauncher.so",
                   "lib/runtime/lib/jexec", "lib/runtime/lib/jspawnhelper")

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
        # Exercise the real notice classifications and pins, even in the fixture.
        shutil.copyfile(ROOT / "LICENSE", root / "LICENSE")
        for directory in ("third-party", "packaging", ANDROID_LICENSES):
            shutil.copytree(ROOT / directory, root / directory)
        self.write(root / "desktopApp/src/main/resources/icons/book.png", b"icon")
        self.write(image / "lib/desktopApp.png", b"icon")
        self.write(app / ".jpackage.xml", package_linux.package_state())
        (app / "resources").mkdir(mode=0o700)

        # Only the external tool outputs are synthetic. Run the real inventory and tar writer.
        jdk = root / "jdk"
        env = patch.dict(os.environ, JAVA_HOME=str(jdk), GRADLE_USER_HOME=str(root / "gradle-home"), FAKE_STATUS="", INFINILECT_REVISION=self.commit,
                         PATH=f"{root}/bin:{os.environ['PATH']}")
        env.start()
        self.addCleanup(env.stop)
        self.write(root / "bin/git", f"""#!/bin/sh
case "$1" in
    status) printf '%s' "$FAKE_STATUS" ;;
    rev-parse) echo {self.commit} ;;
    ls-files) exit 0 ;;
    *) exit 1 ;;
esac
""".encode(), 0o700)
        self.write(jdk / "release", (
            'JAVA_VERSION="21.0.13.1"\nIMPLEMENTOR_VERSION="Temurin-21.0.13.1+2"\n'
            f'SOURCE=".:git:{package_linux.JDK_SOURCE[:12]}"\n'
            f'BUILD_SOURCE="git:{package_linux.BUILD_SOURCE}"\n').encode())
        legal = hashlib.sha256(b"license").hexdigest() + "  legal/java.base/LICENSE\n"
        pins = patch.dict(package_linux.LEGAL_HASH, linux=hashlib.sha256(legal.encode()).hexdigest())
        pins.start()
        self.addCleanup(pins.stop)
        self.write(jdk / "bin/jlink", b"""#!/bin/sh
while [ "$#" -gt 1 ]; do
    if [ "$1" = --output ]; then exec cp -R "$JAVA_HOME/reference" "$2"; fi
    shift
done
exit 1
""", 0o700)
        self.runtime = build / "compose/tmp/main/runtime"
        # Synthetic toolchain and JARs have their own fixed test references.
        # The real archive verification has separate integration and unit tests.
        toolchain = patch.object(package_linux.temurin, "verify_environment")
        toolchain.start()
        self.addCleanup(toolchain.stop)
        self.references = [jdk / "reference", self.runtime, image / "lib/runtime"]
        for directory in self.references:
            self.write(directory / "legal/java.base/LICENSE", b"license")
            self.write(directory / "lib/modules", b"modules")
            for helper in ("jexec", "jspawnhelper"):
                self.write(directory / "lib" / helper, helper.encode(), 0o700)
            self.write(directory / "release", b'JAVA_VERSION="21.0.13.1"\n')
        (jdk / "jmods").mkdir()
        with zipfile.ZipFile(jdk / "jmods/jdk.jpackage.jmod", "w") as jar:
            for src, dst in [("jpackageapplauncher", "bin/desktopApp"),
                             ("libjpackageapplauncheraux.so", "lib/libapplauncher.so")]:
                jar.writestr("classes/jdk/jpackage/internal/resources/" + src, src.encode())
                self.write(image / dst, src.encode(), 0o700)

        def compose_jar(stem, data):
            suffix = "".join(f"{byte:x}" for byte in hashlib.md5(data, usedforsecurity=False).digest())
            return self.write(app / f"{stem}-{suffix}.jar", data)

        jars = []
        for module, name in [("desktopApp", "desktopApp"), ("app", "app-desktop"), ("core", "core-jvm")]:
            output = root / module / "build/libs" / f"{name}-{VERSION}.jar"
            output.parent.mkdir(parents=True)
            with zipfile.ZipFile(output, "w") as jar:
                jar.writestr("META-INF/MANIFEST.MF", b"manifest")
                jar.writestr(f"META-INF/org.infinilect_{module}.kotlin_module", name)
                if module == "desktopApp":
                    jar.writestr("icons/book.png", b"icon")
                if module == "app":
                    for font in FONTS:
                        jar.write(ROOT / "app/src/commonMain/composeResources/font" / Path(font).name, font)
                    for resource in sorted(STRINGS):
                        jar.writestr(resource, b"strings")
                        self.write(prepared_string(root, resource), b"strings")
            jars.append(compose_jar(output.stem, output.read_bytes()))
        pinned = "".join(f"{package_linux.digest(jar)}  {jar.name.rsplit('-', 1)[0]}.jar\n" for jar in jars)
        self.write(root / "packaging/desktop-project.sha256", pinned.encode())
        self.own = jars[1]

        artifacts = []
        reviewed = ["scope\tcomponent\tartifact\tsha256\tterms"]

        def record(group, name, version, path):
            checksum = hashlib.sha256(path.read_bytes()).hexdigest()
            if group != "unrelated" and name != "test-only":
                reviewed.append(f"desktop\t{group}:{name}:{version}\t{name}-{version}.jar\t{checksum}\tApache-2.0")
            artifacts.append(f'<component group="{group}" name="{name}" version="{version}">'
                             f'<artifact name="{name}-{version}.jar"><sha256 value="{checksum}"/>'
                             '</artifact></component>')

        for i, data in enumerate([b"\xea", b"\x04"]):  # 28- and 32-digit Compose suffixes
            path = compose_jar("runtime-desktop-1.0", data)
            record(f"group{i}", "runtime-desktop", "1.0", path)
            jars.append(path)
        self.first_dependency, self.dependency = jars[-2:]
        self.other = compose_jar("other-1.0", b"other")
        record("example", "other", "1.0", self.other)
        jars.append(self.other)
        self.sqlite = compose_jar("sqlite-jdbc-3.53.4.0", b"sqlite")
        record("org.xerial", "sqlite-jdbc", "3.53.4.0", self.sqlite)
        jars.append(self.sqlite)
        # Gradle also verifies artifacts outside the Linux runtime classpath.
        self.extra = self.write(root / "test-only-1.0.jar", b"test dependency")
        record("example", "test-only", "1.0", self.extra)
        self.unrelated = self.write(root / "runtime-desktop-1.0.jar", b"unrelated runtime")
        record("unrelated", "runtime-desktop", "1.0", self.unrelated)

        skiko = "skiko-awt-runtime-linux-x64"
        cache = root / "gradle-home/caches/modules-2/files-2.1/org.jetbrains.skiko" / skiko / "0.150.1/key"
        cache.mkdir(parents=True)
        self.upstream = cache / f"{skiko}-0.150.1.jar"
        self.native = self.write(app / "libskiko-linux-x64.so", b"native")
        self.sidecar = self.write(app / "libskiko-linux-x64.so.sha256", package_linux.digest(self.native).encode())
        with zipfile.ZipFile(self.upstream, "w") as jar:
            jar.writestr("META-INF/", b"")
            jar.writestr("META-INF/MANIFEST.MF", b"Manifest-Version: 1.0\r\n\r\n")
            jar.write(self.native, self.native.name)
            jar.write(self.sidecar, self.sidecar.name)
        record("org.jetbrains.skiko", skiko, "0.150.1", self.upstream)
        self.stub = app / f"{skiko}-0.150.1-{'c' * 32}.jar"
        with zipfile.ZipFile(self.stub, "w") as jar:
            jar.writestr("META-INF/", b"")
            jar.writestr("META-INF/MANIFEST.MF", b"Manifest-Version: 1.0\n")
        jars.append(self.stub)
        (root / "packaging/desktop-runtime.tsv").write_text("\n".join(reviewed) + "\n")
        self.cfg = app / "desktopApp.cfg"
        self.cfg.write_text("[Application]\n"
                            f"app.classpath=$APPDIR/{jars[0].name}\n"
                            "app.mainclass=org.infinilect.app.MainKt\n"
                            + "".join(f"app.classpath=$APPDIR/{p.name}\n" for p in jars[1:])
                            + "\n[JavaOptions]\n"
                            f"java-options=-Djpackage.app-version={LAUNCHER_VERSION}\n"
                            "java-options=-Dcompose.application.resources.dir=$APPDIR/resources\n"
                            "java-options=-Dcompose.application.configure.swing.globals=true\n"
                            "java-options=-Dskiko.library.path=$APPDIR\n")
        metadata = ('<verification-metadata xmlns="https://schema.gradle.org/dependency-verification">'
                    '<components>' + "".join(artifacts) + '</components></verification-metadata>')
        self.write(root / "gradle/verification-metadata.xml", metadata.encode())

    def test_archive_metadata_and_order(self):
        package_linux.main()
        self.assertEqual(self.archive.read_bytes()[4:8], bytes(4))
        with tarfile.open(self.archive) as tar:
            self.assertEqual(tar.getnames(), sorted(tar.getnames()))
            self.assertEqual({m.name for m in tar if m.isfile() and m.mode & 0o111},
                             {f"{self.base}/{name}" for name in self.executables})
            for member in tar:
                self.assertEqual((member.uid, member.gid, member.mtime, member.uname, member.gname),
                                 (0, 0, 0, "", ""))
                executable = member.name.removeprefix(self.base + "/") in self.executables
                self.assertEqual(member.mode, 0o755 if executable or member.isdir() else 0o644, member.name)
            self.assertTrue(tar.getmember(self.base + "/lib/app/resources").isdir())
            self.assertNotIn(self.base + "/lib/app/" + self.stub.name, tar.getnames())
            cfg = tar.extractfile(self.base + "/lib/app/desktopApp.cfg").read()
            self.assertNotIn(self.stub.name.encode(), cfg)
            self.assertIn(self.dependency.name.encode(), cfg)
            actual = {name.removeprefix(self.base + "/") for name in tar.getnames()}
            expected = {name for name in notices(self.root, "linux") if name.startswith("third-party/")}
            self.assertEqual(expected, {name for name in actual if name.startswith("third-party/")})
            self.assertIn("THIRD_PARTY_NOTICES.md", actual)
            self.assertIn("COMPONENTS.tsv", actual)
            self.assertIn("third-party/piex-LICENSE.txt", actual)
            self.assertNotIn("third-party/junit-license.txt", actual)
        self.assertEqual(self.archive.with_suffix(".gz.sha256").read_text(),
                         f"{hashlib.sha256(self.archive.read_bytes()).hexdigest()}  {self.archive.name}\n")

    def test_source(self):
        package_linux.main()
        with tarfile.open(self.archive) as tar:
            source = tar.extractfile(self.base + "/SOURCE").read().decode()
            self.assertIn(self.commit, source)
            self.assertIn("https://github.com/SirOtter0/INFINILECT", source)
            self.assertIn("jdk-21.0.13.1+2", source)

    def test_archive_report_excludes_only_top_level_source(self):
        source = self.write(self.root / "source", package_linux.source_info().encode())
        payload = self.write(self.root / "payload", b"one")
        self.archive.parent.mkdir()

        def report(name="lib/SOURCE"):
            os.utime(payload, (12345, 12345))
            with tarfile.open(self.archive, "w:gz") as tar:
                tar.add(source, self.base + "/SOURCE")
                tar.add(payload, self.base + "/" + name)
            return dict(field.split("=") for field in package_linux.archive_report(self.archive).split())

        first = report()
        self.assertEqual(first["jdk"], "Temurin-21.0.13.1+2")
        self.assertEqual(first["commit"], self.commit)
        self.assertEqual(first["archive_sha256"], hashlib.sha256(self.archive.read_bytes()).hexdigest())
        source.write_text(source.read_text().replace(self.commit, "f" * 40))
        second = report()
        self.assertEqual(second["commit"], "f" * 40)
        self.assertNotEqual(second["archive_sha256"], first["archive_sha256"])
        key = "content_sha256_without_SOURCE"
        self.assertEqual(second[key], first[key])
        self.assertNotEqual(report("lib/renamed")[key], first[key])
        payload.chmod(0o700)
        self.assertNotEqual(report()[key], first[key])
        payload.chmod(0o600)
        payload.write_bytes(b"two")
        self.assertNotEqual(report()[key], first[key])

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
        notice = self.root / "third-party/wuffs-LICENSE.txt"
        notice.unlink()
        notice.hardlink_to(self.root / "third-party/Apache-2.0.txt")
        package_linux.main()
        with tarfile.open(self.archive) as tar:
            self.assertFalse(any(member.islnk() for member in tar))
        self.assertEqual(self.archive.read_bytes(), first)

    def test_missing_execute_bit(self):
        for name in self.executables:
            with self.subTest(name=name):
                path = (self.root / "tools" if name == "INFINILECT" else self.image) / name
                path.chmod(0o644)
                try:
                    with self.assertRaisesRegex(ValueError, f"executable.*{name}"):
                        package_linux.main()
                    self.assertFalse(self.archive.exists())
                finally:
                    path.chmod(0o700)

    def test_unexpected_execute_bit(self):
        self.native.chmod(0o701)
        with self.assertRaisesRegex(ValueError, "executable.*libskiko"):
            package_linux.main()
        self.assertFalse(self.archive.exists())

    def test_launcher_must_be_a_regular_file(self):
        launcher = self.root / "tools/INFINILECT"
        launcher.unlink()
        launcher.mkdir()
        with self.assertRaisesRegex(ValueError, "INFINILECT"):
            package_linux.main()
        self.assertFalse(self.archive.exists())

    def test_renamed_jar_matching_classpath(self):
        cfg = self.cfg.read_text()
        for jar in (self.own, self.sqlite):
            for suffix in ("-" + "0" * 31, ""):
                with self.subTest(jar=jar.name, suffix=suffix):
                    renamed = jar.rename(self.app / (jar.stem.rsplit("-", 1)[0] + suffix + ".jar"))
                    self.cfg.write_text(cfg.replace(jar.name, renamed.name))
                    try:
                        with self.assertRaisesRegex(ValueError, f"name.*{renamed.name}"):
                            package_linux.main()
                        self.assertFalse(self.archive.exists())
                    finally:
                        renamed.rename(jar)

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
        self.dependency.write_bytes(self.first_dependency.read_bytes())
        with self.assertRaisesRegex(ValueError, "duplicate"):
            package_linux.inventory()

    def test_missing_dependency_removed_from_classpath_too(self):
        self.sqlite.unlink()
        self.cfg.write_text(self.cfg.read_text().replace(f"app.classpath=$APPDIR/{self.sqlite.name}\n", ""))
        with self.assertRaisesRegex(ValueError, r"Missing.*sqlite-jdbc-3\.53\.4\.0\.jar"):
            package_linux.main()
        self.assertFalse(self.archive.exists())

    def test_extra_dependency_with_reviewed_hash(self):
        shutil.copy(self.extra, self.app)
        self.cfg.write_text(self.cfg.read_text().replace(
            "\n[JavaOptions]", f"app.classpath=$APPDIR/{self.extra.name}\n\n[JavaOptions]"))
        with self.assertRaisesRegex(ValueError, r"Unexpected.*test-only-1\.0\.jar"):
            package_linux.main()
        self.assertFalse(self.archive.exists())

    def test_reviewed_same_named_artifact_from_unexpected_group(self):
        self.dependency.write_bytes(self.unrelated.read_bytes())
        with self.assertRaisesRegex(ValueError, r"Unexpected.*runtime-desktop-1\.0"):
            package_linux.inventory()

    def test_missing_one_of_two_same_named_dependencies(self):
        self.dependency.unlink()
        self.cfg.write_text(self.cfg.read_text().replace(f"app.classpath=$APPDIR/{self.dependency.name}\n", ""))
        with self.assertRaisesRegex(ValueError, r"Missing.*group1:runtime-desktop-1\.0\.jar"):
            package_linux.inventory()

    def test_substitution_names_both_dependencies(self):
        self.sqlite.unlink()
        shutil.copy(self.extra, self.app)
        self.cfg.write_text(self.cfg.read_text().replace(self.sqlite.name, self.extra.name))
        message = r"Missing.*sqlite-jdbc-3\.53\.4\.0\.jar.*Unexpected.*test-only-1\.0\.jar"
        with self.assertRaisesRegex(ValueError, message):
            package_linux.inventory()

    def test_modified_launcher_configuration(self):
        cfg = self.cfg.read_bytes()
        header, first, main, rest = cfg.split(b"\n", 3)
        for change, edited in {
            "main class": cfg.replace(b"org.infinilect.app.MainKt", b"evil.Main"),
            "main class position": b"\n".join((header, main, first, rest)),
            "agent": cfg + b"java-options=-javaagent:/tmp/x.jar\n",
            "missing option": cfg.replace(b"java-options=-Dskiko.library.path=$APPDIR\n", b""),
            "altered option": cfg.replace(b"globals=true", b"globals=false"),
            "extra section": cfg + b"\n[Application]\n",
            "line endings": cfg.replace(b"\n", b"\r\n"),
        }.items():
            with self.subTest(change=change):
                self.cfg.write_bytes(edited)
                with self.assertRaisesRegex(ValueError, r"desktopApp\.cfg"):
                    package_linux.main()
                self.assertFalse(self.archive.exists())

    def test_desktop_jar_must_be_first_on_classpath(self):
        cfg = self.cfg.read_text()
        for jar in (self.stub, self.own, self.dependency):
            with self.subTest(first=jar.name):
                lines = cfg.splitlines(keepends=True)
                index = lines.index(f"app.classpath=$APPDIR/{jar.name}\n")
                lines[1], lines[index] = lines[index], lines[1]
                self.cfg.write_text("".join(lines))
                with self.assertRaisesRegex(ValueError, "First classpath entry.*desktopApp"):
                    package_linux.main()
                self.assertFalse(self.archive.exists())

    def test_unexpected_classpath_entry(self):
        self.cfg.write_text(self.cfg.read_text() + "app.classpath=$APPDIR/../other.jar\n")
        with self.assertRaisesRegex(ValueError, "classpath"):
            package_linux.inventory()

    def test_tampered_own_jar(self):
        self.own.write_bytes(b"modified")
        with self.assertRaisesRegex(ValueError, self.own.name):
            package_linux.inventory()

    def test_unapproved_project_class_even_if_both_copies_agree(self):
        with zipfile.ZipFile(self.own, "a") as jar:
            jar.writestr("org/infinilect/Unexpected.class", b"synthetic fixture")
        shutil.copyfile(self.own, self.root / f"app/build/libs/app-desktop-{VERSION}.jar")
        with self.assertRaisesRegex(ValueError, re.escape(f"desktop-project.sha256  app-desktop-{VERSION}.jar")):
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

    def test_mismatched_packaged_language_resource(self):
        prepared_string(self.root, sorted(STRINGS)[0]).write_bytes(b"changed")
        with self.assertRaisesRegex(ValueError, "language resource"):
            package_linux.inventory()

    def test_modified_nonempty_notice(self):
        notice = self.root / "third-party/harfbuzz-COPYING.txt"
        notice.write_bytes(b"copyright removed")
        with self.assertRaisesRegex(ValueError, "harfbuzz-COPYING"):
            package_linux.inventory()

    def test_added_data_in_package_state(self):
        (self.app / ".jpackage.xml").write_bytes(b"<extra>unreviewed data</extra>")
        with self.assertRaisesRegex(ValueError, "jpackage.xml"):
            package_linux.inventory()

    def test_skiko_sidecar_cannot_carry_other_bytes(self):
        self.sidecar.write_bytes(self.sidecar.read_bytes() + b"\n" * 100)
        with self.assertRaisesRegex(ValueError, "Skiko"):
            package_linux.inventory()

    def test_invalid_version(self):
        cfg = self.cfg.read_text()
        for version in ("0.1.1", VERSION, LAUNCHER_VERSION + "-rc1", "unknown", ""):
            with self.subTest(version=version):
                self.cfg.write_text(cfg.replace(f"app-version={LAUNCHER_VERSION}", "app-version=" + version))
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
