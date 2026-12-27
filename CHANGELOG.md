# Changelog

## Unreleased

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

## 0.4.0

### Breaking change to Jex diagnostics

**Availability:** Since 0.4.0.

Replace `var diagnostics = enableDiagnostics(config)` and
`diagnostics.register("jobs", worker::snapshot)` with application-owned
activation and separate registration.

```java
// Before start()
if (config.bool("jobs.diagnostics", "JOBS_DIAGNOSTICS", false)) {
    enableDiagnostics().memoryEnabled(false);
}

// During registerRoutes(), after creating the worker
diagnosticRegistry().register("jobs", worker::snapshot);
```

Each application owns its registry. Register contributors before or after
startup. Names are unique within the application and entries last for its
lifetime.

Use `enableDiagnostics()` alone for all defaults. CoilBase no longer reads
`coilbase.diagnostics.*` properties or environment equivalents. Replace
exclusions with [typed settings](docs/runtime-diagnostics.md#enable-diagnostics)
or conditional custom registration. Application identity now comes from
the application class and package. Job Service replaces
`COILBASE_DIAGNOSTICS_ENABLED` with `JOBS_DIAGNOSTICS`.

## 0.3.0

### Added

- Optional HikariCP primary datasource diagnostics expose pool status and gauges on demand. JVM consumers were tested with HikariCP 5.1.0 and 7.1.0 and Native Image consumers with 7.1.0. The dependency is not transitive and reads do not start lazy pools or acquire connections.

### Fixed

- Guard exception cause traversal against cycles and cache the diagnostics index. Concurrent pool reads disable a failing adapter safely and log linkage failures once.

### Verification and maintenance

- Add standalone dependency isolation checks and informational JVM and Native Image resource snapshots in CI. Isolate H2 test databases.

See 0.2.1 below for the initializer and process CPU metrics added since 0.2.0.

## 0.2.1

- StatLite monitoring reports process CPU usage in logical cores when supported by the JVM. The first snapshot omits the metric.
- Added an application initializer for creating standalone CoilBase projects.

## 0.2.0

### Added

- [Jex runtime diagnostics](docs/runtime-diagnostics.md) provide
  on-demand plain-text snapshots of JVM, memory, thread and application state.
  Use the registration returned by `app.enableDiagnostics(config)` to add
  named `Supplier<String>` contributors. Diagnostics default to off and can
  be enabled independently of monitoring with `coilbase.diagnostics.enabled=true`.
- Core's optional [`ConfigProperties`](docs/application-configuration.md) reads
  typed settings from system properties and environment variables with defaults
  and validation. Hello CoilBase can check its port and pool size with
  `--check-config` before opening a database connection or starting HTTP.
- Jex prints a one-line banner to standard output by default, including the
  CoilBase version when available. Call `disableBanner()` before `start()`
  to suppress it.

### Changed

- Upgrade Avaje Jex and Jex static content to 3.7. Hello CoilBase uses
  Avaje HTTP API and controller generator 3.13.

### Fixed

- Jex monitoring now counts explicit error statuses on empty responses,
  including 404s, even when Jex sends headers after the filter returns.

- If scheduling database health checks fails after startup, CoilBase stops
  Jex, cleans up owned resources and rethrows the original failure.
- Metrics and transaction setup use private locks to avoid contention with
  application code synchronizing on shared objects.

### Documentation

- [Job Service](examples/job-service) demonstrates a transactional H2 worker,
  protected runtime diagnostics and StatLite monitoring. The walkthrough
  covers paused work, progress and safe failure summaries.

- New [LangChain4j](docs/langchain4j.md) and [OAuth2](docs/oauth2.md) guides
  show how to wire optional integrations in application code.

## 0.1.0

- First stable release of Core and the optional Avaje Jex integration.
- Start automatic database health checks after Jex completes startup.
- Document StatLite collection and database recovery using Market Replay Portfolio.
- Update Jackson to 2.22.4 and the test and example dependencies to H2 2.5.252,
  HikariCP 7.1.0, and Javalin 7.2.4.

## [0.1.0-preview5](https://github.com/PVRLabs/coilbase/releases/tag/0.1.0-preview5) — 2026-11-15

### Added

- Jex monitoring automatically reports cached primary datasource health when a
  datasource is configured, independently of application status.
- An optional slow integration test verifies collection and health reporting
  through a running StatLite instance.

### Changed

- Improved deployment and monitoring documentation and packaged the Hello
  application as a runnable distribution.

## [0.1.0-preview4](https://github.com/PVRLabs/coilbase/releases/tag/0.1.0-preview4) — 2026-11-09

### Added

- `CoilBaseJexApplication.enableStaticResources()` serves classpath `/static/` at the HTTP root.
  Static serving is disabled by default. See [static resources](docs/comparison-with-spring-boot.md#static-resources).

## [0.1.0-preview3](https://github.com/PVRLabs/coilbase/releases/tag/0.1.0-preview3) — 2026-11-06

### Breaking changes

- `RepositoryContext` is now an interface; replace constructor calls with
  `RepositoryContext.create(...)` or construct `JdbiRepositoryContext` directly.

### Added and changed

- Added `TestRepositoryContext` for database-free, handle-free transactional
  callbacks in service unit tests. Real database tests remain necessary for SQL,
  rollback and isolation behavior.
- Split Hello tests into repository-only unit tests, H2 persistence tests and HTTP
  integration tests; updated examples and consumer fixtures for preview3.

## [0.1.0-preview2](https://github.com/PVRLabs/coilbase/releases/tag/0.1.0-preview2) — 2026-11-06

### Added

- `RepositoryContext` constructors accepting a `DataSource`, with optional
  `Dialects` or string dialect selection. Applications can now create a context
  with `new RepositoryContext(dataSource)` without constructing Jdbi explicitly.
  Existing Jdbi constructors remain available.

### Changed

- `CoilBaseJexApplication` uses the new DataSource constructors internally.
- Datasource configuration examples and consumer fixtures use the DataSource-first
  API and target preview2.
- Added a repeatable artifact release procedure in [docs/releasing.md](docs/releasing.md).

### Migration from preview1

- Removed automatic reflective `dispose()` calls for H2 `JdbcConnectionPool`.
  `CoilBaseJexApplication` still closes primary datasources implementing
  `AutoCloseable` on shutdown or startup failure. Applications using a datasource
  that does not implement `AutoCloseable` must arrange its cleanup explicitly.
  See [database configuration](docs/database-configuration.md) for examples.

## [0.1.0-preview1](https://github.com/PVRLabs/coilbase/releases/tag/0.1.0-preview1) — 2026-11-05

- Initial preview of `coilbase-core`: Jdbi-based repository contexts, transactions,
  optional dialect-specific SQL selection, and monitoring helpers; requires Java 17.
- Initial preview of `coilbase-jex`: application lifecycle, JSON, error handling,
  and optional StatLite endpoint integration; requires Java 21.
