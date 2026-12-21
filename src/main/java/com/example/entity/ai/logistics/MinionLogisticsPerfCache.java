package com.example.entity.ai.logistics;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/**
 * Lightweight TTL caches shared by storage and gathering helpers to prevent repeated
 * full-chunk scans and Registry path string allocations on the main server thread.
 */
public final class MinionLogisticsPerfCache {

	public static final long STORAGE_CACHE_TTL_TICKS = 50L;
	public static final long FURNACE_CACHE_TTL_TICKS = 50L;
	public static final long NEGATIVE_HARVEST_CACHE_TICKS = 60L;
	public static final long NEGATIVE_SCAVENGE_CACHE_TICKS = 40L;
	public static final int MAX_GLOBAL_TREES_PER_TICK = 1;
	public static final int MAX_GLOBAL_INSPECTIONS_PER_TICK = 8000;
	public static final long SESSION_TREE_COOLDOWN_TICKS = 30L;

	private static final Map<String, CachedStorageList> STORAGE_LIST_CACHE = new ConcurrentHashMap<>();
	private static final Map<String, CachedStorageList> FURNACE_LIST_CACHE = new ConcurrentHashMap<>();
	private static final Map<String, CachedItemCounts> ITEM_COUNT_CACHE = new ConcurrentHashMap<>();
	private static final Map<Block, Boolean> PROCESSED_BLOCK_CACHE = new ConcurrentHashMap<>();
	private static final Map<String, Long> NEGATIVE_HARVEST_CACHE = new ConcurrentHashMap<>();
	private static final Map<String, Long> NEGATIVE_SCAVENGE_CACHE = new ConcurrentHashMap<>();
	private static final Map<String, WorldTickBudget> WORLD_TICK_BUDGETS = new ConcurrentHashMap<>();
	private static final Map<String, Long> SESSION_TREE_COOLDOWNS = new ConcurrentHashMap<>();

	private record CachedStorageList(long expiryTick, List<BlockPos> positions) {}
	private record CachedItemCounts(long expiryTick, Map<Item, Integer> counts) {}
	private static final class WorldTickBudget {
		long tick;
		int treesUsed;
		int inspectionsUsed;
	}

	private MinionLogisticsPerfCache() {}

	public static void invalidateStorageCache() {
		STORAGE_LIST_CACHE.clear();
		FURNACE_LIST_CACHE.clear();
		ITEM_COUNT_CACHE.clear();
		NEGATIVE_SCAVENGE_CACHE.clear();
	}

	public static String furnaceCacheKey(ServerWorld world, BlockPos center, UUID ownerUuid) {
		return world.getRegistryKey().getValue()
			+ "|" + (center.getX() >> 4) + "," + (center.getY() >> 4) + "," + (center.getZ() >> 4)
			+ "|" + (ownerUuid != null ? ownerUuid : "none");
	}

	public static List<BlockPos> getFurnaceList(String key, long worldTime) {
		CachedStorageList entry = FURNACE_LIST_CACHE.get(key);
		if (entry == null) return null;
		if (worldTime >= entry.expiryTick()) {
			FURNACE_LIST_CACHE.remove(key, entry);
			return null;
		}
		return entry.positions();
	}

	public static void putFurnaceList(String key, long worldTime, List<BlockPos> positions) {
		if (FURNACE_LIST_CACHE.size() > 512) {
			FURNACE_LIST_CACHE.entrySet().removeIf(e -> worldTime >= e.getValue().expiryTick());
			if (FURNACE_LIST_CACHE.size() > 512) {
				FURNACE_LIST_CACHE.clear();
			}
		}
		FURNACE_LIST_CACHE.put(key, new CachedStorageList(worldTime + FURNACE_CACHE_TTL_TICKS, List.copyOf(positions)));
	}

	/** Invalidates only item-count & negative-scavenge caches (e.g. when a player closes a storage container). */
	public static void invalidateItemCounts() {
		ITEM_COUNT_CACHE.clear();
		NEGATIVE_SCAVENGE_CACHE.clear();
	}

	public static boolean isNegativeScavengeCached(ServerWorld world, BlockPos center, UUID ownerUuid, Item item) {
		if (world == null || center == null || item == null) return false;
		String key = scavengeNegKey(world, center, ownerUuid, item);
		Long until = NEGATIVE_SCAVENGE_CACHE.get(key);
		if (until == null) return false;
		if (world.getTime() < until) return true;
		NEGATIVE_SCAVENGE_CACHE.remove(key, until);
		return false;
	}

