package com.example.entity.ai.logistics;

import com.example.construction.ConstructionSession;
import com.example.entity.custom.MinionEntity;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.Fertilizable;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.AxeItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.PickaxeItem;
import net.minecraft.item.ShovelItem;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Handles natural world resource gathering: agro-forestry tree felling and sapling
 * replanting, terrain quarrying, water bucket scooping, flora foraging, and protection guards.
 */
public final class MinionWorldGatheringHelper {

	static final int HARVEST_SEARCH_RADIUS = 16;
	static final int TREE_HARVEST_SEARCH_RADIUS = 32;
	static final int BASE_BUFFER_RADIUS = 12;
	static final int MAX_HARVEST_INSPECTIONS = 3500;
	static final int MAX_WATER_INSPECTIONS = 4000;
	static final int MAX_PLANT_INSPECTIONS = 1500;
	public static final int DEFAULT_SAPLING_SPACING = 3;
	public static final int ORCHARD_SAPLING_SPACING = 4;

	private static boolean isProcessedBlock(Block block) {
		return MinionLogisticsPerfCache.isProcessedBlock(block, MinionWorldGatheringHelper::isProcessedBlockId);
	}

	private MinionWorldGatheringHelper() {}

	static boolean harvestWoodOrAgroForestry(
		MinionEntity minion,
		ServerWorld world,
		ConstructionSession session
	) {
		return harvestWoodOrAgroForestry(minion, world, session, null);
	}

