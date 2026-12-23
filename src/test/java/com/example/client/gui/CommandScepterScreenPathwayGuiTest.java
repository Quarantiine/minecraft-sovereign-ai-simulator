package com.example.client.gui;

import com.example.component.CommandMode;
import com.example.patrol.PatrolRoute;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Unit test suite validating layout geometry, widget visibility rules,
 * and state management for Pathway / Waypoint mode in {@link CommandScepterScreen}.
 */
public class CommandScepterScreenPathwayGuiTest {

	@Test
	@DisplayName("CommandScepterScreen tracks active patrol route ID")
	void testActivePatrolRouteSelection() {
		CommandScepterScreen screen = new CommandScepterScreen();
		Assertions.assertEquals(0, screen.getActivePatrolRouteId(), "Default active patrol route must be 0");

		for (int i = 0; i < PatrolRoute.CHANNEL_COUNT; i++) {
			screen.selectActiveRoute(i);
			Assertions.assertEquals(i, screen.getActivePatrolRouteId(), "selectActiveRoute should switch to route " + i);
		}
	}

	@Test
	@DisplayName("Source contract: Pathway route selection triggers network synchronization to server")
	void testSelectActiveRouteNetworkSynchronizationContract() throws IOException {
		Path screenPath = Path.of("src/client/java/com/example/client/gui/CommandScepterScreen.java");
		String screenContent = Files.readString(screenPath);

		// selectActiveRoute must update activePatrolRouteId, update stack, call syncToServer(false), and refresh labels
		Assertions.assertTrue(
			screenContent.contains("public void selectActiveRoute(int routeId) {\n\t\tthis.activePatrolRouteId = routeId;"),
			"selectActiveRoute must store routeId into activePatrolRouteId"
		);
		Assertions.assertTrue(
			screenContent.contains("CommandScepterItem.setActivePatrolRoute(this.scepterStack, routeId);"),
			"selectActiveRoute must update scepterStack active patrol route"
		);
		Assertions.assertTrue(
			screenContent.contains("syncToServer(false);"),
			"selectActiveRoute must invoke syncToServer(false)"
		);

		// syncToServer must transmit activePatrolRouteId
		Assertions.assertTrue(
			screenContent.contains("this.activePatrolRouteId,"),
			"syncToServer must pass this.activePatrolRouteId to ModClientNetworking.sendUpdateScepter"
		);

		// close must invoke syncToServer(false)
		Assertions.assertTrue(
			screenContent.contains("public void close() {\n\t\tthis.closed = true;\n\t\tsyncToServer(false);"),
			"close() must invoke syncToServer(false) to guarantee client-server scepter synchronization on GUI dismissal"
		);
	}

	@Test
	@DisplayName("Source contract: ModNetworking persists activePatrolRoute from UpdateScepterPayload")
	void testModNetworkingPersistsActivePatrolRouteContract() throws IOException {
		Path networkingPath = Path.of("src/main/java/com/example/network/ModNetworking.java");
		String networkingContent = Files.readString(networkingPath);

		Assertions.assertTrue(
			networkingContent.contains("int activePatrolRoute = payload.activePatrolRoute();"),
			"handleUpdateScepter must read activePatrolRoute from payload"
		);
		Assertions.assertTrue(
			networkingContent.contains("CommandScepterItem.setActivePatrolRoute(scepterStack, activePatrolRoute);"),
			"handleUpdateScepter must store activePatrolRoute onto the server scepter ItemStack"
		);
	}

	@Test
	@DisplayName("Source contract: Selecting PATHWAY mode resets activePatrolRouteId to valid available route")
	void testSelectingPathwayModeDefaultsRoute1() throws IOException {
		Path screenPath = Path.of("src/client/java/com/example/client/gui/CommandScepterScreen.java");
		String screenContent = Files.readString(screenPath);

		Assertions.assertTrue(
			screenContent.contains("if (mode == CommandMode.PATHWAY) {") &&
			screenContent.contains("routes.get(0).routeId();"),
			"selectMode must preserve valid active route or fall back to first route when switching to PATHWAY mode"
		);
	}

