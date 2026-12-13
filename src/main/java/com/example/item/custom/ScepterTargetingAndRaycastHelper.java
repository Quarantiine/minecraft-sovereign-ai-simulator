package com.example.item.custom;

import static com.example.item.custom.CommandScepterItem.*;

import com.example.component.CommandMode;
import com.example.component.SquadGroup;
import com.example.entity.ModEntities;
import com.example.entity.custom.MinionEntity;
import com.example.entity.custom.MinionRole;
import java.util.Comparator;
import java.util.List;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.boss.WitherEntity;
import net.minecraft.entity.boss.dragon.EnderDragonEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.mob.ElderGuardianEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.WardenEntity;
import net.minecraft.entity.passive.AbstractHorseEntity;
import net.minecraft.entity.passive.IronGolemEntity;
import net.minecraft.entity.passive.MerchantEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

/**
 * Handles mob recruitment/boss safety checks and crosshair entity/block raycasting
 * for {@link CommandScepterItem}.
 */
public final class ScepterTargetingAndRaycastHelper {

	private ScepterTargetingAndRaycastHelper() {}

	/**
	 * Builds a full-world-height cylinder box horizontally expanded around the commander so high-altitude
	 * commanders can still dispatch and command grounded selected minions far below.
	 */
	public static Box createFullHeightCommandBox(PlayerEntity player, World world, double horizRadius) {
		double r = Math.max(horizRadius, 96.0D);
		int minY = world != null ? world.getBottomY() : -64;
		int maxY = world != null ? world.getTopY() : 320;
		return new Box(
			player.getX() - r, minY, player.getZ() - r,
			player.getX() + r, maxY, player.getZ() + r
		);
	}

	/**
	 * Returns true if the entity is a vanilla boss or a modded boss tagged in {@code #c:bosses}.
	 */
	public static boolean isBossEntity(Entity entity) {
		if (entity == null) {
			return false;
		}
		if (entity instanceof EnderDragonEntity
			|| entity instanceof WitherEntity
			|| entity instanceof WardenEntity
			|| entity instanceof ElderGuardianEntity) {
			return true;
		}
		try {
			EntityType<?> type = entity.getType();
			return type != null && type.isIn(C_BOSSES);
		} catch (Throwable ignored) {
			return false;
		}
	}

	/**
	 * Validates whether an entity can be recruited into a minion thrall in {@link CommandMode#RECRUIT}.
	 * Excludes players, existing minions, dead entities, vanilla bosses, and modded bosses ({@code #c:bosses}).
	 */
	public static boolean isRecruitableMob(Entity entity) {
		return entity instanceof MobEntity
			&& !(entity instanceof MinionEntity)
			&& !(entity instanceof PlayerEntity)
			&& entity.isAlive()
			&& !isBossEntity(entity);
	}

	/**
	 * Transfigures an arbitrary living non-boss mob into an obedient {@link MinionEntity} thrall.
	 * Copies spatial coordinates, orientation, custom name, and equipment across all 6 slots.
	 * Discards original entity, binds owner, and emits conversion VFX/SFX.
	 *
	 * @param world  The server world.
	 * @param owner  The player claiming the thrall.
	 * @param target The original mob being transfigured.
	 * @return The newly spawned MinionEntity, or null if instantiation failed or target is a boss.
	 */
	public static boolean checkMinionCapAndRecruitmentAllowed(ServerWorld world, PlayerEntity owner, boolean isRecruitment) {
		if (world == null || owner == null) {
			return true;
		}
		com.example.config.SovereignServerConfig cfg = com.example.config.SovereignServerConfig.getInstance();
		net.minecraft.server.network.ServerPlayerEntity serverPlayer =
			owner instanceof net.minecraft.server.network.ServerPlayerEntity sp ? sp : null;
		if (isRecruitment && (!cfg.isAllowMobRecruitment()
				|| (serverPlayer != null && !com.example.config.SovereignPermissions.canRecruitMobs(serverPlayer)))) {
			owner.sendMessage(Text.literal("§c✦ Mob recruitment is disabled by server config!§r"), true);
			return false;
		}
		if (serverPlayer != null && com.example.config.SovereignPermissions.canBypassLimits(serverPlayer)) {
			return true;
		}
		int maxPerPlayer = cfg.getMaxMinionsPerPlayer();
		if (maxPerPlayer > 0 && world.getServer() != null) {
			int owned = com.example.command.SovereignAdminCommands.countLoadedMinions(world.getServer(), owner.getUuid());
			if (owned >= maxPerPlayer) {
				owner.sendMessage(Text.literal("§c✦ Minion cap reached (" + maxPerPlayer + " max per player)!§r"), true);
				return false;
			}
		}
		int maxServerWide = cfg.getMaxMinionsServerWide();
		if (maxServerWide > 0 && world.getServer() != null) {
			int total = com.example.command.SovereignAdminCommands.countLoadedMinions(world.getServer(), null);
			if (total >= maxServerWide) {
				owner.sendMessage(Text.literal("§c✦ Server-wide minion cap reached (" + maxServerWide + ")!§r"), true);
				return false;
			}
		}
		return true;
	}

