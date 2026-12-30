# SPDX-License-Identifier: GPL-3.0-or-later
"""Package or verify the host's freshly built Compose x64 app image."""
import argparse
import gzip
import hashlib
import io
import os
from pathlib import Path
import platform
import re
import shutil
import stat
import subprocess
import tarfile
import tempfile
import zipfile

import temurin

from distribution import (FONTS, REPO, ROOT, STRINGS, VERSION, commit, compare_names,
                          digest, digest_stream, notices, prepared_string, reviewed_artifacts, reviewed_hashes, table, write_inventory)

WINDOWS = platform.system() == "Windows"
SYSTEM = "windows" if WINDOWS else "linux"
BUILD = ROOT / "desktopApp/build"
IMAGE = BUILD / "compose/binaries/main/app/desktopApp"
APP_DIR = "app" if WINDOWS else "lib/app"
RUNTIME = "runtime" if WINDOWS else "lib/runtime"
APP = IMAGE / APP_DIR
NATIVE = "skiko-windows-x64.dll" if WINDOWS else "libskiko-linux-x64.so"
SKIKO_FILES = (NATIVE, NATIVE + ".sha256") + (("icudtl.dat",) if WINDOWS else ())
SEPARATOR = "\\" if WINDOWS else "/"
NEWLINE = "\r\n" if WINDOWS else "\n"
EXECUTABLES = {"INFINILECT", "bin/desktopApp", "lib/libapplauncher.so",
               "lib/runtime/lib/jexec", "lib/runtime/lib/jspawnhelper"}

# Review both ports on JDK changes. The Windows legal files use textual
# references to java.base where Linux jpackage materializes links.
JDK_BUILD = temurin.BUILD
JDK_SOURCE = temurin.JDK_SOURCE
BUILD_SOURCE = temurin.BUILD_SOURCE
LEGAL_HASH = {
    "linux": "1a443017d1c8b8f2888674ba500125fad69af2818787bdee1939de2c66b9f3de",
    "windows": "2461747d7f7178a10d589a2f567736162a494047d52bb29334e5a6f4bc9f8e10",
}


def java_home():
    if not os.environ.get("JAVA_HOME"):
        raise ValueError("Set JAVA_HOME to the Temurin 21 JDK used by Gradle")
    return Path(os.environ["JAVA_HOME"])


def source_info():
    revision = commit(ROOT)
    release = (java_home() / "release").read_text(encoding="utf-8").splitlines()
    expected = {f'IMPLEMENTOR_VERSION="Temurin-{JDK_BUILD}"', f'SOURCE=".:git:{JDK_SOURCE[:12]}"',
                f'BUILD_SOURCE="git:{BUILD_SOURCE}"'}
    if not expected.issubset(release):
        raise ValueError(f"Review JDK source and legal files. Expected Temurin {JDK_BUILD}")
    return (f"INFINILECT corresponding source at commit {revision}\n"
            f"git clone {REPO}.git\n"
            f"git -C INFINILECT checkout --detach {revision}\n"
            f"{REPO}/archive/{revision}.zip\n"
            "Use docs/releases/BUILD.md. Obtain the following source assets at the same download location:\n"
            f"INFINILECT-{VERSION}-{revision}.tar.gz\n"
            "OpenJDK21U-jdk-sources_21.0.13.1_2.tar.gz\n"
            "temurin-build-8d9fd6fa96e5.tar.gz\n"
            "Check SHA256SUMS-sources.txt and SOURCES.md alongside the binaries.\n"
            f"Build JDK: {' '.join(temurin.ARCHIVES[platform.system()])}\n\n"
            f"Temurin runtime source: https://github.com/adoptium/jdk21u/tree/{JDK_SOURCE}\n"
            f"Build scripts: https://github.com/adoptium/temurin-build/tree/{BUILD_SOURCE}\n"
            f"Temurin build: jdk-{JDK_BUILD}\n"
            "https://github.com/adoptium/temurin21-binaries/releases/download/"
            "jdk-21.0.13.1%2B2/OpenJDK21U-jdk-sources_21.0.13.1_2.tar.gz\n"
            "SHA-256 427e3eaec042f61c93258b5a42c86f3ddbad45a2ba95132dd4a3e3c07414bc8c\n")


