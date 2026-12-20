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
	public static final long NEGATIVE_HARVEST_CACHE_TICKS = 60L;

	private static final Map<String, CachedStorageList> STORAGE_LIST_CACHE = new ConcurrentHashMap<>();
	private static final Map<String, CachedItemCounts> ITEM_COUNT_CACHE = new ConcurrentHashMap<>();
	private static final Map<Block, Boolean> PROCESSED_BLOCK_CACHE = new ConcurrentHashMap<>();
	private static final Map<String, Long> NEGATIVE_HARVEST_CACHE = new ConcurrentHashMap<>();

	private record CachedStorageList(long expiryTick, List<BlockPos> positions) {}
	private record CachedItemCounts(long expiryTick, Map<Item, Integer> counts) {}

	private MinionLogisticsPerfCache() {}

	public static void invalidateStorageCache() {
		STORAGE_LIST_CACHE.clear();
		ITEM_COUNT_CACHE.clear();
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
