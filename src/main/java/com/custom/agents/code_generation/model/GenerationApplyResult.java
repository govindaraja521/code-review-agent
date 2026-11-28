package com.custom.agents.code_generation.model;

import java.util.List;

public record GenerationApplyResult(List<String> writtenFiles, List<String> backups) {
}
