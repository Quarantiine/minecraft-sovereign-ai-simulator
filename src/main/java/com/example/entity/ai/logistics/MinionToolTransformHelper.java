package com.example.entity.ai.logistics;

import com.example.construction.ConstructionSession;
import com.example.entity.custom.MinionEntity;
import com.example.entity.custom.ModEquipmentCompat;
import com.google.common.collect.BiMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.Oxidizable;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.AxeItem;
import net.minecraft.item.BlockItem;
import net.minecraft.item.HoeItem;
import net.minecraft.item.HoneycombItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.ShearsItem;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

/**
 * Handles in-world tool-driven block transformations for Builder minions in Survival mode:
 * <ul>
 *   <li><b>Axe stripping</b>: raw logs/wood/stems/hyphae/bamboo (vanilla &amp; modded {@code stripped_*}) &rarr; stripped variants</li>
 *   <li><b>Axe copper scraping &amp; de-waxing</b>: oxidized/waxed copper &rarr; cleaner/unwaxed copper</li>
 *   <li><b>Honeycomb waxing</b>: unwaxed copper + Honeycomb &rarr; waxed copper</li>
 *   <li><b>Shears carving</b>: Pumpkin &rarr; Carved Pumpkin (+4 Pumpkin Seeds)</li>
 *   <li><b>Hoe de-coarsing</b>: Coarse Dirt / Rooted Dirt &rarr; Dirt (+1 Hanging Roots)</li>
 * </ul>
 */
public final class MinionToolTransformHelper {

	private static final ThreadLocal<Set<Item>> ACTIVE_TRANSFORMS = ThreadLocal.withInitial(java.util.HashSet::new);

	private MinionToolTransformHelper() {
	}

	/**
	 * Pure path helper resolving {@code stripped_<base>} &rarr; {@code <base>}, or {@code null} if not stripped.
	 */
	public static String resolveStrippedBasePath(String path) {
		if (path == null || !path.startsWith("stripped_") || path.length() <= "stripped_".length()) {
			return null;
		}
		return path.substring("stripped_".length());
	}

	/**
	 * Pure wood-family guard ensuring {@code resolveStrippedSourceItem} only treats real wood/log/stem/hyphae/bamboo
	 * blocks as axe-strippable (avoiding false positives on unrelated modded {@code stripped_*} blocks).
	 */
	public static boolean isLikelyStrippableWoodPath(String basePath) {
		if (basePath == null || basePath.isEmpty()) {
			return false;
		}
		return basePath.equals("bamboo_block")
			|| basePath.endsWith("_bamboo_block")
			|| basePath.endsWith("_log")
			|| basePath.endsWith("_wood")
			|| basePath.endsWith("_stem")
			|| basePath.endsWith("_hyphae");
	}

	/**
	 * Resolves the raw unstripped {@link Item} for a {@code stripped_*} wood/log/stem/hyphae/bamboo block item
	 * (vanilla or modded), or {@code null}.
	 */
	public static Item resolveStrippedSourceItem(Item targetItem) {
		if (!(targetItem instanceof BlockItem blockItem)) {
			return null;
		}
		Block targetBlock = blockItem.getBlock();
		if (targetBlock == null) {
			return null;
		}
		Identifier id = Registries.BLOCK.getId(targetBlock);
		if (id == null) {
			return null;
		}
		String basePath = resolveStrippedBasePath(id.getPath());
		if (basePath == null) {
			return null;
		}
		Block baseBlock = Registries.BLOCK.getOrEmpty(Identifier.of(id.getNamespace(), basePath)).orElse(null);
		if (baseBlock == null || baseBlock == Blocks.AIR) {
			return null;
		}
		if (!isLikelyStrippableWoodPath(basePath)) {
			try {
				if (!baseBlock.getDefaultState().isIn(BlockTags.LOGS) && !targetBlock.getDefaultState().isIn(BlockTags.LOGS)) {
					return null;
				}
			} catch (Throwable ignored) {
				return null;
			}
		}
		Item baseItem = baseBlock.asItem();
		return (baseItem != null && baseItem != Items.AIR && baseItem != targetItem) ? baseItem : null;
	}

