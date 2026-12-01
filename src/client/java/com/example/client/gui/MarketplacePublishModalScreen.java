package com.example.client.gui;

import com.example.blueprint.StructureBlueprint;
import com.example.client.marketplace.MarketplaceApiClient;
import com.example.client.marketplace.MarketplaceAuthManager;
import com.example.client.marketplace.MarketplaceSessionCache;
import com.example.marketplace.BlueprintJsonCodec;
import com.example.marketplace.MarketplaceCategoryRegistry;
import com.example.marketplace.MarketplaceConfig;
import com.example.marketplace.MarketplaceModels;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/**
 * Modal screen for publishing a captured blueprint to SBM ({@code POST}) or editing an existing
 * published blueprint's metadata in real time ({@code PATCH}, preserving all downloads).
 */
public class MarketplacePublishModalScreen extends Screen {

	private static final int WINDOW_WIDTH = 340;
	private static final int WINDOW_HEIGHT = 314;

	private final Screen parentScreen;
	private final boolean editMode;
	private StructureBlueprint blueprint;
	private final MarketplaceModels.BlueprintSummary existingSummary;
	private final Consumer<MarketplaceModels.BlueprintSummary> onSuccessCallback;

	private TextFieldWidget titleField;
	private TextFieldWidget descField;
	private CategoryDropdownWidget primaryCategoryDropdown;
	private CategoryDropdownWidget addTagDropdown;
	private BundleDropdownWidget folderDropdown;
	private ButtonWidget manageFoldersBtn;
	private final List<String> extraTags = new ArrayList<>();
	private final List<ButtonWidget> tagPillButtons = new ArrayList<>();
	private ButtonWidget stripRestrictedBtn;
	private ButtonWidget confirmSafeBtn;
	private ButtonWidget submitBtn;

	private String draftTitle;
	private String draftDesc;
	private String draftCat;
	private String selectedBundleId = "";
	private boolean initializedDraft = false;
	private boolean safeConfirmed = false;
	private BlueprintJsonCodec.PublishValidationResult validationResult;
	private String statusText = "";
	private boolean submitting = false;

	/**
	 * Publish New constructor.
	 */
	public MarketplacePublishModalScreen(Screen parentScreen, StructureBlueprint blueprint) {
		super(Text.literal("Publish Blueprint to SBM"));
		this.parentScreen = parentScreen;
		this.editMode = false;
		this.blueprint = blueprint;
		this.existingSummary = null;
		this.onSuccessCallback = null;
	}

	/**
	 * Edit Metadata (PATCH) constructor — preserves download counts.
	 */
	public MarketplacePublishModalScreen(
		Screen parentScreen,
		MarketplaceModels.BlueprintSummary existingSummary,
		Consumer<MarketplaceModels.BlueprintSummary> onSuccessCallback
	) {
		super(Text.literal("Edit Published Blueprint"));
		this.parentScreen = parentScreen;
		this.editMode = true;
		this.blueprint = null;
		this.existingSummary = existingSummary;
		this.onSuccessCallback = onSuccessCallback;
		if (existingSummary != null) {
			this.selectedBundleId = existingSummary.bundleId();
			if (existingSummary.tagSlugs() != null) {
				for (String slug : existingSummary.tagSlugs()) {
					if (this.extraTags.size() < MarketplaceConfig.MAX_SECONDARY_TAGS && !slug.equals(existingSummary.categorySlug())) {
						this.extraTags.add(slug);
					}
				}
			}
		}
	}

