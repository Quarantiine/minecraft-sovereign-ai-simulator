package com.example.client.gui;

import com.example.marketplace.MarketplaceModels;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

/**
 * Unit and layout contract tests for {@link FeedTabDropdownWidget}, {@link MarketplaceScreen},
 * and {@link Blueprint3DPreviewWidget} responsiveness and placeholder containment.
 */
public class MarketplaceScreenLayoutTest {

	private static final Path MARKETPLACE_SCREEN_PATH = Path.of(
		"src/client/java/com/example/client/gui/MarketplaceScreen.java"
	);
	private static final Path PREVIEW_WIDGET_PATH = Path.of(
		"src/client/java/com/example/client/gui/Blueprint3DPreviewWidget.java"
	);
	private static final Path CREATOR_PROFILE_SCREEN_PATH = Path.of(
		"src/client/java/com/example/client/gui/CreatorProfileScreen.java"
	);
	private static final Path CREATOR_PROFILE_EDIT_SCREEN_PATH = Path.of(
		"src/client/java/com/example/client/gui/CreatorProfileEditScreen.java"
	);
	private static final Path PUBLISH_MODAL_SCREEN_PATH = Path.of(
		"src/client/java/com/example/client/gui/MarketplacePublishModalScreen.java"
	);
	private static final Path REPORT_MODAL_SCREEN_PATH = Path.of(
		"src/client/java/com/example/client/gui/MarketplaceReportModalScreen.java"
	);
	private static final Path REQUIRED_MODS_MODAL_SCREEN_PATH = Path.of(
		"src/client/java/com/example/client/gui/RequiredModsModalScreen.java"
	);

	@Test
	@DisplayName("FeedTabDropdownWidget handles toggle, outside click, ESC, hover bounds, and row selection")
	void testFeedTabDropdownStateTransitions() {
		List<MarketplaceModels.FeedTab> callbacks = new ArrayList<>();
		FeedTabDropdownWidget dropdown = new FeedTabDropdownWidget(
			10, 29, 156, 17,
			MarketplaceModels.FeedTab.TRENDING,
			callbacks::add
		);

		Assertions.assertEquals(MarketplaceModels.FeedTab.TRENDING, dropdown.getSelectedTab());
		Assertions.assertFalse(dropdown.isExpanded());
		Assertions.assertTrue(dropdown.isButtonHovered(20, 35));
		Assertions.assertFalse(dropdown.isButtonHovered(200, 35));
		Assertions.assertFalse(dropdown.mouseScrolled(20, 35, 1.0));

		// Left-click button opens dropdown
		Assertions.assertTrue(dropdown.mouseClicked(20, 35, GLFW.GLFW_MOUSE_BUTTON_1));
		Assertions.assertTrue(dropdown.isExpanded());
		Assertions.assertTrue(dropdown.mouseScrolled(20, 35, 1.0));

		// ESC closes dropdown
		Assertions.assertTrue(dropdown.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0));
		Assertions.assertFalse(dropdown.isExpanded());

		// Re-open and click outside closes without firing callback
		Assertions.assertTrue(dropdown.mouseClicked(20, 35, GLFW.GLFW_MOUSE_BUTTON_1));
		Assertions.assertTrue(dropdown.isExpanded());
		Assertions.assertTrue(dropdown.mouseClicked(300, 200, GLFW.GLFW_MOUSE_BUTTON_1));
		Assertions.assertFalse(dropdown.isExpanded());
		Assertions.assertTrue(callbacks.isEmpty());

