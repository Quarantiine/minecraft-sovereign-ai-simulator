package com.example.entity.ai.goal;

import com.example.entity.custom.MinionCombatWeaponsHelper;
import com.example.entity.custom.MinionEntity;
import com.example.entity.custom.MinionRole;
import com.example.item.ModItems;
import java.util.EnumSet;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.item.BowItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.TridentItem;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.UseAction;

/**
 * Tactical ranged skirmishing AI goal for {@link MinionEntity} thralls assigned the {@link MinionRole#WARRIOR} role
 * equipped with ranged weapons (bows, crossbows) or thrown weapons (tridents, frost grenades, tnt sticks).
 * <p>
 * Supports:
 * <ul>
 *   <li>Dynamic strafing and backpedaling within the engagement pocket.</li>
 *   <li>Trident Duality: Throws tridents at medium-long range (5–20 blocks), yielding to melee attack goal when within 5 blocks.</li>
 *   <li>Chargeable weapons (Bows, Crossbows, Tridents) with windup animation and instant thrown ordnance (Frost Grenades, TNT Sticks).</li>
 * </ul>
 */
public class MinionRangedAttackGoal extends Goal {

	private final MinionEntity minion;
	private final double speed;
	private final int attackInterval;

	private static final double MIN_RANGE = 8.0D;
	private static final double MIN_RANGE_SQ = MIN_RANGE * MIN_RANGE; // 64.0D
	private static final double MAX_RANGE = 16.0D;
	private static final double MAX_RANGE_SQ = MAX_RANGE * MAX_RANGE; // 256.0D

	private static final double TRIDENT_MELEE_RANGE = 5.0D;
	private static final double TRIDENT_MELEE_RANGE_SQ = TRIDENT_MELEE_RANGE * TRIDENT_MELEE_RANGE; // 25.0D
	private static final double TRIDENT_MAX_RANGE = 20.0D;
	private static final double TRIDENT_MAX_RANGE_SQ = TRIDENT_MAX_RANGE * TRIDENT_MAX_RANGE; // 400.0D

	private int cooldown = -1;
	private int targetSeeingTicker = 0;
	private boolean movingToLeft = false;
	private boolean backward = false;
	private int combatTicks = 0;

	public MinionRangedAttackGoal(MinionEntity minion, double speed, int attackInterval) {
		this.minion = minion;
		this.speed = speed;
		this.attackInterval = attackInterval;
		this.setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
	}

	/**
	 * Checks whether the minion thrall is currently wielding a ranged or thrown weapon
	 * (bow, crossbow, trident, frost grenade stick, tnt stick) in either hand.
	 *
	 * @return true if equipped with a ranged or thrown weapon.
	 */
	public boolean isHoldingRangedWeapon() {
		return MinionEntity.isRangedWeapon(this.minion.getMainHandStack())
			|| MinionEntity.isRangedWeapon(this.minion.getOffHandStack());
	}

	/**
	 * Legacy compatibility method checking whether the minion is wielding a bow, crossbow, or thrown weapon.
	 */
	public boolean isHoldingBow() {
		return isHoldingRangedWeapon();
	}

	/**
	 * Checks whether the minion is specifically wielding a Trident in either hand.
	 */
	public boolean isHoldingTrident() {
		ItemStack main = this.minion.getMainHandStack();
		ItemStack off = this.minion.getOffHandStack();
		return main.isOf(Items.TRIDENT) || main.getItem() instanceof TridentItem
			|| off.isOf(Items.TRIDENT) || off.getItem() instanceof TridentItem;
	}

	private Hand getHoldingHand() {
		ItemStack mainStack = this.minion.getMainHandStack();
		if (MinionEntity.isRangedWeapon(mainStack)) {
			return Hand.MAIN_HAND;
		}
		return Hand.OFF_HAND;
	}

