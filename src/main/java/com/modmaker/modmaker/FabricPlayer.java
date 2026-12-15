package com.modmaker.modmaker;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

/** Launches the project's Fabric development client, with an isolated game directory. */
public final class FabricPlayer {
    private FabricPlayer() {}
    // Wait until dependencies are declared: configuring Loom at plugin application time
    // prematurely initializes the Minecraft configuration, before 26.3 is configured.
    private static final String INIT = """
            gradle.projectsEvaluated {
                def p = gradle.rootProject
                def loom = p.extensions.findByName('loom')
                if (loom == null) throw new GradleException('This project does not use Fabric Loom.')
                loom.runs.named('client') { runDir '.modmaker/test-instance' }
            }
            """;

    public static void play(Path project, Consumer<String> onOutput) throws IOException, InterruptedException {
        play(project, onOutput, null);
    }

    static void play(Path project, Consumer<String> onOutput, Consumer<Process> onStart) throws IOException, InterruptedException {
        Path root = project.toAbsolutePath().normalize();
        if (!Files.isRegularFile(root.resolve("gradlew.bat"))) throw new IOException("The project's Gradle wrapper is missing.");
        Path minecraft = Path.of(System.getProperty("user.home"), "AppData", "Roaming", ".minecraft").toAbsolutePath().normalize();
        if (root.startsWith(minecraft)) throw new IOException("Move the project outside your regular .minecraft folder before testing.");
        Path meta = root.resolve(".modmaker"), instance = meta.resolve("test-instance");
        if (Files.isSymbolicLink(meta) || Files.isSymbolicLink(instance))
            throw new IOException("The test-instance path must not be a symbolic link.");
        Files.createDirectories(meta);
        Path jdk = FabricBuilder.findJava25();
        if (jdk == null) throw new IOException("Java 25 JDK was not found. Install JDK 25 or set JAVA_HOME to it, then restart Mod Maker.");
        Path init = Files.createTempFile(meta, "play-init-", ".gradle");
        try {
            Files.writeString(init, INIT, StandardCharsets.UTF_8);
            String initArg = ".modmaker/" + init.getFileName();
            ProcessBuilder builder = new ProcessBuilder("cmd.exe", "/d", "/c", "gradlew.bat", "runClient", "--no-configuration-cache", "--no-daemon", "--console=plain", "--init-script", initArg);
            builder.directory(root.toFile());
            builder.environment().put("JAVA_HOME", jdk.toString());
            builder.environment().put("PATH", jdk.resolve("bin") + ";" + builder.environment().getOrDefault("PATH", ""));
            builder.redirectErrorStream(true);
            Process process = builder.start();
            if (onStart != null) onStart.accept(process);
            StringBuilder tail = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    tail.append(line).append('\n');
                    if (tail.length() > 16000) tail.delete(0, tail.length() - 16000);
                    if (onOutput != null) onOutput.accept(line);
                }
            } catch (IOException ex) { process.destroyForcibly(); throw ex; }
            int exit = process.waitFor();
            if (exit != 0) throw new IOException("Minecraft test failed (exit " + exit + ").\n\n" + tail);
        } finally { Files.deleteIfExists(init); }
    }
}
