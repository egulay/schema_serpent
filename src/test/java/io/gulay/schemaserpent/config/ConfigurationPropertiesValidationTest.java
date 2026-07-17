package io.gulay.schemaserpent.config;

import jakarta.validation.Validation;
import lombok.val;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigurationPropertiesValidationTest {

    @Test
    void acceptsValidAiExecutionProperties() {
        val properties = aiExecutionProperties(1, 3);

        assertEquals(1, properties.maxConcurrentRequests());
        assertEquals(3, properties.retryAttempts());
        assertEquals(Duration.ofSeconds(1), properties.retryDelay());
        assertTrue(violations(properties).isEmpty());
    }

    @Test
    void rejectsNonPositiveRetryDelayDuringConstruction() {
        assertThrows(IllegalArgumentException.class,
                () -> new AiExecutionProperties(1, 3, Duration.ZERO));
        assertThrows(IllegalArgumentException.class,
                () -> new AiExecutionProperties(1, 3, Duration.ofSeconds(-1)));
    }

    @Test
    void validatesAiExecutionBounds() {
        val invalid = aiExecutionProperties(0, 11);

        assertEquals(2, violations(invalid).size());
    }

    @Test
    void validatesImportDirectoryBoundsAndRequiredPaths() {
        val invalid = importDirectoryProperties(9, 0, 5001, 0);
        val requiredValuesOnly = importDirectoryProperties(1, 1, 1, 1);

        assertEquals(10, violations(invalid).size());
        assertEquals(6, violations(requiredValuesOnly).size());
    }

    private <T> java.util.Set<jakarta.validation.ConstraintViolation<T>> violations(T value) {
        try (val factory = Validation.buildDefaultValidatorFactory()) {
            return factory.getValidator().validate(value);
        }
    }

    private AiExecutionProperties aiExecutionProperties(int maxConcurrentRequests, int retryAttempts) {
        return new AiExecutionProperties(maxConcurrentRequests, retryAttempts, Duration.ofSeconds(1));
    }

    private ImportDirectoryProperties importDirectoryProperties(
            int parallelism,
            int queueCapacity,
            int chunkSize,
            int requiredStableChecks
    ) {
        return new ImportDirectoryProperties(
                null, null, null, null, null,
                parallelism, queueCapacity, chunkSize, null, requiredStableChecks);
    }
}