		// Select every FeedTab row and verify callback + state update
		MarketplaceModels.FeedTab[] tabs = MarketplaceModels.FeedTab.values();
		int listY = 29 + 17 + 2 + 3; // y + height + 2 + PADDING_Y
		for (int i = 0; i < tabs.length; i++) {
			Assertions.assertTrue(dropdown.mouseClicked(20, 35, GLFW.GLFW_MOUSE_BUTTON_1));
			Assertions.assertTrue(dropdown.isExpanded());
			Assertions.assertTrue(dropdown.mouseClicked(20, listY + i * 16 + 4, GLFW.GLFW_MOUSE_BUTTON_1));
			Assertions.assertFalse(dropdown.isExpanded());
			Assertions.assertEquals(tabs[i], dropdown.getSelectedTab());
		}
		Assertions.assertEquals(List.of(tabs), callbacks);
	}

	@Test
	@DisplayName("MarketplaceScreen uses FeedTabDropdownWidget and wraps/scissors placeholder text inside panes")
	void testMarketplaceScreenUsesDropdownAndClampsPlaceholders() throws IOException {
		String screenSrc = Files.readString(MARKETPLACE_SCREEN_PATH, StandardCharsets.UTF_8);

		Assertions.assertTrue(
			screenSrc.contains("private FeedTabDropdownWidget feedDropdown;"),
			"MarketplaceScreen must use FeedTabDropdownWidget for feed selection"
		);
		Assertions.assertFalse(
			screenSrc.contains("tabButtons"),
			"MarketplaceScreen must not use side-by-side tabButtons row"
		);
		Assertions.assertTrue(
			screenSrc.contains("this.feedDropdown = new FeedTabDropdownWidget("),
			"MarketplaceScreen must instantiate FeedTabDropdownWidget"
		);
		Assertions.assertTrue(
			screenSrc.contains("this.feedDropdown.renderOverlay("),
			"MarketplaceScreen must render feedDropdown overlay on top Z-layer"
		);
		Assertions.assertTrue(
			screenSrc.contains("drawWrappedCenteredText(")
				&& screenSrc.contains("textRenderer.wrapLines(")
				&& screenSrc.contains("context.enableScissor(")
				&& screenSrc.contains("context.disableScissor()"),
			"MarketplaceScreen must wrap and scissor placeholder text within modal bounds"
		);
		Assertions.assertTrue(
			screenSrc.contains("int bannerW = 258;")
				&& screenSrc.contains("int bannerMaxW = bannerW - 12;")
				&& screenSrc.contains("winX + 10, winY + 50, 156, 16")
				&& screenSrc.contains("renderNotifDropdownOverlay("),
			"MarketplaceScreen must place Search above blueprints, clamp status banner, and render notification dropdown on top Z-layer"
		);
	}

	@Test
	@DisplayName("Blueprint3DPreviewWidget wraps and scissors placeholder text inside viewport bounds")
	void testPreviewWidgetWrapsAndScissorsEmptyMessage() throws IOException {
		String previewSrc = Files.readString(PREVIEW_WIDGET_PATH, StandardCharsets.UTF_8);

		Assertions.assertTrue(
			previewSrc.contains("textRenderer.wrapLines(Text.literal(this.emptyMessage), maxTextW)"),
			"Blueprint3DPreviewWidget must wrap emptyMessage within viewport width"
		);
		Assertions.assertTrue(
			previewSrc.contains("context.enableScissor(vpX + 2, vpY + 20, vpX + vpW - 2, vpY + vpH - 2)")
				&& previewSrc.contains("context.disableScissor()"),
			"Blueprint3DPreviewWidget must scissor emptyMessage inside the 3D viewport below the toolbar"
		);
	}

	@Test
	@DisplayName("CreatorProfileScreen uses All Builds by Builder heading, empty placeholder, and overlap guards")
	void testCreatorProfileScreenLayoutAndEmptyPlaceholder() throws IOException {
		String profileSrc = Files.readString(CREATOR_PROFILE_SCREEN_PATH, StandardCharsets.UTF_8);

		Assertions.assertTrue(
			profileSrc.contains("\"§bAll Builds by Builder:\""),
			"CreatorProfileScreen must display 'All Builds by Builder:' heading"
		);
		Assertions.assertFalse(
			profileSrc.contains("\"§bAll Builds by \" + this.profile.username()"),
			"Old per-username 'All Builds by <user>' heading must be replaced"
		);
		Assertions.assertTrue(
			profileSrc.contains("if (all.isEmpty())")
				&& profileSrc.contains("No published builds yet")
				&& profileSrc.contains("drawWrappedCenteredText("),
			"CreatorProfileScreen must render a wrapped/scissored placeholder when All Builds by Builder is empty"
		);
		Assertions.assertTrue(
			profileSrc.contains("int maxHeaderW = Math.max(40, (WINDOW_WIDTH - 32) - statsW);")
				&& profileSrc.contains("int maxTitleW = Math.max(40, rowW - rightReserved);"),
			"CreatorProfileScreen must trim username and build titles so they never overlap stats"
		);
		String compactProfileSrc = profileSrc.replaceAll("\\s+", " ");
		Assertions.assertTrue(
			compactProfileSrc.contains("context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(\"§7Page \" + (this.buildPage + 1) + \"/\" + totalPages), winX + 69"),
			"CreatorProfileScreen must center Page readout between prev/next pagination buttons"
		);
	}

	@Test
	@DisplayName("CreatorProfileEditScreen prevents 2-column label overlap, handles empty pins, and isolates statusText")
	void testCreatorProfileEditScreenLayoutContracts() throws IOException {
		String editSrc = Files.readString(CREATOR_PROFILE_EDIT_SCREEN_PATH, StandardCharsets.UTF_8);

		Assertions.assertTrue(
			editSrc.contains("WINDOW_WIDTH = 408") && editSrc.contains("WINDOW_HEIGHT = 282"),
			"CreatorProfileEditScreen must size modal cleanly for 2-column labels and status row"
		);
		Assertions.assertTrue(
			editSrc.contains("winX + 102 + col * 194") && editSrc.contains("if (this.textRenderer.getWidth(pLabel) > 86)"),
			"CreatorProfileEditScreen must trim social platform labels before column input fields"
		);
		Assertions.assertTrue(
			editSrc.contains("if (ownBuilds.isEmpty())") && editSrc.contains("No published builds available to pin yet"),
			"CreatorProfileEditScreen must show a placeholder when the builder has no builds to pin"
		);
		Assertions.assertTrue(
			editSrc.contains("int statusY = winY + 228;") && editSrc.contains("context.enableScissor(statusX, winY + 226"),
			"CreatorProfileEditScreen must render wrapped/scissored statusText above Cancel/Save buttons"
		);
		Assertions.assertTrue(
			editSrc.contains("openPinPicker()") && editSrc.contains("CreatorPinBuildsModalScreen")
				&& editSrc.contains("captureDraftInputs()") && !editSrc.contains("Math.min(6, ownBuilds.size())"),
			"CreatorProfileEditScreen must use the 3-slot strip + dedicated picker modal without the 6-build cap and preserve unsaved bio/handles"
		);
		String pickerSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/CreatorPinBuildsModalScreen.java"), StandardCharsets.UTF_8);
		Assertions.assertTrue(
			pickerSrc.contains("BundleDropdownWidget") && pickerSrc.contains("SortMode")
				&& pickerSrc.contains("movePin(") && pickerSrc.contains("renderOverlay(")
				&& pickerSrc.contains("protected void applyBlur(float delta)"),
			"CreatorPinBuildsModalScreen must support folder filtering, sorting, pin reordering, overlay rendering, and unblurred rendering"
		);
	}

	@Test
	@DisplayName("Publish and Report modals clamp pills, stats, and status messages inside modal bounds")
	void testPublishAndReportModalLayoutContracts() throws IOException {
		String publishSrc = Files.readString(PUBLISH_MODAL_SCREEN_PATH, StandardCharsets.UTF_8);
		String reportSrc = Files.readString(REPORT_MODAL_SCREEN_PATH, StandardCharsets.UTF_8);

		Assertions.assertTrue(
			publishSrc.contains("maxPillW") && publishSrc.contains("if (px + w > maxRight) break;"),
			"MarketplacePublishModalScreen must bound extra tag pills within modal width"
		);
		Assertions.assertTrue(
			publishSrc.contains("this.textRenderer.wrapLines(Text.literal(this.statusText), statusW)")
				&& publishSrc.contains("context.enableScissor(statusX, winY + 246"),
			"MarketplacePublishModalScreen must wrap and scissor statusText"
		);
		Assertions.assertTrue(
			reportSrc.contains("this.textRenderer.wrapLines(Text.literal(this.statusText), statusW)")
				&& reportSrc.contains("context.enableScissor(statusX, winY + 121"),
			"MarketplaceReportModalScreen must wrap and scissor statusText"
		);
	}

	@Test
	@DisplayName("Marketplace modded filter defaults to All, gates missing-mod imports, and provides RequiredModsModalScreen")
	void testModdedFilterDefaultsGatingAndRequiredModsModal() throws IOException {
		String screenSrc = Files.readString(MARKETPLACE_SCREEN_PATH, StandardCharsets.UTF_8);
		String publishSrc = Files.readString(PUBLISH_MODAL_SCREEN_PATH, StandardCharsets.UTF_8);
		String modsModalSrc = Files.readString(REQUIRED_MODS_MODAL_SCREEN_PATH, StandardCharsets.UTF_8);

		Assertions.assertTrue(
			screenSrc.contains("private MarketplaceModels.ModdedFilter moddedFilter = MarketplaceModels.ModdedFilter.ALL;"),
			"MarketplaceScreen must default moddedFilter to ALL"
		);
		Assertions.assertTrue(
			screenSrc.contains("winX + 174, winY + 29, 258, 17")
				&& screenSrc.contains("winX + 10, winY + 69, 156, 15"),
			"CategoryDropdown (Row 2 right) and ModdedFilter button (under Search) must sit cleanly without overlap"
		);
		Assertions.assertTrue(
			screenSrc.contains("hasSelectedMissingRequirements()")
				&& screenSrc.contains("this.importBtn.active = false;")
				&& screenSrc.contains("openRequiredModsModal()"),
			"MarketplaceScreen must lock importBtn when required mods/blocks are missing and open RequiredModsModalScreen"
		);

		Assertions.assertTrue(
			publishSrc.contains("BlueprintJsonCodec.stripRestrictedBlocks(this.blueprint)")
				&& !publishSrc.contains("stripNonVanillaBlocks"),
			"MarketplacePublishModalScreen must strip only restricted blocks and never strip modded blocks"
		);
		Assertions.assertTrue(
			publishSrc.contains("Auto-Modded:") && publishSrc.contains("hasModdedBlockEntities()"),
			"MarketplacePublishModalScreen must display automatic modded detection banner"
		);

		Assertions.assertTrue(
			modsModalSrc.contains("ConfirmLinkScreen.open(")
				&& modsModalSrc.contains("MarketplaceModCompat.buildModrinthUrl(")
				&& modsModalSrc.contains("MarketplaceModCompat.buildCurseForgeUrl(")
				&& modsModalSrc.contains("isKnownNonDownloadableNamespace("),
			"RequiredModsModalScreen must open safe Modrinth/CurseForge URLs via ConfirmLinkScreen and guard script namespaces"
		);
	}

	@Test
	@DisplayName("Notification filter uses non-overlapping dropdown, self-reports are blocked, and Save Local + sbm_ publish locks hold")
	void testNotifDropdownSelfReportAndSaveLocalContracts() throws IOException {
		String screenSrc = Files.readString(MARKETPLACE_SCREEN_PATH, StandardCharsets.UTF_8);
		String publishSrc = Files.readString(PUBLISH_MODAL_SCREEN_PATH, StandardCharsets.UTF_8);
		String reportSrc = Files.readString(REPORT_MODAL_SCREEN_PATH, StandardCharsets.UTF_8);
		String explorerSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/BlueprintExplorerScreen.java"), StandardCharsets.UTF_8);
		String saveChoiceSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/BlueprintSaveChoiceModalScreen.java"), StandardCharsets.UTF_8);

		// Notification filter dropdown defaults to ALL and replaces overlapping pill buttons
		Assertions.assertTrue(
			screenSrc.contains("private MarketplaceModels.NotificationFilter notifFilter = MarketplaceModels.NotificationFilter.ALL;")
				&& screenSrc.contains("renderNotifFilterMenu(")
				&& !screenSrc.contains("drawNotifFilterPill("),
			"MarketplaceScreen must use the non-overlapping notification filter dropdown defaulting to ALL"
		);

		// Self-report guards across MarketplaceScreen and MarketplaceReportModalScreen
		Assertions.assertTrue(
			screenSrc.contains("!isOwnBlueprint(this.selectedSummary)") && screenSrc.contains("if (isOwnBlueprint(this.selectedSummary))"),
			"MarketplaceScreen must hide and guard reportBtn on player's own blueprints"
		);
		Assertions.assertTrue(
			reportSrc.contains("isSelfReportTarget()") && !reportSrc.isEmpty(),
			"MarketplaceReportModalScreen must reject reporting own profile or own blueprint"
		);

		// Creator / UUID multi-token search helper
		Assertions.assertTrue(MarketplaceScreen.matchesSearchTokens("Medieval Castle Quarantiine 550e8400-e29b-41d4-a716-446655440000", "quarantiine castle"));
		Assertions.assertTrue(MarketplaceScreen.matchesSearchTokens("Quarantiine 550e8400-e29b-41d4-a716-446655440000", "550e8400e29b41d4a716446655440000"));
		Assertions.assertFalse(MarketplaceScreen.matchesSearchTokens("Medieval Castle Alex", "bob"));

		// Save Local label + Marketplace download (sbm_*) publish block + remix copy prefix
		Assertions.assertTrue(explorerSrc.contains("💾 Save Local") && !explorerSrc.contains("📤 Export"));
		Assertions.assertTrue(explorerSrc.contains("isMarketplaceImportId(") && publishSrc.contains("isMarketplaceImportId("));
		Assertions.assertTrue(saveChoiceSrc.contains("\"sbm_remix_\""));
	}

	@Test
	@DisplayName("3D block hover tooltip, auto-select #1 feed reset, standing meter, and notification delete contracts")
	void testHoverTooltipsAutoSelectStandingAndNotifDelete() throws IOException {
		String screenSrc = Files.readString(MARKETPLACE_SCREEN_PATH, StandardCharsets.UTF_8);
		String explorerSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/BlueprintExplorerScreen.java"), StandardCharsets.UTF_8);
		String profileSrc = Files.readString(CREATOR_PROFILE_SCREEN_PATH, StandardCharsets.UTF_8);
		String detailSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/NotificationDetailScreen.java"), StandardCharsets.UTF_8);

		Assertions.assertTrue(
			screenSrc.contains("pickHoveredBlockState(") && screenSrc.contains("buildBlockHoverTooltip("),
			"MarketplaceScreen must display block hover tooltips inside the 3D preview"
		);
		Assertions.assertTrue(
			explorerSrc.contains("pickHoveredQuad(") && explorerSrc.contains("buildBlockHoverTooltip("),
			"BlueprintExplorerScreen must display block hover tooltips inside the 3D preview"
		);
		Assertions.assertTrue(
			screenSrc.contains("applyFeedSelectionAfterLoad()") && screenSrc.contains("feedRequestSeqId"),
			"MarketplaceScreen must auto-select #1 build on filter/feed/search updates with sequence guarding"
		);
		Assertions.assertTrue(
			profileSrc.contains("refreshOwnStanding()") && profileSrc.contains("this.ownStanding"),
			"CreatorProfileScreen must display own account standing/strike tier"
		);
		Assertions.assertTrue(
			detailSrc.contains("this.notification.canDelete()") && detailSrc.contains("deleteNotification("),
			"NotificationDetailScreen must gate personal notification deletion with canDelete()"
		);
	}

	@Test
	@DisplayName("MarketplaceScreen unwraps stacked Marketplace parents and closes cleanly on first Close/X click")
	void testMarketplaceScreenSingleClickCloseAndNoDuplicateStacking() throws IOException {
		net.minecraft.client.gui.screen.Screen dummyRoot = new net.minecraft.client.gui.screen.Screen(
			net.minecraft.text.Text.literal("Root")
		) {};
		MarketplaceScreen market1 = new MarketplaceScreen(null, dummyRoot);
		Assertions.assertSame(dummyRoot, market1.getParentScreen());

		CreatorProfileScreen profile = new CreatorProfileScreen(market1, null, "11111111-1111-1111-1111-111111111111");
		NotificationDetailScreen notif = new NotificationDetailScreen(market1, null, null);
		CreatorProfileScreen nestedProfile = new CreatorProfileScreen(notif, null, "22222222-2222-2222-2222-222222222222");

		// Even if constructed from another MarketplaceScreen, CreatorProfileScreen, or NotificationDetailScreen,
		// MarketplaceScreen must unwrap back to the single root parent so Close / Esc exits in 1 step.
		Assertions.assertSame(dummyRoot, new MarketplaceScreen(null, market1).getParentScreen());
		Assertions.assertSame(dummyRoot, new MarketplaceScreen(null, profile).getParentScreen());
		Assertions.assertSame(dummyRoot, new MarketplaceScreen(null, notif).getParentScreen());
		Assertions.assertSame(dummyRoot, new MarketplaceScreen(null, nestedProfile).getParentScreen());

		String screenSrc = Files.readString(MARKETPLACE_SCREEN_PATH, StandardCharsets.UTF_8);
		String profileSrc = Files.readString(CREATOR_PROFILE_SCREEN_PATH, StandardCharsets.UTF_8);
		Assertions.assertTrue(
			screenSrc.contains("topCloseBtn.isMouseOver(mouseX, mouseY)")
				&& screenSrc.contains("closeBtn.isMouseOver(mouseX, mouseY)")
				&& screenSrc.contains("unwrapNonMarketplaceParent("),
			"MarketplaceScreen must honor Close/X on the first click even when dropdowns are open and unwrap stacked parents"
		);
		Assertions.assertTrue(
			profileSrc.contains("findAncestorMarketplaceScreen()")
				&& profileSrc.contains("existingMarket.focusExternalBlueprint(summary);"),
			"CreatorProfileScreen must reuse ancestor MarketplaceScreen when opening a build"
		);

		// Notification Refresh (↻) & Profile sign-in contracts + edge-case guards
		Assertions.assertTrue(
			screenSrc.contains("handleNotifRefreshClicked()")
				&& screenSrc.contains("triggerSignInForPersonalNotifications(this.notifFilter != MarketplaceModels.NotificationFilter.PERSONAL)")
				&& screenSrc.contains("click ↻ or Profile to sign in")
				&& screenSrc.contains("Refresh & Sign In"),
			"MarketplaceScreen notification Refresh button must trigger sign-in when unauthenticated and preserve public fallback"
		);
		Assertions.assertTrue(
			screenSrc.contains("if (this.activeTab == MarketplaceModels.FeedTab.FOLLOWING)")
				&& screenSrc.contains("updateProfileStatusButton();\n\t\t\t});"),
			"MarketplaceScreen must sync Profile button standing and FOLLOWING feed right after notification sign-in/refresh"
		);
		Assertions.assertTrue(
			profileSrc.contains("needsOwnSignInFirst")
				&& profileSrc.contains("formatFetchErrorMessage(err)"),
			"CreatorProfileScreen must finish own-profile authentication before querying creator record and surface auth errors cleanly"
		);
	}

	@Test
	@DisplayName("Profile exposes separate Archive and Delete buttons with crisp unblurred modals")
	void testSeparateArchiveAndDeleteModalsAreCrispAndUnblurred() throws IOException {
		String profileSrc = Files.readString(CREATOR_PROFILE_SCREEN_PATH, StandardCharsets.UTF_8);
		String archiveModalSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/CreatorBlueprintArchiveModalScreen.java"), StandardCharsets.UTF_8);
		String deleteModalSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/CreatorBlueprintDeleteModalScreen.java"), StandardCharsets.UTF_8);
		String saveChoiceSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/BlueprintSaveChoiceModalScreen.java"), StandardCharsets.UTF_8);
		String apiClientSrc = Files.readString(Path.of("src/client/java/com/example/client/marketplace/MarketplaceApiClient.java"), StandardCharsets.UTF_8);

		Assertions.assertTrue(
			profileSrc.contains("buildArchiveButtons")
				&& profileSrc.contains("archiveOwnBuild(build)")
				&& profileSrc.contains("deleteOwnBuild(build)")
				&& profileSrc.contains("new CreatorBlueprintArchiveModalScreen(")
				&& profileSrc.contains("new CreatorBlueprintDeleteModalScreen("),
			"CreatorProfileScreen must wire separate Archive and Delete buttons to dedicated modals"
		);
		Assertions.assertTrue(
			archiveModalSrc.contains("protected void applyBlur(float delta)")
				&& archiveModalSrc.contains("public void renderBackground(")
				&& !archiveModalSrc.contains("this.renderBackground("),
			"CreatorBlueprintArchiveModalScreen must suppress MC 1.21 blur and redundant renderBackground calls"
		);
		Assertions.assertTrue(
			deleteModalSrc.contains("protected void applyBlur(float delta)")
				&& deleteModalSrc.contains("public void renderBackground(")
				&& !deleteModalSrc.contains("this.renderBackground(")
				&& !deleteModalSrc.contains("Action.ARCHIVE_TOGGLE"),
			"CreatorBlueprintDeleteModalScreen must be delete-only, unblurred, and crisp"
		);
		Assertions.assertTrue(
			saveChoiceSrc.contains("protected void applyBlur(float delta)")
				&& saveChoiceSrc.contains("public void renderBackground("),
			"BlueprintSaveChoiceModalScreen must suppress MC 1.21 blur"
		);
		String profileEditSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/CreatorProfileEditScreen.java"), StandardCharsets.UTF_8);

		Assertions.assertTrue(
			apiClientSrc.contains("resolveOptionalBearer(")
				&& apiClientSrc.contains("boolean ownProfile = this.auth.isOwnProfileUuid(uuid);")
				&& apiClientSrc.contains("resolveOptionalBearer(ownProfile)")
				&& apiClientSrc.contains("invalidateCreatorProfile("),
			"MarketplaceApiClient must pass optional bearer token on own profile and blueprint fetches and clear pre-auth profile cache on sign-in"
		);
		Assertions.assertTrue(
			profileEditSrc.contains("getPinnableBuilds()")
				&& profileEditSrc.contains("renderBackground(DrawContext"),
			"CreatorProfileEditScreen must exclude archived builds from pins and suppress blurred backgrounds"
		);
		Assertions.assertTrue(
			profileSrc.contains("buildActionInFlight"),
			"CreatorProfileScreen must guard overlapping archive/delete requests with buildActionInFlight"
		);
		String marketSrc = Files.readString(MARKETPLACE_SCREEN_PATH, StandardCharsets.UTF_8);
		String foldersModalSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/CreatorFoldersModalScreen.java"), StandardCharsets.UTF_8);
		String cacheSrc = Files.readString(Path.of("src/client/java/com/example/client/marketplace/MarketplaceSessionCache.java"), StandardCharsets.UTF_8);
		Assertions.assertTrue(
			marketSrc.contains("explicitExternalSelection")
				&& marketSrc.contains("isBlueprintHiddenFromFeeds(")
				&& marketSrc.contains("isBlueprintDeletedInSession(")
				&& apiClientSrc.contains("getActiveEdgeCacheBustSeq()"),
			"MarketplaceScreen must clear archived/deleted selection unless explicitly focused from external link and bypass CDN edge cache after own catalog mutations"
		);
		Assertions.assertTrue(
			foldersModalSrc.contains("getFilteredBundles()")
				&& foldersModalSrc.contains("Search folders...")
				&& foldersModalSrc.contains("rebuildFolderRowWidgets(")
				&& foldersModalSrc.contains("this.setFocused(this.renameField)"),
			"CreatorFoldersModalScreen must provide a live-filtering folder search bar without losing focus"
		);
		Assertions.assertTrue(
			cacheSrc.contains("countPublicBuilds("),
			"MarketplaceSessionCache must compute public build counts excluding archived blueprints"
		);
	}

	@Test
	@DisplayName("MarketplaceScreen exposes Info button + scrollable popup with unpruned title, description & metadata")
	void testInfoButtonAndPopupOverlay() throws IOException {
		String screenSrc = Files.readString(MARKETPLACE_SCREEN_PATH, StandardCharsets.UTF_8);

		Assertions.assertTrue(
			screenSrc.contains("private ButtonWidget infoBtn;")
				&& screenSrc.contains("§bℹ Info")
				&& screenSrc.contains("§b✕ Info")
				&& screenSrc.contains("renderInfoOverlay(")
				&& screenSrc.contains("handleInfoMouseClicked(")
				&& screenSrc.contains("renderViewportOverlayScrollbarAndFooter("),
			"MarketplaceScreen must expose the Info button and scrollable viewport popup overlay"
		);
		Assertions.assertTrue(
			screenSrc.contains("this.showInfoOverlay = false;")
				&& screenSrc.contains("this.showBomOverlay = false;")
				&& screenSrc.contains("!this.showInfoOverlay"),
			"Info and BOM overlays must be mutually exclusive and suppress 3D hover tooltips when open"
		);

		String fullTitle = "Grand Sovereign Ironworks Keep With Portcullis Gatehouse And Watchtower Ramparts (Unpruned 100ch)";
		String multiParaDesc = "First paragraph explaining the entrance gatehouse.\n\nSecond paragraph detailing storage & towers.";
		MarketplaceModels.BlueprintSummary summary = new MarketplaceModels.BlueprintSummary(
			"quarantiine-ironworks-1",
			fullTitle,
			multiParaDesc,
			"fortress",
			List.of("redstone", "survival"),
			15, 12, 18, 420,
			List.of(),
			42,
			"1.21",
			false,
			"00000000-0000-0000-0000-000000000001",
			"Quarantiine",
			true,
			true,
			"2026-12-13T00:00:00Z",
			null,
			true,
			List.of(new MarketplaceModels.RequiredMod("create", "Create", "")),
			24,
			"bundle-1",
			"Village Builds",
			"abc123"
		);

		List<MarketplaceScreen.InfoSectionEntry> entries = MarketplaceScreen.buildBlueprintInfoEntries(summary, null);
		List<String> lines = entries.stream().map(MarketplaceScreen.InfoSectionEntry::text).toList();
		Assertions.assertTrue(lines.stream().anyMatch(s -> s.contains(fullTitle)), "Info popup must include full unpruned title");
		Assertions.assertTrue(lines.stream().anyMatch(s -> s.contains("entrance gatehouse")), "Info popup must include first description paragraph");
		Assertions.assertTrue(lines.stream().anyMatch(s -> s.contains("storage & towers")), "Info popup must include second description paragraph");
		Assertions.assertTrue(lines.stream().anyMatch(s -> s.contains("Quarantiine") && s.contains("Mod Founder")), "Info popup must include author badge");
		Assertions.assertTrue(lines.stream().anyMatch(s -> s.contains("Village Builds")), "Info popup must include bundle/folder");
		Assertions.assertTrue(lines.stream().anyMatch(s -> s.contains("Create")), "Info popup must include required mods");

		MarketplaceModels.BlueprintSummary blankDesc = new MarketplaceModels.BlueprintSummary(
			"id-2", "Short Build", "   ", "housing", List.of(),
			5, 5, 5, 50, List.of(), 0, "1.21", false,
			"00000000-0000-0000-0000-000000000002", "Builder", false, false,
			"2026-12-13T00:00:00Z", null, false, List.of(), 0, "", "", "def456"
		);
		List<MarketplaceScreen.InfoSectionEntry> blankEntries = MarketplaceScreen.buildBlueprintInfoEntries(blankDesc, null);
		Assertions.assertTrue(
			blankEntries.stream().anyMatch(e -> e.text().contains("No description provided.")),
			"Blank blueprint descriptions must render a clean fallback line"
		);
	}
}
