package consumer;

import io.avaje.jex.Jex;
import java.nio.file.Files;
import java.nio.file.Path;
import pvrlabs.coilbase.jex.CoilBaseJexApplication;

public final class HelloWorld extends CoilBaseJexApplication {
    @Override protected void registerRoutes(Jex jex) {
        jex.config(config -> config.host("127.0.0.1"));
        jex.get("/", ctx -> ctx.text("Hello World"));
    }

    public static void main(String[] args) throws Exception {
        var server = new HelloWorld().start(0);
        try {
            Files.writeString(Path.of("port"), server.port() + "\n");
            System.in.read();
        } finally {
            server.shutdown();
        }
    }
}
