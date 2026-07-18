/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.ingestion;

import io.gulay.schemaserpent.config.ImportDirectoryProperties;
import io.gulay.schemaserpent.config.ImportPathResolver;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.nio.file.attribute.FileTime;
import java.util.Comparator;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static io.gulay.schemaserpent.util.StackTraceFormatter.asString;

@Slf4j
@Component
@RequiredArgsConstructor
public class ImportDirectoryListener {
    private static final Set<String> SUPPORTED_EXTENSIONS = Set.of("xls", "xlsx", "csv", "tsv");

    private final ImportDirectoryProperties properties;
    private final ImportPathResolver pathResolver;
    private final VendorPriceFileProcessor fileProcessor;
    private final ImportAuditService auditService;
    private final Set<Path> scheduledFiles = ConcurrentHashMap.newKeySet();

    private volatile WatchService watchService;
    private volatile ThreadPoolExecutor executor;

    public void listen() {
        val directory = pathResolver.resolve(properties.path());
        try {
            Files.createDirectories(directory);
            auditService.initializeDirectories();
            auditService.recoverInterruptedImports();
            executor = createExecutor();
            watchService = FileSystems.getDefault().newWatchService();
            directory.register(watchService, StandardWatchEventKinds.ENTRY_CREATE);
            submitExistingFiles(directory);
            log.info("Listening for vendor price files in {} with {} import workers",
                    directory, properties.parallelism());
            watch(directory);
        } catch (ClosedWatchServiceException exception) {
            log.info("Import directory listener stopped");
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot listen to import directory " + directory, exception);
        } finally {
            shutdownExecutor();
        }
    }

    private void watch(Path directory) {
        while (!Thread.currentThread().isInterrupted()) {
            try {
                val key = watchService.take();
                processEvents(directory, key);
                if (!key.reset()) {
                    throw new IllegalStateException("Import directory is no longer accessible: " + directory);
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void processEvents(Path directory, WatchKey key) {
        val events = key.pollEvents();
        events.stream()
                .filter(event -> event.kind() != StandardWatchEventKinds.OVERFLOW)
                .map(event -> resolveEventPath(directory, event))
                .forEach(this::submit);

        if (events.stream().anyMatch(event -> event.kind() == StandardWatchEventKinds.OVERFLOW)) {
            log.warn("Import directory event overflow detected; rescanning {}", directory);
            submitExistingFiles(directory);
        }
    }

    private Path resolveEventPath(Path directory, WatchEvent<?> event) {
        return directory.resolve((Path) event.context()).toAbsolutePath().normalize();
    }

    private void submitExistingFiles(Path directory) {
        try (val files = Files.list(directory)) {
            files.filter(Files::isRegularFile)
                    .filter(this::isSupported)
                    .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                    .forEach(this::submit);
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot scan import directory " + directory, exception);
        }
    }

    private void submit(Path file) {
        if (!Files.isRegularFile(file) || !isSupported(file) || !scheduledFiles.add(file)) {
            return;
        }
        try {
            executor.execute(() -> process(file));
        } catch (RejectedExecutionException exception) {
            scheduledFiles.remove(file);
            throw exception;
        }
    }

    private void process(Path file) {
        ImportAuditService.ImportContext importContext = null;
        try {
            importContext = auditService.start(file);
            awaitStable(file);
            val result = fileProcessor.process(file, importContext);
            auditService.complete(importContext, result);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            if (importContext != null) {
                auditService.interrupted(importContext, exception);
            }
            log.warn("Vendor price file processing interrupted: {}; action=leaving source file in place "
                    + "for retry after restart", file);
        } catch (Exception exception) {
            if (importContext != null) {
                log.error("Vendor price file processing failed: {}; action=writing FAILED audit manifest "
                        + "and moving source file to the error directory\n{}", file, asString(exception));
                auditService.failed(importContext, exception);
            } else {
                log.error("Vendor price file processing failed before audit initialization: {}; "
                        + "action=leaving source file in place for operator recovery\n{}",
                        file, asString(exception));
            }
        } finally {
            scheduledFiles.remove(file);
        }
    }

    private void awaitStable(Path file) throws IOException, InterruptedException {
        var previous = snapshot(file);
        var remainingChecks = properties.requiredStableChecks();
        while (remainingChecks > 0) {
            Thread.sleep(properties.stabilityCheckInterval().toMillis());
            val current = snapshot(file);
            remainingChecks = current.equals(previous)
                    ? remainingChecks - 1
                    : properties.requiredStableChecks();
            previous = current;
        }
    }

    private FileSnapshot snapshot(Path file) throws IOException {
        return new FileSnapshot(Files.size(file), Files.getLastModifiedTime(file));
    }

    private boolean isSupported(Path file) {
        val fileName = file.getFileName().toString();
        val extensionSeparator = fileName.lastIndexOf('.');
        return extensionSeparator > -1 && SUPPORTED_EXTENSIONS.contains(
                fileName.substring(extensionSeparator + 1).toLowerCase(Locale.ROOT));
    }

    private ThreadPoolExecutor createExecutor() {
        val threadSequence = new AtomicInteger();
        val queue = new ArrayBlockingQueue<Runnable>(properties.queueCapacity());
        return new ThreadPoolExecutor(
                properties.parallelism(),
                properties.parallelism(),
                0L,
                TimeUnit.MILLISECONDS,
                queue,
                task -> {
                    val thread = new Thread(task, "vendor-price-import-" + threadSequence.incrementAndGet());
                    thread.setDaemon(false);
                    return thread;
                },
                this::enqueueWithBackpressure);
    }

    private void enqueueWithBackpressure(Runnable task, ThreadPoolExecutor currentExecutor) {
        if (currentExecutor.isShutdown()) {
            throw new RejectedExecutionException("Import executor is shutting down");
        }
        try {
            currentExecutor.getQueue().put(task);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new RejectedExecutionException("Interrupted while queuing an import file", exception);
        }
    }

    @PreDestroy
    public void close() {
        val currentWatchService = watchService;
        if (currentWatchService != null) {
            try {
                currentWatchService.close();
            } catch (IOException exception) {
                log.warn("Could not close import directory watch service; action=continuing executor shutdown\n{}",
                        asString(exception));
            }
        }
        shutdownExecutor();
    }

    private void shutdownExecutor() {
        val currentExecutor = executor;
        if (currentExecutor == null || currentExecutor.isShutdown()) {
            return;
        }
        currentExecutor.shutdown();
        try {
            if (!currentExecutor.awaitTermination(30, TimeUnit.SECONDS)) {
                currentExecutor.shutdownNow();
            }
        } catch (InterruptedException exception) {
            currentExecutor.shutdownNow();
            Thread.currentThread().interrupt();
            log.warn("Interrupted while waiting for import workers to stop; action=forcing executor shutdown");
        }
    }

    private record FileSnapshot(long size, FileTime modifiedAt) {
    }
}
