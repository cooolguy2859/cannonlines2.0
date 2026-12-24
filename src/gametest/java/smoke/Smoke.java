package smoke;

import java.lang.reflect.Field;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.MixinEnvironment;

public class Smoke implements FabricClientGameTest {
    static void log(String s) { System.out.println("SMOKE " + s); }

    static Object mod() {
        return FabricLoader.getInstance().getEntrypoints("client", ClientModInitializer.class).stream()
            .filter(o -> o.getClass().getName().equals("dev.cannonlines.CannonLinesClient")).findFirst().orElseThrow();
    }
    static Field field(String n) {
        try { Field f = mod().getClass().getDeclaredField(n); f.setAccessible(true); return f; }
        catch (NoSuchFieldException e) { return null; }
    }
    static void set(String n, Object v) { try { field(n).set(mod(), v); } catch (Exception e) { throw new RuntimeException(e); } }
    static Object get(String n) { try { return field(n).get(mod()); } catch (Exception e) { throw new RuntimeException(e); } }

    static void open(ClientGameTestContext c, String name) {
        c.runOnClient(mc -> {
            try {
                Class<?> k = Class.forName("dev.cannonlines." + name);
                Object screen;
                var ctor = k.getDeclaredConstructors()[0];
                ctor.setAccessible(true);
                if (ctor.getParameterCount() == 0) screen = ctor.newInstance();
                else if (name.equals("AutoReconnectScreen")) screen = ctor.newInstance(get("autoReconnect"));
                else screen = ctor.newInstance(mod());
                mc.gui.setScreen((Screen) screen);
            } catch (Exception e) { throw new RuntimeException(e); }
        });
        c.waitTicks(10);
        c.runOnClient(mc -> log("screen ok " + mc.gui.screen().getClass().getSimpleName() + " widgets=" + mc.gui.screen().children().size()));
        c.runOnClient(mc -> mc.gui.setScreen(null));
        c.waitTicks(2);
    }

    static void command(ClientGameTestContext c, String cmd) {
        c.runOnClient(mc -> mc.player.connection.sendCommand(cmd));
        c.waitTicks(3);
        log("command ran /" + cmd);
    }

    static void detection(ClientGameTestContext c) {
        c.runOnClient(mc -> {
            try {
                var k = Class.forName("dev.cannonlines.Detection");
                for (String n : new String[] {"nearestCannon", "nearestRaidTnt"}) {
                    var m = k.getDeclaredMethod(n, net.minecraft.client.Minecraft.class); m.setAccessible(true);
                    var e = (net.minecraft.world.entity.Entity) m.invoke(null, mc);
                    log(n + " = " + (e == null ? "none" : e.getType().toShortString() + " " + mc.player.distanceTo(e)));
                }
                log("gizmos=" + mc.getPerTickGizmos().size());
            } catch (Exception e) { throw new RuntimeException(e); }
        });
        var shot = c.takeScreenshot("popups");
        try {
            var img = javax.imageio.ImageIO.read(shot.toFile());
            int red = 0;
            for (int x = img.getWidth() / 2; x < img.getWidth(); x++) for (int y = img.getHeight() * 2 / 3; y < img.getHeight(); y++)
                if ((img.getRGB(x, y) & 0xFFFFFF) == 0xFF5555) red++;
            log("popup red text pixels=" + red);
        } catch (java.io.IOException e) { throw new RuntimeException(e); }
    }

