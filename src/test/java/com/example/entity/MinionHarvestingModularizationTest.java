package com.example.entity;

import com.example.construction.ConstructionSession;
import com.example.entity.ai.logistics.MinionHarvestingHelper;
import com.example.entity.custom.MinionEntity;
import java.io.IOException;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.server.world.ServerWorld;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Verifies the modularization of {@link MinionHarvestingHelper} into cohesive
 * subsystem helpers while preserving its public facade contract and null-safe behavior.
 */
public class MinionHarvestingModularizationTest {

	private static final Path LOGISTICS_DIR = Path.of("src/main/java/com/example/entity/ai/logistics");

	@Test
	@DisplayName("Architecture: MinionHarvestingHelper is a lean facade (< 650 lines) backed by 8 bounded subsystem helpers")
	void testModularFileSizesAndStructure() throws IOException {
		Path facadePath = LOGISTICS_DIR.resolve("MinionHarvestingHelper.java");
		Assertions.assertTrue(Files.exists(facadePath), "MinionHarvestingHelper.java facade must exist");
		long facadeLines = Files.readAllLines(facadePath).size();
		Assertions.assertTrue(facadeLines < 650,
			"MinionHarvestingHelper.java facade must remain concise (< 650 lines), found: " + facadeLines);

		List<String> extractedModules = List.of(
			"MinionInventoryStorageHelper.java",
			"MinionToolCraftingHelper.java",
			"MinionWorldGatheringHelper.java",
			"MinionBlockTransformHelper.java",
			"MinionMasonryCraftHelper.java",
			"MinionWoodMetalCraftHelper.java",
			"MinionSpecialtyCraftHelper.java",
			"MinionMobProcurementHelper.java"
		);

		for (String moduleFile : extractedModules) {
			Path modulePath = LOGISTICS_DIR.resolve(moduleFile);
			Assertions.assertTrue(Files.exists(modulePath), moduleFile + " must exist");
			long lineCount = Files.readAllLines(modulePath).size();
			Assertions.assertTrue(lineCount > 0 && lineCount < 1100,
				moduleFile + " must stay well-bounded (< 1100 lines), found: " + lineCount);
		}
	}

	@Test
	@DisplayName("Facade contract: public constants, reflective API surface, and null-safe delegation remain intact")
	void testFacadeConstantsAndNullSafeDelegation() throws NoSuchMethodException {
		Assertions.assertEquals(128, MinionHarvestingHelper.VILLAGE_CONTAINER_SEARCH_RADIUS);
		Assertions.assertEquals(64, MinionHarvestingHelper.VILLAGE_CONTAINER_VERTICAL_RADIUS);
		Assertions.assertTrue(MinionHarvestingHelper.STRICT_RESOURCE_ORIGIN_CHEST_OR_INVENTORY_ONLY);
		Assertions.assertEquals(3, MinionHarvestingHelper.DEFAULT_SAPLING_SPACING);
		Assertions.assertEquals(4, MinionHarvestingHelper.ORCHARD_SAPLING_SPACING);

		Assertions.assertFalse(MinionHarvestingHelper.isHarvestable(null));
		Assertions.assertFalse(MinionHarvestingHelper.isNaturallyOccurringWorldResource(null));
		Assertions.assertFalse(MinionHarvestingHelper.isTransformableResource(null));
		Assertions.assertFalse(MinionHarvestingHelper.isMobProcurementResource(null));
		Assertions.assertFalse(MinionHarvestingHelper.isDiscardableCreativeItem(null));
		Assertions.assertFalse(MinionHarvestingHelper.isMinedMaterial(null));
		Assertions.assertFalse(MinionHarvestingHelper.isSafeHuntTarget(null, null));
		Assertions.assertFalse(MinionHarvestingHelper.isInventoryFull(null));

		Assertions.assertTrue(MinionHarvestingHelper.getCraftingIngredients(null).isEmpty());
		Assertions.assertTrue(MinionHarvestingHelper.getCraftingIngredients(null, null).isEmpty());
		Assertions.assertFalse(MinionHarvestingHelper.tryAutonomousHarvest(null, null, null, null));
		Assertions.assertFalse(MinionHarvestingHelper.tryCraftBlockFromInventory(null, null, null, null));

		// Reflective API contract checks for facade methods referencing Item/World registries
		assertPublicStaticMethod("resolvePaletteFallback", Item.class);
		assertPublicStaticMethod("tryCraftBlockFromInventory", MinionEntity.class, ServerWorld.class, Item.class, ConstructionSession.class);
		assertPublicStaticMethod("getCraftingIngredients", ServerWorld.class, Item.class);
		assertPublicStaticMethod("offloadMinedItemsToStorages", MinionEntity.class, ServerWorld.class, ConstructionSession.class);
		assertPublicStaticMethod("maintainInventoryHygiene", MinionEntity.class, ServerWorld.class, ConstructionSession.class);
		assertPublicStaticMethod("gatherWaterBucket", MinionEntity.class, ServerWorld.class, ConstructionSession.class);
		assertPublicStaticMethod("ensureTool", MinionEntity.class, ServerWorld.class, Class.class);
		assertPublicStaticMethod("commissionWarriorHunt", MinionEntity.class, MinionEntity.class, net.minecraft.entity.LivingEntity.class, Item.class, ServerWorld.class);
		assertPublicStaticMethod("isInventoryFull", SimpleInventory.class);
	}

	private static void assertPublicStaticMethod(String name, Class<?>... parameterTypes) throws NoSuchMethodException {
		var method = MinionHarvestingHelper.class.getMethod(name, parameterTypes);
		Assertions.assertTrue(Modifier.isPublic(method.getModifiers()) && Modifier.isStatic(method.getModifiers()),
			"MinionHarvestingHelper." + name + " must remain public static");
	}
}
