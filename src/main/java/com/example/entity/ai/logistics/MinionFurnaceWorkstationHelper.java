package com.example.entity.ai.logistics;

import com.example.barrier.BarrierManager;
import com.example.construction.ConstructionSession;
import com.example.entity.custom.MinionEntity;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.chunk.WorldChunk;

/**
 * Shared furnace workstation discovery, reuse, and safe fallback crafting helper.
 * <p>
 * Prevents builder minions from crafting duplicate furnaces on every smelt by:
 * <ol>
 *   <li>Scanning loaded chunks' {@link BlockEntity} maps across the village radius ({@code 128} X/Z, {@code 64} Y)
 *       with a short TTL cache in {@link MinionLogisticsPerfCache} (zero full-volume block iteration).</li>
 *   <li>Skipping furnaces inside foreign players' sealed Sovereign Barriers.</li>
 *   <li>Reusing existing furnaces in order: placed in world → own backpack → accessible nearby chest
 *       → nearby allied builder minion → last-resort crafting with non-reserved cobblestone.</li>
 * </ol>
 */
public final class MinionFurnaceWorkstationHelper {

	public static final int FURNACE_SEARCH_RADIUS = MinionHarvestingHelper.VILLAGE_CONTAINER_SEARCH_RADIUS;
	public static final int FURNACE_VERTICAL_RADIUS = MinionHarvestingHelper.VILLAGE_CONTAINER_VERTICAL_RADIUS;
	public static final int FURNACE_CRAFT_COBBLESTONE_COST = 8;

	private MinionFurnaceWorkstationHelper() {}

	public static boolean isFurnaceItem(Item item) {
		return item == Items.FURNACE || item == Items.BLAST_FURNACE || item == Items.SMOKER;
	}

	public static boolean isFurnaceItemId(String registryId) {
		return "minecraft:furnace".equals(registryId)
			|| "minecraft:blast_furnace".equals(registryId)
			|| "minecraft:smoker".equals(registryId);
	}

	public static boolean isWithinFurnaceSearchBounds(BlockPos center, BlockPos candidate) {
		if (center == null || candidate == null) return false;
		return Math.abs(candidate.getX() - center.getX()) <= FURNACE_SEARCH_RADIUS
			&& Math.abs(candidate.getZ() - center.getZ()) <= FURNACE_SEARCH_RADIUS
			&& Math.abs(candidate.getY() - center.getY()) <= FURNACE_VERTICAL_RADIUS;
	}

	public static boolean canCraftFallbackFurnace(int carriedCobble, int reservedCobble) {
		return (carriedCobble - Math.max(0, reservedCobble)) >= FURNACE_CRAFT_COBBLESTONE_COST;
	}

	public static boolean inventoryHasAnyFurnace(SimpleInventory inv) {
		if (inv == null) return false;
		return MinionInventoryStorageHelper.countItemInInventory(inv, Items.FURNACE) >= 1
			|| MinionInventoryStorageHelper.countItemInInventory(inv, Items.BLAST_FURNACE) >= 1
			|| MinionInventoryStorageHelper.countItemInInventory(inv, Items.SMOKER) >= 1;
	}

	/**
	 * Returns the nearest accessible {@link AbstractFurnaceBlockEntity} (furnace, blast furnace,
	 * smoker, or modded subclass) within {@code 128} X/Z and {@code 64} Y of {@code center},
	 * using cached chunk block-entity lookups and skipping foreign sealed barriers.
	 */
	public static BlockPos findNearbyFurnaceBlock(ServerWorld world, BlockPos center, UUID ownerUuid) {
		if (world == null || center == null) return null;
		String key = MinionLogisticsPerfCache.furnaceCacheKey(world, center, ownerUuid);
		List<BlockPos> cached = MinionLogisticsPerfCache.getFurnaceList(key, world.getTime());
		if (cached != null) {
			for (BlockPos pos : cached) {
				if (isValidAccessibleFurnace(world, pos, ownerUuid)) {
					return pos;
				}
			}
			// Cached list had entries that are no longer valid; fall through to refresh once.
			if (!cached.isEmpty()) {
				return refreshNearbyFurnaceList(world, center, ownerUuid, key);
			}
			return null;
		}
		return refreshNearbyFurnaceList(world, center, ownerUuid, key);
	}

