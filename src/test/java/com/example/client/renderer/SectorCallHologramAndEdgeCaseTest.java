package com.example.client.renderer;

import com.example.item.custom.ScepterChargeAttackHelper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Verifies the 90° forward sector outline renderer, client mob highlight mixins,
 * unified preview/release radius math, and non-combatant targeting safeguards.
 */
public class SectorCallHologramAndEdgeCaseTest {

	@Test
	@DisplayName("Unified sector radius and progress math matches across preview and release")
	void testUnifiedSectorRadiusAndProgress() {
		Assertions.assertEquals(0.0F, ScepterChargeAttackHelper.computeSectorProgress(0.0D), 1e-6F);
		Assertions.assertEquals(0.0F, ScepterChargeAttackHelper.computeSectorProgress(4.0D), 1e-6F);
		Assertions.assertEquals(0.5F, ScepterChargeAttackHelper.computeSectorProgress(22.0D), 1e-6F);
		Assertions.assertEquals(1.0F, ScepterChargeAttackHelper.computeSectorProgress(40.0D), 1e-6F);
		Assertions.assertEquals(1.0F, ScepterChargeAttackHelper.computeSectorProgress(120.0D), 1e-6F);

		Assertions.assertEquals(3.0D, ScepterChargeAttackHelper.computeSectorRadius(4.0D), 1e-6D);
		Assertions.assertEquals(9.5D, ScepterChargeAttackHelper.computeSectorRadius(22.0D), 1e-6D);
		Assertions.assertEquals(16.0D, ScepterChargeAttackHelper.computeSectorRadius(40.0D), 1e-6D);
		Assertions.assertEquals(16.0D, ScepterChargeAttackHelper.computeSectorRadius(80.0D), 1e-6D);
	}

	@Test
	@DisplayName("Coordinate-based 90° sector predicate handles cardinals, flanks, and edge cases")
	void testCoordinateBasedSectorPredicate() {
		// Facing South (+Z) at yaw = 0
		Assertions.assertTrue(ScepterChargeAttackHelper.isWithinSector(10.0D, 10.0D, 0.0F, 10.0D, 18.0D, 16.0D));
		Assertions.assertTrue(ScepterChargeAttackHelper.isWithinSector(10.0D, 10.0D, 0.0F, 14.0D, 14.0D, 16.0D));
		Assertions.assertFalse(ScepterChargeAttackHelper.isWithinSector(10.0D, 10.0D, 0.0F, 18.0D, 10.0D, 16.0D));
		Assertions.assertFalse(ScepterChargeAttackHelper.isWithinSector(10.0D, 10.0D, 0.0F, 10.0D, 2.0D, 16.0D));
		Assertions.assertFalse(ScepterChargeAttackHelper.isWithinSector(10.0D, 10.0D, 0.0F, 10.0D, 27.0D, 16.0D));
		// Coincident origin
		Assertions.assertTrue(ScepterChargeAttackHelper.isWithinSector(10.0D, 10.0D, 0.0F, 10.0D, 10.0D, 3.0D));
	}

	@Test
	@DisplayName("Null-safe sector client helpers and mode checks behave safely")
	void testNullSafetyOnClientAndChargeHelpers() {
		Assertions.assertFalse(ScepterChargeAttackHelper.isSectorChargeMode(null));
		Assertions.assertFalse(ScepterChargeAttackHelper.isWithinSector(null, 0.0D, 0.0D, 16.0D));
		Assertions.assertFalse(ScepterChargeAttackHelper.isMinionEligibleForSectorPreview(null, null, null, false));
		Assertions.assertNull(SectorCallHologramRenderer.resolveActiveSector(null));
		Assertions.assertFalse(SectorCallHologramRenderer.isTargetHighlightedInSector(null, null));
		Assertions.assertFalse(SectorCallHologramRenderer.isEntityHighlightedInSector(null, null));
		Assertions.assertNull(SectorCallHologramRenderer.getSectorOutlineColorOverride(null, null));
	}

