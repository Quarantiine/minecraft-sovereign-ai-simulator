package com.example.mixin.client;

import com.example.client.ExampleModClient;
import com.example.client.renderer.SectorCallHologramRenderer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.util.hit.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Intercepts:
 * <ul>
 *   <li>{@link MinecraftClient#doAttack()} when the player holds the Command Scepter and an active tactical/open-air/modifier action consumes the click, or passes through friendly minions;</li>
 *   <li>{@link MinecraftClient#doItemUse()} ONLY when the player presses {@code Cmd/Ctrl + Right-Click} while holding the Command Scepter in {@code FOLLOW} or {@code STAY} mode (leaving normal Right-Click, chests, minion gear, and all other modes intact).</li>
 * </ul>
 */
@Mixin(MinecraftClient.class)
public class MinecraftClientMixin {

	@Unique
	private HitResult sovereignSavedCrosshairTarget = null;

	@Unique
	private HitResult sovereignSavedBreakingCrosshairTarget = null;

	@Inject(method = "doItemUse", at = @At("HEAD"), cancellable = true)
	private void onPreDoItemUse(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
		MinecraftClient client = (MinecraftClient) (Object) this;
		if (ExampleModClient.handlePreDoItemUse(client)) {
			try {
				client.options.useKey.setPressed(false);
			} catch (Throwable ignored) {}
			ci.cancel();
		}
	}

	@Inject(method = "doAttack", at = @At("HEAD"), cancellable = true)
	private void onPreDoAttack(CallbackInfoReturnable<Boolean> cir) {
		MinecraftClient client = (MinecraftClient) (Object) this;
		if (ExampleModClient.handlePreDoAttack(client)) {
			try {
				client.options.attackKey.setPressed(false);
			} catch (Throwable ignored) {}
			cir.setReturnValue(false);
			return;
		}

		HitResult repick = ExampleModClient.resolveMeleePassThroughTarget(client);
		if (repick != null && this.sovereignSavedCrosshairTarget == null) {
			this.sovereignSavedCrosshairTarget = client.crosshairTarget;
			client.crosshairTarget = repick;
		}
	}

	@Inject(method = "doAttack", at = @At("RETURN"))
	private void onPostDoAttack(CallbackInfoReturnable<Boolean> cir) {
		if (this.sovereignSavedCrosshairTarget != null) {
			MinecraftClient client = (MinecraftClient) (Object) this;
			client.crosshairTarget = this.sovereignSavedCrosshairTarget;
			this.sovereignSavedCrosshairTarget = null;
		}
	}

	@Inject(method = "hasOutline(Lnet/minecraft/entity/Entity;)Z", at = @At("RETURN"), cancellable = true)
	private void onHasOutline(Entity entity, CallbackInfoReturnable<Boolean> cir) {
		if (!cir.getReturnValueZ()
			&& SectorCallHologramRenderer.isEntityHighlightedInSector((MinecraftClient) (Object) this, entity)) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "handleBlockBreaking(Z)V", at = @At("HEAD"))
	private void onPreHandleBlockBreaking(boolean breaking, org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
		if (!breaking) {
			return;
		}
		MinecraftClient client = (MinecraftClient) (Object) this;
		HitResult repick = ExampleModClient.resolveMeleePassThroughTarget(client);
		if (repick != null && repick.getType() == HitResult.Type.BLOCK && this.sovereignSavedBreakingCrosshairTarget == null) {
			this.sovereignSavedBreakingCrosshairTarget = client.crosshairTarget;
			client.crosshairTarget = repick;
		}
	}

	@Inject(method = "handleBlockBreaking(Z)V", at = @At("RETURN"))
	private void onPostHandleBlockBreaking(boolean breaking, org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
		if (this.sovereignSavedBreakingCrosshairTarget != null) {
			MinecraftClient client = (MinecraftClient) (Object) this;
			client.crosshairTarget = this.sovereignSavedBreakingCrosshairTarget;
			this.sovereignSavedBreakingCrosshairTarget = null;
		}
	}
}
