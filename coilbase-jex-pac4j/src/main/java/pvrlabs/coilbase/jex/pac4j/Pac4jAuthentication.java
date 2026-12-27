package pvrlabs.coilbase.jex.pac4j;

import java.net.URI;
import java.util.Optional;
import org.pac4j.core.client.Client;
import org.pac4j.core.context.CallContext;
import org.pac4j.core.exception.CredentialsException;
import org.pac4j.core.exception.http.HttpAction;
import org.pac4j.core.profile.UserProfile;

/** Shared origin validation and credential-to-profile flow for the Jex pac4j adapters. */
final class Pac4jAuthentication {
    private Pac4jAuthentication() {}

    /** Validates the configured external HTTPS origin used by pac4j request contexts. */
    static URI origin(URI uri) {
        if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null
                || !uri.getRawPath().isEmpty() || uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw new IllegalArgumentException("Expected an HTTPS origin such as https://example.com");
        }
        return uri;
    }

    /**
     * Extracts and validates credentials through the configured client and returns an active profile.
     * Rejected credentials yield an empty result. The caller owns any browser session created
     * after authentication, so credential verification has no access to session state.
     */
    static Optional<UserProfile> authenticate(Client client, JexContext web) {
        var call = new CallContext(web, NoSessions.INSTANCE);
        try {
            return client.getCredentials(call)
                .flatMap(credentials -> client.validateCredentials(call, credentials))
                .flatMap(credentials -> client.getUserProfile(call, credentials))
                .filter(profile -> !profile.isExpired());
        } catch (CredentialsException | HttpAction rejected) {
            return Optional.empty();
        }
    }
}
