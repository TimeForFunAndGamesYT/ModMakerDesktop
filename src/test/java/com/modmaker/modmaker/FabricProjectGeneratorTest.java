package com.modmaker.modmaker;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class FabricProjectGeneratorTest {
    @TempDir Path parent;

    @Test void generatesItemAndBlock() throws Exception {
        Path root = FabricProjectGenerator.create(parent, "My Mod", "my_mod", "com.example.mymod", "Description", List.of("ruby"), List.of("ruby_block"));
        Path assets = root.resolve("src/main/resources/assets/my_mod");
        String code = Files.readString(root.resolve("src/main/java/com/example/mymod/ModContent.java"));
        assertTrue(code.contains("registerItem(\"ruby\")"));
        assertTrue(code.contains("registerBlock(\"ruby_block\")"));
        assertTrue(Files.readString(assets.resolve("lang/en_us.json")).contains("Ruby Block"));
        for (String file : List.of("items/ruby.json", "items/ruby_block.json", "models/item/ruby.json", "models/block/ruby_block.json", "blockstates/ruby_block.json")) {
            assertTrue(Files.isRegularFile(assets.resolve(file)), file);
        }
        assertTrue(Files.isRegularFile(root.resolve("src/main/resources/data/my_mod/loot_table/blocks/ruby_block.json")));
        assertTrue(Files.readString(root.resolve("src/main/java/com/example/mymod/MainMod.java")).contains("ModContent.initialize()"));
    }

    @Test void rejectsDuplicatesAndInvalidIdsBeforeCreatingFiles() {
        assertThrows(IOException.class, () -> FabricProjectGenerator.create(parent, "Mod", "my_mod", "com.example.mod", "", List.of("same"), List.of("same")));
        assertThrows(IOException.class, () -> FabricProjectGenerator.create(parent, "Mod", "my_mod", "com.example.mod", "", List.of("../bad"), List.of()));
        assertFalse(Files.exists(parent.resolve("my_mod")));
    }

    @Test void doesNotOverwriteAnExistingProject() throws Exception {
        Path existing = Files.createDirectory(parent.resolve("my_mod"));
        Path marker = Files.writeString(existing.resolve("keep.txt"), "keep");
        assertThrows(IOException.class, () -> FabricProjectGenerator.create(parent, "Mod", "my_mod", "com.example.mod", "", List.of(), List.of()));
        assertEquals("keep", Files.readString(marker));
    }

    @Test void rejectsJavaKeywordsInPackages() {
        assertThrows(IOException.class, () -> FabricProjectGenerator.create(parent, "Mod", "my_mod", "com.example.class", "", List.of(), List.of()));
        assertFalse(Files.exists(parent.resolve("my_mod")));
    }
}
