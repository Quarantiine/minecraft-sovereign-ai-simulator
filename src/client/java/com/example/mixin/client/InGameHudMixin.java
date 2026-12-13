package com.example.mixin.client;

import com.example.client.renderer.SquadCommandHudRenderer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lifts vanilla's action-bar overlay (such as the Arcane Build Flight status bar) upward whenever
 * {@link SquadCommandHudRenderer} is displayed above the hotbar so the two labels never overlap.
 */
@Mixin(InGameHud.class)
public class InGameHudMixin {

	@Inject(
		method = "renderOverlayMessage",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/gui/DrawContext;drawTextWithBackground(Lnet/minecraft/client/font/TextRenderer;Lnet/minecraft/text/Text;IIII)I"
		)
	)
	private void onBeforeRenderOverlayText(DrawContext context, RenderTickCounter tickCounter, CallbackInfo ci) {
		float lift = SquadCommandHudRenderer.getOverlayLiftOffset(MinecraftClient.getInstance());
		if (lift != 0.0F) {
			context.getMatrices().translate(0.0F, lift, 0.0F);
		}
	}
}
