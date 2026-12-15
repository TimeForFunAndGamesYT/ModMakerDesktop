package com.modmaker.modmaker;

import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.*;

class SoundPlaySmokeTest {
    @Test void clientLoadsGeneratedSoundAndCreativeTab() throws Exception {
        String location = System.getenv("MODMAKER_PLAY_SMOKE");
        assumeTrue(location != null);
        Path project = Path.of(location);
        AtomicBoolean opened = new AtomicBoolean();
        AtomicReference<Process> process = new AtomicReference<>();
        try {
            FabricPlayer.play(project, line -> {
                if (line.contains("Created window using SDL") && opened.compareAndSet(false, true)) {
                    Thread stop = new Thread(() -> {
                        try { Thread.sleep(20000); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
                        Process p = process.get();
                        if (p != null) { p.descendants().forEach(ProcessHandle::destroyForcibly); p.destroyForcibly(); }
                    });
                    stop.setDaemon(true); stop.start();
                }
            }, process::set);
        } catch (Exception e) { if (!opened.get()) throw e; }
        assertTrue(opened.get(), "Minecraft client did not open");
        String log = Files.readString(project.resolve(".modmaker/test-instance/logs/latest.log"));
        String modId = com.google.gson.JsonParser.parseString(Files.readString(project.resolve(".modmaker/project.json"))).getAsJsonObject().get("modId").getAsString();
        assertTrue(log.contains(modId), log);
        assertTrue(log.contains("Sound engine started"), log);
        assertFalse(log.contains("Unknown sound:"), log);
        assertFalse(log.contains("Failed to load sound sound_tab_check"), log);
    }
}
