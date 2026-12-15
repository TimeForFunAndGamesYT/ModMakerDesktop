package com.modmaker.modmaker;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** Local history contains only project display names and folders. */
final class RecentProjects {
    record Recent(String name, String path) {}
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final int LIMIT = 12;
    private final Path file;
    RecentProjects() {
        String override = System.getProperty("modmaker.recent.file");
        String local = System.getenv("LOCALAPPDATA");
        file = override != null ? Path.of(override) : (local == null ? Path.of(System.getProperty("user.home"), ".modmaker", "recent-projects.json") : Path.of(local, "ModMakerDesktop", "recent-projects.json"));
    }
    List<Recent> read() {
        try {
            if (!Files.isRegularFile(file) || Files.size(file) > 128 * 1024) return List.of();
            Recent[] entries = JSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), Recent[].class);
            if (entries == null) return List.of();
            List<Recent> valid = new ArrayList<>();
            for (Recent r : entries) if (r != null && r.name() != null && !r.name().isBlank() && r.path() != null && !r.path().isBlank() && valid.size() < LIMIT) {
                try { Path.of(r.path()); valid.add(r); } catch (RuntimeException ignored) { }
            }
            return valid;
        } catch (IOException | RuntimeException ex) { return List.of(); }
    }
    void remember(String name, Path folder) throws IOException {
        Path normalized = folder.toAbsolutePath().normalize();
        List<Recent> entries = new ArrayList<>(); entries.add(new Recent(name, normalized.toString()));
        for (Recent r : read()) {
            if (!Path.of(r.path()).toAbsolutePath().normalize().toString().equalsIgnoreCase(normalized.toString()) && entries.size() < LIMIT) entries.add(r);
        }
        Path parent = file.toAbsolutePath().getParent(); Files.createDirectories(parent);
        Path tmp = Files.createTempFile(parent, "recent-", ".tmp");
        try {
            Files.writeString(tmp, JSON.toJson(entries) + "\n", StandardCharsets.UTF_8);
            try { Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (java.nio.file.AtomicMoveNotSupportedException ex) { Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(tmp); }
    }
}