	@Override
	public boolean canStart() {
		if (!this.minion.isAlive() || !this.minion.isTamed() || this.minion.isSitting() || this.minion.matchesRole(MinionRole.BUILDER)) {
			return false;
		}
		boolean isWarrior = this.minion.matchesRole(MinionRole.WARRIOR);
		boolean isSentinelWarriorMode = this.minion.matchesRole(MinionRole.SENTINEL)
				&& !this.minion.shouldSuppressCombatForHealing();
		if (!isWarrior && !isSentinelWarriorMode) {
			return false;
		}
		LivingEntity target = this.minion.getTarget();
		if (target == null || !target.isAlive()) {
			return false;
		}
		if (!this.isHoldingRangedWeapon()) {
			return false;
		}
		// Trident Duality & Riptide:
		// - Riptide tridents are NEVER thrown; only enter this goal when wet, off cooldown, and in dash range.
		// - Normal/Loyalty tridents yield to MeleeAttackGoal when within 5 blocks.
		if (this.isHoldingTrident()) {
			ItemStack mainStack = this.minion.getMainHandStack();
			boolean isPureRangedOffhand = MinionEntity.isRangedWeapon(this.minion.getOffHandStack()) && !MinionEntity.isMeleeWeapon(this.minion.getOffHandStack());
			if (!isPureRangedOffhand && MinionCombatWeaponsHelper.isTrident(mainStack)) {
				double distSq = this.minion.squaredDistanceTo(target.getX(), target.getY(), target.getZ());
				if (MinionCombatWeaponsHelper.hasRiptide(mainStack, this.minion)) {
					if (!this.minion.isTouchingWaterOrRain()
						|| !this.minion.canTriggerRiptide()
						|| distSq < MinionCombatWeaponsHelper.RIPTIDE_MIN_RANGE_SQ
						|| distSq > MinionCombatWeaponsHelper.RIPTIDE_MAX_RANGE_SQ) {
						return false;
					}
				} else if (distSq <= TRIDENT_MELEE_RANGE_SQ) {
					return false;
				}
			}
		}
		return true;
	}

	@Override
	public boolean shouldContinue() {
		if (!this.minion.isAlive() || !this.minion.isTamed() || this.minion.isSitting()) {
			return false;
		}
		boolean isWarrior = this.minion.matchesRole(MinionRole.WARRIOR);
		boolean isSentinelWarriorMode = this.minion.matchesRole(MinionRole.SENTINEL)
				&& !this.minion.shouldSuppressCombatForHealing();
		if (!isWarrior && !isSentinelWarriorMode) {
			return false;
		}
		LivingEntity target = this.minion.getTarget();
		if (target == null || !target.isAlive()) {
			return false;
		}
		if (!this.isHoldingRangedWeapon()) {
			return false;
		}
		// Trident Duality & Riptide: yield to MeleeAttackGoal when close or when a Riptide trident cannot dash
		if (this.isHoldingTrident()) {
			ItemStack mainStack = this.minion.getMainHandStack();
			boolean isPureRangedOffhand = MinionEntity.isRangedWeapon(this.minion.getOffHandStack()) && !MinionEntity.isMeleeWeapon(this.minion.getOffHandStack());
			if (!isPureRangedOffhand && MinionCombatWeaponsHelper.isTrident(mainStack)) {
				double distSq = this.minion.squaredDistanceTo(target.getX(), target.getY(), target.getZ());
				if (MinionCombatWeaponsHelper.hasRiptide(mainStack, this.minion)) {
					if (!this.minion.isTouchingWaterOrRain()
						|| !this.minion.canTriggerRiptide()
						|| distSq < MinionCombatWeaponsHelper.RIPTIDE_MIN_RANGE_SQ
						|| distSq > MinionCombatWeaponsHelper.RIPTIDE_MAX_RANGE_SQ) {
						return false;
					}
				} else if (distSq <= TRIDENT_MELEE_RANGE_SQ) {
					return false;
				}
			}
		}
		return (this.canStart() || !this.minion.getNavigation().isIdle());
	}

	@Override
	public void start() {
		super.start();
		this.minion.setAttacking(true);
		this.minion.setArcaneLevitating(false);
		if (!this.minion.hasVehicle()) {
			this.minion.setNoGravity(false);
		}
	}