	@Test
	@DisplayName("ScepterChargeAttackHelper uses computeSectorRadius consistently for preview and release")
	void testPreviewAndReleaseParityContract() throws IOException {
		String chargeSrc = Files.readString(Path.of("src/main/java/com/example/item/custom/ScepterChargeAttackHelper.java"));
		Assertions.assertTrue(chargeSrc.contains("double radius = computeSectorRadius(useTicks);"));
		Assertions.assertTrue(chargeSrc.contains("double rallyRadius = computeSectorRadius(useTicks);"));
		Assertions.assertTrue(chargeSrc.contains("if (!isSectorChargeMode(stack))"));
		Assertions.assertTrue(chargeSrc.contains("isMinionEligibleForSectorPreview(player, stack, minion, hasTargetsInSector)"));

		String worldSrc = Files.readString(Path.of("src/main/java/com/example/item/custom/ScepterWorldInteractionHelper.java"));
		Assertions.assertTrue(
			worldSrc.contains("return TypedActionResult.success(stack, world.isClient());"),
			"BUILD BLUEPRINT handleUse must return cleanly without starting sector charge"
		);
	}

	@Test
	@DisplayName("Sector targeting protects villagers, iron golems, armor stands, pets, mounts, and teammates")
	void testSectorTargetableEdgeCaseGuardsContract() throws IOException {
		String targetingSrc = Files.readString(Path.of("src/main/java/com/example/item/custom/ScepterTargetingAndRaycastHelper.java"));
		Assertions.assertTrue(targetingSrc.contains("entity instanceof MerchantEntity || entity instanceof IronGolemEntity"));
		Assertions.assertTrue(targetingSrc.contains("entity instanceof ArmorStandEntity || entity.isInvulnerable()"));
		Assertions.assertTrue(targetingSrc.contains("entity.isInvisibleTo(commander)"));
		Assertions.assertTrue(targetingSrc.contains("commander.getVehicle() == entity || entity.hasPassenger(commander)"));
		Assertions.assertTrue(targetingSrc.contains("entity instanceof TameableEntity tameable"));
		Assertions.assertTrue(targetingSrc.contains("entity instanceof AbstractHorseEntity horse"));
		Assertions.assertTrue(targetingSrc.contains("commander.isTeammate(entity)"));
	}

	@Test
	@DisplayName("Client 3D sector renderer and outline mixins are wired properly")
	void testClientRendererAndMixinWiringContract() throws IOException {
		String clientInitSrc = Files.readString(Path.of("src/client/java/com/example/client/ExampleModClient.java"));
		Assertions.assertTrue(clientInitSrc.contains("SectorCallHologramRenderer.register()"));

		String mcMixinSrc = Files.readString(Path.of("src/client/java/com/example/mixin/client/MinecraftClientMixin.java"));
		Assertions.assertTrue(mcMixinSrc.contains("hasOutline(Lnet/minecraft/entity/Entity;)Z"));
		Assertions.assertTrue(mcMixinSrc.contains("SectorCallHologramRenderer.isEntityHighlightedInSector"));

		Path wrMixinPath = Path.of("src/client/java/com/example/mixin/client/WorldRendererMixin.java");
		Assertions.assertTrue(Files.exists(wrMixinPath));
		String wrMixinSrc = Files.readString(wrMixinPath);
		Assertions.assertTrue(wrMixinSrc.contains("Lnet/minecraft/entity/Entity;getTeamColorValue()I"));
		Assertions.assertTrue(wrMixinSrc.contains("SectorCallHologramRenderer.getSectorOutlineColorOverride"));

		String mixinJson = Files.readString(Path.of("src/main/resources/modid.mixins.json"));
		Assertions.assertTrue(mixinJson.contains("\"client.WorldRendererMixin\""));
	}
}
