/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.config;

import lombok.val;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImportPathResolverTest {

    private final ImportPathResolver resolver = new ImportPathResolver();

    @Test
    void preservesAndNormalizesAbsolutePath() {
        val input = Path.of("/tmp/schema-serpent/../imports");

        assertEquals(Path.of("/tmp/imports"), resolver.resolve(input));
    }

    @Test
    void resolvesRelativePathAgainstApplicationRoot() {
        val resolved = resolver.resolve(Path.of("runtime", "..", "import"));

        assertTrue(resolved.isAbsolute());
        assertEquals(resolver.applicationRoot().resolve("import").normalize(), resolved);
    }

    @Test
    void applicationRootIsAbsoluteAndNormalized() {
        val root = resolver.applicationRoot();

        assertTrue(root.isAbsolute());
        assertEquals(root.normalize(), root);
    }
}
