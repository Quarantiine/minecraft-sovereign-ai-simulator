package com.example.construction;

import com.example.client.renderer.ClientStagedBlueprintTracker;
import com.example.network.AnchorConstructionPayload;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3i;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Unit and contract tests for the two-step {@code BUILD -> BLUEPRINT} staged placement mode:
 * right-click to stage/lock, facing-relative arrow-key nudging ({@code Cmd + Up/Down} on macOS / {@code Ctrl + Up/Down} on Windows/Linux for Y),
 * top-left HUD overlay, {@code Esc} cancellation, and second right-click exact-anchor confirm.
 */
public class StagedBlueprintPlacementTest {

	@AfterEach
	void cleanupTracker() {
		ClientStagedBlueprintTracker.clear();
	}

	@Test
	@DisplayName("Camera-relative arrow nudges map accurately for all four cardinal facings + Cmd/Ctrl Y")
	void testFacingRelativeNudgeVectors() {
		// Facing NORTH (-Z): UP=-Z, DOWN=+Z, LEFT=-X, RIGHT=+X
		Assertions.assertEquals(new Vec3i(0, 0, -1), ClientStagedBlueprintTracker.computeRelativeNudge(Direction.NORTH, ClientStagedBlueprintTracker.NudgeKey.UP, false));
		Assertions.assertEquals(new Vec3i(0, 0, 1), ClientStagedBlueprintTracker.computeRelativeNudge(Direction.NORTH, ClientStagedBlueprintTracker.NudgeKey.DOWN, false));
		Assertions.assertEquals(new Vec3i(-1, 0, 0), ClientStagedBlueprintTracker.computeRelativeNudge(Direction.NORTH, ClientStagedBlueprintTracker.NudgeKey.LEFT, false));
		Assertions.assertEquals(new Vec3i(1, 0, 0), ClientStagedBlueprintTracker.computeRelativeNudge(Direction.NORTH, ClientStagedBlueprintTracker.NudgeKey.RIGHT, false));

		// Facing EAST (+X): UP=+X, DOWN=-X, LEFT=-Z, RIGHT=+Z
		Assertions.assertEquals(new Vec3i(1, 0, 0), ClientStagedBlueprintTracker.computeRelativeNudge(Direction.EAST, ClientStagedBlueprintTracker.NudgeKey.UP, false));
		Assertions.assertEquals(new Vec3i(-1, 0, 0), ClientStagedBlueprintTracker.computeRelativeNudge(Direction.EAST, ClientStagedBlueprintTracker.NudgeKey.DOWN, false));
		Assertions.assertEquals(new Vec3i(0, 0, -1), ClientStagedBlueprintTracker.computeRelativeNudge(Direction.EAST, ClientStagedBlueprintTracker.NudgeKey.LEFT, false));
		Assertions.assertEquals(new Vec3i(0, 0, 1), ClientStagedBlueprintTracker.computeRelativeNudge(Direction.EAST, ClientStagedBlueprintTracker.NudgeKey.RIGHT, false));

		// Facing SOUTH (+Z): UP=+Z, DOWN=-Z, LEFT=+X, RIGHT=-X
		Assertions.assertEquals(new Vec3i(0, 0, 1), ClientStagedBlueprintTracker.computeRelativeNudge(Direction.SOUTH, ClientStagedBlueprintTracker.NudgeKey.UP, false));
		Assertions.assertEquals(new Vec3i(0, 0, -1), ClientStagedBlueprintTracker.computeRelativeNudge(Direction.SOUTH, ClientStagedBlueprintTracker.NudgeKey.DOWN, false));
		Assertions.assertEquals(new Vec3i(1, 0, 0), ClientStagedBlueprintTracker.computeRelativeNudge(Direction.SOUTH, ClientStagedBlueprintTracker.NudgeKey.LEFT, false));
		Assertions.assertEquals(new Vec3i(-1, 0, 0), ClientStagedBlueprintTracker.computeRelativeNudge(Direction.SOUTH, ClientStagedBlueprintTracker.NudgeKey.RIGHT, false));

		// Facing WEST (-X): UP=-X, DOWN=+X, LEFT=+Z, RIGHT=-Z
		Assertions.assertEquals(new Vec3i(-1, 0, 0), ClientStagedBlueprintTracker.computeRelativeNudge(Direction.WEST, ClientStagedBlueprintTracker.NudgeKey.UP, false));
		Assertions.assertEquals(new Vec3i(1, 0, 0), ClientStagedBlueprintTracker.computeRelativeNudge(Direction.WEST, ClientStagedBlueprintTracker.NudgeKey.DOWN, false));
		Assertions.assertEquals(new Vec3i(0, 0, 1), ClientStagedBlueprintTracker.computeRelativeNudge(Direction.WEST, ClientStagedBlueprintTracker.NudgeKey.LEFT, false));
		Assertions.assertEquals(new Vec3i(0, 0, -1), ClientStagedBlueprintTracker.computeRelativeNudge(Direction.WEST, ClientStagedBlueprintTracker.NudgeKey.RIGHT, false));

		// Holding vertical modifier (Cmd on macOS / Ctrl on Windows/Linux) + Up/Down adjusts Y regardless of cardinal facing
		for (Direction facing : new Direction[] { Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST }) {
			Assertions.assertEquals(new Vec3i(0, 1, 0), ClientStagedBlueprintTracker.computeRelativeNudge(facing, ClientStagedBlueprintTracker.NudgeKey.UP, true));
			Assertions.assertEquals(new Vec3i(0, -1, 0), ClientStagedBlueprintTracker.computeRelativeNudge(facing, ClientStagedBlueprintTracker.NudgeKey.DOWN, true));
		}
	}