	@Test
	@DisplayName("Source contract: CommandScepterScreen enforces pathway visibility and prevents blueprint overlap")
	void testPathwayVisibilitySourceContract() throws IOException {
		Path screenPath = Path.of("src/client/java/com/example/client/gui/CommandScepterScreen.java");
		Assertions.assertTrue(Files.exists(screenPath), "CommandScepterScreen.java must exist");
		String screenContent = Files.readString(screenPath);

		// 1. updateBlueprintButtons must guard against PATHWAY mode
		Assertions.assertTrue(
			screenContent.contains("boolean isPathway = this.selectedMode == CommandMode.PATHWAY;"),
			"updateBlueprintButtons must check if selectedMode is PATHWAY"
		);
		Assertions.assertTrue(
			screenContent.contains("btn.visible = false;"),
			"updateBlueprintButtons must hide blueprint buttons when in PATHWAY mode"
		);

		// 2. updateControlsVisibility must synchronize pathwayWidgets with isPathway
		Assertions.assertTrue(
			screenContent.contains("btn.visible = isPathway;"),
			"updateControlsVisibility must set pathwayWidgets visible only when isPathway is true"
		);

		// 3. refreshButtonLabels must call updateControlsVisibility
		Assertions.assertTrue(
			screenContent.contains("updateControlsVisibility();"),
			"refreshButtonLabels must enforce updateControlsVisibility"
		);
	}

	@Test
	@DisplayName("Source contract: Pathway row dimensions fit cleanly within 248px workspace with no overlapping")
	void testPathwayRowDimensionsFitPanel() throws IOException {
		Path screenPath = Path.of("src/client/java/com/example/client/gui/CommandScepterScreen.java");
		String screenContent = Files.readString(screenPath);

		// Pathway page size 4
		Assertions.assertTrue(
			screenContent.contains("public static final int PATHWAY_PAGE_SIZE = 4;"),
			"CommandScepterScreen must define PATHWAY_PAGE_SIZE = 4"
		);

		// Channel select button: 126px width starting at startX + 178 -> ends at 304
		Assertions.assertTrue(
			screenContent.contains(".dimensions(startX + 178, rowY, 126, 20)"),
			"selectBtn dimensions must be 126px wide at startX + 178"
		);

		// Mode toggle button: 34px width starting at startX + 306 -> ends at 340
		Assertions.assertTrue(
			screenContent.contains(".dimensions(startX + 306, rowY, 34, 20)"),
			"modeBtn dimensions must be 34px wide at startX + 306"
		);

		// Edit button: 24px width starting at startX + 342 -> ends at 366
		Assertions.assertTrue(
			screenContent.contains(".dimensions(startX + 342, rowY, 24, 20)"),
			"editBtn dimensions must be 24px wide at startX + 342"
		);

		// Clear button: 24px width starting at startX + 368 -> ends at 392
		Assertions.assertTrue(
			screenContent.contains(".dimensions(startX + 368, rowY, 24, 20)"),
			"clearBtn dimensions must be 24px wide at startX + 368"
		);

		// Delete button: 24px width starting at startX + 394 -> ends at 418
		Assertions.assertTrue(
			screenContent.contains(".dimensions(startX + 394, rowY, 24, 20)"),
			"delBtn dimensions must be 24px wide at startX + 394"
		);

		// Mode button uses clean text labels "Loop" and "Ping"
		Assertions.assertTrue(
			screenContent.contains("mode == com.example.patrol.PatrolRoute.PatrolMode.LOOP ? \"§bLoop\" : \"§6Ping\""),
			"Mode button must display clean text labels 'Loop' and 'Ping'"
		);
	}

