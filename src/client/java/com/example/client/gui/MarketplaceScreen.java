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
import com.example.marketplace.MarketplaceModCompat;
import com.example.marketplace.MarketplaceModels;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ConfirmLinkScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

/**
 * Blueprint Marketplace (SBM) primary browser screen.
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
	private static final int VP_HEIGHT_DEFAULT = 122;
	private static final int VP_HEIGHT_WITH_BUNDLE = 107;
	private static final int DETAIL_HEIGHT_DEFAULT = 48;
	private static final int DETAIL_HEIGHT_WITH_BUNDLE = 63;
	public static final int NOTIF_PAGE_SIZE = 7;
	private static final int NOTIF_ROW_HEIGHT = 24;
	private static final int NOTIF_DD_WIDTH = 254;
	private static final int NOTIF_DD_HEIGHT = 212;

	private final ItemStack scepterStack;
	private final Screen parentScreen;

	private MarketplaceModels.FeedTab activeTab = MarketplaceModels.FeedTab.TRENDING;
	private MarketplaceModels.ModdedFilter moddedFilter = MarketplaceModels.ModdedFilter.ALL;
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
	private BlueprintJsonCodec.DecodedBlueprintResult loadedDecodeResult = null;
	private StructureBlueprint loadedPreviewBlueprint = null;
	private long previewRequestSeqId = 0L;
	private long feedRequestSeqId = 0L;
	private boolean preserveCurrentSelectionOnce = false;
	private boolean explicitExternalSelection = false;
	private boolean loadingFeed = false;
	private boolean offlineBanner = false;
	private String statusNotice = "";
	private static final int INFO_LINE_HEIGHT = 11;
	private boolean showBomOverlay = false;
	private List<MarketplaceModels.PaletteEntry> cachedBomEntries = List.of();
	private int bomScrollOffset = 0;
	private boolean bomScrollbarDragging = false;
	private boolean showInfoOverlay = false;
	private int infoScrollOffset = 0;
	private boolean infoScrollbarDragging = false;
	private List<InfoLine> cachedInfoLines = List.of();
	private MarketplaceModels.BlueprintSummary cachedInfoSummary = null;
	private StructureBlueprint cachedInfoBlueprint = null;
	private int cachedInfoWrapWidth = -1;
	private final Set<String> pendingImportIds = new HashSet<>();
	private final Set<String> pendingImportHashes = new HashSet<>();
	private String hoveredWorldBadgeTip = null;

	// Notification dropdown state
	private boolean showNotifDropdown = false;
	private boolean notifFilterMenuOpen = false;
	private boolean loadingNotifs = false;
	private boolean signingInForNotifs = false;
	private String notifStatusMsg = "";
	private MarketplaceModels.NotificationFilter notifFilter = MarketplaceModels.NotificationFilter.ALL;
	private int notifPage = 0;
	private MarketplaceModels.NotificationFeed notifFeed = MarketplaceModels.NotificationFeed.empty(false);

	private final Blueprint3DPreviewWidget previewWidget = new Blueprint3DPreviewWidget();
	private FeedTabDropdownWidget feedDropdown;
	private CategoryDropdownWidget categoryDropdown;
	private TextFieldWidget searchField;

	private final List<ButtonWidget> cardButtons = new ArrayList<>();
	private final List<ButtonWidget> creatorRowButtons = new ArrayList<>();
	private ButtonWidget notificationsBtn;
	private ButtonWidget myProfileBtn;
	private ButtonWidget moddedFilterBtn;
	private ButtonWidget prevPageBtn;
	private ButtonWidget nextPageBtn;
	private ButtonWidget feedbackBtn;
	private ButtonWidget topCloseBtn;
	private ButtonWidget closeBtn;
	private ButtonWidget refreshLocalBtn;

	private ButtonWidget sliceDownBtn;
	private ButtonWidget sliceResetBtn;
	private ButtonWidget sliceUpBtn;
	private ButtonWidget spinBtn;
	private ButtonWidget resetCamBtn;
	private ButtonWidget authorBtn;
	private ButtonWidget bundleBtn;
	private ButtonWidget bomBtn;
	private ButtonWidget infoBtn;
	private ButtonWidget reportBtn;
	private ButtonWidget deleteLocalBtn;
	private ButtonWidget modsBtn;
	private ButtonWidget importBtn;

	private MarketplaceModels.BlueprintSummary pendingDeleteLocalSummary = null;
	private ButtonWidget confirmDeleteLocalBtn;
	private ButtonWidget cancelDeleteLocalBtn;

	public MarketplaceScreen(ItemStack scepterStack, Screen parentScreen) {
		this(scepterStack, parentScreen, null);
	}

	public MarketplaceScreen(ItemStack scepterStack, Screen parentScreen,
			MarketplaceModels.BlueprintSummary initialFocus) {
		super(Text.literal("Blueprint Marketplace"));
		this.scepterStack = scepterStack;
		this.parentScreen = unwrapNonMarketplaceParent(parentScreen);
		this.selectedSummary = initialFocus;
		this.preserveCurrentSelectionOnce = initialFocus != null;
		this.explicitExternalSelection = initialFocus != null;
	}

	public Screen getParentScreen() {
		return this.parentScreen;
	}

	private static Screen unwrapNonMarketplaceParent(Screen candidate) {
		Screen cursor = candidate;
		for (int depth = 0; depth < 8 && cursor != null; depth++) {
			if (cursor instanceof MarketplaceScreen market) {
				cursor = market.getParentScreen();
			} else if (cursor instanceof CreatorProfileScreen profile) {
				cursor = profile.getParentScreen();
			} else if (cursor instanceof NotificationDetailScreen notif && notif.getParentMarketplace() != null) {
				cursor = notif.getParentMarketplace();
			} else {
				return cursor;
			}
		}
		return null;
	}

	@Override
	protected void init() {
		super.init();
		this.cardButtons.clear();
		this.creatorRowButtons.clear();
		if (this.selectedSummary != null) {
			this.preserveCurrentSelectionOnce = true;
		}

		if (this.client != null && this.client.runDirectory != null) {
			MarketplaceSessionCache.getInstance().setDiskCacheDir(
					this.client.runDirectory.toPath().resolve("cache").resolve("marketplace"));
		}

		int winX = (this.width - WINDOW_WIDTH) / 2;
		int winY = (this.height - WINDOW_HEIGHT) / 2;

		// Top bar: Notifications Bell + My Profile + Close
		this.notificationsBtn = ButtonWidget.builder(Text.literal("§7🔔"), b -> toggleNotificationsDropdown())
				.dimensions(winX + 300, winY + 5, 42, 18)
				.tooltip(Tooltip.of(Text.literal("§6Marketplace Notifications & Announcements")))
				.build();
		this.addDrawableChild(this.notificationsBtn);

		this.myProfileBtn = ButtonWidget.builder(Text.literal("§b👤 Profile"), b -> openOwnProfile())
				.dimensions(winX + 346, winY + 5, 62, 18)
				.tooltip(Tooltip.of(Text.literal("§bView your SBM Creator Profile, Pinned Builds & Social Links")))
				.build();
		this.addDrawableChild(this.myProfileBtn);

		this.topCloseBtn = ButtonWidget.builder(Text.literal("§7✕"), b -> closeScreen())
				.dimensions(winX + WINDOW_WIDTH - 24, winY + 5, 18, 18)
				.tooltip(Tooltip.of(Text.literal("Close (Esc)")))
				.build();
		this.addDrawableChild(this.topCloseBtn);

		updateNotificationBellButton();
		updateProfileStatusButton();

		// Row 3 Left: Search Bar positioned directly above the blueprint list
		this.searchField = new TextFieldWidget(this.textRenderer, winX + 10, winY + 50, 156, 16, Text.literal("Search"));
		this.searchField.setPlaceholder(Text.literal("§8🔍 Search builds..."));
		this.searchField.setText(this.searchQuery);
		this.searchField.setChangedListener(q -> {
			String clean = q != null ? q : "";
			if (!clean.equals(this.searchQuery)) {
				this.searchQuery = clean;
				this.page = 0;
				this.preserveCurrentSelectionOnce = false;
				loadActiveView();
			}
		});
		this.addDrawableChild(this.searchField);

		// Row 2: Feed Dropdown + Full-Width Curated Category Dropdown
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
					this.preserveCurrentSelectionOnce = false;
					loadActiveView();
				});
		this.categoryDropdown.initSearchField(this.textRenderer);

		// Directly below Search: All / Vanilla / Modded filter
		this.moddedFilterBtn = ButtonWidget.builder(getModdedFilterButtonText(), b -> cycleModdedFilter())
				.dimensions(winX + 10, winY + 69, 156, 15)
				.tooltip(getModdedFilterTooltip())
				.build();
		this.addDrawableChild(this.moddedFilterBtn);

		// Blueprint Mode: Left 5 Cards
		int listX = winX + 10;
		int listY = winY + 87;
		int cardW = 156;
		int cardH = 29;
		for (int i = 0; i < FEED_PAGE_SIZE; i++) {
			final int slot = i;
			ButtonWidget cb = new BlankCardButton(listX, listY + i * (cardH + 2), cardW, cardH, b -> {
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
		int vpH = getViewportHeight();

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

		int detailY = vpY + vpH + 4;
		this.authorBtn = ButtonWidget.builder(Text.literal("§b👤 Author"), b -> {
			if (this.selectedSummary != null && !this.selectedSummary.authorUuid().isBlank()) {
				openCreatorProfile(this.selectedSummary.authorUuid());
			}
		}).dimensions(vpX + 4, detailY + 3, 128, 15).build();
		this.addDrawableChild(this.authorBtn);

		this.bundleBtn = ButtonWidget.builder(Text.literal("§6📁 Bundle"), b -> {
			if (this.selectedSummary != null && !this.selectedSummary.authorUuid().isBlank()) {
				openCreatorProfile(this.selectedSummary.authorUuid(), this.selectedSummary.bundleId());
			}
		}).dimensions(vpX + 4, detailY + 28, vpW - 8, 13).build();
		this.addDrawableChild(this.bundleBtn);

		int btnY = detailY + (hasSelectedBundle() ? 43 : 29);
		this.bomBtn = ButtonWidget.builder(Text.literal("§e📋 BOM"), b -> {
			this.showNotifDropdown = false;
			this.showInfoOverlay = false;
			this.infoScrollbarDragging = false;
			this.showBomOverlay = !this.showBomOverlay;
			this.bomScrollOffset = 0;
			this.bomScrollbarDragging = false;
			updateWidgetVisibility();
		})
				.dimensions(vpX + 4, btnY, 44, 17)
				.tooltip(Tooltip.of(Text.literal("Toggle full scrollable materials list (BOM)")))
				.build();
		this.addDrawableChild(this.bomBtn);

		this.infoBtn = ButtonWidget.builder(Text.literal("§bℹ Info"), b -> {
			this.showNotifDropdown = false;
			this.showBomOverlay = false;
			this.bomScrollbarDragging = false;
			this.showInfoOverlay = !this.showInfoOverlay;
			this.infoScrollOffset = 0;
			this.infoScrollbarDragging = false;
			updateWidgetVisibility();
		})
				.dimensions(vpX + 50, btnY, 42, 17)
				.tooltip(Tooltip.of(Text.literal("View full unpruned title, description & build details")))
				.build();
		this.addDrawableChild(this.infoBtn);

		this.reportBtn = ButtonWidget.builder(Text.literal("§c⚑"), b -> openReportModal())
				.dimensions(vpX + 94, btnY, 20, 17)
				.tooltip(Tooltip.of(Text.literal("Report inappropriate blueprint")))
				.build();
		this.addDrawableChild(this.reportBtn);

		this.deleteLocalBtn = ButtonWidget.builder(Text.literal("§c🗑"), b -> promptDeleteLocalBlueprint())
				.dimensions(vpX + 94, btnY, 20, 17)
				.tooltip(Tooltip.of(Text.literal("§c🗑 Delete Local File\n§7Permanently delete this .blueprint.json file from disk.")))
				.build();
		this.addDrawableChild(this.deleteLocalBtn);

		this.modsBtn = ButtonWidget.builder(Text.literal("§d📦 Mods"), b -> openRequiredModsModal())
				.dimensions(vpX + 116, btnY, 46, 17)
				.tooltip(Tooltip.of(Text.literal("Inspect required mods & download links")))
				.build();
		this.addDrawableChild(this.modsBtn);

		this.importBtn = ButtonWidget.builder(Text.literal("§a📥 Add to My World"), b -> importSelectedToWorld())
				.dimensions(vpX + 116, btnY, 138, 17)
				.tooltip(Tooltip.of(Text.literal("Save blueprint into your world catalog & arm on Scepter")))
				.build();
		this.addDrawableChild(this.importBtn);

		// Bottom Bar
		int botY = winY + WINDOW_HEIGHT - 24;
		this.prevPageBtn = ButtonWidget.builder(Text.literal("◀"), b -> {
			if (this.page > 0) {
				this.page--;
				this.preserveCurrentSelectionOnce = false;
				loadActiveView();
			}
		}).dimensions(winX + 10, botY, 22, 18).build();
		this.nextPageBtn = ButtonWidget.builder(Text.literal("▶"), b -> {
			if ((this.activeTab == MarketplaceModels.FeedTab.TOP_CREATORS && this.creatorsHasMore)
					|| (this.activeTab != MarketplaceModels.FeedTab.TOP_CREATORS && this.hasMore)) {
				this.page++;
				this.preserveCurrentSelectionOnce = false;
				loadActiveView();
			}
		}).dimensions(winX + 144, botY, 22, 18).build();
		this.addDrawableChild(this.prevPageBtn);
		this.addDrawableChild(this.nextPageBtn);

		this.refreshLocalBtn = ButtonWidget.builder(Text.literal("§e🔄 Refresh Local"), b -> {
					this.preserveCurrentSelectionOnce = false;
					loadActiveView();
				})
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

		// Delete Local File Confirmation Modal Buttons
		this.pendingDeleteLocalSummary = null;
		int modalW = 248;
		int modalH = 98;
		int modalX = winX + (WINDOW_WIDTH - modalW) / 2;
		int modalY = winY + (WINDOW_HEIGHT - modalH) / 2;
		this.confirmDeleteLocalBtn = ButtonWidget.builder(Text.literal("§cDelete File"), b -> confirmDeleteLocalBlueprint())
				.dimensions(modalX + 20, modalY + modalH - 26, 98, 18)
				.build();
		this.confirmDeleteLocalBtn.visible = false;
		this.addDrawableChild(this.confirmDeleteLocalBtn);

		this.cancelDeleteLocalBtn = ButtonWidget.builder(Text.literal("§7Cancel"), b -> cancelDeleteLocalBlueprint())
				.dimensions(modalX + modalW - 118, modalY + modalH - 26, 98, 18)
				.build();
		this.cancelDeleteLocalBtn.visible = false;
		this.addDrawableChild(this.cancelDeleteLocalBtn);

		// On-demand category sync once per session, then load active feed & notification badge
		MarketplaceApiClient.getInstance().syncCategoriesOnceIfNeeded().thenRun(() -> {
			if (this.client != null) {
				this.client.execute(() -> {
					if (this.categoryDropdown != null) {
						this.categoryDropdown.setSelectedSlug(this.selectedCategorySlug);
					}
				});
			}
		});
		refreshNotifications(false);
		loadActiveView();
	}

	/**
	 * Focuses a blueprint resolved from an in-game {@code sbm://blueprint/<id>} notification deep link.
	 */
	public void focusExternalBlueprint(MarketplaceModels.BlueprintSummary summary) {
		if (summary == null) return;
		this.pendingDeleteLocalSummary = null;
		this.showNotifDropdown = false;
		this.notifFilterMenuOpen = false;
		this.showBomOverlay = false;
		this.bomScrollbarDragging = false;
		this.showInfoOverlay = false;
		this.infoScrollOffset = 0;
		this.infoScrollbarDragging = false;
		if (this.feedDropdown != null) {
			this.feedDropdown.close();
		}
		if (this.categoryDropdown != null) {
			this.categoryDropdown.close();
		}
		this.preserveCurrentSelectionOnce = true;
		this.explicitExternalSelection = true;
		if (this.activeTab == MarketplaceModels.FeedTab.TOP_CREATORS
				|| this.activeTab == MarketplaceModels.FeedTab.LOCAL) {
			this.activeTab = MarketplaceModels.FeedTab.TRENDING;
		}
		if (!this.moddedFilter.matches(summary.modded())) {
			this.moddedFilter = MarketplaceModels.ModdedFilter.ALL;
		}
		if (this.client != null && this.client.currentScreen == this) {
			selectSummary(summary);
		} else {
			this.selectedSummary = summary;
			this.loadedDecodeResult = null;
			this.loadedPreviewBlueprint = null;
			this.cachedBomEntries = List.of();
		}
		updateWidgetVisibility();
	}

	public void onNotificationDeletedFromChild(long notificationId) {
		MarketplaceModels.NotificationFeed snap = MarketplaceSessionCache.getInstance().getCachedNotificationsSnapshot();
		if (snap != null) {
			this.notifFeed = snap;
			clampNotifPage();
		}
		updateNotificationBellButton();
	}

	private void cycleModdedFilter() {
		this.moddedFilter = this.moddedFilter.next();
		this.page = 0;
		this.showBomOverlay = false;
		this.showInfoOverlay = false;
		this.infoScrollOffset = 0;
		this.infoScrollbarDragging = false;
		this.preserveCurrentSelectionOnce = false;
		loadActiveView();
	}

	private Text getModdedFilterButtonText() {
		return switch (this.moddedFilter) {
			case ALL -> Text.literal("§7Filter: §fAll §8(Vanilla & Mod)");
			case VANILLA -> Text.literal("§aFilter: §fVanilla Only");
			case MODDED -> Text.literal("§dFilter: §fModded Only");
		};
	}

	private Tooltip getModdedFilterTooltip() {
		return switch (this.moddedFilter) {
			case ALL -> Tooltip.of(Text.literal("§7Showing: §fAll Blueprints (Vanilla & Modded)\n§8Click to show Vanilla only."));
			case VANILLA -> Tooltip.of(Text.literal("§aShowing: §fVanilla Blueprints Only\n§8Click to show Modded only."));
			case MODDED -> Tooltip.of(Text.literal("§dShowing: §fModded Blueprints Only\n§8Click to show All blueprints."));
		};
	}

	private void switchTab(MarketplaceModels.FeedTab tab) {
		this.activeTab = tab;
		this.page = 0;
		this.showBomOverlay = false;
		this.showInfoOverlay = false;
		this.infoScrollOffset = 0;
		this.infoScrollbarDragging = false;
		this.pendingDeleteLocalSummary = null;
		this.preserveCurrentSelectionOnce = false;
		if (this.feedDropdown != null) {
			this.feedDropdown.setSelectedTab(tab);
		}
		if (tab == MarketplaceModels.FeedTab.TOP_CREATORS && this.categoryDropdown != null) {
			this.categoryDropdown.close();
		}
		loadActiveView();
	}

	private void loadActiveView() {
		final long reqSeq = ++this.feedRequestSeqId;
		updateWidgetVisibility();
		if (this.activeTab == MarketplaceModels.FeedTab.LOCAL) {
			loadLocalFilesView();
			return;
		}
		if (this.activeTab == MarketplaceModels.FeedTab.TOP_CREATORS) {
			this.loadingFeed = true;
			this.statusNotice = "Loading Top Creators...";
			MarketplaceApiClient.getInstance().fetchTopCreators(this.page, CREATORS_PAGE_SIZE, this.searchQuery).whenComplete((res, err) -> {
				if (this.client == null)
					return;
				this.client.execute(() -> {
					if (reqSeq != this.feedRequestSeqId) return;
					this.loadingFeed = false;
					if (err != null) {
						this.currentCreators = List.of();
						this.offlineBanner = true;
						this.statusNotice = MarketplaceApiClient.formatFetchErrorMessage(err);
					} else {
						List<MarketplaceModels.CreatorSummary> rawItems = res.data().items();
						this.currentCreators = filterCreatorsBySearch(rawItems);
						boolean clientFiltered = this.currentCreators.size() != rawItems.size();
						this.creatorsTotalCount = clientFiltered
								? this.currentCreators.size()
								: res.data().totalCount();
						this.creatorsHasMore = !clientFiltered && res.data().hasMore();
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
				this.moddedFilter,
				this.selectedCategorySlug,
				this.searchQuery,
				"",
				this.page,
				FEED_PAGE_SIZE).whenComplete((res, err) -> {
					if (this.client == null)
						return;
					this.client.execute(() -> {
						if (reqSeq != this.feedRequestSeqId) return;
						this.loadingFeed = false;
						if (err != null) {
							this.currentItems = List.of();
							this.offlineBanner = true;
							this.statusNotice = MarketplaceApiClient.formatFetchErrorMessage(err);
						} else {
							this.currentItems = res.data().items();
							this.totalCount = res.data().totalCount();
							this.hasMore = res.data().hasMore();
							this.offlineBanner = res.offlineFallback();
							this.statusNotice = res.statusMessage();
							if (this.page > 0 && this.currentItems.isEmpty() && this.totalCount > 0) {
								int clampedPage = Math.max(0, (this.totalCount - 1) / FEED_PAGE_SIZE);
								if (clampedPage < this.page) {
									this.page = clampedPage;
									this.preserveCurrentSelectionOnce = false;
									loadActiveView();
									return;
								}
							}
						}
						applyFeedSelectionAfterLoad();
						updateWidgetVisibility();
					});
				});
	}

	private void applyFeedSelectionAfterLoad() {
		boolean preserve = this.preserveCurrentSelectionOnce;
		boolean externalFocus = this.explicitExternalSelection;
		this.preserveCurrentSelectionOnce = false;
		this.explicitExternalSelection = false;
		if (preserve && this.selectedSummary != null) {
			boolean foundInFeed = false;
			for (MarketplaceModels.BlueprintSummary item : this.currentItems) {
				if (item.id().equals(this.selectedSummary.id())) {
					this.selectedSummary = item;
					foundInFeed = true;
					break;
				}
			}
			boolean deletedInSession = MarketplaceSessionCache.getInstance()
					.isBlueprintDeletedInSession(this.selectedSummary.id());
			boolean archivedSinceSelection = !this.selectedSummary.archived()
					&& MarketplaceSessionCache.getInstance().isBlueprintHiddenFromFeeds(this.selectedSummary.id());
			boolean dropStaleHiddenSelection = !foundInFeed
					&& !this.selectedSummary.isLocalFile()
					&& (deletedInSession || (!externalFocus && archivedSinceSelection));
			if (!dropStaleHiddenSelection) {
				if (this.loadedPreviewBlueprint == null) {
					loadPreviewForSelection(this.selectedSummary);
				} else if (this.previewWidget.getBlueprint() != this.loadedPreviewBlueprint) {
					this.previewWidget.setBlueprint(this.loadedPreviewBlueprint, null);
				}
				return;
			}
		}
		if (!this.currentItems.isEmpty()) {
			selectSummary(this.currentItems.get(0));
		} else {
			this.selectedSummary = null;
			this.loadedDecodeResult = null;
			this.loadedPreviewBlueprint = null;
			this.previewWidget.clearMesh();
		}
	}

	private void loadLocalFilesView() {
		Path dir = getLocalBlueprintsDir();
		List<MarketplaceModels.BlueprintSummary> all = BlueprintFileIO.scanLocalBlueprints(dir);
		List<MarketplaceModels.BlueprintSummary> filtered = new ArrayList<>();
		String q = this.searchQuery != null ? this.searchQuery.trim().toLowerCase() : "";
		for (MarketplaceModels.BlueprintSummary b : all) {
			if (!this.moddedFilter.matches(b.modded())) {
				continue;
			}
			String haystack = b.title() + " " + b.authorName() + " " + b.authorUuid() + " " + b.id();
			if (!matchesSearchTokens(haystack, q)) {
				continue;
			}
			filtered.add(b);
		}
		this.totalCount = filtered.size();
		int maxPage = Math.max(0, (filtered.size() + FEED_PAGE_SIZE - 1) / FEED_PAGE_SIZE - 1);
		if (this.page > maxPage) {
			this.page = maxPage;
		}
		int start = this.page * FEED_PAGE_SIZE;
		int end = Math.min(filtered.size(), start + FEED_PAGE_SIZE);
		this.currentItems = start < end ? filtered.subList(start, end) : List.of();
		this.hasMore = end < filtered.size();
		this.loadingFeed = false;
		this.offlineBanner = false;
		if (all.isEmpty()) {
			this.statusNotice = "No .blueprint.json files in .minecraft/blueprints/";
		} else if (filtered.isEmpty()) {
			this.statusNotice = "No matching " + this.moddedFilter.getLabel().toLowerCase(Locale.ROOT) + " local blueprints";
		} else {
			this.statusNotice = "";
		}
		applyFeedSelectionAfterLoad();
		updateWidgetVisibility();
	}

	private void selectSummary(MarketplaceModels.BlueprintSummary summary) {
		this.selectedSummary = summary;
		this.showBomOverlay = false;
		this.bomScrollOffset = 0;
		this.bomScrollbarDragging = false;
		this.showInfoOverlay = false;
		this.infoScrollOffset = 0;
		this.infoScrollbarDragging = false;
		this.cachedInfoSummary = null;
		this.cachedInfoBlueprint = null;
		this.cachedInfoLines = List.of();
		this.cachedBomEntries = List.of();
		this.loadedDecodeResult = null;
		loadPreviewForSelection(summary);
		updateWidgetVisibility();
	}

	private void loadPreviewForSelection(MarketplaceModels.BlueprintSummary summary) {
		if (summary == null) {
			this.loadedDecodeResult = null;
			this.loadedPreviewBlueprint = null;
			this.cachedBomEntries = List.of();
			this.previewWidget.clearMesh();
			return;
		}
		final long seqId = ++this.previewRequestSeqId;
		this.loadedDecodeResult = null;
		this.loadedPreviewBlueprint = null;
		this.cachedBomEntries = List.of();
		this.previewWidget.setBlueprint(null, "§7⏳ Loading 3D Preview...");

		if (summary.isLocalFile()) {
			try {
				BlueprintJsonCodec.DecodedBlueprintResult res = BlueprintFileIO.loadLocalBlueprintWithReport(summary.localFilePath(), summary.id());
				if (seqId == this.previewRequestSeqId) {
					applyDecodedPreviewResult(res, summary);
				}
			} catch (Exception e) {
				this.previewWidget.setBlueprint(null, "§cFailed to read local file");
			}
			return;
		}

		MarketplaceApiClient.getInstance().fetchBlueprintPayloadWithReport(summary).whenComplete((res, err) -> {
			if (this.client == null)
				return;
			this.client.execute(() -> {
				// Edge Case #2: Discard stale async responses if user clicked another card
				// rapidly
				if (seqId != this.previewRequestSeqId) {
					return;
				}
				if (err != null || res == null) {
					this.loadedDecodeResult = null;
					this.loadedPreviewBlueprint = null;
					this.cachedBomEntries = List.of();
					String msg = err != null ? MarketplaceApiClient.formatFetchErrorMessage(err) : "3D preview unavailable";
					this.previewWidget.setBlueprint(null, "§c" + msg);
				} else {
					applyDecodedPreviewResult(res, summary);
				}
				updateWidgetVisibility();
			});
		});
	}

	private void applyDecodedPreviewResult(
			BlueprintJsonCodec.DecodedBlueprintResult res,
			MarketplaceModels.BlueprintSummary summary
	) {
		this.loadedDecodeResult = res;
		StructureBlueprint bp = res != null ? res.blueprint() : null;
		this.loadedPreviewBlueprint = bp;
		if (summary != null) {
			MarketplaceSessionCache.getInstance().recordDecodedContentHash(summary.id(), res);
		}
		this.cachedBomEntries = (bp != null && bp.getBlockCount() > 0)
				? BlueprintJsonCodec.computePaletteSummary(bp, Integer.MAX_VALUE)
				: List.of();
		this.bomScrollOffset = 0;
		this.cachedInfoBlueprint = null;
		this.cachedInfoLines = List.of();

		if (bp != null && bp.getBlockCount() > 0) {
			this.previewWidget.setBlueprint(bp, null);
		} else if (res != null && res.hasMissingBlocks()) {
			List<String> names = getMissingModDisplayNames(summary, res);
			String modList = names.isEmpty() ? (res.missingBlockCount() + " block(s)") : String.join(", ", names);
			this.previewWidget.setBlueprint(null, "§d⚙ Modded Blueprint\n§7Missing: §f" + modList + "\n§8Click [📦 Mods] to download");
		} else {
			this.previewWidget.setBlueprint(null, "§8[ No 3D Structure Data ]");
		}
	}

	private List<String> getMissingModDisplayNames(
			MarketplaceModels.BlueprintSummary summary,
			BlueprintJsonCodec.DecodedBlueprintResult res
	) {
		Set<String> ids = new LinkedHashSet<>();
		List<String> names = new ArrayList<>();
		if (summary != null && summary.requiredMods() != null) {
			for (MarketplaceModels.RequiredMod rm : summary.requiredMods()) {
				if (rm == null || MarketplaceModCompat.isOwnOrVanillaNamespace(rm.modId())) continue;
				boolean loaded = MarketplaceModCompat.isModLoaded(rm.modId());
				int missingBlocks = res != null ? res.missingNamespaceCounts().getOrDefault(rm.modId(), 0) : 0;
				if ((!loaded || missingBlocks > 0) && ids.add(rm.modId())) {
					names.add(rm.displayName());
				}
			}
		}
		if (res != null && res.missingNamespaces() != null) {
			for (String ns : res.missingNamespaces()) {
				if (!MarketplaceModCompat.isOwnOrVanillaNamespace(ns) && ids.add(ns)) {
					names.add(MarketplaceModCompat.resolveInstalledModDisplayName(ns));
				}
			}
		}
		if (names.isEmpty() && res != null && res.hasMissingBlocks()) {
			String mcVer = summary != null && !summary.mcVersion().isBlank() ? summary.mcVersion() : "newer";
			names.add("Minecraft " + mcVer);
		}
		return names;
	}

	private boolean hasSelectedMissingRequirements() {
		if (this.selectedSummary == null) {
			return false;
		}
		if (this.selectedSummary.requiredMods() != null) {
			for (MarketplaceModels.RequiredMod rm : this.selectedSummary.requiredMods()) {
				if (rm != null && !MarketplaceModCompat.isOwnOrVanillaNamespace(rm.modId())
						&& !MarketplaceModCompat.isModLoaded(rm.modId())) {
					return true;
				}
			}
		}
		return this.loadedDecodeResult != null && this.loadedDecodeResult.hasMissingBlocks();
	}

	private void openRequiredModsModal() {
		if (this.client != null && this.selectedSummary != null) {
			this.showNotifDropdown = false;
			this.client.setScreen(new RequiredModsModalScreen(this, this.selectedSummary, this.loadedDecodeResult));
		}
	}

	private String getSelectedCanonicalImportId() {
		if (this.selectedSummary == null) {
			return null;
		}
		return BlueprintJsonCodec.canonicalImportId(this.selectedSummary.id());
	}

	private boolean isSelectedAlreadyInWorld() {
		return this.selectedSummary != null
			&& MarketplaceSessionCache.getInstance().isBlueprintInWorld(this.selectedSummary, this.loadedDecodeResult);
	}

	private boolean isSelectedImportPending() {
		String canonicalId = getSelectedCanonicalImportId();
		if (canonicalId != null && this.pendingImportIds.contains(canonicalId)) {
			return true;
		}
		if (this.loadedPreviewBlueprint != null && (this.loadedDecodeResult == null || !this.loadedDecodeResult.hasMissingBlocks())) {
			String hash = BlueprintJsonCodec.computeContentHashSafe(this.loadedPreviewBlueprint);
			return !hash.isBlank() && this.pendingImportHashes.contains(hash);
		}
		return false;
	}

	public void onWorldCatalogSynced() {
		this.pendingImportIds.clear();
		this.pendingImportHashes.clear();
		updateWidgetVisibility();
	}

	private void importSelectedToWorld() {
		if (this.selectedSummary == null || this.loadedPreviewBlueprint == null || this.client == null) {
			return;
		}
		if (hasSelectedMissingRequirements() || this.loadedPreviewBlueprint.getBlockCount() == 0) {
			if (this.client.player != null) {
				this.client.player.sendMessage(Text.literal("§c🔒 Missing required mod(s). Install them & relaunch Minecraft first!"), true);
			}
			openRequiredModsModal();
			return;
		}
		String canonicalId = getSelectedCanonicalImportId();
		if (canonicalId == null) {
			return;
		}
		if (isSelectedAlreadyInWorld() || isSelectedImportPending()) {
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
		String importedHash = BlueprintJsonCodec.computeContentHashSafe(imported);
		if (!importedHash.isBlank()) {
			this.pendingImportHashes.add(importedHash);
		}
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
		openCreatorProfile(uuid, "");
	}

	private void openCreatorProfile(String uuid, String initialBundleId) {
		if (this.client != null && uuid != null && !uuid.isBlank()) {
			this.client.setScreen(new CreatorProfileScreen(this, this.scepterStack, uuid, initialBundleId));
		}
	}

	private boolean hasSelectedBundle() {
		return this.selectedSummary != null
				&& !this.selectedSummary.isLocalFile()
				&& this.selectedSummary.hasBundle();
	}

	private int getViewportHeight() {
		return hasSelectedBundle() ? VP_HEIGHT_WITH_BUNDLE : VP_HEIGHT_DEFAULT;
	}

	private int getDetailsHeight() {
		return hasSelectedBundle() ? DETAIL_HEIGHT_WITH_BUNDLE : DETAIL_HEIGHT_DEFAULT;
	}

	private int getBomVisibleRows() {
		return Math.max(4, (getViewportHeight() - 4 - 19 - 15) / BOM_ROW_HEIGHT);
	}

	private static boolean isOwnBlueprint(MarketplaceModels.BlueprintSummary summary) {
		return summary != null
				&& !summary.isLocalFile()
				&& MarketplaceAuthManager.getInstance().isOwnProfileUuid(summary.authorUuid());
	}

	private void openReportModal() {
		if (this.client == null || this.selectedSummary == null || this.selectedSummary.isLocalFile()) {
			return;
		}
		if (isOwnBlueprint(this.selectedSummary)) {
			if (this.client.player != null) {
				this.client.player.sendMessage(Text.literal("§eYou cannot report your own blueprint."), true);
			}
			return;
		}
		this.client.setScreen(new MarketplaceReportModalScreen(
				this, false, this.selectedSummary.id(), this.selectedSummary.title(), this.selectedSummary.authorUuid()));
	}

	public static String buildFeedbackUrlWithProfileId(String profileId) {
		String base = MarketplaceConfig.getFeedbackUrl();
		if (profileId == null || profileId.isBlank()) {
			return base;
		}
		return base + "?profileId=" + profileId.trim().toLowerCase(Locale.ROOT);
	}

	private void openFeedbackForm() {
		UUID viewer = MarketplaceAuthManager.getInstance().getCurrentSessionUuidOrNull();
		String url = buildFeedbackUrlWithProfileId(viewer != null ? viewer.toString() : null);
		ConfirmLinkScreen.open(this, url, true);
	}

	private Path getLocalBlueprintsDir() {
		if (this.client != null && this.client.runDirectory != null) {
			return this.client.runDirectory.toPath().resolve("blueprints");
		}
		return Path.of("blueprints");
	}

	private void promptDeleteLocalBlueprint() {
		if (this.selectedSummary == null || !this.selectedSummary.isLocalFile() || this.selectedSummary.localFilePath() == null) {
			return;
		}
		this.showNotifDropdown = false;
		this.notifFilterMenuOpen = false;
		this.showBomOverlay = false;
		this.bomScrollbarDragging = false;
		this.showInfoOverlay = false;
		this.infoScrollOffset = 0;
		this.infoScrollbarDragging = false;
		if (this.feedDropdown != null) {
			this.feedDropdown.close();
		}
		if (this.categoryDropdown != null) {
			this.categoryDropdown.close();
		}
		this.pendingDeleteLocalSummary = this.selectedSummary;
		updateWidgetVisibility();
	}

	private void cancelDeleteLocalBlueprint() {
		this.pendingDeleteLocalSummary = null;
		updateWidgetVisibility();
	}

	private void confirmDeleteLocalBlueprint() {
		MarketplaceModels.BlueprintSummary target = this.pendingDeleteLocalSummary;
		this.pendingDeleteLocalSummary = null;
		if (target == null || !target.isLocalFile() || target.localFilePath() == null) {
			updateWidgetVisibility();
			return;
		}
		try {
			BlueprintFileIO.deleteLocalBlueprint(target.localFilePath(), getLocalBlueprintsDir());
			if (this.selectedSummary != null && target.localFilePath().equals(this.selectedSummary.localFilePath())) {
				this.selectedSummary = null;
				this.loadedDecodeResult = null;
				this.loadedPreviewBlueprint = null;
				this.cachedBomEntries = List.of();
				this.showInfoOverlay = false;
				this.infoScrollOffset = 0;
				this.infoScrollbarDragging = false;
				this.cachedInfoSummary = null;
				this.cachedInfoBlueprint = null;
				this.cachedInfoLines = List.of();
				this.previewWidget.clearMesh();
			}
			this.preserveCurrentSelectionOnce = false;
			if (this.client != null) {
				this.client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.8F));
				if (this.client.player != null) {
					Path fn = target.localFilePath().getFileName();
					String label = fn != null ? fn.toString() : target.title();
					this.client.player.sendMessage(Text.literal("§e🗑 Deleted local file: §f" + label), true);
				}
			}
			loadLocalFilesView();
		} catch (Exception e) {
			this.offlineBanner = true;
			this.statusNotice = "Delete failed: " + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
			updateWidgetVisibility();
		}
	}

	private void updateWidgetVisibility() {
		boolean isCreatorsTab = this.activeTab == MarketplaceModels.FeedTab.TOP_CREATORS;
		boolean isLocalTab = this.activeTab == MarketplaceModels.FeedTab.LOCAL;
		boolean deleteModalOpen = this.pendingDeleteLocalSummary != null;

		if (this.feedDropdown != null) {
			this.feedDropdown.setSelectedTab(this.activeTab);
		}

		for (int i = 0; i < this.cardButtons.size(); i++) {
			ButtonWidget cb = this.cardButtons.get(i);
			cb.visible = !isCreatorsTab && i < this.currentItems.size();
			cb.active = cb.visible && !deleteModalOpen;
		}
		for (int i = 0; i < this.creatorRowButtons.size(); i++) {
			ButtonWidget rb = this.creatorRowButtons.get(i);
			rb.visible = isCreatorsTab && i < this.currentCreators.size();
			rb.active = rb.visible && !deleteModalOpen;
		}

		boolean showPreviewPane = !isCreatorsTab;
		boolean bomOpen = showPreviewPane && this.showBomOverlay && this.loadedPreviewBlueprint != null;
		boolean infoOpen = showPreviewPane && this.showInfoOverlay && this.selectedSummary != null;
		boolean hidePreviewControls = bomOpen || infoOpen || this.showNotifDropdown;
		this.sliceDownBtn.visible = showPreviewPane && !hidePreviewControls;
		this.sliceResetBtn.visible = showPreviewPane && !hidePreviewControls;
		this.sliceUpBtn.visible = showPreviewPane && !hidePreviewControls;
		this.spinBtn.visible = showPreviewPane && !hidePreviewControls;
		this.resetCamBtn.visible = showPreviewPane && !hidePreviewControls;
		this.sliceDownBtn.active = this.sliceDownBtn.visible && !deleteModalOpen;
		this.sliceResetBtn.active = this.sliceResetBtn.visible && !deleteModalOpen;
		this.sliceUpBtn.active = this.sliceUpBtn.visible && !deleteModalOpen;
		this.spinBtn.active = this.spinBtn.visible && !deleteModalOpen;
		this.resetCamBtn.active = this.resetCamBtn.visible && !deleteModalOpen;
		if (this.searchField != null) {
			String placeholder = isCreatorsTab
					? "§8🔍 Creator name or ID..."
					: (isLocalTab ? "§8🔍 Filter local builds..." : "§8🔍 Build, creator, or ID...");
			this.searchField.setPlaceholder(Text.literal(placeholder));
			this.searchField.setEditable(!deleteModalOpen);
			if (deleteModalOpen) {
				this.searchField.setFocused(false);
			}
		}
		updateNotificationBellButton();
		updateProfileStatusButton();
		if (this.notificationsBtn != null) this.notificationsBtn.active = !deleteModalOpen;
		if (this.myProfileBtn != null) this.myProfileBtn.active = !deleteModalOpen;
		if (this.topCloseBtn != null) this.topCloseBtn.active = !deleteModalOpen;
		int winX = (this.width - WINDOW_WIDTH) / 2;
		int winY = (this.height - WINDOW_HEIGHT) / 2;
		int vpX = winX + 174;
		int vpY = winY + 72;
		int vpH = getViewportHeight();
		int detailY = vpY + vpH + 4;
		boolean showBundleBtn = showPreviewPane && hasSelectedBundle();
		int btnY = detailY + (showBundleBtn ? 43 : 29);

		this.authorBtn.setY(detailY + 3);
		this.authorBtn.visible = showPreviewPane && this.selectedSummary != null
				&& !this.selectedSummary.authorUuid().isBlank();
		this.authorBtn.active = this.authorBtn.visible && !deleteModalOpen;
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
		if (this.bundleBtn != null) {
			this.bundleBtn.setY(detailY + 28);
			this.bundleBtn.visible = showBundleBtn;
			if (showBundleBtn && this.selectedSummary != null) {
				String bName = !this.selectedSummary.bundleName().isBlank()
						? this.selectedSummary.bundleName()
						: "Folder";
				String bLabel = "§6📁 Bundle: §f" + bName;
				if (this.textRenderer.getWidth(bLabel) > 240) {
					bLabel = this.textRenderer.trimToWidth(bLabel, 234) + "…";
				}
				this.bundleBtn.setMessage(Text.literal(bLabel));
				this.bundleBtn.active = !deleteModalOpen && !this.selectedSummary.authorUuid().isBlank();
				this.bundleBtn.setTooltip(Tooltip.of(Text.literal(
						"§6📁 Folder: §f" + bName + "\n§7Click to view all builds in this folder on the creator's profile.")));
			}
		}
		if (this.moddedFilterBtn != null) {
			this.moddedFilterBtn.visible = !isCreatorsTab;
			this.moddedFilterBtn.active = !isCreatorsTab && !deleteModalOpen;
			this.moddedFilterBtn.setMessage(getModdedFilterButtonText());
			this.moddedFilterBtn.setTooltip(getModdedFilterTooltip());
		}

		int nextBtnX = vpX + 4;
		boolean showBomBtn = showPreviewPane && this.loadedPreviewBlueprint != null && this.loadedPreviewBlueprint.getBlockCount() > 0;
		this.bomBtn.setX(nextBtnX);
		this.bomBtn.setY(btnY);
		this.bomBtn.setWidth(44);
		this.bomBtn.visible = showBomBtn;
		this.bomBtn.active = this.bomBtn.visible && !deleteModalOpen;
		this.bomBtn.setMessage(Text.literal(bomOpen ? "§e✕ BOM" : "§e📋 BOM"));
		if (showBomBtn) {
			nextBtnX += 46;
		}

		boolean showInfoBtn = showPreviewPane && this.selectedSummary != null;
		if (this.infoBtn != null) {
			this.infoBtn.setX(nextBtnX);
			this.infoBtn.setY(btnY);
			this.infoBtn.setWidth(42);
			this.infoBtn.visible = showInfoBtn;
			this.infoBtn.active = showInfoBtn && !deleteModalOpen;
			this.infoBtn.setMessage(Text.literal(infoOpen ? "§b✕ Info" : "§bℹ Info"));
			if (showInfoBtn) {
				nextBtnX += 44;
			}
		}

		boolean showReportBtn = showPreviewPane && this.selectedSummary != null
				&& !this.selectedSummary.isLocalFile()
				&& !isOwnBlueprint(this.selectedSummary);
		this.reportBtn.setX(nextBtnX);
		this.reportBtn.setY(btnY);
		this.reportBtn.setWidth(20);
		this.reportBtn.visible = showReportBtn;
		this.reportBtn.active = showReportBtn && !deleteModalOpen;

		boolean showDeleteLocalBtn = showPreviewPane && this.selectedSummary != null
				&& this.selectedSummary.isLocalFile()
				&& this.selectedSummary.localFilePath() != null;
		if (this.deleteLocalBtn != null) {
			this.deleteLocalBtn.setX(nextBtnX);
			this.deleteLocalBtn.setY(btnY);
			this.deleteLocalBtn.setWidth(20);
			this.deleteLocalBtn.visible = showDeleteLocalBtn;
			this.deleteLocalBtn.active = showDeleteLocalBtn && !deleteModalOpen;
		}
		if (showReportBtn || showDeleteLocalBtn) {
			nextBtnX += 22;
		}

		boolean missingReqs = showPreviewPane && hasSelectedMissingRequirements();
		boolean showModsBtn = showPreviewPane && this.selectedSummary != null
				&& (this.selectedSummary.modded() || missingReqs);
		if (this.modsBtn != null) {
			this.modsBtn.setX(nextBtnX);
			this.modsBtn.setY(btnY);
			this.modsBtn.setWidth(46);
			this.modsBtn.visible = showModsBtn;
			this.modsBtn.active = showModsBtn && !deleteModalOpen;
			if (missingReqs) {
				this.modsBtn.setMessage(Text.literal("§c📦 Mods"));
				this.modsBtn.setTooltip(Tooltip.of(Text.literal("§cMissing required mod(s)!\n§7Click to view & open Modrinth / CurseForge links.")));
			} else {
				this.modsBtn.setMessage(Text.literal("§d📦 Mods"));
				this.modsBtn.setTooltip(Tooltip.of(Text.literal("§dAll required mods installed!\n§7Click to view mod dependencies.")));
			}
			if (showModsBtn) {
				nextBtnX += 48;
			}
		}

		int importWidth = Math.max(82, (vpX + 254) - nextBtnX);
		this.importBtn.setY(btnY);
		this.importBtn.visible = showPreviewPane && this.selectedSummary != null;
		this.importBtn.setX(nextBtnX);
		this.importBtn.setWidth(importWidth);

		boolean alreadyInWorld = this.importBtn.visible && isSelectedAlreadyInWorld();
		boolean importPending = this.importBtn.visible && !alreadyInWorld && isSelectedImportPending();
		boolean importsBlockedByServer = this.importBtn.visible && !com.example.client.config.ClientServerConfigTracker.isAllowCloudMarketplaceImports();
		int serverMaxBlocks = com.example.client.config.ClientServerConfigTracker.getMaxServerImportBlocks();
		boolean exceedsServerImportCap = this.importBtn.visible
				&& this.loadedPreviewBlueprint != null
				&& this.loadedPreviewBlueprint.getBlockCount() > serverMaxBlocks;
		boolean compactImport = importWidth < 104;
		if (alreadyInWorld) {
			this.importBtn.setMessage(Text.literal(compactImport ? "§7✔ In World" : "§7✔ In Your World"));
			this.importBtn.setTooltip(Tooltip.of(Text.literal("Already saved in your world catalog (delete it to re-import)")));
			this.importBtn.active = false;
		} else if (importPending) {
			this.importBtn.setMessage(Text.literal(compactImport ? "§7⏳ Saving..." : "§7⏳ Importing..."));
			this.importBtn.setTooltip(Tooltip.of(Text.literal("Sending blueprint to server...")));
			this.importBtn.active = false;
		} else if (importsBlockedByServer) {
			this.importBtn.setMessage(Text.literal(compactImport ? "§c🔒 Disabled" : "§c🔒 Imports Disabled"));
			this.importBtn.setTooltip(Tooltip.of(Text.literal("§c⚠ Disabled by server configuration (allowCloudMarketplaceImports=false).")));
			this.importBtn.active = false;
		} else if (exceedsServerImportCap) {
			this.importBtn.setMessage(Text.literal("§c🔒 Too Large"));
			this.importBtn.setTooltip(Tooltip.of(Text.literal("§c⚠ Exceeds server import cap (§f" + this.loadedPreviewBlueprint.getBlockCount() + " §c/ §f" + serverMaxBlocks + " §cblocks).")));
			this.importBtn.active = false;
		} else if (missingReqs) {
			List<String> missingNames = getMissingModDisplayNames(this.selectedSummary, this.loadedDecodeResult);
			String btnLabel = missingNames.size() == 1 ? "§c🔒 Need Mod" : (compactImport ? "§c🔒 Mods" : "§c🔒 Missing Mods");
			this.importBtn.setMessage(Text.literal(btnLabel));
			String tipMods = missingNames.isEmpty() ? "missing mod blocks" : String.join(", ", missingNames);
			this.importBtn.setTooltip(Tooltip.of(Text.literal("§c🔒 Import Locked — Missing: §f" + tipMods + "\n§7Click [📦 Mods] to download & relaunch Minecraft.")));
			this.importBtn.active = false;
		} else {
			String addLabel = importWidth >= 132
					? "§a📥 Add to My World"
					: (importWidth >= 104 ? "§a📥 Add to World" : "§a📥 Import");
			this.importBtn.setMessage(Text.literal(addLabel));
			this.importBtn.setTooltip(Tooltip.of(Text.literal("Save blueprint into your world catalog & arm on Scepter")));
			this.importBtn.active = !deleteModalOpen
					&& this.importBtn.visible
					&& this.loadedPreviewBlueprint != null
					&& this.loadedPreviewBlueprint.getBlockCount() > 0;
		}

		this.refreshLocalBtn.visible = isLocalTab;
		this.refreshLocalBtn.active = isLocalTab && !deleteModalOpen;
		this.feedbackBtn.active = !deleteModalOpen;
		this.closeBtn.active = !deleteModalOpen;
		this.prevPageBtn.active = !deleteModalOpen && this.page > 0;
		this.nextPageBtn.active = !deleteModalOpen && (isCreatorsTab ? this.creatorsHasMore : this.hasMore);

		if (this.confirmDeleteLocalBtn != null) {
			this.confirmDeleteLocalBtn.visible = deleteModalOpen;
			this.confirmDeleteLocalBtn.active = deleteModalOpen;
		}
		if (this.cancelDeleteLocalBtn != null) {
			this.cancelDeleteLocalBtn.visible = deleteModalOpen;
			this.cancelDeleteLocalBtn.active = deleteModalOpen;
		}
	}

	private void closeScreen() {
		this.pendingDeleteLocalSummary = null;
		this.showNotifDropdown = false;
		this.notifFilterMenuOpen = false;
		this.showBomOverlay = false;
		this.bomScrollbarDragging = false;
		this.showInfoOverlay = false;
		this.infoScrollOffset = 0;
		this.infoScrollbarDragging = false;
		if (this.feedDropdown != null) {
			this.feedDropdown.close();
		}
		if (this.categoryDropdown != null) {
			this.categoryDropdown.close();
		}
		if (this.client != null) {
			this.client.setScreen(this.parentScreen);
		}
	}

	@Override
	public void removed() {
		this.pendingDeleteLocalSummary = null;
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
		if (this.pendingDeleteLocalSummary != null) {
			if (this.confirmDeleteLocalBtn != null && this.confirmDeleteLocalBtn.mouseClicked(mouseX, mouseY, button)) {
				return true;
			}
			if (this.cancelDeleteLocalBtn != null && this.cancelDeleteLocalBtn.mouseClicked(mouseX, mouseY, button)) {
				return true;
			}
			return true;
		}
		if (button == GLFW.GLFW_MOUSE_BUTTON_1
				&& ((this.topCloseBtn != null && this.topCloseBtn.isMouseOver(mouseX, mouseY))
						|| (this.closeBtn != null && this.closeBtn.isMouseOver(mouseX, mouseY)))) {
			closeScreen();
			return true;
		}
		int winX = (this.width - WINDOW_WIDTH) / 2;
		int winY = (this.height - WINDOW_HEIGHT) / 2;

		// Notification dropdown takes highest input priority when open
		if (this.showNotifDropdown) {
			if (this.notificationsBtn != null && this.notificationsBtn.isMouseOver(mouseX, mouseY)) {
				this.showNotifDropdown = false;
				this.notifFilterMenuOpen = false;
				updateWidgetVisibility();
				return true;
			}
			int ddX = winX + WINDOW_WIDTH - NOTIF_DD_WIDTH - 10;
			int ddY = winY + 26;
			if (handleNotifDropdownClicked(mouseX, mouseY, button, ddX, ddY)) {
				if (this.searchField != null) {
					this.searchField.setFocused(false);
				}
				return true;
			}
			// Click outside notification dropdown closes it cleanly without firing underlying widgets
			this.showNotifDropdown = false;
			this.notifFilterMenuOpen = false;
			updateWidgetVisibility();
			return true;
		}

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
			if (handleBomMouseClicked(mouseX, mouseY, button, winX + 174, winY + 72, 258, getViewportHeight())) {
				if (this.searchField != null) {
					this.searchField.setFocused(false);
				}
				return true;
			}
		}
		if (this.activeTab != MarketplaceModels.FeedTab.TOP_CREATORS && this.showInfoOverlay
				&& this.selectedSummary != null) {
			if (handleInfoMouseClicked(mouseX, mouseY, button, winX + 174, winY + 72, 258, getViewportHeight())) {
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
			if (this.previewWidget.mouseClicked(mouseX, mouseY, button, winX + 174, winY + 72, 258, getViewportHeight())) {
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
			updateBomScrollFromMouseY(mouseY, winY + 72, getViewportHeight());
			return true;
		}
		if (this.infoScrollbarDragging && this.showInfoOverlay && this.selectedSummary != null) {
			int winY = (this.height - WINDOW_HEIGHT) / 2;
			updateInfoScrollFromMouseY(mouseY, winY + 72, getViewportHeight());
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
		if (this.infoScrollbarDragging) {
			this.infoScrollbarDragging = false;
			return true;
		}
		if (this.previewWidget.mouseReleased(button)) {
			return true;
		}
		return super.mouseReleased(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		if (this.pendingDeleteLocalSummary != null) {
			return true;
		}
		if (this.showNotifDropdown) {
			int winX = (this.width - WINDOW_WIDTH) / 2;
			int winY = (this.height - WINDOW_HEIGHT) / 2;
			int ddX = winX + WINDOW_WIDTH - NOTIF_DD_WIDTH - 10;
			int ddY = winY + 26;
			if (isInsideRect(mouseX, mouseY, ddX, ddY, NOTIF_DD_WIDTH, NOTIF_DD_HEIGHT)) {
				return true; // Clickable pagination only; block scroll from reaching 3D preview behind dropdown
			}
		}
		if (this.feedDropdown != null && this.feedDropdown.mouseScrolled(mouseX, mouseY, verticalAmount)) {
			return true;
		}
		if (this.categoryDropdown != null && this.categoryDropdown.mouseScrolled(mouseX, mouseY, verticalAmount)) {
			return true;
		}
		if (this.activeTab != MarketplaceModels.FeedTab.TOP_CREATORS) {
			int winX = (this.width - WINDOW_WIDTH) / 2;
			int winY = (this.height - WINDOW_HEIGHT) / 2;
			int vpH = getViewportHeight();
			if (this.showBomOverlay && this.loadedPreviewBlueprint != null
					&& isInsideRect(mouseX, mouseY, winX + 174, winY + 72, 258, vpH)) {
				int step = verticalAmount > 0 ? -1 : (verticalAmount < 0 ? 1 : 0);
				if (step != 0) {
					setBomScrollOffset(this.bomScrollOffset + step);
				}
				return true;
			}
			if (this.showInfoOverlay && this.selectedSummary != null
					&& isInsideRect(mouseX, mouseY, winX + 174, winY + 72, 258, vpH)) {
				int step = verticalAmount > 0 ? -1 : (verticalAmount < 0 ? 1 : 0);
				if (step != 0) {
					setInfoScrollOffset(this.infoScrollOffset + step, vpH);
				}
				return true;
			}
			if (this.previewWidget.mouseScrolled(mouseX, mouseY, verticalAmount, winX + 174, winY + 72, 258, vpH)) {
				return true;
			}
		}
		return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (this.pendingDeleteLocalSummary != null) {
			if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
				cancelDeleteLocalBlueprint();
				return true;
			}
			if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
				confirmDeleteLocalBlueprint();
				return true;
			}
			return true;
		}
		if (this.showNotifDropdown) {
			if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
				if (this.notifFilterMenuOpen) {
					this.notifFilterMenuOpen = false;
					return true;
				}
				this.showNotifDropdown = false;
				updateWidgetVisibility();
				return true;
			}
			if (keyCode == GLFW.GLFW_KEY_LEFT && this.notifPage > 0) {
				this.notifPage--;
				return true;
			}
			if (keyCode == GLFW.GLFW_KEY_RIGHT && this.notifPage + 1 < getNotifTotalPages()) {
				this.notifPage++;
				return true;
			}
			return true;
		}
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
				setBomScrollOffset(this.bomScrollOffset - getBomVisibleRows());
				return true;
			}
			if (keyCode == GLFW.GLFW_KEY_PAGE_DOWN) {
				setBomScrollOffset(this.bomScrollOffset + getBomVisibleRows());
				return true;
			}
		}
		if (this.showInfoOverlay && this.selectedSummary != null) {
			int vpH = getViewportHeight();
			if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
				this.showInfoOverlay = false;
				this.infoScrollbarDragging = false;
				updateWidgetVisibility();
				return true;
			}
			if (keyCode == GLFW.GLFW_KEY_UP) {
				setInfoScrollOffset(this.infoScrollOffset - 1, vpH);
				return true;
			}
			if (keyCode == GLFW.GLFW_KEY_DOWN) {
				setInfoScrollOffset(this.infoScrollOffset + 1, vpH);
				return true;
			}
			if (keyCode == GLFW.GLFW_KEY_PAGE_UP) {
				setInfoScrollOffset(this.infoScrollOffset - getInfoVisibleRows(vpH), vpH);
				return true;
			}
			if (keyCode == GLFW.GLFW_KEY_PAGE_DOWN) {
				setInfoScrollOffset(this.infoScrollOffset + getInfoVisibleRows(vpH), vpH);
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
		if (this.pendingDeleteLocalSummary != null) {
			return true;
		}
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
		context.drawTextWithShadow(this.textRenderer, Text.literal("§6✦ BLUEPRINT MARKETPLACE"), winX + 10, winY + 10,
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

		// Row 3 Right: Compact clamped Status / Heads-up Banner beside the relocated Search Bar
		int bannerX = winX + 174;
		int bannerY = winY + 50;
		int bannerW = 258;
		int bannerH = 16;
		boolean showAlertBanner = this.offlineBanner || (!this.loadingFeed && !this.statusNotice.isEmpty());
		context.fill(bannerX, bannerY, bannerX + bannerW, bannerY + bannerH, showAlertBanner ? 0x443A2E0E : 0x33141E28);
		context.drawBorder(bannerX, bannerY, bannerW, bannerH, showAlertBanner ? 0xAA8A6D1B : 0xFF1E2D3E);

		String headsUp = showAlertBanner
				? "§e⚠ " + this.statusNotice
				: "§7ℹ Marketplace feeds refresh every hour.";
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

		this.hoveredWorldBadgeTip = null;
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

		boolean deleteModalOpen = this.pendingDeleteLocalSummary != null;
		boolean suppressHover = this.showNotifDropdown || deleteModalOpen;
		super.render(context, suppressHover ? -1 : mouseX, suppressHover ? -1 : mouseY, delta);

		// BOM / Info Popup inside right viewport if toggled
		if (this.showBomOverlay && this.loadedPreviewBlueprint != null) {
			renderBomOverlay(context, winX + 174, winY + 72, 258, getViewportHeight(), mouseX, mouseY);
		} else if (this.showInfoOverlay && this.selectedSummary != null) {
			renderInfoOverlay(context, winX + 174, winY + 72, 258, getViewportHeight(), mouseX, mouseY);
		}

		boolean anyDropdownOpen = deleteModalOpen
				|| this.showNotifDropdown
				|| (this.feedDropdown != null && this.feedDropdown.isExpanded())
				|| (this.activeTab != MarketplaceModels.FeedTab.TOP_CREATORS && this.categoryDropdown != null
						&& this.categoryDropdown.isExpanded());
		if (truncatedHeadsUp && !anyDropdownOpen
				&& mouseX >= bannerX && mouseX < bannerX + bannerW
				&& mouseY >= bannerY && mouseY < bannerY + bannerH) {
			context.drawTooltip(this.textRenderer, Text.literal(headsUp), mouseX, mouseY);
		} else if (!anyDropdownOpen && this.hoveredWorldBadgeTip != null) {
			context.drawTooltip(this.textRenderer, Text.literal(this.hoveredWorldBadgeTip), mouseX, mouseY);
		} else if (!anyDropdownOpen && !this.showBomOverlay && !this.showInfoOverlay
				&& this.activeTab != MarketplaceModels.FeedTab.TOP_CREATORS
				&& this.loadedPreviewBlueprint != null) {
			BlockState hoveredState = this.previewWidget.pickHoveredBlockState(mouseX, mouseY);
			List<Text> blockTip = Blueprint3DPreviewWidget.buildBlockHoverTooltip(hoveredState);
			if (!blockTip.isEmpty()) {
				context.drawTooltip(this.textRenderer, blockTip, mouseX, mouseY);
			}
		}

		// Dropdown expanded overlays rendered on top Z-layer
		if (this.feedDropdown != null) {
			this.feedDropdown.renderOverlay(context, this.textRenderer, mouseX, mouseY, delta);
		}
		if (this.activeTab != MarketplaceModels.FeedTab.TOP_CREATORS && this.categoryDropdown != null) {
			this.categoryDropdown.renderOverlay(context, this.textRenderer, mouseX, mouseY, delta);
		}
		if (this.showNotifDropdown) {
			int ddX = winX + WINDOW_WIDTH - NOTIF_DD_WIDTH - 10;
			int ddY = winY + 26;
			renderNotifDropdownOverlay(context, ddX, ddY, mouseX, mouseY);
		}
		if (deleteModalOpen) {
			renderDeleteLocalFileModal(context, winX, winY, mouseX, mouseY, delta);
		}
	}

	private void renderDeleteLocalFileModal(
			DrawContext context,
			int winX,
			int winY,
			int mouseX,
			int mouseY,
			float delta
	) {
		MarketplaceModels.BlueprintSummary target = this.pendingDeleteLocalSummary;
		if (target == null) {
			return;
		}
		context.getMatrices().push();
		context.getMatrices().translate(0.0F, 0.0F, 220.0F);
		context.fill(winX, winY, winX + WINDOW_WIDTH, winY + WINDOW_HEIGHT, 0xAA060A10);

		int modalW = 248;
		int modalH = 98;
		int modalX = winX + (WINDOW_WIDTH - modalW) / 2;
		int modalY = winY + (WINDOW_HEIGHT - modalH) / 2;
		context.fill(modalX, modalY, modalX + modalW, modalY + modalH, 0xF5141C28);
		context.drawBorder(modalX, modalY, modalW, modalH, 0xFFFF5555);
		context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("§c🗑 Delete Local Blueprint File?"),
				modalX + modalW / 2, modalY + 10, 0xFF6666);

		Path p = target.localFilePath();
		String fileName = (p != null && p.getFileName() != null) ? p.getFileName().toString() : target.title();
		String displayFile = "§f" + fileName;
		if (this.textRenderer.getWidth(displayFile) > modalW - 24) {
			displayFile = this.textRenderer.trimToWidth(displayFile, modalW - 30) + "…";
		}
		context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(displayFile),
				modalX + modalW / 2, modalY + 28, 0xFFFFFF);
		context.drawCenteredTextWithShadow(this.textRenderer,
				Text.literal("§7Removes file from .minecraft/blueprints/"),
				modalX + modalW / 2, modalY + 43, 0xAAAAAA);
		context.drawCenteredTextWithShadow(this.textRenderer,
				Text.literal("§8(Copies already added to your world stay intact.)"),
				modalX + modalW / 2, modalY + 55, 0x888888);

		if (this.confirmDeleteLocalBtn != null) {
			this.confirmDeleteLocalBtn.render(context, mouseX, mouseY, delta);
		}
		if (this.cancelDeleteLocalBtn != null) {
			this.cancelDeleteLocalBtn.render(context, mouseX, mouseY, delta);
		}
		context.getMatrices().pop();
	}

	private void renderBlueprintBrowser(DrawContext context, int winX, int winY, int mouseX, int mouseY) {
		int listX = winX + 10;
		int listY = winY + 87;
		int cardW = 156;
		int cardH = 29;
		int listH = FEED_PAGE_SIZE * cardH + (FEED_PAGE_SIZE - 1) * 2;

		if (this.currentItems.isEmpty()) {
			context.fill(listX, listY, listX + cardW, listY + listH, 0x880D141F);
			context.drawBorder(listX, listY, cardW, listH, 0xFF1E2D3E);
			String msg = this.loadingFeed ? "§7⏳ Loading..."
					: (this.statusNotice.isEmpty() ? "§8[ No matching blueprints ]" : "§8" + this.statusNotice);
			drawWrappedCenteredText(context, this.textRenderer, msg, listX, listY, cardW, listH, 0x888888);
		} else {
			for (int i = 0; i < FEED_PAGE_SIZE && i < this.currentItems.size(); i++) {
				MarketplaceModels.BlueprintSummary item = this.currentItems.get(i);
				int cy = listY + i * (cardH + 2);
				boolean sel = this.selectedSummary != null && item.id().equals(this.selectedSummary.id());
				boolean hov = mouseX >= listX && mouseX < listX + cardW && mouseY >= cy && mouseY < cy + cardH;
				context.fill(listX, cy, listX + cardW, cy + cardH, sel ? 0x662979FF : (hov ? 0x551E2D3E : 0x44141E28));
				context.drawBorder(listX, cy, cardW, cardH, sel ? 0xFF00E5FF : (hov ? 0xFF4A688F : 0xFF2A3D54));

				boolean inWorld = MarketplaceSessionCache.getInstance().isBlueprintInWorld(item);
				String rawDlBadge = item.isLocalFile() ? "§6[File]" : "§b📥 " + MarketplaceModels.formatCompactCount(item.downloads());
				String dlBadge = inWorld ? ("§a✔ " + rawDlBadge) : rawDlBadge;
				int badgeW = this.textRenderer.getWidth(dlBadge);
				int badgeX = listX + cardW - badgeW - 5;
				if (inWorld) {
					int checkW = this.textRenderer.getWidth("§a✔");
					if (mouseX >= badgeX - 1 && mouseX <= badgeX + checkW + 1 && mouseY >= cy && mouseY < cy + 14) {
						this.hoveredWorldBadgeTip = "§a✔ Already in your current world";
					}
				}
				String title = (sel ? "§b▶ §f" : "§f") + item.title();
				int maxTW = cardW - badgeW - 14;
				if (this.textRenderer.getWidth(title) > maxTW) {
					title = this.textRenderer.trimToWidth(title, Math.max(12, maxTW - 6)) + "…";
				}
				context.drawTextWithShadow(this.textRenderer, Text.literal(title), listX + 5, cy + 4, 0xFFFFFF);
				context.drawTextWithShadow(this.textRenderer, Text.literal(dlBadge), badgeX, cy + 4, 0x55FFFF);

				String offTag = item.authorFounder() ? " §6♛" : (item.authorOfficial() ? " §a✔" : "");
				String modBadge = item.modded() ? " §d[Mod]" : "";
				String sub = "§7" + item.authorName() + offTag + modBadge + " §8• §e" + item.width() + "×" + item.height() + "×"
						+ item.length();
				if (this.textRenderer.getWidth(sub) > cardW - 10) {
					sub = this.textRenderer.trimToWidth(sub, cardW - 16) + "…";
				}
				context.drawTextWithShadow(this.textRenderer, Text.literal(sub), listX + 5, cy + 16, 0xAAAAAA);
			}
		}

		// Right 3D Viewport (skipped while BOM or Notification dropdown is open so 3D blocks /
		// deferred text never bleed through overlays)
		int vpX = winX + 174;
		int vpY = winY + 72;
		int vpW = 258;
		int vpH = getViewportHeight();
		if ((this.showBomOverlay && this.loadedPreviewBlueprint != null)
				|| (this.showInfoOverlay && this.selectedSummary != null)
				|| this.showNotifDropdown) {
			context.fill(vpX, vpY, vpX + vpW, vpY + vpH, 0xFF0A0F16);
			context.drawBorder(vpX, vpY, vpW, vpH, 0xFF2A3D54);
		} else {
			this.previewWidget.render(context, this.textRenderer, vpX, vpY, vpW, vpH);
		}

		// Details Card below Viewport
		int detailY = vpY + vpH + 4;
		int detailH = getDetailsHeight();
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
			String modTag = this.selectedSummary.modded()
					? (hasSelectedMissingRequirements() ? " §8| §c⚠ Missing Mods" : " §8| §d⚙ Modded")
					: "";
			String dims = "§e" + this.selectedSummary.width() + "×" + this.selectedSummary.height() + "×"
					+ this.selectedSummary.length()
					+ " §8| §b" + this.selectedSummary.totalBlocks() + "b §8| §d" + catName + modTag;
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
					: (!this.statusNotice.isEmpty()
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

	public static boolean matchesSearchTokens(String haystack, String query) {
		if (query == null || query.isBlank()) {
			return true;
		}
		String hay = haystack != null ? haystack.toLowerCase(Locale.ROOT) : "";
		String hayNoDash = hay.replace("-", "");
		for (String rawTok : query.trim().toLowerCase(Locale.ROOT).split("\\s+")) {
			if (rawTok.isEmpty()) continue;
			String tokNoDash = rawTok.replace("-", "");
			if (!hay.contains(rawTok) && !hayNoDash.contains(tokNoDash)) {
				return false;
			}
		}
		return true;
	}

	private List<MarketplaceModels.CreatorSummary> filterCreatorsBySearch(List<MarketplaceModels.CreatorSummary> list) {
		if (list == null || list.isEmpty() || this.searchQuery == null || this.searchQuery.isBlank()) {
			return list != null ? list : List.of();
		}
		List<MarketplaceModels.CreatorSummary> out = new ArrayList<>();
		for (MarketplaceModels.CreatorSummary c : list) {
			if (matchesSearchTokens(c.username() + " " + c.uuid(), this.searchQuery)) {
				out.add(c);
			}
		}
		return List.copyOf(out);
	}

	private void toggleNotificationsDropdown() {
		this.showNotifDropdown = !this.showNotifDropdown;
		this.notifFilterMenuOpen = false;
		if (this.showNotifDropdown) {
			this.showBomOverlay = false;
			this.bomScrollbarDragging = false;
			this.showInfoOverlay = false;
			this.infoScrollbarDragging = false;
			if (this.feedDropdown != null) this.feedDropdown.close();
			if (this.categoryDropdown != null) this.categoryDropdown.close();
			if (this.searchField != null) this.searchField.setFocused(false);
			this.notifPage = 0;
			refreshNotifications(false);
		}
		updateWidgetVisibility();
	}

	private void refreshNotifications(boolean forceRefresh) {
		refreshNotifications(forceRefresh, false);
	}

	private void refreshNotifications(boolean forceRefresh, boolean preserveStatusMsg) {
		this.loadingNotifs = true;
		if (!preserveStatusMsg) {
			this.notifStatusMsg = "";
		}
		MarketplaceApiClient.getInstance().fetchNotificationsWithStatus(forceRefresh).whenComplete((res, err) -> {
			if (this.client == null) return;
			this.client.execute(() -> {
				this.loadingNotifs = false;
				if (err != null || res == null) {
					if (!preserveStatusMsg || this.notifStatusMsg.isEmpty()) {
						this.notifStatusMsg = MarketplaceApiClient.formatFetchErrorMessage(err);
					}
				} else {
					if (res.feed() != null) {
						this.notifFeed = res.feed();
						clampNotifPage();
					}
					if (!preserveStatusMsg || this.notifStatusMsg.isEmpty()) {
						this.notifStatusMsg = res.statusMessage() != null ? res.statusMessage() : "";
					}
				}
				updateNotificationBellButton();
				updateProfileStatusButton();
			});
		});
	}

	private void handleNotifRefreshClicked() {
		if (this.signingInForNotifs || this.loadingNotifs) {
			return;
		}
		boolean hasAuth = MarketplaceApiClient.getInstance().hasActiveSession()
				|| MarketplaceApiClient.getInstance().hasAuthenticatedThisSession();
		if (!hasAuth) {
			if (MarketplaceConfig.isPlaceholderUrl()) {
				refreshNotifications(true);
				return;
			}
			String sessionIssue = MarketplaceAuthManager.getInstance().getOnlineSessionIssue();
			if (sessionIssue != null) {
				this.notifStatusMsg = "§e" + sessionIssue;
				refreshNotifications(true, true);
				return;
			}
			triggerSignInForPersonalNotifications(this.notifFilter != MarketplaceModels.NotificationFilter.PERSONAL);
			return;
		}
		refreshNotifications(true);
	}

	private void triggerSignInForPersonalNotifications() {
		triggerSignInForPersonalNotifications(false);
	}

	private void triggerSignInForPersonalNotifications(boolean fallbackPublicOnError) {
		if (this.signingInForNotifs) return;
		this.signingInForNotifs = true;
		this.notifStatusMsg = "§7⏳ Verifying Mojang session...";
		MarketplaceApiClient.getInstance().authenticateSilentlyAndSyncNotifications().whenComplete((feed, err) -> {
			if (this.client == null) return;
			this.client.execute(() -> {
				this.signingInForNotifs = false;
				if (err != null || feed == null) {
					String msg = err != null
							? MarketplaceApiClient.formatFetchErrorMessage(err)
							: "Sign-in unavailable";
					this.notifStatusMsg = "§c" + msg;
					updateNotificationBellButton();
					updateProfileStatusButton();
					if (fallbackPublicOnError) {
						refreshNotifications(true, true);
					}
				} else {
					this.notifFeed = feed;
					this.notifStatusMsg = "";
					clampNotifPage();
					updateNotificationBellButton();
					updateProfileStatusButton();
					if (this.activeTab == MarketplaceModels.FeedTab.FOLLOWING) {
						loadActiveView();
					}
				}
			});
		});
	}

	private void updateProfileStatusButton() {
		if (this.myProfileBtn == null) return;
		if (MarketplaceAuthManager.getInstance().isAccountBanned()) {
			this.myProfileBtn.setMessage(Text.literal("§c⚠ Banned"));
			this.myProfileBtn.setTooltip(Tooltip.of(Text.literal("§cYour SBM account is banned.\n§7Click to view ban details or submit an appeal.")));
		} else if (MarketplaceAuthManager.getInstance().isAccountDeleted()) {
			this.myProfileBtn.setMessage(Text.literal("§e🗑 Deleted"));
			this.myProfileBtn.setTooltip(Tooltip.of(Text.literal("§eYour SBM account was deleted (7-day re-creation cooldown active).")));
		} else {
			this.myProfileBtn.setMessage(Text.literal("§b👤 Profile"));
			this.myProfileBtn.setTooltip(Tooltip.of(Text.literal("§bView your SBM Creator Profile, Pinned Builds & Social Links")));
		}
	}

	private void updateNotificationBellButton() {
		if (this.notificationsBtn == null) return;
		int unread = this.notifFeed != null ? Math.max(0, this.notifFeed.unreadCount()) : 0;
		if (unread > 0) {
			String badge = unread > 99 ? "99+" : String.valueOf(unread);
			this.notificationsBtn.setMessage(Text.literal("§6🔔 §e" + badge));
			this.notificationsBtn.setTooltip(Tooltip.of(Text.literal("§6" + unread + " unread notification(s)")));
		} else {
			this.notificationsBtn.setMessage(Text.literal("§7🔔"));
			this.notificationsBtn.setTooltip(Tooltip.of(Text.literal("§7Notifications (all caught up)")));
		}
	}

	private List<MarketplaceModels.NotificationItem> getFilteredNotifications() {
		if (this.notifFeed == null || this.notifFeed.items().isEmpty()) {
			return List.of();
		}
		List<MarketplaceModels.NotificationItem> all = this.notifFeed.items();
		if (this.notifFilter == MarketplaceModels.NotificationFilter.ALL) {
			return all;
		}
		List<MarketplaceModels.NotificationItem> out = new ArrayList<>();
		for (MarketplaceModels.NotificationItem item : all) {
			if (this.notifFilter == MarketplaceModels.NotificationFilter.ANNOUNCEMENTS && item.global()) {
				out.add(item);
			} else if (this.notifFilter == MarketplaceModels.NotificationFilter.PERSONAL && !item.global()) {
				out.add(item);
			}
		}
		return out;
	}

	private int getNotifTotalPages() {
		int count = getFilteredNotifications().size();
		return Math.max(1, (count + NOTIF_PAGE_SIZE - 1) / NOTIF_PAGE_SIZE);
	}

	private void clampNotifPage() {
		int maxPage = Math.max(0, getNotifTotalPages() - 1);
		if (this.notifPage > maxPage) this.notifPage = maxPage;
		if (this.notifPage < 0) this.notifPage = 0;
	}

	private void selectNotifFilter(MarketplaceModels.NotificationFilter nextFilter) {
		this.notifFilter = nextFilter != null ? nextFilter : MarketplaceModels.NotificationFilter.ALL;
		this.notifPage = 0;
		this.notifFilterMenuOpen = false;
		if (this.notifFilter == MarketplaceModels.NotificationFilter.PERSONAL) {
			if (!MarketplaceApiClient.getInstance().hasActiveSession()
					&& !MarketplaceApiClient.getInstance().hasAuthenticatedThisSession()
					&& !MarketplaceConfig.isPlaceholderUrl()) {
				triggerSignInForPersonalNotifications();
			} else if (MarketplaceApiClient.getInstance().hasAuthenticatedThisSession()
					&& (this.notifFeed == null || !this.notifFeed.authenticated())) {
				refreshNotifications(true);
			}
		}
	}

	private boolean handleNotifDropdownClicked(double mouseX, double mouseY, int button, int ddX, int ddY) {
		if (!isInsideRect(mouseX, mouseY, ddX, ddY, NOTIF_DD_WIDTH, NOTIF_DD_HEIGHT)) {
			return false;
		}
		if (button != 0) {
			return true;
		}

		// Top bar: Filter dropdown (All / Announcements / Personal) + Read All + Refresh
		int tabY = ddY + 4;
		int tabH = 14;
		int filterX = ddX + 4;
		int filterW = 146;
		int menuY = tabY + tabH + 1;
		int rowH = 16;
		MarketplaceModels.NotificationFilter[] filterOpts = MarketplaceModels.NotificationFilter.values();

		if (this.notifFilterMenuOpen) {
			if (isInsideRect(mouseX, mouseY, filterX, menuY, filterW, filterOpts.length * rowH)) {
				int idx = (int) ((mouseY - menuY) / rowH);
				if (idx >= 0 && idx < filterOpts.length) {
					selectNotifFilter(filterOpts[idx]);
				}
				return true;
			}
			this.notifFilterMenuOpen = false;
			return true;
		}

		if (isInsideRect(mouseX, mouseY, filterX, tabY, filterW, tabH)) {
			this.notifFilterMenuOpen = !this.notifFilterMenuOpen;
			return true;
		}
		// Mark All Read button
		int markX = ddX + NOTIF_DD_WIDTH - 68;
		if (isInsideRect(mouseX, mouseY, markX, tabY, 48, tabH)) {
			MarketplaceApiClient.getInstance().markAllNotificationsRead();
			MarketplaceModels.NotificationFeed snap = MarketplaceSessionCache.getInstance().getCachedNotificationsSnapshot();
			if (snap != null) {
				this.notifFeed = snap;
			}
			updateNotificationBellButton();
			return true;
		}
		// Refresh button (triggers Mojang sign-in when unauthenticated, or force-refreshes inbox when signed in)
		int refX = ddX + NOTIF_DD_WIDTH - 18;
		if (isInsideRect(mouseX, mouseY, refX, tabY, 14, tabH)) {
			handleNotifRefreshClicked();
			return true;
		}

		// Unauthenticated sign-in prompt button inside Personal tab
		int listY = ddY + 22;
		int listH = NOTIF_PAGE_SIZE * NOTIF_ROW_HEIGHT;
		boolean hasNotifAuth = MarketplaceApiClient.getInstance().hasActiveSession()
				|| MarketplaceApiClient.getInstance().hasAuthenticatedThisSession();
		if (this.notifFilter == MarketplaceModels.NotificationFilter.PERSONAL && !hasNotifAuth) {
			int signBtnX = ddX + 34;
			int signBtnY = listY + 78;
			if (isInsideRect(mouseX, mouseY, signBtnX, signBtnY, NOTIF_DD_WIDTH - 68, 20)) {
				triggerSignInForPersonalNotifications();
			}
			return true;
		}

		// 7 Notification Preview Rows
		List<MarketplaceModels.NotificationItem> filtered = getFilteredNotifications();
		clampNotifPage();
		int start = this.notifPage * NOTIF_PAGE_SIZE;
		for (int i = 0; i < NOTIF_PAGE_SIZE && (start + i) < filtered.size(); i++) {
			int ry = listY + i * NOTIF_ROW_HEIGHT;
			if (isInsideRect(mouseX, mouseY, ddX + 4, ry, NOTIF_DD_WIDTH - 8, NOTIF_ROW_HEIGHT - 1)) {
				MarketplaceModels.NotificationItem clicked = filtered.get(start + i);
				if (!clicked.read()) {
					MarketplaceApiClient.getInstance().markNotificationRead(clicked);
					MarketplaceModels.NotificationFeed snap = MarketplaceSessionCache.getInstance().getCachedNotificationsSnapshot();
					if (snap != null) {
						this.notifFeed = snap;
					}
					updateNotificationBellButton();
				}
				this.showNotifDropdown = false;
				updateWidgetVisibility();
				if (this.client != null) {
					this.client.setScreen(new NotificationDetailScreen(this, this.scepterStack, clicked.withRead(true)));
				}
				return true;
			}
		}

		// Footer clickable pagination: ◀ Page X / Y ▶
		int footY = listY + listH + 3;
		int totalPages = getNotifTotalPages();
		if (isInsideRect(mouseX, mouseY, ddX + 6, footY, 20, 14) && this.notifPage > 0) {
			this.notifPage--;
			return true;
		}
		if (isInsideRect(mouseX, mouseY, ddX + 94, footY, 20, 14) && this.notifPage + 1 < totalPages) {
			this.notifPage++;
			return true;
		}

		return true;
	}

	private void renderNotifDropdownOverlay(DrawContext context, int ddX, int ddY, int mouseX, int mouseY) {
		context.getMatrices().push();
		context.getMatrices().translate(0.0F, 0.0F, 150.0F);

		context.fill(ddX, ddY, ddX + NOTIF_DD_WIDTH, ddY + NOTIF_DD_HEIGHT, 0xF70C131D);
		context.drawBorder(ddX, ddY, NOTIF_DD_WIDTH, NOTIF_DD_HEIGHT, 0xFFE2B007);

		// Header strip: Filter dropdown + Mark All + Refresh
		int tabY = ddY + 4;
		int tabH = 14;
		int filterX = ddX + 4;
		int filterW = 146;
		boolean filterHov = isInsideRect(mouseX, mouseY, filterX, tabY, filterW, tabH);
		context.fill(filterX, tabY, filterX + filterW, tabY + tabH,
				this.notifFilterMenuOpen ? 0xAA25558A : (filterHov ? 0x7720344A : 0x55182434));
		context.drawBorder(filterX, tabY, filterW, tabH,
				this.notifFilterMenuOpen ? 0xFF00E5FF : (filterHov ? 0xFF55FFFF : 0xFF2E435C));
		String filterLabel = "§7Filter: §f" + this.notifFilter.getLabel();
		context.drawTextWithShadow(this.textRenderer, Text.literal(filterLabel), filterX + 5, tabY + 3, 0xFFFFFF);
		context.drawTextWithShadow(this.textRenderer, Text.literal(this.notifFilterMenuOpen ? "§b▴" : "§b▾"),
				filterX + filterW - 10, tabY + 3, 0x55FFFF);

		int markX = ddX + NOTIF_DD_WIDTH - 68;
		boolean markHov = isInsideRect(mouseX, mouseY, markX, tabY, 48, tabH);
		context.fill(markX, tabY, markX + 48, tabY + tabH, markHov ? 0x882979FF : 0x55182434);
		context.drawBorder(markX, tabY, 48, tabH, markHov ? 0xFF55FFFF : 0xFF2E435C);
		context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("§7Read All"), markX + 24, tabY + 3, 0xCCCCCC);

		int refX = ddX + NOTIF_DD_WIDTH - 18;
		boolean refHov = isInsideRect(mouseX, mouseY, refX, tabY, 14, tabH);
		context.fill(refX, tabY, refX + 14, tabY + tabH, refHov ? 0x882979FF : 0x55182434);
		context.drawBorder(refX, tabY, 14, tabH, refHov ? 0xFF55FFFF : 0xFF2E435C);
		context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("§b↻"), refX + 7, tabY + 3, 0x55FFFF);

		int listY = ddY + 22;
		int listH = NOTIF_PAGE_SIZE * NOTIF_ROW_HEIGHT;
		context.fill(ddX + 4, listY - 2, ddX + NOTIF_DD_WIDTH - 4, listY - 1, 0xFF253548);

		boolean authed = MarketplaceApiClient.getInstance().hasActiveSession()
				|| MarketplaceApiClient.getInstance().hasAuthenticatedThisSession()
				|| (this.notifFeed != null && this.notifFeed.authenticated());
		if (this.notifFilter == MarketplaceModels.NotificationFilter.PERSONAL && !authed) {
			String info = !this.notifStatusMsg.isEmpty()
					? this.notifStatusMsg
					: "§7Sign in with your Mojang session to unlock personal notifications (Featured, Official, Milestones & Admin notices).";
			drawWrappedCenteredText(context, this.textRenderer, info, ddX + 10, listY + 12, NOTIF_DD_WIDTH - 20, 60, 0xCCCCCC);
			int signBtnX = ddX + 34;
			int signBtnY = listY + 78;
			int signBtnW = NOTIF_DD_WIDTH - 68;
			boolean signHov = !this.signingInForNotifs && isInsideRect(mouseX, mouseY, signBtnX, signBtnY, signBtnW, 20);
			context.fill(signBtnX, signBtnY, signBtnX + signBtnW, signBtnY + 20, signHov ? 0xCC1E5AA8 : 0xAA16365C);
			context.drawBorder(signBtnX, signBtnY, signBtnW, 20, signHov ? 0xFF55FFFF : 0xFF3E6F9E);
			context.drawCenteredTextWithShadow(this.textRenderer,
					Text.literal(this.signingInForNotifs ? "§7⏳ Signing in..." : "§b🔐 Sign In for Personal Messages"),
					signBtnX + signBtnW / 2, signBtnY + 6, 0xFFFFFF);
		} else {
			List<MarketplaceModels.NotificationItem> filtered = getFilteredNotifications();
			clampNotifPage();
			if (filtered.isEmpty()) {
				String emptyMsg = this.loadingNotifs ? "§7⏳ Loading notifications..."
						: (!this.notifStatusMsg.isEmpty()
								? (this.notifStatusMsg.startsWith("§") ? this.notifStatusMsg : "§c" + this.notifStatusMsg)
								: (this.notifFilter == MarketplaceModels.NotificationFilter.ANNOUNCEMENTS
										? "§8[ No active announcements ]"
										: (this.notifFilter == MarketplaceModels.NotificationFilter.PERSONAL
												? "§8[ No personal notifications yet ]"
												: "§8[ No notifications yet ]")));
				drawWrappedCenteredText(context, this.textRenderer, emptyMsg, ddX + 8, listY, NOTIF_DD_WIDTH - 16, listH, 0x888888);
			} else {
				int start = this.notifPage * NOTIF_PAGE_SIZE;
				for (int i = 0; i < NOTIF_PAGE_SIZE && (start + i) < filtered.size(); i++) {
					MarketplaceModels.NotificationItem item = filtered.get(start + i);
					int ry = listY + i * NOTIF_ROW_HEIGHT;
					int rowX = ddX + 4;
					int rowW = NOTIF_DD_WIDTH - 8;
					boolean hov = isInsideRect(mouseX, mouseY, rowX, ry, rowW, NOTIF_ROW_HEIGHT - 1);
					int bg = hov ? 0x77233B59 : (item.read() ? 0x26121C2A : 0x55182A42);
					context.fill(rowX, ry, rowX + rowW, ry + NOTIF_ROW_HEIGHT - 1, bg);
					context.drawBorder(rowX, ry, rowW, NOTIF_ROW_HEIGHT - 1,
							hov ? 0xFF00E5FF : (item.read() ? 0xFF1D2B3D : 0xFF3A5778));

					// Top line: unread dot + pin + compact tag + title + age
					String dot = item.read() ? "§8• " : "§6● ";
					String pin = item.pinned() ? "§e📌 " : "";
					String age = item.formatRelativeAge();
					int ageW = age.isEmpty() ? 0 : this.textRenderer.getWidth("§8" + age) + 4;
					String tag = compactNotifKindTag(item.kind());
					String topText = dot + pin + tag + " " + (item.read() ? "§7" : "§f") + item.title();
					int maxTopW = rowW - ageW - 10;
					if (this.textRenderer.getWidth(topText) > maxTopW) {
						topText = this.textRenderer.trimToWidth(topText, Math.max(20, maxTopW - 6)) + "…";
					}
					context.drawTextWithShadow(this.textRenderer, Text.literal(topText), rowX + 4, ry + 3, 0xFFFFFF);
					if (!age.isEmpty()) {
						context.drawTextWithShadow(this.textRenderer, Text.literal("§8" + age),
								rowX + rowW - this.textRenderer.getWidth(age) - 4, ry + 3, 0x888888);
					}

					// Bottom line: 1-line body preview + Link attached label
					String linkPill = item.hasLink()
							? (item.isBlueprintDeepLink() ? "§a🔗 Build" : (item.isCreatorDeepLink() ? "§b🔗 Profile" : "§b🔗 Link"))
							: "§8No link";
					int pillW = this.textRenderer.getWidth(linkPill) + 6;
					String preview = item.body().replace('\n', ' ').replace('\r', ' ').trim();
					String previewText = "§8" + preview;
					int maxPrevW = rowW - pillW - 10;
					if (this.textRenderer.getWidth(previewText) > maxPrevW) {
						previewText = this.textRenderer.trimToWidth(previewText, Math.max(16, maxPrevW - 6)) + "…";
					}
					context.drawTextWithShadow(this.textRenderer, Text.literal(previewText), rowX + 10, ry + 13, 0x99AABB);
					context.drawTextWithShadow(this.textRenderer, Text.literal(linkPill),
							rowX + rowW - this.textRenderer.getWidth(linkPill) - 4, ry + 13, 0x55FFFF);
				}
			}
		}

		// Footer: Clickable Pagination (◀ Page X / Y ▶) + Status
		int footY = listY + listH + 3;
		context.fill(ddX + 4, footY - 2, ddX + NOTIF_DD_WIDTH - 4, footY - 1, 0xFF253548);
		int totalPages = getNotifTotalPages();
		boolean canPrev = this.notifPage > 0;
		boolean canNext = this.notifPage + 1 < totalPages;

		boolean prevHov = canPrev && isInsideRect(mouseX, mouseY, ddX + 6, footY, 20, 14);
		context.fill(ddX + 6, footY, ddX + 26, footY + 14, prevHov ? 0x882979FF : 0x55182434);
		context.drawBorder(ddX + 6, footY, 20, 14, canPrev ? 0xFF3E5A78 : 0xFF1E2A38);
		context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(canPrev ? "§f◀" : "§8◀"), ddX + 16, footY + 3, 0xFFFFFF);

		String pageStr = "§7Page " + (this.notifPage + 1) + " / " + totalPages;
		context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(pageStr), ddX + 60, footY + 3, 0xAAAAAA);

		boolean nextHov = canNext && isInsideRect(mouseX, mouseY, ddX + 94, footY, 20, 14);
		context.fill(ddX + 94, footY, ddX + 114, footY + 14, nextHov ? 0x882979FF : 0x55182434);
		context.drawBorder(ddX + 94, footY, 20, 14, canNext ? 0xFF3E5A78 : 0xFF1E2A38);
		context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(canNext ? "§f▶" : "§8▶"), ddX + 104, footY + 3, 0xFFFFFF);

		String rightFoot = !this.notifStatusMsg.isEmpty()
				? (this.notifStatusMsg.startsWith("§7⏳") ? this.notifStatusMsg : "§e⚠ " + this.notifStatusMsg)
				: (authed ? "§8Click a notice to open" : "§8Global only (click ↻ or Profile to sign in)");
		int maxFootW = NOTIF_DD_WIDTH - 122;
		if (this.textRenderer.getWidth(rightFoot) > maxFootW) {
			rightFoot = this.textRenderer.trimToWidth(rightFoot, Math.max(16, maxFootW - 6)) + "…";
		}
		context.drawTextWithShadow(this.textRenderer, Text.literal(rightFoot),
				ddX + NOTIF_DD_WIDTH - this.textRenderer.getWidth(rightFoot) - 6, footY + 3, 0x888888);

		if (this.notifFilterMenuOpen) {
			renderNotifFilterMenu(context, filterX, tabY + tabH + 1, filterW, mouseX, mouseY);
		} else if (refHov) {
			List<Text> refTip = this.signingInForNotifs
					? List.of(Text.literal("§7⏳ Verifying Mojang session & syncing..."))
					: (authed
							? List.of(Text.literal("§bRefresh Notifications"))
							: List.of(
									Text.literal("§bRefresh & Sign In"),
									Text.literal("§7Verifies Mojang session to unlock Personal notifications")
							));
			context.drawTooltip(this.textRenderer, refTip, mouseX, mouseY);
		}

		context.getMatrices().pop();
	}

	private void renderNotifFilterMenu(DrawContext context, int menuX, int menuY, int menuW, int mouseX, int mouseY) {
		MarketplaceModels.NotificationFilter[] opts = MarketplaceModels.NotificationFilter.values();
		int rowH = 16;
		int menuH = opts.length * rowH;
		context.getMatrices().push();
		context.getMatrices().translate(0.0F, 0.0F, 12.0F);
		context.fill(menuX, menuY, menuX + menuW, menuY + menuH, 0xFA0C1521);
		context.drawBorder(menuX, menuY, menuW, menuH, 0xFF00E5FF);
		for (int i = 0; i < opts.length; i++) {
			MarketplaceModels.NotificationFilter opt = opts[i];
			int ry = menuY + i * rowH;
			boolean selected = opt == this.notifFilter;
			boolean hov = isInsideRect(mouseX, mouseY, menuX, ry, menuW, rowH);
			if (selected || hov) {
				context.fill(menuX + 1, ry + 1, menuX + menuW - 1, ry + rowH - 1, selected ? 0xAA25558A : 0x771E3552);
			}
			String prefix = selected ? "§b▶ " : "§8  ";
			context.drawTextWithShadow(this.textRenderer,
					Text.literal(prefix + (selected ? "§f" : "§7") + opt.getLabel()),
					menuX + 5, ry + 4, 0xFFFFFF);
		}
		context.getMatrices().pop();
	}

	private static String compactNotifKindTag(String kind) {
		if (kind == null) return "§6[News]";
		return switch (kind.toUpperCase()) {
			case "FEATURED" -> "§e[★]";
			case "OFFICIAL" -> "§a[✔]";
			case "MILESTONE" -> "§b[🏆]";
			case "ADMIN_MESSAGE" -> "§d[Admin]";
			default -> "§6[News]";
		};
	}

	private int getBomMaxScroll() {
		return Math.max(0, this.cachedBomEntries.size() - getBomVisibleRows());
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
			int listH = getBomVisibleRows() * BOM_ROW_HEIGHT;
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
		int listH = getBomVisibleRows() * BOM_ROW_HEIGHT;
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
		renderViewportOverlayHeaderChrome(context, boxX, boxY, boxW, boxH, 0xFFFFCC00, header, 0xFFCC00, mouseX, mouseY);
		int listY = boxY + 19;

		int visibleRows = getBomVisibleRows();
		int listH = visibleRows * BOM_ROW_HEIGHT;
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
			int visibleCount = Math.min(visibleRows, this.cachedBomEntries.size() - this.bomScrollOffset);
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

		// Scrollbar track & Footer bar
		String bomFooter = totalTypes == 1 ? "§7Showing 1 material" : "§7Showing all " + totalTypes + " materials";
		String bomRange = scrollable
				? "§7" + (this.bomScrollOffset + 1) + "–" + Math.min(totalTypes, this.bomScrollOffset + visibleRows)
						+ " of " + totalTypes + " §8• Scroll wheel or ▲/▼"
				: bomFooter;
		renderViewportOverlayScrollbarAndFooter(
				context, boxX, boxY, boxW, boxH, listY, listH,
				this.bomScrollOffset, maxScroll, visibleRows, this.cachedBomEntries.size(),
				this.bomScrollbarDragging, bomRange, mouseX, mouseY);
		context.getMatrices().pop();
	}

	record InfoSectionEntry(String text, int color, boolean spacingAfter) {
	}

	private record InfoLine(OrderedText text, int color) {
	}

	static List<InfoSectionEntry> buildBlueprintInfoEntries(
			MarketplaceModels.BlueprintSummary summary,
			StructureBlueprint loadedBlueprint
	) {
		if (summary == null && loadedBlueprint == null) {
			return List.of(new InfoSectionEntry("§8No blueprint selected.", 0x888888, false));
		}
		List<InfoSectionEntry> entries = new ArrayList<>();
		String rawTitle = summary != null && summary.title() != null && !summary.title().isBlank()
				? summary.title()
				: (loadedBlueprint != null && loadedBlueprint.getName() != null
						? loadedBlueprint.getName()
						: "Untitled Blueprint");
		entries.add(new InfoSectionEntry("§f" + rawTitle.trim(), 0xFFFFFF, true));

		String desc = summary != null && summary.description() != null && !summary.description().isBlank()
				? summary.description().trim()
				: (loadedBlueprint != null && loadedBlueprint.getDescription() != null
						? loadedBlueprint.getDescription().trim()
						: "");
		if (desc.isEmpty()) {
			entries.add(new InfoSectionEntry("§7No description provided.", 0x8899AA, true));
		} else {
			String normalized = desc.replace("\r\n", "\n").replace('\r', '\n');
			String[] paragraphs = normalized.split("\n", -1);
			for (int i = 0; i < paragraphs.length; i++) {
				String p = paragraphs[i].trim();
				boolean isLast = (i == paragraphs.length - 1);
				if (!p.isEmpty()) {
					entries.add(new InfoSectionEntry("§f" + p, 0xDCE6F2, isLast));
				} else if (isLast) {
					entries.add(new InfoSectionEntry("", 0xDCE6F2, false));
				}
			}
		}

		if (summary != null) {
			String offBadge = summary.authorFounder() ? " §6[♛ Mod Founder]" : (summary.authorOfficial() ? " §a[✔ Official]" : "");
			entries.add(new InfoSectionEntry("§7Author: §b" + summary.authorName() + offBadge, 0xAABBCC, false));
			if (summary.hasBundle()) {
				entries.add(new InfoSectionEntry("§7Folder: §6📁 " + summary.bundleName(), 0xAABBCC, false));
			}
			String catName = MarketplaceCategoryRegistry.getInstance().getDisplayName(summary.categorySlug());
			entries.add(new InfoSectionEntry("§7Category: §d" + catName, 0xAABBCC, false));
			if (summary.tagSlugs() != null && !summary.tagSlugs().isEmpty()) {
				String tags = String.join(", ",
						summary.tagSlugs().stream().map(MarketplaceCategoryRegistry.getInstance()::getDisplayName).toList());
				entries.add(new InfoSectionEntry("§7Tags: §f" + tags, 0xAABBCC, false));
			}
			int blockCount = loadedBlueprint != null && loadedBlueprint.getBlockCount() > 0
					? loadedBlueprint.getBlockCount()
					: summary.totalBlocks();
			String sizeLine = "§7Size: §e" + summary.width() + "×" + summary.height() + "×" + summary.length()
					+ " §8• §b" + blockCount + " blocks";
			if (!summary.isLocalFile()) {
				sizeLine += " §8• §b" + summary.downloads() + " installs";
			}
			entries.add(new InfoSectionEntry(sizeLine, 0xAABBCC, false));
			if (summary.modded() && summary.requiredMods() != null && !summary.requiredMods().isEmpty()) {
				String mods = String.join(", ", summary.requiredMods().stream().map(MarketplaceModels.RequiredMod::displayName).toList());
				entries.add(new InfoSectionEntry("§7Required Mods: §d" + mods, 0xDDBBFF, false));
			}
			if (summary.isLocalFile() && summary.localFilePath() != null && summary.localFilePath().getFileName() != null) {
				entries.add(new InfoSectionEntry("§7File: §6" + summary.localFilePath().getFileName(), 0xAABBCC, false));
			} else if (summary.id() != null && !summary.id().isBlank()) {
				entries.add(new InfoSectionEntry("§8ID: " + summary.id(), 0x778899, false));
			}
		}
		return entries;
	}

	private void ensureInfoLinesCached(int wrapWidth) {
		int safeWidth = Math.max(40, wrapWidth);
		if (this.cachedInfoSummary == this.selectedSummary
				&& this.cachedInfoBlueprint == this.loadedPreviewBlueprint
				&& this.cachedInfoWrapWidth == safeWidth
				&& !this.cachedInfoLines.isEmpty()) {
			return;
		}
		this.cachedInfoSummary = this.selectedSummary;
		this.cachedInfoBlueprint = this.loadedPreviewBlueprint;
		this.cachedInfoWrapWidth = safeWidth;

		List<InfoSectionEntry> entries = buildBlueprintInfoEntries(this.selectedSummary, this.loadedPreviewBlueprint);
		List<InfoLine> wrapped = new ArrayList<>();
		for (InfoSectionEntry entry : entries) {
			if (entry.text().isEmpty()) {
				wrapped.add(new InfoLine(OrderedText.EMPTY, entry.color()));
				continue;
			}
			List<OrderedText> lines = this.textRenderer.wrapLines(Text.literal(entry.text()), safeWidth);
			for (OrderedText line : lines) {
				wrapped.add(new InfoLine(line, entry.color()));
			}
			if (entry.spacingAfter()) {
				wrapped.add(new InfoLine(OrderedText.EMPTY, entry.color()));
			}
		}
		if (!wrapped.isEmpty() && wrapped.get(wrapped.size() - 1).text() == OrderedText.EMPTY) {
			wrapped.remove(wrapped.size() - 1);
		}
		this.cachedInfoLines = List.copyOf(wrapped);
	}

	private int getInfoVisibleRows(int vpH) {
		return Math.max(4, (vpH - 4 - 19 - 15) / INFO_LINE_HEIGHT);
	}

	private int getInfoMaxScroll(int vpH) {
		ensureInfoLinesCached(258 - 4 - 19);
		return Math.max(0, this.cachedInfoLines.size() - getInfoVisibleRows(vpH));
	}

	private void setInfoScrollOffset(int next, int vpH) {
		this.infoScrollOffset = Math.max(0, Math.min(getInfoMaxScroll(vpH), next));
	}

	private void updateInfoScrollFromMouseY(double mouseY, int vpY, int vpH) {
		int maxScroll = getInfoMaxScroll(vpH);
		if (maxScroll <= 0) {
			this.infoScrollOffset = 0;
			return;
		}
		int listY = vpY + 21;
		int listH = getInfoVisibleRows(vpH) * INFO_LINE_HEIGHT;
		double ratio = (mouseY - listY) / Math.max(1.0, listH);
		ratio = Math.max(0.0, Math.min(1.0, ratio));
		setInfoScrollOffset((int) Math.round(ratio * maxScroll), vpH);
	}

	private boolean handleInfoMouseClicked(double mouseX, double mouseY, int button, int vpX, int vpY, int vpW, int vpH) {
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

		int closeX = boxX + boxW - 16;
		int closeY = boxY + 3;
		if (isInsideRect(mouseX, mouseY, closeX, closeY, 13, 12)) {
			this.showInfoOverlay = false;
			this.infoScrollbarDragging = false;
			updateWidgetVisibility();
			return true;
		}

		int maxScroll = getInfoMaxScroll(vpH);
		if (maxScroll > 0) {
			int footY = boxY + boxH - 13;
			int downX = boxX + boxW - 16;
			int upX = downX - 15;
			if (isInsideRect(mouseX, mouseY, upX, footY, 13, 11)) {
				setInfoScrollOffset(this.infoScrollOffset - 1, vpH);
				return true;
			}
			if (isInsideRect(mouseX, mouseY, downX, footY, 13, 11)) {
				setInfoScrollOffset(this.infoScrollOffset + 1, vpH);
				return true;
			}

			int trackX = boxX + boxW - 9;
			int listY = boxY + 19;
			int listH = getInfoVisibleRows(vpH) * INFO_LINE_HEIGHT;
			if (isInsideRect(mouseX, mouseY, trackX - 2, listY, 10, listH)) {
				this.infoScrollbarDragging = true;
				updateInfoScrollFromMouseY(mouseY, vpY, vpH);
				return true;
			}
		}

		return true;
	}

	private void renderInfoOverlay(DrawContext context, int vpX, int vpY, int vpW, int vpH, int mouseX, int mouseY) {
		context.getMatrices().push();
		context.getMatrices().translate(0.0F, 0.0F, 120.0F);
		int boxX = vpX + 2;
		int boxY = vpY + 2;
		int boxW = vpW - 4;
		int boxH = vpH - 4;

		context.fill(boxX, boxY, boxX + boxW, boxY + boxH, 0xF40B111A);
		renderViewportOverlayHeaderChrome(context, boxX, boxY, boxW, boxH, 0xFF38BDF8, "§bℹ Blueprint Info", 0x38BDF8, mouseX, mouseY);

		int listY = boxY + 19;
		int visibleRows = getInfoVisibleRows(vpH);
		int listH = visibleRows * INFO_LINE_HEIGHT;
		int wrapWidth = boxW - 19;
		ensureInfoLinesCached(wrapWidth);
		int totalLines = this.cachedInfoLines.size();
		int maxScroll = Math.max(0, totalLines - visibleRows);
		if (this.infoScrollOffset > maxScroll) {
			this.infoScrollOffset = maxScroll;
		}
		boolean scrollable = maxScroll > 0;
		int contentRight = boxX + boxW - (scrollable ? 13 : 6);

		context.enableScissor(boxX + 4, listY, contentRight + 1, listY + listH);
		int visibleCount = Math.min(visibleRows, Math.max(0, totalLines - this.infoScrollOffset));
		for (int row = 0; row < visibleCount; row++) {
			InfoLine line = this.cachedInfoLines.get(this.infoScrollOffset + row);
			if (line.text() != OrderedText.EMPTY) {
				context.drawTextWithShadow(this.textRenderer, line.text(), boxX + 6, listY + row * INFO_LINE_HEIGHT + 1, line.color());
			}
		}
		context.disableScissor();

		String infoFooter = scrollable
				? "§7Lines " + (this.infoScrollOffset + 1) + "–" + Math.min(totalLines, this.infoScrollOffset + visibleRows)
						+ "/" + totalLines + " §8• Scroll or ▲/▼"
				: "§7Full blueprint details";
		renderViewportOverlayScrollbarAndFooter(
				context, boxX, boxY, boxW, boxH, listY, listH,
				this.infoScrollOffset, maxScroll, visibleRows, totalLines,
				this.infoScrollbarDragging, infoFooter, mouseX, mouseY);
		context.getMatrices().pop();
	}

	private void renderViewportOverlayHeaderChrome(
			DrawContext context,
			int boxX,
			int boxY,
			int boxW,
			int boxH,
			int borderColor,
			String header,
			int headerColor,
			int mouseX,
			int mouseY
	) {
		context.drawBorder(boxX, boxY, boxW, boxH, borderColor);
		context.drawTextWithShadow(this.textRenderer, Text.literal(header), boxX + 6, boxY + 5, headerColor);

		int closeX = boxX + boxW - 16;
		int closeY = boxY + 3;
		boolean closeHov = isInsideRect(mouseX, mouseY, closeX, closeY, 13, 12);
		context.fill(closeX, closeY, closeX + 13, closeY + 12, closeHov ? 0xAA882222 : 0x66222E3E);
		context.drawBorder(closeX, closeY, 13, 12, closeHov ? 0xFFFF6666 : 0xFF4A607A);
		context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(closeHov ? "§c✕" : "§7✕"), closeX + 7, closeY + 2, 0xFFFFFF);

		int listY = boxY + 19;
		context.fill(boxX + 4, listY - 2, boxX + boxW - 4, listY - 1, 0xFF2A3D54);
	}

	private void renderViewportOverlayScrollbarAndFooter(
			DrawContext context,
			int boxX,
			int boxY,
			int boxW,
			int boxH,
			int listY,
			int listH,
			int scrollOffset,
			int maxScroll,
			int visibleRows,
			int totalCount,
			boolean scrollbarDragging,
			String footerText,
			int mouseX,
			int mouseY
	) {
		boolean scrollable = maxScroll > 0;
		if (scrollable) {
			int trackX = boxX + boxW - 9;
			int trackW = 5;
			context.fill(trackX, listY, trackX + trackW, listY + listH, 0xFF152030);
			int thumbH = Math.max(14, (int) Math.round(listH * ((double) visibleRows / Math.max(1, totalCount))));
			int thumbRange = Math.max(1, listH - thumbH);
			int thumbY = listY + (int) Math.round(((double) scrollOffset / maxScroll) * thumbRange);
			boolean trackHov = scrollbarDragging || isInsideRect(mouseX, mouseY, trackX - 2, listY, 10, listH);
			context.fill(trackX, thumbY, trackX + trackW, thumbY + thumbH, trackHov ? 0xFF55FFFF : 0xFF00B8D4);
		}

		int footY = boxY + boxH - 13;
		context.fill(boxX + 4, footY - 2, boxX + boxW - 4, footY - 1, 0xFF1E2D3E);
		context.drawTextWithShadow(this.textRenderer, Text.literal(footerText), boxX + 6, footY + 2, scrollable ? 0xAAAAAA : 0x888888);
		if (scrollable) {
			int downX = boxX + boxW - 16;
			int upX = downX - 15;
			boolean canUp = scrollOffset > 0;
			boolean canDown = scrollOffset < maxScroll;
			boolean upHov = canUp && isInsideRect(mouseX, mouseY, upX, footY, 13, 11);
			boolean downHov = canDown && isInsideRect(mouseX, mouseY, downX, footY, 13, 11);

			context.fill(upX, footY, upX + 13, footY + 11, upHov ? 0x882979FF : 0x55182434);
			context.drawBorder(upX, footY, 13, 11, canUp ? 0xFF3E5A78 : 0xFF202C3C);
			context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(canUp ? "§f▲" : "§8▲"), upX + 7, footY + 2, 0xFFFFFF);

			context.fill(downX, footY, downX + 13, footY + 11, downHov ? 0x882979FF : 0x55182434);
			context.drawBorder(downX, footY, 13, 11, canDown ? 0xFF3E5A78 : 0xFF202C3C);
			context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(canDown ? "§f▼" : "§8▼"), downX + 7, footY + 2, 0xFFFFFF);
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
