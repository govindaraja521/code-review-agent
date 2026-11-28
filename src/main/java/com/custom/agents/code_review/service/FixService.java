package com.custom.agents.code_review.service;

import com.custom.agents.common.config.OpenAiProperties;
import com.custom.agents.code_review.model.Finding;
import com.custom.agents.code_review.model.FixRequest;
import com.custom.agents.code_review.model.FixStatus;
import com.custom.agents.code_review.model.ReviewResult;
import com.custom.agents.code_review.model.ReviewStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Service
public class FixService {

    private static final String FIX_SYSTEM_PROMPT = """
            You are a senior software engineer applying a targeted fix to a source file.
            You will receive the full current content of the file and a specific finding with a recommendation.
            Return ONLY the complete corrected file content — no explanations, no markdown fences, no extra text.
            Preserve the original formatting, indentation, and style. Change only what is necessary to fix the reported defect.
            """;

    private final ReviewCoordinator coordinator;
    private final OpenAiProperties openAiProperties;
    private final ObjectMapper objectMapper;
    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final Map<String, FixRun> fixes = new ConcurrentHashMap<>();

    public FixService(ReviewCoordinator coordinator, OpenAiProperties openAiProperties, ObjectMapper objectMapper) {
        this.coordinator = coordinator;
        this.openAiProperties = openAiProperties;
        this.objectMapper = objectMapper;
    }

    public FixStatus submit(FixRequest request) {
        ReviewStatus reviewStatus = coordinator.get(request.reviewId());
        if (!"COMPLETE".equals(reviewStatus.state())) {
            throw new IllegalArgumentException("Review is not complete yet.");
        }
        ReviewResult result = reviewStatus.result();
        List<Finding> findings = result.findings();
        if (request.findingIndex() < 0 || request.findingIndex() >= findings.size()) {
            throw new IllegalArgumentException("Finding index out of range.");
        }
        Finding finding = findings.get(request.findingIndex());
        if (finding.file() == null || finding.file().isBlank()) {
            throw new IllegalArgumentException("This finding has no associated file.");
        }

        FixRun run = new FixRun(UUID.randomUUID().toString(), request.reviewId(), request.findingIndex(), finding.file());
        fixes.put(run.id, run);
        executor.submit(() -> applyFix(run, result.repositoryPath(), finding));
        return run.status();
    }

    public FixStatus get(String fixId) {
        FixRun run = fixes.get(fixId);
        if (run == null) {
            throw new IllegalArgumentException("Fix job not found.");
        }
        return run.status();
    }

    private void applyFix(FixRun run, String repositoryPath, Finding finding) {
        run.update("APPLYING");
        try {
            Path filePath = Path.of(repositoryPath, finding.file().replace('/', java.io.File.separatorChar));
            if (!Files.exists(filePath)) {
                throw new IllegalArgumentException("File not found on disk: " + finding.file());
            }
            String originalContent = Files.readString(filePath);

            String fixedContent = askOpenAiForFix(originalContent, finding);

            // Back up the original file before overwriting
            Path backup = filePath.resolveSibling(filePath.getFileName() + ".bak");
            Files.copy(filePath, backup, StandardCopyOption.REPLACE_EXISTING);

            Files.writeString(filePath, fixedContent);
            run.complete();
        } catch (Exception e) {
            run.fail(e.getMessage() != null ? e.getMessage() : "Fix could not be applied.");
        }
    }

    private String askOpenAiForFix(String fileContent, Finding finding) throws IOException, InterruptedException {
        String userPrompt = String.format(
                """
                File: %s
                Line: %s
                Severity: %s
                Issue: %s
                Explanation: %s
                Recommendation: %s

                Current file content:
                %s
                """,
                finding.file(),
                finding.line() != null ? finding.line() : "N/A",
                finding.severity(),
                finding.title(),
                finding.explanation(),
                finding.recommendation(),
                fileContent
        );

        Map<String, Object> body = Map.of(
                "model", openAiProperties.getModel(),
                "temperature", 0.1,
                "messages", List.of(
                        Map.of("role", "system", "content", FIX_SYSTEM_PROMPT),
                        Map.of("role", "user", "content", userPrompt)
                )
        );

        String requestJson = objectMapper.writeValueAsString(body);
        String baseUrl = openAiProperties.getBaseUrl().replaceAll("/+$", "");
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/chat/completions"))
                .timeout(Duration.ofSeconds(Math.max(10, openAiProperties.getTimeoutSeconds())))
                .header("Authorization", "Bearer " + openAiProperties.getApiKey().trim())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestJson))
                .build();
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("OpenAI returned HTTP " + response.statusCode() + " while applying fix.");
        }
        JsonNode completion = objectMapper.readTree(response.body());
        String content = completion.path("choices").path(0).path("message").path("content").asText();
        if (content.isBlank()) {
            throw new IllegalStateException("OpenAI returned empty content for the fix.");
        }
        return content;
    }

    @PreDestroy
    void stop() {
        executor.shutdownNow();
    }

    private static final class FixRun {
        private final String id;
        private final String reviewId;
        private final int findingIndex;
        private final String filePath;
        private volatile String state = "PENDING";
        private volatile String error;
        private volatile Instant completedAt;

        private FixRun(String id, String reviewId, int findingIndex, String filePath) {
            this.id = id;
            this.reviewId = reviewId;
            this.findingIndex = findingIndex;
            this.filePath = filePath;
        }

        private synchronized void update(String state) {
            this.state = state;
        }

        private synchronized void complete() {
            this.state = "DONE";
            this.completedAt = Instant.now();
        }

        private synchronized void fail(String error) {
            this.state = "FAILED";
            this.error = error;
            this.completedAt = Instant.now();
        }

        private FixStatus status() {
            return new FixStatus(id, state, reviewId, findingIndex, filePath, error, completedAt);
        }
    }
}
