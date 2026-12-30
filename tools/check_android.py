# SPDX-License-Identifier: GPL-3.0-or-later
"""Check the unsigned release APK against the reviewed payload and SDK tools."""
import argparse
import hashlib
import os
from pathlib import Path
import re
import shutil
import stat
import struct
import subprocess
import zipfile

from distribution import (CODE, FONTS, REPO, ROOT, STRINGS, VERSION, commit, compare_names,
                          digest, digest_stream, notices, prepared_string, reviewed_artifacts, reviewed_hashes, write_inventory)

BUILD = ROOT / "androidApp/build"
DEFAULT_APK = BUILD / "outputs/apk/release/androidApp-release-unsigned.apk"


def elf_loads(data):
    """Report each PT_LOAD. ZIP alignment alone cannot test the ELF segments."""
    if data[:4] != b"\x7fELF" or data[4:6] not in (b"\x01\x01", b"\x02\x01"):
        raise ValueError("Expected little-endian ELF")
    wide = data[4] == 2
    offset = struct.unpack_from("<Q" if wide else "<I", data, 32 if wide else 28)[0]
    size, count = struct.unpack_from("<HH", data, 54 if wide else 42)
    layout = struct.Struct("<II6Q" if wide else "<8I")
    if size != layout.size or offset + size * count > len(data):
        raise ValueError("Invalid ELF program header table")
    loads = []
    for i in range(count):
        fields = layout.unpack_from(data, offset + i * size)
        if fields[0] == 1:
            file_offset, address = fields[2:4] if wide else fields[1:3]
            align = fields[-1]
            if align < 16384 or align & (align - 1) or (file_offset - address) % align:
                raise ValueError(f"Unaligned PT_LOAD {i}")
            loads.append(align)
    if not loads:
        raise ValueError("Missing PT_LOAD")
    return loads


def expected_payload(revision):
    reviewed_artifacts(ROOT, "android")
    expected = reviewed_hashes(ROOT / "packaging/android-payload.sha256")
    expected.update({"assets/" + name: sha for name, sha in FONTS.items()})
    for path in list(notices(ROOT, "android").values()) + [ROOT / "packaging/android-runtime.tsv"]:
        expected["assets/licenses/" + path.name] = digest(path)
    expected["assets/licenses/SOURCE"] = hashlib.sha256(f"{REPO}/tree/{revision}\n".encode()).hexdigest()
    for name in STRINGS:
        expected["assets/" + name] = digest(prepared_string(ROOT, name))
    # Also compare the generated payload with the outputs of
    # the preceding AGP tasks, before packaging. Revisit paths on AGP upgrades.
    intermediates = BUILD / "intermediates"
    dex = intermediates / "dex/release/mergeDexRelease"
    for name in ("classes.dex", "classes2.dex", "classes3.dex"):
        expected[name] = digest(dex / name)
    for folder, name in (("binary_art_profile", "baseline.prof"), ("binary_art_profile_metadata", "baseline.profm")):
        expected["assets/dexopt/" + name] = digest(intermediates / folder / "release/compileReleaseArtProfile" / name)
    resources = intermediates / "optimized_processed_res/release/optimizeReleaseResources/resources-release-optimize.ap_"
    with zipfile.ZipFile(resources) as archive:
        for name in ("AndroidManifest.xml", "resources.arsc"):
            expected[name] = hashlib.sha256(archive.read(name)).hexdigest()
    reviewed = reviewed_hashes(ROOT / "packaging/android-generated.sha256")
    generated = {"classes.dex", "classes2.dex", "classes3.dex", "AndroidManifest.xml", "resources.arsc",
                 "assets/dexopt/baseline.prof", "assets/dexopt/baseline.profm", *("assets/" + n for n in STRINGS)}
    compare_names("Generated Android content", generated, reviewed)
    for name in generated:
        if expected[name] != reviewed[name]:
            raise ValueError(f"Generated Android output differs from approved content {name}")
    vcs = intermediates / "version_control_info_file/release/extractReleaseVersionControlInfo/version-control-info.textproto"
    if vcs.read_text(encoding="utf-8").splitlines() != [
        "repositories {", "  system: GIT", '  local_root_path: "$PROJECT_DIR"', f'  revision: "{revision}"', "}"
    ]:
        raise ValueError("Unexpected repository, path or revision in Android version control metadata")
    expected["META-INF/version-control-info.textproto"] = digest(vcs)
    return expected


