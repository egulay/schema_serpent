/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.config;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.net.URI;
import java.time.Duration;
import java.time.ZoneId;

@Validated
@ConfigurationProperties(prefix = "schema-serpent.tcmb")
public record TcmbExchangeRateProperties(
        @NotNull URI sourceUrl,
        @NotNull Duration connectTimeout,
        @NotNull Duration readTimeout,
        @NotBlank String timeZone
) {
    public TcmbExchangeRateProperties {
        if (connectTimeout != null && (connectTimeout.isNegative() || connectTimeout.isZero())) {
            throw new IllegalArgumentException("schema-serpent.tcmb.connect-timeout must be greater than zero");
        }
        if (readTimeout != null && (readTimeout.isNegative() || readTimeout.isZero())) {
            throw new IllegalArgumentException("schema-serpent.tcmb.read-timeout must be greater than zero");
        }
        if (timeZone != null && !timeZone.isBlank()) {
            timeZone = ZoneId.of(timeZone).getId();
        }
    }

    public ZoneId zoneId() {
        return ZoneId.of(timeZone);
    }
}
