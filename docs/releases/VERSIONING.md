# Versions

| Version | Android code | State |
| --- | --- | --- |
| v0.1.0 | 2 | Published |
| v0.1.1 | 3 | Audited candidates waiting for physical acceptance. Not published |
| Other 0.1.x | 4 to 9 | Free, in case another maintenance release is needed |
| 0.2.0-SNAPSHOT | 10 | Development. Includes Project Gutenberg. Never published |
| v0.2.0-beta.N, v0.2.0 | 11 and above, one for each public file | To be decided by the maintainer |

Android installs an update only if its code is higher, so a code is never reused for a
different public file.

## v0.1.1 stays as it was audited

- The candidates and source packages of PR #51 come from commit
  `5b8bc9d78691fe2871b85907960829880d18332d`. Its tree is identical to that of the merge
  `0adc5f0b515ba7669a83cffae80563155b5d6a69`. Publish those files, or nothing, as v0.1.1.
- Never build v0.1.1 from `main` once it contains 0.2.0 development. The result would be
  another application with another name.
- If physical acceptance finds a problem, start a maintenance branch at that commit and
  repeat its audit. Use 0.1.1 and code 3 again only if no file with them was ever
  published. Otherwise use 0.1.2 and code 4. Then bring the fix to `main`.
- The guides, references and tools for 0.1.1 are the ones in that commit.

The safest order is to publish or discard v0.1.1 first and merge 0.2.0 development
afterwards. If the order is the opposite, the rules above still separate both lines.

## Development builds

- Files are called `INFINILECT-0.2.0-SNAPSHOT-…`. The APK also carries `code10-UNSIGNED`.
- They are for review. They are not tagged, published or signed with the official key,
  and do not replace any 0.1.x file.
- Windows and the launchers only accept numbers, so their metadata says 0.2.0. The
  files, the interface, the APK and the `User-Agent` keep the whole version.
- The update checker orders 0.1.1 < 0.2.0-SNAPSHOT < 0.2.0-beta.1 < 0.2.0. It never
  offers a SNAPSHOT to anyone, nor an older release to someone who is testing one.
- There is no change in the storage schema. Even so, test with a separate profile and not
  with the library you use every day.
- Android does not go back to a lower code without uninstalling, which deletes the
  library. A phone with code 10 cannot be used to accept v0.1.1 afterwards. Accept v0.1.1
  first or use another device. The steps are in the [physical tests](V0_2_0_PHYSICAL_TESTS.md).

## Changing the version

The version is written in five places, because neither Gradle nor the application can
read it from a single one. `tools/test_release.py` fails if they differ.

| File | Value |
| --- | --- |
| `build.gradle.kts` | `version` |
| `app/src/commonMain/kotlin/org/infinilect/app/updates/Updates.kt` | `APPLICATION_VERSION` and the Desktop code |
| `androidApp/build.gradle.kts` | `versionCode` |
| `tools/distribution.py` | `VERSION` and `CODE` |
| `tools/WINDOWS.txt` | First line |

A new version changes the compiled files. Follow
[Review compiled outputs](BUILD.md#review-compiled-outputs) to propose, compare and approve
their references. To leave development, remove `-SNAPSHOT`, choose the next free code and
repeat the complete verification and physical acceptance.
