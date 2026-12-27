# CoilBase 0.4.0

## Upcoming changes

### Optional pac4j authentication for Jex

**Availability:** Unreleased (0.5.0-SNAPSHOT).

Add `coilbase-jex-pac4j` for browser login, logout, CSRF protection and
stateless Bearer authentication. See the [pac4j guide](docs/pac4j.md)
and [Task Tracker example](examples/pac4j).

### Jex application lifecycle listeners

**Availability:** Unreleased (0.5.0-SNAPSHOT).

Use `app.lifecycle()` to register `beforeStart`, `afterStart` and `onShutdown`
callbacks or pass an `ApplicationLifecycle.Listener` to `addListener`.
Shutdown callbacks run in reverse order before the datasource closes,
including on startup failure.
See [Application lifecycle listeners](docs/application-lifecycle.md).

### Fixed credentials for Jex routes

**Availability:** Unreleased (0.5.0-SNAPSHOT).

Register `BasicAuth` or `BearerAuth` directly as a Jex filter on each protected
path. Job Service now requires a token matching RFC 6750 syntax. See
[fixed credentials with Jex filters](docs/application-security.md#fixed-credentials-with-jex-filters).

### Diagnostics authentication

**Availability:** Unreleased (0.5.0-SNAPSHOT).

Enabled diagnostics require an explicit startup choice. Add
`.basicAuth(username, password)` to `enableDiagnostics()`, or use
`.basicAuthDisabled()` when existing access controls protect all diagnostic
routes. See [runtime diagnostics](docs/runtime-diagnostics.md#configure-diagnostics-authentication).

## Breaking change to experimental diagnostics

The `coilbase-jex` module now exposes two experimental types in
`pvrlabs.coilbase.diagnostics`. Use `Diagnostics` for settings and call
`diagnosticRegistry().register(name, supplier)` at any time. Each application owns its
registry, so applications can reuse names without sharing suppliers.
Registrations made after startup appear on subsequent requests.
Each application enables diagnostics and configures its built-ins independently.

Replace `enableDiagnostics(config)` and registration on its return value
with application-owned activation and separate registration.

```java
// Before startup
if (config.bool("jobs.diagnostics", "JOBS_DIAGNOSTICS", false)) {
    enableDiagnostics().memoryEnabled(false);
}

// In registerRoutes()
diagnosticRegistry().register("jobs", worker::snapshot);
```

Use `enableDiagnostics()` for all defaults. Remove the old
`coilbase.diagnostics.*` settings. See the [migration notes](CHANGELOG.md)
and [diagnostics guide](docs/runtime-diagnostics.md).

# CoilBase 0.3.0

Jex can report primary HikariCP pool status and connection gauges through `/diagnostics/database-pool`. Diagnostics are opt-in and applications must protect the routes. The HikariCP dependency remains optional. Sampling does not initialize lazy pools, acquire connections or execute SQL. See the [runtime diagnostics guide](https://github.com/PVRLabs/coilbase/blob/0.3.0/docs/runtime-diagnostics.md).

The JVM consumer was tested with HikariCP 5.1.0 and 7.1.0. GraalVM Native Image verification used HikariCP 7.1.0 with tracing-agent metadata. This release also guards exception cause traversal and improves diagnostics reliability. CI captures informational resource snapshots.

## Upgrading from 0.2.0 or 0.2.1

Upgrade Core and Jex together to 0.3.0. Pool diagnostics are available when diagnostics are enabled and a primary datasource exists. Protect `/diagnostics` and its subpaths with application access controls. HikariCP remains an application dependency. Changes introduced in 0.2.1 include the initializer and process CPU metrics.
