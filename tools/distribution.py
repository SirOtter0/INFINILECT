# SPDX-License-Identifier: GPL-3.0-or-later
"""Offline review data shared by the Desktop and Android release checks."""
from dataclasses import dataclass
import hashlib
import os
from pathlib import Path
import re
import subprocess
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
REPO = "https://github.com/SirOtter0/INFINILECT"
VERSION = "0.2.0-SNAPSHOT"
# Windows executables and jpackage take numbers only. File names keep the suffix.
LAUNCHER_VERSION = VERSION.partition("-")[0]
CODE = 10
RESOURCES = "composeResources/org.infinilect.app.generated.resources/"
FONTS = {
    RESOURCES + "font/ibarra_real_nova.ttf": "c627ab48daf6544099014b4c5c7faa4e3b993ef5ec77709c89dd37efd4107ddd",
    RESOURCES + "font/sofia_sans_condensed_extrabold.ttf": "68688b538caf5a6453d2eeeafd10eac92be9d9a15c6349da778309a92036c2f1",
}
STRINGS = {RESOURCES + f"{locale}/{name}.commonMain.cvr"
           for locale in ("values", "values-es", "values-ca") for name in ("strings", "plurals")}
ANDROID_LICENSES = Path("androidApp/src/main/assets/licenses")


def prepared_string(root, name):
    resources = root / "app/build/generated/compose/resourceGenerator/preparedResources/commonMain/composeResources"
    return resources / name.removeprefix(RESOURCES)


def digest_stream(stream):
    result = hashlib.sha256()
    while chunk := stream.read(1024 * 1024):
        result.update(chunk)
    return result.hexdigest()


def digest(path):
    with path.open("rb") as stream:
        return digest_stream(stream)


def commit(root):
    if subprocess.check_output(["git", "status", "--porcelain", "--untracked-files=normal"], cwd=root):
        raise ValueError("Packaging requires a clean checkout without tracked changes or untracked non-ignored files")
    revision = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=root, text=True).strip()
    if not re.fullmatch("[0-9a-f]{40}", revision):
        raise ValueError("Invalid source revision")
    if revision != os.environ.get("INFINILECT_REVISION"):
        raise ValueError("HEAD differs from the authorized INFINILECT_REVISION")
    flags = subprocess.check_output(["git", "ls-files", "-v", "-z"], cwd=root)
    if any(not entry.startswith(b"H ") for entry in flags.split(b"\0") if entry):
        raise ValueError("Unexpected index flags, including skip-worktree or assume-unchanged")
    # Include ignored files. Allow only top-level generated directories, never
    # a directory named build inside a source set, resource tree or tooling.
    outputs = {".gradle/", ".kotlin/", "build/", "core/build/", "app/build/",
               "desktopApp/build/", "androidApp/build/"}
    others = subprocess.check_output(["git", "ls-files", "-o", "--directory", "-z"], cwd=root)
    for name in others.decode("utf-8").split("\0"):
        if name and name not in outputs:
            raise ValueError(f"Unexpected ignored or untracked input {name}")
    return revision


def reviewed_hashes(path):
    result = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        sha, name = line.split("  ", 1)
        if name in result or not re.fullmatch("[a-f0-9]{64}", sha):
            raise ValueError(f"Invalid digest or duplicate entry {name}")
        result[name] = sha
    if not result:
        raise ValueError(f"Empty review {path}")
    return result


def compare_names(context, actual, expected):
    actual, expected = set(actual), set(expected)
    if actual != expected:
        raise ValueError(f"{context} inventory mismatch. Missing {sorted(expected - actual)}. "
                         f"Unexpected {sorted(actual - expected)}")


def table(path, heading):
    lines = path.read_text(encoding="utf-8").splitlines()
    if not lines or lines[0].split("\t") != heading.split():
        raise ValueError(f"Bad review table header in {path}")
    for line in lines[1:]:
        fields = line.split("\t")
        if len(fields) != len(heading.split()) or not all(fields):
            raise ValueError(f"Bad review row in {path}: {line}")
        yield fields


