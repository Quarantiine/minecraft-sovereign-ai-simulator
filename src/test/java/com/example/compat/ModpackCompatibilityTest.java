package com.example.compat;

import com.example.blueprint.CustomBlueprintPersistentState;
import com.example.blueprint.StructureBlueprint;
import com.example.entity.ai.logistics.ModRecipeCraftHelper;
import com.example.entity.ai.logistics.ModStorageCompat;
import com.example.entity.custom.ModEquipmentCompat;
import com.example.item.custom.CommandScepterItem;
import com.example.screen.MinionScreenHandler;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryEntryLookup;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.entry.RegistryEntryList;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.util.Identifier;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Automated tests verifying the Modpack Compatibility Pack:
 * 1. Mod-safe registry-ID blueprint NBT serialization, legacy migration, and removed-mod resilience.
 * 2. Fabric Transfer API (ItemStorage.SIDED) counting, insertion, extraction, and space detection.
 * 3. RecipeManager dynamic auto-crafting (Crafting, Stonecutting, Smelting, 2-step chaining, cycle & gear safety).
 * 4. Tag- and component-based modded gear, weapon, shield, and tool classification.
 */
public class ModpackCompatibilityTest {

	/** Empty registry lookup simulating a world where a modded block has been uninstalled. */
	private static final RegistryEntryLookup<Block> EMPTY_BLOCK_LOOKUP = new RegistryEntryLookup<>() {
		@Override
		public java.util.Optional<RegistryEntry.Reference<Block>> getOptional(RegistryKey<Block> key) {
			return java.util.Optional.empty();
		}

		@Override
		public java.util.Optional<RegistryEntryList.Named<Block>> getOptional(TagKey<Block> tag) {
			return java.util.Optional.empty();
		}
	};

	// =========================================================================
	// Pillar 1: Mod-Safe Blueprint Persistence
	// =========================================================================

	@Test
	@DisplayName("Pillar 1: CustomBlueprintPersistentState uses NbtHelper registry-ID serialization with legacy fallback")
	void testModSafeBlueprintSourceAndMigrationContracts() throws IOException {
		String src = Files.readString(Path.of("src/main/java/com/example/blueprint/CustomBlueprintPersistentState.java"));

		Assertions.assertTrue(src.contains("NbtHelper.fromBlockState"),
			"writeNbt must serialize BlockStates via NbtHelper.fromBlockState for mod-safe registry names + properties");
		Assertions.assertTrue(src.contains("NbtHelper.toBlockState"),
			"fromNbt must deserialize BlockStates via NbtHelper.toBlockState");
		Assertions.assertTrue(src.contains("bNbt.put(\"blockState\", serializeBlockState(block.state()))"),
			"writeNbt must write the 'blockState' compound tag");
		Assertions.assertFalse(src.contains("bNbt.putInt(\"state\", Block.getRawIdFromState"),
			"writeNbt must no longer serialize fragile raw numeric blockstate IDs");
		Assertions.assertTrue(src.contains("blockTag.contains(\"state\", NbtElement.INT_TYPE)"),
			"deserializeBlockState must keep legacy numeric 'state' fallback for pre-update world saves");
	}

