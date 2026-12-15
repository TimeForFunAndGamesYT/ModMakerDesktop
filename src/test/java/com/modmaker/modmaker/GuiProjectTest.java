package com.modmaker.modmaker;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;
import static org.junit.jupiter.api.Assertions.*;

class GuiProjectTest {
    @TempDir Path temporary;
    @Test void guiPersistsAndItemAndBlockRulesBuild() throws Exception {
        String dest = System.getenv("MODMAKER_GUI_DEST");
        Path parent = dest == null ? temporary : Path.of(dest); Files.createDirectories(parent);
        ModProject p = ModProject.create(parent, "Gui Test Mod", "");
        var item = p.add("item", "Wand"); var block = p.add("block", "Panel Block"); var gui = p.add("gui", "Welcome Screen");
        var content = new ModProject.GuiConfig("Welcome to the mod!\nA second line.", "Continue");
        p.setGui(gui, content);
        p.setBlockAttributes(block, new ModProject.BlockAttributes(2, 8, .9f, 1, 1, true));
        var itemRule = new ModProject.Interaction("i000000000001", "click", "open_gui", gui.id(), 1, "G");
        var blockRule = new ModProject.Interaction("i000000000002", "click", "open_gui", gui.id(), 1, "G");
        p.setInteractions(item, List.of(itemRule)); p.setInteractions(block, List.of(blockRule)); p.save();
        ModProject loaded = ModProject.open(p.root());
        assertEquals(content, loaded.gui(gui)); assertEquals(List.of(itemRule), loaded.interactions(item)); assertEquals(List.of(blockRule), loaded.interactions(block));
        assertThrows(java.io.IOException.class, () -> loaded.setInteractions(item, List.of(new ModProject.Interaction("i000000000003", "click", "open_gui", "missing", 1, "G"))));
        assertEquals(2, loaded.deletionEffects(gui).size());
        Path source = p.root().resolve("src/client/java/com/modmaker/generated/m_gui_test_mod/GuiScreens.java");
        String generated = Files.readString(source); assertTrue(generated.contains("Welcome to the mod!")); assertTrue(generated.contains("Continue"));
        Path jar = FabricBuilder.build(p.root());
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            assertNotNull(zip.getEntry("com/modmaker/generated/m_gui_test_mod/GuiScreens.class"));
            assertNotNull(zip.getEntry("com/modmaker/generated/m_gui_test_mod/InteractionRules$GuiMessage.class"));
        }
        if (dest == null) {
            loaded.deleteEntry(gui); assertTrue(loaded.interactions(item).isEmpty()); assertTrue(loaded.interactions(block).isEmpty());
            loaded.save(); assertFalse(ModProject.open(p.root()).entries().stream().anyMatch(e -> e.type().equals("gui")));
        }
    }
}
