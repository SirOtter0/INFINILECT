# SPDX-License-Identifier: GPL-3.0-or-later
"""Exercise the published v0.1.0 storage code, then the verified candidate JARs."""
import argparse
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import zipfile

from distribution import ROOT, VERSION, digest
from package_desktop import APP, SYSTEM, java_home

PREVIOUS = "7b9702abd382cb63dcaa793dbb0b34a239d733c17f7a99e1544daeb318e52d0c"
PROBE = "org.infinilect.app.ProfileUpgradeProbe"
TESTS = ROOT / "app/build/classes/kotlin/desktop/test"


def old_jars(archive, target):
    if digest(archive) != PREVIOUS:
        raise ValueError(f"Expected published Windows v0.1.0 ZIP with SHA-256 {PREVIOUS}")
    target.mkdir()
    with zipfile.ZipFile(archive) as source:
        for name in source.namelist():
            if re.fullmatch(r"desktopApp/app/[\w.-]+\.jar", name):
                with source.open(name) as jar, (target / Path(name).name).open("xb") as out:
                    shutil.copyfileobj(jar, out)


def run(phase, version, jars, sandbox):
    home = sandbox / "home"
    home.mkdir(exist_ok=True)
    data = sandbox / "data"
    env = dict(os.environ, XDG_DATA_HOME=str(data), LOCALAPPDATA=str(data), HOME=str(home), APPDATA=str(home))
    java = java_home() / ("bin/java.exe" if SYSTEM == "windows" else "bin/java")
    # Keep Gradle's main classes and test dependencies off both classpaths.
    command = [java, "-Djava.awt.headless=true", f"-Duser.home={home}", "-cp",
               os.pathsep.join([str(TESTS), str(jars / "*")]), PROBE, phase, version, str(sandbox)]
    result = subprocess.run(command, cwd=sandbox, env=env, stdout=subprocess.PIPE, timeout=120)
    output = result.stdout.decode("utf-8", "replace")
    print(output, end="")
    result.check_returncode()
    retained = [line for line in output.splitlines() if line.startswith("retained ")]
    if len(retained) != 4:
        raise ValueError(f"Incomplete offline inventory during {phase}")
    return retained


def main(previous):
    # The candidate image has just been validated against the portable archive.
    # Only use temporary profiles. A rollback is tested on a separate backup.
    with tempfile.TemporaryDirectory(prefix="infinilect-upgrade-") as directory:
        root = Path(directory).resolve()
        old = root / "old"
        old_jars(previous, old)
        live, restore = root / "live", root / "restored"
        live.mkdir()
        original = run("seed", "0.1.0", old, live)
        shutil.copytree(live / "data", restore / "data")
        for phase in ("upgrade", "reopen"):
            if run(phase, VERSION, APP, live) != original:
                raise ValueError(f"Offline payloads changed during {phase}")
        if run("restore", "0.1.0", old, restore) != original:
            raise ValueError("Restored v0.1.0 backup differs")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("previous", type=Path, help="published INFINILECT-0.1.0-windows-x64.zip")
    main(parser.parse_args().previous)
