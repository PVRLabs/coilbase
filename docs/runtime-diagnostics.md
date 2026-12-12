# Experimental runtime diagnostics

**Availability:** Since 0.2.0.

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

Follow the [Job Service walkthrough](../examples/job-service#troubleshoot-a-batch)
to distinguish pending work from failures and confirm progress across two reads.

## Register a contributor

Keep the registration returned during setup. For example, in Job Service the
constructor calls `diagnostics = enableDiagnostics(config)`. After creating the
worker in `registerRoutes`, the application registers its snapshot method.

```java
diagnostics.register("jobs", worker::snapshot);
```

Register by the end of `registerRoutes`. Active names are case-sensitive,
must match `[a-z][a-z0-9_-]*` and must be unique. Jex reserves `all` and all
built-in names, even when excluded or unavailable. Disabled diagnostics skip
validation and retain no suppliers. Keep any costly setup inside the supplier.

| Setting | Effect |
| --- | --- |
| `coilbase.diagnostics.enabled` | Set to `true` to activate the registry. |
| `coilbase.diagnostics.exclude` | Comma-separated names such as `threads,jobs` omit built-ins and application contributors from all reads. |
| `coilbase.diagnostics.app.name` | Overrides the application class's simple name. |
| `coilbase.diagnostics.app.version` | Overrides the package implementation version, which defaults to `unknown`. |

For environment variables, uppercase the key and replace dots with underscores,
for example `COILBASE_DIAGNOSTICS_APP_NAME`. See [typed configuration](application-configuration.md).

## Inspect a running application

1. Authorize the index and every subpath. Install the host filter during
   `registerRoutes` and test anonymous requests to the index, named routes and
   `all`. [JobApplication](../examples/job-service/src/main/java/pvrlabs/coilbase/example/jobs/JobApplication.java)
   protects every route on a loopback listener. Keep tokens out of URLs.
2. Start with `GET /diagnostics`. If a name is missing, check exclusions and
   registration. Unknown or excluded names return 404. A missing index can
   indicate disabled diagnostics.
3. Read the smallest relevant section. `application` includes identity, time
   and zone. `jvm` reports Java, uptime and processors. `memory` reports heap
   bytes (maximum −1 means undefined). `threads` counts live platform threads.
   `database-health` requires monitoring and a primary datasource. It returns
   `cachedStatus=unavailable` until the first sample and never initiates a probe.
4. Request `/diagnostics/all` when comparing multiple components during an
   investigation. It invokes every included supplier in alphabetical order.
   A null result or runtime exception produces `unavailable` for that section
   and leaves the others readable. A slow supplier delays the whole response.

Bound synchronous work and output. Prefer a small immutable snapshot with
allowlisted failure codes. Avoid raw exceptions, rows, JDBC URLs, credentials
and configuration dumps. Handlers set `Cache-Control: no-store`. Requests that
reach diagnostic handlers, including unknown names, are excluded from Jex
HTTP metrics. Earlier filter denials can still count. StatLite polling never
invokes diagnostic suppliers.

## Resource overhead

![After 40 requests, enabling and using diagnostics increased median RSS by 2,170 KiB on the JVM and 216 KiB in Native Image.](runtime-diagnostics-rss.svg)

The December 2026 check used a small Jex 3.7 application on an Intel Mac
running macOS 15.8.3, with Temurin 25.0.4.1 (`-Xmx128m`) and Oracle GraalVM
25.0.1 Native Image. Each configuration ran in six fresh JVM processes and
three fresh native processes. Baseline and disabled runs sent 40 readiness
requests. Enabled runs sent 40 requests across the diagnostics index,
`jobs`, `all`, and `memory` endpoints. The harness sampled process RSS two
seconds after the final response.

The **2,170 KiB JVM** and **216 KiB Native Image** increases are ballpark
estimates for these workloads. With diagnostics disabled, median RSS stayed
within 0.4% of baseline on both runtimes. Startup ranges overlapped. The
test application had a trivial supplier and no database or monitoring, and
the runs measured short-term memory use.
[CoilBase revision used for the measurement](https://github.com/PVRLabs/coilbase/commit/e6af450864458b7b6cd3ed0199ca2b012ea56a0d)
