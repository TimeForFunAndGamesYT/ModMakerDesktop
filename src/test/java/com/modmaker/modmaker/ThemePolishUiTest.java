package com.modmaker.modmaker;

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.SnapshotParameters;
import javafx.scene.control.Button;
import javafx.scene.control.ListView;
import javafx.scene.control.TabPane;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ThemePolishUiTest {
    @TempDir Path temp;
    @Test void themesKeepWorkspaceAndControlsReadable() throws Exception {
        assumeTrue(System.getenv("MODMAKER_UI_SMOKE") != null);
        System.setProperty("modmaker.recent.file", temp.resolve("recent.json").toString());
        System.setProperty("modmaker.settings.file", temp.resolve("settings.json").toString());
        ModProject project = ModProject.create(temp, "Theme test", "");
        var item = project.add("item", "Example item");
        project.add("block", "Example block"); project.add("gui", "Example screen");
        CountDownLatch start = new CountDownLatch(1), done = new CountDownLatch(1);
        AtomicReference<Throwable> error = new AtomicReference<>();
        Platform.startup(start::countDown); assertTrue(start.await(10, TimeUnit.SECONDS));
        Platform.runLater(() -> {
            Stage stage = new Stage();
            try {
                ModMakerApplication app = new ModMakerApplication(); app.start(stage);
                Field projectField = ModMakerApplication.class.getDeclaredField("project"); projectField.setAccessible(true); projectField.set(app, project);
                Method show = ModMakerApplication.class.getDeclaredMethod("showEditor", String.class); show.setAccessible(true); show.invoke(app, "Ready");
                Method settings = ModMakerApplication.class.getDeclaredMethod("setPreferences", AppSettings.Values.class); settings.setAccessible(true);
                for (String theme : new String[]{"dark", "light"}) {
                    settings.invoke(app, new AppSettings.Values(theme, "grid"));
                    stage.getScene().getRoot().applyCss(); stage.getScene().getRoot().layout();
                    assertTrue(stage.getScene().getRoot().getStyleClass().contains("theme-" + theme));
                    Region surface = (Region) stage.getScene().getRoot().lookup(".entry-grid-scroll");
                    Color bg = (Color) surface.getBackground().getFills().get(0).getFill();
                    assertTrue(theme.equals("dark") ? bg.getBrightness() < .3 : bg.getBrightness() > .8, "Grid background follows theme: " + bg);
                    Button add = (Button) stage.getScene().getRoot().lookup("#creation-toggle");
                    assertEquals("+", add.getText());
                    add.fire(); stage.getScene().getRoot().applyCss(); stage.getScene().getRoot().layout();
                    assertTrue(stage.getScene().getRoot().lookup("#creation-sidebar").isVisible());
                    snapshot(stage, theme + "-overview.png");
                    add.fire();
                }
                Field listField = ModMakerApplication.class.getDeclaredField("entryList"); listField.setAccessible(true);
                @SuppressWarnings("unchecked") ListView<ModProject.Entry> list = (ListView<ModProject.Entry>)listField.get(app);
                Method edit = ModMakerApplication.class.getDeclaredMethod("editEntry", String.class, ModProject.Entry.class, ListView.class); edit.setAccessible(true);
                edit.invoke(app, "item", item, list);
                stage.getScene().getRoot().applyCss(); stage.getScene().getRoot().layout();
                TabPane tabs = (TabPane)stage.getScene().getRoot().lookup(".editor-tabs");
                assertNotNull(tabs); tabs.getSelectionModel().select(tabs.getTabs().stream().filter(t -> t.getText().startsWith("Paint")).findFirst().orElseThrow());
                stage.getScene().getRoot().applyCss(); stage.getScene().getRoot().layout();
                assertNotNull(stage.getScene().getRoot().lookup(".painter-toolbar"));
                snapshot(stage, "light-painter.png");
                settings.invoke(app, new AppSettings.Values("dark", "list"));
                stage.getScene().getRoot().applyCss(); stage.getScene().getRoot().layout();
                snapshot(stage, "dark-painter.png");
                assertEquals("dark", new AppSettings().read().theme());
            } catch (Throwable ex) { error.set(ex); } finally { stage.close(); done.countDown(); }
        });
        assertTrue(done.await(30, TimeUnit.SECONDS));
        if (error.get() != null) throw new AssertionError(error.get());
    }
    private static void snapshot(Stage stage, String name) throws Exception {
        String folder = System.getenv("MODMAKER_UI_SCREENSHOTS"); if (folder == null) return;
        Node root = stage.getScene().getRoot(); WritableImage fx = root.snapshot(new SnapshotParameters(), null);
        BufferedImage image = new BufferedImage((int)fx.getWidth(), (int)fx.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) image.setRGB(x, y, fx.getPixelReader().getArgb(x, y));
        ImageIO.write(image, "png", Path.of(folder, name).toFile());
    }
}
