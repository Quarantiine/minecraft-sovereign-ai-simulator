package com.example.client.gui;

import com.example.blueprint.BlueprintBlock;
import com.example.blueprint.BlueprintRegistry;
import com.example.blueprint.StructureBlueprint;
import com.example.client.marketplace.MarketplaceApiClient;
import com.example.client.marketplace.MarketplaceAuthManager;
import com.example.client.marketplace.MarketplaceSessionCache;
import com.example.client.network.ModClientNetworking;
import com.example.item.custom.CommandScepterItem;
import com.example.marketplace.BlueprintFileIO;
import com.example.marketplace.BlueprintJsonCodec;
import com.example.marketplace.MarketplaceCategoryRegistry;
import com.example.marketplace.MarketplaceConfig;
import com.example.marketplace.MarketplaceModels;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.block.Block;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ConfirmLinkScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

/**
 * Sovereign Blueprint Marketplace (SBM) primary browser screen.
 *
 * <p>
 * Supports paginated discovery feeds ({@code Trending}, {@code Newest},
 * {@code Most DL}, {@code Following}, {@code Featured}, {@code Creators},
 * {@code Local}) via a compact {@link FeedTabDropdownWidget}, searchable
 * curated
 * category dropdown filtering, lazy 3D isometric previews, unique install
 * tracking, Top Creators leaderboard, and feedback onboarding.
 */
public class MarketplaceScreen extends Screen {

	public static final int WINDOW_WIDTH = 442;
	public static final int WINDOW_HEIGHT = 274;
	private static final int FEED_PAGE_SIZE = 5;
	private static final int CREATORS_PAGE_SIZE = 7;
	private static final int BOM_ROW_HEIGHT = 14;
	private static final int BOM_VISIBLE_ROWS = 6;

	private final ItemStack scepterStack;
	private final Screen parentScreen;

	private MarketplaceModels.FeedTab activeTab = MarketplaceModels.FeedTab.TRENDING;
	private String selectedCategorySlug = "";
	private String searchQuery = "";
	private int page = 0;

	private List<MarketplaceModels.BlueprintSummary> currentItems = List.of();
	private int totalCount = 0;
	private boolean hasMore = false;
	private List<MarketplaceModels.CreatorSummary> currentCreators = List.of();
	private int creatorsTotalCount = 0;
	private boolean creatorsHasMore = false;

	private MarketplaceModels.BlueprintSummary selectedSummary = null;
	private StructureBlueprint loadedPreviewBlueprint = null;
	private long previewRequestSeqId = 0L;
	private boolean loadingFeed = false;
	private boolean offlineBanner = false;
	private String statusNotice = "";
	private boolean showBomOverlay = false;
	private List<MarketplaceModels.PaletteEntry> cachedBomEntries = List.of();
	private int bomScrollOffset = 0;
	private boolean bomScrollbarDragging = false;
	private final Set<String> pendingImportIds = new HashSet<>();

	private final Blueprint3DPreviewWidget previewWidget = new Blueprint3DPreviewWidget();
	private FeedTabDropdownWidget feedDropdown;
	private CategoryDropdownWidget categoryDropdown;
	private TextFieldWidget searchField;

	private final List<ButtonWidget> cardButtons = new ArrayList<>();
	private final List<ButtonWidget> creatorRowButtons = new ArrayList<>();
	private ButtonWidget myProfileBtn;
	private ButtonWidget prevPageBtn;
	private ButtonWidget nextPageBtn;
	private ButtonWidget feedbackBtn;
	private ButtonWidget closeBtn;
	private ButtonWidget refreshLocalBtn;

	private ButtonWidget sliceDownBtn;
	private ButtonWidget sliceResetBtn;
	private ButtonWidget sliceUpBtn;
	private ButtonWidget spinBtn;
	private ButtonWidget resetCamBtn;
	private ButtonWidget authorBtn;
	private ButtonWidget bomBtn;
	private ButtonWidget reportBtn;
	private ButtonWidget importBtn;

	public MarketplaceScreen(ItemStack scepterStack, Screen parentScreen) {
		this(scepterStack, parentScreen, null);
	}

	public MarketplaceScreen(ItemStack scepterStack, Screen parentScreen,
			MarketplaceModels.BlueprintSummary initialFocus) {
		super(Text.literal("Sovereign Blueprint Marketplace"));
		this.scepterStack = scepterStack;
		this.parentScreen = parentScreen;
		this.selectedSummary = initialFocus;
	}

