/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.data.report;

import java.util.Map;
import java.util.Collections;
import java.util.LinkedHashMap;

public record VendorPriceImportDetails(
        VendorPriceImportPage.ImportSummary importSummary,
        Map<String, Object> transformationScenario
) {
    public VendorPriceImportDetails {
        transformationScenario = transformationScenario == null
                ? null
                : Collections.unmodifiableMap(new LinkedHashMap<>(transformationScenario));
    }
}
