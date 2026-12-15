package com.modmaker.modmaker;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/** Adds only Mod Maker-owned code and resources to the generated project. */
final class SoundAndTabGenerator {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static String quote(String s) { return JSON.toJson(s); }
    static void apply(Map<String, byte[]> files, String codePath, String modId, List<ModProject.Entry> entries,
                      Map<String, Map<String, String>> sounds, Map<String, ModProject.CreativeTab> tabs, Map<String, List<String>> vanillaTabs, boolean hadAudio) {
        JsonObject definitions = new JsonObject();
        StringBuilder registerSounds = new StringBuilder(), blockCases = new StringBuilder(), itemCases = new StringBuilder(), registerTabs = new StringBuilder();
        for (var e : entries) {
            Map<String, String> selections = sounds.getOrDefault(e.id(), Map.of());
            for (var choice : selections.entrySet()) if (choice.getValue().equals("custom")) {
                String key = e.id() + "_" + choice.getKey();
                JsonObject definition = new JsonObject(); JsonArray arr = new JsonArray(); arr.add(modId + ":modmaker/" + key); definition.add("sounds", arr); definitions.add("modmaker." + key, definition);
                registerSounds.append("        registerSound(").append(quote("modmaker." + key)).append(");\n");
            }
            if (e.type().equals("item") && selections.containsKey("use"))
                itemCases.append("            case ").append(quote(e.id())).append(" -> sound(").append(quote(ref(modId, e.id(), "use", selections.get("use")))).append(");\n");
            if (e.type().equals("block") && !selections.isEmpty()) {
                String[] events = {"break", "step", "place", "hit", "fall"};
                String[] getters = {"getBreakSound", "getStepSound", "getPlaceSound", "getHitSound", "getFallSound"};
                blockCases.append("            case ").append(quote(e.id())).append(" -> new net.minecraft.world.level.block.SoundType(1.0f, 1.0f");
                for (int i=0; i<events.length; i++) {
                    String val = selections.get(events[i]);
                    blockCases.append(", ").append(val == null ? "net.minecraft.world.level.block.SoundType.STONE." + getters[i] + "()" : "sound(" + quote(ref(modId,e.id(),events[i],val)) + ")");
                }
                blockCases.append(");\n");
            }
            if (e.type().equals("tab")) {
                var tab = tabs.getOrDefault(e.id(), new ModProject.CreativeTab("", List.of()));
                String icon = tab.icon().isEmpty() ? "net.minecraft.world.item.Items.DIAMOND" : "item(" + quote(tab.icon()) + ")";
                registerTabs.append("        net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.CREATIVE_MODE_TAB, net.minecraft.resources.Identifier.fromNamespaceAndPath(")
                    .append(quote(modId)).append(", ").append(quote(e.id())).append("), net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab.builder()")
                    .append(".title(net.minecraft.network.chat.Component.literal(").append(quote(e.name())).append("))")
                    .append(".icon(() -> new net.minecraft.world.item.ItemStack(").append(icon).append("))")
                    .append(".displayItems((parameters, output) -> { ");
                for (String id : tab.contents()) registerTabs.append("output.accept(item(").append(quote(id)).append(")); ");
                registerTabs.append("}).build());\n");
            }
        }
        if (definitions.size() > 0 || hadAudio) files.put("src/main/resources/assets/" + modId + "/sounds.json", (JSON.toJson(definitions) + "\n").getBytes(StandardCharsets.UTF_8));
        if (registerSounds.isEmpty() && blockCases.isEmpty() && itemCases.isEmpty() && registerTabs.isEmpty() && vanillaTabs.isEmpty()) return;
        String code = new String(files.get(codePath), StandardCharsets.UTF_8);
        code = code.replace("    public static void initialize() {\n", "    public static void initialize() {\n" + registerSounds);
        int start = code.indexOf("    public static void initialize() {");
        int end = code.indexOf("    }\n    private static void registerItem", start);
        if (end < 0) throw new IllegalStateException("Unexpected content generator format");
        code = code.substring(0, end) + registerTabs + code.substring(end);
        if (!blockCases.isEmpty()) code = code.replace(".strength(1.5f, 6.0f).setId(blockKey)", ".strength(1.5f, 6.0f).sound(blockSound(name)).setId(blockKey)");
        if (!itemCases.isEmpty()) code = code.replace("new Item(new Item.Properties().setId(key))", "new SoundItem(new Item.Properties().setId(key), name)");
        StringBuilder helper = new StringBuilder();
        if (!vanillaTabs.isEmpty()) {
            code = code.replace("CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(tab -> tab.accept(item));", "addVanillaTabs(name, item, \"ingredients\");");
            code = code.replace("CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.BUILDING_BLOCKS).register(tab -> tab.accept(item));", "addVanillaTabs(name, item, \"building_blocks\");");
            helper.append("    private static void addVanillaTabs(String name, Item item, String defaultTab) {\n        String[] tabs = switch(name) {\n");
            for (var e : entries) if (!e.type().equals("tab") && vanillaTabs.containsKey(e.id())) {
                helper.append("            case ").append(quote(e.id())).append(" -> new String[] {");
                for (String t : vanillaTabs.get(e.id())) helper.append(quote(t)).append(",");
                helper.append("};\n");
            }
            helper.append("            default -> new String[] {defaultTab};\n        };\n        for (String id : tabs) CreativeModeTabEvents.modifyOutputEvent(ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.fromNamespaceAndPath(\"minecraft\", id))).register(output -> output.accept(item));\n    }\n");
        }
        if (!registerTabs.isEmpty()) helper.append("    private static net.minecraft.world.item.Item item(String id) { return BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath(").append(quote(modId)).append(", id)); }\n");
        if (!registerSounds.isEmpty()) helper.append("    private static void registerSound(String name) { Identifier id = Identifier.fromNamespaceAndPath(").append(quote(modId)).append(", name); Registry.register(BuiltInRegistries.SOUND_EVENT, id, net.minecraft.sounds.SoundEvent.createVariableRangeEvent(id)); }\n");
        if (!itemCases.isEmpty() || !blockCases.isEmpty()) helper.append("    private static net.minecraft.sounds.SoundEvent sound(String id) { return java.util.Objects.requireNonNull(BuiltInRegistries.SOUND_EVENT.getValue(Identifier.parse(id)), \"Unknown sound: \" + id); }\n");
        if (!blockCases.isEmpty()) helper.append("    private static net.minecraft.world.level.block.SoundType blockSound(String name) { return switch(name) {\n").append(blockCases).append("            default -> net.minecraft.world.level.block.SoundType.STONE;\n        }; }\n");
        if (!itemCases.isEmpty()) helper.append("    private static class SoundItem extends Item {\n        private final String name;\n        SoundItem(Item.Properties properties, String name) { super(properties); this.name = name; }\n        @Override public net.minecraft.world.InteractionResult use(net.minecraft.world.level.Level level, net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand) {\n            net.minecraft.sounds.SoundEvent event = switch(name) {\n").append(itemCases).append("                default -> null;\n            };\n            if (event == null) return super.use(level, player, hand);\n            if (!level.isClientSide()) level.playSound(null, player.blockPosition(), event, net.minecraft.sounds.SoundSource.PLAYERS, 1.0f, 1.0f);\n            return net.minecraft.world.InteractionResult.SUCCESS;\n        }\n    }\n");
        int closing = code.lastIndexOf('}');
        code = code.substring(0, closing) + helper + code.substring(closing);
        files.put(codePath, code.getBytes(StandardCharsets.UTF_8));
    }
    private static String ref(String modId, String id, String event, String value) { return value.equals("custom") ? modId + ":modmaker." + id + "_" + event : value; }
}
