package com.example.item.custom;

import static com.example.item.custom.CommandScepterItem.*;

import com.example.component.CommandMode;
import com.example.component.SquadGroup;
import com.example.entity.ai.goal.MinionFormationFollowGoal;
import com.example.entity.custom.MinionEntity;
import com.example.entity.custom.MinionRole;
import com.example.patrol.PatrolRoute;
import com.example.patrol.PatrolRouteManager;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

/**
 * Handles the hold-to-charge Banner of Courage (90° forward sector rally,
 * pathway cone sweep, and coordinated mass assault) for {@link CommandScepterItem}.
 */
public final class ScepterChargeAttackHelper {

	private ScepterChargeAttackHelper() {}

	private static int getMaxUseTime(ItemStack stack, LivingEntity user) {
		if (getMode(stack) == CommandMode.DEFAULT) {
			return 0;
		}
		return 72000;
	}

	/**
	 * Evaluates whether the given horizontal target coordinates lie within the user's
	 * 90-degree forward conical sector (fan) extending up to maxRadius blocks away.
	 * Uses the horizontal dot product between the look vector and the target displacement vector.
	 *
	 * @param center    The player or entity at the center of the sector.
	 * @param targetX   Target coordinate X.
	 * @param targetZ   Target coordinate Z.
	 * @param maxRadius Maximum radial distance of the sector.
	 * @return true if target is within radial distance and within +-45 degrees of center's horizontal look direction.
	 */
	public static boolean isWithinSector(LivingEntity center, double targetX, double targetZ, double maxRadius) {
		double dx = targetX - center.getX();
		double dz = targetZ - center.getZ();
		double distSq = dx * dx + dz * dz;
		if (distSq > maxRadius * maxRadius) {
			return false;
		}
		double dist = Math.sqrt(distSq);
		if (dist < 0.001D) {
			return true;
		}

		// Horizontal look direction derived from player's yaw
		float yawRad = center.getYaw() * 0.017453292F;
		double lookX = -Math.sin(yawRad);
		double lookZ = Math.cos(yawRad);

		// Horizontal dot product normalized
		double dot = (dx * lookX + dz * lookZ) / dist;

		// 90° forward cone (+-45°): cos(45°) = ~0.70710678D
		return dot >= 0.70710678D;
	}

