package com.example.entity.ai.logistics;

import com.example.construction.ConstructionSession;
import com.example.entity.custom.MinionEntity;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.entity.LivingEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Public facade and top-level survival harvesting orchestrator for Builder/Miner minions.
 * Delegates specialized responsibilities to cohesive helpers in {@code com.example.entity.ai.logistics}:
 * <ul>
 *   <li>{@link MinionInventoryStorageHelper} — inventory hygiene, container discovery, modded storage, and chest offloading</li>
 *   <li>{@link MinionToolCraftingHelper} — survival tool checks, self-crafting, and workstation audio/particle feedback</li>
 *   <li>{@link MinionWorldGatheringHelper} — agro-forestry, quarrying, water scooping, flora foraging, and protection guards</li>
 *   <li>{@link MinionBlockTransformHelper} — smart block transformations, smelting/stonecutting, and ingredient resolution</li>
 *   <li>{@link MinionMasonryCraftHelper} — stone, sandstone, brick, deepslate, and mineral derivative crafting</li>
 *   <li>{@link MinionWoodMetalCraftHelper} — wooden and metal/copper derivative crafting</li>
 *   <li>{@link MinionSpecialtyCraftHelper} — scholastic, concrete, mud, redstone, candle, decor crafting, and palette fallbacks</li>
 *   <li>{@link MinionMobProcurementHelper} — warrior hunting contracts, mob synthesis, and workstation crafting</li>
 * </ul>
 */
public final class MinionHarvestingHelper {

	public static final int VILLAGE_CONTAINER_SEARCH_RADIUS = 128;
	public static final int VILLAGE_CONTAINER_VERTICAL_RADIUS = 64;
	public static final boolean STRICT_RESOURCE_ORIGIN_CHEST_OR_INVENTORY_ONLY = true;
	public static final int DEFAULT_SAPLING_SPACING = 3;
	public static final int ORCHARD_SAPLING_SPACING = 4;

	private MinionHarvestingHelper() {}

	/**
	 * Attempts to autonomously harvest or acquire a required construction resource from the surrounding world
	 * (natural trees, natural terrain stone/earth, wild flora, water sources).
	 *
	 * @param minion       The builder minion.
	 * @param world        The server world.
	 * @param requiredItem The item needed for construction.
	 * @param session      The active construction session.
	 * @return True if the required item was obtained and placed in the minion's inventory.
	 */
	public static boolean tryAutonomousHarvest(
		MinionEntity minion,
		ServerWorld world,
		Item requiredItem,
		ConstructionSession session
	) {
		if (minion == null || world == null || requiredItem == null) {
			return false;
		}

		// Blocks or non-blocks that cannot be found naturally in the world are strictly CHESTS OR INVENTORY ONLY.
		if (!isNaturallyOccurringWorldResource(requiredItem)) {
			return false;
		}

		// 1. Tool check & chest procurement/crafting: ensure appropriate tool is equipped
		MinionToolCraftingHelper.ensureAppropriateTool(minion, world, requiredItem, session);

		// 2. Natural Tree Timber Harvesting (Logs only; strictly natural wild trees)
		if (requiredItem.getDefaultStack().isIn(ItemTags.LOGS)) {
			if (MinionWorldGatheringHelper.harvestWoodOrAgroForestry(minion, world, session, requiredItem)) {
				return hasItemInInventory(minion, requiredItem);
			}
		}

		// 2.5 Natural Wild Flora & Crops Foraging (Sugar cane, bamboo, pumpkins, sweet berries, glow berries, seeds)
		if (isForageableWorldResource(requiredItem)) {
			if (forageNaturalFlora(minion, world, requiredItem, 1, session)) {
				return hasItemInInventory(minion, requiredItem);
			}
		}

		// 3. Natural Stone, Deepslate, Earth, Sand, Clay, Gravel Quarrying (strictly from natural terrain)
		if (isNaturallyOccurringWorldResource(requiredItem) && requiredItem != Items.WATER_BUCKET && !requiredItem.getDefaultStack().isIn(ItemTags.LOGS)) {
			if (MinionWorldGatheringHelper.quarryNaturalStone(minion, world, requiredItem, 1, session)) {
				return hasItemInInventory(minion, requiredItem);
			}
		}

		// 4. Water Gathering: Scoop natural water source with bucket
		if (requiredItem == Items.WATER_BUCKET) {
			if (gatherWaterBucket(minion, world, session)) {
				return hasItemInInventory(minion, requiredItem);
			}
		}

		return false;
	}