	/**
	 * Returns true for items that are strictly produced via tool transforms (stripped wood/logs/stems/hyphae/bamboo
	 * and carved pumpkins) rather than generic blocks that merely happen to have an alternate tool source (like dirt or copper).
	 */
	public static boolean isStrictToolTransformIngredient(Item targetItem) {
		if (targetItem == null || targetItem == Items.AIR) {
			return false;
		}
		return targetItem == Items.CARVED_PUMPKIN || resolveStrippedSourceItem(targetItem) != null;
	}

	/**
	 * Pure path helper resolving a 6-sided wood/hyphae block to its underlying log/stem precursor
	 * (e.g. {@code oak_wood -> oak_log}, {@code crimson_hyphae -> crimson_stem}), or {@code null}.
	 */
	public static String resolveWoodLogPrecursorPath(String path) {
		if (path == null || path.isEmpty()) {
			return null;
		}
		if (path.endsWith("_wood") && path.length() > "_wood".length()) {
			return path.substring(0, path.length() - "_wood".length()) + "_log";
		}
		if (path.endsWith("_hyphae") && path.length() > "_hyphae".length()) {
			return path.substring(0, path.length() - "_hyphae".length()) + "_stem";
		}
		return null;
	}

	/**
	 * Resolves the underlying raw log/stem item for a wood/hyphae block (e.g. {@code OAK_WOOD -> OAK_LOG}), or {@code null}.
	 */
	public static Item resolveWoodLogPrecursorItem(Item sourceItem) {
		if (!(sourceItem instanceof BlockItem blockItem)) {
			return null;
		}
		Block block = blockItem.getBlock();
		if (block == null) {
			return null;
		}
		Identifier id = Registries.BLOCK.getId(block);
		if (id == null) {
			return null;
		}
		String precursorPath = resolveWoodLogPrecursorPath(id.getPath());
		if (precursorPath == null) {
			return null;
		}
		Block precursorBlock = Registries.BLOCK.getOrEmpty(Identifier.of(id.getNamespace(), precursorPath)).orElse(null);
		if (precursorBlock == null || precursorBlock == Blocks.AIR) {
			return null;
		}
		Item precursorItem = precursorBlock.asItem();
		return (precursorItem != null && precursorItem != Items.AIR && precursorItem != sourceItem) ? precursorItem : null;
	}

	/**
	 * Returns true if {@code targetItem} can be produced via an in-world tool interaction
	 * (Axe stripping, Shears carving, Axe copper scraping/de-waxing, Honeycomb waxing, or Hoe de-coarsing).
	 */
	public static boolean isToolTransformableItem(Item targetItem) {
		return !getToolTransformSourceItems(targetItem).isEmpty();
	}

