package org.dyheo.aiarena.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO representing the result of a single AI model's response in a comparison session.
 * Contains the model's answer, performance metrics (latency), and cost information.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AiCompareResultDto {

    /** Unique key identifying the model (e.g., "gpt-4o", "claude-3-5-sonnet") */
    private String modelKey;

    /** Human-readable display name (e.g., "GPT-4o", "Claude 3.5 Sonnet") */
    private String displayName;

    /** AI provider name (e.g., "OpenAI", "Anthropic", "Google") */
    private String provider;

    /** The actual text response from the AI model */
    private String responseText;

    /** Time taken from request dispatch to full response receipt, in milliseconds */
    private long latencyMs;

    /** Number of input (prompt) tokens consumed */
    private int inputTokens;

    /** Number of output (completion) tokens generated */
    private int outputTokens;

    /** Total tokens used (input + output) */
    private int totalTokens;

    /** Estimated cost in USD for this request */
    private double estimatedCostUsd;

    /** Whether this result represents an error state */
    private boolean error;

    /** Error message if the call failed */
    private String errorMessage;

    /** ISO-8601 timestamp of when the response was received */
    private String completedAt;
}
