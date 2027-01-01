# SPDX-License-Identifier: GPL-3.0-or-later
"""Defensive checks using synthetic file trees, archive entries and reports."""
import argparse
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import unittest
from unittest.mock import patch
import zipfile

import check_android
import check_signed
import distribution
import package_desktop
import project_references as references
import release_build
import temurin
import test_desktop_close


class SigningPolicy(unittest.TestCase):
    # Captured independently with Build Tools 37 on the published code-2 APK.
    full = """Verifies
Verified using v1 scheme (JAR signing): false
Verified using v2 scheme (APK Signature Scheme v2): true
Verified using v3 scheme (APK Signature Scheme v3): true
Verified using v3.1 scheme (APK Signature Scheme v3.1): false
Verified using v3.2 scheme (APK Signature Scheme v3.2): false
Verified using v4 scheme (APK Signature Scheme v4): false
Verified for SourceStamp: false
Number of signers: 1
V3.0 Signer: certificate DN: CN=INFINILECT
V3.0 Signer: certificate SHA-256 digest: 302ffb1d4d248f0701cdfe866527506452db90c3df1369034810c36045a95655
V3.0 Signer: certificate SHA-1 digest: 837d7f3785673f59240b8cade0f4aa4de3d74844
V3.0 Signer: certificate MD5 digest: b804d430a506e318c45dd8a90494b09e
V3.0 Signer: key algorithm: RSA
V3.0 Signer: key size (bits): 4096
V3.0 Signer: public key SHA-256 digest: 53970bcf3f06f3314efa877ce847104212b8dd312866a19938091f086177ec7a
V3.0 Signer: public key SHA-1 digest: a8bc4f2117a7a38206d4a275b49b82b0e8fa8df8
V3.0 Signer: public key MD5 digest: 0451293e597dc6b39bfcd065ba110e97
"""
    legacy = full.replace("v3): true", "v3): false").replace("V3.0 Signer:", "V2 Signer:")

    def test_both_platform_views(self):
        for prefix in ("V3.0 Signer:", "Signer #1"):
            check_signed.verify_report(self.full.replace("V3.0 Signer:", prefix).replace("\n", "\r\n"))
        with patch("subprocess.check_output", side_effect=[self.full, self.legacy + check_signed.V2_WARNING]) as run:
            check_signed.verify_signers("java", "jar", "app.apk")
        self.assertEqual(run.call_count, 2)
        self.assertEqual(run.call_args.args[0][-5:], ["--min-sdk-version", "26", "--max-sdk-version", "27", "app.apk"])

    def test_wrong_or_missing_v2_identity(self):
        for bad in (self.full, "", self.legacy.replace(check_signed.CERTIFICATE, "0" * 64),
                    self.legacy + "WARNING: unexpected"):
            with patch("subprocess.check_output", side_effect=[self.full, bad]), self.assertRaises(ValueError):
                check_signed.verify_signers("java", "jar", "app.apk")
        with patch("subprocess.check_output", side_effect=[self.full, subprocess.CalledProcessError(1, "verify")]), \
                self.assertRaises(subprocess.CalledProcessError):
            check_signed.verify_signers("java", "jar", "app.apk")

    def test_reject_ambiguous_reports(self):
        for v2, report in ((False, self.full), (True, self.legacy)):
            lines = report.splitlines(keepends=True)
            for line in lines:
                for replacement in ("", line + line):
                    with self.subTest(line=line, v2=v2), self.assertRaises(ValueError):
                        check_signed.verify_report(report.replace(line, replacement), v2_only=v2)
            for extra in ("Signer #2", "V3.1 Signer:", "V3.2 Signer:", "V4 Signer:", "Unknown", "Source Stamp"):
                with self.assertRaises(ValueError):
                    check_signed.verify_report(report + extra + " certificate SHA-256 digest: " + "0" * 64, v2_only=v2)
        for old, new in (("v3): true", "v3): false"), ("v2): true", "v2): false"),
                         ("v3.1): false", "v3.1): true"), ("v3.2): false", "v3.2): true"),
                         ("signers: 1", "signers: 2"), ("V3.0 Signer:", "Signer #2"),
                         ("V3.0 Signer:", "V2 Signer:"), ("certificate SHA-256", "public key SHA-256"),
                         (check_signed.CERTIFICATE, "0" * 64), (check_signed.CERTIFICATE, "bad")):
            with self.subTest(old=old), self.assertRaises(ValueError):
                check_signed.verify_report(self.full.replace(old, new))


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

    def test_reference_diagnostics_and_separate_proposals(self):
        pins = self.root / "packaging"
        pins.mkdir()
        old = "1" * 64
        new = "2" * 64
        baseline = {references.ANDROID: {"classes.dex": old, "removed": old},
                    references.DESKTOP: {"app.jar": old}}
        actual = {references.ANDROID: {"classes.dex": new, "added": new},
                  references.DESKTOP: {"app.jar": new}}
        for name, hashes in baseline.items():
            distribution.write_inventory(pins / name, hashes)
        references.verify(self.root, baseline)
        with self.assertRaises(ValueError) as error:
            references.verify(self.root, actual)
        for text in ("packaging/android-generated.sha256  classes.dex", "packaging/desktop-project.sha256  app.jar",
                     "expected SHA-256: " + old, "observed SHA-256: " + new, "removed", "added",
                     "<missing>", "<absent>", "--propose-references", "BUILD.md"):
            self.assertIn(text, str(error.exception))
        out = self.work / "proposals"
        self.assertFalse(out.exists())
        with patch("builtins.print"):
            references.propose(self.root, self.revision, actual)
        self.assertEqual((out / "REVISION").read_text().strip(), self.revision)
        for name in actual:
            self.assertEqual(distribution.reviewed_hashes(out / name), actual[name])
            self.assertEqual(distribution.reviewed_hashes(pins / name), baseline[name])
        with self.assertRaises(FileExistsError):
            references.propose(self.root, self.revision, baseline)
        with self.assertRaises(ValueError):
            references.verify(self.root, actual)

    def test_proposal_build_stops_after_strict_compilation(self):
        wrapper = self.root / "gradle/wrapper/gradle-wrapper.jar"
        wrapper.parent.mkdir(parents=True)
        wrapper.write_bytes(b"fixture")
        args = argparse.Namespace(work=self.work / "fresh", revision=self.revision, foxlet=None,
                                  propose_references=True)
        with patch.object(release_build, "checkout", return_value=self.root), \
                patch.object(release_build, "WRAPPER", distribution.digest(wrapper)), patch("subprocess.run") as run:
            release_build.build(args)
        commands = [call.args[0] for call in run.call_args_list]
        self.assertEqual(commands[-1][-2:], ["tools/project_references.py", "--propose"])
        gradle = commands[-2]
        self.assertEqual(gradle[gradle.index("--dependency-verification") + 1], "strict")
        self.assertEqual(gradle[-len(release_build.TASKS):], release_build.TASKS)
        self.assertIn("-Pinfinilect.unsignedDebug=true", gradle)
        for command in commands:
            self.assertNotIn("tools/package_desktop.py", command)
            self.assertNotIn("--stage", command)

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


