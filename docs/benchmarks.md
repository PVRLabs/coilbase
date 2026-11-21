# Runtime comparisons

An **exploratory snapshot of complete applications**, not a formal framework
benchmark, universal ranking or measurement of CoilBase's own overhead. The
maintainer also authors CoilBase.

## Recorded snapshot — October–November 2026

**S:** matched five-stack quote/status/audit application (reads, inserts and atomic
status/audit writes). **M:** earlier Market Replay application (scheduled ingestion,
latest/history reads and browser UI). Neither includes portfolio editing.
Compare within each workload; S and M are different applications. S cells show
**run 1 / run 2**, in that order; M cells are single accepted runs. S used an
early CoilBase prototype whose API has since evolved; its results do not measure
the current preview.

[![Five-stack HotSpot workload RSS: two runs per stack, on a zero-based 0–200 MiB scale](hotspot-rss.svg)](https://pvrlabs.xyz/articles/five-java-stacks-512mb-vps.html#hotspot-fit-and-remaining-headroom)

Application RSS is the median within each synthetic workload run; it excludes
MariaDB and other host memory. Two runs do not establish confidence intervals.

| Workload | Application | Runtime / deployment | Startup / readiness (s) | Workload median app RSS (MiB) | HTTP p95 (ms) |
| --- | --- | --- | ---: | ---: | ---: |
| S | Spring Boot + Spring JDBC | HotSpot JDK 27, G1 | 7.425 / 8.653 | 180.6 / 187.9 | 7.56 / 6.10 |
| S | Javalin + CoilBase | HotSpot JDK 27, G1 | 3.063 / 2.920 | 135.6 / 120.9 | 6.74 / 6.07 |
| S | Micronaut Data JDBC | HotSpot JDK 27, G1 | 4.397 / 4.345 | 175.0 / 174.0 | 7.38 / 6.31 |
| S | Micronaut + CoilBase | HotSpot JDK 27, G1 | 4.248 / 5.275 | 166.5 / 167.6 | 7.22 / 7.49 |
| S | Jex + CoilBase | HotSpot JDK 27, G1 | 2.022 / 2.543 | 116.0 / 116.4 | 6.11 / 6.03 |
| S | Spring Boot + Spring JDBC | GraalVM Native Image JDK 25, Serial, `-O2`, Spring AOT | 0.172 / 0.273 | 84.0 / 85.0 | 5.34 / 6.26 |
| S | Javalin + CoilBase | GraalVM Native Image JDK 25, Serial, `-O2` | 0.078 / 0.172 | 59.2 / 58.3 | 4.93 / 5.80 |
| S | Micronaut Data JDBC | GraalVM Native Image JDK 25, Serial, `-O2` | 0.188 / 0.175 | 89.7 / 91.7 | 5.02 / 5.04 |
| S | Micronaut + CoilBase | GraalVM Native Image JDK 25, Serial, `-O2` | 0.211 / 0.212 | 82.4 / 81.8 | 5.35 / 5.43 |
| S | Jex + CoilBase | GraalVM Native Image JDK 25, Serial, `-O2` | 0.058 / 0.076 | 33.4 / 51.0 | 5.33 / 4.81 |
| M | Standard HotSpot A | Spring Boot, JDK 27, G1, ordinary executable JAR | 11.91 | 212.0 | 5.34 |
| M | Optimized HotSpot F | Spring Boot, JDK 27, G1, extracted layout + Spring AOT + trained JDK AOT cache | 3.789 | 186.9 | 5.54 |
| M | Oracle Native Image | Spring Boot, GraalVM JDK 25, Serial, optimization 2, Spring AOT | 0.183 | 107.0 | 4.84 |
| M | Javalin `javalin-002` | HotSpot JDK 27, G1, trained JDK AOT cache | 2.724 | 159.08 | 5.59 |
| M | Native `-Ob` (`native-001`) | Javalin, GraalVM JDK 25, Serial, quick-build | 0.112 | 59.41 | 4.03 |
| M | Native `-O2` (`native-o2-001`) | Javalin, GraalVM JDK 25, Serial | 0.113 | 65.50 | 4.34 |

App RSS is the median of samples **within each workload run**, not peak RSS, heap,
database memory or total host consumption. MiB = 1,048,576 bytes. HTTP p95 is
per run over successful workload requests; distributions are not pooled.
S readiness ends at a successful database-backed latest response (~100 ms polling);
M requires health UP plus three persisted quotes (~50 ms polling). Displayed
precision follows the source reports, not timing accuracy.

## Conditions and limits

Ubuntu 24.04 x86_64 local VMs: one vCPU, 512 MiB allocated RAM (~456 MiB
Linux-visible), no swap, app and MariaDB in the same budget; M also runs a Python
quote fixture. Hikari pool 1/4; MariaDB InnoDB/key/Aria caches 64/8/16 MiB, UTC,
normal durability. HotSpot: OpenJDK 27+35-2325/G1; native: Oracle GraalVM
25.0.4+7.1/Serial. All have an 80 MiB maximum heap guard; S also sets 16 MiB
initial heap. S HotSpot uses no framework AOT or trained cache.

Fresh app/schema state and warm storage precede 60 s idle, 120 s warm-up,
300 s workload and 60 s recovery. Offered load: 5 requests/s, four maximum in
flight, no retries. S repeats 8 reads, 1 insert, 1 status/audit transaction;
M alternates latest/history while ingestion continues. Each accepted run served
1,500 workload requests without errors/timeouts or OOM/swap. OS sampling is
approximately one second; latency includes host/SSH forwarding.

Two S runs and single M runs establish no confidence interval, capacity, minimum
RAM or long-term reliability. JDKs, collectors, framework AOT, monitoring,
dates/boots and OS patches differ. Some first-round S native runs overlapped
builder activity on the physical host; later runs had it stopped. Small latency
differences and `-Ob`/`-O2` ordering should not be generalized. Native compilation
also costs minutes: S generation took 6m27s–13m03s on a separate two-vCPU/6-GiB
builder, excluding packaging/tests.

## Spring Boot vs CoilBase preview 3 on 256 MiB Alpine

A separate [published experiment](https://github.com/PVRLabs/experiments/tree/main/java/coilbase-vps-256mb)
compared Spring Boot 4.1.1 with Spring JDBC against CoilBase 0.1.0-preview3
with Jex and Jdbi. Both implemented the same quote API using file-backed H2.
This is a whole-application comparison, not a measurement of CoilBase's
independent overhead. Each configuration had one accepted run.

| Metric | Spring JDBC | Jex + CoilBase preview 3 |
| --- | ---: | ---: |
| Database-backed readiness (s) | 9.35 | 2.42 |
| Median workload application RSS (MiB) | 125.97 | 94.81 |
| Minimum idle/load/recovery MemAvailable (MiB) | 43.22 | 79.15 |
| HTTP p95 (ms) | 9.45 | 6.12 |
| Correct workload requests | 1,500 / 1,500 | 1,500 / 1,500 |

The VM had one vCPU, 256 MiB allocated RAM and 512 MiB swap; both runs paged.
H2 runs inside the application, so its memory is included in app RSS. The
workload offered about five requests per second; latency includes the SSH
tunnel. A single run per stack does not establish repeatability, capacity or
minimum memory requirements. The experiment's evidence and reproduction guide
record the configuration, paging and other limitations. These results are not
directly comparable with the 512 MiB MariaDB studies above.

## Spring Boot vs CoilBase preview 3 on HotSpot and OpenJ9 (256 MiB Debian)

A separate [published experiment](https://pvrlabs.xyz/java-performance/experiments/openj9-vs-hotspot-256mb.html)
repeated the same quote API comparison on Java 25 under two JVMs: Temurin
(HotSpot) and IBM Semeru (Eclipse OpenJ9 0.63.0). The applications were the
packaged jars from the Alpine experiment bundle: Spring Boot 4.1.1 with Spring
JDBC and Jex + CoilBase 0.1.0-preview3, with file-backed H2 and a Hikari pool.
The guest had one vCPU, 256 MiB allocated RAM and a 512 MiB swapfile. Each
configuration had one accepted load run, and the guest was not rebooted between
runs.

| Metric | Spring JDBC, HotSpot | Spring JDBC, OpenJ9 | Jex + CoilBase, HotSpot | Jex + CoilBase, OpenJ9 |
| --- | ---: | ---: | ---: | ---: |
| Cold readiness (s) | 10 | 21 | 3 | 8 |
| Idle RSS + swap (MiB) | 184.8 | 103.3 | 90.6 | 79.6 |
| Load RSS + swap (MiB) | 189.2 | 141.3 | 92.8 | 89.9 |

CoilBase's footprint advantage over Spring Boot held on both JVMs. Under load,
Spring Boot used about twice CoilBase's RSS plus swap sum on HotSpot and about
1.6 times on OpenJ9. OpenJ9 narrowed the gap by cutting Spring Boot's swap use
from 70.6 to 19.4 MiB, while CoilBase's own load-time footprint was nearly
identical across JVMs. Cold readiness was slower on OpenJ9 (8 seconds for
CoilBase, 21 for Spring Boot); a second CoilBase start with a warm shared class
cache matched HotSpot's 3-second readiness.

RSS and swap are separate nine-sample medians of the process's `VmRSS` and
`VmSwap`; their sum is a rough accounting indicator, not physical RAM occupied.
Spring Boot's swap means its load-time RSS does not represent its full memory
requirement. The OpenJ9 CoilBase columns are the cold-cache run; the warm rerun
covered idle only (73.7 MiB idle sum, 3-second readiness). These numbers are not
comparable with the 512 MiB MariaDB snapshot above or the Alpine results, which
used an explicit Serial GC, a rebooted guest and a longer mixed workload. The
[experiment record](https://github.com/PVRLabs/experiments/tree/main/java/coilbase-debian-256)
contains the method and captured data.

## PetClinic and AOT caching

In a separate PetClinic experiment, Spring Boot's combined Spring AOT and JDK
cache reduced median database-backed readiness from 24.53 to 6.98 seconds
(71.6%) and quiet RSS from 286.54 to 247.65 MiB (13.6%). CoilBase's JDK cache
reduced readiness from 4.00 to 2.04 seconds (48.9%) and RSS from 130.44 to
112.84 MiB (13.5%). These are medians from three launches per configuration.
Training, assembly, deployment and compatibility validation add work, so we
prefer conventional HotSpot for its simpler workflow. The [PetClinic AOT article](https://github.com/ejboy/coilbase-petclinic/blob/main/docs/aot-experiment.md)
has the ranges, conditions and rationale.

## Sources and future updates

S comprises two accepted HotSpot runs per stack on October 30 and two native
runs per stack completed by November 4, 2026. The [published summaries and
verification script](https://github.com/PVRLabs/experiments/tree/main/java/coilbase-framework-comparison)
contain the per-run metrics and recorded validation results. They do not include
raw captures or a complete reproduction package. The [related article](https://pvrlabs.xyz/articles/five-java-stacks-512mb-vps.html) discusses the results and implementation tradeoffs.

Published M results and methods:
[Spring Boot A/F](https://github.com/PVRLabs/experiments/blob/main/spring/boot-jdk27/README.md),
[Spring Boot Native Image](https://github.com/PVRLabs/experiments/blob/main/spring/boot-jdk27/oracle-native-image/README.md),
[Javalin HotSpot](https://github.com/PVRLabs/experiments/blob/main/javalin/market-replay-jdk27/README.md),
[Javalin Native Image](https://github.com/PVRLabs/experiments/blob/main/javalin/market-replay-native/README.md).
Other database/persistence follow-ups, monitoring runs and development-host smokes
are outside this runtime snapshot.

This URL is the permanent comparison reference. A dedicated formal benchmark can
replace or supplement this snapshot here, with its own method, application
identity and evidence links.
