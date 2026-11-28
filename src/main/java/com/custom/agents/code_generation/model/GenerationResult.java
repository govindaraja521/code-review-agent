package com.custom.agents.code_generation.model;

import java.util.List;

public record GenerationResult(String summary, List<GeneratedFile> files) {
}
