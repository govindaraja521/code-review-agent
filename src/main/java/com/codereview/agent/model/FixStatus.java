package com.codereview.agent.model;

import java.time.Instant;

public record FixStatus(
        String id,
        String state,        // PENDING | APPLYING | DONE | FAILED
        String reviewId,
        int findingIndex,
        String filePath,
        String error,
        Instant completedAt
) {
}
