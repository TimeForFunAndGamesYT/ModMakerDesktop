package com.modmaker.modmaker;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.concurrent.Task;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.ComboBox;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.input.MouseButton;
import javafx.scene.input.TransferMode;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Map;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;

public class ModMakerApplication {
    
    private Stage stage;
    private BorderPane root;
    private ModProject project;
    private TabPane workspaceTabs;
    private record Painter(Tab tab, TextureEditor editor) {}
    private final Map<String, Painter> painters = new java.util.LinkedHashMap<>();
    private final Map<String, Tab> previews = new java.util.LinkedHashMap<>();
    private final Map<String, Tab> editors = new java.util.LinkedHashMap<>();
    private final java.util.Set<String> touchedEditors = new java.util.HashSet<>();
    private ListView<ModProject.Entry> entryList;
    private boolean building;
    private final BooleanProperty playing = new SimpleBooleanProperty(false);
    private final Label status = new Label("Ready when you are.");
    private final RecentProjects recentProjects = new RecentProjects();
    private final AppSettings appSettings = new AppSettings();
    private AppSettings.Values preferences = appSettings.read();
    private ScrollPane gridScroll;
    private javafx.scene.layout.TilePane grid;
    private final Map<javafx.scene.Node, String> themeStyles = new java.util.WeakHashMap<>();

    public void start(Stage stage) {
        this.stage = stage;
        root = new BorderPane();
        root.setStyle("-fx-background-color: #111318; -fx-font-family: 'Segoe UI';");
        root.setLeft(sidebar());
        root.setCenter(home());
        root.setBottom(statusBar());
        root.setTop(settingsBar());
        applyTheme();
        Scene scene = new Scene(root, 1080, 700);
        scene.getStylesheets().add(ModMakerApplication.class.getResource("/modmaker.css").toExternalForm());
        stage.setTitle("ModMaker");
        stage.setMinWidth(850);
        stage.setMinHeight(580);
        stage.setScene(scene);
        stage.setOnCloseRequest(event -> { if (!confirmLeave()) event.consume(); });
        stage.show();
    }

