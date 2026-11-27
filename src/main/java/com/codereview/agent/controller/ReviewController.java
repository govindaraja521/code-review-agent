package com.codereview.agent.controller;

import com.codereview.agent.config.OpenAiProperties;
import com.codereview.agent.config.ReviewProperties;
import com.codereview.agent.model.FixRequest;
import com.codereview.agent.model.FixStatus;
import com.codereview.agent.model.ReviewRequest;
import com.codereview.agent.model.ReviewSettings;
import com.codereview.agent.model.ReviewStatus;
import com.codereview.agent.service.FixService;
import com.codereview.agent.service.ReviewCoordinator;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.io.File;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api")
public class ReviewController {

    private final ReviewCoordinator coordinator;
    private final OpenAiProperties openAiProperties;
    private final ReviewProperties reviewProperties;
    private final FixService fixService;

    public ReviewController(ReviewCoordinator coordinator, OpenAiProperties openAiProperties,
                            ReviewProperties reviewProperties, FixService fixService) {
        this.coordinator = coordinator;
        this.openAiProperties = openAiProperties;
        this.reviewProperties = reviewProperties;
        this.fixService = fixService;
    }

    @GetMapping("/settings")
    public ReviewSettings settings() {
        return new ReviewSettings(!openAiProperties.getApiKey().isBlank(), openAiProperties.getModel(),
                reviewProperties.getMaxFiles(), reviewProperties.getMaxChunks());
    }

    @PostMapping("/reviews")
    public ResponseEntity<ReviewStatus> start(@RequestBody ReviewRequest request) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(coordinator.start(request));
    }

    @GetMapping("/reviews/{id}")
    public ReviewStatus status(@PathVariable String id) {
        return coordinator.get(id);
    }

    @GetMapping("/browse")
    public ResponseEntity<?> browse(@RequestParam(required = false) String path) {
        File dir;
        if (path == null || path.isBlank()) {
            // Return filesystem roots (drives on Windows, / on Unix)
            File[] roots = File.listRoots();
            List<Map<String, Object>> entries = Arrays.stream(roots)
                    .map(r -> Map.<String, Object>of(
                            "name", r.getAbsolutePath(),
                            "path", r.getAbsolutePath(),
                            "type", "drive"))
                    .collect(Collectors.toList());
            return ResponseEntity.ok(Map.of("current", "", "parent", "", "entries", entries));
        }
        dir = new File(path);
        if (!dir.exists() || !dir.isDirectory()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Path does not exist or is not a directory."));
        }
        File[] children = dir.listFiles(f -> f.isDirectory() && !f.isHidden());
        List<Map<String, Object>> entries = children == null ? List.of() :
                Arrays.stream(children)
                        .sorted(Comparator.comparing(f -> f.getName().toLowerCase()))
                        .map(f -> Map.<String, Object>of(
                                "name", f.getName(),
                                "path", f.getAbsolutePath(),
                                "type", "folder"))
                        .collect(Collectors.toList());
        String parent = dir.getParent() == null ? "" : dir.getParent();
        return ResponseEntity.ok(Map.of("current", dir.getAbsolutePath(), "parent", parent, "entries", entries));
    }

    @PostMapping("/fixes")
    public ResponseEntity<FixStatus> applyFix(@RequestBody FixRequest request) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(fixService.submit(request));
    }

    @GetMapping("/fixes/{fixId}")
    public FixStatus fixStatus(@PathVariable String fixId) {
        return fixService.get(fixId);
    }
}

@RestControllerAdvice
class ApiErrorHandler {

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<Map<String, String>> invalidRequest(IllegalArgumentException exception) {
        return ResponseEntity.badRequest().body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, String>> unexpected(Exception exception) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("error", "The server could not process that request."));
    }
}
