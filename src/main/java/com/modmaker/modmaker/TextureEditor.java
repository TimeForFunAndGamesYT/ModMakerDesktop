package com.modmaker.modmaker;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.*;
import javafx.scene.image.WritableImage;
import javafx.scene.input.MouseButton;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import java.io.File;
import java.io.IOException;

/** Embedded painter: edits stay local until saved. */
final class TextureEditor {
    private static final int VIEW = 480;
    private final PixelTexture texture;
    private final Canvas canvas = new Canvas(VIEW, VIEW);
    private final ColorPicker color = new ColorPicker(Color.web("#e64555"));
    private final ToggleGroup tools = new ToggleGroup();
    private final Button undo = new Button("Undo");
    private final Label dimensions = new Label();
    private final Label heading = new Label();
    private int lastX = -1, lastY = -1;
    private boolean dirty;
    private final Window owner;
    private final SaveTexture save;
    private final Runnable changed;
    private final ScrollPane content;
    private enum Tool { PENCIL, PICK, FILL, ERASER }
    @FunctionalInterface interface SaveTexture { void save(byte[] png) throws IOException; }

    TextureEditor(Window owner, String name, byte[] initial, SaveTexture save, Runnable changed) throws IOException {
        this.owner = owner; this.save = save; this.changed = changed;
        texture = new PixelTexture(initial);
        setName(name);
        heading.setStyle("-fx-font-size: 16px; -fx-font-weight: bold;");
        ToggleButton pencil = tool("Pencil", Tool.PENCIL);
        pencil.setSelected(true);
        HBox toolbar = new HBox(8, pencil, tool("Eyedropper", Tool.PICK), tool("Fill", Tool.FILL), tool("Eraser", Tool.ERASER), undo, color);
        toolbar.getStyleClass().add("painter-toolbar");
        toolbar.setAlignment(Pos.CENTER_LEFT);
        color.setTooltip(new Tooltip("Choose paint color (including opacity)"));
        undo.setTooltip(new Tooltip("Undo the last stroke, fill, or PNG import"));
        undo.setOnAction(e -> { if (texture.canUndo()) { texture.undo(); markDirty(); redraw(); } });
        Button choose = new Button("Choose PNG…");
        choose.setOnAction(e -> {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Choose a texture PNG");
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PNG images", "*.png", "*.PNG"));
            File file = chooser.showOpenDialog(owner);
            if (file != null) load(file);
        });
        Label hint = new Label("Start with a transparent 16 × 16 canvas, or drop a square PNG here. Drag to paint. Undo also reverses an import.");
        hint.setWrapText(true);
        canvas.setOnDragOver(event -> {
            if (event.getDragboard().hasFiles()) event.acceptTransferModes(TransferMode.COPY);
            event.consume();
        });
        canvas.setOnDragDropped(event -> {
            boolean ok = false;
            if (event.getDragboard().hasFiles()) {
                var files = event.getDragboard().getFiles();
                if (files.size() == 1) ok = load(files.get(0));
                else error("Drop exactly one PNG file at a time.");
            }
            event.setDropCompleted(ok); event.consume();
        });
        // Wheel/trackpad gestures over the drawing surface must not reach either enclosing scroll pane.
        canvas.addEventFilter(javafx.scene.input.ScrollEvent.ANY, javafx.event.Event::consume);
        canvas.setOnMousePressed(event -> {
            if (event.getButton() != MouseButton.PRIMARY) return;
            int x = coordinate(event.getX()), y = coordinate(event.getY());
            if (x < 0 || y < 0) return;
            Tool tool = selected();
            if (tool == Tool.PICK) { color.setValue(fromArgb(texture.get(x, y))); return; }
            texture.checkpoint();
            if (tool == Tool.FILL) texture.fill(x, y, argb(color.getValue()));
            else texture.set(x, y, tool == Tool.ERASER ? 0 : argb(color.getValue()));
            lastX = x; lastY = y; markDirty(); redraw(); event.consume();
        });
        canvas.setOnMouseDragged(event -> {
            if (!event.isPrimaryButtonDown() || lastX < 0 || (selected() != Tool.PENCIL && selected() != Tool.ERASER)) return;
            int x = coordinate(event.getX()), y = coordinate(event.getY());
            if (x < 0 || y < 0) { lastX = -1; event.consume(); return; }
            texture.line(lastX, lastY, x, y, selected() == Tool.ERASER ? 0 : argb(color.getValue()));
            lastX = x; lastY = y; markDirty(); redraw(); event.consume();
        });
        canvas.setOnMouseReleased(event -> { lastX = -1; lastY = -1; });
        Button apply = new Button("Save texture and project");
        apply.getStyleClass().add("primary-button");
        apply.setOnAction(e -> save());
        dimensions.getStyleClass().add("muted-label"); hint.getStyleClass().add("muted-label");
        VBox body = new VBox(12, heading, toolbar, canvas, new HBox(12, choose, dimensions), hint, apply);
        body.getStyleClass().add("painter-body");
        body.setPadding(new Insets(20));
        content = new ScrollPane(body);
        content.setFitToWidth(true);
        content.setPannable(false);
        redraw();
    }
    ScrollPane content() { return content; }
    void setName(String name) { heading.setText("Paint " + name + "  •  Drop a square PNG onto the canvas"); }
    boolean isDirty() { return dirty; }
    private void markDirty() { dirty = true; changed.run(); }
    boolean save() {
        try { save.save(texture.png()); dirty = false; changed.run(); return true; }
        catch (IOException ex) { error(ex.getMessage()); return false; }
    }
    private ToggleButton tool(String text, Tool value) {
        ToggleButton button = new ToggleButton(text); button.setUserData(value); button.setToggleGroup(tools); return button;
    }
    private Tool selected() { return tools.getSelectedToggle() == null ? Tool.PENCIL : (Tool) tools.getSelectedToggle().getUserData(); }
    private int coordinate(double c) { return c < 0 || c >= VIEW ? -1 : Math.min(texture.size()-1, (int)(c * texture.size() / VIEW)); }
    private boolean load(File file) {
        try { texture.loadFile(file.toPath()); markDirty(); redraw(); return true; }
        catch (IOException ex) { error(ex.getMessage()); return false; }
    }
    private void redraw() {
        GraphicsContext g = canvas.getGraphicsContext2D();
        int check = 20;
        for (int y = 0; y < VIEW; y += check) for (int x = 0; x < VIEW; x += check) {
            g.setFill(((x / check + y / check) % 2 == 0) ? Color.web("#dddddd") : Color.web("#a8a8a8"));
            g.fillRect(x, y, check, check);
        }
        int n = texture.size();
        WritableImage image = new WritableImage(n, n);
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) image.getPixelWriter().setArgb(x, y, texture.get(x, y));
        g.setImageSmoothing(false); g.drawImage(image, 0, 0, VIEW, VIEW);
        if (n <= 32) {
            g.setStroke(Color.rgb(25, 25, 25, 0.24)); g.setLineWidth(1);
            for (int i = 0; i <= n; i++) { double p = (double)i * VIEW / n; g.strokeLine(p, 0, p, VIEW); g.strokeLine(0, p, VIEW, p); }
        }
        undo.setDisable(!texture.canUndo());
        dimensions.setText(n + " × " + n + " pixels");
    }
    private static int argb(Color c) {
        return ((int)Math.round(c.getOpacity()*255) << 24) | ((int)Math.round(c.getRed()*255) << 16)
                | ((int)Math.round(c.getGreen()*255) << 8) | (int)Math.round(c.getBlue()*255);
    }
    private static Color fromArgb(int c) {
        return Color.rgb((c >>> 16) & 255, (c >>> 8) & 255, c & 255, ((c >>> 24) & 255) / 255.0);
    }
    private void error(String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR, message, ButtonType.OK);
        alert.initOwner(owner); alert.setHeaderText("Could not use texture"); alert.showAndWait();
    }
}
