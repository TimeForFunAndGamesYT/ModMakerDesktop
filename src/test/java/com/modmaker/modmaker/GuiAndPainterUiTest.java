package com.modmaker.modmaker;

import javafx.application.Platform;
import javafx.event.Event;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.*;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.lang.reflect.*;
import java.nio.file.Path;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.*;

class GuiAndPainterUiTest {
    @TempDir Path temp;
    @SuppressWarnings("unchecked") @Test void editorPickerAndPainterDragAreUsable() throws Exception {
        assumeTrue(System.getenv("MODMAKER_UI_SMOKE") != null);
        System.setProperty("modmaker.recent.file", temp.resolve("recent.json").toString());
        System.setProperty("modmaker.settings.file", temp.resolve("settings.json").toString());
        ModProject project = ModProject.create(temp, "Gui UI", "");
        var item = project.add("item", "Wand"); var block = project.add("block", "Panel"); var gui = project.add("gui", "Help Screen"); var otherGui = project.add("gui", "Second Screen");
        CountDownLatch start = new CountDownLatch(1), done = new CountDownLatch(1); AtomicReference<Throwable> error = new AtomicReference<>();
        Platform.startup(start::countDown); assertTrue(start.await(10, TimeUnit.SECONDS));
        Platform.runLater(() -> {
            Stage stage = new Stage();
            try {
                ModMakerApplication app = new ModMakerApplication(); app.start(stage);
                Field pf = ModMakerApplication.class.getDeclaredField("project"); pf.setAccessible(true); pf.set(app, project);
                Method show = ModMakerApplication.class.getDeclaredMethod("showEditor", String.class); show.setAccessible(true); show.invoke(app, "Ready");
                Field lf = ModMakerApplication.class.getDeclaredField("entryList"); lf.setAccessible(true); ListView<ModProject.Entry> list = (ListView<ModProject.Entry>)lf.get(app);
                Field wf = ModMakerApplication.class.getDeclaredField("workspaceTabs"); wf.setAccessible(true); TabPane workspace = (TabPane)wf.get(app);
                stage.getScene().getRoot().applyCss(); stage.getScene().getRoot().layout();
                Button add = (Button)stage.getScene().getRoot().lookup("#creation-toggle");
                assertEquals("+", add.getText());
                VBox sidebar = (VBox)stage.getScene().getRoot().lookup("#creation-sidebar");
                assertFalse(sidebar.isVisible()); add.fire(); assertTrue(sidebar.isVisible()); assertTrue(sidebar.isManaged());
                for (String type : java.util.List.of("item", "block", "tab", "gui")) {
                    Button tile = (Button)sidebar.lookup("#create-" + type); assertNotNull(tile);
                    AtomicReference<Throwable> dialogError = new AtomicReference<>();
                    Platform.runLater(() -> {
                        Stage dialog = (Stage)javafx.stage.Window.getWindows().stream().filter(w -> w != stage && w.isShowing() && w instanceof Stage).findFirst().orElseThrow();
                        try {
                            DialogPane create = (DialogPane)dialog.getScene().getRoot().lookup(".dialog-pane");
                            TextField nameField = (TextField)create.lookup(".text-field");
                            nameField.setText("Created " + type);
                            ButtonType acceptType = create.getButtonTypes().stream().filter(b -> b.getButtonData() == ButtonBar.ButtonData.OK_DONE).findFirst().orElseThrow();
                            ((Button)create.lookupButton(acceptType)).fire();
                        } catch (Throwable ex) { dialogError.set(ex); dialog.close(); }
                    });
                    tile.fire();
                    if (dialogError.get() != null) throw new AssertionError(dialogError.get());
                    assertTrue(project.entries().stream().anyMatch(e -> e.type().equals(type) && e.name().equals("Created " + type)));
                }
                add.fire(); assertFalse(sidebar.isVisible()); assertFalse(sidebar.isManaged());
                HBox topRow = (HBox)add.getParent();
                assertEquals(java.util.List.of("+", "Save changes", "Build Fabric JAR"), topRow.getChildren().stream().map(n -> ((Button)n).getText()).toList());
                HBox lowerRow = (HBox)((VBox)topRow.getParent()).getChildren().get(4);
                assertTrue(((Button)lowerRow.getChildren().get(0)).getText().contains("Play test"));
                assertTrue(((Button)lowerRow.getChildren().get(1)).getText().contains("Delete selected"));
                Method actions = ModMakerApplication.class.getDeclaredMethod("entryActions", ModProject.Entry.class); actions.setAccessible(true);
                Method settings = ModMakerApplication.class.getDeclaredMethod("setPreferences", AppSettings.Values.class); settings.setAccessible(true);
                settings.invoke(app, new AppSettings.Values("dark", "grid"));
                stage.setWidth(850); stage.getScene().getRoot().applyCss(); stage.getScene().getRoot().layout();
                add.fire(); stage.getScene().getRoot().layout();
                assertTrue(sidebar.getWidth() >= 190); assertTrue(sidebar.localToScene(sidebar.getBoundsInLocal()).getMaxX() <= stage.getScene().getWidth() + 1);
                Field gf = ModMakerApplication.class.getDeclaredField("grid"); gf.setAccessible(true);
                javafx.scene.layout.TilePane grid = (javafx.scene.layout.TilePane)gf.get(app);
                javafx.scene.Node itemTile = grid.getChildren().stream().filter(n -> item.equals(n.getUserData())).findFirst().orElseThrow();
                Event.fireEvent(itemTile, new javafx.scene.input.ContextMenuEvent(javafx.scene.input.ContextMenuEvent.CONTEXT_MENU_REQUESTED, 5, 5, stage.getX() + 250, stage.getY() + 250, false, null));
                ContextMenu gridMenu = (ContextMenu)javafx.stage.Window.getWindows().stream().filter(w -> w instanceof ContextMenu && w.isShowing()).findFirst().orElseThrow();
                assertEquals(item, list.getSelectionModel().getSelectedItem()); assertEquals(3, gridMenu.getItems().size()); gridMenu.hide();
                add.fire(); settings.invoke(app, new AppSettings.Values("dark", "list")); stage.getScene().getRoot().applyCss(); stage.getScene().getRoot().layout();
                ListCell<?> itemCell = list.lookupAll(".list-cell").stream().filter(n -> n instanceof ListCell<?> c && item.equals(c.getItem())).map(n -> (ListCell<?>)n).findFirst().orElseThrow();
                Event.fireEvent(itemCell, new javafx.scene.input.ContextMenuEvent(javafx.scene.input.ContextMenuEvent.CONTEXT_MENU_REQUESTED, 5, 5, stage.getX() + 250, stage.getY() + 250, false, null));
                ContextMenu listMenu = (ContextMenu)javafx.stage.Window.getWindows().stream().filter(w -> w instanceof ContextMenu && w.isShowing()).findFirst().orElseThrow();
                assertEquals(item, list.getSelectionModel().getSelectedItem()); assertEquals(3, listMenu.getItems().size()); listMenu.hide();
                ContextMenu itemActions = (ContextMenu)actions.invoke(app, item);
                assertEquals(java.util.List.of("Edit", "Paint texture", "Preview / texture"), itemActions.getItems().stream().map(MenuItem::getText).toList());
                assertEquals(1, ((ContextMenu)actions.invoke(app, gui)).getItems().size());
                itemActions.getItems().get(1).fire();
                DialogPane itemPane = (DialogPane)((ScrollPane)workspace.getSelectionModel().getSelectedItem().getContent()).getContent();
                assertEquals("Paint", ((TabPane)itemPane.getContent()).getSelectionModel().getSelectedItem().getText());
                itemActions.getItems().get(2).fire(); assertTrue(workspace.getSelectionModel().getSelectedItem().getText().contains("Preview"));
                Method edit = ModMakerApplication.class.getDeclaredMethod("editEntry", String.class, ModProject.Entry.class, ListView.class); edit.setAccessible(true); edit.invoke(app, "gui", gui, list);
                DialogPane pane = (DialogPane)((ScrollPane)workspace.getSelectionModel().getSelectedItem().getContent()).getContent();
                TabPane sections = (TabPane)pane.getContent(); assertEquals("Screen", sections.getTabs().get(1).getText());
                VBox form = (VBox)sections.getTabs().get(1).getContent();
                ((TextArea)form.getChildren().get(2)).setText("Useful screen text"); ((TextField)form.getChildren().get(4)).setText("Done");
                ButtonType apply = pane.getButtonTypes().stream().filter(b -> b.getButtonData() == ButtonBar.ButtonData.OK_DONE).findFirst().orElseThrow();
                ((Button)pane.lookupButton(apply)).fire(); assertEquals(new ModProject.GuiConfig("Useful screen text", "Done"), project.gui(gui));
                for (var owner : new ModProject.Entry[]{item, block}) {
                    InteractionEditor rules = new InteractionEditor(project, owner); ((Button)rules.getChildren().get(1)).fire();
                    VBox row = (VBox)((VBox)rules.getChildren().get(2)).getChildren().get(0);
                    HBox top = (HBox)row.getChildren().get(0); ((ComboBox<String>)top.getChildren().get(3)).setValue("Open GUI");
                    HBox bottom = (HBox)row.getChildren().get(1); ComboBox<String> target = (ComboBox<String>)bottom.getChildren().get(1);
                    assertTrue(target.getItems().containsAll(java.util.List.of(gui.id(), otherGui.id()))); target.setValue(otherGui.id());
                    var collected = rules.collect(); assertEquals("open_gui", collected.get(0).action()); assertEquals(otherGui.id(), collected.get(0).target());
                }
                AtomicReference<byte[]> savedPng = new AtomicReference<>();
                TextureEditor painter = new TextureEditor(stage, "Test", null, savedPng::set, () -> {});
                ScrollPane scroller = painter.content(); assertFalse(scroller.isPannable());
                Canvas canvas = (Canvas)((VBox)scroller.getContent()).getChildren().get(2);
                scroller.setPrefSize(250, 200); Stage paintStage = new Stage(); paintStage.setScene(new javafx.scene.Scene(scroller, 250, 200)); paintStage.show();
                paintStage.getScene().getRoot().applyCss(); paintStage.getScene().getRoot().layout(); scroller.setVvalue(.4); double before = scroller.getVvalue();
                Event.fireEvent(canvas, new ScrollEvent(ScrollEvent.SCROLL, 40, 40, 40, 40, false, false, false, false, false, false, 0, -80, 0, -80, ScrollEvent.HorizontalTextScrollUnits.NONE, 0, ScrollEvent.VerticalTextScrollUnits.NONE, 0, 0, null));
                assertEquals(before, scroller.getVvalue(), .00001, "Wheel over the painting grid must not scroll");
                var startPoint = canvas.localToScene(10, 10); var endPoint = canvas.localToScene(90, 90);
                Event.fireEvent(canvas, new MouseEvent(MouseEvent.MOUSE_PRESSED, startPoint.getX(), startPoint.getY(), 10, 10, MouseButton.PRIMARY, 1, false, false, false, false, true, false, false, false, false, false, new javafx.scene.input.PickResult(canvas, new javafx.geometry.Point3D(10, 10, 0), 1)));
                Event.fireEvent(canvas, new MouseEvent(MouseEvent.MOUSE_DRAGGED, endPoint.getX(), endPoint.getY(), 90, 90, MouseButton.PRIMARY, 1, false, false, false, false, true, false, false, false, false, false, new javafx.scene.input.PickResult(canvas, new javafx.geometry.Point3D(90, 90, 0), 1)));
                assertTrue(painter.isDirty()); assertEquals(before, scroller.getVvalue(), .00001, "Painting drag must not pan");
                assertTrue(painter.save()); var image = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(savedPng.get()));
                assertNotEquals(0, image.getRGB(0, 0)); assertNotEquals(0, image.getRGB(3, 3));
                paintStage.hide();
            } catch (Throwable t) { t.printStackTrace(); error.set(t); }
            finally { stage.hide(); done.countDown(); }
        });
        assertTrue(done.await(35, TimeUnit.SECONDS)); if (error.get() != null) throw new AssertionError(error.get());
        Platform.exit(); System.clearProperty("modmaker.recent.file"); System.clearProperty("modmaker.settings.file");
    }
}
