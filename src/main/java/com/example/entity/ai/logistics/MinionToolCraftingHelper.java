package com.example.entity.ai.logistics;

import com.example.entity.custom.MinionEntity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.AxeItem;
import net.minecraft.item.FlintAndSteelItem;
import net.minecraft.item.HoeItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.PickaxeItem;
import net.minecraft.item.ShearsItem;
import net.minecraft.item.ShovelItem;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;

/**
 * Manages survival tool verification, autonomous tool crafting, and workstation
 * audio/particle feedback for minion harvesting and crafting.
 */
public final class MinionToolCraftingHelper {

	private MinionToolCraftingHelper() {}

	public static boolean ensureTool(MinionEntity minion, ServerWorld world, Class<?> toolClass) {
		if (minion == null) return false;
		ItemStack mainhand = minion.getMainHandStack();
		if (com.example.entity.custom.ModEquipmentCompat.matchesToolClass(mainhand, toolClass)
			&& (!mainhand.isDamageable() || mainhand.getDamage() < mainhand.getMaxDamage() - 1)) {
			return true;
		}

		// Search inventory for an undamaged instance
		int toolSlot = findToolSlot(minion.getInventory(), toolClass);
		if (toolSlot != -1) {
			ItemStack tool = minion.getInventory().getStack(toolSlot);
			ItemStack oldMain = minion.getMainHandStack();
			minion.equipStack(EquipmentSlot.MAINHAND, tool);
			minion.getInventory().setStack(toolSlot, oldMain);
			return true;
		}

		// Try crafting tool if missing
		if (toolClass == HoeItem.class) {
			return craftHoe(minion, world);
		} else if (toolClass == ShovelItem.class) {
			craftShovel(minion, world);
			return toolClass.isInstance(minion.getMainHandStack().getItem());
		} else if (toolClass == AxeItem.class) {
			craftAxe(minion, world);
			return toolClass.isInstance(minion.getMainHandStack().getItem());
		} else if (toolClass == PickaxeItem.class) {
			craftPickaxe(minion, world);
			return toolClass.isInstance(minion.getMainHandStack().getItem());
		} else if (toolClass == ShearsItem.class) {
			return craftShears(minion, world);
		} else if (toolClass == FlintAndSteelItem.class) {
			return craftFlintAndSteel(minion, world);
		}
		return false;
	}

	static void ensureAppropriateTool(MinionEntity minion, ServerWorld world, Item requiredItem) {
		boolean needsPickaxe = isPickaxeResource(requiredItem);
		boolean needsShovel = isShovelResource(requiredItem);
		boolean needsAxe = MinionWorldGatheringHelper.isWoodResource(requiredItem);

		if (needsPickaxe) {
			ensureTool(minion, world, PickaxeItem.class);
		} else if (needsShovel) {
			ensureTool(minion, world, ShovelItem.class);
		} else if (needsAxe) {
			ensureTool(minion, world, AxeItem.class);
		}
	}

	public static boolean isShovelResource(Item item) {
		if (item == null) return false;
		return item == Items.DIRT
			|| item == Items.SAND
			|| item == Items.RED_SAND
			|| item == Items.GRAVEL
			|| item == Items.FLINT
			|| item == Items.CLAY
			|| item == Items.CLAY_BALL
			|| item == Items.SOUL_SAND
			|| item == Items.SOUL_SOIL
			|| item == Items.MUD;
	}

	public static boolean isPickaxeResource(Item item) {
		if (item == null) return false;
		if (isShovelResource(item) || MinionWorldGatheringHelper.isWoodResource(item)) return false;
		return MinionWorldGatheringHelper.isQuarryResource(item) || MinionBlockTransformHelper.isTransformableResource(item) || MinionMobProcurementHelper.isWorkstationResource(item);
	}

