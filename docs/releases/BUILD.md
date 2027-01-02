# Building and reviewing a version

The commands read the version from the commit being built. This branch develops
0.2.0. To rebuild the 0.1.1 candidates, use their approved commit and the guide in it
([versions](VERSIONING.md)).

## Build from the distributed sources

Use a fresh worker for each host. Windows Server 2022 x64 with Git Bash
produces the Windows ZIP. Ubuntu 24.04 x86_64 produces the Linux tar.gz.
Both jobs also build Android. Use a short, private, empty parent directory,
a case-preserving filesystem and a toolchain you trust. Do not mix the
release attachments with GitHub's automatic source snapshots.

Obtain the following seven files from the same release. Authenticate
`APPROVED_SHA` (40 lowercase hex digits) and the SHA-256 of
`SHA256SUMS-sources.txt` independently, for example from the approved review
record. A checksum downloaded alongside the files alone cannot authenticate them.

| File | Purpose |
| --- | --- |
| `INFINILECT-<VERSION>-<APPROVED_SHA>.tar.gz` | Application, tools, Gradle wrapper, pins and licenses |
| `source-details.zip` | Raw commit, recursive tree listing, vendor SBOMs, source inputs and OkHttp material |
| `SOURCES.md` | Mapping of binaries to source revisions |
| `OpenJDK21U-jdk-sources_21.0.13.1_2.tar.gz` and `temurin-build-8d9fd6fa96e5.tar.gz` | Shared Desktop sources and build scripts |
| `foxlet-translate-0eff2a150323.tar.gz` | Android translation SDK sources |
| `SHA256SUMS-sources.txt` | Six file digests |

