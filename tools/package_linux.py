# SPDX-License-Identifier: GPL-3.0-or-later
"""Archive a freshly built Linux x64 Compose app image. Run from the checkout."""
import gzip
import hashlib
from pathlib import Path
import platform
import re
import tarfile
import tempfile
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
    "foxlet-LICENSE.txt",
    "foxlet-NOTICE.txt",
    "foxlet-SOURCE.txt",
    "foxlet-THIRD_PARTY_NOTICES.txt",
    "hamcrest-license.txt",
    "junit-license.txt",
    "kxml2-MIT.txt",
    "mozilla-translation-models-LICENSE.txt",
    "pdfbox-LICENSE.txt",
    "pdfbox-NOTICE.txt",
    "skia-license.txt",
    "slf4j-license.txt",
    "sqlite-jdbc-Apache-2.0.txt",
    "sqlite-jdbc-BSD-2-Clause.txt",
)


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def inventory():
    if platform.system() != "Linux" or platform.machine() != "x86_64":
        raise ValueError("Build on Linux x86_64")
    cfg = (APP / "desktopApp.cfg").read_text()
    version = re.search(r"^java-options=-Djpackage\.app-version=(\d+\.\d+\.\d+)$", cfg, re.M)[1]
    jars = re.findall(r"^app.classpath=\$APPDIR/([\w.-]+\.jar)$", cfg, re.M)
    files = {f"lib/app/{jar}" for jar in jars}
    files.update(("bin/desktopApp", "lib/libapplauncher.so", "lib/desktopApp.png",
                  "lib/app/.jpackage.xml", "lib/app/desktopApp.cfg",
                  "lib/app/libskiko-linux-x64.so", "lib/app/libskiko-linux-x64.so.sha256"))
    # jpackage copies the reduced jlink runtime, dereferencing its legal links.
    runtime = BUILD / "compose/tmp/main/runtime"
    for src in runtime.rglob("*"):
        if src.is_file():
            name = "lib/runtime/" + src.relative_to(runtime).as_posix()
            if not src.resolve().is_relative_to(runtime) or digest(src) != digest(IMAGE / name):
                raise ValueError(f"Unexpected runtime file {name}")
            files.add(name)
    if "lib/runtime/legal/java.base/LICENSE" not in files:
        raise ValueError("Missing runtime license")
    native = APP / "libskiko-linux-x64.so"
    if digest(native) != Path(str(native) + ".sha256").read_text().strip():
        raise ValueError("Skiko checksum mismatch")
    icon = (ROOT / "desktopApp/src/main/resources/icons/book.png").read_bytes()
    with zipfile.ZipFile(next(APP.glob(f"desktopApp-{version}-*.jar"))) as jar:
        if jar.read("icons/book.png") != icon or (IMAGE / "lib/desktopApp.png").read_bytes() != icon:
            raise ValueError("Unexpected application icon")
    actual = set()
    for path in IMAGE.rglob("*"):
        if path.is_symlink() or not (path.is_file() or path.is_dir()):
            raise ValueError(f"Unexpected link or special file {path}")
        if path.is_file():
            actual.add(path.relative_to(IMAGE).as_posix())
    if actual != files:
        raise ValueError(f"Image inventory mismatch {sorted(actual ^ files)}")
    entries = {name: IMAGE / name for name in files}
    launcher = ROOT / "tools/INFINILECT"
    if launcher.is_symlink() or not launcher.stat().st_mode & 0o111:
        raise ValueError("Missing executable Linux launcher")
    entries["INFINILECT"] = launcher
    for path in [ROOT / "LICENSE", ROOT / "THIRD_PARTY_NOTICES.md", *(ROOT / "third-party" / n for n in NOTICES)]:
        if path.is_symlink() or not path.is_file() or not path.stat().st_size:
            raise ValueError(f"Invalid license or notice {path}")
        entries[path.relative_to(ROOT).as_posix()] = path
    return version, entries


def omit_empty_skiko_jar(entries, temp):
    # Compose extracts libskiko and leaves a timestamped, manifest-only JAR
    # whose changing filename also changes the launcher classpath.
    stub, = APP.glob("skiko-awt-runtime-linux-x64-*.jar")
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
    version, entries = inventory()
    base = f"INFINILECT-{version}-linux-x86_64"
    output = BUILD / "distributions"
    output.mkdir(exist_ok=True)
    target = output / (base + ".tar.gz")
    with tempfile.TemporaryDirectory(dir=output) as temp:
        omit_empty_skiko_jar(entries, temp)
        archive = Path(temp) / target.name
        with archive.open("wb") as raw, gzip.GzipFile(filename="", mode="wb", fileobj=raw,
                                                     compresslevel=6, mtime=0) as stream, \
                tarfile.open(fileobj=stream, mode="w|", format=tarfile.GNU_FORMAT) as tar:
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
    main()