	public static boolean isHarvestable(Item item) {
		// Only naturally occurring raw resources that exist in the world can be autonomously gathered.
		// Any blocks or non-blocks that cannot be found naturally in the world are CHESTS OR INVENTORY ONLY.
		return isNaturallyOccurringWorldResource(item);
	}

	public static Map<Item, Integer> countItemsInNearbyContainers(
		ServerWorld world,
		BlockPos center,
		int horizontalRadius,
		int verticalRadius,
		Set<BlockPos> outContainersFound,
		UUID ownerUuid
	) {
		return MinionInventoryStorageHelper.countItemsInNearbyContainers(world, center, horizontalRadius, verticalRadius, outContainersFound, ownerUuid);
	}

	public static Map<Item, Integer> countItemsInNearbyContainers(
		ServerWorld world,
		BlockPos center,
		int horizontalRadius,
		int verticalRadius,
		Set<BlockPos> outContainersFound
	) {
		return MinionInventoryStorageHelper.countItemsInNearbyContainers(world, center, horizontalRadius, verticalRadius, outContainersFound);
	}

	public static Map<Item, Integer> countItemsInNearbyContainers(
		ServerWorld world,
		BlockPos center,
		int horizontalRadius,
		int verticalRadius
	) {
		return MinionInventoryStorageHelper.countItemsInNearbyContainers(world, center, horizontalRadius, verticalRadius);
	}

	public static Map<Item, Integer> countItemsInNearbyContainers(
		ServerWorld world,
		BlockPos center
	) {
		return MinionInventoryStorageHelper.countItemsInNearbyContainers(world, center);
	}

	public static boolean isDiscardableCreativeItem(Item item) {
		return MinionInventoryStorageHelper.isDiscardableCreativeItem(item);
	}

	public static void checkAndDepositExcessMaterials(
		MinionEntity minion,
		ServerWorld world,
		ConstructionSession session
	) {
		MinionInventoryStorageHelper.checkAndDepositExcessMaterials(minion, world, session);
	}

	public static void checkAndDepositExcessMaterials(
		MinionEntity minion,
		ServerWorld world,
		ConstructionSession session,
		boolean forceAllExcess
	) {
		MinionInventoryStorageHelper.checkAndDepositExcessMaterials(minion, world, session, forceAllExcess);
	}

	public static BlockPos findChestInNearbyContainers(ServerWorld world, BlockPos center, int radius) {
		return MinionInventoryStorageHelper.findChestInNearbyContainers(world, center, radius);
	}

	public static Item withdrawChestItemFromContainer(ServerWorld world, BlockPos containerPos) {
		return MinionInventoryStorageHelper.withdrawChestItemFromContainer(world, containerPos);
	}

	public static BlockPos deployAutonomousChest(MinionEntity minion, ServerWorld world, ConstructionSession session) {
		return MinionInventoryStorageHelper.deployAutonomousChest(minion, world, session);
	}

	public static BlockPos findNearbyChestWithSpace(ServerWorld world, BlockPos center, int radius) {
		return MinionInventoryStorageHelper.findNearbyChestWithSpace(world, center, radius);
	}

	public static BlockPos findNearbyChestWithSpace(ServerWorld world, BlockPos center, int horizontalRadius, int verticalRadius) {
		return MinionInventoryStorageHelper.findNearbyChestWithSpace(world, center, horizontalRadius, verticalRadius);
	}

