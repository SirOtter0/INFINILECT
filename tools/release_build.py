# SPDX-License-Identifier: GPL-3.0-or-later
"""Build a specific reviewed Git object in a new, private checkout."""
import argparse
import hashlib
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys

# Load no project modules from the caller's checkout.
if not sys.flags.isolated and __name__ == "__main__":
    raise SystemExit("Run python3 -I -B tools/release_build.py ...")
ROOT = Path(__file__).resolve().parents[1]
WRAPPER = "7a9ce74cff467ca1bf60a4fcd9f05185acceda4d0f382434d393e17864262c5d"
TASKS = (
    ":core:jvmTest :core:testAndroidHostTest :app:desktopTest :app:testAndroidHostTest "
    ":app:verifySqlDelightMigration :androidApp:assembleDebug :androidApp:assembleRelease "
    ":androidApp:check :androidApp:lintDebug :androidApp:lintRelease "
    ":androidApp:verifyDebugLanguageResources :desktopApp:createDistributable"
).split()


def environment(work, revision):
    home = work / "home"
    home.mkdir()
    temp = work / "tmp"
    temp.mkdir()
    java = Path(os.environ["JAVA_HOME"]).absolute()
    sdk = Path(os.environ["ANDROID_HOME"]).absolute()
    git = Path(shutil.which("git")).resolve().parent
    if os.name == "nt":
        system = Path(os.environ["SystemRoot"])
        paths = [system / "System32", system, system / "System32/WindowsPowerShell/v1.0"]
    else:
        paths = [Path("/usr/bin"), Path("/bin")]
    env = {key: os.environ[key] for key in ("SystemRoot", "WINDIR", "COMSPEC", "PATHEXT",
           "ProgramFiles", "ProgramFiles(x86)", "ProgramData", "SystemDrive", "NUMBER_OF_PROCESSORS",
           "PROCESSOR_ARCHITECTURE", "OS") if key in os.environ}
    env.update(PATH=os.pathsep.join(map(str, [java / "bin", *paths, git])),
               JAVA_HOME=str(java), ANDROID_HOME=str(sdk), GRADLE_USER_HOME=str(work / "g"),
               TEMURIN_ARCHIVE=str(Path(os.environ["TEMURIN_ARCHIVE"]).absolute()),
               HOME=str(home), USERPROFILE=str(home), LOCALAPPDATA=str(home / "local"),
               APPDATA=str(home / "roaming"), ANDROID_USER_HOME=str(home / ".android"),
               XDG_CACHE_HOME=str(home / "cache"), XDG_DATA_HOME=str(home / "data"),
               JAVA_TOOL_OPTIONS=f'-Duser.home="{home.as_posix()}"',
               TMP=str(temp), TEMP=str(temp), TMPDIR=str(temp), LANG="C.UTF-8", TZ="UTC",
               GIT_CONFIG_NOSYSTEM="1", GIT_CONFIG_GLOBAL=os.devnull, GIT_NO_REPLACE_OBJECTS="1",
               GIT_TERMINAL_PROMPT="0", INFINILECT_REVISION=revision)
    return env


def checkout(source, work, revision, env):
    if not re.fullmatch("[0-9a-f]{40}", revision):
        raise ValueError("Supply the full independently approved commit")
    root = work / "src"
    root.mkdir()

    def git(*args):
        return subprocess.check_output(["git", *args], cwd=root, env=env)

    git("init", "--quiet", "--template=")
    git("config", "core.longpaths", "true")
    git("config", "fetch.fsckObjects", "true")
    git("fetch", "--no-tags", "--no-recurse-submodules", "--depth=1", str(source), revision)
    git("checkout", "--detach", revision)
    if git("rev-parse", "HEAD").decode().strip() != revision or git("ls-files", "-o", "-z"):
        raise ValueError("Unexpected revision or pre-existing files in fresh checkout")
    for record in git("ls-tree", "-r", "-z", revision).split(b"\0")[:-1]:
        fields, raw = record.split(b"\t", 1)
        mode, kind, oid = fields.split()
        if mode not in (b"100644", b"100755") or kind != b"blob":
            raise ValueError(f"Unsupported source type {raw!r}")
        path = root / raw.decode("utf-8")
        if path.is_symlink() or not path.is_file():
            raise ValueError(f"Expected regular source file {raw!r}")
        content = path.read_bytes()
        if raw == b"gradlew.bat":
            content = content.replace(b"\r\n", b"\n")
        # Git blob identity, including checkout conversions declared in .gitattributes.
        blob = b"blob %d\0" % len(content) + content
        if hashlib.sha1(blob, usedforsecurity=False).hexdigest().encode() != oid:
            raise ValueError(f"Checkout differs from Git object {raw!r}")
    return root


def build(args):
    work = args.work.resolve()
    if work.is_relative_to(ROOT):
        raise ValueError("Choose a new directory outside the checkout")
    work.mkdir(mode=0o700)
    env = environment(work, args.revision)
    root = checkout(ROOT, work, args.revision, env)
    # From here, checks and helpers come from the newly materialized commit.
    python = [sys.executable, "-I", "-B", "-c",
              "import sys,runpy;sys.path.insert(0,'tools');runpy.run_path(sys.argv.pop(1),run_name='__main__')"]
    subprocess.run([*python, "tools/temurin.py"], cwd=root, env=env, check=True)
    subprocess.run([*python[:-1], "import sys;sys.path.insert(0,'tools');import distribution;"
                    "print('Source', distribution.commit(distribution.ROOT))"], cwd=root, env=env, check=True)
    if hashlib.sha256((root / "gradle/wrapper/gradle-wrapper.jar").read_bytes()).hexdigest() != WRAPPER:
        raise ValueError("Unexpected Gradle wrapper")
    java = Path(env["JAVA_HOME"]) / ("bin/java.exe" if os.name == "nt" else "bin/java")
    gradle = [java, f"-Duser.home={work / 'home'}", "-classpath", "gradle/wrapper/gradle-wrapper.jar",
              "org.gradle.wrapper.GradleWrapperMain", "--no-daemon", "--no-build-cache", "--no-configuration-cache",
              "--dependency-verification", "strict", "--console=plain", "--max-workers=2", "--continue",
              "-Dorg.gradle.java.installations.auto-detect=false", "-Dorg.gradle.java.installations.auto-download=false",
              "-Pinfinilect.unsignedDebug=true"]
    if args.foxlet:
        gradle.append(f"-Pinfinilect.foxletSdk={args.foxlet.absolute()}")
    subprocess.run([*gradle, *TASKS], cwd=root, env=env, check=True)
    review = [*python, "tools/project_references.py"]
    if args.propose_references:
        subprocess.run([*review, "--propose"], cwd=root, env=env, check=True)
        return
    subprocess.run(review, cwd=root, env=env, check=True)
    for script, extra in (("tools/check_android.py", ["--stage"]), ("tools/package_desktop.py", [])):
        subprocess.run([*python, script, *extra], cwd=root, env=env, check=True)
    print(f"Checked outputs under {root}", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("revision")
    parser.add_argument("work", type=Path)
    parser.add_argument("--foxlet", type=Path)
    parser.add_argument("--propose-references", action="store_true",
                        help="stop before packaging and write unapproved first-party hashes to WORK/proposals")
    build(parser.parse_args())
