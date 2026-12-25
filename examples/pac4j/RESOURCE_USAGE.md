# Task Tracker authentication resource usage

**Availability:** Unreleased (0.4.1-SNAPSHOT).

Under load, the full Task Tracker used **140.1 MiB** of process memory
(RSS), **22.0 MiB more (+18.6%)** than the baseline with authentication
disabled. The difference includes the example's additional routes and
generated controllers.

![Median loaded RSS per run. A and B overlap near 120 MiB. All three C runs are near 140 MiB.](loaded-rss.svg)

Each dot represents one JVM run. The right column shows the median of three runs.

- **A** omits the authentication dependencies.
- **B** adds them to the same baseline. Memory usage overlapped with A,
  and no authentication classes loaded in the diagnostic run.
- **C** runs the full example with an authenticated browser session.

Median login time was **66.8 ms**. A separate bcrypt check took **60.6 ms**
at cost 10. The workload used one account and in-memory H2 over loopback.

[Method, measurements and analysis script](https://github.com/PVRLabs/experiments/tree/main/java/coilbase/pac4j-resource-usage#task-tracker)
