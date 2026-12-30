# SPDX-License-Identifier: GPL-3.0-or-later
"""Read-only acceptance check for a future owner-signed APK. Never signs."""
import argparse
import os
from pathlib import Path
import subprocess
import zipfile

from check_android import check_container, check_sdk
from distribution import digest, digest_stream

CERTIFICATE = "302ffb1d4d248f0701cdfe866527506452db90c3df1369034810c36045a95655"


# Build Tools 37.0.0, --verbose --print-certs, checked against the public
# code-2 APK. Match the entire report so an unfamiliar signer cannot be
# discarded. Legacy digest lines are output metadata, never identity inputs.
V2_WARNING = ("WARNING: APK Signature Scheme v2 signer #1: APK Signature Scheme v2 signer: "
              "0 references unknown APK signature scheme ID: 3")
IDENTITY = (
    "certificate DN: CN=INFINILECT",
    f"certificate SHA-256 digest: {CERTIFICATE}",
    "certificate SHA-1 digest: 837d7f3785673f59240b8cade0f4aa4de3d74844",
    "certificate MD5 digest: b804d430a506e318c45dd8a90494b09e",
    "key algorithm: RSA",
    "key size (bits): 4096",
    "public key SHA-256 digest: 53970bcf3f06f3314efa877ce847104212b8dd312866a19938091f086177ec7a",
    "public key SHA-1 digest: a8bc4f2117a7a38206d4a275b49b82b0e8fa8df8",
    "public key MD5 digest: 0451293e597dc6b39bfcd065ba110e97",
)


def verify_report(report, *, v2_only=False):
    scheme = "V2 Signer:" if v2_only else "V3.0 Signer:"
    header = [
        "Verifies",
        "Verified using v1 scheme (JAR signing): false",
        "Verified using v2 scheme (APK Signature Scheme v2): true",
        "Verified using v3 scheme (APK Signature Scheme v3): " + ("false" if v2_only else "true"),
        "Verified using v3.1 scheme (APK Signature Scheme v3.1): false",
        "Verified using v3.2 scheme (APK Signature Scheme v3.2): false",
        "Verified using v4 scheme (APK Signature Scheme v4): false",
        "Verified for SourceStamp: false",
        "Number of signers: 1",
    ]
    lines = report.splitlines()
    # API 26-27 cannot interpret the reference to v3. Only this bounded
    # probe may report that warning, after the unrestricted check succeeded.
    if v2_only and lines[-1:] == [V2_WARNING]:
        lines.pop()
    for prefix in (scheme, "Signer #1"):
        if lines == header + [f"{prefix} {field}" for field in IDENTITY]:
            return
    raise ValueError(f"Expected only the approved {scheme} in the Build Tools 37 report")


def verify_signers(java, jar, signed):
    # The full report prints only the newest applicable signer. Also ask
    # Android's verifier for the identity seen by pre-P devices (minSdk 26).
    command = [java, "-jar", jar, "verify", "--verbose", "--print-certs"]
    for options in ([], ["--min-sdk-version", "26", "--max-sdk-version", "27"]):
        report = subprocess.check_output([*command, *options, signed], text=True, stderr=subprocess.STDOUT)
        verify_report(report, v2_only=bool(options))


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
    verify_signers(java, sdk / "lib/apksigner.jar", signed)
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
