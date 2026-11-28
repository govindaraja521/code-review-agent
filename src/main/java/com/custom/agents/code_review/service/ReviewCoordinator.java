package com.custom.agents.code_review.service;

import com.custom.agents.common.config.ReviewProperties;
import com.custom.agents.common.service.RepositoryScanner;
import com.custom.agents.code_review.model.Finding;
import com.custom.agents.code_review.model.ReviewRequest;
import com.custom.agents.code_review.model.ReviewResult;
import com.custom.agents.code_review.model.ReviewStatus;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Service
public class ReviewCoordinator {

    private final RepositoryScanner scanner;
    private final OpenAiReviewClient openAi;
    private final ReviewProperties properties;
    private final Map<String, ReviewRun> runs = new ConcurrentHashMap<>();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    public ReviewCoordinator(RepositoryScanner scanner, OpenAiReviewClient openAi, ReviewProperties properties) {
        this.scanner = scanner;
        this.openAi = openAi;
        this.properties = properties;
    }

    public ReviewStatus start(ReviewRequest request) {
        if (request == null || request.repositoryPath() == null || request.repositoryPath().isBlank()) {
            throw new IllegalArgumentException("Choose a repository folder before starting a review.");
        }
        ReviewRun run = new ReviewRun(UUID.randomUUID().toString(), Instant.now());
        runs.put(run.id, run);
        executor.submit(() -> review(run, request));
        return run.status();
    }

    public ReviewStatus get(String id) {
        ReviewRun run = runs.get(id);
        if (run == null) {
            throw new IllegalArgumentException("That review run no longer exists.");
        }
        return run.status();
    }

    private void review(ReviewRun run, ReviewRequest request) {
        try {
            run.update("SCANNING", "Scanning reviewable source files", 8);
            RepositoryScanner.RepositorySnapshot snapshot = scanner.scan(Path.of(request.repositoryPath()));
            if (snapshot.files().isEmpty()) {
                throw new IllegalArgumentException("No reviewable source files were found in that folder.");
            }

            run.update("PREPARING", "Preparing bounded review scopes", 22);
            ChunkPlan plan = splitIntoChunks(snapshot.files());
            if (plan.chunks().isEmpty()) {
                throw new IllegalStateException("No source content could be prepared for review.");
            }

            List<Finding> findings = new ArrayList<>();
            List<String> summaries = new ArrayList<>();
            String assessment = "Review completed.";
            for (int index = 0; index < plan.chunks().size(); index++) {
                int progress = 30 + (int) Math.round(60.0 * index / plan.chunks().size());
                run.update("ANALYZING", "OpenAI is reviewing scope " + (index + 1) + " of " + plan.chunks().size(), progress);
                OpenAiReviewClient.ChunkReview chunk = openAi.review(plan.chunks().get(index), request.instructions());
                findings.addAll(chunk.findings());
                summaries.add(chunk.summary());
                assessment = chunk.overallAssessment();
            }

            List<Finding> deduplicated = deduplicateAndSort(findings);
            List<String> notes = new ArrayList<>(snapshot.notes());
            if (plan.omittedFiles() > 0) {
                notes.add(plan.omittedFiles() + " prepared files were outside the prompt-scope limit.");
            }
            String summary = "Reviewed " + plan.analyzedFiles() + " source files across " + plan.chunks().size()
                    + " scope" + (plan.chunks().size() == 1 ? "" : "s") + ". " + String.join(" ", summaries);
            ReviewResult result = new ReviewResult(snapshot.root().toString(), Instant.now(), snapshot.discoveredFiles(),
                    plan.analyzedFiles(), snapshot.skippedFiles(), plan.omittedFiles(), summary, assessment, notes, deduplicated);
            run.complete(result);
        } catch (Exception exception) {
            run.fail(safeMessage(exception));
        }
    }

    private ChunkPlan splitIntoChunks(List<RepositoryScanner.SourceFile> files) {
        List<String> chunks = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int analyzedFiles = 0;
        int omittedFiles = 0;
        for (RepositoryScanner.SourceFile file : files) {
            String formatted = "\n\n===== FILE: " + file.relativePath() + " =====\n" + file.numberedContent();
            if (chunks.size() >= properties.getMaxChunks()) {
                omittedFiles++;
                continue;
            }
            if (current.length() > 0 && current.length() + formatted.length() > properties.getMaxPromptCharacters()) {
                chunks.add(current.toString());
                current = new StringBuilder();
                if (chunks.size() >= properties.getMaxChunks()) {
                    omittedFiles++;
                    continue;
                }
            }
            if (formatted.length() > properties.getMaxPromptCharacters()) {
                formatted = formatted.substring(0, properties.getMaxPromptCharacters()) + "\n[scope truncated]";
            }
            current.append(formatted);
            analyzedFiles++;
        }
        if (current.length() > 0 && chunks.size() < properties.getMaxChunks()) {
            chunks.add(current.toString());
        }
        return new ChunkPlan(chunks, analyzedFiles, omittedFiles);
    }

    private List<Finding> deduplicateAndSort(List<Finding> findings) {
        Map<String, Finding> unique = new LinkedHashMap<>();
        for (Finding finding : findings) {
            String key = finding.file() + ':' + finding.line() + ':' + finding.title().toLowerCase();
            unique.putIfAbsent(key, finding);
        }
        return unique.values().stream()
                .sorted(Comparator.comparingInt((Finding finding) -> severityRank(finding.severity()))
                        .thenComparing(Finding::file).thenComparing(finding -> finding.line() == null ? 0 : finding.line()))
                .toList();
    }

    private int severityRank(String severity) {
        return switch (severity) {
            case "CRITICAL" -> 0;
            case "HIGH" -> 1;
            case "MEDIUM" -> 2;
            default -> 3;
        };
    }

    private String safeMessage(Exception exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank() ? "The review could not be completed." : message;
    }

    @PreDestroy
    void stop() {
        executor.shutdownNow();
    }

    private record ChunkPlan(List<String> chunks, int analyzedFiles, int omittedFiles) {
    }

    private static final class ReviewRun {
        private final String id;
        private final Instant createdAt;
        private volatile String state = "QUEUED";
        private volatile String phase = "Waiting to start";
        private volatile int progress;
        private volatile Instant completedAt;
        private volatile String error;
        private volatile ReviewResult result;

        private ReviewRun(String id, Instant createdAt) {
            this.id = id;
            this.createdAt = createdAt;
        }

        private synchronized void update(String state, String phase, int progress) {
            this.state = state;
            this.phase = phase;
            this.progress = progress;
        }

        private synchronized void complete(ReviewResult result) {
            this.result = result;
            this.state = "COMPLETE";
            this.phase = "Review complete";
            this.progress = 100;
            this.completedAt = Instant.now();
        }

        private synchronized void fail(String error) {
            this.error = error;
            this.state = "FAILED";
            this.phase = "Review stopped";
            this.completedAt = Instant.now();
        }

        private ReviewStatus status() {
            return new ReviewStatus(id, state, phase, progress, createdAt, completedAt, error, result);
        }
    }
}
