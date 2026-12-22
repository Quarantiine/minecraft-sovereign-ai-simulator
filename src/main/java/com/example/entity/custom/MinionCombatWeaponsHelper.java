package com.example.entity.custom;

import com.example.barrier.BarrierManager;
import com.example.config.MinionWorldProtectionHelper;
import com.example.config.SovereignServerConfig;
import com.example.construction.ConstructionManager;
import com.example.entity.ai.logistics.MinionInventoryStorageHelper;
import com.example.targeting.MinionPvpTargetingHelper;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.EnchantmentEffectComponentTypes;
import net.minecraft.component.type.ChargedProjectilesComponent;
import net.minecraft.component.type.FireworksComponent;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.passive.GolemEntity;
import net.minecraft.entity.passive.MerchantEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.FireworkRocketEntity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.CrossbowItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.TridentItem;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.chunk.WorldChunk;
import org.joml.Vector3f;

/**
 * Combat weapon intelligence for {@link MinionEntity}:
 * <ul>
 *   <li><b>Crossbows</b>: Preloading, Quick Charge pull time, Multishot fans, Piercing arrows, and explosive Firework Rockets.</li>
 *   <li><b>Tridents</b>: Single-instance Loyalty throw/catch support, Riptide wet spin-dash attacks with hazard/ceiling checks.</li>
 *   <li><b>Blast Awareness</b>: Protects owner builds, Sovereign Barriers, storage containers, and clustered allies from TNT Sticks, Frost Grenades, and explosive Fireworks.</li>
 *   <li><b>Curse Safety</b>: Headless-safe checks for Curse of Binding (skip auto-equip) and Curse of Vanishing (skip death drops).</li>
 * </ul>
 */
public final class MinionCombatWeaponsHelper {

	public static final double TNT_SAFETY_RADIUS = 6.0D;
	public static final double FROST_SAFETY_RADIUS = 4.5D;
	public static final double THROWER_CLEARANCE_RADIUS = 3.5D;
	public static final double RIPTIDE_MIN_RANGE_SQ = 9.0D; // 3.0m
	public static final double RIPTIDE_MAX_RANGE_SQ = 196.0D; // 14.0m
	public static final int RIPTIDE_SPIN_TICKS = 20;
	public static final int RIPTIDE_BASE_COOLDOWN_TICKS = 60;
	public static final float RIPTIDE_BASE_DAMAGE = 8.0F;
	public static final int LOYALTY_MIN_FLIGHT_TICKS = 6;
	public static final int LOYALTY_UNLOADED_RESTORE_TICKS = 20;
	public static final int LOYALTY_TIMEOUT_RESTORE_TICKS = 160;
	public static final double LOYALTY_CATCH_DISTANCE_SQ = 2.25D; // 1.5m

	private MinionCombatWeaponsHelper() {}

	// ---- Pure helpers (safe in headless unit tests) ----

	/**
	 * Computes symmetric yaw offsets in degrees for a projectile count and Multishot spread angle.
	 * For example, {@code (3, 10.0F)} yields {@code [-10.0F, 0.0F, 10.0F]}.
	 */
	public static float[] computeMultishotYawOffsets(int count, float spreadDegrees) {
		int safeCount = Math.max(1, count);
		if (safeCount == 1 || spreadDegrees <= 0.0F) {
			return new float[] { 0.0F };
		}
		float[] offsets = new float[safeCount];
		if (safeCount == 3) {
			offsets[0] = -spreadDegrees;
			offsets[1] = 0.0F;
			offsets[2] = spreadDegrees;
			return offsets;
		}
		float step = (spreadDegrees * 2.0F) / (safeCount - 1);
		for (int i = 0; i < safeCount; i++) {
			offsets[i] = -spreadDegrees + step * i;
		}
		return offsets;
	}

	/**
	 * Rotates a direction vector around the vertical Y axis by {@code yawDegrees}.
	 */
	public static Vector3f rotateYaw(double dx, double dy, double dz, float yawDegrees) {
		if (Math.abs(yawDegrees) < 1.0E-4F) {
			return new Vector3f((float) dx, (float) dy, (float) dz);
		}
		double rad = Math.toRadians(yawDegrees);
		double cos = Math.cos(rad);
		double sin = Math.sin(rad);
		double rx = dx * cos - dz * sin;
		double rz = dx * sin + dz * cos;
		return new Vector3f((float) rx, (float) dy, (float) rz);
	}