	@Override
	protected void init() {
		if (this.titleField != null) this.draftTitle = this.titleField.getText();
		if (this.descField != null) this.draftDesc = this.descField.getText();
		if (this.primaryCategoryDropdown != null) this.draftCat = this.primaryCategoryDropdown.getSelectedSlug();
		if (this.folderDropdown != null) this.selectedBundleId = this.folderDropdown.getSelectedId();

		super.init();
		int winX = (this.width - WINDOW_WIDTH) / 2;
		int winY = (this.height - WINDOW_HEIGHT) / 2;

		if (!this.initializedDraft) {
			this.initializedDraft = true;
			this.draftTitle = this.editMode && this.existingSummary != null
				? this.existingSummary.title()
				: (this.blueprint != null ? this.blueprint.getName() : "");
			this.draftDesc = this.editMode && this.existingSummary != null
				? this.existingSummary.description()
				: (this.blueprint != null ? this.blueprint.getDescription() : "");
			this.draftCat = this.editMode && this.existingSummary != null ? this.existingSummary.categorySlug() : "castle";
		}
		String initTitle = this.draftTitle != null ? this.draftTitle : "";
		String initDesc = this.draftDesc != null ? this.draftDesc : "";
		String initCat = this.draftCat != null ? this.draftCat : "castle";

		this.titleField = new TextFieldWidget(this.textRenderer, winX + 76, winY + 62, WINDOW_WIDTH - 88, 16, Text.literal("Title"));
		this.titleField.setMaxLength(MarketplaceConfig.MAX_TITLE_LEN);
		this.titleField.setText(initTitle);
		this.titleField.setChangedListener(s -> this.draftTitle = s != null ? s : "");
		this.addDrawableChild(this.titleField);

		this.primaryCategoryDropdown = new CategoryDropdownWidget(
			winX + 76, winY + 84, WINDOW_WIDTH - 88, 17, false, "", initCat,
			slug -> {
				this.draftCat = slug;
				this.extraTags.removeIf(t -> t.equals(slug));
			}
		);
		this.primaryCategoryDropdown.initSearchField(this.textRenderer);

		this.addTagDropdown = new CategoryDropdownWidget(
			winX + 76, winY + 106, WINDOW_WIDTH - 88, 17, false, "+ Tag: ", "",
			slug -> addExtraTag(slug)
		);
		this.addTagDropdown.initSearchField(this.textRenderer);

		rebuildTagPills(winX, winY);

		this.folderDropdown = new BundleDropdownWidget(
			winX + 76, winY + 145, WINDOW_WIDTH - 110, 17, false, "📁 ", "(None)",
			this.selectedBundleId,
			picked -> this.selectedBundleId = picked != null ? picked : ""
		);
		this.folderDropdown.initSearchField(this.textRenderer);

		this.manageFoldersBtn = ButtonWidget.builder(Text.literal("§6📁"), b -> openFolderManager())
			.dimensions(winX + WINDOW_WIDTH - 30, winY + 145, 18, 17)
			.tooltip(Tooltip.of(Text.literal("Create, rename, or delete folders")))
			.build();
		this.manageFoldersBtn.active = !MarketplaceConfig.isPlaceholderUrl()
			&& MarketplaceAuthManager.getInstance().getOnlineSessionIssue() == null;
		this.addDrawableChild(this.manageFoldersBtn);

		syncBundlesFromCacheOrFetch();

		this.descField = new TextFieldWidget(this.textRenderer, winX + 12, winY + 178, WINDOW_WIDTH - 24, 20, Text.literal("Description"));
		this.descField.setMaxLength(MarketplaceConfig.MAX_DESC_LEN);
		this.descField.setPlaceholder(Text.literal("§8Short description (max 500 chars)..."));
		this.descField.setText(initDesc);
		this.descField.setChangedListener(s -> this.draftDesc = s != null ? s : "");
		this.addDrawableChild(this.descField);

		if (!this.editMode) {
			if (this.validationResult == null) {
				this.validationResult = BlueprintJsonCodec.validateForPublish(this.blueprint);
			}
			this.stripRestrictedBtn = ButtonWidget.builder(Text.literal("§e🧹 Strip Restricted Blocks"), b -> {
				this.blueprint = BlueprintJsonCodec.stripRestrictedBlocks(this.blueprint);
				this.validationResult = BlueprintJsonCodec.validateForPublish(this.blueprint);
				b.visible = this.validationResult.hasRestrictedBlocks();
				this.statusText = this.validationResult.valid()
					? (this.validationResult.hasModdedBlocks() ? "§a✔ Ready to publish modded blueprint!" : "§a✔ Ready to publish vanilla-safe!")
					: "§c" + this.validationResult.errorMessage();
			}).dimensions(winX + 12, winY + 204, 178, 16).build();
			this.stripRestrictedBtn.visible = this.validationResult != null && this.validationResult.hasRestrictedBlocks();
			this.addDrawableChild(this.stripRestrictedBtn);
		}

		this.confirmSafeBtn = ButtonWidget.builder(
			Text.literal(this.safeConfirmed ? "§a[✔] Safe & Appropriate" : "§7[ ] Confirm Safe Content"),
			b -> {
				this.safeConfirmed = !this.safeConfirmed;
				b.setMessage(Text.literal(this.safeConfirmed ? "§a[✔] Safe & Appropriate" : "§7[ ] Confirm Safe Content"));
			}
		).dimensions(winX + 12, winY + 226, 178, 17).build();
		if (this.editMode) {
			this.safeConfirmed = true;
			this.confirmSafeBtn.visible = false;
		}
		this.addDrawableChild(this.confirmSafeBtn);

		this.submitBtn = ButtonWidget.builder(Text.literal(this.editMode ? "§a✔ Save Changes" : "§a🚀 Publish Now"), b -> submit())
			.dimensions(winX + WINDOW_WIDTH - 122, winY + WINDOW_HEIGHT - 28, 110, 18)
			.build();
		this.addDrawableChild(this.submitBtn);

		this.addDrawableChild(ButtonWidget.builder(Text.literal("§7Cancel"), b -> closeScreen())
			.dimensions(winX + 12, winY + WINDOW_HEIGHT - 28, 70, 18)
			.build());

		String sessionIssue = MarketplaceAuthManager.getInstance().getOnlineSessionIssue();
		boolean downloadedFromSbm = !this.editMode && this.blueprint != null
			&& BlueprintJsonCodec.isMarketplaceImportId(this.blueprint.getId());
		if (downloadedFromSbm) {
			this.statusText = "§c🚫 Downloaded Marketplace blueprints cannot be re-published as your own.";
			this.submitBtn.active = false;
		} else if (MarketplaceConfig.isPlaceholderUrl()) {
			this.statusText = "§eOffline mode: set Live Vercel URL in MarketplaceConfig (or -Dsbm.apiUrl) to publish.";
		} else if (sessionIssue != null) {
			this.statusText = "§c⚠ " + sessionIssue;
		} else if (MarketplaceAuthManager.getInstance().isAccountBanned() && this.statusText.isEmpty()) {
			this.statusText = MarketplaceAuthManager.SUSPENDED_WRITE_NOTICE;
		} else if (!this.editMode && this.validationResult != null && !this.validationResult.valid() && this.statusText.isEmpty()) {
			this.statusText = "§e⚠ " + this.validationResult.errorMessage();
		}
	}