def check_container(apk, archive):
    """AGP emits a single, unsigned ZIP32 stream with zero alignment padding.

    zipfile permits prefixed executables, trailing bytes and gaps between
    entries. Reject these before staging, including an APK signing block.
    """
    with apk.open("rb") as stream:
        end = 0
        for item in sorted(archive.infolist(), key=lambda entry: entry.header_offset):
            if item.header_offset != end or item.flag_bits or item.extra or item.comment:
                raise ValueError(f"Unexpected APK container data at {item.filename}")
            stream.seek(end)
            *fields, length, padding = struct.unpack("<4s5H3I2H", stream.read(30))
            year, month, day, hour, minute, second = item.date_time
            date = ((year - 1980) << 9) | (month << 5) | day
            time = (hour << 11) | (minute << 5) | (second // 2)
            if fields != [b"PK\x03\x04", item.extract_version | (item.reserved << 8), item.flag_bits,
                          item.compress_type, time, date, item.CRC, item.compress_size, item.file_size] or (
                    stream.read(length) != item.filename.encode("ascii")):
                raise ValueError(f"APK local header differs from central directory at {item.filename}")
            if any(stream.read(padding)):
                raise ValueError(f"Unexpected APK container padding at {item.filename}")
            end = stream.tell() + item.compress_size
        stream.seek(-22, os.SEEK_END)
        footer = stream.tell()
        signature, disk, start, entries, total, size, offset, comment = struct.unpack("<4s4H2IH", stream.read(22))
        if (signature != b"PK\x05\x06" or disk or start or comment or entries != total or total != len(archive.infolist())
                or end != archive.start_dir or end != offset or offset + size != footer):
            raise ValueError("Unexpected APK container data or signature, expected unsigned AGP output")


def check_entries(apk, expected):
    checksums = {}
    with zipfile.ZipFile(apk) as archive:
        check_container(apk, archive)
        compare_names("APK", archive.namelist(), expected)
        for item in archive.infolist():
            name = item.filename
            if (name in checksums or item.is_dir() or stat.S_ISLNK(item.external_attr >> 16)
                    or name != item.orig_filename or not item.file_size):
                raise ValueError(f"Invalid or duplicate APK member {name}")
            with archive.open(item) as stream:
                checksums[name] = digest_stream(stream)
            if checksums[name] != expected[name]:
                raise ValueError(f"APK checksum mismatch {name}")
            if name.endswith(".so"):
                print(f"{name} PT_LOAD alignments {elf_loads(archive.read(item))}")
        # A stale User-Agent is otherwise easy to miss in a multi-DEX release.
        agents = {match for n in checksums if n.endswith(".dex")
                  for match in re.findall(rb"INFINILECT/([0-9]+\.[0-9]+\.[0-9]+) \(\+https://github.com/SirOtter0/INFINILECT/issues\)", archive.read(n))}
        if agents != {VERSION.encode()}:
            raise ValueError(f"Unexpected catalog User-Agent versions {agents}")
    return checksums


def check_sdk(apk):
    home = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    if not home:
        raise ValueError("Set ANDROID_HOME to the Android SDK")
    tools = Path(home) / "build-tools/37.0.0"
    exe = ".exe" if os.name == "nt" else ""
    badging = subprocess.check_output([tools / ("aapt2" + exe), "dump", "badging", apk]).decode("utf-8")
    identity = f"package: name='org.infinilect.app' versionCode='{CODE}' versionName='{VERSION}'"
    if (not badging.startswith(identity + " ") or "application-debuggable" in badging or
            "minSdkVersion:'26'" not in badging or "targetSdkVersion:'37'" not in badging or
            "android.permission.REQUEST_INSTALL_PACKAGES" in badging):
        raise ValueError("Unexpected release package, version, API, debuggability or install permission")
    print(identity)
    subprocess.run([tools / ("zipalign" + exe), "-c", "-P", "16", "4", apk], check=True)


def main(apk, stage):
    revision = commit(ROOT)
    checksums = check_entries(apk, expected_payload(revision))
    check_sdk(apk)
    checksum = digest(apk)
    if apk.resolve() != DEFAULT_APK.resolve() and digest(DEFAULT_APK) != checksum:
        raise ValueError("APK differs from this build, including generated files or ZIP metadata")
    if stage:
        output = BUILD / "distributions"
        output.mkdir(exist_ok=True)
        target = output / f"INFINILECT-{VERSION}-code{CODE}-UNSIGNED.apk"
        shutil.copyfile(apk, target)
        if digest(target) != checksum:
            raise ValueError("Staged APK differs from build")
        write_inventory(target.with_suffix(".apk.files.sha256"), checksums)
        write_inventory(target.with_suffix(".apk.sha256"), {target.name: checksum})
    print(f"Verified {len(checksums)} files. Unsigned APK SHA-256 {checksum}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path, nargs="?", default=DEFAULT_APK)
    parser.add_argument("--stage", action="store_true", help="copy verified APK and inventories to build/distributions")
    args = parser.parse_args()
    try:
        main(args.apk, args.stage)
    except (ValueError, KeyError, OSError, zipfile.BadZipFile, subprocess.CalledProcessError, struct.error) as error:
        raise SystemExit(f"Cannot verify APK: {error}") from None
