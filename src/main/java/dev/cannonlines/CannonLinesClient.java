package dev.cannonlines;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.cubemob.Slime;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.UUID;
import java.util.Set;
import java.util.HashSet;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import net.fabricmc.api.ClientModInitializer;

public final class CannonLinesClient implements ClientModInitializer {
    private boolean enabled = true;
    private boolean hpDisplayEnabled = true;
    private boolean placementGuideEnabled = true;
    private boolean enemyHudEnabled = true;
    private int reachBlocks = 5;
    private final Set<String> enemyNames = new HashSet<>();
    private Path enemyFile;
    private int tick = 0;

    private static final double TRAIL_LENGTH = 64.0;
    private static final double PARTICLE_SPACING = 0.35;
    private static final int SCAN_EVERY_TICKS = 2;
    private static final int TRAIL_PARTICLE_PASSES = 4;
    private static final double MAX_SCAN_DISTANCE = 48.0;

    private static final int PING_LIFETIME_TICKS = 200;
    private static final double PING_RAYCAST_DISTANCE = 128.0;
    private KeyMapping pingKey;
    private KeyMapping autoReconnectMenuKey;
    private Vec3 pingPosition;
    private int pingTicksRemaining;

    private KeyMapping markEnemyKey;
    private final PartyClient partyClient = new PartyClient();
    private final AutoReconnectManager autoReconnect = new AutoReconnectManager();
    private static volatile UUID markedPlayerId;
    private boolean markedPlayerWasGlowing;