def check_windows_launcher(jdk, temp, reference, version, desktop):
    # jpackage writes custom PE resources (including the icon and version).
    # Replay it independently with a minimal input, not mutable Gradle arguments.
    jars = temp / "input"
    jars.mkdir()
    shutil.copyfile(desktop, jars / desktop.name)
    subprocess.run([jdk / "bin/jpackage.exe", "--type", "app-image", "--dest", temp / "check",
                    "--name", "desktopApp", "--app-version", version, "--runtime-image", reference,
                    "--input", jars, "--main-jar", desktop.name, "--main-class", "org.infinilect.app.MainKt",
                    "--icon", ROOT / "desktopApp/icons/book.ico"], check=True)
    if digest(IMAGE / "desktopApp.exe") != digest(temp / "check/desktopApp/desktopApp.exe"):
        raise ValueError("Unexpected jpackage launcher desktopApp.exe")


def check_jdk(version, desktop):
    temurin.verify_environment()
    jdk = java_home()
    if not WINDOWS:
        with zipfile.ZipFile(jdk / "jmods/jdk.jpackage.jmod") as jmod:
            for name, resource in (("bin/desktopApp", "jpackageapplauncher"),
                                   ("lib/libapplauncher.so", "libjpackageapplauncheraux.so")):
                if (IMAGE / name).read_bytes() != jmod.read("classes/jdk/jpackage/internal/resources/" + resource):
                    raise ValueError(f"Unexpected jpackage launcher {name}")

    # Fixed options only. Never execute an argument file from the build directory.
    with tempfile.TemporaryDirectory() as temp:
        reference = Path(temp) / "runtime"
        subprocess.run([jdk / ("bin/jlink.exe" if WINDOWS else "bin/jlink"), "--add-modules",
                        "java.base,java.desktop,java.logging,jdk.crypto.ec,java.net.http,java.sql,java.xml",
                        "--strip-debug", "--no-header-files", "--no-man-pages", "--strip-native-commands",
                        "--output", reference], check=True)
        runtime = BUILD / "compose/tmp/main/runtime"
        expected = {p.relative_to(reference) for p in reference.rglob("*") if p.is_file()}
        built = {p.relative_to(runtime) for p in runtime.rglob("*") if p.is_file()}
        if Path("legal/java.base/LICENSE") not in expected:
            raise ValueError("Missing runtime license")
        compare_names("Compose runtime", built, expected)
        legal = {}
        for path in expected:
            src = runtime / path
            packaged = IMAGE / RUNTIME / path
            checksum = digest(reference / path)
            if (not src.resolve().is_relative_to(runtime.resolve()) or not packaged.is_file()
                    or digest(src) != checksum or digest(packaged) != checksum):
                raise ValueError(f"Unexpected runtime file {path}")
            if path.parts[0] == "legal":
                legal[path.as_posix()] = checksum
        manifest = "".join(f"{sha}  {name}\n" for name, sha in sorted(legal.items()))
        if hashlib.sha256(manifest.encode()).hexdigest() != LEGAL_HASH[SYSTEM]:
            raise ValueError("Review modified runtime license inventory")
        if WINDOWS:
            check_windows_launcher(jdk, Path(temp), reference, version, desktop)
        return {f"{RUNTIME}/{path.as_posix()}" for path in expected}


def check_skiko_payload(jar, app, native, files):
    # ICU data is separate on Windows, linked into the library on Linux.
    compare_names("Skiko JAR", jar.namelist(), {"META-INF/", "META-INF/MANIFEST.MF", *files})
    for name in files:
        with jar.open(name) as stream:
            if digest(app / name) != digest_stream(stream):
                raise ValueError(f"Skiko checksum mismatch {name}")
    if (app / (native + ".sha256")).read_bytes() != digest(app / native).encode():
        raise ValueError("Skiko sidecar mismatch")


def check_skiko(artifact):
    _, module, version = artifact.component.split(":")
    home = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle"))
    cache = home / "caches/modules-2/files-2.1/org.jetbrains.skiko" / module / version
    for path in cache.glob(f"*/{artifact.filename}"):
        data = path.read_bytes()
        if hashlib.sha256(data).hexdigest() == artifact.sha256:
            with zipfile.ZipFile(io.BytesIO(data)) as jar:
                check_skiko_payload(jar, APP, NATIVE, SKIKO_FILES)
            return
    raise ValueError(f"Missing or unverified Skiko JAR {artifact.filename} in {cache}")


