package com.codereview.agent.model;

public record Finding(
        String severity,
        String title,
        String file,
        Integer line,
        String explanation,
        String recommendation,
        String codeSnippet
) {
}
