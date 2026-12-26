# SPDX-License-Identifier: GPL-3.0-or-later
"""Archive a freshly built Linux x64 Compose app image. Run from the checkout."""
import gzip
import hashlib
import io
import os
from pathlib import Path
import platform
import re
import subprocess
import tarfile
import tempfile
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parents[1]
BUILD = ROOT / "desktopApp/build"
IMAGE = BUILD / "compose/binaries/main/app/desktopApp"
APP = IMAGE / "lib/app"
# Include reviewed notices only, even when building in a working checkout.
NOTICES = (
    "Apache-2.0.txt",
    "IbarraRealNova-OFL-1.1.txt",
    "SofiaSans-OFL-1.1.txt",
    "commons-logging-NOTICE.txt",
    "dng_sdk-LICENSE.txt",
    "dng_sdk-NOTICE.txt",
    "expat-COPYING.txt",
    "foxlet-LICENSE.txt",
    "foxlet-NOTICE.txt",
    "foxlet-SOURCE.txt",
    "foxlet-THIRD_PARTY_NOTICES.txt",
    "freetype-BDF.txt",
    "freetype-FTL.txt",
    "freetype-LICENSE.txt",
    "freetype-PCF.txt",
    "hamcrest-license.txt",
    "harfbuzz-COPYING.txt",
    "icu-LICENSE.txt",
    "junit-license.txt",
    "kxml2-MIT.txt",
    "libjpeg-turbo-LICENSE.txt",
    "libjpeg-turbo-README.ijg.txt",
    "libpng-LICENSE.txt",
    "libwebp-COPYING-PATENTS.txt",
    "mozilla-translation-models-LICENSE.txt",
    "pdfbox-LICENSE.txt",
    "pdfbox-NOTICE.txt",
    "piex-LICENSE.txt",
    "skia-license.txt",
    "skiko-LICENSE.txt",
    "slf4j-license.txt",
    "sqlite-jdbc-Apache-2.0.txt",
    "sqlite-jdbc-BSD-2-Clause.txt",
    "wuffs-LICENSE.txt",
    "zlib-LICENSE.txt",
)


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def source_info():
    if subprocess.check_output(["git", "status", "--porcelain", "--untracked-files=normal"], cwd=ROOT):
        raise ValueError("Packaging requires a clean checkout without tracked changes or untracked non-ignored files")
    commit = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
    release = (java_home() / "release").read_text()
    build = re.search(r'^IMPLEMENTOR_VERSION="Temurin-(21(?:\.[0-9]+)*\+[0-9]+)"$', release, re.M)
    if not build:
        raise ValueError("Expected Temurin 21 build in JAVA_HOME/release")
    return (f"INFINILECT corresponding source at commit {commit}\n"
            "git clone https://github.com/SirOtter0/INFINILECT.git\n"
            f"git -C INFINILECT checkout --detach {commit}\n"
            "See docs/INSTALLATION.md in that checkout for the Linux build instructions.\n\n"
            f"Temurin runtime source: https://github.com/adoptium/jdk21u/tree/jdk-{build[1]}\n")


def java_home():
    if not os.environ.get("JAVA_HOME"):
        raise ValueError("Set JAVA_HOME to the Temurin 21 JDK used by Gradle")
    return Path(os.environ["JAVA_HOME"])


def check_jdk():
    jdk = java_home()
    with zipfile.ZipFile(jdk / "jmods/jdk.jpackage.jmod") as jmod:
        for name, resource in (("bin/desktopApp", "jpackageapplauncher"),
                               ("lib/libapplauncher.so", "libjpackageapplauncheraux.so")):
            if (IMAGE / name).read_bytes() != jmod.read("classes/jdk/jpackage/internal/resources/" + resource):
                raise ValueError(f"Unexpected jpackage launcher {name}")

    # Replay createRuntimeImage.args.txt with a private output. Never execute
    # options from the mutable build directory. jpackage follows jlink's legal links.
    with tempfile.TemporaryDirectory() as temp:
        reference = Path(temp) / "runtime"
        subprocess.run([jdk / "bin/jlink", "--add-modules",
                        "java.base,java.desktop,java.logging,jdk.crypto.ec,java.net.http,java.sql,java.xml",
                        "--strip-debug", "--no-header-files", "--no-man-pages", "--strip-native-commands",
                        "--output", reference], check=True)
        runtime = BUILD / "compose/tmp/main/runtime"
        expected = {p.relative_to(reference) for p in reference.rglob("*") if p.is_file()}
        built = {p.relative_to(runtime) for p in runtime.rglob("*") if p.is_file()}
        files = {"lib/runtime/" + path.as_posix() for path in expected}
        if "lib/runtime/legal/java.base/LICENSE" not in files:
            raise ValueError("Missing runtime license")
        if built != expected:
            raise ValueError(f"Unexpected Compose runtime inventory {sorted(built ^ expected)}")
        for path in expected:
            src = runtime / path
            packaged = IMAGE / "lib/runtime" / path
            checksum = digest(reference / path)
            if (not src.resolve().is_relative_to(runtime) or not packaged.is_file()
                    or digest(src) != checksum or digest(packaged) != checksum):
                raise ValueError(f"Unexpected runtime file {path}")
        return files