	static boolean harvestWoodOrAgroForestry(
		MinionEntity minion,
		ServerWorld world,
		ConstructionSession session,
		Item targetLogItem
	) {
		BlockPos minionPos = minion.getBlockPos();
		Block targetLogBlock = (targetLogItem instanceof net.minecraft.item.BlockItem bi) ? bi.getBlock() : null;

		// 1. Scan for existing natural logs within 32 blocks (global per-world-tick + negative cache)
		Item logCacheKey = targetLogItem != null ? targetLogItem : Items.OAK_LOG;
		if (!MinionLogisticsPerfCache.isNegativeHarvestCached(world, minionPos, logCacheKey)) {
			int globalBudget = Math.min(MAX_HARVEST_INSPECTIONS, MinionLogisticsPerfCache.remainingGlobalInspections(world));
			if (globalBudget > 0) {
				int inspected = 0;
				boolean hitGlobalCap = false;
				for (BlockPos pos : BlockPos.iterateOutwards(minionPos, TREE_HARVEST_SEARCH_RADIUS, 10, TREE_HARVEST_SEARCH_RADIUS)) {
					if (++inspected > globalBudget) {
						hitGlobalCap = globalBudget < MAX_HARVEST_INSPECTIONS;
						break;
					}
					if (!world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) continue;
					BlockState state = world.getBlockState(pos);
					if (state.isIn(BlockTags.LOGS) && (targetLogBlock == null || state.isOf(targetLogBlock)) && isNaturalTreeLog(world, pos) && !hasAdjacentLava(world, pos) && !isProtectedBlock(world, pos, session, minion.getOwnerUuid())) {
						MinionLogisticsPerfCache.recordGlobalInspections(world, inspected);
						fellLog(minion, world, pos.toImmutable(), state, session, false);
						return true;
					}
				}
				MinionLogisticsPerfCache.recordGlobalInspections(world, inspected);
				if (!hitGlobalCap) MinionLogisticsPerfCache.markNegativeHarvestCached(world, minionPos, logCacheKey);
			}
		}

		// 2. Agro-Forestry: gated by global 1-tree/world/tick + 30-tick session fairness cooldown
		Item saplingItem = (targetLogBlock != null)
			? MinionTreeFellingHelper.getSaplingFromLog(targetLogBlock.getDefaultState())
			: findSaplingInInventory(minion.getInventory());
		UUID sessionId = session != null ? session.getId() : null;
		if (saplingItem != null && MinionLogisticsPerfCache.canAcquireAgroForestrySlot(world, sessionId, minion.getOwnerUuid())) {
			Block saplingBlock = Block.getBlockFromItem(saplingItem);
			BlockPos plantPos = (saplingBlock != null && saplingBlock != Blocks.AIR)
				? findPlantingPosition(world, minionPos, session, minion.getOwnerUuid())
				: null;
			if (plantPos != null && MinionLogisticsPerfCache.tryAcquireAgroForestrySlot(world, sessionId, minion.getOwnerUuid())) {
				world.setBlockState(plantPos, saplingBlock.getDefaultState(), Block.NOTIFY_ALL);
				MinionInventoryStorageHelper.consumeItemFromInventory(minion.getInventory(), saplingItem, 1);
				for (int attempt = 0; attempt < 3; attempt++) {
					BlockState cur = world.getBlockState(plantPos);
					if (cur.isIn(BlockTags.LOGS) || !(cur.getBlock() instanceof Fertilizable fertilizable)) break;
					fertilizable.grow(world, world.random, plantPos, cur);
					if (MinionInventoryStorageHelper.hasItemInInventory(minion, Items.BONE_MEAL)) {
						MinionInventoryStorageHelper.consumeItemFromInventory(minion.getInventory(), Items.BONE_MEAL, 1);
					}
				}
				world.playSound(null, plantPos, SoundEvents.ITEM_BONE_MEAL_USE, SoundCategory.BLOCKS, 0.85F, 1.0F);
				world.spawnParticles(ParticleTypes.HAPPY_VILLAGER, plantPos.getX() + 0.5D, plantPos.getY() + 0.5D, plantPos.getZ() + 0.5D, 4, 0.3D, 0.3D, 0.3D, 0.05D);
				BlockState resultState = world.getBlockState(plantPos);
				if (resultState.isIn(BlockTags.LOGS)) {
					Set<BlockPos> felledLogs = fellLog(minion, world, plantPos, resultState, session, true);
					MinionTreeFellingHelper.clearPlantedTreeLeaves(minion, world, felledLogs, session, true);
					MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(saplingItem, 1));
				} else {
					Item logItem = (targetLogItem != null) ? targetLogItem : MinionTreeFellingHelper.getLogFromSapling(saplingItem);
					MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(logItem, 4));
				}
				return true;
			}
		}

		return false;
	}

	private static Set<BlockPos> fellLog(
		MinionEntity minion,
		ServerWorld world,
		BlockPos pos,
		BlockState state,
		ConstructionSession session,
		boolean isSelfPlantedTree
	) {
		Set<BlockPos> felledLogs = new HashSet<>();
		if (minion == null || world == null || pos == null || state == null || !state.isIn(BlockTags.LOGS)) {
			return felledLogs;
		}
		Block originBlock = state.getBlock();
		UUID ownerUuid = minion.getOwnerUuid();

		// 1. Trace down contiguous logs to find the bottom-most base log of the trunk
		BlockPos base = MinionTreeFellingHelper.traceTreeBaseLog(world, pos, originBlock);
		BlockPos startPos = base;
		if (!isSelfPlantedTree && (isProtectedBlock(world, startPos, session, ownerUuid) || hasAdjacentLava(world, startPos))) {
			if (!pos.equals(base) && !isProtectedBlock(world, pos, session, ownerUuid) && !hasAdjacentLava(world, pos)) {
				startPos = pos.toImmutable();
			} else {
				return felledLogs;
			}
		}

		// 2. Bounded 26-neighbor 3D BFS flood-fill so 2x2 trunks, diagonal branches, and tall trees leave zero floating logs
		Deque<BlockPos> queue = new ArrayDeque<>();
		Set<BlockPos> visited = new HashSet<>();
		queue.add(startPos);
		visited.add(startPos);

		int logsCut = 0;
		Item treeSapling = null;
		while (!queue.isEmpty() && logsCut < MinionTreeFellingHelper.MAX_TREE_FELL_LOGS) {
			BlockPos current = queue.poll();
			if (current.getY() < world.getBottomY() || current.getY() >= world.getTopY()) continue;
			if (!world.isChunkLoaded(current.getX() >> 4, current.getZ() >> 4)) continue;
			if (!MinionTreeFellingHelper.isWithinTreeFellBounds(startPos, current)) continue;
			BlockState logState = world.getBlockState(current);
			if (!logState.isIn(BlockTags.LOGS) || !MinionTreeFellingHelper.isMatchingTreeLogBlock(originBlock, logState.getBlock())) continue;
			if (isSelfPlantedTree) {
				if (com.example.barrier.BarrierManager.getInstance().isPositionProtected(world, current, ownerUuid)
					|| !com.example.config.MinionWorldProtectionHelper.canModifyBlock(world, ownerUuid, current)
					|| com.example.construction.ConstructionManager.getInstance().isPositionInAnyConstructedStructure(current)
					|| hasAdjacentLava(world, current)) continue;
			} else if (isProtectedBlock(world, current, session, ownerUuid) || hasAdjacentLava(world, current)) continue;

			if (treeSapling == null) treeSapling = MinionTreeFellingHelper.getSaplingFromLog(logState);
			BlockEntity be = isSelfPlantedTree ? null : world.getBlockEntity(current);
			List<ItemStack> drops = Block.getDroppedStacks(logState, world, current, be, minion, minion.getMainHandStack());
			if (isSelfPlantedTree) {
				world.setBlockState(current, Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS);
			} else {
				world.breakBlock(current, false, minion);
			}
			felledLogs.add(current.toImmutable());

			if (drops.isEmpty()) {
				Item fallback = logState.getBlock().asItem();
				MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(fallback == Items.AIR ? Items.OAK_LOG : fallback, 1));
			} else {
				for (ItemStack drop : drops) {
					if (!drop.isEmpty()) MinionInventoryStorageHelper.giveOrDropItem(minion, drop);
				}
			}

			if (!isSelfPlantedTree || (logsCut & 3) == 0) {
				world.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, logState), current.getX() + 0.5D, current.getY() + 0.5D, current.getZ() + 0.5D, isSelfPlantedTree ? 3 : 8, 0.2D, 0.2D, 0.2D, 0.1D);
			}
			if (!isSelfPlantedTree || logsCut == 0) {
				world.playSound(null, current, logState.getSoundGroup().getBreakSound(), SoundCategory.BLOCKS, 0.8F, 1.0F);
			}
			logsCut++;
			MinionTreeFellingHelper.enqueueLogNeighbors(world, startPos, current, originBlock, queue, visited);
		}

		// Provide a replenishment sapling for sustainable agro-forestry if minion has none
		if (logsCut > 0 && treeSapling != null && MinionInventoryStorageHelper.countItemInInventory(minion.getInventory(), ItemTags.SAPLINGS) == 0) {
			MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(treeSapling, 1));
		}

		// Damage equipped axe if held (vanilla or modded)
		ItemStack mainhand = minion.getMainHandStack();
		if ((mainhand.getItem() instanceof AxeItem || com.example.entity.custom.ModEquipmentCompat.matchesToolClass(mainhand, AxeItem.class)) && logsCut > 0) {
			mainhand.damage(logsCut, minion, EquipmentSlot.MAINHAND);
		}
		return felledLogs;
	}

	static boolean quarryNaturalStone(
		MinionEntity minion,
		ServerWorld world,
		Item requiredItem,
		ConstructionSession session
	) {
		return quarryNaturalStone(minion, world, requiredItem, 1, session);
	}

	static boolean quarryNaturalStone(
		MinionEntity minion,
		ServerWorld world,
		Item requiredItem,
		int maxCount,
		ConstructionSession session
	) {
		if (!isNaturallyOccurringWorldResource(requiredItem)) {
			return false;
		}

		BlockPos minionPos = minion.getBlockPos();
		if (MinionLogisticsPerfCache.isNegativeHarvestCached(world, minionPos, requiredItem)) return false;
		int globalBudget = Math.min(MAX_HARVEST_INSPECTIONS, MinionLogisticsPerfCache.remainingGlobalInspections(world));
		if (globalBudget <= 0) return false;
		int harvested = 0;
		int inspected = 0;
		boolean hitGlobalCap = false;

		for (BlockPos pos : BlockPos.iterateOutwards(minionPos, HARVEST_SEARCH_RADIUS, 10, HARVEST_SEARCH_RADIUS)) {
			if (++inspected > globalBudget) {
				hitGlobalCap = globalBudget < MAX_HARVEST_INSPECTIONS;
				break;
			}
			if (!world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) {
				continue;
			}
			BlockState state = world.getBlockState(pos);
			if (isNaturalStoneOrEarth(state)
				&& matchesQuarryTarget(state, requiredItem)
				&& !hasAdjacentLava(world, pos)
				&& !isProtectedBlock(world, pos, session, minion.getOwnerUuid())) {
				{
					// Use loot-table-faithful drop computation (respects silk-touch pickaxes, fortune, etc.)
					BlockEntity be = world.getBlockEntity(pos);
					List<ItemStack> drops = Block.getDroppedStacks(state, world, pos, be, minion, minion.getMainHandStack());
					world.breakBlock(pos, false, minion);

					if (drops.isEmpty()) {
						// Fallback to legacy resolution for no-loot-table edge cases
						Item dropItem = resolveQuarryDrop(state, requiredItem);
						MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(dropItem, 1));
					} else {
						for (ItemStack drop : drops) {
							if (!drop.isEmpty()) {
								MinionInventoryStorageHelper.giveOrDropItem(minion, drop);
							}
						}
					}

					// Damage pickaxe/shovel if held (vanilla or modded)
					ItemStack mainhand = minion.getMainHandStack();
					if (mainhand.getItem() instanceof PickaxeItem || mainhand.getItem() instanceof ShovelItem
						|| com.example.entity.custom.ModEquipmentCompat.matchesToolClass(mainhand, PickaxeItem.class)
						|| com.example.entity.custom.ModEquipmentCompat.matchesToolClass(mainhand, ShovelItem.class)) {
						mainhand.damage(1, minion, EquipmentSlot.MAINHAND);
					}

					world.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, state), pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D, 8, 0.2D, 0.2D, 0.2D, 0.1D);
					world.playSound(null, pos, state.getSoundGroup().getBreakSound(), SoundCategory.BLOCKS, 1.0F, 1.0F);
					harvested++;
					if (harvested >= maxCount) {
						MinionLogisticsPerfCache.recordGlobalInspections(world, inspected);
						return true;
					}
				}
			}
		}

		MinionLogisticsPerfCache.recordGlobalInspections(world, inspected);
		if (harvested == 0 && !hitGlobalCap) MinionLogisticsPerfCache.markNegativeHarvestCached(world, minionPos, requiredItem);
		return harvested > 0;
	}

	/**
	 * Determines whether a candidate water block is part of an active construction session,
	 * blueprint volume, or architectural structure and therefore strictly protected from being scooped.
	 */
	public static boolean isProtectedWaterSource(ServerWorld world, BlockPos pos, ConstructionSession session) {
		if (world == null || pos == null) {
			return true;
		}

		// 1. Current active construction session volume & tasks protection
		if (session != null && session.containsBlockPos(pos)) {
			return true;
		}
		if (session != null && session.getWorldBoundingBox() != null && session.getWorldBoundingBox().contains(pos)) {
			return true;
		}

		// 2. Multi-session protection: Any active construction session on the server
		if (com.example.construction.ConstructionManager.getInstance().isPositionInAnyActiveSession(pos)) {
			return true;
		}

		// 2b. Player Barrier Zone / Sovereign Ward: Never scoop non-renewable water from protected base perimeters
		if (com.example.barrier.BarrierManager.getInstance().isPositionProtected(world, pos, session != null ? session.getOwnerUuid() : null)) {
			// Infinite/renewable water sources (>= 2 adjacent still water blocks) safely regenerate immediately
			if (!isInfiniteWaterSource(world, pos)) {
				return true;
			}
		}

		// 3. Structural contact protection: If adjacent to any active session task/volume or processed architectural block
		for (Direction dir : Direction.values()) {
			BlockPos neighborPos = pos.offset(dir);
			if (session != null && session.containsBlockPos(neighborPos)) {
				return true;
			}
			if (session != null && session.getWorldBoundingBox() != null && session.getWorldBoundingBox().contains(neighborPos)) {
				return true;
			}
			if (com.example.construction.ConstructionManager.getInstance().isPositionInAnyActiveSession(neighborPos)) {
				return true;
			}
			BlockState neighborState = world.getBlockState(neighborPos);
			if (isProcessedBlock(neighborState.getBlock())) {
				return true;
			}
		}

		return false;
	}

	public static boolean isInfiniteWaterSource(ServerWorld world, BlockPos pos) {
		if (world == null || pos == null) return false;
		if (!world.getBlockState(pos).isOf(Blocks.WATER) || !world.getFluidState(pos).isStill()) {
			return false;
		}
		int adjacentSources = 0;
		for (Direction dir : Direction.Type.HORIZONTAL) {
			BlockPos neighbor = pos.offset(dir);
			if (world.getBlockState(neighbor).isOf(Blocks.WATER) && world.getFluidState(neighbor).isStill()) {
				adjacentSources++;
			}
		}
		return adjacentSources >= 2;
	}

	public static boolean withdrawBucketFromNearbyContainers(MinionEntity minion, ServerWorld world, int radius) {
		if (minion == null || world == null) return false;
		BlockPos minionPos = minion.getBlockPos();
		UUID ownerUuid = minion.getOwnerUuid();
		if (MinionLogisticsPerfCache.isNegativeScavengeCached(world, minionPos, ownerUuid, Items.BUCKET)) return false;
		if (MinionInventoryStorageHelper.countItemsInNearbyContainersCached(world, minionPos, radius, 16, ownerUuid).getOrDefault(Items.BUCKET, 0) <= 0) {
			MinionLogisticsPerfCache.markNegativeScavengeCached(world, minionPos, ownerUuid, Items.BUCKET);
			return false;
		}
		for (BlockPos pos : MinionInventoryStorageHelper.findNearbyStorageBlocks(world, minionPos, radius, ownerUuid)) {
			if (Math.abs(pos.getY() - minionPos.getY()) > 16 || !world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) continue;
			Inventory container = MinionInventoryStorageHelper.getContainerInventory(world, pos);
			if (container != null) {
				for (int i = 0; i < container.size(); i++) {
					ItemStack stack = container.getStack(i);
					if (stack.isEmpty() || !stack.isOf(Items.BUCKET)) continue;
					container.removeStack(i, 1); container.markDirty();
					MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(Items.BUCKET, 1));
					world.playSound(null, pos, SoundEvents.BLOCK_CHEST_OPEN, SoundCategory.BLOCKS, 0.4F, 1.2F);
					world.spawnParticles(ParticleTypes.CLOUD, pos.getX() + 0.5D, pos.getY() + 0.8D, pos.getZ() + 0.5D, 4, 0.1D, 0.1D, 0.1D, 0.02D);
					return true;
				}
			} else if (MinionInventoryStorageHelper.isAccessibleStorage(world, pos, world.getBlockEntity(pos)) && ModStorageCompat.isModdedStorage(world, pos, world.getBlockEntity(pos))) {
				ItemStack bucket = ModStorageCompat.extractItemFromStorage(world, pos, Items.BUCKET, 1);
				if (!bucket.isEmpty()) {
					MinionInventoryStorageHelper.giveOrDropItem(minion, bucket);
					world.playSound(null, pos, SoundEvents.BLOCK_CHEST_OPEN, SoundCategory.BLOCKS, 0.4F, 1.2F);
					world.spawnParticles(ParticleTypes.CLOUD, pos.getX() + 0.5D, pos.getY() + 0.8D, pos.getZ() + 0.5D, 4, 0.1D, 0.1D, 0.1D, 0.02D);
					return true;
				}
			}
		}
		MinionLogisticsPerfCache.markNegativeScavengeCached(world, minionPos, ownerUuid, Items.BUCKET);
		return false;
	}

	public static boolean gatherWaterBucket(MinionEntity minion, ServerWorld world, ConstructionSession session) {
		if (minion == null || world == null) {
			return false;
		}
		// 1. If minion has no empty bucket, try to craft one from 3 iron ingots
		if (!MinionInventoryStorageHelper.hasItemInInventory(minion, Items.BUCKET)) {
			if (MinionInventoryStorageHelper.countItemInInventory(minion.getInventory(), Items.IRON_INGOT) >= 3) {
				MinionInventoryStorageHelper.consumeItemFromInventory(minion.getInventory(), Items.IRON_INGOT, 3);
				MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(Items.BUCKET, 1));
				world.playSound(null, minion.getBlockPos(), SoundEvents.ENTITY_VILLAGER_WORK_TOOLSMITH, SoundCategory.NEUTRAL, 1.0F, 1.0F);
			} else {
				// Search nearby village containers within 64 blocks for an empty bucket
				withdrawBucketFromNearbyContainers(minion, world, 64);
			}
		}

		if (MinionInventoryStorageHelper.hasItemInInventory(minion, Items.BUCKET)) {
			BlockPos minionPos = minion.getBlockPos();
			if (MinionLogisticsPerfCache.isNegativeHarvestCached(world, minionPos, Items.WATER_BUCKET)) return false;
			int globalBudget = Math.min(MAX_WATER_INSPECTIONS, MinionLogisticsPerfCache.remainingGlobalInspections(world));
			if (globalBudget <= 0) return false;
			int inspected = 0;
			boolean hitGlobalCap = false;
			for (BlockPos pos : BlockPos.iterateOutwards(minionPos, HARVEST_SEARCH_RADIUS, HARVEST_SEARCH_RADIUS, HARVEST_SEARCH_RADIUS)) {
				if (++inspected > globalBudget) { hitGlobalCap = globalBudget < MAX_WATER_INSPECTIONS; break; }
				if (!world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) continue;
				BlockState state = world.getBlockState(pos);
				if (state.isOf(Blocks.WATER) && world.getFluidState(pos).isStill() && !isProtectedWaterSource(world, pos, session)) {
					MinionLogisticsPerfCache.recordGlobalInspections(world, inspected);
					return scoopStillWaterBlock(minion, world, pos);
				}
			}
			if (inspected < globalBudget) {
				for (BlockPos pos : BlockPos.iterateOutwards(minionPos, 64, 32, 64)) {
					if (++inspected > globalBudget) { hitGlobalCap = globalBudget < MAX_WATER_INSPECTIONS; break; }
					if (!world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) continue;
					BlockState state = world.getBlockState(pos);
					if (state.isOf(Blocks.WATER) && world.getFluidState(pos).isStill()) {
						if (!isProtectedWaterSource(world, pos, session)) {
							MinionLogisticsPerfCache.recordGlobalInspections(world, inspected);
							return scoopStillWaterBlock(minion, world, pos);
						}
					} else if (state.isOf(Blocks.WATER_CAULDRON) && state.get(net.minecraft.block.LeveledCauldronBlock.LEVEL) >= 3 && !isProtectedWaterSource(world, pos, session)) {
						MinionLogisticsPerfCache.recordGlobalInspections(world, inspected);
						MinionInventoryStorageHelper.consumeItemFromInventory(minion.getInventory(), Items.BUCKET, 1);
						MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(Items.WATER_BUCKET, 1));
						world.setBlockState(pos, Blocks.CAULDRON.getDefaultState(), Block.NOTIFY_ALL);
						world.playSound(null, pos, SoundEvents.ITEM_BUCKET_FILL, SoundCategory.BLOCKS, 1.0F, 1.0F);
						world.spawnParticles(ParticleTypes.SPLASH, pos.getX() + 0.5D, pos.getY() + 0.8D, pos.getZ() + 0.5D, 8, 0.2D, 0.2D, 0.2D, 0.1D);
						return true;
					}
				}
			}
			MinionLogisticsPerfCache.recordGlobalInspections(world, inspected);
			if (!hitGlobalCap) MinionLogisticsPerfCache.markNegativeHarvestCached(world, minionPos, Items.WATER_BUCKET);
		}
		return false;
	}

	private static boolean scoopStillWaterBlock(MinionEntity minion, ServerWorld world, BlockPos pos) {
		MinionInventoryStorageHelper.consumeItemFromInventory(minion.getInventory(), Items.BUCKET, 1);
		MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(Items.WATER_BUCKET, 1));
		if (!isInfiniteWaterSource(world, pos)) {
			world.setBlockState(pos, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
		}
		world.playSound(null, pos, SoundEvents.ITEM_BUCKET_FILL, SoundCategory.BLOCKS, 1.0F, 1.0F);
		world.spawnParticles(ParticleTypes.SPLASH, pos.getX() + 0.5D, pos.getY() + 0.8D, pos.getZ() + 0.5D, 8, 0.2D, 0.2D, 0.2D, 0.1D);
		return true;
	}

	public static boolean gatherWaterBucket(MinionEntity minion, ServerWorld world) {
		return gatherWaterBucket(minion, world, null);
	}

	private static boolean matchesQuarryTarget(BlockState state, Item requiredItem) {
		if (requiredItem == null) return isNaturalStoneOrEarth(state);

		if (requiredItem == Items.SAND || requiredItem == Items.SANDSTONE || requiredItem == Items.CUT_SANDSTONE
			|| requiredItem == Items.CHISELED_SANDSTONE || requiredItem == Items.GLASS || requiredItem == Items.GLASS_PANE) {
			return state.isOf(Blocks.SAND) || state.isOf(Blocks.RED_SAND) || state.isOf(Blocks.SANDSTONE) || state.isOf(Blocks.RED_SANDSTONE);
		}
		if (requiredItem == Items.RED_SAND || requiredItem == Items.RED_SANDSTONE) {
			return state.isOf(Blocks.RED_SAND) || state.isOf(Blocks.RED_SANDSTONE);
		}
		if (requiredItem == Items.GRAVEL || requiredItem == Items.FLINT) {
			return state.isOf(Blocks.GRAVEL);
		}
		if (requiredItem == Items.CLAY || requiredItem == Items.CLAY_BALL || requiredItem == Items.BRICK || requiredItem == Items.BRICKS
			|| requiredItem == Items.TERRACOTTA) {
			return state.isOf(Blocks.CLAY);
		}
		if (requiredItem == Items.DIRT) {
			return state.isOf(Blocks.DIRT);
		}
		if (requiredItem == Items.NETHERRACK || requiredItem == Items.NETHER_BRICK || requiredItem == Items.NETHER_BRICKS) {
			return state.isOf(Blocks.NETHERRACK);
		}
		if (requiredItem == Items.BASALT || requiredItem == Items.SMOOTH_BASALT || requiredItem == Items.POLISHED_BASALT) {
			return state.isOf(Blocks.BASALT);
		}
		if (requiredItem == Items.COAL) {
			return state.isOf(Blocks.COAL_ORE) || state.isOf(Blocks.DEEPSLATE_COAL_ORE);
		}
		if (requiredItem == Items.RAW_IRON || requiredItem == Items.IRON_INGOT || requiredItem == Items.IRON_BARS || requiredItem == Items.CHAIN || requiredItem == Items.IRON_BLOCK) {
			return state.isOf(Blocks.IRON_ORE) || state.isOf(Blocks.DEEPSLATE_IRON_ORE);
		}
		if (requiredItem == Items.RAW_COPPER || requiredItem == Items.COPPER_INGOT || requiredItem == Items.COPPER_BLOCK || requiredItem == Items.CUT_COPPER
			|| requiredItem == Items.CUT_COPPER_STAIRS || requiredItem == Items.CUT_COPPER_SLAB) {
			return state.isOf(Blocks.COPPER_ORE) || state.isOf(Blocks.DEEPSLATE_COPPER_ORE);
		}
		if (requiredItem == Items.RAW_GOLD || requiredItem == Items.GOLD_INGOT || requiredItem == Items.GOLD_BLOCK) {
			return state.isOf(Blocks.GOLD_ORE) || state.isOf(Blocks.DEEPSLATE_GOLD_ORE);
		}
		if (requiredItem == Items.QUARTZ || requiredItem == Items.QUARTZ_BLOCK) {
			return state.isOf(Blocks.NETHER_QUARTZ_ORE);
		}
		if (requiredItem == Items.DEEPSLATE || requiredItem == Items.COBBLED_DEEPSLATE) {
			return state.isOf(Blocks.DEEPSLATE);
		}
		if (requiredItem == Items.ANDESITE || requiredItem == Items.POLISHED_ANDESITE) {
			return state.isOf(Blocks.ANDESITE);
		}
		if (requiredItem == Items.DIORITE || requiredItem == Items.POLISHED_DIORITE) {
			return state.isOf(Blocks.DIORITE);
		}
		if (requiredItem == Items.GRANITE || requiredItem == Items.POLISHED_GRANITE) {
			return state.isOf(Blocks.GRANITE);
		}

		if (requiredItem == Items.COBBLESTONE || requiredItem == Items.STONE) {
			return state.isOf(Blocks.STONE);
		}
		return false;
	}

	private static boolean isNaturalStoneOrEarth(BlockState state) {
		return state.isOf(Blocks.STONE)
			|| state.isOf(Blocks.DEEPSLATE)
			|| state.isOf(Blocks.ANDESITE)
			|| state.isOf(Blocks.DIORITE)
			|| state.isOf(Blocks.GRANITE)
			|| state.isOf(Blocks.TUFF)
			|| state.isOf(Blocks.DIRT)
			|| state.isOf(Blocks.SAND)
			|| state.isOf(Blocks.RED_SAND)
			|| state.isOf(Blocks.GRAVEL)
			|| state.isOf(Blocks.CLAY)
			|| state.isOf(Blocks.NETHERRACK)
			|| state.isOf(Blocks.BASALT);
	}

	private static Item resolveQuarryDrop(BlockState state, Item requiredItem) {
		if (state.isOf(Blocks.STONE)) {
			return requiredItem == Items.STONE ? Items.STONE : Items.COBBLESTONE;
		}
		if (state.isOf(Blocks.DEEPSLATE)) {
			return requiredItem == Items.DEEPSLATE ? Items.DEEPSLATE : Items.COBBLED_DEEPSLATE;
		}
		if (state.isOf(Blocks.CLAY)) {
			return Items.CLAY_BALL;
		}
		if (state.isOf(Blocks.COAL_ORE) || state.isOf(Blocks.DEEPSLATE_COAL_ORE)) {
			return Items.COAL;
		}
		if (state.isOf(Blocks.IRON_ORE) || state.isOf(Blocks.DEEPSLATE_IRON_ORE)) {
			return Items.RAW_IRON;
		}
		if (state.isOf(Blocks.COPPER_ORE) || state.isOf(Blocks.DEEPSLATE_COPPER_ORE)) {
			return Items.RAW_COPPER;
		}
		if (state.isOf(Blocks.GOLD_ORE) || state.isOf(Blocks.DEEPSLATE_GOLD_ORE)) {
			return Items.RAW_GOLD;
		}
		if (state.isOf(Blocks.NETHER_QUARTZ_ORE)) {
			return Items.QUARTZ;
		}
		return state.getBlock().asItem();
	}

	/**
	 * Validates whether a log block belongs to an actual living tree in the natural world.
	 * Strictly rejects logs that belong to player builds, structures, walls, or blueprints.
	 *
	 * A natural tree log must:
	 * 1. Be rooted in natural soil (dirt, grass, moss, mud) at the base of its contiguous trunk column.
	 * 2. Have leaf blocks (BlockTags.LEAVES) near or above the trunk.
	 * 3. Not be attached to any processed architectural building blocks (planks, bricks, stairs, slabs, glass, etc.).
	 * 4. Not be part of any active construction session tasks or bounding box.
	 */
	public static boolean isNaturalTreeLog(ServerWorld world, BlockPos pos) {
		if (world == null || pos == null) return false;
		BlockState state = world.getBlockState(pos);
		if (!state.isIn(BlockTags.LOGS)) return false;

		// 1. Never harvest logs inside any active or completed construction session tasks or bounding boxes
		if (com.example.construction.ConstructionManager.getInstance().isPositionInAnyConstructedStructure(pos)) {
			return false;
		}

		// 1b. Proximity check: If any block within 6 blocks is part of a build, this is a wooden pillar or building, NOT a wild tree
		for (int dx = -6; dx <= 6; dx++) {
			for (int dy = -4; dy <= 4; dy++) {
				for (int dz = -6; dz <= 6; dz++) {
					BlockPos near = pos.add(dx, dy, dz);
					BlockState nearState = world.getBlockState(near);
					if (nearState.isOf(Blocks.COBBLESTONE)
						|| nearState.isOf(Blocks.COBBLED_DEEPSLATE)
						|| isProcessedBlockId(Registries.BLOCK.getId(nearState.getBlock()).getPath())) {
						return false;
					}
				}
			}
		}

		// 2. A natural tree trunk must be rooted in natural earth (dirt, grass, moss, mud, mangrove roots, nylium, netherrack)
		// Trace downwards through contiguous logs to find the base of the trunk
		BlockPos current = pos;
		int downSteps = 0;
		while (current.getY() > world.getBottomY() && downSteps < 32) {
			BlockPos below = current.down();
			BlockState belowState = world.getBlockState(below);
			if (belowState.isIn(BlockTags.LOGS)) {
				current = below;
				downSteps++;
			} else {
				// Found the base under the bottom-most log.
				// If the base is NOT natural soil (e.g. resting on planks, stone, bricks, slabs, or air),
				// this is a building, floor, wall, or pillar, NOT a tree!
				boolean isSoil = belowState.isIn(BlockTags.DIRT)
					|| belowState.isOf(Blocks.MOSS_BLOCK)
					|| belowState.isOf(Blocks.MUD)
					|| belowState.isOf(Blocks.MANGROVE_ROOTS)
					|| belowState.isOf(Blocks.MUDDY_MANGROVE_ROOTS)
					|| belowState.isIn(BlockTags.NYLIUM)
					|| belowState.isOf(Blocks.NETHERRACK)
					|| (belowState.isAir() && world.getBlockState(below.down()).isIn(BlockTags.DIRT));
				if (!isSoil) {
					return false;
				}
				break;
			}
		}

		// 3. A natural tree must have canopy foliage (leaves, wart blocks, shroomlight) near/above its trunk
		// Search from the current log pos upwards (up to 16 blocks) and within 3 blocks horizontally
		boolean hasLeaves = false;
		int searchYMax = Math.min(pos.getY() + 16, world.getTopY());
		for (int dy = -1; dy <= 16 && (pos.getY() + dy) <= searchYMax; dy++) {
			for (int dx = -3; dx <= 3; dx++) {
				for (int dz = -3; dz <= 3; dz++) {
					BlockPos leafCheck = pos.add(dx, dy, dz);
					BlockState leafState = world.getBlockState(leafCheck);
					if (leafState.isIn(BlockTags.LEAVES) || leafState.isIn(BlockTags.WART_BLOCKS) || leafState.isOf(Blocks.SHROOMLIGHT)) {
						hasLeaves = true;
						break;
					}
				}
				if (hasLeaves) break;
			}
			if (hasLeaves) break;
		}

		if (!hasLeaves) {
			return false; // No leaves anywhere near the column -> It's part of a build, NOT a tree!
		}

		// 4. Ensure no processed building materials are directly attached to this log
		// If the log is connected to planks, bricks, glass, stairs, slabs, or fences, it is part of a build!
		for (Direction dir : Direction.values()) {
			BlockState neighbor = world.getBlockState(pos.offset(dir));
			String neighborId = Registries.BLOCK.getId(neighbor.getBlock()).getPath();
			if (isProcessedBlockId(neighborId)) {
				return false; // Attached to a building block -> It's part of a structure!
			}
		}

		return true;
	}

	/**
	 * Comprehensive build protection rules:
	 * 1. Never break blocks inside the active blueprint or any other active session of the owner.
	 * 2. Never break human-crafted or processed architectural blocks (planks, bricks, slabs, glass, etc.).
	 * 3. Never break blocks directly attached to any processed architectural building blocks (walls, foundations).
	 * 4. Never break blocks within 12 blocks of beds, chests, or respawn anchors.
	 * 5. Never break indestructible blocks (bedrock, barriers).
	 */
	public static boolean isProtectedBlock(
		ServerWorld world,
		BlockPos pos,
		ConstructionSession session,
		UUID ownerUuid
	) {
		if (pos == null) return false;

		// Sovereign Ward / Barrier Zone: Strictly protect blocks inside player perimeters from accidental harvesting
		if (com.example.barrier.BarrierManager.getInstance().isPositionProtected(world, pos, ownerUuid)) {
			return true;
		}

		if (world == null || !world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) return false;
		if (!com.example.config.MinionWorldProtectionHelper.canModifyBlock(world, ownerUuid, pos)) return true;
		BlockState state = world.getBlockState(pos);
		if (state.isOf(Blocks.BEDROCK) || state.isOf(Blocks.BARRIER) || state.getHardness(world, pos) < 0.0F) return true;
		if (session != null && session.containsBlockPos(pos)) return true;

		// Single bounding-box proximity check against ALL active/historical constructed structures
		net.minecraft.util.math.BlockBox proxBox = new net.minecraft.util.math.BlockBox(pos.getX() - 6, pos.getY() - 4, pos.getZ() - 6, pos.getX() + 6, pos.getY() + 4, pos.getZ() + 6);
		if (com.example.construction.ConstructionManager.getInstance().intersectsAnyConstructedStructure(proxBox)) return true;

		// Cobblestone, cobbled deepslate, or processed/crafted blocks are NEVER harvestable as natural blocks
		if (state.isOf(Blocks.COBBLESTONE) || state.isOf(Blocks.COBBLED_DEEPSLATE) || isProcessedBlock(state.getBlock())) {
			return true;
		}

		// Structure contact protection: If directly touching any processed architectural building blocks
		// Structure proximity protection: processed building blocks / cobblestone within 6x4x6
		BlockPos.Mutable mut = new BlockPos.Mutable();
		for (int dy = -4; dy <= 4; dy++) {
			int ny = pos.getY() + dy;
			for (int dx = -6; dx <= 6; dx++) {
				int nx = pos.getX() + dx;
				for (int dz = -6; dz <= 6; dz++) {
					int nz = pos.getZ() + dz;
					if (!world.isChunkLoaded(nx >> 4, nz >> 4)) continue;
					mut.set(nx, ny, nz);
					Block nb = world.getBlockState(mut).getBlock();
					if (nb == Blocks.COBBLESTONE || nb == Blocks.COBBLED_DEEPSLATE || isProcessedBlock(nb) || nb == Blocks.RESPAWN_ANCHOR) return true;
				}
			}
		}

		// Within 12-block buffer of player beds, chests, or barrels via fast chunk BlockEntity scan
		int minCX = (pos.getX() - BASE_BUFFER_RADIUS) >> 4, maxCX = (pos.getX() + BASE_BUFFER_RADIUS) >> 4;
		int minCZ = (pos.getZ() - BASE_BUFFER_RADIUS) >> 4, maxCZ = (pos.getZ() + BASE_BUFFER_RADIUS) >> 4;
		for (int cx = minCX; cx <= maxCX; cx++) {
			for (int cz = minCZ; cz <= maxCZ; cz++) {
				if (!world.isChunkLoaded(cx, cz)) continue;
				net.minecraft.world.chunk.WorldChunk chunk = world.getChunk(cx, cz);
				if (chunk == null) continue;
				for (BlockEntity be : chunk.getBlockEntities().values()) {
					if (be instanceof net.minecraft.block.entity.BedBlockEntity || be instanceof net.minecraft.block.entity.ChestBlockEntity
						|| be instanceof net.minecraft.block.entity.TrappedChestBlockEntity || be instanceof net.minecraft.block.entity.BarrelBlockEntity) {
						BlockPos bp = be.getPos();
						if (Math.abs(bp.getX() - pos.getX()) <= BASE_BUFFER_RADIUS && Math.abs(bp.getY() - pos.getY()) <= 4 && Math.abs(bp.getZ() - pos.getZ()) <= BASE_BUFFER_RADIUS) {
							return true;
						}
					}
				}
			}
		}

		// Natural Terrain Solidity: Exposed structural stone/earth walls have open air on >= 2 sides,
		// whereas standing trees, air sapling planting spots, and wild flora naturally sit in open air.
		if (!state.isAir() && !state.isIn(BlockTags.LOGS) && isNaturalStoneOrEarth(state)) {
			int airSides = 0;
			for (Direction dir : Direction.Type.HORIZONTAL) {
				if (world.getBlockState(pos.offset(dir)).isAir()) {
					airSides++;
				}
			}
			if (airSides >= 2) {
				return true;
			}
		}

		return false;
	}

	private static boolean isProcessedBlockId(String path) {
		return path.contains("planks") || path.contains("brick") || path.contains("slab") || path.contains("stair") || path.contains("glass") || path.contains("terracotta")
			|| path.contains("concrete") || path.contains("wool") || path.contains("carpet") || path.contains("door") || path.contains("trapdoor") || path.contains("fence")
			|| path.contains("wall") || path.contains("gate") || path.contains("lantern") || path.contains("torch") || path.contains("chest") || path.contains("barrel")
			|| path.contains("shulker") || path.contains("furnace") || path.contains("crafting_table") || path.contains("stonecutter") || path.contains("bars") || path.contains("chain")
			|| path.contains("pressure_plate") || path.contains("button") || path.contains("lever") || path.contains("sign") || path.contains("banner") || path.contains("quartz")
			|| path.contains("prismarine") || path.contains("purpur") || path.contains("copper") || path.contains("cut_") || path.contains("smooth_") || path.contains("polished_")
			|| path.contains("chiseled_") || path.contains("pillar") || path.contains("tile");
	}

	/**
	 * Hazard avoidance: skips any block whose 6 immediate orthogonal neighbors include lava.
	 */
	public static boolean hasAdjacentLava(ServerWorld world, BlockPos pos) {
		for (Direction dir : Direction.values()) {
			BlockPos neighbor = pos.offset(dir);
			BlockState state = world.getBlockState(neighbor);
			if (state.isOf(Blocks.LAVA) || state.isOf(Blocks.LAVA_CAULDRON) || world.getFluidState(neighbor).isIn(FluidTags.LAVA)) {
				return true;
			}
		}
		return false;
	}

	public static boolean isLogOrStem(Item item) {
		if (item == null) return false;
		ItemStack stack = item.getDefaultStack();
		return stack.isIn(ItemTags.LOGS)
			|| item == Items.CRIMSON_STEM || item == Items.STRIPPED_CRIMSON_STEM
			|| item == Items.WARPED_STEM || item == Items.STRIPPED_WARPED_STEM
			|| item == Items.BAMBOO_BLOCK || item == Items.STRIPPED_BAMBOO_BLOCK;
	}

	public static Item resolvePlanksForLog(Item logItem) {
		if (logItem == null) return Items.OAK_PLANKS;
		String path = Registries.ITEM.getId(logItem).getPath();
		if (path.contains("spruce")) return Items.SPRUCE_PLANKS;
		if (path.contains("birch")) return Items.BIRCH_PLANKS;
		if (path.contains("jungle")) return Items.JUNGLE_PLANKS;
		if (path.contains("acacia")) return Items.ACACIA_PLANKS;
		if (path.contains("dark_oak")) return Items.DARK_OAK_PLANKS;
		if (path.contains("mangrove")) return Items.MANGROVE_PLANKS;
		if (path.contains("cherry")) return Items.CHERRY_PLANKS;
		if (path.contains("bamboo")) return Items.BAMBOO_PLANKS;
		if (path.contains("crimson")) return Items.CRIMSON_PLANKS;
		if (path.contains("warped")) return Items.WARPED_PLANKS;
		return Items.OAK_PLANKS;
	}

	public static Item resolveLogForWoodenItem(Item targetItem) {
		if (targetItem == null) return Items.OAK_LOG;
		String path = Registries.ITEM.getId(targetItem).getPath();
		if (path.contains("spruce")) return Items.SPRUCE_LOG;
		if (path.contains("birch")) return Items.BIRCH_LOG;
		if (path.contains("jungle")) return Items.JUNGLE_LOG;
		if (path.contains("acacia")) return Items.ACACIA_LOG;
		if (path.contains("dark_oak")) return Items.DARK_OAK_LOG;
		if (path.contains("mangrove")) return Items.MANGROVE_LOG;
		if (path.contains("cherry")) return Items.CHERRY_LOG;
		if (path.contains("bamboo")) return Items.BAMBOO_BLOCK;
		if (path.contains("crimson")) return Items.CRIMSON_STEM;
		if (path.contains("warped")) return Items.WARPED_STEM;
		return Items.OAK_LOG;
	}

	public static void convertLogsToPlanks(MinionEntity minion, Item requiredPlanks) {
		if (minion == null) return;
		SimpleInventory inv = minion.getInventory();
		for (int i = 0; i < inv.size(); i++) {
			ItemStack stack = inv.getStack(i);
			if (!stack.isEmpty() && isLogOrStem(stack.getItem()) && stack.getCount() > 0) {
				Item logItem = stack.getItem();
				Item outputPlanks = (requiredPlanks != null && isPlanksItem(requiredPlanks))
					? requiredPlanks
					: resolvePlanksForLog(logItem);
				stack.decrement(1);
				if (stack.isEmpty()) {
					inv.setStack(i, ItemStack.EMPTY);
				}
				int yield = (logItem == Items.BAMBOO_BLOCK || logItem == Items.STRIPPED_BAMBOO_BLOCK) ? 2 : 4;
				inv.addStack(new ItemStack(outputPlanks, yield));
				inv.markDirty();
				return;
			}
		}
	}

	public static boolean hasNearbySaplingOrTrunk(ServerWorld world, BlockPos pos, int horizontalRadius) {
		if (world == null || pos == null || horizontalRadius <= 0) return false;
		BlockPos.Mutable mut = new BlockPos.Mutable();
		for (int dx = -horizontalRadius; dx <= horizontalRadius; dx++) {
			for (int dz = -horizontalRadius; dz <= horizontalRadius; dz++) {
				int nx = pos.getX() + dx, nz = pos.getZ() + dz;
				if (!world.isChunkLoaded(nx >> 4, nz >> 4)) continue;
				for (int dy = -1; dy <= 4; dy++) {
					if (dx == 0 && dy == 0 && dz == 0) continue;
					mut.set(nx, pos.getY() + dy, nz);
					BlockState state = world.getBlockState(mut);
					if (state.isIn(BlockTags.SAPLINGS) || state.isIn(BlockTags.LOGS)) return true;
				}
			}
		}
		return false;
	}

	public static BlockPos findPlantingPosition(ServerWorld world, BlockPos center, ConstructionSession session, UUID ownerUuid) {
		if (MinionLogisticsPerfCache.isNegativeKeyCached(world, center, "plant_spot")) return null;
		BlockPos pos = findPlantingPositionWithSpacing(world, center, session, ownerUuid, ORCHARD_SAPLING_SPACING);
		if (pos == null) pos = findPlantingPositionWithSpacing(world, center, session, ownerUuid, DEFAULT_SAPLING_SPACING);
		if (pos == null && MinionLogisticsPerfCache.remainingGlobalInspections(world) > 0) {
			MinionLogisticsPerfCache.markNegativeKeyCached(world, center, "plant_spot");
		}
		return pos;
	}

	private static BlockPos findPlantingPositionWithSpacing(ServerWorld world, BlockPos center, ConstructionSession session, UUID ownerUuid, int spacingRadius) {
		int budget = Math.min(MAX_PLANT_INSPECTIONS, MinionLogisticsPerfCache.remainingGlobalInspections(world));
		if (budget <= 0) return null;
		int inspected = 0;
		for (BlockPos pos : BlockPos.iterateOutwards(center, TREE_HARVEST_SEARCH_RADIUS, 6, TREE_HARVEST_SEARCH_RADIUS)) {
			if (++inspected > budget) break;
			if (!world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) continue;
			BlockState below = world.getBlockState(pos.down());
			if ((below.isIn(BlockTags.DIRT) || below.isOf(Blocks.MOSS_BLOCK) || below.isOf(Blocks.FARMLAND) || below.isOf(Blocks.MUD))
				&& world.getBlockState(pos).isAir() && world.getFluidState(pos).isEmpty()) {
				boolean clear = true;
				for (int y = 1; y <= 6; y++) {
					if (!world.getBlockState(pos.up(y)).isAir()) { clear = false; break; }
				}
				if (clear && !hasNearbySaplingOrTrunk(world, pos, spacingRadius)
					&& !com.example.barrier.BarrierManager.getInstance().isPositionProtected(world, pos, ownerUuid)
					&& com.example.config.MinionWorldProtectionHelper.canModifyBlock(world, ownerUuid, pos)
					&& !com.example.construction.ConstructionManager.getInstance().intersectsAnyConstructedStructure(
						new net.minecraft.util.math.BlockBox(pos.getX() - 7, pos.getY() - 2, pos.getZ() - 7, pos.getX() + 7, pos.getY() + 12, pos.getZ() + 7))) {
					MinionLogisticsPerfCache.recordGlobalInspections(world, inspected);
					return pos.toImmutable();
				}
			}
		}
		MinionLogisticsPerfCache.recordGlobalInspections(world, inspected);
		return null;
	}

	private static Item findSaplingInInventory(SimpleInventory inv) {
		for (int i = 0; i < inv.size(); i++) {
			ItemStack stack = inv.getStack(i);
			if (!stack.isEmpty() && stack.isIn(ItemTags.SAPLINGS)) {
				return stack.getItem();
			}
		}
		return Items.OAK_SAPLING; // Default fallback sapling for sustainable forestry
	}

	public static boolean isWoodResource(Item item) {
		if (item == null) return false;
		return item.getDefaultStack().isIn(ItemTags.LOGS)
			|| item.getDefaultStack().isIn(ItemTags.PLANKS)
			|| MinionBlockTransformHelper.isWoodenDerivative(item);
	}

	/**
	 * Determines whether builder minions can autonomously quarry, harvest, smelt, synthesize,
	 * or craft the specified item in survival mode.
	 *
	 * @param item The item required for construction.
	 * @return True if builder minions have autonomous procurement routines for this resource.
	 */
	/**
	 * Determines whether a resource can be gathered directly from the natural world (e.g. natural logs,
	 * stone/cobblestone from natural stone, dirt, sand, gravel, clay, water).
	 * Any block or non-block that cannot be found naturally in the world is strictly CHESTS OR INVENTORY ONLY.
	 */
	public static boolean isNaturallyOccurringWorldResource(Item item) {
		if (item == null) return false;
		if (item.getDefaultStack().isIn(ItemTags.LOGS)) {
			// Stripped logs/wood/stems do not generate as wild trees; procurement resolves them from raw unstripped logs.
			return MinionToolTransformHelper.resolveStrippedSourceItem(item) == null;
		}
		if (item == Items.WATER_BUCKET) {
			return true;
		}
		return item == Items.COBBLESTONE
			|| item == Items.STONE
			|| item == Items.DEEPSLATE
			|| item == Items.COBBLED_DEEPSLATE
			|| item == Items.ANDESITE
			|| item == Items.DIORITE
			|| item == Items.GRANITE
			|| item == Items.TUFF
			|| item == Items.DIRT
			|| item == Items.SAND
			|| item == Items.RED_SAND
			|| item == Items.GRAVEL
			|| item == Items.CLAY
			|| item == Items.CLAY_BALL
			|| item == Items.NETHERRACK
			|| item == Items.BASALT
			|| item == Items.SUGAR_CANE
			|| item == Items.BAMBOO
			|| item == Items.PUMPKIN
			|| item == Items.MELON
			|| item == Items.WHEAT_SEEDS
			|| item == Items.CARROT
			|| item == Items.POTATO
			|| item == Items.BEETROOT_SEEDS
			|| item == Items.SWEET_BERRIES
			|| item == Items.GLOW_BERRIES
			|| item == Items.COCOA_BEANS
			|| item == Items.KELP
			|| item == Items.SEAGRASS
			|| item == Items.VINE
			|| item == Items.HONEYCOMB;
	}

	static boolean isPlanksItem(Item item) {
		return item.getDefaultStack().isIn(ItemTags.PLANKS);
	}

	public static boolean isQuarryResource(Item item) {
		if (item == null) return false;
		return item == Items.COBBLESTONE
			|| item == Items.STONE
			|| item == Items.DEEPSLATE
			|| item == Items.COBBLED_DEEPSLATE
			|| item == Items.ANDESITE
			|| item == Items.DIORITE
			|| item == Items.GRANITE
			|| item == Items.DIRT
			|| item == Items.SAND
			|| item == Items.RED_SAND
			|| item == Items.GRAVEL
			|| item == Items.SANDSTONE
			|| item == Items.RED_SANDSTONE
			|| item == Items.CLAY
			|| item == Items.CLAY_BALL
			|| item == Items.COAL
			|| item == Items.RAW_IRON
			|| item == Items.RAW_COPPER
			|| item == Items.RAW_GOLD
			|| item == Items.NETHERRACK
			|| item == Items.BASALT
			|| item == Items.QUARTZ
			|| item == Items.BLACKSTONE
			|| item == Items.TUFF
			|| item == Items.END_STONE;
	}

	public static boolean isForageableWorldResource(Item item) {
		if (item == null) return false;
		return item == Items.SUGAR_CANE
			|| item == Items.BAMBOO
			|| item == Items.PUMPKIN
			|| item == Items.MELON
			|| item == Items.SWEET_BERRIES
			|| item == Items.GLOW_BERRIES
			|| item == Items.COCOA_BEANS
			|| item == Items.KELP
			|| item == Items.SEAGRASS
			|| item == Items.WHEAT_SEEDS
			|| item == Items.CARROT
			|| item == Items.POTATO
			|| item == Items.BEETROOT_SEEDS;
	}

	private static boolean matchesFloraTarget(BlockState state, Item requiredItem) {
		if (state == null || requiredItem == null) return false;
		if (requiredItem == Items.SUGAR_CANE) return state.isOf(Blocks.SUGAR_CANE);
		if (requiredItem == Items.BAMBOO) return state.isOf(Blocks.BAMBOO);
		if (requiredItem == Items.PUMPKIN) return state.isOf(Blocks.PUMPKIN);
		if (requiredItem == Items.MELON) return state.isOf(Blocks.MELON);
		if (requiredItem == Items.SWEET_BERRIES) return state.isOf(Blocks.SWEET_BERRY_BUSH);
		if (requiredItem == Items.GLOW_BERRIES) return state.isOf(Blocks.CAVE_VINES) || state.isOf(Blocks.CAVE_VINES_PLANT);
		if (requiredItem == Items.COCOA_BEANS) return state.isOf(Blocks.COCOA);
		if (requiredItem == Items.KELP) return state.isOf(Blocks.KELP) || state.isOf(Blocks.KELP_PLANT);
		if (requiredItem == Items.SEAGRASS) return state.isOf(Blocks.SEAGRASS);
		if (requiredItem == Items.WHEAT_SEEDS) return state.isOf(Blocks.SHORT_GRASS) || state.isOf(Blocks.TALL_GRASS);
		if (requiredItem == Items.CARROT) return state.isOf(Blocks.CARROTS);
		if (requiredItem == Items.POTATO) return state.isOf(Blocks.POTATOES);
		if (requiredItem == Items.BEETROOT_SEEDS) return state.isOf(Blocks.BEETROOTS);
		return false;
	}

	public static boolean forageNaturalFlora(
		MinionEntity minion,
		ServerWorld world,
		Item requiredItem,
		int maxCount,
		ConstructionSession session
	) {
		BlockPos minionPos = minion.getBlockPos();
		int harvested = 0;

		for (BlockPos pos : BlockPos.iterateOutwards(minionPos, HARVEST_SEARCH_RADIUS, 8, HARVEST_SEARCH_RADIUS)) {
			BlockState state = world.getBlockState(pos);
			if (matchesFloraTarget(state, requiredItem) && !isProtectedBlock(world, pos, session, minion.getOwnerUuid())) {
				BlockEntity be = world.getBlockEntity(pos);
				List<ItemStack> drops = Block.getDroppedStacks(state, world, pos, be, minion, minion.getMainHandStack());
				world.breakBlock(pos, false, minion);

				if (drops.isEmpty()) {
					MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(requiredItem, 1));
				} else {
					for (ItemStack drop : drops) {
						if (!drop.isEmpty()) {
							MinionInventoryStorageHelper.giveOrDropItem(minion, drop);
						}
					}
				}
				harvested++;
				if (harvested >= maxCount) {
					return true;
				}
			}
		}
		return harvested > 0;
	}
}