	@Override
	protected void init() {
		super.init();
		this.cardButtons.clear();
		this.creatorRowButtons.clear();

		if (this.client != null && this.client.runDirectory != null) {
			MarketplaceSessionCache.getInstance().setDiskCacheDir(
					this.client.runDirectory.toPath().resolve("cache").resolve("marketplace"));
		}

		int winX = (this.width - WINDOW_WIDTH) / 2;
		int winY = (this.height - WINDOW_HEIGHT) / 2;

		// Top bar: Search + My Profile
		this.searchField = new TextFieldWidget(this.textRenderer, winX + 190, winY + 6, 152, 16, Text.literal("Search"));
		this.searchField.setPlaceholder(Text.literal("§8🔍 Search builds..."));
		this.searchField.setText(this.searchQuery);
		this.searchField.setChangedListener(q -> {
			String clean = q != null ? q : "";
			if (!clean.equals(this.searchQuery)) {
				this.searchQuery = clean;
				this.page = 0;
				loadActiveView();
			}
		});
		this.addDrawableChild(this.searchField);

		this.myProfileBtn = ButtonWidget.builder(Text.literal("§b👤 Profile"), b -> openOwnProfile())
				.dimensions(winX + 346, winY + 5, 62, 18)
				.tooltip(Tooltip.of(Text.literal("§bView your SBM Creator Profile, Pinned Builds & Social Links")))
				.build();
		this.addDrawableChild(this.myProfileBtn);

		this.addDrawableChild(ButtonWidget.builder(Text.literal("§7✕"), b -> closeScreen())
				.dimensions(winX + WINDOW_WIDTH - 24, winY + 5, 18, 18)
				.tooltip(Tooltip.of(Text.literal("Close (Esc)")))
				.build());

		// Row 2: Feed Dropdown + Searchable Curated Category Dropdown
		this.feedDropdown = new FeedTabDropdownWidget(
				winX + 10, winY + 29, 156, 17,
				this.activeTab,
				this::switchTab);

		this.categoryDropdown = new CategoryDropdownWidget(
				winX + 174, winY + 29, 258, 17,
				true,
				"🏷 ",
				this.selectedCategorySlug,
				slug -> {
					this.selectedCategorySlug = slug;
					this.page = 0;
					loadActiveView();
				});
		this.categoryDropdown.initSearchField(this.textRenderer);

		// Blueprint Mode: Left 5 Cards
		int listX = winX + 10;
		int listY = winY + 72;
		int cardW = 156;
		int cardH = 32;
		for (int i = 0; i < FEED_PAGE_SIZE; i++) {
			final int slot = i;
			ButtonWidget cb = new BlankCardButton(listX, listY + i * (cardH + 3), cardW, cardH, b -> {
				if (slot >= 0 && slot < this.currentItems.size()) {
					selectSummary(this.currentItems.get(slot));
				}
			});
			this.cardButtons.add(cb);
			this.addDrawableChild(cb);
		}

		// Top Creators Leaderboard Rows (7 rows)
		for (int i = 0; i < CREATORS_PAGE_SIZE; i++) {
			final int slot = i;
			ButtonWidget rb = new BlankCardButton(winX + 12, winY + 74 + i * 24, WINDOW_WIDTH - 24, 21, b -> {
				if (slot >= 0 && slot < this.currentCreators.size()) {
					openCreatorProfile(this.currentCreators.get(slot).uuid());
				}
			});
			this.creatorRowButtons.add(rb);
			this.addDrawableChild(rb);
		}

		// Right Pane: 3D Preview Toolbar + Detail Actions
		int vpX = winX + 174;
		int vpY = winY + 72;
		int vpW = 258;
		int vpH = 122;

		this.sliceDownBtn = ButtonWidget.builder(Text.literal("▼"), b -> this.previewWidget.stepLayer(-1))
				.dimensions(vpX + vpW - 120, vpY + 4, 16, 15).build();
		this.sliceResetBtn = ButtonWidget.builder(Text.literal("All"), b -> this.previewWidget.resetLayerSlice())
				.dimensions(vpX + vpW - 102, vpY + 4, 42, 15).build();
		this.sliceUpBtn = ButtonWidget.builder(Text.literal("▲"), b -> this.previewWidget.stepLayer(1))
				.dimensions(vpX + vpW - 58, vpY + 4, 16, 15).build();
		this.spinBtn = ButtonWidget.builder(Text.literal("⏸"), b -> this.previewWidget.toggleAutoSpin())
				.dimensions(vpX + vpW - 40, vpY + 4, 17, 15).build();
		this.resetCamBtn = ButtonWidget.builder(Text.literal("↻"), b -> this.previewWidget.resetCamera())
				.dimensions(vpX + vpW - 21, vpY + 4, 17, 15).build();
		this.addDrawableChild(this.sliceDownBtn);
		this.addDrawableChild(this.sliceResetBtn);
		this.addDrawableChild(this.sliceUpBtn);
		this.addDrawableChild(this.spinBtn);
		this.addDrawableChild(this.resetCamBtn);

		int detailY = vpY + vpH + 4; // 198
		this.authorBtn = ButtonWidget.builder(Text.literal("§b👤 Author"), b -> {
			if (this.selectedSummary != null && !this.selectedSummary.authorUuid().isBlank()) {
				openCreatorProfile(this.selectedSummary.authorUuid());
			}
		}).dimensions(vpX + 4, detailY + 3, 128, 15).build();
		this.addDrawableChild(this.authorBtn);

		this.bomBtn = ButtonWidget.builder(Text.literal("§e📋 BOM"), b -> {
			this.showBomOverlay = !this.showBomOverlay;
			this.bomScrollOffset = 0;
			this.bomScrollbarDragging = false;
			updateWidgetVisibility();
		})
				.dimensions(vpX + 4, detailY + 29, 48, 17)
				.tooltip(Tooltip.of(Text.literal("Toggle full scrollable materials list (BOM)")))
				.build();
		this.addDrawableChild(this.bomBtn);

		this.reportBtn = ButtonWidget.builder(Text.literal("§c⚑"), b -> openReportModal())
				.dimensions(vpX + 55, detailY + 29, 22, 17)
				.tooltip(Tooltip.of(Text.literal("Report inappropriate blueprint")))
				.build();
		this.addDrawableChild(this.reportBtn);

		this.importBtn = ButtonWidget.builder(Text.literal("§a📥 Add to My World"), b -> importSelectedToWorld())
				.dimensions(vpX + 80, detailY + 29, 174, 17)
				.tooltip(Tooltip.of(Text.literal("Save blueprint into your world catalog & arm on Scepter")))
				.build();
		this.addDrawableChild(this.importBtn);

		// Bottom Bar
		int botY = winY + WINDOW_HEIGHT - 24;
		this.prevPageBtn = ButtonWidget.builder(Text.literal("◀"), b -> {
			if (this.page > 0) {
				this.page--;
				loadActiveView();
			}
		}).dimensions(winX + 10, botY, 22, 18).build();
		this.nextPageBtn = ButtonWidget.builder(Text.literal("▶"), b -> {
			if ((this.activeTab == MarketplaceModels.FeedTab.TOP_CREATORS && this.creatorsHasMore)
					|| (this.activeTab != MarketplaceModels.FeedTab.TOP_CREATORS && this.hasMore)) {
				this.page++;
				loadActiveView();
			}
		}).dimensions(winX + 144, botY, 22, 18).build();
		this.addDrawableChild(this.prevPageBtn);
		this.addDrawableChild(this.nextPageBtn);

		this.refreshLocalBtn = ButtonWidget.builder(Text.literal("§e🔄 Refresh Local"), b -> loadActiveView())
				.dimensions(winX + 174, botY, 92, 18)
				.tooltip(Tooltip.of(Text.literal("Rescan .minecraft/blueprints/*.blueprint.json")))
				.build();
		this.addDrawableChild(this.refreshLocalBtn);

		this.feedbackBtn = ButtonWidget.builder(Text.literal("§b💬 Give Feedback"), b -> openFeedbackForm())
				.dimensions(winX + 270, botY, 106, 18)
				.tooltip(Tooltip.of(Text.literal("Suggest categories, report bugs, or share ideas")))
				.build();
		this.addDrawableChild(this.feedbackBtn);

		this.closeBtn = ButtonWidget.builder(Text.literal("§7Close"), b -> closeScreen())
				.dimensions(winX + 380, botY, 52, 18)
				.build();
		this.addDrawableChild(this.closeBtn);

		// On-demand category sync once per session, then load active feed
		MarketplaceApiClient.getInstance().syncCategoriesOnceIfNeeded().thenRun(() -> {
			if (this.client != null) {
				this.client.execute(() -> {
					if (this.categoryDropdown != null) {
						this.categoryDropdown.setSelectedSlug(this.selectedCategorySlug);
					}
				});
			}
		});
		loadActiveView();
	}

	private void switchTab(MarketplaceModels.FeedTab tab) {
		this.activeTab = tab;
		this.page = 0;
		this.showBomOverlay = false;
		if (this.feedDropdown != null) {
			this.feedDropdown.setSelectedTab(tab);
		}
		if (tab == MarketplaceModels.FeedTab.TOP_CREATORS && this.categoryDropdown != null) {
			this.categoryDropdown.close();
		}
		loadActiveView();
	}

	private void loadActiveView() {
		updateWidgetVisibility();
		if (this.activeTab == MarketplaceModels.FeedTab.LOCAL) {
			loadLocalFilesView();
			return;
		}
		if (this.activeTab == MarketplaceModels.FeedTab.TOP_CREATORS) {
			this.loadingFeed = true;
			this.statusNotice = "Loading Top Creators...";
			MarketplaceApiClient.getInstance().fetchTopCreators(this.page, CREATORS_PAGE_SIZE).whenComplete((res, err) -> {
				if (this.client == null)
					return;
				this.client.execute(() -> {
					this.loadingFeed = false;
					if (err != null) {
						this.currentCreators = List.of();
						this.offlineBanner = true;
						this.statusNotice = "Offline Mode";
					} else {
						this.currentCreators = res.data().items();
						this.creatorsTotalCount = res.data().totalCount();
						this.creatorsHasMore = res.data().hasMore();
						this.offlineBanner = res.offlineFallback();
						this.statusNotice = res.statusMessage();
					}
					updateWidgetVisibility();
				});
			});
			return;
		}

		this.loadingFeed = true;
		this.statusNotice = "Loading Marketplace...";
		MarketplaceApiClient.getInstance().fetchBlueprints(
				this.activeTab,
				this.selectedCategorySlug,
				this.searchQuery,
				"",
				this.page,
				FEED_PAGE_SIZE).whenComplete((res, err) -> {
					if (this.client == null)
						return;
					this.client.execute(() -> {
						this.loadingFeed = false;
						if (err != null) {
							this.currentItems = List.of();
							this.offlineBanner = true;
							this.statusNotice = "Offline Mode";
						} else {
							this.currentItems = res.data().items();
							this.totalCount = res.data().totalCount();
							this.hasMore = res.data().hasMore();
							this.offlineBanner = res.offlineFallback();
							this.statusNotice = res.statusMessage();
						}
						if (this.selectedSummary == null && !this.currentItems.isEmpty()) {
							selectSummary(this.currentItems.get(0));
						} else if (this.selectedSummary != null) {
							// Refresh selectedSummary reference if updated in list
							for (MarketplaceModels.BlueprintSummary item : this.currentItems) {
								if (item.id().equals(this.selectedSummary.id())) {
									this.selectedSummary = item;
									break;
								}
							}
							if (this.loadedPreviewBlueprint == null) {
								loadPreviewForSelection(this.selectedSummary);
							} else if (this.previewWidget.getBlueprint() != this.loadedPreviewBlueprint) {
								// Restore mesh after returning from a child screen (removed() clears meshCache)
								this.previewWidget.setBlueprint(this.loadedPreviewBlueprint, null);
							}
						}
						updateWidgetVisibility();
					});
				});
	}

