/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.ingestion;

import io.gulay.schemaserpent.config.ImportDirectoryProperties;
import io.gulay.schemaserpent.config.TcmbExchangeRateProperties;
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
import org.springframework.dao.TransientDataAccessResourceException;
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
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static io.gulay.schemaserpent.ingestion.transformation.TransformationRowResult.Status.ACCEPTED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VendorPriceFileProcessorChunkTest {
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
    private final ImportDirectoryProperties importProperties = new ImportDirectoryProperties(
            Path.of("import"), Path.of("archive"), Path.of("error"), Path.of("logs"), Path.of("rejected"),
            1, 10, 2, 3, Duration.ofMillis(1), Duration.ofMillis(1), 1);
    private VendorPriceFileProcessor processor;

    @BeforeEach
    void setUp() {
        val scenario = new TransformationScenario(null, 1, List.of(), List.of(), BigDecimal.ONE, List.of());
        when(scenarioGenerator.generate(any())).thenReturn(scenario);
        when(transformationEngine.transformPreview(any(), anyList(), anyList()))
                .thenReturn(List.of(accepted(2)));
        when(transformationEngine.transform(any(), any())).thenAnswer(invocation -> {
            VendorPriceFilePreview.SourceRow row = invocation.getArgument(1);
            return accepted(row.rowNumber());
        });
        val today = LocalDate.now(tcmbProperties.zoneId());
        when(exchangeRateService.ensureRatesAvailable(today)).thenReturn(today.minusDays(1));
        when(exchangeRateService.getRate("USD", today)).thenReturn(new TcmbExchangeRateService.ExchangeRateQuote(
                "USD", "US DOLLAR", today, today.minusDays(1), 1,
                new BigDecimal("46.98"), new BigDecimal("47.0705"),
                new BigDecimal("47.0705000000"), "2026/131"));
        when(repository.findImportedSourceRows(anyString(), anyInt(), anyInt())).thenReturn(Set.of());
        processor = new VendorPriceFileProcessor(
                scenarioGenerator, transformationEngine, repository, importProperties, new ObjectMapper(),
                auditService, exchangeRateService, tcmbProperties, new CurrencyConversionCalculator(),
                new StreamingTabularFileReader(), new ImportRetryExecutor(importProperties));
    }

    @Test
    void rejectsExhaustedTransientChunkAndContinuesWithNextChunk() throws Exception {
        val file = file();
        val saveAttempts = new AtomicInteger();
        doAnswer(invocation -> {
            if (saveAttempts.incrementAndGet() <= 3) {
                throw new TransientDataAccessResourceException("database temporarily unavailable");
            }
            return ((List<?>) invocation.getArgument(0)).size();
        }).when(repository).saveAll(anyList());

        val result = processor.process(file, context(file));

        assertEquals(3, result.totalRows());
        assertEquals(1, result.insertedRows());
        assertEquals(2, result.rejectedRows());
        assertEquals(4, saveAttempts.get());
        verify(auditService, times(2)).rejected(any(), any(TransformationRowResult.class));
    }

    @Test
    void reimportTransformsOnlyRowsMissingFromTheSameFileHash() throws Exception {
        val file = file();
        val lookupAttempts = new AtomicInteger();
        when(repository.findImportedSourceRows(anyString(), anyInt(), anyInt()))
                .thenAnswer(invocation -> lookupAttempts.getAndIncrement() == 0 ? Set.of(2, 3) : Set.of());
        when(repository.saveAll(anyList())).thenAnswer(invocation -> ((List<?>) invocation.getArgument(0)).size());

        val result = processor.process(file, context(file));

        assertEquals(3, result.totalRows());
        assertEquals(1, result.insertedRows());
        assertEquals(2, result.duplicateRows());
        verify(transformationEngine, times(1)).transform(any(), any());
    }

    @Test
    void stopsAfterThreeConsecutiveExhaustedChunks() throws Exception {
        val file = temporaryDirectory.resolve("persistent-outage.csv");
        Files.writeString(file, "Vendor\nA\nB\nC\nD\nE\nF\nG\n");
        val saveAttempts = new AtomicInteger();
        doAnswer(invocation -> {
            saveAttempts.incrementAndGet();
            throw new TransientDataAccessResourceException("database remains unavailable");
        }).when(repository).saveAll(anyList());

        assertThrows(IllegalStateException.class, () -> processor.process(file, context(file)));

        assertEquals(9, saveAttempts.get());
        verify(auditService, times(6)).rejected(any(), any(TransformationRowResult.class));
    }

    @Test
    void reopensSourceAfterIoFailureAndContinuesAfterLastCompletedChunk() throws Exception {
        val file = file();
        val streamingReader = mock(StreamingTabularFileReader.class);
        val preview = new VendorPriceFilePreview(
                file.getFileName().toString(), VendorPriceFilePreview.FileFormat.CSV, null, 1,
                List.of("Vendor"), List.of(new VendorPriceFilePreview.SourceRow(2, List.of("Solgar"))));
        when(streamingReader.preview(any(), any(), anyInt(), anyInt())).thenReturn(preview);
        val readAttempts = new AtomicInteger();
        doAnswer(invocation -> {
            val afterRow = invocation.getArgument(2, Long.class);
            Consumer<VendorPriceFilePreview.SourceRow> consumer = invocation.getArgument(3);
            if (readAttempts.incrementAndGet() == 1) {
                assertEquals(0, afterRow);
                consumer.accept(new VendorPriceFilePreview.SourceRow(2, List.of("Solgar")));
                consumer.accept(new VendorPriceFilePreview.SourceRow(3, List.of("Orzax")));
                throw new java.io.IOException("temporary read failure");
            }
            assertEquals(3, afterRow);
            consumer.accept(new VendorPriceFilePreview.SourceRow(4, List.of("Braun")));
            return null;
        }).when(streamingReader).readRows(any(), any(), anyLong(), any());
        when(repository.saveAll(anyList())).thenAnswer(invocation -> ((List<?>) invocation.getArgument(0)).size());
        processor = new VendorPriceFileProcessor(
                scenarioGenerator, transformationEngine, repository, importProperties, new ObjectMapper(),
                auditService, exchangeRateService, tcmbProperties, new CurrencyConversionCalculator(),
                streamingReader, new ImportRetryExecutor(importProperties));

        val result = processor.process(file, context(file));

        assertEquals(3, result.insertedRows());
        assertEquals(2, readAttempts.get());
        verify(repository, times(2)).saveAll(anyList());
    }

    private Path file() throws Exception {
        val file = temporaryDirectory.resolve("prices.csv");
        Files.writeString(file, "Vendor\nSolgar\nOrzax\nBraun\n");
        return file;
    }

    private TransformationRowResult accepted(long rowNumber) {
        return new TransformationRowResult(
                rowNumber,
                ACCEPTED,
                new VendorPriceDraft(
                        "Vendor", "CODE-" + rowNumber, "Product", null, "Category",
                        new BigDecimal("10.00"), new BigDecimal("8.00"),
                        new BigDecimal("20"), "USD"),
                List.of(),
                List.of());
    }

    private ImportAuditService.ImportContext context(Path file) {
        return new ImportAuditService.ImportContext(
                UUID.randomUUID(), file, file.getFileName().toString(), "audit",
                OffsetDateTime.now(ZoneOffset.UTC));
    }
}
