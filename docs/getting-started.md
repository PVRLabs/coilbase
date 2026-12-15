# Getting started

## Start a new application

Use the initialization script to generate a standalone project. It includes a
Maven build, an annotated Jex controller, a greeting stored in embedded H2, and
an HTTP integration test. Generation requires Bash. Building and running the
application requires JDK 21+ and Maven 3.9+.

```bash
curl -fsSL https://pvrlabs.xyz/coilbase/init.sh | bash -s -- my-app
```

Run the command above and follow the instructions printed by the script to build and start your application.

The Java package defaults to `com.example`, and the Maven group ID defaults to
the Java package. To set both explicitly, run this from the directory where you
want to create the project.

```bash
curl -fsSL https://pvrlabs.xyz/coilbase/init.sh | bash -s -- my-app \
  --package com.mycompany.myapp --group-id com.mycompany
```

## Hello CoilBase walkthrough

Build a greetings API with an annotated controller, database-backed repository,
service transaction and explicit constructor wiring. Annotated Avaje HTTP
controllers are the recommended starting point for CoilBase applications using Jex;
native Jex routes remain available. The example uses HikariCP with an in-memory H2
database; there is no Docker, external database or DI container.
The [complete example](../examples/hello-coilbase) uses Core for persistence and
the optional Jex module for HTTP and JSON. This HTTP example requires JDK 21+
and Maven; Core alone supports Java 17+.

## 1. Build and run the example

From the root of your CoilBase checkout:

```sh
mvn install
mvn -f examples/hello-coilbase/pom.xml clean verify
java -jar examples/hello-coilbase/target/hello-coilbase.jar
```

