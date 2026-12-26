package example;

import java.util.List;
import pvrlabs.coilbase.RepositoryContext;

record TaskRepository(RepositoryContext db) {
    public record Task(long id, String title, boolean completed) {}

    List<Task> findAll(long owner) {
        return db.query("""
            SELECT id, title, completed FROM tasks WHERE owner_id = :owner ORDER BY id
            """, query -> query.bind("owner", owner)
                .map((row, ctx) -> new Task(row.getLong("id"), row.getString("title"), row.getBoolean("completed")))
                .list());
    }

    void insert(long owner, String title) {
        db.update("INSERT INTO tasks (owner_id, title) VALUES (:owner, :title)",
            update -> update.bind("owner", owner).bind("title", title).execute());
    }

    boolean complete(long owner, long id) {
        // Check ownership in the UPDATE itself so a guessed ID cannot affect another account.
        return db.update("UPDATE tasks SET completed = TRUE WHERE id = :id AND owner_id = :owner",
            update -> update.bind("id", id).bind("owner", owner).execute()) == 1;
    }
}