	private static void giveOrEquipTool(MinionEntity minion, ItemStack tool) {
		if (minion.getMainHandStack().isEmpty()) {
			minion.equipStack(EquipmentSlot.MAINHAND, tool);
		} else {
			ItemStack current = minion.getMainHandStack();
			if (!minion.getInventory().addStack(current).isEmpty()) {
				minion.dropStack(current);
			}
			minion.equipStack(EquipmentSlot.MAINHAND, tool);
		}
	}

	public static boolean craftHoe(MinionEntity minion, ServerWorld world) {
		ensureSticksAndPlanks(minion);
		SimpleInventory inv = minion.getInventory();

		int cobble = MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLESTONE);
		int sticks = MinionInventoryStorageHelper.countItemInInventory(inv, Items.STICK);
		if (cobble >= 2 && sticks >= 2) {
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.COBBLESTONE, 2);
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STICK, 2);
			giveOrEquipTool(minion, new ItemStack(Items.STONE_HOE));
			playCraftingFeedback(minion, world, null);
			return true;
		}

		int planks = MinionInventoryStorageHelper.countItemInInventory(inv, ItemTags.PLANKS);
		if (planks >= 2 && sticks >= 2) {
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, ItemTags.PLANKS, 2);
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STICK, 2);
			giveOrEquipTool(minion, new ItemStack(Items.WOODEN_HOE));
			playCraftingFeedback(minion, world, null);
			return true;
		}
		return tryCraftToolViaRecipes(minion, world, Items.IRON_HOE, Items.STONE_HOE, Items.WOODEN_HOE);
	}

	private static boolean tryCraftToolViaRecipes(MinionEntity minion, ServerWorld world, Item... candidates) {
		if (minion == null || world == null || candidates == null) return false;
		SimpleInventory inv = minion.getInventory();
		for (Item toolItem : candidates) {
			if (ModRecipeCraftHelper.tryCraftViaRecipeManager(minion, world, toolItem, null)) {
				int slot = MinionInventoryStorageHelper.countItemInInventory(inv, toolItem) > 0 ? findExactSlot(inv, toolItem) : -1;
				if (slot != -1) {
					ItemStack crafted = inv.removeStack(slot, 1);
					giveOrEquipTool(minion, crafted);
					return true;
				}
			}
		}
		return false;
	}

	private static int findExactSlot(SimpleInventory inv, Item item) {
		for (int i = 0; i < inv.size(); i++) {
			ItemStack s = inv.getStack(i);
			if (!s.isEmpty() && s.isOf(item)) return i;
		}
		return -1;
	}

	public static boolean craftShears(MinionEntity minion, ServerWorld world) {
		SimpleInventory inv = minion.getInventory();
		int iron = MinionInventoryStorageHelper.countItemInInventory(inv, Items.IRON_INGOT);
		if (iron >= 2) {
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.IRON_INGOT, 2);
			giveOrEquipTool(minion, new ItemStack(Items.SHEARS));
			playCraftingFeedback(minion, world, null);
			return true;
		}
		return tryCraftToolViaRecipes(minion, world, Items.SHEARS);
	}

	public static boolean craftFlintAndSteel(MinionEntity minion, ServerWorld world) {
		SimpleInventory inv = minion.getInventory();
		int iron = MinionInventoryStorageHelper.countItemInInventory(inv, Items.IRON_INGOT);
		int flint = MinionInventoryStorageHelper.countItemInInventory(inv, Items.FLINT);
		if (iron >= 1 && flint >= 1) {
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.IRON_INGOT, 1);
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.FLINT, 1);
			giveOrEquipTool(minion, new ItemStack(Items.FLINT_AND_STEEL));
			playCraftingFeedback(minion, world, null);
			return true;
		}
		return tryCraftToolViaRecipes(minion, world, Items.FLINT_AND_STEEL);
	}

	private static void craftShovel(MinionEntity minion, ServerWorld world) {
		ensureSticksAndPlanks(minion);
		SimpleInventory inv = minion.getInventory();

		int cobble = MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLESTONE);
		int sticks = MinionInventoryStorageHelper.countItemInInventory(inv, Items.STICK);
		if (cobble >= 1 && sticks >= 2) {
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.COBBLESTONE, 1);
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STICK, 2);
			giveOrEquipTool(minion, new ItemStack(Items.STONE_SHOVEL));
			playCraftingFeedback(minion, world, null);
			return;
		}

		int planks = MinionInventoryStorageHelper.countItemInInventory(inv, ItemTags.PLANKS);
		if (planks >= 1 && sticks >= 2) {
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, ItemTags.PLANKS, 1);
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STICK, 2);
			giveOrEquipTool(minion, new ItemStack(Items.WOODEN_SHOVEL));
			playCraftingFeedback(minion, world, null);
			return;
		}
		tryCraftToolViaRecipes(minion, world, Items.IRON_SHOVEL, Items.STONE_SHOVEL, Items.WOODEN_SHOVEL);
	}

	private static void craftPickaxe(MinionEntity minion, ServerWorld world) {
		ensureSticksAndPlanks(minion);
		SimpleInventory inv = minion.getInventory();

		// Prefer stone pickaxe if cobblestone available
		int cobble = MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLESTONE);
		int sticks = MinionInventoryStorageHelper.countItemInInventory(inv, Items.STICK);
		if (cobble >= 3 && sticks >= 2) {
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.COBBLESTONE, 3);
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STICK, 2);
			giveOrEquipTool(minion, new ItemStack(Items.STONE_PICKAXE));
			playCraftingFeedback(minion, world);
			return;
		}

		int planks = MinionInventoryStorageHelper.countItemInInventory(inv, ItemTags.PLANKS);
		if (planks >= 3 && sticks >= 2) {
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, ItemTags.PLANKS, 3);
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STICK, 2);
			giveOrEquipTool(minion, new ItemStack(Items.WOODEN_PICKAXE));
			playCraftingFeedback(minion, world);
			return;
		}
		tryCraftToolViaRecipes(minion, world, Items.IRON_PICKAXE, Items.STONE_PICKAXE, Items.WOODEN_PICKAXE);
	}

	private static void craftAxe(MinionEntity minion, ServerWorld world) {
		ensureSticksAndPlanks(minion);
		SimpleInventory inv = minion.getInventory();

		int cobble = MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLESTONE);
		int sticks = MinionInventoryStorageHelper.countItemInInventory(inv, Items.STICK);
		if (cobble >= 3 && sticks >= 2) {
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.COBBLESTONE, 3);
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STICK, 2);
			giveOrEquipTool(minion, new ItemStack(Items.STONE_AXE));
			playCraftingFeedback(minion, world);
			return;
		}

		int planks = MinionInventoryStorageHelper.countItemInInventory(inv, ItemTags.PLANKS);
		if (planks >= 3 && sticks >= 2) {
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, ItemTags.PLANKS, 3);
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STICK, 2);
			giveOrEquipTool(minion, new ItemStack(Items.WOODEN_AXE));
			playCraftingFeedback(minion, world);
			return;
		}
		tryCraftToolViaRecipes(minion, world, Items.IRON_AXE, Items.STONE_AXE, Items.WOODEN_AXE);
	}

	static void ensureSticksAndPlanks(MinionEntity minion) {
		SimpleInventory inv = minion.getInventory();
		// If sticks < 2 and planks >= 2, craft 4 sticks
		if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.STICK) < 2) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, ItemTags.PLANKS) >= 2) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, ItemTags.PLANKS, 2);
				inv.addStack(new ItemStack(Items.STICK, 4));
			} else if (MinionInventoryStorageHelper.countItemInInventory(inv, ItemTags.LOGS) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, ItemTags.LOGS, 1);
				inv.addStack(new ItemStack(Items.OAK_PLANKS, 4));
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, ItemTags.PLANKS, 2);
				inv.addStack(new ItemStack(Items.STICK, 4));
			}
		}

		// If planks < 3 and minion has logs, convert 1 log into 4 planks
		if (MinionInventoryStorageHelper.countItemInInventory(inv, ItemTags.PLANKS) < 3 && MinionInventoryStorageHelper.countItemInInventory(inv, ItemTags.LOGS) >= 1) {
			MinionInventoryStorageHelper.consumeItemFromInventory(inv, ItemTags.LOGS, 1);
			inv.addStack(new ItemStack(Items.OAK_PLANKS, 4));
		}
	}

	static void playCraftingFeedback(MinionEntity minion, ServerWorld world) {
		playCraftingFeedback(minion, world, null);
	}

	static void playCraftingFeedback(MinionEntity minion, ServerWorld world, BlockPos toolBlockPos) {
		BlockPos soundPos = toolBlockPos != null ? toolBlockPos : minion.getBlockPos();
		world.playSound(null, soundPos, SoundEvents.BLOCK_WOOD_PLACE, SoundCategory.BLOCKS, 0.8F, 1.2F);
		world.spawnParticles(ParticleTypes.CRIT, soundPos.getX() + 0.5D, soundPos.getY() + 0.8D, soundPos.getZ() + 0.5D, 5, 0.2D, 0.2D, 0.2D, 0.05D);
	}

	static void playSmeltingFeedback(MinionEntity minion, ServerWorld world, BlockPos toolBlockPos) {
		BlockPos soundPos = toolBlockPos != null ? toolBlockPos : minion.getBlockPos();
		world.playSound(null, soundPos, SoundEvents.BLOCK_FURNACE_FIRE_CRACKLE, SoundCategory.BLOCKS, 0.9F, 1.0F);
		world.spawnParticles(ParticleTypes.FLAME, soundPos.getX() + 0.5D, soundPos.getY() + 0.6D, soundPos.getZ() + 0.5D, 6, 0.2D, 0.2D, 0.2D, 0.02D);
		world.spawnParticles(ParticleTypes.SMOKE, soundPos.getX() + 0.5D, soundPos.getY() + 0.9D, soundPos.getZ() + 0.5D, 4, 0.15D, 0.2D, 0.15D, 0.01D);
	}

	static void playStonecutterFeedback(MinionEntity minion, ServerWorld world, BlockPos toolBlockPos) {
		BlockPos soundPos = toolBlockPos != null ? toolBlockPos : minion.getBlockPos();
		world.playSound(null, soundPos, SoundEvents.UI_STONECUTTER_TAKE_RESULT, SoundCategory.BLOCKS, 0.9F, 1.0F);
		world.spawnParticles(ParticleTypes.CRIT, soundPos.getX() + 0.5D, soundPos.getY() + 0.6D, soundPos.getZ() + 0.5D, 6, 0.2D, 0.2D, 0.2D, 0.05D);
	}

	static void playSiftingFeedback(MinionEntity minion, ServerWorld world) {
		world.playSound(null, minion.getX(), minion.getY(), minion.getZ(), SoundEvents.BLOCK_GRAVEL_BREAK, SoundCategory.PLAYERS, 0.8F, 1.2F);
		world.spawnParticles(ParticleTypes.CRIT, minion.getX(), minion.getY() + 0.5D, minion.getZ(), 4, 0.2D, 0.2D, 0.2D, 0.05D);
	}

	private static int findToolSlot(SimpleInventory inv, Class<?> toolClass) {
		for (int i = 0; i < inv.size(); i++) {
			ItemStack stack = inv.getStack(i);
			if (!stack.isEmpty() && com.example.entity.custom.ModEquipmentCompat.matchesToolClass(stack, toolClass)) {
				if (!stack.isDamageable() || stack.getDamage() < stack.getMaxDamage() - 1) {
					return i;
				}
			}
		}
		return -1;
	}
}
