/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.mcp.tools.database;

import io.gulay.schemaserpent.config.TcmbExchangeRateProperties;
import io.gulay.schemaserpent.data.service.TcmbExchangeRateService;
import io.gulay.schemaserpent.data.service.TcmbExchangeRateReportService;
import io.gulay.schemaserpent.data.report.ExchangeRateReportRequest;
import io.gulay.schemaserpent.data.report.ExchangeRateReportResult;
import io.gulay.schemaserpent.mcp.prompt.SchemaSerpentPrompts;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static io.gulay.schemaserpent.util.StackTraceFormatter.asString;

@Slf4j
@Component
@RequiredArgsConstructor
public class CurrencyConversionTools {
    private final TcmbExchangeRateService exchangeRateService;
    private final TcmbExchangeRateProperties properties;
    private final TcmbExchangeRateReportService reportService;

    @Tool(
            name = "convert_currency",
            description = SchemaSerpentPrompts.CURRENCY_CONVERSION_TOOL_DESCRIPTION
    )
    public TcmbExchangeRateService.CurrencyConversionResult convertCurrency(
            @ToolParam(description = "Non-negative monetary amount to convert.") BigDecimal amount,
            @ToolParam(description = "Three-letter source currency code, such as USD, EUR, or TRY.")
            String sourceCurrency,
            @ToolParam(description = "Three-letter target currency code, such as TRY, USD, or EUR.")
            String targetCurrency,
            @ToolParam(
                    required = false,
                    description = "Optional ISO date such as 2026-07-18. Defaults to today in Europe/Istanbul."
            ) String date
    ) {
        log.info("MCP tool called: convert_currency, amount={}, source={}, target={}, requestedDate={}",
                amount, sourceCurrency, targetCurrency, date);
        try {
            val requestedDate = date(date);
            val result = exchangeRateService.convert(amount, sourceCurrency, targetCurrency, requestedDate);
            log.info("MCP tool completed: convert_currency, result={}, effectiveRateDate={}",
                    result.convertedAmount(), result.effectiveRateDate());
            return result;
        } catch (RuntimeException exception) {
            log.error("MCP tool failed: convert_currency\n{}", asString(exception));
            throw exception;
        }
    }

    @Tool(
            name = "tcmb_exchange_rates",
            description = SchemaSerpentPrompts.TCMB_EXCHANGE_RATES_TOOL_DESCRIPTION
    )
    public List<TcmbExchangeRateService.ExchangeRateQuote> exchangeRates(
            @ToolParam(
                    required = false,
                    description = "Optional ISO date such as 2026-07-18. Defaults to today in Europe/Istanbul."
            ) String date
    ) {
        log.info("MCP tool called: tcmb_exchange_rates, requestedDate={}", date);
        try {
            val requestedDate = date(date);
            val rates = exchangeRateService.getRates(requestedDate);
            log.info("MCP tool completed: tcmb_exchange_rates, effectiveRateDate={}, currencies={}",
                    rates.isEmpty() ? null : rates.get(0).effectiveRateDate(), rates.size());
            return rates;
        } catch (RuntimeException exception) {
            log.error("MCP tool failed: tcmb_exchange_rates\n{}", asString(exception));
            throw exception;
        }
    }

    @Tool(
            name = "tcmb_exchange_rate_report",
            description = SchemaSerpentPrompts.TCMB_EXCHANGE_RATE_REPORT_TOOL_DESCRIPTION
    )
    public ExchangeRateReportResult exchangeRateReport(
            @ToolParam(description = SchemaSerpentPrompts.TCMB_EXCHANGE_RATE_REPORT_TOOL_DESCRIPTION)
            ExchangeRateReportRequest request
    ) {
        log.info("MCP tool called: tcmb_exchange_rate_report, request={}", request);
        try {
            val result = reportService.execute(request);
            log.info("MCP tool completed: tcmb_exchange_rate_report, rows={}", result.rows().size());
            return result;
        } catch (RuntimeException exception) {
            log.error("MCP tool failed: tcmb_exchange_rate_report\n{}", asString(exception));
            throw exception;
        }
    }

    private LocalDate date(String date) {
        return date == null || date.isBlank()
                ? LocalDate.now(properties.zoneId())
                : LocalDate.parse(date.strip());
    }
}
