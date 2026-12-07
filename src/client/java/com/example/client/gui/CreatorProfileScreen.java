package com.example.client.gui;

import com.example.client.marketplace.MarketplaceApiClient;
import com.example.client.marketplace.MarketplaceAuthManager;
import com.example.client.marketplace.MarketplaceSessionCache;
import com.example.marketplace.MarketplaceConfig;
import com.example.marketplace.MarketplaceModels;
import com.example.marketplace.MarketplaceSocialPlatform;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ConfirmLinkScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/**
 * Displays a creator's SBM profile: read-only Mojang username (no head
 * avatars), editable bio,
 * allowlisted safe social links, Followers count, 📌 Top 3 Pinned Builds, and
 * full build catalog.
 */
public class CreatorProfileScreen extends Screen {

	private static final int WINDOW_WIDTH = 420;
	private static final int WINDOW_HEIGHT = 266;
	private static final int LIST_PAGE_SIZE = 4;
	private static final Pattern UUID_PATTERN = Pattern.compile(
			"^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

	private final Screen parentScreen;
	private final ItemStack scepterStack;
	private final String creatorUuid;

	private MarketplaceModels.CreatorProfile profile;
	private MarketplaceModels.CreatorStanding ownStanding = null;
	private boolean loading = true;
	private boolean profileSuspended = false;
	private boolean accountDeletedState = false;
	private String deletionCooldownUntil = "";
	private boolean cancellingDeletion = false;
	private boolean followInFlight = false;
	private int buildPage = 0;
	private String statusText = "";
	private long copiedProfileIdUntilMs = 0L;
	private long nextRealtimeSyncMs = 0L;

	private ButtonWidget copyProfileIdBtn;
	private ButtonWidget appealBtn;
	private ButtonWidget cancelDeletionBtn;
	private ButtonWidget manageFoldersBtn;
	private ButtonWidget followBtn;
	private ButtonWidget editProfileBtn;
	private ButtonWidget reportProfileBtn;
	private BundleDropdownWidget bundleFilterDropdown;
	private String selectedBundleId = "";
	private boolean buildActionInFlight = false;
	private final List<ButtonWidget> socialButtons = new ArrayList<>();
	private final List<ButtonWidget> pinCardButtons = new ArrayList<>();
	private final List<ButtonWidget> buildCardButtons = new ArrayList<>();
	private final List<ButtonWidget> buildEditButtons = new ArrayList<>();
	private final List<ButtonWidget> buildArchiveButtons = new ArrayList<>();
	private final List<ButtonWidget> buildDeleteButtons = new ArrayList<>();
	private ButtonWidget prevPageBtn;
	private ButtonWidget nextPageBtn;

	public CreatorProfileScreen(Screen parentScreen, ItemStack scepterStack, String creatorUuid) {
		this(parentScreen, scepterStack, creatorUuid, "");
	}

	public CreatorProfileScreen(Screen parentScreen, ItemStack scepterStack, String creatorUuid, String initialBundleId) {
		super(Text.literal("Creator Profile"));
		this.parentScreen = parentScreen;
		this.scepterStack = scepterStack;
		this.creatorUuid = creatorUuid != null ? creatorUuid : "";
		this.selectedBundleId = initialBundleId != null ? initialBundleId.trim() : "";
	}

	@Override
	protected void init() {
		super.init();
		if ("offline".equalsIgnoreCase(this.creatorUuid)) {
			this.loading = false;
			this.profile = null;
			this.profileSuspended = false;
			this.statusText = "§e" + MarketplaceAuthManager.OFFLINE_SESSION_REQUIRED_NOTICE;
			rebuildWidgets();
			return;
		}
		// Opening your own profile triggers a silent background Mojang session check BEFORE fetching
		// your profile so brand-new creators aren't met with a transient 404 and banned/deleted standing syncs cleanly.
		boolean needsOwnSignInFirst = isOwnProfile()
				&& !MarketplaceConfig.isPlaceholderUrl()
				&& MarketplaceAuthManager.getInstance().getOnlineSessionIssue() == null
				&& !(MarketplaceApiClient.getInstance().hasActiveSession()
						|| MarketplaceAuthManager.getInstance().hasAuthenticatedThisSession());
		if (needsOwnSignInFirst) {
			this.loading = true;
			this.statusText = "";
			MarketplaceApiClient.getInstance().authenticateSilentlyAndSyncNotifications().whenComplete((feed, err) -> {
				if (this.client == null) {
					return;
				}
				this.client.execute(() -> {
					if (this.client.currentScreen != this) {
						return;
					}
					this.accountDeletedState = MarketplaceAuthManager.getInstance().isAccountDeleted();
					this.deletionCooldownUntil = MarketplaceAuthManager.getInstance().getDeletionCooldownUntil();
					this.profileSuspended = MarketplaceAuthManager.getInstance().isAccountBanned();
					if (err != null) {
						this.loading = false;
						this.statusText = "§c" + MarketplaceApiClient.formatFetchErrorMessage(err);
						rebuildWidgets();
					} else if (this.profileSuspended || this.accountDeletedState) {
						this.profile = null;
						this.loading = false;
						rebuildWidgets();
						refreshOwnStanding();
					} else {
						refreshProfileData();
						refreshOwnStanding();
					}
				});
			});
		} else {
			refreshProfileData();
			if (isOwnProfile() && !MarketplaceConfig.isPlaceholderUrl()
					&& MarketplaceAuthManager.getInstance().getOnlineSessionIssue() == null) {
				this.accountDeletedState = MarketplaceAuthManager.getInstance().isAccountDeleted();
				this.deletionCooldownUntil = MarketplaceAuthManager.getInstance().getDeletionCooldownUntil();
				this.profileSuspended = MarketplaceAuthManager.getInstance().isAccountBanned();
				refreshOwnStanding();
			}
		}
		this.nextRealtimeSyncMs = System.currentTimeMillis() + 5000L;
		rebuildWidgets();
	}

	@Override
	public void tick() {
		super.tick();
		if (!isOwnProfile() || MarketplaceConfig.isPlaceholderUrl()) {
			return;
		}
		boolean shouldLivePoll = (this.ownStanding != null && this.ownStanding.deletion() != null && this.ownStanding.deletion().active())
				|| this.accountDeletedState
				|| MarketplaceAuthManager.getInstance().isAccountBanned();
		if (shouldLivePoll && System.currentTimeMillis() >= this.nextRealtimeSyncMs) {
			this.nextRealtimeSyncMs = System.currentTimeMillis() + 5000L;
			if (MarketplaceApiClient.getInstance().hasActiveSession()) {
				refreshOwnStanding();
			}
		}
	}

	private void refreshOwnStanding() {
		MarketplaceApiClient.getInstance().fetchOwnCreatorStatus().whenComplete((standing, err) -> {
			if (err != null || standing == null || this.client == null) {
				return;
			}
			this.client.execute(() -> {
				if (this.client.currentScreen == this) {
					boolean wasDeleted = this.accountDeletedState;
					boolean wasBanned = this.profileSuspended;
					this.ownStanding = standing;
					this.accountDeletedState = standing.accountDeleted();
					this.deletionCooldownUntil = standing.deletionCooldownUntil() != null ? standing.deletionCooldownUntil() : "";
					this.profileSuspended = standing.banned();
					if (standing.accountDeleted()) {
						this.profile = null;
						this.loading = false;
						rebuildWidgets();
					} else if ((wasDeleted || wasBanned) && !standing.accountDeleted() && !standing.banned()) {
						MarketplaceAuthManager.getInstance().invalidateToken();
						MarketplaceApiClient.getInstance().authenticateSilentlyAndSyncNotifications().whenComplete((ignored, authErr) -> {
							if (this.client == null) return;
							this.client.execute(() -> {
								if (this.client.currentScreen == this) {
									refreshProfileData();
								}
							});
						});
					} else if ((standing.banned() || wasBanned != standing.banned()) && this.profile == null) {
						rebuildWidgets();
					} else {
						rebuildWidgets();
					}
				}
			});
		});
	}

	private void refreshProfileData() {
		refreshProfileData(null);
	}

	private void refreshProfileData(String nextStatusOverride) {
		if ("offline".equalsIgnoreCase(this.creatorUuid)) {
			this.loading = false;
			this.profile = null;
			this.statusText = "§e" + MarketplaceAuthManager.OFFLINE_SESSION_REQUIRED_NOTICE;
			rebuildWidgets();
			return;
		}
		this.loading = true;
		MarketplaceApiClient.getInstance().fetchCreatorProfile(this.creatorUuid).whenComplete((loaded, err) -> {
			if (this.client == null)
				return;
			this.client.execute(() -> {
				this.loading = false;
				if (err != null) {
					String errMsg = MarketplaceApiClient.formatFetchErrorMessage(err);
					this.profileSuspended = errMsg.toLowerCase(Locale.ROOT).contains("suspend")
							|| (isOwnProfile() && MarketplaceAuthManager.getInstance().isAccountBanned());
					if (isOwnProfile() && MarketplaceAuthManager.getInstance().isAccountDeleted()) {
						this.accountDeletedState = true;
						this.deletionCooldownUntil = MarketplaceAuthManager.getInstance().getDeletionCooldownUntil();
					}
					if (isOwnProfile() && !this.profileSuspended && !this.accountDeletedState
							&& MarketplaceAuthManager.getInstance().getOnlineSessionIssue() != null) {
						this.statusText = "§e" + MarketplaceAuthManager.getInstance().getOnlineSessionIssue();
					} else {
						this.statusText = "§c" + errMsg;
					}
				} else {
					this.profileSuspended = false;
					MarketplaceModels.CreatorProfile resolved = loaded;
					if (resolved != null && isOwnProfile()
							&& (resolved.username() == null || resolved.username().isBlank()
									|| "New Builder".equalsIgnoreCase(resolved.username()))) {
						String localName = MarketplaceAuthManager.getInstance().getCurrentUsername();
						if (localName != null && !localName.isBlank()) {
							resolved = new MarketplaceModels.CreatorProfile(
									resolved.uuid(),
									localName,
									resolved.bio(),
									resolved.bioHiddenPendingReview(),
									resolved.socialHandles(),
									resolved.pinnedBlueprintIds(),
									resolved.followerCount(),
									resolved.totalDownloads(),
									resolved.blueprintCount(),
									resolved.official(),
									resolved.founder(),
									resolved.viewerFollowing(),
									resolved.builds(),
									resolved.bundles());
						}
					}
					this.profile = resolved;
					this.statusText = nextStatusOverride != null ? nextStatusOverride : "";
					if (!this.selectedBundleId.isBlank()
							&& !BundleDropdownWidget.UNGROUPED_FILTER_ID.equals(this.selectedBundleId)
							&& !profileHasBundleId(resolved, this.selectedBundleId)) {
						this.selectedBundleId = "";
						this.statusText = "§eThat folder no longer exists — showing all builds.";
					}
				}
				rebuildWidgets();
			});
		});
	}

	private static boolean profileHasBundleId(MarketplaceModels.CreatorProfile p, String bundleId) {
		if (p == null || bundleId == null || bundleId.isBlank()) {
			return false;
		}
		for (MarketplaceModels.CreatorBundle b : p.bundles()) {
			if (bundleId.equals(b.id())) {
				return true;
			}
		}
		for (MarketplaceModels.BlueprintSummary bs : p.builds()) {
			if (bundleId.equals(bs.bundleId())) {
				return true;
			}
		}
		return false;
	}

	private void syncProfileFromCacheIfPresent() {
		String lookup = this.creatorUuid;
		if ((lookup == null || lookup.isBlank() || "offline".equalsIgnoreCase(lookup)) && isOwnProfile()) {
			lookup = resolveOwnProfileId();
		}
		if (lookup == null || lookup.isBlank()) {
			return;
		}
		MarketplaceModels.CreatorProfile cached = MarketplaceSessionCache.getInstance().getCreatorProfile(lookup);
		if (cached != null) {
			this.profile = cached;
			if (!this.selectedBundleId.isBlank()
					&& !BundleDropdownWidget.UNGROUPED_FILTER_ID.equals(this.selectedBundleId)
					&& !profileHasBundleId(cached, this.selectedBundleId)) {
				this.selectedBundleId = "";
			}
		}
	}

	private List<MarketplaceModels.BlueprintSummary> getFilteredBuilds() {
		if (this.profile == null) {
			return List.of();
		}
		boolean own = isOwnProfile();
		List<MarketplaceModels.BlueprintSummary> all = new ArrayList<>();
		for (MarketplaceModels.BlueprintSummary b : this.profile.builds()) {
			if (own || !b.archived()) {
				all.add(b);
			}
		}
		if (this.selectedBundleId == null || this.selectedBundleId.isBlank()) {
			return all;
		}
		List<MarketplaceModels.BlueprintSummary> out = new ArrayList<>();
		if (BundleDropdownWidget.UNGROUPED_FILTER_ID.equals(this.selectedBundleId)) {
			for (MarketplaceModels.BlueprintSummary b : all) {
				if (!b.hasBundle()) {
					out.add(b);
				}
			}
			return out;
		}
		for (MarketplaceModels.BlueprintSummary b : all) {
			if (this.selectedBundleId.equals(b.bundleId())) {
				out.add(b);
			}
		}
		return out;
	}

	private boolean isOwnProfile() {
		if (MarketplaceAuthManager.getInstance().isOwnProfileUuid(this.creatorUuid)) {
			return true;
		}
		return "offline".equalsIgnoreCase(this.creatorUuid);
	}

	private String resolveOwnProfileId() {
		UUID viewer = MarketplaceAuthManager.getInstance().getCurrentSessionUuidOrNull();
		if (viewer != null) {
			return viewer.toString().toLowerCase(Locale.ROOT);
		}
		if (this.creatorUuid != null && UUID_PATTERN.matcher(this.creatorUuid).matches()) {
			return this.creatorUuid.toLowerCase(Locale.ROOT);
		}
		return "";
	}

	private boolean isSuspendedOwnProfile() {
		return isOwnProfile() && this.profile == null && !this.loading
				&& (this.profileSuspended || MarketplaceAuthManager.getInstance().isAccountBanned());
	}

	private boolean isDeletedCooldownOwnProfile() {
		return isOwnProfile() && this.profile == null && !this.loading
				&& !isSuspendedOwnProfile()
				&& (this.accountDeletedState || MarketplaceAuthManager.getInstance().isAccountDeleted());
	}

	private void handleCancelDeletionFromProfile() {
		if (this.cancellingDeletion) {
			return;
		}
		this.cancellingDeletion = true;
		this.statusText = "§7Cancelling scheduled deletion...";
		if (this.cancelDeletionBtn != null) {
			this.cancelDeletionBtn.active = false;
		}
		MarketplaceApiClient.getInstance().cancelSelfDeletionRequest().whenComplete((ignored, err) -> {
			if (this.client == null) return;
			this.client.execute(() -> {
				this.cancellingDeletion = false;
				if (err != null) {
					this.statusText = "§c" + MarketplaceApiClient.formatFetchErrorMessage(err);
				} else {
					this.statusText = "§a✔ Account deletion cancelled cleanly. Your profile is safe.";
					refreshOwnStanding();
				}
				rebuildWidgets();
			});
		});
	}

	public static String buildAppealUrl(String profileId, String restriction) {
		StringBuilder sb = new StringBuilder(MarketplaceConfig.getApiBaseUrl());
		sb.append("/feedback?type=APPEAL");
		if (profileId != null && !profileId.isBlank()) {
			sb.append("&profileId=").append(profileId.trim().toLowerCase(Locale.ROOT));
		}
		if (restriction != null && !restriction.isBlank()) {
			sb.append("&restriction=").append(restriction.trim().toUpperCase(Locale.ROOT));
		}
		return sb.toString();
	}

	private void copyOwnProfileId(String ownId) {
		if (this.client == null || ownId == null || ownId.isBlank()) {
			return;
		}
		this.client.keyboard.setClipboard(ownId);
		this.copiedProfileIdUntilMs = System.currentTimeMillis() + 2200L;
		if (!this.profileSuspended) {
			this.statusText = "§aCopied Profile ID to clipboard.";
		}
		if (this.copyProfileIdBtn != null) {
			this.copyProfileIdBtn.setMessage(Text.literal("§a✔ Copied ID!"));
		}
	}

	private boolean canManageOwnBuilds() {
		return isOwnProfile() && !MarketplaceConfig.isPlaceholderUrl();
	}

	public void onProfileUpdatedFromChild(MarketplaceModels.CreatorProfile updated) {
		this.profile = updated;
		rebuildWidgets();
	}

	public void onWorldCatalogSynced() {
		rebuildWidgets();
	}

	public Screen getParentScreen() {
		return this.parentScreen;
	}

	private void rebuildWidgets() {
		this.clearChildren();
		this.copyProfileIdBtn = null;
		this.appealBtn = null;
		this.cancelDeletionBtn = null;
		this.manageFoldersBtn = null;
		this.bundleFilterDropdown = null;
		this.socialButtons.clear();
		this.pinCardButtons.clear();
		this.buildCardButtons.clear();
		this.buildEditButtons.clear();
		this.buildArchiveButtons.clear();
		this.buildDeleteButtons.clear();

		int winX = (this.width - WINDOW_WIDTH) / 2;
		int winY = (this.height - WINDOW_HEIGHT) / 2;

		this.addDrawableChild(ButtonWidget.builder(Text.literal("§7◀ Back"), b -> closeScreen())
				.dimensions(winX + 10, winY + 5, 58, 17).build());

		boolean isSelf = isOwnProfile();
		boolean suspended = isSuspendedOwnProfile();
		boolean deletedCooldown = isDeletedCooldownOwnProfile();
		if (isSelf) {
			String ownId = resolveOwnProfileId();
			boolean showingCopied = System.currentTimeMillis() <= this.copiedProfileIdUntilMs;
			if (!suspended && !deletedCooldown) {
				if (canManageOwnBuilds()) {
					this.manageFoldersBtn = ButtonWidget.builder(Text.literal("§6📁 Folders"), b -> {
						if (this.client != null) {
							this.client.setScreen(new CreatorFoldersModalScreen(
									this,
									this.profile,
									pickedBundleId -> {
										this.selectedBundleId = pickedBundleId != null ? pickedBundleId : "";
										this.buildPage = 0;
										syncProfileFromCacheIfPresent();
										rebuildWidgets();
									},
									() -> {
										syncProfileFromCacheIfPresent();
										rebuildWidgets();
									}));
						}
					}).dimensions(winX + WINDOW_WIDTH - 294, winY + 5, 80, 17)
							.tooltip(Tooltip.of(Text.literal("Create, rename, or delete blueprint folders")))
							.build();
					this.manageFoldersBtn.active = this.profile != null;
					this.addDrawableChild(this.manageFoldersBtn);
				}
				if (!ownId.isBlank()) {
					this.copyProfileIdBtn = ButtonWidget.builder(
									Text.literal(showingCopied ? "§a✔ Copied ID!" : "§e📋 Copy Profile ID"),
									b -> copyOwnProfileId(ownId))
							.dimensions(winX + WINDOW_WIDTH - 208, winY + 5, 108, 17)
							.tooltip(Tooltip.of(Text.literal("§7Copy your Profile ID for appeals:\n§f" + ownId)))
							.build();
					this.addDrawableChild(this.copyProfileIdBtn);
				}
				this.editProfileBtn = ButtonWidget.builder(Text.literal("§b✏ Edit Profile"), b -> {
					if (this.client != null && this.profile != null) {
						this.client.setScreen(new CreatorProfileEditScreen(this, this.profile));
					}
				}).dimensions(winX + WINDOW_WIDTH - 96, winY + 5, 86, 17).build();
				this.editProfileBtn.active = this.profile != null;
				this.addDrawableChild(this.editProfileBtn);
				if (this.ownStanding != null && this.ownStanding.deletion() != null && this.ownStanding.deletion().active()) {
					this.cancelDeletionBtn = ButtonWidget.builder(
									Text.literal("§a✖ Cancel Delete"),
									b -> handleCancelDeletionFromProfile())
							.dimensions(winX + WINDOW_WIDTH - 110, winY + WINDOW_HEIGHT - 22, 98, 16)
							.tooltip(Tooltip.of(Text.literal("Immediately cancel your active account deletion request.")))
							.build();
					this.cancelDeletionBtn.active = !this.cancellingDeletion;
					this.addDrawableChild(this.cancelDeletionBtn);
				}
			} else if (suspended) {
				if (!ownId.isBlank()) {
					this.copyProfileIdBtn = ButtonWidget.builder(
									Text.literal(showingCopied ? "§a✔ Copied ID!" : "§e📋 Copy Profile ID"),
									b -> copyOwnProfileId(ownId))
							.dimensions(winX + WINDOW_WIDTH / 2 - 132, winY + 152, 128, 20)
							.tooltip(Tooltip.of(Text.literal("§7Copy your Profile ID:\n§f" + ownId)))
							.build();
					this.addDrawableChild(this.copyProfileIdBtn);
				}
				int appealX = ownId.isBlank() ? (winX + WINDOW_WIDTH / 2 - 64) : (winX + WINDOW_WIDTH / 2 + 4);
				this.appealBtn = ButtonWidget.builder(Text.literal("§b🔗 Submit Appeal"), b -> {
					if (this.client != null) {
						ConfirmLinkScreen.open(this, buildAppealUrl(ownId, "ACCOUNT_BAN"), true);
					}
				}).dimensions(appealX, winY + 152, 128, 20)
						.tooltip(Tooltip.of(Text.literal("Open the Moderation Appeal form (Profile ID pre-filled)")))
						.build();
				this.addDrawableChild(this.appealBtn);
			}
		} else {
			this.reportProfileBtn = ButtonWidget.builder(Text.literal("§c⚑ Report"), b -> {
				if (this.client != null && this.profile != null) {
					this.client.setScreen(new MarketplaceReportModalScreen(this, true, this.profile.uuid(), this.profile.username()));
				}
			}).dimensions(winX + WINDOW_WIDTH - 156, winY + 5, 62, 17).build();
			this.addDrawableChild(this.reportProfileBtn);

			boolean following = this.profile != null && this.profile.viewerFollowing();
			this.followBtn = ButtonWidget.builder(Text.literal(following ? "§a✔ Following" : "§e+ Follow"), b -> toggleFollow())
					.dimensions(winX + WINDOW_WIDTH - 90, winY + 5, 80, 17).build();
			this.followBtn.active = this.profile != null && !this.followInFlight && !MarketplaceConfig.isPlaceholderUrl();
			this.addDrawableChild(this.followBtn);
		}

		// Allowlisted Social Buttons (only for handles the creator set)
		if (this.profile != null && this.profile.socialHandles() != null) {
			int sx = winX + 12;
			int sy = winY + 74;
			for (Map.Entry<MarketplaceSocialPlatform, String> e : this.profile.socialHandles().entrySet()) {
				MarketplaceSocialPlatform p = e.getKey();
				String url = p.buildCanonicalUrl(e.getValue());
				if (url == null)
					continue;
				int w = Math.max(48, this.textRenderer.getWidth(p.getBadge() + " " + p.getDisplayName()) + 10);
				if (sx + w > winX + WINDOW_WIDTH - 10)
					break;
				ButtonWidget sb = ButtonWidget.builder(Text.literal("§f" + p.getBadge() + " " + p.getDisplayName()), b -> {
					ConfirmLinkScreen.open(this, url, true);
				}).dimensions(sx, sy, w, 15).tooltip(Tooltip.of(Text.literal("§7Open " + url))).build();
				this.socialButtons.add(sb);
				this.addDrawableChild(sb);
				sx += w + 4;
			}
		}

		// Pinned Top 3 Cards
		List<MarketplaceModels.BlueprintSummary> pinnedBuilds = resolvePinnedBuilds();
		int pinW = 128;
		for (int i = 0; i < Math.min(3, pinnedBuilds.size()); i++) {
			final MarketplaceModels.BlueprintSummary pb = pinnedBuilds.get(i);
			ButtonWidget pBtn = new InvisibleSlotBtn(winX + 12 + i * (pinW + 6), winY + 108, pinW, 28,
					b -> openBlueprintInMarketplace(pb));
			this.pinCardButtons.add(pBtn);
			this.addDrawableChild(pBtn);
		}

		// Optional Folder Filter Dropdown (shown whenever the creator has at least 1 folder or an active filter)
		if (this.profile != null && (!this.profile.bundles().isEmpty() || !this.selectedBundleId.isBlank())) {
			int totalCount = this.profile.builds().size();
			int ungroupedCount = 0;
			for (MarketplaceModels.BlueprintSummary b : this.profile.builds()) {
				if (!b.hasBundle()) {
					ungroupedCount++;
				}
			}
			this.bundleFilterDropdown = new BundleDropdownWidget(
					winX + 54, winY + 139, 154, 13, true, "§6📁 ", "All Builds",
					this.selectedBundleId,
					picked -> {
						this.selectedBundleId = picked != null ? picked : "";
						this.buildPage = 0;
						rebuildWidgets();
					});
			this.bundleFilterDropdown.setBundles(this.profile.bundles(), totalCount, ungroupedCount);
			this.bundleFilterDropdown.initSearchField(this.textRenderer);
		}

		// Paginated All Builds List
		List<MarketplaceModels.BlueprintSummary> all = getFilteredBuilds();
		int maxPage = Math.max(0, (all.size() + LIST_PAGE_SIZE - 1) / LIST_PAGE_SIZE - 1);
		if (this.buildPage > maxPage) {
			this.buildPage = maxPage;
		}
		if (this.buildPage < 0) {
			this.buildPage = 0;
		}
		boolean showManage = canManageOwnBuilds();
		int start = this.buildPage * LIST_PAGE_SIZE;
		for (int i = 0; i < LIST_PAGE_SIZE && (start + i) < all.size(); i++) {
			final MarketplaceModels.BlueprintSummary build = all.get(start + i);
			int rowY = winY + 154 + i * 21;
			int rowW = showManage ? (WINDOW_WIDTH - 106) : (WINDOW_WIDTH - 24);
			ButtonWidget cardBtn = new InvisibleSlotBtn(winX + 12, rowY, rowW, 19, b -> openBlueprintInMarketplace(build));
			this.buildCardButtons.add(cardBtn);
			this.addDrawableChild(cardBtn);

			if (showManage) {
				ButtonWidget eb = ButtonWidget.builder(Text.literal("§b✏"), b -> {
					if (this.client != null) {
						this.client.setScreen(new MarketplacePublishModalScreen(this, build, updated -> refreshProfileData()));
					}
				}).dimensions(winX + WINDOW_WIDTH - 90, rowY, 24, 19).tooltip(Tooltip.of(Text.literal("Edit Metadata"))).build();

				boolean isArchived = build.archived();
				ButtonWidget ab = ButtonWidget.builder(
					Text.literal(isArchived ? "§a♻" : "§6📦"),
					b -> archiveOwnBuild(build)
				).dimensions(winX + WINDOW_WIDTH - 63, rowY, 24, 19).tooltip(Tooltip.of(Text.literal(
					isArchived
						? "§aUnarchive Blueprint\n§7Restore visibility on the Marketplace."
						: "§6Archive Blueprint\n§7Hide from Marketplace while keeping stats."
				))).build();

				ButtonWidget db = ButtonWidget.builder(Text.literal("§c🗑"), b -> deleteOwnBuild(build))
						.dimensions(winX + WINDOW_WIDTH - 36, rowY, 24, 19).tooltip(Tooltip.of(Text.literal("§cDelete Blueprint Forever"))).build();

				this.buildEditButtons.add(eb);
				this.buildArchiveButtons.add(ab);
				this.buildDeleteButtons.add(db);
				this.addDrawableChild(eb);
				this.addDrawableChild(ab);
				this.addDrawableChild(db);
			}
		}

		if (!suspended && !deletedCooldown) {
			this.prevPageBtn = ButtonWidget.builder(Text.literal("◀"), b -> {
				if (this.buildPage > 0) {
					this.buildPage--;
					rebuildWidgets();
				}
			}).dimensions(winX + 12, winY + WINDOW_HEIGHT - 22, 22, 16).build();
			this.nextPageBtn = ButtonWidget.builder(Text.literal("▶"), b -> {
				int totalPages = Math.max(1, (all.size() + LIST_PAGE_SIZE - 1) / LIST_PAGE_SIZE);
				if (this.buildPage + 1 < totalPages) {
					this.buildPage++;
					rebuildWidgets();
				}
			}).dimensions(winX + 104, winY + WINDOW_HEIGHT - 22, 22, 16).build();
			this.prevPageBtn.active = this.buildPage > 0;
			this.nextPageBtn.active = (this.buildPage + 1) * LIST_PAGE_SIZE < all.size();
			this.addDrawableChild(this.prevPageBtn);
			this.addDrawableChild(this.nextPageBtn);
		}
	}

	private void toggleFollow() {
		if (this.profile == null || this.followInFlight || isOwnProfile())
			return;
		this.followInFlight = true;
		boolean nextState = !this.profile.viewerFollowing();
		if (this.followBtn != null)
			this.followBtn.active = false;
		MarketplaceApiClient.getInstance().setFollowing(this.profile.uuid(), nextState).whenComplete((ignored, err) -> {
			if (this.client == null)
				return;
			this.client.execute(() -> {
				this.followInFlight = false;
				if (err != null) {
					this.statusText = "§c" + MarketplaceApiClient.formatFetchErrorMessage(err);
					rebuildWidgets();
				} else {
					refreshProfileData();
				}
			});
		});
	}

	private void archiveOwnBuild(MarketplaceModels.BlueprintSummary build) {
		if (build == null || this.profile == null || this.client == null || this.buildActionInFlight)
			return;
		this.client.setScreen(new CreatorBlueprintArchiveModalScreen(this, build, () -> {
			if (this.buildActionInFlight) return;
			this.buildActionInFlight = true;
			boolean nextArchived = !build.archived();
			this.statusText = nextArchived ? "§7📦 Archiving..." : "§7♻ Unarchiving...";
			MarketplaceApiClient.getInstance().setBlueprintArchived(build.id(), this.profile.uuid(), nextArchived)
				.whenComplete((updated, err) -> {
					if (this.client == null) return;
					this.client.execute(() -> {
						this.buildActionInFlight = false;
						if (err != null) {
							String errMsg = MarketplaceApiClient.formatFetchErrorMessage(err);
							this.profileSuspended = errMsg.toLowerCase(Locale.ROOT).contains("suspend");
							this.statusText = "§c" + errMsg;
						} else {
							this.profileSuspended = false;
							String msg = nextArchived
								? "§6📦 Archived \"" + build.title() + "\" (downloads preserved)."
								: "§a♻ Unarchived \"" + build.title() + "\" back to Marketplace.";
							this.statusText = msg;
							refreshProfileData(msg);
						}
					});
				});
		}));
	}

	private void deleteOwnBuild(MarketplaceModels.BlueprintSummary build) {
		if (build == null || this.profile == null || this.client == null || this.buildActionInFlight)
			return;
		this.client.setScreen(new CreatorBlueprintDeleteModalScreen(this, build, () -> {
			if (this.buildActionInFlight) return;
			this.buildActionInFlight = true;
			this.statusText = "§7🗑 Deleting...";
			MarketplaceApiClient.getInstance().deleteBlueprint(build.id(), this.profile.uuid()).whenComplete((ignored, err) -> {
				if (this.client == null) return;
				this.client.execute(() -> {
					this.buildActionInFlight = false;
					if (err != null) {
						String errMsg = MarketplaceApiClient.formatFetchErrorMessage(err);
						this.profileSuspended = errMsg.toLowerCase(Locale.ROOT).contains("suspend");
						this.statusText = "§c" + errMsg;
					} else {
						this.profileSuspended = false;
						String msg = "§c🗑 Deleted \"" + build.title() + "\".";
						this.statusText = msg;
						refreshProfileData(msg);
					}
				});
			});
		}));
	}

	private void openBlueprintInMarketplace(MarketplaceModels.BlueprintSummary summary) {
		if (this.client == null || summary == null) {
			return;
		}
		MarketplaceScreen existingMarket = findAncestorMarketplaceScreen();
		if (existingMarket != null) {
			existingMarket.focusExternalBlueprint(summary);
			this.client.setScreen(existingMarket);
			return;
		}
		this.client.setScreen(new MarketplaceScreen(this.scepterStack, this.parentScreen, summary));
	}

	private MarketplaceScreen findAncestorMarketplaceScreen() {
		Screen cursor = this.parentScreen;
		for (int depth = 0; depth < 8 && cursor != null; depth++) {
			if (cursor instanceof MarketplaceScreen market) {
				return market;
			}
			if (cursor instanceof NotificationDetailScreen notif && notif.getParentMarketplace() != null) {
				return notif.getParentMarketplace();
			}
			if (cursor instanceof CreatorProfileScreen profile) {
				cursor = profile.getParentScreen();
			} else {
				break;
			}
		}
		return null;
	}

	private List<MarketplaceModels.BlueprintSummary> resolvePinnedBuilds() {
		if (this.profile == null || this.profile.pinnedBlueprintIds().isEmpty()) {
			return List.of();
		}
		List<MarketplaceModels.BlueprintSummary> out = new ArrayList<>();
		for (String id : this.profile.pinnedBlueprintIds()) {
			for (MarketplaceModels.BlueprintSummary b : this.profile.builds()) {
				if (!b.archived() && b.id().equals(id)) {
					out.add(b);
					break;
				}
			}
		}
		return out;
	}

	private void closeScreen() {
		if (this.client != null) {
			this.client.setScreen(this.parentScreen);
		}
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (this.bundleFilterDropdown != null && this.bundleFilterDropdown.mouseClicked(mouseX, mouseY, button)) {
			return true;
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		if (this.bundleFilterDropdown != null && this.bundleFilterDropdown.mouseScrolled(mouseX, mouseY, verticalAmount)) {
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
	}

	@Override
	public boolean charTyped(char chr, int modifiers) {
		if (this.bundleFilterDropdown != null && this.bundleFilterDropdown.charTyped(chr, modifiers)) {
			return true;
		}
		return super.charTyped(chr, modifiers);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (this.bundleFilterDropdown != null && this.bundleFilterDropdown.keyPressed(keyCode, scanCode, modifiers)) {
			return true;
		}
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			closeScreen();
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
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

		if (this.copyProfileIdBtn != null && System.currentTimeMillis() > this.copiedProfileIdUntilMs) {
			if (!"§e📋 Copy Profile ID".equals(this.copyProfileIdBtn.getMessage().getString())) {
				this.copyProfileIdBtn.setMessage(Text.literal("§e📋 Copy Profile ID"));
			}
			if ("§aCopied Profile ID to clipboard.".equals(this.statusText)) {
				this.statusText = "";
			}
		}

		if (this.profile == null) {
			if (isSuspendedOwnProfile()) {
				String ownId = resolveOwnProfileId();
				String reason = (this.ownStanding != null && !this.ownStanding.banReason().isBlank())
						? this.ownStanding.banReason()
						: MarketplaceAuthManager.getInstance().getBanReason();
				int cardX = winX + 24;
				int cardY = winY + 42;
				int cardW = WINDOW_WIDTH - 48;
				int cardH = 152;
				context.fill(cardX, cardY, cardX + cardW, cardY + cardH, 0x881A0E14);
				context.drawBorder(cardX, cardY, cardW, cardH, 0xFFAA3344);
				context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("§c⚠ Account Banned"),
						winX + WINDOW_WIDTH / 2, cardY + 12, 0xFF6677);
				String suspendedBody = "§7Your Blueprint Marketplace account is banned"
						+ ((this.accountDeletedState || MarketplaceAuthManager.getInstance().isAccountDeleted())
								? " §8(creative data wiped, UUID permanently banned)" : "")
						+ "§7. You can still use offline mod tools and browse/download community blueprints, while DB uploads & writes remain blocked."
						+ (!reason.isBlank() ? "\n§eReason: §f" + reason : "");
				drawWrappedCenteredText(context, this.textRenderer, suspendedBody,
						cardX + 10, cardY + 26, cardW - 20, 52, 0xDDDDDD);
				if (!ownId.isBlank()) {
					context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("§8Profile ID: §f" + ownId),
							winX + WINDOW_WIDTH / 2, cardY + 84, 0xEEEEEE);
				}
				if (System.currentTimeMillis() <= this.copiedProfileIdUntilMs) {
					context.drawCenteredTextWithShadow(this.textRenderer,
							Text.literal("§a✔ Copied Profile ID to clipboard!"),
							winX + WINDOW_WIDTH / 2, cardY + 137, 0x55FF55);
				}
				super.render(context, mouseX, mouseY, delta);
				return;
			}
			if (isDeletedCooldownOwnProfile()) {
				String cooldownIso = !this.deletionCooldownUntil.isBlank()
						? this.deletionCooldownUntil
						: MarketplaceAuthManager.getInstance().getDeletionCooldownUntil();
				int cardX = winX + 24;
				int cardY = winY + 46;
				int cardW = WINDOW_WIDTH - 48;
				int cardH = 136;
				context.fill(cardX, cardY, cardX + cardW, cardY + cardH, 0x88141A22);
				context.drawBorder(cardX, cardY, cardW, cardH, 0xFFCC9933);
				context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("§e🗑 Account Deleted"),
						winX + WINDOW_WIDTH / 2, cardY + 14, 0xFFDD55);
				String cdLabel = !cooldownIso.isBlank()
						? cooldownIso.substring(0, Math.min(10, cooldownIso.length()))
						: "7 days";
				String deletedBody = "§7Your creator profile, blueprints, folders, and connected data have been permanently deleted.\n\n"
						+ "§fA 7-day cooldown is active before opening Profile can create a new account (eligible after §e"
						+ cdLabel + "§f).\n§8Offline mod tools and blueprint browsing/downloading remain usable.";
				drawWrappedCenteredText(context, this.textRenderer, deletedBody,
						cardX + 10, cardY + 32, cardW - 20, 88, 0xDDDDDD);
				super.render(context, mouseX, mouseY, delta);
				return;
			}
			String msg = this.loading ? "§7⏳ Loading Creator Profile..."
					: (this.statusText.isEmpty() ? "§8Profile unavailable" : this.statusText);
			drawWrappedCenteredText(context, this.textRenderer, msg, winX + 12, winY + 30, WINDOW_WIDTH - 24, WINDOW_HEIGHT - 42,
					0xFFFFFF);
			super.render(context, mouseX, mouseY, delta);
			return;
		}

		String stats = "§b📥 " + MarketplaceModels.formatCompactCount(this.profile.totalDownloads()) + " Installs"
				+ "  §8•  §e🏛 " + this.profile.blueprintCount() + " Builds"
				+ "  §8•  §a👥 " + MarketplaceModels.formatCompactCount(this.profile.followerCount()) + " Followers";
		int statsW = this.textRenderer.getWidth(stats);
		context.drawTextWithShadow(this.textRenderer, Text.literal(stats), winX + WINDOW_WIDTH - statsW - 12, winY + 31,
				0xCCCCCC);

		String badge = this.profile.founder()
				? " §6[♛ Mod Founder]"
				: (this.profile.official() ? " §a[✔ Official]" : "");
		String leftHeader = "§6" + this.profile.username() + badge;
		int maxHeaderW = Math.max(40, (WINDOW_WIDTH - 32) - statsW);
		if (this.textRenderer.getWidth(leftHeader) > maxHeaderW) {
			leftHeader = this.textRenderer.trimToWidth(leftHeader, Math.max(16, maxHeaderW - 6)) + "…";
		}
		context.drawTextWithShadow(this.textRenderer, Text.literal(leftHeader), winX + 12, winY + 31, 0xFFFFFF);

		String bio = this.profile.bioHiddenPendingReview()
				? "§8[Bio hidden pending moderation review]"
				: (this.profile.bio().isBlank() ? "§8No creator bio yet." : "§7" + this.profile.bio());
		List<OrderedText> bioLines = this.textRenderer.wrapLines(Text.literal(bio), WINDOW_WIDTH - 24);
		context.enableScissor(winX + 12, winY + 44, winX + WINDOW_WIDTH - 12, winY + 70);
		for (int i = 0; i < Math.min(2, bioLines.size()); i++) {
			context.drawTextWithShadow(this.textRenderer, bioLines.get(i), winX + 12, winY + 45 + i * 11, 0xAAAAAA);
		}
		context.disableScissor();

		// Pinned Top 3 Section
		String hoveredWorldBadgeTip = null;
		context.drawTextWithShadow(this.textRenderer, Text.literal("§e📌 Pinned Top Builds:"), winX + 12, winY + 96,
				0xFFCC00);
		List<MarketplaceModels.BlueprintSummary> pins = resolvePinnedBuilds();
		if (pins.isEmpty()) {
			context.fill(winX + 12, winY + 108, winX + WINDOW_WIDTH - 12, winY + 136, 0x440D141F);
			context.drawBorder(winX + 12, winY + 108, WINDOW_WIDTH - 24, 28, 0xFF1E2D3E);
			drawWrappedCenteredText(context, this.textRenderer, "§8[ No pinned builds ]", winX + 12, winY + 108,
					WINDOW_WIDTH - 24, 28, 0x777777);
		} else {
			int pinW = 128;
			for (int i = 0; i < Math.min(3, pins.size()); i++) {
				MarketplaceModels.BlueprintSummary pb = pins.get(i);
				int px = winX + 12 + i * (pinW + 6);
				int py = winY + 108;
				context.fill(px, py, px + pinW, py + 28, 0x551B2D44);
				context.drawBorder(px, py, pinW, 28, 0xFF00A3CC);
				boolean inWorld = MarketplaceSessionCache.getInstance().isBlueprintInWorld(pb);
				int checkW = inWorld ? this.textRenderer.getWidth("§a✔") : 0;
				int maxPinTitleW = pinW - 10 - (inWorld ? checkW + 4 : 0);
				String t = "§f" + pb.title();
				if (this.textRenderer.getWidth(t) > maxPinTitleW) {
					t = this.textRenderer.trimToWidth(t, Math.max(12, maxPinTitleW - 6)) + "…";
				}
				context.drawTextWithShadow(this.textRenderer, Text.literal(t), px + 5, py + 4, 0xFFFFFF);
				if (inWorld) {
					int checkX = px + pinW - checkW - 5;
					context.drawTextWithShadow(this.textRenderer, Text.literal("§a✔"), checkX, py + 4, 0x55FF55);
					if (mouseX >= checkX - 2 && mouseX <= checkX + checkW + 2 && mouseY >= py && mouseY < py + 15) {
						hoveredWorldBadgeTip = "§a✔ Already in your current world";
					}
				}
				String pinStat = "§b📥 " + MarketplaceModels.formatCompactCount(pb.downloads()) + " §8• §7" + pb.totalBlocks()
						+ "b";
				if (this.textRenderer.getWidth(pinStat) > pinW - 10) {
					pinStat = this.textRenderer.trimToWidth(pinStat, Math.max(12, pinW - 16)) + "…";
				}
				context.drawTextWithShadow(this.textRenderer, Text.literal(pinStat), px + 5, py + 16, 0xCCCCCC);
			}
		}

		// All Builds
		String buildsHeader = this.bundleFilterDropdown != null ? "§bBuilds:" : "§bAll Builds by Builder:";
		context.drawTextWithShadow(this.textRenderer, Text.literal(buildsHeader), winX + 12, winY + 142,
				0x55FFFF);
		if (this.bundleFilterDropdown != null) {
			this.bundleFilterDropdown.renderButton(context, this.textRenderer, mouseX, mouseY);
		}
		int standingX = -1;
		int standingW = 0;
		if (isOwnProfile() && this.ownStanding != null) {
			String standingStr = (this.ownStanding.effectiveTier() <= 0 && !this.ownStanding.hasAnyRestriction())
					? "§7Standing: §a✔ Good (0/5)"
					: "§e⚠ Strikes: " + this.ownStanding.effectiveTier() + "/5"
							+ (this.ownStanding.hasAnyRestriction() ? " §c(Muted)" : "");
			standingW = this.textRenderer.getWidth(standingStr);
			standingX = winX + WINDOW_WIDTH - standingW - 12;
			context.drawTextWithShadow(this.textRenderer, Text.literal(standingStr), standingX, winY + 142, 0xCCCCCC);
		}
		List<MarketplaceModels.BlueprintSummary> all = getFilteredBuilds();
		if (all.isEmpty()) {
			int emptyX = winX + 12;
			int emptyY = winY + 154;
			int emptyW = WINDOW_WIDTH - 24;
			int emptyH = 82;
			context.fill(emptyX, emptyY, emptyX + emptyW, emptyY + emptyH, 0x550D141F);
			context.drawBorder(emptyX, emptyY, emptyW, emptyH, 0xFF1E2D3E);
			String emptyMsg;
			if (!this.selectedBundleId.isBlank()) {
				emptyMsg = BundleDropdownWidget.UNGROUPED_FILTER_ID.equals(this.selectedBundleId)
						? "§8[ No ungrouped builds ]"
						: "§8[ No builds inside this folder yet ]";
			} else {
				emptyMsg = isOwnProfile()
						? "§8[ No published builds yet — Share a build from 3D Explorer ]"
						: "§8[ No published builds yet ]";
			}
			drawWrappedCenteredText(context, this.textRenderer, emptyMsg, emptyX, emptyY, emptyW, emptyH, 0x888888);
		} else {
			boolean showManage = canManageOwnBuilds();
			boolean showFolderTag = this.selectedBundleId.isBlank();
			int start = this.buildPage * LIST_PAGE_SIZE;
			for (int i = 0; i < LIST_PAGE_SIZE && (start + i) < all.size(); i++) {
				MarketplaceModels.BlueprintSummary b = all.get(start + i);
				int rowY = winY + 154 + i * 21;
				int rowW = showManage ? (WINDOW_WIDTH - 106) : (WINDOW_WIDTH - 24);
				context.fill(winX + 12, rowY, winX + 12 + rowW, rowY + 19, 0x44141E28);
				context.drawBorder(winX + 12, rowY, rowW, 19, 0xFF253548);
				boolean inWorld = MarketplaceSessionCache.getInstance().isBlueprintInWorld(b);
				String rightStat = (inWorld ? "§a✔ " : "")
						+ "§b📥 " + MarketplaceModels.formatCompactCount(b.downloads()) + " §8• §7" + b.totalBlocks()
						+ "b";
				int rightStatW = this.textRenderer.getWidth(rightStat);
				int rightStatX = winX + 12 + rowW - rightStatW - 6;
				context.drawTextWithShadow(this.textRenderer, Text.literal(rightStat), rightStatX, rowY + 5,
						0xCCCCCC);
				if (inWorld) {
					int checkW = this.textRenderer.getWidth("§a✔");
					if (mouseX >= rightStatX - 2 && mouseX <= rightStatX + checkW + 2 && mouseY >= rowY && mouseY < rowY + 19) {
						hoveredWorldBadgeTip = "§a✔ Already in your current world";
					}
				}

				int rightReserved = rightStatW + 18;
				if (showFolderTag && b.hasBundle()) {
					String fTag = "§6📁 " + b.bundleName();
					int maxTagW = Math.max(44, (rowW - rightStatW) / 3);
					if (this.textRenderer.getWidth(fTag) > maxTagW) {
						fTag = this.textRenderer.trimToWidth(fTag, Math.max(16, maxTagW - 6)) + "…";
					}
					int fTagW = this.textRenderer.getWidth(fTag);
					context.drawTextWithShadow(this.textRenderer, Text.literal(fTag),
							winX + 12 + rowW - rightStatW - fTagW - 14, rowY + 5, 0xFFCC44);
					rightReserved += fTagW + 10;
				}

				String rowTitle = (b.archived() ? "§6[Archived] §7" : "§f") + b.title();
				int maxTitleW = Math.max(40, rowW - rightReserved);
				if (this.textRenderer.getWidth(rowTitle) > maxTitleW) {
					rowTitle = this.textRenderer.trimToWidth(rowTitle, Math.max(16, maxTitleW - 6)) + "…";
				}
				context.drawTextWithShadow(this.textRenderer, Text.literal(rowTitle), winX + 18, rowY + 5, 0xFFFFFF);
			}
		}

		int totalPages = Math.max(1, (all.size() + LIST_PAGE_SIZE - 1) / LIST_PAGE_SIZE);
		context.drawCenteredTextWithShadow(this.textRenderer,
				Text.literal("§7Page " + (this.buildPage + 1) + "/" + totalPages), winX + 69, winY + WINDOW_HEIGHT - 18, 0xAAAAAA);

		boolean truncatedStatus = false;
		int statusX = winX + 134;
		int statusY = winY + WINDOW_HEIGHT - 18;
		int maxStatusW = (this.cancelDeletionBtn != null) ? (WINDOW_WIDTH - 252) : (WINDOW_WIDTH - 146);
		String resolvedStatus = this.statusText;
		if (resolvedStatus.isEmpty() && this.ownStanding != null && this.ownStanding.deletion() != null && this.ownStanding.deletion().active()) {
			MarketplaceModels.CreatorDeletionStatus del = this.ownStanding.deletion();
			String datePart = del.targetTimestamp().length() >= 10 ? del.targetTimestamp().substring(0, 10) : del.targetTimestamp();
			resolvedStatus = del.isPendingConfirm()
					? "§e⚠ Deletion confirm pending in 🔔 (exp " + datePart + ")"
					: del.isCountdownActive()
						? "§e⏳ Account deletes after " + datePart
						: "§c⚠ Final deletion confirm in 🔔 (exp " + datePart + ")";
		}
		if (!resolvedStatus.isEmpty()) {
			String displayStatus = resolvedStatus;
			if (this.textRenderer.getWidth(displayStatus) > maxStatusW) {
				displayStatus = this.textRenderer.trimToWidth(displayStatus, Math.max(16, maxStatusW - 6)) + "…";
				truncatedStatus = true;
			}
			context.enableScissor(statusX, winY + WINDOW_HEIGHT - 22, statusX + maxStatusW, winY + WINDOW_HEIGHT - 4);
			context.drawTextWithShadow(this.textRenderer, Text.literal(displayStatus), statusX, statusY, 0xFF7777);
			context.disableScissor();
		}
		boolean dropdownOpen = this.bundleFilterDropdown != null && this.bundleFilterDropdown.isExpanded();
		super.render(context, dropdownOpen ? -1 : mouseX, dropdownOpen ? -1 : mouseY, delta);
		if (!dropdownOpen && truncatedStatus
				&& mouseX >= statusX && mouseX < winX + WINDOW_WIDTH - 10
				&& mouseY >= winY + WINDOW_HEIGHT - 22 && mouseY < winY + WINDOW_HEIGHT - 4) {
			context.drawTooltip(this.textRenderer, Text.literal(this.statusText), mouseX, mouseY);
		} else if (!dropdownOpen && standingX >= 0 && this.ownStanding != null
				&& mouseX >= standingX && mouseX <= winX + WINDOW_WIDTH - 10
				&& mouseY >= winY + 140 && mouseY <= winY + 151) {
			List<Text> tip = new ArrayList<>();
			tip.add(Text.literal("§eSBM Account Standing: §fTier " + this.ownStanding.effectiveTier() + "/5"));
			if (!this.ownStanding.publishRestrictedUntil().isBlank()) {
				tip.add(Text.literal("§cPublish Mute until: §7" + this.ownStanding.publishRestrictedUntil()));
			}
			if (!this.ownStanding.reportRestrictedUntil().isBlank()) {
				tip.add(Text.literal("§cReport Mute until: §7" + this.ownStanding.reportRestrictedUntil()));
			}
			if (!this.ownStanding.profileRestrictedUntil().isBlank()) {
				tip.add(Text.literal("§cProfile Lock until: §7" + this.ownStanding.profileRestrictedUntil()));
			}
			if (!this.ownStanding.hasAnyRestriction()) {
				tip.add(Text.literal("§aNo active restrictions."));
			}
			tip.add(Text.literal("§8Standing steps down 1 tier per 30 clean days."));
			context.drawTooltip(this.textRenderer, tip, mouseX, mouseY);
		} else if (!dropdownOpen && hoveredWorldBadgeTip != null) {
			context.drawTooltip(this.textRenderer, Text.literal(hoveredWorldBadgeTip), mouseX, mouseY);
		}
		if (this.bundleFilterDropdown != null) {
			this.bundleFilterDropdown.renderOverlay(context, this.textRenderer, mouseX, mouseY, delta);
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

	private static class InvisibleSlotBtn extends ButtonWidget {
		InvisibleSlotBtn(int x, int y, int width, int height, PressAction onPress) {
			super(x, y, width, height, Text.empty(), onPress, DEFAULT_NARRATION_SUPPLIER);
		}

		@Override
		protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
		}
	}
}
