package com.custom.agents.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "review")
public class ReviewProperties {

    private int maxFiles = 160;
    private int maxFileCharacters = 12_000;
    private int maxPromptCharacters = 50_000;
    private int maxChunks = 4;

    public int getMaxFiles() {
        return maxFiles;
    }

    public void setMaxFiles(int maxFiles) {
        this.maxFiles = maxFiles;
    }

    public int getMaxFileCharacters() {
        return maxFileCharacters;
    }

    public void setMaxFileCharacters(int maxFileCharacters) {
        this.maxFileCharacters = maxFileCharacters;
    }

    public int getMaxPromptCharacters() {
        return maxPromptCharacters;
    }

    public void setMaxPromptCharacters(int maxPromptCharacters) {
        this.maxPromptCharacters = maxPromptCharacters;
    }

    public int getMaxChunks() {
        return maxChunks;
    }

    public void setMaxChunks(int maxChunks) {
        this.maxChunks = maxChunks;
    }
}
