package org.dyheo.aiarena.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.dyheo.aiarena.config.AiProperties;
import org.dyheo.aiarena.dto.AiCompareResultDto;
import org.springframework.ai.anthropic.AnthropicChatModel;
import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import com.google.genai.Client;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Core service that dispatches comparison requests to all 5 AI models in parallel
 * using Project Reactor's non-blocking reactive pipeline.
 *
 * <p>Each model call is wrapped in its own {@link Mono} that:
 * <ol>
 *   <li>Records the start timestamp</li>
 *   <li>Sends the HTTP request via the provider-specific {@link WebClient}</li>
 *   <li>Parses the JSON response body</li>
 *   <li>Calculates latency and token-based cost</li>
 *   <li>Returns an {@link AiCompareResultDto}</li>
 * </ol>
 *
 * <p>All five Monos are merged with {@link Flux#merge(org.reactivestreams.Publisher[])}
 * so that results are emitted downstream as soon as each individual model responds —
 * no waiting for the slowest model.
 */
@Slf4j
@Service
public class AiArenaService {

    private static final DateTimeFormatter ISO_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'")
                    .withZone(ZoneId.of("UTC"));

    // Model config keys (must match application.yml ai.models keys)
    private static final String KEY_GPT4O       = "gpt-4o";
    private static final String KEY_GPT4O_MINI  = "gpt-4o-mini";
    private static final String KEY_CLAUDE      = "claude-3-5-sonnet";
    private static final String KEY_GEMINI_FLASH = "gemini-2-5-flash";
    private static final String KEY_GEMINI_PRO   = "gemini-2-5-pro";

    private final AiProperties props;
    private final ObjectMapper objectMapper;

    public AiArenaService(
            AiProperties props,
            ObjectMapper objectMapper) {
        this.props = props;
        this.objectMapper = objectMapper;
    }

    // -------------------------------------------------------------------------
    // Public API
    // -------------------------------------------------------------------------

    /**
     * Launches all selected AI model calls concurrently and returns a merged {@link Flux}
     * that emits each {@link AiCompareResultDto} as soon as the corresponding model
     * responds.  The subscriber (SSE controller) will forward each emission
     * immediately to the browser.
     *
     * @param userPrompt   the question entered by the user
     * @param selectedModels a list of model keys to execute (e.g., "gpt-4o", "gemini-2-5-pro")
     * @param openAiApiKey   API key for OpenAI models
     * @param anthropicApiKey API key for Anthropic models
     * @param googleApiKey   API key for Google models
     * @return a hot-merged Flux of individual model results
     */
    public Flux<AiCompareResultDto> compareAll(
            String userPrompt, List<String> selectedModels,
            String openAiApiKey, String anthropicApiKey, String googleApiKey) {

        // Logs are now handled individually per task

        List<Mono<AiCompareResultDto>> individualCalls = selectedModels.stream()
                .map(modelKey -> {
                    return switch (modelKey) {
                        case KEY_GPT4O, KEY_GPT4O_MINI -> callOpenAi(userPrompt, modelKey, openAiApiKey);
                        case KEY_CLAUDE -> callAnthropic(userPrompt, modelKey, anthropicApiKey);
                        case KEY_GEMINI_FLASH, KEY_GEMINI_PRO -> callGemini(userPrompt, modelKey, googleApiKey);
                        default -> Mono.just(errorResult(modelKey, "unknown", "N/A", "Invalid model key"));
                    };
                })
                .toList();

        return Flux.merge(individualCalls);
    }

    // -------------------------------------------------------------------------
    // OpenAI  (gpt-4o, gpt-4o-mini)
    // -------------------------------------------------------------------------

    private Mono<AiCompareResultDto> callOpenAi(String prompt, String modelKey, String apiKey) {
        long outerStartMs = System.currentTimeMillis();
        return Mono.defer(() -> {
            long startMs = System.currentTimeMillis();
            AiProperties.ModelConfig cfg = props.getModels().get(modelKey);
            if (cfg == null) {
                return Mono.just(errorResult(modelKey, "unknown", "OpenAI", "Model config not found"));
            }
            log.info("[Task Start] Model: {}", cfg.getDisplayName());
            if (apiKey == null || apiKey.isBlank()) {
                return Mono.just(errorResult(modelKey, cfg.getDisplayName(), cfg.getProvider(), "OpenAI API Key is missing."));
            }

            com.openai.client.OpenAIClient openAiClient = com.openai.client.okhttp.OpenAIOkHttpClient.builder().apiKey(apiKey).baseUrl(props.getOpenai().getBaseUrl()).build();
            com.openai.client.OpenAIClientAsync openAiClientAsync = com.openai.client.okhttp.OpenAIOkHttpClientAsync.builder().apiKey(apiKey).baseUrl(props.getOpenai().getBaseUrl()).build();
            OpenAiChatModel chatModel = OpenAiChatModel.builder()
                    .openAiClient(openAiClient)
                    .openAiClientAsync(openAiClientAsync)
                    .build();

            return Mono.fromCallable(() -> {
                        log.info("[API Request Start] Provider: OpenAI | Model: {} ({}) | Prompt: [{}]", 
                                cfg.getDisplayName(), cfg.getId(), prompt.replace("\n", " "));
                        ChatResponse response = chatModel.call(new Prompt(List.of(new UserMessage(prompt)),
                                OpenAiChatOptions.builder().model(cfg.getId()).build()));
                        return parseOpenAiResponse(response, cfg, modelKey, startMs);
                    })
                    .doOnSuccess(r -> {
                        String responseLog = r.getResponseText() != null ? r.getResponseText().replace("\n", " ") : "";
                        log.info("[API Request End] Provider: OpenAI | Model: {} | Latency: {}ms | Tokens: (In: {}, Out: {}) | Result: [{}]", 
                                r.getDisplayName(), r.getLatencyMs(), r.getInputTokens(), r.getOutputTokens(), responseLog);
                    });
        })
        .subscribeOn(Schedulers.boundedElastic())
        .onErrorResume(ex -> Mono.just(handleError(ex, modelKey, "OpenAI Model", "OpenAI", outerStartMs)));
    }

    private AiCompareResultDto parseOpenAiResponse(ChatResponse response, AiProperties.ModelConfig cfg,
                                                    String modelKey, long startMs) {
        long latency = System.currentTimeMillis() - startMs;
        String text = response.getResult() != null && response.getResult().getOutput() != null && response.getResult().getOutput().getText() != null 
                ? response.getResult().getOutput().getText() : "응답 내용이 없습니다.";
        // Spring AI handles token usage, but the current API only provides it for the whole response, not input/output separately
        // For now, we'll use placeholder values or try to estimate if possible. Ideally, we need token information from the provider.
        int inputTokens = 0; // Placeholder
        int outputTokens = 0; // Placeholder
        if (response.getMetadata() != null && response.getMetadata().getUsage() != null) {
             inputTokens = response.getMetadata().getUsage().getPromptTokens();
             outputTokens = response.getMetadata().getUsage().getCompletionTokens();
        }

        double cost = calculateCost(cfg, inputTokens, outputTokens);
        return AiCompareResultDto.builder()
                .modelKey(modelKey)
                .displayName(cfg.getDisplayName())
                .provider(cfg.getProvider())
                .responseText(text)
                .latencyMs(latency)
                .inputTokens(inputTokens)
                .outputTokens(outputTokens)
                .totalTokens(inputTokens + outputTokens)
                .estimatedCostUsd(cost)
                .error(false)
                .completedAt(ISO_FMT.format(Instant.now()))
                .build();
    }

    // -------------------------------------------------------------------------
    // Anthropic  (claude-3-5-sonnet)
    // -------------------------------------------------------------------------

    private Mono<AiCompareResultDto> callAnthropic(String prompt, String modelKey, String apiKey) {
        long outerStartMs = System.currentTimeMillis();
        return Mono.defer(() -> {
            long startMs = System.currentTimeMillis();
            AiProperties.ModelConfig cfg = props.getModels().get(modelKey);
            if (cfg == null) {
                return Mono.just(errorResult(modelKey, "unknown", "Anthropic", "Model config not found"));
            }
            log.info("[Task Start] Model: {}", cfg.getDisplayName());
            if (apiKey == null || apiKey.isBlank()) {
                return Mono.just(errorResult(modelKey, cfg.getDisplayName(), cfg.getProvider(), "Anthropic API Key is missing."));
            }

            com.anthropic.client.AnthropicClient anthropicClient = com.anthropic.client.okhttp.AnthropicOkHttpClient.builder().apiKey(apiKey).build();
            com.anthropic.client.AnthropicClientAsync anthropicClientAsync = com.anthropic.client.okhttp.AnthropicOkHttpClientAsync.builder().apiKey(apiKey).build();
            AnthropicChatModel chatModel = AnthropicChatModel.builder()
                    .anthropicClient(anthropicClient)
                    .anthropicClientAsync(anthropicClientAsync)
                    .build();

            return Mono.fromCallable(() -> {
                        log.info("[API Request Start] Provider: Anthropic | Model: {} ({}) | Prompt: [{}]", 
                                cfg.getDisplayName(), cfg.getId(), prompt.replace("\n", " "));
                        ChatResponse response = chatModel.call(new Prompt(List.of(new UserMessage(prompt)),
                                AnthropicChatOptions.builder()
                                        .model(cfg.getId())
                                        .build()));
                        return parseAnthropicResponse(response, cfg, modelKey, startMs);
                    })
                    .doOnSuccess(r -> {
                        String responseLog = r.getResponseText() != null ? r.getResponseText().replace("\n", " ") : "";
                        log.info("[API Request End] Provider: Anthropic | Model: {} | Latency: {}ms | Tokens: (In: {}, Out: {}) | Result: [{}]", 
                                r.getDisplayName(), r.getLatencyMs(), r.getInputTokens(), r.getOutputTokens(), responseLog);
                    });
        })
        .subscribeOn(Schedulers.boundedElastic())
        .onErrorResume(ex -> Mono.just(handleError(ex, modelKey, "Anthropic Model", "Anthropic", outerStartMs)));
    }

    private AiCompareResultDto parseAnthropicResponse(ChatResponse response, AiProperties.ModelConfig cfg,
                                                       String modelKey, long startMs) {
        long latency = System.currentTimeMillis() - startMs;
        String text = response.getResult() != null && response.getResult().getOutput() != null && response.getResult().getOutput().getText() != null 
                ? response.getResult().getOutput().getText() : "응답 내용이 없습니다.";
        int inputTokens = 0; // Placeholder
        int outputTokens = 0; // Placeholder
        if (response.getMetadata() != null && response.getMetadata().getUsage() != null) {
            inputTokens = response.getMetadata().getUsage().getPromptTokens();
            outputTokens = response.getMetadata().getUsage().getCompletionTokens();
        }

        double cost = calculateCost(cfg, inputTokens, outputTokens);
        return AiCompareResultDto.builder()
                .modelKey(modelKey)
                .displayName(cfg.getDisplayName())
                .provider(cfg.getProvider())
                .responseText(text)
                .latencyMs(latency)
                .inputTokens(inputTokens)
                .outputTokens(outputTokens)
                .totalTokens(inputTokens + outputTokens)
                .estimatedCostUsd(cost)
                .error(false)
                .completedAt(ISO_FMT.format(Instant.now()))
                .build();
    }

    // -------------------------------------------------------------------------
    // Google Gemini  (gemini-2.5-flash, gemini-2.5-pro)
    // -------------------------------------------------------------------------

    private Mono<AiCompareResultDto> callGemini(String prompt, String modelKey, String apiKey) {
        long outerStartMs = System.currentTimeMillis();
        return Mono.defer(() -> {
            long startMs = System.currentTimeMillis();
            AiProperties.ModelConfig cfg = props.getModels().get(modelKey);
            if (cfg == null) {
                return Mono.just(errorResult(modelKey, "unknown", "Google", "Model config not found"));
            }
            log.info("[Task Start] Model: {}", cfg.getDisplayName());
            if (apiKey == null || apiKey.isBlank()) {
                return Mono.just(errorResult(modelKey, cfg.getDisplayName(), cfg.getProvider(), "Google API Key is missing."));
            }

            Client genAiClient = Client.builder().apiKey(apiKey).build();
            GoogleGenAiChatModel chatModel = GoogleGenAiChatModel.builder().genAiClient(genAiClient).build();

            return Mono.fromCallable(() -> {
                        log.info("[API Request Start] Provider: Google | Model: {} ({}) | Prompt: [{}]", 
                                cfg.getDisplayName(), cfg.getId(), prompt.replace("\n", " "));
                        ChatResponse response = chatModel.call(new Prompt(List.of(new UserMessage(prompt)),
                                GoogleGenAiChatOptions.builder()
                                        .model(cfg.getId())
                                        .build()));
                        return parseGeminiResponse(response, cfg, modelKey, startMs);
                    })
                    .doOnSuccess(r -> {
                        String responseLog = r.getResponseText() != null ? r.getResponseText().replace("\n", " ") : "";
                        log.info("[API Request End] Provider: Google | Model: {} | Latency: {}ms | Tokens: (In: {}, Out: {}) | Result: [{}]", 
                                r.getDisplayName(), r.getLatencyMs(), r.getInputTokens(), r.getOutputTokens(), responseLog);
                    });
        })
        .subscribeOn(Schedulers.boundedElastic())
        .onErrorResume(ex -> Mono.just(handleError(ex, modelKey, "Gemini Model", "Google", outerStartMs)));
    }

    private AiCompareResultDto parseGeminiResponse(ChatResponse response, AiProperties.ModelConfig cfg,
                                                    String modelKey, long startMs) {
        long latency = System.currentTimeMillis() - startMs;
        String text = response.getResult() != null && response.getResult().getOutput() != null && response.getResult().getOutput().getText() != null 
                ? response.getResult().getOutput().getText() : "응답 내용이 없습니다.";
        int inputTokens = 0; // Placeholder
        int outputTokens = 0; // Placeholder
        if (response.getMetadata() != null && response.getMetadata().getUsage() != null) {
            inputTokens = response.getMetadata().getUsage().getPromptTokens();
            outputTokens = response.getMetadata().getUsage().getCompletionTokens();
        }

        double cost = calculateCost(cfg, inputTokens, outputTokens);
        return AiCompareResultDto.builder()
                .modelKey(modelKey)
                .displayName(cfg.getDisplayName())
                .provider(cfg.getProvider())
                .responseText(text)
                .latencyMs(latency)
                .inputTokens(inputTokens)
                .outputTokens(outputTokens)
                .totalTokens(inputTokens + outputTokens)
                .estimatedCostUsd(cost)
                .error(false)
                .completedAt(ISO_FMT.format(Instant.now()))
                .build();
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private double calculateCost(AiProperties.ModelConfig cfg, int inputTokens, int outputTokens) {
        double inputCost  = (inputTokens  / 1_000_000.0) * cfg.getInputPricePerMillion();
        double outputCost = (outputTokens / 1_000_000.0) * cfg.getOutputPricePerMillion();
        // Round to 8 decimal places to avoid floating-point noise
        return Math.round((inputCost + outputCost) * 1e8) / 1e8;
    }

    private AiCompareResultDto handleError(Throwable ex, String modelKey,
                                            String displayName, String provider, long startMs) {
        long latency = System.currentTimeMillis() - startMs;
        String message;
        if (ex instanceof WebClientResponseException wcEx) {
            message = "HTTP " + wcEx.getStatusCode().value() + ": " + wcEx.getResponseBodyAsString();
            log.error("[{}] API error after {}ms — {}", displayName, latency, message);
        } else {
            message = ex.getMessage();
            log.error("[{}] Unexpected error after {}ms — {}", displayName, latency, message, ex);
        }
        return errorResult(modelKey, displayName, provider, message);
    }

    private AiCompareResultDto errorResult(String modelKey, String displayName,
                                            String provider, String message) {
        // Try to get display name from config if "unknown" was passed
        if ("unknown".equals(displayName) && props.getModels() != null) {
            AiProperties.ModelConfig cfg = props.getModels().get(modelKey);
            if (cfg != null) {
                displayName = cfg.getDisplayName();
                provider    = cfg.getProvider();
            }
        }
        return AiCompareResultDto.builder()
                .modelKey(modelKey)
                .displayName(displayName)
                .provider(provider)
                .error(true)
                .errorMessage(message)
                .latencyMs(0)
                .completedAt(ISO_FMT.format(Instant.now()))
                .build();
    }
}
