# SPDX-License-Identifier: GPL-3.0-or-later
"""Defensive checks using synthetic file trees, archive entries and reports."""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch
import zipfile

import check_android
import check_signed
import distribution
import package_desktop
import release_build
import temurin
import test_desktop_close


class PrivateBuild(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.work = Path(tmp.name).resolve()
        self.root = self.work / "project"
        self.root.mkdir()
        (self.root / ".gitignore").write_text("**/build/\nlocal.properties\n")
        (self.root / "source").write_bytes(b"fixture")
        self.git("init", "--quiet")
        self.git("add", ".")
        self.git("-c", "user.name=Test", "-c", "user.email=test@example.invalid",
                 "-c", "commit.gpgSign=false", "commit", "-qm", "test")
        self.revision = self.git("rev-parse", "HEAD").strip()
        env = patch.dict(os.environ, INFINILECT_REVISION=self.revision,
                         ANDROID_HOME=str(self.work / "sdk"), JAVA_HOME=str(self.work / "java"),
                         TEMURIN_ARCHIVE=str(self.work / "archive"))
        env.start()
        self.addCleanup(env.stop)

    def git(self, *args):
        return subprocess.check_output(["git", *args], cwd=self.root, text=True)

    def test_isolated_commit_excludes_non_sources(self):
        for name in ("app/src/main/build/Sample.kt", "core/src/build/Sample.java",
                     "androidApp/src/main/assets/build/sample", "app/src/build/sample.dll",
                     "app/build/old.jar", ".gradle/build/fixture", "local.properties"):
            path = self.root / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(b"fixture")
        env = release_build.environment(self.work, self.revision)
        clean = release_build.checkout(self.root, self.work, self.revision, env)
        self.assertEqual({p.name for p in clean.iterdir()}, {".git", ".gitignore", "source"})
        self.assertEqual(distribution.commit(clean), self.revision)
        with self.assertRaises(FileExistsError):
            release_build.checkout(self.root, self.work, self.revision, env)
        with self.assertRaisesRegex(ValueError, "ignored"):
            distribution.commit(self.root)

    def test_reject_index_flags_and_wrong_authorization(self):
        for flag, unset in (("--skip-worktree", "--no-skip-worktree"),
                            ("--assume-unchanged", "--no-assume-unchanged")):
            self.git("update-index", flag, "source")
            with self.assertRaisesRegex(ValueError, "index flags"):
                distribution.commit(self.root)
            self.git("update-index", unset, "source")
        with patch.dict(os.environ, INFINILECT_REVISION="0" * 40):
            with self.assertRaisesRegex(ValueError, "authorized"):
                distribution.commit(self.root)

    def test_external_configuration_is_not_inherited(self):
        names = ("GRADLE_OPTS", "ORG_GRADLE_PROJECT_sample", "_JAVA_OPTIONS", "JDK_JAVA_OPTIONS",
                 "JAVA_TOOL_OPTIONS", "CLASSPATH", "PYTHONPATH", "GIT_DIR", "GRADLE_USER_HOME",
                 "LD_PRELOAD", "KOTLIN_HOME", "GIT_CONFIG_COUNT")
        with patch.dict(os.environ, dict.fromkeys(names, "external")):
            env = release_build.environment(self.work, self.revision)
        for key in names:
            self.assertNotEqual(env.get(key), "external")
        self.assertFalse(Path(env["GRADLE_USER_HOME"]).exists())

    def test_installation_checked_against_independent_reference(self):
        root = self.work / "jdk"
        root.mkdir()
        item = root / "java.base.jmod"
        item.write_bytes(b"fixture")
        reference = {item.name: ("file", distribution.digest(item), False)}
        temurin.check_tree(root, reference)
        item.write_bytes(b"nonconforming")
        distribution.write_inventory(self.work / "local.sha256", {item.name: distribution.digest(item)})
        with self.assertRaisesRegex(ValueError, "java.base.jmod"):
            temurin.check_tree(root, reference)
        item.write_bytes(b"fixture")
        (root / "unexpected").write_bytes(b"extra")
        with self.assertRaisesRegex(ValueError, "unexpected"):
            temurin.check_tree(root, reference)
        (root / "unexpected").unlink()
        item.unlink()
        with self.assertRaisesRegex(ValueError, "Missing"):
            temurin.check_tree(root, reference)

    def test_wrong_format_or_checksum(self):
        for system, (name, _) in temurin.ARCHIVES.items():
            for sample in (name, name + ".deb"):
                path = self.work / sample
                path.write_bytes(b"fixture")
                with self.assertRaisesRegex(ValueError, "official"):
                    temurin.official(path, system)

    def test_local_header_fields(self):
        archive = self.work / "sample.apk"
        with zipfile.ZipFile(archive, "w") as out:
            out.writestr("data", b"fixture")
        data = archive.read_bytes()
        with zipfile.ZipFile(archive) as source:
            check_android.check_container(archive, source)
        for offset in (4, 6, 8, 10, 12, 14, 18, 22, 30):
            with self.subTest(offset=offset):
                sample = bytearray(data)
                sample[offset] ^= 1
                archive.write_bytes(sample)
                with zipfile.ZipFile(archive) as source, self.assertRaisesRegex(ValueError, "local header"):
                    check_android.check_container(archive, source)

    def test_future_apk_signer_policy(self):
        report = ("Verified using v2 scheme (APK Signature Scheme v2): true\n"
                  "Verified using v3 scheme (APK Signature Scheme v3): true\nNumber of signers: 1\n"
                  f"V3.0 Signer: certificate SHA-256 digest: {check_signed.CERTIFICATE}\n")
        check_signed.verify_report(report)
        for old, new in (("v3 scheme", "v4 scheme"), ("v2 scheme", "v1 scheme"),
                         ("signers: 1", "signers: 2"), (check_signed.CERTIFICATE, "0" * 64)):
            with self.assertRaises(ValueError):
                check_signed.verify_report(report.replace(old, new))

    def test_windows_launch_uses_only_system_path(self):
        system = self.work / "Windows"
        with patch.object(test_desktop_close.sys, "platform", "win32"), patch.dict(
                os.environ, SYSTEMROOT=str(system), JAVA_HOME="toolchain", PATH="external"):
            env = test_desktop_close.environment(self.work)
        self.assertEqual(env["PATH"].split(os.pathsep), [str(system / "System32"), str(system)])
        self.assertNotIn("JAVA_HOME", env)

    def test_missing_windows_runtime(self):
        for name in ("ucrtbase", "msvcp140", "vcruntime140", "vcruntime140_1"):
            with self.assertRaisesRegex(RuntimeError, name):
                test_desktop_close.windows_prerequisites(self.work)
            (self.work / (name + ".dll")).write_bytes(b"fixture")
        test_desktop_close.windows_prerequisites(self.work)

    def test_windows_system_prerequisites(self):
        rows = list(distribution.table(distribution.ROOT / "packaging/windows-runtime.tsv", "action path sha256"))
        retain = {p for action, p, _ in rows if action == "retain"}
        files = {p: sha for _, p, sha in rows}
        with patch.object(package_desktop, "digest", side_effect=lambda value: value):
            for bad in ({**files, "runtime/bin/extra.dll": "extra"},
                        {**files, "runtime/bin/ucrtbase.dll": "other"}):
                with self.assertRaises(ValueError):
                    package_desktop.windows_payload(bad)
            package_desktop.windows_payload(files)
        self.assertEqual(set(files), retain | {"WINDOWS.txt"})
        self.assertEqual(len(retain), 19)


if __name__ == "__main__":
    unittest.main()