def skiko_stub():
    stubs = list(APP.glob(f"skiko-awt-runtime-{SYSTEM}-x64-*.jar"))
    if len(stubs) != 1:
        raise ValueError(f"Expected one Skiko runtime stub, found {sorted(p.name for p in stubs)}")
    return stubs[0]


def check_project_resources(path, module):
    """The build output itself can include accidentally added files."""
    allowed = {"META-INF/MANIFEST.MF", f"META-INF/org.infinilect_{module}.kotlin_module"}
    if module == "desktopApp":
        allowed.add("icons/book.png")
    if module == "app":
        allowed.update(FONTS)
        allowed.update(STRINGS)
    with zipfile.ZipFile(path) as jar:
        names = [entry.filename for entry in jar.infolist() if not entry.is_dir()]
        if len(set(names)) != len(names):
            raise ValueError(f"Duplicate project JAR entries in {path.name}")
        resources = {name for name in names if not re.fullmatch(r"org/infinilect/[\w$/-]+\.class", name)}
        compare_names(f"Project resources {module}", resources, allowed)
        if module == "app":
            for name in STRINGS:
                if jar.read(name) != prepared_string(ROOT, name).read_bytes():
                    raise ValueError(f"Unexpected language resource {name}")
            for name, checksum in FONTS.items():
                if hashlib.sha256(jar.read(name)).hexdigest() != checksum:
                    raise ValueError(f"Unexpected font {name}")
        if module == "desktopApp":
            icon = (ROOT / "desktopApp/src/main/resources/icons/book.png").read_bytes()
            if jar.read("icons/book.png") != icon or (not WINDOWS and (IMAGE / "lib/desktopApp.png").read_bytes() != icon):
                raise ValueError("Unexpected application icon")


def check_jars(jars, version, stub):
    # Independent code review baseline. A locally changed JAR and Gradle
    # output must still match bytes approved before this build.
    approved = reviewed_hashes(ROOT / "packaging/desktop-project.sha256")
    outputs = {f"{name}-{version}.jar": (module, ROOT / module / "build/libs" / f"{name}-{version}.jar")
               for module, name in (("app", "app-desktop"), ("core", "core-jvm"), ("desktopApp", "desktopApp"))}
    compare_names("Project code", outputs, approved)
    remaining = reviewed_artifacts(ROOT, SYSTEM)
    if jars.count(stub.name) != 1:
        raise ValueError(f"Expected one Skiko runtime stub in classpath: {stub.name}")
    seen = set()
    unexpected = []
    project = {}
    components = ["component\tinput artifact\tinput sha256\tpackaged file\tterms"]
    for jar in jars:
        artifact = re.sub(r"-[0-9a-f]{16,32}\.jar$", ".jar", jar)
        path = APP / jar
        if jar == stub.name:
            key = "org.jetbrains.skiko", artifact
            if key not in remaining:
                unexpected.append(jar)
            else:
                row = remaining.pop(key)
                check_skiko(row)
                for name in SKIKO_FILES:
                    terms = "ICU data + incorporated notices" if name == "icudtl.dat" else row.terms
                    components.append("\t".join((row.component, artifact, row.sha256, f"{APP_DIR}/{name}", terms)))
            continue
        data = path.read_bytes()
        checksum = hashlib.sha256(data).hexdigest()
        if artifact in outputs:
            module, output = outputs.pop(artifact)
            if not output.is_file() or checksum != digest(output) or checksum != approved[artifact]:
                raise ValueError(f"Project JAR mismatch {jar}")
            check_project_resources(path, module)
            project[artifact] = path
            component, terms = f"org.infinilect:{module}:{version}", "GPL-3.0-or-later"
        else:
            if (artifact, checksum) in seen:
                raise ValueError(f"Unexpected duplicate dependency JAR {jar}")
            seen.add((artifact, checksum))
            matches = [key for key, row in remaining.items() if key[1] == artifact and checksum == row.sha256]
            if len(matches) == 1:
                row = remaining.pop(matches[0])
                component, terms = row.component, row.terms
            else:
                unexpected.append(jar)
                continue
        components.append("\t".join((component, artifact, checksum, f"{APP_DIR}/{jar}", terms)))
        # Compose's filename convention only. Integrity uses SHA-256 above.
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
    return desktop, "\n".join(components) + "\n"


