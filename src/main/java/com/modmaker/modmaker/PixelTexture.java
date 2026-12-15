package com.modmaker.modmaker;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Arrays;
import javax.imageio.ImageIO;

/** In-memory, lossless ARGB pixel editor; changes are grouped by gesture for undo. */
final class PixelTexture {
    private int size;
    private int[] pixels;
    private final ArrayDeque<Snapshot> undo = new ArrayDeque<>();
    private record Snapshot(int size, int[] pixels) {}
    PixelTexture(byte[] png) throws IOException {
        if (png == null) { size = 16; pixels = new int[256]; }
        else load(png, false);
    }
    int size() { return size; }
    int get(int x, int y) { return pixels[y * size + x]; }
    boolean canUndo() { return !undo.isEmpty(); }
    void checkpoint() {
        undo.addLast(new Snapshot(size, pixels.clone()));
        while (undo.size() > 16) undo.removeFirst();
    }
    void undo() {
        if (!undo.isEmpty()) { Snapshot s = undo.removeLast(); size = s.size; pixels = s.pixels; }
    }
    void loadFile(Path path) throws IOException {
        if (!Files.isRegularFile(path) || Files.size(path) > 8L * 1024 * 1024)
            throw new IOException("Choose a PNG file no larger than 8 MB.");
        load(Files.readAllBytes(path), true);
    }
    private void load(byte[] png, boolean remember) throws IOException {
        ModProject.validatePng(png);
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        int n = image.getWidth();
        int[] loaded = image.getRGB(0, 0, n, n, null, 0, n);
        if (remember) checkpoint();
        size = n; pixels = loaded;
    }
    void set(int x, int y, int argb) { pixels[y * size + x] = argb; }
    void line(int x0, int y0, int x1, int y1, int argb) {
        int dx = Math.abs(x1 - x0), sx = x0 < x1 ? 1 : -1;
        int dy = -Math.abs(y1 - y0), sy = y0 < y1 ? 1 : -1, error = dx + dy;
        while (true) {
            set(x0, y0, argb);
            if (x0 == x1 && y0 == y1) break;
            int twice = 2 * error;
            if (twice >= dy) { error += dy; x0 += sx; }
            if (twice <= dx) { error += dx; y0 += sy; }
        }
    }
    void fill(int x, int y, int argb) {
        int target = get(x, y);
        if (target == argb) return;
        int[] queue = new int[pixels.length];
        int head = 0, tail = 0, start = y * size + x;
        queue[tail++] = start; pixels[start] = argb;
        while (head < tail) {
            int p = queue[head++], px = p % size, py = p / size;
            if (px > 0 && pixels[p-1] == target) { pixels[p-1] = argb; queue[tail++] = p-1; }
            if (px+1 < size && pixels[p+1] == target) { pixels[p+1] = argb; queue[tail++] = p+1; }
            if (py > 0 && pixels[p-size] == target) { pixels[p-size] = argb; queue[tail++] = p-size; }
            if (py+1 < size && pixels[p+size] == target) { pixels[p+size] = argb; queue[tail++] = p+size; }
        }
    }
    byte[] png() throws IOException {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, size, size, pixels, 0, size);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (!ImageIO.write(image, "png", out)) throw new IOException("Could not encode the texture as PNG.");
        return out.toByteArray();
    }
}
