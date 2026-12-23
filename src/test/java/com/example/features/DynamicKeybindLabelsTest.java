package com.example.features;

import static org.junit.jupiter.api.Assertions.*;

import com.example.client.ClientKeybindLabels;
import com.example.client.renderer.BuildModeControlsHudRenderer;
import com.example.client.renderer.ClientProtectedStorageTracker;
import com.example.component.BuildingMode;
import com.example.component.CommandMode;
import com.example.component.MiningMode;
import com.example.item.custom.ScepterKeybindLabels;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.client.util.InputUtil;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

class DynamicKeybindLabelsTest {

	@BeforeAll
	static void initMinecraft() {
		SharedConstants.createGameVersion();
		Bootstrap.initialize();
	}

	@Test
	void formatsMouseKeyboardModifierAndUnboundKeys() {
		assertEquals(
			new ClientKeybindLabels.KeyPair("LC", "Left-Click"),
			ClientKeybindLabels.formatKeyLabels(InputUtil.Type.MOUSE, GLFW.GLFW_MOUSE_BUTTON_LEFT, "Left Button")
		);
		assertEquals(
			new ClientKeybindLabels.KeyPair("RC", "Right-Click"),
			ClientKeybindLabels.formatKeyLabels(InputUtil.Type.MOUSE, GLFW.GLFW_MOUSE_BUTTON_RIGHT, "Right Button")
		);
		assertEquals(
			new ClientKeybindLabels.KeyPair("MC", "Middle-Click"),
			ClientKeybindLabels.formatKeyLabels(InputUtil.Type.MOUSE, GLFW.GLFW_MOUSE_BUTTON_MIDDLE, "Middle Button")
		);
		assertEquals(
			new ClientKeybindLabels.KeyPair("MB4", "MB4"),
			ClientKeybindLabels.formatKeyLabels(InputUtil.Type.MOUSE, GLFW.GLFW_MOUSE_BUTTON_4, "Button 4")
		);
		assertEquals(
			new ClientKeybindLabels.KeyPair("F", "F"),
			ClientKeybindLabels.formatKeyLabels(InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_F, "f")
		);
		assertEquals(
			new ClientKeybindLabels.KeyPair("F", "F"),
			ClientKeybindLabels.formatKeyLabels(InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_F, "key.keyboard.f")
		);
		assertEquals(
			new ClientKeybindLabels.KeyPair("Shift", "Shift"),
			ClientKeybindLabels.formatKeyLabels(InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_SHIFT, "Left Shift")
		);
		assertEquals(
			new ClientKeybindLabels.KeyPair("Space", "Space"),
			ClientKeybindLabels.formatKeyLabels(InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_SPACE, "Space")
		);
		assertEquals(
			new ClientKeybindLabels.KeyPair("Unbound", "Unbound"),
			ClientKeybindLabels.formatKeyLabels(InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, "Not Bound")
		);
	}

	@Test
	void buildControlHudUpdatesAllLabelsWhenKeysRebound() {
		ScepterKeybindLabels.Snapshot rebound = new ScepterKeybindLabels.Snapshot(
			"F",
			"F",
			"MB4",
			"MB4",
			"C",
			"X",
			"B",
			"K",
			"J",
			"Cmd",
			true
		);

		List<String> blueprintLines = BuildModeControlsHudRenderer.buildControlLines(
			CommandMode.BUILD,
			BuildingMode.BLUEPRINT,
			MiningMode.DIRECT,
			true,
			false,
			ClientProtectedStorageTracker.ChestInteractMode.OFF,
			rebound
		);
		String joinedBp = String.join("\n", blueprintLines);
		assertTrue(joinedBp.contains("MB4 §7Stage Preview"), joinedBp);
		assertTrue(joinedBp.contains("K §7Rotate"), joinedBp);
		assertTrue(joinedBp.contains("B §7Hub / Unselect"), joinedBp);
		assertFalse(joinedBp.contains("LC=Left Click"), joinedBp);
		assertFalse(joinedBp.contains("RC=Right Click"), joinedBp);
		assertTrue(joinedBp.contains("Cmd=Command/Ctrl"), joinedBp);

		List<String> barrierLines = BuildModeControlsHudRenderer.buildControlLines(
			CommandMode.BUILD,
			BuildingMode.BARRIER,
			MiningMode.DIRECT,
			false,
			false,
			ClientProtectedStorageTracker.ChestInteractMode.TAKE_ONLY,
			rebound
		);
		String joinedBarrier = String.join("\n", barrierLines);
		assertTrue(joinedBarrier.contains("§eF §7Toggle Take-Only ↔ Open"), joinedBarrier);
		assertTrue(joinedBarrier.contains("§eMB4 §7Open Chest Normally"), joinedBarrier);
		assertTrue(joinedBarrier.contains("§bCmd+F Chest §7Filter / Drain Chests"), joinedBarrier);

		List<String> followLines = BuildModeControlsHudRenderer.buildControlLines(
			CommandMode.FOLLOW,
			BuildingMode.BLUEPRINT,
			MiningMode.DIRECT,
			false,
			false,
			ClientProtectedStorageTracker.ChestInteractMode.OFF,
			rebound
		);
		String joinedFollow = String.join("\n", followLines);
		assertTrue(joinedFollow.contains("Cmd+MB4 §7Follow Squad"), joinedFollow);
		assertTrue(joinedFollow.contains("Cmd+F §7Deselect"), joinedFollow);
		assertTrue(joinedFollow.contains("C+F Minion §7Follow Minion (Leader)"), joinedFollow);
		assertTrue(joinedFollow.contains("C+MB4 / B §7Command Hub"), joinedFollow);
	}