	public static BlockPos findNearbyChestWithSpace(
		ServerWorld world,
		BlockPos center,
		int horizontalRadius,
		int verticalRadius,
		List<ItemStack> sampleStacks
	) {
		return MinionInventoryStorageHelper.findNearbyChestWithSpace(world, center, horizontalRadius, verticalRadius, sampleStacks);
	}

	public static boolean isInventoryFull(SimpleInventory inv) {
		return MinionInventoryStorageHelper.isInventoryFull(inv);
	}

	public static boolean isMinedMaterial(ItemStack stack) {
		return MinionInventoryStorageHelper.isMinedMaterial(stack);
	}

	public static Inventory getContainerInventory(ServerWorld world, BlockPos pos) {
		return MinionInventoryStorageHelper.getContainerInventory(world, pos);
	}

	public static List<BlockPos> findNearbyStorageBlocks(ServerWorld world, BlockPos center, int horizontalRadius, UUID ownerUuid) {
		return MinionInventoryStorageHelper.findNearbyStorageBlocks(world, center, horizontalRadius, ownerUuid);
	}

	public static boolean depositStackIntoInventory(ItemStack stack, Inventory targetInv) {
		return MinionInventoryStorageHelper.depositStackIntoInventory(stack, targetInv);
	}

	public static ItemStack depositStackIntoNearbyContainer(ItemStack stack, ServerWorld world, BlockPos searchCenter, ConstructionSession session, java.util.UUID ownerUuid) {
		return MinionInventoryStorageHelper.depositStackIntoNearbyContainer(stack, world, searchCenter, session, ownerUuid);
	}

	public static boolean offloadMinedItemsToStorages(MinionEntity minion, ServerWorld world, ConstructionSession session) {
		return MinionInventoryStorageHelper.offloadMinedItemsToStorages(minion, world, session);
	}

	public static void giveOrDropItem(MinionEntity minion, ItemStack stack) {
		MinionInventoryStorageHelper.giveOrDropItem(minion, stack);
	}

	public static boolean isProtectedWaterSource(ServerWorld world, BlockPos pos, ConstructionSession session) {
		return MinionWorldGatheringHelper.isProtectedWaterSource(world, pos, session);
	}

	public static boolean isInfiniteWaterSource(ServerWorld world, BlockPos pos) {
		return MinionWorldGatheringHelper.isInfiniteWaterSource(world, pos);
	}

	public static boolean withdrawBucketFromNearbyContainers(MinionEntity minion, ServerWorld world, int radius) {
		return MinionWorldGatheringHelper.withdrawBucketFromNearbyContainers(minion, world, radius);
	}

	public static boolean gatherWaterBucket(MinionEntity minion, ServerWorld world, ConstructionSession session) {
		return MinionWorldGatheringHelper.gatherWaterBucket(minion, world, session);
	}

	public static boolean gatherWaterBucket(MinionEntity minion, ServerWorld world) {
		return MinionWorldGatheringHelper.gatherWaterBucket(minion, world);
	}

	public static boolean isNaturalTreeLog(ServerWorld world, BlockPos pos) {
		return MinionWorldGatheringHelper.isNaturalTreeLog(world, pos);
	}

	public static boolean isProtectedBlock(
		ServerWorld world,
		BlockPos pos,
		ConstructionSession session,
		UUID ownerUuid
	) {
		return MinionWorldGatheringHelper.isProtectedBlock(world, pos, session, ownerUuid);
	}

	public static boolean hasAdjacentLava(ServerWorld world, BlockPos pos) {
		return MinionWorldGatheringHelper.hasAdjacentLava(world, pos);
	}

	public static boolean ensureTool(MinionEntity minion, ServerWorld world, Class<?> toolClass) {
		return MinionToolCraftingHelper.ensureTool(minion, world, toolClass);
	}

	public static boolean ensureTool(MinionEntity minion, ServerWorld world, Class<?> toolClass, ConstructionSession session) {
		return MinionToolCraftingHelper.ensureTool(minion, world, toolClass, session);
	}

	public static boolean isShovelResource(Item item) {
		return MinionToolCraftingHelper.isShovelResource(item);
	}

