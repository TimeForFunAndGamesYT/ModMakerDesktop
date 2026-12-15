package com.modmaker.modmaker;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Local app preferences, independent of a mod project. */
final class AppSettings {
    record Values(String theme, String layout) {}
    private final Path file;
    AppSettings() {
        String override = System.getProperty("modmaker.settings.file"), local = System.getenv("LOCALAPPDATA");
        file = override != null ? Path.of(override) : local == null ? Path.of(System.getProperty("user.home"), ".modmaker", "settings.json") : Path.of(local, "ModMakerDesktop", "settings.json");
    }
    Values read() {
        try {
            if (!Files.isRegularFile(file) || Files.size(file) > 8192) return new Values("dark", "list");
            Values v = new Gson().fromJson(Files.readString(file, StandardCharsets.UTF_8), Values.class);
            if (v == null || !java.util.Set.of("light", "dark").contains(v.theme()) || !java.util.Set.of("list", "grid").contains(v.layout())) return new Values("dark", "list");
            return v;
        } catch (IOException | RuntimeException e) { return new Values("dark", "list"); }
    }
    void write(Values values) throws IOException {
        Path parent = file.toAbsolutePath().getParent(); Files.createDirectories(parent);
        Path temp = Files.createTempFile(parent, "settings-", ".tmp");
        try {
            Files.writeString(temp, new Gson().toJson(values) + "\n", StandardCharsets.UTF_8);
            try { Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (java.nio.file.AtomicMoveNotSupportedException ex) { Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temp); }
    }
}
