package com.example.entity.ai.logistics;

import com.example.construction.ConstructionSession;
import com.example.entity.custom.MinionEntity;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Orchestrates smart block transformations, workstation smelting/stonecutting,
 * multi-tier crafting dispatch, and world-aware ingredient resolution.
 */
public final class MinionBlockTransformHelper {

	private MinionBlockTransformHelper() {}

	public static BlockPos findNearbyToolBlock(ServerWorld world, BlockPos center, int radius, Block... toolBlocks) {
		if (world == null || center == null || toolBlocks == null || toolBlocks.length == 0) {
			return null;
		}
		for (BlockPos pos : BlockPos.iterateOutwards(center, radius, 4, radius)) {
			BlockState state = world.getBlockState(pos);
			for (Block tb : toolBlocks) {
				if (state.isOf(tb)) {
					return pos.toImmutable();
				}
			}
		}
		return null;
	}

	private static boolean hasSmeltingFuel(SimpleInventory inv) {
		return ModRecipeCraftHelper.findFuelSlot(inv, null) != -1;
	}

	private static boolean ensureSmeltingFuel(MinionEntity minion, ServerWorld world, ConstructionSession session) {
		if (minion != null && minion.getFurnaceFuelTicks() >= ModRecipeCraftHelper.DEFAULT_SMELT_COST_TICKS) {
			return true;
		}
		SimpleInventory inv = minion.getInventory();
		if (hasSmeltingFuel(inv)) {
			return true;
		}

		if (MinionInventoryStorageHelper.countItemInInventory(inv, ItemTags.PLANKS) >= 1) {
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, ItemTags.PLANKS, 1);
			inv.addStack(new ItemStack(Items.STICK, 4));
			return true;
		}

