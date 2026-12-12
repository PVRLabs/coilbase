# CoilBase 0.2.0

Core adds optional [typed configuration](docs/application-configuration.md).
Jex adds opt-in [runtime diagnostics](docs/runtime-diagnostics.md). The
[Job Service](examples/job-service) demonstrates protected diagnostics,
transactional background work, and StatLite monitoring. See the
[changelog](CHANGELOG.md#020) for the full list of changes.

## Upgrading from 0.1.0

- Upgrade Core and Jex together. Core requires Java 17 or later and Jex
  requires Java 21 or later. Align explicitly managed Avaje Jex and Jex
  static-content dependencies with 3.7. Hello uses Avaje HTTP API and
  controller generator 3.13.
- Jex prints a startup banner to stdout by default. If a launcher parses
  stdout, allow for the new line or call `disableBanner()` before `start()`.
- Check custom subclasses of `CoilBaseJexApplication` for methods matching
  the new final `disableBanner()` and `enableDiagnostics(ConfigProperties)`
  methods. Rename colliding methods and recompile subclasses before deployment.
- Jex now counts explicit error statuses on empty responses. Dashboards and
  alerts that count these responses may show more errors after the upgrade.
- Experimental diagnostics default to disabled. If enabled, protect the route
  with application authorization and limit access to trusted operators.
- When upgrading a deployment based on Hello, review launcher arguments and
  settings. Unknown arguments produce a usage error, and invalid typed settings
  fail validation. Run the packaged application with `--check-config` to
  validate the port and pool size before starting HTTP or opening a database.

The supported API includes documented public APIs in Core and Jex and the
protected hooks on `CoilBaseJexApplication`. Patch releases aim to preserve
source and behavioral compatibility within a minor series. Later 0.x minor
releases may change the API.

See the [README](README.md#installation) for Maven and Gradle installation.