def reviewed_jars():
    # Several groups publish the same artifact filename, e.g. runtime-desktop.
    hashes = {}
    metadata = ET.parse(ROOT / "gradle/verification-metadata.xml")
    for artifact in metadata.iterfind(".//{*}artifact"):
        name = artifact.attrib["name"]
        if name.endswith(".jar"):
            hashes.setdefault(name, set()).update(node.attrib["value"] for node in artifact.findall("{*}sha256"))
    return hashes


def check_skiko(artifact, hashes):
    version = artifact.removeprefix("skiko-awt-runtime-linux-x64-").removesuffix(".jar")
    home = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle"))
    cache = home / "caches/modules-2/files-2.1/org.jetbrains.skiko/skiko-awt-runtime-linux-x64" / version
    native = APP / "libskiko-linux-x64.so"
    for path in cache.glob(f"*/{artifact}"):
        data = path.read_bytes()
        if hashlib.sha256(data).hexdigest() in hashes:
            with zipfile.ZipFile(io.BytesIO(data)) as jar:
                expected = hashlib.sha256(jar.read(native.name)).hexdigest()
            if digest(native) != expected or native.with_suffix(".so.sha256").read_text().strip() != expected:
                raise ValueError("Skiko checksum mismatch")
            return
    raise ValueError(f"Missing or unverified Skiko JAR {artifact} in {cache}")


def skiko_stub():
    stubs = list(APP.glob("skiko-awt-runtime-linux-x64-*.jar"))
    if len(stubs) != 1:
        raise ValueError(f"Expected one Skiko runtime stub, found {len(stubs)}")
    return stubs[0]


def check_jars(jars, version, stub):
    # Compare project JARs with fresh Gradle outputs. This detects a changed
    # image, but cannot detect a compromised build producing both copies.
    outputs = {f"{name}-{version}.jar": ROOT / module / "build/libs" / f"{name}-{version}.jar"
               for module, name in (("app", "app-desktop"), ("core", "core-jvm"), ("desktopApp", "desktopApp"))}
    hashes = reviewed_jars()
    if jars.count(stub.name) != 1:
        raise ValueError("Expected one Skiko runtime stub in classpath")
    seen = set()
    project = {}
    for jar in jars:
        # Compose's hex suffix has variable width. Only the original artifact
        # name and its reviewed SHA-256 identify a dependency.
        artifact = re.sub(r"-[0-9a-f]{16,32}\.jar$", ".jar", jar)
        path = APP / jar
        if jar == stub.name:
            check_skiko(artifact, hashes.get(artifact, set()))
        elif artifact in outputs:
            output = outputs.pop(artifact)
            if not output.is_file() or digest(path) != digest(output):
                raise ValueError(f"Project JAR mismatch {jar}")
            project[artifact] = path
        else:
            checksum = digest(path)
            if checksum not in hashes.get(artifact, set()) or (artifact, checksum) in seen:
                raise ValueError(f"Unverified or duplicate dependency JAR {jar}")
            seen.add((artifact, checksum))
    if outputs:
        raise ValueError(f"Missing project JARs {sorted(outputs)}")
    return project[f"desktopApp-{version}.jar"]


