package dev.cannonlines;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.cubemob.Slime;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Remembers every cannon seen, so its line stays after the chunk unloads or across relogs.
 * A cannon is forgotten when it is seen dying, or when you are close enough that the server
 * would send it and it still is not there.
 */
final class CannonMemory {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("cannonlines-cannons.txt");
    private static final double VERIFY_RANGE = 32.0;
    private static final int MISSING_TICKS = 40;
    private static final int SETTLE_TICKS = 100;
    private static final double DRAW_RANGE = 256.0;
    private static final double SPACING = 0.35;
    private static final int PASSES = 4;
    private static final List<Cannon> CANNONS = new ArrayList<>();
    private static ClientLevel level;
    private static int ticksInLevel;
    private static int ticks;
    private static boolean changed;

    private static final class Cannon {
        String world;
        Vec3 position;
        Vec3 view;
        Vec3 first;
        boolean mobile; // a slime that wanders is not a cannon worth remembering
        double width;
        double height;
        int missing;
    }

    static {
        load();
    }

    private CannonMemory() {}

    static int count() {
        return CANNONS.size();
    }

    static void clear() {
        CANNONS.clear();
        save();
    }

    private static String world(Minecraft client) {
        String server = client.getCurrentServer() == null ? "singleplayer" : client.getCurrentServer().ip.toLowerCase(java.util.Locale.ROOT);
        return server + "/" + client.level.dimension().identifier();
    }

    /**
     * Call every client tick while in a world. {@code direction} is 1 to draw the line the way the
     * slime faces and -1 for the opposite way.
     */
    static void tick(Minecraft client, boolean draw, int length, int direction) {
        if (client.level != level) {
            level = client.level;
            ticksInLevel = 0;
        }
        ticksInLevel++;
        ticks++;
        String world = world(client);
        update(client, world);
        if (draw && ticks % 2 == 0) draw(client, world, length, Settings.bool("lines.flip", false) ? -direction : direction);
        if (changed && ticks % 100 == 0) save();
    }

    private static void update(Minecraft client, String world) {
        List<Cannon> seen = new ArrayList<>();
        for (Entity entity : client.level.entitiesForRendering()) {
            if (!(entity instanceof Slime slime)) continue;
            Cannon cannon = find(world, slime.position(), seen);
            if (!slime.isAlive() || slime.isDeadOrDying()) {
                if (cannon != null) {
                    CANNONS.remove(cannon);
                    changed = true;
                }
                continue;
            }
            if (cannon == null) {
                cannon = new Cannon();
                cannon.world = world;
                CANNONS.add(cannon);
            }
            Vec3 view = slime.getViewVector(1.0F);
            if (!slime.position().equals(cannon.position) || !view.equals(cannon.view)) changed = true;
            cannon.position = slime.position();
            if (cannon.first == null) cannon.first = cannon.position;
            if (cannon.first.distanceToSqr(cannon.position) > 1.0) cannon.mobile = true;
            cannon.view = view;
            cannon.width = slime.getBbWidth();
            cannon.height = slime.getBbHeight();
            cannon.missing = 0;
            seen.add(cannon);
        }

        if (ticksInLevel < SETTLE_TICKS) return; // entities are still arriving after a join
        for (Iterator<Cannon> iterator = CANNONS.iterator(); iterator.hasNext();) {
            Cannon cannon = iterator.next();
            if (!cannon.world.equals(world) || seen.contains(cannon)) continue;
            if (cannon.mobile) {
                iterator.remove();
                changed = true;
                continue;
            }
            boolean checkable = client.player.position().distanceTo(cannon.position) <= VERIFY_RANGE
                && client.level.getChunkSource().hasChunk((int) Math.floor(cannon.position.x) >> 4, (int) Math.floor(cannon.position.z) >> 4);
            if (!checkable) {
                cannon.missing = 0;
            } else if (++cannon.missing > MISSING_TICKS) {
                iterator.remove();
                changed = true;
            }
        }
    }

    /** The remembered cannon at this spot that has not already been matched this tick. */
    private static Cannon find(String world, Vec3 position, List<Cannon> taken) {
        Cannon best = null;
        double bestDistance = 1.5 * 1.5;
        for (Cannon cannon : CANNONS) {
            double distance = cannon.position.distanceToSqr(position);
            if (cannon.world.equals(world) && distance <= bestDistance && !taken.contains(cannon)) {
                best = cannon;
                bestDistance = distance;
            }
        }
        return best;
    }

    private static void draw(Minecraft client, String world, int length, int direction) {
        for (Cannon cannon : CANNONS) {
            if (!cannon.world.equals(world) || client.player.position().distanceTo(cannon.position) > DRAW_RANGE) continue;
            Vec3 line = cannon.view.scale(direction).normalize();
            Vec3 flat = new Vec3(line.x, 0.0, line.z).normalize();
            if (flat.lengthSqr() < 0.0001) flat = new Vec3(0.0, 0.0, 1.0);
            Vec3 start = cannon.position.add(0.0, cannon.height * 0.5, 0.0)
                .add(flat.scale(Math.max(0.72, cannon.width * 0.5 + 0.12)));
            int sample = 0;
            for (double distance = 0.0; distance <= length; distance += SPACING) {
                if ((sample++ + ticks / 2) % PASSES != 0) continue;
                Vec3 point = start.add(line.scale(distance));
                if (hitsCannon(world, cannon, point)) break;
                client.particleEngine.createParticle(ParticleTypes.END_ROD, point.x, point.y, point.z, 0.0, 0.0, 0.0);
            }
        }
    }

    private static boolean hitsCannon(String world, Cannon own, Vec3 point) {
        for (Cannon other : CANNONS) {
            if (other == own || !other.world.equals(world)) continue;
            double half = other.width * 0.5;
            Vec3 p = other.position;
            if (new AABB(p.x - half, p.y, p.z - half, p.x + half, p.y + other.height, p.z + half).contains(point)) return true;
        }
        return false;
    }

    private static void load() {
        try {
            if (!Files.exists(FILE)) return;
            for (String text : Files.readAllLines(FILE)) {
                String[] part = text.split("\t");
                if (part.length != 9) continue;
                try {
                    Cannon cannon = new Cannon();
                    cannon.world = part[0];
                    cannon.position = new Vec3(Double.parseDouble(part[1]), Double.parseDouble(part[2]), Double.parseDouble(part[3]));
                    cannon.view = new Vec3(Double.parseDouble(part[4]), Double.parseDouble(part[5]), Double.parseDouble(part[6]));
                    cannon.first = cannon.position;
                    cannon.width = Double.parseDouble(part[7]);
                    cannon.height = Double.parseDouble(part[8]);
                    CANNONS.add(cannon);
                } catch (NumberFormatException ignored) {
                }
            }
        } catch (IOException e) {
            System.err.println("[CannonLines] Could not load cannons: " + e.getMessage());
        }
    }

    private static void save() {
        changed = false;
        List<String> lines = new ArrayList<>();
        for (Cannon c : CANNONS) {
            if (c.mobile) continue;
            lines.add(String.join("\t", c.world, "" + c.position.x, "" + c.position.y, "" + c.position.z,
                "" + c.view.x, "" + c.view.y, "" + c.view.z, "" + c.width, "" + c.height));
        }
        try {
            Files.createDirectories(FILE.getParent());
            Files.write(FILE, lines);
        } catch (IOException e) {
            System.err.println("[CannonLines] Could not save cannons: " + e.getMessage());
        }
    }
}