	public static void handleUsageTick(World world, LivingEntity user, ItemStack stack, int remainingUseTicks) {
		int useTicks = getMaxUseTime(stack, user) - remainingUseTicks;
		if (useTicks < 4) {
			return;
		}

		// Expanding 90° forward sector (ParticleTypes.PORTAL / FLAME)
		// Radius expands from 3.0 up to 16.0 blocks over ~36 ticks
		float chargeProgress = Math.min(1.0F, (float) (useTicks - 4) / 36.0F);
		double radius = 3.0D + (13.0D * chargeProgress);

		float yawRad = user.getYaw() * 0.017453292F;
		double lookX = -Math.sin(yawRad);
		double lookZ = Math.cos(yawRad);

		if (world.isClient()) {
			// 1. Curved outer arc (+-45 degrees around look angle)
			int arcPoints = (int) Math.max(10, radius * 1.4D);
			for (int i = 0; i < arcPoints; i++) {
				double offsetAngle = (-Math.PI / 4.0D) + ((double) i / (arcPoints - 1)) * (Math.PI / 2.0D);
				double rotX = lookX * Math.cos(offsetAngle) - lookZ * Math.sin(offsetAngle);
				double rotZ = lookX * Math.sin(offsetAngle) + lookZ * Math.cos(offsetAngle);
				double px = user.getX() + radius * rotX;
				double pz = user.getZ() + radius * rotZ;
				double py = user.getY() + 0.15D;
				if (i % 2 == 0) {
					world.addParticle(ParticleTypes.PORTAL, px, py, pz, 0.0D, 0.04D, 0.0D);
				} else {
					world.addParticle(ParticleTypes.FLAME, px, py, pz, 0.0D, 0.02D, 0.0D);
				}
			}

			// 2. Boundary rays along the left (-45 deg) and right (+45 deg) edges
			double[] rayAngles = { -Math.PI / 4.0D, Math.PI / 4.0D };
			for (double rayAngle : rayAngles) {
				double rotX = lookX * Math.cos(rayAngle) - lookZ * Math.sin(rayAngle);
				double rotZ = lookX * Math.sin(rayAngle) + lookZ * Math.cos(rayAngle);
				for (double r = 1.5D; r < radius; r += 1.2D) {
					double px = user.getX() + r * rotX;
					double pz = user.getZ() + r * rotZ;
					double py = user.getY() + 0.15D;
					world.addParticle(ParticleTypes.PORTAL, px, py, pz, 0.0D, 0.02D, 0.0D);
				}
			}
		} else if (world instanceof ServerWorld serverWorld) {
			if (useTicks % 4 == 0) {
				int arcPoints = (int) Math.max(8, radius * 1.0D);
				for (int i = 0; i < arcPoints; i++) {
					double offsetAngle = (-Math.PI / 4.0D) + ((double) i / (arcPoints - 1)) * (Math.PI / 2.0D);
					double rotX = lookX * Math.cos(offsetAngle) - lookZ * Math.sin(offsetAngle);
					double rotZ = lookX * Math.sin(offsetAngle) + lookZ * Math.cos(offsetAngle);
					double px = user.getX() + radius * rotX;
					double pz = user.getZ() + radius * rotZ;
					double py = user.getY() + 0.15D;
					if (i % 2 == 0) {
						serverWorld.spawnParticles(ParticleTypes.PORTAL, px, py, pz, 1, 0.0D, 0.04D, 0.0D, 0.02D);
					} else {
						serverWorld.spawnParticles(ParticleTypes.FLAME, px, py, pz, 1, 0.0D, 0.02D, 0.0D, 0.01D);
					}
				}
				double[] rayAngles = { -Math.PI / 4.0D, Math.PI / 4.0D };
				for (double rayAngle : rayAngles) {
					double rotX = lookX * Math.cos(rayAngle) - lookZ * Math.sin(rayAngle);
					double rotZ = lookX * Math.sin(rayAngle) + lookZ * Math.cos(rayAngle);
					for (double r = 1.5D; r < radius; r += 2.0D) {
						double px = user.getX() + r * rotX;
						double pz = user.getZ() + r * rotZ;
						double py = user.getY() + 0.15D;
						serverWorld.spawnParticles(ParticleTypes.PORTAL, px, py, pz, 1, 0.0D, 0.02D, 0.0D, 0.01D);
					}
				}
			}

			// Real-time targeting illumination: highlight candidate minions and hostiles in sector
			if (user instanceof PlayerEntity player) {
				Box queryBox = player.getBoundingBox().expand(18.0D);
				List<MinionEntity> nearbyMinions = serverWorld.getEntitiesByClass(
					MinionEntity.class,
					queryBox,
					m -> m.isAlive() && m.isOwner(player)
				);
				for (MinionEntity minion : nearbyMinions) {
					if (isWithinSector(player, minion.getX(), minion.getZ(), radius)) {
						minion.setPreviewGlowing(true);
						if (useTicks % 6 == 0) {
							serverWorld.spawnParticles(ParticleTypes.ENCHANT, minion.getX(), minion.getY() + 0.8D, minion.getZ(), 2, 0.15D, 0.2D, 0.15D, 0.05D);
						}
					} else if (minion.isPreviewGlowing()) {
						minion.setPreviewGlowing(false);
					}
				}

				// Highlight candidate hostiles in sector with angry particles and crits
				if (useTicks % 6 == 0) {
					List<LivingEntity> nearbyLiving = serverWorld.getEntitiesByClass(
						LivingEntity.class,
						queryBox,
						e -> isSectorTargetableEntity(player, e)
					);
					for (LivingEntity hostile : nearbyLiving) {
						if (isWithinSector(player, hostile.getX(), hostile.getZ(), radius)) {
							serverWorld.spawnParticles(ParticleTypes.ANGRY_VILLAGER, hostile.getX(), hostile.getY() + hostile.getHeight() + 0.3D, hostile.getZ(), 1, 0.1D, 0.1D, 0.1D, 0.0D);
							serverWorld.spawnParticles(ParticleTypes.CRIT, hostile.getX(), hostile.getY() + (hostile.getHeight() * 0.6D), hostile.getZ(), 2, 0.2D, 0.2D, 0.2D, 0.05D);
						}
					}
				}
			}
		}

		// Audio feedback while charging: rising pitch chime every 10 ticks
		if (useTicks % 10 == 0) {
			world.playSound(
				null,
				user.getX(),
				user.getY(),
				user.getZ(),
				SoundEvents.BLOCK_NOTE_BLOCK_CHIME,
				SoundCategory.PLAYERS,
				0.6F,
				0.8F + (chargeProgress * 0.8F)
			);
		}
	}

