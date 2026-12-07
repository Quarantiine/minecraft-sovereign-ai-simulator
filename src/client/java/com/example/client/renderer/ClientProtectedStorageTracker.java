package com.example.client.renderer;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.util.math.BlockPos;

/**
 * Client-side tracker for player-locked ("Do Not Touch") storage containers and the
 * {@code BUILD -> BARRIER} "Lock Chests" sub-mode toggle.
 */
public final class ClientProtectedStorageTracker {

	private static final Set<BlockPos> lockedPositions = Collections.synchronizedSet(new LinkedHashSet<>());
	private static volatile boolean lockChestsMode = false;

	private ClientProtectedStorageTracker() {}

	public static boolean isLockChestsMode() {
		return lockChestsMode;
	}

	public static void setLockChestsMode(boolean enabled) {
		lockChestsMode = enabled;
	}

	public static boolean toggleLockChestsMode() {
		lockChestsMode = !lockChestsMode;
		return lockChestsMode;
	}

	public static synchronized void setLockedPositions(List<BlockPos> positions) {
		lockedPositions.clear();
		if (positions != null) {
			for (BlockPos p : positions) {
				if (p != null) {
					lockedPositions.add(p.toImmutable());
				}
			}
		}
	}

	public static synchronized Set<BlockPos> getLockedPositions() {
		return new LinkedHashSet<>(lockedPositions);
	}

	public static synchronized boolean isLocked(BlockPos pos) {
		return pos != null && lockedPositions.contains(pos);
	}

	/**
	 * Counts unique locked containers in {@code world}, collapsing loaded double-chest
	 * halves into a single count while preserving unloaded entries individually.
	 */
	public static synchronized int countUniqueLockedContainers(net.minecraft.world.World world) {
		if (lockedPositions.isEmpty()) return 0;
		if (world == null) return lockedPositions.size();
		Set<BlockPos> seen = new LinkedHashSet<>();
		int count = 0;
		for (BlockPos pos : lockedPositions) {
			if (pos == null || seen.contains(pos)) continue;
			boolean loaded = world.getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4, false) != null;
			if (loaded) {
				seen.addAll(com.example.barrier.ProtectedStorageManager.resolveContainerPositions(world, pos));
			} else {
				seen.add(pos);
			}
			count++;
		}
		return count;
	}

	/**
	 * Optimistically toggles all resolved positions of a container (e.g. both halves of a double chest)
	 * while waiting for the authoritative server {@code SyncProtectedStoragePayload}.
	 *
	 * @return {@code true} if the container is now optimistically locked, {@code false} if unlocked.
	 */
	public static synchronized boolean toggleOptimisticPositions(List<BlockPos> positions) {
		if (positions == null || positions.isEmpty()) return false;
		boolean currentlyLocked = false;
		for (BlockPos p : positions) {
			if (p != null && lockedPositions.contains(p)) {
				currentlyLocked = true;
				break;
			}
		}
		if (currentlyLocked) {
			for (BlockPos p : positions) {
				if (p != null) {
					lockedPositions.remove(p);
				}
			}
			return false;
		}
		for (BlockPos p : positions) {
			if (p != null) {
				lockedPositions.add(p.toImmutable());
			}
		}
		return true;
	}

	public static synchronized void clear() {
		lockedPositions.clear();
		lockChestsMode = false;
	}
}
