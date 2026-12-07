package com.example.mixin;

import com.example.targeting.MinionPvpTargetingHelper;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.ProjectileEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Lets player-fired and ally-minion-fired projectiles (arrows, tridents, snowballs,
 * eggs, potions, frost grenades, TNT projectiles, modded projectiles) pass cleanly
 * through the commander's own minions so allies never body-block shots in combat.
 */
@Mixin(ProjectileEntity.class)
public abstract class ProjectileEntityMixin {

	@Inject(method = "canHit(Lnet/minecraft/entity/Entity;)Z", at = @At("HEAD"), cancellable = true)
	private void onCanHitPassThroughOwnMinions(Entity target, CallbackInfoReturnable<Boolean> cir) {
		ProjectileEntity self = (ProjectileEntity) (Object) this;
		if (MinionPvpTargetingHelper.isSameCommanderMinion(self.getOwner(), target)
				|| MinionPvpTargetingHelper.isSameCommanderProjectile(self, target)) {
			cir.setReturnValue(false);
		}
	}
}
