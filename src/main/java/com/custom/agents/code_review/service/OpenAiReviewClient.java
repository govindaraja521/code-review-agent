package com.custom.agents.code_review.service;

import com.custom.agents.common.config.OpenAiProperties;
import com.custom.agents.code_review.model.Finding;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class OpenAiReviewClient {

    private static final String SYSTEM_PROMPT = """
            You are a meticulous senior software engineer performing a code review. Report only concrete,
            evidence-based bugs, security vulnerabilities, data-integrity risks, race conditions, resource leaks,
            and error-handling defects visible in the supplied files. Do not invent files or dependencies. Avoid
            generic style feedback. Use the line numbers included in the source. Be candid when no real defect is found.
            Return strictly valid JSON with this shape:
            {"summary":"short scope summary","overallAssessment":"short assessment",
             "findings":[{"severity":"CRITICAL|HIGH|MEDIUM|LOW","title":"short title","file":"relative/path",
             "line":123,"explanation":"why this is a defect","recommendation":"specific fix",
             "codeSnippet":"short optional excerpt"}]}
            """;

    private final OpenAiProperties properties;
    private final ObjectMapper objectMapper;

    public OpenAiReviewClient(OpenAiProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    public ChunkReview review(String sourceBundle, String instructions) {
        if (properties.getApiKey() == null || properties.getApiKey().isBlank()) {
            throw new IllegalStateException("OPEN_AI_PASS_KEY is not configured. Add it to your system environment and restart the app.");
        }
        try {
            Map<String, Object> body = Map.of(
                    "model", properties.getModel(),
                    "temperature", 0.1,
                    "response_format", Map.of("type", "json_object"),
                    "messages", List.of(
                            Map.of("role", "system", "content", SYSTEM_PROMPT),
                            Map.of("role", "user", "content", buildUserPrompt(sourceBundle, instructions))
                    )
            );
            String requestJson = objectMapper.writeValueAsString(body);
            String baseUrl = properties.getBaseUrl().replaceAll("/+$", "");
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/chat/completions"))
                    .timeout(Duration.ofSeconds(Math.max(10, properties.getTimeoutSeconds())))
                    .header("Authorization", "Bearer " + properties.getApiKey().trim())
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(requestJson))
                    .build();
            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(Math.max(10, properties.getTimeoutSeconds())))
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException("OpenAI returned HTTP " + response.statusCode() + ". Check the API key, model, and base URL.");
            }
            JsonNode completion = objectMapper.readTree(response.body());
            String content = completion.path("choices").path(0).path("message").path("content").asText();
            if (content.isBlank()) {
                throw new IllegalStateException("OpenAI returned an empty review response.");
            }
            return parseReview(content);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not contact the OpenAI endpoint. Check OPEN_AI_BASE_URL and your connection.", exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("The OpenAI review request was interrupted.", exception);
        }
    }

    private String buildUserPrompt(String sourceBundle, String instructions) {
        String focus = instructions == null || instructions.isBlank()
                ? "Focus on defects with practical impact."
                : "Additional review focus from the user: " + instructions.trim();
        return focus + "\n\nReview this local repository scope. File paths are relative to the selected folder:\n\n" + sourceBundle;
    }

    private ChunkReview parseReview(String content) throws IOException {
        String json = extractJson(content);
        JsonNode root = objectMapper.readTree(json);
        List<Finding> findings = new ArrayList<>();
        for (JsonNode finding : root.path("findings")) {
            String severity = normalizeSeverity(finding.path("severity").asText());
            String title = valueOr(finding.path("title").asText(), "Untitled finding");
            String file = valueOr(finding.path("file").asText(), "Unknown file").replace('\\', '/');
            Integer line = finding.hasNonNull("line") && finding.path("line").canConvertToInt()
                    ? finding.path("line").asInt() : null;
            findings.add(new Finding(severity, title, file, line,
                    valueOr(finding.path("explanation").asText(), "No explanation supplied."),
                    valueOr(finding.path("recommendation").asText(), "Review this code path."),
                    finding.path("codeSnippet").asText("")));
        }
        return new ChunkReview(valueOr(root.path("summary").asText(), "Review scope analyzed."),
                valueOr(root.path("overallAssessment").asText(), "Review completed."), findings);
    }

    private String extractJson(String content) {
        String trimmed = content.trim();
        if (trimmed.startsWith("```")) {
            int firstNewline = trimmed.indexOf('\n');
            int lastFence = trimmed.lastIndexOf("```");
            if (firstNewline >= 0 && lastFence > firstNewline) {
                trimmed = trimmed.substring(firstNewline + 1, lastFence).trim();
            }
        }
        int start = trimmed.indexOf('{');
        int end = trimmed.lastIndexOf('}');
        return start >= 0 && end > start ? trimmed.substring(start, end + 1) : trimmed;
    }

    private String normalizeSeverity(String value) {
        String normalized = value == null ? "MEDIUM" : value.toUpperCase(Locale.ROOT).trim();
        return switch (normalized) {
            case "CRITICAL", "HIGH", "MEDIUM", "LOW" -> normalized;
            default -> "MEDIUM";
        };
    }

    private String valueOr(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    public record ChunkReview(String summary, String overallAssessment, List<Finding> findings) {
    }
}
