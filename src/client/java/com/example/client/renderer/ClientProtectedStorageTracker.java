package com.example.client.renderer;

import com.example.barrier.ProtectedStorageManager.StorageAccessMode;
import com.example.network.SyncProtectedStoragePayload;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

/**
 * Client-side tracker for player-configured storage containers ({@code OPEN}, {@code TAKE_ONLY}, {@code LOCKED}),
 * per-container allowed-item filters, and the {@code BUILD -> BARRIER} "Lock Chests" sub-mode toggle.
 */
public final class ClientProtectedStorageTracker {

	/** Active Barrier UI storage-brush mode: normal barrier editing vs Take-Only toggle vs Lock toggle. */
	public enum ChestInteractMode {
		OFF,
		TAKE_ONLY,
		LOCKED
	}

	private static final Set<BlockPos> lockedPositions = Collections.synchronizedSet(new LinkedHashSet<>());
	private static final Set<BlockPos> takeOnlyPositions = Collections.synchronizedSet(new LinkedHashSet<>());
	private static final Map<BlockPos, Set<Identifier>> itemFilters = Collections.synchronizedMap(new LinkedHashMap<>());
	private static final Set<BlockPos> drainPositions = Collections.synchronizedSet(new LinkedHashSet<>());
	private static volatile ChestInteractMode chestInteractMode = ChestInteractMode.OFF;
	private static volatile boolean organizingActive = false;
	private static volatile boolean organizeBlockedByConstruction = false;

	private ClientProtectedStorageTracker() {}

	public static ChestInteractMode getChestInteractMode() {
		return chestInteractMode;
	}

	public static void setChestInteractMode(ChestInteractMode mode) {
		chestInteractMode = (mode != null) ? mode : ChestInteractMode.OFF;
	}

	public static boolean isLockChestsMode() {
		return chestInteractMode != ChestInteractMode.OFF;
	}

	public static void setLockChestsMode(boolean enabled) {
		chestInteractMode = enabled ? ChestInteractMode.LOCKED : ChestInteractMode.OFF;
	}

	public static boolean toggleLockChestsMode() {
		chestInteractMode = (chestInteractMode == ChestInteractMode.OFF) ? ChestInteractMode.LOCKED : ChestInteractMode.OFF;
		return chestInteractMode != ChestInteractMode.OFF;
	}

	public static synchronized void setLockedPositions(List<BlockPos> positions) {
		setStorageState(positions, List.of(), List.of());
	}

	public static synchronized void setStorageModes(List<BlockPos> locked, List<BlockPos> takeOnly) {
		setStorageState(locked, takeOnly, null);
	}

	public static void setStorageState(
		List<BlockPos> locked,
		List<BlockPos> takeOnly,
		List<SyncProtectedStoragePayload.FilterEntry> filters
	) {
		setStorageState(locked, takeOnly, filters, null);
	}

	public static synchronized void setStorageState(
		List<BlockPos> locked,
		List<BlockPos> takeOnly,
		List<SyncProtectedStoragePayload.FilterEntry> filters,
		List<BlockPos> drains
	) {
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
		if (filters != null) {
			itemFilters.clear();
			for (SyncProtectedStoragePayload.FilterEntry entry : filters) {
				if (entry == null || entry.pos() == null || entry.allowedItems().isEmpty()) continue;
				itemFilters.put(entry.pos().toImmutable(), new LinkedHashSet<>(entry.allowedItems()));
			}
		}
		if (drains != null) {
			drainPositions.clear();
			for (BlockPos p : drains) {
				if (p != null && !lockedPositions.contains(p)) {
					drainPositions.add(p.toImmutable());
				}
			}
		} else {
			drainPositions.removeIf(lockedPositions::contains);
		}
	}

	public static boolean isOrganizingActive() {
		return organizingActive;
	}

	public static boolean isOrganizeBlockedByConstruction() {
		return organizeBlockedByConstruction;
	}

	public static void setOrganizeStatus(boolean active, boolean blockedByConstruction) {
		organizingActive = active;
		organizeBlockedByConstruction = blockedByConstruction;
	}

