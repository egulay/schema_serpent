/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent;

import io.gulay.schemaserpent.ingestion.ImportDirectoryListener;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

import static io.gulay.schemaserpent.util.StackTraceFormatter.asString;

@Slf4j
@SpringBootApplication
@EnableScheduling
@ConfigurationPropertiesScan
@RequiredArgsConstructor
public class SchemaSerpentApplication implements CommandLineRunner {
    private final ImportDirectoryListener importDirectoryListener;

    public static void main(String[] args) {
        SpringApplication.run(SchemaSerpentApplication.class, args);
    }

    @Override
    public void run(@NonNull String @NonNull ... args) {
        try {
            importDirectoryListener.listen();
        } catch (RuntimeException exception) {
            log.error("Schema Serpent command-line workflow failed; action=aborting application startup "
                    + "with a non-zero process exit\n{}", asString(exception));
            throw exception;
        }
    }
}
