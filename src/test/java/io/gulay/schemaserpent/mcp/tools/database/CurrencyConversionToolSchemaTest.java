/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.mcp.tools.database;

import io.gulay.schemaserpent.data.report.ExchangeRateReportRequest;
import lombok.val;
import org.junit.jupiter.api.Test;
import org.springframework.ai.util.json.schema.JsonSchemaGenerator;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CurrencyConversionToolSchemaTest {
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void conversionDateIsOptionalButCoreInputsAreRequired() throws NoSuchMethodException {
        val method = CurrencyConversionTools.class.getMethod(
                "convertCurrency", BigDecimal.class, String.class, String.class, String.class);
        val schema = objectMapper.readTree(JsonSchemaGenerator.generateForMethodInput(method));
        val required = schema.path("required").toString();

        assertTrue(required.contains("\"amount\""));
        assertTrue(required.contains("\"sourceCurrency\""));
        assertTrue(required.contains("\"targetCurrency\""));
        assertFalse(required.contains("\"date\""));
    }

    @Test
    void exchangeRateListDateIsOptional() throws NoSuchMethodException {
        val method = CurrencyConversionTools.class.getMethod("exchangeRates", String.class);
        val schema = objectMapper.readTree(JsonSchemaGenerator.generateForMethodInput(method));

        assertFalse(schema.path("required").toString().contains("\"date\""));
    }

    @Test
    void historicalReportSchemaExposesBoundedEnums() throws NoSuchMethodException {
        val method = CurrencyConversionTools.class.getMethod(
                "exchangeRateReport", ExchangeRateReportRequest.class);
        val schema = JsonSchemaGenerator.generateForMethodInput(method);

        assertTrue(schema.contains("FOREX_SELLING"));
        assertTrue(schema.contains("WEEKLY"));
        assertTrue(schema.contains("PERCENT_CHANGE"));
    }
}
