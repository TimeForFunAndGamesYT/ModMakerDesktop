package com.modmaker.modmaker;

import com.google.gson.Gson;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** Applies project-owned per-block properties after the other generators. */
final class BlockAttributeGenerator {
    static void apply(Map<String, byte[]> files, String path, Map<String, ModProject.BlockAttributes> attributes) {
        if (attributes.isEmpty()) return;
        String code = new String(files.get(path), StandardCharsets.UTF_8);
        String old = ".strength(1.5f, 6.0f)";
        if (!code.contains(old)) throw new IllegalStateException("Block registration format changed");
        code = code.replace(old, ".strength(blockValue(name, 0), blockValue(name, 1)).friction(blockValue(name, 2)).speedFactor(blockValue(name, 3))");
        boolean placed = code.contains("new InteractionBlock(BlockBehaviour.Properties.of()");
        if (placed) code = code.replace("new InteractionBlock(BlockBehaviour.Properties.of()", "newAttributeBlock(BlockBehaviour.Properties.of()");
        else {
            code = code.replace("new Block(BlockBehaviour.Properties.of()", "newAttributeBlock(BlockBehaviour.Properties.of()");
            code = code.replace(".setId(blockKey)));", ".setId(blockKey), name));");
        }
        StringBuilder helper = new StringBuilder("    private static float blockValue(String name, int field) {\n        float[] values = switch (name) {\n");
        Gson json = new Gson();
        attributes.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e -> {
            var a = e.getValue();
            helper.append("            case ").append(json.toJson(e.getKey())).append(" -> new float[] {")
                .append(a.hardness()).append("f,").append(a.resistance()).append("f,")
                .append(a.friction()).append("f,").append(a.speed()).append("f,")
                .append(a.breakSpeed()).append("f,").append(a.sticky() ? "1f" : "0f").append("};\n");
        });
        helper.append("            default -> new float[] {1.5f, 6.0f, 0.6f, 1.0f, 1.0f, 0f};\n        };\n        return values[field];\n    }\n");
        helper.append("    private static Block newAttributeBlock(BlockBehaviour.Properties properties, String name) { return blockValue(name, 5) != 0 ? new StickyAttributeBlock(properties, name) : new AttributeBlock(properties, name); }\n");
        String common = """
        private final String name;
        @CLASS@(BlockBehaviour.Properties properties, String name) { super(properties); this.name = name; }
        @Override protected float getDestroyProgress(net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.entity.player.Player player, net.minecraft.world.level.BlockGetter level, net.minecraft.core.BlockPos pos) {
            return super.getDestroyProgress(state, player, level, pos) * blockValue(name, 4);
        }
""";
        String placedMethod = """
        @Override public void setPlacedBy(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.entity.LivingEntity entity, net.minecraft.world.item.ItemStack stack) {
            super.setPlacedBy(level, pos, state, entity, stack);
            if (!level.isClientSide() && entity instanceof net.minecraft.world.entity.player.Player player) InteractionRules.run(player, "block", MOD_ID + name, "placed", "", new net.minecraft.world.phys.BlockHitResult(new net.minecraft.world.phys.Vec3(pos.getX()+0.5, pos.getY()+1.0, pos.getZ()+0.5), net.minecraft.core.Direction.UP, pos, false));
        }
""";
        if (placed) {
            int begin = code.indexOf("InteractionRules.run(player, \"block\", ");
            int valueStart = begin + "InteractionRules.run(player, \"block\", ".length();
            int valueEnd = code.indexOf(" + name", valueStart);
            if (begin < 0 || valueEnd < 0) throw new IllegalStateException("Interaction registration format changed");
            placedMethod = placedMethod.replace("MOD_ID", code.substring(valueStart, valueEnd));
        }
        for (String[] cls : new String[][] {{"AttributeBlock", "Block"}, {"StickyAttributeBlock", "net.minecraft.world.level.block.HoneyBlock"}}) {
            helper.append("    private static final class ").append(cls[0]).append(" extends ").append(cls[1]).append(" {\n")
                  .append(common.replace("@CLASS@", cls[0]));
            if (placed) helper.append(placedMethod);
            helper.append("    }\n");
        }
        int end = code.lastIndexOf('}');
        files.put(path, (code.substring(0, end) + helper + code.substring(end)).getBytes(StandardCharsets.UTF_8));
    }
}
