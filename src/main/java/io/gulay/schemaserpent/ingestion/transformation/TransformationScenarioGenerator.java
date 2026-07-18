/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.ingestion.transformation;

import io.gulay.schemaserpent.ingestion.VendorPriceFilePreview;
import io.gulay.schemaserpent.mcp.client.AiService;
import io.gulay.schemaserpent.mcp.prompt.SchemaSerpentPrompts;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.util.Objects;

@Slf4j
@Service
@RequiredArgsConstructor
public class TransformationScenarioGenerator {
    private static final int MAX_SCENARIO_RESPONSE_LENGTH = 100_000;

    private final AiService aiService;
    private final ObjectMapper objectMapper;
    private final TransformationScenarioValidator scenarioValidator;

    public TransformationScenario generate(VendorPriceFilePreview preview) {
        try {
            val previewJson = objectMapper.writeValueAsString(preview);
            log.info("Requesting transformation scenario: file={}, format={}, columns={}, previewRows={}",
                    preview.fileName(), preview.format(), preview.headers().size(), preview.rows().size());
            val responseJson = aiService.chat(
                    SchemaSerpentPrompts.IMPORT_MAPPING_SYSTEM_PROMPT,
                    SchemaSerpentPrompts.importMapping(preview.fileName(), previewJson));
            TransformationScenario scenario;
            try {
                scenario = parseAndValidate(preview, responseJson);
            } catch (Exception firstFailure) {
                log.warn("Transformation scenario requires one repair attempt: file={}, reason={}",
                        preview.fileName(), firstFailure.getMessage());
                val repairedJson = aiService.chat(
                        SchemaSerpentPrompts.TRANSFORMATION_SCENARIO_REPAIR_SYSTEM_PROMPT,
                        SchemaSerpentPrompts.repairTransformationScenario(
                                preview.fileName(),
                                previewJson,
                                limitedResponse(responseJson),
                                safeError(firstFailure)));
                scenario = parseAndValidate(preview, repairedJson);
            }
            log.info("Transformation scenario accepted: file={}, mappings={}, filters={}, confidence={}",
                    preview.fileName(), scenario.mappings().size(), scenario.rowFilters().size(),
                    scenario.confidence());
            return scenario;
        } catch (RuntimeException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IllegalStateException(
                    "AI provider returned an invalid transformation scenario for " + preview.fileName(),
                    exception);
        }
    }

    public TransformationScenario repair(
            VendorPriceFilePreview preview,
            TransformationScenario invalidScenario,
            String validationError
    ) {
        try {
            val previewJson = objectMapper.writeValueAsString(preview);
            val invalidScenarioJson = objectMapper.writeValueAsString(invalidScenario);
            log.warn("Requesting semantic transformation scenario repair: file={}, reason={}",
                    preview.fileName(), validationError);
            val repairedJson = aiService.chat(
                    SchemaSerpentPrompts.TRANSFORMATION_SCENARIO_REPAIR_SYSTEM_PROMPT,
                    SchemaSerpentPrompts.repairTransformationScenario(
                            preview.fileName(), previewJson, invalidScenarioJson, validationError));
            return parseAndValidate(preview, repairedJson);
        } catch (RuntimeException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IllegalStateException(
                    "AI provider could not repair the transformation scenario for " + preview.fileName(),
                    exception);
        }
    }

    private TransformationScenario parseAndValidate(
            VendorPriceFilePreview preview,
            String responseJson
    ) {
        val parsedScenario = objectMapper.readValue(limitedResponse(responseJson), TransformationScenario.class);
        val scenario = canonicalizeSourceNames(parsedScenario, preview.headers());
        validatePreviewMetadata(preview, scenario);
        scenarioValidator.validate(scenario, preview.headers());
        return scenario;
    }

    private TransformationScenario canonicalizeSourceNames(
            TransformationScenario scenario,
            java.util.List<String> headers
    ) {
        val mappings = scenario.mappings().stream()
                .map(mapping -> new TransformationScenario.FieldMapping(
                        mapping.target(), mapping.sourceStrategy(),
                        mapping.sources().stream()
                                .map(source -> canonicalSource(source, headers))
                                .toList(),
                        mapping.literal(), mapping.separator(), mapping.steps()))
                .toList();
        val filters = scenario.rowFilters().stream()
                .map(filter -> new TransformationScenario.RowFilter(
                        filter.logic(),
                        filter.conditions().stream()
                                .map(condition -> new TransformationScenario.RowCondition(
                                        canonicalSource(condition.source(), headers),
                                        condition.operator(), condition.value(), condition.values()))
                                .toList()))
                .toList();
        return new TransformationScenario(
                scenario.sheetName(), scenario.headerRow(), mappings, filters,
                scenario.confidence(), scenario.warnings());
    }

    private TransformationScenario.SourceColumn canonicalSource(
            TransformationScenario.SourceColumn source,
            java.util.List<String> headers
    ) {
        if (source == null) {
            return source;
        }
        val namedIndex = source.name() == null ? -1 : headers.indexOf(source.name());
        if (namedIndex >= 0 && namedIndex != source.index()) {
            log.warn("Correcting AI source-column index from exact header name: suppliedIndex={}, "
                            + "canonicalIndex={}, suppliedName={}",
                    source.index(), namedIndex, source.name());
            return new TransformationScenario.SourceColumn(namedIndex, headers.get(namedIndex));
        }
        if (source.index() < 0 || source.index() >= headers.size()) {
            return source;
        }
        val canonicalName = headers.get(source.index());
        if (!Objects.equals(source.name(), canonicalName)) {
            log.warn("Correcting AI source-column metadata: index={}, suppliedName={}, canonicalName={}",
                    source.index(), source.name(), canonicalName);
        }
        return new TransformationScenario.SourceColumn(source.index(), canonicalName);
    }

    private String limitedResponse(String response) {
        if (response == null || response.isBlank()) {
            throw new IllegalArgumentException("AI provider returned an empty scenario");
        }
        if (response.length() > MAX_SCENARIO_RESPONSE_LENGTH) {
            throw new IllegalArgumentException("AI scenario exceeds maximum response length");
        }
        return response;
    }

    private String safeError(Exception exception) {
        val message = exception.getMessage();
        return message == null || message.isBlank()
                ? exception.getClass().getSimpleName()
                : message.substring(0, Math.min(message.length(), 2_000));
    }

    private void validatePreviewMetadata(VendorPriceFilePreview preview, TransformationScenario scenario) {
        if (!Objects.equals(preview.sheetName(), scenario.sheetName())) {
            throw new IllegalArgumentException("Scenario sheetName does not match the file preview");
        }
        if (scenario.headerRow() == null || scenario.headerRow() != preview.headerRow()) {
            throw new IllegalArgumentException("Scenario headerRow does not match the file preview");
        }
    }
}
