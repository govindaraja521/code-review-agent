package com.custom.agents.code_review.controller;

import com.custom.agents.common.config.OpenAiProperties;
import com.custom.agents.common.config.ReviewProperties;
import com.custom.agents.code_review.model.FixRequest;
import com.custom.agents.code_review.model.FixStatus;
import com.custom.agents.code_review.model.ReviewRequest;
import com.custom.agents.code_review.model.ReviewSettings;
import com.custom.agents.code_review.model.ReviewStatus;
import com.custom.agents.code_review.service.FixService;
import com.custom.agents.code_review.service.ReviewCoordinator;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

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

    @PostMapping("/fixes")
    public ResponseEntity<FixStatus> applyFix(@RequestBody FixRequest request) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(fixService.submit(request));
    }

    @GetMapping("/fixes/{fixId}")
    public FixStatus fixStatus(@PathVariable String fixId) {
        return fixService.get(fixId);
    }

}