	@Test
	@DisplayName("Staging tracker accumulates offsets, clamps world Y & radius, and resets cleanly")
	void testTrackerNudgeBoundsAndReset() {
		BlockPos base = new BlockPos(100, 64, -40);
		ClientStagedBlueprintTracker.stage("castle_keep", base, "minecraft:overworld");

		Assertions.assertTrue(ClientStagedBlueprintTracker.isStaged());
		Assertions.assertTrue(ClientStagedBlueprintTracker.isAwaitingReleaseAfterStage(),
			"Stage #1 must require mouse-button release before Click #2 can confirm");
		ClientStagedBlueprintTracker.markUseKeyReleased();
		Assertions.assertFalse(ClientStagedBlueprintTracker.isAwaitingReleaseAfterStage());
		Assertions.assertEquals(base, ClientStagedBlueprintTracker.getEffectiveAnchorPos());

		// Facing EAST: UP -> +X, RIGHT -> +Z, Cmd/Ctrl+UP -> +Y
		Assertions.assertTrue(ClientStagedBlueprintTracker.nudgeRelative(Direction.EAST, ClientStagedBlueprintTracker.NudgeKey.UP, false, -64, 319, 100.0, 64.0, -40.0, true));
		Assertions.assertTrue(ClientStagedBlueprintTracker.nudgeRelative(Direction.EAST, ClientStagedBlueprintTracker.NudgeKey.RIGHT, false, -64, 319, 100.0, 64.0, -40.0, true));
		Assertions.assertTrue(ClientStagedBlueprintTracker.nudgeRelative(Direction.EAST, ClientStagedBlueprintTracker.NudgeKey.UP, true, -64, 319, 100.0, 64.0, -40.0, true));
		Assertions.assertTrue(ClientStagedBlueprintTracker.nudgeRelative(Direction.EAST, ClientStagedBlueprintTracker.NudgeKey.UP, true, -64, 319, 100.0, 64.0, -40.0, true));

		Assertions.assertEquals(1, ClientStagedBlueprintTracker.getOffsetX());
		Assertions.assertEquals(2, ClientStagedBlueprintTracker.getOffsetY());
		Assertions.assertEquals(1, ClientStagedBlueprintTracker.getOffsetZ());
		Assertions.assertEquals(new BlockPos(101, 66, -39), ClientStagedBlueprintTracker.getEffectiveAnchorPos());

		// World Y ceiling clamp check
		ClientStagedBlueprintTracker.stage("tower", new BlockPos(0, 319, 0), "minecraft:overworld");
		Assertions.assertFalse(ClientStagedBlueprintTracker.nudgeRelative(Direction.NORTH, ClientStagedBlueprintTracker.NudgeKey.UP, true, -64, 319, 0.0, 64.0, 0.0, true));
		Assertions.assertTrue(ClientStagedBlueprintTracker.nudgeRelative(Direction.NORTH, ClientStagedBlueprintTracker.NudgeKey.DOWN, true, -64, 319, 0.0, 64.0, 0.0, true));
		Assertions.assertEquals(318, ClientStagedBlueprintTracker.getEffectiveAnchorPos().getY());

		// Radius clamp check near 126-block limit
		ClientStagedBlueprintTracker.stage("outpost", new BlockPos(126, 64, 0), "minecraft:overworld");
		Assertions.assertFalse(ClientStagedBlueprintTracker.nudgeRelative(Direction.EAST, ClientStagedBlueprintTracker.NudgeKey.UP, false, -64, 319, 0.0, 64.0, 0.0, true),
			"Nudging further out beyond MAX_CONFIRM_DISTANCE must be blocked");
		Assertions.assertTrue(ClientStagedBlueprintTracker.nudgeRelative(Direction.EAST, ClientStagedBlueprintTracker.NudgeKey.DOWN, false, -64, 319, 0.0, 64.0, 0.0, true),
			"Nudging closer toward the player must remain permitted");

		// Post-stage release guard blocks held click until button released
		ClientStagedBlueprintTracker.stage("castle_keep", base, "minecraft:overworld");
		Assertions.assertTrue(ClientStagedBlueprintTracker.isAwaitingReleaseAfterStage());
		ClientStagedBlueprintTracker.markUseKeyReleased();
		Assertions.assertFalse(ClientStagedBlueprintTracker.isAwaitingReleaseAfterStage());

		ClientStagedBlueprintTracker.clear();
		Assertions.assertFalse(ClientStagedBlueprintTracker.isStaged());
		Assertions.assertFalse(ClientStagedBlueprintTracker.isAwaitingReleaseAfterStage());
		Assertions.assertNull(ClientStagedBlueprintTracker.getEffectiveAnchorPos());
	}