	@Test
	@DisplayName("Pillar 1: Removed modded blocks in saved blueprints are gracefully skipped without crashing")
	void testMissingModBlockResilience() {
		// Direct deserializeBlockState with uninstalled mod block ID returns null safely
		NbtCompound missingModTag = new NbtCompound();
		NbtCompound missingBlockState = new NbtCompound();
		missingBlockState.putString("Name", "uninstalled_mod:arcane_brass_casing");
		NbtCompound props = new NbtCompound();
		props.putString("facing", "north");
		missingBlockState.put("Properties", props);
		missingModTag.put("blockState", missingBlockState);

		BlockState resolved = CustomBlueprintPersistentState.deserializeBlockState(missingModTag, EMPTY_BLOCK_LOOKUP);
		Assertions.assertNull(resolved, "Uninstalled mod block must resolve to null (skipped) instead of crashing or scrambling");

		// Null and empty tags are safely ignored
		Assertions.assertNull(CustomBlueprintPersistentState.deserializeBlockState(null, EMPTY_BLOCK_LOOKUP));
		Assertions.assertNull(CustomBlueprintPersistentState.deserializeBlockState(new NbtCompound(), EMPTY_BLOCK_LOOKUP));

		// Full CustomBlueprintPersistentState.fromNbt with removed mod block + legacy air entry loads metadata cleanly
		NbtCompound root = new NbtCompound();
		NbtList bpList = new NbtList();
		NbtCompound bpNbt = new NbtCompound();
		bpNbt.putString("id", "modpack_tower");
		bpNbt.putString("name", "Modpack Tower");
		bpNbt.putString("description", "Built with modded blocks");

		NbtList blocks = new NbtList();
		NbtCompound b1 = new NbtCompound();
		b1.putInt("x", 0);
		b1.putInt("y", 0);
		b1.putInt("z", 0);
		b1.put("blockState", missingBlockState);
		blocks.add(b1);

		NbtCompound b2 = new NbtCompound();
		b2.putInt("x", 1);
		b2.putInt("y", 0);
		b2.putInt("z", 0);
		b2.putInt("state", 0); // legacy air
		blocks.add(b2);

		bpNbt.put("blocks", blocks);
		bpList.add(bpNbt);
		root.put("CustomBlueprints", bpList);

		CustomBlueprintPersistentState loaded = CustomBlueprintPersistentState.fromNbt(root, null);
		StructureBlueprint bp = loaded.getBlueprint("modpack_tower");
		Assertions.assertNotNull(bp, "Blueprint metadata must load even when modded blocks were uninstalled");
		Assertions.assertEquals("Modpack Tower", bp.getName());
		Assertions.assertEquals(0, bp.getBlockCount(), "Uninstalled modded block and legacy air must both be cleanly skipped");
	}

	// =========================================================================
	// Pillar 2: Fabric Transfer API Modded Storage Support
	// =========================================================================

	@Test
	@DisplayName("Pillar 2: ModStorageCompat handles null/empty storages and capacity checks safely")
	void testModStorageCompatSafetyAndCapacity() {
		// Null safety
		Assertions.assertNull(ModStorageCompat.findItemStorage(null, null));
		Assertions.assertFalse(ModStorageCompat.isModdedStorage(null, null, null));
		Assertions.assertFalse(ModStorageCompat.isAnyStorage(null, null, null));
		Assertions.assertFalse(ModStorageCompat.hasSpaceInStorage((Storage<ItemVariant>) null));
		Assertions.assertFalse(ModStorageCompat.depositStackIntoStorage((Storage<ItemVariant>) null, null));
		Assertions.assertFalse(ModStorageCompat.containsAnyItemInStorage((Storage<ItemVariant>) null));
		Map<Item, Integer> counts = new HashMap<>();
		Assertions.assertDoesNotThrow(() -> ModStorageCompat.countItemsInStorage((Storage<ItemVariant>) null, counts));
		Assertions.assertTrue(counts.isEmpty());

		// Storage with insertable empty view reports space available
		Storage<ItemVariant> emptySlotStorage = new StubStorage(true, true, List.of(new StubView(true, 0L, 64L)));
		Assertions.assertTrue(ModStorageCompat.hasSpaceInStorage(emptySlotStorage),
			"Storage with a blank slot must report available space");

		// Storage with partial slot reports space available
		Storage<ItemVariant> partialStorage = new StubStorage(true, true, List.of(new StubView(false, 32L, 64L)));
		Assertions.assertTrue(ModStorageCompat.hasSpaceInStorage(partialStorage),
			"Storage with amount < capacity must report available space");

		// Storage with full slot reports no space
		Storage<ItemVariant> fullStorage = new StubStorage(true, true, List.of(new StubView(false, 64L, 64L)));
		Assertions.assertFalse(ModStorageCompat.hasSpaceInStorage(fullStorage),
			"Full storage (amount == capacity) must report no space");

		// Extract-only storage (supportsInsertion == false) reports no space even with blank views
		Storage<ItemVariant> extractOnlyStorage = new StubStorage(false, true, List.of(new StubView(true, 0L, 64L)));
		Assertions.assertFalse(ModStorageCompat.hasSpaceInStorage(extractOnlyStorage),
			"Extract-only storage must report no insertion space");
	}

