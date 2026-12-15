package com.modmaker.modmaker;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.stream.Stream;
import com.google.gson.JsonParser;

/** Runs a selected project's Gradle wrapper with a locally installed JDK 25. */
public final class FabricBuilder {
    private FabricBuilder() {}

    public static Path build(Path project) throws IOException, InterruptedException {
        Path wrapper = project.resolve("gradlew.bat");
        if (!Files.isRegularFile(wrapper)) throw new IOException("The project's Gradle wrapper is missing.");
        Path jdk = findJava25();
        if (jdk == null) throw new IOException("Java 25 JDK was not found. Install JDK 25 or set JAVA_HOME to it, then restart Mod Maker.");
        ProcessBuilder builder = new ProcessBuilder("cmd.exe", "/d", "/c", "gradlew.bat build --console=plain --no-daemon");
        builder.directory(project.toFile());
        builder.environment().put("JAVA_HOME", jdk.toString());
        builder.environment().put("PATH", jdk.resolve("bin") + ";" + builder.environment().getOrDefault("PATH", ""));
        builder.redirectErrorStream(true);
        Process process = builder.start();
        StringBuilder tail = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                tail.append(line).append('\n');
                if (tail.length() > 12000) tail.delete(0, tail.length() - 12000);
            }
        }
        int exit = process.waitFor();
        if (exit != 0) throw new IOException("Fabric build failed (exit " + exit + ").\n\n" + tail);
        try {
            String id = JsonParser.parseString(Files.readString(project.resolve(".modmaker/project.json")))
                    .getAsJsonObject().get("modId").getAsString();
            Properties props = new Properties();
            try (var in = Files.newInputStream(project.resolve("gradle.properties"))) { props.load(in); }
            String version = props.getProperty("version", "");
            if (!id.matches("[a-z][a-z0-9_-]{1,63}") || !version.matches("[a-zA-Z0-9_.+-]+"))
                throw new IOException("The project has an invalid JAR name or version.");
            Path jar = project.resolve("build/libs").resolve(id + "-" + version + ".jar");
            if (!Files.isRegularFile(jar)) throw new IOException("Build finished, but the expected mod JAR was not found in build/libs. The build configuration may have been customized.");
            return jar;
        } catch (RuntimeException ex) {
            throw new IOException("Build finished, but Mod Maker could not identify the mod JAR.", ex);
        }
    }
    static Path findJava25() {
        List<Path> candidates = new ArrayList<>();
        String home = System.getenv("JAVA_HOME");
        if (home != null && !home.isBlank()) candidates.add(Path.of(home));
        candidates.add(Path.of(System.getProperty("java.home")));
        for (String directory : List.of("C:/Program Files/Java", "C:/Program Files/Eclipse Adoptium", "C:/Program Files/Microsoft", "C:/Program Files/Amazon Corretto")) {
            Path base = Path.of(directory);
            if (Files.isDirectory(base)) try (Stream<Path> paths = Files.list(base)) {
                paths.filter(Files::isDirectory).sorted().forEach(candidates::add);
            } catch (IOException ignored) { }
        }
        for (Path candidate : candidates) {
            Path java = candidate.resolve("bin/java.exe");
            if (!Files.isRegularFile(java)) continue;
            try {
                Process p = new ProcessBuilder(java.toString(), "-version").redirectErrorStream(true).start();
                String version = new String(p.getInputStream().readAllBytes());
                if (p.waitFor() == 0 && version.matches("(?s).*version \\\"25(?:[.\\\"+]).*")) return candidate;
            } catch (IOException ex) { /* try another installation */ }
            catch (InterruptedException ex) { Thread.currentThread().interrupt(); return null; }
        }
        return null;
    }
}
