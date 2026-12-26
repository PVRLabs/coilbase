# Experimental runtime diagnostics

**Availability:** Since 0.2.0.

Application-level runtime diagnostics give developers and AI coding agents
on-demand, plain-text snapshots of built-in JVM information and custom
application components when investigating a running application.

The Jex integration provides diagnostics independently of
[StatLite monitoring](statlite-monitoring.md). Use the published Jex dependency
from the [installation instructions](../README.md#installation). Diagnostics
default to off.
Protect both `/diagnostics` and its subpaths before exposing them. Suppliers can
expose sensitive application state.

## Enable diagnostics

**Availability:** Since 0.4.0.

The experimental `Diagnostics` and `DiagnosticRegistry` types live in
`pvrlabs.coilbase.diagnostics` in the `coilbase-jex` module.
This API requires 0.4.0 or later. For 0.3.0 see the
[released guide](https://github.com/PVRLabs/coilbase/blob/0.3.0/docs/runtime-diagnostics.md).

In 0.4.0, call `app.enableDiagnostics()` once before startup for all defaults. For the current development version, also configure authentication as shown below.
Applications decide whether to call it. To customize the defaults, pass
booleans directly. All three settings default to true and freeze when
`start()` begins.

```java
if (config.bool("jobs.diagnostics", "JOBS_DIAGNOSTICS", false)) {
    app.enableDiagnostics()
        .memoryEnabled(false)
        .databaseHealthEnabled(true)
        .databasePoolEnabled(true);
}
```

The application, JVM and threads entries are always present when enabled.
Application identity uses the class's simple name and package implementation
version (or `unknown`). Disabling a diagnostic leaves monitoring unchanged.
When disabled, the application installs no diagnostics routes.
With diagnostics enabled, `GET /diagnostics` lists available paths without
collecting data. Read one contributor with `GET /diagnostics/memory` or
request every contributor with `GET /diagnostics/all`. Suppliers run on
request threads and must be thread-safe.

Run Job Service, a background job processing example, and follow its
[troubleshooting walkthrough](../examples/job-service#troubleshoot-a-batch) to
distinguish pending work from failures and confirm progress across two reads.

## Configure diagnostics authentication

**Availability:** Unreleased (0.4.1-SNAPSHOT).

When upgrading from 0.4.0, choose authentication whenever you enable diagnostics.
Call exactly one of `basicAuth(username, password)` or `basicAuthDisabled()`
before startup. Startup fails if the choice is missing.

```java
if (config.bool("jobs.diagnostics", "JOBS_DIAGNOSTICS", false)) {
    app.enableDiagnostics().basicAuth(
        config.required("jobs.diagnostics.username", "JOBS_DIAGNOSTICS_USERNAME"),
        config.required("jobs.diagnostics.password", "JOBS_DIAGNOSTICS_PASSWORD"));
}
```

Use `basicAuthDisabled()` only when application or proxy access controls protect
every diagnostic route. Application filters still run first. Scope application
Bearer filters to their own endpoints so browsers and curl can use Basic on
diagnostics. Job Service demonstrates both guards.

Use dedicated secrets and HTTPS on every untrusted hop. Redact Authorization
headers from logs and traces. Basic credentials are reversible, and clients may
reuse them on the same origin. To rotate credentials, update the application
secret and restart every instance. CoilBase normalizes configured credentials
to NFC and expects clients to send NFC UTF-8 with standard padded Base64.
Passwords can contain colons and retain leading and trailing spaces.

For explicit application route opt-in, create a
`pvrlabs.coilbase.jex.BasicAuth` with a realm and dedicated credentials.

```java
var guard = new BasicAuth("operator", username, password);
jex.get("/operator", ctx -> {
    if (guard.authorize(ctx)) ctx.text("Operator endpoint");
});
```

## Register a contributor

**Availability:** Since 0.4.0.

Each application owns a registry. Job Service calls
`diagnosticRegistry().register("jobs", worker::snapshot)` in `registerRoutes`.
Two applications can both register `jobs`. Each serves only its own worker's
snapshot at `GET /diagnostics/jobs`.

A component can also accept the registry through its constructor. Create it
with `new Importers(diagnosticRegistry())` and call `add` whenever an importer
becomes available, including after startup.

```java
import pvrlabs.coilbase.diagnostics.DiagnosticRegistry;

final class Importers {
    private final DiagnosticRegistry diagnostics;

    Importers(DiagnosticRegistry diagnostics) {
        this.diagnostics = diagnostics;
    }

    void add(String name, Importer importer) {
        diagnostics.register("import-" + name, importer::snapshot);
    }
}
```

Entries last for the application's lifetime. Names must match
`[a-z][a-z0-9_-]*` and be unique within the registry. Built-in names and
`all` are reserved. Registration works even when diagnostics are disabled.
In that case the application exposes no diagnostics routes and never invokes
the suppliers.

Each request reads an immutable copy of the current registrations via
`snapshot()`. Registration and listing never invoke suppliers. Named and
aggregate requests can run concurrently, so suppliers must be thread-safe.

## Inspect a running application

1. Authorize the index and every subpath. Install the host filter during
   `registerRoutes` and test anonymous requests to the index, named routes and
   `all`. [JobApplication](../examples/job-service/src/main/java/pvrlabs/coilbase/example/jobs/JobApplication.java)
   protects every route on a loopback listener. Keep tokens out of URLs.
2. Start with `GET /diagnostics`. If a name is missing, check settings and
   registration. Unknown or disabled names return 404. A missing index can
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
with the same application filter. Use [the pool setting](#enable-diagnostics)
`databasePoolEnabled(false)` to skip detection and omit it from all three.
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

A local JVM check with Job Service paused and a two-connection pool measured
median loopback request times of 0.82 ms for the index and 0.70 ms for the
pool endpoint (10 warmups then 50 authenticated reads each). These single-run
HTTP timings include client and server work and cannot isolate getter cost.

For Native Image, the [consumer smoke script](../verification/pool/smoke.sh)
runs each configuration under the GraalVM 25.0.2 tracing agent before compiling
with its generated metadata. Neither tested HikariCP jar contains embedded
`META-INF/native-image` metadata. The tests use agent-generated metadata, so minimum required metadata has not
been established. Exercise your own datasource, wrappers and driver with the
agent before building.
