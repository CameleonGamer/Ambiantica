package com.ambiantica.core.compiler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Represents a complete in-memory Iris shaderpack ready to be exported or live-reloaded.
 */
public class ShaderPack {
    private final String name;
    private final Map<String, String> files = new LinkedHashMap<>();

    public ShaderPack(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }

    public void addFile(String relativePath, String content) {
        files.put(relativePath, content);
    }

    public Map<String, String> getFiles() {
        return Collections.unmodifiableMap(files);
    }

    public String getFile(String relativePath) {
        return files.get(relativePath);
    }

    /**
     * Exports the shaderpack to a directory (e.g. .minecraft/shaderpacks/Name/).
     * Purges any previously generated files inside shaders/ so removed passes cannot linger on disk.
     */
    public void exportToDirectory(Path directory) throws IOException {
        Files.createDirectories(directory);
        Path shadersDir = directory.resolve("shaders");
        if (Files.exists(shadersDir)) {
            try (var walk = Files.walk(shadersDir)) {
                walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                    if (!path.equals(shadersDir)) {
                        try {
                            Files.deleteIfExists(path);
                        } catch (IOException ignored) {
                        }
                    }
                });
            }
        }
        for (Map.Entry<String, String> entry : files.entrySet()) {
            Path targetFile = directory.resolve(entry.getKey());
            if (targetFile.getParent() != null) {
                Files.createDirectories(targetFile.getParent());
            }
            Files.writeString(targetFile, entry.getValue(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        }
    }

    /**
     * Exports the shaderpack as a .zip file.
     */
    public void exportToZip(Path zipPath) throws IOException {
        if (zipPath.getParent() != null) {
            Files.createDirectories(zipPath.getParent());
        }
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(zipPath))) {
            for (Map.Entry<String, String> entry : files.entrySet()) {
                ZipEntry zipEntry = new ZipEntry(entry.getKey());
                zos.putNextEntry(zipEntry);
                zos.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
        }
    }
}
