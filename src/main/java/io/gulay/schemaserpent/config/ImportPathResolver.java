/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.config;

import io.gulay.schemaserpent.SchemaSerpentApplication;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.springframework.stereotype.Component;

import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;

@Slf4j
@Component
public class ImportPathResolver {
    private final Path applicationRoot = applicationRoot();

    public Path resolve(Path configuredPath) {
        val normalized = configuredPath.normalize();
        return normalized.isAbsolute()
                ? normalized
                : applicationRoot.resolve(normalized).toAbsolutePath().normalize();
    }

    public Path applicationRoot() {
        try {
            val location = Path.of(SchemaSerpentApplication.class.getProtectionDomain()
                    .getCodeSource().getLocation().toURI()).toAbsolutePath().normalize();
            if (Files.isRegularFile(location) && location.getFileName().toString().endsWith(".jar")) {
                return location.getParent();
            }
        } catch (URISyntaxException | RuntimeException exception) {
            log.warn("Could not determine executable JAR directory; using working directory", exception);
        }
        return Path.of("").toAbsolutePath().normalize();
    }
}
