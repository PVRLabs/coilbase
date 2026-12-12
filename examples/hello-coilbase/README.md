# Hello CoilBase

A small greetings API using annotated Avaje HTTP controllers, CoilBase Core,
Jex, HikariCP and an in-memory H2 database. It requires JDK 21+ and Maven; no external
database is needed.

**[Follow the complete Getting Started walkthrough](../../docs/getting-started.md)**
for API calls, wiring, transactions and configuration.

From the repository root, build and run the example:

```sh
mvn install
mvn -f examples/hello-coilbase/pom.xml clean verify
java -jar examples/hello-coilbase/target/hello-coilbase.jar
```

Keep `examples/hello-coilbase/target/lib/` beside the JAR.

## Typed settings and configuration check

**Availability:** Unreleased (0.2.0-SNAPSHOT).

| Setting | System property | Environment variable | Default | Integer range (inclusive) |
| --- | --- | --- | ---: | --- |
| HTTP port | `hello.http.port` | `PORT` | 8080 | 0–65535 |
| Maximum Hikari pool size | `hello.db.pool.max-size` | `HELLO_DB_POOL_MAX_SIZE` | 4 | 1–2147483647 |

Set `PORT=8081` or pass `-Dhello.http.port=8081` before `-jar` to change the port.
Pass `--check-config` as the sole argument after the
JAR path to validate settings without starting the server. Unsupported
arguments exit with status 2. Press Ctrl-C to stop the server.
See [Application configuration](../../docs/application-configuration.md) for precedence.
See the [deployment guide](../../docs/deployment.md) for packaging and running a deployment.

## Packaging and verification

This standalone example is separate from the library reactor and published JARs.
Licensed under [Apache-2.0](../../LICENSE).

The separate Native Image CI smoke test builds this example with GraalVM on Linux.
It records reachability metadata by running the same HTTP checks on the JVM, then
checks the native executable: the static welcome page, an empty list, a transactional
insert, invalid input, and reading back the committed greeting. It reports executable
size, approximate time to the first HTTP response, and RSS after readiness as informational values;
these are not benchmarks. Rollback is covered by the JVM repository integration
test, not by this HTTP smoke test. The smoke test uses in-memory H2 and does not
exercise PostgreSQL or other database configurations.
