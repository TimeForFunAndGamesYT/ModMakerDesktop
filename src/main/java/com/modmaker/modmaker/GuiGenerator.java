package com.modmaker.modmaker;

import com.google.gson.Gson;
import java.util.List;
import java.util.Map;

/** Generates client-only informational screens, opened by a server-authoritative interaction. */
final class GuiGenerator {
    private static final Gson JSON = new Gson();
    static String render(String pkg, List<ModProject.Entry> entries, Map<String, ModProject.GuiConfig> guis) {
        StringBuilder cases = new StringBuilder();
        for (var entry : entries) if (entry.type().equals("gui")) {
            var config = guis.getOrDefault(entry.id(), new ModProject.GuiConfig("", "Close"));
            cases.append("            case ").append(JSON.toJson(entry.id())).append(" -> new ModScreen(")
                .append(JSON.toJson(entry.name())).append(", ").append(JSON.toJson(config.body())).append(", ")
                .append(JSON.toJson(config.closeLabel())).append(");\n");
        }
        return SOURCE.replace("@PACKAGE@", pkg).replace("@CASES@", cases);
    }
    private static final String SOURCE = """
package @PACKAGE@;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import java.util.List;

public final class GuiScreens {
    private GuiScreens() {}
    public static void open(String id) {
        Screen screen = switch (id) {
@CASES@            default -> null;
        };
        if (screen != null) Minecraft.getInstance().setScreenAndShow(screen);
    }
    private static final class ModScreen extends Screen {
        private final String body, closeLabel;
        private List<FormattedCharSequence> lines = List.of();
        private int offset, top, lineCount;
        ModScreen(String title, String body, String closeLabel) {
            super(Component.literal(title)); this.body = body; this.closeLabel = closeLabel;
        }
        @Override protected void init() {
            int panelWidth = Math.max(80, Math.min(260, width - 24));
            top = Math.max(36, height / 2 - 75);
            int buttonY = Math.max(top + 22, Math.min(height - 26, height / 2 + 78));
            lineCount = Math.max(1, (buttonY - top - 10) / font.lineHeight);
            lines = font.split(Component.literal(body), Math.max(40, panelWidth - 24));
            offset = Math.max(0, Math.min(offset, Math.max(0, lines.size() - lineCount)));
            addRenderableWidget(Button.builder(Component.literal(closeLabel), b -> onClose())
                    .bounds(width / 2 - 70, buttonY, 140, 20).build());
        }
        @Override public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
            int panelWidth = Math.max(80, Math.min(260, width - 24));
            int x = (width - panelWidth) / 2;
            graphics.fill(x, Math.max(5, top - 30), x + panelWidth, Math.min(height - 3, top + lineCount * font.lineHeight + 35), 0xe0222833);
            graphics.centeredText(font, title, width / 2, Math.max(12, top - 20), 0xffffffff);
            for (int i = 0; i < lineCount && i + offset < lines.size(); i++) graphics.text(font, lines.get(i + offset), x + 12, top + i * font.lineHeight, 0xffffffff);
            if (lines.size() > lineCount) graphics.centeredText(font, "Scroll for more", width / 2, top + lineCount * font.lineHeight, 0xffb9c3d2);
            super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        }
        @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
            if (lines.size() <= lineCount || vertical == 0) return false;
            offset = Math.max(0, Math.min(lines.size() - lineCount, offset + (vertical < 0 ? 1 : -1)));
            return true;
        }
        @Override public boolean isPauseScreen() { return false; }
    }
}
""";
}