	@Test
	@DisplayName("Pillar 2: Source contracts verify Fabric Transfer API wiring across logistics and build goals")
	void testModStorageWiringContracts() throws IOException {
		String compatSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/ModStorageCompat.java"));
		String storageHelperSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionInventoryStorageHelper.java"));
		String gatherHelperSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionWorldGatheringHelper.java"));
		String goalSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/MinionBuildGoal.java"));

		Assertions.assertTrue(compatSrc.contains("ItemStorage.SIDED.find"),
			"ModStorageCompat must query Fabric Transfer API ItemStorage.SIDED");
		Assertions.assertTrue(compatSrc.contains("Transaction.openOuter()"),
			"ModStorageCompat must perform insertions/extractions inside Fabric Transfer Transactions");
		Assertions.assertTrue(compatSrc.contains("tx.commit()"),
			"ModStorageCompat must commit successful transfer transactions");

		Assertions.assertTrue(storageHelperSrc.contains("ModStorageCompat.countItemsInStorage"),
			"countItemsInNearbyContainers must count items in modded Fabric Transfer API storages");
		Assertions.assertTrue(storageHelperSrc.contains("ModStorageCompat.isModdedStorage"),
			"findNearbyStorageBlocks must discover modded Fabric Transfer API storages");
		Assertions.assertTrue(storageHelperSrc.contains("ModStorageCompat.depositStackIntoStorage"),
			"MinionInventoryStorageHelper must deposit items into modded storages");
		Assertions.assertTrue(storageHelperSrc.contains("ModStorageCompat.hasSpaceInStorage"),
			"findNearbyChestWithSpace must inspect capacity on modded storages");
		Assertions.assertTrue(storageHelperSrc.contains("ModStorageCompat.extractItemFromStorage")
				&& gatherHelperSrc.contains("ModStorageCompat.extractItemFromStorage"),
			"MinionInventoryStorageHelper and MinionWorldGatheringHelper must withdraw chests/buckets from modded storages");
		Assertions.assertTrue(goalSrc.contains("ModStorageCompat.extractItemFromStorage"),
			"MinionBuildGoal must extract required blocks, buckets, and ingredients from modded storages");
	}

	// =========================================================================
	// Pillar 3: RecipeManager Modded Auto-Crafting
	// =========================================================================

