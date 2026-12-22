# Experimental runtime diagnostics

**Availability:** Since 0.2.0.

Application-level runtime diagnostics give developers and AI coding agents
on-demand, plain-text snapshots of built-in JVM information and custom
application components when investigating a running application.

The Jex integration provides diagnostics independently of
[StatLite monitoring](statlite-monitoring.md). Use the published Jex dependency
from the [installation instructions](../README.md#installation). Diagnostics
default to off.
Before enabling them, protect both `/diagnostics` and its subpaths with your
application's access controls. Suppliers can expose sensitive application state.

Call `app.enableDiagnostics(config)` before startup with a `ConfigProperties`
instance. Set `coilbase.diagnostics.enabled=true` to install the routes.
When disabled, registration discards suppliers and installs no routes.
With diagnostics enabled, `GET /diagnostics` lists available paths without
collecting data. Read one contributor with `GET /diagnostics/memory` or
request every contributor with `GET /diagnostics/all`. Suppliers run on
request threads and must be thread-safe.

Run Job Service, a background job processing example, and follow its
[troubleshooting walkthrough](../examples/job-service#troubleshoot-a-batch) to
distinguish pending work from failures and confirm progress across two reads.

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

After 40 requests, diagnostics added about **2 MB** of resident memory on the
JVM (baseline **82 MiB**) and **216 KiB** in Native Image (baseline **15 MiB**).
[Footprint report and methodology](https://github.com/PVRLabs/experiments/tree/main/java/coilbase/runtime-diagnostics/footprint)

## Primary database pool

**Availability:** Since 0.3.0.

With a primary datasource, Jex registers `GET /diagnostics/database-pool`
independently of monitoring. Protect the index, named routes and aggregate
with the same application filter. Add `database-pool` to
`coilbase.diagnostics.exclude` to skip detection and omit it from all three.
Without a primary datasource the named route also returns 404.

Jex checks once at startup for HikariCP directly or through JDBC
`isWrapperFor` and `unwrap`. Applications supply their own pool dependency.
The minimum supported HikariCP version is 5.1.0 on Jex's Java 21+ baseline.
JVM consumer checks passed with 5.1.0 and 7.1.0. Native Image consumer checks
passed with 7.1.0. HikariCP 5.1.0 has not been verified with Native Image.

Registered contributors return HTTP 200. Identified pools include
`provider=HikariCP`. Interpret `status` as follows.

| Status | Meaning |
| --- | --- |
| `running` | Readable pool statistics. Check `waiting` alongside `active`, `idle`, `total` and `max` for contention. |
| `uninitialized` | The pool has no statistics bean yet. Reading diagnostics leaves lazy startup intact. |
| `closed` | The datasource has been closed. |
| `unsupported` | No compatible pool was found, including failed JDBC unwraps or incompatible class loaders. |
| `unavailable` | Detection or sampling failed. A linkage failure logs one warning and disables collection for this application instance. |

Only running pools report gauges. Each getter observes a different instant,
so active and idle counts need not add up to total. Counting connections can
take longer with larger pools. Named and aggregate reads use the public pool
API without JMX registration, SQL, connection acquisition or background polling.
The index does no sampling. Cached database health remains independent.

For Native Image, the [consumer smoke script](../verification/pool/smoke.sh)
runs each configuration under the GraalVM 25.0.2 tracing agent before compiling
with its generated metadata. Neither tested HikariCP jar contains embedded
`META-INF/native-image` metadata. The tests use agent-generated metadata, so minimum required metadata has not
been established. Exercise your own datasource, wrappers and driver with the
agent before building.
