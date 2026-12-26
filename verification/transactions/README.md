# Transaction verification

**Availability:** Unreleased (0.4.1-SNAPSHOT).

The [CI workflow](https://github.com/PVRLabs/coilbase/actions/workflows/ci.yml)
runs one job per database on Java 21. Select a run for the revision under
review and open the two `transactions` jobs. Each logs the image, server and
driver versions and uploads its Surefire reports when available. Check both
jobs for that revision before claiming compatibility.

## Contract

Use one shared `RepositoryContext` for repositories in a business operation.
Managed calls on the same thread and Jdbi instance join the outer transaction.
An inner return cannot commit independently. There are no automatic savepoints,
cross-thread propagation or distributed transactions.

An exception escaping the outer callback rolls back the work. A caught inner
application exception leaves the decision to the caller. Call `markRollbackOnly()`
to prevent commit even if the callback returns normally. The outer commit then
fails with `RollbackOnlyException`. Use `useTransaction` or `inTransaction` for
callbacks that throw checked exceptions.

For a database error, prefer letting the exception escape the transaction.
Catching it in Java does not restore the database transaction. The duplicate-key
case below illustrates why continuing with more SQL is unsafe across engines.

## Verification matrix

[CI run 113](https://github.com/PVRLabs/coilbase/actions/runs/51879323688)
verified [64bc7c7](https://github.com/PVRLabs/coilbase/commit/64bc7c7164636ad461bf5f7f19ce1592c976e60e)
on Java 21 with HikariCP 5.1.0 and Core 0.4.1-SNAPSHOT.
[PostgreSQL](https://github.com/PVRLabs/coilbase/actions/runs/51879323688/job/160394742722)
and [MariaDB](https://github.com/PVRLabs/coilbase/actions/runs/51879323688/job/160394742520)
each passed 13 cases with no skips.

| Scenario | PostgreSQL 17.11 · JDBC 42.7.13 | MariaDB 11.8.8 · JDBC 3.5.7 · InnoDB |
| --- | --- | --- |
| Nested writes through two repositories | Both committed | Both committed |
| Escaping runtime or checked exception | Both writes rolled back | Both writes rolled back |
| Caught inner application failure | Committed unless marked rollback-only | Committed unless marked rollback-only |
| Escaping duplicate key | Rolled back, next transaction committed | Rolled back, next transaction committed |
| Caught duplicate key, then read before rollback | SQLState 23505, then 25P02 | SQLState 23000, error 1062, earlier row visible |
| Same session after commit, rollback-only or SQL failure | Baseline restored | Baseline restored |
| Overlapping transactions at READ_COMMITTED | No dirty read, independent commit survived | No dirty read, independent commit survived |
| Worker failure caught by outer transaction | Worker rolled back, both outer writes committed | Worker rolled back, both outer writes committed |
| Worker failure escapes outer transaction | Both rolled back, worker stopped, connections returned | Both rolled back, worker stopped, connections returned |

Both caught-key cases force rollback, verify empty tables and commit new work
on the same session. The pool cases change isolation to REPEATABLE_READ,
check it inside the transaction and record it before release. On reborrow the
same session must have autocommit enabled and READ_COMMITTED restored. These
checks cover the configured driver, pool and framework together. They make no
guarantee about other pools, default isolation levels or arbitrary session state.

## Reproduce

Use JDK 21, Maven and a Docker daemon. On macOS with the default Colima profile,
start Colima if needed and set these variables in the current shell.

```sh
export DOCKER_HOST="unix://${HOME}/.colima/default/docker.sock"
export TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock
```

From the repository root, install Core from this checkout and run the standalone
project. Normal root builds omit these tests.

```sh
mvn -pl coilbase-core -am -DskipTests install
mvn -f verification/transactions/pom.xml verify
```

For one engine add `-Dtest=PostgresTransactionTest` or
`-Dtest=MariaDbTransactionTest` to the second command. Testcontainers starts
fresh containers from `postgres:17.11-alpine3.24` and `mariadb:11.8.8`.
Docker can reuse cached images. No persistent database or shared volume is needed.
