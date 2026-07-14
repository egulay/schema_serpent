package io.gulay.schemaserpent.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.nio.file.Path;
import java.time.Duration;

@Validated
@ConfigurationProperties(prefix = "schema-serpent.import-directory")
public record ImportDirectoryProperties(
        @NotNull Path path,
        @NotNull Path archivePath,
        @NotNull Path errorPath,
        @NotNull Path logPath,
        @NotNull Path rejectedPath,
        @Min(1) @Max(8) int parallelism,
        @Min(1) int queueCapacity,
        @Min(1) @Max(5000) int chunkSize,
        @NotNull Duration stabilityCheckInterval,
        @Min(1) int requiredStableChecks
) {
}
