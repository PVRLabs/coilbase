package pvrlabs.coilbase.jex;

import static java.nio.charset.StandardCharsets.UTF_8;

import io.avaje.jex.http.Context;
import io.avaje.jex.http.HttpFilter;

/**
 * Experimental Jex filter for one fixed, case-sensitive Bearer token.
 * Register explicitly on each protected route. Use HTTPS on untrusted hops.
 * This guard compares an opaque secret and does not verify JWT claims or expiry.
 */
public final class BearerAuth implements HttpFilter {
    private final byte[] expected;

    /**
     * Creates a guard from the token alone, without the Bearer prefix.
     * @throws IllegalArgumentException if the token is missing or violates
     *     <a href="https://www.rfc-editor.org/rfc/rfc6750#section-2.1">RFC 6750 section 2.1</a>
     *     token syntax
     */
    public BearerAuth(String token) {
        if (token == null || !token.matches("[A-Za-z0-9._~+/-]+=*")) {
            throw new IllegalArgumentException("Invalid Bearer token");
        }
        expected = token.getBytes(UTF_8);
    }

    /** Returns true for one valid Authorization header. Otherwise sends an empty 401 challenge. */
    public boolean authorize(Context context) {
        return AuthorizationHeader.authorize(context, "Bearer", expected, "Bearer");
    }

    @Override
    public void filter(Context context, FilterChain chain) {
        if (authorize(context)) chain.proceed();
    }
}
