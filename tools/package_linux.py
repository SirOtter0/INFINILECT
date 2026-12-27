# SPDX-License-Identifier: GPL-3.0-or-later
"""Archive a freshly built Linux x64 Compose app image. Run from the checkout."""
import argparse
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

EXECUTABLES = {"INFINILECT", "bin/desktopApp", "lib/libapplauncher.so",
               "lib/runtime/lib/jexec", "lib/runtime/lib/jspawnhelper"}

# Reviewed Linux runtime dependencies, including the upstream Skiko JAR.
# Gradle verifies other platforms and build tools too. Review changes here
# alongside NOTICES. Groups distinguish artifacts with identical filenames.
DEPENDENCIES = {
    ("androidx.annotation", "annotation-jvm-1.9.1.jar"),
    ("androidx.arch.core", "core-common-2.2.0.jar"),
    ("androidx.collection", "collection-jvm-1.5.0.jar"),
    ("androidx.compose.runtime", "runtime-annotation-jvm-1.12.1.jar"),
    ("androidx.compose.runtime", "runtime-desktop-1.12.1.jar"),
    ("androidx.compose.runtime", "runtime-retain-desktop-1.12.1.jar"),
    ("androidx.compose.runtime", "runtime-saveable-desktop-1.12.1.jar"),
    ("androidx.lifecycle", "lifecycle-common-jvm-2.11.0.jar"),
    ("androidx.lifecycle", "lifecycle-runtime-compose-desktop-2.11.0.jar"),
    ("androidx.lifecycle", "lifecycle-runtime-desktop-2.11.0.jar"),
    ("androidx.lifecycle", "lifecycle-viewmodel-compose-desktop-2.11.0.jar"),
    ("androidx.lifecycle", "lifecycle-viewmodel-desktop-2.11.0.jar"),
    ("androidx.lifecycle", "lifecycle-viewmodel-savedstate-desktop-2.11.0.jar"),
    ("androidx.navigationevent", "navigationevent-compose-desktop-1.1.1.jar"),
    ("androidx.navigationevent", "navigationevent-desktop-1.1.1.jar"),
    ("androidx.savedstate", "savedstate-compose-desktop-1.4.0.jar"),
    ("androidx.savedstate", "savedstate-desktop-1.4.0.jar"),
    ("app.cash.sqldelight", "jdbc-driver-2.4.0.jar"),
    ("app.cash.sqldelight", "runtime-jvm-2.4.0.jar"),
    ("app.cash.sqldelight", "sqlite-driver-2.4.0.jar"),
    ("commons-logging", "commons-logging-1.4.0.jar"),
    ("io.ktor", "ktor-client-core-jvm-3.6.0.jar"),
    ("io.ktor", "ktor-client-java-jvm-3.6.0.jar"),
    ("io.ktor", "ktor-events-jvm-3.6.0.jar"),
    ("io.ktor", "ktor-http-cio-jvm-3.6.0.jar"),
    ("io.ktor", "ktor-http-jvm-3.6.0.jar"),
    ("io.ktor", "ktor-io-jvm-3.6.0.jar"),
    ("io.ktor", "ktor-network-jvm-3.6.0.jar"),
    ("io.ktor", "ktor-serialization-jvm-3.6.0.jar"),
    ("io.ktor", "ktor-sse-jvm-3.6.0.jar"),
    ("io.ktor", "ktor-utils-jvm-3.6.0.jar"),
    ("io.ktor", "ktor-websocket-serialization-jvm-3.6.0.jar"),
    ("io.ktor", "ktor-websockets-jvm-3.6.0.jar"),
    ("org.apache.pdfbox", "fontbox-3.0.8.jar"),
    ("org.apache.pdfbox", "pdfbox-3.0.8.jar"),
    ("org.apache.pdfbox", "pdfbox-io-3.0.8.jar"),
    ("org.jetbrains", "annotations-23.0.0.jar"),
    ("org.jetbrains.androidx.lifecycle", "lifecycle-runtime-compose-desktop-2.9.6.jar"),
    ("org.jetbrains.androidx.navigationevent", "navigationevent-compose-desktop-1.1.0.jar"),
    ("org.jetbrains.androidx.savedstate", "savedstate-compose-desktop-1.3.6.jar"),
    ("org.jetbrains.compose.animation", "animation-core-desktop-1.12.1.jar"),
    ("org.jetbrains.compose.animation", "animation-desktop-1.12.1.jar"),
    ("org.jetbrains.compose.components", "library-desktop-1.12.1.jar"),
    ("org.jetbrains.compose.desktop", "desktop-jvm-1.12.1.jar"),
    ("org.jetbrains.compose.foundation", "foundation-desktop-1.12.1.jar"),
    ("org.jetbrains.compose.foundation", "foundation-layout-desktop-1.12.1.jar"),
    ("org.jetbrains.compose.material", "material-desktop-1.12.1.jar"),
    ("org.jetbrains.compose.material", "material-ripple-desktop-1.12.1.jar"),
    ("org.jetbrains.compose.runtime", "runtime-desktop-1.12.1.jar"),
    ("org.jetbrains.compose.runtime", "runtime-saveable-desktop-1.12.1.jar"),
    ("org.jetbrains.compose.ui", "ui-desktop-1.12.1.jar"),
    ("org.jetbrains.compose.ui", "ui-geometry-desktop-1.12.1.jar"),
    ("org.jetbrains.compose.ui", "ui-graphics-desktop-1.12.1.jar"),
    ("org.jetbrains.compose.ui", "ui-text-desktop-1.12.1.jar"),
    ("org.jetbrains.compose.ui", "ui-tooling-preview-desktop-1.12.1.jar"),
    ("org.jetbrains.compose.ui", "ui-unit-desktop-1.12.1.jar"),
    ("org.jetbrains.compose.ui", "ui-util-desktop-1.12.1.jar"),
    ("org.jetbrains.kotlin", "kotlin-stdlib-2.4.20.jar"),
    ("org.jetbrains.kotlinx", "atomicfu-jvm-0.28.0.jar"),
    ("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm-1.11.0.jar"),
    ("org.jetbrains.kotlinx", "kotlinx-coroutines-jdk8-1.11.0.jar"),
    ("org.jetbrains.kotlinx", "kotlinx-coroutines-slf4j-1.11.0.jar"),
    ("org.jetbrains.kotlinx", "kotlinx-coroutines-swing-1.11.0.jar"),
    ("org.jetbrains.kotlinx", "kotlinx-io-bytestring-jvm-0.9.1.jar"),
    ("org.jetbrains.kotlinx", "kotlinx-io-core-jvm-0.9.1.jar"),
    ("org.jetbrains.kotlinx", "kotlinx-serialization-core-jvm-1.11.0.jar"),
    ("org.jetbrains.kotlinx", "kotlinx-serialization-json-jvm-1.11.0.jar"),
    ("org.jetbrains.runtime", "jbr-api-1.9.0.jar"),
    ("org.jetbrains.skiko", "skiko-awt-0.150.1.jar"),
    ("org.jetbrains.skiko", "skiko-awt-runtime-linux-x64-0.150.1.jar"),
    ("org.jspecify", "jspecify-1.0.0.jar"),
    ("org.slf4j", "slf4j-api-2.0.19.jar"),
    ("org.xerial", "sqlite-jdbc-3.53.4.0.jar"),
}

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
    hashes = {key: set() for key in DEPENDENCIES}
    metadata = ET.parse(ROOT / "gradle/verification-metadata.xml")
    for component in metadata.iterfind(".//{*}component"):
        for artifact in component.findall("{*}artifact"):
            key = component.attrib["group"], artifact.attrib["name"]
            if key in hashes:
                hashes[key].update(node.attrib["value"] for node in artifact.findall("{*}sha256"))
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
        expected = [name for _, name in DEPENDENCIES if name.startswith("skiko-awt-runtime-linux-x64-")]
        raise ValueError(f"Expected one Skiko runtime stub for {expected}, found {sorted(p.name for p in stubs)}")
    return stubs[0]


