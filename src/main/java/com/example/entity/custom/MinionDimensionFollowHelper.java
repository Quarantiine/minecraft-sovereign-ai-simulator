package com.example.entity.custom;

import com.example.construction.ConstructionManager;
import com.example.entity.ModEntities;
import com.example.entity.ai.goal.MinionFormationFollowGoal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * Coordinates automatic cross-dimension minion following across all dimensions
 * (Overworld, Nether, The End, and modded dimensions) whenever a commanding player
 * changes worlds, including Squad Leader escort preservation and deferred recovery
 * if the player arrives over open lava or void.
 */
public final class MinionDimensionFollowHelper {

	public static final int MAX_PENDING_PER_PLAYER = 64;
	private static final int PENDING_FLUSH_INTERVAL_TICKS = 10;

	public record PendingTransfer(RegistryKey<World> originWorldKey, UUID minionUuid, BlockPos lastKnownPos) {}

	private static final Map<UUID, List<PendingTransfer>> PENDING_TRANSFERS = new ConcurrentHashMap<>();
	private static int serverTickCounter = 0;

	private MinionDimensionFollowHelper() {}

	/**
	 * Pure boolean predicate for cross-dimension follow eligibility.
	 */
	public static boolean isEligibleForCrossDimensionFollow(
		boolean alive,
		boolean tamed,
		boolean isOwner,
		boolean selected,
		boolean sitting,
		boolean leashed,
		boolean hasVehicle,
		boolean hasGuardAnchor,
		int patrolRouteId,
		boolean hasLeader,
		boolean activelyBuilding
	) {
		return alive
			&& tamed
			&& isOwner
			&& selected
			&& !sitting
			&& !leashed
			&& !hasVehicle
			&& !hasGuardAnchor
			&& patrolRouteId < 0
			&& !hasLeader
			&& !activelyBuilding;
	}

	/**
	 * Returns true if the given minion should automatically follow the player across dimensions.
	 */
	public static boolean isCrossDimensionFollower(MinionEntity minion, PlayerEntity player) {
		if (minion == null || player == null) {
			return false;
		}
		boolean engagedInConstruction = minion.isActivelyBuilding()
			|| ConstructionManager.getInstance().isMinionEngagedInConstruction(minion);
		return isEligibleForCrossDimensionFollow(
			minion.isAlive(),
			minion.isTamed(),
			minion.isOwner(player),
			minion.isSelected(),
			minion.isSitting(),
			minion.isLeashed(),
			minion.hasVehicle(),
			minion.getGuardAnchorPos() != null,
			minion.getPatrolRouteId(),
			minion.hasLeader(),
			engagedInConstruction
		);
	}

	/**
	 * Returns true if the given minion is an active escort of a Squad Leader being transferred.
	 */
	public static boolean isCrossDimensionEscort(MinionEntity minion, Set<UUID> transferredLeaderUuids) {
		if (minion == null || transferredLeaderUuids == null || transferredLeaderUuids.isEmpty()) {
			return false;
		}
		UUID leaderUuid = minion.getLeaderMinionUuid();
		if (leaderUuid == null || !transferredLeaderUuids.contains(leaderUuid)) {
			return false;
		}
		boolean engagedInConstruction = minion.isActivelyBuilding()
			|| ConstructionManager.getInstance().isMinionEngagedInConstruction(minion);
		return minion.isAlive()
			&& minion.isTamed()
			&& !minion.isSitting()
			&& !minion.isLeashed()
			&& !minion.hasVehicle()
			&& !engagedInConstruction;
	}

	/**
	 * Transfers all eligible following minions (and escorts of transferred Squad Leaders)
	 * from {@code origin} to {@code destination} when a player changes dimensions.
	 */
	public static void onPlayerChangedWorld(ServerPlayerEntity player, ServerWorld origin, ServerWorld destination) {
		if (player == null || origin == null || destination == null) {
			return;
		}
		if (origin.getRegistryKey().equals(destination.getRegistryKey())) {
			return;
		}

		// Drop any pending transfers originating from the dimension the player just returned to
		List<PendingTransfer> existingPending = PENDING_TRANSFERS.get(player.getUuid());
		if (existingPending != null) {
			synchronized (existingPending) {
				existingPending.removeIf(pt -> pt.originWorldKey().equals(destination.getRegistryKey()));
				if (existingPending.isEmpty()) {
					PENDING_TRANSFERS.remove(player.getUuid(), existingPending);
				}
			}
		}

		// Snap formation anchor immediately so formation stations do not reference origin-world coordinates
		MinionFormationFollowGoal.refreshFormationAnchor(player);

		if (player.isSpectator() || !player.isAlive()) {
			return;
		}
		if (!com.example.config.SovereignPermissions.canCrossDimensionFollow(player)) {
			return;
		}

		List<? extends MinionEntity> allOriginMinions = origin.getEntitiesByType(ModEntities.MINION, m -> true);
		if (allOriginMinions.isEmpty()) {
			return;
		}

		List<MinionEntity> directFollowers = new ArrayList<>();
		Set<UUID> transferredLeaderUuids = new HashSet<>();
		for (MinionEntity minion : allOriginMinions) {
			if (isCrossDimensionFollower(minion, player)) {
				directFollowers.add(minion);
				transferredLeaderUuids.add(minion.getUuid());
			}
		}

		List<MinionEntity> escorts = new ArrayList<>();
		if (!transferredLeaderUuids.isEmpty()) {
			for (MinionEntity minion : allOriginMinions) {
				if (isCrossDimensionEscort(minion, transferredLeaderUuids)) {
					escorts.add(minion);
				}
			}
		}

		if (directFollowers.isEmpty() && escorts.isEmpty()) {
			return;
		}

		// Ensure the arrival chunk around the player is loaded before destination safety probes
		destination.getChunk(player.getBlockPos());

		int transferredCount = 0;
		int deferredCount = 0;

		for (MinionEntity follower : directFollowers) {
			if (follower.teleportToPlayerAndResolve(player) != null) {
				transferredCount++;
			} else {
				enqueuePendingTransfer(player.getUuid(), origin.getRegistryKey(), follower);
				deferredCount++;
			}
		}

		for (MinionEntity escort : escorts) {
			if (escort.teleportToPlayerAndResolve(player) != null) {
				transferredCount++;
			} else {
				enqueuePendingTransfer(player.getUuid(), origin.getRegistryKey(), escort);
				deferredCount++;
			}
		}

		if (deferredCount > 0 && transferredCount > 0) {
			player.sendMessage(
				Text.literal("§d✦ " + transferredCount + " minion(s) followed you; " + deferredCount + " waiting for safe ground!§r"),
				true
			);
		} else if (deferredCount > 0) {
			player.sendMessage(
				Text.literal("§e✦ " + deferredCount + " minion(s) held back safely until you reach solid ground!§r"),
				true
			);
		}
	}