	public static boolean isPickaxeResource(Item item) {
		return MinionToolCraftingHelper.isPickaxeResource(item);
	}

	public static boolean craftHoe(MinionEntity minion, ServerWorld world) {
		return MinionToolCraftingHelper.craftHoe(minion, world);
	}

	public static boolean craftShears(MinionEntity minion, ServerWorld world) {
		return MinionToolCraftingHelper.craftShears(minion, world);
	}

	public static boolean craftFlintAndSteel(MinionEntity minion, ServerWorld world) {
		return MinionToolCraftingHelper.craftFlintAndSteel(minion, world);
	}

	public static boolean isLogOrStem(Item item) {
		return MinionWorldGatheringHelper.isLogOrStem(item);
	}

	public static Item resolvePlanksForLog(Item logItem) {
		return MinionWorldGatheringHelper.resolvePlanksForLog(logItem);
	}

	public static Item resolveLogForWoodenItem(Item targetItem) {
		return MinionWorldGatheringHelper.resolveLogForWoodenItem(targetItem);
	}

	public static void convertLogsToPlanks(MinionEntity minion, Item requiredPlanks) {
		MinionWorldGatheringHelper.convertLogsToPlanks(minion, requiredPlanks);
	}

	public static boolean hasNearbySaplingOrTrunk(ServerWorld world, BlockPos pos, int horizontalRadius) {
		return MinionWorldGatheringHelper.hasNearbySaplingOrTrunk(world, pos, horizontalRadius);
	}

	public static BlockPos findPlantingPosition(ServerWorld world, BlockPos center, ConstructionSession session, UUID ownerUuid) {
		return MinionWorldGatheringHelper.findPlantingPosition(world, center, session, ownerUuid);
	}

	public static boolean hasItemInInventory(MinionEntity minion, Item item) {
		return MinionInventoryStorageHelper.hasItemInInventory(minion, item);
	}

	public static int countItemInInventory(SimpleInventory inv, Item item) {
		return MinionInventoryStorageHelper.countItemInInventory(inv, item);
	}

	public static int countItemInInventory(SimpleInventory inv, net.minecraft.registry.tag.TagKey<Item> tag) {
		return MinionInventoryStorageHelper.countItemInInventory(inv, tag);
	}

	public static void consumeItemFromInventory(SimpleInventory inv, Item item, int amount) {
		MinionInventoryStorageHelper.consumeItemFromInventory(inv, item, amount);
	}

	public static void consumeItemFromInventory(SimpleInventory inv, net.minecraft.registry.tag.TagKey<Item> tag, int amount) {
		MinionInventoryStorageHelper.consumeItemFromInventory(inv, tag, amount);
	}

	public static boolean isWoodResource(Item item) {
		return MinionWorldGatheringHelper.isWoodResource(item);
	}

	public static boolean isNaturallyOccurringWorldResource(Item item) {
		return MinionWorldGatheringHelper.isNaturallyOccurringWorldResource(item);
	}

	public static boolean isQuarryResource(Item item) {
		return MinionWorldGatheringHelper.isQuarryResource(item);
	}

	public static BlockPos findNearbyToolBlock(ServerWorld world, BlockPos center, int radius, Block... toolBlocks) {
		return MinionBlockTransformHelper.findNearbyToolBlock(world, center, radius, toolBlocks);
	}

	public static boolean isTransformableResource(Item item) {
		return MinionBlockTransformHelper.isTransformableResource(item);
	}

	public static boolean isSmeltableBuildingResource(Item item) {
		return MinionBlockTransformHelper.isSmeltableBuildingResource(item);
	}

	public static boolean isSandstoneResource(Item item) {
		return MinionBlockTransformHelper.isSandstoneResource(item);
	}

	public static boolean isStoneBrickResource(Item item) {
		return MinionBlockTransformHelper.isStoneBrickResource(item);
	}

	public static boolean isDeepslateDerivedResource(Item item) {
		return MinionBlockTransformHelper.isDeepslateDerivedResource(item);
	}

	public static boolean isBrickResource(Item item) {
		return MinionBlockTransformHelper.isBrickResource(item);
	}