	private void addExtraTag(String slug) {
		if (slug == null || slug.isBlank()) return;
		if (slug.equals(this.primaryCategoryDropdown.getSelectedSlug())) {
			this.statusText = "§eExtra tag cannot duplicate primary category.";
			return;
		}
		if (this.extraTags.contains(slug)) return;
		if (this.extraTags.size() >= MarketplaceConfig.MAX_SECONDARY_TAGS) {
			this.statusText = "§eMax 4 extra curated tags allowed.";
			return;
		}
		this.extraTags.add(slug);
		int winX = (this.width - WINDOW_WIDTH) / 2;
		int winY = (this.height - WINDOW_HEIGHT) / 2;
		rebuildTagPills(winX, winY);
	}

	private void rebuildTagPills(int winX, int winY) {
		for (ButtonWidget pill : this.tagPillButtons) {
			this.remove(pill);
		}
		this.tagPillButtons.clear();
		int px = winX + 12;
		int py = winY + 127;
		int maxRight = winX + WINDOW_WIDTH - 12;
		int maxPillW = (WINDOW_WIDTH - 24 - (MarketplaceConfig.MAX_SECONDARY_TAGS - 1) * 4) / MarketplaceConfig.MAX_SECONDARY_TAGS;
		for (String slug : List.copyOf(this.extraTags)) {
			String label = "§c✕ §f" + MarketplaceCategoryRegistry.getInstance().getDisplayName(slug);
			if (this.textRenderer.getWidth(label) > maxPillW - 10) {
				label = this.textRenderer.trimToWidth(label, Math.max(12, maxPillW - 16)) + "…";
			}
			int w = Math.min(maxPillW, this.textRenderer.getWidth(label) + 10);
			if (px + w > maxRight) break;
			ButtonWidget pill = ButtonWidget.builder(Text.literal(label), b -> {
				this.extraTags.remove(slug);
				rebuildTagPills(winX, winY);
			}).dimensions(px, py, w, 15).build();
			this.tagPillButtons.add(pill);
			this.addDrawableChild(pill);
			px += w + 4;
		}
	}

