package com.custom.agents.code_generation.model;

import java.time.Instant;

public record GenerationStatus(String id, String state, String phase, int progress, Instant createdAt,
                               Instant completedAt, String error, GenerationResult result, boolean applied) {
}