	private void loadLocalFilesView() {
		Path dir = getLocalBlueprintsDir();
		List<MarketplaceModels.BlueprintSummary> all = BlueprintFileIO.scanLocalBlueprints(dir);
		List<MarketplaceModels.BlueprintSummary> filtered = new ArrayList<>();
		String q = this.searchQuery != null ? this.searchQuery.trim().toLowerCase() : "";
		for (MarketplaceModels.BlueprintSummary b : all) {
			if (!q.isEmpty() && !b.title().toLowerCase().contains(q) && !b.id().toLowerCase().contains(q)) {
				continue;
			}
			filtered.add(b);
		}
		this.totalCount = filtered.size();
		int start = this.page * FEED_PAGE_SIZE;
		int end = Math.min(filtered.size(), start + FEED_PAGE_SIZE);
		this.currentItems = start < end ? filtered.subList(start, end) : List.of();
		this.hasMore = end < filtered.size();
		this.loadingFeed = false;
		this.offlineBanner = false;
		this.statusNotice = filtered.isEmpty() ? "No .blueprint.json files in .minecraft/blueprints/" : "";
		if (!this.currentItems.isEmpty()) {
			selectSummary(this.currentItems.get(0));
		} else {
			this.selectedSummary = null;
			this.loadedPreviewBlueprint = null;
			this.previewWidget.clearMesh();
		}
		updateWidgetVisibility();
	}

	private void selectSummary(MarketplaceModels.BlueprintSummary summary) {
		this.selectedSummary = summary;
		this.showBomOverlay = false;
		this.bomScrollOffset = 0;
		this.bomScrollbarDragging = false;
		this.cachedBomEntries = List.of();
		loadPreviewForSelection(summary);
		updateWidgetVisibility();
	}

	private void loadPreviewForSelection(MarketplaceModels.BlueprintSummary summary) {
		if (summary == null) {
			this.loadedPreviewBlueprint = null;
			this.cachedBomEntries = List.of();
			this.previewWidget.clearMesh();
			return;
		}
		final long seqId = ++this.previewRequestSeqId;
		this.loadedPreviewBlueprint = null;
		this.cachedBomEntries = List.of();
		this.previewWidget.setBlueprint(null, "§7⏳ Loading 3D Preview...");

		if (summary.isLocalFile()) {
			try {
				StructureBlueprint bp = BlueprintFileIO.loadLocalBlueprint(summary.localFilePath(), summary.id());
				if (seqId == this.previewRequestSeqId) {
					this.loadedPreviewBlueprint = bp;
					this.cachedBomEntries = BlueprintJsonCodec.computePaletteSummary(bp, Integer.MAX_VALUE);
					this.bomScrollOffset = 0;
					this.previewWidget.setBlueprint(bp, null);
				}
			} catch (Exception e) {
				this.previewWidget.setBlueprint(null, "§cFailed to read local file");
			}
			return;
		}

		MarketplaceApiClient.getInstance().fetchBlueprintPayload(summary).whenComplete((bp, err) -> {
			if (this.client == null)
				return;
			this.client.execute(() -> {
				// Edge Case #2: Discard stale async responses if user clicked another card
				// rapidly
				if (seqId != this.previewRequestSeqId) {
					return;
				}
				if (err != null || bp == null) {
					this.loadedPreviewBlueprint = null;
					this.cachedBomEntries = List.of();
					this.previewWidget.setBlueprint(null, "§c3D preview unavailable offline");
				} else {
					this.loadedPreviewBlueprint = bp;
					this.cachedBomEntries = BlueprintJsonCodec.computePaletteSummary(bp, Integer.MAX_VALUE);
					this.bomScrollOffset = 0;
					this.previewWidget.setBlueprint(bp, null);
				}
				updateWidgetVisibility();
			});
		});
	}

	private String getSelectedCanonicalImportId() {
		if (this.selectedSummary == null) {
			return null;
		}
		return BlueprintJsonCodec.canonicalImportId(this.selectedSummary.id());
	}

	private boolean isSelectedAlreadyInWorld() {
		String canonicalId = getSelectedCanonicalImportId();
		return canonicalId != null && BlueprintRegistry.get(canonicalId).isPresent();
	}

	private boolean isSelectedImportPending() {
		String canonicalId = getSelectedCanonicalImportId();
		return canonicalId != null && this.pendingImportIds.contains(canonicalId);
	}

	public void onWorldCatalogSynced() {
		this.pendingImportIds.clear();
		updateWidgetVisibility();
	}

	private void importSelectedToWorld() {
		if (this.selectedSummary == null || this.loadedPreviewBlueprint == null || this.client == null) {
			return;
		}
		String canonicalId = getSelectedCanonicalImportId();
		if (canonicalId == null) {
			return;
		}
		if (BlueprintRegistry.get(canonicalId).isPresent() || this.pendingImportIds.contains(canonicalId)) {
			if (this.client.player != null) {
				this.client.player.sendMessage(Text.literal("§eℹ This blueprint is already in your world catalog."), true);
			}
			updateWidgetVisibility();
			return;
		}

		StructureBlueprint.Builder builder = StructureBlueprint.builder(canonicalId, this.loadedPreviewBlueprint.getName())
				.description(this.loadedPreviewBlueprint.getDescription());
		for (BlueprintBlock block : this.loadedPreviewBlueprint.getBlocks()) {
			if (block != null && block.state() != null && !block.state().isAir()) {
				builder.addBlock(block.offset(), block.state());
			}
		}
		StructureBlueprint imported = builder.build();
		this.pendingImportIds.add(canonicalId);
		updateWidgetVisibility();
		// Let the server authoritatively validate, persist, arm the held scepter, and
		// broadcast the updated catalog
		// so SMP kill switches / cooldown rejections never leave ghost blueprints in
		// client RAM.
		ModClientNetworking.sendCreateCustomBlueprint(imported, true);

		if (!this.selectedSummary.isLocalFile()) {
			MarketplaceApiClient.getInstance().recordInstall(this.selectedSummary.id()).thenRun(() -> {
				if (this.client != null) {
					this.client.execute(() -> {
						MarketplaceModels.BlueprintSummary s = this.selectedSummary;
						if (s != null) {
							for (MarketplaceModels.BlueprintSummary item : this.currentItems) {
								if (item.id().equals(s.id())) {
									this.selectedSummary = item;
									break;
								}
							}
						}
					});
				}
			});
		}

		if (this.client.player != null) {
			this.client.player.sendMessage(Text.literal(
					"§7Importing §b" + imported.getName() + " §7(" + imported.getBlockCount() + " blocks) to server..."), true);
		}
	}

