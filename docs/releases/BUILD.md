# Building and reviewing 0.1.1

## Authority and isolation

Start from an independently approved full SHA and a clean, trusted bootstrap
checkout at that SHA. Compare the workflow and tools with that revision before
executing them. Never use a branch name, a mutable build manifest or the output
of a dirty working directory as approval. Use disposable, unprivileged x64
workers without signing credentials or personal profiles. Use a fresh directory
outside the checkout. The build refuses an existing destination.

Prerequisites include Git, curl, Python 3.12+, a trusted Android SDK pointed to
by ANDROID_HOME (platform android-37.0, Platform Tools and Build Tools 36.0.0
and 37.0.0), network access to the configured repositories and, on Linux,
GNU binutils including objcopy, glibc and the [Desktop requirements](../INSTALLATION.md).
The [workflow](../../.github/workflows/verification.yml) pins action revisions.
Check the [wrapper hash](../../tools/release_build.py) and the Gradle 9.7.1
[distribution checksum](../../gradle/wrapper/gradle-wrapper.properties).
The initial clone, system tools, OS and provisioned SDK remain trusted inputs.

Example for Bash on Ubuntu or Git Bash on Windows, from that checkout.
Supply APPROVED_SHA and an absolute unused path in WORK with a private parent.
On Windows use short paths such as D:/review/r1. Use a matching Python command
throughout. Set ANDROID_HOME first. The JDK stays local to the workspace.

~~~bash
set -euo pipefail
test "$(git rev-parse HEAD)" = "${APPROVED_SHA:?}"
test ! -e "${WORK:?}"
mkdir "$WORK"
export INFINILECT_REVISION="$APPROVED_SHA"
python3 -B tools/temurin.py --install "$WORK/j"
export JAVA_HOME="$WORK/j/jdk-21.0.13.1+2"
case "$(uname -s)" in
  Linux) file=OpenJDK21U-jdk_x64_linux_hotspot_21.0.13.1_2.tar.gz ;;
  MINGW*|MSYS*) file=OpenJDK21U-jdk_x64_windows_hotspot_21.0.13.1_2.zip ;;
  *) exit 1 ;;
