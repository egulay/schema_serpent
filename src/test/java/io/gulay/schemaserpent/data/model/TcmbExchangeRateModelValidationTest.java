/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.model;

import jakarta.validation.Validation;
import lombok.val;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertTrue;

class TcmbExchangeRateModelValidationTest {
    @Test
    void acceptsValidExchangeRate() {
        assertTrue(violations(validRate()).isEmpty());
    }

    @Test
    void validatesRequiredFormatsAndPositiveValues() {
        val rate = TcmbExchangeRateModel.builder()
                .id(UUID.randomUUID())
                .currencyCode("usd")
                .currencyName(" ")
                .unit(0)
                .forexBuying(BigDecimal.ZERO)
                .forexSelling(new BigDecimal("-1"))
                .build();

        val properties = violations(rate).stream()
                .map(violation -> violation.getPropertyPath().toString())
                .collect(Collectors.toSet());

        assertTrue(properties.containsAll(java.util.Set.of(
                "rateDate", "currencyCode", "currencyName", "unit", "forexBuying", "forexSelling")));
    }

    private TcmbExchangeRateModel validRate() {
        return TcmbExchangeRateModel.builder()
                .id(UUID.randomUUID())
                .rateDate(LocalDate.of(2026, 7, 17))
                .currencyCode("USD")
                .currencyName("US DOLLAR")
                .unit(1)
                .forexBuying(new BigDecimal("46.9858"))
                .forexSelling(new BigDecimal("47.0705"))
                .bulletinNumber("2026/131")
                .build();
    }

    private java.util.Set<jakarta.validation.ConstraintViolation<TcmbExchangeRateModel>> violations(
            TcmbExchangeRateModel model
    ) {
        try (val factory = Validation.buildDefaultValidatorFactory()) {
            return factory.getValidator().validate(model);
        }
    }
}