def launcher_config():
    # Keep line endings and separators intact. Only simple JAR names belong here.
    raw = (APP / "desktopApp.cfg").read_bytes().decode("utf-8")
    cfg = raw.replace("\r\n", "\n") if WINDOWS else raw
    versions = re.findall(r"^java-options=-Djpackage\.app-version=(.*)$", cfg, re.M)
    if versions != [VERSION]:
        raise ValueError(f"Expected version {VERSION} in desktopApp.cfg")
    prefix = f"app.classpath=$APPDIR{SEPARATOR}"
    jars = re.findall("^" + re.escape(prefix) + r"([\w.-]+\.jar)$", cfg, re.M)
    if not jars or len(jars) != len(re.findall(r"^app\.classpath=", cfg, re.M)):
        raise ValueError("Unexpected classpath entry in desktopApp.cfg")
    lines = ["[Application]", prefix + jars[0], "app.mainclass=org.infinilect.app.MainKt",
             # JDK 21 writes a literal LF before this section, also on Windows.
             *(prefix + jar for jar in jars[1:]), "\n[JavaOptions]",
             f"java-options=-Djpackage.app-version={VERSION}",
             f"java-options=-Dcompose.application.resources.dir=$APPDIR{SEPARATOR}resources",
             "java-options=-Dcompose.application.configure.swing.globals=true",
             "java-options=-Dskiko.library.path=$APPDIR", ""]
    if raw != NEWLINE.join(lines):
        raise ValueError("Unexpected launcher configuration in desktopApp.cfg")
    return VERSION, jars


def package_state():
    return ('<?xml version="1.0" ?>\n'
            f'<jpackage-state version="{JDK_BUILD.split("+")[0]}" platform="{SYSTEM}">\n'
            f'  <app-version>{VERSION}</app-version>\n'
            '  <main-launcher>desktopApp</main-launcher>\n'
            '  <main-class>org.infinilect.app.MainKt</main-class>\n'
            '  <signed>false</signed>\n'
            '  <app-store>false</app-store></jpackage-state>').encode()


def inventory():
    if (platform.system(), platform.machine().lower()) not in {("Linux", "x86_64"), ("Windows", "amd64")}:
        raise ValueError("Build on Linux x86_64 or Windows x64")
    actual = set()
    pending = [IMAGE]
    while pending:
        path = pending.pop()
        # Check a directory before descending into it, including Windows junctions.
        attrs = getattr(path.lstat(), "st_file_attributes", 0)
        if path.is_symlink() or attrs & stat.FILE_ATTRIBUTE_REPARSE_POINT or not (path.is_file() or path.is_dir()):
            raise ValueError(f"Unexpected link or special file {path}")
        if path.is_file():
            actual.add(path.relative_to(IMAGE).as_posix())
        else:
            pending.extend(path.iterdir())
    if not (APP / "resources").is_dir():
        raise ValueError(f"Missing {APP_DIR}/resources directory")
    version, jars = launcher_config()
    if (APP / ".jpackage.xml").read_bytes() != package_state():
        raise ValueError("Unexpected .jpackage.xml")
    stub = skiko_stub()
    files = {f"{APP_DIR}/{name}" for name in (*jars, ".jpackage.xml", "desktopApp.cfg", *SKIKO_FILES)}
    files.update({"desktopApp.exe"} if WINDOWS else {"bin/desktopApp", "lib/libapplauncher.so", "lib/desktopApp.png"})
    # Reject unexpected data before invoking the JDK.
    compare_names("Image", {n for n in actual if not n.startswith(RUNTIME + "/")}, files)
    desktop, components = check_jars(jars, version, stub)
    entries = notices(ROOT, SYSTEM)
    files.update(check_jdk(version, desktop))
    compare_names("Image", actual, files)
    entries.update({name: IMAGE / name for name in files})
    if not WINDOWS:
        launcher = ROOT / "tools/INFINILECT"
        if launcher.is_symlink() or not launcher.is_file():
            raise ValueError("Expected regular Linux launcher tools/INFINILECT")
        entries["INFINILECT"] = launcher
        executable = {name for name, path in entries.items() if path.stat().st_mode & 0o111}
        if EXECUTABLES - executable:
            raise ValueError(f"Missing executable permission for {sorted(EXECUTABLES - executable)}")
        if executable - EXECUTABLES:
            raise ValueError(f"Unexpected executable permission for {sorted(executable - EXECUTABLES)}")
    return version, entries, components


