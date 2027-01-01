# SPDX-License-Identifier: GPL-3.0-or-later
"""Review first-party compiler outputs before staging either distribution."""
import argparse
import hashlib
import zipfile

from distribution import ROOT, STRINGS, VERSION, commit, digest, prepared_string, reviewed_hashes, write_inventory

ANDROID = "android-generated.sha256"
DESKTOP = "desktop-project.sha256"


def jars(root, version):
    return {f"{name}-{version}.jar": (module, root / module / "build/libs" / f"{name}-{version}.jar")
            for module, name in (("app", "app-desktop"), ("core", "core-jvm"), ("desktopApp", "desktopApp"))}


def dex(release):
    """Every DEX file compiled for the release, under its APK name.

    The set is discovered, never listed here: an application that grows gains
    entries. Anything outside their numbering stops the review instead of
    being left out of it.
    """
    files = {path.relative_to(release).as_posix(): path for path in release.rglob("*")
             if path.is_symlink() or not path.is_dir()}
    names = ["classes.dex", *(f"classes{n}.dex" for n in range(2, len(files) + 1))]
    if files.keys() != {"mergeDexRelease/" + name for name in names}:
        raise ValueError(f"Unexpected DEX outputs in {release}: {sorted(files) or 'none'}")
    for path in files.values():
        if path.is_symlink() or not path.is_file() or not path.stat().st_size:
            raise ValueError(f"Invalid DEX output {path}")
    return {path.name: digest(path) for path in files.values()}


def android(root):
    expected = {}
    for name in STRINGS:
        expected["assets/" + name] = digest(prepared_string(root, name))
    # Also compare the generated payload with the outputs of
    # the preceding AGP tasks, before packaging. Revisit paths on AGP upgrades.
    intermediates = root / "androidApp/build" / "intermediates"
    expected.update(dex(intermediates / "dex/release"))
    for folder, name in (("binary_art_profile", "baseline.prof"), ("binary_art_profile_metadata", "baseline.profm")):
        expected["assets/dexopt/" + name] = digest(intermediates / folder / "release/compileReleaseArtProfile" / name)
    resources = intermediates / "optimized_processed_res/release/optimizeReleaseResources/resources-release-optimize.ap_"
    with zipfile.ZipFile(resources) as archive:
        for name in ("AndroidManifest.xml", "resources.arsc"):
            expected[name] = hashlib.sha256(archive.read(name)).hexdigest()
    return expected


def differences(root, outputs):
    changes = []
    for filename, actual in outputs.items():
        path = root / "packaging" / filename
        approved = reviewed_hashes(path)
        for name in sorted(approved.keys() | actual.keys()):
            if approved.get(name) != actual.get(name):
                changes.append(f"packaging/{filename}  {name}\n"
                               f"  expected SHA-256: {approved.get(name, '<absent>')}\n"
                               f"  observed SHA-256: {actual.get(name, '<missing>')}")
    return changes


def verify(root, outputs):
    changes = differences(root, outputs)
    if changes:
        raise ValueError("Compiled output mismatch:\n" + "\n".join(changes) +
                         "\nStop. Review source and independent builds before changing pins. "
                         "See docs/releases/BUILD.md#review-compiled-outputs (--propose-references).")


def propose(root, revision, outputs):
    # Fixed sibling of the private checkout. Never write into packaging/.
    out = root.parent / "proposals"
    changes = differences(root, outputs)
    out.mkdir()
    for filename, values in outputs.items():
        write_inventory(out / filename, values)
    (out / "REVISION").write_text(revision + "\n", encoding="ascii", newline="\n")
    print("Unapproved proposals only. No packages staged.", out)
    print("\n".join(changes) or "No differences.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--propose", action="store_true")
    args = parser.parse_args()
    revision = commit(ROOT)
    outputs = {ANDROID: android(ROOT),
               DESKTOP: {name: digest(path) for name, (_, path) in jars(ROOT, VERSION).items()}}
    if args.propose:
        propose(ROOT, revision, outputs)
    else:
        verify(ROOT, outputs)
