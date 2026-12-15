package com.modmaker.modmaker;

import javafx.application.Platform;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.*;

class EditorTabUiTest {
    @TempDir Path temp;
    @Test void itemAndCreativeTabEditorsOpenInWorkspace() throws Exception {
        assumeTrue(System.getenv("MODMAKER_UI_SMOKE") != null);
        System.setProperty("modmaker.recent.file", temp.resolve("recent.json").toString());
        System.setProperty("modmaker.settings.file", temp.resolve("settings.json").toString());
        ModProject project = ModProject.create(temp, "UI Check", "");
        var item = project.add("item", "Ruby"); var creative = project.add("tab", "Gems"); var block = project.add("block", "Test Block");
        CountDownLatch started = new CountDownLatch(1), done = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Platform.startup(started::countDown); assertTrue(started.await(10, TimeUnit.SECONDS));
        Platform.runLater(() -> {
            Stage stage = new Stage();
            try {
                ModMakerApplication app = new ModMakerApplication(); app.start(stage);
                Field p = ModMakerApplication.class.getDeclaredField("project"); p.setAccessible(true); p.set(app, project);
                Method show = ModMakerApplication.class.getDeclaredMethod("showEditor", String.class); show.setAccessible(true); show.invoke(app, "Ready");
                Field t = ModMakerApplication.class.getDeclaredField("workspaceTabs"); t.setAccessible(true); TabPane workspace = (TabPane)t.get(app);
                Field l = ModMakerApplication.class.getDeclaredField("entryList"); l.setAccessible(true);
                @SuppressWarnings("unchecked") ListView<ModProject.Entry> list = (ListView<ModProject.Entry>)l.get(app);
                Method edit = ModMakerApplication.class.getDeclaredMethod("editEntry", String.class, ModProject.Entry.class, ListView.class); edit.setAccessible(true);
                edit.invoke(app, "item", item, list);
                DialogPane pane = (DialogPane)((ScrollPane)workspace.getSelectionModel().getSelectedItem().getContent()).getContent();
                TabPane tabs = (TabPane)pane.getContent();
                stage.getScene().getRoot().applyCss(); stage.getScene().getRoot().layout();
                assertTrue(tabs.getHeight() > 200, "Edit contents should not be blank or collapsed");
                assertTrue(((VBox)tabs.getTabs().get(0).getContent()).getChildren().get(1).getBoundsInParent().getHeight() > 0);
                assertEquals("Name", tabs.getTabs().get(0).getText()); assertEquals("Paint", tabs.getTabs().get(1).getText()); assertEquals("Sound", tabs.getTabs().get(2).getText());
                assertEquals("Interactions", tabs.getTabs().get(3).getText()); assertEquals("Creative tabs", tabs.getTabs().get(4).getText());
                InteractionEditor rules = (InteractionEditor)((ScrollPane)tabs.getTabs().get(3).getContent()).getContent();
                ((Button)rules.getChildren().get(1)).fire(); assertEquals(1, rules.collect().size());
                VBox membership = (VBox)((ScrollPane)tabs.getTabs().get(4).getContent()).getContent();
                for (var node : membership.getChildren()) if (node instanceof CheckBox box && (box.getText().equals("Minecraft: combat") || box.getText().equals("Custom: Gems"))) box.setSelected(true);
                ButtonType apply = pane.getButtonTypes().stream().filter(b -> b.getButtonData() == ButtonBar.ButtonData.OK_DONE).findFirst().orElseThrow();
                ((Button)pane.lookupButton(apply)).fire();
                assertEquals(1, project.interactions(item).size()); assertTrue(project.vanillaTabs(item).contains("combat"));
                assertTrue(project.creativeTab(creative).contents().contains(item.id()));
                edit.invoke(app, "tab", creative, list);
                pane = (DialogPane)((ScrollPane)workspace.getSelectionModel().getSelectedItem().getContent()).getContent();
                tabs = (TabPane)pane.getContent(); assertEquals("Name", tabs.getTabs().get(0).getText()); assertEquals("Creative tab", tabs.getTabs().get(1).getText());
                edit.invoke(app, "block", block, list);
                pane = (DialogPane)((ScrollPane)workspace.getSelectionModel().getSelectedItem().getContent()).getContent();
                tabs = (TabPane)pane.getContent();
                assertEquals("Attributes", tabs.getTabs().get(1).getText()); assertEquals("Paint", tabs.getTabs().get(2).getText());
                Method paint = ModMakerApplication.class.getDeclaredMethod("showTextureEditor", ModProject.Entry.class); paint.setAccessible(true); paint.invoke(app, block);
                assertEquals("Paint", tabs.getSelectionModel().getSelectedItem().getText());
                Method settings = ModMakerApplication.class.getDeclaredMethod("setPreferences", AppSettings.Values.class); settings.setAccessible(true);
                settings.invoke(app, new AppSettings.Values("light", "grid"));
                assertEquals(new AppSettings.Values("light", "grid"), new AppSettings().read());
                Field gs = ModMakerApplication.class.getDeclaredField("gridScroll"); gs.setAccessible(true); assertTrue(((ScrollPane)gs.get(app)).isVisible());
                settings.invoke(app, new AppSettings.Values("dark", "list")); assertTrue(list.isVisible());
            } catch (Throwable ex) { ex.printStackTrace(); failure.set(ex); }
            finally { stage.hide(); done.countDown(); }
        });
        assertTrue(done.await(30, TimeUnit.SECONDS), "UI test timed out");
        if (failure.get() != null) throw new AssertionError(failure.get());
        Platform.exit(); System.clearProperty("modmaker.recent.file"); System.clearProperty("modmaker.settings.file");
    }
}
