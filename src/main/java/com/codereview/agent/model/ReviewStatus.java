package com.codereview.agent.model;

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
