# Application security with Jex

Your application chooses which Jex routes require authentication, verifies
credentials, and decides what each authenticated caller may do.

| Use case | Approach |
| --- | --- |
| Fixed Basic credentials or a static Bearer token | [Built-in Jex filters](#fixed-credentials-with-jex-filters). **Availability:** Unreleased (0.5.0-SNAPSHOT). |
| One configured credential pair for a few routes | [HTTP Basic](#http-basic-authentication) uses Jex and the JDK. |
| A static token for a script or service | The [Bearer API key recipe](#bearer-authentication-with-an-api-key) uses Jex and the JDK. |
| Browser login and logout with CSRF protection, or Bearer authentication with application-defined identity | The optional [pac4j module](pac4j.md) provides browser sessions and stateless Bearer route protection. The [Task Tracker](../examples/pac4j) demonstrates both alongside database-backed user lookup and task ownership. **Availability:** Unreleased (0.5.0-SNAPSHOT). |
| OAuth2 access tokens from an identity provider | The [Nimbus recipe](oauth2.md#protect-rest-endpoints) shows JWT verification and application-owned scope checks. |

## Fixed credentials with Jex filters

**Availability:** Unreleased (0.5.0-SNAPSHOT).

Use `pvrlabs.coilbase.jex.BasicAuth` for one username and password or
`pvrlabs.coilbase.jex.BearerAuth` for one fixed API token. Both experimental
guards implement Jex's `HttpFilter`. Register them in `registerRoutes` on
the paths you want to protect.

```java
var config = new ConfigProperties();
var admin = new BasicAuth("admin",
        config.required("app.user", "APP_USER"),
        config.required("app.password", "APP_PASSWORD"));
var api = new BearerAuth(config.required("app.token", "APP_TOKEN"));

jex.routing().filter("/admin", admin);
jex.routing().filter("/api/jobs", api);
jex.get("/admin", ctx -> ctx.text("admin"));
jex.get("/api/jobs", ctx -> ctx.text("jobs"));
jex.get("/public", ctx -> ctx.text("public"));
```

Pass the token alone to `BearerAuth`. Use a random, high-entropy value
matching [RFC 6750 token syntax](https://www.rfc-editor.org/rfc/rfc6750#section-2.1).
The guard compares the token exactly. It does not validate JWT signatures,
claims or expiration. See the [OAuth2 recipe](oauth2.md#protect-rest-endpoints)
for verified identities.

Both guards require one `Authorization` header. They accept case-insensitive
scheme names and one or more spaces before the credential. Failed checks
return an empty `401` with the corresponding `WWW-Authenticate` challenge
and skip the handler. For an inline check, call `guard.authorize(ctx)` and
return immediately if it returns false.

[Job Service](../examples/job-service) shares one Bearer filter across worker
control and metrics. Diagnostics have separate [Basic credentials](runtime-diagnostics.md#configure-diagnostics-authentication).
See [Protect routes and secrets](#protect-routes-and-secrets) before deploying.

The following Basic and static Bearer recipes work on the stable release.
They use Jex 3.7 from [`coilbase-jex`](../README.md#installation) and standard Java APIs. Both leave
`GET /public` accessible without credentials.

## HTTP Basic authentication

Basic is a traditional choice for small applications, administrative endpoints
and browser access. A missing or incorrect credential returns `401` with a
Basic challenge so a browser can prompt for a username and password.

Set `APP_USER` and `APP_PASSWORD`. In the runnable application below, add
`import java.util.Base64;` and replace the contents of `registerRoutes` with
this example. It encodes the configured pair once and compares the supplied
Base64 value without decoding untrusted input.

```java
var config = new ConfigProperties();
String user = config.required("app.user", "APP_USER");
String password = config.required("app.password", "APP_PASSWORD");
if (user.contains(":") || user.chars().anyMatch(Character::isISOControl)
        || password.chars().anyMatch(Character::isISOControl)) {
    throw new IllegalArgumentException("Invalid Basic credentials");
}
byte[] expected = Base64.getEncoder().encode((user + ":" + password).getBytes(UTF_8));
jex.routing().filter("/admin", (ctx, chain) -> {
    var values = ctx.headerValues("Authorization");
    String auth = values != null && values.size() == 1 ? values.get(0) : "";
    if (auth.regionMatches(true, 0, "Basic ", 0, 6)
            && MessageDigest.isEqual(expected, auth.substring(6).stripLeading().getBytes(UTF_8))) {
        chain.proceed();
    } else {
        ctx.header("WWW-Authenticate", "Basic realm=\"Admin\", charset=\"UTF-8\"").status(401);
    }
});
jex.get("/admin", ctx -> ctx.text("admin"));
jex.get("/public", ctx -> ctx.text("public"));
```

curl prompts for the password. Use HTTPS even though the credentials are
encoded. Browsers can resend credentials automatically, so protect
state-changing operations against cross-site request forgery.

```sh
curl --user "$APP_USER" https://example.com/admin
```

## Bearer authentication with an API key

A static Bearer token can serve as an API key without OAuth2, JWT or an
identity provider. This works for APIs, scripts, AI agents and service-to-service
calls. Set `APP_TOKEN` to a random, high-entropy token.

```java
import static java.nio.charset.StandardCharsets.UTF_8;

import io.avaje.jex.Jex;
import java.security.MessageDigest;
import pvrlabs.coilbase.ConfigProperties;
import pvrlabs.coilbase.jex.CoilBaseJexApplication;

public final class Application extends CoilBaseJexApplication {
    public static void main(String[] args) {
        new Application().start();
    }

    @Override
    protected void registerRoutes(Jex jex) {
        String token = new ConfigProperties().required("app.token", "APP_TOKEN");
        byte[] expected = ("Bearer " + token).getBytes(UTF_8);
        jex.routing().filter("/api/jobs", (ctx, chain) -> {
            var values = ctx.headerValues("Authorization");
            if (values != null && values.size() == 1
                    && MessageDigest.isEqual(expected, values.get(0).getBytes(UTF_8))) {
                chain.proceed();
            } else {
                ctx.header("WWW-Authenticate", "Bearer").status(401);
            }
        });

        jex.get("/api/jobs", ctx -> ctx.text("jobs"));
        jex.get("/public", ctx -> ctx.text("public"));
    }
}
```

`GET /public` needs no credentials. `GET /api/jobs` requires exactly one
`Authorization: Bearer <token>` header with the spelling and spacing shown.
Otherwise the filter returns `401` with a Bearer challenge and skips the handler.

```sh
printf 'Authorization: Bearer %s\n' "$APP_TOKEN" | curl -H @- https://example.com/api/jobs
```

### Multiple API keys

Give each developer, service or AI agent a separate token. To adapt the
single-key example, load the expected values once before registering the
filter. Inside the filter, replace the original condition with the check below.

```java
// Before registering the filter
var config = new ConfigProperties();
byte[][] keys = {
    ("Bearer " + config.required("app.devToken", "APP_DEV_TOKEN")).getBytes(UTF_8),
    ("Bearer " + config.required("app.agentToken", "APP_AGENT_TOKEN")).getBytes(UTF_8)
};

// Inside the filter, after reading values
byte[] supplied = values != null && values.size() == 1
        ? values.get(0).getBytes(UTF_8) : new byte[0];
boolean accepted = false;
for (byte[] key : keys) {
    accepted |= MessageDigest.isEqual(key, supplied);
}
// Use if (accepted) with the same success and challenge branches.
```

`|=` checks every key even after a match. All keys grant equal access.
For auditing, associate each key with a client name and log only that name.
Your application owns individual permissions. Rotate or revoke one key by
replacing or removing its entry and restarting each instance.

## Protect routes and secrets

The filter applies to matched routes at that path across HTTP methods.
Register it for each additional protected path, including any child routes
such as `/api/jobs/{id}`. A global filter can also intercept public routes or
routes with separate access controls. Protect [runtime diagnostics](runtime-diagnostics.md)
separately if you enable them.

Both filters also work with [Avaje HTTP controllers](getting-started.md).
In Jex 3.7, register the filter before or after
`jex.routing(new JobsController$Route(controller))` in `registerRoutes`.
Use the full path combining the controller and method annotations. For
`@Controller("/api")`, a filter on `/api/jobs` covers both `@Get("/jobs")`
and `@Post("/jobs")`. Register `/api/jobs/{id}` separately. A rejected
request never reaches the controller method.

Load secrets from your deployment’s secret store.
[ConfigProperties](application-configuration.md#optional-property-helper)
checks JVM properties before environment variables. Missing or blank required
values stop startup. To rotate credentials, update the secret and restart
each instance.

Use HTTPS on every untrusted hop, including between a proxy and the application.
Anyone who captures either credential can replay it. Never log tokens,
passwords or `Authorization` headers. Keep secrets out of URLs and source control.

For verified identities and scopes, see the [OAuth2 recipe](oauth2.md#protect-rest-endpoints)
and [browser sign-in options](oauth2.md#browser-login-and-outbound-calls).