	private void openOwnProfile() {
		UUID uuid = MarketplaceAuthManager.getInstance().getCurrentSessionUuidOrNull();
		String uuidStr = uuid != null ? uuid.toString() : "offline";
		openCreatorProfile(uuidStr);
	}

	private void openCreatorProfile(String uuid) {
		if (this.client != null && uuid != null && !uuid.isBlank()) {
			this.client.setScreen(new CreatorProfileScreen(this, this.scepterStack, uuid));
		}
	}

	private void openReportModal() {
		if (this.client != null && this.selectedSummary != null && !this.selectedSummary.isLocalFile()) {
			this.client
					.setScreen(new MarketplaceReportModalScreen(this, false, this.selectedSummary.id(), this.selectedSummary.title()));
		}
	}

	private void openFeedbackForm() {
		ConfirmLinkScreen.open(this, MarketplaceConfig.getFeedbackUrl(), true);
	}

	private Path getLocalBlueprintsDir() {
		if (this.client != null && this.client.runDirectory != null) {
			return this.client.runDirectory.toPath().resolve("blueprints");
		}
		return Path.of("blueprints");
	}

	private void updateWidgetVisibility() {
		boolean isCreatorsTab = this.activeTab == MarketplaceModels.FeedTab.TOP_CREATORS;
		boolean isLocalTab = this.activeTab == MarketplaceModels.FeedTab.LOCAL;

		if (this.feedDropdown != null) {
			this.feedDropdown.setSelectedTab(this.activeTab);
		}

		for (int i = 0; i < this.cardButtons.size(); i++) {
			ButtonWidget cb = this.cardButtons.get(i);
			cb.visible = !isCreatorsTab && i < this.currentItems.size();
			cb.active = cb.visible;
		}
		for (int i = 0; i < this.creatorRowButtons.size(); i++) {
			ButtonWidget rb = this.creatorRowButtons.get(i);
			rb.visible = isCreatorsTab && i < this.currentCreators.size();
			rb.active = rb.visible;
		}

		boolean showPreviewPane = !isCreatorsTab;
		boolean bomOpen = showPreviewPane && this.showBomOverlay && this.loadedPreviewBlueprint != null;
		this.sliceDownBtn.visible = showPreviewPane && !bomOpen;
		this.sliceResetBtn.visible = showPreviewPane && !bomOpen;
		this.sliceUpBtn.visible = showPreviewPane && !bomOpen;
		this.spinBtn.visible = showPreviewPane && !bomOpen;
		this.resetCamBtn.visible = showPreviewPane && !bomOpen;
		this.authorBtn.visible = showPreviewPane && this.selectedSummary != null
				&& !this.selectedSummary.authorUuid().isBlank();
		if (this.authorBtn.visible && this.selectedSummary != null) {
			String authorBadge = this.selectedSummary.authorFounder()
					? " §6♛"
					: (this.selectedSummary.authorOfficial() ? " §a✔" : "");
			String label = "§b👤 " + this.selectedSummary.authorName() + authorBadge;
			if (this.textRenderer.getWidth(label) > 120) {
				label = this.textRenderer.trimToWidth(label, 114) + "…";
			}
			this.authorBtn.setMessage(Text.literal(label));
		}
		this.bomBtn.visible = showPreviewPane && this.loadedPreviewBlueprint != null;
		this.bomBtn.setMessage(Text.literal(bomOpen ? "§e✕ BOM" : "§e📋 BOM"));
		this.reportBtn.visible = showPreviewPane && this.selectedSummary != null && !this.selectedSummary.isLocalFile();
		this.importBtn.visible = showPreviewPane && this.selectedSummary != null;
		boolean alreadyInWorld = this.importBtn.visible && isSelectedAlreadyInWorld();
		boolean importPending = this.importBtn.visible && !alreadyInWorld && isSelectedImportPending();
		if (alreadyInWorld) {
			this.importBtn.setMessage(Text.literal("§7✔ In Your World"));
			this.importBtn.setTooltip(Tooltip.of(Text.literal("Already saved in your world catalog (delete it to re-import)")));
			this.importBtn.active = false;
		} else if (importPending) {
			this.importBtn.setMessage(Text.literal("§7⏳ Importing..."));
			this.importBtn.setTooltip(Tooltip.of(Text.literal("Sending blueprint to server...")));
			this.importBtn.active = false;
		} else {
			this.importBtn.setMessage(Text.literal("§a📥 Add to My World"));
			this.importBtn.setTooltip(Tooltip.of(Text.literal("Save blueprint into your world catalog & arm on Scepter")));
			this.importBtn.active = this.importBtn.visible && this.loadedPreviewBlueprint != null;
		}

		this.refreshLocalBtn.visible = isLocalTab;
		this.prevPageBtn.active = this.page > 0;
		this.nextPageBtn.active = isCreatorsTab ? this.creatorsHasMore : this.hasMore;
	}

	private void closeScreen() {
		if (this.client != null) {
			this.client.setScreen(this.parentScreen);
		}
	}

	@Override
	public void removed() {
		super.removed();
		this.previewWidget.clearMesh();
	}

