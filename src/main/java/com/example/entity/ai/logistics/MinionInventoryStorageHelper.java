package com.example.entity.ai.logistics;

import com.example.construction.ConstructionSession;
import com.example.entity.custom.MinionEntity;
import com.example.entity.custom.MinionRole;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.enums.ChestType;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ArmorItem;
import net.minecraft.item.AxeItem;
import net.minecraft.item.BowItem;
import net.minecraft.item.CrossbowItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.MaceItem;
import net.minecraft.item.PickaxeItem;
import net.minecraft.item.ShovelItem;
import net.minecraft.item.SwordItem;
import net.minecraft.item.ToolItem;
import net.minecraft.item.TridentItem;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.chunk.WorldChunk;

/**
 * Manages builder and miner inventory queries, item hygiene, container scanning,
 * modded/vanilla storage offloading, and autonomous supply-chest deployment.
 */
public final class MinionInventoryStorageHelper {

	private MinionInventoryStorageHelper() {}

	/**
	 * Strictly allowlists vanilla storage containers (Chests, Trapped Chests, Barrels, Shulker Boxes)
	 * and explicitly excludes Furnaces, Blast Furnaces, Smokers, Brewing Stands, Hoppers, Dispensers,
	 * Droppers, Crafters, Campfires, Lecterns, and decorative blocks.
	 */
	public static boolean isAllowedVanillaStorage(BlockEntity be) {
		return be instanceof net.minecraft.block.entity.ChestBlockEntity
			|| be instanceof net.minecraft.block.entity.BarrelBlockEntity
			|| be instanceof net.minecraft.block.entity.ShulkerBoxBlockEntity;
	}

	/**
	 * Returns true if {@code be} is either an allowed vanilla storage container or a modded storage block.
	 */
	public static boolean isAllowedStorageBlockEntity(ServerWorld world, BlockPos pos, BlockEntity be) {
		if (be == null) return false;
		return isAllowedVanillaStorage(be) || ModStorageCompat.isModdedStorage(world, pos, be);
	}

	/**
	 * Returns true if {@code pos} is a valid allowed storage container and NOT locked via {@link com.example.barrier.ProtectedStorageManager}.
	 */
	public static boolean isAccessibleStorage(ServerWorld world, BlockPos pos, BlockEntity be) {
		if (!isAllowedStorageBlockEntity(world, pos, be)) {
			return false;
		}
		return world == null || pos == null || !com.example.barrier.ProtectedStorageManager.getInstance().isPositionProtected(world, pos);
	}

