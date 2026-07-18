/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Validated
@ConfigurationProperties(prefix = "schema-serpent.ai")
public record AiExecutionProperties(
        @NotBlank @Pattern(regexp = "^(lm-studio|openai)$") String provider,
        @Min(1) @Max(16) int maxConcurrentRequests,
        @Min(1) @Max(10) int retryAttempts,
        @NotNull Duration retryDelay
) {
    public AiExecutionProperties {
        if (retryDelay != null && (retryDelay.isNegative() || retryDelay.isZero())) {
            throw new IllegalArgumentException("schema-serpent.ai.retry-delay must be greater than zero");
        }
    }
}
