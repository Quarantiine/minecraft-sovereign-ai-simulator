package com.example.client.renderer;

import com.example.barrier.ProtectedStorageManager.StorageAccessMode;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.util.math.BlockPos;

/**
 * Client-side tracker for player-configured storage containers ({@code OPEN}, {@code TAKE_ONLY}, {@code LOCKED})
 * and the {@code BUILD -> BARRIER} "Lock Chests" sub-mode toggle.
 */
public final class ClientProtectedStorageTracker {

	private static final Set<BlockPos> lockedPositions = Collections.synchronizedSet(new LinkedHashSet<>());
	private static final Set<BlockPos> takeOnlyPositions = Collections.synchronizedSet(new LinkedHashSet<>());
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
		setStorageModes(positions, List.of());
	}

	public static synchronized void setStorageModes(List<BlockPos> locked, List<BlockPos> takeOnly) {
		lockedPositions.clear();
		if (locked != null) {
			for (BlockPos p : locked) {
				if (p != null) lockedPositions.add(p.toImmutable());
			}
		}
		takeOnlyPositions.clear();
		if (takeOnly != null) {
			for (BlockPos p : takeOnly) {
				if (p != null && !lockedPositions.contains(p)) {
					takeOnlyPositions.add(p.toImmutable());
				}
			}
		}
	}

	public static synchronized Set<BlockPos> getLockedPositions() {
		return new LinkedHashSet<>(lockedPositions);
	}

	public static synchronized Set<BlockPos> getTakeOnlyPositions() {
		return new LinkedHashSet<>(takeOnlyPositions);
	}

	public static synchronized StorageAccessMode getAccessMode(BlockPos pos) {
		if (pos == null) return StorageAccessMode.OPEN;
		if (lockedPositions.contains(pos)) return StorageAccessMode.LOCKED;
		if (takeOnlyPositions.contains(pos)) return StorageAccessMode.TAKE_ONLY;
		return StorageAccessMode.OPEN;
	}

	public static synchronized boolean isLocked(BlockPos pos) {
		return pos != null && lockedPositions.contains(pos);
	}

	public static synchronized boolean isTakeOnly(BlockPos pos) {
		return pos != null && takeOnlyPositions.contains(pos) && !lockedPositions.contains(pos);
	}

	/** Counts unique fully-locked containers, collapsing loaded double-chest halves into 1. */
	public static synchronized int countUniqueLockedContainers(net.minecraft.world.World world) {
		return countUniqueBySet(world, lockedPositions);
	}

	/** Counts unique take-only containers, collapsing loaded double-chest halves into 1. */
	public static synchronized int countUniqueTakeOnlyContainers(net.minecraft.world.World world) {
		return countUniqueBySet(world, takeOnlyPositions);
	}

	private static int countUniqueBySet(net.minecraft.world.World world, Set<BlockPos> sourceSet) {
		if (sourceSet.isEmpty()) return 0;
		if (world == null) return sourceSet.size();
		Set<BlockPos> seen = new LinkedHashSet<>();
		int count = 0;
		for (BlockPos pos : sourceSet) {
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
	 * Optimistically cycles all resolved positions of a container ({@code OPEN -> TAKE_ONLY -> LOCKED -> OPEN})
	 * while waiting for the authoritative server {@code SyncProtectedStoragePayload}.
	 */
	public static synchronized StorageAccessMode cycleOptimisticPositions(List<BlockPos> positions) {
		if (positions == null || positions.isEmpty()) return StorageAccessMode.OPEN;
		StorageAccessMode current = StorageAccessMode.OPEN;
		for (BlockPos p : positions) {
			if (p == null) continue;
			if (lockedPositions.contains(p)) {
				current = StorageAccessMode.LOCKED;
				break;
			}
			if (takeOnlyPositions.contains(p)) {
				current = StorageAccessMode.TAKE_ONLY;
			}
		}
		StorageAccessMode next = current.next();
		for (BlockPos p : positions) {
			if (p != null) {
				lockedPositions.remove(p);
				takeOnlyPositions.remove(p);
			}
		}
		if (next == StorageAccessMode.TAKE_ONLY) {
			for (BlockPos p : positions) {
				if (p != null) takeOnlyPositions.add(p.toImmutable());
			}
		} else if (next == StorageAccessMode.LOCKED) {
			for (BlockPos p : positions) {
				if (p != null) lockedPositions.add(p.toImmutable());
			}
		}
		return next;
	}

	public static synchronized boolean toggleOptimisticPositions(List<BlockPos> positions) {
		return cycleOptimisticPositions(positions) != StorageAccessMode.OPEN;
	}

	public static synchronized void clear() {
		lockedPositions.clear();
		takeOnlyPositions.clear();
		lockChestsMode = false;
	}
}
