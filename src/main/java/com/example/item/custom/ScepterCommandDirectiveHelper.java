package com.example.item.custom;

import static com.example.item.custom.CommandScepterItem.*;

import com.example.blueprint.BlueprintRegistry;
import com.example.blueprint.StructureBlueprint;
import com.example.component.CommandMode;
import com.example.component.SquadGroup;
import com.example.construction.ConstructionManager;
import com.example.entity.ai.goal.MinionFormationFollowGoal;
import com.example.entity.custom.MinionEntity;
import com.example.entity.custom.MinionRole;
import com.example.patrol.PatrolRoute;
import com.example.patrol.PatrolRouteManager;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/**
 * Handles minion selection, leader escort tethering, patrol route assignment,
 * ground/hostile pings, squad directives, and tactical retreat formations.
 */
public final class ScepterCommandDirectiveHelper {

	private static final Map<UUID, UUID> PRIMED_ESCORT_MINIONS = new ConcurrentHashMap<>();

	private ScepterCommandDirectiveHelper() {}

	/**
	 * Primes a minion as an escort to be bound to a squad leader upon next click.
	 */
	public static void primeEscortMinion(PlayerEntity player, MinionEntity minion) {
		if (player == null || minion == null) return;
		PRIMED_ESCORT_MINIONS.put(player.getUuid(), minion.getUuid());
		World world = player.getWorld();
		world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), SoundCategory.PLAYERS, 1.8F, 1.4F);
		world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLOCK_AMETHYST_BLOCK_RESONATE, SoundCategory.PLAYERS, 1.8F, 1.2F);
		world.playSound(null, minion.getX(), minion.getY(), minion.getZ(), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 1.8F, 1.4F);
		player.sendMessage(Text.literal("§6✦ " + minion.getRole().getDisplayName() + " primed as Escort! " + ScepterKeybindLabels.get().useFull() + " another minion to assign as Leader."), true);
	}

	/**
	 * Binds any currently primed escort minion to the clicked leader minion.
	 */
	public static boolean handlePrimedEscort(PlayerEntity player, MinionEntity targetLeader) {
		if (player == null || targetLeader == null) return false;
		UUID primedUuid = PRIMED_ESCORT_MINIONS.remove(player.getUuid());
		if (primedUuid == null) return false;

		if (player.getWorld() instanceof ServerWorld serverWorld) {
			Entity entity = serverWorld.getEntity(primedUuid);
			if (entity instanceof MinionEntity follower && follower.isAlive() && follower.isOwner(player)) {
				if (follower.equals(targetLeader)) {
					follower.clearLeader();
					follower.setSelected(true);
					player.sendMessage(Text.literal("§e✦ Escort cleared; minion follows master."), true);
					return true;
				}
				// Break reciprocal circular escort loop if targetLeader was escorting follower
				if (targetLeader.getLeaderMinionUuid() != null && targetLeader.getLeaderMinionUuid().equals(follower.getUuid())) {
					targetLeader.clearLeader();
				}
				follower.setLeaderMinionUuid(targetLeader.getUuid());
				follower.setSelected(false); // Automatically deselect from player so it only follows the leader!
				follower.setPatrolRouteId(-1);
				follower.setSitting(false);
				follower.setGuardAnchorPos(null);
				follower.getNavigation().stop();
				serverWorld.spawnParticles(
					ParticleTypes.HAPPY_VILLAGER,
					follower.getX(), follower.getY() + 1.2D, follower.getZ(),
					10, 0.3D, 0.3D, 0.3D, 0.1D
				);
				serverWorld.playSound(
					null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), SoundCategory.PLAYERS, 1.8F, 1.4F
				);
				serverWorld.playSound(
					null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.BLOCK_AMETHYST_BLOCK_RESONATE, SoundCategory.PLAYERS, 1.8F, 1.2F
				);
				serverWorld.playSound(
					null, follower.getX(), follower.getY(), follower.getZ(),
					SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 1.8F, 1.4F
				);
				player.sendMessage(Text.literal("§a✦ " + follower.getRole().getDisplayName() + " is now escorting " + targetLeader.getRole().getDisplayName() + "! (Deselected from you)§r"), true);
				return true;
			}
		}
		return false;
	}

	/**
	 * Assigns all currently selected minions (except the target leader itself) to escort the target leader minion.
	 * All assigned escort minions are automatically deselected from the player so they follow only the leader.
	 *
	 * @param player       The commanding player.
	 * @param targetLeader The minion designated as the squad leader.
	 * @return The number of minions tethered to the leader.
	 */
	public static int assignSelectedMinionsToLeader(PlayerEntity player, MinionEntity targetLeader) {
		if (player == null || targetLeader == null || !targetLeader.isAlive() || !targetLeader.isOwner(player)) {
			return 0;
		}

		World world = player.getWorld();
		if (!world.isClient() && world instanceof ServerWorld serverWorld) {
			Box searchBox = player.getBoundingBox().expand(MINION_COMMAND_RADIUS);
			List<MinionEntity> selectedMinions = serverWorld.getEntitiesByClass(
				MinionEntity.class,
				searchBox,
				m -> m.isAlive() && m.isOwner(player) && m.isSelected() && !m.getUuid().equals(targetLeader.getUuid())
			);

			if (selectedMinions.isEmpty()) {
				return 0;
			}

			// Break reciprocal circular loop if targetLeader was escorting any of the followers
			if (targetLeader.getLeaderMinionUuid() != null) {
				for (MinionEntity f : selectedMinions) {
					if (targetLeader.getLeaderMinionUuid().equals(f.getUuid())) {
						targetLeader.clearLeader();
						break;
					}
				}
			}

			for (MinionEntity follower : selectedMinions) {
				follower.setLeaderMinionUuid(targetLeader.getUuid());
				follower.setSelected(false); // Automatically deselect follower so it only follows the leader!
				follower.setPatrolRouteId(-1);
				follower.setSitting(false);
				follower.setGuardAnchorPos(null);
				follower.getNavigation().stop();
				serverWorld.spawnParticles(
					ParticleTypes.HAPPY_VILLAGER,
					follower.getX(), follower.getY() + 1.2D, follower.getZ(),
					8, 0.3D, 0.3D, 0.3D, 0.1D
				);
			}

			// Resonant audible chime at the player and leader
			serverWorld.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), SoundCategory.PLAYERS, 1.8F, 1.4F);
			serverWorld.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLOCK_AMETHYST_BLOCK_RESONATE, SoundCategory.PLAYERS, 1.8F, 1.2F);
			serverWorld.playSound(null, targetLeader.getX(), targetLeader.getY(), targetLeader.getZ(), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 1.8F, 1.4F);
			serverWorld.spawnParticles(
				ParticleTypes.HAPPY_VILLAGER,
				targetLeader.getX(), targetLeader.getY() + 1.2D, targetLeader.getZ(),
				12, 0.4D, 0.4D, 0.4D, 0.1D
			);

			player.sendMessage(
				Text.literal("§a✦ Assigned " + selectedMinions.size() + " selected minion(s) to escort " + targetLeader.getRole().getDisplayName() + "! (Deselected from you)§r"),
				true
			);
			return selectedMinions.size();
		}
		return 0;
	}

	/**
	 * Assigns or unassigns an owned minion (or all currently selected minions) to the player's active patrol route.
	 *
	 * - If route has no waypoints: alerts the player and plays warning bass sound.
	 * - If player has minions selected: assigns all selected minions + targetMinion to the active route,
	 *   clears their leader, clears anchor/sitting, deselects them from following the player, and begins patrolling.
	 * - If player has no minions selected: toggles targetMinion onto/off the active route.
	 *
	 * @param player The commanding player.
	 * @param targetMinion The target owned minion.
	 * @param stack The Command Scepter item stack holding active route channel info.
	 * @return true if an assignment or warning was handled, false if invalid target.
	 */
	public static boolean assignMinionToActivePatrolRoute(PlayerEntity player, MinionEntity targetMinion, ItemStack stack) {
		if (player == null || targetMinion == null || !targetMinion.isAlive() || !targetMinion.isOwner(player)) {
			return false;
		}

		World world = player.getWorld();
		int routeId = getActivePatrolRoute(stack);
		if (routeId < 0) {
			if (!world.isClient()) {
				player.sendMessage(Text.literal("§e⚠ No patrol route selected — select a route in Command Hub or Search Routes."), true);
				world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), SoundCategory.PLAYERS, 1.0F, 0.7F);
			}
			return true;
		}
		PatrolRoute targetRoute = PatrolRouteManager.getInstance().getRoute(player.getUuid(), routeId);
		if (targetRoute == null) {
			List<PatrolRoute> allRoutes = PatrolRouteManager.getInstance().getAllRoutes(player.getUuid());
			if (!allRoutes.isEmpty()) {
				targetRoute = allRoutes.get(0);
				routeId = targetRoute.routeId();
			}
		}
		PatrolRoute route = targetRoute;
		if (route == null || route.waypoints().isEmpty()) {
			if (!world.isClient()) {
				player.sendMessage(Text.literal("§c⚠ Cannot assign minion to " + (route != null ? route.getFormattedName() : "Route") + " — no waypoints placed yet!"), true);
				world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), SoundCategory.PLAYERS, 1.0F, 0.6F);
			}
			return true;
		}

		if (!world.isClient() && world instanceof ServerWorld serverWorld) {
			Box searchBox = ScepterTargetingAndRaycastHelper.createFullHeightCommandBox(player, serverWorld, MINION_COMMAND_RADIUS);
			List<MinionEntity> selectedMinions = serverWorld.getEntitiesByClass(
				MinionEntity.class,
				searchBox,
				m -> m.isAlive() && m.isOwner(player) && m.isSelected()
			);

			if (!selectedMinions.isEmpty()) {
				java.util.Set<MinionEntity> toAssign = new java.util.LinkedHashSet<>(selectedMinions);
				toAssign.add(targetMinion);
				for (MinionEntity m : toAssign) {
					m.setPatrolRouteId(routeId);
					m.setCurrentWaypointIndex(0);
					m.clearLeader();
					m.setSitting(false);
					m.setGuardAnchorPos(null);
					m.setSelected(false);
					m.getNavigation().stop();
					serverWorld.spawnParticles(ParticleTypes.HAPPY_VILLAGER, m.getX(), m.getY() + 1.2D, m.getZ(), 8, 0.25, 0.4, 0.25, 0.05);
				}
				serverWorld.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLOCK_NOTE_BLOCK_BELL, SoundCategory.PLAYERS, 1.0F, 1.4F);
				player.sendMessage(Text.literal("§a✦ Assigned " + toAssign.size() + " minion(s) to " + route.getFormattedName() + " (" + route.waypoints().size() + " waypoints)!"), true);
				return true;
			}

			if (targetMinion.getPatrolRouteId() == routeId) {
				targetMinion.setPatrolRouteId(-1);
				targetMinion.getNavigation().stop();
				serverWorld.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), SoundCategory.PLAYERS, 1.0F, 0.8F);
				player.sendMessage(Text.literal("§e✦ " + targetMinion.getRole().getDisplayName() + " removed from patrol duty."), true);
			} else {
				targetMinion.setPatrolRouteId(routeId);
				targetMinion.setCurrentWaypointIndex(0);
				targetMinion.clearLeader();
				targetMinion.setSitting(false);
				targetMinion.setGuardAnchorPos(null);
				targetMinion.setSelected(false);
				targetMinion.getNavigation().stop();
				serverWorld.spawnParticles(ParticleTypes.HAPPY_VILLAGER, targetMinion.getX(), targetMinion.getY() + 1.2D, targetMinion.getZ(), 8, 0.25, 0.4, 0.25, 0.05);
				serverWorld.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLOCK_NOTE_BLOCK_BELL, SoundCategory.PLAYERS, 1.0F, 1.4F);
				player.sendMessage(Text.literal("§a✦ Assigned " + targetMinion.getRole().getDisplayName() + " to " + route.getFormattedName() + " (" + route.waypoints().size() + " waypoints)!"), true);
			}
		}
		return true;
	}

	/**
	 * Commands an individual owned minion to break its guard/sitting station and follow the commanding player.
	 * Toggles selection of an individual minion:
	 * If unselected, selects the minion, clears anchor, and orders it to follow.
	 * If already selected, deselects the minion and anchors it to hold its current post without sitting.
	 *
	 * @param player The commanding player.
	 * @param minion The owned minion to command.
	 */
	public static void commandIndividualMinionFollow(PlayerEntity player, MinionEntity minion) {
		toggleMinionSelection(player, minion);
	}

	/**
	 * Toggles the tactical selection status of an owned minion:
	 * - Selecting: Clears guard anchor, activates following navigation, plays chime SFX, and emits heart particles.
	 * - Deselecting: Anchors the minion at its current block position so it holds its post without sitting,
	 *   plays bass SFX, and emits smoke particles.
	 *
	 * @param player The commanding player.
	 * @param minion The owned minion.
	 */
	public static void toggleMinionSelection(PlayerEntity player, MinionEntity minion) {
		if (minion == null || !minion.isAlive() || !minion.isOwner(player)) {
			return;
		}

		World world = minion.getWorld();
		boolean hadLeader = minion.hasLeader();
		boolean hadPatrolRoute = minion.getPatrolRouteId() >= 0;
		boolean willSelect = !minion.isSelected();
		minion.setSelected(willSelect);

		if (willSelect) {
			if (hadLeader) {
				minion.clearLeader();
			}
			if (hadPatrolRoute) {
				minion.setPatrolRouteId(-1);
			}
			minion.setSitting(false);
			minion.setGuardAnchorPos(null);
			minion.clearAssaultTargets();
			minion.clearUnreachableTargets();
			minion.setTarget(null);
			minion.getNavigation().startMovingTo(player, 1.35D);
		} else {
			if (minion.getPatrolRouteId() < 0 && !minion.hasLeader()) {
				minion.setGuardAnchorPos(minion.getBlockPos());
			}
			minion.clearAssaultTargets();
			minion.setTarget(null);
			minion.getNavigation().stop();
		}

		if (!world.isClient() && world instanceof ServerWorld serverWorld) {
			Box searchBox = ScepterTargetingAndRaycastHelper.createFullHeightCommandBox(player, serverWorld, MINION_COMMAND_RADIUS);
			int selectedCount = serverWorld.getEntitiesByClass(
				MinionEntity.class,
				searchBox,
				m -> m.isAlive() && m.isOwner(player) && m.isSelected()
			).size();

			String name = minion.hasCustomName() ? minion.getCustomName().getString() : "Minion (" + minion.getRole().getDisplayName() + ")";

			if (willSelect) {
				serverWorld.spawnParticles(ParticleTypes.HEART, minion.getX(), minion.getY() + minion.getHeight() + 0.25D, minion.getZ(), 6, 0.25D, 0.25D, 0.25D, 0.1D);
				serverWorld.playSound(null, minion.getX(), minion.getY(), minion.getZ(), SoundEvents.BLOCK_NOTE_BLOCK_CHIME, SoundCategory.PLAYERS, 1.0F, 1.5F);
				serverWorld.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLOCK_NOTE_BLOCK_CHIME, SoundCategory.PLAYERS, 0.8F, 1.5F);
				String escortNote = hadLeader ? " §e(Detached from escort)§r" : (hadPatrolRoute ? " §e(Detached from patrol route)§r" : "");
				player.sendMessage(Text.literal("§a✦ Minion Selected: §f" + name + escortNote + " §8[Selected: " + selectedCount + "]§r"), true);
			} else {
				serverWorld.spawnParticles(ParticleTypes.SMOKE, minion.getX(), minion.getY() + minion.getHeight() + 0.25D, minion.getZ(), 6, 0.2D, 0.2D, 0.2D, 0.05D);
				serverWorld.playSound(null, minion.getX(), minion.getY(), minion.getZ(), SoundEvents.BLOCK_NOTE_BLOCK_BASS, SoundCategory.PLAYERS, 1.0F, 0.8F);
				serverWorld.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLOCK_NOTE_BLOCK_BASS, SoundCategory.PLAYERS, 0.8F, 0.8F);
				player.sendMessage(Text.literal("§7✦ Minion Deselected: §f" + name + " §8[Selected: " + selectedCount + "]§r"), true);
			}
		}
	}

	/**
	 * Deselects all owned minions within the command radius (64 blocks),
	 * anchoring each standing minion at its current position so they hold their ground without sitting.
	 *
	 * @param player The commanding player.
	 * @param world  The world instance.
	 * @return The number of minions deselected.
	 */
	public static int deselectAllMinions(PlayerEntity player, World world) {
		if (player == null) {
			return 0;
		}

		if (!world.isClient() && world instanceof ServerWorld serverWorld) {
			Box searchBox = ScepterTargetingAndRaycastHelper.createFullHeightCommandBox(player, serverWorld, MINION_COMMAND_RADIUS * 2.0D);
			List<MinionEntity> selectedMinions = serverWorld.getEntitiesByClass(
				MinionEntity.class,
				searchBox,
				m -> m.isAlive() && m.isOwner(player) && m.isSelected()
			);

			for (MinionEntity minion : selectedMinions) {
				minion.setSelected(false);
				minion.setGuardAnchorPos(minion.getBlockPos());
				minion.clearAssaultTargets();
				minion.setTarget(null);
				minion.getNavigation().stop();
			}

			serverWorld.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLOCK_NOTE_BLOCK_BASS, SoundCategory.PLAYERS, 0.9F, 0.6F);

			if (!selectedMinions.isEmpty()) {
				player.sendMessage(
					Text.literal("§e✦ Deselected all minions (" + selectedMinions.size() + " unit(s) stationed at their posts).§r"),
					true
				);
			} else {
				player.sendMessage(
					Text.literal("§7✦ No minions were currently selected.§r"),
					true
				);
			}
			return selectedMinions.size();
		}
		return 0;
	}

	/**
	 * Executes a tactical ground waypoint ping:
	 * Moves ONLY currently selected minions matching the active squad channel filter.
	 * Commands selected minions to sprint to the target position, and anchors them to hold that post.
	 * If no minions are selected, emits audio-visual fail feedback and does not move unselected units.
	 *
	 * @param player      The commanding player.
	 * @param world       The world instance.
	 * @param targetPos   The targeted block coordinates.
	 * @param targetSquad The squad channel filter.
	 */
	public static void executeGroundWaypointPing(PlayerEntity player, World world, BlockPos targetPos, SquadGroup targetSquad) {
		if (targetSquad == null) {
			targetSquad = SquadGroup.ALL;
		}

		if (!world.isClient() && world instanceof ServerWorld serverWorld) {
			Box searchBox = ScepterTargetingAndRaycastHelper.createFullHeightCommandBox(player, serverWorld, MINION_COMMAND_RADIUS);
			SquadGroup filterSquad = targetSquad;
			List<MinionEntity> minions = serverWorld.getEntitiesByClass(
				MinionEntity.class,
				searchBox,
				m -> m.isAlive() && m.isOwner(player) && m.isSelected() && filterSquad.matches(m.getSquad())
			);

			if (minions.isEmpty()) {
				serverWorld.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLOCK_DISPENSER_FAIL, SoundCategory.PLAYERS, 0.8F, 1.2F);
				if (filterSquad != SquadGroup.ALL) {
					long otherSelected = serverWorld.getEntitiesByClass(
						MinionEntity.class,
						searchBox,
						m -> m.isAlive() && m.isOwner(player) && m.isSelected()
					).size();
					if (otherSelected > 0) {
						player.sendMessage(
							Text.literal("§e⚠ No selected minions in " + filterSquad.getFormattedName()
								+ " §e(" + otherSelected + " selected in other squads — switch channel or use ALL)!§r"),
							true
						);
						return;
					}
				}
				player.sendMessage(Text.literal("§e✦ No minions selected! Aim at an owned minion with the Scepter to select them first.§r"), true);
				return;
			}

			// Calculate commander facing angle towards targetPos (or player yaw fallback)
			double dirX = (targetPos.getX() + 0.5D) - player.getX();
			double dirZ = (targetPos.getZ() + 0.5D) - player.getZ();
			float facingYaw = (dirX * dirX + dirZ * dirZ > 1.0D)
				? (float) Math.toDegrees(Math.atan2(-dirX, dirZ))
				: player.getYaw();

			for (MinionEntity minion : minions) {
				int rank = MinionFormationFollowGoal.resolveRank(minions, minion, MinionEntity::getEffectiveRole, Entity::getId);
				Vec3d rawStation = MinionFormationFollowGoal.calculateFormationStation(
					targetPos.getX() + 0.5D,
					targetPos.getY(),
					targetPos.getZ() + 0.5D,
					facingYaw,
					minion.getEffectiveRole(),
					rank
				);

				BlockPos groundStationPos = findSafeWaypointGround(serverWorld, BlockPos.ofFloored(rawStation.x, targetPos.getY(), rawStation.z), targetPos.getY());
				double stationX = groundStationPos.getX() + 0.5D;
				double stationY = groundStationPos.getY();
				double stationZ = groundStationPos.getZ() + 0.5D;

				if (minion.hasLeader()) {
					minion.clearLeader();
				}
				if (minion.getPatrolRouteId() >= 0) {
					minion.setPatrolRouteId(-1);
				}
				minion.setSelected(false);
				minion.setSitting(false);
				minion.clearAssaultTargets();
				minion.clearUnreachableTargets();
				minion.setTarget(null);
				minion.setGuardAnchorPos(groundStationPos);
				minion.setActiveTraversalDestination(new Vec3d(stationX, stationY, stationZ));
				minion.getNavigation().startMovingTo(stationX, stationY, stationZ, 1.35D);
				serverWorld.spawnParticles(ParticleTypes.PORTAL, stationX, stationY + 0.1D, stationZ, 3, 0.05, 0.05, 0.05, 0.02);
			}

			double px = targetPos.getX() + 0.5D;
			double pz = targetPos.getZ() + 0.5D;
			for (int y = 0; y <= 6; y++) {
				double py = targetPos.getY() + 0.2D + (y * 0.75D);
				serverWorld.spawnParticles(ParticleTypes.END_ROD, px, py, pz, 3, 0.08, 0.1, 0.08, 0.01);
				serverWorld.spawnParticles(ParticleTypes.GLOW, px, py, pz, 4, 0.12, 0.15, 0.12, 0.02);
			}
			serverWorld.playSound(null, px, targetPos.getY() + 0.5D, pz, SoundEvents.BLOCK_BEACON_ACTIVATE, SoundCategory.PLAYERS, 1.2F, 1.2F);

			String squadLabel = filterSquad.getFormattedName();
			player.sendMessage(Text.literal("§b✦ Waypoint Formation [" + squadLabel + "§b]: " + minions.size() + " selected minion(s) deployed into formation around [" + targetPos.getX() + ", " + targetPos.getY() + ", " + targetPos.getZ() + "]!§r"), true);
		}
	}

	/**
	 * Scans vertically within a small window around baseY to locate a solid standing block with 2 blocks of air clearance.
	 */
	public static BlockPos findSafeWaypointGround(World world, BlockPos pos, int baseY) {
		int startY = Math.min(baseY + 3, world.getTopY() - 2);
		int endY = Math.max(baseY - 4, world.getBottomY() + 1);
		for (int y = startY; y >= endY; y--) {
			BlockPos check = new BlockPos(pos.getX(), y, pos.getZ());
			BlockState groundState = world.getBlockState(check);
			BlockState feetState = world.getBlockState(check.up());
			BlockState headState = world.getBlockState(check.up(2));
			boolean solidGround = !groundState.getCollisionShape(world, check).isEmpty() && groundState.getFluidState().isEmpty();
			boolean clearFeet = feetState.getCollisionShape(world, check.up()).isEmpty() && feetState.getFluidState().isEmpty();
			boolean clearHead = headState.getCollisionShape(world, check.up(2)).isEmpty() && headState.getFluidState().isEmpty();
			if (solidGround && clearFeet && clearHead) {
				return check.up();
			}
		}
		return new BlockPos(pos.getX(), baseY, pos.getZ());
	}

	/**
	 * Executes a tactical hostile entity focus-fire ping:
	 * Spawns lock-on particles (ANGRY_VILLAGER and CRIT) on the target, plays note block drum SFX,
	 * and directs all matching squad minions to focus-fire that specific entity.
	 *
	 * @param player      The commanding player.
	 * @param world       The world instance.
	 * @param target      The target entity to assault.
	 * @param targetSquad The squad channel filter.
	 */
	public static void executeHostileEntityPing(PlayerEntity player, World world, LivingEntity target, SquadGroup targetSquad) {
		if (targetSquad == null) {
			targetSquad = SquadGroup.ALL;
		}

		if (!world.isClient() && world instanceof ServerWorld serverWorld) {
			Box searchBox = ScepterTargetingAndRaycastHelper.createFullHeightCommandBox(player, serverWorld, MINION_COMMAND_RADIUS);
			SquadGroup filterSquad = targetSquad;
			List<MinionEntity> minions = serverWorld.getEntitiesByClass(
				MinionEntity.class,
				searchBox,
				m -> m.isAlive() && m.isOwner(player) && m.isSelected() && filterSquad.matches(m.getSquad())
			);
			if (minions.isEmpty()) {
				minions = serverWorld.getEntitiesByClass(
					MinionEntity.class,
					searchBox,
					m -> m.isAlive() && m.isOwner(player) && !m.isSitting() && m.getPatrolRouteId() < 0 && filterSquad.matches(m.getSquad())
				);
			}
			minions.removeIf(m -> m.matchesRole(MinionRole.BUILDER));
			minions.removeIf(m -> m.getCombatPolicy() == com.example.entity.custom.MinionCombatPolicy.PASSIVE
				|| m.getCombatPolicy() == com.example.entity.custom.MinionCombatPolicy.DEFENSIVE);

			// Query nearby clustered hostiles or same-owner rival forces around the pinged target (within 16 blocks)
			Box clusterBox = target.getBoundingBox().expand(16.0D, 8.0D, 16.0D);
			List<LivingEntity> clusteredTargets = serverWorld.getEntitiesByClass(
				LivingEntity.class,
				clusterBox,
				e -> com.example.targeting.MinionPvpTargetingHelper.matchesClusteredAssaultTarget(serverWorld, player, target, e)
			);
			// Sort nearby clustered hostiles by distance to the clicked primary target
			clusteredTargets.sort(Comparator.comparingDouble(e -> e.squaredDistanceTo(target)));

			// Form prioritized assault queue: primary clicked target first, followed by nearby clustered hostiles
			List<LivingEntity> fullAssaultQueue = new ArrayList<>();
			fullAssaultQueue.add(target);
			fullAssaultQueue.addAll(clusteredTargets);

			for (MinionEntity minion : minions) {
				minion.setSitting(false);
				LivingEntity currentCombatTarget = minion.getTarget();
				if (currentCombatTarget != null && currentCombatTarget.isAlive() && !currentCombatTarget.isRemoved()) {
					// Minion is already locked in active combat: append the clicked mob and its cluster
					// to the assault queue so the minion finishes its current enemy first, then proceeds
					// seamlessly to the new targets!
					minion.addAssaultTargets(fullAssaultQueue);
				} else {
					// Minion is idle or previous target is dead: immediately attack new target and queue cluster
					minion.setAssaultTargets(fullAssaultQueue);
					minion.setTarget(target);
					minion.setAttacking(true);
					minion.getNavigation().startMovingTo(target, 1.35D);
				}
			}

			// Lock-on particles: ANGRY_VILLAGER and CRIT around the primary target
			double tx = target.getX();
			double ty = target.getY() + target.getHeight() * 0.5D;
			double tz = target.getZ();
			serverWorld.spawnParticles(ParticleTypes.ANGRY_VILLAGER, tx, ty, tz, 8, 0.3, 0.4, 0.3, 0.02);
			serverWorld.spawnParticles(ParticleTypes.CRIT, tx, ty, tz, 20, 0.4, 0.5, 0.4, 0.15);

			// Subtle linkage particles for clustered secondary targets
			for (LivingEntity secondary : clusteredTargets) {
				serverWorld.spawnParticles(ParticleTypes.CRIT, secondary.getX(), secondary.getY() + secondary.getHeight() * 0.5D, secondary.getZ(), 6, 0.2, 0.3, 0.2, 0.05);
			}

			if (clusteredTargets.size() > 0) {
				player.sendMessage(
					Text.literal("§c⚔ Minions targeting cluster: §e" + fullAssaultQueue.size() + "§c hostile(s) queued!§r"),
					true
				);
			}

			// Note block drum SFX
			serverWorld.playSound(
				null,
				tx,
				ty,
				tz,
				SoundEvents.BLOCK_NOTE_BLOCK_BASEDRUM.value(),
				SoundCategory.PLAYERS,
				1.5F,
				0.8F
			);
			serverWorld.playSound(
				null,
				player.getX(),
				player.getY(),
				player.getZ(),
				SoundEvents.BLOCK_NOTE_BLOCK_BASEDRUM.value(),
				SoundCategory.PLAYERS,
				1.2F,
				1.0F
			);

			String squadLabel = filterSquad.getFormattedName();
			String targetName = target.getName().getString();
			player.sendMessage(
				Text.literal("§c⚔ Focus-Fire Ping [" + squadLabel + "§c]: " + minions.size() + " unit(s) focus-firing " + targetName + "!§r"),
				true
			);
		}
	}

	/**
	 * Returns true if {@code mode} supports {@code Cmd/Ctrl + Right-Click} global mode directive broadcasting
	 * (strictly limited to troop command modes {@link CommandMode#FOLLOW} and {@link CommandMode#STAY}).
	 */
	public static boolean isDirectiveModifierMode(CommandMode mode) {
		return mode == CommandMode.FOLLOW || mode == CommandMode.STAY;
	}

	public static void executeDirective(PlayerEntity player, World world, CommandMode mode) {
		executeDirective(player, world, mode, getHeldTargetSquad(player));
	}

	public static void executeDirective(PlayerEntity player, World world, CommandMode mode, SquadGroup targetSquad) {
		ItemStack stack = getHeldScepter(player);
		switch (mode) {
			case FOLLOW -> broadcastFollow(player, world, targetSquad);
			case STAY -> broadcastStay(player, world, targetSquad);
			case MINE -> broadcastMine(player, world, targetSquad);
			case RECRUIT -> sendRecruitTip(player, world);
			case PATHWAY -> broadcastPathway(player, world, targetSquad);
			case DESIGN -> {
				if (!world.isClient()) {
					ScepterKeybindLabels.Snapshot keys = ScepterKeybindLabels.get();
					player.sendMessage(Text.literal("§d✦ Design Mode Active: " + keys.attackFull() + " twice for Pos1 and Pos2, " + keys.useFull() + " to capture blueprint.§r"), true);
				}
				world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 1.0F, 1.7F);
			}
			case BUILD -> {
				if (!world.isClient()) {
					String bpId = stack.isEmpty() ? "" : getBlueprintId(stack);
					StructureBlueprint bp = BlueprintRegistry.get(bpId).orElse(null);
					if (bp != null && bp.getBlockCount() > 0) {
						player.sendMessage(Text.literal("§b✦ Build Mode Active: " + ScepterKeybindLabels.get().useFull() + " ground to anchor " + bp.getName() + "!§r"), true);
					} else {
						player.sendMessage(Text.literal("§b✦ Build Mode Active: No blueprint selected. Capture a structure in DESIGN mode!§r"), true);
					}
				}
				world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLOCK_NOTE_BLOCK_BELL, SoundCategory.PLAYERS, 1.0F, 1.2F);
			}
		}
	}

	public static void broadcastPathway(PlayerEntity player, World world, SquadGroup targetSquad) {
		if (targetSquad == null) {
			targetSquad = SquadGroup.ALL;
		}
		if (!world.isClient()) {
			ItemStack stack = getHeldScepter(player);
			int routeId = getActivePatrolRoute(stack);
			if (routeId < 0) {
				player.sendMessage(Text.literal("§c✦ Cannot assign patrol: No patrol route selected! Select a route in Command Hub first."), true);
				return;
			}
			PatrolRoute route = PatrolRouteManager.getInstance().getRoute(player.getUuid(), routeId);
			if (route == null || route.waypoints().isEmpty()) {
				player.sendMessage(Text.literal("§c✦ Cannot assign patrol: " + (route != null ? route.getFormattedName() : "Route") + " has no waypoints! " + ScepterKeybindLabels.get().useFull() + " blocks to set points."), true);
				return;
			}
			Box searchBox = player.getBoundingBox().expand(MINION_COMMAND_RADIUS);
			SquadGroup filterSquad = targetSquad;
			List<MinionEntity> minions = world.getEntitiesByClass(
				MinionEntity.class,
				searchBox,
				m -> m.isAlive() && m.isOwner(player) && filterSquad.matches(m.getSquad())
			);

			for (MinionEntity minion : minions) {
				minion.setSelected(false);
				minion.setPatrolRouteId(routeId);
				minion.setCurrentWaypointIndex(0);
				minion.clearLeader();
				minion.setSitting(false);
				minion.setGuardAnchorPos(null);
				minion.getNavigation().stop();
			}

			String squadLabel = filterSquad.getFormattedName();
			player.sendMessage(Text.literal("§a✦ Assigned " + minions.size() + " Minion(s) [" + squadLabel + "§a] to " + route.getFormattedName() + " (" + route.waypoints().size() + " waypoints)!"), true);
		}
		world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLOCK_NOTE_BLOCK_BELL, SoundCategory.PLAYERS, 1.0F, 1.4F);
	}

	public static void broadcastFollow(PlayerEntity player, World world) {
		broadcastFollow(player, world, getHeldTargetSquad(player));
	}

	public static void broadcastFollow(PlayerEntity player, World world, SquadGroup targetSquad) {
		if (targetSquad == null) {
			targetSquad = SquadGroup.ALL;
		}
		if (!world.isClient()) {
			Box searchBox = ScepterTargetingAndRaycastHelper.createFullHeightCommandBox(player, world, MINION_COMMAND_RADIUS);
			SquadGroup filterSquad = targetSquad;
			List<MinionEntity> minions = world.getEntitiesByClass(
				MinionEntity.class,
				searchBox,
				m -> m.isAlive() && m.isOwner(player) && !m.hasLeader() && m.getPatrolRouteId() < 0 && filterSquad.matches(m.getSquad())
			);

			for (MinionEntity minion : minions) {
				minion.setSelected(true);
				minion.setGuardAnchorPos(null);
				minion.setSitting(false);
				minion.clearAssaultTargets();
				minion.setTarget(null);
				minion.getNavigation().startMovingTo(player, 1.25D);
			}

			MinionFormationFollowGoal.refreshFormationAnchor(player);

			String squadLabel = filterSquad.getFormattedName();
			player.sendMessage(Text.literal("§a✦ Command: " + minions.size() + " Minion(s) [" + squadLabel + "§a] Selected & Following!§r"), true);
		}
		world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.PLAYERS, 1.0F, 1.2F);
	}

	public static void broadcastStay(PlayerEntity player, World world) {
		broadcastStay(player, world, getHeldTargetSquad(player));
	}

	public static void broadcastStay(PlayerEntity player, World world, SquadGroup targetSquad) {
		if (targetSquad == null) {
			targetSquad = SquadGroup.ALL;
		}
		if (!world.isClient()) {
			Box searchBox = ScepterTargetingAndRaycastHelper.createFullHeightCommandBox(player, world, MINION_COMMAND_RADIUS);
			SquadGroup filterSquad = targetSquad;
			List<MinionEntity> minions = world.getEntitiesByClass(
				MinionEntity.class,
				searchBox,
				m -> m.isAlive() && m.isOwner(player) && m.getPatrolRouteId() < 0 && filterSquad.matches(m.getSquad())
			);

			for (MinionEntity minion : minions) {
				minion.setSelected(false);
				minion.setSitting(true);
				minion.setGuardAnchorPos(minion.getBlockPos());
				minion.clearAssaultTargets();
				minion.getNavigation().stop();
				minion.setTarget(null);
			}

			String squadLabel = filterSquad.getFormattedName();
			player.sendMessage(Text.literal("§e✦ Command: " + minions.size() + " Minion(s) [" + squadLabel + "§e] Holding Position!§r"), true);
		}
		world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENTITY_ITEM_FRAME_ROTATE_ITEM, SoundCategory.PLAYERS, 1.0F, 1.0F);
	}

	public static void broadcastAttack(PlayerEntity player, World world) {
		broadcastAttack(player, world, getHeldTargetSquad(player));
	}

	public static boolean tryPingTargetEntity(PlayerEntity player, World world, LivingEntity targetEntity, SquadGroup targetSquad) {
		if (player == null || world == null || targetEntity == null || !targetEntity.isAlive() || targetEntity.equals(player)
				|| (targetEntity instanceof MinionEntity m && m.isOwner(player))) {
			return false;
		}
		if (com.example.targeting.MinionPvpTargetingHelper.checkScepterPingAllowed(world, player, targetEntity)) {
			executeHostileEntityPing(player, world, targetEntity, targetSquad);
		}
		return true;
	}

	public static void broadcastAttack(PlayerEntity player, World world, SquadGroup targetSquad) {
		if (targetSquad == null) {
			targetSquad = SquadGroup.ALL;
		}
		if (!world.isClient()) {
			Box searchBox = player.getBoundingBox().expand(MINION_COMMAND_RADIUS);
			SquadGroup filterSquad = targetSquad;
			List<MinionEntity> minions = world.getEntitiesByClass(
				MinionEntity.class,
				searchBox,
				m -> m.isAlive() && m.isOwner(player) && m.isSelected() && !m.matchesRole(MinionRole.BUILDER) && filterSquad.matches(m.getSquad())
			);
			if (minions.isEmpty()) {
				minions = world.getEntitiesByClass(
					MinionEntity.class,
					searchBox,
					m -> m.isAlive() && m.isOwner(player) && !m.isSitting() && !m.matchesRole(MinionRole.BUILDER) && filterSquad.matches(m.getSquad())
				);
			}

			// Find hostiles or opted-in rival targets within 64 blocks sorted by crosshair vector proximity
			LivingEntity primaryTarget = ScepterTargetingAndRaycastHelper.findBestCombatTargetNear(world, player, player.getCameraPosVec(1.0F), MINION_COMMAND_RADIUS);

			String squadLabel = filterSquad.getFormattedName();
			if (primaryTarget != null) {
				for (MinionEntity minion : minions) {
					minion.setSitting(false);
					minion.setTarget(primaryTarget);
					minion.getNavigation().startMovingTo(primaryTarget, 1.35D);
				}
				player.sendMessage(Text.literal("§c✦ " + minions.size() + " Minion(s) [" + squadLabel + "§c] attacking " + primaryTarget.getName().getString() + "!§r"), true);
			} else {
				player.sendMessage(Text.literal("§c✦ Attack Mode [" + squadLabel + "§c]: Minions primed! Target an enemy or click near hostiles.§r"), true);
			}
		}
		world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENTITY_ENDER_DRAGON_GROWL, SoundCategory.PLAYERS, 0.5F, 1.8F);
	}

	public static void directMinionsToAttack(PlayerEntity player, LivingEntity target, World world) {
		directMinionsToAttack(player, target, world, getHeldTargetSquad(player));
	}

	public static void directMinionsToAttack(PlayerEntity player, LivingEntity target, World world, SquadGroup targetSquad) {
		if (targetSquad == null) {
			targetSquad = SquadGroup.ALL;
		}
		Box searchBox = ScepterTargetingAndRaycastHelper.createFullHeightCommandBox(player, world, MINION_COMMAND_RADIUS);
		SquadGroup filterSquad = targetSquad;
		List<MinionEntity> minions = world.getEntitiesByClass(
			MinionEntity.class,
			searchBox,
			m -> m.isAlive() && m.isOwner(player) && m.isSelected() && !m.matchesRole(MinionRole.BUILDER) && filterSquad.matches(m.getSquad())
		);
		if (minions.isEmpty()) {
			minions = world.getEntitiesByClass(
				MinionEntity.class,
				searchBox,
				m -> m.isAlive() && m.isOwner(player) && !m.isSitting() && !m.matchesRole(MinionRole.BUILDER) && filterSquad.matches(m.getSquad())
			);
		}

		for (MinionEntity minion : minions) {
			minion.setSitting(false);
			minion.setTarget(target);
		}

		String squadLabel = filterSquad.getFormattedName();
		player.sendMessage(Text.literal("§c✦ Minions [" + squadLabel + "§c] (" + minions.size() + ") commanded to attack: " + target.getName().getString() + "!§r"), true);
	}

	public static void executeRetreat(PlayerEntity player, World world) {
		executeRetreat(player, world, getHeldTargetSquad(player));
	}

	public static void executeRetreat(PlayerEntity player, World world, SquadGroup targetSquad) {
		executeRetreat(player, world, targetSquad, false);
	}

	public static void executeRetreat(PlayerEntity player, World world, SquadGroup targetSquad, boolean isEmergencyCitadelCall) {
		if (targetSquad == null) {
			targetSquad = SquadGroup.ALL;
		}
		SquadGroup filterSquad = targetSquad;
		double radius = isEmergencyCitadelCall ? 128.0D : 64.0D;
		Box searchBox = player.getBoundingBox().expand(radius);
		List<MinionEntity> minions = world.getEntitiesByClass(
			MinionEntity.class,
			searchBox,
			m -> m.isAlive() && m.isOwner(player) && (isEmergencyCitadelCall || (!m.hasLeader() && m.getPatrolRouteId() < 0 && filterSquad.matches(m.getSquad()) && m.isSelected() && !m.isHoldingPosition() && !m.isSitting() && m.getGuardAnchorPos() == null))
		);

		boolean cancelledOrganize = false;
		if (world instanceof ServerWorld serverWorld) {
			com.example.construction.ConstructionManager.getInstance().cancelSessionsForOwner(player.getUuid(), serverWorld);
			if (isEmergencyCitadelCall) {
				cancelledOrganize = com.example.barrier.StorageOrganizeManager.getInstance().cancelForRetreat(player.getUuid(), serverWorld);
			}
		}

		MinionFormationFollowGoal.refreshFormationAnchor(player);

		Map<MinionRole, List<MinionEntity>> byRole = new HashMap<>();
		for (MinionEntity minion : minions) {
			byRole.computeIfAbsent(minion.getEffectiveRole(), r -> new ArrayList<>()).add(minion);
		}

		for (List<MinionEntity> roleMinions : byRole.values()) {
			roleMinions.sort(Comparator.comparingInt(MinionEntity::getId));
			for (int rank = 0; rank < roleMinions.size(); rank++) {
				MinionEntity minion = roleMinions.get(rank);
				minion.setSitting(false);
				minion.setGuardAnchorPos(null);
				minion.clearAssaultTargets();
				minion.setTarget(null);
				minion.setAttacking(false);
				minion.setSelected(true);
				if (isEmergencyCitadelCall) {
					minion.setPatrolRouteId(-1); // Recall sentries from patrol routes
					minion.clearLeader(); // Recall escorting units to stronghold master
					if (minion.isActivelyOrganizing() || minion.isPhasingBlocks() || minion.isArcaneLevitating()) {
						minion.setActivelyOrganizing(false);
						minion.clearBuildingEgress();
						if (world instanceof ServerWorld sw) {
							minion.ensureClearOfSolidWall(sw);
						}
						minion.setArcaneLevitating(false);
						minion.setNoGravity(false);
						minion.touchConstructionActivity();
					}
				}
				Vec3d station = MinionFormationFollowGoal.calculateFormationStation(player, minion.getEffectiveRole(), rank);
				double walkableY = MinionFormationFollowGoal.resolveWalkableY(world, station.x, player.getY(), station.z);
				minion.getNavigation().startMovingTo(station.x, walkableY, station.z, 1.50D);
				if (world instanceof ServerWorld serverWorld) {
					serverWorld.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, minion.getX(), minion.getY() + 0.8D, minion.getZ(), 4, 0.2D, 0.2D, 0.2D, 0.02D);
				}
			}
		}

		if (isEmergencyCitadelCall) {
			SoundEvent hornSound = !SoundEvents.GOAT_HORN_SOUNDS.isEmpty()
				? SoundEvents.GOAT_HORN_SOUNDS.get(0).value()
				: SoundEvents.ITEM_GOAT_HORN_PLAY;
			world.playSound(null, player.getX(), player.getY(), player.getZ(), hornSound, SoundCategory.PLAYERS, 2.0F, 0.8F);
			world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLOCK_BELL_USE, SoundCategory.PLAYERS, 1.8F, 1.0F);
			String orgSuffix = cancelledOrganize ? " & stopped chest organization!" : "!";
			player.sendMessage(Text.literal("§c🚨 EMERGENCY CITADEL CALL! Recalled all " + minions.size() + " base units to stronghold" + orgSuffix + "§r"), true);
		} else {
			world.playSound(
				null,
				player.getX(),
				player.getY(),
				player.getZ(),
				SoundEvents.BLOCK_BELL_USE,
				SoundCategory.PLAYERS,
				1.5F,
				1.1F
			);
			String squadLabel = filterSquad.getFormattedName();
			if (minions.isEmpty()) {
				player.sendMessage(Text.literal("§e🔔 Tactical Retreat: No selected minions in [" + squadLabel + "§e] to retreat (held minions require FOLLOW command).§r"), true);
			} else {
				player.sendMessage(Text.literal("§e🔔 Tactical Retreat! Recalled " + minions.size() + " selected minion(s) [" + squadLabel + "§e] to formation!§r"), true);
			}
		}
	}

	public static void broadcastMine(PlayerEntity player, World world) {
		broadcastMine(player, world, getHeldTargetSquad(player));
	}

	public static void broadcastMine(PlayerEntity player, World world, SquadGroup targetSquad) {
		if (targetSquad == null) {
			targetSquad = SquadGroup.ALL;
		}
		if (!world.isClient()) {
			Box searchBox = player.getBoundingBox().expand(MINION_COMMAND_RADIUS);
			SquadGroup filterSquad = targetSquad;
			List<MinionEntity> miners = world.getEntitiesByClass(
				MinionEntity.class,
				searchBox,
				m -> m.isAlive() && m.isOwner(player) && m.matchesRole(MinionRole.BUILDER) && filterSquad.matches(m.getSquad())
			);

			String squadLabel = filterSquad.getFormattedName();
			player.sendMessage(
				Text.literal("§6⛏ Mine Mode [" + squadLabel + "§6]: " + miners.size() + " Builder(s) ready for excavation directives!§r"),
				true
			);
		}
		world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLOCK_GRINDSTONE_USE, SoundCategory.PLAYERS, 1.0F, 1.0F);
	}

	private static void sendRecruitTip(PlayerEntity player, World world) {
		if (!world.isClient()) {
			player.sendMessage(Text.literal("§d✦ Recruit Mode Active: " + ScepterKeybindLabels.get().useFull() + " living mobs to transfigure them into Minions!§r"), true);
		}
		world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENTITY_ILLUSIONER_PREPARE_MIRROR, SoundCategory.PLAYERS, 0.8F, 1.2F);
	}
}
