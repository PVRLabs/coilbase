# pac4j authentication for Jex

**Availability:** Unreleased (0.5.0-SNAPSHOT).

The optional `xyz.pvrlabs:coilbase-jex-pac4j` module provides browser and
Bearer authentication handlers. Configure pac4j's `FormClient` and
`DirectBearerAuthClient` with your application's authenticators. They validate
credentials and return a pac4j profile. Register the handlers on individual Jex
routes with `require`, or apply their `filter()` to protected Jex route
patterns when using generated controller routes. Read the authenticated profile via `context.attribute(UserProfile.class)`.
Keep account storage and authorization decisions in application code. Treat
profiles read from browser sessions as shared, read-only identities.

```java
var browser = new Pac4jBrowser(origin, formClient, Duration.ofMinutes(30), 1024);
var bearer = new Pac4jBearer(origin, bearerClient);

jex.get("/login", loginPage)
    .post("/login", browser::login)
    .get("/me", browser.require(accountPage))
    .post("/logout", browser::logout)
    .get("/api/me", bearer.require(apiAccount));
```

Use the external HTTPS origin without a path, such as `https://app.example.com`.
Set the form client's login and callback URLs to the registered login endpoint.
Serve these routes over HTTPS, including when a reverse proxy terminates TLS.
Configure clients before creating the handlers and share them across requests.

Call `browser.csrfToken(context)` when rendering a form or serving its token
through a same-origin JSON endpoint. Include it as a `pac4jCsrfToken` field
in a URL-encoded form or send it in the header of the same name.
Login, logout, and protected methods other than GET and HEAD require it.

Forms and browser tabs can share the same token throughout a session.
Successful login starts a new session and invalidates the login form's token.
Fetch a fresh token before the next protected write or logout. Logout and
session expiration invalidate the authenticated session's token.

Form parsing uses Jex's request body limit. Jex 3.7 defaults to 1,000,000 bytes
and rejects forms with unknown lengths or lengths above a positive limit.
Keep `JexConfig.maxRequestSize` positive to retain that bound.
Keep GET and HEAD read-only. Login and logout return 204 on success. Protected
routes return 401 when credentials are missing or rejected and 403 on CSRF
failure. Bearer clients send credentials in the `Authorization: Bearer` header
and receive a Bearer challenge on 401.

Sessions are process-local. Anonymous login sessions and authenticated
sessions use separate caches, each capped by the configured capacity.
Anonymous traffic cannot evict authenticated sessions. The lifetime is absolute
from session creation, and activity does not extend it. Login invalidates the
previous session ID and starts a fresh session. Logout invalidates the authenticated
ID. The anonymous login and authenticated session cookies are host-only and use
Secure, HttpOnly and SameSite=Lax.
A process restart discards its sessions, and capacity pressure can evict
sessions from the corresponding cache. Use a single instance for this backend.
Bearer requests have no access to browser session state.

## Run the example

The [task tracker](../examples/pac4j) combines CoilBase startup, configuration,
Jdbi repositories, bcrypt password verification, pac4j, and owner-scoped task
queries. It uses static HTML and CSS with small scripts for browser login and
account data. Its example Bearer token (`TASKS_API_TOKEN`) authenticates as
Alice only, independently of the browser session.

## Native Image smoke test

The Task Tracker passed a GraalVM 21 Native Image smoke test with
`--no-fallback` using reachability metadata collected by the tracing agent.
Collect metadata for your own application. The module does not bundle it.

## Initial adapter resource overhead

The [standalone demo](https://github.com/PVRLabs/experiments/tree/main/java/coilbase/pac4j-resource-usage#earlier-standalone-demo)
used **9.9 MiB more RSS (+11.7%)** than plain Jex after traffic stopped
(94.7 vs. 84.8 MiB). For an application with a database and browser sessions,
see the [Task Tracker measurements](../examples/pac4j/RESOURCE_USAGE.md).