The root `mvn install` command installs the version from this checkout so the
standalone example can resolve it. For your own project, use the latest stable
release listed in the
[installation instructions](../README.md#installation).

### Maven setup for annotated controllers

> [!NOTE]
> CoilBase recommends declarative Avaje HTTP controllers as a starting
> point because they offer a familiar programming model for Spring MVC
> developers. If you prefer mapping routes directly using the native
> Jex API, you can skip this section. Both styles are supported and
> can coexist in the same application.

Declarative Jex controllers use `io.avaje:avaje-http-api` for HTTP annotations
and `io.avaje:avaje-http-jex-generator` as a Maven annotation processor. Use
the same Avaje HTTP version for both. The development example pairs Avaje
HTTP 3.13 with Jex 3.7.

The [Hello CoilBase POM](../examples/hello-coilbase/pom.xml) shows the complete
configuration.

- Add `avaje-http-api` and exclude `avaje-http-inject-plugin`.
- Add `jakarta.inject:jakarta.inject-api` with `provided` scope for the
  generated adapter's `@Singleton` metadata.
- Set `<parameters>true</parameters>` in the Maven Compiler Plugin to retain
  Java method parameter names in the compiled classes.
- Put `avaje-http-jex-generator` on the Maven Compiler Plugin's annotation
  processor path and explicitly enable annotation processing with `<proc>full</proc>`.

The processor generates `GreetingController$Route` under
`target/generated-sources/annotations`, and Maven compiles it with the application.
The application registers the adapter explicitly, so it needs no DI container or
runtime controller discovery. The generator stays on the build-time processor path
and is omitted from the runtime dependencies.

The build copies runtime dependencies into `target/lib/`, referenced by the JAR
manifest. Keep that directory beside the JAR. The server starts on port 8080;
set `PORT=8081` before the Java command to change it.
For distribution and Linux service setup, see the [deployment guide](deployment.md).

### Configuration check and startup banner

**Availability:** Since 0.2.0.

Pass `--check-config` after the JAR path to validate startup settings before
creating resources.

By default, CoilBase Jex prints a one-line banner to standard output at startup.

```text
()\()\() CoilBase 0.2.0 - Spring-like comfort, without the weight.
```

The version is omitted when package metadata is unavailable. Applications can
suppress the banner with `disableBanner()`.

## 2. Call the API

In another terminal:

```sh
curl -i http://localhost:8080/greetings
# 200, []

curl -i -X POST http://localhost:8080/greetings \
  -H 'Content-Type: application/json' -d '{"name":"Ada"}'
# 201, {"id":"<generated UUID>","message":"Hello, Ada!"}

curl -i http://localhost:8080/greetings
# 200, [{"id":"<same UUID>","message":"Hello, Ada!"}]

curl -i -X POST http://localhost:8080/greetings \
  -H 'Content-Type: application/json' -d '{"name":""}'
# 400, {"error":"bad_request"}
```

Blank, missing or over-80-character names return 400. Malformed JSON also returns
400; unexpected failures use the Jex helper's sanitized 500 response. Press Ctrl-C
to stop. Data is intentionally lost when the process exits; restarting starts empty.

## 3. Follow the wiring

[HelloApplication](../examples/hello-coilbase/src/main/java/pvrlabs/coilbase/example/hello/HelloApplication.java)
provides the pool:

```java
@Override protected DataSource createPrimaryDataSource() {
    return createHikariPool("jdbc:h2:mem:hello;DB_CLOSE_DELAY=-1", "sa", "", 1, config.maxPoolSize());
}
```

See [Application configuration](application-configuration.md) for direct Java
configuration and the optional property helper.

The base creates a `RepositoryContext` that selects default SQL. Override `primaryDialect()`
when statements need dialect-specific SQL; see
[Supporting multiple databases with SQL dialects](database-configuration.md#supporting-multiple-databases-with-sql-dialects).
The application explicitly calls
`db().executeScriptResource("/schema.sql")` to read
[`src/main/resources/schema.sql`](../examples/hello-coilbase/src/main/resources/schema.sql)
as UTF-8 and execute it through Jdbi before registering the controller adapter.
`CREATE TABLE IF NOT EXISTS` makes this repeatable without deleting existing data;
missing resources or SQL errors fail startup and close the pool. The dependency
graph is ordinary Java:

```java
db().executeScriptResource("/schema.sql");
var repository = new GreetingRepository(db());
var service = new GreetingService(db(), repository);
var controller = new GreetingController(service);
jex.routing(new GreetingController$Route(controller));
```

[GreetingController](../examples/hello-coilbase/src/main/java/pvrlabs/coilbase/example/hello/GreetingController.java)
uses Avaje HTTP annotations, with ordinary method arguments and return values:

```java
@Controller("/greetings")
public class GreetingController {
    private final GreetingService service;
    public record NewGreeting(String name) {}

    public GreetingController(GreetingService service) { this.service = service; }

    @Get
    public List<Greeting> findAll() { return service.findAll(); }

    @Post
    @Produces(statusCode = 201)
    public Greeting greet(NewGreeting input) {
        return service.greet(input == null ? null : input.name());
    }
}
```

The generated adapter binds the JSON request, invokes the controller and serializes
its result. `@Produces` preserves the POST's 201 response; GET returns 200.

The base installs safe JSON error handling before calling the application's
configuration hook. Hello CoilBase only needs to map its own validation exception:

```java
@Override protected void configureErrorHandling() {
    mapError(GreetingService.InvalidNameException.class, 400);
}
```

Invalid names return HTTP 400 with `{"error":"bad_request"}`. Malformed or
mismatched JSON already receives the same response without application mappings.
Unmapped unexpected exceptions return 500 with `{"error":"internal_error"}`;
exception messages are not included in these default bodies.

For custom codes and mapping precedence, see the
[`mapError` Javadoc](../coilbase-jex/src/main/java/pvrlabs/coilbase/jex/CoilBaseJexApplication.java).
The `configureErrorHandling(Jex)` hook allows native customization, and
`JexErrors.install()` is available for standalone Jex applications.

[GreetingRepository](../examples/hello-coilbase/src/main/java/pvrlabs/coilbase/example/hello/GreetingRepository.java)
uses `db.update` for bound inserts and `db.query` for mapped reads. Callbacks
receive native Jdbi statements and consume results while their handles are open.
There is no generated repository, SQL rewriting or automatic schema discovery.
For script execution, transactions and migrations, see
[Database Configuration](database-configuration.md#explicit-sql-scripts).

[GreetingService](../examples/hello-coilbase/src/main/java/pvrlabs/coilbase/example/hello/GreetingService.java)
validates a name, then inserts a greeting inside `db.transactional`. The repository
joins that transaction through the shared `RepositoryContext`. An exception escaping
the transaction rolls back its writes; the repository integration test demonstrates
rollback against H2. Repository, service and controller are ordinary concrete
classes wired explicitly through their constructors.

The base closes the returned `AutoCloseable` pool on shutdown or startup failure;
see [datasource ownership](database-configuration.md#ownership-and-shutdown).
`DB_CLOSE_DELAY=-1` keeps the in-memory database alive between connections until JVM exit.

## 4. Adapt it

Jex supplies HTTP, Jackson and Java time support. Core remains independent of
HTTP and annotation processing. If you choose another HTTP host, keep Core,
repositories and services and write that host's routes and startup wiring.

For Jex, annotated controllers are the recommended application structure. Native
routes can coexist with them, for example `jex.get("/ping", ctx -> ctx.text("pong"))`
inside `registerRoutes`. Both use the same Jex server and explicit lifecycle.

Hello CoilBase enables static resources in its `main` method:

```java
// Serve files from src/main/resources/static/.
new HelloApplication(config).enableStaticResources().start(config.port());
```

This serves `src/main/resources/static/` at the HTTP root and is off by default;
see [Static resources](comparison-with-spring-boot.md#static-resources).

For PostgreSQL with HikariCP, additional datasources and lifecycle details, see
[Database Configuration](database-configuration.md).

The example is a separate Maven project, outside the published library reactor
and JARs. It is licensed under [Apache-2.0](../LICENSE). Database migrations,
authentication and production deployment are beyond this introduction;
this introduction keeps the database embedded and configuration minimal.

For service unit tests, `new pvrlabs.coilbase.testing.TestRepositoryContext()` runs
handle-free `transactional` callbacks immediately, so only repository collaborators need
mocking. It does not provide SQL, handles, rollback, or database isolation; use the H2
integration tests for those behaviors. Testing support ships in Core in 0.1.0.