	/**
	 * Returns all raw source items that can be tool-transformed into {@code targetItem}.
	 * Used by ingredient scavenging, tree harvesting, and inventory hygiene protection.
	 */
	public static List<Item> getToolTransformSourceItems(Item targetItem) {
		if (targetItem == null || targetItem == Items.AIR) {
			return Collections.emptyList();
		}
		Set<Item> sources = new LinkedHashSet<>();

		// 1. Axe-stripped logs / wood / stems / hyphae / bamboo (vanilla & modded)
		Item strippedSource = resolveStrippedSourceItem(targetItem);
		if (strippedSource != null) {
			sources.add(strippedSource);
			Item logPrecursor = resolveWoodLogPrecursorItem(strippedSource);
			if (logPrecursor != null) {
				sources.add(logPrecursor);
			}
		}

		// 2. Shears-carved pumpkin
		if (targetItem == Items.CARVED_PUMPKIN) {
			sources.add(Items.PUMPKIN);
		}

		// 3. Hoe de-coarsing coarse/rooted dirt -> dirt
		if (targetItem == Items.DIRT) {
			sources.add(Items.COARSE_DIRT);
			sources.add(Items.ROOTED_DIRT);
		}

		// 4. Copper scraping (oxidized -> cleaner), de-waxing (waxed -> unwaxed), and waxing (unwaxed + honeycomb -> waxed)
		if (targetItem instanceof BlockItem blockItem && blockItem.getBlock() != null) {
			Block targetBlock = blockItem.getBlock();
			try {
				BiMap<Block, Block> unwaxedToWaxed = HoneycombItem.UNWAXED_TO_WAXED_BLOCKS.get();
				if (unwaxedToWaxed != null) {
					Block waxedVariant = unwaxedToWaxed.get(targetBlock);
					if (waxedVariant != null && waxedVariant.asItem() != Items.AIR) {
						sources.add(waxedVariant.asItem());
					}
				}
				BiMap<Block, Block> waxedToUnwaxed = HoneycombItem.WAXED_TO_UNWAXED_BLOCKS.get();
				if (waxedToUnwaxed != null) {
					Block unwaxedVariant = waxedToUnwaxed.get(targetBlock);
					if (unwaxedVariant != null && unwaxedVariant.asItem() != Items.AIR) {
						sources.add(unwaxedVariant.asItem());
						sources.add(Items.HONEYCOMB);
					}
				}
				Block cursor = targetBlock;
				for (int stage = 0; stage < 3; stage++) {
					Optional<Block> moreOxidized = Oxidizable.getIncreasedOxidationBlock(cursor);
					if (moreOxidized.isEmpty()) {
						break;
					}
					cursor = moreOxidized.get();
					Item oxItem = cursor.asItem();
					if (oxItem != null && oxItem != Items.AIR) {
						sources.add(oxItem);
					}
				}
			} catch (Throwable ignored) {}
		}

		return sources.isEmpty() ? Collections.emptyList() : new ArrayList<>(sources);
	}

	/**
	 * Attempts to produce at least 1 {@code targetItem} in {@code minion}'s inventory by applying the
	 * appropriate Survival tool (Axe, Shears, Hoe, or Honeycomb) to a raw source block from the minion's
	 * backpack, nearby unlocked chests, or allied minions.
	 */
	public static boolean tryTransformBlockWithTool(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		return tryTransformBlockWithTool(minion, world, targetItem, session, 1);
	}

	/**
	 * Attempts to ensure at least {@code minDesiredCount} of {@code targetItem} are present in {@code minion}'s
	 * inventory via repeated in-world tool transformations (e.g. stripping 4 logs for stripped wood or 6 for hanging signs).
	 */
	public static boolean tryTransformBlockWithTool(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session,
		int minDesiredCount
	) {
		if (minion == null || world == null || targetItem == null || targetItem == Items.AIR) {
			return false;
		}
		int desired = Math.max(1, minDesiredCount);
		SimpleInventory inv = minion.getInventory();
		if (MinionInventoryStorageHelper.countItemInInventory(inv, targetItem) >= desired) {
			return true;
		}
		Set<Item> active = ACTIVE_TRANSFORMS.get();
		if (!active.add(targetItem)) {
			return false;
		}
		try {
			int safetyCap = Math.min(64, desired - MinionInventoryStorageHelper.countItemInInventory(inv, targetItem));
			for (int step = 0; step < safetyCap && MinionInventoryStorageHelper.countItemInInventory(inv, targetItem) < desired; step++) {
				int before = MinionInventoryStorageHelper.countItemInInventory(inv, targetItem);
				int remainingNeeded = Math.max(1, desired - before);
				if (!tryTransformBlockWithToolInternal(minion, world, targetItem, session, inv, remainingNeeded)) {
					break;
				}
				if (MinionInventoryStorageHelper.countItemInInventory(inv, targetItem) <= before) {
					break;
				}
			}
			return MinionInventoryStorageHelper.countItemInInventory(inv, targetItem) >= desired;
		} finally {
			active.remove(targetItem);
		}
	}

