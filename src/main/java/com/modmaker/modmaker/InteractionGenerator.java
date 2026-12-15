package com.modmaker.modmaker;

import com.google.gson.Gson;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Generates server-authoritative interaction handlers and a client key sender. */
final class InteractionGenerator {
    private static final Gson JSON = new Gson();
    private static String q(String s) { return JSON.toJson(s); }
    static void apply(Map<String, byte[]> files, String contentPath, String pkg, String modId,
                      List<ModProject.Entry> entries, Map<String, List<ModProject.Interaction>> rules, Map<String, ModProject.GuiConfig> guis, boolean previouslyEnabled) {
        boolean enabled = previouslyEnabled || rules.values().stream().anyMatch(r -> !r.isEmpty());
        if (!enabled) return;
        StringBuilder conditions = new StringBuilder(), actions = new StringBuilder(), keys = new StringBuilder();
        Set<String> usedKeys = new TreeSet<>(); boolean placed = false;
        for (ModProject.Entry e : entries) for (ModProject.Interaction r : rules.getOrDefault(e.id(), List.of())) {
            String cond = "kind.equals(" + q(e.type()) + ") && id.equals(" + q(modId + ":" + e.id()) + ") && trigger.equals(" + q(r.trigger()) + ")" + (r.trigger().equals("key") ? " && key.equals(" + q(r.key()) + ")" : "");
            conditions.append("        if (").append(cond).append(") return true;\n");
            actions.append("        if (").append(cond).append(") { ");
            switch(r.action()) {
                case "sound" -> {
                    String sound = r.target().equals("custom") ? modId + ":modmaker." + e.id() + "_" + r.slot() : r.target();
                    actions.append("play(level, player, ").append(q(sound)).append(");");
                }
                case "place" -> actions.append("place(level, player, hit, ").append(q(r.target())).append(");");
                case "remove" -> actions.append("remove(player, ").append(q(r.target())).append(", ").append(r.quantity()).append(");");
                case "give" -> actions.append("give(player, ").append(q(r.target())).append(", ").append(r.quantity()).append(");");
                case "message" -> actions.append("player.sendSystemMessage(net.minecraft.network.chat.Component.literal(").append(q(r.target())).append("));");
                case "effect" -> actions.append("effect(player, ").append(q(r.target())).append(", ").append(r.quantity()).append(");");
                case "break_block" -> actions.append("breakBlock(level, player, hit);");
                case "heal" -> actions.append("player.heal(").append(r.quantity()).append(".0f);");
                case "experience" -> actions.append("player.giveExperiencePoints(").append(r.quantity()).append(");");
                case "open_gui" -> actions.append("openGui(player, ").append(q(r.target())).append(");");
                default -> throw new IllegalArgumentException("Unknown interaction action");
            }
            actions.append(" }\n");
            if (r.trigger().equals("key")) usedKeys.add(r.key());
            if (r.trigger().equals("placed")) placed = true;
        }
        String code = new String(files.get(contentPath), StandardCharsets.UTF_8);
        code = code.replace("    public static void initialize() {\n", "    public static void initialize() {\n        InteractionRules.initialize();\n");
        if (placed) {
            code = code.replace("new Block(BlockBehaviour.Properties.of().strength(1.5f, 6.0f)", "new InteractionBlock(BlockBehaviour.Properties.of().strength(1.5f, 6.0f)");
            code = code.replace(".setId(blockKey)));", ".setId(blockKey), name));");
            int end = code.lastIndexOf('}');
            code = code.substring(0,end) + "    private static final class InteractionBlock extends Block {\n        private final String name;\n        InteractionBlock(BlockBehaviour.Properties properties, String name) { super(properties); this.name = name; }\n        @Override public void setPlacedBy(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.entity.LivingEntity entity, net.minecraft.world.item.ItemStack stack) {\n            super.setPlacedBy(level, pos, state, entity, stack);\n            if (!level.isClientSide() && entity instanceof net.minecraft.world.entity.player.Player player) InteractionRules.run(player, \"block\", \"" + modId + ":\" + name, \"placed\", \"\", new net.minecraft.world.phys.BlockHitResult(new net.minecraft.world.phys.Vec3(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5), net.minecraft.core.Direction.UP, pos, false));\n        }\n    }\n" + code.substring(end);
        }
        files.put(contentPath, code.getBytes(StandardCharsets.UTF_8));
        String main = MAIN.replace("@PACKAGE@", pkg).replace("@MOD@", modId).replace("@CONDITIONS@", conditions).replace("@ACTIONS@", actions);
        files.put("src/main/java/" + pkg.replace('.', '/') + "/InteractionRules.java", main.getBytes(StandardCharsets.UTF_8));
        for (String key : usedKeys) keys.append("        addKey(").append(q(key)).append(", com.mojang.blaze3d.platform.InputConstants.KEY_").append(key).append(");\n");
        String client = CLIENT.replace("@PACKAGE@", pkg).replace("@MOD@", modId).replace("@KEYS@", keys);
        files.put("src/client/java/" + pkg.replace('.', '/') + "/InteractionKeys.java", client.getBytes(StandardCharsets.UTF_8));
        files.put("src/client/java/" + pkg.replace('.', '/') + "/GuiScreens.java", GuiGenerator.render(pkg, entries, guis).getBytes(StandardCharsets.UTF_8));
    }
    static boolean enabled(Map<String, List<ModProject.Interaction>> rules, boolean previous) { return previous || rules.values().stream().anyMatch(r -> !r.isEmpty()); }
    private static final String MAIN = """
package @PACKAGE@;
import net.minecraft.resources.Identifier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.InteractionResult;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public final class InteractionRules {
    public record KeyMessage(String key) implements CustomPacketPayload {
        public static final Type<KeyMessage> TYPE = new Type<>(Identifier.fromNamespaceAndPath("@MOD@", "interaction_key"));
        public static final StreamCodec<RegistryFriendlyByteBuf, KeyMessage> CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(1), KeyMessage::key, KeyMessage::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record GuiMessage(String id) implements CustomPacketPayload {
        public static final Type<GuiMessage> TYPE = new Type<>(Identifier.fromNamespaceAndPath("@MOD@", "open_gui"));
        public static final StreamCodec<RegistryFriendlyByteBuf, GuiMessage> CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(64), GuiMessage::id, GuiMessage::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    private static final java.util.Map<Player, Integer> LAST_KEY_TICK = new java.util.WeakHashMap<>();
    public static void initialize() {
        PayloadTypeRegistry.serverboundPlay().register(KeyMessage.TYPE, KeyMessage.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(GuiMessage.TYPE, GuiMessage.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(KeyMessage.TYPE, (msg, ctx) -> {
            Player p = ctx.player(); if (p.isSpectator() || !msg.key().matches("[A-Z]")) return;
            int tick = ctx.server().getTickCount(); if (LAST_KEY_TICK.getOrDefault(p, -1) == tick) return; LAST_KEY_TICK.put(p, tick);
            Level level = p.level(); BlockHitResult hit = target(p);
            if (hit != null) {
                String id = BuiltInRegistries.BLOCK.getKey(level.getBlockState(hit.getBlockPos()).getBlock()).toString();
                if (has("block", id, "key", msg.key())) { run(p, "block", id, "key", msg.key(), hit); return; }
            }
            String id = BuiltInRegistries.ITEM.getKey(p.getMainHandItem().getItem()).toString();
            if (has("item", id, "key", msg.key())) run(p, "item", id, "key", msg.key(), hit);
        });
        AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> {
            if (player.isSpectator()) return InteractionResult.PASS;
            String id = BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).toString();
            String kind = "block";
            if (!has(kind, id, "attack_block", "")) { kind = "item"; id = BuiltInRegistries.ITEM.getKey(player.getItemInHand(hand).getItem()).toString(); }
            if (!has(kind, id, "attack_block", "")) return InteractionResult.PASS;
            if (!level.isClientSide()) run(player, kind, id, "attack_block", "", new BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos), direction, pos, false));
            return InteractionResult.SUCCESS;
        });
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (player.isSpectator()) return InteractionResult.PASS;
            String trigger = player.isShiftKeyDown() ? "shift_click" : "click";
            String id = BuiltInRegistries.BLOCK.getKey(level.getBlockState(hit.getBlockPos()).getBlock()).toString();
            String kind = "block";
            if (!has(kind, id, trigger, "")) { kind = "item"; id = BuiltInRegistries.ITEM.getKey(player.getItemInHand(hand).getItem()).toString(); }
            if (!has(kind, id, trigger, "")) return InteractionResult.PASS;
            if (!level.isClientSide()) run(player, kind, id, trigger, "", hit);
            return InteractionResult.SUCCESS;
        });
        UseItemCallback.EVENT.register((player, level, hand) -> {
            if (player.isSpectator()) return InteractionResult.PASS;
            String trigger = player.isShiftKeyDown() ? "shift_click" : "click";
            String id = BuiltInRegistries.ITEM.getKey(player.getItemInHand(hand).getItem()).toString();
            if (!has("item", id, trigger, "")) return InteractionResult.PASS;
            if (!level.isClientSide()) run(player, "item", id, trigger, "", target(player));
            return InteractionResult.SUCCESS;
        });
    }
    private static BlockHitResult target(Player p) { HitResult h = p.pick(5.0, 1.0f, false); return h.getType() == HitResult.Type.BLOCK ? (BlockHitResult) h : null; }
    private static boolean has(String kind, String id, String trigger, String key) {
@CONDITIONS@        return false;
    }
    public static void run(Player player, String kind, String id, String trigger, String key, BlockHitResult hit) {
        Level level = player.level(); if (level.isClientSide() || player.isSpectator()) return;
@ACTIONS@    }
    private static void openGui(Player player, String id) {
        if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer && ServerPlayNetworking.canSend(serverPlayer, GuiMessage.TYPE)) ServerPlayNetworking.send(serverPlayer, new GuiMessage(id));
    }
    private static void play(Level level, Player player, String id) {
        var sound = BuiltInRegistries.SOUND_EVENT.getValue(Identifier.parse(id));
        if (sound != null) level.playSound(null, player.blockPosition(), sound, net.minecraft.sounds.SoundSource.PLAYERS, 1.0f, 1.0f);
    }
    private static void place(Level level, Player player, BlockHitResult hit, String id) {
        if (hit == null || !player.mayBuild()) return;
        var pos = hit.getBlockPos().relative(hit.getDirection());
        if (!level.isInWorldBounds(pos) || !level.mayInteract(player, pos) || !player.mayUseItemAt(pos, hit.getDirection(), player.getMainHandItem()) || !level.getBlockState(pos).canBeReplaced()) return;
        var block = BuiltInRegistries.BLOCK.getValue(Identifier.parse(id));
        if (block != null && block.defaultBlockState().canSurvive(level, pos) && level.isUnobstructed(block.defaultBlockState(), pos, net.minecraft.world.phys.shapes.CollisionContext.empty())) level.setBlock(pos, block.defaultBlockState(), 3);
    }
    private static void give(Player player, String id, int quantity) {
        var item = BuiltInRegistries.ITEM.getValue(Identifier.parse(id));
        if (item == null || item == net.minecraft.world.item.Items.AIR) return;
        var stack = new net.minecraft.world.item.ItemStack(item, quantity);
        player.getInventory().placeItemBackInInventory(stack, net.minecraft.util.Prediction.SERVER_ONLY);
        player.getInventory().setChanged();
    }
    private static void effect(Player player, String id, int seconds) {
        var key = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.MOB_EFFECT, Identifier.parse(id));
        BuiltInRegistries.MOB_EFFECT.get(key).ifPresent(holder -> player.addEffect(new net.minecraft.world.effect.MobEffectInstance(holder, seconds * 20, 0)));
    }
    private static void breakBlock(Level level, Player player, BlockHitResult hit) {
        if (hit == null || !player.mayBuild()) return;
        var pos = hit.getBlockPos();
        if (!level.isInWorldBounds(pos) || !level.mayInteract(player, pos) || !player.mayUseItemAt(pos, hit.getDirection(), player.getMainHandItem())) return;
        var state = level.getBlockState(pos);
        if (!state.isAir() && state.getDestroySpeed(level, pos) >= 0) level.destroyBlock(pos, true, player);
    }
    private static void remove(Player player, String id, int quantity) {
        var item = BuiltInRegistries.ITEM.getValue(Identifier.parse(id)); if (item == null) return;
        var inv = player.getInventory(); int total = 0;
        for (int i=0; i<inv.getContainerSize(); i++) { var stack=inv.getItem(i); if (stack.getItem() == item) total += stack.getCount(); }
        if (total < quantity) return;
        for (int i=0; i<inv.getContainerSize() && quantity>0; i++) { var stack=inv.getItem(i); if (stack.getItem() == item) { int n=Math.min(quantity, stack.getCount()); stack.shrink(n); quantity-=n; } }
        inv.setChanged();
    }
}
""";
    private static final String CLIENT = """
package @PACKAGE@;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import java.util.*;
public final class InteractionKeys {
    private static final Map<String,KeyMapping> KEYS = new LinkedHashMap<>();
    public static void initialize() {
        ClientPlayNetworking.registerGlobalReceiver(InteractionRules.GuiMessage.TYPE, (msg, context) -> context.client().execute(() -> GuiScreens.open(msg.id())));
@KEYS@        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null || client.gui.screen() != null || !ClientPlayNetworking.canSend(InteractionRules.KeyMessage.TYPE)) return;
            KEYS.forEach((key, mapping) -> { while (mapping.consumeClick()) ClientPlayNetworking.send(new InteractionRules.KeyMessage(key)); });
        });
    }
    private static void addKey(String key, int code) {
        KEYS.put(key, KeyMappingHelper.registerKeyMapping(new KeyMapping("Interaction " + key + " (@MOD@)", code, KeyMapping.Category.MISC), net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingContext.IN_GAME));
    }
}
""";
}
