package org.dyheo.aiarena.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Wrapper DTO that bundles the original user prompt together with all AI model
 * comparison results into a single serialisable object.
 * This is the structure persisted to the browser's LocalStorage as a history entry.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ComparisonSuiteWrapper {

    /** Unique identifier for this comparison session (UUID) */
    private String sessionId;

    /** The original question / prompt submitted by the user */
    private String userPrompt;

    /** ISO-8601 timestamp of when the comparison was initiated */
    private String createdAt;

    /** Ordered list of individual AI model results */
    private List<AiCompareResultDto> results;

    /** Total wall-clock time from first request to last response, in milliseconds */
    private long totalDurationMs;
}