From Git, check out the approved commit detached and proceed directly to
[the common build](#common-build). From the seven files, first reconstruct
a single-commit Git repository. The archive lacks .git and the build embeds
the commit in both Desktop and Android. A new local commit would change
that identity. These commands require no GitHub checkout or author credentials.

Set absolute paths in ASSETS (downloads) and RESTORE (unused directory)
and supply VERSION and SOURCES_SHA256 from the independent record. Use forward slashes
and drive letters on Windows. Run the following in Bash with Git, GNU
coreutils, tar and Python 3.12+ on PATH. Work in a clean shell without Git
overrides or custom filters. Stop on any failure.

~~~bash
set -euo pipefail
cd "${ASSETS:?}"
[[ ${APPROVED_SHA:?} =~ ^[0-9a-f]{40}$ ]]
[[ ${SOURCES_SHA256:?} =~ ^[0-9a-f]{64}$ ]]
[[ ${VERSION:?} =~ ^[0-9A-Za-z.-]+$ ]]
printf '%s  SHA256SUMS-sources.txt\n' "$SOURCES_SHA256" | sha256sum --check
sha256sum --strict --check SHA256SUMS-sources.txt
mkdir "${RESTORE:?}"
tar -xzf "INFINILECT-$VERSION-$APPROVED_SHA.tar.gz" -C "$RESTORE"
python3 -m zipfile -e source-details.zip "$RESTORE/details"
cd "$RESTORE/INFINILECT-$APPROVED_SHA"
git init --quiet --template= --object-format=sha1
git config core.longpaths true
git add -f -- .
git update-index --chmod=+x gradlew tools/INFINILECT
tree=$(git write-tree)
git ls-tree -r "$tree" > "$RESTORE/tree"
cmp "$RESTORE/tree" "$RESTORE/details/application.tree"
revision=$(git hash-object -t commit -w "$RESTORE/details/application.commit")
test "$revision" = "$APPROVED_SHA"
test "$(git rev-parse "$revision^{tree}")" = "$tree"
printf '%s\n' "$revision" > .git/shallow
git switch --detach "$revision"
git fsck --full
test -z "$(git status --porcelain)"
~~~

The two executable paths above are the complete set. Git applies
.gitattributes to gradlew.bat. A tree mismatch, even just a file mode,
requires investigation. The shallow boundary records that the parent
history is absent. Leave the vendor archives outside this checkout.

## Common build

The versioned build uses Temurin HotSpot 21.0.13.1+2 x64 (see checksums
below), Gradle 9.7.1, Kotlin and Compose compiler 2.4.20, Compose Multiplatform
1.12.1, Android Gradle Plugin 9.3.1 and SQLDelight 2.4.0. A concrete Linux
tool set is Python 3.12.14, Git 2.56.1, Android platform 37.0 revision 2,
Platform Tools 37.0.3 and Build Tools 36.0.0 and 37.0.0. Provision the SDK
under ANDROID_HOME using the Android SDK Manager packages
`platforms;android-37.0`, `platform-tools`, `build-tools;36.0.0` and
`build-tools;37.0.0` under the applicable terms. Record actual revisions.
CI images, host utilities and SDK package revisions can move.

The archives supply corresponding sources. The build downloads prebuilt
dependencies, including the verified JDK, Gradle distribution, plugins,
Google Maven and Maven Central components. Keep the wrapper checksum and
`gradle/verification-metadata.xml` intact. The app task downloads Foxlet
v0.5.0 or accepts `--foxlet /absolute/path/foxlet-v0.5.0.aar` on
release_build.py. Its required SHA-256 is
`5dbb384907d69c2aba129fd15dba30dda94ede0fa556dc6a167d041ee479ec0e`.
An AAR alone does not make the fresh build offline. Rebuilding the vendor
sources or substituting a local JDK may change bytes and fail verification.

### Authority and isolation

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
version=$(sed -n 's/^VERSION = "\(.*\)"$/\1/p' tools/distribution.py)
code=$(sed -n 's/^CODE = \([0-9]*\)$/\1/p' tools/distribution.py)
(cd desktopApp/build/distributions && sha256sum --check "INFINILECT-$version-$archive.sha256")
(cd androidApp/build/distributions && sha256sum --check "INFINILECT-$version-code$code-UNSIGNED.apk.sha256")
python3 -B tools/package_desktop.py --verify "desktopApp/build/distributions/INFINILECT-$version-$archive"
~~~

Keep each archive, its .sha256 and its .files.sha256 inventory together.
Compare the final file hashes against the independently approved candidates
for that same revision. The APK must remain unsigned. The per-entry inventory
covers unpacked bytes. The two checkers also validate the containers.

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

## Review compiled outputs

A normal isolated run checks both sets before staging either package.
A mismatch lists the reference path, member, expected and observed SHA-256
or absence. Inspect `packaging/desktop-project.sha256` for the three Gradle
project JARs and `packaging/android-generated.sha256` for the merged DEX,
ART profiles, prepared Compose strings, manifest and resource table.
[The collector](../../tools/project_references.py) reads compiler and AGP
outputs directly. A missing compiler file or changed output layout requires
investigation of the build tasks and the collector first.

The DEX entries are not a fixed list. The collector takes every file that AGP
leaves in `dex/release` and requires exactly the set that Android loads:
`classes.dex`, `classes2.dex` and so on, without gaps, empty files, links or
anything else. If the application grows and adds an entry, the proposal
includes it and the verification fails until somebody approves it.

1. Review the intended code diff and pin the full development commit.
   Use the common environment above on two independent clean workers,
   preferably Windows and Ubuntu. From the trusted bootstrap checkout run
   the following instead of the normal build, with a new WORK on each.

~~~bash
python3 -I -B tools/release_build.py "$APPROVED_SHA" "$WORK/review" --propose-references
test "$(cat "$WORK/review/proposals/REVISION")" = "$APPROVED_SHA"
for name in desktop-project.sha256 android-generated.sha256; do
  diff -u "packaging/$name" "$WORK/review/proposals/$name" || test "$?" -eq 1
done
~~~

2. This runs the same private checkout, JDK and wrapper checks, strict
   dependency verification, tests, lint and compilation. It stops before
   distribution checks and staging. Treat every output as unapproved.
   Compare both workers' REVISION and proposal files byte for byte with
   `cmp`. Stop on any discrepancy. Inspect changed JAR entries, DEX classes,
   profiles and resources against the reviewed source changes. Account for
   additions and removals explicitly. Never copy a value from a failed CI
   log as approval.
3. Edit only justified lines in the tracked references in a separate
   reviewable commit. Include the development SHA, old and new hashes,
   independent build evidence and reasons in the PR. Require explicit
   reviewer approval for each change. These proposals never update
   Gradle metadata, third-party runtime tables, android-payload.sha256,
   SDK or Temurin pins. Review dependency and license changes separately.
4. Repeat the normal isolated build and all package checks on the final
   commit on both systems. Compare inventories, regenerate sources and
   record the new archive digests. Even a pins-only change updates embedded
   revision metadata. Never distribute outputs from proposal mode.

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
compression and uncompressed bytes. Build Tools 37 reports the v3 signer
on the full range. A second check for API 26–27 must also identify the v2
signer. See the [policy and physical upgrade procedure](ANDROID_SIGNING_AND_UPGRADE_TEST.md).
