package com.example.entity.ai.logistics;

import com.example.network.ResourceEstimateEntry;
import com.example.network.SyncConstructionSessionDetailPayload;
import com.example.network.SyncConstructionSessionDetailPayload.MissingDetailEntry;
import io.netty.buffer.Unpooled;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.util.Identifier;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Tests for unified vanilla craftability solving, renewable raw reservation exemptions,
 * log-as-plank equivalence, fuel accounting, and craftability payload/modal contracts.
 */
public class VanillaCraftabilitySolverTest {

	@Test
	@DisplayName("Renewable raw exemptions, plank yields, and dedicated fuel contracts")
	void testRenewableExemptionsPlankYieldAndFuelContracts() throws Exception {
		String solver = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/VanillaCraftabilitySolver.java"));
		// Renewable raw blocks exempt from exact-stock reservation deadlocks
		for (String token : List.of(
			"Items.COBBLESTONE", "Items.STONE", "Items.SAND", "Items.RED_SAND",
			"Items.DIRT", "Items.GRAVEL", "ItemTags.PLANKS", "ItemTags.LOGS",
			"Items.BAMBOO_BLOCK", "Items.CRIMSON_STEM", "Items.WARPED_STEM"
		)) {
			Assertions.assertTrue(solver.contains(token), "Solver must handle " + token);
		}
		// Finite items must NOT be listed in isRenewableRawExemptFromReservation
		String exemptFn = solver.substring(solver.indexOf("isRenewableRawExemptFromReservation"), solver.indexOf("isVanillaItem"));
		for (String finite : List.of("Items.REDSTONE", "Items.IRON_INGOT", "Items.QUARTZ", "Items.BOW", "Items.SLIME_BALL", "Items.GLASS")) {
			Assertions.assertFalse(exemptFn.contains(finite), finite + " must stay protected by blueprint reservations");
		}
		// Dedicated fuels only (no double-counting Planks/Logs as furnace fuel)
		String fuelFn = solver.substring(solver.indexOf("computeAvailableFuelTicks"), solver.indexOf("isDedicatedFuel"));
		Assertions.assertTrue(solver.contains("Items.COAL") && solver.contains("Items.CHARCOAL") && solver.contains("Items.LAVA_BUCKET"));
		Assertions.assertFalse(fuelFn.contains("ItemTags.PLANKS"), "Planks must not be double-counted as furnace fuel");
		Assertions.assertFalse(fuelFn.contains("ItemTags.LOGS"), "Logs must not be double-counted as furnace fuel");
		// No double-subtraction of reserved fuels in solveAll / solveSingleItem, and smelting pulls dedicated fuel when needed
		Assertions.assertTrue(solver.contains("computeAvailableFuelTicks(pool, carriedFuelTicks, null)"), "solveAll must not double-subtract reserved fuel");
		Assertions.assertTrue(solver.contains("computeAvailableFuelTicks(working, carriedFuelTicks, null)"), "solveSingleItem must not double-subtract reserved fuel");
		Assertions.assertTrue(solver.contains("findFirstDedicatedFuel"), "solveSingleItem must add dedicated fuel to pullableIngredients when smelting exceeds carried ticks");
		// Null-safe runtime behavior (headless safe)
		Assertions.assertFalse(VanillaCraftabilitySolver.isRenewableRawExemptFromReservation(null));
		Assertions.assertEquals(0, VanillaCraftabilitySolver.plankYield(null));
		Assertions.assertEquals(0, VanillaCraftabilitySolver.countPlanksEquivalent(null, Map.of()));
		Assertions.assertEquals(200L, VanillaCraftabilitySolver.computeAvailableFuelTicks(Map.of(), 200L, Map.of()));
	}

	@Test
	@DisplayName("ResourceEstimateEntry and SyncConstructionSessionDetailPayload round-trip craftableCount and missingHint")
	void testCraftabilityPayloadRoundTrip() {
		ResourceEstimateEntry entry = new ResourceEstimateEntry("minecraft:piston", 6, 0, 0, 0, false, 6, "");
		Assertions.assertEquals(0, entry.totalAvailable());
		Assertions.assertEquals(6, entry.totalWithCraftable());
		Assertions.assertTrue(entry.isSatisfied());

		RegistryByteBuf buf1 = new RegistryByteBuf(Unpooled.buffer(), DynamicRegistryManager.EMPTY);
		ResourceEstimateEntry.PACKET_CODEC.encode(buf1, entry);
		Assertions.assertEquals(entry, ResourceEstimateEntry.PACKET_CODEC.decode(buf1));

		SyncConstructionSessionDetailPayload detail = new SyncConstructionSessionDetailPayload(
			UUID.randomUUID(),
			"Farm",
			108,
			217,
			false,
			0,
			List.of(
				new MissingDetailEntry(Identifier.ofVanilla("piston"), 6, 0, 4, "Iron Ingot"),
				new MissingDetailEntry(Identifier.ofVanilla("cobblestone"), 10, 10)
			)
		);
		RegistryByteBuf buf2 = new RegistryByteBuf(Unpooled.buffer(), DynamicRegistryManager.EMPTY);
		SyncConstructionSessionDetailPayload.PACKET_CODEC.encode(buf2, detail);
		Assertions.assertEquals(detail, SyncConstructionSessionDetailPayload.PACKET_CODEC.decode(buf2));
	}

	@Test
	@DisplayName("Unified craftability wired into BOM, Unfinished modal, scavenging, and peer sharing")
	void testIntegrationContracts() throws Exception {
		String modNet = Files.readString(Path.of("src/main/java/com/example/network/ModNetworking.java"));
		Assertions.assertTrue(modNet.contains("VanillaCraftabilitySolver.solveAll"));
		String scepter = Files.readString(Path.of("src/main/java/com/example/item/custom/ScepterWorldInteractionHelper.java"));
		Assertions.assertTrue(scepter.contains("VanillaCraftabilitySolver.solveAll"));
		String cm = Files.readString(Path.of("src/main/java/com/example/construction/ConstructionManager.java"));
		Assertions.assertTrue(cm.contains("VanillaCraftabilitySolver.solveAll"));
		String buildGoal = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/MinionBuildGoal.java"));
		Assertions.assertTrue(buildGoal.contains("VanillaCraftabilitySolver.solveSingleItem"));
		Assertions.assertTrue(buildGoal.contains("checkAndDepositExcessMaterials"));
		String specialty = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionSpecialtyCraftHelper.java"));
		Assertions.assertTrue(specialty.contains("countPlanksEquivalent"));
		Assertions.assertTrue(specialty.contains("isRenewableRawExemptFromReservation"));
		String transform = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionBlockTransformHelper.java"));
		Assertions.assertTrue(transform.contains("isRenewableRawExemptFromReservation"));
		String logistics = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionLogisticsHelper.java"));
		Assertions.assertTrue(logistics.contains("isRenewableRawExemptFromReservation"));
		String bomModal = Files.readString(Path.of("src/client/java/com/example/client/gui/BlueprintResourceEstimatorModalScreen.java"));
		Assertions.assertTrue(bomModal.contains("craftableCount()"));
		Assertions.assertTrue(bomModal.contains("missingHint()"));
		String unfinishedModal = Files.readString(Path.of("src/client/java/com/example/client/gui/UnfinishedBlueprintModalScreen.java"));
		Assertions.assertTrue(unfinishedModal.contains("craftableCount()"));
		Assertions.assertTrue(unfinishedModal.contains("missingHint()"));
	}
}