def omit_empty_skiko_jar(entries, temp):
    # Compose extracts Skiko and leaves a timestamped, manifest-only JAR.
    stub = skiko_stub()
    with zipfile.ZipFile(stub) as jar:
        if (sorted(jar.namelist()) != ["META-INF/", "META-INF/MANIFEST.MF"]
                or jar.read("META-INF/MANIFEST.MF").strip() != b"Manifest-Version: 1.0"):
            raise ValueError("Unexpected Skiko runtime contents")
    cfg = f"{APP_DIR}/desktopApp.cfg"
    line = f"app.classpath=$APPDIR{SEPARATOR}{stub.name}{NEWLINE}".encode()
    lines = entries[cfg].read_bytes().splitlines(keepends=True)
    lines.remove(line)
    del entries[f"{APP_DIR}/{stub.name}"]
    entries[cfg] = Path(temp) / "desktopApp.cfg"
    entries[cfg].write_bytes(b"".join(lines))


def omit_windows_import_libraries(entries):
    # Validate the entire jlink output first. These COFF import libraries
    # are for native linkers. The running JVM and AWT use the DLLs.
    libraries = {name for name in entries if name.lower().endswith(".lib")}
    compare_names("Windows import libraries", libraries, {"runtime/lib/jvm.lib", "runtime/lib/jawt.lib"})
    for name in libraries:
        del entries[name]


def windows_payload(entries):
    # Compare the complete runtime first, including each DLL we will omit.
    policies = {}
    for action, path, sha in table(ROOT / "packaging/windows-runtime.tsv", "action path sha256"):
        if path in policies or action not in ("system", "retain"):
            raise ValueError(f"Invalid Windows policy {path}")
        policies[path] = (action, sha)
    compare_names("Windows runtime DLLs", (p for p in entries if p.startswith("runtime/") and
                  p.lower().endswith(".dll")), policies)
    excluded = set()
    for path, (action, sha) in policies.items():
        if digest(entries[path]) != sha:
            raise ValueError(f"Unexpected Windows runtime DLL {path}")
        if action == "system":
            excluded.add(path)
    vc = {"runtime/bin/" + name for name in ("msvcp140.dll", "vcruntime140.dll", "vcruntime140_1.dll")}
    ucrt = {"runtime/bin/ucrtbase.dll"} | {n for n in policies if n.startswith("runtime/bin/api-ms-")}
    if len(ucrt) != 46 or len(policies) != 68 or excluded != vc | ucrt:
        raise ValueError("Review Windows system DLLs")
    for path in excluded:
        del entries[path]
    entries["WINDOWS.txt"] = ROOT / "tools/WINDOWS.txt"


def write_zip(archive, base, entries):
    with zipfile.ZipFile(archive, "w") as out:
        for name, path in sorted(entries.items()):
            # Fixed date, no host paths, inherited attributes, extras or comments.
            prefix = f"{base}/{name}"
            info = zipfile.ZipInfo(prefix + ("/" if path.is_dir() else ""))
            info.create_system = 3
            if path.is_dir():
                info.external_attr = ((stat.S_IFDIR | 0o755) << 16) | 0x10
                out.writestr(info, b"")
            else:
                info.compress_type = zipfile.ZIP_DEFLATED
                info.external_attr = (stat.S_IFREG | 0o644) << 16
                with path.open("rb") as source, out.open(info, "w") as dest:
                    shutil.copyfileobj(source, dest)


def write_tar(archive, base, entries):
    with archive.open("wb") as raw, gzip.GzipFile(filename="", mode="wb", fileobj=raw,
                                                 compresslevel=6, mtime=0) as stream, \
            tarfile.open(fileobj=stream, mode="w|", format=tarfile.GNU_FORMAT, dereference=True) as tar:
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


