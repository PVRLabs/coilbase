# Development Principles

These principles guide contributors evolving CoilBase. They capture the constraints
behind its design; current libraries, versions and experiment results are choices
or evidence, not permanent requirements. See the [README](../README.md) for the
current API and supported behavior.

## Selective Spring Boot feature parity

CoilBase aims for selective feature parity with Spring Boot where it provides
meaningful developer convenience. The goal is comparable practical capabilities
through APIs, programming models and implementation choices that fit CoilBase.

Prefer explicit, lightweight implementations that preserve application ownership,
predictable behavior and low resource overhead. Introduce framework-level
conveniences where they meaningfully reduce repetitive application code. Use
existing libraries and documented recipes where they are sufficient.

CoilBase evaluates Spring Boot capabilities individually and keeps compatibility
goals scoped to the practical use cases it chooses to support.

## Keep behavior explicit and understandable

Give applications familiar repository, service and controller organization using
ordinary Java, constructor wiring and visible transaction boundaries. A feature
should remove meaningful repeated plumbing while leaving the underlying APIs
available. Prefer explicit registration and configuration to implicit discovery,
proxies or hidden conventions. Avoid adding abstractions or configuration options
until a concrete use case justifies their cost. Generated code can be useful when
its registration and behavior remain explicit.

For new APIs, prefer framework-neutral names for CoilBase concepts such as
lifecycle listeners. Keep direct integrations explicit through host-specific
names and native types where appropriate. Avoid adding shared base classes,
adapters or extension points for hypothetical integrations. Apply this
preference as APIs evolve and avoid renaming existing APIs solely for consistency.

CoilBase has a deliberately narrow scope: it is not a DI container, ORM, migration
system or universal HTTP abstraction. Evaluate additions against that scope and
against using the underlying library directly.

## Preserve a lightweight, independent Core

Core must remain usable without an HTTP framework or DI container. Keep hosting,
monitoring and other integrations optional and focused; do not impose their
dependencies or background activity on applications that do not use them. Where
an integration needs host-specific behavior, expose the host's native APIs rather
than inventing a generic layer in anticipation of future hosts. Small optional
helpers in Core should remain independent of any particular monitoring service.
Keep optional functionality behind explicit opt-in even when it lives in an
existing module: avoid unnecessary class loading, initialization and resource
allocation while disabled. Extend the class-loading check in
`scripts/check-class-loading.py` as optional features are added. Initialize enabled functionality at a
predictable lifecycle point so configuration and startup failures remain visible.
This applies to features such as monitoring or static-resource support; module
packaging alone does not make a feature mandatory.

Treat memory-constrained deployments and small VPS environments as first-class
use cases. Assess dependencies and features for memory, startup cost, runtime
threads and background work, including the effects on the complete application.
Measure meaningful tradeoffs under representative conditions before optimizing;
avoid speculative tuning and arbitrary resource limits. An experiment's RSS or
startup time describes its workload and environment, not a framework guarantee.

Keep authentication infrastructure optional. Enabled diagnostics require
authentication or an explicit opt-out. Configure application route protection
explicitly. Keep the dependency-free guards in `coilbase-jex` limited to one
fixed Basic credential pair or one fixed Bearer token per guard. Diagnostics
use the same Basic implementation as application routes.
Keep browser sessions, login flows, CSRF protection and richer authentication
in separate, optional integrations backed by established security libraries.
Applications may use their own security solutions. Applications that leave
authentication disabled incur no mandatory security dependencies or
authentication runtime overhead.

## Design for Native Image and HotSpot

Consider GraalVM Native Image compatibility throughout design and dependency
selection, alongside a good HotSpot experience. Prefer statically analyzable code;
avoid unnecessary reflection, dynamic class loading and classpath scanning. When
dynamic access is needed, provide or arrange appropriate reachability metadata and
verify the relevant paths. Consider dependencies' native compatibility and
footprint, not just whether they compile on the JVM.

Maintain regular JVM tests and the Native Image smoke check; extend native coverage
when a change introduces new dynamic access or materially different behavior. The
existing example smoke test exercises selected paths, not every application or
dependency configuration. CI startup, size and RSS measurements are diagnostic
references, not strict benchmarks or performance gates.

## Keep persistence and lifecycle predictable

Freeze application configuration when startup begins. In CoilBase Jex this
includes diagnostics enablement, authentication and snapshot settings, StatLite
monitoring, static resources, lifecycle listeners and the startup banner. Reject
later configuration attempts with `IllegalStateException`, even if startup
fails. Apply changes by starting a new application instance.

Keep runtime operations independent of configuration. Applications can register
diagnostic contributors while running, and enabled monitoring continues to
collect metrics and sample database health.

Keep persistence SQL-first, with explicit transaction boundaries and access to
the underlying database APIs. Preserve the documented transaction contract,
including nested participation and rollback behavior; do not silently introduce
new propagation or migration semantics. A dialect selection is not proof that a
database has been tested. Test behavior against the relevant database when making
compatibility claims.

Follow the patterns in `examples/hello-coilbase` as the reference for idiomatic
CoilBase application development. When supporting multiple SQL dialects, use
`SqlStatement` with dialect-specific overrides rather than scattering
database-specific SQL selection throughout the application. See
[Database Configuration](database-configuration.md) for guidance.

Make resource ownership and lifecycle effects clear: who creates and closes a
datasource, when initialization occurs, and what happens on startup failure and
shutdown. Preserve the original failure when cleanup also fails. Avoid hidden
resource creation, transactions or other side effects, and ensure resources do
not escape the scope that owns them.

## Keep testing focused and fast

Protect meaningful behavior and realistic failures with a small number of
representative tests at the appropriate level. Avoid duplicating coverage across
unit, integration and end-to-end tests unless the distinction catches a concrete risk.

Keep routine Maven tests fast, including integration tests. Prefer lightweight local
dependencies such as H2, deterministic synchronization and controlled failure
injection. Avoid unnecessary sleeps, external services and heavyweight infrastructure
in the default suite. Evaluate tests or groups taking roughly 30 seconds or more for
an optional suite, considering their value, runtime variability and cumulative cost;
prefer simplifying a slow test before excluding it.

Run heavyweight tests only when explicitly requested locally, and include them in CI
using a documented Maven profile or property. Keep `mvn test` and `mvn verify`
practical for frequent development. Keep long-running workloads, external-system
demonstrations and performance experiments separate from routine verification.
Periodically review execution times and remove redundant or disproportionately
expensive coverage. Do not add elaborate infrastructure solely to increase test counts.

## Evolve through evidence and observable contracts

Prefer incremental changes that preserve documented behavior and keep public APIs
small and straightforward. When a breaking change is justified, make its impact
and migration clear. Test observable outcomes, including failure and cleanup paths,
at the appropriate unit, integration or consumer boundary. Preserve module
independence in consumer verification.

Use focused experiments to answer real design questions, recording conditions and
limitations. Compare equivalent application behavior and distinguish whole-stack
results from an individual library's overhead. Small-server results depend on the
database, runtime, workload and available headroom; a smoke test alone does not
establish sustained reliability. Add testing infrastructure or complexity when
it addresses a concrete risk, and revisit implementation choices as evidence
changes.

When practical, include a **Resource overhead** section in integration recipes.
Compare application RSS with an equivalent baseline using the same workload and
runtime settings. Exercise the integrated functionality, let both variants
stabilize, and report the baseline, integrated RSS, and absolute and percentage
difference. Link the readings and describe the environment, run count, and
limitations. Treat this as a lightweight footprint check for incremental resource
costs. See the [OAuth2 recipe](oauth2.md#resource-overhead) for an example.
