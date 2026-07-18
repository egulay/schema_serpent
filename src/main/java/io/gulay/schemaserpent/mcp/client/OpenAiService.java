/*
 * SPDX-FileCopyrightText: 2026 Emre Gülay
 * SPDX-License-Identifier: PolyForm-Noncommercial-1.0.0
 */

package io.gulay.schemaserpent.mcp.client;

import com.openai.client.OpenAIClient;
import io.gulay.schemaserpent.config.AiExecutionProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@ConditionalOnProperty(
        prefix = "schema-serpent.ai",
        name = "provider",
        havingValue = "openai"
)
public class OpenAiService extends AbstractAiService {

    public OpenAiService(
            @Qualifier("openAiClient") OpenAIClient client,
            @Value("${schema-serpent.ai.openai.model:gpt-5.2}") String model,
            @Value("${schema-serpent.ai.openai.base-url:https://api.openai.com/v1}") String baseUrl,
            AiExecutionProperties properties
    ) {
        super(client, model, properties);

        log.info("AI provider initialized");
        log.info("AI provider : OpenAI");
        log.info("AI model    : {}", model);
        log.info("AI endpoint : {}", baseUrl);
        log.info("AI concurrency: {}", properties.maxConcurrentRequests());
    }
}
