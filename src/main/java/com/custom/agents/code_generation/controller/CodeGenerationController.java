package com.custom.agents.code_generation.controller;

import com.custom.agents.code_generation.model.GenerationApplyResult;
import com.custom.agents.code_generation.model.GenerationRequest;
import com.custom.agents.code_generation.model.GenerationStatus;
import com.custom.agents.code_generation.service.CodeGenerationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/generations")
public class CodeGenerationController {

    private final CodeGenerationService codeGenerationService;

    public CodeGenerationController(CodeGenerationService codeGenerationService) {
        this.codeGenerationService = codeGenerationService;
    }

    @PostMapping
    public ResponseEntity<GenerationStatus> generate(@RequestBody GenerationRequest request) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(codeGenerationService.start(request));
    }

    @GetMapping("/{id}")
    public GenerationStatus status(@PathVariable String id) {
        return codeGenerationService.get(id);
    }

    @PostMapping("/{id}/apply")
    public GenerationApplyResult apply(@PathVariable String id) {
        return codeGenerationService.apply(id);
    }
}
