package com.modmaker.modmaker;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class RecentAndDeleteTest {
    @TempDir Path temp;
    @Test void recentProjectsPersistAndDeduplicate() throws Exception {
        System.setProperty("modmaker.recent.file", temp.resolve("recent.json").toString());
        try {
            RecentProjects recent = new RecentProjects();
            assertTrue(recent.read().isEmpty());
            recent.remember("One", temp.resolve("one")); recent.remember("Two", temp.resolve("two"));
            recent.remember("One renamed", temp.resolve("one"));
            assertEquals(List.of("One renamed", "Two"), new RecentProjects().read().stream().map(RecentProjects.Recent::name).toList());
            Files.writeString(temp.resolve("recent.json"), "not json"); assertTrue(recent.read().isEmpty());
        } finally { System.clearProperty("modmaker.recent.file"); }
    }
    @Test void deletingEntryRemovesReferencesButPreservesAssets() throws Exception {
        ModProject p = ModProject.create(temp, "Delete Check", "");
        var ruby = p.add("item", "Ruby"); var block = p.add("block", "Ruby Block"); var tab = p.add("tab", "Gems");
        PixelTexture texture = new PixelTexture(null); texture.set(0, 0, 0xff112233); p.setTexture(ruby, texture.png());
        p.setCreativeTab(tab, ruby.id(), List.of(ruby.id(), block.id()));
        p.setInteractions(block, List.of(new ModProject.Interaction("i000000000001", "click", "remove", "delete_check:ruby", 1, "G")));
        p.save();
        Path asset = p.root().resolve("src/main/resources/assets/delete_check/textures/item/ruby.png");
        byte[] before = Files.readAllBytes(asset);
        assertEquals(3, p.deletionEffects(ruby).size());
        p.deleteEntry(ruby);
        assertTrue(p.interactions(block).isEmpty()); assertEquals("", p.creativeTab(tab).icon());
        assertEquals(List.of(block.id()), p.creativeTab(tab).contents());
        assertThrows(java.io.IOException.class, () -> p.add("item", "Ruby"));
        p.save(); ModProject loaded = ModProject.open(p.root());
        assertFalse(loaded.entries().stream().anyMatch(e -> e.id().equals(ruby.id())));
        assertTrue(loaded.interactions(block).isEmpty()); assertEquals(List.of(block.id()), loaded.creativeTab(tab).contents());
        assertArrayEquals(before, Files.readAllBytes(asset));
        assertFalse(Files.readString(p.root().resolve("src/main/java/com/modmaker/generated/m_delete_check/ModContent.java")).contains("registerItem(\"ruby\")"));
        assertFalse(Files.readString(p.root().resolve("src/main/resources/assets/delete_check/lang/en_us.json")).contains("item.delete_check.ruby\""));
        assertTrue(Files.isRegularFile(FabricBuilder.build(p.root())));
    }
}
