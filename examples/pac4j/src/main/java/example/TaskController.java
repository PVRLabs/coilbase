package example;

import io.avaje.http.api.Controller;
import io.avaje.http.api.Get;
import io.avaje.http.api.Post;
import io.avaje.jex.http.Context;
import java.util.List;
import org.pac4j.core.profile.UserProfile;
import pvrlabs.coilbase.jex.pac4j.Pac4jBrowser;

/** Serves login and the browser task tracker API. */
@Controller
public final class TaskController {
    private final TaskRepository tasks;
    private final Pac4jBrowser browser;

    public TaskController(TaskRepository tasks, Pac4jBrowser browser) {
        this.tasks = tasks;
        this.browser = browser;
    }

    public record LoginForm(String csrfToken) {}
    public record Account(String username, String csrfToken, List<TaskRepository.Task> tasks) {}
    public record NewTask(String title) {}

    @Get("/login/csrf")
    public LoginForm loginCsrf(Context context) {
        return new LoginForm(browser.csrfToken(context));
    }

    @Post("/login")
    public void login(Context context) {
        browser.login(context);
    }

    @Post("/logout")
    public void logout(Context context) {
        browser.logout(context);
    }

    @Get("/account")
    public Account account(Context context) {
        var profile = context.attribute(UserProfile.class);
        return new Account((String) profile.getAttribute("username"), browser.csrfToken(context),
            tasks.findAll(TaskAuthentication.owner(context)));
    }

    @Post("/tasks")
    public void addTask(Context context, NewTask input) {
        String title = input == null || input.title() == null ? "" : input.title().strip();
        if (title.isEmpty() || title.length() > 160) {
            context.status(400).text("Enter a task title of 1 to 160 characters.");
            return;
        }
        tasks.insert(TaskAuthentication.owner(context), title);
        context.writeEmpty(204);
    }

    @Post("/tasks/{id}/complete")
    public void completeTask(Context context, long id) {
        context.writeEmpty(tasks.complete(TaskAuthentication.owner(context), id) ? 204 : 404);
    }
}