	@Override
	public void tick() {
		super.tick();
		this.previewWidget.tick();
		if (this.spinBtn != null) {
			this.spinBtn.setMessage(Text.literal(this.previewWidget.isAutoSpin() ? "⏸" : "▶"));
		}
		if (this.sliceResetBtn != null) {
			this.sliceResetBtn.setMessage(Text.literal(this.previewWidget.getSliceLabel()));
		}
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		boolean showCategoryDropdown = this.activeTab != MarketplaceModels.FeedTab.TOP_CREATORS
				&& this.categoryDropdown != null;

		if (this.feedDropdown != null && this.feedDropdown.isExpanded()) {
			if (showCategoryDropdown && this.categoryDropdown.isButtonHovered(mouseX, mouseY)) {
				this.feedDropdown.close();
				if (this.searchField != null) {
					this.searchField.setFocused(false);
				}
				this.categoryDropdown.mouseClicked(mouseX, mouseY, button);
				return true;
			}
			if (this.feedDropdown.mouseClicked(mouseX, mouseY, button)) {
				if (this.searchField != null) {
					this.searchField.setFocused(false);
				}
				return true;
			}
		}

		if (showCategoryDropdown && this.categoryDropdown.isExpanded()) {
			if (this.feedDropdown != null && this.feedDropdown.isButtonHovered(mouseX, mouseY)) {
				this.categoryDropdown.close();
				if (this.searchField != null) {
					this.searchField.setFocused(false);
				}
				this.feedDropdown.mouseClicked(mouseX, mouseY, button);
				return true;
			}
			if (this.categoryDropdown.mouseClicked(mouseX, mouseY, button)) {
				if (this.searchField != null) {
					this.searchField.setFocused(false);
				}
				return true;
			}
		}

		if (this.feedDropdown != null && this.feedDropdown.mouseClicked(mouseX, mouseY, button)) {
			if (this.categoryDropdown != null) {
				this.categoryDropdown.close();
			}
			if (this.searchField != null) {
				this.searchField.setFocused(false);
			}
			return true;
		}

		if (showCategoryDropdown && this.categoryDropdown.mouseClicked(mouseX, mouseY, button)) {
			if (this.feedDropdown != null) {
				this.feedDropdown.close();
			}
			if (this.searchField != null) {
				this.searchField.setFocused(false);
			}
			return true;
		}

		if (this.activeTab != MarketplaceModels.FeedTab.TOP_CREATORS && this.showBomOverlay
				&& this.loadedPreviewBlueprint != null) {
			int winX = (this.width - WINDOW_WIDTH) / 2;
			int winY = (this.height - WINDOW_HEIGHT) / 2;
			if (handleBomMouseClicked(mouseX, mouseY, button, winX + 174, winY + 72, 258, 122)) {
				if (this.searchField != null) {
					this.searchField.setFocused(false);
				}
				return true;
			}
		}

		if (super.mouseClicked(mouseX, mouseY, button)) {
			return true;
		}
		if (this.activeTab != MarketplaceModels.FeedTab.TOP_CREATORS) {
			int winX = (this.width - WINDOW_WIDTH) / 2;
			int winY = (this.height - WINDOW_HEIGHT) / 2;
			if (this.previewWidget.mouseClicked(mouseX, mouseY, button, winX + 174, winY + 72, 258, 122)) {
				if (this.searchField != null)
					this.searchField.setFocused(false);
				return true;
			}
		}
		return false;
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
		if (this.bomScrollbarDragging && this.showBomOverlay && this.loadedPreviewBlueprint != null) {
			int winY = (this.height - WINDOW_HEIGHT) / 2;
			updateBomScrollFromMouseY(mouseY, winY + 72, 122);
			return true;
		}
		if (this.previewWidget.mouseDragged(deltaX, deltaY)) {
			return true;
		}
		return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		if (this.bomScrollbarDragging) {
			this.bomScrollbarDragging = false;
			return true;
		}
		if (this.previewWidget.mouseReleased(button)) {
			return true;
		}
		return super.mouseReleased(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		if (this.feedDropdown != null && this.feedDropdown.mouseScrolled(mouseX, mouseY, verticalAmount)) {
			return true;
		}
		if (this.categoryDropdown != null && this.categoryDropdown.mouseScrolled(mouseX, mouseY, verticalAmount)) {
			return true;
		}
		if (this.activeTab != MarketplaceModels.FeedTab.TOP_CREATORS) {
			int winX = (this.width - WINDOW_WIDTH) / 2;
			int winY = (this.height - WINDOW_HEIGHT) / 2;
			if (this.showBomOverlay && this.loadedPreviewBlueprint != null
					&& isInsideRect(mouseX, mouseY, winX + 174, winY + 72, 258, 122)) {
				int step = verticalAmount > 0 ? -1 : (verticalAmount < 0 ? 1 : 0);
				if (step != 0) {
					setBomScrollOffset(this.bomScrollOffset + step);
				}
				return true;
			}
			if (this.previewWidget.mouseScrolled(mouseX, mouseY, verticalAmount, winX + 174, winY + 72, 258, 122)) {
				return true;
			}
		}
		return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (this.feedDropdown != null && this.feedDropdown.keyPressed(keyCode, scanCode, modifiers)) {
			return true;
		}
		if (this.categoryDropdown != null && this.categoryDropdown.keyPressed(keyCode, scanCode, modifiers)) {
			return true;
		}
		if (this.showBomOverlay && this.loadedPreviewBlueprint != null) {
			if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
				this.showBomOverlay = false;
				this.bomScrollbarDragging = false;
				updateWidgetVisibility();
				return true;
			}
			if (keyCode == GLFW.GLFW_KEY_UP) {
				setBomScrollOffset(this.bomScrollOffset - 1);
				return true;
			}
			if (keyCode == GLFW.GLFW_KEY_DOWN) {
				setBomScrollOffset(this.bomScrollOffset + 1);
				return true;
			}
			if (keyCode == GLFW.GLFW_KEY_PAGE_UP) {
				setBomScrollOffset(this.bomScrollOffset - BOM_VISIBLE_ROWS);
				return true;
			}
			if (keyCode == GLFW.GLFW_KEY_PAGE_DOWN) {
				setBomScrollOffset(this.bomScrollOffset + BOM_VISIBLE_ROWS);
				return true;
			}
		}
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			closeScreen();
			return true;
		}
		if (this.searchField != null && this.searchField.keyPressed(keyCode, scanCode, modifiers)) {
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public boolean charTyped(char chr, int modifiers) {
		if (this.categoryDropdown != null && this.categoryDropdown.charTyped(chr, modifiers)) {
			return true;
		}
		if (this.searchField != null && this.searchField.charTyped(chr, modifiers)) {
			return true;
		}
		return super.charTyped(chr, modifiers);
	}

	@Override
	protected void applyBlur(float delta) {
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		int winX = (this.width - WINDOW_WIDTH) / 2;
		int winY = (this.height - WINDOW_HEIGHT) / 2;

		context.fill(winX, winY, winX + WINDOW_WIDTH, winY + WINDOW_HEIGHT, 0xEE111822);
		context.drawBorder(winX, winY, WINDOW_WIDTH, WINDOW_HEIGHT, 0xFFE2B007);
		context.fill(winX + 1, winY + 1, winX + WINDOW_WIDTH - 1, winY + 25, 0xDD1B2A3A);
		context.drawTextWithShadow(this.textRenderer, Text.literal("§6✦ SOVEREIGN MARKETPLACE"), winX + 10, winY + 10,
				0xFFFFFF);

		// Row 2: Feed Dropdown + Category Dropdown / Creators Label
		if (this.feedDropdown != null) {
			this.feedDropdown.renderButton(context, this.textRenderer, mouseX, mouseY);
		}
		if (this.activeTab != MarketplaceModels.FeedTab.TOP_CREATORS && this.categoryDropdown != null) {
			this.categoryDropdown.renderButton(context, this.textRenderer, mouseX, mouseY);
		} else if (this.activeTab == MarketplaceModels.FeedTab.TOP_CREATORS) {
			String creatorsHeader = "§7Top Ranked Sovereign Builders";
			if (this.textRenderer.getWidth(creatorsHeader) > 258) {
				creatorsHeader = this.textRenderer.trimToWidth(creatorsHeader, 252) + "…";
			}
			context.drawTextWithShadow(this.textRenderer, Text.literal(creatorsHeader), winX + 174, winY + 34, 0xAABBCC);
		}

		// Row 3: Full-width clamped Status / Heads-up Banner
		int bannerX = winX + 10;
		int bannerY = winY + 50;
		int bannerW = WINDOW_WIDTH - 20;
		int bannerH = 15;
		context.fill(bannerX, bannerY, bannerX + bannerW, bannerY + bannerH, this.offlineBanner ? 0x443A2E0E : 0x33141E28);
		context.drawBorder(bannerX, bannerY, bannerW, bannerH, this.offlineBanner ? 0xAA8A6D1B : 0xFF1E2D3E);

		String headsUp = this.offlineBanner
				? "§e⚠ " + this.statusNotice
				: "§7ℹ Marketplace feeds refresh on game restart.";
		int bannerMaxW = bannerW - 12;
		String displayHeadsUp = headsUp;
		boolean truncatedHeadsUp = false;
		if (this.textRenderer.getWidth(displayHeadsUp) > bannerMaxW) {
			displayHeadsUp = this.textRenderer.trimToWidth(displayHeadsUp, Math.max(16, bannerMaxW - 6)) + "…";
			truncatedHeadsUp = true;
		}
		context.enableScissor(bannerX + 1, bannerY + 1, bannerX + bannerW - 1, bannerY + bannerH - 1);
		context.drawTextWithShadow(this.textRenderer, Text.literal(displayHeadsUp), bannerX + 6, bannerY + 4, 0xAABBCC);
		context.disableScissor();

		if (this.activeTab == MarketplaceModels.FeedTab.TOP_CREATORS) {
			renderCreatorsLeaderboard(context, winX, winY, mouseX, mouseY);
		} else {
			renderBlueprintBrowser(context, winX, winY, mouseX, mouseY);
		}

		// Bottom Page Readout
		int size = this.activeTab == MarketplaceModels.FeedTab.TOP_CREATORS ? CREATORS_PAGE_SIZE : FEED_PAGE_SIZE;
		int count = this.activeTab == MarketplaceModels.FeedTab.TOP_CREATORS ? this.creatorsTotalCount : this.totalCount;
		int totalPages = Math.max(1, (count + size - 1) / size);
		String pageText = "§7Page " + (this.page + 1) + " / " + totalPages;
		context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(pageText), winX + 88, winY + WINDOW_HEIGHT - 19,
				0xAAAAAA);

		super.render(context, mouseX, mouseY, delta);

		// BOM Popup inside right viewport if toggled
		if (this.showBomOverlay && this.loadedPreviewBlueprint != null) {
			renderBomOverlay(context, winX + 174, winY + 72, 258, 122, mouseX, mouseY);
		}

		boolean anyDropdownOpen = (this.feedDropdown != null && this.feedDropdown.isExpanded())
				|| (this.activeTab != MarketplaceModels.FeedTab.TOP_CREATORS && this.categoryDropdown != null
						&& this.categoryDropdown.isExpanded());
		if (truncatedHeadsUp && !anyDropdownOpen
				&& mouseX >= bannerX && mouseX < bannerX + bannerW
				&& mouseY >= bannerY && mouseY < bannerY + bannerH) {
			context.drawTooltip(this.textRenderer, Text.literal(headsUp), mouseX, mouseY);
		}

		// Dropdown expanded overlays rendered on top Z-layer
		if (this.feedDropdown != null) {
			this.feedDropdown.renderOverlay(context, this.textRenderer, mouseX, mouseY, delta);
		}
		if (this.activeTab != MarketplaceModels.FeedTab.TOP_CREATORS && this.categoryDropdown != null) {
			this.categoryDropdown.renderOverlay(context, this.textRenderer, mouseX, mouseY, delta);
		}
	}

