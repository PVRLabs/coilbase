<img src="docs/assets/coilbase-monochrome.svg" alt="CoilBase" width="550">

**Spring-like comfort, without the weight.**

CoilBase is a lightweight Java application foundation built on Jdbi, with
explicit SQL, constructor wiring, and a Spring Boot-like development experience.

## Start a new application

```bash
curl -fsSL https://pvrlabs.xyz/coilbase/init.sh | bash -s -- my-app
```

Run the command above and follow the instructions printed by the script to build and start your application (see [`init.sh` source](https://github.com/PVRLabs/coilbase/blob/main/init.sh)).

## Why CoilBase?

CoilBase combines a familiar controller → service → repository structure
with explicit transaction boundaries and a small runtime.

Explicit wiring and plain SQL keep application behavior easy to understand and maintain, whether working manually or with AI coding assistants.

CoilBase builds on Jdbi for persistence, adding repository and transaction
management conveniences. Core is independent of HTTP frameworks and DI containers,
keeping your business logic and data access portable. The optional Avaje Jex
integration is the recommended starting point, providing HTTP startup, JSON and
error handling without hiding native Jex APIs.

Experiments have used Avaje Jex, Javalin and Micronaut. Read about
[framework integrations and portability](docs/framework-integrations.md).

Coming from Spring Boot? See [CoilBase vs Spring Boot](docs/comparison-with-spring-boot.md)
for architectural trade-offs, and the [Spring Boot migration guide](docs/spring-boot-migration.md)
for practical migration steps.
See the [Spring Boot feature roadmap](docs/spring-boot-feature-roadmap.md) for current coverage, gaps and priorities.

### Minimal lock-in

CoilBase is intentionally small enough to understand, adapt, or fork. Use it as
a lightweight application foundation or as a blueprint for your own architecture.
Your application uses explicit SQL, ordinary Java classes and native HTTP
framework APIs. If you ever decide to move away from CoilBase, you can retain
your application architecture and replace CoilBase-specific conveniences with
direct use of Jdbi and your preferred HTTP framework.

### Lightweight runtime

CoilBase is designed for resource-constrained Java deployments. In exploratory
experiments on 512 MiB local VMs, an early CoilBase prototype with Jex used
**approximately 37% less memory** than Spring Boot + Spring JDBC for the same
workload on HotSpot, without native compilation or AOT optimization.

| Runtime | Spring Boot + Spring JDBC | Jex + CoilBase | Javalin + CoilBase |
| --- | ---: | ---: | ---: |
| HotSpot JDK 27 | 181–188 MiB | 116 MiB | 121–136 MiB |
| GraalVM Native Image | 84–85 MiB | 33–51 MiB | 58–59 MiB |

The figures are median application resident set size (RSS) measurements from two
workload runs using an early CoilBase prototype. They describe the memory use of
the complete benchmark applications. Memory requirements depend on the application,
runtime configuration and deployment. See the
[runtime comparisons](docs/benchmarks.md) for methodology, other frameworks and limitations.

## A small example

Given an application-configured `DataSource` and an existing greetings table,
Core keeps SQL and transaction boundaries explicit:

```java
import pvrlabs.coilbase.RepositoryContext;

var db = RepositoryContext.create(dataSource);

db.transactional(() -> {
    db.update("INSERT INTO greetings(message) VALUES (:message)", update -> update
        .bind("message", "Hello, CoilBase!").execute());
});

var messages = db.query("SELECT message FROM greetings",
    query -> query.mapTo(String.class).list());
System.out.println(messages);
```

[Get started with a runnable HTTP application →](docs/getting-started.md)
The example uses HikariCP with H2; no Docker or external database is needed.

## Reference applications

| If you're building… | Start here |
| --- | --- |
| A small HTTP application | [Hello CoilBase](examples/hello-coilbase) wires an annotated controller, service and repository directly in a few lines of Java. |
| A background service | [Job Service](examples/job-service) processes invoices and reports progress. Its [wiring example](examples/job-service/README.md#wiring-and-lifecycle) shows how a configuration class shares dependencies and lets tests replace one. **Availability:** Unreleased (0.5.0-SNAPSHOT). |
| A port of a Spring application | [CoilBase PetClinic](https://github.com/ejboy/coilbase-petclinic) keeps the Spring PetClinic domain and workflows. Its [migration guide](https://github.com/ejboy/coilbase-petclinic/blob/main/docs/migration.md) explains the move from JPA to explicit SQL and service-owned transactions. |

## Installation

Release artifacts are hosted in the public PVR Labs Maven repository on GitHub,
not Maven Central.
See [repository options](docs/deployment.md#maven-repository-access) for restricted environments.

Add the PVR Labs Maven repository to your project's `pom.xml`:

```xml
<!-- PVR Labs Maven repository for CoilBase releases: https://github.com/PVRLabs/maven-repo -->
<repositories>
  <repository>
    <id>pvrlabs</id>
    <url>https://pvrlabs.github.io/maven/</url>
  </repository>
</repositories>
```

Add the recommended Jex integration to your dependencies. It requires Java 21+
and includes Core.

```xml
<dependency>
  <groupId>xyz.pvrlabs</groupId>
  <artifactId>coilbase-jex</artifactId>
  <version>0.4.0</version>
</dependency>
```

For Gradle, add the same repository and dependency to your build script, e.g.
in `build.gradle.kts`:

```kotlin
repositories {
    maven { url = uri("https://pvrlabs.github.io/maven/") }
    mavenCentral()
}

dependencies {
    implementation("xyz.pvrlabs:coilbase-jex:0.4.0")
}
```

For Java 17+ applications using Core on its own or with another HTTP framework,
use `xyz.pvrlabs:coilbase-core:0.4.0`. See the [release notes](RELEASE_NOTES.md)
for compatibility expectations.
Applications supply their own JDBC driver, datasource or pool, and row mappers.
See [Database Configuration](docs/database-configuration.md) for H2, PostgreSQL
with HikariCP, schema scripts and datasource ownership.

Define typed application settings in Java with defaults and validation. Override
them through environment variables or JVM system properties without changing
application code. The optional
[`ConfigProperties` helper](docs/application-configuration.md#optional-property-helper)
handles lookup, parsing, and validation.

## Modules

| Artifact (group `xyz.pvrlabs`) | Runtime | Contents |
| --- | --- | --- |
| `coilbase-core` | Java 17+ | `pvrlabs.coilbase`: repositories, transactions, SQL selection and optional health/metrics helpers |
| `coilbase-jex` | Java 21+ | `pvrlabs.coilbase.jex`: `CoilBaseJexApplication` and `JexErrors` |
| `coilbase-jex-pac4j` | Java 21+ | [Browser sessions and Bearer authentication for Jex](docs/pac4j.md). **Availability:** Unreleased (0.5.0-SNAPSHOT). |

Core depends on Jdbi, with no Jex, Jackson, Avaje HTTP, DI container or annotation
processing requirement. The Jex module intentionally brings Jex and Jackson as
regular transitive dependencies, including Java time support for default ISO-8601 JSON.

## Operations and diagnostics

### Monitoring with StatLite

We recommend [StatLite](docs/statlite-monitoring.md) for lightweight monitoring.
Jex applications can opt in with `enableMonitoring()` to expose HTTP and JVM
metrics and report primary database health.

### Runtime diagnostics (Experimental)

Application-level runtime diagnostics give developers and AI coding agents
on-demand, plain-text snapshots of JVM information, memory, threads, and custom
components when investigating a running application. The Jex integration
provides this opt-in capability independently of external monitoring.

Run [Job Service](examples/job-service), a background job processing example, to
distinguish a paused queue from a failed job and verify progress across two
snapshots. See the [runtime diagnostics guide](docs/runtime-diagnostics.md).

## Integrations

### Application security

The [application security guide](docs/application-security.md) explains how to
protect selected routes with dependency-free HTTP Basic or a static Bearer API key.

#### Browser sessions and Bearer authentication

**Availability:** Unreleased (0.5.0-SNAPSHOT).

The optional `coilbase-jex-pac4j` module adds browser login, logout and CSRF
protection, plus a separate Bearer flow for APIs. Applications supply credential
verification and decide what each identity may do. See the [pac4j guide](docs/pac4j.md)
and the runnable [Task Tracker](examples/pac4j).

### OAuth2 and OpenID Connect

Protect a Jex REST API with JWT access tokens and application-owned scope checks.
See the [OAuth2 integration guide](docs/oauth2.md) for the runnable recipe and browser login alternatives.

### AI applications with LangChain4j

Build AI-powered applications without Spring AI or additional CoilBase modules.
LangChain4j supports chat, structured output, tool calling, RAG, conversation
memory and more.

[LangChain4j integration guide](docs/langchain4j.md)

Explore the [Feature Spotlight](https://pvrlabs.xyz/coilbase/spotlight.html) for noteworthy capabilities, practical examples, and integration recipes.

## Practical guidance

- **Transactions:** `transactional` defines a synchronous boundary on one datasource.
  Nested managed callbacks join on the same thread and Jdbi instance, without an
  independent commit or savepoint. Escaping exceptions roll back; caught failures
  need `markRollbackOnly()` if the transaction must not commit. Configure the context
  before opening handles. Custom/retrying/container transaction handlers,
  cross-thread propagation and distributed transactions are unsupported.
  See [transaction verification](verification/transactions/) for tested behavior
  after SQL failures on PostgreSQL and MariaDB.
- **Resources:** consume query results inside callbacks. Do not return handles or
  lazy results that outlive them; close streams and batches explicitly. Applications
  configure datasources. The optional Jex application base closes an `AutoCloseable`
  primary datasource on shutdown/startup failure; otherwise the application handles cleanup;
  see [Database Configuration](docs/database-configuration.md) for ownership details
  and [Application lifecycle](docs/application-lifecycle.md) for startup and shutdown ordering.
- **Errors:** the Jex base installs safe JSON error handling before calling
  `configureErrorHandling()`. Register typed mappings such as
  `mapError(InvalidNameException.class, 400)`; specific types take
  precedence over mapped superclasses. See [Getting Started](docs/getting-started.md).
- **SQL:** `SqlStatement` selects immutable overrides by configured dialect; it does
  not detect databases or rewrite SQL. A dialect name is not a compatibility guarantee.
  `db.executeScript(sql)` and `db.executeScriptResource("/script.sql")`
  explicitly run scripts through Jdbi, without introducing a transaction or migration tracking.
- **Examples and tests:** the [records example](coilbase-core/src/test/java/pvrlabs/coilbase/example/records)
  demonstrates a service coordinating two repositories. The runnable
  [Hello CoilBase example](examples/hello-coilbase) is a separate Maven project;
  these examples are excluded from library binary and source JARs. Run `mvn clean verify` for the H2-backed
  persistence tests and Jex HTTP tests; these do not certify every database dialect.
  Fast integration tests run routinely. Tag heavyweight JUnit tests with `@Tag("slow")`;
  run `mvn -Pslow-tests verify` to include them along with the normal tests. CI runs
  this profile in a separate job.

CoilBase has a deliberately narrow scope: it is not a DI container, an ORM,
or an abstraction over every Java HTTP framework. There is no automatic migration.
Services and repositories
can remain independent of the HTTP host; routes, controllers and bootstrap use that
host's native APIs. Plain Jdbi remains a good choice when these conventions add no value.

For standalone consumer and parent-POM resolution checks, see
[consumer verification](verification/README.md). Maven distribution includes the
parent POM and artifacts for each published module; applications depend only on the modules they need.

## Development

See [Development Principles](docs/development-principles.md) for the architectural
and engineering guidance for contributors.

Licensed under [Apache-2.0](LICENSE). Dependencies retain their respective licenses.
