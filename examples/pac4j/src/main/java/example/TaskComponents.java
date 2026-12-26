package example;

import pvrlabs.coilbase.jex.pac4j.Pac4jBearer;
import pvrlabs.coilbase.jex.pac4j.Pac4jBrowser;

record TaskComponents(TaskService tasks, Pac4jBrowser browser, Pac4jBearer bearer) {}
