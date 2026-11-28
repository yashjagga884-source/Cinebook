package util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Shared RFC-4180 CSV formatting, parsing, and atomic file write helpers. */
public final class CsvUtil {
    private CsvUtil() { }

    public static String escape(String value) {
        String safe = value == null ? "" : value;
        if (safe.contains(",") || safe.contains("\"") || safe.contains("\n") || safe.contains("\r")) {
            return "\"" + safe.replace("\"", "\"\"") + "\"";
        }
        return safe;
    }

    public static String toRow(List<String> fields) {
        List<String> escaped = new ArrayList<>(fields.size());
        for (String field : fields) {
            escaped.add(escape(field));
        }
        return String.join(",", escaped);
    }

    public static String toRow(String... fields) {
        return toRow(Arrays.asList(fields));
    }

    public static List<String> parseLine(String line) {
        List<String> values = new ArrayList<>();
        StringBuilder value = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (quoted) {
                if (ch == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    value.append('"');
                    i++;
                } else if (ch == '"') {
                    quoted = false;
                } else {
                    value.append(ch);
                }
            } else if (ch == ',') {
                values.add(value.toString());
                value.setLength(0);
            } else if (ch == '"' && value.length() == 0) {
                quoted = true;
            } else {
                value.append(ch);
            }
        }
        if (quoted) {
            throw new IllegalArgumentException("Unclosed quoted CSV field.");
        }
        values.add(value.toString());
        return values;
    }

    public static Path ensureCsvWithHeader(Path rawPath, String header) throws IOException {
        Path normalized = rawPath.toAbsolutePath().normalize();
        Path parent = normalized.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        if (Files.notExists(normalized) || Files.size(normalized) == 0) {
            Files.writeString(normalized, header + System.lineSeparator(), StandardCharsets.UTF_8);
        }
        return normalized;
    }

    public static void atomicWriteString(Path target, String content, String tempPrefix) throws IOException {
        Path normalized = target.toAbsolutePath().normalize();
        Path parent = normalized.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path temporaryFile = Files.createTempFile(parent, tempPrefix, ".tmp");
        try {
            Files.writeString(temporaryFile, content, StandardCharsets.UTF_8);
            try {
                Files.move(temporaryFile, normalized, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temporaryFile, normalized, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporaryFile);
        }
    }
}