    @Override
    public void onInitializeClient() {
        enemyFile = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("cannonlines-enemies.txt");
        loadEnemyNames();
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("cannonlines", "pings"),
            (graphics, delta) -> PingMarkers.render(graphics, pingPosition, partyClient));
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("cannonlines", "detection"),
            (graphics, delta) -> { if (enabled) Detection.renderPopups(graphics); });
        pingKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.cannonlines.distance_ping", InputConstants.Type.KEYBOARD, InputConstants.KEY_1, KeyMapping.Category.MISC
        ));
        markEnemyKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.cannonlines.mark_enemy", InputConstants.Type.KEYBOARD, InputConstants.KEY_J, KeyMapping.Category.MISC
        ));

        autoReconnectMenuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.cannonlines.auto_reconnect_menu", InputConstants.Type.KEYBOARD, InputConstants.KEY_RSHIFT, KeyMapping.Category.MISC
        ));

        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);

        // Handle this locally so a server-side /cannon command cannot swallow it.
        ClientSendMessageEvents.ALLOW_COMMAND.register(command -> {
            String normalized = command.startsWith("/") ? command.substring(1) : command;
            if (normalized.trim().equalsIgnoreCase("cannon afk")) {
                autoReconnect.toggle(Minecraft.getInstance());
                return false;
            }
            return true;
        });
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(ClientCommands.literal("cannonlines").executes(context -> {
                enabled = !enabled;
                context.getSource().sendFeedback(Component.literal("CannonLines: " + (enabled ? "ON" : "OFF")));
                return Command.SINGLE_SUCCESS;
            }));

            dispatcher.register(ClientCommands.literal("enemy")
                .then(ClientCommands.literal("add").then(ClientCommands.argument("player", StringArgumentType.word())
                    .executes(ctx -> { String name = StringArgumentType.getString(ctx, "player");
                        if (enemyNames.add(name.toLowerCase(java.util.Locale.ROOT))) { saveEnemyNames(); ctx.getSource().sendFeedback(Component.literal("Added " + name + " to your enemy list.")); }
                        else ctx.getSource().sendFeedback(Component.literal(name + " is already on your enemy list."));
                        return Command.SINGLE_SUCCESS; })))
                .then(ClientCommands.literal("remove").then(ClientCommands.argument("player", StringArgumentType.word())
                    .executes(ctx -> { String name = StringArgumentType.getString(ctx, "player");
                        if (enemyNames.remove(name.toLowerCase(java.util.Locale.ROOT))) { saveEnemyNames(); ctx.getSource().sendFeedback(Component.literal("Removed " + name + " from your enemy list.")); }
                        else ctx.getSource().sendFeedback(Component.literal(name + " wasn't on your enemy list."));
                        return Command.SINGLE_SUCCESS; })))
                .then(ClientCommands.literal("list").executes(ctx -> {
                    ctx.getSource().sendFeedback(Component.literal(enemyNames.isEmpty() ? "Your enemy list is empty. Use /enemy add <player>." : "Enemies: " + String.join(", ", enemyNames)));
                    return Command.SINGLE_SUCCESS; })));
            dispatcher.register(ClientCommands.literal("enemyhud")
                .then(ClientCommands.literal("on").executes(ctx -> { enemyHudEnabled = true; ctx.getSource().sendFeedback(Component.literal("Enemy list HUD: ON")); return Command.SINGLE_SUCCESS; }))
                .then(ClientCommands.literal("off").executes(ctx -> { enemyHudEnabled = false; ctx.getSource().sendFeedback(Component.literal("Enemy list HUD: OFF")); return Command.SINGLE_SUCCESS; })));
            dispatcher.register(ClientCommands.literal("nether")
                .then(ClientCommands.argument("x", StringArgumentType.word()).then(ClientCommands.argument("z", StringArgumentType.word())
                    .executes(ctx -> { int x = parseCoordinate(StringArgumentType.getString(ctx,"x")); int z = parseCoordinate(StringArgumentType.getString(ctx,"z"));
                        ctx.getSource().sendFeedback(Component.literal("Nether coordinates: X " + Math.floorDiv(x, 8) + ", Z " + Math.floorDiv(z, 8)));
                        return Command.SINGLE_SUCCESS; })))
                .then(ClientCommands.literal("overworld").then(ClientCommands.argument("x", StringArgumentType.word()).then(ClientCommands.argument("z", StringArgumentType.word())
                    .executes(ctx -> { int x = parseCoordinate(StringArgumentType.getString(ctx,"x")); int z = parseCoordinate(StringArgumentType.getString(ctx,"z"));
                        ctx.getSource().sendFeedback(Component.literal("Overworld coordinates: X " + (x * 8) + ", Z " + (z * 8)));
                        return Command.SINGLE_SUCCESS; })))));
            dispatcher.register(ClientCommands.literal("canon").then(ClientCommands.literal("dev").executes(ctx -> {
                ctx.getSource().sendFeedback(Component.literal("Cannon Dev is active. Minecraft 26.3 | Development build."));
                return Command.SINGLE_SUCCESS; })));
            dispatcher.register(ClientCommands.literal("cannon")
                .then(ClientCommands.literal("afk").executes(ctx -> {
                    autoReconnect.toggle(Minecraft.getInstance());
                    return Command.SINGLE_SUCCESS;
                }))
                .then(ClientCommands.literal("gui").executes(ctx -> { ctx.getSource().sendFeedback(Component.literal("Use Right Shift to open CannonLines controls.")); return Command.SINGLE_SUCCESS; }))
                .then(ClientCommands.literal("reach").then(ClientCommands.argument("blocks", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1,500))
                    .executes(ctx -> { reachBlocks = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx,"blocks");
                        ctx.getSource().sendFeedback(Component.literal("Particle line length set to " + reachBlocks + " blocks")); return Command.SINGLE_SUCCESS; })))
                .then(ClientCommands.literal("turnoff").then(ClientCommands.literal("hp").executes(ctx -> { hpDisplayEnabled = false; ctx.getSource().sendFeedback(Component.literal("Block HP display: OFF")); return Command.SINGLE_SUCCESS; })))
                .then(ClientCommands.literal("turnon").then(ClientCommands.literal("hp").executes(ctx -> { hpDisplayEnabled = true; ctx.getSource().sendFeedback(Component.literal("Block HP display: ON")); return Command.SINGLE_SUCCESS; })))
                .then(ClientCommands.literal("guide").then(ClientCommands.literal("on").executes(ctx -> { placementGuideEnabled = true; ctx.getSource().sendFeedback(Component.literal("Cannon placement guide: ON")); return Command.SINGLE_SUCCESS; }))
                    .then(ClientCommands.literal("off").executes(ctx -> { placementGuideEnabled = false; ctx.getSource().sendFeedback(Component.literal("Cannon placement guide: OFF")); return Command.SINGLE_SUCCESS; }))));


            // Lifesteal owns /cannon, so use a unique root for AFK control.
            dispatcher.register(ClientCommands.literal("clafk").executes(ctx -> {
                autoReconnect.toggle(Minecraft.getInstance());
                return Command.SINGLE_SUCCESS;
            }).then(ClientCommands.literal("status").executes(ctx -> {
                ctx.getSource().sendFeedback(Component.literal("Auto-Reconnect: " + autoReconnect.getStatus()
                    + " | Server: " + autoReconnect.getServerName()
                    + " | Attempts: " + autoReconnect.getAttempts()));
                return Command.SINGLE_SUCCESS;
            })));

            dispatcher.register(ClientCommands.literal("cannonparty")
                .then(ClientCommands.literal("join")
                    .then(ClientCommands.argument("code", StringArgumentType.word())
                        .executes(context -> {
                            partyClient.join(StringArgumentType.getString(context, "code"), Minecraft.getInstance());
                            return Command.SINGLE_SUCCESS;
                        })))
                .then(ClientCommands.literal("leave").executes(context -> {
                    partyClient.leave(Minecraft.getInstance());
                    return Command.SINGLE_SUCCESS;
                }))
                .then(ClientCommands.literal("status").executes(context -> {
                    context.getSource().sendFeedback(Component.literal("CannonLines party: " + partyClient.status()));
                    return Command.SINGLE_SUCCESS;
                })));
        });
    }


    private void loadEnemyNames() {
        try {
            if (Files.exists(enemyFile)) {
                for (String line : Files.readAllLines(enemyFile)) {
                    String name = line.trim();
                    if (!name.isEmpty()) enemyNames.add(name.toLowerCase(java.util.Locale.ROOT));
                }
            }
        } catch (IOException e) { System.err.println("[CannonLines] Could not load enemy list: " + e.getMessage()); }
    }

    private void saveEnemyNames() {
        try {
            Files.createDirectories(enemyFile.getParent());
            Files.write(enemyFile, enemyNames);
        } catch (IOException e) { System.err.println("[CannonLines] Could not save enemy list: " + e.getMessage()); }
    }

    private static int parseCoordinate(String value) {
        String v = value.trim().toLowerCase(java.util.Locale.ROOT);
        if (v.endsWith("k")) return (int)Math.round(Double.parseDouble(v.substring(0,v.length()-1)) * 1000.0);
        return Integer.parseInt(v);
    }

    private void onTick(Minecraft client) {
        autoReconnect.tick(client);
        while (autoReconnectMenuKey.consumeClick()) {
            client.gui.setScreen(new AutoReconnectScreen(autoReconnect));
        }
        if (client.level == null || client.player == null) {
            markedPlayerId = null;
            pingPosition = null;
            pingTicksRemaining = 0;
            return;
        }

        partyClient.tick(client);
        while (pingKey.consumeClick()) createDistancePing(client);
        while (markEnemyKey.consumeClick()) toggleMarkedPlayer(client);
        updateMarkedPlayer(client);
        updateDistancePing(client);
        renderSlimeHitboxes(client);

        if (!enabled || ++tick % SCAN_EVERY_TICKS != 0) return;

        var world = client.level;
        var player = client.player;
        AABB searchBox = player.getBoundingBox().inflate(MAX_SCAN_DISTANCE, 24.0, MAX_SCAN_DISTANCE);

        for (Entity entity : world.getEntities(player, searchBox, e -> e instanceof Slime)) {
            Slime slime = (Slime) entity;
            if (!slime.isAlive() || player.distanceToSqr(slime) > MAX_SCAN_DISTANCE * MAX_SCAN_DISTANCE) continue;

            Vec3 forward = slime.getViewVector(1.0F).normalize();
            if (forward.lengthSqr() < 0.0001) continue;

            double halfWidth = Math.max(0.45, slime.getBbWidth() * 0.5);
            Vec3 center = new Vec3(slime.getX(), slime.getY() + slime.getBbHeight() * 0.55, slime.getZ());
            Vec3 rear = center.subtract(forward.scale(halfWidth + 0.08));

            int sampleIndex = 0;
            for (double distance = 0.0; distance <= TRAIL_LENGTH; distance += PARTICLE_SPACING) {
                if ((sampleIndex++ + tick / SCAN_EVERY_TICKS) % TRAIL_PARTICLE_PASSES != 0) continue;
                Vec3 pos = rear.subtract(forward.scale(distance));
                client.particleEngine.createParticle(ParticleTypes.END_ROD, pos.x, pos.y, pos.z, 0.0, 0.0, 0.0);
            }
        }
    }

    /** Gizmos last one tick, so this runs every tick. */
    private void renderSlimeHitboxes(Minecraft client) {
        if (!enabled) return;
        AABB box = client.player.getBoundingBox().inflate(MAX_SCAN_DISTANCE, 24.0, MAX_SCAN_DISTANCE);
        for (Entity entity : client.level.getEntities(client.player, box, e -> e instanceof Slime && e.isAlive())) {
            Gizmos.cuboid(entity.getBoundingBox(), GizmoStyle.stroke(0xFFFF2020, 2.0F)).setAlwaysOnTop();
        }
    }

    public static UUID getMarkedPlayerId() { return markedPlayerId; }

    private void toggleMarkedPlayer(Minecraft client) {
        if (client.hitResult instanceof EntityHitResult entityHit
            && entityHit.getEntity() instanceof Player target
            && target != client.player) {
            if (target.getUUID().equals(markedPlayerId)) {
                clearMarkedPlayer(client);
                client.player.sendOverlayMessage(Component.literal("Enemy highlight removed."));
            } else {
                clearMarkedPlayer(client);
                markedPlayerId = target.getUUID();
                markedPlayerWasGlowing = target.isCurrentlyGlowing();
                client.player.sendOverlayMessage(Component.literal("Marked " + target.getName().getString()));
            }
        } else {
            client.player.sendOverlayMessage(Component.literal("Look directly at a player to mark them."));
        }
    }

    private void updateMarkedPlayer(Minecraft client) {
        if (markedPlayerId == null) return;
        Player target = client.level.getPlayerByUUID(markedPlayerId);
        if (target == null || !target.isAlive()) {
            markedPlayerId = null;
            return;
        }
    }

    private void clearMarkedPlayer(Minecraft client) {
        if (markedPlayerId == null) return;
        Player previous = client.level == null ? null : client.level.getPlayerByUUID(markedPlayerId);
        // The ESP mixin only overrides the local render check; it never changes server entity state.
        markedPlayerId = null;
        markedPlayerWasGlowing = false;
    }

    private void createDistancePing(Minecraft client) {
        HitResult hit = client.player.pick(PING_RAYCAST_DISTANCE, 1.0F, false);
        if (!(hit instanceof BlockHitResult blockHit) || hit.getType() != HitResult.Type.BLOCK) {
            client.player.sendOverlayMessage(Component.literal("Distance Ping: look at a block or location first."));
            return;
        }

        pingPosition = blockHit.getLocation();
        pingTicksRemaining = PING_LIFETIME_TICKS;
        partyClient.sendPing(client, pingPosition);
    }

    private void updateDistancePing(Minecraft client) {
        if (pingPosition == null || pingTicksRemaining <= 0) {
            pingPosition = null;
            pingTicksRemaining = 0;
            return;
        }

        if (--pingTicksRemaining == 0) pingPosition = null;
    }
}
