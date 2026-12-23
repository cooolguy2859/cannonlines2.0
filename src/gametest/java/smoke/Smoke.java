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
            c.waitTicks(30);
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
                for (String s : new String[] {"CreditsPopupScreen", "DevDashboardScreen", "CannonLinesClient$CannonLinesSettingsScreen",
                        "CannonLinesClient$EnemyHudEditorScreen", "CannonLinesClient$AlertHudEditorScreen"}) open(c, s);
            } else {
                command(c, "cannonlines");
                command(c, "cannonlines");
                command(c, "enemy add Someone");
                command(c, "nether 800 1600");
                command(c, "cannonparty status");
                command(c, "clafk status");
                open(c, "AutoReconnectScreen");
            }
            c.waitTicks(20);
            log("world test finished");
        }
        log("ALL DONE");
    }
}
