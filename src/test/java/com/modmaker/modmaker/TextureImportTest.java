package com.modmaker.modmaker;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class TextureImportTest {
    @TempDir Path parent;

    private Path png(String name, int width, int height, int color) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) image.setRGB(x, y, color ^ ((x & 1) << 16));
        Path path = parent.resolve(name);
        assertTrue(ImageIO.write(image, "png", path.toFile()));
        return path;
    }

    @Test void texturesPersistAcrossSaveReopenRenameAndReplacement() throws Exception {
        Path itemPng = png("item.png", 16, 16, 0xff33aacc);
        Path blockPng = png("block.png", 32, 32, 0xffaa3377);
        byte[] itemBytes = Files.readAllBytes(itemPng), blockBytes = Files.readAllBytes(blockPng);
        ModProject p = ModProject.create(parent, "Texture Test", "");
        var item = p.add("item", "Ruby"); var block = p.add("block", "Ruby Block");
        p.setTexture(item, itemPng); p.setTexture(block, blockPng);
        assertTrue(p.isDirty());
        assertArrayEquals(itemBytes, p.textureBytes(item));
        p.save();
        assertArrayEquals(itemBytes, Files.readAllBytes(itemPng));
        assertFalse(p.isDirty());
        p = ModProject.open(p.root()); item = p.entries().get(0); block = p.entries().get(1);
        assertArrayEquals(itemBytes, p.textureBytes(item)); assertArrayEquals(blockBytes, p.textureBytes(block));
        Path assets = p.root().resolve("src/main/resources/assets/texture_test");
        assertArrayEquals(itemBytes, Files.readAllBytes(assets.resolve("textures/item/ruby.png")));
        assertArrayEquals(blockBytes, Files.readAllBytes(assets.resolve("textures/block/ruby_block.png")));
        var itemModel = JsonParser.parseString(Files.readString(assets.resolve("models/item/ruby.json"))).getAsJsonObject();
        var blockModel = JsonParser.parseString(Files.readString(assets.resolve("models/block/ruby_block.json"))).getAsJsonObject();
        assertEquals("texture_test:item/ruby", itemModel.getAsJsonObject("textures").get("layer0").getAsString());
        assertEquals("texture_test:block/ruby_block", blockModel.getAsJsonObject("textures").get("all").getAsString());
        item = p.rename(item, "Shiny Ruby");
        Path replacement = png("replacement.png", 16, 16, 0xffffcc00);
        p.setTexture(item, replacement); p.save();
        p = ModProject.open(p.root());
        assertEquals("ruby", p.entries().get(0).id());
        assertArrayEquals(Files.readAllBytes(replacement), p.textureBytes(p.entries().get(0)));
        assertArrayEquals(blockBytes, p.textureBytes(p.entries().get(1)));
    }

    @Test void rejectsInvalidNonSquareAndOversizeImagesWithoutChangingProject() throws Exception {
        ModProject p = ModProject.create(parent, "Bad Images", "");
        var item = p.add("item", "Ruby"); p.save();
        Path notPng = Files.writeString(parent.resolve("fake.png"), "not a PNG");
        Path rectangle = png("rectangle.png", 16, 32, 0xffee0000);
        Path tooLarge = png("large.png", 1025, 1025, 0xffee0000);
        assertThrows(IOException.class, () -> p.setTexture(item, notPng));
        assertThrows(IOException.class, () -> p.setTexture(item, rectangle));
        assertThrows(IOException.class, () -> p.setTexture(item, tooLarge));
        assertFalse(p.isDirty());
        assertNull(p.textureBytes(item));
    }

    @Test void doesNotOverwriteExternalModel() throws Exception {
        ModProject p = ModProject.create(parent, "Conflict", "");
        var item = p.add("item", "Ruby"); p.save();
        Path png = png("image.png", 16, 16, 0xff00ff00);
        Path model = p.root().resolve("src/main/resources/assets/conflict/models/item/ruby.json");
        Files.writeString(model, "custom model");
        p.setTexture(item, png);
        assertThrows(IOException.class, p::save);
        assertEquals("custom model", Files.readString(model));
        assertFalse(Files.exists(p.root().resolve("src/main/resources/assets/conflict/textures/item/ruby.png")));
    }

    @Test void refusesToOverwriteAnUntrackedTexture() throws Exception {
        ModProject p = ModProject.create(parent, "Untracked", "");
        var item = p.add("item", "Ruby"); p.save();
        Path target = p.root().resolve("src/main/resources/assets/untracked/textures/item/ruby.png");
        Files.createDirectories(target.getParent());
        Files.writeString(target, "existing texture data");
        p.setTexture(item, png("incoming.png", 16, 16, 0xffaa33ee));
        assertThrows(IOException.class, p::save);
        assertEquals("existing texture data", Files.readString(target));
        assertTrue(Files.readString(p.root().resolve("src/main/resources/assets/untracked/models/item/ruby.json")).contains("minecraft:item/diamond"));
    }

    @Test void refusesToOverwriteExternallyChangedSavedTexture() throws Exception {
        ModProject p = ModProject.create(parent, "Changed Texture", "");
        var item = p.add("item", "Ruby");
        Path first = png("first.png", 16, 16, 0xff00ff00), second = png("second.png", 16, 16, 0xffff0000);
        p.setTexture(item, first); p.save();
        Path target = p.root().resolve("src/main/resources/assets/changed_texture/textures/item/ruby.png");
        Files.copy(second, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        p.setTexture(item, first);
        assertThrows(IOException.class, p::save);
        assertArrayEquals(Files.readAllBytes(second), Files.readAllBytes(target));
    }

    @Test void supportsOlderMetadataWithoutTextureField() throws Exception {
        ModProject p = ModProject.create(parent, "Old Metadata", "");
        var item = p.add("item", "Ruby"); p.save();
        Path metadata = p.root().resolve(".modmaker/project.json");
        var json = JsonParser.parseString(Files.readString(metadata)).getAsJsonObject();
        json.remove("textureHashes"); Files.writeString(metadata, json.toString());
        p = ModProject.open(p.root()); item = p.entries().get(0);
        assertNull(p.textureBytes(item));
        p.setTexture(item, png("old-project.png", 16, 16, 0xffaa44dd));
        p.save();
        assertNotNull(ModProject.open(p.root()).textureBytes(item));
    }
}
