package com.modmaker.modmaker;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;
import static org.junit.jupiter.api.Assertions.*;

class InteractionProjectTest {
    @TempDir Path temp;
    @Test void refusesToOverwriteModifiedClientInitializer() throws Exception {
        ModProject p = ModProject.create(temp, "Safe Conflict", ""); var item = p.add("item", "Ruby"); p.save();
        Path client = p.root().resolve("src/client/java/com/modmaker/generated/m_safe_conflict/MainModClient.java");
        Files.writeString(client, "\n// User change\n", StandardOpenOption.APPEND); String modified = Files.readString(client);
        p.setInteractions(item, List.of(new ModProject.Interaction("i000000000009", "key", "sound", "minecraft:entity.player.levelup", 1, "G")));
        assertThrows(java.io.IOException.class, p::save); assertEquals(modified, Files.readString(client));
    }
    @Test void rulesAndTabMembershipPersistAndBuild() throws Exception {
        String target = System.getenv("MODMAKER_INTERACTION_DEST");
        Path parent = target == null ? temp : Path.of(target); Files.createDirectories(parent);
        ModProject p = ModProject.create(parent, "Interaction Check", "");
        var item = p.add("item", "Ruby"); var block = p.add("block", "Ruby Block"); var tab = p.add("tab", "Ruby Gear");
        p.setCreativeTab(tab, item.id(), List.of(block.id()));
        p.setMembership(item, List.of("tools_and_utilities", "combat"), List.of(tab.id()));
        p.setMembership(block, List.of("natural_blocks"), List.of(tab.id()));
        var itemRules = List.of(
            new ModProject.Interaction("i000000000001", "click", "sound", "minecraft:entity.player.levelup", 1, "G"),
            new ModProject.Interaction("i000000000002", "shift_click", "remove", "minecraft:diamond", 2, "G"),
            new ModProject.Interaction("i000000000003", "key", "place", "interaction_check:ruby_block", 1, "G"),
            new ModProject.Interaction("i000000000008", "key", "sound", "custom", 1, "G"));
        var blockRules = List.of(
            new ModProject.Interaction("i000000000004", "placed", "sound", "minecraft:block.wood.place", 1, "G"),
            new ModProject.Interaction("i000000000005", "click", "place", "minecraft:stone", 1, "G"),
            new ModProject.Interaction("i000000000006", "key", "remove", "interaction_check:ruby", 1, "H"),
            new ModProject.Interaction("i000000000010", "placed", "remove", "interaction_check:ruby", 1, "G"));
        byte[] pcm = new byte[8820];
        for (int i=0; i<4410; i++) { short sample=(short)(Math.sin(i*2*Math.PI*440/44100)*7000); pcm[2*i]=(byte)sample; pcm[2*i+1]=(byte)(sample>>8); }
        Path wav = temp.resolve("click.wav");
        try (var stream = new javax.sound.sampled.AudioInputStream(new java.io.ByteArrayInputStream(pcm), new javax.sound.sampled.AudioFormat(44100,16,1,true,false), 4410)) { javax.sound.sampled.AudioSystem.write(stream, javax.sound.sampled.AudioFileFormat.Type.WAVE, wav.toFile()); }
        byte[] ogg = AudioImport.convert(wav);
        p.setSounds(item, Map.of("i000000000008", "custom"), Map.of("i000000000008", ogg));
        p.setInteractions(item,itemRules); p.setInteractions(block,blockRules); p.save();
        p = ModProject.open(p.root()); assertEquals(itemRules, p.interactions(item)); assertEquals(blockRules, p.interactions(block));
        assertEquals(List.of("tools_and_utilities", "combat"), p.vanillaTabs(item));
        assertEquals(Set.of("ruby", "ruby_block"), Set.copyOf(p.creativeTab(tab).contents()));
        ModProject reopened = p;
        assertThrows(java.io.IOException.class, () -> reopened.validateInteractions(item, List.of(new ModProject.Interaction("i000000000007", "placed", "place", "minecraft:stone", 1, "G"))));
        Path clientKeys = p.root().resolve("src/client/java/com/modmaker/generated/m_interaction_check/InteractionKeys.java");
        assertTrue(Files.readString(clientKeys).contains("InputConstants.KEY_G"));
        Path jar = FabricBuilder.build(p.root());
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            assertNotNull(zip.getEntry("com/modmaker/generated/m_interaction_check/InteractionRules.class"));
            assertNotNull(zip.getEntry("com/modmaker/generated/m_interaction_check/InteractionKeys.class"));
            assertNotNull(zip.getEntry("assets/interaction_check/sounds/modmaker/ruby_i000000000008.ogg"));
            assertNotNull(zip.getEntry("assets/interaction_check/sounds.json"));
        }
        if (target != null) return;
        ModProject.CreativeTab updated = new ModProject.CreativeTab(item.id(), List.of(item.id()));
        p.setCreativeTab(tab, updated.icon(), updated.contents());
        assertFalse(p.creativeTab(tab).contents().contains(block.id()));
        p.setInteractions(item,List.of()); p.setInteractions(block,List.of()); p.save();
        assertTrue(ModProject.open(p.root()).interactions(item).isEmpty());
        FabricBuilder.build(p.root());
    }
}
