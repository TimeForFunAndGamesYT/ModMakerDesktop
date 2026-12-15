package com.modmaker.modmaker;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;
import static org.junit.jupiter.api.Assertions.*;

class MoreInteractionsTest {
    @TempDir Path temp;
    @Test void newActionsPersistAndExport() throws Exception {
        String dest = System.getenv("MODMAKER_MORE_DEST");
        Path parent = dest == null ? temp : Path.of(dest); Files.createDirectories(parent);
        ModProject p = ModProject.create(parent, "New Rules Check", "");
        var item = p.add("item", "Wand"); var block = p.add("block", "Target");
        List<ModProject.Interaction> rules = List.of(
            new ModProject.Interaction("i000000000001", "click", "give", "minecraft:diamond", 3, "G"),
            new ModProject.Interaction("i000000000002", "click", "message", "Hello, player!", 1, "G"),
            new ModProject.Interaction("i000000000003", "click", "effect", "minecraft:speed", 12, "G"),
            new ModProject.Interaction("i000000000004", "shift_click", "break_block", "clicked_block", 1, "G"),
            new ModProject.Interaction("i000000000005", "key", "give", "new_rules_check:target", 1, "G"));
        p.setInteractions(item, rules); p.save();
        ModProject loaded = ModProject.open(p.root()); assertEquals(rules, loaded.interactions(item));
        assertThrows(java.io.IOException.class, () -> loaded.validateInteractions(item, List.of(new ModProject.Interaction("i000000000006", "click", "effect", "other:speed", 1, "G"))));
        assertThrows(java.io.IOException.class, () -> loaded.validateInteractions(item, List.of(new ModProject.Interaction("i000000000006", "click", "message", "x\nhello", 1, "G"))));
        Path jar = FabricBuilder.build(p.root());
        try (ZipFile zip = new ZipFile(jar.toFile())) { assertNotNull(zip.getEntry("com/modmaker/generated/m_new_rules_check/InteractionRules.class")); }
        assertFalse(loaded.deletionEffects(block).isEmpty());
    }
}
