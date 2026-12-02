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
 * Implements stone, sandstone, brick, deepslate, nether brick, quartz, basalt,
 * polished stone, blackstone, tuff, end stone, purpur, and prismarine derivative crafting.
 */
public final class MinionMasonryCraftHelper {

	private MinionMasonryCraftHelper() {}

	static boolean craftSandstoneDerivative(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		Item baseSandstone,
		ConstructionSession session
	) {
		SimpleInventory inv = minion.getInventory();

		if (targetItem == Items.SMOOTH_SANDSTONE || targetItem == Items.SMOOTH_RED_SANDSTONE) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, baseSandstone) < 1) {
				MinionBlockTransformHelper.trySmartTransformation(minion, world, baseSandstone, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, baseSandstone) >= 1) {
				return MinionBlockTransformHelper.executeSmelt(minion, world, baseSandstone, 1, targetItem, 1, session);
			}
			return false;
		}

		if (targetItem == Items.CUT_SANDSTONE || targetItem == Items.CUT_RED_SANDSTONE) {
			BlockPos cutterPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			if (cutterPos != null && MinionInventoryStorageHelper.countItemInInventory(inv, baseSandstone) >= 1) {
				return MinionBlockTransformHelper.executeStonecut(minion, world, baseSandstone, 1, targetItem, 1);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, baseSandstone) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, baseSandstone, 1);
				inv.addStack(new ItemStack(targetItem, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		if (targetItem == Items.CHISELED_SANDSTONE || targetItem == Items.CHISELED_RED_SANDSTONE) {
			BlockPos cutterPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			if (cutterPos != null && MinionInventoryStorageHelper.countItemInInventory(inv, baseSandstone) >= 1) {
				return MinionBlockTransformHelper.executeStonecut(minion, world, baseSandstone, 1, targetItem, 1);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, baseSandstone) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, baseSandstone, 1);
				inv.addStack(new ItemStack(targetItem, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		if (MinionInventoryStorageHelper.countItemInInventory(inv, baseSandstone) >= 1) {
			BlockPos cutterPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			int yield = isSlabItem(targetItem) ? 2 : 1;
			if (cutterPos != null) {
				return MinionBlockTransformHelper.executeStonecut(minion, world, baseSandstone, 1, targetItem, yield);
			}
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, baseSandstone, 1);
			inv.addStack(new ItemStack(targetItem, yield));
			BlockPos tablePos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.CRAFTING_TABLE);
			MinionToolCraftingHelper.playCraftingFeedback(minion, world, tablePos);
			return true;
		}

		return false;
	}

	static boolean craftStoneBrickDerivative(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		SimpleInventory inv = minion.getInventory();

		if (targetItem == Items.CRACKED_STONE_BRICKS) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.STONE_BRICKS) < 1) {
				craftStoneBrickDerivative(minion, world, Items.STONE_BRICKS, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.STONE_BRICKS) >= 1) {
				return MinionBlockTransformHelper.executeSmelt(minion, world, Items.STONE_BRICKS, 1, Items.CRACKED_STONE_BRICKS, 1, session);
			}
			return false;
		}

		if (targetItem == Items.STONE_BRICKS) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.STONE) < 4) {
				if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLESTONE) < 4) {
					MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.COBBLESTONE, 4, session);
				}
				while (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLESTONE) >= 1 && MinionInventoryStorageHelper.countItemInInventory(inv, Items.STONE) < 4) {
					if (!MinionBlockTransformHelper.executeSmelt(minion, world, Items.COBBLESTONE, 1, Items.STONE, 1, session)) {
						break;
					}
				}
			}

			BlockPos cutterPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			if (cutterPos != null && MinionInventoryStorageHelper.countItemInInventory(inv, Items.STONE) >= 1) {
				return MinionBlockTransformHelper.executeStonecut(minion, world, Items.STONE, 1, Items.STONE_BRICKS, 1);
			}

			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.STONE) >= 4) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STONE, 4);
				inv.addStack(new ItemStack(Items.STONE_BRICKS, 4));
				BlockPos tablePos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.CRAFTING_TABLE);
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, tablePos);
				return true;
			} else if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.STONE) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STONE, 1);
				inv.addStack(new ItemStack(Items.STONE_BRICKS, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		if (targetItem == Items.CHISELED_STONE_BRICKS) {
			BlockPos cutterPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.STONE_BRICKS) < 1) {
				craftStoneBrickDerivative(minion, world, Items.STONE_BRICKS, session);
			}
			if (cutterPos != null && MinionInventoryStorageHelper.countItemInInventory(inv, Items.STONE_BRICKS) >= 1) {
				return MinionBlockTransformHelper.executeStonecut(minion, world, Items.STONE_BRICKS, 1, Items.CHISELED_STONE_BRICKS, 1);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.STONE_BRICKS) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STONE_BRICKS, 1);
				inv.addStack(new ItemStack(Items.CHISELED_STONE_BRICKS, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		if (targetItem == Items.STONE_BRICK_STAIRS || targetItem == Items.STONE_BRICK_SLAB || targetItem == Items.STONE_BRICK_WALL
			|| targetItem == Items.MOSSY_STONE_BRICK_STAIRS || targetItem == Items.MOSSY_STONE_BRICK_SLAB || targetItem == Items.MOSSY_STONE_BRICK_WALL) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.STONE_BRICKS) < 1) {
				craftStoneBrickDerivative(minion, world, Items.STONE_BRICKS, session);
			}
			BlockPos cutterPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			if (cutterPos != null && MinionInventoryStorageHelper.countItemInInventory(inv, Items.STONE_BRICKS) >= 1) {
				int yield = targetItem == Items.STONE_BRICK_SLAB || targetItem == Items.MOSSY_STONE_BRICK_SLAB ? 2 : 1;
				return MinionBlockTransformHelper.executeStonecut(minion, world, Items.STONE_BRICKS, 1, targetItem, yield);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.STONE_BRICKS) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STONE_BRICKS, 1);
				int yield = targetItem == Items.STONE_BRICK_SLAB || targetItem == Items.MOSSY_STONE_BRICK_SLAB ? 2 : 1;
				inv.addStack(new ItemStack(targetItem, yield));
				BlockPos tablePos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.CRAFTING_TABLE);
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, tablePos);
				return true;
			}
		}

		if (targetItem == Items.COBBLESTONE_STAIRS || targetItem == Items.COBBLESTONE_SLAB || targetItem == Items.COBBLESTONE_WALL || targetItem == Items.MOSSY_COBBLESTONE) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLESTONE) < 1) {
				MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.COBBLESTONE, 1, session);
			}
			BlockPos cutterPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			if (cutterPos != null && MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLESTONE) >= 1) {
				int yield = targetItem == Items.COBBLESTONE_SLAB ? 2 : 1;
				return MinionBlockTransformHelper.executeStonecut(minion, world, Items.COBBLESTONE, 1, targetItem, yield);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLESTONE) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.COBBLESTONE, 1);
				int yield = targetItem == Items.COBBLESTONE_SLAB ? 2 : 1;
				inv.addStack(new ItemStack(targetItem, yield));
				BlockPos tablePos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.CRAFTING_TABLE);
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, tablePos);
				return true;
			}
		}

		if (targetItem == Items.STONE_STAIRS || targetItem == Items.STONE_SLAB) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.STONE) < 1) {
				MinionBlockTransformHelper.trySmartTransformation(minion, world, Items.STONE, session);
			}
			BlockPos cutterPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			if (cutterPos != null && MinionInventoryStorageHelper.countItemInInventory(inv, Items.STONE) >= 1) {
				int yield = targetItem == Items.STONE_SLAB ? 2 : 1;
				return MinionBlockTransformHelper.executeStonecut(minion, world, Items.STONE, 1, targetItem, yield);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.STONE) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STONE, 1);
				int yield = targetItem == Items.STONE_SLAB ? 2 : 1;
				inv.addStack(new ItemStack(targetItem, yield));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
		}

		return false;
	}

	static boolean craftBrickDerivative(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		SimpleInventory inv = minion.getInventory();

		if (targetItem == Items.CLAY_BALL) {
			return MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.CLAY_BALL, 4, session);
		}

		if (targetItem == Items.CLAY) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.CLAY_BALL) < 4) {
				MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.CLAY_BALL, 4, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.CLAY_BALL) >= 4) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.CLAY_BALL, 4);
				inv.addStack(new ItemStack(Items.CLAY, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		if (targetItem == Items.BRICK) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.CLAY_BALL) < 1) {
				MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.CLAY_BALL, 1, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.CLAY_BALL) >= 1) {
				return MinionBlockTransformHelper.executeSmelt(minion, world, Items.CLAY_BALL, 1, Items.BRICK, 1, session);
			}
			return false;
		}

		if (targetItem == Items.BRICKS) {
			while (MinionInventoryStorageHelper.countItemInInventory(inv, Items.BRICK) < 4) {
				if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.CLAY_BALL) < 1) {
					if (!MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.CLAY_BALL, 4, session)) {
						break;
					}
				}
				if (!MinionBlockTransformHelper.executeSmelt(minion, world, Items.CLAY_BALL, 1, Items.BRICK, 1, session)) {
					break;
				}
			}

			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.BRICK) >= 4) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.BRICK, 4);
				inv.addStack(new ItemStack(Items.BRICKS, 1));
				BlockPos tablePos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.CRAFTING_TABLE);
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, tablePos);
				return true;
			} else if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.BRICK) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.BRICK, 1);
				inv.addStack(new ItemStack(Items.BRICKS, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		if (targetItem == Items.TERRACOTTA) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.CLAY) < 1) {
				craftBrickDerivative(minion, world, Items.CLAY, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.CLAY) >= 1) {
				return MinionBlockTransformHelper.executeSmelt(minion, world, Items.CLAY, 1, Items.TERRACOTTA, 1, session);
			}
			return false;
		}

		if (targetItem == Items.BRICK_STAIRS || targetItem == Items.BRICK_SLAB || targetItem == Items.BRICK_WALL) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.BRICKS) < 1) {
				craftBrickDerivative(minion, world, Items.BRICKS, session);
			}
			BlockPos cutterPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			if (cutterPos != null && MinionInventoryStorageHelper.countItemInInventory(inv, Items.BRICKS) >= 1) {
				int yield = targetItem == Items.BRICK_SLAB ? 2 : 1;
				return MinionBlockTransformHelper.executeStonecut(minion, world, Items.BRICKS, 1, targetItem, yield);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.BRICKS) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.BRICKS, 1);
				int yield = targetItem == Items.BRICK_SLAB ? 2 : 1;
				inv.addStack(new ItemStack(targetItem, yield));
				BlockPos tablePos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.CRAFTING_TABLE);
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, tablePos);
				return true;
			}
		}

		return false;
	}

	static boolean craftDeepslateDerivative(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		SimpleInventory inv = minion.getInventory();

		if (targetItem == Items.DEEPSLATE) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLED_DEEPSLATE) < 1) {
				MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.COBBLED_DEEPSLATE, 1, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLED_DEEPSLATE) >= 1) {
				return MinionBlockTransformHelper.executeSmelt(minion, world, Items.COBBLED_DEEPSLATE, 1, Items.DEEPSLATE, 1, session);
			}
			return false;
		}

		if (targetItem == Items.POLISHED_DEEPSLATE) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLED_DEEPSLATE) < 1) {
				MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.COBBLED_DEEPSLATE, 4, session);
			}
			BlockPos cutterPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			if (cutterPos != null && MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLED_DEEPSLATE) >= 1) {
				return MinionBlockTransformHelper.executeStonecut(minion, world, Items.COBBLED_DEEPSLATE, 1, Items.POLISHED_DEEPSLATE, 1);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLED_DEEPSLATE) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.COBBLED_DEEPSLATE, 1);
				inv.addStack(new ItemStack(Items.POLISHED_DEEPSLATE, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		if (targetItem == Items.DEEPSLATE_BRICKS) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.POLISHED_DEEPSLATE) < 1) {
				craftDeepslateDerivative(minion, world, Items.POLISHED_DEEPSLATE, session);
			}
			BlockPos cutterPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			if (cutterPos != null && MinionInventoryStorageHelper.countItemInInventory(inv, Items.POLISHED_DEEPSLATE) >= 1) {
				return MinionBlockTransformHelper.executeStonecut(minion, world, Items.POLISHED_DEEPSLATE, 1, Items.DEEPSLATE_BRICKS, 1);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.POLISHED_DEEPSLATE) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.POLISHED_DEEPSLATE, 1);
				inv.addStack(new ItemStack(Items.DEEPSLATE_BRICKS, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		if (targetItem == Items.DEEPSLATE_TILES) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.DEEPSLATE_BRICKS) < 1) {
				craftDeepslateDerivative(minion, world, Items.DEEPSLATE_BRICKS, session);
			}
			BlockPos cutterPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			if (cutterPos != null && MinionInventoryStorageHelper.countItemInInventory(inv, Items.DEEPSLATE_BRICKS) >= 1) {
				return MinionBlockTransformHelper.executeStonecut(minion, world, Items.DEEPSLATE_BRICKS, 1, Items.DEEPSLATE_TILES, 1);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.DEEPSLATE_BRICKS) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.DEEPSLATE_BRICKS, 1);
				inv.addStack(new ItemStack(Items.DEEPSLATE_TILES, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		if (targetItem == Items.CRACKED_DEEPSLATE_BRICKS) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.DEEPSLATE_BRICKS) < 1) {
				craftDeepslateDerivative(minion, world, Items.DEEPSLATE_BRICKS, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.DEEPSLATE_BRICKS) >= 1) {
				return MinionBlockTransformHelper.executeSmelt(minion, world, Items.DEEPSLATE_BRICKS, 1, Items.CRACKED_DEEPSLATE_BRICKS, 1, session);
			}
			return false;
		}

		Item baseBlock = resolveDeepslateBaseBlock(targetItem);
		if (MinionInventoryStorageHelper.countItemInInventory(inv, baseBlock) < 1) {
			craftDeepslateDerivative(minion, world, baseBlock, session);
		}
		if (MinionInventoryStorageHelper.countItemInInventory(inv, baseBlock) >= 1) {
			BlockPos cutterPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			int yield = isSlabItem(targetItem) ? 2 : 1;
			if (cutterPos != null) {
				return MinionBlockTransformHelper.executeStonecut(minion, world, baseBlock, 1, targetItem, yield);
			}
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, baseBlock, 1);
			inv.addStack(new ItemStack(targetItem, yield));
			MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
			return true;
		}

		return false;
	}

	private static Item resolveDeepslateBaseBlock(Item item) {
		String path = Registries.ITEM.getId(item).getPath();
		if (path.contains("tile")) return Items.DEEPSLATE_TILES;
		if (path.contains("brick")) return Items.DEEPSLATE_BRICKS;
		if (path.contains("polished")) return Items.POLISHED_DEEPSLATE;
		return Items.COBBLED_DEEPSLATE;
	}

	private static boolean isSlabItem(Item item) {
		return item.getDefaultStack().isIn(ItemTags.SLABS);
	}

	static boolean craftNetherBrickDerivative(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		SimpleInventory inv = minion.getInventory();

		if (targetItem == Items.NETHER_BRICK) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.NETHERRACK) < 1) {
				MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.NETHERRACK, 1, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.NETHERRACK) >= 1) {
				return MinionBlockTransformHelper.executeSmelt(minion, world, Items.NETHERRACK, 1, Items.NETHER_BRICK, 1, session);
			}
			return false;
		}

		if (targetItem == Items.NETHER_BRICKS) {
			while (MinionInventoryStorageHelper.countItemInInventory(inv, Items.NETHER_BRICK) < 4) {
				if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.NETHERRACK) < 1) {
					if (!MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.NETHERRACK, 4, session)) break;
				}
				if (!MinionBlockTransformHelper.executeSmelt(minion, world, Items.NETHERRACK, 1, Items.NETHER_BRICK, 1, session)) break;
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.NETHER_BRICK) >= 4) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.NETHER_BRICK, 4);
				inv.addStack(new ItemStack(Items.NETHER_BRICKS, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			} else if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.NETHER_BRICK) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.NETHER_BRICK, 1);
				inv.addStack(new ItemStack(Items.NETHER_BRICKS, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.NETHER_BRICKS) < 1) {
			craftNetherBrickDerivative(minion, world, Items.NETHER_BRICKS, session);
		}
		if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.NETHER_BRICKS) >= 1) {
			BlockPos cutterPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			int yield = isSlabItem(targetItem) ? 2 : 1;
			if (cutterPos != null) {
				return MinionBlockTransformHelper.executeStonecut(minion, world, Items.NETHER_BRICKS, 1, targetItem, yield);
			}
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.NETHER_BRICKS, 1);
			inv.addStack(new ItemStack(targetItem, yield));
			MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
			return true;
		}
		return false;
	}

	static boolean craftQuartzDerivative(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		SimpleInventory inv = minion.getInventory();

		if (targetItem == Items.SMOOTH_QUARTZ) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.QUARTZ_BLOCK) < 1) {
				craftQuartzDerivative(minion, world, Items.QUARTZ_BLOCK, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.QUARTZ_BLOCK) >= 1) {
				return MinionBlockTransformHelper.executeSmelt(minion, world, Items.QUARTZ_BLOCK, 1, Items.SMOOTH_QUARTZ, 1, session);
			}
			return false;
		}

		if (targetItem == Items.QUARTZ_BLOCK) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.QUARTZ) < 4) {
				MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.QUARTZ, 4, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.QUARTZ) >= 4) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.QUARTZ, 4);
				inv.addStack(new ItemStack(Items.QUARTZ_BLOCK, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			} else if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.QUARTZ) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.QUARTZ, 1);
				inv.addStack(new ItemStack(Items.QUARTZ_BLOCK, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.QUARTZ_BLOCK) < 1) {
			craftQuartzDerivative(minion, world, Items.QUARTZ_BLOCK, session);
		}
		if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.QUARTZ_BLOCK) >= 1) {
			BlockPos cutterPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			int yield = isSlabItem(targetItem) ? 2 : 1;
			if (cutterPos != null) {
				return MinionBlockTransformHelper.executeStonecut(minion, world, Items.QUARTZ_BLOCK, 1, targetItem, yield);
			}
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.QUARTZ_BLOCK, 1);
			inv.addStack(new ItemStack(targetItem, yield));
			MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
			return true;
		}
		return false;
	}

	static boolean craftBasaltDerivative(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		SimpleInventory inv = minion.getInventory();

		if (targetItem == Items.SMOOTH_BASALT) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.BASALT) < 1) {
				MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.BASALT, 1, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.BASALT) >= 1) {
				return MinionBlockTransformHelper.executeSmelt(minion, world, Items.BASALT, 1, Items.SMOOTH_BASALT, 1, session);
			}
			return false;
		}

		if (targetItem == Items.POLISHED_BASALT) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.BASALT) < 1) {
				MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.BASALT, 1, session);
			}
			BlockPos cutterPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			if (cutterPos != null && MinionInventoryStorageHelper.countItemInInventory(inv, Items.BASALT) >= 1) {
				return MinionBlockTransformHelper.executeStonecut(minion, world, Items.BASALT, 1, Items.POLISHED_BASALT, 1);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.BASALT) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.BASALT, 1);
				inv.addStack(new ItemStack(Items.POLISHED_BASALT, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}
		return false;
	}

	static boolean craftPolishedStoneDerivative(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		SimpleInventory inv = minion.getInventory();
		Item rawItem = resolveRawStoneForPolished(targetItem);
		Item polishedItem = resolvePolishedBaseForDerivative(targetItem);

		if (MinionInventoryStorageHelper.countItemInInventory(inv, polishedItem) < 1) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, rawItem) < 1) {
				MinionWorldGatheringHelper.quarryNaturalStone(minion, world, rawItem, 4, session);
			}
			BlockPos cutterPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			if (cutterPos != null && MinionInventoryStorageHelper.countItemInInventory(inv, rawItem) >= 1) {
				MinionBlockTransformHelper.executeStonecut(minion, world, rawItem, 1, polishedItem, 1);
			} else if (MinionInventoryStorageHelper.countItemInInventory(inv, rawItem) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, rawItem, 1);
				inv.addStack(new ItemStack(polishedItem, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
			}
		}

		if (targetItem == polishedItem) {
			return MinionInventoryStorageHelper.countItemInInventory(inv, polishedItem) >= 1;
		}

		if (MinionInventoryStorageHelper.countItemInInventory(inv, polishedItem) >= 1) {
			BlockPos cutterPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			int yield = isSlabItem(targetItem) ? 2 : 1;
			if (cutterPos != null) {
				return MinionBlockTransformHelper.executeStonecut(minion, world, polishedItem, 1, targetItem, yield);
			}
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, polishedItem, 1);
			inv.addStack(new ItemStack(targetItem, yield));
			MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
			return true;
		}
		return false;
	}

	static Item resolveRawStoneForPolished(Item item) {
		String path = Registries.ITEM.getId(item).getPath();
		if (path.contains("andesite")) return Items.ANDESITE;
		if (path.contains("diorite")) return Items.DIORITE;
		return Items.GRANITE;
	}

	static Item resolvePolishedBaseForDerivative(Item item) {
		String path = Registries.ITEM.getId(item).getPath();
		if (path.contains("andesite")) return Items.POLISHED_ANDESITE;
		if (path.contains("diorite")) return Items.POLISHED_DIORITE;
		return Items.POLISHED_GRANITE;
	}

	static boolean craftBlackstoneDerivative(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		SimpleInventory inv = minion.getInventory();

		if (targetItem == Items.POLISHED_BLACKSTONE) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.BLACKSTONE) < 1) {
				MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.BLACKSTONE, 1, session);
			}
			BlockPos cutterPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			if (cutterPos != null && MinionInventoryStorageHelper.countItemInInventory(inv, Items.BLACKSTONE) >= 1) {
				return MinionBlockTransformHelper.executeStonecut(minion, world, Items.BLACKSTONE, 1, Items.POLISHED_BLACKSTONE, 1);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.BLACKSTONE) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.BLACKSTONE, 1);
				inv.addStack(new ItemStack(Items.POLISHED_BLACKSTONE, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		if (targetItem == Items.POLISHED_BLACKSTONE_BRICKS) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.POLISHED_BLACKSTONE) < 1) {
				craftBlackstoneDerivative(minion, world, Items.POLISHED_BLACKSTONE, session);
			}
			BlockPos cutterPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			if (cutterPos != null && MinionInventoryStorageHelper.countItemInInventory(inv, Items.POLISHED_BLACKSTONE) >= 1) {
				return MinionBlockTransformHelper.executeStonecut(minion, world, Items.POLISHED_BLACKSTONE, 1, Items.POLISHED_BLACKSTONE_BRICKS, 1);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.POLISHED_BLACKSTONE) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.POLISHED_BLACKSTONE, 1);
				inv.addStack(new ItemStack(Items.POLISHED_BLACKSTONE_BRICKS, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		if (targetItem == Items.CRACKED_POLISHED_BLACKSTONE_BRICKS) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.POLISHED_BLACKSTONE_BRICKS) < 1) {
				craftBlackstoneDerivative(minion, world, Items.POLISHED_BLACKSTONE_BRICKS, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.POLISHED_BLACKSTONE_BRICKS) >= 1) {
				return MinionBlockTransformHelper.executeSmelt(minion, world, Items.POLISHED_BLACKSTONE_BRICKS, 1, Items.CRACKED_POLISHED_BLACKSTONE_BRICKS, 1, session);
			}
			return false;
		}

		Item baseBlock = resolveBlackstoneBaseBlock(targetItem);
		if (MinionInventoryStorageHelper.countItemInInventory(inv, baseBlock) < 1) {
			craftBlackstoneDerivative(minion, world, baseBlock, session);
		}
		if (MinionInventoryStorageHelper.countItemInInventory(inv, baseBlock) >= 1) {
			BlockPos cutterPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			int yield = isSlabItem(targetItem) ? 2 : 1;
			if (cutterPos != null) {
				return MinionBlockTransformHelper.executeStonecut(minion, world, baseBlock, 1, targetItem, yield);
			}
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, baseBlock, 1);
			inv.addStack(new ItemStack(targetItem, yield));
			MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
			return true;
		}

		return false;
	}

	private static Item resolveBlackstoneBaseBlock(Item item) {
		String path = Registries.ITEM.getId(item).getPath();
		if (path.contains("brick")) return Items.POLISHED_BLACKSTONE_BRICKS;
		if (path.contains("polished")) return Items.POLISHED_BLACKSTONE;
		return Items.BLACKSTONE;
	}

	static boolean craftTuffDerivative(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		SimpleInventory inv = minion.getInventory();

		if (targetItem == Items.POLISHED_TUFF) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.TUFF) < 1) {
				MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.TUFF, 1, session);
			}
			BlockPos cutterPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			if (cutterPos != null && MinionInventoryStorageHelper.countItemInInventory(inv, Items.TUFF) >= 1) {
				return MinionBlockTransformHelper.executeStonecut(minion, world, Items.TUFF, 1, Items.POLISHED_TUFF, 1);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.TUFF) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.TUFF, 1);
				inv.addStack(new ItemStack(Items.POLISHED_TUFF, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		if (targetItem == Items.TUFF_BRICKS) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.POLISHED_TUFF) < 1 && MinionInventoryStorageHelper.countItemInInventory(inv, Items.TUFF) < 1) {
				MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.TUFF, 1, session);
			}
			Item base = MinionInventoryStorageHelper.countItemInInventory(inv, Items.POLISHED_TUFF) >= 1 ? Items.POLISHED_TUFF : Items.TUFF;
			BlockPos cutterPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			if (cutterPos != null && MinionInventoryStorageHelper.countItemInInventory(inv, base) >= 1) {
				return MinionBlockTransformHelper.executeStonecut(minion, world, base, 1, Items.TUFF_BRICKS, 1);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, base) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, base, 1);
				inv.addStack(new ItemStack(Items.TUFF_BRICKS, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		Item baseBlock = resolveTuffBaseBlock(targetItem);
		if (MinionInventoryStorageHelper.countItemInInventory(inv, baseBlock) < 1) {
			craftTuffDerivative(minion, world, baseBlock, session);
		}
		if (MinionInventoryStorageHelper.countItemInInventory(inv, baseBlock) >= 1) {
			BlockPos cutterPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			int yield = isSlabItem(targetItem) ? 2 : 1;
			if (cutterPos != null) {
				return MinionBlockTransformHelper.executeStonecut(minion, world, baseBlock, 1, targetItem, yield);
			}
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, baseBlock, 1);
			inv.addStack(new ItemStack(targetItem, yield));
			MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
			return true;
		}

		return false;
	}

	private static Item resolveTuffBaseBlock(Item item) {
		String path = Registries.ITEM.getId(item).getPath();
		if (path.contains("brick")) return Items.TUFF_BRICKS;
		if (path.contains("polished")) return Items.POLISHED_TUFF;
		return Items.TUFF;
	}

	static boolean craftEndStoneDerivative(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		SimpleInventory inv = minion.getInventory();

		if (targetItem == Items.END_STONE_BRICKS) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.END_STONE) < 1) {
				MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.END_STONE, 1, session);
			}
			BlockPos cutterPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			if (cutterPos != null && MinionInventoryStorageHelper.countItemInInventory(inv, Items.END_STONE) >= 1) {
				return MinionBlockTransformHelper.executeStonecut(minion, world, Items.END_STONE, 1, Items.END_STONE_BRICKS, 1);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.END_STONE) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.END_STONE, 1);
				inv.addStack(new ItemStack(Items.END_STONE_BRICKS, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.END_STONE_BRICKS) < 1) {
			craftEndStoneDerivative(minion, world, Items.END_STONE_BRICKS, session);
		}
		if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.END_STONE_BRICKS) >= 1) {
			BlockPos cutterPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			int yield = isSlabItem(targetItem) ? 2 : 1;
			if (cutterPos != null) {
				return MinionBlockTransformHelper.executeStonecut(minion, world, Items.END_STONE_BRICKS, 1, targetItem, yield);
			}
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.END_STONE_BRICKS, 1);
			inv.addStack(new ItemStack(targetItem, yield));
			MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
			return true;
		}
		return false;
	}

	static boolean craftPurpurDerivative(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		SimpleInventory inv = minion.getInventory();

		if (targetItem == Items.PURPUR_BLOCK) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.POPPED_CHORUS_FRUIT) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.POPPED_CHORUS_FRUIT, 1);
				inv.addStack(new ItemStack(Items.PURPUR_BLOCK, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.PURPUR_BLOCK) < 1) {
			craftPurpurDerivative(minion, world, Items.PURPUR_BLOCK, session);
		}
		if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.PURPUR_BLOCK) >= 1) {
			BlockPos cutterPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			int yield = isSlabItem(targetItem) ? 2 : 1;
			if (cutterPos != null) {
				return MinionBlockTransformHelper.executeStonecut(minion, world, Items.PURPUR_BLOCK, 1, targetItem, yield);
			}
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.PURPUR_BLOCK, 1);
			inv.addStack(new ItemStack(targetItem, yield));
			MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
			return true;
		}
		return false;
	}

	static boolean craftPrismarineDerivative(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		SimpleInventory inv = minion.getInventory();

		Item baseBlock = resolvePrismarineBaseBlock(targetItem);
		if (MinionInventoryStorageHelper.countItemInInventory(inv, baseBlock) < 1) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.PRISMARINE_SHARD) >= 4) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.PRISMARINE_SHARD, 4);
				inv.addStack(new ItemStack(baseBlock, 1));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
			}
		}

		if (targetItem == baseBlock) {
			return MinionInventoryStorageHelper.countItemInInventory(inv, baseBlock) >= 1;
		}

		if (MinionInventoryStorageHelper.countItemInInventory(inv, baseBlock) >= 1) {
			BlockPos cutterPos = MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			int yield = isSlabItem(targetItem) ? 2 : 1;
			if (cutterPos != null) {
				return MinionBlockTransformHelper.executeStonecut(minion, world, baseBlock, 1, targetItem, yield);
			}
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, baseBlock, 1);
			inv.addStack(new ItemStack(targetItem, yield));
			MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
			return true;
		}
		return false;
	}

	private static Item resolvePrismarineBaseBlock(Item item) {
		String path = Registries.ITEM.getId(item).getPath();
		if (path.contains("dark")) return Items.DARK_PRISMARINE;
		if (path.contains("brick")) return Items.PRISMARINE_BRICKS;
		return Items.PRISMARINE;
	}
}
