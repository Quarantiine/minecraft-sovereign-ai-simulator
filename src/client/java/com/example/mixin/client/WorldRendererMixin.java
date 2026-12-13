package com.example.mixin.client;

import com.example.client.renderer.SectorCallHologramRenderer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Overrides entity outline color solely during {@link WorldRenderer#render} for entities
 * highlighted inside the Command Scepter's active 90° forward sector call so attack targets
 * glow crimson while owned minions keep their squad colors.
 */
@Mixin(WorldRenderer.class)
public class WorldRendererMixin {

	@Redirect(
		method = "render",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/entity/Entity;getTeamColorValue()I"
		)
	)
	private int sovereign$overrideSectorOutlineColor(Entity entity) {
		Integer overrideColor = SectorCallHologramRenderer.getSectorOutlineColorOverride(
			MinecraftClient.getInstance(),
			entity
		);
		return overrideColor != null ? overrideColor : entity.getTeamColorValue();
	}
}
