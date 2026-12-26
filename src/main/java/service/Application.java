package service;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/** Spring Boot entry point for the document parsing API. */
@SpringBootApplication
@EnableConfigurationProperties(Settings.class)
public class Application {
    /** Starts the embedded web server and registers the configured application components. */
    public static void main(String[] args) { SpringApplication.run(Application.class, args); }
}
