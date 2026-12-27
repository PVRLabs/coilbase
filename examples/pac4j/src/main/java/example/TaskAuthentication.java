package example;

import io.avaje.jex.http.Context;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Optional;
import org.pac4j.core.credentials.Credentials;
import org.pac4j.core.credentials.TokenCredentials;
import org.pac4j.core.credentials.UsernamePasswordCredentials;
import org.pac4j.core.profile.CommonProfile;
import org.pac4j.core.profile.UserProfile;
import org.springframework.security.crypto.bcrypt.BCrypt;

final class TaskAuthentication {
    static final int MAX_PASSWORD_BYTES = 72;

    private final UserRepository users;
    private final byte[] apiToken;
    private final String dummyHash = BCrypt.hashpw("unused", BCrypt.gensalt());

    TaskAuthentication(UserRepository users, String apiToken) {
        this.users = users;
        this.apiToken = apiToken.getBytes(StandardCharsets.UTF_8);
    }

    static boolean exceedsPasswordLimit(String value) {
        return value.length() > MAX_PASSWORD_BYTES || value.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES;
    }

    Optional<Credentials> password(Credentials credentials) {
        var input = (UsernamePasswordCredentials) credentials;
        if (input.getUsername().length() > 80 || exceedsPasswordLimit(input.getPassword())) {
            return Optional.empty();
        }
        var account = users.findByUsername(input.getUsername());
        // Perform a bcrypt check even for an unknown username.
        String hash = account.map(UserRepository.Account::passwordHash).orElse(dummyHash);
        return BCrypt.checkpw(input.getPassword(), hash)
            ? account.map(user -> identify(credentials, user)) : Optional.empty();
    }

    Optional<Credentials> bearer(Credentials credentials) {
        var token = (TokenCredentials) credentials;
        if (!MessageDigest.isEqual(apiToken, token.getToken().getBytes(StandardCharsets.UTF_8))) {
            return Optional.empty();
        }
        // The example provisions one API token for Alice's account.
        return users.findByUsername("alice").map(user -> identify(credentials, user));
    }

    // Both controllers take ownership from the profile established by their authentication filter.
    static long owner(Context context) {
        return Long.parseLong(context.attribute(UserProfile.class).getId());
    }

    private static Credentials identify(Credentials credentials, UserRepository.Account account) {
        var profile = new CommonProfile();
        profile.setId(Long.toString(account.id()));
        profile.addAttribute("username", account.username());
        credentials.setUserProfile(profile);
        return credentials;
    }
}
