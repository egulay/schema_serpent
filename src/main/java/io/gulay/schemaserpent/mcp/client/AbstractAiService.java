/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.mcp.client;

import com.openai.client.OpenAIClient;
import com.openai.models.ChatModel;
import com.openai.models.responses.ResponseCreateParams;
import com.openai.models.responses.ResponseOutputText;
import io.gulay.schemaserpent.config.AiExecutionProperties;
import lombok.extern.slf4j.Slf4j;
import lombok.val;

import java.util.concurrent.Semaphore;

import static io.gulay.schemaserpent.util.StackTraceFormatter.asString;

@Slf4j
public abstract class AbstractAiService implements AiService {

    private final OpenAIClient client;
    private final String model;
    private final AiExecutionProperties properties;
    private final Semaphore requestPermits;

    protected AbstractAiService(OpenAIClient client, String model, AiExecutionProperties properties) {
        this.client = client;
        this.model = model;
        this.properties = properties;
        requestPermits = new Semaphore(properties.maxConcurrentRequests(), true);
    }

    @Override
    public String chat(String systemPrompt, String userPrompt) {
        validatePrompt(systemPrompt, "systemPrompt");
        validatePrompt(userPrompt, "userPrompt");

        acquirePermit();
        try {
            return executeWithRetry(systemPrompt, userPrompt);
        } finally {
            requestPermits.release();
        }
    }

    private String executeWithRetry(String systemPrompt, String userPrompt) {
        val params = ResponseCreateParams.builder()
                .model(ChatModel.of(model))
                .instructions(systemPrompt)
                .input(userPrompt)
                .build();

        RuntimeException lastFailure = null;
        for (var attempt = 1; attempt <= properties.retryAttempts(); attempt++) {
            try {
                return responseText(params);
            } catch (RuntimeException exception) {
                lastFailure = exception;
                log.warn("AI request failed: attempt={}/{}, model={}\n{}",
                        attempt, properties.retryAttempts(), model, asString(exception));
                if (attempt < properties.retryAttempts()) {
                    waitBeforeRetry(attempt);
                }
            }
        }
        throw new IllegalStateException(
                "AI request failed after " + properties.retryAttempts() + " attempts", lastFailure);
    }

    private String responseText(ResponseCreateParams params) {
        val response = client.responses().create(params);

        val result = response.output().stream()
                .flatMap(item -> item.message().stream())
                .flatMap(message -> message.content().stream())
                .flatMap(content -> content.outputText().stream())
                .map(ResponseOutputText::text)
                .filter(text -> !text.isBlank())
                .reduce("", String::concat);

        if (result.isBlank()) {
            throw new IllegalStateException(
                    "The AI provider returned no textual response."
            );
        }

        return result;
    }

    private void acquirePermit() {
        try {
            requestPermits.acquire();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for AI request capacity", exception);
        }
    }

    private void waitBeforeRetry(int failedAttempt) {
        val multiplier = 1L << Math.min(failedAttempt - 1, 10);
        val delay = properties.retryDelay().multipliedBy(multiplier);
        try {
            Thread.sleep(delay.toMillis());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting to retry AI request", exception);
        }
    }

    private void validatePrompt(String prompt, String parameterName) {
        if (prompt == null || prompt.isBlank()) {
            throw new IllegalArgumentException(
                    parameterName + " must not be null or blank."
            );
        }
    }
}
