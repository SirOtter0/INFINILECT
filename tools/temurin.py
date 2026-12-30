# SPDX-License-Identifier: GPL-3.0-or-later
"""Provision an empty directory or recheck JAVA_HOME against the official archive."""
import argparse
import os
from pathlib import Path
import platform
import stat
import subprocess
import tarfile
import zipfile

from distribution import compare_names, digest, digest_stream

BUILD = "21.0.13.1+2"
JDK_SOURCE = "8799347eca78943c35c07c3b1842df37f0467f11"
BUILD_SOURCE = "8d9fd6fa96e5066571a13823b07c2934e5958d8b"
BASE = "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.13.1%2B2/"
ARCHIVES = {
    "Linux": ("OpenJDK21U-jdk_x64_linux_hotspot_21.0.13.1_2.tar.gz",
              "bb8a93f9ae6e7a693b2b721e85dbeff26ae1a77447985a8d7afcdd9c7cf6222e"),
    "Windows": ("OpenJDK21U-jdk_x64_windows_hotspot_21.0.13.1_2.zip",
                "bbebea1469996b276683c9299c227b294f85c847039c82633218186a4ad4fbf2"),
}


def official(path, system):
    filename, expected = ARCHIVES[system]
    if path.name != filename or path.is_symlink() or digest(path) != expected:
        raise ValueError(f"Expected official {filename} SHA-256 {expected}")
    print(f"Temurin {filename} SHA-256 {expected}", flush=True)


def check_tree(home, reference):
    """Match types, exact link targets, executable bits and every file byte."""
    if home.is_symlink() or not home.is_dir() or home.resolve() != home.absolute():
        raise ValueError("Invalid JDK root")
    pending = [home]
    found = set()
    while pending:
        for path in pending.pop().iterdir():
            name = path.relative_to(home).as_posix()
            info = path.lstat()
            if getattr(info, "st_file_attributes", 0) & stat.FILE_ATTRIBUTE_REPARSE_POINT:
                raise ValueError(f"Unexpected JDK reparse point {name}")
            if stat.S_ISLNK(info.st_mode):
                value = ("link", os.readlink(path))
            elif stat.S_ISDIR(info.st_mode):
                value = ("dir",)
                pending.append(path)
            elif stat.S_ISREG(info.st_mode):
                value = ("file", digest(path), bool(info.st_mode & 0o111) if os.name != "nt" else False)
            else:
                raise ValueError(f"Unexpected JDK file type {name}")
            if reference.get(name) != value:
                raise ValueError(f"Unexpected JDK entry {name}")
            found.add(name)
    compare_names("Installed JDK", found, reference)


def verify(home, archive, system=None):
    system = system or platform.system()
    official(archive, system)
    prefix = f"jdk-{BUILD}/"
    reference = {}
    if system == "Windows":
        with zipfile.ZipFile(archive) as source:
            for item in source.infolist():
                name = item.filename.removeprefix(prefix).rstrip("/")
                if name:
                    with source.open(item) as stream:
                        reference[name] = ("dir",) if item.is_dir() else ("file", digest_stream(stream), False)
    else:
        with tarfile.open(archive, "r|gz", bufsize=1024 * 1024) as source:
            for item in source:
                name = item.name.removeprefix(prefix)
                if item.name == prefix.rstrip("/"):
                    continue
                if item.isfile():
                    with source.extractfile(item) as stream:
                        reference[name] = ("file", digest_stream(stream), bool(item.mode & 0o111))
                elif item.issym():
                    reference[name] = ("link", item.linkname)
                elif item.isdir():
                    reference[name] = ("dir",)
                else:
                    raise ValueError(f"Unsupported Temurin entry {item.name}")
    check_tree(home, reference)
    release = (home / "release").read_text(encoding="utf-8").splitlines()
    expected = {'IMPLEMENTOR="Eclipse Adoptium"', f'IMPLEMENTOR_VERSION="Temurin-{BUILD}"',
                'OS_ARCH="x86_64"', f'OS_NAME="{system}"', 'IMAGE_TYPE="JDK"', 'JVM_VARIANT="Hotspot"',
                f'SOURCE=".:git:{JDK_SOURCE[:12]}"', f'BUILD_SOURCE="git:{BUILD_SOURCE}"'}
    if not expected.issubset(release):
        raise ValueError("Wrong Temurin identity or source revision")
    print(f"Verified {len(reference)} JDK entries against the pinned archive", flush=True)


def verify_environment():
    for key in ("JAVA_HOME", "TEMURIN_ARCHIVE"):
        if not os.environ.get(key):
            raise ValueError(f"Set {key} as described in docs/releases/BUILD.md")
    verify(Path(os.environ["JAVA_HOME"]), Path(os.environ["TEMURIN_ARCHIVE"]))


def provision(directory):
    system = platform.system()
    if system not in ARCHIVES or platform.machine().lower() not in ("amd64", "x86_64"):
        raise ValueError("Use Linux x86_64 or Windows x64")
    directory.mkdir()
    archive = directory / ARCHIVES[system][0]
    subprocess.run(["curl", "--fail", "--location", "--retry", "3", "--output", archive,
                    BASE + archive.name], check=True)
    official(archive, system)
    # Only extract exact, pinned bytes into a newly created directory.
    if system == "Windows":
        with zipfile.ZipFile(archive) as source:
            source.extractall(directory)
    else:
        with tarfile.open(archive, "r:gz") as source:
            source.extractall(directory, filter="data")
    home = directory / f"jdk-{BUILD}"
    verify(home, archive)
    print(f"JAVA_HOME={home}\nTEMURIN_ARCHIVE={archive}")
    if os.environ.get("GITHUB_ACTIONS") == "true":
        with open(os.environ["GITHUB_ENV"], "a", encoding="utf-8") as env:
            print(f"JAVA_HOME={home}\nTEMURIN_ARCHIVE={archive}", file=env)
        with open(os.environ["GITHUB_PATH"], "a", encoding="utf-8") as paths:
            print(home / "bin", file=paths)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--install", type=Path, help="new directory outside the source checkout")
    args = parser.parse_args()
    if args.install:
        provision(args.install.absolute())
    else:
        verify_environment()
