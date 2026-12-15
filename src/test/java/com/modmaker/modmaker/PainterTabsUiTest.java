package com.modmaker.modmaker;

import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.event.Event;
import javafx.scene.Node;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.*;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.*;

class PainterTabsUiTest {
    @TempDir Path temp;
    @Test void painterTabsPaintImportSaveAndProtectChanges() throws Exception {
        assumeTrue(System.getenv("MODMAKER_PAINTER_UI") != null);
        System.setProperty("modmaker.recent.file", temp.resolve("recent.json").toString());
        ModProject project = ModProject.create(temp, "Tab Test", "");
        var ruby = project.add("item", "Ruby");
        var block = project.add("block", "Stone Ruby");
        project.save();
        BufferedImage image = new BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, 0xff123456);
        Path png = temp.resolve("source.png");
        ImageIO.write(image, "png", png.toFile());
        CountDownLatch started = new CountDownLatch(1), done = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Platform.startup(started::countDown); assertTrue(started.await(10, TimeUnit.SECONDS));
        Platform.runLater(() -> {
            Stage stage = new Stage();
            try {
                ModMakerApplication app = new ModMakerApplication(); app.start(stage);
                field(app, "project", project); call(app, "showEditor", new Class<?>[]{String.class}, "Ready");
                TabPane tabs = (TabPane) field(app, "workspaceTabs");
                assertEquals("Tab Test", tabs.getTabs().get(0).getText());
                assertFalse(tabs.getTabs().get(0).isClosable());
                BorderPane overview = (BorderPane) tabs.getTabs().get(0).getContent();
                VBox page = (VBox) overview.getCenter();
                ListView<?> list = (ListView<?>) page.getChildren().stream().filter(n -> n instanceof ListView).findFirst().orElseThrow();
                list.getSelectionModel().select(0);
                Button paint = (Button) page.lookupAll(".button").stream().filter(n -> n instanceof Button b && b.getText().equals("Paint texture")).findFirst().orElseThrow();
                assertFalse(paint.isDisabled()); paint.fire();
                assertEquals(2, tabs.getTabs().size());
                Tab rubyTab = tabs.getSelectionModel().getSelectedItem();
                assertTrue(rubyTab.getText().contains("Ruby"));
                Canvas canvas = (Canvas) rubyTab.getContent().lookup(".canvas");
                if (canvas == null) canvas = (Canvas) ((VBox)((ScrollPane)rubyTab.getContent()).getContent()).getChildren().stream().filter(n -> n instanceof Canvas).findFirst().orElseThrow();
                Event.fireEvent(canvas, new MouseEvent(MouseEvent.MOUSE_PRESSED, 10, 10, 10, 10, MouseButton.PRIMARY, 1, false, false, false, false, true, false, false, false, false, true, null));
                assertTrue(rubyTab.getText().endsWith("*"));
                tabs.getSelectionModel().select(0); paint.fire();
                assertEquals(2, tabs.getTabs().size()); assertSame(rubyTab, tabs.getSelectionModel().getSelectedItem());
                tabs.getSelectionModel().select(0); list.getSelectionModel().select(1); paint.fire();
                assertEquals(3, tabs.getTabs().size());
                Tab blockTab = tabs.getSelectionModel().getSelectedItem();
                Object painters = field(app, "painters");
                Object painterRecord = ((java.util.Map<?, ?>)painters).get(block.id());
                Method editorMethod = painterRecord.getClass().getDeclaredMethod("editor"); editorMethod.setAccessible(true);
                Object blockEditor = editorMethod.invoke(painterRecord);
                assertEquals(true, call(blockEditor, "load", new Class<?>[]{java.io.File.class}, png.toFile()));
                assertTrue(blockTab.getText().endsWith("*"));
                var renamed = project.rename(ruby, "Red Gem");
                call(app, "updatePainterTitle", new Class<?>[]{String.class}, ruby.id());
                assertTrue(rubyTab.getText().startsWith("Red Gem"));
                assertEquals(true, call(app, "saveProject", new Class<?>[]{}));
                assertFalse(rubyTab.getText().endsWith("*")); assertFalse(blockTab.getText().endsWith("*"));
                ModProject reopened = ModProject.open(project.root());
                var savedRuby = reopened.entries().stream().filter(e -> e.id().equals(renamed.id())).findFirst().orElseThrow();
                BufferedImage rubyImage = ImageIO.read(new java.io.ByteArrayInputStream(reopened.textureBytes(savedRuby)));
                assertEquals(0xffe64555, rubyImage.getRGB(0, 0));
                BufferedImage blockImage = ImageIO.read(new java.io.ByteArrayInputStream(reopened.textureBytes(block)));
                assertEquals(4, blockImage.getWidth()); assertEquals(0xff123456, blockImage.getRGB(0, 0));
                // A dirty close request may be cancelled without losing the painter.
                Event.fireEvent(canvas, new MouseEvent(MouseEvent.MOUSE_PRESSED, 40, 40, 40, 40, MouseButton.PRIMARY, 1, false, false, false, false, true, false, false, false, false, true, null));
                PauseTransition pause = new PauseTransition(Duration.millis(250));
                pause.setOnFinished(e -> {
                    for (Window w : Window.getWindows()) if (w.isShowing() && w.getScene() != null) {
                        Node node = w.getScene().getRoot().lookup(".dialog-pane");
                        if (node instanceof DialogPane pane) { ((Button)pane.lookupButton(ButtonType.CANCEL)).fire(); break; }
                    }
                });
                pause.play();
                assertEquals(false, call(app, "confirmPainterClose", new Class<?>[]{String.class}, ruby.id()));
                assertTrue(rubyTab.getText().endsWith("*")); assertEquals(3, tabs.getTabs().size());
                // Home must preserve every tab and its unsaved canvas; history is local to this test.
                Button logo = (Button) ((VBox)((ScrollPane)rubyTab.getContent()).getContent()).getChildren().get(0); logo.fire();
                assertEquals("Tab Test", new RecentProjects().read().get(0).name());
                assertTrue(rubyTab.getText().endsWith("*"));
                BorderPane appRoot = (BorderPane)field(app, "root");
                VBox home = (VBox)appRoot.getCenter();
                ScrollPane recentScroll = (ScrollPane)home.getChildren().get(home.getChildren().size()-1);
                Button recent = (Button)((VBox)recentScroll.getContent()).getChildren().get(1);
                recent.fire(); assertSame(tabs, appRoot.getCenter()); assertTrue(rubyTab.getText().endsWith("*"));
                ModProject other = ModProject.create(temp, "Other Mod", "");
                new RecentProjects().remember(other.name(), other.root());
                tabs.getSelectionModel().select(0); ((Button)((VBox)overview.getLeft()).getChildren().get(0)).fire();
                home = (VBox)appRoot.getCenter(); recentScroll = (ScrollPane)home.getChildren().get(home.getChildren().size()-1);
                Button otherRecent = (Button)((VBox)recentScroll.getContent()).getChildren().get(1);
                PauseTransition cancelSwitch = new PauseTransition(Duration.millis(250));
                cancelSwitch.setOnFinished(e -> respondToDialog(ButtonType.CANCEL)); cancelSwitch.play(); otherRecent.fire();
                assertSame(project, field(app, "project")); assertTrue(rubyTab.getText().endsWith("*"));
                call(app, "returnToWorkspace", new Class<?>[]{});
                @SuppressWarnings("unchecked") ListView<ModProject.Entry> entries = (ListView<ModProject.Entry>) list;
                entries.getItems().setAll(project.entries()); entries.getSelectionModel().select(0); tabs.getSelectionModel().select(0);
                appRoot.applyCss(); appRoot.layout();
                ListCell<?> rubyCell = entries.lookupAll(".list-cell").stream().filter(n -> n instanceof ListCell<?> c && c.getItem() instanceof ModProject.Entry e && e.id().equals(ruby.id())).map(n -> (ListCell<?>)n).findFirst().orElseThrow();
                javafx.scene.layout.HBox row = (javafx.scene.layout.HBox)rubyCell.getGraphic();
                javafx.scene.image.ImageView thumbnail = (javafx.scene.image.ImageView)row.getChildren().get(2);
                assertEquals(0xffe64555, thumbnail.getImage().getPixelReader().getArgb(0, 0));
                Button preview = (Button) page.lookupAll(".button").stream().filter(n -> n instanceof Button b && b.getText().equals("Preview / texture")).findFirst().orElseThrow();
                preview.fire(); Tab previewTab = tabs.getSelectionModel().getSelectedItem(); assertTrue(previewTab.getText().endsWith("Preview"));
                tabs.getSelectionModel().select(0);
                Button edit = (Button) page.lookupAll(".button").stream().filter(n -> n instanceof Button b && b.getText().equals("Edit selected")).findFirst().orElseThrow();
                edit.fire(); Tab editTab = tabs.getSelectionModel().getSelectedItem(); assertTrue(editTab.getText().endsWith("Edit"));
                DialogPane editPane = (DialogPane) ((ScrollPane)editTab.getContent()).getContent();
                TabPane inner = (TabPane) editPane.getContent(); assertEquals("Name", inner.getTabs().get(0).getText());
                assertEquals("Interactions", inner.getTabs().get(2).getText());
                TextField name = (TextField) ((VBox)inner.getTabs().get(0).getContent()).getChildren().get(1);
                appRoot.applyCss(); appRoot.layout();
                name.setText("Final Gem");
                Event.fireEvent(name, new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED, "", "", javafx.scene.input.KeyCode.A, false, false, false, false));
                assertTrue(editTab.getText().endsWith("*"));
                ((Button)editPane.getGraphic()).fire();
                VBox currentHome = (VBox)appRoot.getCenter();
                ScrollPane currentRecentScroll = (ScrollPane)currentHome.getChildren().get(currentHome.getChildren().size()-1);
                Button resumeRecent = (Button)((VBox)currentRecentScroll.getContent()).getChildren().stream().filter(n -> n instanceof Button b && b.getText().startsWith("Tab Test\n")).findFirst().orElseThrow();
                resumeRecent.fire(); assertSame(editTab, tabs.getSelectionModel().getSelectedItem()); assertEquals("Final Gem", name.getText());
                ButtonType apply = editPane.getButtonTypes().stream().filter(b -> b.getButtonData() == ButtonBar.ButtonData.OK_DONE).findFirst().orElseThrow();
                ((Button)editPane.lookupButton(apply)).fire();
                assertTrue(project.entries().stream().anyMatch(e -> e.name().equals("Final Gem")));
                assertFalse(tabs.getTabs().contains(editTab)); assertTrue(previewTab.getText().startsWith("Final Gem"));
                tabs.getSelectionModel().select(0);
                Button delete = (Button) page.lookupAll(".button").stream().filter(n -> n instanceof Button b && b.getText().equals("Delete selected…")).findFirst().orElseThrow();
                PauseTransition cancelDelete = new PauseTransition(Duration.millis(250));
                cancelDelete.setOnFinished(e -> respondToDialog(ButtonType.CANCEL)); cancelDelete.play(); delete.fire();
                assertTrue(project.entries().stream().anyMatch(e -> e.id().equals(ruby.id())));
                PauseTransition acceptDelete = new PauseTransition(Duration.millis(250));
                acceptDelete.setOnFinished(e -> {
                    for (Window w : Window.getWindows()) if (w.isShowing() && w.getScene() != null) {
                        Node n = w.getScene().getRoot().lookup(".dialog-pane");
                        if (n instanceof DialogPane d) {
                            assertTrue(d.getContentText().contains("unsaved painting"));
                            ButtonType b = d.getButtonTypes().stream().filter(t -> t.getText().equals("Delete entry")).findFirst().orElseThrow();
                            ((Button)d.lookupButton(b)).fire(); break;
                        }
                    }
                }); acceptDelete.play(); delete.fire();
                assertFalse(project.entries().stream().anyMatch(e -> e.id().equals(ruby.id())));
                assertFalse(tabs.getTabs().contains(rubyTab)); assertFalse(tabs.getTabs().contains(previewTab));
            } catch (Throwable ex) { ex.printStackTrace(); failure.set(ex); }
            finally { stage.hide(); done.countDown(); }
        });
        assertTrue(done.await(45, TimeUnit.SECONDS), "UI test timed out");
        if (failure.get() != null) throw new AssertionError(failure.get());
        Platform.exit();
    }
    private static void respondToDialog(ButtonType type) {
        for (Window w : Window.getWindows()) if (w.isShowing() && w.getScene() != null) {
            Node n = w.getScene().getRoot().lookup(".dialog-pane");
            if (n instanceof DialogPane d && d.lookupButton(type) instanceof Button b) { b.fire(); return; }
        }
    }
    private static Object field(Object target, String name) throws Exception {
        Field f = target.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(target);
    }
    private static void field(Object target, String name, Object value) throws Exception {
        Field f = target.getClass().getDeclaredField(name); f.setAccessible(true); f.set(target, value);
    }
    private static Object call(Object target, String name, Class<?>[] types, Object... args) throws Exception {
        Method m = target.getClass().getDeclaredMethod(name, types); m.setAccessible(true); return m.invoke(target, args);
    }
}
