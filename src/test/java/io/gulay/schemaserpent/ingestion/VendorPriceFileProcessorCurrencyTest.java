/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.ingestion;

import io.gulay.schemaserpent.config.ImportDirectoryProperties;
import io.gulay.schemaserpent.config.TcmbExchangeRateProperties;
import io.gulay.schemaserpent.data.model.VendorPriceModel;
import io.gulay.schemaserpent.data.repository.VendorPriceReportRepository;
import io.gulay.schemaserpent.data.service.TcmbExchangeRateService;
import io.gulay.schemaserpent.ingestion.transformation.TransformationEngine;
import io.gulay.schemaserpent.ingestion.transformation.TransformationRowResult;
import io.gulay.schemaserpent.ingestion.transformation.TransformationScenario;
import io.gulay.schemaserpent.ingestion.transformation.TransformationScenarioGenerator;
import io.gulay.schemaserpent.ingestion.transformation.VendorPriceDraft;
import io.gulay.schemaserpent.util.CurrencyConversionCalculator;
import lombok.val;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static io.gulay.schemaserpent.ingestion.transformation.TransformationRowResult.Status.ACCEPTED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VendorPriceFileProcessorCurrencyTest {
    @TempDir
    Path temporaryDirectory;

    private final TransformationScenarioGenerator scenarioGenerator = mock(TransformationScenarioGenerator.class);
    private final TransformationEngine transformationEngine = mock(TransformationEngine.class);
    private final VendorPriceReportRepository repository = mock(VendorPriceReportRepository.class);
    private final ImportAuditService auditService = mock(ImportAuditService.class);
    private final TcmbExchangeRateService exchangeRateService = mock(TcmbExchangeRateService.class);
    private final TcmbExchangeRateProperties tcmbProperties = new TcmbExchangeRateProperties(
            URI.create("https://www.tcmb.gov.tr/kurlar/today.xml"),
            Duration.ofSeconds(1), Duration.ofSeconds(1), "Europe/Istanbul");
    private VendorPriceFileProcessor processor;
    private TransformationScenario scenario;
    private TransformationRowResult accepted;

    @BeforeEach
    void setUp() {
        val importProperties = new ImportDirectoryProperties(
                Path.of("import"), Path.of("archive"), Path.of("error"), Path.of("logs"),
                Path.of("rejected"), 1, 10, 100, 3, Duration.ofMillis(1), Duration.ofMillis(1), 1);
        processor = new VendorPriceFileProcessor(
                scenarioGenerator, transformationEngine, repository, importProperties, new ObjectMapper(),
                auditService, exchangeRateService, tcmbProperties, new CurrencyConversionCalculator(),
                new StreamingTabularFileReader(), new ImportRetryExecutor(importProperties));
        scenario = new TransformationScenario(null, 1, List.of(), List.of(), BigDecimal.ONE, List.of());
        accepted = new TransformationRowResult(2, ACCEPTED,
                new VendorPriceDraft("Solgar", "SOL-1", "Vitamin C", null, "Vitamins",
                        new BigDecimal("10.00"), new BigDecimal("8.00"), new BigDecimal("20"), "USD"),
                List.of(), List.of());
    }

    @Test
    void convertsPricesToTryAndStoresRateAuditFields() throws Exception {
        val file = temporaryDirectory.resolve("prices.csv");
        Files.writeString(file, "Vendor\nSolgar\n");
        val today = LocalDate.now(tcmbProperties.zoneId());
        val rateDate = today.minusDays(1);
        val quote = new TcmbExchangeRateService.ExchangeRateQuote(
                "USD", "US DOLLAR", today, rateDate, 1,
                new BigDecimal("46.98"), new BigDecimal("47.0705"),
                new BigDecimal("47.0705000000"), "2026/131");
        prepareTransformation(today, rateDate, quote);
        val captured = new AtomicReference<List<VendorPriceModel>>();
        doAnswer(invocation -> {
            captured.set(invocation.getArgument(0));
            return 1;
        }).when(repository).saveAll(anyList());

        val context = context(file);
        val result = processor.process(file, context);

        val model = captured.get().get(0);
        assertEquals(new BigDecimal("470.7050"), model.getListPriceTry());
        assertEquals(new BigDecimal("376.5640"), model.getSalePriceTry());
        assertEquals("USD", model.getCurrency());
        assertEquals("TRY", model.getConvertedCurrency());
        assertEquals(rateDate, model.getExchangeRateDate());
        assertEquals(new BigDecimal("47.0705000000"), model.getExchangeRateValue());
        assertEquals(context.importId(), model.getImportId());
        assertEquals(1, result.insertedRows());
        verify(auditService).sourceMetadata(eq(context), eq(result.sourceFileHash()),
                eq(VendorPriceFilePreview.FileFormat.CSV), anyLong());
        verify(auditService).transformationScenario(eq(context), anyMap());
    }

    @Test
    void rejectsOnlyRowsWhoseCurrencyCannotBeConverted() throws Exception {
        val file = temporaryDirectory.resolve("prices.csv");
        Files.writeString(file, "Vendor\nSolgar\n");
        val today = LocalDate.now(tcmbProperties.zoneId());
        when(scenarioGenerator.generate(any())).thenReturn(scenario);
        when(transformationEngine.transformPreview(eq(scenario), anyList(), anyList()))
                .thenReturn(List.of(accepted));
        when(transformationEngine.transform(eq(scenario), any())).thenReturn(accepted);
        when(exchangeRateService.ensureRatesAvailable(today)).thenReturn(today.minusDays(1));
        when(exchangeRateService.getRate("USD", today))
                .thenThrow(new IllegalArgumentException("USD unavailable"));

        val context = context(file);
        val result = processor.process(file, context);

        assertEquals(0, result.insertedRows());
        assertEquals(1, result.rejectedRows());
        verify(auditService).rejected(eq(context), any(TransformationRowResult.class));
    }

    private void prepareTransformation(
            LocalDate today,
            LocalDate rateDate,
            TcmbExchangeRateService.ExchangeRateQuote quote
    ) {
        when(scenarioGenerator.generate(any())).thenReturn(scenario);
        when(transformationEngine.transformPreview(eq(scenario), anyList(), anyList()))
                .thenReturn(List.of(accepted));
        when(transformationEngine.transform(eq(scenario), any())).thenReturn(accepted);
        when(exchangeRateService.ensureRatesAvailable(today)).thenReturn(rateDate);
        when(exchangeRateService.getRate("USD", today)).thenReturn(quote);
    }

    private ImportAuditService.ImportContext context(Path file) {
        return new ImportAuditService.ImportContext(
                UUID.randomUUID(), file, file.getFileName().toString(), "audit",
                OffsetDateTime.now(ZoneOffset.UTC));
    }
}
