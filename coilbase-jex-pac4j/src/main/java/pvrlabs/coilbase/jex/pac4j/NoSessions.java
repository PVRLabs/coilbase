package pvrlabs.coilbase.jex.pac4j;

import java.util.Optional;
import org.pac4j.core.context.WebContext;
import org.pac4j.core.context.session.SessionStore;

enum NoSessions implements SessionStore {
    INSTANCE;

    public Optional<String> getSessionId(WebContext context, boolean create) { return Optional.empty(); }
    public Optional<Object> get(WebContext context, String key) { return Optional.empty(); }
    public void set(WebContext context, String key, Object value) {}
    public boolean destroySession(WebContext context) { return false; }
    public boolean renewSession(WebContext context) { return false; }
    public Optional<Object> getTrackableSession(WebContext context) { return Optional.empty(); }
    public Optional<SessionStore> buildFromTrackableSession(WebContext context, Object session) {
        return Optional.empty();
    }
}
