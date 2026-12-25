# Spring Boot feature roadmap for CoilBase

CoilBase aims to make everyday Java application development as comfortable as Spring Boot while keeping behavior explicit, the application in control, and the runtime lightweight. We pursue selective parity in what developers can accomplish. Spring API compatibility and feature-for-feature replication are outside that goal.

Depending on the task, CoilBase may offer a familiar programming model, a small helper or a recipe that connects an existing library to your application.

## What can I build today?

**Available** means you can do this with the [released libraries](../RELEASE_NOTES.md), sometimes using an application recipe. Unreleased features list the development version that contains them. **Partial** identifies a remaining gap. **Alternative approach** describes a deliberate design choice.

| Capability | Status | How CoilBase addresses it |
| --- | --- | --- |
| HTTP routing and controllers | Available | Use [annotated controllers or native Jex routes](getting-started.md) with JSON and optional static resources. Core works with [other HTTP hosts](framework-integrations.md). |
| SQL, repositories and pooling | Available | Write bound SQL with Jdbi, map rows in Java and supply a JDBC datasource. [Database configuration](database-configuration.md) shows HikariCP and dialect-specific SQL. |
| Transactions | Available | Wrap a business operation in [`db.transactional`](database-configuration.md). Nested calls on the same thread and shared context join the transaction. |
| Typed application settings | **Available since 0.2.0** | Define settings in Java with defaults and validation. The optional [`ConfigProperties` helper](application-configuration.md#optional-property-helper) handles lookup precedence, parsing and validation for environment variables, JVM system properties and explicit overrides. |
| Configuration preflight | Application-owned | Validate an [application configuration record](application-configuration.md#configuration-preflight) before opening resources. [Hello CoilBase](../examples/hello-coilbase/README.md) implements `--check-config` using its normal startup configuration factory. |
| Database initialization and upgrades | Partial | [SQL scripts](database-configuration.md#explicit-sql-scripts) initialize a schema without tracking migration history. Scriptella demonstrates [lightweight schema evolution](https://github.com/scriptella/scriptella-examples/tree/master/schema-evolution) in a standalone example. A separate [CoilBase example](https://github.com/scriptella/scriptella-examples/tree/master/coilbase) imports CSV data. |
| Error handling and input validation | Available | [Hello CoilBase](getting-started.md) validates input in Java and maps application exceptions to HTTP responses. Jex integration supplies JSON errors for malformed requests and unexpected failures. |
| Authentication and authorization | Partial | The [application security guide](application-security.md) covers Basic and static API keys. [Optional pac4j integration](pac4j.md) adds form login, logout, CSRF protection, process-local browser sessions and stateless Bearer authentication. **Availability:** Unreleased (0.4.1-SNAPSHOT). Applications supply account storage, credential verification and authorization. For OAuth2 JWTs use the [Nimbus recipe](oauth2.md). The Jex adapter has no OAuth2/OIDC flows or shared session backend. A [Native Image smoke test](pac4j.md#native-image-smoke-test) covers the Task Tracker with application-generated metadata. |
| Actuator-style metrics and database health | Available | [StatLite](statlite-monitoring.md) is our recommended lightweight backend and the only built-in monitoring integration. Call `enableMonitoring()` in Jex to expose HTTP and JVM metrics and primary database health. CoilBase does not expose a Micrometer registry. |
| Actuator-style runtime diagnostics | Experimental. **Available since 0.2.0** | [Jex runtime diagnostics](runtime-diagnostics.md) expose JVM, memory, thread and application information alongside named application contributors. Typed `enableDiagnostics()` and independent `DiagnosticRegistry` registration — **Availability:** Since 0.4.0. [Job Service](../examples/job-service) is the reference example for monitoring and diagnostics. See [JVM and Native Image overhead measurements](runtime-diagnostics.md#resource-overhead). |
| Liveness and readiness | Partial | Applications define their own probes. The [StatLite endpoint](statlite-monitoring.md) reports a fixed application status of `UP` even when the database is down. |
| Application testing | Available | Use `TestRepositoryContext` for isolated service tests. [Hello CoilBase tests](../examples/hello-coilbase/src/test/java/pvrlabs/coilbase/example/hello) exercise SQL, rollback and HTTP with H2 and an ephemeral port. |
| Dependency wiring | Alternative approach | [Construct dependencies explicitly](comparison-with-spring-boot.md) and register routes in application code. No container or classpath scanning is required. |
| Packaging and deployment | Available | [Package a runnable JAR](deployment.md) with its library directory and run it directly or as a systemd service. |
| AI integration | Alternative approach | The [LangChain4j recipe](langchain4j.md) on `main` shows how to inject a model into a service and test it with a local test double. CoilBase ships no AI runtime or provider integration. |

CoilBase targets selective Spring Boot Actuator parity. Developers and AI agents can discover available diagnostics, inspect one component or request a combined plain-text snapshot. To keep this lightweight, Jex collects diagnostics only on demand and starts no background jobs or database probes. The full Actuator management ecosystem is outside CoilBase’s scope.

The OAuth2 and LangChain4j recipes were added to the documentation after 0.1.0. Neither requires an unreleased CoilBase library.

## Near-term priorities

These are proposed directions, with no release commitments.

1. **Upgrade an existing database.** Show how to manage schema changes in CoilBase with Flyway or Scriptella. Cover startup ordering, failure handling and running upgrades separately during deployment.
2. **Add an endpoint end to end.** Turn the existing example into an exercise that starts with a failing HTTP test and takes a change through SQL, service logic and route registration.
3. **Make deployment checks clearer.** Expand configuration examples with test overrides and checks across settings. Explore separate liveness and readiness routes for deployments that use them.

## What would you miss?

Which Spring Boot capability would you miss most when building a service with CoilBase? [Open a GitHub issue](https://github.com/PVRLabs/coilbase/issues) describing the task, what you use today and where you get stuck. A worked example or an integration with an existing library may be enough.
