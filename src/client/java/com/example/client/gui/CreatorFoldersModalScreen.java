package com.example.client.gui;

import com.example.client.marketplace.MarketplaceApiClient;
import com.example.client.marketplace.MarketplaceAuthManager;
import com.example.client.marketplace.MarketplaceSessionCache;
import com.example.marketplace.MarketplaceConfig;
import com.example.marketplace.MarketplaceModels;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/**
 * Folder management modal for the signed-in creator: create unlimited folders,
 * rename existing folders inline, jump to a folder view, or delete a folder (ungroup or wipe).
 */
public class CreatorFoldersModalScreen extends Screen {

	private static final int WINDOW_WIDTH = 376;
	private static final int WINDOW_HEIGHT = 266;
	private static final int PAGE_SIZE = 5;

	private final Screen parentScreen;
	private final String creatorUuid;
	private final Consumer<String> onSelectFilterCallback;
	private final Runnable onMutatedCallback;

	private MarketplaceModels.CreatorProfile profile;
	private TextFieldWidget createField;
	private ButtonWidget createBtn;
	private TextFieldWidget renameField;
	private ButtonWidget renameSaveBtn;
	private ButtonWidget renameCancelBtn;
	private TextFieldWidget searchField;
	private ButtonWidget clearSearchBtn;
	private ButtonWidget prevPageBtn;
	private ButtonWidget nextPageBtn;
	private final List<ButtonWidget> rowActionButtons = new ArrayList<>();

	private String editingBundleId = "";
	private String draftCreate = "";
	private String draftRename = "";
	private String searchQuery = "";
	private int page = 0;
	private boolean busy = false;
	private String statusText = "";

	public CreatorFoldersModalScreen(
		Screen parentScreen,
		MarketplaceModels.CreatorProfile initialProfile,
		Consumer<String> onSelectFilterCallback,
		Runnable onMutatedCallback
	) {
		super(Text.literal("Manage Folders"));
		this.parentScreen = parentScreen;
		this.profile = initialProfile;
		this.creatorUuid = (initialProfile != null && !initialProfile.uuid().isBlank())
			? initialProfile.uuid()
			: resolveOwnUuid();
		this.onSelectFilterCallback = onSelectFilterCallback;
		this.onMutatedCallback = onMutatedCallback;
	}

	private static String resolveOwnUuid() {
		var uuid = MarketplaceAuthManager.getInstance().getCurrentSessionUuidOrNull();
		return uuid != null ? uuid.toString() : "";
	}

	@Override
	protected void init() {
		super.init();
		syncProfileFromCache();
		if (this.profile == null && !this.creatorUuid.isBlank() && !MarketplaceConfig.isPlaceholderUrl()) {
			refreshFromServer();
		}
		rebuildWidgets();
	}

	private void syncProfileFromCache() {
		if (this.creatorUuid.isBlank()) return;
		MarketplaceModels.CreatorProfile cached = MarketplaceSessionCache.getInstance().getCreatorProfile(this.creatorUuid);
		if (cached != null) {
			this.profile = cached;
		}
	}

	private void refreshFromServer() {
		if (this.creatorUuid.isBlank() || MarketplaceConfig.isPlaceholderUrl()) return;
		MarketplaceApiClient.getInstance().fetchCreatorProfile(this.creatorUuid).whenComplete((loaded, err) -> {
			if (this.client == null) return;
			this.client.execute(() -> {
				if (err == null && loaded != null) {
					this.profile = loaded;
					if (this.client.currentScreen == this) {
						rebuildWidgets();
					}
				}
			});
		});
	}

	private List<MarketplaceModels.CreatorBundle> getBundles() {
		return this.profile != null ? this.profile.bundles() : List.of();
	}

