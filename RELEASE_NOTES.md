# CoilBase 0.5.0

### Optional pac4j authentication for Jex

**Availability:** Since 0.5.0.

Add `coilbase-jex-pac4j` for browser login, logout, CSRF protection and
stateless Bearer authentication. See the [pac4j guide](docs/pac4j.md)
and [Task Tracker example](examples/pac4j).

### Jex application lifecycle listeners

**Availability:** Since 0.5.0.

Use `app.lifecycle()` to register `beforeStart`, `afterStart` and `onShutdown`
callbacks or pass an `ApplicationLifecycle.Listener` to `addListener`.
Shutdown callbacks run in reverse order before the datasource closes,
including on startup failure.
See [Application lifecycle listeners](docs/application-lifecycle.md).

### Fixed credentials for Jex routes

**Availability:** Since 0.5.0.

Register `BasicAuth` or `BearerAuth` directly as a Jex filter on each protected
path. Job Service now requires a token matching RFC 6750 syntax. See
[fixed credentials with Jex filters](docs/application-security.md#fixed-credentials-with-jex-filters).

### Diagnostics authentication

**Availability:** Since 0.5.0.

Enabled diagnostics require an explicit startup choice. Add
`.basicAuth(username, password)` to `enableDiagnostics()`, or use
`.basicAuthDisabled()` when existing access controls protect all diagnostic
routes. See [runtime diagnostics](docs/runtime-diagnostics.md#configure-diagnostics-authentication).
