/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.config;

import jakarta.validation.Validation;
import lombok.val;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigurationPropertiesValidationTest {

    @Test
    void acceptsValidAiExecutionProperties() {
        val properties = aiExecutionProperties(1, 3);

        assertEquals(1, properties.maxConcurrentRequests());
        assertEquals(3, properties.retryAttempts());
        assertEquals("lm-studio", properties.provider());
        assertEquals(Duration.ofSeconds(1), properties.retryDelay());
        assertTrue(violations(properties).isEmpty());
    }

    @Test
    void rejectsNonPositiveRetryDelayDuringConstruction() {
        assertThrows(IllegalArgumentException.class,
                () -> new AiExecutionProperties("lm-studio", 1, 3, Duration.ZERO));
        assertThrows(IllegalArgumentException.class,
                () -> new AiExecutionProperties("lm-studio", 1, 3, Duration.ofSeconds(-1)));
    }

    @Test
    void validatesAiExecutionBounds() {
        val invalid = aiExecutionProperties(0, 11);

        assertEquals(2, violations(invalid).size());
    }

    @Test
    void validatesSupportedAiProvider() {
        val invalid = new AiExecutionProperties("unsupported", 1, 3, Duration.ofSeconds(1));

        assertEquals(1, violations(invalid).size());
    }

    @Test
    void validatesImportDirectoryBoundsAndRequiredPaths() {
        val invalid = importDirectoryProperties(9, 0, 5001, 0);
        val requiredValuesOnly = importDirectoryProperties(1, 1, 1, 1);

        assertEquals(10, violations(invalid).size());
        assertEquals(6, violations(requiredValuesOnly).size());
    }

    @Test
    void rejectsNonPositiveImportChunkRetryDelay() {
        assertThrows(IllegalArgumentException.class, () -> new ImportDirectoryProperties(
                null, null, null, null, null,
                1, 1, 1, 3, Duration.ZERO, Duration.ofSeconds(1), 1));
    }

    @Test
    void acceptsValidTcmbExchangeRateProperties() {
        val properties = tcmbProperties(
                URI.create("https://www.tcmb.gov.tr/kurlar/today.xml"),
                Duration.ofSeconds(5), Duration.ofSeconds(15), "Europe/Istanbul");

        assertTrue(violations(properties).isEmpty());
        assertEquals(java.time.ZoneId.of("Europe/Istanbul"), properties.zoneId());
    }

    @Test
    void rejectsInvalidTcmbTimeoutsAndTimeZone() {
        assertThrows(IllegalArgumentException.class, () -> tcmbProperties(
                URI.create("https://example.test"), Duration.ZERO, Duration.ofSeconds(1), "UTC"));
        assertThrows(IllegalArgumentException.class, () -> tcmbProperties(
                URI.create("https://example.test"), Duration.ofSeconds(1), Duration.ZERO, "UTC"));
        assertThrows(RuntimeException.class, () -> tcmbProperties(
                URI.create("https://example.test"), Duration.ofSeconds(1), Duration.ofSeconds(1), "Invalid/Zone"));
    }

    @Test
    void validatesRequiredTcmbProperties() {
        val invalid = tcmbProperties(null, null, null, "");

        assertEquals(4, violations(invalid).size());
    }

    private <T> java.util.Set<jakarta.validation.ConstraintViolation<T>> violations(T value) {
        try (val factory = Validation.buildDefaultValidatorFactory()) {
            return factory.getValidator().validate(value);
        }
    }

    private AiExecutionProperties aiExecutionProperties(int maxConcurrentRequests, int retryAttempts) {
        return new AiExecutionProperties("lm-studio", maxConcurrentRequests, retryAttempts,
                Duration.ofSeconds(1));
    }

    private ImportDirectoryProperties importDirectoryProperties(
            int parallelism,
            int queueCapacity,
            int chunkSize,
            int requiredStableChecks
    ) {
        return new ImportDirectoryProperties(
                null, null, null, null, null,
                parallelism, queueCapacity, chunkSize, 3, Duration.ofSeconds(1), null, requiredStableChecks);
    }

    private TcmbExchangeRateProperties tcmbProperties(
            URI sourceUrl,
            Duration connectTimeout,
            Duration readTimeout,
            String timeZone
    ) {
        return new TcmbExchangeRateProperties(sourceUrl, connectTimeout, readTimeout, timeZone);
    }
}
