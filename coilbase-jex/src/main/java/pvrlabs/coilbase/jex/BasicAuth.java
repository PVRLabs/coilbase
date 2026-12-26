package pvrlabs.coilbase.jex;

import static java.nio.charset.StandardCharsets.UTF_8;

import io.avaje.jex.http.Context;
import io.avaje.jex.http.HttpFilter;
import java.text.Normalizer;
import java.util.Base64;

/** Experimental HTTP Basic guard for a single fixed credential pair on explicitly protected routes. */
public final class BasicAuth implements HttpFilter {
    private final byte[] expected;
    private final String challenge;

    /** Creates a guard with NFC-normalized UTF-8 credentials. Provide a printable ASCII realm. */
    public BasicAuth(String realm, String username, String password) {
        if (realm == null || realm.isBlank()
                || realm.chars().anyMatch(c -> c < 32 || c > 126 || c == '"' || c == '\\')) {
            throw new IllegalArgumentException("Invalid Basic authentication realm");
        }
        username = credential(username);
        password = credential(password);
        if (username.indexOf(':') >= 0) {
            throw new IllegalArgumentException("Invalid Basic authentication username");
        }
        expected = Base64.getEncoder().encode((username + ":" + password).getBytes(UTF_8));
        challenge = "Basic realm=\"" + realm + "\", charset=\"UTF-8\"";
    }

    /** Returns true for valid credentials. Otherwise sets an empty 401 response and returns false. */
    public boolean authorize(Context context) {
        return AuthorizationHeader.authorize(context, "Basic", expected, challenge);
    }

    @Override
    public void filter(Context context, FilterChain chain) {
        if (authorize(context)) chain.proceed();
    }

    private static String credential(String value) {
        if (value == null || value.isBlank()
                || value.codePoints().anyMatch(c -> Character.isISOControl(c) || (c >= 0xd800 && c <= 0xdfff))) {
            throw new IllegalArgumentException("Invalid Basic authentication credential");
        }
        return Normalizer.normalize(value, Normalizer.Form.NFC);
    }
}
