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

	public static synchronized void clear() {
		lockedPositions.clear();
		lockChestsMode = false;
	}
}