    static Object call(String cls, String name) {
        try {
            var m = Class.forName("dev.cannonlines." + cls).getDeclaredMethod(name); m.setAccessible(true);
            return m.invoke(null);
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    static void features(ClientGameTestContext c, TestSingleplayerContext sp) {
        c.runOnClient(mc -> mc.gui.setScreen(null));
        for (var key : new String[] {"key.cannonlines.mark_enemy", "key.category.cannonlines.main"})
            c.runOnClient(mc -> log("lang " + key + " = " + net.minecraft.network.chat.Component.translatable(key).getString()));
        c.runOnClient(mc -> {
            for (var k : mc.options.keyMappings) if (k.getName().contains("cannon")) log("keybind listed " + k.getName() + " in " + k.getCategory().id());
        });
        command(c, "enemy add " + c.computeOnClient(mc -> mc.getUser().getName()));
        command(c, "enemy add Nobody_Here");
        command(c, "enemyhud size 150");
        command(c, "enemyhud move 40 20");
        command(c, "alerthud size 130");
        command(c, "cannonlines length 30");
        command(c, "enemyhud edit");
        c.waitTicks(10);
        c.runOnClient(mc -> log("editor=" + (mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getSimpleName())));
        c.takeScreenshot("editor");
        c.runOnClient(mc -> mc.gui.setScreen(null));
        try {
            var file = FabricLoader.getInstance().getConfigDir().resolve("cannonlines.properties");
            java.nio.file.Files.readAllLines(file).forEach(l -> log("saved " + l));
        } catch (java.io.IOException e) { throw new RuntimeException(e); }

        sp.getServer().runCommand("gamerule spawn_mobs false");
        sp.getServer().runCommand("tp @e[type=minecraft:slime] 9000 -60 9000");
        c.waitTicks(100);
        c.runOnClient(mc -> call("CannonMemory", "clear"));
        c.waitTicks(5);
        c.runOnClient(mc -> log("memory empty=" + call("CannonMemory", "count")));
        sp.getServer().runCommand("execute at @p run summon minecraft:slime ~ ~ ~6 {NoAI:1b,Size:1,PersistenceRequired:1b}");
        c.waitTicks(140);
        c.runOnClient(mc -> log("memory with cannon=" + call("CannonMemory", "count")));
        sp.getServer().runCommand("execute at @p run tp @p ~2000 ~ ~");
        c.waitTicks(200);
        c.runOnClient(mc -> log("memory far away=" + call("CannonMemory", "count") + " slimes loaded=" + java.util.stream.StreamSupport.stream(mc.level.entitiesForRendering().spliterator(), false).filter(e -> e instanceof net.minecraft.world.entity.monster.cubemob.Slime).count()));
        sp.getServer().runCommand("execute at @p run tp @p ~-2000 ~ ~");
        c.waitTicks(200);
        c.runOnClient(mc -> log("memory back again=" + call("CannonMemory", "count")));
        sp.getServer().runCommand("execute at @p run kill @e[type=minecraft:slime,distance=..50]");
        c.waitTicks(60);
        c.runOnClient(mc -> log("memory after death=" + call("CannonMemory", "count")));
        sp.getServer().runCommand("execute at @p run summon minecraft:slime ~ ~ ~6 {NoAI:1b,Size:1,PersistenceRequired:1b}");
        c.waitTicks(40);
        // Remove the cannon without a death, the way a server plugin would.
        sp.getServer().runCommand("tp @e[type=minecraft:slime] 5000 -60 5000");
        c.waitTicks(100);
        c.runOnClient(mc -> log("memory after removal seen=" + call("CannonMemory", "count")));
    }

    @Override
    public void runTest(ClientGameTestContext c) {
        MixinEnvironment.getCurrentEnvironment().audit();
        log("mixin audit passed");
        FabricLoader.getInstance().getAllMods().forEach(m -> {
            String id = m.getMetadata().getId();
            if (id.contains("ping") || id.contains("cannon") || id.contains("control")) log("mod loaded " + id);
        });
        boolean three = field("authorized") != null;
        try (TestSingleplayerContext sp = c.worldBuilder().create()) {
            c.waitTicks(200);
            if (three) {
                c.runOnClient(mc -> {
                    set("authorized", true); set("whitelistChecked", true); set("whitelistCheckInProgress", false);
                    set("checkedUsername", mc.getUser().getName()); set("whitelistRecheckTicks", 0);
                });
            }
            sp.getServer().runCommand("execute at @p run summon minecraft:slime ~ ~ ~6 {NoAI:1b,Size:1}");
            sp.getServer().runCommand("execute at @p run summon minecraft:tnt ~3 ~ ~3 {fuse:2000,NoGravity:1b}");
            sp.getServer().runCommand("execute at @p run summon minecraft:text_display ~3 ~1.5 ~3");
            c.waitTicks(30);
            c.runOnClient(mc -> mc.gui.setScreen(null));
            detection(c);
            if (three) {
                c.runOnClient(mc -> mc.gui.setScreen(null));
                c.waitTicks(5);
                c.runOnClient(mc -> log("gizmos=" + mc.getPerTickGizmos().size()));
                c.runOnClient(mc -> log("alert after slime=" + get("alertText")));
                sp.getServer().runCommand("execute at @p run summon minecraft:tnt ~3 ~ ~3 {fuse:2000,NoGravity:1b}");
                sp.getServer().runCommand("execute at @p run summon minecraft:text_display ~3 ~1.5 ~3");
                c.waitTicks(30);
                c.runOnClient(mc -> log("alert after raid tnt=" + get("alertText")));
                sp.getServer().runCommand("give @p minecraft:chest");
                c.waitTicks(10);
                command(c, "enemy add Someone");
                c.waitTicks(10);
                command(c, "enemyhud edit");
                c.waitTicks(10);
                c.runOnClient(mc -> log("screen after command=" + mc.gui.screen()));
                c.runOnClient(mc -> mc.gui.setScreen(null));
                command(c, "cannon gui");
                c.waitTicks(10);
                c.runOnClient(mc -> log("screen after command=" + mc.gui.screen()));
                c.runOnClient(mc -> mc.gui.setScreen(null));
                for (String s : new String[] {"CreditsPopupScreen", "DevDashboardScreen", "CannonLinesClient$CannonLinesSettingsScreen", "HudEditorScreen"}) open(c, s);
            } else {
                command(c, "cannonlines");
                command(c, "cannonlines");
                command(c, "enemy add Someone");
                command(c, "nether 800 1600");
                command(c, "cannonparty status");
                command(c, "clafk status");
                open(c, "AutoReconnectScreen");
                c.runOnClient(mc -> { mc.player.setYRot(90.0F); mc.player.setXRot(35.0F); });
                c.waitTicks(10);
                c.runOnClient(mc -> {
                    try {
                        var m = mod().getClass().getDeclaredMethod("createDistancePing", net.minecraft.client.Minecraft.class);
                        m.setAccessible(true); m.invoke(mod(), mc);
                        log("ping at " + get("pingPosition"));
                    } catch (Exception e) { throw new RuntimeException(e); }
                });
                c.waitTicks(10);
                var shot = c.takeScreenshot("ping");
                try {
                    var img = javax.imageio.ImageIO.read(shot.toFile());
                    int cx = img.getWidth() / 2, cy = img.getHeight() / 2, white = 0, minX = 9999, maxX = -9999, minY = 9999, maxY = -9999;
                    for (int x = cx - 60; x < cx + 60; x++) for (int y = cy - 60; y < cy + 60; y++)
                        if ((img.getRGB(x, y) & 0xFFFFFF) == 0xFFFFFF) { white++; minX = Math.min(minX, x - cx); maxX = Math.max(maxX, x - cx); minY = Math.min(minY, y - cy); maxY = Math.max(maxY, y - cy); }
                    log("ping screenshot " + img.getWidth() + "x" + img.getHeight() + " white=" + white + " offset x " + minX + ".." + maxX + " y " + minY + ".." + maxY);
                } catch (java.io.IOException e) { throw new RuntimeException(e); }
            }
            features(c, sp);
            c.waitTicks(20);
            log("world test finished");
        }
        log("ALL DONE");
    }
}
