package com.custom.agents.code_review.model;

public record ReviewSettings(boolean apiKeyConfigured, String model, int maxFiles, int maxChunks) {
}