	@Test
	void swappedMouseButtonsKeepRelevantLegendEntries() {
		ScepterKeybindLabels.Snapshot swapped = new ScepterKeybindLabels.Snapshot(
			"RC",
			"Right-Click",
			"LC",
			"Left-Click",
			"Shift",
			"Space",
			"V",
			"R",
			"H",
			"Ctrl",
			false
		);
		assertTrue(swapped.usesLcLegend());
		assertTrue(swapped.usesRcLegend());

		List<String> lines = BuildModeControlsHudRenderer.buildControlLines(
			CommandMode.BUILD,
			BuildingMode.AREA,
			MiningMode.DIRECT,
			false,
			false,
			ClientProtectedStorageTracker.ChestInteractMode.OFF,
			swapped
		);
		String legend = lines.get(lines.size() - 1);
		assertTrue(legend.contains("LC=Left Click"), legend);
		assertTrue(legend.contains("RC=Right Click"), legend);
		assertTrue(legend.contains("Ctrl=Control Key"), legend);
		assertTrue(lines.get(1).contains("§eRC §7Set Pos1/Pos2"), lines.get(1));
	}

	@Test
	void commonScepterResolverCanBeOverriddenForClientAndResetSafely() {
		try {
			ScepterKeybindLabels.Snapshot custom = new ScepterKeybindLabels.Snapshot(
				"G", "G", "MB5", "MB5", "C", "Space", "N", "T", "Y", "Ctrl", false
			);
			ScepterKeybindLabels.registerClientResolver(() -> custom);
			assertEquals("G", ScepterKeybindLabels.get().attackFull());
			assertEquals("MB5", ScepterKeybindLabels.get().useFull());
			assertEquals("N", ScepterKeybindLabels.get().hub());
		} finally {
			ScepterKeybindLabels.registerClientResolver(() -> ScepterKeybindLabels.defaults(false));
		}
	}

	@Test
	void sourceContractsWireDynamicKeybindsAcrossInputMixinsAndRenderers() throws IOException {
		String mouseMixin = Files.readString(Path.of("src/client/java/com/example/mixin/client/MouseMixin.java"));
		assertTrue(mouseMixin.contains("attackKey.matchesMouse(button)"));

		String keyboardMixin = Files.readString(Path.of("src/client/java/com/example/mixin/client/KeyboardMixin.java"));
		assertTrue(keyboardMixin.contains("attackKey.matchesKey(key, scancode)"));

		String clientInit = Files.readString(Path.of("src/client/java/com/example/client/ExampleModClient.java"));
		assertTrue(clientInit.contains("ScepterKeybindLabels.registerClientResolver"));

		String scepterItem = Files.readString(Path.of("src/main/java/com/example/item/custom/CommandScepterItem.java"));
		assertTrue(scepterItem.contains("ScepterKeybindLabels.get()"));
		assertFalse(scepterItem.contains("Cmd/Ctrl + Left-Click"));
		assertFalse(scepterItem.contains("Press [V]"));

		String barrierHolo = Files.readString(Path.of("src/client/java/com/example/client/renderer/BarrierHologramRenderer.java"));
		assertTrue(barrierHolo.contains("ClientKeybindLabels.captureCurrent(client)"));
		assertFalse(barrierHolo.contains("Left-Click: Extend"));

		String pathwayHolo = Files.readString(Path.of("src/client/java/com/example/client/renderer/PathwayHologramRenderer.java"));
		assertTrue(pathwayHolo.contains("ClientKeybindLabels.captureCurrent(client)"));
		assertFalse(pathwayHolo.contains("Left-Click: Move"));

		String flightMgr = Files.readString(Path.of("src/client/java/com/example/client/BuildFlightManager.java"));
		assertTrue(flightMgr.contains("ClientKeybindLabels.captureCurrent(client)"));
		assertFalse(flightMgr.contains("[Space/Shift]"));
	}
}
