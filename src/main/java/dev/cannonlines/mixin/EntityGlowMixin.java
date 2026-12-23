package dev.cannonlines.mixin;

import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import dev.cannonlines.CannonLinesClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Minecraft builds entity render states before drawing them.
 * Setting outlineColor on that state is what adds the entity to the outline pass.
 */
@Mixin(EntityRenderer.class)
public abstract class EntityGlowMixin {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void cannonlines$markPlayerOutline(Entity entity, EntityRenderState state,
                                               float tickProgress, CallbackInfo ci) {
        if (entity instanceof Player player
            && player.getUUID().equals(CannonLinesClient.getMarkedPlayerId())) {
            state.outlineColor = 0xFFFF3333;
        }
    }
}
