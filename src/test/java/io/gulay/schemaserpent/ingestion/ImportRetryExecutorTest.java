/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.ingestion;

import io.gulay.schemaserpent.config.ImportDirectoryProperties;
import lombok.val;
import org.junit.jupiter.api.Test;
import org.springframework.dao.TransientDataAccessResourceException;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ImportRetryExecutorTest {
    private final ImportRetryExecutor executor = new ImportRetryExecutor(new ImportDirectoryProperties(
            Path.of("import"), Path.of("archive"), Path.of("error"), Path.of("logs"), Path.of("rejected"),
            1, 10, 100, 3, Duration.ofMillis(1), Duration.ofMillis(1), 1));

    @Test
    void retriesIoOperationUntilItSucceeds() throws Exception {
        val attempts = new AtomicInteger();

        val result = executor.executeIo("read chunk", () -> {
            if (attempts.incrementAndGet() < 3) {
                throw new IOException("locked");
            }
            return "ok";
        });

        assertEquals("ok", result);
        assertEquals(3, attempts.get());
    }

    @Test
    void retriesTransientDatabaseOperationUntilItSucceeds() {
        val attempts = new AtomicInteger();

        val result = executor.executeDatabase("save chunk", () -> {
            if (attempts.incrementAndGet() < 3) {
                throw new TransientDataAccessResourceException("temporary");
            }
            return 10;
        });

        assertEquals(10, result);
        assertEquals(3, attempts.get());
    }

    @Test
    void exposesExhaustedTransientChunkAndDoesNotRetryProgrammingFailure() {
        val transientAttempts = new AtomicInteger();
        assertThrows(ImportRetryExecutor.ChunkRetryExhaustedException.class,
                () -> executor.executeDatabase("save chunk", () -> {
                    transientAttempts.incrementAndGet();
                    throw new TransientDataAccessResourceException("temporary");
                }));
        val programmingAttempts = new AtomicInteger();
        assertThrows(IllegalArgumentException.class,
                () -> executor.executeDatabase("save chunk", () -> {
                    programmingAttempts.incrementAndGet();
                    throw new IllegalArgumentException("invalid SQL construction");
                }));

        assertEquals(3, transientAttempts.get());
        assertEquals(1, programmingAttempts.get());
    }
}