	public static boolean isGlassResource(Item item) {
		return MinionBlockTransformHelper.isGlassResource(item);
	}

	public static boolean isNetherBrickResource(Item item) {
		return MinionBlockTransformHelper.isNetherBrickResource(item);
	}

	public static boolean isQuartzDerivedResource(Item item) {
		return MinionBlockTransformHelper.isQuartzDerivedResource(item);
	}

	public static boolean isBasaltDerivedResource(Item item) {
		return MinionBlockTransformHelper.isBasaltDerivedResource(item);
	}

	public static boolean isPolishedStoneResource(Item item) {
		return MinionBlockTransformHelper.isPolishedStoneResource(item);
	}

	public static boolean isBlackstoneResource(Item item) {
		return MinionBlockTransformHelper.isBlackstoneResource(item);
	}

	public static boolean isTuffResource(Item item) {
		return MinionBlockTransformHelper.isTuffResource(item);
	}

	public static boolean isEndStoneResource(Item item) {
		return MinionBlockTransformHelper.isEndStoneResource(item);
	}

	public static boolean isPurpurResource(Item item) {
		return MinionBlockTransformHelper.isPurpurResource(item);
	}

	public static boolean isPrismarineResource(Item item) {
		return MinionBlockTransformHelper.isPrismarineResource(item);
	}

	public static boolean isMetalDerivativeResource(Item item) {
		return MinionBlockTransformHelper.isMetalDerivativeResource(item);
	}

	public static boolean isWoodenDerivative(Item item) {
		return MinionBlockTransformHelper.isWoodenDerivative(item);
	}

	public static boolean trySmartTransformation(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		return MinionBlockTransformHelper.trySmartTransformation(minion, world, targetItem, session);
	}

	public static Item resolvePlanksForWoodenItem(Item item) {
		return MinionWoodMetalCraftHelper.resolvePlanksForWoodenItem(item);
	}

	public static boolean tryCraftBlockFromInventory(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		return MinionBlockTransformHelper.tryCraftBlockFromInventory(minion, world, targetItem, session);
	}

	public static List<Item> getCraftingIngredients(ServerWorld world, Item targetItem) {
		return MinionBlockTransformHelper.getCraftingIngredients(world, targetItem);
	}

	public static List<Item> getCraftingIngredients(Item targetItem) {
		return MinionBlockTransformHelper.getCraftingIngredients(targetItem);
	}

	public static boolean isMobProcurementResource(Item item) {
		return MinionMobProcurementHelper.isMobProcurementResource(item);
	}

	public static boolean isWoolResource(Item item) {
		return MinionMobProcurementHelper.isWoolResource(item);
	}

	public static boolean isTargetMobForResource(LivingEntity entity, Item requiredItem) {
		return MinionMobProcurementHelper.isTargetMobForResource(entity, requiredItem);
	}

	public static boolean isSafeHuntTarget(LivingEntity target, UUID ownerUuid) {
		return MinionMobProcurementHelper.isSafeHuntTarget(target, ownerUuid);
	}

	public static boolean isSynthesisSource(Item sourceItem, Item targetItem) {
		return MinionMobProcurementHelper.isSynthesisSource(sourceItem, targetItem);
	}

	public static boolean synthesizeMaterial(SimpleInventory inv, Item targetItem) {
		return MinionMobProcurementHelper.synthesizeMaterial(inv, targetItem);
	}

	public static MinionEntity findNearbyAvailableWarrior(MinionEntity requester, ServerWorld world, double radius) {
		return MinionMobProcurementHelper.findNearbyAvailableWarrior(requester, world, radius);
	}

	public static LivingEntity findCandidateMobForProcurement(
		MinionEntity requester,
		ServerWorld world,
		Item requiredItem,
		double radius
	) {
		return MinionMobProcurementHelper.findCandidateMobForProcurement(requester, world, requiredItem, radius);
	}