		if (MinionWorldGatheringHelper.harvestWoodOrAgroForestry(minion, world, session)) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, ItemTags.LOGS) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, ItemTags.LOGS, 1);
				inv.addStack(new ItemStack(Items.OAK_PLANKS, 4));
			}
			return true;
		}

		if (MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.COAL, 1, session)) {
			return true;
		}

		return false;
	}

	static boolean executeSmelt(
		MinionEntity minion,
		ServerWorld world,
		Item inputItem,
		int inputCount,
		Item outputItem,
		int outputCount,
		ConstructionSession session
	) {
		SimpleInventory inv = minion.getInventory();
		if (MinionInventoryStorageHelper.countItemInInventory(inv, inputItem) < inputCount) {
			return false;
		}
		if (!ensureSmeltingFuel(minion, world, session)) {
			return false;
		}
		int[] fuelBudget = new int[] { minion.getFurnaceFuelTicks() };
		if (!ModRecipeCraftHelper.consumeFuelForSmelt(inv, fuelBudget, ModRecipeCraftHelper.DEFAULT_SMELT_COST_TICKS)) {
			return false;
		}
		minion.setFurnaceFuelTicks(fuelBudget[0]);

		BlockPos furnacePos = findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.FURNACE, Blocks.BLAST_FURNACE, Blocks.SMOKER);
		if (furnacePos == null) {
			ensureFurnaceWorkstation(minion, world, session);
		}

		MinionInventoryStorageHelper.consumeItemFromInventory(inv, inputItem, inputCount);
		MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(outputItem, outputCount));
		MinionToolCraftingHelper.playSmeltingFeedback(minion, world, furnacePos);
		return true;
	}

	private static boolean ensureFurnaceWorkstation(MinionEntity minion, ServerWorld world, ConstructionSession session) {
		SimpleInventory inv = minion.getInventory();
		if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.FURNACE) >= 1 || MinionInventoryStorageHelper.countItemInInventory(inv, Items.BLAST_FURNACE) >= 1 || MinionInventoryStorageHelper.countItemInInventory(inv, Items.SMOKER) >= 1) {
			return true;
		}
		if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLESTONE) < 8) {
			MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.COBBLESTONE, 8, session);
		}
		if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLESTONE) >= 8) {
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.COBBLESTONE, 8);
			inv.addStack(new ItemStack(Items.FURNACE, 1));
			return true;
		}
		return false;
	}

	static boolean executeStonecut(
		MinionEntity minion,
		ServerWorld world,
		Item inputItem,
		int inputCount,
		Item outputItem,
		int outputCount
	) {
		SimpleInventory inv = minion.getInventory();
		if (MinionInventoryStorageHelper.countItemInInventory(inv, inputItem) < inputCount) {
			return false;
		}
		BlockPos cutterPos = findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
		MinionInventoryStorageHelper.consumeItemFromInventory(inv, inputItem, inputCount);
		inv.addStack(new ItemStack(outputItem, outputCount));
		MinionToolCraftingHelper.playStonecutterFeedback(minion, world, cutterPos);
		return true;
	}

	public static boolean isTransformableResource(Item item) {
		if (item == null) return false;
		return isSmeltableBuildingResource(item)
			|| isSandstoneResource(item)
			|| isStoneBrickResource(item)
			|| isDeepslateDerivedResource(item)
			|| isBrickResource(item)
			|| isGlassResource(item)
			|| isNetherBrickResource(item)
			|| isQuartzDerivedResource(item)
			|| isBasaltDerivedResource(item)
			|| isPolishedStoneResource(item)
			|| isMetalDerivativeResource(item)
			|| isWoodenDerivative(item)
			|| isBlackstoneResource(item)
			|| isTuffResource(item)
			|| isEndStoneResource(item)
			|| isPurpurResource(item)
			|| isPrismarineResource(item)
			|| MinionSpecialtyCraftHelper.isScholasticResource(item)
			|| MinionSpecialtyCraftHelper.isConcreteResource(item)
			|| MinionSpecialtyCraftHelper.isMudResource(item)
			|| MinionSpecialtyCraftHelper.isRedstoneComponent(item)
			|| MinionSpecialtyCraftHelper.isCandleResource(item)
			|| MinionSpecialtyCraftHelper.isDecorResource(item)
			|| item == Items.FLINT
			|| item == Items.CHARCOAL
			|| item == Items.TORCH
			|| item == Items.SOUL_TORCH
			|| item == Items.WHITE_CARPET
			|| item.getDefaultStack().isIn(ItemTags.WOOL_CARPETS)
			|| MinionToolTransformHelper.isToolTransformableItem(item);
	}

	public static boolean isSmeltableBuildingResource(Item item) {
		if (item == null) return false;
		return item == Items.SMOOTH_STONE
			|| item == Items.SMOOTH_STONE_SLAB
			|| item == Items.STONE
			|| item == Items.DEEPSLATE
			|| item == Items.GLASS
			|| item == Items.SMOOTH_SANDSTONE
			|| item == Items.SMOOTH_RED_SANDSTONE
			|| item == Items.CRACKED_STONE_BRICKS
			|| item == Items.CRACKED_DEEPSLATE_BRICKS
			|| item == Items.SMOOTH_BASALT
			|| item == Items.SMOOTH_QUARTZ
			|| item == Items.TERRACOTTA
			|| item == Items.BRICK
			|| item == Items.CHARCOAL
			|| item == Items.IRON_INGOT
			|| item == Items.COPPER_INGOT
			|| item == Items.GOLD_INGOT
			|| item == Items.NETHER_BRICK;
	}

	public static boolean isSandstoneResource(Item item) {
		if (item == null) return false;
		return item == Items.SANDSTONE || item == Items.RED_SANDSTONE || isSandstoneDerivative(item);
	}

	public static boolean isStoneBrickResource(Item item) {
		if (item == null) return false;
		return item == Items.STONE_BRICKS || item == Items.CRACKED_STONE_BRICKS || item == Items.CHISELED_STONE_BRICKS
			|| item == Items.STONE_BRICK_STAIRS || item == Items.STONE_BRICK_SLAB || item == Items.STONE_BRICK_WALL
			|| item == Items.MOSSY_STONE_BRICKS || item == Items.MOSSY_STONE_BRICK_STAIRS || item == Items.MOSSY_STONE_BRICK_SLAB || item == Items.MOSSY_STONE_BRICK_WALL
			|| item == Items.COBBLESTONE_STAIRS || item == Items.COBBLESTONE_SLAB || item == Items.COBBLESTONE_WALL || item == Items.MOSSY_COBBLESTONE
			|| item == Items.STONE_STAIRS || item == Items.STONE_SLAB;
	}

	public static boolean isDeepslateDerivedResource(Item item) {
		if (item == null) return false;
		return item == Items.DEEPSLATE || item == Items.POLISHED_DEEPSLATE || item == Items.DEEPSLATE_BRICKS || item == Items.DEEPSLATE_TILES
			|| item == Items.CRACKED_DEEPSLATE_BRICKS || item == Items.CRACKED_DEEPSLATE_TILES || item == Items.CHISELED_DEEPSLATE
			|| item == Items.POLISHED_DEEPSLATE_STAIRS || item == Items.POLISHED_DEEPSLATE_SLAB || item == Items.POLISHED_DEEPSLATE_WALL
			|| item == Items.DEEPSLATE_BRICK_STAIRS || item == Items.DEEPSLATE_BRICK_SLAB || item == Items.DEEPSLATE_BRICK_WALL
			|| item == Items.DEEPSLATE_TILE_STAIRS || item == Items.DEEPSLATE_TILE_SLAB || item == Items.DEEPSLATE_TILE_WALL
			|| item == Items.COBBLED_DEEPSLATE_STAIRS || item == Items.COBBLED_DEEPSLATE_SLAB || item == Items.COBBLED_DEEPSLATE_WALL;
	}

	public static boolean isBrickResource(Item item) {
		if (item == null) return false;
		return item == Items.BRICK || item == Items.BRICKS || item == Items.BRICK_STAIRS || item == Items.BRICK_SLAB || item == Items.BRICK_WALL
			|| item == Items.CLAY_BALL || item == Items.CLAY || item == Items.TERRACOTTA
			|| item == Items.MUD_BRICKS || item == Items.MUD_BRICK_STAIRS || item == Items.MUD_BRICK_SLAB || item == Items.MUD_BRICK_WALL;
	}

	public static boolean isGlassResource(Item item) {
		if (item == null) return false;
		return item == Items.GLASS || item == Items.GLASS_PANE || item == Items.TINTED_GLASS;
	}

	public static boolean isNetherBrickResource(Item item) {
		if (item == null) return false;
		return item == Items.NETHER_BRICK || item == Items.NETHER_BRICKS || item == Items.NETHER_BRICK_STAIRS || item == Items.NETHER_BRICK_SLAB
			|| item == Items.NETHER_BRICK_WALL || item == Items.NETHER_BRICK_FENCE || item == Items.CHISELED_NETHER_BRICKS || item == Items.CRACKED_NETHER_BRICKS;
	}

	public static boolean isQuartzDerivedResource(Item item) {
		if (item == null) return false;
		return item == Items.QUARTZ_BLOCK || item == Items.SMOOTH_QUARTZ || item == Items.QUARTZ_STAIRS || item == Items.QUARTZ_SLAB
			|| item == Items.QUARTZ_BRICKS || item == Items.QUARTZ_PILLAR || item == Items.CHISELED_QUARTZ_BLOCK
			|| item == Items.SMOOTH_QUARTZ_STAIRS || item == Items.SMOOTH_QUARTZ_SLAB;
	}

	public static boolean isBasaltDerivedResource(Item item) {
		if (item == null) return false;
		return item == Items.POLISHED_BASALT || item == Items.SMOOTH_BASALT;
	}

	public static boolean isPolishedStoneResource(Item item) {
		if (item == null) return false;
		return item == Items.POLISHED_ANDESITE || item == Items.POLISHED_ANDESITE_STAIRS || item == Items.POLISHED_ANDESITE_SLAB
			|| item == Items.POLISHED_DIORITE || item == Items.POLISHED_DIORITE_STAIRS || item == Items.POLISHED_DIORITE_SLAB
			|| item == Items.POLISHED_GRANITE || item == Items.POLISHED_GRANITE_STAIRS || item == Items.POLISHED_GRANITE_SLAB;
	}

	public static boolean isBlackstoneResource(Item item) {
		if (item == null) return false;
		return item == Items.BLACKSTONE || item == Items.BLACKSTONE_STAIRS || item == Items.BLACKSTONE_SLAB || item == Items.BLACKSTONE_WALL
			|| item == Items.POLISHED_BLACKSTONE || item == Items.POLISHED_BLACKSTONE_STAIRS || item == Items.POLISHED_BLACKSTONE_SLAB
			|| item == Items.POLISHED_BLACKSTONE_WALL || item == Items.POLISHED_BLACKSTONE_BRICKS || item == Items.POLISHED_BLACKSTONE_BRICK_STAIRS
			|| item == Items.POLISHED_BLACKSTONE_BRICK_SLAB || item == Items.POLISHED_BLACKSTONE_BRICK_WALL || item == Items.CHISELED_POLISHED_BLACKSTONE
			|| item == Items.CRACKED_POLISHED_BLACKSTONE_BRICKS || item == Items.POLISHED_BLACKSTONE_BUTTON || item == Items.POLISHED_BLACKSTONE_PRESSURE_PLATE;
	}

	public static boolean isTuffResource(Item item) {
		if (item == null) return false;
		return item == Items.TUFF || item == Items.TUFF_STAIRS || item == Items.TUFF_SLAB || item == Items.TUFF_WALL
			|| item == Items.POLISHED_TUFF || item == Items.POLISHED_TUFF_STAIRS || item == Items.POLISHED_TUFF_SLAB || item == Items.POLISHED_TUFF_WALL
			|| item == Items.TUFF_BRICKS || item == Items.TUFF_BRICK_STAIRS || item == Items.TUFF_BRICK_SLAB || item == Items.TUFF_BRICK_WALL
			|| item == Items.CHISELED_TUFF || item == Items.CHISELED_TUFF_BRICKS;
	}

	public static boolean isEndStoneResource(Item item) {
		if (item == null) return false;
		return item == Items.END_STONE || item == Items.END_STONE_BRICKS || item == Items.END_STONE_BRICK_STAIRS || item == Items.END_STONE_BRICK_SLAB || item == Items.END_STONE_BRICK_WALL;
	}

	public static boolean isPurpurResource(Item item) {
		if (item == null) return false;
		return item == Items.PURPUR_BLOCK || item == Items.PURPUR_STAIRS || item == Items.PURPUR_SLAB || item == Items.PURPUR_PILLAR;
	}

	public static boolean isPrismarineResource(Item item) {
		if (item == null) return false;
		return item == Items.PRISMARINE || item == Items.PRISMARINE_STAIRS || item == Items.PRISMARINE_SLAB || item == Items.PRISMARINE_WALL
			|| item == Items.PRISMARINE_BRICKS || item == Items.PRISMARINE_BRICK_STAIRS || item == Items.PRISMARINE_BRICK_SLAB
			|| item == Items.DARK_PRISMARINE || item == Items.DARK_PRISMARINE_STAIRS || item == Items.DARK_PRISMARINE_SLAB;
	}

	public static boolean isMetalDerivativeResource(Item item) {
		if (item == null) return false;
		return item == Items.IRON_INGOT || item == Items.IRON_BARS || item == Items.CHAIN || item == Items.IRON_BLOCK
			|| item == Items.COPPER_INGOT || item == Items.COPPER_BLOCK || item == Items.CUT_COPPER || item == Items.CUT_COPPER_STAIRS || item == Items.CUT_COPPER_SLAB
			|| item == Items.GOLD_INGOT || item == Items.GOLD_BLOCK;
	}

	public static boolean isWoodenDerivative(Item item) {
		if (item == null) return false;
		ItemStack stack = item.getDefaultStack();
		return stack.isIn(ItemTags.WOODEN_STAIRS)
			|| stack.isIn(ItemTags.WOODEN_SLABS)
			|| stack.isIn(ItemTags.WOODEN_DOORS)
			|| stack.isIn(ItemTags.WOODEN_TRAPDOORS)
			|| stack.isIn(ItemTags.WOODEN_FENCES)
			|| stack.isIn(ItemTags.FENCE_GATES)
			|| stack.isIn(ItemTags.WOODEN_PRESSURE_PLATES)
			|| stack.isIn(ItemTags.WOODEN_BUTTONS)
			|| stack.isIn(ItemTags.SIGNS)
			|| stack.isIn(ItemTags.HANGING_SIGNS)
			|| item == Items.LADDER;
	}

	private static boolean isSandstoneDerivative(Item item) {
		return isNormalSandstoneDerivative(item) || isRedSandstoneDerivative(item);
	}

	private static boolean isNormalSandstoneDerivative(Item item) {
		return item == Items.CUT_SANDSTONE || item == Items.CHISELED_SANDSTONE || item == Items.SMOOTH_SANDSTONE
			|| item == Items.SANDSTONE_STAIRS || item == Items.SANDSTONE_SLAB || item == Items.SANDSTONE_WALL
			|| item == Items.CUT_SANDSTONE_SLAB || item == Items.SMOOTH_SANDSTONE_STAIRS || item == Items.SMOOTH_SANDSTONE_SLAB;
	}

	private static boolean isRedSandstoneDerivative(Item item) {
		return item == Items.CUT_RED_SANDSTONE || item == Items.CHISELED_RED_SANDSTONE || item == Items.SMOOTH_RED_SANDSTONE
			|| item == Items.RED_SANDSTONE_STAIRS || item == Items.RED_SANDSTONE_SLAB || item == Items.RED_SANDSTONE_WALL
			|| item == Items.CUT_RED_SANDSTONE_SLAB || item == Items.SMOOTH_RED_SANDSTONE_STAIRS || item == Items.SMOOTH_RED_SANDSTONE_SLAB;
	}

	public static boolean trySmartTransformation(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		if (minion == null || world == null || targetItem == null) return false;
		SimpleInventory inv = minion.getInventory();

		// Check new craftable categories
		if (MinionSpecialtyCraftHelper.isScholasticResource(targetItem)) {
			if (MinionSpecialtyCraftHelper.tryCraftScholasticResource(minion, world, targetItem, session)) return true;
		}
		if (MinionSpecialtyCraftHelper.isConcreteResource(targetItem)) {
			if (MinionSpecialtyCraftHelper.tryCraftConcreteResource(minion, world, targetItem, session)) return true;
		}
		if (MinionSpecialtyCraftHelper.isMudResource(targetItem)) {
			if (MinionSpecialtyCraftHelper.tryCraftMudResource(minion, world, targetItem, session)) return true;
		}
		if (MinionSpecialtyCraftHelper.isRedstoneComponent(targetItem)) {
			if (MinionSpecialtyCraftHelper.tryCraftRedstoneComponent(minion, world, targetItem, session)) return true;
		}
		if (MinionSpecialtyCraftHelper.isCandleResource(targetItem)) {
			if (MinionSpecialtyCraftHelper.tryCraftCandleResource(minion, world, targetItem, session)) return true;
		}
		if (MinionSpecialtyCraftHelper.isDecorResource(targetItem)) {
			if (MinionSpecialtyCraftHelper.tryCraftDecorResource(minion, world, targetItem, session)) return true;
		}

		// 1. Flint: 3 Gravel -> 1 Flint
		if (targetItem == Items.FLINT) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.GRAVEL) < 3) {
				MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.GRAVEL, 3, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.GRAVEL) >= 3) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.GRAVEL, 3);
				inv.addStack(new ItemStack(Items.FLINT, 1));
				MinionToolCraftingHelper.playSiftingFeedback(minion, world);
				return true;
			}
			return false;
		}

		// 2. Charcoal: Smelt Log in Furnace
		if (targetItem == Items.CHARCOAL) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, ItemTags.LOGS) < 1) {
				MinionWorldGatheringHelper.harvestWoodOrAgroForestry(minion, world, session);
			}
			Item log = MinionInventoryStorageHelper.findItemInInventory(inv, ItemTags.LOGS);
			if (log != null) {
				return executeSmelt(minion, world, log, 1, Items.CHARCOAL, 1, session);
			}
			return false;
		}

		// 3. Torches: Coal/Charcoal + Stick -> 4 Torches
		if (targetItem == Items.TORCH) {
			MinionToolCraftingHelper.ensureSticksAndPlanks(minion);
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COAL) < 1 && MinionInventoryStorageHelper.countItemInInventory(inv, Items.CHARCOAL) < 1) {
				if (!trySmartTransformation(minion, world, Items.CHARCOAL, session)) {
					MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.COAL, 1, session);
				}
			}
			Item fuelItem = MinionInventoryStorageHelper.countItemInInventory(inv, Items.COAL) >= 1 ? Items.COAL : (MinionInventoryStorageHelper.countItemInInventory(inv, Items.CHARCOAL) >= 1 ? Items.CHARCOAL : null);
			if (fuelItem != null && MinionInventoryStorageHelper.countItemInInventory(inv, Items.STICK) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, fuelItem, 1);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STICK, 1);
				inv.addStack(new ItemStack(Items.TORCH, 4));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
			return false;
		}

		// 4. Smooth Stone: Smelt Stone in Furnace
		if (targetItem == Items.SMOOTH_STONE) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.STONE) < 1) {
				if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLESTONE) < 1) {
					MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.COBBLESTONE, 1, session);
				}
				if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLESTONE) >= 1) {
					executeSmelt(minion, world, Items.COBBLESTONE, 1, Items.STONE, 1, session);
				}
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.STONE) >= 1) {
				return executeSmelt(minion, world, Items.STONE, 1, Items.SMOOTH_STONE, 1, session);
			}
			return false;
		}

		// 4b. Smooth Stone Slab: 1 Smooth Stone -> 2 via Stonecutter OR 3 Smooth Stone -> 6 Slabs (auto-smelting Stone/Cobble)
		if (targetItem == Items.SMOOTH_STONE_SLAB) {
			BlockPos cutterPos = findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.STONECUTTER);
			int neededSmooth = (cutterPos != null) ? 1 : 3;
			int haveSmooth = MinionInventoryStorageHelper.countItemInInventory(inv, Items.SMOOTH_STONE);
			if (haveSmooth < neededSmooth) {
				int missingSmooth = neededSmooth - haveSmooth;
				for (int i = 0; i < missingSmooth; i++) {
					if (!trySmartTransformation(minion, world, Items.SMOOTH_STONE, session)) {
						break;
					}
				}
			}
			haveSmooth = MinionInventoryStorageHelper.countItemInInventory(inv, Items.SMOOTH_STONE);
			if (cutterPos != null && haveSmooth >= 1) {
				return executeStonecut(minion, world, Items.SMOOTH_STONE, 1, Items.SMOOTH_STONE_SLAB, 2);
			}
			if (haveSmooth >= 3) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.SMOOTH_STONE, 3);
				inv.addStack(new ItemStack(Items.SMOOTH_STONE_SLAB, 6));
				BlockPos tablePos = findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.CRAFTING_TABLE);
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, tablePos);
				return true;
			}
			return false;
		}

		// 5. Stone: Smelt Cobblestone in Furnace
		if (targetItem == Items.STONE) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLESTONE) < 1) {
				MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.COBBLESTONE, 1, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLESTONE) >= 1) {
				return executeSmelt(minion, world, Items.COBBLESTONE, 1, Items.STONE, 1, session);
			}
			return false;
		}

		// 6. Sandstone: 4 Sand -> 1 Sandstone
		if (targetItem == Items.SANDSTONE) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.SAND) < 4) {
				MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.SAND, 4 - MinionInventoryStorageHelper.countItemInInventory(inv, Items.SAND), session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.SAND) >= 4) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.SAND, 4);
				inv.addStack(new ItemStack(Items.SANDSTONE, 1));
				BlockPos tablePos = findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.CRAFTING_TABLE);
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, tablePos);
				return true;
			}
			return false;
		}

		// 7. Red Sandstone: 4 Red Sand -> 1 Red Sandstone
		if (targetItem == Items.RED_SANDSTONE) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.RED_SAND) < 4) {
				MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.RED_SAND, 4 - MinionInventoryStorageHelper.countItemInInventory(inv, Items.RED_SAND), session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.RED_SAND) >= 4) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.RED_SAND, 4);
				inv.addStack(new ItemStack(Items.RED_SANDSTONE, 1));
				BlockPos tablePos = findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.CRAFTING_TABLE);
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, tablePos);
				return true;
			}
			return false;
		}

		// 8. Sandstone Variants
		if (isSandstoneDerivative(targetItem)) {
			Item baseSandstone = isRedSandstoneDerivative(targetItem) ? Items.RED_SANDSTONE : Items.SANDSTONE;
			if (MinionInventoryStorageHelper.countItemInInventory(inv, baseSandstone) < 1) {
				trySmartTransformation(minion, world, baseSandstone, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, baseSandstone) >= 1) {
				return MinionMasonryCraftHelper.craftSandstoneDerivative(minion, world, targetItem, baseSandstone, session);
			}
			return false;
		}

		// 9. Glass: Smelt Sand in Furnace
		if (targetItem == Items.GLASS) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.SAND) < 1 && MinionInventoryStorageHelper.countItemInInventory(inv, Items.RED_SAND) < 1) {
				MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.SAND, 1, session);
			}
			Item sandItem = MinionInventoryStorageHelper.countItemInInventory(inv, Items.SAND) >= 1 ? Items.SAND : (MinionInventoryStorageHelper.countItemInInventory(inv, Items.RED_SAND) >= 1 ? Items.RED_SAND : null);
			if (sandItem != null) {
				return executeSmelt(minion, world, sandItem, 1, Items.GLASS, 1, session);
			}
			return false;
		}

		// 10. Glass Pane: 6 Glass -> 16 Glass Panes
		if (targetItem == Items.GLASS_PANE) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.GLASS) < 6) {
				trySmartTransformation(minion, world, Items.GLASS, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.GLASS) >= 1) {
				int glassToUse = Math.min(MinionInventoryStorageHelper.countItemInInventory(inv, Items.GLASS), 6);
				int panesProduced = glassToUse >= 6 ? 16 : glassToUse * 2;
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.GLASS, glassToUse);
				inv.addStack(new ItemStack(Items.GLASS_PANE, panesProduced));
				BlockPos tablePos = findNearbyToolBlock(world, minion.getBlockPos(), 16, Blocks.CRAFTING_TABLE);
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, tablePos);
				return true;
			}
			return false;
		}

		// 11. Stone Bricks & Derivatives
		if (isStoneBrickResource(targetItem)) {
			return MinionMasonryCraftHelper.craftStoneBrickDerivative(minion, world, targetItem, session);
		}

		// 12. Bricks & Clay
		if (isBrickResource(targetItem)) {
			return MinionMasonryCraftHelper.craftBrickDerivative(minion, world, targetItem, session);
		}

		// 13. Deepslate Derivatives
		if (isDeepslateDerivedResource(targetItem)) {
			return MinionMasonryCraftHelper.craftDeepslateDerivative(minion, world, targetItem, session);
		}

		// 14. Nether Bricks Derivatives
		if (isNetherBrickResource(targetItem)) {
			return MinionMasonryCraftHelper.craftNetherBrickDerivative(minion, world, targetItem, session);
		}

		// 15. Quartz Derivatives
		if (isQuartzDerivedResource(targetItem)) {
			return MinionMasonryCraftHelper.craftQuartzDerivative(minion, world, targetItem, session);
		}

		// 16. Basalt Derivatives
		if (isBasaltDerivedResource(targetItem)) {
			return MinionMasonryCraftHelper.craftBasaltDerivative(minion, world, targetItem, session);
		}

		// 17. Polished Andesite / Diorite / Granite
		if (isPolishedStoneResource(targetItem)) {
			return MinionMasonryCraftHelper.craftPolishedStoneDerivative(minion, world, targetItem, session);
		}

		// 18. Metals (Iron Ingot, Iron Bars, Chains, etc.)
		if (isMetalDerivativeResource(targetItem)) {
			return MinionWoodMetalCraftHelper.craftMetalDerivative(minion, world, targetItem, session);
		}

		// 19. Wooden Derivatives (Stairs, Slabs, Fences, Gates, Doors, Trapdoors)
		if (isWoodenDerivative(targetItem)) {
			return MinionWoodMetalCraftHelper.craftWoodenDerivative(minion, world, targetItem, session);
		}

		// 20. Wool to Carpet
		if (targetItem == Items.WHITE_CARPET || targetItem.getDefaultStack().isIn(ItemTags.WOOL_CARPETS)) {
			Item woolItem = MinionInventoryStorageHelper.findItemInInventory(inv, ItemTags.WOOL);
			if (woolItem == null) {
				MinionMobProcurementHelper.synthesizeMaterial(inv, Items.WHITE_WOOL);
				woolItem = MinionInventoryStorageHelper.findItemInInventory(inv, ItemTags.WOOL);
			}
			if (woolItem != null && MinionInventoryStorageHelper.countItemInInventory(inv, woolItem) >= 2) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, woolItem, 2);
				inv.addStack(new ItemStack(targetItem, 3));
				MinionToolCraftingHelper.playCraftingFeedback(minion, world, null);
				return true;
			}
		}

		// 21. Blackstone Derivatives
		if (isBlackstoneResource(targetItem)) {
			return MinionMasonryCraftHelper.craftBlackstoneDerivative(minion, world, targetItem, session);
		}

		// 22. Tuff Derivatives
		if (isTuffResource(targetItem)) {
			return MinionMasonryCraftHelper.craftTuffDerivative(minion, world, targetItem, session);
		}

		// 23. End Stone Derivatives
		if (isEndStoneResource(targetItem)) {
			return MinionMasonryCraftHelper.craftEndStoneDerivative(minion, world, targetItem, session);
		}

		// 24. Purpur Derivatives
		if (isPurpurResource(targetItem)) {
			return MinionMasonryCraftHelper.craftPurpurDerivative(minion, world, targetItem, session);
		}

		// 25. Prismarine Derivatives
		if (isPrismarineResource(targetItem)) {
			return MinionMasonryCraftHelper.craftPrismarineDerivative(minion, world, targetItem, session);
		}

		return false;
	}

	public static boolean tryCraftBlockFromInventory(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		if (minion == null || targetItem == null) return false;
		SimpleInventory inv = minion.getInventory();
		if (MinionInventoryStorageHelper.countItemInInventory(inv, targetItem) > 0) return true;

		// 0.5 In-world tool transformations (Axe stripping logs/wood/bamboo, copper scrape/de-wax, Shears pumpkin carving, Hoe de-coarsing)
		if (MinionToolTransformHelper.tryTransformBlockWithTool(minion, world, targetItem, session)) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, targetItem) > 0) return true;
		}

		// 1. Planks from logs in inventory
		if (MinionWorldGatheringHelper.isPlanksItem(targetItem)) {
			MinionWorldGatheringHelper.convertLogsToPlanks(minion, targetItem);
			if (MinionInventoryStorageHelper.countItemInInventory(inv, targetItem) > 0) return true;
		}

		// 2. Wooden derivative from planks or logs in inventory
		if (isWoodenDerivative(targetItem)) {
			MinionWoodMetalCraftHelper.craftWoodenDerivative(minion, world, targetItem, session);
			if (MinionInventoryStorageHelper.countItemInInventory(inv, targetItem) > 0) return true;
		}

		// 3. Smart transformation (stone, deepslate, sandstone, bricks, metals, etc.)
		if (isTransformableResource(targetItem)) {
			trySmartTransformation(minion, world, targetItem, session);
			if (MinionInventoryStorageHelper.countItemInInventory(inv, targetItem) > 0) return true;
		}

		// 4. Workstations & utilities (chests, barrels, crafting table, furnace, ladder, torch)
		if (MinionMobProcurementHelper.isWorkstationResource(targetItem)) {
			MinionMobProcurementHelper.synthesizeWorkstation(minion, world, targetItem, session);
			if (MinionInventoryStorageHelper.countItemInInventory(inv, targetItem) > 0) return true;
		}

		// 5. Mob material synthesis (wool from string, slime blocks, bones, leather)
		if (MinionMobProcurementHelper.synthesizeMaterial(inv, targetItem)) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, targetItem) > 0) return true;
		}

		// 6. Dynamic RecipeManager fallback (supports modded crafting, stonecutting, and smelting recipes)
		if (ModRecipeCraftHelper.tryCraftViaRecipeManager(minion, world, targetItem, session)) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, targetItem) > 0) return true;
		}

		return MinionInventoryStorageHelper.countItemInInventory(inv, targetItem) > 0;
	}

	/**
	 * World-aware ingredient lookup that combines Sovereign's built-in vanilla pipelines with
	 * live {@link net.minecraft.recipe.RecipeManager} inspection for modded blocks and items.
	 */
	public static List<Item> getCraftingIngredients(ServerWorld world, Item targetItem) {
		List<Item> base = getCraftingIngredients(targetItem);
		List<Item> toolSources = MinionToolTransformHelper.getToolTransformSourceItems(targetItem);
		List<Item> dynamic = (world != null && targetItem != null)
			? ModRecipeCraftHelper.getRecipeManagerIngredients(world, targetItem)
			: Collections.emptyList();
		if (toolSources.isEmpty() && dynamic.isEmpty()) {
			return base;
		}
		java.util.LinkedHashSet<Item> merged = new java.util.LinkedHashSet<>(base);
		merged.addAll(toolSources);
		if (world != null) {
			for (Item toolSource : toolSources) {
				merged.addAll(ModRecipeCraftHelper.getRecipeManagerIngredients(world, toolSource));
			}
		}
		merged.addAll(dynamic);
		return new ArrayList<>(merged);
	}

	public static List<Item> getCraftingIngredients(Item targetItem) {
		if (targetItem == null) return Collections.emptyList();
		List<Item> ingredients = new ArrayList<>(MinionToolTransformHelper.getToolTransformSourceItems(targetItem));

		if (isWoodenDerivative(targetItem)) {
			Item planks = MinionWoodMetalCraftHelper.resolvePlanksForWoodenItem(targetItem);
			ingredients.add(planks);
			Item log = MinionWorldGatheringHelper.resolveLogForWoodenItem(targetItem);
			if (log != null) ingredients.add(log);
			ingredients.add(Items.OAK_PLANKS);
			ingredients.add(Items.OAK_LOG);
			ingredients.add(Items.STICK);
			return ingredients;
		}

		if (MinionWorldGatheringHelper.isPlanksItem(targetItem)) {
			Item log = MinionWorldGatheringHelper.resolveLogForWoodenItem(targetItem);
			if (log != null) ingredients.add(log);
			ingredients.add(Items.OAK_LOG);
			return ingredients;
		}

		if (isStoneBrickResource(targetItem) || targetItem == Items.STONE_STAIRS || targetItem == Items.STONE_SLAB || targetItem == Items.SMOOTH_STONE || targetItem == Items.SMOOTH_STONE_SLAB) {
			if (targetItem == Items.SMOOTH_STONE_SLAB) {
				ingredients.add(Items.SMOOTH_STONE);
			}
			ingredients.add(Items.STONE_BRICKS);
			ingredients.add(Items.STONE);
			ingredients.add(Items.COBBLESTONE);
			ingredients.add(Items.COAL);
			ingredients.add(Items.CHARCOAL);
			return ingredients;
		}

		if (isDeepslateDerivedResource(targetItem)) {
			ingredients.add(Items.DEEPSLATE_TILES);
			ingredients.add(Items.DEEPSLATE_BRICKS);
			ingredients.add(Items.POLISHED_DEEPSLATE);
			ingredients.add(Items.COBBLED_DEEPSLATE);
			ingredients.add(Items.DEEPSLATE);
			return ingredients;
		}

		if (isSandstoneDerivative(targetItem)) {
			String path = Registries.ITEM.getId(targetItem).getPath();
			if (path.contains("red")) {
				ingredients.add(Items.CUT_RED_SANDSTONE);
				ingredients.add(Items.RED_SANDSTONE);
				ingredients.add(Items.RED_SAND);
			} else {
				ingredients.add(Items.CUT_SANDSTONE);
				ingredients.add(Items.SANDSTONE);
				ingredients.add(Items.SAND);
			}
			return ingredients;
		}

		if (isBrickResource(targetItem)) {
			ingredients.add(Items.BRICKS);
			ingredients.add(Items.BRICK);
			ingredients.add(Items.CLAY);
			ingredients.add(Items.CLAY_BALL);
			return ingredients;
		}

		if (isGlassResource(targetItem)) {
			ingredients.add(Items.GLASS);
			ingredients.add(Items.SAND);
			return ingredients;
		}

		if (isNetherBrickResource(targetItem)) {
			ingredients.add(Items.NETHER_BRICKS);
			ingredients.add(Items.NETHER_BRICK);
			ingredients.add(Items.NETHERRACK);
			return ingredients;
		}

		if (isQuartzDerivedResource(targetItem)) {
			ingredients.add(Items.QUARTZ_BLOCK);
			ingredients.add(Items.QUARTZ);
			return ingredients;
		}

		if (isBasaltDerivedResource(targetItem)) {
			ingredients.add(Items.SMOOTH_BASALT);
			ingredients.add(Items.POLISHED_BASALT);
			ingredients.add(Items.BASALT);
			return ingredients;
		}

		if (isPolishedStoneResource(targetItem)) {
			ingredients.add(MinionMasonryCraftHelper.resolvePolishedBaseForDerivative(targetItem));
			ingredients.add(MinionMasonryCraftHelper.resolveRawStoneForPolished(targetItem));
			return ingredients;
		}

		if (isBlackstoneResource(targetItem)) {
			ingredients.add(Items.POLISHED_BLACKSTONE_BRICKS);
			ingredients.add(Items.POLISHED_BLACKSTONE);
			ingredients.add(Items.BLACKSTONE);
			return ingredients;
		}

		if (isTuffResource(targetItem)) {
			ingredients.add(Items.TUFF_BRICKS);
			ingredients.add(Items.POLISHED_TUFF);
			ingredients.add(Items.TUFF);
			return ingredients;
		}

		if (isEndStoneResource(targetItem)) {
			ingredients.add(Items.END_STONE_BRICKS);
			ingredients.add(Items.END_STONE);
			return ingredients;
		}

		if (isPurpurResource(targetItem)) {
			ingredients.add(Items.PURPUR_BLOCK);
			ingredients.add(Items.POPPED_CHORUS_FRUIT);
			ingredients.add(Items.CHORUS_FRUIT);
			return ingredients;
		}

		if (isPrismarineResource(targetItem)) {
			ingredients.add(Items.DARK_PRISMARINE);
			ingredients.add(Items.PRISMARINE_BRICKS);
			ingredients.add(Items.PRISMARINE);
			ingredients.add(Items.PRISMARINE_SHARD);
			return ingredients;
		}

		if (isMetalDerivativeResource(targetItem)) {
			ingredients.add(Items.IRON_INGOT);
			ingredients.add(Items.COPPER_INGOT);
			ingredients.add(Items.GOLD_INGOT);
			ingredients.add(Items.RAW_IRON);
			ingredients.add(Items.RAW_COPPER);
			ingredients.add(Items.RAW_GOLD);
			return ingredients;
		}

		if (MinionMobProcurementHelper.isWorkstationResource(targetItem)) {
			ingredients.add(Items.OAK_PLANKS);
			ingredients.add(Items.SPRUCE_PLANKS);
			ingredients.add(Items.OAK_LOG);
			ingredients.add(Items.COBBLESTONE);
			return ingredients;
		}

		if (MinionSpecialtyCraftHelper.isScholasticResource(targetItem)) {
			if (targetItem == Items.LECTERN) {
				ingredients.add(Items.BOOKSHELF);
				ingredients.add(Items.OAK_SLAB);
			}
			if (targetItem == Items.BOOKSHELF || targetItem == Items.LECTERN) {
				ingredients.add(Items.BOOK);
				ingredients.add(Items.OAK_PLANKS);
			}
			ingredients.add(Items.PAPER);
			ingredients.add(Items.LEATHER);
			ingredients.add(Items.SUGAR_CANE);
			return ingredients;
		}

		if (MinionSpecialtyCraftHelper.isConcreteResource(targetItem)) {
			ingredients.add(Items.SAND);
			ingredients.add(Items.GRAVEL);
			return ingredients;
		}

		if (MinionSpecialtyCraftHelper.isMudResource(targetItem)) {
			ingredients.add(Items.PACKED_MUD);
			ingredients.add(Items.MUD);
			ingredients.add(Items.DIRT);
			ingredients.add(Items.WHEAT);
			return ingredients;
		}

		if (MinionSpecialtyCraftHelper.isRedstoneComponent(targetItem)) {
			if (targetItem == Items.PISTON) {
				ingredients.add(Items.OAK_PLANKS);
				ingredients.add(Items.COBBLESTONE);
				ingredients.add(Items.IRON_INGOT);
				ingredients.add(Items.REDSTONE);
			} else if (targetItem == Items.STICKY_PISTON) {
				ingredients.add(Items.PISTON);
				ingredients.add(Items.SLIME_BALL);
			} else if (targetItem == Items.OBSERVER) {
				ingredients.add(Items.COBBLESTONE);
				ingredients.add(Items.REDSTONE);
				ingredients.add(Items.QUARTZ);
			} else if (targetItem == Items.DROPPER) {
				ingredients.add(Items.COBBLESTONE);
				ingredients.add(Items.REDSTONE);
			} else if (targetItem == Items.DISPENSER) {
				ingredients.add(Items.DROPPER);
				ingredients.add(Items.BOW);
			} else if (targetItem == Items.REPEATER) {
				ingredients.add(Items.STONE);
				ingredients.add(Items.REDSTONE_TORCH);
				ingredients.add(Items.REDSTONE);
			} else if (targetItem == Items.COMPARATOR) {
				ingredients.add(Items.STONE);
				ingredients.add(Items.REDSTONE_TORCH);
				ingredients.add(Items.QUARTZ);
			} else if (targetItem == Items.DAYLIGHT_DETECTOR) {
				ingredients.add(Items.OAK_PLANKS);
				ingredients.add(Items.QUARTZ);
				ingredients.add(Items.GLASS);
			} else if (targetItem == Items.REDSTONE_LAMP) {
				ingredients.add(Items.GLOWSTONE);
				ingredients.add(Items.REDSTONE);
			} else if (targetItem == Items.TARGET) {
				ingredients.add(Items.HAY_BLOCK);
				ingredients.add(Items.REDSTONE);
			} else if (targetItem == Items.HOPPER) {
				ingredients.add(Items.IRON_INGOT);
				ingredients.add(Items.CHEST);
			} else if (targetItem == Items.REDSTONE_BLOCK) {
				ingredients.add(Items.REDSTONE);
			} else if (targetItem == Items.REDSTONE_TORCH) {
				ingredients.add(Items.REDSTONE);
				ingredients.add(Items.STICK);
			} else if (targetItem == Items.TRIPWIRE_HOOK) {
				ingredients.add(Items.IRON_INGOT);
				ingredients.add(Items.STICK);
				ingredients.add(Items.OAK_PLANKS);
			} else if (targetItem == Items.LEVER) {
				ingredients.add(Items.COBBLESTONE);
				ingredients.add(Items.STICK);
			}
			return ingredients;
		}

		if (MinionSpecialtyCraftHelper.isCandleResource(targetItem)) {
			ingredients.add(Items.HONEYCOMB);
			ingredients.add(Items.STRING);
			return ingredients;
		}

		if (MinionSpecialtyCraftHelper.isDecorResource(targetItem)) {
			ingredients.add(Items.STICK);
			ingredients.add(Items.OAK_LOG);
			ingredients.add(Items.COAL);
			ingredients.add(Items.CHARCOAL);
			ingredients.add(Items.LEATHER);
			ingredients.add(Items.BRICK);
			return ingredients;
		}

		return ingredients;
	}

	/**
	 * Returns true if consuming {@code amountToConsume} of {@code item} leaves enough copies to satisfy
	 * direct unbuilt tasks requiring {@code item} in {@code session} (prevents crafting cannibalization).
	 */
	public static boolean canConsumeForCraft(ConstructionSession session, Item item, int currentInInventory, int amountToConsume) {
		if (session == null || item == null || VanillaCraftabilitySolver.isRenewableRawExemptFromReservation(item)) {
			return true;
		}
		int reserved = session.getRemainingDirectCountForItem(item);
		if (reserved <= 0) {
			return true;
		}
		return (currentInInventory - amountToConsume) >= reserved;
	}

	/**
	 * Chest-aware reservation check: counts accessible nearby storage (cached) alongside the minion's
	 * backpack so items sitting safely in chests don't falsely block crafting recipes like Pistons.
	 */
	public static boolean canConsumeForCraft(
		ConstructionSession session,
		ServerWorld world,
		BlockPos center,
		java.util.UUID ownerUuid,
		Item item,
		int currentInInventory,
		int amountToConsume
	) {
		if (session == null || item == null || VanillaCraftabilitySolver.isRenewableRawExemptFromReservation(item)) {
			return true;
		}
		int reserved = session.getRemainingDirectCountForItem(item);
		if (reserved <= 0) {
			return true;
		}
		if (currentInInventory - amountToConsume >= reserved) {
			return true;
		}
		if (world == null || center == null) {
			return false;
		}
		int inStorage = MinionInventoryStorageHelper.countItemsInNearbyContainersCached(
			world,
			center,
			MinionHarvestingHelper.VILLAGE_CONTAINER_SEARCH_RADIUS,
			MinionHarvestingHelper.VILLAGE_CONTAINER_VERTICAL_RADIUS,
			ownerUuid
		).getOrDefault(item, 0);
		return (currentInInventory + inStorage - amountToConsume) >= reserved;
	}

	public static boolean canConsumeForCraft(ConstructionSession session, MinionEntity minion, ServerWorld world, Item item, int currentInInventory, int amountToConsume) {
		return canConsumeForCraft(
			session,
			world,
			minion != null ? minion.getBlockPos() : null,
			minion != null ? minion.getOwnerUuid() : (session != null ? session.getOwnerUuid() : null),
			item,
			currentInInventory,
			amountToConsume
		);
	}

	/**
	 * Collects all required block items and crafting/smelting ingredients for uncompleted tasks in {@code session}.
	 */
	public static java.util.Set<Item> collectSessionCraftingInputs(ServerWorld world, ConstructionSession session) {
		if (world == null || session == null) {
			return Collections.emptySet();
		}
		java.util.Set<Item> seenReq = new java.util.HashSet<>();
		java.util.Set<Item> protectedInputs = new java.util.HashSet<>();
		for (var task : session.getTasks()) {
			if (task.isCompleted()) continue;
			Item req = task.getBlueprintBlock().getRequiredItem();
			if (req != null && req != Items.AIR && seenReq.add(req)) {
				protectedInputs.add(req);
				protectedInputs.addAll(getCraftingIngredients(world, req));
			}
		}
		return protectedInputs;
	}
}
