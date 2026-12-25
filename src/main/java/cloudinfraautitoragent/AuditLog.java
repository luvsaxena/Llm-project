package cloudinfraautitoragent;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Instant;

/**
 * Append-only audit trail, one JSON object per line.
 * Never writes a full approval token: only its first few characters.
 */
public class AuditLog {
    private final Path file;
    private final Clock clock;

    public AuditLog(Path file, Clock clock) {
        this.file = file;
        this.clock = clock;
    }

    public synchronized void record(String event, String bucket, String action, String tokenOrNull, String detail) {
        String line = "{\"time\":\"" + Instant.now(clock) + "\""
                + ",\"event\":\"" + esc(event) + "\""
                + ",\"bucket\":\"" + esc(bucket) + "\""
                + ",\"action\":\"" + esc(action) + "\""
                + ",\"token\":\"" + esc(mask(tokenOrNull)) + "\""
                + ",\"detail\":\"" + esc(detail) + "\"}\n";
        try {
            Files.writeString(file, line, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String mask(String token) {
        if (token == null || token.isBlank()) return "";
        return token.substring(0, Math.min(6, token.length())) + "...";
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ");
    }
}
