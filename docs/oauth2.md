# OAuth2 and OpenID Connect with CoilBase

CoilBase applications can protect REST routes by registering an application-owned Avaje Jex filter
and delegating JWT verification to Nimbus JOSE + JWT. Browser sign-in and outbound token acquisition
have different requirements. The [runnable recipe](https://github.com/PVRLabs/experiments/tree/main/java/coilbase/oauth2-recipe)
covers the REST resource server and provides a local JWKS fixture.

For application-owned form login and Bearer credential validation, see the
[optional pac4j integration](pac4j.md) (unreleased in 0.4.1-SNAPSHOT). OAuth2
access-token validation and OIDC callbacks stay with the recipes and host
options described here.

## Protect REST endpoints

Use `xyz.pvrlabs:coilbase-jex:0.2.1` and `com.nimbusds:nimbus-jose-jwt:10.11.1` as application dependencies
with Java 21 or later. Configure the issuer, API audience, allowed signing algorithm and JWKS URL at startup.
Use the issuer’s documented HTTPS JWKS URL. The recipe accepts `RS256` (default), `RS384` or `RS512`
as the one allowed algorithm. Its server binds to loopback, and HTTP key retrieval is enabled only on
`127.0.0.1` for the local fixture.

Require HTTPS for incoming API requests that carry bearer tokens outside the loopback demo.
This protects tokens in transit independently of HTTPS on the JWKS endpoint.
[RFC 6750](https://www.rfc-editor.org/rfc/rfc6750#section-5.3)

Register the authentication filter explicitly. It verifies the bearer token and places the verified scope on the
request before calling the chain. The public route is exempted by exact path. The reports handler authorizes
the request with an exact, space-delimited `reports:read` scope check.

```java
@Override
protected void registerRoutes(Jex jex) {
    jex.filter(authentication);
    jex.get("/public", ctx -> ctx.text("public"));
    jex.get("/protected", ctx -> ctx.text("authenticated"));
    jex.get("/reports", ctx -> {
        String scope = ctx.attribute("oauth2.scope");
        if (scope == null || !Arrays.asList(scope.split(" ")).contains("reports:read")) {
            ctx.header("WWW-Authenticate", "Bearer error=\"insufficient_scope\", scope=\"reports:read\"");
            ctx.status(403).text("Forbidden");
            return;
        }
        ctx.text("reports");
    });
}
```

The [filter source](https://github.com/PVRLabs/experiments/blob/main/java/coilbase/oauth2-recipe/src/main/java/pvrlabs/experiments/oauth2/AccessTokenFilter.java)
shows the Nimbus processor configuration. It requires a signed token for the configured issuer and API audience,
an expiration, and the RFC 9068 token type `at+jwt` or `application/at+jwt`. Nimbus checks an optional
`nbf` and the recipe allows 30 seconds of clock skew. Confirm the issuer's documented access-token profile
before adapting these rules. OAuth2 access tokens authorize API calls. An OIDC ID token tells a relying party about a login.
Opaque access tokens require introspection at the authorization server. [RFC 9068](https://www.rfc-editor.org/rfc/rfc9068) ·
[Nimbus token introspection](https://connect2id.com/products/nimbus-oauth-openid-connect-sdk/examples/oauth/token-introspection)

## Key rotation and errors

Create one cached Nimbus JWKS source per configured issuer. The recipe uses a five-minute cache and refreshes
on demand, including on an unknown key ID when the refresh rate limit allows it. During the rate-limit window a
token that requires an immediate refresh can be rejected until a refresh is allowed. The filter uses the configured
URL for all fetches and disables redirects. A matching key in the current cache can still validate a token during
an upstream outage. [Nimbus access-token verification](https://connect2id.com/products/nimbus-jose-jwt/examples/validating-jwt-access-tokens)

| Condition | Response |
| --- | --- |
| Missing credentials | `401` with `WWW-Authenticate: Bearer` |
| Invalid credentials | `401` with `WWW-Authenticate: Bearer error="invalid_token"` |
| Valid credentials with insufficient scope | `403` with a Bearer `insufficient_scope` challenge |
| Required JWKS fetch fails | `503` with a generic response |

The filter writes authentication failures directly and leaves tokens and verifier details out of responses and logs.
Scope checks remain in application routes. [RFC 6750](https://www.rfc-editor.org/rfc/rfc6750)

## Browser login and outbound calls

For browser login, use `pac4j-oidc` with a supported host adapter such as Javalin, or run an OIDC-aware reverse
proxy in front of a Jex application. In-process login on Jex also requires callback and logout wiring, a session store
with renewal, secure cookies, and state, nonce and PKCE handling. [pac4j integrations](https://www.pac4j.org/implementations.html) ·
[OAuth2 Proxy](https://oauth2-proxy.github.io/oauth2-proxy/)

If the proxy passes authenticated identity in headers, restrict backend access to the trusted proxy. Strip incoming
identity headers at the proxy and set them only after authentication. Accept those headers in Jex only over the
protected proxy-to-backend connection. [RFC 9700 §4.13](https://www.rfc-editor.org/rfc/rfc9700.html#section-4.13)

For service-to-service calls, `com.nimbusds:oauth2-oidc-sdk` can request a client-credentials token. Wire a small
token provider to reuse tokens until shortly before expiry and send them in the Authorization header using the JDK
HTTP client. [Nimbus token requests](https://connect2id.com/products/nimbus-oauth-openid-connect-sdk/examples/oauth/token-request)

The recipe verifies JWT validation, JWKS retrieval and rotation, key-endpoint outages, scope decisions, and error
responses with a local fixture. Browser login and outbound token acquisition are documentation-only options.
Hosted provider interoperability remains unverified.

## Resource overhead

![Mean application RSS was 73.67 MiB at baseline and 81.97 MiB with Nimbus JWT and JWKS initialized, an increase of 8.30 MiB (11.3%).](oauth2-rss.svg)

The initial check used a Linux VM on the Mac with 512 MiB allocated, one vCPU, no swap, and OpenJDK 27+35-2325.
Each configuration ran twice in fresh JVMs with identical settings. Both exercised the same endpoint. The JWT
requests initialized validation and populated the JWKS cache. The script sampled application RSS five seconds
after the final request and excluded the separate JWKS fixture process.

The **8.30 MiB (11.3%)** increase is a ballpark estimate for this VM and workload. The two readings per
configuration varied, and the check covered initialized RSS without sustained traffic.
[Footprint report](https://github.com/PVRLabs/experiments/tree/main/java/coilbase/oauth2-recipe/footprint) ·
[Raw measurements and runtime versions](https://github.com/PVRLabs/experiments/blob/main/java/coilbase/oauth2-recipe/footprint/results-mac.txt)
