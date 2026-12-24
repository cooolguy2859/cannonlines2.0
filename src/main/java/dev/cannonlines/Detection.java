package dev.cannonlines;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.cubemob.Slime;
import net.minecraft.world.phys.AABB;

/** Small popups above the hunger bar: distance to the nearest cannon and raid TNT. */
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

    static void renderPopups(GuiGraphicsExtractor graphics) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.level == null) return;
        // Right edge lines up with the hunger bar; rows stack upward, clear of the air bubbles.
        int right = graphics.guiWidth() / 2 + 91;
        int y = graphics.guiHeight() - 63;
        Entity cannon = nearestCannon(client);
        if (cannon != null) {
            popup(graphics, client.font, "Cannon", client.player.distanceTo(cannon), 0xFFFFFFFF, right, y);
            y -= 13;
        }
        Entity tnt = nearestRaidTnt(client);
        if (tnt != null) popup(graphics, client.font, "Raid TNT", client.player.distanceTo(tnt), 0xFFFF5555, right, y);
    }

    private static void popup(GuiGraphicsExtractor graphics, Font font, String name, float distance,
                              int color, int right, int y) {
        String label = name + " \u2022 " + Math.round(distance) + " blocks";
        int left = right - font.width(label) - 6;
        graphics.fill(left, y, right, y + 12, 0x90000000);
        graphics.text(font, label, left + 3, y + 2, color, true);
    }
}