	/**
	 * Scans nearby loaded chunks for container block entities (chests, barrels, trapped chests, shulker boxes, etc.)
	 * within the specified horizontal and vertical radius of the center position, and counts available items.
	 *
	 * @param world The server world.
	 * @param center The center search position (player or build anchor).
	 * @param horizontalRadius The horizontal search radius in blocks.
	 * @param verticalRadius The vertical search radius in blocks.
	 * @param outContainersFound An optional collection/set to collect distinct container positions found.
	 * @return A map of Item to total quantity found inside nearby containers.
	 */
	public static Map<Item, Integer> countItemsInNearbyContainers(
		ServerWorld world,
		BlockPos center,
		int horizontalRadius,
		int verticalRadius,
		Set<BlockPos> outContainersFound
	) {
		Map<Item, Integer> counts = new HashMap<>();
		if (world == null || center == null) return counts;

		int minChunkX = (center.getX() - horizontalRadius) >> 4;
		int maxChunkX = (center.getX() + horizontalRadius) >> 4;
		int minChunkZ = (center.getZ() - horizontalRadius) >> 4;
		int maxChunkZ = (center.getZ() + horizontalRadius) >> 4;

		for (int cx = minChunkX; cx <= maxChunkX; cx++) {
			for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
				if (!world.isChunkLoaded(cx, cz)) continue;
				WorldChunk chunk = world.getWorldChunk(new BlockPos(cx << 4, center.getY(), cz << 4));
				if (chunk == null) continue;

				for (BlockEntity be : chunk.getBlockEntities().values()) {
					BlockPos pos = be.getPos();
					if (Math.abs(pos.getX() - center.getX()) <= horizontalRadius
						&& Math.abs(pos.getY() - center.getY()) <= verticalRadius
						&& Math.abs(pos.getZ() - center.getZ()) <= horizontalRadius) {
						if (isAccessibleStorage(world, pos, be)) {
							if (isAllowedVanillaStorage(be) && be instanceof Inventory containerInv) {
								if (outContainersFound != null) {
									outContainersFound.add(pos);
								}
								for (int i = 0; i < containerInv.size(); i++) {
									ItemStack stack = containerInv.getStack(i);
									if (!stack.isEmpty()) {
										counts.merge(stack.getItem(), stack.getCount(), Integer::sum);
									}
								}
							} else if (ModStorageCompat.isModdedStorage(world, pos, be)) {
								if (outContainersFound != null) {
									outContainersFound.add(pos);
								}
								ModStorageCompat.countItemsInStorage(world, pos, counts);
							}
						}
					}
				}
			}
		}
		return counts;
	}

	public static Map<Item, Integer> countItemsInNearbyContainers(
		ServerWorld world,
		BlockPos center,
		int horizontalRadius,
		int verticalRadius
	) {
		return countItemsInNearbyContainers(world, center, horizontalRadius, verticalRadius, null);
	}

	public static Map<Item, Integer> countItemsInNearbyContainers(
		ServerWorld world,
		BlockPos center
	) {
		return countItemsInNearbyContainers(world, center, MinionHarvestingHelper.VILLAGE_CONTAINER_SEARCH_RADIUS, MinionHarvestingHelper.VILLAGE_CONTAINER_VERTICAL_RADIUS, null);
	}

	/**
	 * Checks if an item can be safely discarded in Creative mode (any block or non-tool/non-weapon/non-armor).
	 */
	public static boolean isDiscardableCreativeItem(Item item) {
		if (item == null || item == Items.AIR) return false;
		if (item instanceof ArmorItem) return false;
		if (item instanceof SwordItem || item instanceof BowItem || item instanceof CrossbowItem || item instanceof TridentItem) return false;
		if (item instanceof PickaxeItem || item instanceof AxeItem || item instanceof ShovelItem || item instanceof MaceItem) return false;
		if (item == com.example.item.ModItems.FROST_GRENADE_STICK || item == com.example.item.ModItems.TNT_STICK) return false;
		if (com.example.entity.custom.ModEquipmentCompat.isProtectedGear(item.getDefaultStack())) return false;
		return true;
	}

	/**
	 * Checks minion inventory capacity and deposits surplus non-blueprint materials into nearby chests.
	 * If no chest exists or nearby containers are full, crafts and places an autonomous Chest / Double Chest.
	 *
	 * @param minion  The builder minion.
	 * @param world   The server world.
	 * @param session The active construction session.
	 */
	public static void checkAndDepositExcessMaterials(
		MinionEntity minion,
		ServerWorld world,
		ConstructionSession session
	) {
		checkAndDepositExcessMaterials(minion, world, session, false);
	}

	/**
	 * Checks minion inventory capacity and deposits surplus materials into nearby chests.
	 * In Creative mode, unneeded blocks are discarded directly from inventory to keep slots clean.
	 * In Survival mode, if forceAllExcess is true, all surplus non-blueprint items are deposited into chests.
	 *
	 * @param minion         The builder minion.
	 * @param world          The server world.
	 * @param session        The active construction session.
	 * @param forceAllExcess True to deposit all surplus regardless of occupied slot count (e.g. upon session finish).
	 */
	public static void checkAndDepositExcessMaterials(
		MinionEntity minion,
		ServerWorld world,
		ConstructionSession session,
		boolean forceAllExcess
	) {
		if (minion == null || world == null) {
			return;
		}

		SimpleInventory inv = minion.getInventory();

		// In Creative mode, builders don't need chests; they discard unneeded blocks entirely
		// so they have empty space to build with other types of blocks without clutter.
		if (session != null && session.isCreative()) {
			boolean modified = false;
			for (int i = 0; i < inv.size(); i++) {
				ItemStack stack = inv.getStack(i);
				if (!stack.isEmpty() && isDiscardableCreativeItem(stack.getItem())) {
					inv.setStack(i, ItemStack.EMPTY);
					modified = true;
				}
			}
			if (modified) {
				inv.markDirty();
			}
			return;
		}

		int occupiedSlots = 0;
		for (int i = 0; i < inv.size(); i++) {
			if (!inv.getStack(i).isEmpty()) {
				occupiedSlots++;
			}
		}

		// In survival mode:
		// For mining/dismantle sessions, minions (both BUILDER and AUTO role) hold onto all harvested materials in their backpack.
		// They only offload into a chest when their inventory is completely full and cannot accept incoming items.
		// For building/construction sessions, builders deposit excess materials when near capacity (>= 7 of 9 slots full)
		// so they retain empty slots to fetch required blueprint blocks.
		boolean isMiningSession = session != null && session.isDismantle();
		boolean isAutoRole = minion.getRole() == com.example.entity.custom.MinionRole.AUTO;
		if (isMiningSession || (isAutoRole && session == null)) {
			// Even when forced, if the inventory still has empty slots (occupiedSlots < inv.size()), keep holding onto everything!
			if (occupiedSlots < inv.size()) {
				return;
			}
			// When inventory is completely full, offload mined items into nearby storages
			offloadMinedItemsToStorages(minion, world, session);
			return;
		} else {
			if (!forceAllExcess && occupiedSlots < 7) {
				return;
			}
		}

		// Identify excess stacks
		List<Integer> excessSlots = new ArrayList<>();
		for (int i = 0; i < inv.size(); i++) {
			ItemStack stack = inv.getStack(i);
			if (stack.isEmpty()) continue;
			if (isExcessItem(stack.getItem(), session, forceAllExcess)) {
				excessSlots.add(i);
			}
		}

		if (excessSlots.isEmpty()) {
			return;
		}

		// 1. Look for existing container within village storage radius (128 blocks) that can accept at least one excess stack
		List<ItemStack> excessStacks = new ArrayList<>(excessSlots.size());
		for (int slotIndex : excessSlots) {
			ItemStack s = inv.getStack(slotIndex);
			if (!s.isEmpty()) {
				excessStacks.add(s);
			}
		}
		BlockPos minionPos = minion.getBlockPos();
		BlockPos targetChestPos = findNearbyChestWithSpace(world, minionPos, MinionHarvestingHelper.VILLAGE_CONTAINER_SEARCH_RADIUS, MinionHarvestingHelper.VILLAGE_CONTAINER_VERTICAL_RADIUS, excessStacks);

		// 2. If no container with space found, attempt autonomous chest crafting and deployment
		if (targetChestPos == null) {
			targetChestPos = deployAutonomousChest(minion, world, session);
		}

		// 3. Deposit excess items into the container (vanilla Inventory or modded Fabric Transfer API storage)
		if (targetChestPos != null) {
			BlockEntity be = world.getBlockEntity(targetChestPos);
			if (isAccessibleStorage(world, targetChestPos, be) && isAllowedVanillaStorage(be) && be instanceof Inventory containerInv) {
				for (int slotIndex : excessSlots) {
					ItemStack stack = inv.getStack(slotIndex);
					if (stack.isEmpty()) continue;

					for (int cSlot = 0; cSlot < containerInv.size(); cSlot++) {
						ItemStack destStack = containerInv.getStack(cSlot);
						if (destStack.isEmpty()) {
							containerInv.setStack(cSlot, stack.copy());
							inv.setStack(slotIndex, ItemStack.EMPTY);
							break;
						} else if (ItemStack.areItemsAndComponentsEqual(destStack, stack)) {
							int transferable = Math.min(stack.getCount(), destStack.getMaxCount() - destStack.getCount());
							if (transferable > 0) {
								destStack.increment(transferable);
								stack.decrement(transferable);
								if (stack.isEmpty()) {
									inv.setStack(slotIndex, ItemStack.EMPTY);
									break;
								}
							}
						}
					}
				}
				containerInv.markDirty();
				inv.markDirty();

				world.playSound(null, targetChestPos, SoundEvents.BLOCK_CHEST_CLOSE, SoundCategory.BLOCKS, 0.8F, 1.0F);
				world.spawnParticles(ParticleTypes.HAPPY_VILLAGER, targetChestPos.getX() + 0.5D, targetChestPos.getY() + 0.8D, targetChestPos.getZ() + 0.5D, 6, 0.3D, 0.2D, 0.3D, 0.02D);
			} else if (isAccessibleStorage(world, targetChestPos, be) && ModStorageCompat.isModdedStorage(world, targetChestPos, be)) {
				boolean anyInserted = false;
				for (int slotIndex : excessSlots) {
					ItemStack stack = inv.getStack(slotIndex);
					if (stack.isEmpty()) continue;
					if (ModStorageCompat.depositStackIntoStorage(world, targetChestPos, stack)) {
						anyInserted = true;
						if (stack.isEmpty()) {
							inv.setStack(slotIndex, ItemStack.EMPTY);
						}
					}
				}
				if (anyInserted) {
					inv.markDirty();
					world.playSound(null, targetChestPos, SoundEvents.BLOCK_CHEST_CLOSE, SoundCategory.BLOCKS, 0.8F, 1.0F);
					world.spawnParticles(ParticleTypes.HAPPY_VILLAGER, targetChestPos.getX() + 0.5D, targetChestPos.getY() + 0.8D, targetChestPos.getZ() + 0.5D, 6, 0.3D, 0.2D, 0.3D, 0.02D);
				}
			}
		}
	}

	public static BlockPos findChestInNearbyContainers(ServerWorld world, BlockPos center, int radius) {
		if (world == null || center == null) return null;
		int verticalRadius = 8;
		for (BlockPos pos : BlockPos.iterateOutwards(center, radius, verticalRadius, radius)) {
			BlockEntity be = world.getBlockEntity(pos);
			if (!isAccessibleStorage(world, pos, be)) {
				continue;
			}
			if (isAllowedVanillaStorage(be) && be instanceof Inventory containerInv) {
				for (int i = 0; i < containerInv.size(); i++) {
					ItemStack stack = containerInv.getStack(i);
					if (!stack.isEmpty() && (stack.isOf(Items.CHEST) || stack.isOf(Items.BARREL) || stack.isOf(Items.TRAPPED_CHEST))) {
						return pos.toImmutable();
					}
				}
			} else if (be != null && ModStorageCompat.isModdedStorage(world, pos, be)) {
				if (ModStorageCompat.containsAnyItemInStorage(world, pos, Items.CHEST, Items.BARREL, Items.TRAPPED_CHEST)) {
					return pos.toImmutable();
				}
			}
		}
		return null;
	}

	public static Item withdrawChestItemFromContainer(ServerWorld world, BlockPos containerPos) {
		if (world == null || containerPos == null) return null;
		BlockEntity be = world.getBlockEntity(containerPos);
		if (!isAccessibleStorage(world, containerPos, be)) {
			return null;
		}
		if (isAllowedVanillaStorage(be) && be instanceof Inventory containerInv) {
			for (int i = 0; i < containerInv.size(); i++) {
				ItemStack stack = containerInv.getStack(i);
				if (!stack.isEmpty() && (stack.isOf(Items.CHEST) || stack.isOf(Items.BARREL) || stack.isOf(Items.TRAPPED_CHEST))) {
					Item foundItem = stack.getItem();
					containerInv.removeStack(i, 1);
					containerInv.markDirty();
					world.playSound(null, containerPos, SoundEvents.BLOCK_CHEST_OPEN, SoundCategory.BLOCKS, 0.5F, 1.2F);
					world.spawnParticles(ParticleTypes.CLOUD, containerPos.getX() + 0.5D, containerPos.getY() + 0.8D, containerPos.getZ() + 0.5D, 4, 0.1D, 0.1D, 0.1D, 0.02D);
					return foundItem;
				}
			}
		} else if (be != null && ModStorageCompat.isModdedStorage(world, containerPos, be)) {
			for (Item chestCandidate : new Item[] { Items.CHEST, Items.BARREL, Items.TRAPPED_CHEST }) {
				ItemStack extracted = ModStorageCompat.extractItemFromStorage(world, containerPos, chestCandidate, 1);
				if (!extracted.isEmpty()) {
					world.playSound(null, containerPos, SoundEvents.BLOCK_CHEST_OPEN, SoundCategory.BLOCKS, 0.5F, 1.2F);
					world.spawnParticles(ParticleTypes.CLOUD, containerPos.getX() + 0.5D, containerPos.getY() + 0.8D, containerPos.getZ() + 0.5D, 4, 0.1D, 0.1D, 0.1D, 0.02D);
					return extracted.getItem();
				}
			}
		}
		return null;
	}

	public static BlockPos deployAutonomousChest(MinionEntity minion, ServerWorld world, ConstructionSession session) {
		// Find a solid ground spot within 5 blocks with clear headroom (cannot open chest under solid ceilings)
		BlockPos minionPos = minion.getBlockPos();
		BlockPos candidate = null;
		for (BlockPos pos : BlockPos.iterateOutwards(minionPos, 5, 2, 5)) {
			if (world.getBlockState(pos).isAir()
				&& world.getBlockState(pos.down()).isSolidBlock(world, pos.down())
				&& !world.getBlockState(pos.up()).isSolidBlock(world, pos.up())) {
				if (!MinionWorldGatheringHelper.isProtectedBlock(world, pos, session, minion.getOwnerUuid())) {
					candidate = pos.toImmutable();
					break;
				}
			}
		}

		if (candidate == null) {
			return null;
		}

		// 1. Check if minion already has a chest/barrel in its inventory
		boolean hasChest = hasItemInInventory(minion, Items.CHEST) || hasItemInInventory(minion, Items.BARREL) || hasItemInInventory(minion, Items.TRAPPED_CHEST);
		Item itemToPlace = null;
		if (hasChest) {
			if (hasItemInInventory(minion, Items.CHEST)) itemToPlace = Items.CHEST;
			else if (hasItemInInventory(minion, Items.BARREL)) itemToPlace = Items.BARREL;
			else itemToPlace = Items.TRAPPED_CHEST;
		}

		// 2. If not in inventory, check if existing nearby chests/containers contain stored chests to place down
		// (prevents creating redundant chests when chests already exist inside other chests)
		if (!hasChest) {
			BlockPos sourceContainer = findChestInNearbyContainers(world, minion.getBlockPos(), 32);
			if (sourceContainer != null) {
				Item scavengedChest = withdrawChestItemFromContainer(world, sourceContainer);
				if (scavengedChest != null) {
					hasChest = true;
					itemToPlace = scavengedChest;
				}
			}
		}

		// 3. If no chest in inventory and no chest in other chests, craft its own chest from planks or logs
		if (!hasChest) {
			int totalPlanks = countItemInInventory(minion.getInventory(), ItemTags.PLANKS);
			if (totalPlanks >= 8) {
				consumeItemFromInventory(minion.getInventory(), ItemTags.PLANKS, 8);
				hasChest = true;
				itemToPlace = Items.CHEST;
			} else {
				int logs = countItemInInventory(minion.getInventory(), ItemTags.LOGS);
				if (logs >= 2) {
					consumeItemFromInventory(minion.getInventory(), ItemTags.LOGS, 2);
					hasChest = true;
					itemToPlace = Items.CHEST;
				}
			}
		}

		if (!hasChest || itemToPlace == null) {
			return null;
		}

		// Check if adjacent block is a single chest to form a Double Chest
		Direction doubleChestFacing = null;
		ChestType chestType = ChestType.SINGLE;
		Block chestBlockToMatch = (itemToPlace == Items.TRAPPED_CHEST) ? Blocks.TRAPPED_CHEST : Blocks.CHEST;

		if (itemToPlace == Items.CHEST || itemToPlace == Items.TRAPPED_CHEST) {
			for (Direction dir : Direction.Type.HORIZONTAL) {
				BlockPos neighborPos = candidate.offset(dir);
				BlockState neighborState = world.getBlockState(neighborPos);
				if (neighborState.isOf(chestBlockToMatch) && neighborState.get(ChestBlock.CHEST_TYPE) == ChestType.SINGLE) {
					Direction facing = neighborState.get(ChestBlock.FACING);
					if (dir == facing.rotateYClockwise()) {
						// Neighbor is right side, candidate is left
						chestType = ChestType.LEFT;
						doubleChestFacing = facing;
						world.setBlockState(neighborPos, neighborState.with(ChestBlock.CHEST_TYPE, ChestType.RIGHT), Block.NOTIFY_ALL);
						break;
					} else if (dir == facing.rotateYCounterclockwise()) {
						// Neighbor is left side, candidate is right
						chestType = ChestType.RIGHT;
						doubleChestFacing = facing;
						world.setBlockState(neighborPos, neighborState.with(ChestBlock.CHEST_TYPE, ChestType.LEFT), Block.NOTIFY_ALL);
						break;
					}
				}
			}
		}

		BlockState placedState;
		if (itemToPlace == Items.BARREL) {
			placedState = Blocks.BARREL.getDefaultState();
		} else if (itemToPlace == Items.TRAPPED_CHEST) {
			placedState = Blocks.TRAPPED_CHEST.getDefaultState();
		} else {
			placedState = Blocks.CHEST.getDefaultState();
		}

		if (placedState.isOf(Blocks.CHEST) || placedState.isOf(Blocks.TRAPPED_CHEST)) {
			if (doubleChestFacing != null) {
				placedState = placedState.with(ChestBlock.FACING, doubleChestFacing).with(ChestBlock.CHEST_TYPE, chestType);
			} else {
				placedState = placedState.with(ChestBlock.FACING, Direction.NORTH);
			}
		}

		world.setBlockState(candidate, placedState, Block.NOTIFY_ALL);
		if (hasItemInInventory(minion, Items.CHEST) && itemToPlace == Items.CHEST) {
			consumeItemFromInventory(minion.getInventory(), Items.CHEST, 1);
		} else if (hasItemInInventory(minion, itemToPlace)) {
			consumeItemFromInventory(minion.getInventory(), itemToPlace, 1);
		}

		world.playSound(null, candidate, SoundEvents.BLOCK_WOOD_PLACE, SoundCategory.BLOCKS, 1.0F, 1.0F);
		return candidate;
	}

	public static BlockPos findNearbyChestWithSpace(ServerWorld world, BlockPos center, int radius) {
		return findNearbyChestWithSpace(world, center, radius, MinionHarvestingHelper.VILLAGE_CONTAINER_VERTICAL_RADIUS, null);
	}

	public static BlockPos findNearbyChestWithSpace(ServerWorld world, BlockPos center, int horizontalRadius, int verticalRadius) {
		return findNearbyChestWithSpace(world, center, horizontalRadius, verticalRadius, null);
	}

	public static BlockPos findNearbyChestWithSpace(
		ServerWorld world,
		BlockPos center,
		int horizontalRadius,
		int verticalRadius,
		List<ItemStack> sampleStacks
	) {
		if (world == null || center == null) return null;
		int minChunkX = (center.getX() - horizontalRadius) >> 4;
		int maxChunkX = (center.getX() + horizontalRadius) >> 4;
		int minChunkZ = (center.getZ() - horizontalRadius) >> 4;
		int maxChunkZ = (center.getZ() + horizontalRadius) >> 4;

		boolean hasSamples = sampleStacks != null && !sampleStacks.isEmpty();
		BlockPos closestPos = null;
		double closestDistSq = Double.MAX_VALUE;

		for (int cx = minChunkX; cx <= maxChunkX; cx++) {
			for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
				if (!world.isChunkLoaded(cx, cz)) continue;
				WorldChunk chunk = world.getWorldChunk(new BlockPos(cx << 4, center.getY(), cz << 4));
				if (chunk == null) continue;
				for (BlockEntity be : chunk.getBlockEntities().values()) {
					BlockPos pos = be.getPos();
					if (Math.abs(pos.getX() - center.getX()) > horizontalRadius
						|| Math.abs(pos.getY() - center.getY()) > verticalRadius
						|| Math.abs(pos.getZ() - center.getZ()) > horizontalRadius) {
						continue;
					}
					if (!isAccessibleStorage(world, pos, be)) {
						continue;
					}
					if (isAllowedVanillaStorage(be) && be instanceof Inventory inv) {
						boolean accepts = false;
						for (int i = 0; i < inv.size(); i++) {
							ItemStack s = inv.getStack(i);
							if (!hasSamples) {
								if (s.isEmpty() || s.getCount() < s.getMaxCount()) {
									accepts = true;
									break;
								}
							} else {
								for (ItemStack sample : sampleStacks) {
									if (sample == null || sample.isEmpty()) continue;
									if ((s.isEmpty() && inv.isValid(i, sample))
										|| (!s.isEmpty() && s.getCount() < Math.min(s.getMaxCount(), inv.getMaxCountPerStack())
											&& ItemStack.areItemsAndComponentsEqual(s, sample))) {
										accepts = true;
										break;
									}
								}
								if (accepts) break;
							}
						}
						if (accepts) {
							double distSq = pos.getSquaredDistance(center);
							if (distSq < closestDistSq) {
								closestDistSq = distSq;
								closestPos = pos.toImmutable();
							}
						}
					} else if (ModStorageCompat.isModdedStorage(world, pos, be)) {
						boolean accepts = hasSamples
							? ModStorageCompat.canAcceptAnyStack(world, pos, sampleStacks)
							: ModStorageCompat.hasSpaceInStorage(world, pos);
						if (accepts) {
							double distSq = pos.getSquaredDistance(center);
							if (distSq < closestDistSq) {
								closestDistSq = distSq;
								closestPos = pos.toImmutable();
							}
						}
					}
				}
			}
		}
		return closestPos;
	}

	private static boolean isExcessItem(Item item, ConstructionSession session) {
		return isExcessItem(item, session, false);
	}

	private static boolean isExcessItem(Item item, ConstructionSession session, boolean forceAllExcess) {
		if (item == Items.CHEST) return false;
		if (item == Items.TORCH || item.getComponents().contains(DataComponentTypes.FOOD)) return false;
		if (item instanceof ArmorItem) return false;
		if (item instanceof SwordItem || item instanceof BowItem || item instanceof CrossbowItem || item instanceof TridentItem) return false;
		if (item instanceof PickaxeItem || item instanceof AxeItem || item instanceof ShovelItem || item instanceof MaceItem) return false;
		if (item == com.example.item.ModItems.FROST_GRENADE_STICK || item == com.example.item.ModItems.TNT_STICK) return false;
		if (com.example.entity.custom.ModEquipmentCompat.isProtectedGear(item.getDefaultStack())) return false;

		if (forceAllExcess) {
			return true;
		}

		// In mining/dismantle sessions, mined materials are not excess during regular task progress;
		// minions keep them in their backpack inventory.
		if (session != null && session.isDismantle()) {
			return false;
		}

		// If session requires this item or it is a raw ingredient for synthesis, it is not excess
		if (session != null) {
			for (var task : session.getTasks()) {
				if (!task.isCompleted()) {
					Item req = task.getBlueprintBlock().getRequiredItem();
					if (req == item || MinionMobProcurementHelper.isSynthesisSource(item, req)) {
						return false;
					}
				}
			}
		}
		return true;
	}

	/**
	 * Checks if every slot in a minion inventory is occupied (no empty slots available).
	 */
	public static boolean isInventoryFull(SimpleInventory inv) {
		if (inv == null) return false;
		for (int i = 0; i < inv.size(); i++) {
			if (inv.getStack(i).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Determines whether an ItemStack represents a mined substrate or mineral byproduct that should
	 * be offloaded into storage blocks when a mining minion's inventory becomes full.
	 * Strictly preserves tools, weapons, armor, food, torches, lanterns, buckets, and command/grenade sticks.
	 */
	public static boolean isMinedMaterial(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return false;
		Item item = stack.getItem();
		if (item instanceof ToolItem) return false;
		if (item instanceof ArmorItem) return false;
		if (item instanceof SwordItem || item instanceof BowItem || item instanceof CrossbowItem || item instanceof TridentItem || item instanceof MaceItem) return false;
		if (item.getComponents().contains(DataComponentTypes.FOOD)) return false;
		if (item == Items.TORCH || item == Items.SOUL_TORCH || item == Items.LANTERN || item == Items.SOUL_LANTERN) return false;
		if (item == Items.WATER_BUCKET || item == Items.LAVA_BUCKET || item == Items.BUCKET) return false;
		if (item == com.example.item.ModItems.COMMAND_SCEPTER || item == com.example.item.ModItems.FROST_GRENADE_STICK || item == com.example.item.ModItems.TNT_STICK) return false;
		if (com.example.entity.custom.ModEquipmentCompat.isProtectedGear(stack)) return false;
		return true;
	}

	/**
	 * Safely resolves the inventory of any container block, seamlessly supporting single chests,
	 * double chests (via DoubleInventory), barrels, trapped chests, shulker boxes, hoppers, and droppers.
	 */
	public static Inventory getContainerInventory(ServerWorld world, BlockPos pos) {
		if (world == null || pos == null) return null;
		BlockState state = world.getBlockState(pos);
		Block block = state.getBlock();
		if (block instanceof ChestBlock chestBlock) {
			Inventory inv = ChestBlock.getInventory(chestBlock, state, world, pos, true);
			if (inv != null) {
				return inv;
			}
		}
		BlockEntity be = world.getBlockEntity(pos);
		if (!isAccessibleStorage(world, pos, be)) {
			return null;
		}
		if (isAllowedVanillaStorage(be) && be instanceof Inventory inv) {
			return inv;
		}
		return null;
	}

	/**
	 * Locates all available storage container blocks within the horizontal search radius across the full vertical world height.
	 * Excludes containers locked inside protected enemy/foreign barrier zones and deduplicates paired double chest positions.
	 */
	public static List<BlockPos> findNearbyStorageBlocks(ServerWorld world, BlockPos center, int horizontalRadius, UUID ownerUuid) {
		List<BlockPos> containers = new ArrayList<>();
		if (world == null || center == null) return containers;

		int minChunkX = (center.getX() - horizontalRadius) >> 4;
		int maxChunkX = (center.getX() + horizontalRadius) >> 4;
		int minChunkZ = (center.getZ() - horizontalRadius) >> 4;
		int maxChunkZ = (center.getZ() + horizontalRadius) >> 4;

		Set<BlockPos> visited = new HashSet<>();

		for (int cx = minChunkX; cx <= maxChunkX; cx++) {
			for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
				if (!world.isChunkLoaded(cx, cz)) continue;
				WorldChunk chunk = world.getWorldChunk(new BlockPos(cx << 4, center.getY(), cz << 4));
				if (chunk == null) continue;
				for (BlockEntity be : chunk.getBlockEntities().values()) {
					BlockPos pos = be.getPos();
					if (Math.abs(pos.getX() - center.getX()) <= horizontalRadius
						&& Math.abs(pos.getZ() - center.getZ()) <= horizontalRadius) {
						if (isAccessibleStorage(world, pos, be)) {
							if (visited.add(pos)) {
								if (ownerUuid != null && com.example.barrier.BarrierManager.getInstance().isPositionProtected(world, pos, ownerUuid)) {
									continue;
								}
								// If double chest, mark the other half visited to prevent redundant processing
								BlockState state = world.getBlockState(pos);
								if (state.getBlock() instanceof ChestBlock && state.contains(ChestBlock.CHEST_TYPE)) {
									ChestType chestType = state.get(ChestBlock.CHEST_TYPE);
									if (chestType != ChestType.SINGLE && state.contains(ChestBlock.FACING)) {
										Direction facing = state.get(ChestBlock.FACING);
										BlockPos otherHalf = (chestType == ChestType.LEFT)
											? pos.offset(facing.rotateYClockwise())
											: pos.offset(facing.rotateYCounterclockwise());
										visited.add(otherHalf);
									}
								}
								containers.add(pos.toImmutable());
							}
						}
					}
				}
			}
		}

		containers.sort((p1, p2) -> Double.compare(p1.getSquaredDistance(center), p2.getSquaredDistance(center)));
		return containers;
	}

	/**
	 * Deposits an item stack into a target container inventory:
	 * Pass 1: Merges into existing matching item stacks up to max stack size.
	 * Pass 2: Places remaining quantity into empty slots.
	 *
	 * @return True if at least one item was transferred.
	 */
	public static boolean depositStackIntoInventory(ItemStack stack, Inventory targetInv) {
		if (stack == null || stack.isEmpty() || targetInv == null) return false;
		boolean transferred = false;
		int maxStack = targetInv.getMaxCountPerStack();

		// Pass 1: Merge into existing matching stacks
		for (int i = 0; i < targetInv.size() && !stack.isEmpty(); i++) {
			ItemStack existing = targetInv.getStack(i);
			if (!existing.isEmpty() && ItemStack.areItemsAndComponentsEqual(existing, stack)) {
				int limit = Math.min(existing.getMaxCount(), maxStack);
				int space = limit - existing.getCount();
				if (space > 0) {
					int toMove = Math.min(space, stack.getCount());
					existing.increment(toMove);
					stack.decrement(toMove);
					transferred = true;
				}
			}
		}

		// Pass 2: Place into empty slots
		for (int i = 0; i < targetInv.size() && !stack.isEmpty(); i++) {
			ItemStack existing = targetInv.getStack(i);
			if (existing.isEmpty() && targetInv.isValid(i, stack)) {
				int limit = Math.min(stack.getMaxCount(), maxStack);
				int toMove = Math.min(limit, stack.getCount());
				targetInv.setStack(i, stack.split(toMove));
				transferred = true;
			}
		}

		if (transferred) {
			targetInv.markDirty();
		}
		return transferred;
	}

	/**
	 * Deposits a stack into nearby containers within range across all available storage blocks.
	 *
	 * @return The remaining stack that could not be deposited (or empty if fully stored).
	 */
	public static ItemStack depositStackIntoNearbyContainer(ItemStack stack, ServerWorld world, BlockPos searchCenter, ConstructionSession session, java.util.UUID ownerUuid) {
		if (stack.isEmpty() || world == null || searchCenter == null) {
			return stack;
		}

		List<BlockPos> storagePositions = findNearbyStorageBlocks(world, searchCenter, MinionHarvestingHelper.VILLAGE_CONTAINER_SEARCH_RADIUS, ownerUuid);
		for (BlockPos containerPos : storagePositions) {
			Inventory containerInv = getContainerInventory(world, containerPos);
			if (containerInv != null) {
				if (depositStackIntoInventory(stack, containerInv)) {
					containerInv.markDirty();
					world.playSound(null, containerPos, SoundEvents.BLOCK_CHEST_CLOSE, SoundCategory.BLOCKS, 0.6F, 1.0F);
					if (stack.isEmpty()) {
						return ItemStack.EMPTY;
					}
				}
			} else if (ModStorageCompat.depositStackIntoStorage(world, containerPos, stack)) {
				world.playSound(null, containerPos, SoundEvents.BLOCK_CHEST_CLOSE, SoundCategory.BLOCKS, 0.6F, 1.0F);
				if (stack.isEmpty()) {
					return ItemStack.EMPTY;
				}
			}
		}
		return stack;
	}

	/**
	 * Offloads mined materials from a mining minion's inventory into nearby storage blocks (chests, barrels, etc.).
	 * If no storage blocks exist or all nearby storage blocks are full, returns false so minion can drop items on the ground.
	 *
	 * @return True if at least one item was successfully stored into nearby storage blocks.
	 */
	public static boolean offloadMinedItemsToStorages(MinionEntity minion, ServerWorld world, ConstructionSession session) {
		if (minion == null || world == null) return false;
		SimpleInventory inv = minion.getInventory();
		UUID ownerUuid = minion.getOwnerUuid();
		if (ownerUuid == null && session != null) {
			ownerUuid = session.getOwnerUuid();
		}

		List<BlockPos> storagePositions = findNearbyStorageBlocks(world, minion.getBlockPos(), MinionHarvestingHelper.VILLAGE_CONTAINER_SEARCH_RADIUS, ownerUuid);
		if (storagePositions.isEmpty()) {
			return false;
		}

		boolean anyDeposited = false;
		BlockPos lastContainerPos = null;

		for (BlockPos containerPos : storagePositions) {
			Inventory containerInv = getContainerInventory(world, containerPos);
			if (containerInv != null) {
				boolean containerModified = false;
				for (int slot = 0; slot < inv.size(); slot++) {
					ItemStack stack = inv.getStack(slot);
					if (stack.isEmpty() || !isMinedMaterial(stack)) continue;

					if (depositStackIntoInventory(stack, containerInv)) {
						anyDeposited = true;
						containerModified = true;
						lastContainerPos = containerPos;
						if (stack.isEmpty()) {
							inv.setStack(slot, ItemStack.EMPTY);
						}
					}
				}

				if (containerModified) {
					containerInv.markDirty();
					inv.markDirty();
				}
			} else if (ModStorageCompat.findItemStorage(world, containerPos) != null) {
				boolean containerModified = false;
				for (int slot = 0; slot < inv.size(); slot++) {
					ItemStack stack = inv.getStack(slot);
					if (stack.isEmpty() || !isMinedMaterial(stack)) continue;

					if (ModStorageCompat.depositStackIntoStorage(world, containerPos, stack)) {
						anyDeposited = true;
						containerModified = true;
						lastContainerPos = containerPos;
						if (stack.isEmpty()) {
							inv.setStack(slot, ItemStack.EMPTY);
						}
					}
				}
				if (containerModified) {
					inv.markDirty();
				}
			}
		}

		if (anyDeposited && lastContainerPos != null) {
			inv.markDirty();
			world.playSound(null, lastContainerPos, SoundEvents.BLOCK_CHEST_CLOSE, SoundCategory.BLOCKS, 0.8F, 1.0F);
			world.spawnParticles(ParticleTypes.HAPPY_VILLAGER, lastContainerPos.getX() + 0.5D, lastContainerPos.getY() + 0.8D, lastContainerPos.getZ() + 0.5D, 5, 0.2D, 0.2D, 0.2D, 0.02D);
		}

		return anyDeposited;
	}

	public static void giveOrDropItem(MinionEntity minion, ItemStack stack) {
		if (stack.isEmpty()) return;
		ItemStack leftover = minion.getInventory().addStack(stack);
		if (!leftover.isEmpty()) {
			minion.dropStack(leftover);
		}
	}

	public static boolean hasItemInInventory(MinionEntity minion, Item item) {
		SimpleInventory inv = minion.getInventory();
		for (int i = 0; i < inv.size(); i++) {
			ItemStack stack = inv.getStack(i);
			if (!stack.isEmpty() && stack.isOf(item)) {
				return true;
			}
		}
		return false;
	}

	public static int countItemInInventory(SimpleInventory inv, Item item) {
		int count = 0;
		for (int i = 0; i < inv.size(); i++) {
			ItemStack stack = inv.getStack(i);
			if (!stack.isEmpty() && stack.isOf(item)) {
				count += stack.getCount();
			}
		}
		return count;
	}

	public static int countItemInInventory(SimpleInventory inv, net.minecraft.registry.tag.TagKey<Item> tag) {
		int count = 0;
		for (int i = 0; i < inv.size(); i++) {
			ItemStack stack = inv.getStack(i);
			if (!stack.isEmpty() && stack.isIn(tag)) {
				count += stack.getCount();
			}
		}
		return count;
	}

	public static void consumeItemFromInventory(SimpleInventory inv, Item item, int amount) {
		for (int i = 0; i < inv.size() && amount > 0; i++) {
			ItemStack stack = inv.getStack(i);
			if (!stack.isEmpty() && stack.isOf(item)) {
				int consumed = Math.min(stack.getCount(), amount);
				stack.decrement(consumed);
				amount -= consumed;
			}
		}
		inv.markDirty();
	}

	public static void consumeItemFromInventory(SimpleInventory inv, net.minecraft.registry.tag.TagKey<Item> tag, int amount) {
		for (int i = 0; i < inv.size() && amount > 0; i++) {
			ItemStack stack = inv.getStack(i);
			if (!stack.isEmpty() && stack.isIn(tag)) {
				int consumed = Math.min(stack.getCount(), amount);
				stack.decrement(consumed);
				amount -= consumed;
			}
		}
		inv.markDirty();
	}

	static Item findItemInInventory(SimpleInventory inv, net.minecraft.registry.tag.TagKey<Item> tag) {
		for (int i = 0; i < inv.size(); i++) {
			ItemStack stack = inv.getStack(i);
			if (!stack.isEmpty() && stack.isIn(tag)) {
				return stack.getItem();
			}
		}
		return null;
	}

	static int countPlanksInInventory(SimpleInventory inv) {
		int count = 0;
		for (int i = 0; i < inv.size(); i++) {
			ItemStack s = inv.getStack(i);
			if (!s.isEmpty() && MinionWorldGatheringHelper.isPlanksItem(s.getItem())) {
				count += s.getCount();
			}
		}
		return count;
	}

	static void consumePlanks(SimpleInventory inv, int count) {
		int remaining = count;
		for (int i = 0; i < inv.size() && remaining > 0; i++) {
			ItemStack s = inv.getStack(i);
			if (!s.isEmpty() && MinionWorldGatheringHelper.isPlanksItem(s.getItem())) {
				int consumed = Math.min(remaining, s.getCount());
				s.decrement(consumed);
				remaining -= consumed;
				if (s.isEmpty()) {
					inv.setStack(i, ItemStack.EMPTY);
				}
			}
		}
		inv.markDirty();
	}

	public static void maintainInventoryHygiene(MinionEntity minion, ServerWorld world, ConstructionSession session) {
		if (minion == null || world == null) return;
		SimpleInventory inv = minion.getInventory();

		int emptySlots = 0;
		for (int i = 0; i < inv.size(); i++) {
			if (inv.getStack(i).isEmpty()) {
				emptySlots++;
			}
		}

		// If minion has plenty of space (3 or more empty slots), hygiene check passes
		if (emptySlots >= 3) {
			return;
		}

		// Find nearby storage container (vanilla chest/barrel or modded Fabric Transfer API storage)
		BlockPos containerPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 32, Blocks.CHEST);
		if (containerPos == null) {
			containerPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 32, Blocks.BARREL);
		}
		if (containerPos == null) {
			List<BlockPos> moddedStorages = findNearbyStorageBlocks(world, minion.getBlockPos(), 32, minion.getOwnerUuid());
			if (!moddedStorages.isEmpty()) {
				containerPos = moddedStorages.get(0);
			}
		}
		if (containerPos == null) {
			return;
		}

		net.minecraft.block.entity.BlockEntity be = world.getBlockEntity(containerPos);
		if (be instanceof net.minecraft.inventory.Inventory targetInv) {
			for (int i = 0; i < inv.size(); i++) {
				ItemStack stack = inv.getStack(i);
				if (stack.isEmpty()) continue;
				Item item = stack.getItem();

				// Never deposit equipped tools, weapons, or armor (vanilla or modded)
				if (item instanceof ToolItem || item instanceof ArmorItem || com.example.entity.custom.ModEquipmentCompat.isProtectedGear(stack)) {
					continue;
				}

				// Check if item is non-essential byproduct (excess seeds, saplings, cobblestone, dirt, rotten flesh)
				boolean isByproduct = item == Items.WHEAT_SEEDS || item == Items.BEETROOT_SEEDS
					|| item == Items.PUMPKIN_SEEDS || item == Items.MELON_SEEDS
					|| item == Items.ROTTEN_FLESH || item == Items.STRING
					|| item.getDefaultStack().isIn(ItemTags.SAPLINGS);

				// Excess building materials beyond 64
				if (isByproduct || countItemInInventory(inv, item) > 64) {
					ItemStack toTransfer = stack.copy();
					for (int t = 0; t < targetInv.size() && !toTransfer.isEmpty(); t++) {
						ItemStack targetStack = targetInv.getStack(t);
						if (targetStack.isEmpty()) {
							targetInv.setStack(t, toTransfer);
							toTransfer = ItemStack.EMPTY;
						} else if (ItemStack.areItemsAndComponentsEqual(targetStack, toTransfer)) {
							int space = targetStack.getMaxCount() - targetStack.getCount();
							int transferAmt = Math.min(space, toTransfer.getCount());
							if (transferAmt > 0) {
								targetStack.increment(transferAmt);
								toTransfer.decrement(transferAmt);
							}
						}
					}
					inv.setStack(i, toTransfer);
				}
			}
			targetInv.markDirty();
			world.playSound(null, containerPos, SoundEvents.BLOCK_CHEST_CLOSE, SoundCategory.BLOCKS, 0.5F, 1.0F);
		} else if (ModStorageCompat.isModdedStorage(world, containerPos, be)) {
			boolean transferredAny = false;
			for (int i = 0; i < inv.size(); i++) {
				ItemStack stack = inv.getStack(i);
				if (stack.isEmpty()) continue;
				Item item = stack.getItem();

				if (item instanceof ToolItem || item instanceof ArmorItem || com.example.entity.custom.ModEquipmentCompat.isProtectedGear(stack)) {
					continue;
				}

				boolean isByproduct = item == Items.WHEAT_SEEDS || item == Items.BEETROOT_SEEDS
					|| item == Items.PUMPKIN_SEEDS || item == Items.MELON_SEEDS
					|| item == Items.ROTTEN_FLESH || item == Items.STRING
					|| item.getDefaultStack().isIn(ItemTags.SAPLINGS);

				if (isByproduct || countItemInInventory(inv, item) > 64) {
					if (ModStorageCompat.depositStackIntoStorage(world, containerPos, stack)) {
						transferredAny = true;
						if (stack.isEmpty()) {
							inv.setStack(i, ItemStack.EMPTY);
						}
					}
				}
			}
			if (transferredAny) {
				inv.markDirty();
				world.playSound(null, containerPos, SoundEvents.BLOCK_CHEST_CLOSE, SoundCategory.BLOCKS, 0.5F, 1.0F);
			}
		}
	}
}