	private void renderBlueprintBrowser(DrawContext context, int winX, int winY, int mouseX, int mouseY) {
		int listX = winX + 10;
		int listY = winY + 72;
		int cardW = 156;
		int cardH = 32;
		int listH = FEED_PAGE_SIZE * cardH + (FEED_PAGE_SIZE - 1) * 3;

		if (this.currentItems.isEmpty()) {
			context.fill(listX, listY, listX + cardW, listY + listH, 0x880D141F);
			context.drawBorder(listX, listY, cardW, listH, 0xFF1E2D3E);
			String msg = this.loadingFeed ? "§7⏳ Loading..."
					: (this.statusNotice.isEmpty() ? "§8[ No matching blueprints ]" : "§8" + this.statusNotice);
			drawWrappedCenteredText(context, this.textRenderer, msg, listX, listY, cardW, listH, 0x888888);
		} else {
			for (int i = 0; i < FEED_PAGE_SIZE && i < this.currentItems.size(); i++) {
				MarketplaceModels.BlueprintSummary item = this.currentItems.get(i);
				int cy = listY + i * (cardH + 3);
				boolean sel = this.selectedSummary != null && item.id().equals(this.selectedSummary.id());
				boolean hov = mouseX >= listX && mouseX < listX + cardW && mouseY >= cy && mouseY < cy + cardH;
				context.fill(listX, cy, listX + cardW, cy + cardH, sel ? 0x662979FF : (hov ? 0x551E2D3E : 0x44141E28));
				context.drawBorder(listX, cy, cardW, cardH, sel ? 0xFF00E5FF : (hov ? 0xFF4A688F : 0xFF2A3D54));

				String dlBadge = item.isLocalFile() ? "§6[File]" : "§b📥 " + MarketplaceModels.formatCompactCount(item.downloads());
				int badgeW = this.textRenderer.getWidth(dlBadge);
				String title = (sel ? "§b▶ §f" : "§f") + item.title();
				int maxTW = cardW - badgeW - 14;
				if (this.textRenderer.getWidth(title) > maxTW) {
					title = this.textRenderer.trimToWidth(title, Math.max(12, maxTW - 6)) + "…";
				}
				context.drawTextWithShadow(this.textRenderer, Text.literal(title), listX + 5, cy + 5, 0xFFFFFF);
				context.drawTextWithShadow(this.textRenderer, Text.literal(dlBadge), listX + cardW - badgeW - 5, cy + 5, 0x55FFFF);

				String offTag = item.authorFounder() ? " §6♛" : (item.authorOfficial() ? " §a✔" : "");
				String sub = "§7" + item.authorName() + offTag + " §8• §e" + item.width() + "×" + item.height() + "×"
						+ item.length();
				if (this.textRenderer.getWidth(sub) > cardW - 10) {
					sub = this.textRenderer.trimToWidth(sub, cardW - 16) + "…";
				}
				context.drawTextWithShadow(this.textRenderer, Text.literal(sub), listX + 5, cy + 18, 0xAAAAAA);
			}
		}

		// Right 3D Viewport (skipped while BOM overlay is open so "3D Preview" /
		// deferred text never bleeds through)
		int vpX = winX + 174;
		int vpY = winY + 72;
		int vpW = 258;
		int vpH = 122;
		if (this.showBomOverlay && this.loadedPreviewBlueprint != null) {
			context.fill(vpX, vpY, vpX + vpW, vpY + vpH, 0xFF0A0F16);
			context.drawBorder(vpX, vpY, vpW, vpH, 0xFF2A3D54);
		} else {
			this.previewWidget.render(context, this.textRenderer, vpX, vpY, vpW, vpH);
		}

		// Details Card below Viewport
		int detailY = vpY + vpH + 4;
		int detailH = 48;
		context.fill(vpX, detailY, vpX + vpW, detailY + detailH, 0xCC111824);
		context.drawBorder(vpX, detailY, vpW, detailH, 0xFF1E2D3E);

		if (this.selectedSummary != null) {
			String dlStat = this.selectedSummary.isLocalFile()
					? "§6Local .blueprint.json"
					: "§b📥 " + this.selectedSummary.downloads() + " Installs";
			int maxDlW = Math.max(40, vpW - 142);
			if (this.textRenderer.getWidth(dlStat) > maxDlW) {
				dlStat = this.textRenderer.trimToWidth(dlStat, Math.max(16, maxDlW - 6)) + "…";
			}
			context.drawTextWithShadow(this.textRenderer, Text.literal(dlStat),
					vpX + vpW - this.textRenderer.getWidth(dlStat) - 6, detailY + 6, 0x55FFFF);

			String catName = MarketplaceCategoryRegistry.getInstance().getDisplayName(this.selectedSummary.categorySlug());
			String dims = "§e" + this.selectedSummary.width() + "×" + this.selectedSummary.height() + "×"
					+ this.selectedSummary.length()
					+ " §8| §b" + this.selectedSummary.totalBlocks() + "b §8| §d" + catName;
			if (!this.selectedSummary.tagSlugs().isEmpty()) {
				dims += " §8(" + String.join(", ",
						this.selectedSummary.tagSlugs().stream().map(MarketplaceCategoryRegistry.getInstance()::getDisplayName).toList())
						+ ")";
			}
			if (this.textRenderer.getWidth(dims) > vpW - 12) {
				dims = this.textRenderer.trimToWidth(dims, vpW - 18) + "…";
			}
			context.drawTextWithShadow(this.textRenderer, Text.literal(dims), vpX + 6, detailY + 19, 0xDDDDDD);
		} else {
			drawWrappedCenteredText(context, this.textRenderer, "§8Select a blueprint to inspect & install", vpX, detailY, vpW,
					detailH, 0x888888);
		}
	}

