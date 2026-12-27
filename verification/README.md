# Consumer verification

For the engineering constraints behind these checks, see
[Development Principles](../docs/development-principles.md).

Consumer verification is a specialized packaging and integration check. It is
not required for routine local development. Use focused tests and the standard
Maven reactor build for ordinary implementation changes. Run this check locally
when investigating or validating changes to Maven packaging, dependency scopes,
or public API compatibility, or when preparing a release.

[Extended verification](../.github/workflows/extended.yml) runs the standalone
consumers, generator smoke test and JVM pool snapshots on Java 21.
[Native Image smoke](../.github/workflows/native-smoke.yml) builds and tests
Hello and the pool consumer. Both workflows check the default branch nightly
at 10:17 UTC (2:17 AM PST or 3:17 AM PDT). Each skips its expensive jobs
if its last successful scheduled run covered the same commit. Manual runs always execute the checks.
Run both workflows on each [release candidate](../docs/releasing.md).

Run from the project root with JDK 21+, Maven and Python 3:

```sh
python3 scripts/verify-consumers.py
```

This builds and tests a temporary copy of the complete reactor, then deploys it
only to a temporary `file:` Maven repository. Local installation is skipped.
The staged artifacts include `xyz.pvrlabs:coilbase-parent` (POM), `coilbase-core`
`coilbase-jex` and `coilbase-jex-pac4j`. Consumers resolve each library and its
POM along with the shared parent POM.

Three standalone consumer projects are copied outside the producer reactor. Each
starts with its own empty Maven local repository and resolves the staged library
and parent POM, downloading other dependencies and plugins as needed:

- Core checks API access and the absence of Jex, Jackson and Avaje HTTP classes
  and runtime dependencies.
- Jex declares only `coilbase-jex` plus test-scoped JUnit. It starts a real HTTP
  endpoint using the default application base and verifies ISO-8601 JSON strings
  for `Instant`, `LocalDate` and `LocalDateTime`, with no direct Java time module
  dependency in the consumer.
- pac4j declares only `coilbase-jex-pac4j` plus test-scoped JUnit. It uses the
  transitive Jex and pac4j APIs to sign in and access a protected route backed
  by the transitive Caffeine session cache. The same application verifies that
  browser sessions and diagnostics Basic credentials grant access only to
  their respective routes. The Core and Jex dependency trees
  are also checked for the absence of the optional authentication stack.

Logs, staged artifacts, consumer caches, runtime dependency trees and a JSON
summary are retained under `target/consumer-verification/run-*`. These consumer
projects are verification fixtures, not reactor modules or published artifacts.

For an eventual release, deploy the **complete root reactor**, including its
parent POM. No Central repository or credentials are configured here. This check
establishes local Maven repository resolution; it does not claim publication or
validate Central credentials, signing or release requirements.

## Validation recorded 2026-11-05

The complete run passed on JDK 25: 51 producer tests and both standalone consumer
tests, with no failures, errors or skips. Both consumers resolved the parent POM
from the staged repository into separate initially empty Maven caches. Jex
received `jackson-datatype-jsr310:2.21.5` transitively and returned the expected
ISO-8601 strings for all three Java time types. Core's runtime tree remained Jdbi,
SLF4J API and GeAnTyRef only. Producer class files retained Java 17 (Core) and
Java 21 (Jex) bytecode targets. No remote artifacts were published.

## Optional pool isolation and footprint

After installing the local snapshot with `mvn install`, run from the repository root:

```sh
bash verification/pool/smoke.sh absent
bash verification/pool/smoke.sh 5.1.0
python3 verification/pool/snapshots.py
# On GraalVM with native-image installed
python3 verification/pool/snapshots.py native
```

Set `MVN=mvn-lite` to use the compact wrapper. The minimum version gets a JVM
compatibility run. Each snapshot command first runs the relevant functional
checks for each classpath, then launches a fresh server per scenario on the
same machine. The absent build excludes HikariCP. The 7.1.0 build serves both
the plain H2 and pooled H2 cases. Native builds collect tracing metadata in a
separate JVM and reuse each smoke executable for measurement. Executable sizes
include the smoke fixture and its test paths.

The absent-provider smoke also checks diagnostics authentication with synthetic
runtime credentials. It exercises startup without a choice, explicit opt-out,
and authenticated and denied requests. A second process uses a new password
and verifies that the previous password is rejected. The native workflow uses
the same no-fallback executable for both runs.

The JVM isolation check uses HotSpot class initialization logging in a separate
process with disabled, excluded and plain JDBC cases. It checks CoilBase and
Hikari class names only. A bytecode check guards against direct use of common
thread, scheduling and JDBC APIs in the two adapters. It cannot detect work
delegated through arbitrary helpers. Runtime checks count wrapper probes and
borrows, including under contention. The standalone consumer trees independently
verify that HikariCP stays off the transitive runtime classpath.

The driver measures launch to readiness (including one held H2 connection),
waits two seconds, then issues 50 sequential pool reads over loopback. Only
the server PID is sampled. Linux uses /proc status including VmHWM through
the final request. macOS uses ps and omits peak RSS. CI records each run in
the Actions step summary. Compare within a job, allowing for runtime warmup,
filesystem caching and runner noise. The active case includes the pool's own
costs. No measurement thresholds apply.

## Initial Native Image snapshots

The [successful CI run](https://github.com/PVRLabs/coilbase/actions/runs/50957782815) used GraalVM CE 25.0.2 on Linux x86_64 and HikariCP 7.1.0. One process per scenario held one H2 connection, stabilized for two seconds, and served 50 sequential diagnostics requests. These are informational snapshots, not resource guarantees or formal benchmarks.

| Metric | Hikari absent | Hikari unused | Hikari active |
| --- | ---: | ---: | ---: |
| Startup (ms) | 21 | 21 | 21 |
| Idle RSS (MiB) | 53.68 | 54.56 | 56.16 |
| Post-request RSS (MiB) | 56.82 | 57.75 | 59.31 |
| Peak RSS (MiB) | 56.82 | 57.75 | 59.31 |
| Idle threads | 5 | 5 | 6 |
| Post-request threads | 6 | 6 | 7 |
| Native executable (MiB) | 59.63 | 60.81 | 60.81 |
