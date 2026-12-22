package com.example.item;

import com.example.item.custom.ScepterWorldInteractionHelper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Tests for Sovereign Arcane Flight airborne mining-speed synchronization and
 * crouching right-click pass-through on interactive blocks (chests, doors, workstations).
 */
public class ScepterFlightAndSneakInteractTest {

	@Test
	@DisplayName("isAirborneMiningPenaltyWaived waives 5x penalty only during active permitted dry Sovereign flight")
	void testAirborneMiningPenaltyWaivedMatrix() {
		// Active survival dry Sovereign flight
		Assertions.assertTrue(ScepterWorldInteractionHelper.isAirborneMiningPenaltyWaived(false, false, true, true, true));

		// Must stay vanilla in Creative/Spectator, underwater, non-flight modes, disallowed config, or when not flying
		Assertions.assertFalse(ScepterWorldInteractionHelper.isAirborneMiningPenaltyWaived(true, false, true, true, true));
		Assertions.assertFalse(ScepterWorldInteractionHelper.isAirborneMiningPenaltyWaived(false, true, true, true, true));
		Assertions.assertFalse(ScepterWorldInteractionHelper.isAirborneMiningPenaltyWaived(false, false, false, true, true));
		Assertions.assertFalse(ScepterWorldInteractionHelper.isAirborneMiningPenaltyWaived(false, false, true, false, true));
		Assertions.assertFalse(ScepterWorldInteractionHelper.isAirborneMiningPenaltyWaived(false, false, true, true, false));
	}

	@Test
	@DisplayName("PlayerEntityMixin and sneak interactive-block pass-through contracts are wired properly")
	void testMixinAndSneakInteractContracts() throws IOException {
		String mixinsJson = Files.readString(Path.of("src/main/resources/modid.mixins.json"));
		Assertions.assertTrue(mixinsJson.contains("\"PlayerEntityMixin\""),
			"modid.mixins.json must register PlayerEntityMixin");

		String mixinSrc = Files.readString(Path.of("src/main/java/com/example/mixin/PlayerEntityMixin.java"));
		Assertions.assertTrue(mixinSrc.contains("getBlockBreakingSpeed(Lnet/minecraft/block/BlockState;)F")
			&& mixinSrc.contains("shouldIgnoreAirborneMiningPenalty"),
			"PlayerEntityMixin must redirect isOnGround() inside getBlockBreakingSpeed using shouldIgnoreAirborneMiningPenalty");

		String helperSrc = Files.readString(Path.of("src/main/java/com/example/item/custom/ScepterWorldInteractionHelper.java"));
		Assertions.assertTrue(helperSrc.contains("public static boolean isInteractiveBlock(World world, BlockPos pos)")
			&& helperSrc.contains("world.getBlockState(clickedPos).onUse(world, player, hit)")
			&& helperSrc.contains("return ActionResult.CONSUME;"),
			"Sneak + Right-Click must delegate to interactive block onUse() and consume non-accepted interactive clicks without opening the Hub");

		String clientSrc = Files.readString(Path.of("src/client/java/com/example/client/ExampleModClient.java"));
		Assertions.assertTrue(clientSrc.contains("CLIENT_FLIGHT_ALLOWED_CHECKER")
			&& clientSrc.contains("CLIENT_FLIGHT_ACTIVE_CHECKER")
			&& !clientSrc.contains("isInteractiveVanillaBlock("),
			"ExampleModClient must wire flight checkers and reuse ScepterWorldInteractionHelper.isInteractiveBlock");
	}
}