	public static void markNegativeScavengeCached(ServerWorld world, BlockPos center, UUID ownerUuid, Item item) {
		if (world == null || center == null || item == null) return;
		long now = world.getTime();
		if (NEGATIVE_SCAVENGE_CACHE.size() > 2048) {
			NEGATIVE_SCAVENGE_CACHE.entrySet().removeIf(entry -> now >= entry.getValue());
			if (NEGATIVE_SCAVENGE_CACHE.size() > 2048) NEGATIVE_SCAVENGE_CACHE.clear();
		}
		NEGATIVE_SCAVENGE_CACHE.put(scavengeNegKey(world, center, ownerUuid, item), now + NEGATIVE_SCAVENGE_CACHE_TICKS);
	}

	private static String scavengeNegKey(ServerWorld world, BlockPos center, UUID ownerUuid, Item item) {
		return world.getRegistryKey().getValue()
			+ "|" + (center.getX() >> 4) + "," + (center.getY() >> 4) + "," + (center.getZ() >> 4)
			+ "|" + (ownerUuid != null ? ownerUuid : "none")
			+ "|" + Registries.ITEM.getId(item);
	}

	public static void resetTickBudgets() {
		WORLD_TICK_BUDGETS.clear();
		SESSION_TREE_COOLDOWNS.clear();
	}

	private static WorldTickBudget getOrResetWorldBudget(String worldKey, long now) {
		return WORLD_TICK_BUDGETS.compute(worldKey, (k, existing) -> {
			if (existing == null || existing.tick != now) {
				WorldTickBudget fresh = new WorldTickBudget();
				fresh.tick = now;
				return fresh;
			}
			return existing;
		});
	}

	/**
	 * Read-only check whether a global per-world-tick agro-forestry slot and this session/owner's
	 * cooldown are currently available (does not consume the slot until a planting spot is found).
	 */
	public static boolean canAcquireAgroForestrySlot(ServerWorld world, UUID sessionId, UUID ownerUuid) {
		if (world == null) return false;
		long now = world.getTime();
		String worldKey = world.getRegistryKey().getValue().toString();
		String cooldownKey = worldKey + "|" + (sessionId != null ? sessionId : (ownerUuid != null ? ownerUuid : "global"));
		Long nextAllowed = SESSION_TREE_COOLDOWNS.get(cooldownKey);
		if (nextAllowed != null && now < nextAllowed) {
			return false;
		}
		WorldTickBudget budget = getOrResetWorldBudget(worldKey, now);
		synchronized (budget) {
			return budget.treesUsed < MAX_GLOBAL_TREES_PER_TICK;
		}
	}

	/**
	 * Attempts to reserve a global per-world-tick agro-forestry tree-growth slot AND enforce
	 * per-session/owner fairness so multiple players' squads never starve each other or freeze a tick.
	 */
	public static boolean tryAcquireAgroForestrySlot(ServerWorld world, UUID sessionId, UUID ownerUuid) {
		if (world == null) return false;
		long now = world.getTime();
		String worldKey = world.getRegistryKey().getValue().toString();
		String cooldownKey = worldKey + "|" + (sessionId != null ? sessionId : (ownerUuid != null ? ownerUuid : "global"));
		Long nextAllowed = SESSION_TREE_COOLDOWNS.get(cooldownKey);
		if (nextAllowed != null && now < nextAllowed) {
			return false;
		}
		WorldTickBudget budget = getOrResetWorldBudget(worldKey, now);
		synchronized (budget) {
			if (budget.treesUsed >= MAX_GLOBAL_TREES_PER_TICK) {
				return false;
			}
			budget.treesUsed++;
		}
		if (SESSION_TREE_COOLDOWNS.size() > 1024) {
			SESSION_TREE_COOLDOWNS.entrySet().removeIf(entry -> now >= entry.getValue());
			if (SESSION_TREE_COOLDOWNS.size() > 1024) {
				SESSION_TREE_COOLDOWNS.clear();
			}
		}
		SESSION_TREE_COOLDOWNS.put(cooldownKey, now + SESSION_TREE_COOLDOWN_TICKS);
		return true;
	}

	/**
	 * Returns how many autonomous gathering block inspections remain across ALL players/minions
	 * in {@code world} for the current server tick.
	 */
	public static int remainingGlobalInspections(ServerWorld world) {
		if (world == null) return 0;
		String worldKey = world.getRegistryKey().getValue().toString();
		WorldTickBudget budget = getOrResetWorldBudget(worldKey, world.getTime());
		synchronized (budget) {
			return Math.max(0, MAX_GLOBAL_INSPECTIONS_PER_TICK - budget.inspectionsUsed);
		}
	}

	/** Records {@code used} block inspections against {@code world}'s current-tick global budget. */
	public static void recordGlobalInspections(ServerWorld world, int used) {
		if (world == null || used <= 0) return;
		String worldKey = world.getRegistryKey().getValue().toString();
		WorldTickBudget budget = getOrResetWorldBudget(worldKey, world.getTime());
		synchronized (budget) {
			budget.inspectionsUsed += used;
		}
	}