	public static synchronized Set<BlockPos> getLockedPositions() {
		return new LinkedHashSet<>(lockedPositions);
	}

	public static synchronized Set<BlockPos> getTakeOnlyPositions() {
		return new LinkedHashSet<>(takeOnlyPositions);
	}

	public static synchronized Set<BlockPos> getFilteredPositions() {
		return new LinkedHashSet<>(itemFilters.keySet());
	}

	public static synchronized Set<BlockPos> getDrainPositions() {
		return new LinkedHashSet<>(drainPositions);
	}

	public static synchronized Set<Identifier> getAllowedItems(net.minecraft.world.World world, BlockPos pos) {
		if (pos == null) return Set.of();
		Set<Identifier> merged = new LinkedHashSet<>();
		if (world != null && world.getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4, false) != null) {
			for (BlockPos resolved : com.example.barrier.ProtectedStorageManager.resolveContainerPositions(world, pos)) {
				Set<Identifier> set = itemFilters.get(resolved);
				if (set != null) merged.addAll(set);
			}
		} else {
			Set<Identifier> set = itemFilters.get(pos);
			if (set != null) merged.addAll(set);
		}
		return merged.isEmpty() ? Set.of() : Collections.unmodifiableSet(merged);
	}

	public static synchronized boolean hasItemFilter(net.minecraft.world.World world, BlockPos pos) {
		return !getAllowedItems(world, pos).isEmpty();
	}

	public static synchronized void setOptimisticItemFilter(List<BlockPos> positions, List<Identifier> allowedItems) {
		if (positions == null || positions.isEmpty()) return;
		if (allowedItems == null || allowedItems.isEmpty()) {
			for (BlockPos p : positions) {
				if (p != null) itemFilters.remove(p);
			}
		} else {
			for (BlockPos p : positions) {
				if (p != null) {
					BlockPos imm = p.toImmutable();
					itemFilters.put(imm, new LinkedHashSet<>(allowedItems));
					lockedPositions.remove(imm);
					takeOnlyPositions.remove(imm);
				}
			}
		}
	}

	public static synchronized StorageAccessMode getAccessMode(BlockPos pos) {
		if (pos == null) return StorageAccessMode.OPEN;
		if (lockedPositions.contains(pos)) return StorageAccessMode.LOCKED;
		if (takeOnlyPositions.contains(pos)) return StorageAccessMode.TAKE_ONLY;
		return StorageAccessMode.OPEN;
	}

	public static synchronized StorageAccessMode getAccessMode(net.minecraft.world.World world, BlockPos pos) {
		if (pos == null) return StorageAccessMode.OPEN;
		if (world != null && world.getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4, false) != null) {
			StorageAccessMode effective = StorageAccessMode.OPEN;
			for (BlockPos resolved : com.example.barrier.ProtectedStorageManager.resolveContainerPositions(world, pos)) {
				StorageAccessMode mode = getAccessMode(resolved);
				if (mode == StorageAccessMode.LOCKED) {
					return StorageAccessMode.LOCKED;
				}
				if (mode == StorageAccessMode.TAKE_ONLY) {
					effective = StorageAccessMode.TAKE_ONLY;
				}
			}
			return effective;
		}
		return getAccessMode(pos);
	}

	public static synchronized boolean isLocked(BlockPos pos) {
		return pos != null && lockedPositions.contains(pos);
	}

	public static synchronized boolean isTakeOnly(BlockPos pos) {
		return pos != null && takeOnlyPositions.contains(pos) && !lockedPositions.contains(pos);
	}

	public static synchronized boolean isDrainEligible(net.minecraft.world.World world, BlockPos pos) {
		if (pos == null) return false;
		if (getAccessMode(world, pos) == StorageAccessMode.LOCKED) return false;
		if (world != null && world.getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4, false) != null) {
			if (world.getBlockState(pos).getBlock() instanceof net.minecraft.block.ComposterBlock) {
				return false;
			}
			net.minecraft.block.entity.BlockEntity be = world.getBlockEntity(pos);
			if (be == null
				|| (!com.example.entity.ai.logistics.MinionInventoryStorageHelper.isAllowedVanillaStorage(be)
					&& !com.example.entity.ai.logistics.ModStorageCompat.isModdedStorage(world, pos, be))) {
				return false;
			}
		}
		return true;
	}

	public static synchronized boolean isDrainEnabled(net.minecraft.world.World world, BlockPos pos) {
		if (!isDrainEligible(world, pos)) return false;
		if (world != null && world.getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4, false) != null) {
			for (BlockPos resolved : com.example.barrier.ProtectedStorageManager.resolveContainerPositions(world, pos)) {
				if (drainPositions.contains(resolved)) {
					return true;
				}
			}
			return false;
		}
		return drainPositions.contains(pos);
	}

	public static synchronized boolean toggleDrainOptimistic(net.minecraft.world.World world, List<BlockPos> positions) {
		if (positions == null || positions.isEmpty()) return false;
		for (BlockPos p : positions) {
			if (p != null && !isDrainEligible(world, p)) {
				for (BlockPos rm : positions) {
					if (rm != null) drainPositions.remove(rm);
				}
				return false;
			}
		}
		boolean current = false;
		for (BlockPos p : positions) {
			if (p != null && drainPositions.contains(p)) {
				current = true;
				break;
			}
		}
		boolean next = !current;
		for (BlockPos p : positions) {
			if (p == null) continue;
			if (next) {
				drainPositions.add(p.toImmutable());
			} else {
				drainPositions.remove(p);
			}
		}
		return next;
	}

	/** Counts unique Drain-enabled containers, collapsing loaded double-chest halves into 1. */
	public static synchronized int countUniqueDrainContainers(net.minecraft.world.World world) {
		return countUniqueBySet(world, drainPositions);
	}

	/** Counts unique fully-locked containers, collapsing loaded double-chest halves into 1. */
	public static synchronized int countUniqueLockedContainers(net.minecraft.world.World world) {
		return countUniqueBySet(world, lockedPositions);
	}

	/** Counts unique take-only containers, collapsing loaded double-chest halves into 1. */
	public static synchronized int countUniqueTakeOnlyContainers(net.minecraft.world.World world) {
		return countUniqueBySet(world, takeOnlyPositions);
	}

	/** Counts unique filtered containers, collapsing loaded double-chest halves into 1. */
	public static synchronized int countUniqueFilteredContainers(net.minecraft.world.World world) {
		return countUniqueBySet(world, itemFilters.keySet());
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
				if (p != null) {
					lockedPositions.add(p.toImmutable());
					drainPositions.remove(p);
				}
			}
		}
		return next;
	}

	/**
	 * Optimistically applies the active Barrier UI mode ({@code OFF}, {@code TAKE_ONLY}, or {@code LOCKED})
	 * to all resolved positions of a container. {@code OFF} sets {@code OPEN}; {@code TAKE_ONLY} and
	 * {@code LOCKED} toggle their mode with {@code OPEN}.
	 */
	public static synchronized StorageAccessMode applyBrushOptimistic(List<BlockPos> positions, ChestInteractMode brushMode) {
		if (positions == null || positions.isEmpty()) return StorageAccessMode.OPEN;
		if (brushMode == null) {
			return cycleOptimisticPositions(positions);
		}
		if (brushMode == ChestInteractMode.OFF) {
			for (BlockPos p : positions) {
				if (p != null) {
					lockedPositions.remove(p);
					takeOnlyPositions.remove(p);
				}
			}
			return StorageAccessMode.OPEN;
		}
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
		StorageAccessMode target = (brushMode == ChestInteractMode.TAKE_ONLY) ? StorageAccessMode.TAKE_ONLY : StorageAccessMode.LOCKED;
		StorageAccessMode next = (current == target) ? StorageAccessMode.OPEN : target;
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
				if (p != null) {
					lockedPositions.add(p.toImmutable());
					drainPositions.remove(p);
				}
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
		itemFilters.clear();
		drainPositions.clear();
		chestInteractMode = ChestInteractMode.OFF;
		organizingActive = false;
		organizeBlockedByConstruction = false;
	}
}
