# Personal task tracker

**Availability:** Unreleased (0.5.0-SNAPSHOT).

Sign in as Alice or Bob, add a personal task, and mark it complete. Each account
can see and update only its own tasks. H2 runs in memory, with two seeded accounts
and one starting task per account. Restarting the app resets the database.

## Run locally

Use JDK 21 or newer and run these commands from the CoilBase checkout.

```sh
mvn -DskipTests install
export TASKS_ALICE_PASSWORD=alice-local-password
export TASKS_BOB_PASSWORD=bob-local-password
export TASKS_API_TOKEN=alice-local-api-token
mvn -f examples/pac4j/pom.xml compile exec:java
```

Open [localhost:8080](http://localhost:8080) and sign in as
`alice` or `bob` using the corresponding password. The example binds to
loopback and uses the browser's localhost exception for Secure cookies. If you
run behind an HTTPS reverse proxy, set `TASKS_ORIGIN` to its external HTTPS
origin. Set `PORT` to change the local listening port.

The example token (`TASKS_API_TOKEN`) always authenticates as Alice,
regardless of who is signed into the browser. It grants access only to
Alice’s tasks. Use it to list her tasks or complete one by ID.

```sh
curl -H "Authorization: Bearer ${TASKS_API_TOKEN}" http://localhost:8080/api/tasks
curl -X POST -H "Authorization: Bearer ${TASKS_API_TOKEN}" \
  http://localhost:8080/api/tasks/1/complete
```

## Browser flow

CoilBase serves the login and account pages, stylesheet, and small JavaScript
files from [static resources](src/main/resources/static). The login page
fetches a CSRF token from `GET /login/csrf`, submits credentials to
`POST /login`, and shows a generic error if credentials are rejected. After
sign-in the account page fetches the username, tasks, and fresh CSRF token
from the session-protected `GET /account`. The static page contains no private
data. The scripts display user data with `textContent` and keep CSRF tokens in
page memory. Session cookies are Secure and HttpOnly. Browser writes send the token in the `pac4jCsrfToken` header. Sign out
posts to `/logout` and returns to the login page.

See the [resource usage report](RESOURCE_USAGE.md) for the classpath and
authentication comparison.

## Read the code

- [TaskTrackerApplication](src/main/java/example/TaskTrackerApplication.java)
  starts the application and registers the generated Avaje HTTP routes.
  Read the filters next to those routes to see which paths require a browser
  session and which require a Bearer token.
- [TaskConfiguration](src/main/java/example/TaskConfiguration.java) reads
  settings with `ConfigProperties` before startup. CoilBase owns the Hikari
  pool and supplies the database context. The application calls `create(db)`
  once to seed the demo accounts and assemble the service and pac4j handlers.
  [TaskComponents](src/main/java/example/TaskComponents.java) holds these
  shared instances. The login controller and browser filter use the same
  session store.
- [UserRepository](src/main/java/example/UserRepository.java) uses a
  bound Jdbi query to look up accounts.
  [TaskAuthentication](src/main/java/example/TaskAuthentication.java) verifies
  the stored bcrypt hash using Spring Security Crypto and puts the database
  account ID into a pac4j profile.
- [TaskController](src/main/java/example/TaskController.java) registers public
  browser endpoints with Avaje HTTP annotations.
  [TaskApiController](src/main/java/example/TaskApiController.java) defines
  the separate REST routes. Both controllers derive the owner ID from the
  authenticated request profile and pass it to the same
  [TaskService](src/main/java/example/TaskService.java). The service trims
  and validates new titles and handles listing and completing tasks.
- [TaskRepository](src/main/java/example/TaskRepository.java) scopes reads and
  updates by owner ID. Completion returns 404 when the task is missing or
  belongs to another account.

Run `mvn -f examples/pac4j/pom.xml verify` to exercise the browser and API
flows against the real application and an embedded database. [TaskTrackerTest](src/test/java/example/TaskTrackerTest.java)
overrides only `bearerAuthenticator` to simulate a revoked token and checks
that browser login still works. It also checks that the static pages and assets are served, that private JSON
requires a session, and that the API rejects cross-account writes.