class ProjectVersion(unittest.TestCase):
    def test_every_copy_names_the_same_development_build(self):
        def found(path, pattern):
            return re.findall(pattern, (distribution.ROOT / path).read_text(encoding="utf-8"), re.M)
        updates = "app/src/commonMain/kotlin/org/infinilect/app/updates/Updates.kt"
        code = [str(distribution.CODE)]
        for path, pattern, expected in (
                ("build.gradle.kts", r'^    version = "(.*)"$', [distribution.VERSION]),
                (updates, r'^internal const val APPLICATION_VERSION = "(.*)"$', [distribution.VERSION]),
                (updates, r"InstalledUpdateBuild\(APPLICATION_VERSION, ([0-9]+), android = false\)$", code),
                ("androidApp/build.gradle.kts", r"^ +versionCode = ([0-9]+)$", code),
                ("tools/WINDOWS.txt", r"\AINFINILECT (\S+) \|", [distribution.VERSION])):
            with self.subTest(path=path, pattern=pattern):
                self.assertEqual(found(path, pattern), expected)

    def test_launchers_take_only_the_numeric_part(self):
        self.assertRegex(distribution.LAUNCHER_VERSION, r"\A[0-9]+\.[0-9]+\.[0-9]+\Z")
        self.assertEqual(distribution.VERSION.removesuffix("-SNAPSHOT"), distribution.LAUNCHER_VERSION)


