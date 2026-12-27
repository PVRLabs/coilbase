package pvrlabs.coilbase.jex.pac4j;

import io.avaje.jex.http.Context;
import io.avaje.jex.http.ExchangeHandler;
import io.avaje.jex.http.HttpFilter;
import java.net.URI;
import java.util.Objects;
import org.pac4j.core.profile.UserProfile;
import org.pac4j.http.client.direct.DirectBearerAuthClient;

/** Protects endpoints with a pac4j Bearer client and no session state. */
public final class Pac4jBearer {
    private final URI origin;
    private final DirectBearerAuthClient client;

    public Pac4jBearer(URI origin, DirectBearerAuthClient client) {
        this.origin = Pac4jAuthentication.origin(origin);
        this.client = Objects.requireNonNull(client);
        client.init();
    }

    /** Requires a valid Bearer credential before invoking the endpoint. */
    public ExchangeHandler require(ExchangeHandler endpoint) {
        Objects.requireNonNull(endpoint);
        return request -> {
            if (allow(request)) {
                endpoint.handle(request);
            }
        };
    }

    /** Applies Bearer authentication as a Jex route filter. */
    public HttpFilter filter() {
        return (request, chain) -> {
            if (allow(request)) {
                chain.proceed();
            }
        };
    }

    private boolean allow(Context request) {
        request.header("Cache-Control", "no-store");
        var profile = Pac4jAuthentication.authenticate(client, new JexContext(request, origin));
        if (profile.isEmpty()) {
            request.header("WWW-Authenticate", "Bearer").writeEmpty(401);
            return false;
        }
        request.attribute(UserProfile.class, profile.get());
        return true;
    }
}