	static boolean isNegativeKeyCached(ServerWorld world, BlockPos pos, String tag) {
		if (world == null || pos == null || tag == null) return false;
		String key = world.getRegistryKey().getValue() + "|" + (pos.getX() >> 4) + "," + (pos.getZ() >> 4) + "|" + tag;
		Long until = NEGATIVE_HARVEST_CACHE.get(key);
		if (until == null) return false;
		if (world.getTime() < until) return true;
		NEGATIVE_HARVEST_CACHE.remove(key, until);
		return false;
	}

	static void markNegativeKeyCached(ServerWorld world, BlockPos pos, String tag) {
		if (world == null || pos == null || tag == null) return;
		if (NEGATIVE_HARVEST_CACHE.size() > 2048) {
			NEGATIVE_HARVEST_CACHE.clear();
		}
		String key = world.getRegistryKey().getValue() + "|" + (pos.getX() >> 4) + "," + (pos.getZ() >> 4) + "|" + tag;
		NEGATIVE_HARVEST_CACHE.put(key, world.getTime() + NEGATIVE_HARVEST_CACHE_TICKS);
	}

	static List<BlockPos> getStorageList(String key, long now) {
		CachedStorageList cached = STORAGE_LIST_CACHE.get(key);
		return (cached != null && now < cached.expiryTick()) ? cached.positions() : null;
	}

	static void putStorageList(String key, long now, List<BlockPos> positions) {
		if (STORAGE_LIST_CACHE.size() > 256) {
			STORAGE_LIST_CACHE.clear();
		}
		STORAGE_LIST_CACHE.put(key, new CachedStorageList(now + STORAGE_CACHE_TTL_TICKS, Collections.unmodifiableList(positions)));
	}

	static Map<Item, Integer> getItemCounts(String key, long now) {
		CachedItemCounts cached = ITEM_COUNT_CACHE.get(key);
		return (cached != null && now < cached.expiryTick()) ? cached.counts() : null;
	}

	static void putItemCounts(String key, long now, Map<Item, Integer> counts) {
		if (ITEM_COUNT_CACHE.size() > 256) {
			ITEM_COUNT_CACHE.clear();
		}
		ITEM_COUNT_CACHE.put(key, new CachedItemCounts(now + STORAGE_CACHE_TTL_TICKS, counts));
	}

	static String storageListKey(ServerWorld world, BlockPos center, int radius, UUID ownerUuid) {
		return world.getRegistryKey().getValue()
			+ "|" + (center.getX() >> 4) + "," + (center.getZ() >> 4)
			+ "|" + radius
			+ "|" + (ownerUuid != null ? ownerUuid : "none");
	}

	static String itemCountKey(ServerWorld world, BlockPos center, int hRadius, int vRadius, UUID ownerUuid) {
		return world.getRegistryKey().getValue()
			+ "|" + (center.getX() >> 4) + "," + (center.getY() >> 4) + "," + (center.getZ() >> 4)
			+ "|" + hRadius + "," + vRadius
			+ "|" + (ownerUuid != null ? ownerUuid : "none");
	}

	static boolean isNegativeHarvestCached(ServerWorld world, BlockPos pos, Item item) {
		if (world == null || pos == null || item == null) return false;
		String key = world.getRegistryKey().getValue() + "|" + (pos.getX() >> 4) + "," + (pos.getZ() >> 4) + "|" + Registries.ITEM.getId(item);
		Long until = NEGATIVE_HARVEST_CACHE.get(key);
		if (until == null) return false;
		if (world.getTime() < until) return true;
		NEGATIVE_HARVEST_CACHE.remove(key, until);
		return false;
	}

	static void markNegativeHarvestCached(ServerWorld world, BlockPos pos, Item item) {
		if (world == null || pos == null || item == null) return;
		if (NEGATIVE_HARVEST_CACHE.size() > 2048) {
			NEGATIVE_HARVEST_CACHE.clear();
		}
		String key = world.getRegistryKey().getValue() + "|" + (pos.getX() >> 4) + "," + (pos.getZ() >> 4) + "|" + Registries.ITEM.getId(item);
		NEGATIVE_HARVEST_CACHE.put(key, world.getTime() + NEGATIVE_HARVEST_CACHE_TICKS);
	}

	static boolean isProcessedBlock(Block block, java.util.function.Predicate<String> pathMatcher) {
		if (block == null) return false;
		Boolean cached = PROCESSED_BLOCK_CACHE.get(block);
		if (cached != null) return cached;
		boolean processed = pathMatcher.test(Registries.BLOCK.getId(block).getPath());
		PROCESSED_BLOCK_CACHE.put(block, processed);
		return processed;
	}
}