	public static MinionEntity transfigureEntityToMinion(ServerWorld world, PlayerEntity owner, MobEntity target) {
		if (target == null || isBossEntity(target)) {
			if (owner != null && target != null) {
				owner.sendMessage(Text.literal("§c✦ Boss entities are too powerful to enthrall!§r"), true);
			}
			return null;
		}
		if (!checkMinionCapAndRecruitmentAllowed(world, owner, true)) {
			return null;
		}
		MinionEntity minion = ModEntities.MINION.create(world);
		if (minion == null) {
			return null;
		}

		// 1. Copy position and orientation
		minion.refreshPositionAndAngles(target.getX(), target.getY(), target.getZ(), target.getYaw(), target.getPitch());
		minion.setVelocity(target.getVelocity());

		// 2. Copy custom name if present
		if (target.hasCustomName()) {
			minion.setCustomName(target.getCustomName());
			minion.setCustomNameVisible(target.isCustomNameVisible());
		}

		// 3. Clean-slate equipment & inventory: Newly converted minions start completely empty
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			minion.equipStack(slot, ItemStack.EMPTY);
		}

		// 5. Bind ownership and prime minion state in standby
		minion.setOwner(owner);
		SquadGroup heldSquad = getHeldTargetSquad(owner);
		if (!heldSquad.isWildcard()) {
			minion.setSquad(heldSquad);
		}
		MinionRole heldRole = getHeldTargetRole(owner);
		if (heldRole != null) {
			minion.setRole(heldRole);
		} else {
			minion.setRole(MinionRole.AUTO);
		}
		minion.setSitting(true);
		minion.setGuardAnchorPos(minion.getBlockPos());
		minion.getNavigation().stop();
		minion.setTarget(null);

		// 6. Arcane particle beams and conversion audio
		world.spawnParticles(ParticleTypes.ENCHANT, target.getX(), target.getY() + 1.0, target.getZ(), 50, 0.5, 0.5, 0.5, 0.5);
		world.spawnParticles(ParticleTypes.PORTAL, target.getX(), target.getY() + 1.0, target.getZ(), 30, 0.5, 0.5, 0.5, 0.2);

		world.playSound(
			null,
			target.getX(),
			target.getY(),
			target.getZ(),
			SoundEvents.ENTITY_ZOMBIE_VILLAGER_CONVERTED,
			SoundCategory.PLAYERS,
			1.2F,
			1.0F
		);

		// 7. Discard original mob and spawn minion
		target.discard();
		world.spawnEntity(minion);

		// 8. Visual and textual user feedback
		String targetName = target.hasCustomName() ? target.getCustomName().getString() : target.getType().getName().getString();
		owner.sendMessage(Text.literal("§d✦ Enthrallment successful! Bound " + targetName + " (" + minion.getRole().getFormattedName() + "§d) as your minion thrall!§r"), true);

