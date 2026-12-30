# SPDX-License-Identifier: GPL-3.0-or-later
"""Read-only acceptance check for a future owner-signed APK. Never signs."""
import argparse
import os
from pathlib import Path
import re
import subprocess
import zipfile

from check_android import check_container, check_sdk
from distribution import digest, digest_stream

CERTIFICATE = "302ffb1d4d248f0701cdfe866527506452db90c3df1369034810c36045a95655"


def verify_report(report):
    schemes = re.findall(r"^Verified using v([23]) scheme .*: true$", report, re.M)
    signers = re.findall(r"^Number of signers: (\d+)$", report, re.M)
    fingerprints = re.findall(r"^(?:V3\.0 Signer:|Signer #\d+) certificate SHA-256 digest: ([0-9a-f]{64})$", report, re.M)
    if sorted(schemes) != ["2", "3"] or signers != ["1"] or set(fingerprints) != {CERTIFICATE}:
        raise ValueError("Expected v2 and v3 with the sole approved INFINILECT signer")


def payload(path, unsigned):
    entries = {}
    with zipfile.ZipFile(path) as z:
        if unsigned:
            check_container(path, z)
        for item in z.infolist():
            if item.filename in entries or item.orig_filename != item.filename:
                raise ValueError("Duplicate or invalid APK member")
            with z.open(item) as data:
                entries[item.filename] = (item.compress_type, item.file_size, digest_stream(data))
    return entries


def verify(unsigned, signed, approved):
    if digest(unsigned) != approved or unsigned.samefile(signed):
        raise ValueError("Supply the approved unsigned APK and its independently recorded SHA-256")
    sdk = Path(os.environ["ANDROID_HOME"]) / "build-tools/37.0.0"
    java = Path(os.environ["JAVA_HOME"]) / ("bin/java.exe" if os.name == "nt" else "bin/java")
    report = subprocess.check_output([java, "-jar", sdk / "lib/apksigner.jar", "verify", "--verbose",
                                      "--print-certs", signed], text=True)
    verify_report(report)
    check_sdk(unsigned)
    check_sdk(signed)
    if payload(unsigned, True) != payload(signed, False):
        raise ValueError("Signed APK payload differs from the approved unsigned APK")
    print("Approved signer and identical APK payload. Signed SHA-256", digest(signed))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("unsigned", type=Path)
    parser.add_argument("signed", type=Path)
    parser.add_argument("approved_sha256")
    args = parser.parse_args()
    verify(args.unsigned, args.signed, args.approved_sha256)