	@Test
	@DisplayName("Pillar 3: ModRecipeCraftHelper constants, null-safety, and RecipeManager integration contracts")
	void testRecipeManagerHelperAndContracts() throws IOException {
		Assertions.assertEquals(5, ModRecipeCraftHelper.MAX_CRAFT_DEPTH,
			"Recipe chaining depth must be bounded to 5 steps");
		Assertions.assertEquals(32, ModRecipeCraftHelper.MAX_SCAVENGE_INGREDIENTS,
			"Scavenge ingredient cap must be bounded to 32");

		// Null / empty safety
		Assertions.assertFalse(ModRecipeCraftHelper.tryCraftViaRecipeManager(null, null, null, null));
		Assertions.assertFalse(ModRecipeCraftHelper.tryCraftFromRecipes(null, List.of(), List.of(), List.of(), null, null));
		Assertions.assertTrue(ModRecipeCraftHelper.getRecipeManagerIngredients(null, null).isEmpty());
		Assertions.assertTrue(ModRecipeCraftHelper.collectCandidateIngredients(List.of(), List.of(), List.of(), null, null).isEmpty());
		Assertions.assertFalse(ModRecipeCraftHelper.isSafeCraftingIngredient(null));

		// Source contracts verifying RecipeType.CRAFTING, STONECUTTING, SMELTING, cycle guard, gear safety, and namespace preservation
		String recipeSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/ModRecipeCraftHelper.java"));
		String helperSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionHarvestingHelper.java"));
		String transformSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionBlockTransformHelper.java"));
		String specialtySrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionSpecialtyCraftHelper.java"));
		String woodMetalSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionWoodMetalCraftHelper.java"));
		String logisticsSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionLogisticsHelper.java"));
		String goalSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/MinionBuildGoal.java"));

		Assertions.assertTrue(recipeSrc.contains("RecipeType.CRAFTING"), "Must support RecipeType.CRAFTING");
		Assertions.assertTrue(recipeSrc.contains("RecipeType.STONECUTTING"), "Must support RecipeType.STONECUTTING");
		Assertions.assertTrue(recipeSrc.contains("RecipeType.SMELTING"), "Must support RecipeType.SMELTING");
		Assertions.assertTrue(recipeSrc.contains("visited.add(targetItem)"), "Must guard against infinite recipe cycles");
		Assertions.assertTrue(recipeSrc.contains("stack.isDamaged() || stack.hasEnchantments()"),
			"Must protect damaged and enchanted gear from being consumed as crafting ingredients");
		Assertions.assertTrue(recipeSrc.contains("getRecipeRemainder()"),
			"Must preserve crafting remainders such as empty buckets");

		Assertions.assertTrue(transformSrc.contains("ModRecipeCraftHelper.tryCraftViaRecipeManager"),
			"MinionBlockTransformHelper.tryCraftBlockFromInventory must invoke RecipeManager fallback");
		Assertions.assertTrue(helperSrc.contains("public static List<Item> getCraftingIngredients(ServerWorld world, Item targetItem)"),
			"MinionHarvestingHelper must expose world-aware getCraftingIngredients");
		Assertions.assertTrue(logisticsSrc.contains("MinionHarvestingHelper.getCraftingIngredients(world, requiredItem)"),
			"MinionLogisticsHelper must use world-aware ingredient lookup for modded peer logistics");
		Assertions.assertTrue(goalSrc.contains("MinionHarvestingHelper.getCraftingIngredients(world, requiredItem)"),
			"MinionBuildGoal must use world-aware ingredient lookup for modded container scavenging");

		// Hardcoded vanilla namespace regressions eliminated
		Assertions.assertFalse(helperSrc.contains("Identifier.of(\"minecraft\", powderPath)")
				|| specialtySrc.contains("Identifier.of(\"minecraft\", powderPath)"),
			"Concrete powder resolution must preserve target mod namespace");
		Assertions.assertFalse(helperSrc.contains("Identifier.of(\"minecraft\", unwaxedPath)")
				|| woodMetalSrc.contains("Identifier.of(\"minecraft\", unwaxedPath)"),
			"Waxed block resolution must preserve target mod namespace");
	}

	// =========================================================================
	// Pillar 4: Modded Gear, Weapons & Tools Detection
	// =========================================================================