	private void syncBundlesFromCacheOrFetch() {
		UUID own = MarketplaceAuthManager.getInstance().getCurrentSessionUuidOrNull();
		if (own == null) {
			return;
		}
		String uuidStr = own.toString();
		MarketplaceModels.CreatorProfile cached = MarketplaceSessionCache.getInstance().getCreatorProfile(uuidStr);
		if (cached != null) {
			applyBundlesToDropdown(cached);
			return;
		}
		if (MarketplaceConfig.isPlaceholderUrl() || MarketplaceAuthManager.getInstance().getOnlineSessionIssue() != null) {
			return;
		}
		MarketplaceApiClient.getInstance().fetchCreatorProfile(uuidStr).whenComplete((loaded, err) -> {
			if (err == null && loaded != null && this.client != null) {
				this.client.execute(() -> {
					if (this.client.currentScreen == this && this.folderDropdown != null) {
						applyBundlesToDropdown(loaded);
					}
				});
			}
		});
	}

	private void applyBundlesToDropdown(MarketplaceModels.CreatorProfile profile) {
		if (this.folderDropdown == null || profile == null) {
			return;
		}
		this.folderDropdown.setBundles(profile.bundles(), profile.builds().size(), 0);
		if (!this.selectedBundleId.isBlank()) {
			boolean exists = false;
			for (MarketplaceModels.CreatorBundle b : profile.bundles()) {
				if (this.selectedBundleId.equals(b.id())) {
					exists = true;
					break;
				}
			}
			if (!exists) {
				this.selectedBundleId = "";
				this.folderDropdown.setSelectedId("");
			}
		}
	}

	private void openFolderManager() {
		if (this.client == null) return;
		UUID own = MarketplaceAuthManager.getInstance().getCurrentSessionUuidOrNull();
		if (own == null) return;
		MarketplaceModels.CreatorProfile cached = MarketplaceSessionCache.getInstance().getCreatorProfile(own.toString());
		this.client.setScreen(new CreatorFoldersModalScreen(
			this, cached, null, this::syncBundlesFromCacheOrFetch
		));
	}

	private void submit() {
		if (this.submitting) return;
		if (!this.editMode && this.blueprint != null && BlueprintJsonCodec.isMarketplaceImportId(this.blueprint.getId())) {
			this.statusText = "§c🚫 Downloaded Marketplace blueprints cannot be re-published as your own.";
			return;
		}
		if (MarketplaceConfig.isPlaceholderUrl()) {
			this.statusText = "§eOffline mode: set Live Vercel URL in MarketplaceConfig (or -Dsbm.apiUrl) to publish.";
			return;
		}
		String sessionIssue = MarketplaceAuthManager.getInstance().getOnlineSessionIssue();
		if (sessionIssue != null) {
			this.statusText = "§c" + sessionIssue;
			return;
		}
		String title = this.titleField != null ? this.titleField.getText().trim() : "";
		String desc = this.descField != null ? this.descField.getText().trim() : "";
		String cat = this.primaryCategoryDropdown.getSelectedSlug();

		if (title.isBlank()) {
			this.statusText = "§cTitle cannot be empty.";
			return;
		}
		if (cat == null || cat.isBlank()) {
			this.statusText = "§cPlease pick a curated primary category.";
			return;
		}
		if (!this.editMode) {
			this.validationResult = BlueprintJsonCodec.validateForPublish(this.blueprint);
			if (!this.validationResult.valid()) {
				this.statusText = "§c" + this.validationResult.errorMessage();
				return;
			}
			if (!this.safeConfirmed) {
				this.statusText = "§ePlease confirm the safe content checkbox.";
				return;
			}
		}

		this.submitting = true;
		this.submitBtn.active = false;
		this.statusText = "§7Verifying Mojang session & uploading...";
		MarketplaceAuthManager.getInstance().refreshBanStatusOnWriteRetry();

		String bundleParam = (this.selectedBundleId != null && !this.selectedBundleId.isBlank())
			? this.selectedBundleId.trim()
			: null;
		var future = this.editMode
			? MarketplaceApiClient.getInstance().updateBlueprintMetadata(this.existingSummary.id(), title, desc, cat, List.copyOf(this.extraTags), bundleParam, true)
			: MarketplaceApiClient.getInstance().publishBlueprint(this.blueprint, title, desc, cat, List.copyOf(this.extraTags), bundleParam);

		future.whenComplete((result, err) -> {
			if (this.client == null) return;
			this.client.execute(() -> {
				this.submitting = false;
				this.submitBtn.active = true;
				if (err != null) {
					this.statusText = "§c" + MarketplaceApiClient.formatFetchErrorMessage(err);
				} else {
					if (this.onSuccessCallback != null) {
						this.onSuccessCallback.accept(result);
					}
					if (this.client.player != null) {
						this.client.player.sendMessage(Text.literal(this.editMode ? "§a✔ Updated blueprint metadata in real time!" : "§a🚀 Published §b" + result.title() + " §ato SBM!"), true);
					}
					closeScreen();
				}
			});
		});
	}

