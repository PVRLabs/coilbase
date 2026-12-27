# Releasing CoilBase artifacts

Use the same version across the parent, Core, Jex, examples and verification
fixtures. The development branch uses `0.5.1-SNAPSHOT`. For a release,
remove the snapshot suffix and use the release version for the Git tag.
After release, advance the development branch to the next snapshot.
Preview tags also match the Maven version, for example `0.1.0-preview2`.

Keep public installation instructions on the latest stable version until the
next release is published. Local examples and verification fixtures use the
development branch version.

## Feature availability

Place `**Availability:** Unreleased (0.5.1-SNAPSHOT).` directly below the feature
heading or in its status cell. Use the current development version. In a
guide covering multiple versions, mark only the affected section. A recipe
that works with released artifacts needs no unreleased marker.

## Release checklist

[RepoLink](https://github.com/ejboy/agent-scripts#repolink) locates registered local
repository checkouts.

[mvn-lite](https://github.com/ejboy/agent-scripts#mvn-lite) is an optional wrapper
for compact Maven output; use `mvn` in its place if unavailable.

1. Review availability and snapshot references from the repository root with
   `rg -n 'Availability:.*Unreleased|SNAPSHOT' --hidden -g '!.git' -g '!target'`.
   For each feature shipping in this release, replace its marker with the
   first released version, for example `**Availability:** Since 0.2.0.`.
   Review the surrounding setup and installation instructions at the same
   time. Remove obsolete version warnings and development-only prerequisites.
   For example, when diagnostics ship, replace the development checkout and
   local `mvn install` requirement in the [diagnostics guide](runtime-diagnostics.md)
   with a link to the [installation instructions](../README.md#installation).
   Keep deferred features marked for the next snapshot. Preserve historical
   records, intentional development-build examples and the convention itself.
2. Update versions, release notes (including upgrade notes), and examples.
   Verify Core with Java 17 using `mvn-lite -pl coilbase-core -am clean verify`.
   Run the root `mvn-lite clean install` on Java 21 and Java 25. Using the
   locally installed release version, run the following checks on Java 21:

   - Run `mvn-lite -f POM clean verify` for `examples/hello-coilbase/pom.xml`,
     `examples/job-service/pom.xml`, `examples/pac4j/pom.xml` and `verification/metrics/pom.xml`.
   - Include `verification/transactions/pom.xml` in version updates and check both
     [transaction verification](../verification/transactions/) jobs for the release revision.
   - Run `python3 .github/scripts/hello-config-smoke.py examples/hello-coilbase/target/hello-coilbase.jar`
     against the packaged Hello application.
   - Set `STATLITE_BIN` to the StatLite executable and run
     `mvn-lite -Pslow-tests verify`.
   - Run `python3 scripts/verify-consumers.py` to stage the reactor and resolve
     it from separate projects with empty Maven caches.

   Run the [Hello Native Image smoke procedure](../.github/workflows/native-smoke.yml),
   including the agent-assisted JVM smoke, native compilation, and executable
   HTTP smoke. Record Java versions, test counts, and evidence for the candidate.
   Retain and verify the ten release artifacts from the tested build. The
   standalone consumer script stages a separate build.
3. Push the release candidate and manually run
   [Extended verification](../.github/workflows/extended.yml) and
   [Native Image smoke](../.github/workflows/native-smoke.yml) on its branch.
   Replace `BRANCH` with the candidate branch name.

   ```sh
   gh workflow run extended.yml --ref BRANCH
   gh workflow run native-smoke.yml --ref BRANCH
   ```

   Before tagging, verify that [CI](../.github/workflows/ci.yml) and both
   workflows passed on the exact candidate commit. Check the standalone
   consumers, generator, JVM pool snapshots and both native builds. Record
   links to all three runs. Create a GitHub release in `PVRLabs/coilbase`
   with the release notes.
   Mark preview versions as prereleases.
   Upload these ten files, using the chosen version in every filename:
   `coilbase-parent-VERSION.pom`, and the POM, JAR and sources JAR for each of
   `coilbase-core`, `coilbase-jex` and `coilbase-jex-pac4j`. Copy original project POMs to the matching
   release filenames; retain the bytes of all tested artifacts.
4. Compare each uploaded asset's SHA-256 digest with the local file. Never replace
   assets or reuse a published version. Fixes require a new version.
5. Locate `PVRLabs/maven-repo` with RepoLink when registered, or use its existing
   checkout. Start a submission branch from current `main`. Add one pointer per
   asset at `artifacts/xyz/pvrlabs/ARTIFACT/VERSION/FILENAME.url`. Each pointer
   contains the public GitHub release download URL and its SHA-256 digest on
   separate lines. Include the parent POM and all three module POMs.
6. Open a PR linking the source release and identifying the Apache-2.0 license.
   Review coordinates, required assets, provenance and digests, then merge.
   Submission PRs contain pointers only; do not edit `published.json` there.
7. Update the Maven source checkout to merged `main`. Locate the hosting checkout
   with `repolink get pvrlabs.github.io` and ensure both working trees are clean.
   From `maven-repo`, run
   `./scripts/publish.sh /path/to/pvrlabs.github.io/maven`. This verifies downloads,
   preserves artifact bytes, generates checksums and Maven metadata, and updates
   the authoritative `maven-repo/published.json`.
8. Review and commit publication state in `maven-repo`; review and commit generated
   Maven files in `pvrlabs.github.io`. Update its Maven index when necessary so
   the release is discoverable. Push both commits and wait for GitHub Pages.
9. Verify the public files and checksums at `https://pvrlabs.github.io/maven/`.
   Repeat standalone consumer resolution against that URL with a fresh Maven
   cache. After stable publication, update and verify the public Maven and
   Gradle instructions in the README and linked guides against the published
   repository, artifact names and version. Set `COILBASE_VERSION` in
   [`init.sh`](../init.sh) to the newly published stable version. Run
   `bash .github/scripts/init-smoke.sh` to build a generated application with a
   fresh Maven cache and verify its packaged HTTP endpoint. Merge the script
   update into `main`. The website's short URL redirects to the script on GitHub
   and requires no separate website publication. For previews, verify that
   the installation examples and initializer still use the latest stable release.
   Record the release, submission PR, publication commits and validation
   results. Publication is complete only after public consumer verification.

The Maven repository's `CONTRIBUTING.md`, `docs/publishing-a-library.md` and
`docs/publishing.md` describe its pointer format and publisher behavior. Published
versions are immutable; the publisher runs incrementally against the existing
hosting directory and publication state.

## Preview2 publication record — 2026-11-06

- [GitHub release](https://github.com/PVRLabs/coilbase/releases/tag/0.1.0-preview2)
  and [merged pointer submission](https://github.com/PVRLabs/maven-repo/pull/3).
- Publication audit: `PVRLabs/maven-repo` commit `6b19965`.
- Hosted Maven files: `PVRLabs/pvrlabs.github.io` commit `e3e34b4`.
- All seven public assets and their SHA-256 checksum files matched the release
  digests. Core and Jex standalone consumers passed against
  `https://pvrlabs.github.io/maven/` using separate empty Maven caches; both
  resolved their library and parent POM from the public repository.

## Preview3 publication record — 2026-11-06

- [GitHub prerelease](https://github.com/PVRLabs/coilbase/releases/tag/0.1.0-preview3)
  and [merged pointer submission](https://github.com/PVRLabs/maven-repo/pull/4).
- Release source: `01d40353a65ad8b7ec899b4a9fac364ac404a5ce`.
- Publication audit: `PVRLabs/maven-repo` commit `a44eb9e`.
- Hosted Maven files: `PVRLabs/pvrlabs.github.io` commit `2ea2855`.
- All seven public artifacts and their SHA-256 checksum files matched the release
  digests. Core and Jex standalone consumers passed against
  `https://pvrlabs.github.io/maven/` using separate fresh Maven caches.

## Preview4 publication record — 2026-11-09

- [GitHub prerelease](https://github.com/PVRLabs/coilbase/releases/tag/0.1.0-preview4)
  and [merged pointer submission](https://github.com/PVRLabs/maven-repo/pull/5).
- Release source: `ffda338`.
- Publication audit: `PVRLabs/maven-repo` commit `4a16687`.
- Hosted Maven files: `PVRLabs/pvrlabs.github.io` commit `d3047c6`.
- All seven public artifacts and their SHA-256 checksum files matched the release
  digests. Core and Jex standalone consumers passed against
  `https://pvrlabs.github.io/maven/` using separate fresh Maven caches.

## Preview5 publication record — 2026-11-15

- [GitHub prerelease](https://github.com/PVRLabs/coilbase/releases/tag/0.1.0-preview5)
  and [merged pointer submission](https://github.com/PVRLabs/maven-repo/pull/6).
- Release source: `9783810323290707be91a7f46a4662f4f657b6ac`.
- Publication audit: `PVRLabs/maven-repo` commit `7baaeab`.
- Hosted Maven files: `PVRLabs/pvrlabs.github.io` commit `0746c91`.
- All seven public artifacts and their SHA-256 checksum files matched the release
  digests. Core and Jex standalone consumers passed against the public Maven
  repository using separate fresh caches, including parent POM resolution.
- The regular build, Hello example, metrics fixture, staged consumer checks and
  StatLite slow suite passed before publication.

## 0.1.0 publication record — 2026-11-30 UTC

- [GitHub release](https://github.com/PVRLabs/coilbase/releases/tag/0.1.0)
  and [merged pointer submission](https://github.com/PVRLabs/maven-repo/pull/7).
- Release source: `c0d35aaebba39421d55f060dca4df55982ffee6e`. CI and the Native
  Image smoke workflow passed on that commit.
- Publication audit: [PVRLabs/maven-repo commit `7ed49b2`](https://github.com/PVRLabs/maven-repo/commit/7ed49b2073913c3294eb6c4d74a51137d67b65ff).
- Hosted Maven files: [PVRLabs/pvrlabs.github.io commit `07219a9`](https://github.com/PVRLabs/pvrlabs.github.io/commit/07219a9ae21568eb8bf9d82d2e4bb832075d886b).
- All seven public files and their SHA-256 checksum files matched the release
  digests. Standalone Core (Java 17) and Jex (Java 21) verification passed
  against the public Maven repository with separate fresh caches and strict
  checksum checking. Both consumers resolved the parent POM from the public
  repository.

## 0.2.0 publication record — 2026-12-12 UTC

- [GitHub release](https://github.com/PVRLabs/coilbase/releases/tag/0.2.0)
  and [merged pointer submission](https://github.com/PVRLabs/maven-repo/pull/8).
- Release source `d82eb2ef6751d4302fc91e8e37ebdd6e1680fdd7` passed
  [CI](https://github.com/PVRLabs/coilbase/actions/runs/49041469543) and
  [Native Image smoke](https://github.com/PVRLabs/coilbase/actions/runs/49041469578).
- Publication audit at [maven-repo `650ff75`](https://github.com/PVRLabs/maven-repo/commit/650ff7531c6b7c04582844e61feb71afa922e7aa)
  and hosted files at [pvrlabs.github.io `47be589`](https://github.com/PVRLabs/pvrlabs.github.io/commit/47be58921c5dd558697a06b2eb1926eb33c8c332).
- All seven public assets and SHA-256 files matched the release. Maven Core
  (Java 17, one test) and Jex (Java 21, two tests) passed against the public
  repository with separate fresh caches and strict checksum checking. Both
  resolved the public parent POM. Gradle 9.2.0 resolved both dependencies
  against the public repository with an isolated cache.

## 0.2.1 publication record

- [GitHub release](https://github.com/PVRLabs/coilbase/releases/tag/0.2.1) and [merged Maven submission](https://github.com/PVRLabs/maven-repo/pull/9).
- Release source `4bd0640a71bf1c247eaa8baba6d5110f43438d91` passed [CI](https://github.com/PVRLabs/coilbase/actions/runs/49670291224) and [Native Image smoke](https://github.com/PVRLabs/coilbase/actions/runs/49670291149).
- Publication audit `dc71b5b` and hosted Maven files `f503900`.
- All seven public artifacts and SHA-256 checksum files matched the release assets.
- Fresh-cache Core (Java 17) and Jex (Java 21) consumer verification passed against the public repository. The initializer smoke test passed against the published release.

## 0.3.0 publication record

- [GitHub release](https://github.com/PVRLabs/coilbase/releases/tag/0.3.0) and [merged Maven submission](https://github.com/PVRLabs/maven-repo/pull/10).
- Release source `f109298b23a9780bfe6a27b542d2af7566807663` passed [CI](https://github.com/PVRLabs/coilbase/actions/runs/50960955842) and [Native Image smoke](https://github.com/PVRLabs/coilbase/actions/runs/50960955808).
- Publication audit `2775384` and hosted Maven files `431ff5e`.
- Seven public artifacts and SHA-256 files matched the release assets. Fresh-cache Java 17 Core and Java 21 Jex consumer tests passed with strict checksums. HikariCP was absent from the Jex runtime dependency tree.

## 0.4.0 publication record

- [GitHub release](https://github.com/PVRLabs/coilbase/releases/tag/0.4.0) and [merged Maven submission](https://github.com/PVRLabs/maven-repo/pull/11).
- Release source `8a55581733863ff529f68607ddfe21fcf4c77384` passed [CI](https://github.com/PVRLabs/coilbase/actions/runs/51121143205) and [Native Image smoke](https://github.com/PVRLabs/coilbase/actions/runs/51121143286).
- Core passed 58 tests on Temurin 17.0.15. Temurin 21.0.10 and 25.0.4.1 each passed 118 tests across Core and Jex. On Java 21, both examples passed seven tests each, the metrics fixture passed two, and packaged Hello, StatLite and staged consumer checks passed.
- Publication audit `a0b1998` and hosted Maven files `5e3167c` passed [Pages deployment](https://github.com/PVRLabs/pvrlabs.github.io/actions/runs/51122880548). All seven public artifacts and SHA-256 files matched the tested Java 21 build.
- Fresh-cache Maven consumers passed with strict checksums on Java 17 (Core) and Java 21 (Jex). Gradle 9.2.0 resolved both libraries with an isolated cache. HikariCP remained optional. The initializer smoke test built and served the generated application using 0.4.0.

## 0.5.0 publication record

- [GitHub release](https://github.com/PVRLabs/coilbase/releases/tag/0.5.0) and [merged Maven submission](https://github.com/PVRLabs/maven-repo/pull/12).
- Release source `2afde4b` passed [CI](https://github.com/PVRLabs/coilbase/actions/runs/52177408049), [Extended verification](https://github.com/PVRLabs/coilbase/actions/runs/52177419006), and [Native Image smoke](https://github.com/PVRLabs/coilbase/actions/runs/52177421893).
- Local verification passed on Java 17 (Core), Java 21 and Java 25. On Java 21, Hello, Job Service, Task Tracker and the metrics fixture passed 7, 8, 3 and 2 tests respectively. Packaged Hello, StatLite and standalone staging checks passed.
- Publication audit `0691ab8` and hosted Maven commit `c66d0cb` passed [Pages deployment](https://github.com/PVRLabs/pvrlabs.github.io/actions/runs/52178315178). All ten public artifacts and SHA-256 files matched the tested build.
- Fresh-cache Maven and Gradle consumers resolved Core, Jex and Jex pac4j. The initializer built and served the generated application using 0.5.0.
