/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.ingestion;

import io.gulay.schemaserpent.config.ImportDirectoryProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.RecoverableDataAccessException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.sql.SQLRecoverableException;
import java.sql.SQLTransientException;
import java.util.function.Supplier;

import static io.gulay.schemaserpent.util.StackTraceFormatter.asString;

@Slf4j
@Component
@RequiredArgsConstructor
public class ImportRetryExecutor {
    private final ImportDirectoryProperties properties;

    public <T> T executeIo(String operation, CheckedSupplier<T> supplier) throws IOException {
        var attempt = 1;
        while (true) {
            try {
                return supplier.get();
            } catch (IOException exception) {
                if (attempt >= properties.chunkRetryAttempts()) {
                    log.error("Import I/O operation exhausted retries: operation={}, attempts={}; "
                                    + "action=propagating failure to import recovery\n{}",
                            operation, attempt, asString(exception));
                    throw exception;
                }
                log.warn("Import I/O operation failed: operation={}, attempt={}/{}; action=retrying after {}\n{}",
                        operation, attempt, properties.chunkRetryAttempts(), properties.chunkRetryDelay(),
                        asString(exception));
                pause(operation);
                attempt++;
            }
        }
    }

    public <T> T executeDatabase(String operation, Supplier<T> supplier) {
        var attempt = 1;
        while (true) {
            try {
                return supplier.get();
            } catch (RuntimeException exception) {
                if (!isTransient(exception)) {
                    throw exception;
                }
                if (attempt >= properties.chunkRetryAttempts()) {
                    log.error("Import database chunk exhausted retries: operation={}, attempts={}; "
                                    + "action=rejecting this chunk and continuing with the next chunk\n{}",
                            operation, attempt, asString(exception));
                    throw new ChunkRetryExhaustedException(operation, attempt, exception);
                }
                log.warn("Import database chunk failed transiently: operation={}, attempt={}/{}; "
                                + "action=retrying after {}\n{}",
                        operation, attempt, properties.chunkRetryAttempts(), properties.chunkRetryDelay(),
                        asString(exception));
                pause(operation);
                attempt++;
            }
        }
    }

    private boolean isTransient(Throwable failure) {
        return failure != null && (failure instanceof TransientDataAccessException
                || failure instanceof RecoverableDataAccessException
                || failure instanceof SQLTransientException
                || failure instanceof SQLRecoverableException
                || isTransient(failure.getCause()));
    }

    private void pause(String operation) {
        try {
            Thread.sleep(properties.chunkRetryDelay().toMillis());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while retrying " + operation, exception);
        }
    }

    @FunctionalInterface
    public interface CheckedSupplier<T> {
        T get() throws IOException;
    }

    public static final class ChunkRetryExhaustedException extends RuntimeException {
        public ChunkRetryExhaustedException(String operation, int attempts, Throwable cause) {
            super(operation + " failed after " + attempts + " attempts", cause);
        }
    }
}
