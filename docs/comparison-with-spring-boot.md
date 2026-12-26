# CoilBase vs Spring Boot

## Different scope, familiar architecture

CoilBase keeps an application shape Spring Boot developers already know: MVC-style controllers, services for business
logic, repositories for data access, constructor wiring, and explicit transaction boundaries.

CoilBase complements existing Java frameworks rather than replacing them. It keeps those Spring-style patterns and uses
lighter implementations. Core holds repositories, services, SQL, and transaction boundaries, so business logic can be
reused across hosts, including Spring Boot, with adaptation at the framework boundary. Routes and bootstrap stay with the
host. Optional `coilbase-jex` already supplies startup, JSON, error handling, and lifecycle conveniences for Avaje Jex,
without hiding Jex's own APIs. [Framework integrations](framework-integrations.md) describes what stays portable.

For practical migration steps, see the [Spring Boot migration guide](spring-boot-migration.md).
See the [Spring Boot feature roadmap](spring-boot-feature-roadmap.md) for current coverage, gaps and priorities.

## At a glance

| Area | Spring Boot | CoilBase |
| --- | --- | --- |
| Application structure | Container-assembled layers | Repositories, services, and controllers wired in application code |
| Dependency injection | Container injection and scanning | [Explicit constructor wiring](#application-configuration-and-dependency-injection) in ordinary Java |
| Auto-configuration | Starters and conditional infrastructure | None. The application constructs its dependencies |
| HTTP | Spring MVC or WebFlux | Host routing. `coilbase-jex` adds startup, JSON, errors, and lifecycle |
| Application lifecycle | [Spring Boot application events](https://docs.spring.io/spring-boot/reference/features/spring-application.html) and container-managed [bean lifecycle callbacks](https://docs.spring.io/spring-framework/reference/core/beans/factory-nature.html) | **Availability:** Unreleased (0.5.0-SNAPSHOT). Jex applications explicitly register [lifecycle listeners](application-lifecycle.md) for startup and reverse-order shutdown before the datasource closes. |
| Persistence | JDBC, JPA, or Spring Data | SQL-first Jdbi, with optional dialect overrides |
| Transactions | Declarative `@Transactional`, propagation and rollback rules | Explicit transactions scoped to a Jdbi instance and thread; nested operations join the existing transaction |
| Configuration | Property binding and profiles | Typed Java settings with defaults, validation, and environment or JVM system property overrides |
| Testing | Spring Test, context and slice tests | Plain Java unit tests, `TestRepositoryContext`, JDBC integration tests |

Wiring, SQL, and configuration status are in [Getting started](getting-started.md),
[Database configuration](database-configuration.md), and
[Application configuration](application-configuration.md).

## Application configuration and dependency injection

In Spring Boot, a [Spring configuration class](https://docs.spring.io/spring-framework/reference/core/beans/java/basic-concepts.html)
can declare `@Bean` methods. The container resolves their parameters and manages
bean scopes. In CoilBase, application code calls constructors or factory methods
and passes shared instances to their consumers. Adding a library to the classpath
does not activate a CoilBase integration.

For a small application, follow [Hello CoilBase](../examples/hello-coilbase)
and wire the objects where you register the controller. For a feature with
several dependencies, a configuration class gives Spring developers a
familiar place to look for construction decisions.

### From Spring beans to application-owned components

**Availability:** Unreleased (0.5.0-SNAPSHOT).

| Spring concept | Job Service example |
| --- | --- |
| `@Configuration` and `@Bean` | `JobConfiguration.create(db)` calls protected Java factories in dependency order. |
| Singleton scope | The application calls `create` once and shares the resulting components. Calling a factory again can create another instance. |
| Test-specific bean selection | A test subclass overrides one factory and reuses the production assembly. |
| Bean destruction | A lifecycle listener closes `JobComponents` before CoilBase closes the datasource. |

See [application configuration and dependency injection](application-configuration.md#application-configuration-and-dependency-injection)
for the code. Applications that need container-managed scopes can choose a
DI library and keep their services and repositories constructor-injected.

## Familiar MVC-style controllers

MVC-style controllers are one of the Spring Boot conveniences CoilBase intentionally preserves. A smaller runtime does not
require giving up the controller → service → repository organization.

Controllers handle HTTP concerns, services contain business logic, and repositories manage persistence. The application
connects those classes explicitly.

Core does not implement MVC. The recommended Jex integration uses Avaje HTTP annotation-based controllers, such as
`@Controller`, `@Get`, and `@Post`. Route adapters are generated at compile time and registered explicitly. No runtime
component scanning or DI container is required. [Getting started](getting-started.md) shows this in Hello CoilBase.

Spring's controllers are discovered and managed at runtime. Here the same layering stays in ordinary classes, and the HTTP
framework remains the lightweight one the application chose. Other HTTP frameworks remain viable, with their own routing
and controller conventions.

## Dependency injection is optional

Constructor wiring is the default, not a rejection of dependency injection. Those classes can sit behind an existing
container. CoilBase prescribes none. A lightweight integration may be evaluated later; that is not a committed feature, and
Core ships no DI runtime.

## Configuration

Define typed application settings in Java objects or records with defaults and
validation. Override them through environment variables or JVM system properties
without changing application code. Applications construct their own configuration
and manage dependency lifecycles.

### Optional property helper

**Availability:** Since 0.2.0.

The optional `ConfigProperties` helper in Core handles lookup, parsing, and
validation, including explicit overrides supplied by application code.
Applications can also use ordinary Java for configuration. See
[Application configuration](application-configuration.md) for details.

## Static resources

Spring Boot serves `static/` automatically. CoilBase Jex serves it only when you call
`enableStaticResources()`, because many applications are API-only and static serving adds a public
file surface and a catch-all GET route they never asked for.

```java
new Application().enableStaticResources().start();
```

It uses the same `src/main/resources/static/` directory as Spring Boot, with `index.html` as the
welcome page. Explicit routes win, and there is no SPA fallback. Only `static/` is served, not
`public/` or `resources/`. Everything under `static/` on the classpath is public.

For Native Image, include the assets as resources in
`META-INF/native-image/<group>/<app>/resource-config.json`:

```json
{"resources":{"includes":[{"pattern":"static/.*"}]}}
```

## Selective integrations

CoilBase adds a few conveniences on libraries that already do the work.

**[Jdbi](https://jdbi.org/)** is the SQL-first persistence foundation, chosen after alternatives were evaluated.
CoilBase adds repository helpers, dialect selection, and transaction boundaries.

**[Avaje Jex](https://avaje.io/jex/)**, through `coilbase-jex`, is the preferred HTTP integration.
[Javalin](https://javalin.io/) was used in earlier experiments and remains a viable alternative. The preference
follows current needs and recorded evidence, not a universal or permanent ranking. See
[Framework integrations](framework-integrations.md) and [Runtime comparisons](benchmarks.md).

## Choices, limits, and preview scope

An ORM and generated repositories are outside the SQL-first design. Distributed transactions and advanced propagation are
unsupported.

Applications own account storage, credential verification and authorization.
The [application security guide](application-security.md) covers Basic, static
Bearer credentials and the separate OAuth2 recipe for JWTs and scopes.

We recommend [StatLite](statlite-monitoring.md) for lightweight monitoring. Jex applications can opt in with
`enableMonitoring()` to report HTTP and JVM metrics and automatically sample primary database health when a
primary datasource is configured. The endpoint reports a fixed application status of `UP` even during a database
outage. Applications define their own readiness checks. CoilBase does not expose a Micrometer registry.

Versioned migrations are a separate choice. They stay with Flyway or Liquibase. Script helpers run SQL only when the
application calls them. See [Database configuration](database-configuration.md).

### Browser sessions and Bearer authentication

**Availability:** Unreleased (0.5.0-SNAPSHOT).

For applications that need form login, CSRF-protected browser sessions or
stateless Bearer authentication, the optional [pac4j module](pac4j.md) provides
explicit Jex route protection. The [Task Tracker](../examples/pac4j) demonstrates
how to apply those checks alongside application-owned access rules.

## Where CoilBase fits

CoilBase is not intended to replace Spring Boot. It brings familiar controller, service, repository, and transaction
patterns to lightweight Java applications without requiring the full Spring Boot runtime.

This is particularly useful for small services running on resource-constrained infrastructure, including small VPS
instances, where framework overhead can make a meaningful difference. See the
[runtime comparisons](benchmarks.md) for measured examples.

Applications can retain portable business logic and familiar organization while using a smaller HTTP stack. Those same
components can also be adapted to Spring Boot as requirements evolve.

Spring Boot remains a natural choice when its broader ecosystem and managed infrastructure are needed. The goal is not to
replace it, but to offer a lighter foundation for applications that don't need all of it.
