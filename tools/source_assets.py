# SPDX-License-Identifier: GPL-3.0-or-later
"""Stage co-located corresponding source files for a reviewed release."""
import argparse
from pathlib import Path
import shutil
import subprocess
import tempfile
import zipfile

from distribution import ROOT, VERSION, commit, digest, table, write_inventory
from temurin import JDK_SOURCE, BUILD_SOURCE

FOXLET = "0eff2a15032362115848a496ce1df8ed9fc68650"
OKHTTP = "a94bdf152084d11acecd44dcd09ffef203f4f0aa"


def materialize(cache, key, url, expected, target):
    if cache:
        shutil.copyfile(cache / key, target)
    else:
        subprocess.run(["curl", "--fail", "--location", "--retry", "3", "--output", target, url], check=True)
    if digest(target) != expected:
        raise ValueError(f"Unreviewed source bytes for {key}. Stop and review upstream changes.")


def add(archive, name, data):
    item = zipfile.ZipInfo(name)
    item.create_system = 3
    item.external_attr = 0o100644 << 16
    archive.writestr(item, data, compress_type=zipfile.ZIP_DEFLATED)


def stage(out, cache=None):
    revision = commit(ROOT)
    if out.resolve().is_relative_to(ROOT):
        raise ValueError("Choose a new sibling directory for source assets")
    out.mkdir()
    application = f"INFINILECT-{VERSION}-{revision}.tar.gz"
    subprocess.run(["git", "archive", "--format=tar.gz", f"--prefix=INFINILECT-{revision}/",
                    "-o", out.absolute() / application, revision], cwd=ROOT, check=True)
    pins = ROOT / "packaging/source-inputs.tsv"
    with tempfile.TemporaryDirectory() as work, zipfile.ZipFile(out / "source-details.zip", "x") as archive:
        add(archive, "source-inputs.tsv", pins.read_bytes())
        add(archive, "application.commit", subprocess.check_output(["git", "cat-file", "commit", revision], cwd=ROOT))
        add(archive, "application.tree", subprocess.check_output(["git", "ls-tree", "-r", revision], cwd=ROOT))
        for key, name, sha, url in table(pins, "input name sha256 url"):
            if key == "asset":
                materialize(cache, name, url, sha, out / name)
            else:
                target = Path(work) / key
                materialize(cache, key, url, sha, target)
                add(archive, name, target.read_bytes())
    (out / "SOURCES.md").write_bytes(f"""# Corresponding source for INFINILECT {VERSION}

Keep these assets beside the binaries. Check SHA256SUMS-sources.txt against a trusted copy.
Extract each archive separately and retain its licenses. Inputs and original URLs are in
source-details.zip and in packaging/source-inputs.tsv in the application archive.

* All platforms use {application}. Revision {revision}. The project archive contains
  the Gradle wrapper, build logic, verification data, packaging tools and notices.
  Start with docs/releases/BUILD.md. application.commit and application.tree preserve
  the exact Git revision metadata. A plain unpacked tree lacks Git provenance.
* Both Desktop ports share OpenJDK21U-jdk-sources_21.0.13.1_2.tar.gz
  (Adoptium jdk21u {JDK_SOURCE}, including its changes) and
  temurin-build-8d9fd6fa96e5.tar.gz ({BUILD_SOURCE}). The two vendor SBOMs in
  source-details.zip record build tools, configuration and build commands.
  The JDK sources include the Java Public Suffix List and its generator.
  INFINILECT applies no Java source patches. See tools/package_desktop.py for
  the jlink modules, jpackage checks and the Windows exclusions.
* Android uses foxlet-translate-0eff2a150323.tar.gz (Foxlet {FOXLET}) including
  its modified MPL sources, native engine and build scripts. Keep the upstream
  notice and license files. source-details.zip also contains OkHttp's distinct MPL
  Public Suffix List, generator and terms from OkHttp 5.5.0 ({OKHTTP}).
* Keep source-details.zip and this index with either platform. Runtime components,
  terms and upstream revisions are documented in THIRD_PARTY_NOTICES.md in the project.
  No book content, downloaded translation models or signing credentials are required.
""".encode())
    if commit(ROOT) != revision:
        raise ValueError("Checkout changed while preparing source assets")
    write_inventory(out / "SHA256SUMS-sources.txt", {p.name: digest(p) for p in out.iterdir()})
    print("Source assets for", revision, "in", out)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("out", type=Path)
    parser.add_argument("--cache", type=Path, help="directory with the pinned inputs, using input keys or asset names")
    args = parser.parse_args()
    stage(args.out, args.cache)
