# CoilBase 0.1.0

CoilBase 0.1.0 is the first stable release of its Java libraries for explicit
repositories and transactions.

- `coilbase-core` requires Java 17 or later and provides Jdbi-based repository
  contexts, synchronous transactions, dialect-specific SQL selection, and
  optional monitoring helpers. `TestRepositoryContext` is included in Core.
- `coilbase-jex` requires Java 21 or later and provides an optional Avaje Jex
  application lifecycle, JSON, error handling, classpath static resources,
  and StatLite monitoring.
- Automatic database health sampling starts after Jex starts. The
  [StatLite guide](docs/statlite-monitoring.md) records a five-minute workload
  and database outage and recovery check with Market Replay Portfolio.

## Compatibility

The supported surface is the documented public API in Core and Jex, including
the protected hooks on `CoilBaseJexApplication`. Patch releases in the 0.1
series aim to preserve source and behavioral compatibility. A later 0.x minor
release may change the API. The changelog will describe breaking changes and
migration steps.

Preview 5 users can update both CoilBase coordinates to 0.1.0 without changing
their CoilBase calls. Jex now uses Jackson 2.22.4. Applications that manage
Jackson versions should align their Jackson 2.x dependencies.

See the [README](README.md) for Maven and Gradle coordinates and the
[release procedure](docs/releasing.md) for publication steps.
