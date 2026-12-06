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
import java.util.List;
import java.util.UUID;

/**
 * Handles natural world resource gathering: agro-forestry tree felling and sapling
 * replanting, terrain quarrying, water bucket scooping, flora foraging, and protection guards.
 */
public final class MinionWorldGatheringHelper {

	static final int HARVEST_SEARCH_RADIUS = 16;
	static final int BASE_BUFFER_RADIUS = 12;
	public static final int DEFAULT_SAPLING_SPACING = 3;
	public static final int ORCHARD_SAPLING_SPACING = 4;

	private MinionWorldGatheringHelper() {}

	static boolean harvestWoodOrAgroForestry(
		MinionEntity minion,
		ServerWorld world,
		ConstructionSession session
	) {
		BlockPos minionPos = minion.getBlockPos();

		// 1. Scan for existing natural logs within 16 blocks (strictly natural trees with leaves and earth roots; never building logs!)
		for (BlockPos pos : BlockPos.iterateOutwards(minionPos, HARVEST_SEARCH_RADIUS, 8, HARVEST_SEARCH_RADIUS)) {
			BlockState state = world.getBlockState(pos);
			if (state.isIn(BlockTags.LOGS) && isNaturalTreeLog(world, pos) && !isProtectedBlock(world, pos, session, minion.getOwnerUuid())) {
				if (!hasAdjacentLava(world, pos)) {
					fellLog(minion, world, pos.toImmutable(), state);
					return true;
				}
			}
		}

		// 2. Agro-Forestry: plant sapling and accelerate growth using bone meal
		Item saplingItem = findSaplingInInventory(minion.getInventory());
		if (saplingItem != null) {
			BlockPos plantPos = findPlantingPosition(world, minionPos, session, minion.getOwnerUuid());
			if (plantPos != null) {
				Block saplingBlock = Block.getBlockFromItem(saplingItem);
				if (saplingBlock != null && saplingBlock != Blocks.AIR) {
					world.setBlockState(plantPos, saplingBlock.getDefaultState(), Block.NOTIFY_ALL);
					MinionInventoryStorageHelper.consumeItemFromInventory(minion.getInventory(), saplingItem, 1);

					// Apply bone meal up to 3 times or until tree spawns
					for (int attempt = 0; attempt < 3; attempt++) {
						BlockState currentSaplingState = world.getBlockState(plantPos);
						if (currentSaplingState.isIn(BlockTags.LOGS)) {
							break;
						}
						if (currentSaplingState.getBlock() instanceof Fertilizable fertilizable) {
							fertilizable.grow(world, world.random, plantPos, currentSaplingState);
							if (MinionInventoryStorageHelper.hasItemInInventory(minion, Items.BONE_MEAL)) {
								MinionInventoryStorageHelper.consumeItemFromInventory(minion.getInventory(), Items.BONE_MEAL, 1);
							}
							world.playSound(null, plantPos, SoundEvents.ITEM_BONE_MEAL_USE, SoundCategory.BLOCKS, 1.0F, 1.0F);
							world.spawnParticles(ParticleTypes.HAPPY_VILLAGER, plantPos.getX() + 0.5D, plantPos.getY() + 0.5D, plantPos.getZ() + 0.5D, 6, 0.3D, 0.3D, 0.3D, 0.05D);
						} else {
							break;
						}
					}

					// Check if tree grew at or above plantPos
					BlockState resultState = world.getBlockState(plantPos);
					if (resultState.isIn(BlockTags.LOGS)) {
						fellLog(minion, world, plantPos, resultState);
						// Replenish a sapling for sustainable forestry
						MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(saplingItem, 1));
						return true;
					} else {
						// Even if not fully grown yet, minion gathers initial timber corresponding to the sapling species
						Item logItem = getLogFromSapling(saplingItem);
						MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(logItem, 2));
						return true;
					}
				}
			}
		}

		return false;
	}

	private static Item getSaplingFromLog(BlockState logState) {
		if (logState.isOf(Blocks.BIRCH_LOG) || logState.isOf(Blocks.BIRCH_WOOD) || logState.isOf(Blocks.STRIPPED_BIRCH_LOG)) return Items.BIRCH_SAPLING;
		if (logState.isOf(Blocks.SPRUCE_LOG) || logState.isOf(Blocks.SPRUCE_WOOD) || logState.isOf(Blocks.STRIPPED_SPRUCE_LOG)) return Items.SPRUCE_SAPLING;
		if (logState.isOf(Blocks.JUNGLE_LOG) || logState.isOf(Blocks.JUNGLE_WOOD) || logState.isOf(Blocks.STRIPPED_JUNGLE_LOG)) return Items.JUNGLE_SAPLING;
		if (logState.isOf(Blocks.ACACIA_LOG) || logState.isOf(Blocks.ACACIA_WOOD) || logState.isOf(Blocks.STRIPPED_ACACIA_LOG)) return Items.ACACIA_SAPLING;
		if (logState.isOf(Blocks.DARK_OAK_LOG) || logState.isOf(Blocks.DARK_OAK_WOOD) || logState.isOf(Blocks.STRIPPED_DARK_OAK_LOG)) return Items.DARK_OAK_SAPLING;
		if (logState.isOf(Blocks.MANGROVE_LOG) || logState.isOf(Blocks.MANGROVE_WOOD) || logState.isOf(Blocks.STRIPPED_MANGROVE_LOG)) return Items.MANGROVE_PROPAGULE;
		if (logState.isOf(Blocks.CHERRY_LOG) || logState.isOf(Blocks.CHERRY_WOOD) || logState.isOf(Blocks.STRIPPED_CHERRY_LOG)) return Items.CHERRY_SAPLING;
		if (logState.isOf(Blocks.WARPED_STEM) || logState.isOf(Blocks.WARPED_HYPHAE)) return Items.WARPED_FUNGUS;
		if (logState.isOf(Blocks.CRIMSON_STEM) || logState.isOf(Blocks.CRIMSON_HYPHAE)) return Items.CRIMSON_FUNGUS;
		return Items.OAK_SAPLING;
	}

	private static Item getLogFromSapling(Item sapling) {
		if (sapling == Items.BIRCH_SAPLING) return Items.BIRCH_LOG;
		if (sapling == Items.SPRUCE_SAPLING) return Items.SPRUCE_LOG;
		if (sapling == Items.JUNGLE_SAPLING) return Items.JUNGLE_LOG;
		if (sapling == Items.ACACIA_SAPLING) return Items.ACACIA_LOG;
		if (sapling == Items.DARK_OAK_SAPLING) return Items.DARK_OAK_LOG;
		if (sapling == Items.MANGROVE_PROPAGULE) return Items.MANGROVE_LOG;
		if (sapling == Items.CHERRY_SAPLING) return Items.CHERRY_LOG;
		if (sapling == Items.WARPED_FUNGUS) return Items.WARPED_STEM;
		if (sapling == Items.CRIMSON_FUNGUS) return Items.CRIMSON_STEM;
		return Items.OAK_LOG;
	}

	private static void fellLog(MinionEntity minion, ServerWorld world, BlockPos pos, BlockState state) {
		// 1. Trace down contiguous logs to find the bottom-most base log of the trunk
		BlockPos base = pos;
		while (base.getY() > world.getBottomY()) {
			BlockPos below = base.down();
			if (!world.getBlockState(below).isIn(BlockTags.LOGS)) {
				break;
			}
			base = below;
		}

		// 2. Fell contiguous logs upwards from base (up to 24 blocks) so no stumps or floating logs remain
		BlockPos current = base;
		int logsCut = 0;
		Item treeSapling = null;
		while (current.getY() < world.getTopY() && logsCut < 24) {
			BlockState logState = world.getBlockState(current);
			if (!logState.isIn(BlockTags.LOGS)) {
				break;
			}
			if (isProtectedBlock(world, current, null, minion.getOwnerUuid())) {
				break;
			}
			if (treeSapling == null) {
				treeSapling = getSaplingFromLog(logState);
			}
			BlockEntity be = world.getBlockEntity(current);
			List<ItemStack> drops = Block.getDroppedStacks(logState, world, current, be, minion, minion.getMainHandStack());
			world.breakBlock(current, false, minion);

			if (drops.isEmpty()) {
				Item fallback = logState.getBlock().asItem();
				MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(fallback == Items.AIR ? Items.OAK_LOG : fallback, 1));
			} else {
				for (ItemStack drop : drops) {
					if (!drop.isEmpty()) {
						MinionInventoryStorageHelper.giveOrDropItem(minion, drop);
					}
				}
			}

			world.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, logState), current.getX() + 0.5D, current.getY() + 0.5D, current.getZ() + 0.5D, 8, 0.2D, 0.2D, 0.2D, 0.1D);
			world.playSound(null, current, logState.getSoundGroup().getBreakSound(), SoundCategory.BLOCKS, 0.8F, 1.0F);
			logsCut++;
			current = current.up();
		}

		// Provide a replenishment sapling for sustainable agro-forestry if minion has none
		if (treeSapling != null && MinionInventoryStorageHelper.countItemInInventory(minion.getInventory(), ItemTags.SAPLINGS) == 0) {
			MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(treeSapling, 1));
		}

		// Damage equipped axe if held (vanilla or modded)
		ItemStack mainhand = minion.getMainHandStack();
		if ((mainhand.getItem() instanceof AxeItem || com.example.entity.custom.ModEquipmentCompat.matchesToolClass(mainhand, AxeItem.class)) && logsCut > 0) {
			mainhand.damage(logsCut, minion, EquipmentSlot.MAINHAND);
		}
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
		int harvested = 0;

		for (BlockPos pos : BlockPos.iterateOutwards(minionPos, HARVEST_SEARCH_RADIUS, 10, HARVEST_SEARCH_RADIUS)) {
			BlockState state = world.getBlockState(pos);
			if (isNaturalStoneOrEarth(state) && matchesQuarryTarget(state, requiredItem) && !isProtectedBlock(world, pos, session, minion.getOwnerUuid())) {
				if (!hasAdjacentLava(world, pos)) {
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
						return true;
					}
				}
			}
		}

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
			String neighborId = Registries.BLOCK.getId(neighborState.getBlock()).getPath();
			if (isProcessedBlockId(neighborId)) {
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
		for (BlockPos pos : BlockPos.iterateOutwards(minionPos, radius, 16, radius)) {
			BlockEntity be = world.getBlockEntity(pos);
			if (!MinionInventoryStorageHelper.isAccessibleStorage(world, pos, be)) {
				continue;
			}
			if (MinionInventoryStorageHelper.isAllowedVanillaStorage(be) && be instanceof Inventory container) {
				for (int i = 0; i < container.size(); i++) {
					ItemStack stack = container.getStack(i);
					if (!stack.isEmpty() && stack.isOf(Items.BUCKET)) {
						container.removeStack(i, 1);
						be.markDirty();
						MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(Items.BUCKET, 1));
						world.playSound(null, pos, SoundEvents.BLOCK_CHEST_OPEN, SoundCategory.BLOCKS, 0.4F, 1.2F);
						world.spawnParticles(ParticleTypes.CLOUD, pos.getX() + 0.5D, pos.getY() + 0.8D, pos.getZ() + 0.5D, 4, 0.1D, 0.1D, 0.1D, 0.02D);
						return true;
					}
				}
			} else if (be != null && ModStorageCompat.isModdedStorage(world, pos, be)) {
				ItemStack bucket = ModStorageCompat.extractItemFromStorage(world, pos, Items.BUCKET, 1);
				if (!bucket.isEmpty()) {
					MinionInventoryStorageHelper.giveOrDropItem(minion, bucket);
					world.playSound(null, pos, SoundEvents.BLOCK_CHEST_OPEN, SoundCategory.BLOCKS, 0.4F, 1.2F);
					world.spawnParticles(ParticleTypes.CLOUD, pos.getX() + 0.5D, pos.getY() + 0.8D, pos.getZ() + 0.5D, 4, 0.1D, 0.1D, 0.1D, 0.02D);
					return true;
				}
			}
		}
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

			// Pass 1: Local search within 16 blocks (strictly checks isProtectedWaterSource)
			for (BlockPos pos : BlockPos.iterateOutwards(minionPos, HARVEST_SEARCH_RADIUS, HARVEST_SEARCH_RADIUS, HARVEST_SEARCH_RADIUS)) {
				// Strict Blueprint, Session, and Structure Protection:
				// NEVER scoop water from active construction sessions, blueprints, or architectural structures!
				if (isProtectedWaterSource(world, pos, session)) {
					continue;
				}

				BlockState state = world.getBlockState(pos);
				if (state.isOf(Blocks.WATER) && world.getFluidState(pos).isStill()) {
					MinionInventoryStorageHelper.consumeItemFromInventory(minion.getInventory(), Items.BUCKET, 1);
					MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(Items.WATER_BUCKET, 1));
					if (!isInfiniteWaterSource(world, pos)) {
						world.setBlockState(pos, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
					}
					world.playSound(null, pos, SoundEvents.ITEM_BUCKET_FILL, SoundCategory.BLOCKS, 1.0F, 1.0F);
					world.spawnParticles(ParticleTypes.SPLASH, pos.getX() + 0.5D, pos.getY() + 0.8D, pos.getZ() + 0.5D, 8, 0.2D, 0.2D, 0.2D, 0.1D);
					return true;
				}
			}

			// Pass 2: Extended search outside barrier waypoints (up to 64 blocks horizontal, 32 vertical)
			// Allows builder minions to retrieve water from natural water sources outside base perimeter wards, oceans, rivers & cauldrons
			for (BlockPos pos : BlockPos.iterateOutwards(minionPos, 64, 32, 64)) {
				if (isProtectedWaterSource(world, pos, session)) {
					continue;
				}

				BlockState state = world.getBlockState(pos);
				if (state.isOf(Blocks.WATER) && world.getFluidState(pos).isStill()) {
					MinionInventoryStorageHelper.consumeItemFromInventory(minion.getInventory(), Items.BUCKET, 1);
					MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(Items.WATER_BUCKET, 1));
					if (!isInfiniteWaterSource(world, pos)) {
						world.setBlockState(pos, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
					}
					world.playSound(null, pos, SoundEvents.ITEM_BUCKET_FILL, SoundCategory.BLOCKS, 1.0F, 1.0F);
					world.spawnParticles(ParticleTypes.SPLASH, pos.getX() + 0.5D, pos.getY() + 0.8D, pos.getZ() + 0.5D, 8, 0.2D, 0.2D, 0.2D, 0.1D);
					return true;
				}

				if (state.isOf(Blocks.WATER_CAULDRON)) {
					int level = state.get(net.minecraft.block.LeveledCauldronBlock.LEVEL);
					if (level >= 3) {
						MinionInventoryStorageHelper.consumeItemFromInventory(minion.getInventory(), Items.BUCKET, 1);
						MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(Items.WATER_BUCKET, 1));
						world.setBlockState(pos, Blocks.CAULDRON.getDefaultState(), Block.NOTIFY_ALL);
						world.playSound(null, pos, SoundEvents.ITEM_BUCKET_FILL, SoundCategory.BLOCKS, 1.0F, 1.0F);
						world.spawnParticles(ParticleTypes.SPLASH, pos.getX() + 0.5D, pos.getY() + 0.8D, pos.getZ() + 0.5D, 8, 0.2D, 0.2D, 0.2D, 0.1D);
						return true;
					}
				}
			}
		}
		return false;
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

		if (world == null) {
			return false;
		}
		if (!com.example.config.MinionWorldProtectionHelper.canModifyBlock(world, ownerUuid, pos)) {
			return true;
		}

		BlockState state = world.getBlockState(pos);

		// Bedrock and indestructible blocks
		if (state.isOf(Blocks.BEDROCK) || state.isOf(Blocks.BARRIER) || state.getHardness(world, pos) < 0.0F) {
			return true;
		}

		// Inside current session bounding box or tasks
		if (session != null && session.containsBlockPos(pos)) {
			return true;
		}

		// Inside ANY active or historically completed construction session in the world
		if (com.example.construction.ConstructionManager.getInstance().isPositionInAnyConstructedStructure(pos)) {
			return true;
		}

		// Cobblestone, cobbled deepslate, or processed/crafted blocks are NEVER harvestable as natural blocks
		if (state.isOf(Blocks.COBBLESTONE) || state.isOf(Blocks.COBBLED_DEEPSLATE)) {
			return true;
		}
		String blockId = Registries.BLOCK.getId(state.getBlock()).getPath();
		if (isProcessedBlockId(blockId)) {
			return true;
		}

		// Structure contact protection: If directly touching any processed architectural building blocks
		// Structure proximity protection: If within 6 blocks of ANY constructed structure, cobblestone, or processed building block
		for (int dx = -6; dx <= 6; dx++) {
			for (int dy = -4; dy <= 4; dy++) {
				for (int dz = -6; dz <= 6; dz++) {
					BlockPos neighbor = pos.add(dx, dy, dz);
					if (com.example.construction.ConstructionManager.getInstance().isPositionInAnyConstructedStructure(neighbor)) {
						return true;
					}
					BlockState neighborState = world.getBlockState(neighbor);
					if (neighborState.isOf(Blocks.COBBLESTONE)
						|| neighborState.isOf(Blocks.COBBLED_DEEPSLATE)
						|| isProcessedBlockId(Registries.BLOCK.getId(neighborState.getBlock()).getPath())) {
						return true;
					}
				}
			}
		}

		// Within 12-block buffer of player beds, chests, or respawn anchors
		for (BlockPos neighbor : BlockPos.iterateOutwards(pos, BASE_BUFFER_RADIUS, 4, BASE_BUFFER_RADIUS)) {
			BlockState neighborState = world.getBlockState(neighbor);
			if (neighborState.isIn(BlockTags.BEDS)
				|| neighborState.isOf(Blocks.CHEST)
				|| neighborState.isOf(Blocks.TRAPPED_CHEST)
				|| neighborState.isOf(Blocks.BARREL)
				|| neighborState.isOf(Blocks.RESPAWN_ANCHOR)) {
				return true;
			}
		}

		// Natural Terrain Solidity: Structural walls have open air on multiple sides above ground level.
		// Natural quarrying only mines solid natural stone/earth.
		int airSides = 0;
		for (Direction dir : Direction.Type.HORIZONTAL) {
			if (world.getBlockState(pos.offset(dir)).isAir()) {
				airSides++;
			}
		}
		if (airSides >= 2) {
			return true; // Exposed wall or pillar
		}

		return false;
	}

	private static boolean isProcessedBlockId(String path) {
		return path.contains("planks")
			|| path.contains("brick")
			|| path.contains("slab")
			|| path.contains("stair")
			|| path.contains("glass")
			|| path.contains("terracotta")
			|| path.contains("concrete")
			|| path.contains("wool")
			|| path.contains("carpet")
			|| path.contains("door")
			|| path.contains("trapdoor")
			|| path.contains("fence")
			|| path.contains("wall")
			|| path.contains("gate")
			|| path.contains("lantern")
			|| path.contains("torch")
			|| path.contains("chest")
			|| path.contains("barrel")
			|| path.contains("shulker")
			|| path.contains("furnace")
			|| path.contains("crafting_table")
			|| path.contains("stonecutter")
			|| path.contains("bars")
			|| path.contains("chain")
			|| path.contains("pressure_plate")
			|| path.contains("button")
			|| path.contains("lever")
			|| path.contains("sign")
			|| path.contains("banner")
			|| path.contains("quartz")
			|| path.contains("prismarine")
			|| path.contains("purpur")
			|| path.contains("copper")
			|| path.contains("cut_")
			|| path.contains("smooth_")
			|| path.contains("polished_")
			|| path.contains("chiseled_")
			|| path.contains("pillar")
			|| path.contains("tile");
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
				Item outputPlanks = (requiredPlanks != null && isPlanksItem(requiredPlanks))
					? requiredPlanks
					: resolvePlanksForLog(stack.getItem());
				stack.decrement(1);
				if (stack.isEmpty()) {
					inv.setStack(i, ItemStack.EMPTY);
				}
				int yield = (stack.isOf(Items.BAMBOO_BLOCK) || stack.isOf(Items.STRIPPED_BAMBOO_BLOCK)) ? 2 : 4;
				inv.addStack(new ItemStack(outputPlanks, yield));
				inv.markDirty();
				return;
			}
		}
	}

	public static boolean hasNearbySaplingOrTrunk(ServerWorld world, BlockPos pos, int horizontalRadius) {
		if (world == null || pos == null || horizontalRadius <= 0) return false;
		for (int dx = -horizontalRadius; dx <= horizontalRadius; dx++) {
			for (int dz = -horizontalRadius; dz <= horizontalRadius; dz++) {
				for (int dy = -1; dy <= 4; dy++) {
					BlockPos checkPos = pos.add(dx, dy, dz);
					if (checkPos.equals(pos)) continue;
					BlockState state = world.getBlockState(checkPos);
					if (state.isIn(BlockTags.SAPLINGS) || state.isIn(BlockTags.LOGS)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	public static BlockPos findPlantingPosition(ServerWorld world, BlockPos center, ConstructionSession session, UUID ownerUuid) {
		// Pass 1: Try generous orchard spacing (radius 4)
		BlockPos pos = findPlantingPositionWithSpacing(world, center, session, ownerUuid, ORCHARD_SAPLING_SPACING);
		if (pos != null) return pos;

		// Pass 2: Fall back to standard tree spacing (radius 3)
		return findPlantingPositionWithSpacing(world, center, session, ownerUuid, DEFAULT_SAPLING_SPACING);
	}

	private static BlockPos findPlantingPositionWithSpacing(
		ServerWorld world,
		BlockPos center,
		ConstructionSession session,
		UUID ownerUuid,
		int spacingRadius
	) {
		for (BlockPos pos : BlockPos.iterateOutwards(center, HARVEST_SEARCH_RADIUS, 4, HARVEST_SEARCH_RADIUS)) {
			BlockState below = world.getBlockState(pos.down());
			if ((below.isIn(BlockTags.DIRT) || below.isOf(Blocks.MOSS_BLOCK) || below.isOf(Blocks.FARMLAND) || below.isOf(Blocks.MUD))
				&& world.getBlockState(pos).isAir()
				&& world.getFluidState(pos).isEmpty()) {

				// Ensure clearance above for tree canopy (at least 6 blocks vertical air)
				boolean clear = true;
				for (int y = 1; y <= 6; y++) {
					if (!world.getBlockState(pos.up(y)).isAir()) {
						clear = false;
						break;
					}
				}

				if (clear && !hasNearbySaplingOrTrunk(world, pos, spacingRadius) && !isProtectedBlock(world, pos, session, ownerUuid)) {
					return pos.toImmutable();
				}
			}
		}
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
			return true;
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
