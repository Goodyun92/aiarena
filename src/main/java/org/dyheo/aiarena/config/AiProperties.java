package org.dyheo.aiarena.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Strongly-typed configuration properties for all AI provider credentials
 * and per-model token pricing, bound from application.yml under the "ai" prefix.
 */
@Data
@Component
@ConfigurationProperties(prefix = "ai")
public class AiProperties {

    private OpenAiConfig openai;
    private AnthropicConfig anthropic;
    private GoogleConfig google;
    private Map<String, ModelConfig> models;

    @Data
    public static class OpenAiConfig {
        private String baseUrl;
    }

    @Data
    public static class AnthropicConfig {
        private String baseUrl;
        private String version;
    }

    @Data
    public static class GoogleConfig {
        private String baseUrl;
    }

    @Data
    public static class ModelConfig {
        /** API model identifier (e.g., "gpt-4o", "claude-3-5-sonnet-20241022") */
        private String id;
        /** Human-readable display name */
        private String displayName;
        /** Provider name */
        private String provider;
        /** Input token price per 1 million tokens (USD) */
        private double inputPricePerMillion;
        /** Output token price per 1 million tokens (USD) */
        private double outputPricePerMillion;
    }
}