	@Test
	@DisplayName("Pillar 4: ModEquipmentCompat defines conventional c: tags, null-safety, and component-based detection contracts")
	void testModEquipmentCompatTagsAndContracts() throws IOException {
		// Verify Fabric conventional tag IDs
		Assertions.assertEquals(Identifier.of("c", "tools/melee_weapon"), ModEquipmentCompat.C_MELEE_WEAPON.id());
		Assertions.assertEquals(Identifier.of("c", "tools/ranged_weapon"), ModEquipmentCompat.C_RANGED_WEAPON.id());
		Assertions.assertEquals(Identifier.of("c", "tools/shield"), ModEquipmentCompat.C_SHIELD.id());
		Assertions.assertEquals(Identifier.of("c", "tools/mining_tool"), ModEquipmentCompat.C_MINING_TOOL.id());
		Assertions.assertEquals(Identifier.of("c", "tools/pickaxe"), ModEquipmentCompat.C_PICKAXE.id());
		Assertions.assertEquals(Identifier.of("c", "tools/axe"), ModEquipmentCompat.C_AXE.id());
		Assertions.assertEquals(Identifier.of("c", "tools/shovel"), ModEquipmentCompat.C_SHOVEL.id());
		Assertions.assertEquals(Identifier.of("c", "tools/hoe"), ModEquipmentCompat.C_HOE.id());
		Assertions.assertEquals(Identifier.of("c", "tools/shears"), ModEquipmentCompat.C_SHEARS.id());

		// Null safety across all classifier methods
		Assertions.assertFalse(ModEquipmentCompat.isMiningTool(null));
		Assertions.assertFalse(ModEquipmentCompat.isModdedMeleeWeapon(null));
		Assertions.assertFalse(ModEquipmentCompat.hasPositiveAttackDamageModifier(null));
		Assertions.assertFalse(ModEquipmentCompat.isModdedRangedWeapon(null));
		Assertions.assertFalse(ModEquipmentCompat.isModdedShield(null));
		Assertions.assertFalse(ModEquipmentCompat.isWearableEquipment(null));
		Assertions.assertFalse(ModEquipmentCompat.isProtectedGear(null));
		Assertions.assertFalse(ModEquipmentCompat.matchesToolClass(null, null));

		// Null safety on wired MinionScreenHandler helpers
		Assertions.assertFalse(MinionScreenHandler.isWeaponOrTool(null));
		Assertions.assertFalse(MinionScreenHandler.isShieldOrTotem(null));

		// Verify component, tag, and wiring contracts across codebase
		String compatSrc = Files.readString(Path.of("src/main/java/com/example/entity/custom/ModEquipmentCompat.java"));
		String minionSrc = Files.readString(Path.of("src/main/java/com/example/entity/custom/MinionEntity.java"));
		String screenSrc = Files.readString(Path.of("src/main/java/com/example/screen/MinionScreenHandler.java"));
		String storageHelperSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionInventoryStorageHelper.java"));
		String toolHelperSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionToolCraftingHelper.java"));

		Assertions.assertTrue(compatSrc.contains("DataComponentTypes.TOOL"),
			"ModEquipmentCompat must detect 1.21 ToolComponent modded tools (drills, paxels, hammers)");
		Assertions.assertTrue(compatSrc.contains("DataComponentTypes.ATTRIBUTE_MODIFIERS"),
			"ModEquipmentCompat must detect 1.21 attack-damage attribute modifiers on modded melee weapons");
		Assertions.assertTrue(compatSrc.contains("EntityAttributes.GENERIC_ATTACK_DAMAGE"),
			"ModEquipmentCompat must inspect GENERIC_ATTACK_DAMAGE attribute modifiers");
		Assertions.assertTrue(compatSrc.contains("UseAction.BLOCK"),
			"ModEquipmentCompat must detect modded shields using UseAction.BLOCK");
		Assertions.assertTrue(compatSrc.contains("Equipment.fromStack(stack)"),
			"ModEquipmentCompat must detect modded wearable Equipment");
		Assertions.assertTrue(compatSrc.contains("if (item instanceof SwordItem || isInTag(stack, ItemTags.SWORDS)"),
			"ModEquipmentCompat must not misclassify swords as mining tools despite cobweb ToolComponent");

		Assertions.assertTrue(minionSrc.contains("ModEquipmentCompat.isModdedMeleeWeapon"),
			"MinionEntity.isMeleeWeapon must delegate to ModEquipmentCompat");
		Assertions.assertTrue(minionSrc.contains("ModEquipmentCompat.isModdedRangedWeapon"),
			"MinionEntity.isRangedWeapon must delegate to ModEquipmentCompat");
		Assertions.assertTrue(minionSrc.contains("ModEquipmentCompat.isModdedShield"),
			"MinionEntity.isShield must delegate to ModEquipmentCompat");
		Assertions.assertTrue(minionSrc.contains("if (isShield(off)") && minionSrc.contains("if (isShield(main)"),
			"MinionEntity.findUsableShieldHand must use isShield() so modded shields actively raise and block");
		Assertions.assertTrue(minionSrc.contains("ModEquipmentCompat.isMiningTool"),
			"MinionEntity.canRoleAutoEquipMainhand must recognize modded mining tools");

		Assertions.assertTrue(screenSrc.contains("ModEquipmentCompat.isMiningTool"),
			"MinionScreenHandler.isWeaponOrTool must accept modded mining tools");
		Assertions.assertTrue(screenSrc.contains("ModEquipmentCompat.isModdedMeleeWeapon"),
			"MinionScreenHandler.isWeaponOrTool must accept modded melee weapons");
		Assertions.assertTrue(screenSrc.contains("ModEquipmentCompat.isModdedShield"),
			"MinionScreenHandler.isShieldOrTotem must accept modded shields");

		Assertions.assertTrue(storageHelperSrc.contains("ModEquipmentCompat.isProtectedGear"),
			"MinionInventoryStorageHelper must protect modded gear from creative discard, excess offload, and mining offload");
		Assertions.assertTrue(toolHelperSrc.contains("ModEquipmentCompat.matchesToolClass"),
			"MinionToolCraftingHelper must recognize modded tools in ensureTool, findToolSlot, and tool durability checks");
	}

