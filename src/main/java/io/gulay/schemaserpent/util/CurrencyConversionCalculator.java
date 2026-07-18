/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.util;

import lombok.val;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Component
public class CurrencyConversionCalculator {
    public static final int RATE_SCALE = 10;
    public static final int PRICE_SCALE = 4;

    public BigDecimal normalizeRate(BigDecimal quotedTryRate, int unit) {
        if (quotedTryRate == null || quotedTryRate.signum() <= 0) {
            throw new IllegalArgumentException("Quoted TRY rate must be positive");
        }
        if (unit < 1) {
            throw new IllegalArgumentException("Currency unit must be positive");
        }
        return quotedTryRate.divide(BigDecimal.valueOf(unit), RATE_SCALE, RoundingMode.HALF_UP);
    }

    public BigDecimal toTry(BigDecimal amount, BigDecimal normalizedTryRate) {
        validateAmount(amount);
        validateNormalizedRate(normalizedTryRate);
        return amount.multiply(normalizedTryRate).setScale(PRICE_SCALE, RoundingMode.HALF_UP);
    }

    public BigDecimal convert(
            BigDecimal amount,
            BigDecimal sourceNormalizedTryRate,
            BigDecimal targetNormalizedTryRate
    ) {
        validateAmount(amount);
        validateNormalizedRate(sourceNormalizedTryRate);
        validateNormalizedRate(targetNormalizedTryRate);
        val tryAmount = amount.multiply(sourceNormalizedTryRate);
        return tryAmount.divide(targetNormalizedTryRate, PRICE_SCALE, RoundingMode.HALF_UP);
    }

    private void validateAmount(BigDecimal amount) {
        if (amount == null || amount.signum() < 0) {
            throw new IllegalArgumentException("Currency amount must be present and non-negative");
        }
    }

    private void validateNormalizedRate(BigDecimal rate) {
        if (rate == null || rate.signum() <= 0) {
            throw new IllegalArgumentException("Normalized TRY rate must be positive");
        }
    }
}
