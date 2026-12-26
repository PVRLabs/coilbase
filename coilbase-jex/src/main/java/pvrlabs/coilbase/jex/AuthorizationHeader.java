package pvrlabs.coilbase.jex;

import static java.nio.charset.StandardCharsets.UTF_8;

import io.avaje.jex.http.Context;
import java.security.MessageDigest;

final class AuthorizationHeader {
    private AuthorizationHeader() {}

    static boolean authorize(Context context, String scheme, byte[] expected, String challenge) {
        var values = context.headerValues("Authorization");
        if (values != null && values.size() == 1 && matches(values.get(0), scheme, expected)) {
            return true;
        }
        context.header("WWW-Authenticate", challenge).status(401);
        return false;
    }

    private static boolean matches(String value, String scheme, byte[] expected) {
        int start = scheme.length();
        if (value.length() <= start || value.charAt(start) != ' ') return false;

        // Only the ASCII scheme is case-insensitive. Preserve the credential exactly.
        for (int i = 0; i < start; i++) {
            char c = value.charAt(i);
            char expectedChar = scheme.charAt(i);
            if (c > 127 || expectedChar > 127 || Character.toLowerCase(c) != Character.toLowerCase(expectedChar)) {
                return false;
            }
        }
        while (start < value.length() && value.charAt(start) == ' ') start++;
        return MessageDigest.isEqual(expected, value.substring(start).getBytes(UTF_8));
    }
}
