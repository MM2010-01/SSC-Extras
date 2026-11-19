package sscextras.config;

import java.io.IOException;
import java.io.StringWriter;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Properties;

/** Standard Java properties with ordered, adjacent descriptions and lossless value migration. */
final class CommentedProperties extends Properties {
    private final LinkedHashMap<String, String> descriptions = new LinkedHashMap<>();

    void define(String key, String fallback, String description) {
        putIfAbsent(key, fallback);
        descriptions.put(key, description);
    }

    void saveIfChanged(Path file) throws IOException {
        var ordered = new LinkedHashMap<>(descriptions);
        stringPropertyNames().stream().filter(key -> !ordered.containsKey(key)).sorted()
                .forEach(key -> ordered.put(key, "Unrecognized setting retained from the existing file."));
        var output = new StringBuilder("# SSC Extras configuration. Restart to apply changes. Use \"namespace:form\" for form IDs.\n\n");
        for (var entry : ordered.entrySet()) {
            output.append("# ").append(entry.getValue()).append('\n');
            // Reuse Java's escaping for keys, leading spaces, backslashes and embedded newlines.
            var single = new Properties();
            single.setProperty(entry.getKey(), getProperty(entry.getKey()));
            var writer = new StringWriter();
            single.store(writer, null);
            String stored = writer.toString();
            output.append(stored.substring(stored.indexOf('\n') + 1).replace("\r\n", "\n")).append('\n');
        }
        String formatted = output.toString();
        if (Files.exists(file) && Files.readString(file).equals(formatted)) return;
        Path target = file.toAbsolutePath();
        Files.createDirectories(target.getParent());
        Path temporary = Files.createTempFile(target.getParent(), "ssc-extras-config-", ".tmp");
        try {
            Files.writeString(temporary, formatted);
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally { Files.deleteIfExists(temporary); }
    }
}
