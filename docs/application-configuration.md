# Application configuration

Configuration is plain Java owned by the application. CoilBase requires no
configuration model or DI container; applications can organize configuration
however they prefer.

Applications can use these patterns today:

- Group related configuration values in an application-owned record such as
  `AppConfig`, with factories such as `development()`, `testing()` and `production()`.
- Choose values at the entrypoint and keep environment-specific decisions out of services.
- Construct dependencies explicitly through constructors.
- Replace the primary datasource in tests through the existing `createPrimaryDataSource()` hook.

## Planned property convenience API

CoilBase plans an optional, dependency-free `ConfigProperties` helper in Core.
The API is not yet shipped, and signatures remain subject to review. Direct
construction and property lookups with ordinary Java remain fully supported.

The proposed helper would resolve, convert and validate individual properties
when an application requests them. An application could use it for selected
values in a record factory and supply the remaining values directly. Factories
such as `development()`, `testing()` and `production()` would remain application
code, as would constraints involving more than one property. The design uses
explicit calls and keeps record construction independent of property resolution.

The initial scope covers defaulted and required strings, integers with optional
bounds, lowercase `true` and `false` booleans, and whole-string patterns. Validation fails immediately
for a supplied invalid value or a constrained default that violates its
constraint. Errors identify the property and expected constraint while keeping
input values and parser exception details private.

The planned precedence is application-provided overrides, JVM system properties,
explicitly named environment variables, then defaults. A supplied empty value
takes precedence and is subject to the property's constraints. Overrides apply
when constructing configuration. Reconfiguring an existing datasource or server
requires application lifecycle code.
Applications can offer a `--check-config` deployment check at their entrypoint
by calling their usual configuration factory and exiting before resource creation.

For capabilities available today, see [Database configuration](database-configuration.md)
and the lifecycle hooks in
[`CoilBaseJexApplication`](../coilbase-jex/src/main/java/pvrlabs/coilbase/jex/CoilBaseJexApplication.java).