	private void renderCreatorsLeaderboard(DrawContext context, int winX, int winY, int mouseX, int mouseY) {
		int boxX = winX + 10;
		int boxY = winY + 68;
		int boxW = WINDOW_WIDTH - 20;
		int boxH = 176;
		context.fill(boxX, boxY, boxX + boxW, boxY + boxH, 0xCC0D141F);
		context.drawBorder(boxX, boxY, boxW, boxH, 0xFF2A3D54);

		if (this.currentCreators.isEmpty()) {
			String msg = this.loadingFeed
					? "§7⏳ Loading Top Creators..."
					: (this.offlineBanner && !this.statusNotice.isEmpty()
							? "§8" + this.statusNotice
							: "§8[ No ranked creators available yet ]");
			drawWrappedCenteredText(context, this.textRenderer, msg, boxX, boxY, boxW, boxH, 0x888888);
			return;
		}

		for (int i = 0; i < CREATORS_PAGE_SIZE && i < this.currentCreators.size(); i++) {
			MarketplaceModels.CreatorSummary cs = this.currentCreators.get(i);
			int rowY = winY + 74 + i * 24;
			boolean hov = mouseX >= winX + 12 && mouseX < winX + WINDOW_WIDTH - 12 && mouseY >= rowY && mouseY < rowY + 21;
			context.fill(winX + 12, rowY, winX + WINDOW_WIDTH - 12, rowY + 21, hov ? 0x551E2D3E : 0x44141E28);
			context.drawBorder(winX + 12, rowY, WINDOW_WIDTH - 24, 21, hov ? 0xFF00E5FF : 0xFF253548);

			String stats = "§7" + cs.blueprintCount() + " Builds  •  §b📥 "
					+ MarketplaceModels.formatCompactCount(cs.totalDownloads())
					+ " Installs  •  §e👥 " + MarketplaceModels.formatCompactCount(cs.followerCount());
			int statsW = this.textRenderer.getWidth(stats);
			context.drawTextWithShadow(this.textRenderer, Text.literal(stats),
					winX + WINDOW_WIDTH - statsW - 20, rowY + 6, 0xCCCCCC);

			int rank = this.page * CREATORS_PAGE_SIZE + i + 1;
			String rankCol = rank == 1 ? "§6" : (rank == 2 ? "§f" : (rank == 3 ? "§c" : "§7"));
			String official = cs.founder() ? " §6[♛ Mod Founder]" : (cs.official() ? " §a[✔ Official]" : "");
			String rankText = rankCol + "#" + rank + "  §f" + cs.username() + official;
			int maxRankW = Math.max(40, (WINDOW_WIDTH - 48) - statsW);
			if (this.textRenderer.getWidth(rankText) > maxRankW) {
				rankText = this.textRenderer.trimToWidth(rankText, Math.max(16, maxRankW - 6)) + "…";
			}
			context.drawTextWithShadow(this.textRenderer, Text.literal(rankText),
					winX + 20, rowY + 6, 0xFFFFFF);
		}
	}

	private int getBomMaxScroll() {
		return Math.max(0, this.cachedBomEntries.size() - BOM_VISIBLE_ROWS);
	}

	private void setBomScrollOffset(int next) {
		this.bomScrollOffset = Math.max(0, Math.min(getBomMaxScroll(), next));
	}