	/**
	 * Periodically checks players with deferred cross-dimension minions and transfers them
	 * once the player reaches safe solid ground or water.
	 */
	public static void tickPendingTransfers(MinecraftServer server) {
		if (server == null || PENDING_TRANSFERS.isEmpty()) {
			return;
		}
		if (++serverTickCounter % PENDING_FLUSH_INTERVAL_TICKS != 0) {
			return;
		}

		for (UUID playerUuid : List.copyOf(PENDING_TRANSFERS.keySet())) {
			ServerPlayerEntity player = server.getPlayerManager().getPlayer(playerUuid);
			if (player == null) {
				PENDING_TRANSFERS.remove(playerUuid);
				continue;
			}
			if (!player.isAlive() || player.isSpectator()) {
				continue;
			}
			flushPendingForPlayer(player, false);
		}
	}

	/**
	 * Attempts to flush any deferred cross-dimension minions for the specified player.
	 *
	 * @param player          The commanding player.
	 * @param manualRecall    If true (from manual Teleport action), clears sitting/guard anchors on the moved minion.
	 * @return Number of minions successfully transferred.
	 */
	public static int flushPendingForPlayer(ServerPlayerEntity player, boolean manualRecall) {
		if (player == null || player.getServer() == null) {
			return 0;
		}
		List<PendingTransfer> list = PENDING_TRANSFERS.get(player.getUuid());
		if (list == null || list.isEmpty()) {
			return 0;
		}

		ServerWorld targetWorld = player.getServerWorld();
		if (targetWorld == null) {
			return 0;
		}
		targetWorld.getChunk(player.getBlockPos());
		if (MinionEntity.findSafeTeleportDestination(targetWorld, player) == null) {
			return 0;
		}

		MinecraftServer server = player.getServer();
		int transferredCount = 0;

		synchronized (list) {
			Iterator<PendingTransfer> it = list.iterator();
			while (it.hasNext()) {
				PendingTransfer pt = it.next();
				ServerWorld originWorld = server.getWorld(pt.originWorldKey());
				if (originWorld == null || originWorld.getRegistryKey().equals(targetWorld.getRegistryKey())) {
					it.remove();
					continue;
				}

				originWorld.getChunk(pt.lastKnownPos());
				Entity entity = originWorld.getEntity(pt.minionUuid());
				if (!(entity instanceof MinionEntity minion) || !minion.isAlive() || !minion.isOwner(player)) {
					it.remove();
					continue;
				}

				if (!manualRecall && (minion.isSitting() || minion.isActivelyBuilding())) {
					it.remove();
					continue;
				}

				MinionEntity moved = minion.teleportToPlayerAndResolve(player);
				if (moved != null) {
					if (manualRecall) {
						moved.setSitting(false);
						moved.setGuardAnchorPos(null);
						moved.setSelected(true);
					}
					it.remove();
					transferredCount++;
				}
			}
			if (list.isEmpty()) {
				PENDING_TRANSFERS.remove(player.getUuid(), list);
			}
		}

		if (transferredCount > 0 && !manualRecall) {
			player.sendMessage(
				Text.literal("§d✦ " + transferredCount + " minion(s) caught up across dimensions!§r"),
				true
			);
		}
		return transferredCount;
	}

	private static void enqueuePendingTransfer(UUID playerUuid, RegistryKey<World> originWorldKey, MinionEntity minion) {
		if (playerUuid == null || originWorldKey == null || minion == null) {
			return;
		}
		List<PendingTransfer> list = PENDING_TRANSFERS.computeIfAbsent(playerUuid, k -> new ArrayList<>());
		synchronized (list) {
			for (PendingTransfer existing : list) {
				if (existing.minionUuid().equals(minion.getUuid())) {
					return;
				}
			}
			if (list.size() < MAX_PENDING_PER_PLAYER) {
				list.add(new PendingTransfer(originWorldKey, minion.getUuid(), minion.getBlockPos()));
			}
		}
	}

	public static int getPendingCountForPlayer(UUID playerUuid) {
		if (playerUuid == null) {
			return 0;
		}
		List<PendingTransfer> list = PENDING_TRANSFERS.get(playerUuid);
		if (list == null) {
			return 0;
		}
		synchronized (list) {
			return list.size();
		}
	}

	public static void clearPendingForPlayer(UUID playerUuid) {
		if (playerUuid != null) {
			PENDING_TRANSFERS.remove(playerUuid);
		}
	}

	public static void clearAll() {
		PENDING_TRANSFERS.clear();
		serverTickCounter = 0;
	}
}
