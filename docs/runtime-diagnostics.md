# Experimental runtime diagnostics

**Availability:** Unreleased (0.2.0-SNAPSHOT).

The published 0.1.0 artifacts do not include diagnostics. To try them, build
the development checkout with `mvn install` and use its `coilbase-jex` version.

Jex applications can expose plain-text snapshots independently of
[StatLite monitoring](statlite-monitoring.md). Diagnostics default to off.
Before enabling them, protect both `/diagnostics` and its subpaths with your
application's access controls. Suppliers can expose sensitive application state.

Call `app.enableDiagnostics(config)` before startup with a `ConfigProperties`
instance. Set `coilbase.diagnostics.enabled=true` to install the routes.
When disabled, registration discards suppliers and installs no routes.
With diagnostics enabled, `GET /diagnostics` lists available paths without
collecting data. Read one contributor with `GET /diagnostics/memory` or
request every contributor with `GET /diagnostics/all`. Suppliers run on
request threads and must be thread-safe.

## Runtime Overhead

In this small application, median resident memory after diagnostic reads
was **2,170 KiB higher on the JVM** and **216 KiB higher in Native Image**
than after the same number of readiness requests. Disabled-mode median
memory stayed within 0.4% of baseline on both runtimes. The startup results
do not establish a reliable speedup or slowdown.

Each cell shows the median and, in parentheses, the difference from that
runtime's baseline. RSS is the process resident set size, including memory
outside the Java heap. Differences use unrounded medians.

| Runtime | Mode | Startup (ms) | Idle RSS (KiB) | RSS after 40 requests (KiB) |
| --- | --- | ---: | ---: | ---: |
| JVM | Baseline | 488.0 | 81,892 | 83,588 |
| JVM | Disabled | 481.8 (−6.2) | 81,708 (−184) | 83,448 (−140) |
| JVM | Enabled | 489.2 (+1.2) | 82,288 (+396) | 85,758 (+2,170) |
| Native Image | Baseline | 29.64 | 13,608 | 15,096 |
| Native Image | Disabled | 26.52 (−3.12) | 13,564 (−44) | 15,052 (−44) |
| Native Image | Enabled | 29.15 (−0.49) | 13,692 (+84) | 15,312 (+216) |

### Environment and method

The December 2026 run used [CoilBase e6af450](https://github.com/PVRLabs/coilbase/commit/e6af450864458b7b6cd3ed0199ca2b012ea56a0d)
and Avaje Jex 3.7 on macOS 15.8.3, Intel Core i9-9980HK (x86-64).
The JVM was Temurin 25.0.4.1 with `-Xmx128m`. The native executable used
Oracle GraalVM 25.0.1+8.1, agent-collected reachability metadata, default
optimization and default runtime heap sizing.

The application had one readiness route, no database and no monitoring.
Each runtime used the same artifact for all three modes. Baseline omitted
the diagnostics API call. Disabled and enabled both constructed explicit
configuration and registered a `jobs` supplier returning `pending=3`.
Only the enabled configuration installed diagnostic routes.

Each mode ran in **six fresh JVM processes and three fresh native processes**.
Launch order rotated across repetitions. A separate initial native smoke run
was excluded. Startup ran from process launch through the first successful
HTTP readiness response. The harness sampled RSS with `ps` two seconds later,
sent 40 sequential loopback requests and sampled RSS again two seconds after
the final response.

Baseline and disabled runs requested readiness 40 times. Enabled runs repeated
a four-request sequence ten times, reading the index, `jobs`, `all` and
`memory`. The after-request differences include management bean initialization,
formatting and response size. They compare two workloads and cannot be used
to infer a per-request allocation cost.

### Variability and limits

JVM startup ranged from 455–500 ms at baseline, 464–612 ms disabled and
462–531 ms enabled. Native startup ranged from 26–49 ms, 26–29 ms and
29–30 ms respectively. The ranges overlap. The lower disabled medians
are consistent with run-to-run variation. For example, baseline idle RSS
alone spanned 908 KiB on the JVM and 156 KiB in Native Image, exceeding
the observed disabled-mode differences.

These short local runs left OS caches uncontrolled. They do not establish
statistical significance, peak or sustained memory use, or the cost of
real application suppliers. The native executable contained all three modes,
so the comparison cannot quantify image size savings from omitting diagnostics.
