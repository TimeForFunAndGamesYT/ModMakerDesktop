package com.modmaker.modmaker;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ModProjectTest {
    @TempDir Path parent;

    @Test void createsSavesReopensAndEditsNamesWithoutChangingIds() throws Exception {
        ModProject project = ModProject.create(parent, "Sparkly Mod", "A test");
        assertEquals("sparkly_mod", project.root().getFileName().toString());
        ModProject.Entry item = project.add("item", "Ruby");
        ModProject.Entry block = project.add("block", "Ruby Block");
        assertEquals("ruby", item.id());
        assertEquals("ruby_block", block.id());
        assertTrue(project.isDirty());
        project.save();
        assertFalse(project.isDirty());
        ModProject reopened = ModProject.open(project.root());
        assertEquals(List.of(item, block), reopened.entries());
        reopened.rename(item, "Shiny Ruby");
        reopened.rename(block, "Polished Ruby Block");
        reopened.save();
        ModProject again = ModProject.open(project.root());
        assertEquals("ruby", again.entries().get(0).id());
        assertEquals("ruby_block", again.entries().get(1).id());
        Path lang = project.root().resolve("src/main/resources/assets/sparkly_mod/lang/en_us.json");
        var json = JsonParser.parseString(Files.readString(lang)).getAsJsonObject();
        assertEquals("Shiny Ruby", json.get("item.sparkly_mod.ruby").getAsString());
        assertEquals("Polished Ruby Block", json.get("block.sparkly_mod.ruby_block").getAsString());
        assertTrue(Files.isRegularFile(project.root().resolve("src/main/resources/assets/sparkly_mod/blockstates/ruby_block.json")));
    }

    @Test void namesAreCorrectedAndDuplicatesRejected() throws Exception {
        assertEquals("ruby_block", ModProject.idFromName(" Ruby Block! "));
        assertEquals("cafe_ore", ModProject.idFromName("Café Ore"));
        assertEquals("content_123", ModProject.idFromName("123"));
        assertEquals("content_con", ModProject.idFromName("CON"));
        assertThrows(IOException.class, () -> ModProject.idFromName("☀"));
        assertThrows(IOException.class, () -> ModProject.idFromName("x".repeat(65)));
        ModProject project = ModProject.create(parent, "Test Mod", "");
        ModProject.Entry ruby = project.add("item", "Ruby Block");
        assertThrows(IOException.class, () -> project.add("block", "Ruby---Block"));
        var other = project.add("block", "Other");
        project.rename(ruby, "Red Ruby");
        assertThrows(IOException.class, () -> project.rename(other, "Ruby Block"));
        assertEquals(2, project.entries().size());
    }

    @Test void preservesUnrelatedAndCustomizedAssets() throws Exception {
        ModProject project = ModProject.create(parent, "Test Mod", "");
        project.add("item", "Ruby"); project.save();
        Path asset = project.root().resolve("src/main/resources/assets/test_mod/models/item/ruby.json");
        Files.writeString(asset, "custom model");
        Path extra = project.root().resolve("src/main/resources/assets/test_mod/extra.txt");
        Files.writeString(extra, "keep this");
        Path lang = project.root().resolve("src/main/resources/assets/test_mod/lang/en_us.json");
        var json = JsonParser.parseString(Files.readString(lang)).getAsJsonObject();
        json.addProperty("other.test_mod.keep", "Keep me");
        Files.writeString(lang, json.toString());
        project.add("block", "Ruby Block"); project.save();
        assertEquals("custom model", Files.readString(asset));
        assertEquals("keep this", Files.readString(extra));
        assertEquals("Keep me", JsonParser.parseString(Files.readString(lang)).getAsJsonObject().get("other.test_mod.keep").getAsString());
    }

    @Test void refusesConflictsBeforeChangingProjectFiles() throws Exception {
        ModProject project = ModProject.create(parent, "Test Mod", "");
        Path code = project.root().resolve("src/main/java/com/modmaker/generated/m_test_mod/ModContent.java");
        Files.writeString(code, Files.readString(code) + "// custom code\n");
        byte[] before = Files.readAllBytes(code);
        project.add("item", "Ruby");
        assertThrows(IOException.class, project::save);
        assertArrayEquals(before, Files.readAllBytes(code));
        assertFalse(Files.exists(project.root().resolve("src/main/resources/assets/test_mod/items/ruby.json")));
        assertTrue(project.isDirty());
    }

    @Test void importsRecognizableOlderProjectAndKeepsCustomFiles() throws Exception {
        Path root = FabricProjectGenerator.create(parent, "Old Mod", "old_mod", "com.example.oldmod", "", List.of("ruby"), List.of("ruby_block"));
        Path model = root.resolve("src/main/resources/assets/old_mod/models/item/ruby.json");
        Files.writeString(model, "custom model");
        ModProject project = ModProject.open(root);
        assertTrue(project.isDirty());
        assertEquals(2, project.entries().size());
        project.rename(project.entries().get(0), "Shiny Ruby");
        project.save();
        assertEquals("custom model", Files.readString(model));
        assertEquals("Shiny Ruby", ModProject.open(root).entries().get(0).name());
    }

    @Test void refusesToSaveWhenInitializerWasRemoved() throws Exception {
        ModProject project = ModProject.create(parent, "Test Mod", "");
        Path main = project.root().resolve("src/main/java/com/modmaker/generated/m_test_mod/MainMod.java");
        Files.writeString(main, Files.readString(main).replace("ModContent.initialize();", ""));
        project.add("item", "Ruby");
        assertThrows(IOException.class, project::save);
        assertFalse(Files.exists(project.root().resolve("src/main/resources/assets/test_mod/items/ruby.json")));
    }

    @Test void refusesToOverwriteExistingNewAssetOrStaleProjectData() throws Exception {
        ModProject project = ModProject.create(parent, "Test Mod", "");
        ModProject stale = ModProject.open(project.root());
        Path collision = project.root().resolve("src/main/resources/assets/test_mod/items/ruby.json");
        Files.createDirectories(collision.getParent()); Files.writeString(collision, "keep me");
        project.add("item", "Ruby");
        assertThrows(IOException.class, project::save);
        assertEquals("keep me", Files.readString(collision));
        stale.add("block", "Other"); stale.save();
        assertThrows(IOException.class, project::save);
    }
}