def check_jars(jars, version, stub):
    # Compare project JARs with fresh Gradle outputs. This detects a changed
    # image, but cannot detect a compromised build producing both copies.
    outputs = {f"{name}-{version}.jar": ROOT / module / "build/libs" / f"{name}-{version}.jar"
               for module, name in (("app", "app-desktop"), ("core", "core-jvm"), ("desktopApp", "desktopApp"))}
    remaining = reviewed_jars()
    if jars.count(stub.name) != 1:
        raise ValueError(f"Expected one Skiko runtime stub in classpath: {stub.name}")
    seen = set()
    unexpected = []
    project = {}
    for jar in jars:
        artifact = re.sub(r"-[0-9a-f]{16,32}\.jar$", ".jar", jar)
        path = APP / jar
        if jar == stub.name:
            key = "org.jetbrains.skiko", artifact
            if key not in remaining:
                unexpected.append(jar)
            else:
                check_skiko(artifact, remaining.pop(key))
            continue
        data = path.read_bytes()
        checksum = hashlib.sha256(data).hexdigest()
        if artifact in outputs:
            output = outputs.pop(artifact)
            if not output.is_file() or checksum != digest(output):
                raise ValueError(f"Project JAR mismatch {jar}")
            project[artifact] = path
        else:
            if (artifact, checksum) in seen:
                raise ValueError(f"Unexpected duplicate dependency JAR {jar}")
            seen.add((artifact, checksum))
            matches = [key for key, hashes in remaining.items() if key[1] == artifact and checksum in hashes]
            if len(matches) == 1:
                del remaining[matches[0]]
            else:
                unexpected.append(jar)
                continue
        # Compose formats each byte without zero padding. MD5 is only for
        # reproducing the filename after the SHA-256 check above.
        suffix = "".join(f"{byte:x}" for byte in hashlib.md5(data, usedforsecurity=False).digest())
        if jar != f"{artifact.removesuffix('.jar')}-{suffix}.jar":
            raise ValueError(f"Unexpected Compose JAR name {jar}")
    problems = []
    if remaining:
        missing = sorted(f"{group}:{name}" for group, name in remaining)
        problems.append(f"Missing dependency JARs {missing}")
    if unexpected:
        problems.append(f"Unexpected or unverified JARs {sorted(unexpected)}")
    if outputs:
        problems.append(f"Missing project JARs {sorted(outputs)}")
    if problems:
        raise ValueError(". ".join(problems))
    desktop = project[f"desktopApp-{version}.jar"]
    if jars[0] != desktop.name:
        raise ValueError(f"First classpath entry in desktopApp.cfg must be {desktop.name}, found {jars[0]}")
    return desktop