	// =========================================================================
	// Edge-Case Hardening Tests (All 6 Modpack Edge Cases)
	// =========================================================================

	@Test
	@DisplayName("Edge Case 1: ModRecipeCraftHelper uses O(1) RecipeIndex cache invalidated on datapack /reload and server stop")
	void testRecipeManagerCacheAndReloadInvalidation() throws IOException {
		ModRecipeCraftHelper.clearCache();
		Assertions.assertEquals(0, ModRecipeCraftHelper.getCacheSize());

		String recipeSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/ModRecipeCraftHelper.java"));
		String modSrc = Files.readString(Path.of("src/main/java/com/example/ExampleMod.java"));

		Assertions.assertTrue(recipeSrc.contains("WeakHashMap<>()"),
			"ModRecipeCraftHelper must cache RecipeIndex per RecipeManager in a WeakHashMap");
		Assertions.assertTrue(recipeSrc.contains("public static final class RecipeIndex"),
			"ModRecipeCraftHelper must build an O(1) output-indexed RecipeIndex");
		Assertions.assertTrue(recipeSrc.contains("public static void clearCache()"),
			"ModRecipeCraftHelper must expose clearCache() for datapack reloads");
		Assertions.assertTrue(modSrc.contains("END_DATA_PACK_RELOAD"),
			"ExampleMod must register ServerLifecycleEvents.END_DATA_PACK_RELOAD");
		Assertions.assertTrue(modSrc.contains("ModRecipeCraftHelper.clearCache()"),
			"ExampleMod must invalidate ModRecipeCraftHelper cache on /reload and SERVER_STOPPING");
	}

	@Test
	@DisplayName("Edge Cases 2 & 3: Locked drawer simulation (canAcceptStack) and unstackable extraction clamping")
	void testLockedDrawerSimulationAndExtractionClamping() throws IOException {
		// Edge Case 3: Extraction amount clamping against item max stack size
		Assertions.assertEquals(1, ModStorageCompat.clampExtractionAmount(16, 1),
			"Unstackable items (maxCount=1) must clamp extraction to 1");
		Assertions.assertEquals(16, ModStorageCompat.clampExtractionAmount(64, 16),
			"16-stack items (e.g. Ender Pearls) must clamp extraction to 16");
		Assertions.assertEquals(10, ModStorageCompat.clampExtractionAmount(10, 64),
			"Normal requests under maxCount must remain unchanged");
		Assertions.assertEquals(0, ModStorageCompat.clampExtractionAmount(0, 64),
			"Zero request must clamp to 0");
		Assertions.assertEquals(0, ModStorageCompat.clampExtractionAmount(-5, 64),
			"Negative request must clamp to 0");
		Assertions.assertEquals(1, ModStorageCompat.clampExtractionAmount(5, 0),
			"Defensive maxStack floor of 1 prevents zero-cap issues");

		// Edge Case 2: Null-safety for simulation checks + locked-storage rejection contract
		Assertions.assertFalse(ModStorageCompat.canAcceptStack((Storage<ItemVariant>) null, null));
		Assertions.assertFalse(ModStorageCompat.canAcceptAnyStack(null, null, List.of()));

		String compatSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/ModStorageCompat.java"));
		String storageHelperSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionInventoryStorageHelper.java"));

		Assertions.assertTrue(compatSrc.contains("public static boolean canAcceptStack(Storage<ItemVariant> storage, ItemStack stack)"),
			"ModStorageCompat must expose aborted-transaction canAcceptStack for locked/filtered drawers");
		Assertions.assertTrue(compatSrc.contains("clampExtractionAmount(maxAmount, targetItem.getMaxCount())"),
			"extractItemFromStorage must clamp extraction amount to targetItem.getMaxCount()");
		Assertions.assertTrue(storageHelperSrc.contains("ModStorageCompat.canAcceptAnyStack(world, pos, allowedSamples)"),
			"findNearbyChestWithSpace must simulate filter-allowed stack acceptance on modded storages");
	}

