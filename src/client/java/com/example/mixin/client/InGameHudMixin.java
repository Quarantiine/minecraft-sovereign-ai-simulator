package com.example.mixin.client;

import com.example.client.renderer.ActionBarHudRenderer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Redirects Minecraft's Action Bar overlay messages into {@link ActionBarHudRenderer} at the top-left
 * corner (stacked cleanly beneath active Staged Blueprint and Missing Block cards) and suppresses
 * ambient flight banners from overwriting recent user alerts or confirmations.
 */
@Mixin(InGameHud.class)
public class InGameHudMixin {

	@Shadow
	private Text overlayMessage;

	@Shadow
	private int overlayRemaining;

	@Shadow
	private boolean overlayTinted;

	@Inject(method = "setOverlayMessage", at = @At("HEAD"), cancellable = true)
	private void onSetOverlayMessage(Text message, boolean tinted, CallbackInfo ci) {
		if (!ActionBarHudRenderer.shouldAcceptOverlayMessage(message)) {
			ci.cancel();
		}
	}

	@Inject(method = "renderOverlayMessage", at = @At("HEAD"), cancellable = true)
	private void onRenderOverlayMessage(DrawContext context, RenderTickCounter tickCounter, CallbackInfo ci) {
		ActionBarHudRenderer.renderOverlayCard(
			context,
			MinecraftClient.getInstance(),
			this.overlayMessage,
			this.overlayRemaining,
			this.overlayTinted,
			tickCounter
		);
		ci.cancel();
	}
}
