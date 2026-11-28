package com.custom.agents.common.service;

import com.custom.agents.common.config.ReviewProperties;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.MalformedInputException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

@Service
public class RepositoryScanner {

    private static final Set<String> EXCLUDED_DIRECTORIES = Set.of(
            ".git", ".idea", ".vscode", ".gradle", ".mvn", "node_modules", "target", "build",
            "dist", "out", "coverage", ".next", ".nuxt", "vendor", ".venv", "venv", "__pycache__"
    );
    private static final Set<String> REVIEWABLE_EXTENSIONS = Set.of(
            "java", "kt", "kts", "scala", "groovy", "js", "jsx", "ts", "tsx", "vue", "py", "go",
            "rs", "c", "h", "cc", "cpp", "cs", "php", "rb", "swift", "sql", "sh", "ps1", "yaml",
            "yml", "json", "xml", "properties", "toml", "gradle", "md", "html", "css", "scss", "dockerfile"
    );
    private static final Set<String> REVIEWABLE_FILENAMES = Set.of(
            "dockerfile", "makefile", "pom.xml", "build.gradle", "build.gradle.kts", "settings.gradle", "settings.gradle.kts"
    );

    private final ReviewProperties properties;

    public RepositoryScanner(ReviewProperties properties) {
        this.properties = properties;
    }

    public RepositorySnapshot scan(Path requestedPath) throws IOException {
        Path root = requestedPath.toAbsolutePath().normalize();
        if (!Files.exists(root)) {
            throw new IllegalArgumentException("The selected path does not exist.");
        }
        if (!Files.isDirectory(root)) {
            throw new IllegalArgumentException("The selected path must be a repository folder.");
        }

        List<Path> candidates;
        try (Stream<Path> paths = Files.walk(root)) {
            candidates = paths
                    .filter(Files::isRegularFile)
                    .filter(path -> !Files.isSymbolicLink(path))
                    .filter(path -> isReviewable(root, path))
                    .sorted(Comparator.comparing(path -> root.relativize(path).toString()))
                    .toList();
        }

        int overFileLimit = Math.max(0, candidates.size() - properties.getMaxFiles());
        List<SourceFile> sourceFiles = new ArrayList<>();
        int unreadableOrBinary = 0;
        int truncatedFiles = 0;
        List<String> notes = new ArrayList<>();

        for (Path path : candidates.stream().limit(properties.getMaxFiles()).toList()) {
            try {
                if (Files.size(path) > 1_000_000) {
                    unreadableOrBinary++;
                    continue;
                }
                String text = Files.readString(path);
                if (text.indexOf('\0') >= 0) {
                    unreadableOrBinary++;
                    continue;
                }
                NumberedText numberedText = withLineNumbers(text, properties.getMaxFileCharacters());
                if (numberedText.truncated()) {
                    truncatedFiles++;
                }
                sourceFiles.add(new SourceFile(normalize(root.relativize(path)), numberedText.text()));
            } catch (MalformedInputException ignored) {
                unreadableOrBinary++;
            } catch (IOException ignored) {
                unreadableOrBinary++;
            }
        }

        if (overFileLimit > 0) {
            notes.add(overFileLimit + " reviewable files were outside the configured file limit.");
        }
        if (unreadableOrBinary > 0) {
            notes.add(unreadableOrBinary + " binary, oversized, or unreadable files were skipped.");
        }
        if (truncatedFiles > 0) {
            notes.add(truncatedFiles + " large source files were truncated before review.");
        }

        return new RepositorySnapshot(root, sourceFiles, candidates.size(), overFileLimit + unreadableOrBinary, notes);
    }

    private boolean isReviewable(Path root, Path path) {
        for (Path part : root.relativize(path)) {
            if (EXCLUDED_DIRECTORIES.contains(part.toString().toLowerCase(Locale.ROOT))) {
                return false;
            }
        }
        String fileName = path.getFileName().toString().toLowerCase(Locale.ROOT);
        if (REVIEWABLE_FILENAMES.contains(fileName)) {
            return true;
        }
        int dot = fileName.lastIndexOf('.');
        return dot >= 0 && REVIEWABLE_EXTENSIONS.contains(fileName.substring(dot + 1));
    }

    private NumberedText withLineNumbers(String source, int maxCharacters) {
        String[] lines = source.split("\\R", -1);
        StringBuilder numbered = new StringBuilder();
        boolean truncated = false;
        for (int index = 0; index < lines.length; index++) {
            String line = String.format("%5d | %s%n", index + 1, lines[index]);
            if (numbered.length() + line.length() > maxCharacters) {
                numbered.append("... [file content truncated by local review limit]\n");
                truncated = true;
                break;
            }
            numbered.append(line);
        }
        return new NumberedText(numbered.toString(), truncated);
    }

    private String normalize(Path path) {
        return path.toString().replace('\\', '/');
    }

    public record RepositorySnapshot(Path root, List<SourceFile> files, int discoveredFiles, int skippedFiles,
                                     List<String> notes) {
    }

    public record SourceFile(String relativePath, String numberedContent) {
    }

    private record NumberedText(String text, boolean truncated) {
    }
}