    private HBox settingsBar() {
        Region space = new Region(); HBox.setHgrow(space, Priority.ALWAYS);
        MenuButton settings = new MenuButton("⚙ Settings");
        settings.getStyleClass().add("settings-button");
        javafx.scene.control.ToggleGroup themes = new javafx.scene.control.ToggleGroup(), layouts = new javafx.scene.control.ToggleGroup();
        for (String value : List.of("light", "dark")) {
            var item = new javafx.scene.control.RadioMenuItem(value.equals("light") ? "Light mode" : "Dark mode");
            item.setToggleGroup(themes); item.setSelected(value.equals(preferences.theme()));
            item.setOnAction(e -> setPreferences(new AppSettings.Values(value, preferences.layout()))); settings.getItems().add(item);
        }
        settings.getItems().add(new javafx.scene.control.SeparatorMenuItem());
        for (String value : List.of("list", "grid")) {
            var item = new javafx.scene.control.RadioMenuItem(value.equals("list") ? "List view" : "Grid view");
            item.setToggleGroup(layouts); item.setSelected(value.equals(preferences.layout()));
            item.setOnAction(e -> setPreferences(new AppSettings.Values(preferences.theme(), value))); settings.getItems().add(item);
        }
        HBox bar = new HBox(space, settings); bar.setAlignment(Pos.CENTER_RIGHT);
        bar.getStyleClass().add("settings-bar"); bar.setPadding(new Insets(8, 16, 8, 16)); return bar;
    }
    private void setPreferences(AppSettings.Values values) {
        try { appSettings.write(values); preferences = values; applyTheme(); updateLayout(); }
        catch (IOException ex) { showError("Could not save settings", ex.getMessage()); root.setTop(settingsBar()); }
    }
    private void applyTheme() {
        root.getStyleClass().removeAll("theme-light", "theme-dark");
        root.getStyleClass().add("theme-" + preferences.theme());
        themeNode(root);
        root.setStyle(root.getStyle() + (preferences.theme().equals("dark") ? "-fx-base: #3c414b; -fx-control-inner-background: #292e37; -fx-text-background-color: #eef1f6;" : "-fx-base: #f3f4f6; -fx-control-inner-background: white; -fx-text-background-color: #20242b;"));
    }
    private void themeNode(javafx.scene.Node node) {
        String original = themeStyles.computeIfAbsent(node, n -> n.getStyle());
        String style = original;
        if (preferences.theme().equals("light")) {
            style = style.replace("#111318", "#f4f6f9").replace("#191c23", "#e6eaf0").replace("#292d37", "#cbd2dc")
                    .replace("#f1f3f8", "#202630").replace("#e9edf5", "#202630").replace("#c5cbd6", "#414a58")
                    .replace("#9ca4b3", "#596474").replace("#9299a8", "#596474").replace("#8b94a7", "#596474").replace("#777f91", "#596474");
        } else style = style.replace("#252b34", "#e9edf5");
        node.setStyle(style);
        if (node instanceof javafx.scene.Parent parent) for (javafx.scene.Node child : parent.getChildrenUnmodifiable()) themeNode(child);
    }
    private void updateLayout() {
        if (entryList == null || gridScroll == null) return;
        boolean squares = preferences.layout().equals("grid");
        entryList.setManaged(!squares); entryList.setVisible(!squares);
        gridScroll.setManaged(squares); gridScroll.setVisible(squares);
        if (squares) refreshGrid();
    }
    private void refreshGrid() {
        if (grid == null || entryList == null || project == null) return;
        grid.getChildren().clear();
        for (ModProject.Entry entry : entryList.getItems()) {
            javafx.scene.image.ImageView image = new javafx.scene.image.ImageView(); image.setFitWidth(48); image.setFitHeight(48); image.setPreserveRatio(true); image.setSmooth(false);
            try { if (entry.isContent()) { byte[] png = project.textureBytes(entry); if (png != null) image.setImage(new javafx.scene.image.Image(new java.io.ByteArrayInputStream(png))); } } catch (IOException ignored) { }
            Label icon = new Label(image.getImage() == null ? (entry.type().equals("tab") ? "Tab" : entry.type().equals("gui") ? "GUI" : "Default") : "");
            if (image.getImage() != null) icon.setGraphic(image);
            icon.getStyleClass().add("entry-icon");
            Label name = new Label(entry.name()); name.setWrapText(true); name.setMaxWidth(115);
            name.getStyleClass().add("entry-name");
            VBox tile = new VBox(8, icon, name); tile.setAlignment(Pos.CENTER); tile.setPrefSize(138, 124);
            tile.getStyleClass().add("entry-tile"); tile.setFocusTraversable(true);
            tile.setUserData(entry);
            tile.setOnMouseClicked(e -> { entryList.getSelectionModel().select(entry); if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2) editEntry(entry.type(), entry, entryList); });
            tile.setOnKeyPressed(e -> {
                if (e.getCode() == javafx.scene.input.KeyCode.ENTER || e.getCode() == javafx.scene.input.KeyCode.SPACE) {
                    entryList.getSelectionModel().select(entry); editEntry(entry.type(), entry, entryList); e.consume();
                }
            });
            tile.setOnContextMenuRequested(e -> {
                entryList.getSelectionModel().select(entry);
                entryActions(entry).show(tile, e.getScreenX(), e.getScreenY());
                e.consume();
            });
            tile.setOnDragOver(e -> { if (entry.isContent() && e.getDragboard().hasFiles()) e.acceptTransferModes(TransferMode.COPY); e.consume(); });
            tile.setOnDragDropped(e -> { boolean success = entry.isContent() && e.getDragboard().getFiles().size() == 1 && importTexture(entry, e.getDragboard().getFiles().get(0)); e.setDropCompleted(success); e.consume(); });
            grid.getChildren().add(tile);
        }
        updateGridSelection();
    }
    private void updateGridSelection() {
        if (grid == null || entryList == null) return;
        for (javafx.scene.Node tile : grid.getChildren()) {
            boolean selected = tile.getUserData().equals(entryList.getSelectionModel().getSelectedItem());
            tile.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("selected"), selected);
        }
    }
    private Button homeButton() {
        Button brand = new Button("◆  MODMAKER");
        brand.setAccessibleText("ModMaker home");
        brand.getStyleClass().add("brand-button");
        brand.setStyle("-fx-background-color: transparent; -fx-padding: 0; -fx-text-fill: #e9edf5; -fx-font-size: 16px; -fx-font-weight: bold; -fx-cursor: hand;");
        brand.setOnAction(event -> showHome());
        return brand;
    }
    private VBox sidebar() {
        VBox side = new VBox(16);
        side.setPadding(new Insets(24, 16, 20, 16));
        side.setPrefWidth(220);
        side.getStyleClass().add("workspace-sidebar");
        Button brand = homeButton();
        Label section = new Label("WORKSPACE");
        section.setStyle("-fx-text-fill: #777f91; -fx-font-size: 10px; -fx-font-weight: bold;");
        Button create = new Button("＋  New project");
        Button open = new Button("Open project…");
        create.setMaxWidth(Double.MAX_VALUE);
        open.setMaxWidth(Double.MAX_VALUE);
        create.setOnAction(event -> createFabricProject());
        open.setOnAction(event -> openProject());
        Label tip = new Label("Create and edit items and blocks here, then build your mod without leaving ModMaker.");
        tip.setWrapText(true);
        tip.setStyle("-fx-text-fill: #9299a8; -fx-font-size: 12px; -fx-line-spacing: 4px;");
        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);
        side.getChildren().addAll(brand, new javafx.scene.control.Separator(), section, create, open, spacer, tip);
        return side;
    }

    private VBox home() {
        VBox page = new VBox(18);
        page.getStyleClass().add("home-page");
        page.setPadding(new Insets(38, 40, 30, 40));
        Label eyebrow = label("FABRIC MOD MAKER", "#8b94a7", 11);
        Label title = label("Make your first mod", "#f1f3f8", 29);
        Label subtitle = label("Create a project or open one you have already made.", "#9ca4b3", 14);
        Button create = new Button("＋  New Fabric project");
        create.getStyleClass().add("primary-button");
        create.setOnAction(event -> createFabricProject());
        Button open = new Button("Open saved project…");
        open.setOnAction(event -> openProject());
        HBox buttons = new HBox(12, create, open);
        if (project != null && workspaceTabs != null) {
            Button resume = new Button("Return to " + project.name());
            resume.setOnAction(event -> returnToWorkspace()); buttons.getChildren().add(resume);
        }
        VBox recent = new VBox(8);
        Label recentTitle = label("Recent projects", "#f1f3f8", 18);
        recent.getChildren().add(recentTitle);
        List<RecentProjects.Recent> entries = recentProjects.read();
        if (entries.isEmpty()) recent.getChildren().add(label("Projects you open will appear here.", "#9ca4b3", 12));
        for (RecentProjects.Recent r : entries) {
            Button button = new Button(r.name() + "\n" + r.path());
            button.setMaxWidth(Double.MAX_VALUE); button.setAlignment(Pos.CENTER_LEFT);
            button.setOnAction(e -> openRecent(r)); recent.getChildren().add(button);
        }
        ScrollPane scroll = new ScrollPane(recent); scroll.setFitToWidth(true); scroll.setStyle("-fx-background: #191c23; -fx-background-color: transparent;");
        VBox.setVgrow(scroll, Priority.ALWAYS);
        page.getChildren().addAll(eyebrow, title, subtitle, buttons, scroll);
        return page;
    }
    private void showHome() {
        root.setLeft(sidebar()); root.setCenter(home());
        stage.setTitle("ModMaker — Home");
        status.setText(project == null ? "Ready when you are." : "Project kept open: " + project.name() + ".");
        applyTheme();
    }
    private void returnToWorkspace() {
        if (workspaceTabs == null || project == null) return;
        root.setLeft(null); root.setCenter(workspaceTabs);
        stage.setTitle("ModMaker — " + project.name());
        status.setText("Returned to " + project.name() + ".");
    }
    private void openRecent(RecentProjects.Recent recent) {
        Path path;
        try { path = Path.of(recent.path()).toAbsolutePath().normalize(); }
        catch (RuntimeException ex) { showError("Could not open recent project", "The saved project path is invalid."); return; }
        if (project != null && project.root().toAbsolutePath().normalize().equals(path)) { returnToWorkspace(); return; }
        if (!confirmLeave()) return;
        try { project = ModProject.open(path); showEditor(project.isDirty() ? "Older project opened. Save to enable the editor for this project." : "Project opened."); }
        catch (IOException ex) { showError("Could not open recent project", ex.getMessage()); }
    }

    private VBox editor() {
        VBox page = new VBox(14);
        page.getStyleClass().add("overview-page");
        page.setPadding(new Insets(28, 32, 24, 32));
        Label title = label(project.name(), "#f1f3f8", 27);
        Label subtitle = label("Minecraft 26.3 · Fabric · " + project.root(), "#9ca4b3", 12);
        subtitle.setWrapText(true);
        Label hint = label("Double-click an entry to edit it, or right-click for texture actions.", "#c5cbd6", 13);
        hint.setWrapText(true);
        ListView<ModProject.Entry> list = new ListView<>();
        entryList = list;
        list.setCellFactory(view -> contentCell());
        list.getItems().setAll(project.entries());
        list.getStyleClass().add("entry-list");
        list.setPlaceholder(new Label("No content yet. Choose + to add an entry."));
        VBox.setVgrow(list, Priority.ALWAYS);
        grid = new javafx.scene.layout.TilePane(); grid.setHgap(12); grid.setVgap(12); grid.setPadding(new Insets(14));
        grid.getStyleClass().add("entry-grid");
        gridScroll = new ScrollPane(grid); gridScroll.getStyleClass().add("entry-grid-scroll");
        gridScroll.setFitToWidth(true); VBox.setVgrow(gridScroll, Priority.ALWAYS);
        list.getItems().addListener((javafx.collections.ListChangeListener<ModProject.Entry>) change -> { if (preferences.layout().equals("grid")) refreshGrid(); });
        list.getSelectionModel().selectedItemProperty().addListener((o,a,b) -> { if (preferences.layout().equals("grid")) updateGridSelection(); });
        Button add = new Button("+");
        add.setId("creation-toggle");
        add.setAccessibleText("Create an entry");
        add.setTooltip(new javafx.scene.control.Tooltip("Create an entry"));
        add.getStyleClass().addAll("primary-button", "add-button");
        VBox creation = creationSidebar(list);
        creation.setVisible(false); creation.setManaged(false);
        add.setOnAction(event -> { boolean open = !creation.isVisible(); creation.setVisible(open); creation.setManaged(open); });
        Button save = new Button("Save changes");
        save.setOnAction(event -> saveProject());
        Button build = new Button("Build Fabric JAR");
        build.disableProperty().bind(playing);
        build.setOnAction(event -> buildProject());
        Button play = new Button("▶  Play test");
        play.getStyleClass().add("primary-button");
        play.setTooltip(new javafx.scene.control.Tooltip("Save and launch an isolated Minecraft test. Edits require a restart to appear."));
        play.disableProperty().bind(playing);
        play.setOnAction(event -> playProject());
        Button delete = new Button("Delete selected…");
        delete.disableProperty().bind(list.getSelectionModel().selectedItemProperty().isNull());
        delete.setOnAction(event -> { ModProject.Entry selected = list.getSelectionModel().getSelectedItem(); if (selected != null) deleteEntry(selected, list); });
        HBox actions = new HBox(10, add, save, build);
        actions.setAlignment(Pos.CENTER_LEFT);
        HBox projectActions = new HBox(10, play, delete);
        projectActions.setAlignment(Pos.CENTER_LEFT);
        VBox entries = new VBox(list, gridScroll); VBox.setVgrow(list, Priority.ALWAYS); VBox.setVgrow(gridScroll, Priority.ALWAYS);
        HBox.setHgrow(entries, Priority.ALWAYS); entries.setMinWidth(0);
        HBox content = new HBox(12, entries, creation); VBox.setVgrow(content, Priority.ALWAYS);
        Label note = label("Use a square PNG up to 1024 × 1024. Untextured entries use vanilla placeholders.", "#9299a8", 11);
        note.setWrapText(true);
        page.getChildren().addAll(title, subtitle, hint, actions, projectActions, content, note);
        updateLayout();
        return page;
    }

    private VBox creationSidebar(ListView<ModProject.Entry> list) {
        Label heading = label("Create", "#f1f3f8", 18);
        Button close = new Button("×"); close.setAccessibleText("Close creation sidebar");
        Region spacer = new Region(); HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox header = new HBox(heading, spacer, close); header.setAlignment(Pos.CENTER_LEFT);
        VBox tiles = new VBox(8);
        for (String[] choice : new String[][] {
                {"item", "Item", "A new usable item"}, {"block", "Block", "A new placeable block"},
                {"tab", "Creative tab", "Organize your content"}, {"gui", "GUI", "An in-game screen"} }) {
            Button tile = new Button(choice[1] + "\n" + choice[2]);
            tile.setId("create-" + choice[0]); tile.setMaxWidth(Double.MAX_VALUE);
            tile.setAlignment(Pos.CENTER_LEFT); tile.setWrapText(true);
            tile.getStyleClass().add("creation-tile");
            tile.setOnAction(event -> editEntry(choice[0], null, list));
            tiles.getChildren().add(tile);
        }
        ScrollPane scroll = new ScrollPane(tiles); scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;"); VBox.setVgrow(scroll, Priority.ALWAYS);
        VBox side = new VBox(12, header, scroll); side.setId("creation-sidebar");
        side.setPadding(new Insets(14)); side.setPrefWidth(210); side.setMinWidth(190); side.setMaxWidth(210);
        side.getStyleClass().add("creation-sidebar");
        close.setOnAction(event -> { side.setVisible(false); side.setManaged(false); });
        return side;
    }

    private javafx.scene.control.ContextMenu entryActions(ModProject.Entry entry) {
        MenuItem edit = new MenuItem("Edit"); edit.setOnAction(e -> editEntry(entry.type(), entry, entryList));
        javafx.scene.control.ContextMenu menu = new javafx.scene.control.ContextMenu(edit);
        if (entry.isContent()) {
            MenuItem paint = new MenuItem("Paint texture"); paint.setOnAction(e -> showTextureEditor(entry));
            MenuItem preview = new MenuItem("Preview / texture"); preview.setOnAction(e -> showTexturePreview(entry));
            menu.getItems().addAll(paint, preview);
        }
        return menu;
    }

    private void deleteEntry(ModProject.Entry entry, ListView<ModProject.Entry> list) {
        if (!editors.isEmpty()) { showError("Editors are open", "Apply or close all Edit tabs before deleting an entry, so their references cannot become stale."); return; }
        try {
            List<String> effects = project.deletionEffects(entry);
            String details = effects.isEmpty() ? "No other managed entries reference it." : String.join("\n", effects);
            if (painters.containsKey(entry.id())) details += "\nIts painter tab and any unsaved painting will be closed.";
            if (entry.type().equals("tab")) details += "\nIts creative-tab settings will be removed.";
            Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
            alert.initOwner(stage); alert.setTitle("Delete selected"); alert.setHeaderText("Delete " + entry.name() + "?");
            alert.setContentText(details + "\n\nIts registration and settings will be removed when you save. Existing texture, audio and generated asset files are kept. Existing worlds may be affected.");
            ButtonType delete = new ButtonType("Delete entry", ButtonBar.ButtonData.OK_DONE);
            alert.getButtonTypes().setAll(delete, ButtonType.CANCEL);
            if (alert.showAndWait().filter(delete::equals).isEmpty()) return;
            project.deleteEntry(entry);
            Painter painter = painters.remove(entry.id()); if (painter != null) workspaceTabs.getTabs().remove(painter.tab());
            Tab preview = previews.remove(entry.id()); if (preview != null) workspaceTabs.getTabs().remove(preview);
            list.getItems().setAll(project.entries());
            status.setText("Deleted " + entry.name() + " — save changes to keep the deletion.");
        } catch (IOException ex) { showError("Could not delete entry", ex.getMessage()); }
    }

    private ListCell<ModProject.Entry> contentCell() {
        ListCell<ModProject.Entry> cell = new ListCell<>() {
            @Override protected void updateItem(ModProject.Entry entry, boolean empty) {
                super.updateItem(entry, empty);
                setText(null);
                if (empty || entry == null) { setGraphic(null); return; }
                Label text = new Label(entry.toString());
                Region spacer = new Region(); HBox.setHgrow(spacer, Priority.ALWAYS);
                javafx.scene.image.ImageView image = new javafx.scene.image.ImageView();
                image.setFitWidth(36); image.setFitHeight(36); image.setPreserveRatio(true); image.setSmooth(false);
                if (entry.isContent()) try {
                    byte[] bytes = project.textureBytes(entry);
                    if (bytes != null) image.setImage(new javafx.scene.image.Image(new java.io.ByteArrayInputStream(bytes)));
                } catch (IOException ignored) { image.setAccessibleText("Texture unavailable"); }
                javafx.scene.Node thumbnail = image;
                if (entry.isContent() && image.getImage() == null) { Label placeholder = new Label("Default"); placeholder.setStyle("-fx-text-fill: #707887; -fx-font-size: 10px;"); thumbnail = placeholder; }
                HBox row = new HBox(8, text, spacer, thumbnail); row.setAlignment(Pos.CENTER_LEFT);
                row.prefWidthProperty().bind(widthProperty().subtract(20));
                setGraphic(row);
            }
        };
        cell.setOnContextMenuRequested(event -> {
            if (!cell.isEmpty() && cell.getItem() != null) {
                entryList.getSelectionModel().select(cell.getItem());
                entryActions(cell.getItem()).show(cell, event.getScreenX(), event.getScreenY());
                event.consume();
            }
        });
        cell.setOnMouseClicked(event -> {
            if (!cell.isEmpty() && event.getButton() == MouseButton.PRIMARY && event.getClickCount() == 2) {
                editEntry(cell.getItem().type(), cell.getItem(), entryList);
                event.consume();
            }
        });
        cell.setOnDragOver(event -> {
            if (!cell.isEmpty() && cell.getItem().isContent() && event.getDragboard().hasFiles()) event.acceptTransferModes(TransferMode.COPY);
            event.consume();
        });
        cell.setOnDragDropped(event -> {
            boolean success = false;
            if (!cell.isEmpty() && cell.getItem().isContent() && event.getDragboard().hasFiles()) {
                var files = event.getDragboard().getFiles();
                if (files.size() != 1) showError("Choose one texture", "Drop exactly one PNG file at a time.");
                else success = importTexture(cell.getItem(), files.get(0));
            }
            event.setDropCompleted(success);
            event.consume();
        });
        return cell;
    }

    private boolean importTexture(ModProject.Entry entry, File file) {
        if (painters.containsKey(entry.id())) {
            showError("Texture painter is open", "Import the PNG in its painter tab, or close that tab first.");
            return false;
        }
        try {
            project.setTexture(entry, file.toPath());
            refreshTextures();
            status.setText("Texture added to " + entry.name() + " — save changes to keep it.");
            return true;
        } catch (IOException ex) {
            showError("Could not import texture", ex.getMessage());
            return false;
        }
    }

    private void showTextureEditor(ModProject.Entry entry) {
        editEntry(entry.type(), entry, entryList);
        Painter painter = painters.get(entry.id());
        if (painter != null) ((TabPane)painter.tab().getTabPane()).getSelectionModel().select(painter.tab());
    }

    private Tab createPaintTab(ModProject.Entry entry) throws IOException {
        String id = entry.id();
        Tab tab = new Tab("Paint"); tab.setClosable(false);
        TextureEditor painter = new TextureEditor(stage, entry.name(), project.textureBytes(entry), png -> {
            ModProject.Entry current = currentEntry(id);
            project.saveTexture(current, png);
            refreshTextures();
            status.setText("Saved texture and project: " + current.name() + ".");
        }, () -> updatePainterTitle(id));
        painters.put(id, new Painter(tab, painter));
        tab.setContent(painter.content());
        return tab;
    }

    private void updatePainterTitle(String id) {
        Painter painter = painters.get(id);
        if (painter == null) return;
        String name = project.entries().stream().filter(e -> e.id().equals(id)).map(ModProject.Entry::name).findFirst().orElse(id);
        painter.editor().setName(name);
        painter.tab().setText("Paint" + (painter.editor().isDirty() ? " *" : ""));
    }

    private boolean confirmPainterClose(String id) {
        Painter painter = painters.get(id);
        if (painter == null || !painter.editor().isDirty()) return true;
        ButtonType save = new ButtonType("Save", ButtonBar.ButtonData.YES);
        ButtonType discard = new ButtonType("Discard", ButtonBar.ButtonData.NO);
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, "Save this texture before closing its tab?", save, discard, ButtonType.CANCEL);
        alert.initOwner(stage); alert.setTitle("Unsaved texture"); alert.setHeaderText(painter.tab().getText());
        Optional<ButtonType> choice = alert.showAndWait();
        return choice.isPresent() && (choice.get().equals(discard) || (choice.get().equals(save) && painter.editor().save()));
    }

    private void refreshTextures() {
        if (entryList != null) entryList.refresh();
        if (preferences.layout().equals("grid")) refreshGrid();
        for (Tab tab : List.copyOf(previews.values())) if (tab.getUserData() instanceof Runnable refresh) refresh.run();
    }
    private ModProject.Entry currentEntry(String id) throws IOException {
        return project.entries().stream().filter(e -> e.id().equals(id)).findFirst()
                .orElseThrow(() -> new IOException("The selected entry no longer exists."));
    }
    private void showTexturePreview(ModProject.Entry entry) {
        Tab existing = previews.get(entry.id());
        if (existing != null) { workspaceTabs.getSelectionModel().select(existing); return; }
        String id = entry.id();
        Tab tab = new Tab(entry.name() + " — Preview");
        StackPane preview = new StackPane();
        preview.setPrefSize(330, 290);
        preview.setMinSize(330, 290);
        preview.getStyleClass().add("texture-preview");
        Label hint = new Label("Drop a square PNG here, or choose a file. Save changes to keep it.");
        hint.setWrapText(true);
        Button choose = new Button("Choose PNG…");
        Label title = new Label();
        title.setStyle("-fx-font-size: 16px; -fx-font-weight: bold;");
        Runnable refresh = () -> {
            try { ModProject.Entry current = currentEntry(id); title.setText((current.type().equals("item") ? "Item: " : "Block: ") + current.name()); preview.getChildren().setAll(TexturePreview.create(current.type(), project.textureBytes(current))); }
            catch (IOException | IllegalArgumentException ex) { showError("Could not display texture", ex.getMessage()); }
        };
        choose.setOnAction(event -> {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Choose a PNG texture for " + entry.name());
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PNG images", "*.png", "*.PNG"));
            File file = chooser.showOpenDialog(stage);
            try { if (file != null && importTexture(currentEntry(id), file)) refresh.run(); }
            catch (IOException ex) { showError("Could not import texture", ex.getMessage()); }
        });
        preview.setOnDragOver(event -> {
            if (event.getDragboard().hasFiles()) event.acceptTransferModes(TransferMode.COPY);
            event.consume();
        });
        preview.setOnDragDropped(event -> {
            boolean success = false;
            if (event.getDragboard().hasFiles()) {
                var files = event.getDragboard().getFiles();
                if (files.size() != 1) showError("Choose one texture", "Drop exactly one PNG file at a time.");
                else try { if (importTexture(currentEntry(id), files.get(0))) { refresh.run(); success = true; } }
                catch (IOException ex) { showError("Could not import texture", ex.getMessage()); }
            }
            event.setDropCompleted(success);
            event.consume();
        });
        Button home = homeButton(); home.setStyle(home.getStyle() + "-fx-text-fill: #252b34;");
        VBox body = new VBox(12, home, title, preview, hint, choose);
        body.setPadding(new Insets(16));
        ScrollPane scroll = new ScrollPane(body); scroll.setFitToWidth(true);
        tab.setContent(scroll); tab.setUserData(refresh);
        previews.put(id, tab); tab.setOnClosed(e -> previews.remove(id));
        workspaceTabs.getTabs().add(tab); workspaceTabs.getSelectionModel().select(tab);
        refresh.run();
    }

    private static Label label(String value, String color, int size) {
        Label label = new Label(value);
        label.setStyle("-fx-text-fill: " + color + "; -fx-font-size: " + size + "px;");
        return label;
    }
    private HBox statusBar() {
        HBox bar = new HBox(status);
        bar.setPadding(new Insets(9, 18, 9, 18));
        bar.getStyleClass().add("status-bar");
        status.setStyle("-fx-text-fill: #9299a8; -fx-font-size: 11px;");
        return bar;
    }

    private void createFabricProject() {
        if (!confirmLeave()) return;
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.initOwner(stage);
        dialog.setTitle("New Fabric project");
        dialog.setHeaderText("Name your Minecraft 26.3 mod");
        ButtonType choose = new ButtonType("Choose folder…", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(choose, ButtonType.CANCEL);
        TextField name = new TextField();
        name.setPromptText("My First Mod");
        TextField description = new TextField();
        description.setPromptText("Optional description");
        Label preview = new Label("The project ID will be created for you.");
        name.textProperty().addListener((obs, old, value) -> {
            try {
                String id = ModProject.idFromName(value);
                preview.setText("Project ID: " + (id.length() == 1 ? id + "_mod" : id));
            } catch (IOException ex) { preview.setText(ex.getMessage()); }
        });
        GridPane form = new GridPane();
        form.setHgap(12); form.setVgap(12); form.setPadding(new Insets(12, 4, 4, 4));
        form.addRow(0, new Label("Mod name"), name);
        form.addRow(1, new Label("Description"), description);
        form.add(preview, 1, 2);
        GridPane.setHgrow(name, Priority.ALWAYS); GridPane.setHgrow(description, Priority.ALWAYS);
        dialog.getDialogPane().setContent(form);
        dialog.getDialogPane().setPrefWidth(500);
        ((Button) dialog.getDialogPane().lookupButton(choose)).addEventFilter(ActionEvent.ACTION, event -> {
            try { ModProject.idFromName(name.getText()); }
            catch (IOException ex) { event.consume(); showError("Check the mod name", ex.getMessage()); }
        });
        dialog.showAndWait().filter(choose::equals).ifPresent(result -> {
            DirectoryChooser chooser = new DirectoryChooser();
            chooser.setTitle("Choose where to create your mod project");
            File parent = chooser.showDialog(stage);
            if (parent == null) return;
            try {
                project = ModProject.create(parent.toPath(), name.getText(), description.getText());
                showEditor("Project created. Use + to add content.");
            } catch (IOException ex) { showError("Could not create the project", ex.getMessage()); }
        });
    }

    private void openProject() {
        if (!confirmLeave()) return;
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Choose a Mod Maker project folder");
        File folder = chooser.showDialog(stage);
        if (folder == null) return;
        try {
            ModProject loaded = ModProject.open(folder.toPath());
            project = loaded;
            showEditor(project.isDirty() ? "Older project opened. Save to enable the editor for this project." : "Project opened.");
        } catch (IOException ex) { showError("Could not open the project", ex.getMessage()); }
    }
    private void showEditor(String message) {
        painters.clear(); previews.clear(); editors.clear(); touchedEditors.clear();
        root.setLeft(null);
        workspaceTabs = new TabPane();
        workspaceTabs.getStyleClass().add("workspace-tabs");
        workspaceTabs.setTabClosingPolicy(TabPane.TabClosingPolicy.SELECTED_TAB);
        BorderPane overview = new BorderPane();
        overview.setLeft(sidebar());
        overview.setCenter(editor());
        Tab modTab = new Tab(project.name(), overview);
        modTab.setClosable(false);
        workspaceTabs.getTabs().add(modTab);
        root.setCenter(workspaceTabs);
        applyTheme();
        stage.setTitle("ModMaker — " + project.name());
        try { recentProjects.remember(project.name(), project.root()); status.setText(message); }
        catch (IOException ex) { status.setText(message + " Recent projects could not be saved."); }
    }

    private void editEntry(String type, ModProject.Entry old, ListView<ModProject.Entry> list) { editEntry(type, old, list, null); }
    private void editEntry(String type, ModProject.Entry old, ListView<ModProject.Entry> list, ModProject.BlockAttributes preset) {
        if (old != null && editors.containsKey(old.id())) { workspaceTabs.getSelectionModel().select(editors.get(old.id())); return; }
        String editSnapshot = project.editorSnapshot();
        Dialog<ButtonType> dialog = old == null ? new Dialog<>() : null;
        javafx.scene.control.DialogPane pane = old == null ? dialog.getDialogPane() : new javafx.scene.control.DialogPane();
        pane.getStyleClass().add("editor-pane");
        if (dialog != null) {
            dialog.initOwner(stage);
            pane.getStyleClass().add("theme-" + preferences.theme());
            pane.getStylesheets().add(ModMakerApplication.class.getResource("/modmaker.css").toExternalForm());
        }
        String kind = type.equals("tab") ? "creative tab" : type.equals("gui") ? "GUI" : type;
        if (dialog != null) dialog.setTitle("Add " + kind);
        pane.setHeaderText(old == null ? "Name your " + kind : "Edit " + old.name());
        ButtonType accept = new ButtonType(old == null ? "Add" : "Apply", ButtonBar.ButtonData.OK_DONE);
        pane.getButtonTypes().addAll(accept, ButtonType.CANCEL);
        TextField name = new TextField(old == null ? "" : old.name());
        name.setPromptText(type.equals("item") ? "Ruby" : type.equals("block") ? "Ruby Block" : type.equals("gui") ? "Welcome Screen" : "My Creative Tab");
        Label preview = new Label();
        Runnable updatePreview = () -> {
            if (old != null) preview.setText("Existing ID stays " + old.id() + " to protect saved worlds.");
            else try { preview.setText("Automatically created ID: " + ModProject.idFromName(name.getText())); }
            catch (IOException ex) { preview.setText(ex.getMessage()); }
        };
        name.textProperty().addListener((obs, previous, value) -> updatePreview.run());
        updatePreview.run();
        VBox form = new VBox(10, new Label("Display name"), name, preview);
        form.setPadding(new Insets(12, 4, 4, 4));
        Map<String, ComboBox<String>> soundChoices = new HashMap<>();
        Map<String, byte[]> imported = new HashMap<>();
        ComboBox<String> icon = new ComboBox<>();
        Map<String, CheckBox> contents = new java.util.LinkedHashMap<>();
        Map<String, CheckBox> vanillaMembership = new java.util.LinkedHashMap<>(), customMembership = new java.util.LinkedHashMap<>();
        InteractionEditor interactionEditor = old != null && old.isContent() ? new InteractionEditor(project, old) : null;
        TextArea guiBody = new TextArea(old != null && type.equals("gui") ? project.gui(old).body() : "");
        TextField guiClose = new TextField(old != null && type.equals("gui") ? project.gui(old).closeLabel() : "Close");
        Map<String, TextField> blockFields = new java.util.LinkedHashMap<>();
        CheckBox sticky = new CheckBox("Honey-like sticky sides (slows sliding entities)");
        TabPane[] editSections = new TabPane[1];
        if (old != null || type.equals("tab")) {
            TabPane tabs = new TabPane(); tabs.getStyleClass().add("editor-tabs"); editSections[0] = tabs;
            tabs.setPrefHeight(450); tabs.setMinHeight(400);
            Tab nameTab = new Tab("Name", form); nameTab.setClosable(false); tabs.getTabs().add(nameTab);
            if (type.equals("tab")) {
                VBox tabSettings = new VBox(10, new Label("Choose an icon and the items and blocks to show."));
                icon.getItems().add("Default diamond");
                for (ModProject.Entry entry : project.entries()) if (entry.isContent()) {
                    icon.getItems().add(entry.id());
                    CheckBox check = new CheckBox(entry.name() + " (" + entry.id() + ")");
                    if (old != null) check.setSelected(project.creativeTab(old).contents().contains(entry.id()));
                    contents.put(entry.id(), check);
                }
                String current = old == null ? "" : project.creativeTab(old).icon();
                icon.setValue(current.isEmpty() ? "Default diamond" : current);
                tabSettings.getChildren().addAll(new Label("Icon"), icon, new Label("Contents"));
                if (contents.isEmpty()) tabSettings.getChildren().add(new Label("Add items or blocks first, then edit this tab to include them."));
                else tabSettings.getChildren().addAll(contents.values());
                tabSettings.setPadding(new Insets(12));
                ScrollPane scroll = new ScrollPane(tabSettings); scroll.setFitToWidth(true); scroll.setPrefViewportHeight(250);
                Tab settingsTab = new Tab("Creative tab", scroll); settingsTab.setClosable(false); tabs.getTabs().add(settingsTab);
            } else if (type.equals("gui")) {
                guiBody.setPromptText("Text shown in the Minecraft screen"); guiBody.setWrapText(true); guiBody.setPrefRowCount(8);
                Label info = new Label("Create an informational screen with a title, text and a close button. This screen has no inventory slots."); info.setWrapText(true);
                VBox guiForm = new VBox(10, info, new Label("Screen text"), guiBody, new Label("Close button label"), guiClose); guiForm.setPadding(new Insets(12));
                Tab guiTab = new Tab("Screen", guiForm); guiTab.setClosable(false); tabs.getTabs().add(guiTab);
            } else {
                if (type.equals("block")) {
                    var a = project.blockAttributes(old);
                    VBox attributes = new VBox(10); attributes.setPadding(new Insets(12));
                    String[] labels = {"Hardness (0–10000)", "Blast resistance (0–1000000)", "Slipperiness / friction (0–1)", "Movement speed multiplier (0–5)", "Mining speed multiplier (0.01–100)"};
                    float[] values = {a.hardness(), a.resistance(), a.friction(), a.speed(), a.breakSpeed()};
                    for (int i = 0; i < labels.length; i++) {
                        TextField field = new TextField(Float.toString(values[i])); field.setMaxWidth(180);
                        blockFields.put(labels[i], field); attributes.getChildren().addAll(new Label(labels[i]), field);
                    }
                    sticky.setSelected(a.sticky()); attributes.getChildren().add(sticky);
                    Label explanation = new Label("Hardness sets base mining time; mining speed multiplies player/tool progress independently (1 is normal). Higher slipperiness keeps more momentum (0.6 is normal). Movement speed below 1 slows walking. Sticky sides slow sliding like honey, but do not pull blocks with pistons. Blast resistance is separate."); explanation.setWrapText(true);
                    attributes.getChildren().add(explanation);
                    ScrollPane attributeScroll = new ScrollPane(attributes); attributeScroll.setFitToWidth(true);
                    Tab attributesTab = new Tab("Attributes", attributeScroll); attributesTab.setClosable(false); tabs.getTabs().add(attributesTab);
                }
                try { tabs.getTabs().add(createPaintTab(old)); }
                catch (IOException ex) { showError("Could not open texture editor", ex.getMessage()); }
                VBox soundForm = new VBox(10);
                Label info = new Label(type.equals("item") ? "Choose a sound for right-click use." : "Choose a sound for each block action.");
                soundForm.getChildren().add(info);
                List<String> events = type.equals("item") ? List.of("use") : List.of("break", "step", "place", "hit", "fall");
                Map<String, String> current = project.sounds(old);
                for (String key : events) {
                    ComboBox<String> choice = new ComboBox<>();
                    choice.getItems().addAll("Default", "Custom audio", "minecraft:block.stone.break", "minecraft:block.stone.step", "minecraft:block.wood.break", "minecraft:block.wood.place", "minecraft:block.glass.break", "minecraft:block.note_block.harp", "minecraft:entity.player.levelup", "minecraft:entity.experience_orb.pickup", "minecraft:entity.baby_cat.ambient", "minecraft:entity.generic.explode");
                    String value = current.get(key);
                    if (value != null && !value.equals("custom") && !choice.getItems().contains(value)) choice.getItems().add(value);
                    choice.setValue(value == null ? "Default" : value.equals("custom") ? "Custom audio" : value);
                    choice.setPrefWidth(260); soundChoices.put(key, choice);
                    Button chooseAudio = new Button("Import audio…");
                    chooseAudio.setOnAction(event -> {
                        FileChooser chooser = new FileChooser(); chooser.setTitle("Choose audio for " + key);
                        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Audio files", "*.mp3", "*.wav", "*.ogg", "*.flac", "*.m4a", "*.MP3", "*.WAV", "*.OGG"));
                        File file = chooser.showOpenDialog(stage);
                        if (file == null) return;
                        try { imported.put(key, AudioImport.convert(file.toPath())); choice.setValue("Custom audio"); chooseAudio.setText("Imported: " + file.getName()); }
                        catch (IOException ex) { showError("Could not import audio", ex.getMessage()); }
                    });
                    HBox row = new HBox(8, new Label(key.substring(0,1).toUpperCase() + key.substring(1)), choice, chooseAudio);
                    row.setAlignment(Pos.CENTER_LEFT); soundForm.getChildren().add(row);
                }
                Label note = new Label("MP3, WAV, OGG and more are converted to mono Ogg Vorbis. Maximum 60 seconds / 20 MB."); note.setWrapText(true);
                soundForm.getChildren().add(note); soundForm.setPadding(new Insets(12));
                Tab soundTab = new Tab("Sound", soundForm); soundTab.setClosable(false); tabs.getTabs().add(soundTab);
                ScrollPane rulesScroll = new ScrollPane(interactionEditor); rulesScroll.setFitToWidth(true); rulesScroll.setPrefViewportHeight(300);
                Tab rulesTab = new Tab("Interactions", rulesScroll); rulesTab.setClosable(false); tabs.getTabs().add(rulesTab);
                VBox membership = new VBox(8, new Label("Choose one or more Creative tabs:")); membership.setPadding(new Insets(12));
                for (String id : ModProject.VANILLA_TABS) {
                    CheckBox box = new CheckBox("Minecraft: " + id.replace('_', ' ')); box.setSelected(project.vanillaTabs(old).contains(id)); vanillaMembership.put(id, box); membership.getChildren().add(box);
                }
                for (ModProject.Entry e : project.entries()) if (e.type().equals("tab")) {
                    CheckBox box = new CheckBox("Custom: " + e.name()); box.setSelected(project.creativeTab(e).contents().contains(old.id())); customMembership.put(e.id(), box); membership.getChildren().add(box);
                }
                ScrollPane membershipScroll = new ScrollPane(membership); membershipScroll.setFitToWidth(true); membershipScroll.setPrefViewportHeight(300);
                Tab membershipTab = new Tab("Creative tabs", membershipScroll); membershipTab.setClosable(false); tabs.getTabs().add(membershipTab);
            }
            pane.setContent(tabs);
        } else pane.setContent(form);
        pane.setPrefWidth(650);
        ((Button) pane.lookupButton(accept)).addEventFilter(ActionEvent.ACTION, event -> {
            try {
                if (old != null && !editSnapshot.equals(project.editorSnapshot())) throw new IOException("Another editor changed the project. Copy any needed edits, then close and reopen this tab to avoid overwriting newer settings.");
                project.validateName(type, old, name.getText());
                ModProject.BlockAttributes attributes = null;
                if (!blockFields.isEmpty()) {
                    try {
                        var fields = new ArrayList<>(blockFields.values());
                        attributes = new ModProject.BlockAttributes(Float.parseFloat(fields.get(0).getText().trim()), Float.parseFloat(fields.get(1).getText().trim()), Float.parseFloat(fields.get(2).getText().trim()), Float.parseFloat(fields.get(3).getText().trim()), Float.parseFloat(fields.get(4).getText().trim()), sticky.isSelected());
                    } catch (NumberFormatException ex) { throw new IOException("Enter a number for each block attribute."); }
                }
                if (old != null && !confirmPainterClose(old.id())) { event.consume(); return; }
                if (attributes != null) project.validateBlockAttributes(old, attributes);
                Map<String, String> choices = new HashMap<>();
                for (var c : soundChoices.entrySet()) if (!c.getValue().getValue().equals("Default")) choices.put(c.getKey(), c.getValue().getValue().equals("Custom audio") ? "custom" : c.getValue().getValue());
                Map<String, byte[]> usedImports = new HashMap<>();
                imported.forEach((key, value) -> { if ("custom".equals(choices.get(key))) usedImports.put(key, value); });
                if (old != null && old.isContent()) {
                    List<ModProject.Interaction> rules = interactionEditor.collect();
                    Map<String, byte[]> ruleImports = interactionEditor.imports();
                    for (ModProject.Interaction r : rules) if (r.action().equals("sound") && r.target().equals("custom")) {
                        choices.put(r.slot(), "custom");
                        if (ruleImports.containsKey(r.slot())) usedImports.put(r.slot(), ruleImports.get(r.slot()));
                    }
                    List<String> vanilla = new ArrayList<>(), custom = new ArrayList<>();
                    vanillaMembership.forEach((id, box) -> { if (box.isSelected()) vanilla.add(id); });
                    customMembership.forEach((id, box) -> { if (box.isSelected()) custom.add(id); });
                    project.setSounds(old, choices, usedImports);
                    project.setInteractions(old, rules);
                    project.setMembership(old, vanilla, custom);
                    if (attributes != null) project.setBlockAttributes(old, attributes);
                }
                if (old != null && type.equals("gui")) project.validateGui(old, new ModProject.GuiConfig(guiBody.getText().replace("\r\n", "\n"), guiClose.getText().trim()));
                ModProject.Entry selected = old == null ? project.add(type, name.getText()) : project.rename(old, name.getText());
                if (old != null && type.equals("gui")) project.setGui(selected, new ModProject.GuiConfig(guiBody.getText().replace("\r\n", "\n"), guiClose.getText().trim()));
                if (preset != null) project.setBlockAttributes(selected, preset);
                if (type.equals("tab")) {
                    List<String> ids = new ArrayList<>(); contents.forEach((id, check) -> { if (check.isSelected()) ids.add(id); });
                    project.setCreativeTab(selected, "Default diamond".equals(icon.getValue()) ? "" : icon.getValue(), ids);
                }
                list.getItems().setAll(project.entries());
                list.getSelectionModel().select(selected);
                updatePainterTitle(selected.id());
                Tab previewTab = previews.get(selected.id()); if (previewTab != null) { previewTab.setText(selected.name() + " — Preview"); ((Runnable) previewTab.getUserData()).run(); }
                if (old != null) { touchedEditors.remove(old.id()); painters.remove(old.id()); Tab editor = editors.remove(old.id()); workspaceTabs.getTabs().remove(editor); }
                status.setText("Unsaved changes — choose Save changes or Build Fabric JAR.");
            } catch (IOException ex) { event.consume(); showError("Check the settings", ex.getMessage()); }
        });
        if (old == null) {
            dialog.setOnShown(event -> Platform.runLater(() -> { name.requestFocus(); name.selectAll(); }));
            dialog.showAndWait();
        } else {
            String id = old.id();
            Button home = homeButton(); home.setStyle(home.getStyle() + "-fx-text-fill: #252b34;"); pane.setGraphic(home);
            Tab tab = new Tab(old.name() + " — Edit");
            pane.setMinHeight(530);
            ScrollPane scroll = new ScrollPane(pane); scroll.setFitToWidth(true); scroll.setFitToHeight(true);
            tab.setContent(scroll); editors.put(id, tab);
            pane.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_PRESSED, event -> { if (!inside(event.getTarget(), home) && editSections[0].getSelectionModel().getSelectedItem() != null && inside(event.getTarget(), editSections[0].getSelectionModel().getSelectedItem().getContent()) && (painters.get(id) == null || !inside(event.getTarget(), painters.get(id).editor().content()))) { touchedEditors.add(id); tab.setText(old.name() + " — Edit *"); } });
            pane.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED, event -> {
                if (!inside(event.getTarget(), home) && (painters.get(id) == null || !inside(event.getTarget(), painters.get(id).editor().content())) && event.getCode() != javafx.scene.input.KeyCode.TAB && event.getCode() != javafx.scene.input.KeyCode.ESCAPE) { touchedEditors.add(id); tab.setText(old.name() + " — Edit *"); }
            });
            ((Button)pane.lookupButton(ButtonType.CANCEL)).setOnAction(event -> {
                if (confirmEditorClose(id) && confirmPainterClose(id)) { touchedEditors.remove(id); painters.remove(id); editors.remove(id); workspaceTabs.getTabs().remove(tab); }
            });
            tab.setOnCloseRequest(event -> { if (!confirmEditorClose(id) || !confirmPainterClose(id)) event.consume(); });
            tab.setOnClosed(event -> { touchedEditors.remove(id); painters.remove(id); editors.remove(id); });
            workspaceTabs.getTabs().add(tab); workspaceTabs.getSelectionModel().select(tab);
            applyTheme();
        }
    }
    private static boolean inside(javafx.event.EventTarget target, javafx.scene.Node ancestor) {
        for (javafx.scene.Node n = target instanceof javafx.scene.Node node ? node : null; n != null; n = n.getParent()) if (n == ancestor) return true;
        return false;
    }
    private boolean confirmEditorClose(String id) {
        if (!touchedEditors.contains(id)) return true;
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, "Discard unapplied changes in this editor?", ButtonType.YES, ButtonType.CANCEL);
        alert.initOwner(stage); alert.setTitle("Unapplied changes"); alert.setHeaderText("Close editor");
        return alert.showAndWait().filter(ButtonType.YES::equals).isPresent();
    }

    private boolean saveProject() {
        if (project == null) return true;
        if (!touchedEditors.isEmpty()) {
            String id = touchedEditors.iterator().next(); returnToWorkspace(); workspaceTabs.getSelectionModel().select(editors.get(id));
            showError("Unapplied editor changes", "Apply or discard the changes in this editor before saving, building, or playing.");
            return false;
        }
        for (Painter painter : List.copyOf(painters.values())) {
            if (painter.editor().isDirty() && !painter.editor().save()) return false;
        }
        try {
            project.save();
            status.setText("Saved " + project.name() + ".");
            return true;
        } catch (IOException ex) { showError("Could not save", ex.getMessage()); return false; }
    }
    private boolean confirmLeave() {
        if (building) { showError("Build in progress", "Wait for the Fabric build to finish."); return false; }
        boolean unsavedPainter = painters.values().stream().anyMatch(p -> p.editor().isDirty());
        if (project == null || (!project.isDirty() && !unsavedPainter && touchedEditors.isEmpty())) return true;
        ButtonType save = new ButtonType("Save", ButtonBar.ButtonData.YES);
        ButtonType discard = new ButtonType("Discard", ButtonBar.ButtonData.NO);
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, "Save your changes before leaving this project?", save, discard, ButtonType.CANCEL);
        alert.initOwner(stage);
        alert.setTitle("Unsaved changes");
        alert.setHeaderText("Unsaved changes");
        Optional<ButtonType> choice = alert.showAndWait();
        if (choice.isEmpty() || choice.get().equals(ButtonType.CANCEL)) return false;
        return choice.get().equals(discard) || saveProject();
    }
    private void playProject() {
        if (building || playing.get() || project == null || !saveProject()) return;
        Path folder = project.root();
        playing.set(true);
        status.setText("Launching isolated Minecraft test… First launch may download files.");
        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                FabricPlayer.play(folder, line -> {
                    if (line.contains("Created window using SDL")) Platform.runLater(() ->
                            status.setText("Minecraft test is open. Changes appear after restarting it."));
                });
                return null;
            }
        };
        task.setOnSucceeded(event -> { playing.set(false); status.setText("Minecraft test closed."); });
        task.setOnFailed(event -> {
            playing.set(false);
            status.setText("Minecraft test failed; your project is saved.");
            Throwable error = task.getException();
            if (stage.isShowing()) showError("Could not launch Minecraft test", error == null ? "Unknown error" : error.getMessage());
        });
        Thread thread = new Thread(task, "modmaker-fabric-play");
        thread.setDaemon(true);
        thread.start();
    }

    private void buildProject() {
        if (building || playing.get() || !saveProject()) return;
        Path folder = project.root();
        building = true;
        root.getCenter().setDisable(true);
        status.setText("Building Fabric mod… The first build may take a while.");
        Task<Path> task = new Task<>() {
            @Override protected Path call() throws Exception { return FabricBuilder.build(folder); }
        };
        task.setOnSucceeded(event -> {
            building = false; root.getCenter().setDisable(false);
            status.setText("Built: " + task.getValue());
            Alert done = new Alert(Alert.AlertType.INFORMATION);
            done.initOwner(stage);
            done.setTitle("Fabric mod built");
            done.setHeaderText("Your Fabric JAR is ready");
            done.setContentText("Mod JAR:\n" + task.getValue() + "\n\nUse Minecraft 26.3 with matching Fabric Loader and Fabric API.");
            done.showAndWait();
        });
        task.setOnFailed(event -> {
            building = false; root.getCenter().setDisable(false);
            Throwable error = task.getException();
            status.setText("Build failed; your project is still saved.");
            showError("Could not build Fabric mod", error == null ? "Unknown error" : error.getMessage());
        });
        Thread thread = new Thread(task, "modmaker-fabric-build");
        thread.setDaemon(true);
        thread.start();
    }
    private void showError(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.initOwner(stage); alert.setTitle(title); alert.setHeaderText(title);
        if (message != null && message.length() > 600) {
            TextArea details = new TextArea(message);
            details.setEditable(false); details.setWrapText(true); details.setPrefSize(650, 300);
            alert.getDialogPane().setContent(details);
        } else alert.setContentText(message);
        alert.showAndWait();
    }

    public static class FxLauncher extends Application {
        @Override public void start(Stage stage) { new ModMakerApplication().start(stage); }
    }
    public static void main(String[] args) { Application.launch(FxLauncher.class, args); }
}