	private void closeScreen() {
		if (this.client != null) {
			this.client.setScreen(this.parentScreen);
		}
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (this.primaryCategoryDropdown != null && this.primaryCategoryDropdown.isExpanded()) {
			if (this.addTagDropdown != null && this.addTagDropdown.isButtonHovered(mouseX, mouseY)) {
				this.primaryCategoryDropdown.close();
				this.addTagDropdown.mouseClicked(mouseX, mouseY, button);
				return true;
			}
			if (this.folderDropdown != null && this.folderDropdown.isButtonHovered(mouseX, mouseY)) {
				this.primaryCategoryDropdown.close();
				this.folderDropdown.mouseClicked(mouseX, mouseY, button);
				return true;
			}
			if (this.primaryCategoryDropdown.mouseClicked(mouseX, mouseY, button)) {
				return true;
			}
		}
		if (this.addTagDropdown != null && this.addTagDropdown.isExpanded()) {
			if (this.primaryCategoryDropdown != null && this.primaryCategoryDropdown.isButtonHovered(mouseX, mouseY)) {
				this.addTagDropdown.close();
				this.primaryCategoryDropdown.mouseClicked(mouseX, mouseY, button);
				return true;
			}
			if (this.folderDropdown != null && this.folderDropdown.isButtonHovered(mouseX, mouseY)) {
				this.addTagDropdown.close();
				this.folderDropdown.mouseClicked(mouseX, mouseY, button);
				return true;
			}
			if (this.addTagDropdown.mouseClicked(mouseX, mouseY, button)) {
				return true;
			}
		}
		if (this.folderDropdown != null && this.folderDropdown.isExpanded()) {
			if (this.primaryCategoryDropdown != null && this.primaryCategoryDropdown.isButtonHovered(mouseX, mouseY)) {
				this.folderDropdown.close();
				this.primaryCategoryDropdown.mouseClicked(mouseX, mouseY, button);
				return true;
			}
			if (this.addTagDropdown != null && this.addTagDropdown.isButtonHovered(mouseX, mouseY)) {
				this.folderDropdown.close();
				this.addTagDropdown.mouseClicked(mouseX, mouseY, button);
				return true;
			}
			if (this.folderDropdown.mouseClicked(mouseX, mouseY, button)) {
				return true;
			}
		}
		if (this.primaryCategoryDropdown != null && this.primaryCategoryDropdown.mouseClicked(mouseX, mouseY, button)) {
			if (this.addTagDropdown != null) this.addTagDropdown.close();
			if (this.folderDropdown != null) this.folderDropdown.close();
			return true;
		}
		if (this.addTagDropdown != null && this.addTagDropdown.mouseClicked(mouseX, mouseY, button)) {
			if (this.primaryCategoryDropdown != null) this.primaryCategoryDropdown.close();
			if (this.folderDropdown != null) this.folderDropdown.close();
			return true;
		}
		if (this.folderDropdown != null && this.folderDropdown.mouseClicked(mouseX, mouseY, button)) {
			if (this.primaryCategoryDropdown != null) this.primaryCategoryDropdown.close();
			if (this.addTagDropdown != null) this.addTagDropdown.close();
			return true;
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		if (this.primaryCategoryDropdown != null && this.primaryCategoryDropdown.mouseScrolled(mouseX, mouseY, verticalAmount)) return true;
		if (this.addTagDropdown != null && this.addTagDropdown.mouseScrolled(mouseX, mouseY, verticalAmount)) return true;
		if (this.folderDropdown != null && this.folderDropdown.mouseScrolled(mouseX, mouseY, verticalAmount)) return true;
		return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (this.primaryCategoryDropdown != null && this.primaryCategoryDropdown.keyPressed(keyCode, scanCode, modifiers)) return true;
		if (this.addTagDropdown != null && this.addTagDropdown.keyPressed(keyCode, scanCode, modifiers)) return true;
		if (this.folderDropdown != null && this.folderDropdown.keyPressed(keyCode, scanCode, modifiers)) return true;
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			closeScreen();
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public boolean charTyped(char chr, int modifiers) {
		if (this.primaryCategoryDropdown != null && this.primaryCategoryDropdown.charTyped(chr, modifiers)) return true;
		if (this.addTagDropdown != null && this.addTagDropdown.charTyped(chr, modifiers)) return true;
		if (this.folderDropdown != null && this.folderDropdown.charTyped(chr, modifiers)) return true;
		return super.charTyped(chr, modifiers);
	}

	@Override
	protected void applyBlur(float delta) {}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		int winX = (this.width - WINDOW_WIDTH) / 2;
		int winY = (this.height - WINDOW_HEIGHT) / 2;

		context.fill(winX, winY, winX + WINDOW_WIDTH, winY + WINDOW_HEIGHT, 0xF5111822);
		context.drawBorder(winX, winY, WINDOW_WIDTH, WINDOW_HEIGHT, 0xFF00E5FF);
		context.fill(winX + 1, winY + 1, winX + WINDOW_WIDTH - 1, winY + 24, 0xDD1B2A3A);

		context.drawCenteredTextWithShadow(
			this.textRenderer,
			Text.literal(this.editMode ? "§b✏ EDIT PUBLISHED BLUEPRINT" : "§a🚀 PUBLISH BLUEPRINT TO SBM"),
			this.width / 2, winY + 8, 0xFFFFFF
		);

		String stats;
		if (this.editMode && this.existingSummary != null) {
			stats = "§7Creator: §f" + MarketplaceAuthManager.getInstance().getCurrentUsername()
				+ " §8| §b📥 " + this.existingSummary.downloads() + " Installs preserved";
		} else if (this.blueprint != null) {
			var box = this.blueprint.getBoundingBox();
			stats = "§7Creator: §f" + MarketplaceAuthManager.getInstance().getCurrentUsername()
				+ " §8| §e" + box.getBlockCountX() + "×" + box.getBlockCountY() + "×" + box.getBlockCountZ()
				+ " §8| §b" + this.blueprint.getBlockCount() + "b";
		} else {
			stats = "";
		}
		if (this.textRenderer.getWidth(stats) > WINDOW_WIDTH - 24) {
			stats = this.textRenderer.trimToWidth(stats, WINDOW_WIDTH - 30) + "…";
		}
		context.drawTextWithShadow(this.textRenderer, Text.literal(stats), winX + 12, winY + 30, 0xCCCCCC);

		// Automatic Vanilla vs Modded Compatibility Detection Banner (non-editable)
		String fullCompatMsg = null;
		boolean truncatedCompat = false;
		int compatX = winX + 12;
		int compatY = winY + 42;
		int compatW = WINDOW_WIDTH - 24;
		int compatH = 15;
		if (!this.editMode && this.validationResult != null) {
			boolean isModded = this.validationResult.hasModdedBlocks();
			context.fill(compatX, compatY, compatX + compatW, compatY + compatH, isModded ? 0x332D1B3E : 0x33163022);
			context.drawBorder(compatX, compatY, compatW, compatH, isModded ? 0xFF9B59B6 : 0xFF2ECC71);
			if (isModded) {
				StringBuilder modNames = new StringBuilder();
				for (int i = 0; i < this.validationResult.requiredMods().size(); i++) {
					if (i > 0) modNames.append(", ");
					modNames.append(this.validationResult.requiredMods().get(i).displayName());
				}
				fullCompatMsg = "§d⚙ Auto-Modded: §f" + modNames + " §8(" + this.validationResult.moddedBlockCount() + "b)"
					+ (this.validationResult.hasModdedBlockEntities() ? " §7[No NBT]" : "");
			} else {
				fullCompatMsg = "§a✔ Vanilla Blueprint — Works for all players";
			}
			String displayCompat = fullCompatMsg;
			if (this.textRenderer.getWidth(displayCompat) > compatW - 10) {
				displayCompat = this.textRenderer.trimToWidth(displayCompat, Math.max(16, compatW - 16)) + "…";
				truncatedCompat = true;
			}
			context.enableScissor(compatX + 1, compatY + 1, compatX + compatW - 1, compatY + compatH - 1);
			context.drawTextWithShadow(this.textRenderer, Text.literal(displayCompat), compatX + 5, compatY + 4, 0xFFFFFF);
			context.disableScissor();
		} else if (this.editMode && this.existingSummary != null) {
			boolean isModded = this.existingSummary.modded();
			context.fill(compatX, compatY, compatX + compatW, compatY + compatH, isModded ? 0x332D1B3E : 0x33163022);
			context.drawBorder(compatX, compatY, compatW, compatH, isModded ? 0xFF9B59B6 : 0xFF2ECC71);
			fullCompatMsg = isModded ? "§d⚙ Modded Blueprint" : "§a✔ Vanilla Blueprint";
			context.drawTextWithShadow(this.textRenderer, Text.literal(fullCompatMsg), compatX + 5, compatY + 4, 0xFFFFFF);
		}

		context.drawTextWithShadow(this.textRenderer, Text.literal("§7Title:"), winX + 12, winY + 66, 0xCCCCCC);
		context.drawTextWithShadow(this.textRenderer, Text.literal("§7Category:"), winX + 12, winY + 88, 0xCCCCCC);
		context.drawTextWithShadow(this.textRenderer, Text.literal("§7Extra Tags:"), winX + 12, winY + 110, 0xCCCCCC);
		context.drawTextWithShadow(this.textRenderer, Text.literal("§7Folder:"), winX + 12, winY + 149, 0xCCCCCC);
		context.drawTextWithShadow(this.textRenderer, Text.literal("§7Description:"), winX + 12, winY + 167, 0xCCCCCC);

		if (this.primaryCategoryDropdown != null) this.primaryCategoryDropdown.renderButton(context, this.textRenderer, mouseX, mouseY);
		if (this.addTagDropdown != null) this.addTagDropdown.renderButton(context, this.textRenderer, mouseX, mouseY);
		if (this.folderDropdown != null) this.folderDropdown.renderButton(context, this.textRenderer, mouseX, mouseY);

		if (!this.statusText.isEmpty()) {
			int statusX = winX + 12;
			int statusY = winY + 247;
			int statusW = WINDOW_WIDTH - 24;
			List<OrderedText> statusLines = this.textRenderer.wrapLines(Text.literal(this.statusText), statusW);
			context.enableScissor(statusX, winY + 246, winX + WINDOW_WIDTH - 12, winY + 278);
			for (int i = 0; i < Math.min(2, statusLines.size()); i++) {
				context.drawTextWithShadow(this.textRenderer, statusLines.get(i), statusX, statusY + i * (this.textRenderer.fontHeight + 2), 0xFFFFFF);
			}
			context.disableScissor();
		}
		super.render(context, mouseX, mouseY, delta);

		boolean anyDropdownOpen = (this.primaryCategoryDropdown != null && this.primaryCategoryDropdown.isExpanded())
			|| (this.addTagDropdown != null && this.addTagDropdown.isExpanded())
			|| (this.folderDropdown != null && this.folderDropdown.isExpanded());
		if (!anyDropdownOpen && fullCompatMsg != null
			&& (truncatedCompat || (!this.editMode && this.validationResult != null && this.validationResult.hasModdedBlockEntities()))
			&& mouseX >= compatX && mouseX < compatX + compatW
			&& mouseY >= compatY && mouseY < compatY + compatH) {
			List<Text> tip = new ArrayList<>();
			tip.add(Text.literal(fullCompatMsg));
			if (!this.editMode && this.validationResult != null && this.validationResult.hasModdedBlockEntities()) {
				tip.add(Text.literal("§7Note: BlockEntity NBT / inventories / framed textures are not saved."));
			}
			context.drawTooltip(this.textRenderer, tip, mouseX, mouseY);
		}

		if (this.primaryCategoryDropdown != null) this.primaryCategoryDropdown.renderOverlay(context, this.textRenderer, mouseX, mouseY, delta);
		if (this.addTagDropdown != null) this.addTagDropdown.renderOverlay(context, this.textRenderer, mouseX, mouseY, delta);
		if (this.folderDropdown != null) this.folderDropdown.renderOverlay(context, this.textRenderer, mouseX, mouseY, delta);
	}
}
