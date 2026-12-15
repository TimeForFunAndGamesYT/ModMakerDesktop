package com.modmaker.modmaker;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import static org.junit.jupiter.api.Assertions.*;

class PixelTextureTest {
    @TempDir Path parent;
    @Test void paintFillEraseUndoAndImport() throws Exception {
        PixelTexture t = new PixelTexture(null);
        assertEquals(16, t.size()); assertEquals(0, t.get(0, 0));
        t.checkpoint(); t.line(0, 0, 15, 15, 0xffff0000);
        assertEquals(0xffff0000, t.get(7, 7));
        t.checkpoint(); t.fill(0, 15, 0xff00ff00);
        assertEquals(0xff00ff00, t.get(0, 15)); assertEquals(0, t.get(15, 0));
        t.checkpoint(); t.set(7, 7, 0); assertEquals(0, t.get(7, 7));
        t.undo(); assertEquals(0xffff0000, t.get(7, 7));
        t.undo(); assertEquals(0, t.get(0, 15));
        BufferedImage image = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(2, 3, 0x8088ccff);
        Path png = parent.resolve("drop.png"); ImageIO.write(image, "png", png.toFile());
        t.loadFile(png); assertEquals(32, t.size()); assertEquals(0x8088ccff, t.get(2, 3));
        t.checkpoint(); t.set(3, 3, 0xff123456);
        BufferedImage result = ImageIO.read(new ByteArrayInputStream(t.png()));
        assertEquals(0x8088ccff, result.getRGB(2, 3)); assertEquals(0xff123456, result.getRGB(3, 3));
        t.undo(); t.undo(); assertEquals(16, t.size()); assertEquals(0xffff0000, t.get(7, 7));
        Path bad = Files.writeString(parent.resolve("bad.png"), "not png");
        assertThrows(IOException.class, () -> t.loadFile(bad));
        assertEquals(16, t.size()); assertEquals(0xffff0000, t.get(7, 7));
    }
    @Test void editedAndDroppedImagesSaveAndReopen() throws Exception {
        ModProject p = ModProject.create(parent, "Paint Test", "");
        var painted = p.add("item", "Painted Ruby");
        var dropped = p.add("item", "Imported Ruby");
        PixelTexture blank = new PixelTexture(null);
        blank.checkpoint(); blank.fill(0, 0, 0xffaabbcc);
        blank.checkpoint(); blank.line(1, 1, 8, 8, 0xff123456);
        byte[] paintedBytes = blank.png(); p.setTexture(painted, paintedBytes);
        BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(5, 6, 0xff42aacc);
        Path file = parent.resolve("dropped.png"); ImageIO.write(image, "png", file.toFile());
        PixelTexture imported = new PixelTexture(null); imported.loadFile(file);
        imported.checkpoint(); imported.set(1, 1, 0xffefab32);
        byte[] importedBytes = imported.png(); p.saveTexture(dropped, importedBytes);
        p = ModProject.open(p.root());
        assertArrayEquals(paintedBytes, p.textureBytes(p.entries().get(0)));
        assertArrayEquals(importedBytes, p.textureBytes(p.entries().get(1)));
        PixelTexture reopened = new PixelTexture(p.textureBytes(p.entries().get(1)));
        assertEquals(0xff42aacc, reopened.get(5, 6)); assertEquals(0xffefab32, reopened.get(1, 1));
    }
    @Test void failedSaveDoesNotReplacePreviousPendingTexture() throws Exception {
        ModProject p = ModProject.create(parent, "Conflict Paint", "");
        var item = p.add("item", "Ruby"); p.save();
        PixelTexture original = new PixelTexture(null); original.set(0, 0, 0xff010203);
        p.setTexture(item, original.png());
        Path model = p.root().resolve("src/main/resources/assets/conflict_paint/models/item/ruby.json");
        Files.writeString(model, "custom model");
        PixelTexture next = new PixelTexture(null); next.set(0, 0, 0xff112233);
        assertThrows(IOException.class, () -> p.saveTexture(item, next.png()));
        assertArrayEquals(original.png(), p.textureBytes(item));
        assertEquals("custom model", Files.readString(model));
    }
}
