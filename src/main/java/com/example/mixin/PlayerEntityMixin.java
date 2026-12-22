package com.example.mixin;

import com.example.item.custom.ScepterWorldInteractionHelper;
import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Cancels vanilla's 5x airborne mining-speed penalty on both client and server while the player
 * is actively flying in Sovereign Command Scepter flight modes ({@code BUILD}, {@code MINE}, {@code DESIGN}).
 * This keeps client break prediction and server break validation synchronized, preventing block
 * break rubber-banding (break -> reappear -> disappear) and slow/stalled breaking while hovering.
 */
@Mixin(PlayerEntity.class)
public abstract class PlayerEntityMixin {

	@Redirect(
		method = "getBlockBreakingSpeed(Lnet/minecraft/block/BlockState;)F",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/player/PlayerEntity;isOnGround()Z")
	)
	private boolean sovereign$ignoreAirborneMiningPenaltyInFlight(PlayerEntity player, BlockState state) {
		if (ScepterWorldInteractionHelper.shouldIgnoreAirborneMiningPenalty(player)) {
			return true;
		}
		return player.isOnGround();
	}
}