		return minion;
	}

	/**
	 * Checks if the entity is a valid hostile / attackable target for the player commander.
	 * Excludes spectators, dead entities, the commander player, player thralls owned by the commander,
	 * and other players (unless PvP rules apply).
	 *
	 * @param commander The commanding player.
	 * @param entity    The candidate entity.
	 * @return true if the entity is an attackable non-owned living entity.
	 */
	public static boolean isTargetableEntity(PlayerEntity commander, Entity entity) {
		if (entity == null || entity.isSpectator() || !entity.isAlive() || entity.equals(commander)) {
			return false;
		}
		if (entity instanceof MinionEntity minion && minion.isOwner(commander)) {
			return false;
		}
		if (commander != null && commander.isTeammate(entity)) {
			return false;
		}
		if (entity instanceof PlayerEntity || entity instanceof MinionEntity) {
			if (commander != null && !commander.getWorld().isClient()) {
				return com.example.targeting.MinionPvpTargetingHelper.canDamageRivalEntity(commander.getWorld(), commander.getUuid(), entity);
			}
			if (entity instanceof PlayerEntity rivalPlayer) {
				return com.example.targeting.MinionPvpTargetingHelper.isAttackableRivalPlayer(rivalPlayer);
			}
			if (commander != null && entity instanceof MinionEntity rivalMinion && rivalMinion.isTamed() && rivalMinion.getOwnerUuid() != null) {
				PlayerEntity rivalOwner = commander.getWorld().getPlayerByUuid(rivalMinion.getOwnerUuid());
				if (rivalOwner != null && commander.isTeammate(rivalOwner)) {
					return false;
				}
			}
			return true;
		}
		return entity instanceof LivingEntity;
	}

	/**
	 * Evaluates whether an entity caught in the channeled 90° forward sector command area is a valid attackable target.
	 * Excludes villagers (and wandering traders), iron golems, armor stands, invulnerable/invisible entities,
	 * the commander's own mount or tamed pets, and scoreboard teammates so non-combatants caught in the cone
	 * are strictly protected from mass attacks.
	 *
	 * @param commander The commanding player.
	 * @param entity    The candidate entity.
	 * @return true if the entity is a valid target within the forward command sector.
	 */
	public static boolean isSectorTargetableEntity(PlayerEntity commander, Entity entity) {
		if (!isTargetableEntity(commander, entity)) {
			return false;
		}
		if (entity instanceof MerchantEntity || entity instanceof IronGolemEntity) {
			return false;
		}
		if (entity instanceof ArmorStandEntity || entity.isInvulnerable()) {
			return false;
		}
		if (commander != null) {
			if (entity.isInvisibleTo(commander) || commander.getVehicle() == entity || entity.hasPassenger(commander)) {
				return false;
			}
			if (entity instanceof TameableEntity tameable && tameable.isTamed() && commander.getUuid().equals(tameable.getOwnerUuid())) {
				return false;
			}
			if (entity instanceof AbstractHorseEntity horse && horse.isTame() && commander.getUuid().equals(horse.getOwnerUuid())) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Checks if an entity is an interactable candidate for crosshair raycasting.
	 * Returns true for owned minions (enabling individual minion follow commands)
	 * as well as valid hostile/attackable living entities.
	 *
	 * @param commander The commanding player.
	 * @param entity    The candidate entity.
	 * @return true if the entity is an owned minion or a valid targetable entity.
	 */
	public static boolean isRaycastInteractableEntity(PlayerEntity commander, Entity entity) {
		if (entity == null || entity.isSpectator() || !entity.isAlive() || entity.equals(commander)) {
			return false;
		}
		if (entity instanceof MinionEntity minion && minion.isOwner(commander)) {
			return true;
		}
		return isTargetableEntity(commander, entity);
	}

	/**
	 * Resolves the 3D center coordinate of an entity for precise line-of-sight and distance calculations.
	 *
	 * @param entity The target entity.
	 * @return Center coordinate vector.
	 */
	public static Vec3d getEntityCenter(Entity entity) {
		return new Vec3d(entity.getX(), entity.getY() + (entity.getHeight() * 0.5D), entity.getZ());
	}

	/**
	 * Calculates the squared perpendicular distance from a 3D point to a finite ray segment [rayStart, rayStart + rayDir * maxRange].
	 * Clamps projection parameter t to [0, maxRange] to correctly penalize points behind the ray or past its tip.
	 *
	 * @param rayStart Starting origin of the ray.
	 * @param rayDir   Direction vector of the ray.
	 * @param maxRange Maximum range of the ray.
	 * @param point    The target point in space.
	 * @return Squared distance from the point to the ray segment.
	 */
	public static double calculateDistanceSqToRay(Vec3d rayStart, Vec3d rayDir, double maxRange, Vec3d point) {
		if (rayDir.lengthSquared() < 1e-7) {
			return point.squaredDistanceTo(rayStart);
		}
		Vec3d dir = rayDir.normalize();
		Vec3d toPoint = point.subtract(rayStart);
		double t = toPoint.dotProduct(dir);
		double tClamped = Math.max(0.0D, Math.min(maxRange, t));
		Vec3d closestPointOnRay = rayStart.add(dir.multiply(tClamped));
		return point.squaredDistanceTo(closestPointOnRay);
	}

	/**
	 * Projects player crosshair line of sight up to {@code range} blocks, clipping against solid terrain
	 * and returning an {@link EntityHitResult} if an interactable living entity (owned minion or hostile)
	 * is aligned with the cursor.
	 *
	 * @param player The commanding player.
	 * @param range  Maximum raycast distance (typically {@link #MINION_COMMAND_RADIUS}).
	 * @return EntityHitResult if a valid entity intersects the crosshair, or null otherwise.
	 */
	public static EntityHitResult raycastEntityTarget(PlayerEntity player, double range) {
		Vec3d start = player.getCameraPosVec(1.0F);
		Vec3d rotation = player.getRotationVec(1.0F);
		Vec3d end = start.add(rotation.multiply(range));

		// 1. Clip against solid blocks in line of sight so entities behind solid walls are obstructed
		RaycastContext blockContext = new RaycastContext(
			start,
			end,
			RaycastContext.ShapeType.OUTLINE,
			RaycastContext.FluidHandling.NONE,
			player
		);
		BlockHitResult blockHit = player.getWorld().raycast(blockContext);
		double maxDistanceSq = range * range;
		if (blockHit != null && blockHit.getType() != HitResult.Type.MISS) {
			maxDistanceSq = start.squaredDistanceTo(blockHit.getPos());
		}

		// 2. Query entities within reach bounded by the block obstruction
		Box box = player.getBoundingBox().stretch(rotation.multiply(range)).expand(1.0D);
		return ProjectileUtil.raycast(
			player,
			start,
			end,
			box,
			entity -> isRaycastInteractableEntity(player, entity),
			maxDistanceSq
		);
	}

	/**
	 * Raycasts ground, structures, and blocks along the player's crosshair up to {@code range} blocks.
	 * In client contexts, respects the active camera position and orientation if available.
	 *
	 * @param player The commanding player.
	 * @param range  Maximum raycast distance (typically {@link #MINION_COMMAND_RADIUS}).
	 * @return BlockHitResult representing block contact or miss.
	 */
	public static BlockHitResult raycastBlockTarget(PlayerEntity player, double range) {
		if (player.getWorld().isClient() && CLIENT_TARGET_RESOLVER != null) {
			BlockHitResult clientHit = CLIENT_TARGET_RESOLVER.getTarget(player);
			if (clientHit != null) {
				return clientHit;
			}
		}
		Vec3d start = player.getCameraPosVec(1.0F);
		Vec3d rotation = player.getRotationVec(1.0F);
		Vec3d end = start.add(rotation.multiply(range));
		RaycastContext context = new RaycastContext(
			start,
			end,
			RaycastContext.ShapeType.OUTLINE,
			RaycastContext.FluidHandling.NONE,
			player
		);
		return player.getWorld().raycast(context);
	}

	/**
	 * Combined crosshair raycast targeting: prioritizes entity targets unless obstructed by terrain,
	 * falling back to block hits up to {@code range} blocks.
	 *
	 * @param player The commanding player.
	 * @param range  Maximum raycast distance.
	 * @return EntityHitResult if an entity is in crosshairs, BlockHitResult if block is hit, or null if miss.
	 */
	public static HitResult raycastTarget(PlayerEntity player, double range) {
		EntityHitResult entityHit = raycastEntityTarget(player, range);
		if (entityHit != null && entityHit.getType() != HitResult.Type.MISS) {
			return entityHit;
		}
		BlockHitResult blockHit = raycastBlockTarget(player, range);
		if (blockHit != null && blockHit.getType() != HitResult.Type.MISS) {
			return blockHit;
		}
		return blockHit;
	}

	/**
	 * Finds hostile mobs within {@code searchRadius} of an origin point, sorted by proximity
	 * to the commanding player's crosshair line-of-sight raycast vector.
	 *
	 * @param world        The world instance.
	 * @param player       The commanding player.
	 * @param origin       The center coordinates for bounding box search.
	 * @param searchRadius Search radius.
	 * @return The best aligned hostile MobEntity, or null if none found.
	 */
	public static MobEntity findBestHostileTargetNear(World world, PlayerEntity player, Vec3d origin, double searchRadius) {
		Box searchBox = new Box(
			origin.x - searchRadius, origin.y - searchRadius, origin.z - searchRadius,
			origin.x + searchRadius, origin.y + searchRadius, origin.z + searchRadius
		);
		List<MobEntity> hostiles = world.getEntitiesByClass(
			MobEntity.class,
			searchBox,
			e -> isTargetableEntity(player, e) && (e instanceof MobEntity)
		);
		if (hostiles.isEmpty()) {
			return null;
		}

		Vec3d rayStart = player.getCameraPosVec(1.0F);
		Vec3d rayDir = player.getRotationVec(1.0F);
		hostiles.sort(Comparator
			.comparingDouble((MobEntity mob) -> calculateDistanceSqToRay(rayStart, rayDir, MINION_COMMAND_RADIUS, getEntityCenter(mob)))
			.thenComparingDouble(mob -> mob.squaredDistanceTo(player))
		);
		return hostiles.get(0);
	}

	/**
	 * Finds either a hostile mob OR an opted-in attackable rival player/minion near {@code origin}
	 * when PvP targeting is permitted, sorted by alignment to the commander's crosshair vector.
	 */
	public static LivingEntity findBestCombatTargetNear(World world, PlayerEntity player, Vec3d origin, double searchRadius) {
		Box searchBox = new Box(
			origin.x - searchRadius, origin.y - searchRadius, origin.z - searchRadius,
			origin.x + searchRadius, origin.y + searchRadius, origin.z + searchRadius
		);
		List<LivingEntity> candidates = world.getEntitiesByClass(
			LivingEntity.class,
			searchBox,
			e -> {
				if (!e.isAlive() || e.isRemoved() || e.equals(player)) {
					return false;
				}
				java.util.UUID rivalOwner = com.example.targeting.MinionPvpTargetingHelper.resolveOwnerPlayerUuid(e);
				if (rivalOwner != null) {
					return !rivalOwner.equals(player.getUuid())
						&& com.example.targeting.MinionTargetFilterManager.getInstance().isPlayerTargeted(player.getUuid(), rivalOwner)
						&& com.example.targeting.MinionPvpTargetingHelper.canDamageRivalEntity(world, player.getUuid(), e);
				}
				return (e instanceof MobEntity) && isTargetableEntity(player, e);
			}
		);
		if (candidates.isEmpty()) {
			return null;
		}
		Vec3d rayStart = player.getCameraPosVec(1.0F);
		Vec3d rayDir = player.getRotationVec(1.0F);
		candidates.sort(Comparator
			.comparingDouble((LivingEntity e) -> calculateDistanceSqToRay(rayStart, rayDir, MINION_COMMAND_RADIUS, getEntityCenter(e)))
			.thenComparingDouble(e -> e.squaredDistanceTo(player))
		);
		return candidates.get(0);
	}
}
