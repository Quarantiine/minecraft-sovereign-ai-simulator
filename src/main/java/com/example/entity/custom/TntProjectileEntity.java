package com.example.entity.custom;

import com.example.config.MinionWorldProtectionHelper;
import com.example.config.SovereignPermissions;
import com.example.config.SovereignServerConfig;
import com.example.entity.ModEntities;
import com.example.targeting.MinionPvpTargetingHelper;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.block.BlockState;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.projectile.thrown.ThrownItemEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;
import net.minecraft.world.explosion.Explosion;
import net.minecraft.world.explosion.ExplosionBehavior;

/**
 * Custom projectile entity that launches like a thrown item (rendering as TNT),
 * leaves an active smoke and flame particle trail in flight, and triggers a TNT-strength
 * explosion upon impact with any block or entity.
 */
public class TntProjectileEntity extends ThrownItemEntity {

	public TntProjectileEntity(EntityType<? extends ThrownItemEntity> entityType, World world) {
		super(entityType, world);
	}

	public TntProjectileEntity(EntityType<? extends ThrownItemEntity> entityType, LivingEntity owner, World world) {
		super(entityType, owner, world);
	}

	public TntProjectileEntity(World world, LivingEntity owner) {
		super(ModEntities.TNT_PROJECTILE, owner, world);
	}

	@Override
	protected Item getDefaultItem() {
		return Items.TNT;
	}

	@Override
	public void tick() {
		super.tick();

		// Spawn visual particle trails while in flight on the client side
		if (this.getWorld().isClient()) {
			this.getWorld().addParticle(ParticleTypes.SMOKE, this.getX(), this.getY() + 0.1, this.getZ(), 0.0, 0.0, 0.0);
			if (this.random.nextFloat() < 0.6f) {
				this.getWorld().addParticle(ParticleTypes.FLAME, this.getX(), this.getY() + 0.1, this.getZ(), 0.0, 0.0, 0.0);
			}
		}
	}

	@Override
	protected void onCollision(HitResult hitResult) {
		super.onCollision(hitResult);

		// Handle explosion authoritatively on the server side to avoid desync
		if (!this.getWorld().isClient()) {
			boolean allowed = SovereignServerConfig.getInstance().isAllowTntProjectiles();
			if (allowed && this.getOwner() instanceof ServerPlayerEntity sp) {
				allowed = SovereignPermissions.canUseTnt(sp);
			}
			if (allowed && this.getWorld() instanceof ServerWorld serverWorld) {
				UUID ownerUuid = MinionPvpTargetingHelper.resolveOwnerPlayerUuid(this.getOwner());
				ExplosionBehavior protectionBehavior = new ExplosionBehavior() {
					@Override
					public Optional<Float> getBlastResistance(Explosion explosion, BlockView blockView, BlockPos pos, BlockState state, FluidState fluid) {
						if (!MinionWorldProtectionHelper.canModifyBlock(serverWorld, ownerUuid, pos)) {
							return Optional.of(3600000.0F);
						}
						return super.getBlastResistance(explosion, blockView, pos, state, fluid);
					}

					@Override
					public boolean canDestroyBlock(Explosion explosion, BlockView blockView, BlockPos pos, BlockState state, float power) {
						if (!MinionWorldProtectionHelper.canModifyBlock(serverWorld, ownerUuid, pos)) {
							return false;
						}
						return super.canDestroyBlock(explosion, blockView, pos, state, power);
					}
				};
				serverWorld.createExplosion(
					this,
					null,
					protectionBehavior,
					this.getX(),
					this.getY(),
					this.getZ(),
					4.0F,
					false,
					World.ExplosionSourceType.TNT
				);
			}
			this.discard();
		}
	}
}
