package example;

import java.util.Optional;
import pvrlabs.coilbase.RepositoryContext;

record UserRepository(RepositoryContext db) {
    record Account(long id, String username, String passwordHash) {}

    Optional<Account> findByUsername(String username) {
        return db.query("SELECT id, username, password_hash FROM users WHERE username = :username",
            query -> query.bind("username", username)
                .map((row, ctx) -> new Account(row.getLong("id"), row.getString("username"),
                    row.getString("password_hash")))
                .findOne());
    }

    void insert(String username, String passwordHash) {
        db.update("INSERT INTO users (username, password_hash) VALUES (:username, :hash)",
            update -> update.bind("username", username).bind("hash", passwordHash).execute());
    }
}
