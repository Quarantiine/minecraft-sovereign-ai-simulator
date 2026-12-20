package com.example.mixin;

import com.example.entity.ai.logistics.MinionLogisticsPerfCache;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Invalidates ephemeral item-count and negative-scavenge caches as soon as a player closes
 * a storage container so newly restocked chests are spotted immediately without waiting for TTL expiry.
 */
@Mixin(ScreenHandler.class)
public abstract class ScreenHandlerMixin {

	@Inject(method = "onClosed", at = @At("TAIL"))
	private void sovereign$invalidateStorageCountsOnClose(PlayerEntity player, CallbackInfo ci) {
		if (player == null || player.getWorld().isClient) {
			return;
		}
		ScreenHandler self = (ScreenHandler) (Object) this;
		if (self instanceof PlayerScreenHandler) {
			return;
		}
		if (self.slots.size() > 36) {
			MinionLogisticsPerfCache.invalidateItemCounts();
		}
	}
}
