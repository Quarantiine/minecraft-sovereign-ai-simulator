package com.example.construction;

import com.example.client.renderer.ClientBlueprintGridConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Unit and contract tests for {@link ClientBlueprintGridConfig} and the Option B / BLUEPRINT-only
 * active build grid visibility toggle ({@code Cmd/Ctrl + G} and Command Hub menu button).
 */
public class ClientBlueprintGridConfigTest {

	@AfterEach
	void resetState() {
		ClientBlueprintGridConfig.resetForTesting();
	}

	@Test
	@DisplayName("Config defaults to visible, toggles cleanly, and persists across simulated restarts")
	void testPersistenceAndToggle(@TempDir Path tempRunDir) throws IOException {
		ClientBlueprintGridConfig.resetForTesting();
		ClientBlueprintGridConfig.ensureLoaded(tempRunDir);
		Assertions.assertTrue(ClientBlueprintGridConfig.isShowActiveBuildGrid(), "Active blueprint build grid should default to visible");

		boolean afterFirstToggle = ClientBlueprintGridConfig.toggleShowActiveBuildGrid(tempRunDir);
		Assertions.assertFalse(afterFirstToggle);
		Assertions.assertFalse(ClientBlueprintGridConfig.isShowActiveBuildGrid());

		Path configFile = tempRunDir.resolve("config").resolve("sovereign-sim-client.json");
		Assertions.assertTrue(Files.isRegularFile(configFile), "Config file must be persisted on toggle");

		// Simulate client restart by resetting memory state and reloading from tempRunDir
		ClientBlueprintGridConfig.resetForTesting();
		ClientBlueprintGridConfig.ensureLoaded(tempRunDir);
		Assertions.assertFalse(ClientBlueprintGridConfig.isShowActiveBuildGrid(), "Persisted false setting must survive reload");

		// Toggle back to true
		boolean afterSecondToggle = ClientBlueprintGridConfig.toggleShowActiveBuildGrid(tempRunDir);
		Assertions.assertTrue(afterSecondToggle);
	}

	@Test
	@DisplayName("Malformed client config JSON safely falls back to visible default")
	void testMalformedConfigFallback(@TempDir Path tempRunDir) throws IOException {
		Path configFile = tempRunDir.resolve("config").resolve("sovereign-sim-client.json");
		Files.createDirectories(configFile.getParent());
		Files.writeString(configFile, "{ not valid json !!!");

		ClientBlueprintGridConfig.resetForTesting();
		ClientBlueprintGridConfig.ensureLoaded(tempRunDir);
		Assertions.assertTrue(ClientBlueprintGridConfig.isShowActiveBuildGrid(), "Malformed config must safely default to visible");
	}

	@Test
	@DisplayName("Source Invariant: All active session modes honor Grid toggle, Cmd/Ctrl+G keybind, and CommandScepterScreen toggle exist")
	void testActiveGridToggleWiringInvariants() throws IOException {
		String renderer = Files.readString(Path.of("src/client/java/com/example/client/renderer/BlueprintHologramRenderer.java"));
		Assertions.assertTrue(renderer.contains("boolean showActiveBlueprintGrid = ClientBlueprintGridConfig.isShowActiveBuildGrid();"),
			"BlueprintHologramRenderer must read ClientBlueprintGridConfig.isShowActiveBuildGrid()");
		int gridGateCount = renderer.split("showActiveBlueprintGrid", -1).length - 1;
		Assertions.assertTrue(gridGateCount >= 6,
			"Active grid toggle must gate Blueprint Build, Blueprint Dismantle, Area Mining, and Area Build (both areaBp and fallback) while keeping missing-resource alerts visible");
		Assertions.assertTrue(renderer.contains("else if (showActiveBlueprintGrid)"),
			"Active build grid toggle must gate active non-dismantle blueprint sessions");
		Assertions.assertTrue(renderer.contains("} else if (showActiveBlueprintGrid) {"),
			"Active Area Build fallback must gate grid boxes behind showActiveBlueprintGrid");

		String keyboardMixin = Files.readString(Path.of("src/client/java/com/example/mixin/client/KeyboardMixin.java"));
		Assertions.assertTrue(keyboardMixin.contains("GLFW_KEY_G") && keyboardMixin.contains("isPlatformCommandOrCtrlDown"),
			"KeyboardMixin must handle Cmd+G (macOS) / Ctrl+G (Windows/Linux)");

		String screen = Files.readString(Path.of("src/client/java/com/example/client/gui/CommandScepterScreen.java"));
		Assertions.assertTrue(screen.contains("this.activeBuildGridBtn") && screen.contains("toggleActiveBuildGridFromGui()"),
			"CommandScepterScreen must provide an interactive active build grid toggle button");
		Assertions.assertTrue(screen.contains("keyCode == GLFW.GLFW_KEY_G && Screen.hasControlDown()"),
			"CommandScepterScreen must also support Cmd/Ctrl+G inside the menu");
	}
}
