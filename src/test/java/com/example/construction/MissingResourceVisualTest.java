package com.example.construction;

import static org.junit.jupiter.api.Assertions.*;

import com.example.client.renderer.BlueprintHologramRenderer;
import com.example.client.renderer.ClientConstructionTracker;
import com.example.client.renderer.MissingResourceHudRenderer;
import com.example.network.SyncConstructionMissingPayload;
import com.example.network.SyncConstructionSessionPayload;
import io.netty.buffer.Unpooled;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit & source-contract tests for the placed-blueprint missing-resource visual:
 * pulsing red/amber 3D wireframe highlighting, long-range ray-AABB inspection,
 * tiny top-left targeted look-at HUD card, and removal of action-bar spam.
 */
@DisplayName("Missing-Resource Blueprint Wireframe & Targeted Look-At HUD")
class MissingResourceVisualTest {

	@AfterEach
	void tearDown() {
		ClientConstructionTracker.clear();
	}

	@Test
	@DisplayName("SyncConstructionMissingPayload encodes and decodes session, blueprint name, and missing counts")
	void testSyncConstructionMissingPayloadRoundtrip() {
		UUID sessionId = UUID.randomUUID();
		SyncConstructionMissingPayload original = new SyncConstructionMissingPayload(
			sessionId,
			"Oak Watchtower",
			List.of(
				new SyncConstructionMissingPayload.MissingEntry(Identifier.of("minecraft", "stripped_oak_wood"), 14),
				new SyncConstructionMissingPayload.MissingEntry(Identifier.of("minecraft", "glass_pane"), 8)
			)
		);

		RegistryByteBuf buf = new RegistryByteBuf(Unpooled.buffer(), DynamicRegistryManager.EMPTY);
		SyncConstructionMissingPayload.PACKET_CODEC.encode(buf, original);
		SyncConstructionMissingPayload decoded = SyncConstructionMissingPayload.PACKET_CODEC.decode(buf);

		assertEquals(sessionId, decoded.sessionId());
		assertEquals("Oak Watchtower", decoded.blueprintName());
		assertEquals(2, decoded.missingItems().size());
		assertEquals(Identifier.of("minecraft", "stripped_oak_wood"), decoded.missingItems().get(0).itemId());
		assertEquals(14, decoded.missingItems().get(0).missingCount());
		assertEquals(Identifier.of("minecraft", "glass_pane"), decoded.missingItems().get(1).itemId());
		assertEquals(8, decoded.missingItems().get(1).missingCount());
	}

	@Test
	@DisplayName("ClientConstructionTracker updates, clears on empty payload, and clears stale targeted block")
	void testClientTrackerLifecycle() {
		UUID sessionId = UUID.randomUUID();
		ClientConstructionTracker.addSession(new SyncConstructionSessionPayload(
			sessionId,
			new BlockPos(10, 64, 10),
			"watchtower",
			0,
			false
		));

		Identifier woodId = Identifier.of("minecraft", "stripped_oak_wood");
		ClientConstructionTracker.updateMissingResources(new SyncConstructionMissingPayload(
			sessionId,
			"Watchtower",
			List.of(new SyncConstructionMissingPayload.MissingEntry(woodId, 12))
		));
		assertTrue(ClientConstructionTracker.hasAnyMissingSession());
		assertNotNull(ClientConstructionTracker.getMissingData(sessionId));
		assertEquals(12, ClientConstructionTracker.getMissingData(sessionId).entriesByItemId().get(woodId).missingCount());

		ClientConstructionTracker.setTargetedMissingBlock(new ClientConstructionTracker.TargetedMissingBlock(
			sessionId,
			new BlockPos(12, 70, 12),
			woodId,
			12,
			"Watchtower"
		));
		assertNotNull(ClientConstructionTracker.getTargetedMissingBlock());

		// Empty update removes session missing highlights and clears targeted HUD card
		ClientConstructionTracker.updateMissingResources(new SyncConstructionMissingPayload(sessionId, "Watchtower", List.of()));
		assertFalse(ClientConstructionTracker.hasAnyMissingSession());
		assertNull(ClientConstructionTracker.getMissingData(sessionId));
		assertNull(ClientConstructionTracker.getTargetedMissingBlock());
	}

	@Test
	@DisplayName("BlueprintHologramRenderer.intersectRayAabb hits red cells from far away and rejects off-axis misses")
	void testFarDistanceRayIntersection() {
		// Looking straight down +Z from (0.5, 65.5, 0.5) at a block at (0..1, 65..66, 70..71) (~70m away)
		double hitDist = BlueprintHologramRenderer.intersectRayAabb(
			0.5D, 65.5D, 0.5D,
			0.0D, 0.0D, 1.0D,
			0.0D, 65.0D, 70.0D,
			1.0D, 66.0D, 71.0D,
			96.0D
		);
		assertTrue(hitDist > 69.0D && hitDist < 70.5D, "Must hit missing block 70m away along crosshair ray");

		// Aiming slightly diagonally off the block -> miss (-1)
		double missDist = BlueprintHologramRenderer.intersectRayAabb(
			0.5D, 65.5D, 0.5D,
			0.1D, 0.0D, 0.994987D,
			0.0D, 65.0D, 70.0D,
			1.0D, 66.0D, 71.0D,
			96.0D
		);
		assertEquals(-1.0D, missDist, "Off-axis ray must not trigger targeted missing card");
	}

	@Test
	@DisplayName("MissingResourceHudRenderer formats compact single-item line and bounded pulse")
	void testMissingHudFormattingAndPulse() {
		String formatted = MissingResourceHudRenderer.formatMissingCountLine(14, "Oak Watchtower");
		assertTrue(formatted.contains("14"));
		assertTrue(formatted.contains("missing"));
		assertTrue(formatted.contains("Oak Watchtower"));

		float pulse = MissingResourceHudRenderer.computeMissingPulse();
		assertTrue(pulse >= 0.0F && pulse <= 1.0F);
	}

	@Test
	@DisplayName("Source contracts replace action-bar deficiency alerts with red wireframe + look-at card")
	void testSourceContracts() throws Exception {
		String goalSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/MinionBuildGoal.java"));
		assertFalse(goalSrc.contains("Minion needs"),
			"Action-bar deficiency spam must be removed in favor of the red wireframe and look-at HUD card");
		assertTrue(goalSrc.contains("recordMissingResource"));

		String sessionSrc = Files.readString(Path.of("src/main/java/com/example/construction/ConstructionSession.java"));
		assertTrue(sessionSrc.contains("computeMissingResourcesSnapshot"));
		assertTrue(sessionSrc.contains("clearMissingResource"));

		String mgrSrc = Files.readString(Path.of("src/main/java/com/example/construction/ConstructionManager.java"));
		assertTrue(mgrSrc.contains("SyncConstructionMissingPayload"));

		String rendererSrc = Files.readString(Path.of("src/client/java/com/example/client/renderer/BlueprintHologramRenderer.java"));
		assertTrue(rendererSrc.contains("resolveTargetedMissingBlock"));
		assertTrue(rendererSrc.contains("setTargetedMissingBlock"));

		String clientModSrc = Files.readString(Path.of("src/client/java/com/example/client/ExampleModClient.java"));
		assertTrue(clientModSrc.contains("MissingResourceHudRenderer.register()"));
	}
}