def verify_contents(archive, base, entries):
    """Check all bytes against trusted build inputs, never a list from the archive."""
    expected = {base + "/" + name: path for name, path in entries.items()}
    checksums = {}

    def check(name, directory, size, opener):
        path = expected.pop(name, None)
        if path is None or path.is_dir() != directory:
            raise ValueError(f"Unexpected or duplicate archive member {name}")
        if directory:
            if size:
                raise ValueError(f"Unexpected directory payload {name}")
            return
        if size != path.stat().st_size:
            raise ValueError(f"Unexpected file size {name}")
        with opener() as stream:
            checksum = digest_stream(stream)
        if checksum != digest(path):
            raise ValueError(f"Archive checksum mismatch {name}")
        checksums[name] = checksum

    if archive.suffix == ".zip":
        with zipfile.ZipFile(archive) as z:
            if z.comment:
                raise ValueError("Unexpected ZIP comment")
            for item in z.infolist():
                mode = (stat.S_IFDIR | 0o755) if item.is_dir() else (stat.S_IFREG | 0o644)
                if (item.extra or item.comment or item.flag_bits or item.orig_filename != item.filename
                        or item.create_system != 3 or item.date_time != (1980, 1, 1, 0, 0, 0)
                        or item.external_attr >> 16 != mode):
                    raise ValueError(f"Unexpected ZIP metadata {item.filename}")
                check(item.filename.removesuffix("/"), item.is_dir(), item.file_size, lambda: z.open(item))
    else:
        with tarfile.open(archive, "r:gz") as tar:
            for item in tar:
                relative = item.name.removeprefix(base + "/")
                mode = 0o755 if item.isdir() or relative in EXECUTABLES else 0o644
                if (not (item.isdir() or item.isreg()) or item.mode != mode or item.linkname or
                        (item.uid, item.gid, item.mtime, item.uname, item.gname) != (0, 0, 0, "", "")):
                    raise ValueError(f"Unexpected tar metadata {item.name}")
                check(item.name, item.isdir(), item.size, lambda: tar.extractfile(item))
    if expected:
        raise ValueError(f"Missing archive members {sorted(expected)}")
    return checksums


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
    jdk = re.search(r"^Temurin (?:runtime source: .*/|build: )jdk-([0-9.]+\+[0-9]+)$", source or "", re.M)
    if not commit or not jdk:
        raise ValueError("Missing or invalid SOURCE provenance")
    return (f"jdk=Temurin-{jdk[1]} commit={commit[1]} archive_sha256={digest(archive)} "
            f"content_sha256_without_SOURCE={content.hexdigest()}")


def prepared_entries(temp):
    source_text = source_info()
    version, entries, components = inventory()
    suffix = "windows-x64" if WINDOWS else "linux-x86_64"
    base = f"INFINILECT-{version}-{suffix}"
    omit_empty_skiko_jar(entries, temp)
    if WINDOWS:
        omit_windows_import_libraries(entries)
        windows_payload(entries)
    texts = [entries.pop(f"packaging/{part}.md").read_bytes() for part in ("desktop", SYSTEM)]
    for name, content in (("SOURCE", source_text.encode()), ("THIRD_PARTY_NOTICES.md", b"\n".join(texts)),
                          ("COMPONENTS.tsv", components.encode())):
        entries[name] = Path(temp) / name
        entries[name].write_bytes(content)
    entries[f"{APP_DIR}/resources"] = APP / "resources"
    return base, entries, source_text


def main(verify=None):
    output = BUILD / "distributions"
    output.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=output) as temp:
        base, entries, source_text = prepared_entries(temp)
        target = output / (base + (".zip" if WINDOWS else ".tar.gz"))
        archive = Path(temp) / target.name
        (write_zip if WINDOWS else write_tar)(archive, base, entries)
        if verify:
            checksums = verify_contents(verify, base, entries)
            checksum = digest(verify)
            # Reject hidden header data, extra streams or trailing bytes too.
            if checksum != digest(archive):
                raise ValueError("Archive differs from a fresh package of the same image")
            print(f"Verified {len(checksums)} files. SHA-256 {checksum}  {verify.name}")
            return
        checksums = verify_contents(archive, base, entries)
        if source_info() != source_text:
            raise ValueError("Source revision changed while packaging")
        archive.replace(target)
    write_inventory(target.with_name(target.name + ".files.sha256"), checksums)
    checksum = f"{digest(target)}  {target.name}\n"
    target.with_name(target.name + ".sha256").write_bytes(checksum.encode())
    print(checksum, end="")


def cli():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--verify", type=Path, metavar="ARCHIVE",
                      help="compare a finished archive against the clean checkout and build")
    mode.add_argument("--report", type=Path, metavar="LINUX_ARCHIVE",
                      help="report Linux provenance and hashes without verifying or rebuilding")
    args = parser.parse_args()
    try:
        if args.report:
            print(archive_report(args.report))
        else:
            main(args.verify)
    except (ValueError, OSError, subprocess.CalledProcessError, zipfile.BadZipFile,
            tarfile.TarError, KeyError) as error:
        raise SystemExit(f"Cannot process Desktop distribution: {error}") from None


if __name__ == "__main__":
    cli()
