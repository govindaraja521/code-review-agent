package com.codereview.agent.model;

public record ReviewSettings(boolean apiKeyConfigured, String model, int maxFiles, int maxChunks) {
}