	private List<MarketplaceModels.CreatorBundle> getFilteredBundles() {
		List<MarketplaceModels.CreatorBundle> all = getBundles();
		String q = this.searchQuery != null ? this.searchQuery.trim().toLowerCase(Locale.ROOT) : "";
		if (q.isEmpty()) {
			return all;
		}
		List<MarketplaceModels.CreatorBundle> matched = new ArrayList<>();
		for (MarketplaceModels.CreatorBundle b : all) {
			if (b.name() != null && b.name().toLowerCase(Locale.ROOT).contains(q)) {
				matched.add(b);
			}
		}
		return matched;
	}

	private Map<String, Integer> computeLiveBuildCounts() {
		Map<String, Integer> counts = new LinkedHashMap<>();
		if (this.profile != null) {
			for (MarketplaceModels.BlueprintSummary b : this.profile.builds()) {
				if (b != null && !b.bundleId().isBlank()) {
					counts.merge(b.bundleId(), 1, Integer::sum);
				}
			}
		}
		return counts;
	}

	private void rebuildWidgets() {
		if (this.createField != null) this.draftCreate = this.createField.getText();
		if (this.renameField != null) this.draftRename = this.renameField.getText();
		if (this.searchField != null) this.searchQuery = this.searchField.getText();
		this.clearChildren();
		this.rowActionButtons.clear();

		int winX = (this.width - WINDOW_WIDTH) / 2;
		int winY = (this.height - WINDOW_HEIGHT) / 2;

		boolean isRenaming = !this.editingBundleId.isBlank();

		// Create / Rename Input Strip at winY + 38
		if (!isRenaming) {
			this.renameField = null;
			this.renameSaveBtn = null;
			this.renameCancelBtn = null;

			this.createField = new TextFieldWidget(
				this.textRenderer, winX + 12, winY + 38, WINDOW_WIDTH - 96, 17, Text.literal("New Folder Name")
			);
			this.createField.setMaxLength(MarketplaceConfig.MAX_BUNDLE_NAME_LEN);
			this.createField.setPlaceholder(Text.literal("§8New folder name (2-60 chars)..."));
			this.createField.setText(this.draftCreate);
			this.createField.setChangedListener(s -> this.draftCreate = s != null ? s : "");
			this.addDrawableChild(this.createField);

			this.createBtn = ButtonWidget.builder(Text.literal("§a+ Create"), b -> submitCreate())
				.dimensions(winX + WINDOW_WIDTH - 80, winY + 38, 68, 17)
				.build();
			this.createBtn.active = !this.busy;
			this.addDrawableChild(this.createBtn);
		} else {
			this.createField = null;
			this.createBtn = null;

			this.renameField = new TextFieldWidget(
				this.textRenderer, winX + 12, winY + 38, WINDOW_WIDTH - 102, 17, Text.literal("Rename Folder")
			);
			this.renameField.setMaxLength(MarketplaceConfig.MAX_BUNDLE_NAME_LEN);
			this.renameField.setPlaceholder(Text.literal("§8Updated folder name..."));
			this.renameField.setText(this.draftRename);
			this.renameField.setChangedListener(s -> this.draftRename = s != null ? s : "");
			this.addDrawableChild(this.renameField);
			this.setFocused(this.renameField);

			this.renameSaveBtn = ButtonWidget.builder(Text.literal("§aSave"), b -> submitRename())
				.dimensions(winX + WINDOW_WIDTH - 86, winY + 38, 48, 17)
				.build();
			this.renameSaveBtn.active = !this.busy;
			this.addDrawableChild(this.renameSaveBtn);

			this.renameCancelBtn = ButtonWidget.builder(Text.literal("§7✕"), b -> {
				this.editingBundleId = "";
				this.draftRename = "";
				rebuildWidgets();
			}).dimensions(winX + WINDOW_WIDTH - 34, winY + 38, 22, 17).build();
			this.renameCancelBtn.active = !this.busy;
			this.addDrawableChild(this.renameCancelBtn);
		}

		// Folder Search Bar at winY + 59 (preserving focus & cursor across live filtering)
		int searchX = winX + 148;
		int clearW = 17;
		int searchW = WINDOW_WIDTH - 160 - clearW - 2;
		this.searchField = new TextFieldWidget(
			this.textRenderer, searchX, winY + 59, searchW, 15, Text.literal("Search Folders")
		);
		this.searchField.setMaxLength(MarketplaceConfig.MAX_BUNDLE_NAME_LEN);
		this.searchField.setPlaceholder(Text.literal("§8🔍 Search folders..."));
		this.searchField.setText(this.searchQuery);
		this.searchField.setChangedListener(s -> {
			String next = s != null ? s : "";
			if (!next.equals(this.searchQuery)) {
				this.searchQuery = next;
				this.page = 0;
				rebuildFolderRowWidgets(winX, winY);
			}
		});
		this.addDrawableChild(this.searchField);

		this.clearSearchBtn = ButtonWidget.builder(Text.literal("§7✕"), b -> {
			this.searchQuery = "";
			this.page = 0;
			if (this.searchField != null) {
				this.searchField.setText("");
			}
			rebuildFolderRowWidgets(winX, winY);
		}).dimensions(searchX + searchW + 2, winY + 59, clearW, 15)
			.tooltip(Tooltip.of(Text.literal("Clear folder search")))
			.build();
		this.clearSearchBtn.visible = !this.searchQuery.isBlank();
		this.clearSearchBtn.active = !this.busy && !this.searchQuery.isBlank();
		this.addDrawableChild(this.clearSearchBtn);

		int botY = winY + WINDOW_HEIGHT - 24;
		this.prevPageBtn = ButtonWidget.builder(Text.literal("◀"), b -> {
			if (this.page > 0) {
				this.page--;
				rebuildFolderRowWidgets(winX, winY);
			}
		}).dimensions(winX + 12, botY, 22, 16).build();
		this.addDrawableChild(this.prevPageBtn);

		this.nextPageBtn = ButtonWidget.builder(Text.literal("▶"), b -> {
			List<MarketplaceModels.CreatorBundle> filtered = getFilteredBundles();
			int totalPages = Math.max(1, (filtered.size() + PAGE_SIZE - 1) / PAGE_SIZE);
			if (this.page + 1 < totalPages) {
				this.page++;
				rebuildFolderRowWidgets(winX, winY);
			}
		}).dimensions(winX + 102, botY, 22, 16).build();
		this.addDrawableChild(this.nextPageBtn);

		ButtonWidget doneBtn = ButtonWidget.builder(Text.literal("§aDone"), b -> closeScreen())
			.dimensions(winX + WINDOW_WIDTH - 68, botY, 56, 16)
			.build();
		doneBtn.active = !this.busy;
		this.addDrawableChild(doneBtn);

		rebuildFolderRowWidgets(winX, winY);
	}