	public static boolean commissionWarriorHunt(
		MinionEntity builder,
		MinionEntity warrior,
		LivingEntity targetMob,
		Item requiredItem,
		ServerWorld world
	) {
		return MinionMobProcurementHelper.commissionWarriorHunt(builder, warrior, targetMob, requiredItem, world);
	}

	public static boolean tryAutonomousMobHunting(
		MinionEntity builder,
		ServerWorld world,
		Item requiredItem
	) {
		return MinionMobProcurementHelper.tryAutonomousMobHunting(builder, world, requiredItem);
	}

	public static void processMobHuntingDrops(MinionEntity warrior, LivingEntity slainTarget, ServerWorld world) {
		MinionMobProcurementHelper.processMobHuntingDrops(warrior, slainTarget, world);
	}

	public static List<ItemStack> resolveMobDropsForProcurement(LivingEntity slainTarget, Item requiredItem) {
		return MinionMobProcurementHelper.resolveMobDropsForProcurement(slainTarget, requiredItem);
	}

	public static boolean deliverProcuredItemToRequester(
		MinionEntity warrior,
		UUID requesterUuid,
		Item requiredItem,
		ServerWorld world
	) {
		return MinionMobProcurementHelper.deliverProcuredItemToRequester(warrior, requesterUuid, requiredItem, world);
	}

	public static boolean isWorkstationResource(Item item) {
		return MinionMobProcurementHelper.isWorkstationResource(item);
	}

	public static boolean synthesizeWorkstation(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		return MinionMobProcurementHelper.synthesizeWorkstation(minion, world, targetItem, session);
	}

	public static boolean isForageableWorldResource(Item item) {
		return MinionWorldGatheringHelper.isForageableWorldResource(item);
	}

	public static boolean forageNaturalFlora(
		MinionEntity minion,
		ServerWorld world,
		Item requiredItem,
		int maxCount,
		ConstructionSession session
	) {
		return MinionWorldGatheringHelper.forageNaturalFlora(minion, world, requiredItem, maxCount, session);
	}

	public static boolean isScholasticResource(Item item) {
		return MinionSpecialtyCraftHelper.isScholasticResource(item);
	}

	public static boolean tryCraftScholasticResource(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		return MinionSpecialtyCraftHelper.tryCraftScholasticResource(minion, world, targetItem, session);
	}

	public static boolean isConcreteResource(Item item) {
		return MinionSpecialtyCraftHelper.isConcreteResource(item);
	}

	public static boolean tryCraftConcreteResource(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		return MinionSpecialtyCraftHelper.tryCraftConcreteResource(minion, world, targetItem, session);
	}

	public static boolean isMudResource(Item item) {
		return MinionSpecialtyCraftHelper.isMudResource(item);
	}

	public static boolean tryCraftMudResource(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		return MinionSpecialtyCraftHelper.tryCraftMudResource(minion, world, targetItem, session);
	}

	public static boolean isRedstoneComponent(Item item) {
		return MinionSpecialtyCraftHelper.isRedstoneComponent(item);
	}

	public static boolean tryCraftRedstoneComponent(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		return MinionSpecialtyCraftHelper.tryCraftRedstoneComponent(minion, world, targetItem, session);
	}

	public static boolean isCandleResource(Item item) {
		return MinionSpecialtyCraftHelper.isCandleResource(item);
	}

	public static boolean tryCraftCandleResource(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		return MinionSpecialtyCraftHelper.tryCraftCandleResource(minion, world, targetItem, session);
	}

	public static boolean isDecorResource(Item item) {
		return MinionSpecialtyCraftHelper.isDecorResource(item);
	}

	public static boolean tryCraftDecorResource(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		return MinionSpecialtyCraftHelper.tryCraftDecorResource(minion, world, targetItem, session);
	}

	public static void maintainInventoryHygiene(MinionEntity minion, ServerWorld world, ConstructionSession session) {
		MinionInventoryStorageHelper.maintainInventoryHygiene(minion, world, session);
	}

	public static Item resolvePaletteFallback(Item missingItem) {
		return MinionSpecialtyCraftHelper.resolvePaletteFallback(missingItem);
	}
}
