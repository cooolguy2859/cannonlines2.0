package dev.cannonlines;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.cubemob.Slime;
import net.minecraft.world.phys.AABB;

/** Finds the nearest cannon and raid TNT for the alerts panel. */
final class Detection {
    private static final double RANGE = 128.0;

    private Detection() {}

    /** Cannons are slime entities. */
    static Entity nearestCannon(Minecraft client) {
        return nearest(client, entity -> entity instanceof Slime && entity.isAlive());
    }

    /** Raid TNT is primed TNT with a text display floating above it. */
    static Entity nearestRaidTnt(Minecraft client) {
        return nearest(client, entity -> entity instanceof PrimedTnt && hasTextAbove(client, entity));
    }

    private static boolean hasTextAbove(Minecraft client, Entity tnt) {
        for (Entity display : client.level.getEntities(tnt, tnt.getBoundingBox().inflate(1.25, 4.0, 1.25),
                entity -> entity.getType() == EntityTypes.TEXT_DISPLAY)) {
            if (display.getY() - tnt.getY() >= -0.1) return true;
        }
        return false;
    }

    private static Entity nearest(Minecraft client, java.util.function.Predicate<Entity> filter) {
        Entity best = null;
        double bestDistance = RANGE * RANGE;
        for (Entity entity : client.level.getEntities(client.player, client.player.getBoundingBox().inflate(RANGE), filter)) {
            double distance = client.player.distanceToSqr(entity);
            if (distance <= bestDistance) {
                best = entity;
                bestDistance = distance;
            }
        }
        return best;
    }

    static List<Hud.Row> rows(Minecraft client) {
        List<Hud.Row> rows = new ArrayList<>();
        Entity cannon = nearestCannon(client);
        if (cannon != null) rows.add(row("Cannon", client.player.distanceTo(cannon), 0xFFFFFFFF));
        Entity tnt = nearestRaidTnt(client);
        if (tnt != null) rows.add(row("Raid TNT", client.player.distanceTo(tnt), 0xFFFF5555));
        return rows;
    }

    private static Hud.Row row(String name, float distance, int color) {
        return new Hud.Row(name + " \u2022 " + Math.round(distance) + " blocks", color);
    }
}
