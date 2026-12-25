package pvrlabs.coilbase.jex.pac4j;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import io.avaje.jex.http.Context.Cookie;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.pac4j.core.context.WebContext;
import org.pac4j.core.context.session.SessionStore;
import org.pac4j.core.profile.UserProfile;

final class BrowserSessions implements SessionStore {
    static final String COOKIE = "__Host-coilbase-session";
    static final String LOGIN_COOKIE = "__Host-coilbase-login";
    static final String PROFILE = BrowserSessions.class.getName() + ".profile";
    private static final String SESSION_ID = BrowserSessions.class.getName() + ".id";

    private final Object lock = new Object();
    private final Duration lifetime;
    private final Cache<String, Map<String, Object>> anonymousSessions;
    private final Cache<String, Map<String, Object>> authenticatedSessions;

    BrowserSessions(Duration lifetime, long capacity, Ticker ticker) {
        if (lifetime.compareTo(Duration.ofSeconds(1)) < 0 || capacity < 1) {
            throw new IllegalArgumentException("Session lifetime must be at least one second and capacity positive");
        }
        this.lifetime = lifetime;
        anonymousSessions = cache(lifetime, capacity, ticker);
        authenticatedSessions = cache(lifetime, capacity, ticker);
    }

    private static Cache<String, Map<String, Object>> cache(Duration lifetime, long capacity, Ticker ticker) {
        return Caffeine.newBuilder().expireAfterWrite(lifetime).maximumSize(capacity)
            .ticker(ticker).executor(Runnable::run).build();
    }

    /** Keeps compound pac4j session reads and writes atomic. */
    <T> T withSessionLock(Supplier<T> operation) {
        synchronized (lock) {
            return operation.get();
        }
    }

    private String id(WebContext context) {
        var request = ((JexContext) context).request();
        String current = request.attribute(SESSION_ID);
        if (current != null) {
            return current;
        }
        String authenticated = request.cookie(COOKIE);
        if (authenticated != null && authenticatedSessions.getIfPresent(authenticated) != null) {
            return authenticated;
        }
        String anonymous = request.cookie(LOGIN_COOKIE);
        return anonymous != null && anonymousSessions.getIfPresent(anonymous) != null ? anonymous : null;
    }

    private Map<String, Object> attributes(String id) {
        var authenticated = authenticatedSessions.getIfPresent(id);
        return authenticated != null ? authenticated : anonymousSessions.getIfPresent(id);
    }

    private Map<String, Object> remove(String id) {
        var authenticated = authenticatedSessions.asMap().remove(id);
        return authenticated != null ? authenticated : anonymousSessions.asMap().remove(id);
    }

    private String create(WebContext context, Map<String, Object> attributes) {
        String id = UUID.randomUUID().toString();
        boolean authenticated = attributes.containsKey(PROFILE);
        // A late login-page response can only replace the anonymous cookie.
        var cache = authenticated ? authenticatedSessions : anonymousSessions;
        cache.put(id, attributes);
        context.setRequestAttribute(SESSION_ID, id);
        writeCookie(context, Cookie.of(authenticated ? COOKIE : LOGIN_COOKIE, id).maxAge(lifetime));
        return id;
    }

    private void writeCookie(WebContext context, Cookie cookie) {
        ((JexContext) context).request().cookie(cookie.path("/").secure(true).httpOnly(true)
            .sameSite(Cookie.SameSite.Lax));
    }

    // Consume the old ID before publishing an authenticated session.
    boolean signIn(WebContext context, String id, UserProfile profile) {
        synchronized (lock) {
            if (id == null || remove(id) == null) {
                return false;
            }
            var attributes = new HashMap<String, Object>();
            attributes.put(PROFILE, profile);
            create(context, attributes);
            return true;
        }
    }

    @Override
    public Optional<String> getSessionId(WebContext context, boolean create) {
        synchronized (lock) {
            String id = id(context);
            if (id != null && attributes(id) != null) {
                context.setRequestAttribute(SESSION_ID, id);
                return Optional.of(id);
            }
            return create ? Optional.of(create(context, new HashMap<>())) : Optional.empty();
        }
    }

    @Override
    public Optional<Object> get(WebContext context, String key) {
        synchronized (lock) {
            return getSessionId(context, false).map(this::attributes).map(attributes -> attributes.get(key));
        }
    }

    @Override
    public void set(WebContext context, String key, Object value) {
        synchronized (lock) {
            getSessionId(context, value != null).map(this::attributes).ifPresent(attributes -> {
                if (value == null) {
                    attributes.remove(key);
                } else {
                    attributes.put(key, value);
                }
            });
        }
    }

    @Override
    public boolean destroySession(WebContext context) {
        synchronized (lock) {
            getSessionId(context, false).ifPresent(this::remove);
            // Keep a request-local marker so later lookups ignore the incoming cookies.
            context.setRequestAttribute(SESSION_ID, "");
            writeCookie(context, Cookie.expired(COOKIE));
            return true;
        }
    }

    @Override
    public boolean renewSession(WebContext context) {
        synchronized (lock) {
            return getSessionId(context, false).map(this::remove).map(attributes -> {
                create(context, attributes);
                return true;
            }).orElse(false);
        }
    }

    @Override
    public Optional<Object> getTrackableSession(WebContext context) { return Optional.empty(); }

    @Override
    public Optional<SessionStore> buildFromTrackableSession(WebContext context, Object session) {
        return Optional.empty();
    }
}