esac
export TEMURIN_ARCHIVE="$WORK/j/$file"
export PATH="$JAVA_HOME/bin:$PATH"
python3 -I -B tools/release_build.py "$APPROVED_SHA" "$WORK/r"
export GRADLE_USER_HOME="$WORK/r/g"
cd "$WORK/r/src"
python3 -B tools/check_android.py androidApp/build/distributions/*.apk
python3 -B tools/test_release.py -v
python3 -B tools/test_distribution.py --artifacts -v
case "$(uname -s)" in
  Linux) archive=linux-x86_64.tar.gz ;;
  *) archive=windows-x64.zip ;;
esac
python3 -B tools/package_desktop.py --verify "desktopApp/build/distributions/INFINILECT-0.1.1-$archive"
~~~

Follow both OS jobs in Verification for closure tests, upgrade and restoration.
Use only src/desktopApp/build/distributions and src/androidApp/build/distributions
inside the new workspace. Ignore every output of any failed run. Never upload
a raw Compose image. Build again on a different clean worker, compare archive
SHA-256 and per-file inventories, record tool versions and resolve differences.
Repeated packaging on one machine checks container determinism only.

The isolated build fetches a single Git commit into a new repository, checks
the actual blob bytes including the gradlew.bat line-ending rule and rejects
links and submodules. Home, temp, Android user data and Gradle directories start
empty. No user init scripts, project caches, pre-existing build results or
inherited Gradle/JVM/Python options enter the build. The wrapper runs with
strict dependency verification. Both APK variants used by this job are
unsigned. The debug language-resource check examines the unsigned debug APK.
A local Foxlet AAR can be supplied with --foxlet and is subject to its pinned
checksum. No release step reads a keystore.

The package checks reject a different HEAD, working changes, index exclusions
and ignored inputs outside explicit build directories. Crucially, the three
project JARs and generated DEX, profiles, localized resources, Android manifest
and resource table have [prior Desktop](../../packaging/desktop-project.sha256)
and [Android](../../packaging/android-generated.sha256) references. The 0.1.1
baseline comes from c592a46ca24d93f3139b846bbee121d5d80d3f5b with unchanged
production code. Validate any future change in independent clean builds,
review the source and artifact differences, then update the relevant pins
in a reviewed PR. Never regenerate them during packaging.

Directly running an individual checker is diagnostic. Only accept artifacts
from the isolated workflow with a matching approved SHA. This does not defend
against a compromised host, malicious authorized commit, modified bootstrap
tools, concurrent privileged writes or collusion to change all trusted pins.
Keep an independent record of the approved revision and final digests.

## Java update procedure

The official [Temurin release](https://github.com/adoptium/temurin21-binaries/releases/tag/jdk-21.0.13.1%2B2)
provides the following Eclipse Adoptium HotSpot JDK 21.0.13.1+2 x64 inputs.

| OS | Distribution | SHA-256 |
| --- | --- | --- |
| Linux | OpenJDK21U-jdk_x64_linux_hotspot_21.0.13.1_2.tar.gz | `bb8a93f9ae6e7a693b2b721e85dbeff26ae1a77447985a8d7afcdd9c7cf6222e` |
| Windows | OpenJDK21U-jdk_x64_windows_hotspot_21.0.13.1_2.zip | `bbebea1469996b276683c9299c227b294f85c847039c82633218186a4ad4fbf2` |

Use the published archive digest and its matching checksum file. The Windows
SBOM component hash can predate signing. Linux .deb timestamps differed
inside jrt-fs.jar even with identical contents of all 60 members. Windows
uses textual legal references where Linux uses links. Never substitute one
distribution for another. Verify the archive before extraction. The checker
re-reads each original file, directory, executable flag on Linux and link
target before compilation and before the independent jlink replay. Both the
Gradle runtime and the packaged image must match this replay before omissions.

Monitor Adoptium security advisories and quarterly updates. For each change
open a reviewed maintenance change, compare official vendor checksums and
asset digests, inspect release, source, build metadata, legal tree and native
dependencies. Update [the provisioner](../../tools/temurin.py), source inputs,
source text, DLL and legal review tables, toolchain instructions and tests in
one review. Require full Windows and Ubuntu verification, two clean builds
and physical acceptance before superseding an approved version. Stop using
a vulnerable version pending review.

## Source assets

From the same isolated src directory and environment as above run

~~~bash
python3 -B tools/source_assets.py "$WORK/sources"
(cd "$WORK/sources" && sha256sum --check SHA256SUMS-sources.txt)
~~~

The script requires a new output directory. It can read a verified offline
cache via --cache. For rows in [source-inputs.tsv](../../packaging/source-inputs.tsv)
with input asset use the name column. For other rows use the input column.
The tool checks every upstream SHA-256 and never learns new checksums.
A changed GitHub archive requires independent review even at a fixed commit.

Attach the six source files and SHA256SUMS-sources.txt directly to the
same release as the binaries. The project tarball and source-details.zip
apply to all platforms. Both Desktop systems share the OpenJDK source and
temurin-build archives. Android uses the Foxlet archive and OkHttp source
in source-details.zip. SOURCES.md identifies all revisions and instructions.
Avoid duplicate JDK archives. Keep the files out of the Git history.
Preserve an independent mirror. Test every download and its digest without
maintainer credentials. A failure blocks distribution.

## Future Android acceptance

After separately authorized signing by the owner, keep the approved unsigned
APK immutable. Run `python3 -B tools/check_signed.py UNSIGNED.apk SIGNED.apk APPROVED_UNSIGNED_SHA256`
using the independently recorded digest. This read-only check invokes
apksigner, requires a sole approved certificate with v2 and v3, validates
package identity and alignment, and compares all payload entries including
compression and uncompressed bytes. Then follow the [physical upgrade procedure](ANDROID_SIGNING_AND_UPGRADE_TEST.md).
