package org.dyheo.aiarena.controller;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dyheo.aiarena.dto.AiCompareResultDto;
import org.dyheo.aiarena.service.AiArenaService;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import reactor.core.publisher.Flux;

import java.util.List;


/**
 * Web controller handling both Thymeleaf view routing and the reactive SSE endpoint.
 *
 * <p>View routes:
 * <ul>
 *   <li>{@code GET /}          → index.html  (prompt input form)</li>
 *   <li>{@code GET /result}    → result.html (live SSE result cards)</li>
 *   <li>{@code GET /history}   → history.html (LocalStorage-backed history)</li>
 * </ul>
 *
 * <p>API routes:
 * <ul>
 *   <li>{@code GET /api/arena/compare-stream?prompt=…}
 *       → {@code text/event-stream} of {@link AiCompareResultDto} JSON payloads</li>
 * </ul>
 */
@Slf4j
@Controller
@RequiredArgsConstructor
public class AiArenaController {

    private final AiArenaService arenaService;

    // -------------------------------------------------------------------------
    // Thymeleaf view mappings
    // -------------------------------------------------------------------------

    /** Landing page — prompt input form. */
    @GetMapping("/")
    public String index() {
        return "index";
    }

    /**
     * Result page — receives the user prompt as a query parameter so that
     * Thymeleaf can render it server-side before the SSE stream begins.
     *
     * @param prompt the question the user submitted
     * @param model  Thymeleaf model
     */
    @GetMapping("/result")
    public String result(@RequestParam(name = "prompt", defaultValue = "") String prompt,
                         @RequestParam(name = "models", defaultValue = "") List<String> models,
                         @RequestParam(name = "openai_api_key", required = false) String openAiApiKey,
                         @RequestParam(name = "anthropic_api_key", required = false) String anthropicApiKey,
                         @RequestParam(name = "google_api_key", required = false) String googleApiKey,
                         Model model) {
        model.addAttribute("prompt", prompt);
        model.addAttribute("models", String.join(",", models)); // Pass as comma-separated string
        model.addAttribute("openaiApiKey", openAiApiKey);
        model.addAttribute("anthropicApiKey", anthropicApiKey);
        model.addAttribute("googleApiKey", googleApiKey);
        return "result";
    }

    /** History page — all data is loaded client-side from LocalStorage. */
    @GetMapping("/history")
    public String history() {
        return "history";
    }

    // -------------------------------------------------------------------------
    // SSE streaming endpoint
    // -------------------------------------------------------------------------

    /**
     * Reactive SSE endpoint that fans out the user prompt to all 5 AI models
     * concurrently and streams each result back to the browser as it arrives.
     *
     * <p>The response content type is {@code text/event-stream}.  Each SSE event
     * carries:
     * <ul>
     *   <li><b>event</b>: {@code "result"} for model data, {@code "done"} for completion</li>
     *   <li><b>data</b>: JSON-serialised {@link AiCompareResultDto}</li>
     * </ul>
     *
     * @param prompt          the question to send to all AI models
     * @param models          selected models to compare (e.g., "gpt-4o,gemini-2-5-pro")
     * @param openAiApiKey    OpenAI API key
     * @param anthropicApiKey Anthropic API key
     * @param googleApiKey    Google API key
     * @return a {@link Flux} of {@link ServerSentEvent} objects
     */
    @GetMapping(value = "/api/arena/compare-stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @ResponseBody
    public Flux<ServerSentEvent<AiCompareResultDto>> compareStream(
            @RequestParam(name = "prompt") String prompt,
            @RequestParam(name = "models") List<String> models,
            @RequestParam(name = "openai_api_key", required = false) String openAiApiKey,
            @RequestParam(name = "anthropic_api_key", required = false) String anthropicApiKey,
            @RequestParam(name = "google_api_key", required = false) String googleApiKey) {

        log.info("========== [API Request] /api/arena/compare-stream ==========");
        log.info("Prompt: {}", prompt.length() > 100 ? prompt.substring(0, 100) + "..." : prompt);
        log.info("Selected Models: {}", models);
        log.info("=============================================================");

        Flux<ServerSentEvent<AiCompareResultDto>> resultEvents = arenaService.compareAll(
                        prompt, models, openAiApiKey, anthropicApiKey, googleApiKey)
                .doOnNext(dto -> log.info("[SSE Event] Prepared result for model: {}", dto.getModelKey()))
                .map(dto -> ServerSentEvent.<AiCompareResultDto>builder()
                        .event("result")
                        .data(dto)
                        .build());

        // Terminal "done" event so the client knows all models have responded
        Flux<ServerSentEvent<AiCompareResultDto>> doneEvent = Flux.just(
                ServerSentEvent.<AiCompareResultDto>builder()
                        .event("done")
                        .data(AiCompareResultDto.builder()
                                .modelKey("__done__")
                                .displayName("완료")
                                .build())
                        .build()
        ).doOnNext(e -> log.info("[SSE Event] Sent 'done' signal"));

        return Flux.concat(resultEvents, doneEvent)
                .doOnSubscribe(s -> log.info("========== [SSE Connection Opened] =========="))
                .doOnCancel(() -> log.info("========== [SSE Connection Cancelled by Client] =========="))
                .doOnComplete(() -> log.info("========== [SSE Connection Completed] =========="));
    }
}
