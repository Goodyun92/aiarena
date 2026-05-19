package org.dyheo.aiarena.config;

import io.netty.channel.ChannelOption;
import io.netty.handler.timeout.ReadTimeoutHandler;
import io.netty.handler.timeout.WriteTimeoutHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.ExchangeStrategies;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * WebClient configuration providing pre-configured instances for each AI provider.
 * All clients share a common Netty connector with generous timeouts suitable for
 * large-language-model inference latencies.
 */
@Configuration
public class WebClientConfig {

    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int READ_TIMEOUT_SEC   = 120;
    private static final int WRITE_TIMEOUT_SEC  = 30;
    private static final int MAX_MEMORY_MB      = 10;

    private HttpClient buildHttpClient() {
        return HttpClient.create()
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, CONNECT_TIMEOUT_MS)
                .responseTimeout(Duration.ofSeconds(READ_TIMEOUT_SEC))
                .doOnConnected(conn -> conn
                        .addHandlerLast(new ReadTimeoutHandler(READ_TIMEOUT_SEC, TimeUnit.SECONDS))
                        .addHandlerLast(new WriteTimeoutHandler(WRITE_TIMEOUT_SEC, TimeUnit.SECONDS)));
    }

    private ExchangeStrategies largeBufferStrategies() {
        return ExchangeStrategies.builder()
                .codecs(cfg -> cfg.defaultCodecs()
                        .maxInMemorySize(MAX_MEMORY_MB * 1024 * 1024))
                .build();
    }

    // Retain these WebClient beans as Spring AI chat clients might use them internally
    // or for direct API calls if Spring AI doesn't fully abstract dynamic API key handling

    @Bean("openAiWebClient")
    public WebClient openAiWebClient(AiProperties props) {
        return WebClient.builder()
                .baseUrl(props.getOpenai().getBaseUrl())
                .defaultHeader("Content-Type", "application/json")
                .clientConnector(new ReactorClientHttpConnector(buildHttpClient()))
                .exchangeStrategies(largeBufferStrategies())
                .build();
    }

    @Bean("anthropicWebClient")
    public WebClient anthropicWebClient(AiProperties props) {
        return WebClient.builder()
                .baseUrl(props.getAnthropic().getBaseUrl())
                .defaultHeader("anthropic-version", props.getAnthropic().getVersion())
                .defaultHeader("Content-Type", "application/json")
                .clientConnector(new ReactorClientHttpConnector(buildHttpClient()))
                .exchangeStrategies(largeBufferStrategies())
                .build();
    }

    @Bean("googleWebClient")
    public WebClient googleWebClient(AiProperties props) {
        return WebClient.builder()
                .baseUrl(props.getGoogle().getBaseUrl())
                .defaultHeader("Content-Type", "application/json")
                .clientConnector(new ReactorClientHttpConnector(buildHttpClient()))
                .exchangeStrategies(largeBufferStrategies())
                .build();
    }
}
