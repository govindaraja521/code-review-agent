package com.custom.agents.code_review.model;

import java.time.Instant;
import java.util.List;

public record ReviewResult(
        String repositoryPath,
        Instant completedAt,
        int filesScanned,
        int filesAnalyzed,
        int skippedFiles,
        int omittedFiles,
        String summary,
        String overallAssessment,
        List<String> notes,
        List<Finding> findings
) {
}
