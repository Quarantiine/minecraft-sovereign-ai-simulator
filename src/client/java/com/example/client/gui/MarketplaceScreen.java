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
import java.util.List;
import java.util.UUID;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ConfirmLinkScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.sound.SoundEvents;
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
 * {@code Local}) via a compact {@link FeedTabDropdownWidget}, searchable curated
 * category dropdown filtering, lazy 3D isometric previews, unique install
 * tracking, Top Creators leaderboard, and feedback onboarding.
 */
public class MarketplaceScreen extends Screen {

	public static final int WINDOW_WIDTH = 442;
	public static final int WINDOW_HEIGHT = 274;
	private static final int FEED_PAGE_SIZE = 5;
	private static final int CREATORS_PAGE_SIZE = 7;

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

		this.bomBtn = ButtonWidget.builder(Text.literal("§e📋 BOM"), b -> this.showBomOverlay = !this.showBomOverlay)
				.dimensions(vpX + 4, detailY + 29, 48, 17)
				.tooltip(Tooltip.of(Text.literal("Toggle required survival materials preview")))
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
		loadPreviewForSelection(summary);
		updateWidgetVisibility();
	}

	private void loadPreviewForSelection(MarketplaceModels.BlueprintSummary summary) {
		if (summary == null) {
			this.loadedPreviewBlueprint = null;
			this.previewWidget.clearMesh();
			return;
		}
		final long seqId = ++this.previewRequestSeqId;
		this.loadedPreviewBlueprint = null;
		this.previewWidget.setBlueprint(null, "§7⏳ Loading 3D Preview...");

		if (summary.isLocalFile()) {
			try {
				StructureBlueprint bp = BlueprintFileIO.loadLocalBlueprint(summary.localFilePath(), summary.id());
				if (seqId == this.previewRequestSeqId) {
					this.loadedPreviewBlueprint = bp;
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
					this.previewWidget.setBlueprint(null, "§c3D preview unavailable offline");
				} else {
					this.loadedPreviewBlueprint = bp;
					this.previewWidget.setBlueprint(bp, null);
				}
				updateWidgetVisibility();
			});
		});
	}

	private void importSelectedToWorld() {
		if (this.selectedSummary == null || this.loadedPreviewBlueprint == null || this.client == null) {
			return;
		}
		String uniqueId = BlueprintJsonCodec.resolveUniqueImportId(this.selectedSummary.id(), BlueprintRegistry.getAll());
		StructureBlueprint.Builder builder = StructureBlueprint.builder(uniqueId, this.loadedPreviewBlueprint.getName())
				.description(this.loadedPreviewBlueprint.getDescription());
		for (BlueprintBlock block : this.loadedPreviewBlueprint.getBlocks()) {
			if (block != null && block.state() != null && !block.state().isAir()) {
				builder.addBlock(block.offset(), block.state());
			}
		}
		StructureBlueprint imported = builder.build();
		ModClientNetworking.sendCreateCustomBlueprint(imported);
		BlueprintRegistry.registerCustomBlueprintFirst(imported);

		if (this.scepterStack != null && !this.scepterStack.isEmpty()) {
			CommandScepterItem.setBlueprintId(this.scepterStack, imported.getId());
		}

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

		this.client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 1.2F));
		if (this.client.player != null) {
			this.client.player.sendMessage(Text.literal(
					"§a✔ Imported §b" + imported.getName() + " §a(" + imported.getBlockCount() + " blocks) to your world!"), true);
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
		this.sliceDownBtn.visible = showPreviewPane;
		this.sliceResetBtn.visible = showPreviewPane;
		this.sliceUpBtn.visible = showPreviewPane;
		this.spinBtn.visible = showPreviewPane;
		this.resetCamBtn.visible = showPreviewPane;
		this.authorBtn.visible = showPreviewPane && this.selectedSummary != null
				&& !this.selectedSummary.authorUuid().isBlank();
		if (this.authorBtn.visible && this.selectedSummary != null) {
			String label = "§b👤 " + this.selectedSummary.authorName();
			if (this.textRenderer.getWidth(label) > 120) {
				label = this.textRenderer.trimToWidth(label, 114) + "…";
			}
			this.authorBtn.setMessage(Text.literal(label));
		}
		this.bomBtn.visible = showPreviewPane && this.loadedPreviewBlueprint != null;
		this.reportBtn.visible = showPreviewPane && this.selectedSummary != null && !this.selectedSummary.isLocalFile();
		this.importBtn.visible = showPreviewPane && this.selectedSummary != null;
		this.importBtn.active = this.importBtn.visible && this.loadedPreviewBlueprint != null;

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
		boolean showCategoryDropdown = this.activeTab != MarketplaceModels.FeedTab.TOP_CREATORS && this.categoryDropdown != null;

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
		if (this.previewWidget.mouseDragged(deltaX, deltaY)) {
			return true;
		}
		return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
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
			renderBomOverlay(context, winX + 174, winY + 72, 258, 122);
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

				String offTag = item.authorOfficial() ? " §a✔" : "";
				String sub = "§7" + item.authorName() + offTag + " §8• §e" + item.width() + "×" + item.height() + "×"
						+ item.length();
				if (this.textRenderer.getWidth(sub) > cardW - 10) {
					sub = this.textRenderer.trimToWidth(sub, cardW - 16) + "…";
				}
				context.drawTextWithShadow(this.textRenderer, Text.literal(sub), listX + 5, cy + 18, 0xAAAAAA);
			}
		}

		// Right 3D Viewport
		int vpX = winX + 174;
		int vpY = winY + 72;
		int vpW = 258;
		int vpH = 122;
		this.previewWidget.render(context, this.textRenderer, vpX, vpY, vpW, vpH);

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
			drawWrappedCenteredText(context, this.textRenderer, "§8Select a blueprint to inspect & install", vpX, detailY, vpW, detailH, 0x888888);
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
			String official = cs.official() ? " §a[✔ Official]" : "";
			String rankText = rankCol + "#" + rank + "  §f" + cs.username() + official;
			int maxRankW = Math.max(40, (WINDOW_WIDTH - 48) - statsW);
			if (this.textRenderer.getWidth(rankText) > maxRankW) {
				rankText = this.textRenderer.trimToWidth(rankText, Math.max(16, maxRankW - 6)) + "…";
			}
			context.drawTextWithShadow(this.textRenderer, Text.literal(rankText),
					winX + 20, rowY + 6, 0xFFFFFF);
		}
	}

	private void renderBomOverlay(DrawContext context, int vpX, int vpY, int vpW, int vpH) {
		context.fill(vpX + 8, vpY + 22, vpX + vpW - 8, vpY + vpH - 8, 0xF00B111A);
		context.drawBorder(vpX + 8, vpY + 22, vpW - 16, vpH - 30, 0xFFFFCC00);
		context.drawTextWithShadow(this.textRenderer, Text.literal("§e📋 Top Materials Required:"), vpX + 14, vpY + 28,
				0xFFCC00);
		List<MarketplaceModels.PaletteEntry> entries = BlueprintJsonCodec.computePaletteSummary(this.loadedPreviewBlueprint,
				6);
		int maxLineW = Math.max(40, vpW - 32);
		for (int i = 0; i < entries.size(); i++) {
			MarketplaceModels.PaletteEntry e = entries.get(i);
			Identifier id = Identifier.tryParse(e.blockId());
			String name = (id != null && Registries.BLOCK.containsId(id)) ? Registries.BLOCK.get(id).getName().getString()
					: e.blockId();
			String line = "§7• §f" + name + " §8×§b" + e.count();
			if (this.textRenderer.getWidth(line) > maxLineW) {
				line = this.textRenderer.trimToWidth(line, maxLineW - 6) + "…";
			}
			context.drawTextWithShadow(this.textRenderer, Text.literal(line), vpX + 16, vpY + 41 + i * 11, 0xFFFFFF);
		}
	}

	private static void drawWrappedCenteredText(
			DrawContext context,
			TextRenderer textRenderer,
			String text,
			int boxX,
			int boxY,
			int boxW,
			int boxH,
			int color
	) {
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
