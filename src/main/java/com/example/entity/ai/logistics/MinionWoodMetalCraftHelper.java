package com.example.entity.ai.logistics;

import com.example.construction.ConstructionSession;
import com.example.entity.custom.MinionEntity;
import net.minecraft.block.Blocks;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/**
 * Implements wooden and metal/copper derivative crafting and plank resolution.
 */
public final class MinionWoodMetalCraftHelper {

	private MinionWoodMetalCraftHelper() {}

	static boolean craftMetalDerivative(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		SimpleInventory inv = minion.getInventory();

		if (targetItem == Items.IRON_INGOT) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.RAW_IRON) < 1 && MinionInventoryStorageHelper.countItemInInventory(inv, Items.IRON_ORE) < 1) {
				MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.RAW_IRON, 1, session);
			}
			Item raw = MinionInventoryStorageHelper.countItemInInventory(inv, Items.RAW_IRON) >= 1 ? Items.RAW_IRON : (MinionInventoryStorageHelper.countItemInInventory(inv, Items.IRON_ORE) >= 1 ? Items.IRON_ORE : null);
			if (raw != null) {
				return MinionBlockTransformHelper.executeSmelt(minion, world, raw, 1, Items.IRON_INGOT, 1, session);
			}
			return false;
		}

		if (targetItem == Items.IRON_BARS) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.IRON_INGOT) < 1) {
				craftMetalDerivative(minion, world, Items.IRON_INGOT, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.IRON_INGOT) >= 1) {
				int consumed = Math.min(MinionInventoryStorageHelper.countItemInInventory(inv, Items.IRON_INGOT), 6);
				int yield = consumed >= 6 ? 16 : consumed * 2;
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.IRON_INGOT, consumed);
				inv.addStack(new ItemStack(Items.IRON_BARS, yield));
				BlockPos tablePos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.CRAFTING_TABLE);
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, tablePos);
				return true;
			}
			return false;
		}

		if (targetItem == Items.CHAIN) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.IRON_INGOT) < 1) {
				craftMetalDerivative(minion, world, Items.IRON_INGOT, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.IRON_INGOT) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.IRON_INGOT, 1);
				inv.addStack(new ItemStack(Items.CHAIN, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		if (targetItem == Items.COPPER_INGOT) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.RAW_COPPER) < 1 && MinionInventoryStorageHelper.countItemInInventory(inv, Items.COPPER_ORE) < 1) {
				MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.RAW_COPPER, 1, session);
			}
			Item raw = MinionInventoryStorageHelper.countItemInInventory(inv, Items.RAW_COPPER) >= 1 ? Items.RAW_COPPER : (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COPPER_ORE) >= 1 ? Items.COPPER_ORE : null);
			if (raw != null) {
				return MinionBlockTransformHelper.executeSmelt(minion, world, raw, 1, Items.COPPER_INGOT, 1, session);
			}
			return false;
		}

		if (targetItem == Items.GOLD_INGOT) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.RAW_GOLD) < 1 && MinionInventoryStorageHelper.countItemInInventory(inv, Items.GOLD_ORE) < 1) {
				MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.RAW_GOLD, 1, session);
			}
			Item raw = MinionInventoryStorageHelper.countItemInInventory(inv, Items.RAW_GOLD) >= 1 ? Items.RAW_GOLD : (MinionInventoryStorageHelper.countItemInInventory(inv, Items.GOLD_ORE) >= 1 ? Items.GOLD_ORE : null);
			if (raw != null) {
				return MinionBlockTransformHelper.executeSmelt(minion, world, raw, 1, Items.GOLD_INGOT, 1, session);
			}
			return false;
		}

		if (targetItem == Items.IRON_BLOCK) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.IRON_INGOT) < 9) {
				while (MinionInventoryStorageHelper.countItemInInventory(inv, Items.IRON_INGOT) < 9) {
					if (!craftMetalDerivative(minion, world, Items.IRON_INGOT, session)) break;
				}
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.IRON_INGOT) >= 9) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.IRON_INGOT, 9);
				inv.addStack(new ItemStack(Items.IRON_BLOCK, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			} else if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.IRON_INGOT) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.IRON_INGOT, MinionInventoryStorageHelper.countItemInInventory(inv, Items.IRON_INGOT));
				inv.addStack(new ItemStack(Items.IRON_BLOCK, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		if (targetItem == Items.GOLD_BLOCK) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.GOLD_INGOT) < 9) {
				while (MinionInventoryStorageHelper.countItemInInventory(inv, Items.GOLD_INGOT) < 9) {
					if (!craftMetalDerivative(minion, world, Items.GOLD_INGOT, session)) break;
				}
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.GOLD_INGOT) >= 9) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.GOLD_INGOT, 9);
				inv.addStack(new ItemStack(Items.GOLD_BLOCK, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			} else if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.GOLD_INGOT) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.GOLD_INGOT, MinionInventoryStorageHelper.countItemInInventory(inv, Items.GOLD_INGOT));
				inv.addStack(new ItemStack(Items.GOLD_BLOCK, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		if (targetItem == Items.COPPER_BLOCK) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COPPER_INGOT) < 9) {
				while (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COPPER_INGOT) < 9) {
					if (!craftMetalDerivative(minion, world, Items.COPPER_INGOT, session)) break;
				}
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COPPER_INGOT) >= 9) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.COPPER_INGOT, 9);
				inv.addStack(new ItemStack(Items.COPPER_BLOCK, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			} else if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COPPER_INGOT) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.COPPER_INGOT, MinionInventoryStorageHelper.countItemInInventory(inv, Items.COPPER_INGOT));
				inv.addStack(new ItemStack(Items.COPPER_BLOCK, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		if (targetItem == Items.CUT_COPPER || targetItem == Items.CUT_COPPER_STAIRS || targetItem == Items.CUT_COPPER_SLAB) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COPPER_BLOCK) < 1) {
				craftMetalDerivative(minion, world, Items.COPPER_BLOCK, session);
			}
			BlockPos cutterPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			if (cutterPos != null && MinionInventoryStorageHelper.countItemInInventory(inv, Items.COPPER_BLOCK) >= 1) {
				int yield = targetItem == Items.CUT_COPPER_SLAB ? 2 : (targetItem == Items.CUT_COPPER ? 4 : 1);
				return MinionBlockTransformHelper.executeStonecut(minion, world, Items.COPPER_BLOCK, 1, targetItem, yield);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COPPER_BLOCK) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.COPPER_BLOCK, 1);
				int yield = targetItem == Items.CUT_COPPER_SLAB ? 2 : (targetItem == Items.CUT_COPPER ? 4 : 1);
				inv.addStack(new ItemStack(targetItem, yield));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		return false;
	}

	public static Item resolvePlanksForWoodenItem(Item item) {
		if (item == null) return Items.OAK_PLANKS;
		String path = Registries.ITEM.getId(item).getPath();
		if (path.startsWith("spruce_")) return Items.SPRUCE_PLANKS;
		if (path.startsWith("birch_")) return Items.BIRCH_PLANKS;
		if (path.startsWith("jungle_")) return Items.JUNGLE_PLANKS;
		if (path.startsWith("acacia_")) return Items.ACACIA_PLANKS;
		if (path.startsWith("dark_oak_")) return Items.DARK_OAK_PLANKS;
		if (path.startsWith("mangrove_")) return Items.MANGROVE_PLANKS;
		if (path.startsWith("cherry_")) return Items.CHERRY_PLANKS;
		if (path.startsWith("bamboo_")) return Items.BAMBOO_PLANKS;
		if (path.startsWith("crimson_")) return Items.CRIMSON_PLANKS;
		if (path.startsWith("warped_")) return Items.WARPED_PLANKS;
		return Items.OAK_PLANKS;
	}

	private static void ensureSticks(SimpleInventory inv, int count) {
		if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.STICK) >= count) return;
		for (int i = 0; i < inv.size() && MinionInventoryStorageHelper.countItemInInventory(inv, Items.STICK) < count; i++) {
			ItemStack s = inv.getStack(i);
			if (!s.isEmpty() && MinionWorldGatheringHelper.isPlanksItem(s.getItem())) {
				int planksAvailable = s.getCount();
				int planksToUse = Math.min(planksAvailable, Math.max(1, (count - MinionInventoryStorageHelper.countItemInInventory(inv, Items.STICK) + 1) / 2));
				s.decrement(planksToUse);
				if (s.isEmpty()) {
					inv.setStack(i, ItemStack.EMPTY);
				}
				inv.addStack(new ItemStack(Items.STICK, planksToUse * 2));
				inv.markDirty();
			}
		}
	}

	static boolean craftWoodenDerivative(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		SimpleInventory inv = minion.getInventory();
		Item planksItem = resolvePlanksForWoodenItem(targetItem);

		int neededPlanks = 6;
		int neededSticks = 0;
		if (targetItem.getDefaultStack().isIn(ItemTags.WOODEN_SLABS)) {
			neededPlanks = 3;
		} else if (targetItem.getDefaultStack().isIn(ItemTags.WOODEN_FENCES)) {
			neededPlanks = 4;
			neededSticks = 2;
		} else if (targetItem.getDefaultStack().isIn(ItemTags.FENCE_GATES)) {
			neededPlanks = 2;
			neededSticks = 4;
		} else if (targetItem.getDefaultStack().isIn(ItemTags.WOODEN_PRESSURE_PLATES)) {
			neededPlanks = 2;
		} else if (targetItem.getDefaultStack().isIn(ItemTags.WOODEN_BUTTONS)) {
			neededPlanks = 1;
		} else if (targetItem.getDefaultStack().isIn(ItemTags.SIGNS)) {
			neededPlanks = 6;
			neededSticks = 1;
		} else if (targetItem.getDefaultStack().isIn(ItemTags.HANGING_SIGNS)) {
			neededPlanks = 2;
		} else if (targetItem == Items.LADDER) {
			neededPlanks = 2;
			neededSticks = 7;
		}

		if (neededSticks > 0) {
			ensureSticks(inv, neededSticks);
		}

		MinionMobProcurementHelper.ensurePlanks(minion, world, session, neededPlanks);
		if (MinionInventoryStorageHelper.countItemInInventory(inv, planksItem) < neededPlanks && MinionInventoryStorageHelper.countItemInInventory(inv, ItemTags.PLANKS) >= neededPlanks) {
			planksItem = MinionInventoryStorageHelper.findItemInInventory(inv, ItemTags.PLANKS);
		}

		int availablePlanks = planksItem != null ? MinionInventoryStorageHelper.countItemInInventory(inv, planksItem) : 0;
		if (availablePlanks == 0 && MinionInventoryStorageHelper.countItemInInventory(inv, ItemTags.PLANKS) > 0) {
			planksItem = MinionInventoryStorageHelper.findItemInInventory(inv, ItemTags.PLANKS);
			availablePlanks = planksItem != null ? MinionInventoryStorageHelper.countItemInInventory(inv, planksItem) : 0;
		}

		if (planksItem != null && availablePlanks > 0) {
			int consumedPlanks = Math.min(availablePlanks, neededPlanks);
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, planksItem, consumedPlanks);

			int yield = 1;
			if (targetItem.getDefaultStack().isIn(ItemTags.WOODEN_STAIRS)) {
				yield = (consumedPlanks >= 6) ? 4 : consumedPlanks;
			} else if (targetItem.getDefaultStack().isIn(ItemTags.WOODEN_SLABS)) {
				yield = (consumedPlanks >= 3) ? 6 : consumedPlanks * 2;
			} else if (targetItem.getDefaultStack().isIn(ItemTags.WOODEN_DOORS)) {
				yield = (consumedPlanks >= 6) ? 3 : Math.max(1, consumedPlanks / 2);
			} else if (targetItem.getDefaultStack().isIn(ItemTags.WOODEN_TRAPDOORS)) {
				yield = (consumedPlanks >= 6) ? 2 : Math.max(1, consumedPlanks / 3);
			} else if (targetItem.getDefaultStack().isIn(ItemTags.WOODEN_FENCES)) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STICK, Math.min(MinionInventoryStorageHelper.countItemInInventory(inv, Items.STICK), 2));
				yield = (consumedPlanks >= 4) ? 3 : consumedPlanks;
			} else if (targetItem.getDefaultStack().isIn(ItemTags.FENCE_GATES)) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STICK, Math.min(MinionInventoryStorageHelper.countItemInInventory(inv, Items.STICK), 4));
				yield = 1;
			} else if (targetItem.getDefaultStack().isIn(ItemTags.WOODEN_PRESSURE_PLATES)) {
				yield = 1;
			} else if (targetItem.getDefaultStack().isIn(ItemTags.WOODEN_BUTTONS)) {
				yield = 1;
			} else if (targetItem.getDefaultStack().isIn(ItemTags.SIGNS)) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STICK, Math.min(MinionInventoryStorageHelper.countItemInInventory(inv, Items.STICK), 1));
				yield = (consumedPlanks >= 6) ? 3 : 1;
			} else if (targetItem.getDefaultStack().isIn(ItemTags.HANGING_SIGNS)) {
				yield = (consumedPlanks >= 2) ? 6 : 2;
			} else if (targetItem == Items.LADDER) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STICK, Math.min(MinionInventoryStorageHelper.countItemInInventory(inv, Items.STICK), 7));
				yield = 3;
			}

			inv.addStack(new ItemStack(targetItem, yield));
			BlockPos tablePos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.CRAFTING_TABLE);
			MinionToolCraftingHelper.playCraftingFeedback(minion, world, tablePos);
			return true;
		}
		return false;
	}
}