	private static BlockPos refreshNearbyFurnaceList(ServerWorld world, BlockPos center, UUID ownerUuid, String key) {
		int minCX = (center.getX() - FURNACE_SEARCH_RADIUS) >> 4;
		int maxCX = (center.getX() + FURNACE_SEARCH_RADIUS) >> 4;
		int minCZ = (center.getZ() - FURNACE_SEARCH_RADIUS) >> 4;
		int maxCZ = (center.getZ() + FURNACE_SEARCH_RADIUS) >> 4;

		List<BlockPos> found = new ArrayList<>();
		for (int cx = minCX; cx <= maxCX; cx++) {
			for (int cz = minCZ; cz <= maxCZ; cz++) {
				if (!world.isChunkLoaded(cx, cz)) continue;
				WorldChunk chunk = world.getChunk(cx, cz);
				if (chunk == null) continue;
				for (BlockEntity be : chunk.getBlockEntities().values()) {
					if (!(be instanceof AbstractFurnaceBlockEntity)) continue;
					BlockPos pos = be.getPos();
					if (!isWithinFurnaceSearchBounds(center, pos)) continue;
					if (ownerUuid != null && BarrierManager.getInstance().isPositionProtectedByOtherOwner(world, pos, ownerUuid)) {
						continue;
					}
					found.add(pos.toImmutable());
				}
			}
		}

		if (found.size() > 1) {
			found.sort(Comparator.comparingDouble(p -> p.getSquaredDistance(center)));
		}
		MinionLogisticsPerfCache.putFurnaceList(key, world.getTime(), found);
		return found.isEmpty() ? null : found.get(0);
	}

	private static boolean isValidAccessibleFurnace(ServerWorld world, BlockPos pos, UUID ownerUuid) {
		if (world == null || pos == null) return false;
		if (!world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) return false;
		if (!(world.getBlockEntity(pos) instanceof AbstractFurnaceBlockEntity)) return false;
		if (ownerUuid != null && BarrierManager.getInstance().isPositionProtectedByOtherOwner(world, pos, ownerUuid)) {
			return false;
		}
		return true;
	}

	/**
	 * Finds a shared placed furnace near either the minion or the active construction session anchor.
	 */
	public static BlockPos findSharedFurnaceBlock(ServerWorld world, MinionEntity minion, ConstructionSession session) {
		if (world == null || minion == null) return null;
		UUID ownerUuid = minion.getOwnerUuid();
		if (ownerUuid == null && session != null) {
			ownerUuid = session.getOwnerUuid();
		}
		BlockPos nearMinion = findNearbyFurnaceBlock(world, minion.getBlockPos(), ownerUuid);
		if (nearMinion != null) {
			return nearMinion;
		}
		if (session != null && session.getAnchorPos() != null) {
			return findNearbyFurnaceBlock(world, session.getAnchorPos(), ownerUuid);
		}
		return null;
	}