	@Test
	@DisplayName("Edge Case 4: CommandScepterItem blocks recruiting vanilla bosses and modded #c:bosses")
	void testBossRecruitmentProtection() throws IOException {
		Assertions.assertEquals(Identifier.of("c", "bosses"), CommandScepterItem.C_BOSSES.id(),
			"CommandScepterItem must reference Fabric conventional #c:bosses entity tag");
		Assertions.assertFalse(CommandScepterItem.isBossEntity(null));
		Assertions.assertFalse(CommandScepterItem.isRecruitableMob(null));

		String scepterSrc = Files.readString(Path.of("src/main/java/com/example/item/custom/ScepterTargetingAndRaycastHelper.java"));
		Assertions.assertTrue(scepterSrc.contains("EnderDragonEntity"), "Must block EnderDragonEntity recruitment");
		Assertions.assertTrue(scepterSrc.contains("WitherEntity"), "Must block WitherEntity recruitment");
		Assertions.assertTrue(scepterSrc.contains("WardenEntity"), "Must block WardenEntity recruitment");
		Assertions.assertTrue(scepterSrc.contains("ElderGuardianEntity"), "Must block ElderGuardianEntity recruitment");
		Assertions.assertTrue(scepterSrc.contains("type.isIn(C_BOSSES)"), "Must block modded #c:bosses recruitment");
		Assertions.assertTrue(scepterSrc.contains("if (target == null || isBossEntity(target))"),
			"transfigureEntityToMinion must directly guard against boss targets");
	}

	@Test
	@DisplayName("Edge Cases 5 & 6: BlueprintBlock filters modded indestructible blocks, scopes vanilla path filters, and resolves modded fluids")
	void testBlueprintBlockIndestructiblesNamespaceAndModdedFluids() throws IOException {
		String bpBlockSrc = Files.readString(Path.of("src/main/java/com/example/blueprint/BlueprintBlock.java"));

		// Edge Case 5: Negative hardness filter + minecraft-only structure_/light filter
		Assertions.assertTrue(bpBlockSrc.contains("block.getHardness() < 0.0F"),
			"isSurvivalPlaceableBlock must reject modded indestructible blocks with negative hardness");
		Assertions.assertTrue(bpBlockSrc.contains("boolean isVanilla = \"minecraft\".equals(id.getNamespace())"),
			"structure_ and light path filters must be scoped to minecraft namespace to avoid hiding modded blocks");

		// Edge Case 6: Modded fluid bucket resolution (only on liquid blocks, not waterlogged solids)
		Assertions.assertTrue(bpBlockSrc.contains("if (this.state.isLiquid())"),
			"Modded fluid resolution must only trigger on liquid blocks (not waterlogged solid blocks)");
		Assertions.assertTrue(bpBlockSrc.contains("fluidState.getFluid().getBucketItem()"),
			"Modded fluid blocks must resolve required item via Fluid.getBucketItem()");
	}

