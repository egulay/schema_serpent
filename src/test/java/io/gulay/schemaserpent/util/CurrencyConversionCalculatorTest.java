/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.util;

import lombok.val;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CurrencyConversionCalculatorTest {
    private final CurrencyConversionCalculator calculator = new CurrencyConversionCalculator();

    @Test
    void normalizesRatesQuotedForMultipleUnits() {
        assertEquals(new BigDecimal("0.2906470000"),
                calculator.normalizeRate(new BigDecimal("29.0647"), 100));
    }

    @Test
    void convertsToTryWithPriceRounding() {
        assertEquals(new BigDecimal("470.7050"),
                calculator.toTry(new BigDecimal("10"), new BigDecimal("47.0705")));
    }

    @Test
    void crossConvertsThroughTry() {
        val result = calculator.convert(
                new BigDecimal("10"),
                new BigDecimal("47.0705"),
                new BigDecimal("53.8435"));

        assertEquals(new BigDecimal("8.7421"), result);
    }

    @Test
    void rejectsInvalidAmountsRatesAndUnits() {
        assertThrows(IllegalArgumentException.class,
                () -> calculator.normalizeRate(BigDecimal.ONE, 0));
        assertThrows(IllegalArgumentException.class,
                () -> calculator.normalizeRate(BigDecimal.ZERO, 1));
        assertThrows(IllegalArgumentException.class,
                () -> calculator.toTry(new BigDecimal("-1"), BigDecimal.ONE));
        assertThrows(IllegalArgumentException.class,
                () -> calculator.convert(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ZERO));
    }
}
