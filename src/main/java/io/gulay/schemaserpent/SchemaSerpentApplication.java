package io.gulay.schemaserpent;

import io.gulay.schemaserpent.ingestion.ImportDirectoryListener;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

import static io.gulay.schemaserpent.util.StackTraceFormatter.asString;

@Slf4j
@SpringBootApplication
@ConfigurationPropertiesScan
@RequiredArgsConstructor
public class SchemaSerpentApplication implements CommandLineRunner {
    private final ImportDirectoryListener importDirectoryListener;

    public static void main(String[] args) {
        SpringApplication.run(SchemaSerpentApplication.class, args);
    }

    @Override
    public void run(String... args) {
        try {
            importDirectoryListener.listen();
        } catch (RuntimeException exception) {
            log.error("Schema Serpent command-line workflow failed\n{}", asString(exception));
            throw exception;
        }
    }
}
