package com.modmaker.modmaker;

import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import java.io.File;
import java.io.IOException;
import java.util.*;

/** Dialog-local rules: cancel never changes the project. */
final class InteractionEditor extends VBox {
    private final ModProject project;
    private final ModProject.Entry entry;
    private final VBox rows = new VBox(10);
    private final Map<String, byte[]> imports = new HashMap<>();
    private final List<Row> editors = new ArrayList<>();
    InteractionEditor(ModProject project, ModProject.Entry entry) {
        super(8); this.project = project; this.entry = entry; setPadding(new Insets(10));
        Label hint = new Label("Rules run in order. Item, message and effect actions affect the player; Break targets the clicked block. Place uses the adjacent space. Keys work while holding the item or looking at the block. Type Minecraft IDs where needed."); hint.setWrapText(true);
        Button add = new Button("+ Add rule"); add.setOnAction(e -> addRow(null));
        getChildren().addAll(hint, add, rows);
        for (var rule : project.interactions(entry)) addRow(rule);
    }
    private void addRow(ModProject.Interaction existing) {
        if (editors.size() >= 32) return;
        Row row = new Row(existing); editors.add(row); rows.getChildren().add(row.box);
    }
    List<ModProject.Interaction> collect() throws IOException {
        List<ModProject.Interaction> result = new ArrayList<>();
        for (Row r : editors) {
            String action = switch (r.action.getValue()) { case "Play Sound" -> "sound"; case "Place Block" -> "place"; case "Remove Item" -> "remove"; case "Give Item" -> "give"; case "Show Message" -> "message"; case "Apply Effect" -> "effect"; case "Break Clicked Block" -> "break_block"; case "Heal Player" -> "heal"; case "Give Experience" -> "experience"; case "Open GUI" -> "open_gui"; default -> throw new IOException("Choose an action."); };
            String trigger = switch (r.trigger.getValue()) { case "Right-click" -> "click"; case "Shift-right-click" -> "shift_click"; case "Key press" -> "key"; case "Block placement" -> "placed"; case "Left-click block" -> "attack_block"; default -> throw new IOException("Choose a trigger."); };
            String target = (r.target.isEditable() ? r.target.getEditor().getText() : r.target.getValue());
            if (target == null || target.isBlank()) throw new IOException("Choose an action target. Create a GUI first if needed.");
            target = target.trim();
            if (target.equals("Custom audio")) target = "custom";
            if (action.equals("break_block")) target = "clicked_block";
            if (action.equals("heal") || action.equals("experience")) target = "self";
            result.add(new ModProject.Interaction(r.slot, trigger, action, target, r.quantity.getValue(), r.key.getValue()));
        }
        project.validateInteractions(entry, result); return result;
    }
    Map<String, byte[]> imports() { return Map.copyOf(imports); }
    private final class Row {
        final String slot;
        final VBox box = new VBox(6);
        final ComboBox<String> trigger = new ComboBox<>(), action = new ComboBox<>(), target = new ComboBox<>(), key = new ComboBox<>();
        final Spinner<Integer> quantity = new Spinner<>(1,64,1);
        final Button importButton = new Button("Import audio…");
        Row(ModProject.Interaction rule) {
            slot = rule == null ? "i" + UUID.randomUUID().toString().replace("-", "").substring(0,12) : rule.slot();
            trigger.getItems().addAll("Right-click", "Shift-right-click", "Key press", "Left-click block"); if (entry.type().equals("block")) trigger.getItems().add("Block placement");
            action.getItems().addAll("Play Sound", "Place Block", "Remove Item", "Give Item", "Show Message", "Apply Effect", "Break Clicked Block", "Heal Player", "Give Experience", "Open GUI");
            for (char c='A'; c<='Z'; c++) key.getItems().add(String.valueOf(c));
            key.setValue(rule == null ? "G" : rule.key()); quantity.setEditable(false); quantity.setPrefWidth(75);
            if (rule != null) quantity.getValueFactory().setValue(rule.quantity());
            trigger.setValue(rule == null ? "Right-click" : switch(rule.trigger()) { case "shift_click" -> "Shift-right-click"; case "key" -> "Key press"; case "placed" -> "Block placement"; case "attack_block" -> "Left-click block"; default -> "Right-click"; });
            key.setDisable(!"Key press".equals(trigger.getValue()));
            trigger.valueProperty().addListener((obs, previous, value) -> key.setDisable(!"Key press".equals(value)));
            action.setValue(rule == null ? "Play Sound" : switch(rule.action()) { case "place" -> "Place Block"; case "remove" -> "Remove Item"; case "give" -> "Give Item"; case "message" -> "Show Message"; case "effect" -> "Apply Effect"; case "break_block" -> "Break Clicked Block"; case "heal" -> "Heal Player"; case "experience" -> "Give Experience"; case "open_gui" -> "Open GUI"; default -> "Play Sound"; });
            target.setEditable(true);
            action.valueProperty().addListener((obs,a,b) -> refresh(null));
            refresh(rule == null ? null : rule.target());
            importButton.setOnAction(e -> {
                FileChooser chooser = new FileChooser(); chooser.setTitle("Import interaction audio");
                chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Audio", "*.mp3", "*.wav", "*.ogg", "*.flac", "*.m4a", "*.MP3", "*.WAV", "*.OGG"));
                File file = chooser.showOpenDialog(box.getScene().getWindow()); if (file == null) return;
                try { imports.put(slot, AudioImport.convert(file.toPath())); target.setValue("Custom audio"); target.getEditor().setText("Custom audio"); importButton.setText("Audio imported"); }
                catch (IOException ex) { Alert alert = new Alert(Alert.AlertType.ERROR, ex.getMessage(), ButtonType.OK); alert.initOwner(box.getScene().getWindow()); alert.setHeaderText("Could not import audio"); alert.showAndWait(); }
            });
            Button remove = new Button("Remove rule"); remove.setOnAction(e -> { editors.remove(this); rows.getChildren().remove(box); imports.remove(slot); });
            HBox top = new HBox(7, new Label("When"), trigger, new Label("Do"), action, remove);
            HBox bottom = new HBox(7, new Label("Target"), target, importButton, new Label("Count / sec"), quantity, new Label("Key"), key);
            target.setPrefWidth(230); box.getStyleClass().add("interaction-card"); box.getChildren().addAll(top,bottom);
        }
        void refresh(String chosen) {
            String a = action.getValue(); target.getItems().clear();
            if ("Play Sound".equals(a)) target.getItems().addAll("minecraft:block.stone.break", "minecraft:block.wood.place", "minecraft:block.glass.break", "minecraft:block.note_block.harp", "minecraft:entity.player.levelup", "minecraft:entity.experience_orb.pickup", "minecraft:entity.generic.explode", "Custom audio");
            else if ("Apply Effect".equals(a)) target.getItems().addAll("minecraft:speed", "minecraft:strength", "minecraft:regeneration", "minecraft:jump_boost", "minecraft:resistance", "minecraft:poison");
            else if ("Show Message".equals(a)) { target.getItems().add(""); target.setPromptText("Enter a message"); }
            else if ("Break Clicked Block".equals(a)) target.getItems().add("Clicked block");
            else if ("Heal Player".equals(a) || "Give Experience".equals(a)) target.getItems().add("Player");
            else if ("Open GUI".equals(a)) { for (var e : project.entries()) if (e.type().equals("gui")) target.getItems().add(e.id()); }
            else {
                target.getItems().addAll("minecraft:stone", "minecraft:dirt", "minecraft:oak_planks");
                if (!"Place Block".equals(a)) target.getItems().addAll("minecraft:diamond", "minecraft:stick", "minecraft:iron_ingot");
                for (var e : project.entries()) if ("Place Block".equals(a) ? e.type().equals("block") : e.isContent()) target.getItems().add(project.modId() + ":" + e.id());
            }
            if ("custom".equals(chosen)) chosen = "Custom audio";
            if ("clicked_block".equals(chosen)) chosen = "Clicked block";
            if ("self".equals(chosen)) chosen = "Player";
            if (chosen != null && !target.getItems().contains(chosen)) target.getItems().add(chosen);
            target.setValue(chosen == null ? (target.getItems().isEmpty() ? null : target.getItems().get(0)) : chosen);
            target.getEditor().setText(target.getValue() == null ? "" : target.getValue());
            target.setPromptText("Open GUI".equals(a) && target.getItems().isEmpty() ? "Create a GUI first" : "Choose a target");
            target.setEditable(!List.of("Break Clicked Block", "Heal Player", "Give Experience", "Open GUI").contains(a));
            importButton.setDisable(!"Play Sound".equals(a)); quantity.setDisable(!List.of("Remove Item", "Give Item", "Apply Effect", "Heal Player", "Give Experience").contains(a));
        }
    }
}