	private void rebuildFolderRowWidgets(int winX, int winY) {
		for (ButtonWidget oldBtn : this.rowActionButtons) {
			this.remove(oldBtn);
		}
		this.rowActionButtons.clear();

		List<MarketplaceModels.CreatorBundle> bundles = getFilteredBundles();
		Map<String, Integer> liveCounts = computeLiveBuildCounts();
		int totalPages = Math.max(1, (bundles.size() + PAGE_SIZE - 1) / PAGE_SIZE);
		if (this.page >= totalPages) this.page = totalPages - 1;
		if (this.page < 0) this.page = 0;

		int start = this.page * PAGE_SIZE;
		for (int i = 0; i < PAGE_SIZE && (start + i) < bundles.size(); i++) {
			final MarketplaceModels.CreatorBundle bundle = bundles.get(start + i);
			final int liveCount = liveCounts.containsKey(bundle.id()) ? liveCounts.get(bundle.id()) : bundle.buildCount();
			int ry = winY + 80 + i * 28;
			int rx = winX + WINDOW_WIDTH - 12;

			ButtonWidget delBtn = ButtonWidget.builder(Text.literal("§c🗑"), b -> openDeleteModal(bundle, liveCount))
				.dimensions(rx - 24, ry + 2, 24, 19)
				.tooltip(Tooltip.of(Text.literal("Delete Folder (Ungroup or Delete Blueprints)")))
				.build();
			delBtn.active = !this.busy;
			this.rowActionButtons.add(delBtn);
			this.addDrawableChild(delBtn);

			ButtonWidget renBtn = ButtonWidget.builder(Text.literal("§b✏"), b -> {
				this.editingBundleId = bundle.id();
				this.draftRename = bundle.name();
				this.statusText = "";
				rebuildWidgets();
			}).dimensions(rx - 52, ry + 2, 24, 19).tooltip(Tooltip.of(Text.literal("Rename Folder"))).build();
			renBtn.active = !this.busy;
			this.rowActionButtons.add(renBtn);
			this.addDrawableChild(renBtn);

			if (this.onSelectFilterCallback != null) {
				ButtonWidget viewBtn = ButtonWidget.builder(Text.literal("§e👁"), b -> {
					this.onSelectFilterCallback.accept(bundle.id());
					closeScreen();
				}).dimensions(rx - 80, ry + 2, 24, 19)
					.tooltip(Tooltip.of(Text.literal("Filter profile to builds in '" + bundle.name() + "'")))
					.build();
				viewBtn.active = !this.busy;
				this.rowActionButtons.add(viewBtn);
				this.addDrawableChild(viewBtn);
			}
		}

		if (this.clearSearchBtn != null) {
			boolean hasQuery = !this.searchQuery.isBlank();
			this.clearSearchBtn.visible = hasQuery;
			this.clearSearchBtn.active = !this.busy && hasQuery;
		}
		if (this.prevPageBtn != null) {
			this.prevPageBtn.active = !this.busy && this.page > 0;
		}
		if (this.nextPageBtn != null) {
			this.nextPageBtn.active = !this.busy && (this.page + 1) < totalPages;
		}
	}

