package example;

import java.util.List;

final class TaskService {
    static final int MAX_TITLE_LENGTH = 160;

    private final TaskRepository tasks;

    TaskService(TaskRepository tasks) {
        this.tasks = tasks;
    }

    List<TaskRepository.Task> findAll(long owner) {
        return tasks.findAll(owner);
    }

    boolean add(long owner, String title) {
        String trimmed = title == null ? "" : title.strip();
        if (trimmed.isEmpty() || trimmed.length() > MAX_TITLE_LENGTH) {
            return false;
        }
        tasks.insert(owner, trimmed);
        return true;
    }

    boolean complete(long owner, long id) {
        return tasks.complete(owner, id);
    }
}