	public static void handleOnStoppedUsing(ItemStack stack, World world, LivingEntity user, int remainingUseTicks) {
		if (!(user instanceof PlayerEntity player)) {
			return;
		}

		int useTicks = getMaxUseTime(stack, user) - remainingUseTicks;
		CommandMode mode = getMode(stack);
		SquadGroup targetSquad = getTargetSquad(stack);

		// Quick tap (< 8 ticks): evaluate 32-block crosshair raycasting
		if (useTicks < 8) {
			// Clear any lingering preview glow states
			if (!world.isClient() && world instanceof ServerWorld serverWorld) {
				Box clearBox = player.getBoundingBox().expand(18.0D);
				for (MinionEntity m : serverWorld.getEntitiesByClass(MinionEntity.class, clearBox, minion -> minion.isOwner(player))) {
					if (m.isPreviewGlowing()) {
						m.setPreviewGlowing(false);
					}
				}
			}

			if (mode == CommandMode.BUILD) {
				// Retain selected blueprint without cycling on quick tap or placement release.
				// Blueprints only change when explicitly chosen in the Command Hub GUI.
				return;
			}

			HitResult hit = raycastTarget(player, MINION_COMMAND_RADIUS);

			// 1. Entity Hit: Individual Follow, Focus-fire, Pathway Assignment, or Transfigure (RECRUIT)
			if (hit instanceof EntityHitResult entityHit && entityHit.getEntity() instanceof LivingEntity targetEntity) {
				// Owned Minion Hit: Pathway Assignment or Individual Follow
				if (targetEntity instanceof MinionEntity minion && minion.isOwner(player)) {
					if (mode == CommandMode.PATHWAY) {
						if (!player.isSneaking()) {
							assignMinionToActivePatrolRoute(player, minion, stack);
						}
						return;
					}
					commandIndividualMinionFollow(player, minion);
					return;
				}

				if (mode == CommandMode.RECRUIT) {
					if (isRecruitableMob(targetEntity)) {
						if (!world.isClient() && world instanceof ServerWorld serverWorld) {
							transfigureEntityToMinion(serverWorld, player, (MobEntity) targetEntity);
						}
					} else if (!world.isClient()) {
						if (isBossEntity(targetEntity)) {
							player.sendMessage(Text.literal("§c✦ Boss entities are too powerful to enthrall!§r"), true);
						} else {
							player.sendMessage(Text.literal("§c✦ Cannot enthrall this entity! Only living non-minion mobs can be recruited.§r"), true);
						}
					}
				} else if (targetEntity.isAlive() && !(targetEntity instanceof MinionEntity minion && minion.isOwner(player)) && !(targetEntity instanceof PlayerEntity)) {
					executeHostileEntityPing(player, world, targetEntity, targetSquad);
				}
				return;
			}

			// In PATHWAY mode: if no owned minion was hit, quick right-click cycles route (or clears waypoints if sneaking)
			if (mode == CommandMode.PATHWAY) {
				if (player.isSneaking()) {
					if (!world.isClient() && world instanceof ServerWorld serverWorld) {
						int routeId = getActivePatrolRoute(stack);
						PatrolRoute updated = PatrolRouteManager.getInstance().clearRoute(player.getUuid(), routeId);
						if (updated != null) {
							PatrolRouteManager.getInstance().syncToPlayer((ServerPlayerEntity) player);
							List<MinionEntity> routeMinions = serverWorld.getEntitiesByClass(
								MinionEntity.class,
								player.getBoundingBox().expand(256.0D),
								m -> m.isAlive() && m.isOwner(player) && m.getPatrolRouteId() == routeId
							);
							for (MinionEntity m : routeMinions) {
								m.setPatrolRouteId(-1);
								m.getNavigation().stop();
							}
							player.sendMessage(Text.literal("§c✦ Cleared all waypoints for " + updated.getFormattedName()), true);
							world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), SoundCategory.PLAYERS, 1.0F, 0.6F);
						}
					}
				} else {
					cyclePatrolRoute(stack, player);
				}
				return;
			}

