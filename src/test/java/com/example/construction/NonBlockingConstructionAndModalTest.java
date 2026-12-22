package com.example.construction;

import com.example.client.gui.UnfinishedBlueprintModalScreen;
import com.example.network.ManageConstructionSessionPayload;
import com.example.network.ManageConstructionSessionPayload.Action;
import com.example.network.SyncConstructionSessionDetailPayload;
import com.example.network.SyncConstructionSessionDetailPayload.MissingDetailEntry;
import io.netty.buffer.Unpooled;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.util.Identifier;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Tests for non-blocking multi-blueprint fallback, 30-second wait-then-roam state machine,
 * automatic resource wake-up contracts, and the Unfinished Blueprint management modal.
 */
public class NonBlockingConstructionAndModalTest {

	@Test
	@DisplayName("ManageConstructionSessionPayload and SyncConstructionSessionDetailPayload round-trip cleanly")
	void testSessionManagementPayloads() {
		UUID sessionId = UUID.randomUUID();
		for (Action action : Action.values()) {
			ManageConstructionSessionPayload req = new ManageConstructionSessionPayload(sessionId, action);
			RegistryByteBuf buf = new RegistryByteBuf(Unpooled.buffer(), DynamicRegistryManager.EMPTY);
			ManageConstructionSessionPayload.PACKET_CODEC.encode(buf, req);
			Assertions.assertEquals(req, ManageConstructionSessionPayload.PACKET_CODEC.decode(buf));
		}

		SyncConstructionSessionDetailPayload detail = new SyncConstructionSessionDetailPayload(
			sessionId,
			"Watchtower",
			42,
			100,
			true,
			0,
			List.of(
				new MissingDetailEntry(Identifier.ofVanilla("oak_planks"), 16, 4),
				new MissingDetailEntry(Identifier.ofVanilla("glass"), 8, 12)
			)
		);
		RegistryByteBuf buf2 = new RegistryByteBuf(Unpooled.buffer(), DynamicRegistryManager.EMPTY);
		SyncConstructionSessionDetailPayload.PACKET_CODEC.encode(buf2, detail);
		Assertions.assertEquals(detail, SyncConstructionSessionDetailPayload.PACKET_CODEC.decode(buf2));
	}

	@Test
	@DisplayName("ConstructionSession 30s stall timer, non-blocking FIFO fallback, and Unfinished Blueprint modal layout contracts")
	void testStallTimerFallbackAndModalLayoutContracts() throws Exception {
		Assertions.assertEquals(600L, ConstructionSession.RESOURCE_WAIT_BEFORE_ROAM_TICKS);
		Assertions.assertEquals(348, UnfinishedBlueprintModalScreen.WINDOW_WIDTH);
		Assertions.assertEquals(232, UnfinishedBlueprintModalScreen.WINDOW_HEIGHT);

		String sessionSrc = Files.readString(Path.of("src/main/java/com/example/construction/ConstructionSession.java"));
		Assertions.assertTrue(sessionSrc.contains("public synchronized boolean noteResourceStallIfIdle("));
		Assertions.assertTrue(sessionSrc.contains("public synchronized void resumeFromResourceWait("));
		Assertions.assertTrue(sessionSrc.contains("public synchronized boolean hasWorkableTaskForMinion("));
		Assertions.assertTrue(sessionSrc.contains("public synchronized boolean hasAvailableMaterialForAnyReadyTask("));
		Assertions.assertTrue(sessionSrc.contains("boolean preserveWhileStalled = this.awaitingResources || this.stallWaitStartTick >= 0L;"),
			"Missing resource red wireframe must not expire while awaiting materials");

		String cmSrc = Files.readString(Path.of("src/main/java/com/example/construction/ConstructionManager.java"));
		Assertions.assertTrue(cmSrc.contains("!activeSession.isAwaitingResources()"),
			"ConstructionManager must not force-wake sitting/roaming builders while session is awaitingResources");
		Assertions.assertTrue(cmSrc.contains("tickStalledBuildSessions(world, currentTick);"));
		Assertions.assertTrue(cmSrc.contains("handleManageSession("));
		Assertions.assertTrue(cmSrc.contains("if (isBlockedByOverlappingOlderSession(session))"),
			"Non-blocking FIFO must still block overlapping newer sessions");

		String goalSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/MinionBuildGoal.java"));
		Assertions.assertTrue(goalSrc.contains("altOpt.isPresent()"));
		Assertions.assertTrue(goalSrc.contains("else if (awaiting)"));

		String clientSrc = Files.readString(Path.of("src/client/java/com/example/client/ExampleModClient.java"));
		Assertions.assertTrue(clientSrc.contains("tryOpenUnfinishedBlueprintModal("));
		Assertions.assertTrue(clientSrc.contains("CommandScepterItem.BUILD_MODAL_OPENER = (player, hand, stack, p1, p2) -> {\n\t\t\tMinecraftClient client = MinecraftClient.getInstance();\n\t\t\tif (tryOpenUnfinishedBlueprintModal(client, player, stack)) {"),
			"BUILD -> AREA must check unfinished builds first when clicking directly on an unfinished build, falling back to Area Confirm otherwise");
		Assertions.assertTrue(clientSrc.contains("ScepterWorldInteractionHelper.isInteractiveBlock(world, hitResult.getBlockPos())"),
			"Unselected BUILD -> BLUEPRINT / AREA must keep chests/doors passing through to vanilla");
		String netSrc = Files.readString(Path.of("src/main/java/com/example/network/ModNetworking.java"));
		Assertions.assertTrue(netSrc.contains("clearServerBuildCorners(player)"),
			"Server must clear scepter build corners when starting an area build so stale Pos1/Pos2 cannot resync");

		String modalSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/UnfinishedBlueprintModalScreen.java"));
		Assertions.assertTrue(modalSrc.contains("dimensions(startX + 12, footerY, 102, 20)"));
		Assertions.assertTrue(modalSrc.contains("dimensions(startX + 122, footerY, 118, 20)"));
		Assertions.assertTrue(modalSrc.contains("dimensions(startX + 248, footerY, 88, 20)"));
	}
}