	@Test
	@DisplayName("Universal workstation crafting (no Campfire), fuel charges, 64-cap transfers, and locked-chest hygiene")
	void testUniversalCraftingFuelChargesAndLockedChestHygiene() throws IOException {
		String recipeSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/ModRecipeCraftHelper.java"));
		String transformSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionBlockTransformHelper.java"));
		String goalSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/MinionBuildGoal.java"));
		String logisticsSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionLogisticsHelper.java"));
		String storageSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionInventoryStorageHelper.java"));
		String entitySrc = Files.readString(Path.of("src/main/java/com/example/entity/custom/MinionEntity.java"));

		// Expanded workstation recipe types (Blasting, Smoking, Smithing) while excluding Campfire cooking
		Assertions.assertTrue(recipeSrc.contains("RecipeType.BLASTING"), "Must support RecipeType.BLASTING");
		Assertions.assertTrue(recipeSrc.contains("RecipeType.SMOKING"), "Must support RecipeType.SMOKING");
		Assertions.assertTrue(recipeSrc.contains("RecipeType.SMITHING"), "Must support RecipeType.SMITHING");
		Assertions.assertFalse(recipeSrc.contains("RecipeType.CAMPFIRE_COOKING"), "Must exclude RecipeType.CAMPFIRE_COOKING");
		Assertions.assertTrue(recipeSrc.contains("SmithingTransformRecipeAccessor"), "Must resolve SmithingTransformRecipe slots");
		Assertions.assertTrue(recipeSrc.contains("canFitOutputsAfterConsumption"),
			"ModRecipeCraftHelper must verify post-consumption backpack room before consuming inputs/fuel");

		// Real fuel registry & per-minion smelt charges persisted via NBT
		Assertions.assertTrue(recipeSrc.contains("AbstractFurnaceBlockEntity.createFuelTimeMap()"),
			"Must query Minecraft's fuel burn-time map");
		Assertions.assertTrue(recipeSrc.contains("consumeFuelForSmelt"),
			"Must conserve smelt charges across operations");
		Assertions.assertTrue(transformSrc.contains("ModRecipeCraftHelper.consumeFuelForSmelt"),
			"MinionBlockTransformHelper must share smelt-charge fuel conservation");
		Assertions.assertTrue(entitySrc.contains("\"FurnaceFuelTicks\""),
			"MinionEntity must persist FurnaceFuelTicks in NBT");

		// 64-cap (stack.getMaxCount()) ingredient transfers in chests and allies
		Assertions.assertTrue(goalSrc.contains("Math.min(stack.getMaxCount(), Math.min(room, stack.getCount()))"),
			"MinionBuildGoal must use stack.getMaxCount() (64) when pulling crafting ingredients from chests");
		Assertions.assertFalse(goalSrc.contains("Math.min(6, stack.getCount())"),
			"MinionBuildGoal must not hard-cap chest ingredient pulls at 6");
		Assertions.assertTrue(logisticsSrc.contains("Math.min(stack.getMaxCount(), Math.min(room, stack.getCount()))"),
			"MinionLogisticsHelper must use stack.getMaxCount() (64) when transferring ingredients between allies");
		Assertions.assertFalse(logisticsSrc.contains("Math.min(stack.getCount(), 4)"),
			"MinionLogisticsHelper must not hard-cap ally ingredient transfers at 4");

		// Crafting ingredient protection in isExcessItem and locked-chest enforcement in maintainInventoryHygiene
		Assertions.assertTrue(storageSrc.contains("collectSessionCraftingInputs"),
			"MinionInventoryStorageHelper must protect active crafting/smelting inputs from mid-build offload");
		Assertions.assertTrue(storageSrc.contains("List<BlockPos> accessibleStorages = findNearbyStorageBlocks(world, minion.getBlockPos(), 32, ownerUuid)"),
			"maintainInventoryHygiene must use findNearbyStorageBlocks to respect locked chests and barriers");
		Assertions.assertFalse(storageSrc.contains("MinionBlockTransformHelper.findNearbyToolBlock(world, minion.getBlockPos(), 32, Blocks.CHEST)"),
			"maintainInventoryHygiene must not bypass ProtectedStorageManager via findNearbyToolBlock");
	}

	// =========================================================================
	// Lightweight Fabric Transfer API test stubs (avoids Blocks/Items <clinit>)
	// =========================================================================

	private record StubView(boolean blank, long amount, long capacity) implements StorageView<ItemVariant> {
		@Override
		public long extract(ItemVariant resource, long maxAmount, TransactionContext transaction) {
			return 0L;
		}

		@Override
		public boolean isResourceBlank() {
			return this.blank;
		}

		@Override
		public ItemVariant getResource() {
			return null;
		}

		@Override
		public long getAmount() {
			return this.amount;
		}

		@Override
		public long getCapacity() {
			return this.capacity;
		}
	}

	private record StubStorage(boolean canInsert, boolean canExtract, List<StorageView<ItemVariant>> views) implements Storage<ItemVariant> {
		@Override
		public boolean supportsInsertion() {
			return this.canInsert;
		}

		@Override
		public boolean supportsExtraction() {
			return this.canExtract;
		}

		@Override
		public long insert(ItemVariant resource, long maxAmount, TransactionContext transaction) {
			return 0L;
		}

		@Override
		public long extract(ItemVariant resource, long maxAmount, TransactionContext transaction) {
			return 0L;
		}

		@Override
		public Iterator<StorageView<ItemVariant>> iterator() {
			return this.views != null ? this.views.iterator() : Collections.emptyIterator();
		}
	}
}