	private boolean hasDuplicateName(String candidateName, String ignoreBundleId) {
		for (MarketplaceModels.CreatorBundle b : getBundles()) {
			if (ignoreBundleId != null && ignoreBundleId.equals(b.id())) continue;
			if (b.name().equalsIgnoreCase(candidateName)) {
				return true;
			}
		}
		return false;
	}

	private void submitCreate() {
		if (this.busy || this.createField == null) return;
		if (MarketplaceConfig.isPlaceholderUrl()) {
			this.statusText = "§eOffline mode: connect Live API to manage folders.";
			return;
		}
		String sessionIssue = MarketplaceAuthManager.getInstance().getOnlineSessionIssue();
		if (sessionIssue != null) {
			this.statusText = "§c" + sessionIssue;
			return;
		}
		String cleanName = MarketplaceConfig.normalizeBundleName(this.createField.getText());
		String valErr = MarketplaceConfig.validateBundleName(cleanName);
		if (valErr != null) {
			this.statusText = "§c" + valErr;
			return;
		}
		if (hasDuplicateName(cleanName, null)) {
			this.statusText = "§cYou already have a folder named '" + cleanName + "'.";
			return;
		}

		this.busy = true;
		this.statusText = "§7Creating folder...";
		rebuildWidgets();

		MarketplaceApiClient.getInstance().createBundle(this.creatorUuid, cleanName).whenComplete((created, err) -> {
			if (this.client == null) return;
			this.client.execute(() -> {
				this.busy = false;
				if (err != null) {
					this.statusText = "§c" + MarketplaceApiClient.formatFetchErrorMessage(err);
				} else {
					this.draftCreate = "";
					this.searchQuery = "";
					this.page = 0;
					this.statusText = "§a✔ Created folder '" + created.name() + "'";
					syncProfileFromCache();
					if (this.profile == null) {
						refreshFromServer();
					}
					notifyMutated();
				}
				rebuildWidgets();
			});
		});
	}

