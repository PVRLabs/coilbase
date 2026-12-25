package example;

import io.avaje.http.api.Controller;
import io.avaje.http.api.Get;
import io.avaje.http.api.Post;
import io.avaje.jex.http.Context;
import java.util.List;

/** Exposes the task operations used by Bearer clients. */
@Controller("/api/tasks")
public final class TaskApiController {
    private final TaskRepository tasks;

    public TaskApiController(TaskRepository tasks) {
        this.tasks = tasks;
    }

    @Get
    public List<TaskRepository.Task> findAll(Context context) {
        return tasks.findAll(TaskAuthentication.owner(context));
    }

    @Post("/{id}/complete")
    public void completeTask(Context context, long id) {
        context.writeEmpty(tasks.complete(TaskAuthentication.owner(context), id) ? 204 : 404);
    }
}