@dataclass(frozen=True)
class Artifact:
    component: str
    filename: str
    sha256: str
    terms: str

    @property
    def key(self):
        return self.component.split(":")[0], self.filename


def reviewed_artifacts(root, platform):
    """Match the review to exact coordinates, filename and Gradle hashes.

    A test dependency or an unrelated artifact with the same basename is
    never sufficient. Foxlet is a local AAR with its own Gradle checksum.
    """
    android = platform == "android"
    name, column = ("android", "input") if android else ("desktop", "scope")
    scopes = {"classes", "no-classes"} if android else {"desktop", "linux", "windows"}
    metadata = ET.parse(root / "gradle/verification-metadata.xml")
    approved = {}
    for component in metadata.iterfind(".//{*}component"):
        coordinate = ":".join(component.attrib[key] for key in ("group", "name", "version"))
        for artifact in component.findall("{*}artifact"):
            key = coordinate, artifact.attrib["name"]
            approved[key] = {node.attrib["value"] for node in artifact.findall("{*}sha256")}

    result = {}
    path = root / f"packaging/{name}-runtime.tsv"
    for scope, module, filename, checksum, terms in table(path, column + " component artifact sha256 terms"):
        if scope not in scopes or not re.fullmatch("[0-9a-f]{64}", checksum):
            raise ValueError(f"Invalid review for {module}")
        if scope in {"windows", "linux"} and scope != platform:
            continue
        row = Artifact(module, filename, checksum, terms)
        if row.key in result:
            raise ValueError(f"Duplicate reviewed input {module} {filename}")
        if not (android and module == filename == "foxlet-v0.5.0.aar"):
            if approved.get((module, filename)) != {checksum}:
                raise ValueError(f"Review Gradle verification metadata for {module} {filename}")
        result[row.key] = row
    if not result:
        raise ValueError(f"No reviewed dependencies for {platform}")
    return result


def notices(root, platform):
    """All upstream copies must be classified. Ship only this target's set."""
    reviewed = {}
    selected = {}
    scopes = {"all", "desktop", "linux", "windows", "android", "embedded", "reference"}
    for scope, name, sha in table(root / "packaging/notices.tsv", "scope path sha256"):
        if name in reviewed or scope not in scopes or not re.fullmatch("[0-9a-f]{64}", sha):
            raise ValueError(f"Invalid or duplicate notice review {name}")
        reviewed[name] = sha
        if scope in {"all", platform} or (platform in {"linux", "windows"} and scope == "desktop"):
            selected[name] = root / name
    actual = {"LICENSE"}
    for directory in ("third-party", ANDROID_LICENSES):
        folder = root / directory
        if folder.is_symlink() or not folder.is_dir():
            raise ValueError(f"Invalid notices directory {folder}")
        actual.update(path.relative_to(root).as_posix() for path in folder.iterdir())
    actual.update(p.relative_to(root).as_posix() for p in (root / "packaging").glob("*.md"))
    compare_names("Third-party notice", actual, reviewed)
    for name, sha in reviewed.items():
        path = root / name
        if path.is_symlink() or not path.is_file() or not path.stat().st_size or digest(path) != sha:
            raise ValueError(f"Missing or modified license or notice {name}")
    if platform in {"linux", "windows"}:
        # Keep every relative license link in the shipped index resolvable.
        texts = (selected[f"packaging/{part}.md"].read_text(encoding="utf-8") for part in ("desktop", platform))
        links = re.findall(r"\]\((third-party/[^)]+)\)", "\n".join(texts))
        compare_names(platform + " notice links", links, (p for p in selected if p.startswith("third-party/")))
    return selected


def write_inventory(path, checksums):
    text = "".join(f"{sha}  {name}\n" for name, sha in sorted(checksums.items()))
    path.write_bytes(text.encode("utf-8"))