	private void submitRename() {
		if (this.busy || this.renameField == null || this.editingBundleId.isBlank()) return;
		if (MarketplaceConfig.isPlaceholderUrl()) {
			this.statusText = "§eOffline mode: connect Live API to manage folders.";
			return;
		}
		String cleanName = MarketplaceConfig.normalizeBundleName(this.renameField.getText());
		String valErr = MarketplaceConfig.validateBundleName(cleanName);
		if (valErr != null) {
			this.statusText = "§c" + valErr;
			return;
		}
		if (hasDuplicateName(cleanName, this.editingBundleId)) {
			this.statusText = "§cYou already have a folder named '" + cleanName + "'.";
			return;
		}

		this.busy = true;
		this.statusText = "§7Renaming folder...";
		String targetId = this.editingBundleId;
		rebuildWidgets();

		MarketplaceApiClient.getInstance().renameBundle(this.creatorUuid, targetId, cleanName)
			.whenComplete((updated, err) -> {
				if (this.client == null) return;
				this.client.execute(() -> {
					this.busy = false;
					if (err != null) {
						this.statusText = "§c" + MarketplaceApiClient.formatFetchErrorMessage(err);
					} else {
						this.editingBundleId = "";
						this.draftRename = "";
						this.statusText = "§a✔ Renamed folder to '" + updated.name() + "'";
						syncProfileFromCache();
						notifyMutated();
					}
					rebuildWidgets();
				});
			});
	}

	private void openDeleteModal(MarketplaceModels.CreatorBundle bundle, int liveCount) {
		if (this.client == null || this.busy || bundle == null) return;
		this.client.setScreen(new CreatorFolderDeleteModalScreen(
			this, this.creatorUuid, bundle, liveCount,
			mode -> {
				if (this.editingBundleId.equals(bundle.id())) {
					this.editingBundleId = "";
					this.draftRename = "";
				}
				syncProfileFromCache();
				notifyMutated();
				this.statusText = mode == MarketplaceModels.BundleDeleteMode.DELETE_BLUEPRINTS
					? "§a✔ Deleted folder and all blueprints inside."
					: "§a✔ Folder deleted and builds ungrouped.";
			}
		));
	}

	private void notifyMutated() {
		if (this.onMutatedCallback != null) {
			this.onMutatedCallback.run();
		}
	}