	private static boolean tryTransformBlockWithToolInternal(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session,
		SimpleInventory inv,
		int remainingNeeded
	) {
		int pullHint = Math.min(16, Math.max(1, remainingNeeded));
		// 1. Axe stripping: raw log / wood / stem / hyphae / bamboo -> stripped_*
		// Check required tool BEFORE pulling from chests, requesting from allies, or crafting intermediate wood.
		Item strippedSource = resolveStrippedSourceItem(targetItem);
		if (strippedSource != null) {
			if (MinionToolCraftingHelper.ensureTool(minion, world, AxeItem.class, session)
				&& ensureSourceItemAvailable(minion, world, strippedSource, session, targetItem, 1, pullHint, true)
				&& MinionInventoryStorageHelper.countItemInInventory(inv, strippedSource) > 0) {
				ensureRoomForOutputItem(minion, world, targetItem, strippedSource, session);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, strippedSource, 1);
				MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(targetItem, 1));
				damageEquippedToolAndPlayFeedback(minion, world, AxeItem.class, 1, SoundEvents.ITEM_AXE_STRIP);
				return true;
			}
		}

		// 2. Shears carving: Pumpkin -> Carved Pumpkin (+4 Pumpkin Seeds)
		if (targetItem == Items.CARVED_PUMPKIN) {
			if (MinionToolCraftingHelper.ensureTool(minion, world, ShearsItem.class, session)
				&& ensureSourceItemAvailable(minion, world, Items.PUMPKIN, session, targetItem, 1, pullHint, false)) {
				ensureRoomForOutputItem(minion, world, Items.CARVED_PUMPKIN, Items.PUMPKIN, session);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.PUMPKIN, 1);
				MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(Items.CARVED_PUMPKIN, 1));
				MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(Items.PUMPKIN_SEEDS, 4));
				damageEquippedToolAndPlayFeedback(minion, world, ShearsItem.class, 1, SoundEvents.BLOCK_PUMPKIN_CARVE);
				return true;
			}
		}

		// 3. Copper Axe scraping / de-waxing & Honeycomb waxing
		if (targetItem instanceof BlockItem blockItem && blockItem.getBlock() != null) {
			Block targetBlock = blockItem.getBlock();
			try {
				// 3a. Waxed -> Unwaxed with Axe
				BiMap<Block, Block> unwaxedToWaxed = HoneycombItem.UNWAXED_TO_WAXED_BLOCKS.get();
				if (unwaxedToWaxed != null) {
					Block waxedBlock = unwaxedToWaxed.get(targetBlock);
					if (waxedBlock != null && waxedBlock.asItem() != Items.AIR) {
						Item waxedItem = waxedBlock.asItem();
						if (MinionToolCraftingHelper.ensureTool(minion, world, AxeItem.class, session)
							&& ensureSourceItemAvailable(minion, world, waxedItem, session, targetItem, 1, pullHint, false)) {
							ensureRoomForOutputItem(minion, world, targetItem, waxedItem, session);
							MinionInventoryStorageHelper.consumeItemFromInventory(inv, waxedItem, 1);
							MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(targetItem, 1));
							damageEquippedToolAndPlayFeedback(minion, world, AxeItem.class, 1, SoundEvents.ITEM_AXE_WAX_OFF);
							return true;
						}
					}
				}

				// 3b. Higher oxidation copper -> cleaner copper with Axe (1 durability per scrape stage)
				Block cursor = targetBlock;
				for (int stages = 1; stages <= 3; stages++) {
					Optional<Block> moreOxidized = Oxidizable.getIncreasedOxidationBlock(cursor);
					if (moreOxidized.isEmpty()) {
						break;
					}
					cursor = moreOxidized.get();
					Item oxItem = cursor.asItem();
					if (oxItem != null && oxItem != Items.AIR
						&& MinionToolCraftingHelper.ensureTool(minion, world, AxeItem.class, session)
						&& ensureSourceItemAvailable(minion, world, oxItem, session, targetItem, 1, pullHint, false)) {
						ensureRoomForOutputItem(minion, world, targetItem, oxItem, session);
						MinionInventoryStorageHelper.consumeItemFromInventory(inv, oxItem, 1);
						MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(targetItem, 1));
						damageEquippedToolAndPlayFeedback(minion, world, AxeItem.class, stages, SoundEvents.ITEM_AXE_SCRAPE);
						return true;
					}
				}

				// 3c. Unwaxed + Honeycomb -> Waxed
				BiMap<Block, Block> waxedToUnwaxed = HoneycombItem.WAXED_TO_UNWAXED_BLOCKS.get();
				if (waxedToUnwaxed != null) {
					Block unwaxedBlock = waxedToUnwaxed.get(targetBlock);
					if (unwaxedBlock != null && unwaxedBlock.asItem() != Items.AIR) {
						Item unwaxedItem = unwaxedBlock.asItem();
						if (ensureSourceItemAvailable(minion, world, unwaxedItem, session, targetItem, 1, pullHint, true)
							&& ensureSourceItemAvailable(minion, world, Items.HONEYCOMB, session, targetItem, 1, pullHint, false)) {
							ensureRoomForOutputItem(minion, world, targetItem, unwaxedItem, session);
							MinionInventoryStorageHelper.consumeItemFromInventory(inv, unwaxedItem, 1);
							MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.HONEYCOMB, 1);
							MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(targetItem, 1));
							minion.swingHand(Hand.MAIN_HAND);
							world.playSound(null, minion.getBlockPos(), SoundEvents.ITEM_HONEYCOMB_WAX_ON, SoundCategory.BLOCKS, 1.0F, 1.0F);
							return true;
						}
					}
				}
			} catch (Throwable ignored) {}
		}

		// 4. Hoe de-coarsing: Coarse Dirt / Rooted Dirt -> Dirt (from backpack or unlocked chests)
		if (targetItem == Items.DIRT) {
			if (MinionToolCraftingHelper.ensureTool(minion, world, HoeItem.class, session)) {
				Item sourceDirt = null;
				if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COARSE_DIRT) > 0) {
					sourceDirt = Items.COARSE_DIRT;
				} else if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.ROOTED_DIRT) > 0) {
					sourceDirt = Items.ROOTED_DIRT;
				} else if (pullSourceFromUnlockedContainers(minion, world, Items.COARSE_DIRT, session, Items.DIRT, pullHint)) {
					sourceDirt = Items.COARSE_DIRT;
				} else if (pullSourceFromUnlockedContainers(minion, world, Items.ROOTED_DIRT, session, Items.DIRT, pullHint)) {
					sourceDirt = Items.ROOTED_DIRT;
				}
				if (sourceDirt != null) {
					ensureRoomForOutputItem(minion, world, Items.DIRT, sourceDirt, session);
					MinionInventoryStorageHelper.consumeItemFromInventory(inv, sourceDirt, 1);
					MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(Items.DIRT, 1));
					if (sourceDirt == Items.ROOTED_DIRT) {
						MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(Items.HANGING_ROOTS, 1));
					}
					damageEquippedToolAndPlayFeedback(minion, world, HoeItem.class, 1, SoundEvents.ITEM_HOE_TILL);
					return true;
				}
			}
		}

		return false;
	}

	/**
	 * Ensures at least {@code minNeeded} of {@code sourceItem} is present in {@code minion}'s inventory by checking
	 * backpack, nearby unlocked storage containers (single chests, both halves of double chests, barrels, shulkers,
	 * modded storage around both minion and blueprint anchor), allied minions, or chest-backed intermediate crafting
	 * (e.g. pulling Oak Logs from chest -> crafting Oak Wood -> stripping to Stripped Oak Wood).
	 */
	private static boolean ensureSourceItemAvailable(
		MinionEntity minion,
		ServerWorld world,
		Item sourceItem,
		ConstructionSession session,
		Item eventualTarget,
		int minNeeded,
		int pullDesired,
		boolean allowRecipeCrafting
	) {
		SimpleInventory inv = minion.getInventory();
		if (MinionInventoryStorageHelper.countItemInInventory(inv, sourceItem) >= minNeeded) {
			return true;
		}
		if (pullSourceFromUnlockedContainers(minion, world, sourceItem, session, eventualTarget, Math.max(minNeeded, pullDesired))) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, sourceItem) >= minNeeded) {
				return true;
			}
		}
		if (MinionLogisticsHelper.requestItemFromAllies(minion, world, sourceItem)) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, sourceItem) >= minNeeded) {
				return true;
			}
		}
		if (allowRecipeCrafting) {
			// Try crafting directly from existing backpack contents first
			if (ModRecipeCraftHelper.tryCraftViaRecipeManager(minion, world, sourceItem, session)
				&& MinionInventoryStorageHelper.countItemInInventory(inv, sourceItem) >= minNeeded) {
				return true;
			}
			// Pull intermediate recipe ingredients from unlocked chests (e.g. OAK_LOG for OAK_WOOD) and retry crafting
			Set<Item> precursorIngredients = new LinkedHashSet<>();
			Item woodLogPrecursor = resolveWoodLogPrecursorItem(sourceItem);
			if (woodLogPrecursor != null) {
				precursorIngredients.add(woodLogPrecursor);
			}
			precursorIngredients.addAll(ModRecipeCraftHelper.getRecipeManagerIngredients(world, sourceItem));
			boolean pulledAnyPrecursor = false;
			for (Item precursor : precursorIngredients) {
				if (precursor == null || precursor == Items.AIR || precursor == sourceItem || precursor == eventualTarget) {
					continue;
				}
				int precursorNeeded = (precursor == woodLogPrecursor) ? 4 : 4;
				if (MinionInventoryStorageHelper.countItemInInventory(inv, precursor) < precursorNeeded) {
					if (pullSourceFromUnlockedContainers(minion, world, precursor, session, sourceItem, precursorNeeded)) {
						pulledAnyPrecursor = true;
					}
				}
			}
			if (pulledAnyPrecursor
				&& ModRecipeCraftHelper.tryCraftViaRecipeManager(minion, world, sourceItem, session)
				&& MinionInventoryStorageHelper.countItemInInventory(inv, sourceItem) >= minNeeded) {
				return true;
			}
		}
		return MinionInventoryStorageHelper.countItemInInventory(inv, sourceItem) >= minNeeded;
	}

	private static boolean pullSourceFromUnlockedContainers(
		MinionEntity minion,
		ServerWorld world,
		Item sourceItem,
		ConstructionSession session,
		Item eventualTarget,
		int minNeeded
	) {
		SimpleInventory minionInv = minion.getInventory();
		if (MinionInventoryStorageHelper.isInventoryFull(minionInv) && !hasPartialStackRoom(minionInv, sourceItem)) {
			MinionInventoryStorageHelper.checkAndDepositExcessMaterials(minion, world, session, false);
		}
		int emptySlots = countEmptySlots(minionInv);
		boolean hasTargetRoom = eventualTarget != null && hasPartialStackRoom(minionInv, eventualTarget);
		boolean hasSourceRoom = hasPartialStackRoom(minionInv, sourceItem);
		// If backpack has only 1 empty slot and no existing stack for source/target, pull exact 1
		// so consuming the source immediately frees that slot for the transformed output instead of dropping it.
		// Otherwise pull only the exact minNeeded count requested by the transform step (never over-draining chests).
		int desiredBatch = (emptySlots <= 1 && !hasTargetRoom && !hasSourceRoom)
			? 1
			: Math.min(16, Math.max(1, minNeeded));

		Set<BlockPos> storages = new LinkedHashSet<>(
			MinionInventoryStorageHelper.findNearbyStorageBlocks(
				world,
				minion.getBlockPos(),
				MinionHarvestingHelper.VILLAGE_CONTAINER_SEARCH_RADIUS,
				minion.getOwnerUuid()
			)
		);
		if (session != null && session.getAnchorPos() != null) {
			storages.addAll(
				MinionInventoryStorageHelper.findNearbyStorageBlocks(
					world,
					session.getAnchorPos(),
					MinionHarvestingHelper.VILLAGE_CONTAINER_SEARCH_RADIUS,
					minion.getOwnerUuid()
				)
			);
		}

		int pulledTotal = 0;
		for (BlockPos pos : storages) {
			if (pulledTotal >= desiredBatch) {
				break;
			}
			int remainingWant = desiredBatch - pulledTotal;
			// getContainerInventory resolves full 54-slot DoubleInventory for double chests and respects locked storage
			Inventory containerInv = MinionInventoryStorageHelper.getContainerInventory(world, pos);
			if (containerInv != null) {
				boolean tookFromThisChest = false;
				for (int i = 0; i < containerInv.size() && remainingWant > 0; i++) {
					ItemStack stack = containerInv.getStack(i);
					if (!stack.isEmpty() && stack.isOf(sourceItem)) {
						int cap = Math.min(remainingWant, Math.min(stack.getCount(), stack.getMaxCount()));
						ItemStack probe = new ItemStack(sourceItem, cap);
						ItemStack remainder = minionInv.addStack(probe);
						int transferred = cap - remainder.getCount();
						if (transferred > 0) {
							containerInv.removeStack(i, transferred);
							containerInv.markDirty();
							minionInv.markDirty();
							pulledTotal += transferred;
							remainingWant -= transferred;
							tookFromThisChest = true;
						}
					}
				}
				if (tookFromThisChest) {
					world.playSound(null, pos, SoundEvents.BLOCK_CHEST_OPEN, SoundCategory.BLOCKS, 0.5F, 1.2F);
				}
			} else {
				BlockEntity be = world.getBlockEntity(pos);
				if (MinionInventoryStorageHelper.isAccessibleStorage(world, pos, be)
					&& ModStorageCompat.isModdedStorage(world, pos, be)) {
					int cap = Math.min(remainingWant, sourceItem.getMaxCount());
					ItemStack extracted = ModStorageCompat.extractItemFromStorage(world, pos, sourceItem, cap);
					if (!extracted.isEmpty()) {
						pulledTotal += extracted.getCount();
						MinionInventoryStorageHelper.giveOrDropItem(minion, extracted);
						world.playSound(null, pos, SoundEvents.BLOCK_CHEST_OPEN, SoundCategory.BLOCKS, 0.5F, 1.2F);
					}
				}
			}
		}
		return pulledTotal > 0;
	}

	private static void ensureRoomForOutputItem(
		MinionEntity minion,
		ServerWorld world,
		Item outputItem,
		Item consumedSourceItem,
		ConstructionSession session
	) {
		SimpleInventory inv = minion.getInventory();
		if (countEmptySlots(inv) > 0 || hasPartialStackRoom(inv, outputItem)) {
			return;
		}
		// If consuming 1 unit of consumedSourceItem empties its slot, room will open automatically
		for (int i = 0; i < inv.size(); i++) {
			ItemStack s = inv.getStack(i);
			if (!s.isEmpty() && s.isOf(consumedSourceItem) && s.getCount() == 1) {
				return;
			}
		}
		MinionInventoryStorageHelper.checkAndDepositExcessMaterials(minion, world, session, false);
	}

	private static int countEmptySlots(SimpleInventory inv) {
		int empty = 0;
		for (int i = 0; i < inv.size(); i++) {
			if (inv.getStack(i).isEmpty()) {
				empty++;
			}
		}
		return empty;
	}

	private static boolean hasPartialStackRoom(SimpleInventory inv, Item item) {
		for (int i = 0; i < inv.size(); i++) {
			ItemStack s = inv.getStack(i);
			if (!s.isEmpty() && s.isOf(item) && s.getCount() < s.getMaxCount()) {
				return true;
			}
		}
		return false;
	}

	private static void damageEquippedToolAndPlayFeedback(
		MinionEntity minion,
		ServerWorld world,
		Class<?> toolClass,
		int damageAmount,
		SoundEvent sound
	) {
		ItemStack held = minion.getMainHandStack();
		if (ModEquipmentCompat.matchesToolClass(held, toolClass) && held.isDamageable()) {
			held.damage(Math.max(1, damageAmount), minion, EquipmentSlot.MAINHAND);
		}
		minion.swingHand(Hand.MAIN_HAND);
		world.playSound(null, minion.getBlockPos(), sound, SoundCategory.BLOCKS, 1.0F, 1.0F);
		world.spawnParticles(
			ParticleTypes.CRIT,
			minion.getX(),
			minion.getY() + 1.0D,
			minion.getZ(),
			5,
			0.2D,
			0.2D,
			0.2D,
			0.03D
		);
	}
}
