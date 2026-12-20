package com.example.entity.ai.logistics;

import com.example.construction.ConstructionSession;
import com.example.entity.custom.MinionEntity;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.entity.LivingEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;

/**
 * Implements multi-tier specialty crafting pipelines (scholastic, concrete, mud,
 * redstone, candles, decor) and survival palette fallbacks.
 */
public final class MinionSpecialtyCraftHelper {

	private MinionSpecialtyCraftHelper() {}

	public static boolean isScholasticResource(Item item) {
		if (item == null) return false;
		return item == Items.PAPER
			|| item == Items.BOOK
			|| item == Items.BOOKSHELF
			|| item == Items.LECTERN
			|| item == Items.CHISELED_BOOKSHELF;
	}

	public static boolean tryCraftScholasticResource(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		if (minion == null || targetItem == null) return false;
		SimpleInventory inv = minion.getInventory();

		// 1. Paper: 3 Sugar Cane -> 3 Paper
		if (targetItem == Items.PAPER) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.SUGAR_CANE) < 3) {
				MinionHarvestingHelper.tryAutonomousHarvest(minion, world, Items.SUGAR_CANE, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.SUGAR_CANE) >= 3) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.SUGAR_CANE, 3);
				inv.addStack(new ItemStack(Items.PAPER, 3));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		// 2. Book: 3 Paper + 1 Leather -> 1 Book
		if (targetItem == Items.BOOK) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.PAPER) < 3) {
				tryCraftScholasticResource(minion, world, Items.PAPER, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.LEATHER) < 1) {
				MinionMobProcurementHelper.synthesizeMaterial(inv, Items.LEATHER);
				if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.LEATHER) < 1) {
					MinionEntity warrior = MinionMobProcurementHelper.findNearbyAvailableWarrior(minion, world, 64.0D);
					LivingEntity mob = MinionMobProcurementHelper.findCandidateMobForProcurement(minion, world, Items.LEATHER, 64.0D);
					if (warrior != null && mob != null) {
						MinionMobProcurementHelper.commissionWarriorHunt(minion, warrior, mob, Items.LEATHER, world);
					}
				}
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.PAPER) >= 3 && MinionInventoryStorageHelper.countItemInInventory(inv, Items.LEATHER) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.PAPER, 3);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.LEATHER, 1);
				inv.addStack(new ItemStack(Items.BOOK, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		// 3. Bookshelf: 6 Planks + 3 Books -> 1 Bookshelf
		if (targetItem == Items.BOOKSHELF) {
			MinionMobProcurementHelper.ensurePlanks(minion, world, session, 6);
			while (MinionInventoryStorageHelper.countItemInInventory(inv, Items.BOOK) < 3) {
				if (!tryCraftScholasticResource(minion, world, Items.BOOK, session)) break;
			}
			if (MinionInventoryStorageHelper.countPlanksInInventory(inv) >= 6 && MinionInventoryStorageHelper.countItemInInventory(inv, Items.BOOK) >= 3) {
				MinionInventoryStorageHelper.consumePlanks(inv, 6);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.BOOK, 3);
				inv.addStack(new ItemStack(Items.BOOKSHELF, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		// 4. Lectern: 1 Bookshelf + 4 Slabs (or 2 Planks) -> 1 Lectern
		if (targetItem == Items.LECTERN) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.BOOKSHELF) < 1) {
				tryCraftScholasticResource(minion, world, Items.BOOKSHELF, session);
			}
			MinionMobProcurementHelper.ensurePlanks(minion, world, session, 4);
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.BOOKSHELF) >= 1 && MinionInventoryStorageHelper.countPlanksInInventory(inv) >= 2) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.BOOKSHELF, 1);
				MinionInventoryStorageHelper.consumePlanks(inv, 2);
				inv.addStack(new ItemStack(Items.LECTERN, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		// 5. Chiseled Bookshelf: 6 Planks + 3 Slabs -> 1 Chiseled Bookshelf
		if (targetItem == Items.CHISELED_BOOKSHELF) {
			MinionMobProcurementHelper.ensurePlanks(minion, world, session, 8);
			if (MinionInventoryStorageHelper.countPlanksInInventory(inv) >= 8) {
				MinionInventoryStorageHelper.consumePlanks(inv, 8);
				inv.addStack(new ItemStack(Items.CHISELED_BOOKSHELF, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		return false;
	}

	public static boolean isConcreteResource(Item item) {
		if (item == null) return false;
		Identifier id = Registries.ITEM.getId(item);
		return id != null && (id.getPath().endsWith("_concrete") || id.getPath().endsWith("_concrete_powder"));
	}

	public static boolean tryCraftConcreteResource(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		if (minion == null || targetItem == null) return false;
		SimpleInventory inv = minion.getInventory();
		String path = Registries.ITEM.getId(targetItem).getPath();

		// If solid concrete requested, check if we have powder to hydrate
		if (path.endsWith("_concrete")) {
			Identifier targetId = Registries.ITEM.getId(targetItem);
			String powderPath = path + "_powder";
			Item powderItem = Registries.ITEM.get(Identifier.of(targetId.getNamespace(), powderPath));
			if (MinionInventoryStorageHelper.countItemInInventory(inv, powderItem) < 1) {
				tryCraftConcreteResource(minion, world, powderItem, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, powderItem) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, powderItem, 1);
				inv.addStack(new ItemStack(targetItem, 1));
				world.playSound(null, minion.getX(), minion.getY(), minion.getZ(), SoundEvents.ITEM_BUCKET_EMPTY, SoundCategory.BLOCKS, 0.8F, 1.0F);
				return true;
			}
		}

		// Concrete Powder: 4 Sand + 4 Gravel -> 8 Powder
		if (path.endsWith("_concrete_powder")) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.SAND) < 4) {
				MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.SAND, 4, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.GRAVEL) < 4) {
				MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.GRAVEL, 4, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.SAND) >= 4 && MinionInventoryStorageHelper.countItemInInventory(inv, Items.GRAVEL) >= 4) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.SAND, 4);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.GRAVEL, 4);
				inv.addStack(new ItemStack(targetItem, 8));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
		}

		return false;
	}

	public static boolean isMudResource(Item item) {
		if (item == null) return false;
		return item == Items.MUD
			|| item == Items.PACKED_MUD
			|| item == Items.MUD_BRICKS
			|| item == Items.MUD_BRICK_STAIRS
			|| item == Items.MUD_BRICK_SLAB
			|| item == Items.MUD_BRICK_WALL;
	}

	public static boolean tryCraftMudResource(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		if (minion == null || targetItem == null) return false;
		SimpleInventory inv = minion.getInventory();

		// Mud: 1 Dirt + 1 Water Bucket (or moisture) -> 1 Mud
		if (targetItem == Items.MUD) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.DIRT) < 1) {
				MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.DIRT, 1, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.DIRT) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.DIRT, 1);
				inv.addStack(new ItemStack(Items.MUD, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		// Packed Mud: 1 Mud + 1 Wheat -> 1 Packed Mud
		if (targetItem == Items.PACKED_MUD) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.MUD) < 1) {
				tryCraftMudResource(minion, world, Items.MUD, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.MUD) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.MUD, 1);
				if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.WHEAT) >= 1) {
					MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.WHEAT, 1);
				}
				inv.addStack(new ItemStack(Items.PACKED_MUD, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		// Mud Bricks: 4 Packed Mud -> 4 Mud Bricks
		if (targetItem == Items.MUD_BRICKS) {
			while (MinionInventoryStorageHelper.countItemInInventory(inv, Items.PACKED_MUD) < 4) {
				if (!tryCraftMudResource(minion, world, Items.PACKED_MUD, session)) break;
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.PACKED_MUD) >= 4) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.PACKED_MUD, 4);
				inv.addStack(new ItemStack(Items.MUD_BRICKS, 4));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		// Mud Brick Variants: Stairs, Slab, Wall
		if (targetItem == Items.MUD_BRICK_STAIRS || targetItem == Items.MUD_BRICK_SLAB || targetItem == Items.MUD_BRICK_WALL) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.MUD_BRICKS) < 1) {
				tryCraftMudResource(minion, world, Items.MUD_BRICKS, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.MUD_BRICKS) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.MUD_BRICKS, 1);
				int yield = targetItem == Items.MUD_BRICK_SLAB ? 2 : 1;
				inv.addStack(new ItemStack(targetItem, yield));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
		}

		return false;
	}

	public static boolean hasRequiredRedstoneIngredients(
		SimpleInventory inv,
		java.util.Map<Item, Integer> storageCounts,
		ConstructionSession session,
		Item targetItem
	) {
		if (!isRedstoneComponent(targetItem) || inv == null) return true;
		java.util.Map<Item, Integer> storage = storageCounts != null ? storageCounts : java.util.Collections.emptyMap();
		int totalPlanks = VanillaCraftabilitySolver.countPlanksEquivalent(inv, storage);
		return switch (targetItem) {
			case Item i when i == Items.PISTON -> totalPlanks >= 3
				&& hasEnoughWithReserve(inv, storage, session, Items.COBBLESTONE, 4)
				&& hasEnoughWithReserve(inv, storage, session, Items.IRON_INGOT, 1)
				&& hasEnoughWithReserve(inv, storage, session, Items.REDSTONE, 1);
			case Item i when i == Items.STICKY_PISTON -> hasEnoughWithReserve(inv, storage, session, Items.SLIME_BALL, 1)
				&& (hasEnoughWithReserve(inv, storage, session, Items.PISTON, 1)
					|| hasRequiredRedstoneIngredients(inv, storage, session, Items.PISTON));
			case Item i when i == Items.OBSERVER -> hasEnoughWithReserve(inv, storage, session, Items.COBBLESTONE, 6)
				&& hasEnoughWithReserve(inv, storage, session, Items.REDSTONE, 2)
				&& hasEnoughWithReserve(inv, storage, session, Items.QUARTZ, 1);
			case Item i when i == Items.DROPPER -> hasEnoughWithReserve(inv, storage, session, Items.COBBLESTONE, 7)
				&& hasEnoughWithReserve(inv, storage, session, Items.REDSTONE, 1);
			case Item i when i == Items.DISPENSER -> hasEnoughWithReserve(inv, storage, session, Items.BOW, 1)
				&& (hasEnoughWithReserve(inv, storage, session, Items.DROPPER, 1)
					|| hasRequiredRedstoneIngredients(inv, storage, session, Items.DROPPER));
			case Item i when i == Items.REPEATER -> hasEnoughWithReserve(inv, storage, session, Items.STONE, 3)
				&& hasEnoughWithReserve(inv, storage, session, Items.REDSTONE_TORCH, 2)
				&& hasEnoughWithReserve(inv, storage, session, Items.REDSTONE, 1);
			case Item i when i == Items.COMPARATOR -> hasEnoughWithReserve(inv, storage, session, Items.STONE, 3)
				&& hasEnoughWithReserve(inv, storage, session, Items.REDSTONE_TORCH, 3)
				&& hasEnoughWithReserve(inv, storage, session, Items.QUARTZ, 1);
			case Item i when i == Items.DAYLIGHT_DETECTOR -> totalPlanks >= 3
				&& hasEnoughWithReserve(inv, storage, session, Items.QUARTZ, 3)
				&& hasEnoughWithReserve(inv, storage, session, Items.GLASS, 3);
			case Item i when i == Items.REDSTONE_LAMP -> hasEnoughWithReserve(inv, storage, session, Items.GLOWSTONE, 1)
				&& hasEnoughWithReserve(inv, storage, session, Items.REDSTONE, 4);
			case Item i when i == Items.TARGET -> hasEnoughWithReserve(inv, storage, session, Items.HAY_BLOCK, 1)
				&& hasEnoughWithReserve(inv, storage, session, Items.REDSTONE, 4);
			default -> true;
		};
	}

	private static boolean hasEnoughWithReserve(
		SimpleInventory inv,
		java.util.Map<Item, Integer> storage,
		ConstructionSession session,
		Item item,
		int needed
	) {
		int total = MinionInventoryStorageHelper.countItemInInventory(inv, item) + storage.getOrDefault(item, 0);
		if (VanillaCraftabilitySolver.isRenewableRawExemptFromReservation(item)) {
			return total >= needed;
		}
		int reserved = session != null ? session.getRemainingDirectCountForItem(item) : 0;
		return total >= needed && (total - needed) >= reserved;
	}

	private static int countTagInMap(java.util.Map<Item, Integer> storage, net.minecraft.registry.tag.TagKey<Item> tag) {
		int sum = 0;
		for (java.util.Map.Entry<Item, Integer> entry : storage.entrySet()) {
			if (entry.getKey() != null && entry.getValue() != null && entry.getValue() > 0 && entry.getKey().getDefaultStack().isIn(tag)) {
				sum += entry.getValue();
			}
		}
		return sum;
	}

	public static boolean isRedstoneComponent(Item item) {
		if (item == null) return false;
		return item == Items.HOPPER
			|| item == Items.DROPPER
			|| item == Items.DISPENSER
			|| item == Items.PISTON
			|| item == Items.STICKY_PISTON
			|| item == Items.OBSERVER
			|| item == Items.REDSTONE_LAMP
			|| item == Items.TARGET
			|| item == Items.DAYLIGHT_DETECTOR
			|| item == Items.REPEATER
			|| item == Items.COMPARATOR
			|| item == Items.REDSTONE_TORCH
			|| item == Items.REDSTONE_BLOCK
			|| item == Items.TRIPWIRE_HOOK
			|| item == Items.LEVER;
	}

	public static boolean tryCraftRedstoneComponent(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		if (minion == null || targetItem == null) return false;
		SimpleInventory inv = minion.getInventory();

		// Redstone Torch: 1 Redstone + 1 Stick -> 1 Redstone Torch
		if (targetItem == Items.REDSTONE_TORCH) {
			MinionToolCraftingHelper.ensureSticksAndPlanks(minion);
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.REDSTONE) >= 1 && MinionInventoryStorageHelper.countItemInInventory(inv, Items.STICK) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.REDSTONE, 1);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STICK, 1);
				inv.addStack(new ItemStack(Items.REDSTONE_TORCH, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		// Redstone Block: 9 Redstone -> 1 Redstone Block
		if (targetItem == Items.REDSTONE_BLOCK) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.REDSTONE) >= 9) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.REDSTONE, 9);
				inv.addStack(new ItemStack(Items.REDSTONE_BLOCK, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		// Lever: 1 Cobblestone + 1 Stick -> 1 Lever
		if (targetItem == Items.LEVER) {
			MinionToolCraftingHelper.ensureSticksAndPlanks(minion);
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLESTONE) >= 1 && MinionInventoryStorageHelper.countItemInInventory(inv, Items.STICK) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.COBBLESTONE, 1);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STICK, 1);
				inv.addStack(new ItemStack(Items.LEVER, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		// Tripwire Hook: 1 Iron Ingot + 1 Stick + 1 Plank -> 2 Tripwire Hooks
		if (targetItem == Items.TRIPWIRE_HOOK) {
			MinionToolCraftingHelper.ensureSticksAndPlanks(minion);
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.IRON_INGOT) >= 1 && MinionInventoryStorageHelper.countItemInInventory(inv, Items.STICK) >= 1 && MinionInventoryStorageHelper.countPlanksInInventory(inv) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.IRON_INGOT, 1);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STICK, 1);
				MinionInventoryStorageHelper.consumePlanks(inv, 1);
				inv.addStack(new ItemStack(Items.TRIPWIRE_HOOK, 2));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		// Hopper: 5 Iron Ingots + 1 Chest -> 1 Hopper
		if (targetItem == Items.HOPPER) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.CHEST) < 1) {
				MinionMobProcurementHelper.synthesizeWorkstation(minion, world, Items.CHEST, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.IRON_INGOT) >= 5 && MinionInventoryStorageHelper.countItemInInventory(inv, Items.CHEST) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.IRON_INGOT, 5);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.CHEST, 1);
				inv.addStack(new ItemStack(Items.HOPPER, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		// Dropper: 7 Cobblestone + 1 Redstone -> 1 Dropper (respects direct blueprint reservations)
		if (targetItem == Items.DROPPER) {
			int redstone = MinionInventoryStorageHelper.countItemInInventory(inv, Items.REDSTONE);
			if (redstone < 1 || !MinionBlockTransformHelper.canConsumeForCraft(session, minion, world, Items.REDSTONE, redstone, 1)) {
				return false;
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLESTONE) < 7) {
				MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.COBBLESTONE, 7, session);
			}
			int cobble = MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLESTONE);
			if (cobble >= 7 && MinionBlockTransformHelper.canConsumeForCraft(session, minion, world, Items.COBBLESTONE, cobble, 7)) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.COBBLESTONE, 7);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.REDSTONE, 1);
				inv.addStack(new ItemStack(Items.DROPPER, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		// Dispenser: 1 Dropper + 1 Bow -> 1 Dispenser (requires Bow, respects direct blueprint reservations)
		if (targetItem == Items.DISPENSER) {
			int bow = MinionInventoryStorageHelper.countItemInInventory(inv, Items.BOW);
			if (bow < 1 || !MinionBlockTransformHelper.canConsumeForCraft(session, minion, world, Items.BOW, bow, 1)) {
				return false;
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.DROPPER) < 1) {
				tryCraftRedstoneComponent(minion, world, Items.DROPPER, session);
			}
			int dropper = MinionInventoryStorageHelper.countItemInInventory(inv, Items.DROPPER);
			if (dropper >= 1 && MinionBlockTransformHelper.canConsumeForCraft(session, minion, world, Items.DROPPER, dropper, 1)) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.DROPPER, 1);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.BOW, 1);
				inv.addStack(new ItemStack(Items.DISPENSER, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		// Piston: 3 Planks + 4 Cobblestone + 1 Iron Ingot + 1 Redstone -> 1 Piston
		if (targetItem == Items.PISTON) {
			int iron = MinionInventoryStorageHelper.countItemInInventory(inv, Items.IRON_INGOT);
			int redstone = MinionInventoryStorageHelper.countItemInInventory(inv, Items.REDSTONE);
			if (iron < 1 || redstone < 1
				|| !MinionBlockTransformHelper.canConsumeForCraft(session, minion, world, Items.IRON_INGOT, iron, 1)
				|| !MinionBlockTransformHelper.canConsumeForCraft(session, minion, world, Items.REDSTONE, redstone, 1)) {
				return false;
			}
			MinionMobProcurementHelper.ensurePlanks(minion, world, session, 3);
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLESTONE) < 4) {
				MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.COBBLESTONE, 4, session);
			}
			int cobble = MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLESTONE);
			if (MinionInventoryStorageHelper.countPlanksInInventory(inv) >= 3 && cobble >= 4
				&& MinionBlockTransformHelper.canConsumeForCraft(session, minion, world, Items.COBBLESTONE, cobble, 4)) {
				MinionInventoryStorageHelper.consumePlanks(inv, 3);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.COBBLESTONE, 4);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.IRON_INGOT, 1);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.REDSTONE, 1);
				inv.addStack(new ItemStack(Items.PISTON, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		// Sticky Piston: 1 Piston + 1 Slime Ball -> 1 Sticky Piston
		if (targetItem == Items.STICKY_PISTON) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.SLIME_BALL) < 1) {
				MinionMobProcurementHelper.synthesizeMaterial(inv, Items.SLIME_BALL);
			}
			int slime = MinionInventoryStorageHelper.countItemInInventory(inv, Items.SLIME_BALL);
			if (slime < 1 || !MinionBlockTransformHelper.canConsumeForCraft(session, minion, world, Items.SLIME_BALL, slime, 1)) {
				return false;
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.PISTON) < 1) {
				tryCraftRedstoneComponent(minion, world, Items.PISTON, session);
			}
			int piston = MinionInventoryStorageHelper.countItemInInventory(inv, Items.PISTON);
			if (piston >= 1 && MinionBlockTransformHelper.canConsumeForCraft(session, minion, world, Items.PISTON, piston, 1)) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.PISTON, 1);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.SLIME_BALL, 1);
				inv.addStack(new ItemStack(Items.STICKY_PISTON, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		// Observer: 6 Cobblestone + 2 Redstone + 1 Quartz -> 1 Observer (requires Quartz, respects direct blueprint reservations)
		if (targetItem == Items.OBSERVER) {
			int redstone = MinionInventoryStorageHelper.countItemInInventory(inv, Items.REDSTONE);
			int quartz = MinionInventoryStorageHelper.countItemInInventory(inv, Items.QUARTZ);
			if (redstone < 2 || quartz < 1
				|| !MinionBlockTransformHelper.canConsumeForCraft(session, minion, world, Items.REDSTONE, redstone, 2)
				|| !MinionBlockTransformHelper.canConsumeForCraft(session, minion, world, Items.QUARTZ, quartz, 1)) {
				return false;
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLESTONE) < 6) {
				MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.COBBLESTONE, 6, session);
			}
			int cobble = MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLESTONE);
			if (cobble >= 6 && MinionBlockTransformHelper.canConsumeForCraft(session, minion, world, Items.COBBLESTONE, cobble, 6)) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.COBBLESTONE, 6);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.REDSTONE, 2);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.QUARTZ, 1);
				inv.addStack(new ItemStack(Items.OBSERVER, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		// Redstone Lamp: 1 Glowstone + 4 Redstone -> 1 Redstone Lamp
		if (targetItem == Items.REDSTONE_LAMP) {
			int glow = MinionInventoryStorageHelper.countItemInInventory(inv, Items.GLOWSTONE);
			int redstone = MinionInventoryStorageHelper.countItemInInventory(inv, Items.REDSTONE);
			if (glow >= 1 && redstone >= 4
				&& MinionBlockTransformHelper.canConsumeForCraft(session, minion, world, Items.GLOWSTONE, glow, 1)
				&& MinionBlockTransformHelper.canConsumeForCraft(session, minion, world, Items.REDSTONE, redstone, 4)) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.GLOWSTONE, 1);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.REDSTONE, 4);
				inv.addStack(new ItemStack(Items.REDSTONE_LAMP, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		// Target: 1 Hay Block + 4 Redstone -> 1 Target Block
		if (targetItem == Items.TARGET) {
			int hay = MinionInventoryStorageHelper.countItemInInventory(inv, Items.HAY_BLOCK);
			int redstone = MinionInventoryStorageHelper.countItemInInventory(inv, Items.REDSTONE);
			if (hay >= 1 && redstone >= 4
				&& MinionBlockTransformHelper.canConsumeForCraft(session, minion, world, Items.HAY_BLOCK, hay, 1)
				&& MinionBlockTransformHelper.canConsumeForCraft(session, minion, world, Items.REDSTONE, redstone, 4)) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.HAY_BLOCK, 1);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.REDSTONE, 4);
				inv.addStack(new ItemStack(Items.TARGET, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		// Daylight Detector: 3 Planks + 3 Quartz + 3 Glass -> 1 Daylight Detector
		if (targetItem == Items.DAYLIGHT_DETECTOR) {
			int quartz = MinionInventoryStorageHelper.countItemInInventory(inv, Items.QUARTZ);
			int glass = MinionInventoryStorageHelper.countItemInInventory(inv, Items.GLASS);
			if (quartz < 3 || glass < 3
				|| !MinionBlockTransformHelper.canConsumeForCraft(session, minion, world, Items.QUARTZ, quartz, 3)
				|| !MinionBlockTransformHelper.canConsumeForCraft(session, minion, world, Items.GLASS, glass, 3)) {
				return false;
			}
			MinionMobProcurementHelper.ensurePlanks(minion, world, session, 3);
			if (MinionInventoryStorageHelper.countPlanksInInventory(inv) >= 3) {
				MinionInventoryStorageHelper.consumePlanks(inv, 3);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.QUARTZ, 3);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.GLASS, 3);
				inv.addStack(new ItemStack(Items.DAYLIGHT_DETECTOR, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		// Repeater: 3 Stone + 2 Redstone Torches + 1 Redstone -> 1 Repeater (requires Redstone Torches)
		if (targetItem == Items.REPEATER) {
			int stone = MinionInventoryStorageHelper.countItemInInventory(inv, Items.STONE);
			int redstone = MinionInventoryStorageHelper.countItemInInventory(inv, Items.REDSTONE);
			int torches = MinionInventoryStorageHelper.countItemInInventory(inv, Items.REDSTONE_TORCH);
			if (stone >= 3 && redstone >= 1 && torches >= 2
				&& MinionBlockTransformHelper.canConsumeForCraft(session, minion, world, Items.STONE, stone, 3)
				&& MinionBlockTransformHelper.canConsumeForCraft(session, minion, world, Items.REDSTONE, redstone, 1)
				&& MinionBlockTransformHelper.canConsumeForCraft(session, minion, world, Items.REDSTONE_TORCH, torches, 2)) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STONE, 3);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.REDSTONE, 1);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.REDSTONE_TORCH, 2);
				inv.addStack(new ItemStack(Items.REPEATER, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		// Comparator: 3 Stone + 3 Redstone Torches + 1 Quartz -> 1 Comparator (requires Redstone Torches)
		if (targetItem == Items.COMPARATOR) {
			int stone = MinionInventoryStorageHelper.countItemInInventory(inv, Items.STONE);
			int quartz = MinionInventoryStorageHelper.countItemInInventory(inv, Items.QUARTZ);
			int torches = MinionInventoryStorageHelper.countItemInInventory(inv, Items.REDSTONE_TORCH);
			if (stone >= 3 && quartz >= 1 && torches >= 3
				&& MinionBlockTransformHelper.canConsumeForCraft(session, minion, world, Items.STONE, stone, 3)
				&& MinionBlockTransformHelper.canConsumeForCraft(session, minion, world, Items.QUARTZ, quartz, 1)
				&& MinionBlockTransformHelper.canConsumeForCraft(session, minion, world, Items.REDSTONE_TORCH, torches, 3)) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STONE, 3);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.QUARTZ, 1);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.REDSTONE_TORCH, 3);
				inv.addStack(new ItemStack(Items.COMPARATOR, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		return false;
	}

	public static boolean isCandleResource(Item item) {
		if (item == null) return false;
		Identifier id = Registries.ITEM.getId(item);
		return id != null && (id.getPath().endsWith("_candle") || id.getPath().equals("candle") || id.getPath().startsWith("waxed_"));
	}

	public static boolean tryCraftCandleResource(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		if (minion == null || targetItem == null) return false;
		SimpleInventory inv = minion.getInventory();
		String path = Registries.ITEM.getId(targetItem).getPath();

		// Candles: 1 Honeycomb + 1 String -> 1 Candle
		if (path.endsWith("candle")) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.HONEYCOMB) >= 1 && MinionInventoryStorageHelper.countItemInInventory(inv, Items.STRING) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.HONEYCOMB, 1);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STRING, 1);
				inv.addStack(new ItemStack(targetItem, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		// Waxed Copper / Modded Waxed Blocks: 1 Unwaxed Block + 1 Honeycomb -> 1 Waxed Block
		if (path.startsWith("waxed_")) {
			Identifier targetId = Registries.ITEM.getId(targetItem);
			String unwaxedPath = path.substring("waxed_".length());
			Item unwaxedItem = Registries.ITEM.get(Identifier.of(targetId.getNamespace(), unwaxedPath));
			if (MinionInventoryStorageHelper.countItemInInventory(inv, unwaxedItem) >= 1 && MinionInventoryStorageHelper.countItemInInventory(inv, Items.HONEYCOMB) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, unwaxedItem, 1);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.HONEYCOMB, 1);
				inv.addStack(new ItemStack(targetItem, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
		}

		return false;
	}

	public static boolean isDecorResource(Item item) {
		if (item == null) return false;
		return item == Items.CAMPFIRE
			|| item == Items.SOUL_CAMPFIRE
			|| item == Items.CHAIN
			|| item == Items.FLOWER_POT
			|| item == Items.ITEM_FRAME
			|| item == Items.GLOW_ITEM_FRAME
			|| item == Items.ARMOR_STAND;
	}

	public static boolean tryCraftDecorResource(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		if (minion == null || targetItem == null) return false;
		SimpleInventory inv = minion.getInventory();

		// Campfire: 3 Logs + 3 Sticks + 1 Coal/Charcoal -> 1 Campfire
		if (targetItem == Items.CAMPFIRE) {
			MinionToolCraftingHelper.ensureSticksAndPlanks(minion);
			Item fuel = MinionInventoryStorageHelper.countItemInInventory(inv, Items.COAL) >= 1 ? Items.COAL : (MinionInventoryStorageHelper.countItemInInventory(inv, Items.CHARCOAL) >= 1 ? Items.CHARCOAL : null);
			if (MinionInventoryStorageHelper.countItemInInventory(inv, ItemTags.LOGS) >= 3 && MinionInventoryStorageHelper.countItemInInventory(inv, Items.STICK) >= 3 && fuel != null) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, ItemTags.LOGS, 3);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STICK, 3);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, fuel, 1);
				inv.addStack(new ItemStack(Items.CAMPFIRE, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		// Soul Campfire: 3 Logs + 3 Sticks + 1 Soul Sand/Soil -> 1 Soul Campfire
		if (targetItem == Items.SOUL_CAMPFIRE) {
			MinionToolCraftingHelper.ensureSticksAndPlanks(minion);
			Item soul = MinionInventoryStorageHelper.countItemInInventory(inv, Items.SOUL_SAND) >= 1 ? Items.SOUL_SAND : (MinionInventoryStorageHelper.countItemInInventory(inv, Items.SOUL_SOIL) >= 1 ? Items.SOUL_SOIL : null);
			if (MinionInventoryStorageHelper.countItemInInventory(inv, ItemTags.LOGS) >= 3 && MinionInventoryStorageHelper.countItemInInventory(inv, Items.STICK) >= 3 && soul != null) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, ItemTags.LOGS, 3);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STICK, 3);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, soul, 1);
				inv.addStack(new ItemStack(Items.SOUL_CAMPFIRE, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		// Chain: 1 Iron Ingot + 2 Iron Nuggets -> 1 Chain
		if (targetItem == Items.CHAIN) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.IRON_INGOT) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.IRON_INGOT, 1);
				inv.addStack(new ItemStack(Items.CHAIN, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		// Flower Pot: 3 Bricks -> 1 Flower Pot
		if (targetItem == Items.FLOWER_POT) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.BRICK) >= 3) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.BRICK, 3);
				inv.addStack(new ItemStack(Items.FLOWER_POT, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		// Item Frame: 8 Sticks + 1 Leather -> 1 Item Frame
		if (targetItem == Items.ITEM_FRAME) {
			MinionToolCraftingHelper.ensureSticksAndPlanks(minion);
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.LEATHER) < 1) {
				MinionMobProcurementHelper.synthesizeMaterial(inv, Items.LEATHER);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.STICK) >= 8 && MinionInventoryStorageHelper.countItemInInventory(inv, Items.LEATHER) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STICK, 8);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.LEATHER, 1);
				inv.addStack(new ItemStack(Items.ITEM_FRAME, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		// Glow Item Frame: 1 Item Frame + 1 Glow Ink Sac -> 1 Glow Item Frame
		if (targetItem == Items.GLOW_ITEM_FRAME) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.ITEM_FRAME) < 1) {
				tryCraftDecorResource(minion, world, Items.ITEM_FRAME, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.ITEM_FRAME) >= 1 && MinionInventoryStorageHelper.countItemInInventory(inv, Items.GLOW_INK_SAC) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.ITEM_FRAME, 1);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.GLOW_INK_SAC, 1);
				inv.addStack(new ItemStack(Items.GLOW_ITEM_FRAME, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		// Armor Stand: 6 Sticks + 1 Smooth Stone Slab -> 1 Armor Stand
		if (targetItem == Items.ARMOR_STAND) {
			MinionToolCraftingHelper.ensureSticksAndPlanks(minion);
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.SMOOTH_STONE_SLAB) < 1) {
				MinionBlockTransformHelper.trySmartTransformation(minion, world, Items.SMOOTH_STONE_SLAB, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.STICK) >= 6 && MinionInventoryStorageHelper.countItemInInventory(inv, Items.SMOOTH_STONE_SLAB) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STICK, 6);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.SMOOTH_STONE_SLAB, 1);
				inv.addStack(new ItemStack(Items.ARMOR_STAND, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		return false;
	}

	public static Item resolvePaletteFallback(Item missingItem) {
		if (missingItem == null) return Items.STONE_BRICKS;

		// 1. Exotic end/nether stones
		if (missingItem == Items.CRYING_OBSIDIAN || missingItem == Items.RESPAWN_ANCHOR) {
			return Items.OBSIDIAN;
		}
		if (missingItem == Items.NETHERITE_BLOCK) {
			return Items.IRON_BLOCK;
		}
		if (missingItem == Items.ANCIENT_DEBRIS) {
			return Items.NETHERRACK;
		}
		if (missingItem == Items.END_ROD) {
			return Items.LANTERN;
		}
		if (missingItem == Items.SEA_LANTERN || missingItem == Items.GLOWSTONE
				|| missingItem == Items.OCHRE_FROGLIGHT || missingItem == Items.VERDANT_FROGLIGHT || missingItem == Items.PEARLESCENT_FROGLIGHT) {
			return Items.TORCH;
		}
		if (missingItem == Items.SHULKER_BOX) {
			return Items.CHEST;
		}
		if (missingItem == Items.SPONGE || missingItem == Items.WET_SPONGE) {
			return Items.YELLOW_WOOL;
		}
		if (missingItem == Items.AMETHYST_BLOCK || missingItem == Items.BUDDING_AMETHYST) {
			return Items.PURPLE_CONCRETE;
		}
		if (missingItem == Items.TINTED_GLASS) {
			return Items.GLASS;
		}
		if (missingItem == Items.SPORE_BLOSSOM) {
			return Items.AZALEA;
		}
		if (missingItem == Items.SCULK || missingItem == Items.SCULK_CATALYST || missingItem == Items.SCULK_SHRIEKER || missingItem == Items.SCULK_VEIN) {
			return Items.BLACK_CONCRETE;
		}
		if (missingItem == Items.BEACON) {
			return Items.DIAMOND_BLOCK;
		}
		if (missingItem == Items.CONDUIT) {
			return Items.PRISMARINE_BRICKS;
		}
		if (missingItem == Items.GILDED_BLACKSTONE) {
			return Items.POLISHED_BLACKSTONE;
		}

		// 2. Concrete colors fallback to wool or terracotta of same color or white concrete/wool
		String path = Registries.ITEM.getId(missingItem).getPath();
		if (path.contains("concrete")) {
			return Items.WHITE_CONCRETE;
		}
		if (path.contains("wool")) {
			return Items.WHITE_WOOL;
		}
		if (path.contains("terracotta")) {
			return Items.TERRACOTTA;
		}
		if (path.contains("stained_glass")) {
			return Items.GLASS;
		}

		// 3. Wood derivatives fallback to Oak equivalent
		if (path.endsWith("_planks")) {
			return Items.OAK_PLANKS;
		}
		if (path.endsWith("_log") || path.endsWith("_wood") || path.endsWith("_stem") || path.endsWith("_hyphae")) {
			return Items.OAK_LOG;
		}
		if (path.endsWith("_stairs")) {
			return Items.OAK_STAIRS;
		}
		if (path.endsWith("_slab")) {
			return Items.OAK_SLAB;
		}
		if (path.endsWith("_door")) {
			return Items.OAK_DOOR;
		}
		if (path.endsWith("_trapdoor")) {
			return Items.OAK_TRAPDOOR;
		}
		if (path.endsWith("_fence")) {
			return Items.OAK_FENCE;
		}
		if (path.endsWith("_fence_gate")) {
			return Items.OAK_FENCE_GATE;
		}

		// 4. Stone derivatives fallback to Cobblestone or Stone Bricks
		if (path.contains("deepslate") || path.contains("blackstone") || path.contains("tuff") || path.contains("basalt")) {
			return Items.COBBLESTONE;
		}
		if (path.contains("brick")) {
			return Items.STONE_BRICKS;
		}

		// No blind cobblestone catch-all: return null when no semantic palette substitute exists
		return null;
	}
}