	private void closeScreen() {
		if (this.client != null) {
			this.client.setScreen(this.parentScreen);
		}
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == GLFW.GLFW_KEY_ESCAPE && !this.busy) {
			if (!this.editingBundleId.isBlank()) {
				this.editingBundleId = "";
				this.draftRename = "";
				rebuildWidgets();
				return true;
			}
			closeScreen();
			return true;
		}
		if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && !this.busy) {
			if (this.renameField != null && this.renameField.isFocused()) {
				submitRename();
				return true;
			}
			if (this.createField != null && this.createField.isFocused()) {
				submitCreate();
				return true;
			}
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	protected void applyBlur(float delta) {}

	@Override
	public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		context.fill(0, 0, this.width, this.height, 0x99000000);
		int winX = (this.width - WINDOW_WIDTH) / 2;
		int winY = (this.height - WINDOW_HEIGHT) / 2;

		context.fill(winX, winY, winX + WINDOW_WIDTH, winY + WINDOW_HEIGHT, 0xF5111822);
		context.drawBorder(winX, winY, WINDOW_WIDTH, WINDOW_HEIGHT, 0xFFE2B007);
		context.fill(winX + 1, winY + 1, winX + WINDOW_WIDTH - 1, winY + 23, 0xDD1B2A3A);
		context.drawCenteredTextWithShadow(
			this.textRenderer, Text.literal("§6📁 MANAGE CREATOR FOLDERS"), this.width / 2, winY + 7, 0xFFFFFF
		);

		String modeLabel = this.editingBundleId.isBlank()
			? "§7Create New Folder:"
			: "§bRenaming Folder:";
		context.drawTextWithShadow(this.textRenderer, Text.literal(modeLabel), winX + 12, winY + 27, 0xCCCCCC);

		List<MarketplaceModels.CreatorBundle> allBundles = getBundles();
		List<MarketplaceModels.CreatorBundle> bundles = getFilteredBundles();
		Map<String, Integer> liveCounts = computeLiveBuildCounts();
		String countLabel = this.searchQuery.isBlank()
			? "§eYour Folders §7(" + allBundles.size() + "):"
			: "§eFolders §7(" + bundles.size() + "/" + allBundles.size() + "):";
		context.drawTextWithShadow(
			this.textRenderer,
			Text.literal(countLabel),
			winX + 12, winY + 62, 0xFFCC00
		);

		if (bundles.isEmpty()) {
			int ex = winX + 12;
			int ey = winY + 80;
			int ew = WINDOW_WIDTH - 24;
			int eh = 136;
			context.fill(ex, ey, ex + ew, ey + eh, 0x550D141F);
			context.drawBorder(ex, ey, ew, eh, 0xFF1E2D3E);
			String emptyText = this.searchQuery.isBlank()
				? "§8[ No folders yet — create one above to organize builds ]"
				: "§8[ No folders match \"" + this.searchQuery.trim() + "\" ]";
			if (this.textRenderer.getWidth(emptyText) > ew - 16) {
				emptyText = this.textRenderer.trimToWidth(emptyText, ew - 22) + "…§8 ]";
			}
			context.drawCenteredTextWithShadow(
				this.textRenderer,
				Text.literal(emptyText),
				ex + ew / 2, ey + eh / 2 - 4, 0x888888
			);
		} else {
			int start = this.page * PAGE_SIZE;
			int rightActionReserve = this.onSelectFilterCallback != null ? 86 : 58;
			for (int i = 0; i < PAGE_SIZE && (start + i) < bundles.size(); i++) {
				MarketplaceModels.CreatorBundle b = bundles.get(start + i);
				int count = liveCounts.containsKey(b.id()) ? liveCounts.get(b.id()) : b.buildCount();
				int ry = winY + 80 + i * 28;
				int rowW = WINDOW_WIDTH - 24 - rightActionReserve;
				boolean isEditing = b.id().equals(this.editingBundleId);
				context.fill(winX + 12, ry, winX + 12 + rowW, ry + 23, isEditing ? 0x661B3A4B : 0x44141E28);
				context.drawBorder(winX + 12, ry, rowW, 23, isEditing ? 0xFF00E5FF : 0xFF253548);

				String noun = count == 1 ? "build" : "builds";
				String countStr = "§7" + count + " " + noun;
				int countW = this.textRenderer.getWidth(countStr);
				context.drawTextWithShadow(this.textRenderer, Text.literal(countStr),
					winX + 12 + rowW - countW - 6, ry + 7, 0xAAAAAA);

				String nameLabel = "§6📁 §f" + b.name();
				int maxNW = Math.max(40, rowW - countW - 18);
				if (this.textRenderer.getWidth(nameLabel) > maxNW) {
					nameLabel = this.textRenderer.trimToWidth(nameLabel, Math.max(12, maxNW - 6)) + "…";
				}
				context.drawTextWithShadow(this.textRenderer, Text.literal(nameLabel), winX + 18, ry + 7, 0xFFFFFF);
			}
		}

		int totalPages = Math.max(1, (bundles.size() + PAGE_SIZE - 1) / PAGE_SIZE);
		context.drawCenteredTextWithShadow(
			this.textRenderer, Text.literal("§7Page " + (this.page + 1) + "/" + totalPages),
			winX + 68, winY + WINDOW_HEIGHT - 20, 0xAAAAAA
		);

		if (!this.statusText.isEmpty()) {
			int sx = winX + 132;
			int sw = WINDOW_WIDTH - 208;
			String disp = this.statusText;
			if (this.textRenderer.getWidth(disp) > sw) {
				disp = this.textRenderer.trimToWidth(disp, Math.max(16, sw - 6)) + "…";
			}
			context.drawTextWithShadow(this.textRenderer, Text.literal(disp), sx, winY + WINDOW_HEIGHT - 20, 0xFFFFFF);
		}

		super.render(context, mouseX, mouseY, delta);
	}
}