def launcher_config():
    # Keep line endings intact. Temurin places the main JAR before the main class.
    cfg = (APP / "desktopApp.cfg").read_bytes().decode("utf-8")
    versions = re.findall(r"^java-options=-Djpackage\.app-version=(.*)$", cfg, re.M)
    if len(versions) != 1 or not re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+", versions[0]):
        raise ValueError("Expected one numeric jpackage app-version (x.y.z) in desktopApp.cfg")
    version = versions[0]
    jars = re.findall(r"^app\.classpath=\$APPDIR/([\w.-]+\.jar)$", cfg, re.M)
    if not jars or len(jars) != len(re.findall(r"^app\.classpath=", cfg, re.M)):
        raise ValueError("Unexpected classpath entry in desktopApp.cfg")
    expected = (
        "[Application]\n"
        f"app.classpath=$APPDIR/{jars[0]}\n"
        "app.mainclass=org.infinilect.app.MainKt\n"
        + "".join(f"app.classpath=$APPDIR/{jar}\n" for jar in jars[1:])
        + "\n[JavaOptions]\n"
        f"java-options=-Djpackage.app-version={version}\n"
        "java-options=-Dcompose.application.resources.dir=$APPDIR/resources\n"
        "java-options=-Dcompose.application.configure.swing.globals=true\n"
        "java-options=-Dskiko.library.path=$APPDIR\n"
    )
    if cfg != expected:
        raise ValueError("Unexpected launcher configuration in desktopApp.cfg")
    return version, jars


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
    version, jars = launcher_config()
    stub = skiko_stub()
    files = {f"lib/app/{jar}" for jar in jars}
    files.update(("bin/desktopApp", "lib/libapplauncher.so", "lib/desktopApp.png",
                  "lib/app/.jpackage.xml", "lib/app/desktopApp.cfg",
                  "lib/app/libskiko-linux-x64.so", "lib/app/libskiko-linux-x64.so.sha256"))
    files.update(check_jdk())
    if actual != files:
        raise ValueError(f"Image inventory mismatch. Missing {sorted(files - actual)}. "
                         f"Unexpected {sorted(actual - files)}")
    desktop = check_jars(jars, version, stub)
    icon = (ROOT / "desktopApp/src/main/resources/icons/book.png").read_bytes()
    with zipfile.ZipFile(desktop) as jar:
        if jar.read("icons/book.png") != icon or (IMAGE / "lib/desktopApp.png").read_bytes() != icon:
            raise ValueError("Unexpected application icon")
    entries = {name: IMAGE / name for name in files}
    launcher = ROOT / "tools/INFINILECT"
    if launcher.is_symlink() or not launcher.is_file():
        raise ValueError("Expected regular Linux launcher tools/INFINILECT")
    entries["INFINILECT"] = launcher
    notices = {path.name for path in (ROOT / "third-party").iterdir()}
    if notices != set(NOTICES):
        raise ValueError(f"Third-party notice mismatch {sorted(notices ^ set(NOTICES))}")
    for path in [ROOT / "LICENSE", ROOT / "THIRD_PARTY_NOTICES.md", *(ROOT / "third-party" / n for n in NOTICES)]:
        if path.is_symlink() or not path.is_file() or not path.stat().st_size:
            raise ValueError(f"Invalid license or notice {path}")
        entries[path.relative_to(ROOT).as_posix()] = path
    executable = {name for name, path in entries.items() if path.stat().st_mode & 0o111}
    if EXECUTABLES - executable:
        raise ValueError(f"Missing executable permission for {sorted(EXECUTABLES - executable)}")
    if executable - EXECUTABLES:
        raise ValueError(f"Unexpected executable permission for {sorted(executable - EXECUTABLES)}")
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


