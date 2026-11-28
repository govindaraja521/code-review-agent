package com.custom.agents.code_review.model;

import java.time.Instant;

public record ReviewStatus(
        String id,
        String state,
        String phase,
        int progress,
        Instant createdAt,
        Instant completedAt,
        String error,
        ReviewResult result
) {
}