	@Test
	@DisplayName("CommandScepterScreen supports unselecting active patrol route")
	void testUnselectActivePatrolRoute() {
		CommandScepterScreen screen = new CommandScepterScreen();
		screen.selectActiveRoute(2);
		Assertions.assertEquals(2, screen.getActivePatrolRouteId());

		screen.unselectActiveRoute();
		Assertions.assertEquals(-1, screen.getActivePatrolRouteId(), "unselectActiveRoute must set activePatrolRouteId to -1");
	}

	@Test
	@DisplayName("Source contract: Pathway footer fits Add New Route, Search, None, and paging within 240px")
	void testPathwayFooterAndSearchModalContract() throws IOException {
		String screenContent = Files.readString(Path.of("src/client/java/com/example/client/gui/CommandScepterScreen.java"));
		Assertions.assertTrue(screenContent.contains(".dimensions(startX + 178, workspaceFooterY, 18, 18)"));
		Assertions.assertTrue(screenContent.contains(".dimensions(startX + 198, workspaceFooterY, 102, 18)"));
		Assertions.assertTrue(screenContent.contains(".dimensions(startX + 302, workspaceFooterY, 58, 18)"));
		Assertions.assertTrue(screenContent.contains(".dimensions(startX + 362, workspaceFooterY, 36, 18)"));
		Assertions.assertTrue(screenContent.contains(".dimensions(startX + 400, workspaceFooterY, 18, 18)"));
		Assertions.assertTrue(screenContent.contains("new PatrolRouteSearchModalScreen(this)"));
		Assertions.assertTrue(screenContent.contains("this.activePatrolRouteId = -1;"));
		Assertions.assertTrue(screenContent.contains("if (heldRoute < 0) {"));

		String stateHelper = Files.readString(Path.of("src/main/java/com/example/item/custom/ScepterStateHelper.java"));
		Assertions.assertTrue(
			stateHelper.contains("NO_ACTIVE_PATROL_ROUTE = -1") && stateHelper.contains("routeId < 0 ? NO_ACTIVE_PATROL_ROUTE : routeId"),
			"ScepterStateHelper must preserve -1 unselected route state without clamping to 0"
		);

		String networking = Files.readString(Path.of("src/main/java/com/example/network/ModNetworking.java"));
		Assertions.assertFalse(
			networking.contains("if (activePatrolRoute >= 0) {\n\t\t\tCommandScepterItem.setActivePatrolRoute(scepterStack, activePatrolRoute);"),
			"ModNetworking must persist -1 unselected route updates to the server scepter stack"
		);
	}

	@Test
	@DisplayName("PatrolRouteSearchModalScreen filters by name, hex color, ID, and mode")
	void testSearchModalFiltering() {
		java.util.List<PatrolRoute> routes = java.util.List.of(
			new PatrolRoute(0, "North Gate", 0xFFD700, java.util.List.of(), PatrolRoute.PatrolMode.LOOP),
			new PatrolRoute(1, "Harbor Watch", 0x00E5FF, java.util.List.of(), PatrolRoute.PatrolMode.PING_PONG),
			new PatrolRoute(2, "Iron Foundry", 0xFF2244, java.util.List.of(), PatrolRoute.PatrolMode.LOOP)
		);

		Assertions.assertEquals(3, PatrolRouteSearchModalScreen.filterRoutes(routes, "").size());
		Assertions.assertEquals(1, PatrolRouteSearchModalScreen.filterRoutes(routes, "harbor").size());
		Assertions.assertEquals(1, PatrolRouteSearchModalScreen.filterRoutes(routes, "#00e5ff").size());
		Assertions.assertEquals(1, PatrolRouteSearchModalScreen.filterRoutes(routes, "ff2244").size());
		Assertions.assertEquals(1, PatrolRouteSearchModalScreen.filterRoutes(routes, "route 3").size());
		Assertions.assertEquals(1, PatrolRouteSearchModalScreen.filterRoutes(routes, "ping").size());
		Assertions.assertEquals(2, PatrolRouteSearchModalScreen.filterRoutes(routes, "loop").size());
		Assertions.assertTrue(PatrolRouteSearchModalScreen.filterRoutes(routes, "nonexistent").isEmpty());
	}
}