def archive_report(archive):
    # Compare PR merge builds with branch builds even though SOURCE records a
    # different commit. GNU headers frame names, modes, types and payload sizes.
    content = hashlib.sha256()
    source = None
    with tarfile.open(archive, "r:gz") as tar:
        for member in tar:
            if re.fullmatch(r"INFINILECT-[0-9]+\.[0-9]+\.[0-9]+-linux-x86_64/SOURCE", member.name):
                if source is not None or not member.isfile():
                    raise ValueError("Expected one regular SOURCE member")
                source = tar.extractfile(member).read().decode("utf-8")
                continue
            content.update(member.tobuf(tarfile.GNU_FORMAT))
            if member.isfile():
                with tar.extractfile(member) as stream:
                    while chunk := stream.read(1024 * 1024):
                        content.update(chunk)
    commit = re.match(r"INFINILECT corresponding source at commit ([0-9a-f]{40})\n", source or "")
    jdk = re.search(r"^Temurin runtime source: .*/jdk-([0-9.]+\+[0-9]+)$", source or "", re.M)
    if not commit or not jdk:
        raise ValueError("Missing or invalid SOURCE provenance")
    return (f"jdk=Temurin-{jdk[1]} commit={commit[1]} archive_sha256={digest(archive)} "
            f"content_sha256_without_SOURCE={content.hexdigest()}")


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
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--report", metavar="ARCHIVE", type=Path,
                        help="report provenance and SHA-256 values for an existing archive without rebuilding")
    args = parser.parse_args()
    try:
        if args.report:
            print(archive_report(args.report))
        else:
            main()
    except (ValueError, OSError, subprocess.CalledProcessError, zipfile.BadZipFile,
            tarfile.TarError, KeyError) as error:
        action = "inspect Linux archive" if args.report else "package Linux image"
        raise SystemExit(f"Cannot {action}: {error}") from None
