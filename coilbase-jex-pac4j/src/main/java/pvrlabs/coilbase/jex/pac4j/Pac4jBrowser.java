package pvrlabs.coilbase.jex.pac4j;

import com.github.benmanes.caffeine.cache.Ticker;
import io.avaje.jex.http.Context;
import io.avaje.jex.http.ExchangeHandler;
import io.avaje.jex.http.HttpFilter;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import org.pac4j.core.authorization.authorizer.CsrfAuthorizer;
import org.pac4j.core.matching.matcher.csrf.DefaultCsrfTokenGenerator;
import org.pac4j.core.profile.UserProfile;
import org.pac4j.http.client.indirect.FormClient;

/** Explicit browser authentication handlers with bounded, process-local sessions. */
public final class Pac4jBrowser {
    public static final String CSRF_TOKEN = "pac4jCsrfToken";

    private final URI origin;
    private final FormClient form;
    private final BrowserSessions sessions;
    private final DefaultCsrfTokenGenerator tokens = new DefaultCsrfTokenGenerator();
    private final CsrfAuthorizer csrf = new CsrfAuthorizer(CSRF_TOKEN, CSRF_TOKEN, true);

    /** Creates separate caches for anonymous and authenticated sessions, each bounded by capacity. */
    public Pac4jBrowser(URI origin, FormClient form, Duration lifetime, long capacity) {
        this(origin, form, lifetime, capacity, Ticker.systemTicker());
    }

    Pac4jBrowser(URI origin, FormClient form, Duration lifetime, long capacity, Ticker ticker) {
        this.origin = Pac4jAuthentication.origin(origin);
        this.form = Objects.requireNonNull(form);
        form.init();
        sessions = new BrowserSessions(lifetime, capacity, ticker);
        tokens.setRotateTokens(false);
    }

    /**
     * Returns the current session's CSRF token for the {@value #CSRF_TOKEN} form field
     * or request header. Repeated calls in the same session return the same token.
     * Successful login starts a new session. Fetch a fresh token before the next
     * protected write or logout. Logout and session expiration invalidate the token.
     */
    public String csrfToken(Context request) {
        request.header("Cache-Control", "no-store");
        return sessions.withSessionLock(() -> tokens.get(new JexContext(request, origin), sessions));
    }

    /** Validates a POST form and returns 204 on success. */
    public void login(Context request) {
        request.header("Cache-Control", "no-store");
        if (!post(request)) {
            return;
        }
        var web = JexContext.withForm(request, origin);
        String sessionId = sessions.withSessionLock(() -> sessions.getSessionId(web, false)
            .filter(id -> csrf.isAuthorized(web, sessions, List.of())).orElse(null));
        if (sessionId == null) {
            request.writeEmpty(403);
            return;
        }
        var profile = Pac4jAuthentication.authenticate(form, web);
        if (profile.isEmpty()) {
            request.writeEmpty(401);
            return;
        }
        request.writeEmpty(sessions.signIn(web, sessionId, profile.get()) ? 204 : 403);
    }

    /** Invalidates the session on a CSRF-protected POST and returns 204. */
    public void logout(Context request) {
        request.header("Cache-Control", "no-store");
        if (!post(request)) {
            return;
        }
        var web = JexContext.withForm(request, origin);
        int status = sessions.withSessionLock(() -> {
            int result = authorize(web, true);
            if (result == 204) {
                sessions.destroySession(web);
            }
            return result;
        });
        request.writeEmpty(status);
    }

    /** Requires a browser identity and checks CSRF on every method except GET and HEAD. */
    public ExchangeHandler require(ExchangeHandler endpoint) {
        Objects.requireNonNull(endpoint);
        return request -> {
            if (allow(request)) {
                endpoint.handle(request);
            }
        };
    }

    /** Applies browser session and CSRF checks as a Jex route filter. */
    public HttpFilter filter() {
        return (request, chain) -> {
            if (allow(request)) {
                chain.proceed();
            }
        };
    }

    private boolean allow(Context request) {
        request.header("Cache-Control", "no-store");
        boolean requiresCsrf = !safeMethod(request.method());
        var web = requiresCsrf ? JexContext.withForm(request, origin) : new JexContext(request, origin);
        int status = sessions.withSessionLock(() -> authorize(web, requiresCsrf));
        if (status == 204) {
            return true;
        }
        request.writeEmpty(status);
        return false;
    }

    private int authorize(JexContext web, boolean requiresCsrf) {
        var profile = sessions.get(web, BrowserSessions.PROFILE).map(UserProfile.class::cast)
            .filter(user -> !user.isExpired());
        if (profile.isEmpty()) {
            return 401;
        }
        if (requiresCsrf && !csrf.isAuthorized(web, sessions, List.of(profile.get()))) {
            return 403;
        }
        web.request().attribute(UserProfile.class, profile.get());
        return 204;
    }

    private static boolean safeMethod(String method) {
        return "GET".equals(method) || "HEAD".equals(method);
    }

    private static boolean post(Context request) {
        if ("POST".equals(request.method())) {
            return true;
        }
        request.header("Allow", "POST").writeEmpty(405);
        return false;
    }
}