			// 2. Block Hit: Long-range RTS ground waypoint ping (up to 64 blocks) or MINE dismantle
			if (hit instanceof BlockHitResult blockHit && blockHit.getType() == HitResult.Type.BLOCK) {
				if (mode == CommandMode.MINE) {
					return;
				}
				BlockPos hitPos = blockHit.getBlockPos();
				Direction hitSide = blockHit.getSide();
				BlockPos waypointPos = world.getBlockState(hitPos).isReplaceable() ? hitPos : hitPos.offset(hitSide);
				executeGroundWaypointPing(player, world, waypointPos, targetSquad);
				return;
			}

			// 3. Sky / Miss: Fall back to global scepter directives
			executeDirective(player, world, mode, targetSquad);
			return;
		}

		// Channeled Banner of Courage / Mass Attack 90° Forward Sector:
		// Releasing after charging evaluates entities in the forward sector:
		// - If hostiles are present: Signals Mass Assault on all enclosed enemies with smart target distribution.
		// - If minions are also present: Selects, transfigures, and marshals them to join the assault.
		// - If only minions are present: Standard Banner of Courage rally into squad/formation.
		float chargeProgress = Math.min(1.0F, (float) (useTicks - 8) / 36.0F);
		double rallyRadius = 3.0D + (13.0D * chargeProgress);

		if (!world.isClient() && world instanceof ServerWorld serverWorld) {
			Box rallyBox = player.getBoundingBox().expand(rallyRadius + 1.0D);
			List<MinionEntity> candidates = serverWorld.getEntitiesByClass(
				MinionEntity.class,
				rallyBox,
				m -> m.isAlive() && m.isOwner(player)
			);

			List<MinionEntity> enclosedMinions = new ArrayList<>();
			for (MinionEntity minion : candidates) {
				if (isWithinSector(player, minion.getX(), minion.getZ(), rallyRadius)) {
					enclosedMinions.add(minion);
				}
				minion.setPreviewGlowing(false);
			}

			// Gather enclosed hostiles in the sector (excluding villagers and iron golems)
			List<LivingEntity> potentialHostiles = serverWorld.getEntitiesByClass(
				LivingEntity.class,
				rallyBox,
				e -> isSectorTargetableEntity(player, e)
			);
			List<LivingEntity> enclosedHostiles = new ArrayList<>();
			for (LivingEntity hostile : potentialHostiles) {
				if (isWithinSector(player, hostile.getX(), hostile.getZ(), rallyRadius)) {
					enclosedHostiles.add(hostile);
				}
			}

			// PATHWAY Mode: Sneak + Hold Right-Click dispatches forward sector (or selected minions) to active patrol route
			// When not sneaking, hold right-click performs the standard 90° cone sweep selection!
			if (mode == CommandMode.PATHWAY) {
				if (player.isSneaking()) {
					int routeId = getActivePatrolRoute(stack);
					PatrolRoute route = PatrolRouteManager.getInstance().getRoute(player.getUuid(), routeId);
					if (route == null || route.waypoints().isEmpty()) {
						player.sendMessage(Text.literal("§c✦ Cannot assign patrol: " + (route != null ? route.getFormattedName() : "Route") + " has no waypoints! Right-click blocks to set points."), true);
						return;
					}

					List<MinionEntity> pathwayMinions = new ArrayList<>(enclosedMinions);
					if (pathwayMinions.isEmpty()) {
						Box searchBox = player.getBoundingBox().expand(MINION_COMMAND_RADIUS);
						pathwayMinions = serverWorld.getEntitiesByClass(
							MinionEntity.class,
							searchBox,
							m -> m.isAlive() && m.isOwner(player) && m.isSelected() && targetSquad.matches(m.getSquad())
						);
					}

					if (pathwayMinions.isEmpty()) {
						player.sendMessage(Text.literal("§e✦ No minions found in forward sector to assign to patrol."), true);
						return;
					}

					for (MinionEntity minion : pathwayMinions) {
						minion.setSelected(false);
						minion.setPatrolRouteId(routeId);
						minion.setCurrentWaypointIndex(0);
						minion.clearLeader();
						minion.setSitting(false);
						minion.setGuardAnchorPos(null);
						minion.getNavigation().stop();
						serverWorld.spawnParticles(ParticleTypes.HAPPY_VILLAGER, minion.getX(), minion.getY() + 1.2D, minion.getZ(), 8, 0.25, 0.4, 0.25, 0.05);
					}

					serverWorld.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLOCK_NOTE_BLOCK_BELL, SoundCategory.PLAYERS, 1.0F, 1.4F);
					player.sendMessage(
						Text.literal("§6📯 Banner of Courage! Dispatched " + pathwayMinions.size() + " minion(s) to " + route.getFormattedName() + " (" + route.waypoints().size() + " waypoints)!"),
						true
					);
					return;
				}
			}

			// Arcane release burst: 90° forward sector perimeter arc and boundary rays burst
			float yawRad = player.getYaw() * 0.017453292F;
			double lookX = -Math.sin(yawRad);
			double lookZ = Math.cos(yawRad);
			int burstCount = (int) Math.max(16, rallyRadius * 2.5D);
			for (int i = 0; i < burstCount; i++) {
				double offsetAngle = (-Math.PI / 4.0D) + ((double) i / (burstCount - 1)) * (Math.PI / 2.0D);
				double rotX = lookX * Math.cos(offsetAngle) - lookZ * Math.sin(offsetAngle);
				double rotZ = lookX * Math.sin(offsetAngle) + lookZ * Math.cos(offsetAngle);
				double px = player.getX() + rallyRadius * rotX;
				double pz = player.getZ() + rallyRadius * rotZ;
				serverWorld.spawnParticles(ParticleTypes.FLAME, px, player.getY() + 0.2D, pz, 2, 0.05, 0.05, 0.05, 0.02);
				serverWorld.spawnParticles(ParticleTypes.PORTAL, px, player.getY() + 0.2D, pz, 2, 0.05, 0.1, 0.05, 0.05);
			}
			double[] rayAngles = { -Math.PI / 4.0D, Math.PI / 4.0D };
			for (double rayAngle : rayAngles) {
				double rotX = lookX * Math.cos(rayAngle) - lookZ * Math.sin(rayAngle);
				double rotZ = lookX * Math.sin(rayAngle) + lookZ * Math.cos(rayAngle);
				for (double r = 1.5D; r <= rallyRadius; r += 1.5D) {
					double px = player.getX() + r * rotX;
					double pz = player.getZ() + r * rotZ;
					serverWorld.spawnParticles(ParticleTypes.FLAME, px, player.getY() + 0.2D, pz, 1, 0.02, 0.05, 0.02, 0.02);
					serverWorld.spawnParticles(ParticleTypes.PORTAL, px, player.getY() + 0.2D, pz, 1, 0.02, 0.05, 0.02, 0.02);
				}
			}

			String squadLabel = targetSquad.getFormattedName();

			if (!enclosedHostiles.isEmpty()) {
				// MASS ASSAULT: Distribute combat tasks across active forces
				// Gather combat minions:
				// 1. Minions enclosed in the forward 90° sector (matching squad, non-builder, non-passive)
				LinkedHashSet<MinionEntity> attackMinionsSet = new LinkedHashSet<>();
				for (MinionEntity m : enclosedMinions) {
					if (targetSquad.matches(m.getSquad()) && !m.matchesRole(MinionRole.BUILDER) && m.getCombatPolicy() != com.example.entity.custom.MinionCombatPolicy.PASSIVE) {
						attackMinionsSet.add(m);
					}
				}

				Box searchBox = player.getBoundingBox().expand(MINION_COMMAND_RADIUS);
				// 2. Also include currently selected squad minions following the player within command range
				List<MinionEntity> selectedMinions = serverWorld.getEntitiesByClass(
					MinionEntity.class,
					searchBox,
					m -> m.isAlive() && m.isOwner(player) && m.isSelected() && targetSquad.matches(m.getSquad())
						&& !m.matchesRole(MinionRole.BUILDER) && m.getCombatPolicy() != com.example.entity.custom.MinionCombatPolicy.PASSIVE
				);
				attackMinionsSet.addAll(selectedMinions);

				// 3. Fallback: If no minions in cone and 0 minions currently selected, mobilize nearby combat minions
				// (including minions in hold position, following patrol routes, or roaming freely)
				if (attackMinionsSet.isEmpty()) {
					List<MinionEntity> nearbyMinions = serverWorld.getEntitiesByClass(
						MinionEntity.class,
						searchBox,
						m -> m.isAlive() && m.isOwner(player) && targetSquad.matches(m.getSquad())
							&& !m.matchesRole(MinionRole.BUILDER) && m.getCombatPolicy() != com.example.entity.custom.MinionCombatPolicy.PASSIVE
					);
					attackMinionsSet.addAll(nearbyMinions);
				}

				List<MinionEntity> attackMinions = new ArrayList<>(attackMinionsSet);
				attackMinions.removeIf(m -> m.matchesRole(MinionRole.BUILDER));
				attackMinions.removeIf(m -> m.getCombatPolicy() == com.example.entity.custom.MinionCombatPolicy.PASSIVE);

				// Sort hostiles by proximity to player (frontline to backline)
				enclosedHostiles.sort(Comparator.comparingDouble(h -> h.squaredDistanceTo(player)));

				for (int i = 0; i < attackMinions.size(); i++) {
					MinionEntity minion = attackMinions.get(i);

					// If sitting without an anchor pos, anchor at current position to preserve hold post
					if (minion.isSitting() && minion.getGuardAnchorPos() == null) {
						minion.setGuardAnchorPos(minion.getBlockPos());
					}
					// Stand up from sitting stance so AI and navigation can move to attack
					if (minion.isSitting()) {
						minion.setSitting(false);
					}

					// CRITICAL: DO NOT call minion.setSelected(true)!
					// Minions that are in hold position, following patrol routes, or roaming MUST remain
					// in their respective states and NEVER be made to follow the commander!
					// CRITICAL: DO NOT call minion.setGuardAnchorPos(null)!
					// Preserves their stationed position so they return post-combat via returnToOwnerPostCombat().

					minion.setAssaultTargets(enclosedHostiles);
					boolean isArcher = minion.matchesRole(MinionRole.WARRIOR) && MinionEntity.isRangedWeapon(minion.getMainHandStack());
					LivingEntity assignedTarget;
					if (isArcher && enclosedHostiles.size() > 1) {
						int backIndex = enclosedHostiles.size() - 1 - (i % Math.max(1, enclosedHostiles.size() / 2));
						assignedTarget = enclosedHostiles.get(Math.max(0, backIndex));
					} else {
						assignedTarget = enclosedHostiles.get(i % enclosedHostiles.size());
					}
					minion.setTarget(assignedTarget);
					minion.setAttacking(true);
					minion.getNavigation().startMovingTo(assignedTarget, 1.35D);
				}

				for (LivingEntity hostile : enclosedHostiles) {
					serverWorld.spawnParticles(ParticleTypes.CRIT, hostile.getX(), hostile.getY() + hostile.getHeight() * 0.6D, hostile.getZ(), 8, 0.2D, 0.2D, 0.2D, 0.1D);
					serverWorld.spawnParticles(ParticleTypes.SWEEP_ATTACK, hostile.getX(), hostile.getY() + 0.5D, hostile.getZ(), 1, 0.0D, 0.0D, 0.0D, 0.0D);
					serverWorld.spawnParticles(ParticleTypes.FLAME, hostile.getX(), hostile.getY() + 0.2D, hostile.getZ(), 4, 0.1D, 0.1D, 0.1D, 0.02D);
				}

				SoundEvent hornSound = !SoundEvents.GOAT_HORN_SOUNDS.isEmpty()
					? SoundEvents.GOAT_HORN_SOUNDS.get(0).value()
					: SoundEvents.ITEM_GOAT_HORN_PLAY;
				world.playSound(null, player.getX(), player.getY(), player.getZ(), hornSound, SoundCategory.PLAYERS, 1.8F, 0.8F);
				world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENTITY_ENDER_DRAGON_GROWL, SoundCategory.PLAYERS, 0.8F, 1.6F);

				player.sendMessage(
					Text.literal("§c⚔ Mass Assault! " + attackMinions.size() + " Minion(s) [" + squadLabel + "§c] engaging " + enclosedHostiles.size() + " target(s)!§r"),
					true
				);
			} else {
				// STANDARD BANNER OF COURAGE RALLY (No hostiles enclosed in sector)
				MinionRole targetRole = getTargetRole(stack);
				List<MinionEntity> ralliedMinions = new ArrayList<>();
				for (MinionEntity minion : enclosedMinions) {
					// Patrolling minions are protected from peaceful squad rally unless explicitly in PATHWAY mode
					if (mode != CommandMode.PATHWAY && minion.getPatrolRouteId() >= 0) {
						continue;
					}
					if (!targetSquad.isWildcard()) {
						minion.setSquad(targetSquad);
					}
					if (targetRole != null) {
						minion.setRole(targetRole);
						minion.autoEquipFromInventory();
					}
					minion.setSelected(true);
					minion.setGuardAnchorPos(null);
					minion.setSitting(false);
					minion.getNavigation().startMovingTo(player, 1.35D);
					serverWorld.spawnParticles(ParticleTypes.HAPPY_VILLAGER, minion.getX(), minion.getY() + 1.0D, minion.getZ(), 6, 0.2, 0.3, 0.2, 0.02);
					if (targetRole != null) {
						serverWorld.spawnParticles(ParticleTypes.ENCHANT, minion.getX(), minion.getY() + 1.2D, minion.getZ(), 10, 0.25, 0.4, 0.25, 0.1);
					}
					ralliedMinions.add(minion);
				}

				SoundEvent hornSound = !SoundEvents.GOAT_HORN_SOUNDS.isEmpty()
					? SoundEvents.GOAT_HORN_SOUNDS.get(0).value()
					: SoundEvents.ITEM_GOAT_HORN_PLAY;

				world.playSound(
					null,
					player.getX(),
					player.getY(),
					player.getZ(),
					hornSound,
					SoundCategory.PLAYERS,
					1.6F,
					1.0F
				);

				MinionFormationFollowGoal.refreshFormationAnchor(player);

				if (targetRole != null) {
					serverWorld.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENTITY_PLAYER_LEVELUP, SoundCategory.PLAYERS, 0.9F, 1.4F);
					player.sendMessage(
						Text.literal("§6📯 Banner of Courage! Transfigured " + ralliedMinions.size() + " minion(s) to " + targetRole.getFormattedName() + "§6 into " + squadLabel + "§6!§r"),
						true
					);
				} else {
					player.sendMessage(
						Text.literal("§6📯 Banner of Courage! Gathered and selected " + ralliedMinions.size() + " minion(s) into " + squadLabel + "§6!§r"),
						true
					);
				}
			}
		}
	}
}
