package com.custom.agents.common.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.File;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api")
public class ProjectBrowserController {

    @GetMapping("/browse")
    public ResponseEntity<?> browse(@RequestParam(required = false) String path) {
        if (path == null || path.isBlank()) {
            File[] roots = File.listRoots();
            List<Map<String, Object>> entries = Arrays.stream(roots)
                    .map(root -> Map.<String, Object>of(
                            "name", root.getAbsolutePath(),
                            "path", root.getAbsolutePath(),
                            "type", "drive"))
                    .toList();
            return ResponseEntity.ok(Map.of("current", "", "parent", "", "entries", entries));
        }

        File directory = new File(path);
        if (!directory.exists() || !directory.isDirectory()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Path does not exist or is not a directory."));
        }
        File[] children = directory.listFiles(file -> file.isDirectory() && !file.isHidden());
        List<Map<String, Object>> entries = children == null ? List.of() : Arrays.stream(children)
                .sorted(Comparator.comparing(file -> file.getName().toLowerCase()))
                .map(file -> Map.<String, Object>of(
                        "name", file.getName(),
                        "path", file.getAbsolutePath(),
                        "type", "folder"))
                .collect(Collectors.toList());
        String parent = directory.getParent() == null ? "" : directory.getParent();
        return ResponseEntity.ok(Map.of("current", directory.getAbsolutePath(), "parent", parent, "entries", entries));
    }
}