class GeneratedReferences(unittest.TestCase):
    """The review discovers what was compiled, here from synthetic sets of entries."""

    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name).resolve() / "project"
        intermediates = self.root / "androidApp/build/intermediates"
        self.release = intermediates / "dex/release"
        for name in distribution.STRINGS:
            self.write(distribution.prepared_string(self.root, name))
        for folder, name in (("binary_art_profile", "baseline.prof"), ("binary_art_profile_metadata", "baseline.profm")):
            self.write(intermediates / folder / "release/compileReleaseArtProfile" / name)
        resources = intermediates / "optimized_processed_res/release/optimizeReleaseResources/resources-release-optimize.ap_"
        resources.parent.mkdir(parents=True)
        with zipfile.ZipFile(resources, "w") as archive:
            for name in ("AndroidManifest.xml", "resources.arsc"):
                archive.writestr(name, b"fixture")

    def write(self, path, data=None):
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(path.name.encode() if data is None else data)

    def generate(self, *names):
        shutil.rmtree(self.release, ignore_errors=True)
        self.release.mkdir(parents=True)
        for name in names:
            self.write(self.release / name)

    @staticmethod
    def merged(count):
        return ["mergeDexRelease/classes.dex", *(f"mergeDexRelease/classes{n}.dex" for n in range(2, count + 1))]

    def test_every_generated_dex_entry_is_found(self):
        for count in (1, 3, 4, 12):
            with self.subTest(count=count):
                self.generate(*self.merged(count))
                found = references.android(self.root)
                self.assertEqual({name: sha for name, sha in found.items() if name.endswith(".dex")},
                                 {Path(name).name: distribution.digest(self.release / name) for name in self.merged(count)})
                self.assertEqual(len(found), len(distribution.STRINGS) + count + 4)

    def test_a_new_dex_entry_is_proposed_but_never_approved_by_itself(self):
        pins = self.root / "packaging" / references.ANDROID
        self.generate(*self.merged(3))
        approved = references.android(self.root)
        pins.parent.mkdir()
        distribution.write_inventory(pins, approved)
        references.verify(self.root, {references.ANDROID: references.android(self.root)})
        self.write(self.release / "mergeDexRelease/classes4.dex")
        grown = {references.ANDROID: references.android(self.root)}
        with self.assertRaisesRegex(ValueError, r"classes4\.dex\n  expected SHA-256: <absent>"):
            references.verify(self.root, grown)
        with patch("builtins.print"):
            references.propose(self.root, "0" * 40, grown)
        proposed = distribution.reviewed_hashes(self.root.parent / "proposals" / references.ANDROID)
        self.assertEqual(proposed.keys() - approved.keys(), {"classes4.dex"})
        self.assertEqual(distribution.reviewed_hashes(pins), approved)

    def test_a_set_outside_the_apk_numbering_stops_the_review(self):
        first = "mergeDexRelease/classes.dex"
        for names in ((), ("mergeDexRelease/classes2.dex",), (first, "mergeDexRelease/classes3.dex"),
                      (first, "mergeDexRelease/classes1.dex"), (first, "mergeDexRelease/classes02.dex"),
                      (first, "mergeDexRelease/Classes2.dex"), (first, "mergeDexRelease/library.dex"),
                      (first, "mergeDexRelease/classes2.dex.tmp"), (first, "mergeDexRelease/0/classes2.dex"),
                      (first, "anotherTask/classes2.dex"), ("anotherTask/classes.dex",)):
            self.generate(*names)
            with self.subTest(names=names), self.assertRaisesRegex(ValueError, "DEX"):
                references.android(self.root)
        shutil.rmtree(self.release)
        with self.assertRaisesRegex(ValueError, "DEX"):
            references.android(self.root)

    def test_an_empty_or_linked_dex_entry_stops_the_review(self):
        self.generate(*self.merged(2))
        second = self.release / "mergeDexRelease/classes2.dex"
        self.write(second, b"")
        with self.assertRaisesRegex(ValueError, "DEX"):
            references.android(self.root)
        outside = self.root / "outside.dex"
        self.write(outside)
        second.unlink()
        try:
            second.symlink_to(outside)
        except OSError:
            self.skipTest("This account cannot create symbolic links")
        with self.assertRaisesRegex(ValueError, "DEX"):
            references.android(self.root)


if __name__ == "__main__":
    unittest.main()
