package com.example.client.gui;

import com.example.client.renderer.ClientDesignCaptureTracker;
import com.example.component.CommandMode;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit tests validating Command Hub GUI DESIGN mode controls,
 * modal opening hooks, and corner reset behavior.
 */
public class CommandScepterScreenDesignControlsTest {

	@BeforeEach
	void setUp() {
		ClientDesignCaptureTracker.clear();
	}

	@Test
	@DisplayName("Clearing corners via GUI resets ClientDesignCaptureTracker")
	void testClearCornersGui() {
		ClientDesignCaptureTracker.setPos1(new BlockPos(10, 20, 30));
		ClientDesignCaptureTracker.setPos2(new BlockPos(15, 25, 35));
		Assertions.assertTrue(ClientDesignCaptureTracker.hasCompleteSelection());

		CommandScepterScreen screen = new CommandScepterScreen();
		screen.clearCornersGui();

		Assertions.assertFalse(ClientDesignCaptureTracker.hasPos1());
		Assertions.assertFalse(ClientDesignCaptureTracker.hasPos2());
		Assertions.assertFalse(ClientDesignCaptureTracker.hasCompleteSelection());
	}

	@Test
	@DisplayName("CommandScepterScreen close state tracks properly")
	void testScreenClose() {
		CommandScepterScreen screen = new CommandScepterScreen();
		Assertions.assertFalse(screen.isClosed());
		screen.close();
		Assertions.assertTrue(screen.isClosed());
	}

	@Test
	@DisplayName("Source contract: Confirmation modal uses elevated Z-layering (Z=400) to prevent background bleed")
	void testConfirmationModalZLayeringSourceContract() throws java.io.IOException {
		java.nio.file.Path screenPath = java.nio.file.Path.of("src/client/java/com/example/client/gui/CommandScepterScreen.java");
		String screenContent = java.nio.file.Files.readString(screenPath);

		Assertions.assertTrue(
			screenContent.contains("context.getMatrices().push();\n\t\t\tcontext.getMatrices().translate(0, 0, 400.0F);") ||
			screenContent.contains("context.getMatrices().translate(0, 0, 400.0F);"),
			"Confirmation modal must translate matrices along Z-axis by 400.0F"
		);
		Assertions.assertTrue(
			screenContent.contains("context.getMatrices().pop();"),
			"Confirmation modal must pop matrix stack"
		);
	}

	@Test
	@DisplayName("Source contract: Design mode description fits within summary card and uses dynamic scaling + scissoring")
	void testDesignModeDescriptionFittingSourceContract() throws java.io.IOException {
		java.nio.file.Path screenPath = java.nio.file.Path.of("src/client/java/com/example/client/gui/CommandScepterScreen.java");
		String screenContent = java.nio.file.Files.readString(screenPath);

		Assertions.assertTrue(
			screenContent.contains("case DESIGN -> \"§7Capture spatial volume.\";"),
			"Design mode description must use concise text"
		);
		Assertions.assertTrue(
			screenContent.contains("int maxBoxWidth = cardW - 10;"),
			"Single-line summary header fitting must enforce maxBoxWidth inside summary card"
		);
		Assertions.assertTrue(
			screenContent.contains("fittedScale = (rawWidth * scale > maxBoxWidth) ? ((float) maxBoxWidth / (float) rawWidth) : scale;"),
			"Dynamic scale fitting must be applied to summary card text"
		);
		Assertions.assertTrue(
			screenContent.contains("enableScissor(") && screenContent.contains("drawWrappedLines("),
			"Summary card and right workspace must use enableScissor and wrapped text rendering to prevent overlaps"
		);
	}

	@Test
	@DisplayName("Quick Guide link & BUILD sub-tab Command Hub layout contracts")
	void testQuickGuideAndCommandHubUpgradeContracts() throws java.io.IOException {
		Assertions.assertEquals(
			"https://sovereign-simulator.vercel.app/guide/quick-start",
			com.example.marketplace.MarketplaceConfig.getQuickGuideUrl(),
			"Quick Guide URL must target /guide/quick-start on the hosted Sovereign website"
		);

		java.nio.file.Path screenPath = java.nio.file.Path.of("src/client/java/com/example/client/gui/CommandScepterScreen.java");
		String screenContent = java.nio.file.Files.readString(screenPath);

		Assertions.assertTrue(
			screenContent.contains("WINDOW_WIDTH = 436") && screenContent.contains("WINDOW_HEIGHT = 288"),
			"CommandScepterScreen must use expanded 436x288 hub dimensions"
		);
		Assertions.assertTrue(
			screenContent.contains("this.quickGuideBtn") && screenContent.contains("ConfirmLinkScreen.open(")
				&& screenContent.contains("MarketplaceConfig.getQuickGuideUrl()"),
			"Header must expose a ▶ Quick Guide button opening the hosted web guide via ConfirmLinkScreen"
		);
		Assertions.assertTrue(
			screenContent.contains("this.subTabBlueprintBtn") && screenContent.contains("this.subTabAreaBtn")
				&& screenContent.contains("this.subTabBarrierBtn"),
			"BUILD mode must expose explicit Blueprint, Area Fill, and Barrier sub-tabs"
		);
		Assertions.assertTrue(
			screenContent.contains("public boolean keyPressed("),
			"Screen key handling must remain intact"
		);

		java.nio.file.Path modJsonPath = java.nio.file.Path.of("src/main/resources/fabric.mod.json");
		String modJson = java.nio.file.Files.readString(modJsonPath);
		Assertions.assertTrue(
			modJson.contains("https://sovereign-simulator.vercel.app/guide/quick-start"),
			"fabric.mod.json must expose the web Quick Guide URL"
		);

		java.nio.file.Path langPath = java.nio.file.Path.of("src/main/resources/assets/modid-mmcli-agent-modding/lang/en_us.json");
		String langJson = java.nio.file.Files.readString(langPath);
		Assertions.assertTrue(
			langJson.contains("\"modmenu.quick_guide\""),
			"en_us.json must translate modmenu.quick_guide for Mod Menu"
		);
	}
}