	/**
	 * Returns true if {@code stack} is a Firework Rocket with at least one explosion star
	 * (flight-only rockets deal no combat damage and must never be loaded into crossbows).
	 */
	public static boolean isExplosiveFirework(ItemStack stack) {
		if (stack == null || stack.isEmpty() || !stack.isOf(Items.FIREWORK_ROCKET)) {
			return false;
		}
		try {
			FireworksComponent fw = stack.get(DataComponentTypes.FIREWORKS);
			return fw != null && fw.explosions() != null && !fw.explosions().isEmpty();
		} catch (Throwable ignored) {
			return false;
		}
	}

	/** Returns true if {@code stack} carries Curse of Binding ({@code PREVENT_ARMOR_CHANGE}). */
	public static boolean isCurseOfBinding(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return false;
		}
		try {
			return EnchantmentHelper.hasAnyEnchantmentsWith(stack, EnchantmentEffectComponentTypes.PREVENT_ARMOR_CHANGE);
		} catch (Throwable ignored) {
			return false;
		}
	}

	/** Returns true if {@code stack} carries Curse of Vanishing ({@code PREVENT_EQUIPMENT_DROP}). */
	public static boolean isCurseOfVanishing(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return false;
		}
		try {
			return EnchantmentHelper.hasAnyEnchantmentsWith(stack, EnchantmentEffectComponentTypes.PREVENT_EQUIPMENT_DROP);
		} catch (Throwable ignored) {
			return false;
		}
	}

	public static boolean isCrossbow(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return false;
		}
		return stack.isOf(Items.CROSSBOW) || stack.getItem() instanceof CrossbowItem;
	}

	public static boolean isTrident(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return false;
		}
		return stack.isOf(Items.TRIDENT) || stack.getItem() instanceof TridentItem;
	}

	public static boolean isCrossbowCharged(ItemStack stack) {
		if (!isCrossbow(stack)) {
			return false;
		}
		try {
			return CrossbowItem.isCharged(stack);
		} catch (Throwable ignored) {
			ChargedProjectilesComponent comp = stack.get(DataComponentTypes.CHARGED_PROJECTILES);
			return comp != null && !comp.isEmpty();
		}
	}

	public static boolean hasRiptide(ItemStack stack, LivingEntity entity) {
		if (!isTrident(stack)) {
			return false;
		}
		try {
			return EnchantmentHelper.getTridentSpinAttackStrength(stack, entity) > 0.0F;
		} catch (Throwable ignored) {
			return false;
		}
	}

	public static int getLoyaltyLevel(ServerWorld world, ItemStack stack, Entity entity) {
		if (world == null || !isTrident(stack)) {
			return 0;
		}
		try {
			return EnchantmentHelper.getTridentReturnAcceleration(world, stack, entity);
		} catch (Throwable ignored) {
			return 0;
		}
	}

	public static int getCrossbowPullTicks(ItemStack stack, MinionEntity minion) {
		if (!isCrossbow(stack)) {
			return 25;
		}
		try {
			int pull = CrossbowItem.getPullTime(stack, minion);
			return pull > 0 ? pull : 25;
		} catch (Throwable ignored) {
			return 25;
		}
	}

	public static boolean isProtectedFriendlyEntity(MinionEntity shooter, Entity candidate) {
		if (shooter == null || candidate == null || candidate == shooter) {
			return false;
		}
		if (candidate instanceof MerchantEntity || candidate instanceof GolemEntity) {
			return true;
		}
		if (candidate instanceof PlayerEntity player) {
			UUID ownerUuid = shooter.getOwnerUuid();
			if (ownerUuid != null && ownerUuid.equals(player.getUuid())) {
				return true;
			}
			if (shooter.isTeammate(player)) {
				return true;
			}
			if (ownerUuid != null && !MinionPvpTargetingHelper.canDamageRivalEntity(shooter.getWorld(), ownerUuid, player)) {
				return true;
			}
		}
		if (candidate instanceof MinionEntity otherMinion) {
			UUID ownerUuid = shooter.getOwnerUuid();
			UUID otherOwner = otherMinion.getOwnerUuid();
			if (ownerUuid != null && ownerUuid.equals(otherOwner)) {
				return true;
			}
			if (shooter.isTeammate(otherMinion)) {
				return true;
			}
			if (ownerUuid != null && otherOwner != null
				&& !MinionPvpTargetingHelper.canDamageRivalEntity(shooter.getWorld(), ownerUuid, otherMinion)) {
				return true;
			}
		}
		return false;
	}

	// ---- Blast awareness (TNT Stick, Frost Grenade, Explosive Fireworks) ----

	/**
	 * Evaluates whether firing an explosive/area projectile from {@code shooter} toward {@code target}
	 * is safe for the shooter, allies, villagers, Sovereign Barriers, active/completed blueprints, and storage.
	 */
	public static boolean isBlastShotSafe(
		ServerWorld world,
		MinionEntity shooter,
		LivingEntity target,
		boolean isTnt,
		boolean checkTerrain
	) {
		if (world == null || shooter == null || target == null) {
			return false;
		}
		double radius = isTnt ? TNT_SAFETY_RADIUS : FROST_SAFETY_RADIUS;
		UUID ownerUuid = shooter.getOwnerUuid();

		// 1. Thrower face-clearance check: refuse throwing if a solid block is immediately in front of the shooter
		Vec3d eyePos = shooter.getEyePos();
		Vec3d targetCenter = target.getPos().add(0.0D, target.getHeight() * 0.5D, 0.0D);
		Vec3d toTarget = targetCenter.subtract(eyePos);
		double dist = toTarget.length();
		if (dist < THROWER_CLEARANCE_RADIUS) {
			return false;
		}
		Vec3d probeEnd = eyePos.add(toTarget.normalize().multiply(Math.min(THROWER_CLEARANCE_RADIUS, dist)));
		BlockHitResult blockHit = world.raycast(new RaycastContext(
			eyePos,
			probeEnd,
			RaycastContext.ShapeType.COLLIDER,
			RaycastContext.FluidHandling.NONE,
			shooter
		));
		if (blockHit != null && blockHit.getType() == HitResult.Type.BLOCK) {
			return false;
		}

		// 2. Entity safety around thrower face AND target impact zone
		Box targetBox = Box.of(targetCenter, radius * 2.0D, radius * 2.0D, radius * 2.0D);
		Box clearanceBox = Box.of(eyePos.add(toTarget.normalize().multiply(1.5D)), THROWER_CLEARANCE_RADIUS * 2.0D, THROWER_CLEARANCE_RADIUS * 2.0D, THROWER_CLEARANCE_RADIUS * 2.0D);
		for (LivingEntity nearby : world.getEntitiesByClass(LivingEntity.class, targetBox.union(clearanceBox), Entity::isAlive)) {
			if (nearby == shooter || nearby == target) {
				continue;
			}
			if (isProtectedFriendlyEntity(shooter, nearby)) {
				if (nearby.squaredDistanceTo(targetCenter) <= radius * radius
					|| nearby.squaredDistanceTo(shooter.getPos()) <= THROWER_CLEARANCE_RADIUS * THROWER_CLEARANCE_RADIUS) {
					return false;
				}
			}
		}

		if (!checkTerrain) {
			return true;
		}

		// 3. Terrain protection around target impact zone (Barriers, Blueprints, Land Claims, Storage Containers)
		BlockPos centerPos = BlockPos.ofFloored(targetCenter);
		int r = (int) Math.ceil(radius);
		if (!MinionWorldProtectionHelper.canModifyBlock(world, ownerUuid, centerPos)) {
			return false;
		}
		BlockBox impactBlockBox = new BlockBox(
			centerPos.getX() - r, centerPos.getY() - r, centerPos.getZ() - r,
			centerPos.getX() + r, centerPos.getY() + r, centerPos.getZ() + r
		);
		if (ConstructionManager.getInstance().intersectsAnyConstructedStructure(impactBlockBox)) {
			return false;
		}
		// Sample center, 6 orthogonal faces, and 8 corners against sealed Sovereign Barriers
		BarrierManager barriers = BarrierManager.getInstance();
		int[] offsets = { -r, r };
		if (barriers.isPositionProtected(world, centerPos, ownerUuid)) {
			return false;
		}
		for (int d : offsets) {
			if (barriers.isPositionProtected(world, centerPos.add(d, 0, 0), ownerUuid)
				|| barriers.isPositionProtected(world, centerPos.add(0, d, 0), ownerUuid)
				|| barriers.isPositionProtected(world, centerPos.add(0, 0, d), ownerUuid)) {
				return false;
			}
		}
		for (int dx : offsets) {
			for (int dy : offsets) {
				for (int dz : offsets) {
					if (barriers.isPositionProtected(world, centerPos.add(dx, dy, dz), ownerUuid)) {
						return false;
					}
				}
			}
		}

		// Check loaded chunk block entities for storage containers within blast radius
		double radiusSq = radius * radius;
		int minCX = (centerPos.getX() - r) >> 4;
		int maxCX = (centerPos.getX() + r) >> 4;
		int minCZ = (centerPos.getZ() - r) >> 4;
		int maxCZ = (centerPos.getZ() + r) >> 4;
		for (int cx = minCX; cx <= maxCX; cx++) {
			for (int cz = minCZ; cz <= maxCZ; cz++) {
				if (!world.isChunkLoaded(cx, cz)) {
					continue;
				}
				WorldChunk chunk = world.getWorldChunk(new BlockPos(cx << 4, centerPos.getY(), cz << 4));
				if (chunk == null) {
					continue;
				}
				for (BlockEntity be : chunk.getBlockEntities().values()) {
					BlockPos bePos = be.getPos();
					if (bePos.getSquaredDistance(targetCenter) <= radiusSq
						&& MinionInventoryStorageHelper.isAllowedStorageBlockEntity(world, bePos, be)) {
						return false;
					}
				}
			}
		}
		return true;
	}

	public static boolean isTntShotSafe(ServerWorld world, MinionEntity shooter, LivingEntity target) {
		return isBlastShotSafe(world, shooter, target, true, true);
	}

	public static boolean isFrostShotSafe(ServerWorld world, MinionEntity shooter, LivingEntity target) {
		boolean checkTerrain = SovereignServerConfig.getInstance().isAllowFrostGrenadeTerrainGrief();
		return isBlastShotSafe(world, shooter, target, false, checkTerrain);
	}

	// ---- Crossbow preloading & firing (Quick Charge, Multishot, Piercing, Fireworks) ----

	/**
	 * Loads {@code crossbow} with explosive Firework Rockets (consumed from offhand or backpack; flight-only rockets skipped),
	 * or arrows from offhand/backpack (with standard arrow fallback), applying Multishot projectile count.
	 */
	public static boolean chargeCrossbow(ServerWorld world, MinionEntity minion, Hand hand, ItemStack crossbow) {
		if (world == null || minion == null || !isCrossbow(crossbow)) {
			return false;
		}
		if (isCrossbowCharged(crossbow)) {
			return true;
		}
		ItemStack ammo = findAndConsumeCrossbowAmmo(minion, hand);
		int count = 1;
		try {
			count = Math.max(1, EnchantmentHelper.getProjectileCount(world, crossbow, minion, 1));
		} catch (Throwable ignored) {}

		List<ItemStack> loaded = new ArrayList<>(count);
		for (int i = 0; i < count; i++) {
			loaded.add(ammo.copyWithCount(1));
		}
		crossbow.set(DataComponentTypes.CHARGED_PROJECTILES, ChargedProjectilesComponent.of(loaded));
		world.playSound(null, minion.getX(), minion.getY(), minion.getZ(), SoundEvents.ITEM_CROSSBOW_LOADING_END.value(), SoundCategory.PLAYERS, 1.0F, 1.0F);
		return true;
	}

	private static ItemStack findAndConsumeCrossbowAmmo(MinionEntity minion, Hand crossbowHand) {
		// 1. Prefer explosive Firework Rocket from opposite hand, then 9-slot backpack (consume 1; zero dupes)
		Hand otherHand = crossbowHand == Hand.MAIN_HAND ? Hand.OFF_HAND : Hand.MAIN_HAND;
		ItemStack otherStack = minion.getStackInHand(otherHand);
		if (isExplosiveFirework(otherStack)) {
			return otherStack.split(1);
		}
		SimpleInventory inv = minion.getInventory();
		if (inv != null) {
			for (int i = 0; i < inv.size(); i++) {
				ItemStack slot = inv.getStack(i);
				if (isExplosiveFirework(slot)) {
					ItemStack taken = slot.split(1);
					inv.markDirty();
					return taken;
				}
			}
			// 2. Check opposite hand / backpack for tipped/spectral/normal arrows (non-consuming fallback allowed)
			if (isArrowItem(otherStack)) {
				return otherStack.copyWithCount(1);
			}
			for (int i = 0; i < inv.size(); i++) {
				ItemStack slot = inv.getStack(i);
				if (isArrowItem(slot)) {
					return slot.copyWithCount(1);
				}
			}
		}
		return new ItemStack(Items.ARROW);
	}

	private static boolean isArrowItem(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return false;
		}
		return stack.isOf(Items.ARROW) || stack.isOf(Items.SPECTRAL_ARROW) || stack.isOf(Items.TIPPED_ARROW);
	}

	/**
	 * Fires a charged crossbow at {@code target}. Returns {@code false} if loaded with explosive Firework Rockets
	 * and the blast area is currently unsafe (holding the charge until clear).
	 */
	public static boolean fireChargedCrossbow(
		ServerWorld world,
		MinionEntity minion,
		LivingEntity target,
		ItemStack crossbow,
		Hand hand
	) {
		if (world == null || minion == null || target == null || !isCrossbow(crossbow)) {
			return false;
		}
		ChargedProjectilesComponent charged = crossbow.get(DataComponentTypes.CHARGED_PROJECTILES);
		if (charged == null || charged.isEmpty()) {
			return false;
		}
		List<ItemStack> projectiles = charged.getProjectiles();
		boolean containsFirework = false;
		for (ItemStack p : projectiles) {
			if (isExplosiveFirework(p)) {
				containsFirework = true;
				break;
			}
		}
		if (containsFirework && !isFrostShotSafe(world, minion, target)) {
			// Hold the loaded firework rocket until no ally/owner/villager (or protected build when grief enabled) is in blast zone
			return false;
		}

		float spread = 0.0F;
		try {
			spread = EnchantmentHelper.getProjectileSpread(world, crossbow, minion, 0.0F);
		} catch (Throwable ignored) {}
		float[] yawOffsets = computeMultishotYawOffsets(projectiles.size(), spread);

		double dx = target.getX() - minion.getX();
		double dy = target.getBodyY(0.3333333333333333D) - (minion.getEyeY() - 0.15D);
		double dz = target.getZ() - minion.getZ();
		double horizontalDist = Math.sqrt(dx * dx + dz * dz);
		float divergence = Math.max(0.5F, (float) (14 - world.getDifficulty().getId() * 4) * 0.5F);

		for (int i = 0; i < projectiles.size(); i++) {
			ItemStack proj = projectiles.get(i);
			if (proj == null || proj.isEmpty()) {
				continue;
			}
			float yawOffset = i < yawOffsets.length ? yawOffsets[i] : 0.0F;
			if (isExplosiveFirework(proj)) {
				Vector3f dir = rotateYaw(dx, dy, dz, yawOffset);
				FireworkRocketEntity rocket = new FireworkRocketEntity(
					world,
					proj.copyWithCount(1),
					minion,
					minion.getX(),
					minion.getEyeY() - 0.15D,
					minion.getZ(),
					true
				);
				rocket.setVelocity(dir.x, dir.y, dir.z, 1.6F, 1.0F);
				world.spawnEntity(rocket);
			} else {
				Vector3f dir = rotateYaw(dx, dy + horizontalDist * 0.10D, dz, yawOffset);
				PersistentProjectileEntity arrow = ProjectileUtil.createArrowProjectile(
					minion,
					proj.copyWithCount(1),
					1.0F,
					crossbow
				);
				arrow.pickupType = PersistentProjectileEntity.PickupPermission.DISALLOWED;
				arrow.setVelocity(dir.x, dir.y, dir.z, 3.15F, divergence);
				world.spawnEntity(arrow);
			}
		}

		crossbow.set(DataComponentTypes.CHARGED_PROJECTILES, ChargedProjectilesComponent.DEFAULT);
		if (crossbow.isDamageable()) {
			EquipmentSlot slot = hand == Hand.OFF_HAND ? EquipmentSlot.OFFHAND : EquipmentSlot.MAINHAND;
			crossbow.damage(containsFirework ? 3 : 1, minion, slot);
		}
		world.playSound(null, minion.getX(), minion.getY(), minion.getZ(), SoundEvents.ITEM_CROSSBOW_SHOOT, SoundCategory.PLAYERS, 1.0F, 1.0F / (minion.getRandom().nextFloat() * 0.4F + 0.8F));
		return true;
	}

	// ---- Trident Riptide wet dash ----

	/**
	 * Attempts a Riptide spin-dash toward {@code target} when the minion is wet (water or rain)
	 * and the destination path is safe (no lava/void/low-ceiling slam).
	 */
	public static boolean tryExecuteRiptideDash(
		ServerWorld world,
		MinionEntity minion,
		LivingEntity target,
		Hand hand,
		ItemStack trident
	) {
		if (world == null || minion == null || target == null || !isTrident(trident)) {
			return false;
		}
		if (minion.isSitting() || minion.isActivelyBuilding() || minion.isActivelyOrganizing()) {
			return false;
		}
		if (!minion.isTouchingWaterOrRain() || !minion.canTriggerRiptide()) {
			return false;
		}
		double distSq = minion.squaredDistanceTo(target);
		if (distSq < RIPTIDE_MIN_RANGE_SQ || distSq > RIPTIDE_MAX_RANGE_SQ) {
			return false;
		}
		if (!hasSafeRiptideDestination(world, minion, target)) {
			return false;
		}
		float strength;
		try {
			strength = EnchantmentHelper.getTridentSpinAttackStrength(trident, minion);
		} catch (Throwable ignored) {
			strength = 0.0F;
		}
		if (strength <= 0.0F) {
			return false;
		}

		double dx = target.getX() - minion.getX();
		double dy = (target.getY() + target.getHeight() * 0.5D) - minion.getY();
		double dz = target.getZ() - minion.getZ();
		double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (len < 1.0E-4D) {
			return false;
		}
		double speed = Math.min(1.8D, 0.95D + strength * 0.25D);
		double vx = (dx / len) * speed;
		double vz = (dz / len) * speed;
		double vy = (dy / len) * speed + 0.18D;

		// Clamp upward launch under low ceilings so underground Riptide dashes don't slam into stone
		BlockPos aboveMinion = minion.getBlockPos().up(2);
		if (!world.getBlockState(aboveMinion).getCollisionShape(world, aboveMinion).isEmpty()) {
			vy = Math.min(vy, 0.08D);
		}
		minion.setVelocity(vx, vy, vz);
		minion.velocityModified = true;
		minion.fallDistance = 0.0F;

		int combatPct = SovereignServerConfig.getInstance().getMinionCombatSpeedPercent();
		int cooldown = SovereignServerConfig.scaleIntervalTicks(RIPTIDE_BASE_COOLDOWN_TICKS, combatPct, 20);
		minion.startRiptideSpin(RIPTIDE_SPIN_TICKS, RIPTIDE_BASE_DAMAGE, trident, cooldown);

		if (trident.isDamageable()) {
			EquipmentSlot slot = hand == Hand.OFF_HAND ? EquipmentSlot.OFFHAND : EquipmentSlot.MAINHAND;
			trident.damage(1, minion, slot);
		}
		SoundEvent sound = strength >= 3.0F
			? SoundEvents.ITEM_TRIDENT_RIPTIDE_3.value()
			: (strength >= 2.0F ? SoundEvents.ITEM_TRIDENT_RIPTIDE_2.value() : SoundEvents.ITEM_TRIDENT_RIPTIDE_1.value());
		world.playSound(null, minion.getX(), minion.getY(), minion.getZ(), sound, SoundCategory.PLAYERS, 1.0F, 1.0F);
		return true;
	}

	private static boolean hasSafeRiptideDestination(ServerWorld world, MinionEntity minion, LivingEntity target) {
		BlockPos targetPos = target.getBlockPos();
		if (targetPos.getY() <= world.getBottomY() + 2) {
			return false;
		}
		for (int dy = 0; dy >= -2; dy--) {
			BlockPos check = targetPos.add(0, dy, 0);
			if (!world.isChunkLoaded(check.getX() >> 4, check.getZ() >> 4)) {
				return false;
			}
			BlockState state = world.getBlockState(check);
			if (state.isOf(Blocks.LAVA) || state.isOf(Blocks.LAVA_CAULDRON) || world.getFluidState(check).isIn(FluidTags.LAVA)) {
				return false;
			}
		}
		// Reject steep drops where there is no solid ground or water within 5 blocks beneath the target
		for (int dy = 0; dy >= -5; dy--) {
			BlockPos check = targetPos.add(0, dy, 0);
			BlockState state = world.getBlockState(check);
			if (!state.getCollisionShape(world, check).isEmpty() || world.getFluidState(check).isIn(FluidTags.WATER)) {
				return true;
			}
		}
		return false;
	}
}
