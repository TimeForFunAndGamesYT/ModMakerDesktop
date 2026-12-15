package com.modmaker.modmaker;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;
import static org.junit.jupiter.api.Assertions.*;

class AttributesAndSettingsTest {
    @TempDir Path temp;
    @Test void attributesInteractionsAndSettingsPersistAndCompile() throws Exception {
        System.setProperty("modmaker.settings.file", temp.resolve("settings.json").toString());
        try {
            AppSettings settings = new AppSettings();
            assertEquals(new AppSettings.Values("dark", "list"), settings.read());
            settings.write(new AppSettings.Values("light", "grid"));
            assertEquals(new AppSettings.Values("light", "grid"), new AppSettings().read());
            String dest = System.getenv("MODMAKER_ATTRIBUTES_DEST");
            Path parent = dest == null ? temp : Path.of(dest); Files.createDirectories(parent);
            ModProject p = ModProject.create(parent, "Attributes Check", "");
            var block = p.add("block", "Sticky Ore"); var item = p.add("item", "Wand");
            var a = new ModProject.BlockAttributes(3f, 25f, .95f, .4f, 2f, true);
            p.setBlockAttributes(block, a);
            var rules = List.of(new ModProject.Interaction("i000000000001", "placed", "heal", "self", 4, "G"), new ModProject.Interaction("i000000000002", "attack_block", "experience", "self", 3, "G"));
            p.setInteractions(block, rules);
            p.setSounds(block, Map.of("step", "minecraft:block.stone.step"), Map.of());
            p.setInteractions(item, List.of(new ModProject.Interaction("i000000000003", "click", "heal", "self", 2, "G")));
            p.save();
            ModProject loaded = ModProject.open(p.root());
            assertEquals(a, loaded.blockAttributes(block)); assertEquals(rules, loaded.interactions(block));
            assertThrows(java.io.IOException.class, () -> loaded.setBlockAttributes(block, new ModProject.BlockAttributes(1, 2, 1, 1, 0, false)));
            String source = Files.readString(p.root().resolve("src/main/java/com/modmaker/generated/m_attributes_check/ModContent.java"));
            assertTrue(source.contains("StickyAttributeBlock")); assertTrue(source.contains("super.getDestroyProgress")); assertTrue(source.contains(".sound(blockSound(name))"));
            String actions = Files.readString(p.root().resolve("src/main/java/com/modmaker/generated/m_attributes_check/InteractionRules.java"));
            assertTrue(actions.contains("AttackBlockCallback")); assertTrue(actions.contains("giveExperiencePoints(3)"));
            Path jar = FabricBuilder.build(p.root());
            try (ZipFile zip = new ZipFile(jar.toFile())) {
                assertNotNull(zip.getEntry("com/modmaker/generated/m_attributes_check/ModContent$StickyAttributeBlock.class"));
                assertNotNull(zip.getEntry("com/modmaker/generated/m_attributes_check/InteractionRules.class"));
            }
        } finally { System.clearProperty("modmaker.settings.file"); }
    }
}