	/**
	 * Ensures a furnace workstation is available for smelting without wasting cobblestone on duplicates.
	 * Priority: placed world furnace → own backpack → accessible nearby chest → allied builder minion → craft 1.
	 */
	static boolean ensureFurnaceWorkstation(MinionEntity minion, ServerWorld world, ConstructionSession session) {
		if (minion == null || world == null) return false;
		// 1. Placed furnace anywhere within 128 X/Z, 64 Y of minion or session anchor
		if (findSharedFurnaceBlock(world, minion, session) != null) {
			return true;
		}
		// 2. Minion's own backpack
		SimpleInventory inv = minion.getInventory();
		if (inventoryHasAnyFurnace(inv)) {
			return true;
		}
		// 3. Withdraw 1 existing furnace from accessible nearby storage (respects LOCKED and foreign barriers)
		if (pullFurnaceFromNearbyContainers(minion, world, session)) {
			return true;
		}
		// 4. Share a furnace already carried by a nearby allied minion belonging to the same owner
		if (hasNearbyAllyWithFurnace(minion, world, session)) {
			return true;
		}
		// 5. Last resort: craft 1 furnace from non-reserved cobblestone (never silently lose materials if backpack is full)
		int reservedCobble = countDirectBlueprintRequirement(session, Items.COBBLESTONE);
		if (!canCraftFallbackFurnace(MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLESTONE), reservedCobble)) {
			MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.COBBLESTONE, FURNACE_CRAFT_COBBLESTONE_COST, session);
		}
		if (canCraftFallbackFurnace(MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLESTONE), reservedCobble)) {
			if (MinionInventoryStorageHelper.isInventoryFull(inv)) {
				MinionInventoryStorageHelper.checkAndDepositExcessMaterials(minion, world, session, false);
			}
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.COBBLESTONE, FURNACE_CRAFT_COBBLESTONE_COST);
			MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(Items.FURNACE, 1));
			return true;
		}
		return false;
	}

	private static boolean pullFurnaceFromNearbyContainers(MinionEntity minion, ServerWorld world, ConstructionSession session) {
		UUID ownerUuid = minion.getOwnerUuid();
		if (ownerUuid == null && session != null) {
			ownerUuid = session.getOwnerUuid();
		}
		LinkedHashSet<BlockPos> storages = new LinkedHashSet<>(
			MinionInventoryStorageHelper.findNearbyStorageBlocks(world, minion.getBlockPos(), FURNACE_SEARCH_RADIUS, ownerUuid)
		);
		if (session != null && session.getAnchorPos() != null) {
			storages.addAll(
				MinionInventoryStorageHelper.findNearbyStorageBlocks(world, session.getAnchorPos(), FURNACE_SEARCH_RADIUS, ownerUuid)
			);
		}
		for (BlockPos pos : storages) {
			Inventory containerInv = MinionInventoryStorageHelper.getContainerInventory(world, pos);
			if (containerInv != null) {
				for (int i = 0; i < containerInv.size(); i++) {
					ItemStack stack = containerInv.getStack(i);
					if (!stack.isEmpty() && isFurnaceItem(stack.getItem())) {
						ItemStack taken = containerInv.removeStack(i, 1);
						containerInv.markDirty();
						if (MinionInventoryStorageHelper.isInventoryFull(minion.getInventory())) {
							MinionInventoryStorageHelper.checkAndDepositExcessMaterials(minion, world, session, false);
						}
						MinionInventoryStorageHelper.giveOrDropItem(minion, taken);
						world.playSound(null, pos, SoundEvents.BLOCK_CHEST_OPEN, SoundCategory.BLOCKS, 0.5F, 1.2F);
						return true;
					}
				}
			} else {
				BlockEntity be = world.getBlockEntity(pos);
				if (MinionInventoryStorageHelper.isAccessibleStorage(world, pos, be)
					&& ModStorageCompat.isModdedStorage(world, pos, be)) {
					for (Item candidate : new Item[] { Items.FURNACE, Items.BLAST_FURNACE, Items.SMOKER }) {
						ItemStack pulled = ModStorageCompat.extractItemFromStorage(world, pos, candidate, 1);
						if (!pulled.isEmpty()) {
							if (MinionInventoryStorageHelper.isInventoryFull(minion.getInventory())) {
								MinionInventoryStorageHelper.checkAndDepositExcessMaterials(minion, world, session, false);
							}
							MinionInventoryStorageHelper.giveOrDropItem(minion, pulled);
							world.playSound(null, pos, SoundEvents.BLOCK_CHEST_OPEN, SoundCategory.BLOCKS, 0.5F, 1.2F);
							return true;
						}
					}
				}
			}
		}
		return false;
	}

	private static boolean hasNearbyAllyWithFurnace(MinionEntity minion, ServerWorld world, ConstructionSession session) {
		UUID ownerUuid = minion.getOwnerUuid();
		if (ownerUuid == null && session != null) {
			ownerUuid = session.getOwnerUuid();
		}
		if (ownerUuid == null) return false;
		final UUID targetOwner = ownerUuid;
		BlockPos c = minion.getBlockPos();
		Box box = new Box(
			c.getX() - FURNACE_SEARCH_RADIUS, c.getY() - FURNACE_VERTICAL_RADIUS, c.getZ() - FURNACE_SEARCH_RADIUS,
			c.getX() + FURNACE_SEARCH_RADIUS, c.getY() + FURNACE_VERTICAL_RADIUS, c.getZ() + FURNACE_SEARCH_RADIUS
		);
		List<MinionEntity> allies = world.getEntitiesByClass(
			MinionEntity.class,
			box,
			other -> other != minion && other.isAlive() && other.isTamed() && targetOwner.equals(other.getOwnerUuid())
		);
		for (MinionEntity ally : allies) {
			if (inventoryHasAnyFurnace(ally.getInventory())) {
				return true;
			}
		}
		return false;
	}

	private static int countDirectBlueprintRequirement(ConstructionSession session, Item item) {
		if (session == null || item == null) return 0;
		return session.getRemainingDirectCountForItem(item);
	}
}