	@Test
	@DisplayName("AnchorConstructionPayload preserves exactAnchor flag and 3-arg backwards compatibility")
	void testAnchorConstructionPayloadExactAnchor() {
		BlockPos pos = new BlockPos(12, 70, -8);
		AnchorConstructionPayload legacy = new AnchorConstructionPayload(pos, Direction.UP, false);
		Assertions.assertFalse(legacy.exactAnchor(), "Legacy 3-arg constructor must default exactAnchor to false");

		AnchorConstructionPayload stagedConfirm = new AnchorConstructionPayload(pos, Direction.UP, false, true);
		Assertions.assertTrue(stagedConfirm.exactAnchor());
		Assertions.assertEquals(pos, stagedConfirm.clickedPos());
	}

	@Test
	@DisplayName("Source Invariant: KeyboardMixin, HUD renderer, exactAnchor server placement, and disconnect cleanup are wired")
	void testStagedBlueprintSourceWiringInvariants() throws IOException {
		String mixinsJson = Files.readString(Path.of("src/main/resources/modid.mixins.json"));
		Assertions.assertTrue(mixinsJson.contains("\"client.KeyboardMixin\""), "modid.mixins.json must register client.KeyboardMixin");

		String keyboardMixin = Files.readString(Path.of("src/client/java/com/example/mixin/client/KeyboardMixin.java"));
		Assertions.assertTrue(keyboardMixin.contains("GLFW_KEY_ESCAPE") && !keyboardMixin.contains("GLFW_KEY_BACKSPACE"),
			"KeyboardMixin must handle ESC-only cancellation (no Backspace cancel)");
		Assertions.assertTrue(keyboardMixin.contains("GLFW_KEY_F3"),
			"Cmd/Ctrl+G shortcut must avoid colliding with F3 debug chords");
		Assertions.assertTrue(keyboardMixin.contains("GLFW_KEY_LEFT_SUPER") && keyboardMixin.contains("GLFW_KEY_LEFT_CONTROL"),
			"KeyboardMixin must check Command (Super) on macOS and Ctrl on Windows/Linux for vertical Y nudging");
		Assertions.assertTrue(keyboardMixin.contains("ci.cancel()"),
			"KeyboardMixin must cancel ESC before vanilla opens pause screen");

		String hudRenderer = Files.readString(Path.of("src/client/java/com/example/client/renderer/StagedBlueprintHudRenderer.java"));
		Assertions.assertTrue(hudRenderer.contains("HudRenderCallback.EVENT.register"), "HUD renderer must register HudRenderCallback");
		Assertions.assertTrue(hudRenderer.contains("HUD_X = 8") && hudRenderer.contains("HUD_Y = 8"), "HUD card must anchor top-left");
		Assertions.assertTrue(hudRenderer.contains("ClientKeybindLabels.captureCurrent(client)"),
			"HUD card must resolve live client keybind labels dynamically");
		String keyLabels = Files.readString(Path.of("src/client/java/com/example/client/ClientKeybindLabels.java"));
		Assertions.assertTrue(keyLabels.contains("MinecraftClient.IS_SYSTEM_MAC") && keyLabels.contains("isMac ? \"Cmd\" : \"Ctrl\""),
			"Keybind labels must display Cmd on macOS and Ctrl on Windows/Linux");

		String clientMod = Files.readString(Path.of("src/client/java/com/example/client/ExampleModClient.java"));
		Assertions.assertTrue(clientMod.contains("UseBlockCallback.EVENT.register"), "ExampleModClient must handle close-range block clicks in UseBlockCallback");
		Assertions.assertTrue(clientMod.contains("isAwaitingReleaseAfterStage()"),
			"ExampleModClient must guard Right-Click #2 until Right-Click #1 button is released");
		Assertions.assertTrue(clientMod.contains("sendAnchorConstruction(finalAnchor, Direction.UP, false, true)"),
			"Confirmed staged placement must dispatch exactAnchor=true");

		String serverMod = Files.readString(Path.of("src/main/java/com/example/ExampleMod.java"));
		Assertions.assertTrue(serverMod.contains("UseBlockCallback.EVENT.register"),
			"ExampleMod must consume server UseBlockCallback in non-sneak BLUEPRINT mode so chests/doors do not open");

		String serverNet = Files.readString(Path.of("src/main/java/com/example/network/ModNetworking.java"));
		Assertions.assertTrue(serverNet.contains("world.getBottomY()") && serverNet.contains("world.getTopY()"),
			"ModNetworking handleAnchorConstruction must validate world vertical bounds");

		String serverHelper = Files.readString(Path.of("src/main/java/com/example/item/custom/ScepterWorldInteractionHelper.java"));
		Assertions.assertTrue(serverHelper.contains("BlockPos anchorPos = exactAnchor"),
			"executeBuildPlacement must honor exactAnchor without re-applying side offset");

		String clientNet = Files.readString(Path.of("src/client/java/com/example/client/network/ModClientNetworking.java"));
		Assertions.assertTrue(clientNet.contains("ClientStagedBlueprintTracker.clear()"),
			"Client disconnect handler must clear staged blueprint state");
	}
}