	@Override
	public void stop() {
		super.stop();
		this.minion.setAttacking(false);
		this.targetSeeingTicker = 0;
		this.cooldown = -1;
		this.combatTicks = 0;
		this.minion.clearActiveItem();
	}

	@Override
	public void tick() {
		LivingEntity target = this.minion.getTarget();
		if (target == null) {
			return;
		}
		if (this.minion.hasNoGravity() && !this.minion.isArcaneLevitating() && !this.minion.hasVehicle()) {
			this.minion.setNoGravity(false);
		}

		double distSq = this.minion.squaredDistanceTo(target.getX(), target.getY(), target.getZ());
		boolean canSee = this.minion.getVisibilityCache().canSee(target);

		if (canSee) {
			this.targetSeeingTicker = Math.max(0, this.targetSeeingTicker) + 1;
		} else {
			this.targetSeeingTicker = Math.min(0, this.targetSeeingTicker) - 1;
		}

		Hand holdingHand = this.getHoldingHand();
		ItemStack heldWeapon = this.minion.getStackInHand(holdingHand);
		boolean isTrident = MinionCombatWeaponsHelper.isTrident(heldWeapon);
		boolean isRiptideTrident = isTrident && MinionCombatWeaponsHelper.hasRiptide(heldWeapon, this.minion);
		double minRangeSq = isRiptideTrident
			? MinionCombatWeaponsHelper.RIPTIDE_MIN_RANGE_SQ
			: (isTrident ? TRIDENT_MELEE_RANGE_SQ : MIN_RANGE_SQ);
		double maxRangeSq = isRiptideTrident
			? MinionCombatWeaponsHelper.RIPTIDE_MAX_RANGE_SQ
			: (isTrident ? TRIDENT_MAX_RANGE_SQ : MAX_RANGE_SQ);

		// Tactical positioning & dynamic strafing logic
		if (distSq < minRangeSq) {
			// Hostile encroached closer than min range -> backpedal immediately
			this.backward = true;
			if (this.minion.getRandom().nextFloat() < 0.15F) {
				this.movingToLeft = !this.movingToLeft;
			}
			this.minion.getMoveControl().strafeTo(-0.75F, this.movingToLeft ? 0.5F : -0.5F);
			if (!this.minion.getNavigation().isIdle()) {
				this.minion.getNavigation().stop();
			}
		} else if (distSq > maxRangeSq || !canSee) {
			// Beyond max range or lost line of sight -> navigate towards hostile
			this.minion.getNavigation().startMovingTo(target, this.speed);
			this.combatTicks = 0;
		} else {
			// Within the optimal engagement pocket -> dynamic strafe combat
			this.combatTicks++;
			if (this.combatTicks >= 20) {
				if (this.minion.getRandom().nextFloat() < 0.3F) {
					this.movingToLeft = !this.movingToLeft;
				}
				if (this.minion.getRandom().nextFloat() < 0.2F) {
					this.backward = !this.backward;
				}
				this.combatTicks = 0;
			}

			float forward = this.backward ? -0.35F : 0.35F;
			float strafe = this.movingToLeft ? 0.6F : -0.6F;
			this.minion.getMoveControl().strafeTo(forward, strafe);
			if (!this.minion.getNavigation().isIdle()) {
				this.minion.getNavigation().stop();
			}
		}

		this.minion.getLookControl().lookAt(target, 30.0F, 30.0F);

		// Projectile charging, Riptide dashes, Crossbow preloading/firing, and blast-aware ordnance
		int combatPct = com.example.config.SovereignServerConfig.getInstance().getMinionCombatSpeedPercent();
		int scaledCooldown = com.example.config.SovereignServerConfig.scaleIntervalTicks(this.attackInterval, combatPct, 4);

		if (isRiptideTrident) {
			if (this.minion.isUsingItem()) {
				this.minion.clearActiveItem();
			}
			if (canSee && this.minion.getWorld() instanceof ServerWorld serverWorld) {
				MinionCombatWeaponsHelper.tryExecuteRiptideDash(serverWorld, this.minion, target, holdingHand, heldWeapon);
			}
			return;
		}

		if (MinionCombatWeaponsHelper.isCrossbow(heldWeapon) && this.minion.getWorld() instanceof ServerWorld serverWorld) {
			if (MinionCombatWeaponsHelper.isCrossbowCharged(heldWeapon)) {
				if (this.minion.isUsingItem()) {
					this.minion.clearActiveItem();
				}
				if (--this.cooldown <= 0 && canSee && this.targetSeeingTicker >= -60) {
					if (MinionCombatWeaponsHelper.fireChargedCrossbow(serverWorld, this.minion, target, heldWeapon, holdingHand)) {
						this.cooldown = scaledCooldown;
					} else {
						// Blast-unsafe explosive firework held; retry shortly as target/allies reposition
						this.cooldown = 10;
					}
				}
			} else if (this.minion.isUsingItem()) {
				int pullTicks = this.minion.getItemUseTime();
				int baseRequired = MinionCombatWeaponsHelper.getCrossbowPullTicks(heldWeapon, this.minion);
				int requiredTicks = com.example.config.SovereignServerConfig.scaleIntervalTicks(baseRequired, combatPct, 3);
				if (pullTicks >= requiredTicks) {
					this.minion.clearActiveItem();
					MinionCombatWeaponsHelper.chargeCrossbow(serverWorld, this.minion, holdingHand, heldWeapon);
					this.cooldown = 4;
				}
			} else if (this.targetSeeingTicker >= -60) {
				this.minion.setCurrentHand(holdingHand);
				serverWorld.playSound(null, this.minion.getX(), this.minion.getY(), this.minion.getZ(), SoundEvents.ITEM_CROSSBOW_LOADING_START.value(), SoundCategory.PLAYERS, 0.85F, 1.0F);
			}
			return;
		}

		UseAction useAction = heldWeapon.getUseAction();
		boolean isChargeable = useAction == UseAction.BOW || useAction == UseAction.SPEAR;

		if (isChargeable) {
			if (this.minion.isUsingItem()) {
				if (!canSee && this.targetSeeingTicker < -60) {
					this.minion.clearActiveItem();
				} else if (canSee) {
					int pullTicks = this.minion.getItemUseTime();
					int baseRequired = (useAction == UseAction.SPEAR) ? 10 : 20;
					int requiredTicks = com.example.config.SovereignServerConfig.scaleIntervalTicks(baseRequired, combatPct, 3);
					if (pullTicks >= requiredTicks) {
						this.minion.clearActiveItem();
						int normalizedPull = (requiredTicks > 0)
								? Math.max(pullTicks, (int) Math.round(pullTicks * ((double) baseRequired / requiredTicks)))
								: pullTicks;
						float pullProgress = (useAction == UseAction.SPEAR) ? 1.0F : BowItem.getPullProgress(normalizedPull);
						this.minion.shootAt(target, pullProgress);
						this.cooldown = scaledCooldown;
					}
				}
			} else if (--this.cooldown <= 0 && this.targetSeeingTicker >= -60 && canSee) {
				this.minion.setCurrentHand(holdingHand);
			}
		} else {
			// Instant thrown weapons (Frost Grenades, TNT Sticks) with blast awareness
			if (this.minion.isUsingItem()) {
				this.minion.clearActiveItem();
			}
			if (--this.cooldown <= 0 && canSee) {
				boolean isTnt = heldWeapon.isOf(ModItems.TNT_STICK);
				boolean isFrost = heldWeapon.isOf(ModItems.FROST_GRENADE_STICK);
				boolean safeToThrow = true;
				if (this.minion.getWorld() instanceof ServerWorld serverWorld) {
					if (isTnt) {
						safeToThrow = MinionCombatWeaponsHelper.isTntShotSafe(serverWorld, this.minion, target);
					} else if (isFrost) {
						safeToThrow = MinionCombatWeaponsHelper.isFrostShotSafe(serverWorld, this.minion, target);
					}
				}
				if (safeToThrow) {
					this.minion.shootAt(target, 1.0F);
					this.cooldown = scaledCooldown;
				} else {
					this.cooldown = 10;
				}
			}
		}
	}
}