	private static boolean isInsideRect(double mx, double my, int x, int y, int w, int h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	private static String formatBomCount(int count) {
		if (count < 64) {
			return "§b" + count;
		}
		int stacks = count / 64;
		int rem = count % 64;
		return rem == 0
				? "§b" + count + " §8(" + stacks + "s)"
				: "§b" + count + " §8(" + stacks + "s+" + rem + ")";
	}

	private boolean handleBomMouseClicked(double mouseX, double mouseY, int button, int vpX, int vpY, int vpW, int vpH) {
		int boxX = vpX + 2;
		int boxY = vpY + 2;
		int boxW = vpW - 4;
		int boxH = vpH - 4;
		if (!isInsideRect(mouseX, mouseY, boxX, boxY, boxW, boxH)) {
			return false;
		}
		if (button != 0) {
			return true;
		}

		// Close [✕] button in top-right header
		int closeX = boxX + boxW - 16;
		int closeY = boxY + 3;
		if (isInsideRect(mouseX, mouseY, closeX, closeY, 13, 12)) {
			this.showBomOverlay = false;
			this.bomScrollbarDragging = false;
			updateWidgetVisibility();
			return true;
		}

		int maxScroll = getBomMaxScroll();
		if (maxScroll > 0) {
			// Footer ▲ / ▼ scroll buttons
			int footY = boxY + boxH - 13;
			int downX = boxX + boxW - 16;
			int upX = downX - 15;
			if (isInsideRect(mouseX, mouseY, upX, footY, 13, 11)) {
				setBomScrollOffset(this.bomScrollOffset - 1);
				return true;
			}
			if (isInsideRect(mouseX, mouseY, downX, footY, 13, 11)) {
				setBomScrollOffset(this.bomScrollOffset + 1);
				return true;
			}

			// Right-edge scrollbar track click / drag
			int trackX = boxX + boxW - 9;
			int listY = boxY + 19;
			int listH = BOM_VISIBLE_ROWS * BOM_ROW_HEIGHT;
			if (isInsideRect(mouseX, mouseY, trackX - 2, listY, 10, listH)) {
				this.bomScrollbarDragging = true;
				updateBomScrollFromMouseY(mouseY, vpY, vpH);
				return true;
			}
		}

		// Consume click inside BOM box so 3D camera behind it doesn't react
		return true;
	}

	private void updateBomScrollFromMouseY(double mouseY, int vpY, int vpH) {
		int maxScroll = getBomMaxScroll();
		if (maxScroll <= 0) {
			this.bomScrollOffset = 0;
			return;
		}
		int listY = vpY + 21;
		int listH = BOM_VISIBLE_ROWS * BOM_ROW_HEIGHT;
		double ratio = (mouseY - listY) / Math.max(1.0, listH);
		ratio = Math.max(0.0, Math.min(1.0, ratio));
		setBomScrollOffset((int) Math.round(ratio * maxScroll));
	}

	private void renderBomOverlay(DrawContext context, int vpX, int vpY, int vpW, int vpH, int mouseX, int mouseY) {
		context.getMatrices().push();
		context.getMatrices().translate(0.0F, 0.0F, 120.0F);
		int boxX = vpX + 2;
		int boxY = vpY + 2;
		int boxW = vpW - 4;
		int boxH = vpH - 4;

		context.fill(boxX, boxY, boxX + boxW, boxY + boxH, 0xF40B111A);
		context.drawBorder(boxX, boxY, boxW, boxH, 0xFFFFCC00);

		// Header bar
		int totalTypes = this.cachedBomEntries.size();
		int totalBlocks = this.loadedPreviewBlueprint != null ? this.loadedPreviewBlueprint.getBlockCount() : 0;
		String header = "§e📋 Materials §7(" + totalTypes + " types · §b" + totalBlocks + "b§7)";
		int maxHeaderW = boxW - 24;
		if (this.textRenderer.getWidth(header) > maxHeaderW) {
			header = this.textRenderer.trimToWidth(header, Math.max(20, maxHeaderW - 6)) + "…";
		}
		context.drawTextWithShadow(this.textRenderer, Text.literal(header), boxX + 6, boxY + 5, 0xFFCC00);

		int closeX = boxX + boxW - 16;
		int closeY = boxY + 3;
		boolean closeHov = isInsideRect(mouseX, mouseY, closeX, closeY, 13, 12);
		context.fill(closeX, closeY, closeX + 13, closeY + 12, closeHov ? 0xAA882222 : 0x66222E3E);
		context.drawBorder(closeX, closeY, 13, 12, closeHov ? 0xFFFF6666 : 0xFF4A607A);
		context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(closeHov ? "§c✕" : "§7✕"), closeX + 7, closeY + 2,
				0xFFFFFF);

		// Header divider
		int listY = boxY + 19;
		context.fill(boxX + 4, listY - 2, boxX + boxW - 4, listY - 1, 0xFF2A3D54);

		int listH = BOM_VISIBLE_ROWS * BOM_ROW_HEIGHT;
		int maxScroll = getBomMaxScroll();
		if (this.bomScrollOffset > maxScroll) {
			this.bomScrollOffset = maxScroll;
		}
		boolean scrollable = maxScroll > 0;
		int contentRight = boxX + boxW - (scrollable ? 13 : 6);

		context.enableScissor(boxX + 3, listY, contentRight + 1, listY + listH);
		if (this.cachedBomEntries.isEmpty()) {
			drawWrappedCenteredText(context, this.textRenderer, "§8[ No blocks in blueprint ]", boxX + 4, listY, boxW - 8, listH,
					0x888888);
		} else {
			int visibleCount = Math.min(BOM_VISIBLE_ROWS, this.cachedBomEntries.size() - this.bomScrollOffset);
			for (int row = 0; row < visibleCount; row++) {
				int idx = this.bomScrollOffset + row;
				MarketplaceModels.PaletteEntry entry = this.cachedBomEntries.get(idx);
				int ry = listY + row * BOM_ROW_HEIGHT;

				context.fill(boxX + 4, ry, contentRight, ry + BOM_ROW_HEIGHT - 1,
						(idx % 2 == 0) ? 0x2A1A2636 : 0x14101824);

				Identifier id = Identifier.tryParse(entry.blockId());
				Block block = (id != null && Registries.BLOCK.containsId(id)) ? Registries.BLOCK.get(id) : null;
				String name = block != null ? block.getName().getString() : entry.blockId();
				Item item = block != null ? block.asItem() : Items.AIR;

				int textStartX = boxX + 8;
				if (item != null && item != Items.AIR) {
					context.getMatrices().push();
					context.getMatrices().translate(boxX + 6, ry + 1.5f, 0.0f);
					context.getMatrices().scale(0.65f, 0.65f, 1.0f);
					context.drawItem(new ItemStack(item), 0, 0);
					context.getMatrices().pop();
					textStartX = boxX + 20;
				} else {
					context.drawTextWithShadow(this.textRenderer, Text.literal("§7•"), boxX + 8, ry + 3, 0xAAAAAA);
					textStartX = boxX + 16;
				}

				String countStr = formatBomCount(entry.count());
				int countW = this.textRenderer.getWidth(countStr);
				int maxNameW = Math.max(24, (contentRight - countW - 6) - textStartX);
				String displayName = name;
				if (this.textRenderer.getWidth(displayName) > maxNameW) {
					displayName = this.textRenderer.trimToWidth(displayName, Math.max(12, maxNameW - 6)) + "…";
				}
				context.drawTextWithShadow(this.textRenderer, Text.literal("§f" + displayName), textStartX, ry + 3, 0xFFFFFF);
				context.drawTextWithShadow(this.textRenderer, Text.literal(countStr), contentRight - countW - 3, ry + 3, 0x55FFFF);
			}
		}
		context.disableScissor();

		// Scrollbar track & thumb
		if (scrollable) {
			int trackX = boxX + boxW - 9;
			int trackW = 5;
			context.fill(trackX, listY, trackX + trackW, listY + listH, 0xFF152030);
			int thumbH = Math.max(14, (int) Math.round(listH * ((double) BOM_VISIBLE_ROWS / this.cachedBomEntries.size())));
			int thumbRange = Math.max(1, listH - thumbH);
			int thumbY = listY + (int) Math.round(((double) this.bomScrollOffset / maxScroll) * thumbRange);
			boolean trackHov = this.bomScrollbarDragging || isInsideRect(mouseX, mouseY, trackX - 2, listY, 10, listH);
			context.fill(trackX, thumbY, trackX + trackW, thumbY + thumbH, trackHov ? 0xFF55FFFF : 0xFF00B8D4);
		}

		// Footer bar
		int footY = boxY + boxH - 13;
		context.fill(boxX + 4, footY - 2, boxX + boxW - 4, footY - 1, 0xFF1E2D3E);
		if (scrollable) {
			int firstShown = this.bomScrollOffset + 1;
			int lastShown = Math.min(totalTypes, this.bomScrollOffset + BOM_VISIBLE_ROWS);
			String range = "§7" + firstShown + "–" + lastShown + " of " + totalTypes + " §8• Scroll wheel or ▲/▼";
			context.drawTextWithShadow(this.textRenderer, Text.literal(range), boxX + 6, footY + 2, 0xAAAAAA);

			int downX = boxX + boxW - 16;
			int upX = downX - 15;
			boolean canUp = this.bomScrollOffset > 0;
			boolean canDown = this.bomScrollOffset < maxScroll;
			boolean upHov = canUp && isInsideRect(mouseX, mouseY, upX, footY, 13, 11);
			boolean downHov = canDown && isInsideRect(mouseX, mouseY, downX, footY, 13, 11);

			context.fill(upX, footY, upX + 13, footY + 11, upHov ? 0x882979FF : 0x55182434);
			context.drawBorder(upX, footY, 13, 11, canUp ? 0xFF3E5A78 : 0xFF202C3C);
			context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(canUp ? "§f▲" : "§8▲"), upX + 7, footY + 2,
					0xFFFFFF);

			context.fill(downX, footY, downX + 13, footY + 11, downHov ? 0x882979FF : 0x55182434);
			context.drawBorder(downX, footY, 13, 11, canDown ? 0xFF3E5A78 : 0xFF202C3C);
			context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(canDown ? "§f▼" : "§8▼"), downX + 7, footY + 2,
					0xFFFFFF);
		} else {
			String footer = totalTypes == 1 ? "§7Showing 1 material" : "§7Showing all " + totalTypes + " materials";
			context.drawTextWithShadow(this.textRenderer, Text.literal(footer), boxX + 6, footY + 2, 0x888888);
		}
		context.getMatrices().pop();
	}

	private static void drawWrappedCenteredText(
			DrawContext context,
			TextRenderer textRenderer,
			String text,
			int boxX,
			int boxY,
			int boxW,
			int boxH,
			int color) {
		int maxW = Math.max(16, boxW - 12);
		List<OrderedText> lines = textRenderer.wrapLines(Text.literal(text), maxW);
		int lineStep = textRenderer.fontHeight + 2;
		int maxLines = Math.max(1, (boxH - 8) / lineStep);
		int drawCount = Math.min(lines.size(), maxLines);
		int startY = boxY + Math.max(4, (boxH - drawCount * lineStep) / 2);

		context.enableScissor(boxX + 1, boxY + 1, boxX + boxW - 1, boxY + boxH - 1);
		for (int i = 0; i < drawCount; i++) {
			OrderedText line = lines.get(i);
			int lineX = boxX + (boxW - textRenderer.getWidth(line)) / 2;
			context.drawTextWithShadow(textRenderer, line, lineX, startY + i * lineStep, color);
		}
		context.disableScissor();
	}

	private static class BlankCardButton extends ButtonWidget {
		BlankCardButton(int x, int y, int width, int height, PressAction onPress) {
			super(x, y, width, height, Text.empty(), onPress, DEFAULT_NARRATION_SUPPLIER);
		}

		@Override
		protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
		}
	}
}