def inventory():
    if platform.system() != "Linux" or platform.machine() != "x86_64":
        raise ValueError("Build on Linux x86_64")
    actual = set()
    for path in IMAGE.rglob("*"):
        if path.is_symlink() or not (path.is_file() or path.is_dir()):
            raise ValueError(f"Unexpected link or special file {path}")
        if path.is_file():
            actual.add(path.relative_to(IMAGE).as_posix())
    if not (APP / "resources").is_dir():
        raise ValueError("Missing lib/app/resources directory")
    cfg = (APP / "desktopApp.cfg").read_text()
    versions = re.findall(r"^java-options=-Djpackage\.app-version=(.*)$", cfg, re.M)
    if len(versions) != 1 or not re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+", versions[0]):
        raise ValueError("Expected one numeric jpackage app-version (x.y.z)")
    version = versions[0]
    jars = re.findall(r"^app\.classpath=\$APPDIR/([\w.-]+\.jar)$", cfg, re.M)
    if len(jars) != len(re.findall(r"^app\.classpath=", cfg, re.M)):
        raise ValueError("Unexpected classpath entry outside the application JARs")
    stub = skiko_stub()
    files = {f"lib/app/{jar}" for jar in jars}
    files.update(("bin/desktopApp", "lib/libapplauncher.so", "lib/desktopApp.png",
                  "lib/app/.jpackage.xml", "lib/app/desktopApp.cfg",
                  "lib/app/libskiko-linux-x64.so", "lib/app/libskiko-linux-x64.so.sha256"))
    files.update(check_jdk())
    if actual != files:
        raise ValueError(f"Image inventory mismatch {sorted(actual ^ files)}")
    desktop = check_jars(jars, version, stub)
    icon = (ROOT / "desktopApp/src/main/resources/icons/book.png").read_bytes()
    with zipfile.ZipFile(desktop) as jar:
        if jar.read("icons/book.png") != icon or (IMAGE / "lib/desktopApp.png").read_bytes() != icon:
            raise ValueError("Unexpected application icon")
    entries = {name: IMAGE / name for name in files}
    launcher = ROOT / "tools/INFINILECT"
    if launcher.is_symlink() or not launcher.stat().st_mode & 0o111:
        raise ValueError("Missing executable Linux launcher")
    entries["INFINILECT"] = launcher
    notices = {path.name for path in (ROOT / "third-party").iterdir()}
    if notices != set(NOTICES):
        raise ValueError(f"Third-party notice mismatch {sorted(notices ^ set(NOTICES))}")
    for path in [ROOT / "LICENSE", ROOT / "THIRD_PARTY_NOTICES.md", *(ROOT / "third-party" / n for n in NOTICES)]:
        if path.is_symlink() or not path.is_file() or not path.stat().st_size:
            raise ValueError(f"Invalid license or notice {path}")
        entries[path.relative_to(ROOT).as_posix()] = path
    return version, entries


def omit_empty_skiko_jar(entries, temp):
    # Compose extracts libskiko and leaves a timestamped, manifest-only JAR
    # whose changing filename also changes the launcher classpath.
    stub = skiko_stub()
    with zipfile.ZipFile(stub) as jar:
        if sorted(jar.namelist()) != ["META-INF/", "META-INF/MANIFEST.MF"] or \
                jar.read("META-INF/MANIFEST.MF").strip() != b"Manifest-Version: 1.0":
            raise ValueError("Unexpected Skiko runtime contents")
    cfg = "lib/app/desktopApp.cfg"
    lines = entries[cfg].read_text().splitlines(keepends=True)
    lines.remove(f"app.classpath=$APPDIR/{stub.name}\n")
    del entries[f"lib/app/{stub.name}"]
    entries[cfg] = Path(temp) / "desktopApp.cfg"
    entries[cfg].write_text("".join(lines))


def main():
    source_text = source_info()
    version, entries = inventory()
    base = f"INFINILECT-{version}-linux-x86_64"
    output = BUILD / "distributions"
    output.mkdir(exist_ok=True)
    target = output / (base + ".tar.gz")
    with tempfile.TemporaryDirectory(dir=output) as temp:
        omit_empty_skiko_jar(entries, temp)
        entries["SOURCE"] = Path(temp) / "SOURCE"
        entries["SOURCE"].write_text(source_text)
        archive = Path(temp) / target.name
        with archive.open("wb") as raw, gzip.GzipFile(filename="", mode="wb", fileobj=raw,
                                                     compresslevel=6, mtime=0) as stream, \
                tarfile.open(fileobj=stream, mode="w|", format=tarfile.GNU_FORMAT, dereference=True) as tar:
            entries["lib/app/resources"] = APP / "resources"
            for name, path in sorted(entries.items()):
                info = tar.gettarinfo(str(path), arcname=f"{base}/{name}")
                info.uid = info.gid = info.mtime = 0
                info.uname = info.gname = ""
                info.mode = 0o755 if info.isdir() or info.mode & 0o111 else 0o644
                if info.isdir():
                    tar.addfile(info)
                else:
                    with path.open("rb") as source:
                        tar.addfile(info, source)
        archive.replace(target)
    checksum = f"{digest(target)}  {target.name}\n"
    target.with_suffix(".gz.sha256").write_text(checksum)
    print(checksum, end="")


if __name__ == "__main__":
    try:
        main()
    except (ValueError, OSError, subprocess.CalledProcessError, zipfile.BadZipFile, KeyError) as error:
        raise SystemExit(f"Cannot package Linux image: {error}") from None
