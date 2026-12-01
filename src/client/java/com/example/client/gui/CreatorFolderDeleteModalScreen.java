package com.example.client.gui;

import com.example.client.marketplace.MarketplaceApiClient;
import com.example.marketplace.MarketplaceConfig;
import com.example.marketplace.MarketplaceModels;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/**
 * Dual-mode confirmation modal when deleting a creator folder:
 * <ul>
 *   <li>Empty folder (0 blueprints): simple delete confirmation.</li>
 *   <li>Non-empty folder (N blueprints): offers both safe {@code Ungroup All & Delete Folder}
 *       and destructive {@code Delete Folder & N Blueprint(s)} gated by exact phrase typing.</li>
 * </ul>
 */
public class CreatorFolderDeleteModalScreen extends Screen {

	private static final int WINDOW_WIDTH = 388;

	private final Screen parentScreen;
	private final String creatorUuid;
	private final MarketplaceModels.CreatorBundle bundle;
	private final int buildCount;
	private final Consumer<MarketplaceModels.BundleDeleteMode> onDeletedCallback;

	private TextFieldWidget confirmField;
	private ButtonWidget ungroupBtn;
	private ButtonWidget deleteAllBtn;
	private ButtonWidget emptyDeleteBtn;
	private ButtonWidget cancelBtn;
	private boolean submitting = false;
	private String statusText = "";
	private String draftConfirm = "";

	public CreatorFolderDeleteModalScreen(
		Screen parentScreen,
		String creatorUuid,
		MarketplaceModels.CreatorBundle bundle,
		int liveBuildCount,
		Consumer<MarketplaceModels.BundleDeleteMode> onDeletedCallback
	) {
		super(Text.literal("Delete Folder"));
		this.parentScreen = parentScreen;
		this.creatorUuid = creatorUuid != null ? creatorUuid : "";
		this.bundle = bundle;
		this.buildCount = Math.max(0, liveBuildCount);
		this.onDeletedCallback = onDeletedCallback;
	}

	private int getWindowHeight() {
		return this.buildCount == 0 ? 148 : 254;
	}

	@Override
	protected void init() {
		super.init();
		int winH = getWindowHeight();
		int winX = (this.width - WINDOW_WIDTH) / 2;
		int winY = (this.height - winH) / 2;

		if (this.confirmField != null) {
			this.draftConfirm = this.confirmField.getText();
		}

		this.ungroupBtn = null;
		this.deleteAllBtn = null;
		this.emptyDeleteBtn = null;
		this.confirmField = null;

		if (this.buildCount == 0) {
			this.emptyDeleteBtn = ButtonWidget.builder(Text.literal("§c🗑 Delete Empty Folder"),
				b -> submitDelete(MarketplaceModels.BundleDeleteMode.UNGROUP, null))
				.dimensions(winX + WINDOW_WIDTH - 160, winY + winH - 28, 148, 18)
				.build();
			this.addDrawableChild(this.emptyDeleteBtn);
		} else {
			this.ungroupBtn = ButtonWidget.builder(Text.literal("§b📂 Ungroup All & Delete Folder"),
				b -> submitDelete(MarketplaceModels.BundleDeleteMode.UNGROUP, null))
				.dimensions(winX + 20, winY + 80, WINDOW_WIDTH - 40, 18)
				.build();
			this.addDrawableChild(this.ungroupBtn);

			String requiredPhrase = MarketplaceConfig.buildBundleDeleteConfirmPhrase(this.buildCount);
			this.confirmField = new TextFieldWidget(
				this.textRenderer, winX + 20, winY + 167, WINDOW_WIDTH - 40, 17, Text.literal("Confirmation Phrase")
			);
			this.confirmField.setMaxLength(Math.max(96, requiredPhrase.length() + 16));
			this.confirmField.setPlaceholder(Text.literal("§8Type: " + requiredPhrase));
			this.confirmField.setText(this.draftConfirm);
			this.confirmField.setChangedListener(text -> {
				this.draftConfirm = text != null ? text : "";
				updateDeleteAllActiveState();
			});
			this.addDrawableChild(this.confirmField);

			String noun = this.buildCount == 1 ? "Blueprint" : "Blueprints";
			this.deleteAllBtn = ButtonWidget.builder(
				Text.literal("§c🗑 Delete Folder & " + this.buildCount + " " + noun),
				b -> submitDelete(MarketplaceModels.BundleDeleteMode.DELETE_BLUEPRINTS, this.confirmField.getText())
			).dimensions(winX + 20, winY + 189, WINDOW_WIDTH - 40, 18).build();
			this.addDrawableChild(this.deleteAllBtn);
			updateDeleteAllActiveState();
		}

		this.cancelBtn = ButtonWidget.builder(Text.literal("§7Cancel"), b -> closeScreen())
			.dimensions(winX + 12, winY + winH - 28, 68, 18)
			.build();
		this.addDrawableChild(this.cancelBtn);
		updateButtonsActive();
	}

	private void updateDeleteAllActiveState() {
		if (this.deleteAllBtn == null) return;
		boolean matched = !this.submitting
			&& this.confirmField != null
			&& MarketplaceConfig.matchesBundleDeleteConfirm(this.confirmField.getText(), this.buildCount);
		this.deleteAllBtn.active = matched;
	}

	private void updateButtonsActive() {
		boolean enabled = !this.submitting;
		if (this.ungroupBtn != null) this.ungroupBtn.active = enabled;
		if (this.emptyDeleteBtn != null) this.emptyDeleteBtn.active = enabled;
		if (this.cancelBtn != null) this.cancelBtn.active = enabled;
		updateDeleteAllActiveState();
	}

	private void submitDelete(MarketplaceModels.BundleDeleteMode mode, String confirmText) {
		if (this.submitting || this.bundle == null || this.bundle.id().isBlank()) return;
		if (mode == MarketplaceModels.BundleDeleteMode.DELETE_BLUEPRINTS
			&& !MarketplaceConfig.matchesBundleDeleteConfirm(confirmText, this.buildCount)) {
			this.statusText = "§cPlease type the exact confirmation phrase first.";
			return;
		}
		this.submitting = true;
		this.statusText = mode == MarketplaceModels.BundleDeleteMode.DELETE_BLUEPRINTS
			? "§7Deleting folder and blueprints..."
			: "§7Ungrouping blueprints and deleting folder...";
		updateButtonsActive();

		MarketplaceApiClient.getInstance().deleteBundle(this.bundle.id(), this.creatorUuid, mode, confirmText)
			.whenComplete((ignored, err) -> {
				if (this.client == null) return;
				this.client.execute(() -> {
					this.submitting = false;
					updateButtonsActive();
					if (err != null) {
						this.statusText = "§c" + MarketplaceApiClient.formatFetchErrorMessage(err);
					} else {
						if (this.onDeletedCallback != null) {
							this.onDeletedCallback.accept(mode);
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
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == GLFW.GLFW_KEY_ESCAPE && !this.submitting) {
			closeScreen();
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	protected void applyBlur(float delta) {}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		int winH = getWindowHeight();
		int winX = (this.width - WINDOW_WIDTH) / 2;
		int winY = (this.height - winH) / 2;

		context.fill(winX, winY, winX + WINDOW_WIDTH, winY + winH, 0xF5111822);
		context.drawBorder(winX, winY, WINDOW_WIDTH, winH, 0xFFFF5555);
		context.fill(winX + 1, winY + 1, winX + WINDOW_WIDTH - 1, winY + 24, 0xDD28141A);

		context.drawCenteredTextWithShadow(
			this.textRenderer,
			Text.literal("§c🗑 DELETE FOLDER"),
			this.width / 2, winY + 8, 0xFFFFFF
		);

		String bName = this.bundle != null ? this.bundle.name() : "Folder";
		String nounLower = this.buildCount == 1 ? "blueprint" : "blueprints";
		String header = "§6📁 " + bName + " §8• §e" + this.buildCount + " " + nounLower;
		if (this.textRenderer.getWidth(header) > WINDOW_WIDTH - 24) {
			header = this.textRenderer.trimToWidth(header, WINDOW_WIDTH - 30) + "…";
		}
		context.drawTextWithShadow(this.textRenderer, Text.literal(header), winX + 12, winY + 30, 0xFFFFFF);

		if (this.buildCount == 0) {
			context.fill(winX + 12, winY + 46, winX + WINDOW_WIDTH - 12, winY + 94, 0x55121B28);
			context.drawBorder(winX + 12, winY + 46, WINDOW_WIDTH - 24, 48, 0xFF2B425B);
			context.drawTextWithShadow(
				this.textRenderer,
				Text.literal("§7This folder is empty. Deleting it removes only the folder."),
				winX + 20, winY + 65, 0xDDDDDD
			);
		} else {
			// Option 1: Ungroup All & Delete Folder
			context.fill(winX + 12, winY + 45, winX + WINDOW_WIDTH - 12, winY + 104, 0x55112030);
			context.drawBorder(winX + 12, winY + 45, WINDOW_WIDTH - 24, 59, 0xFF2E6F9E);
			context.drawTextWithShadow(this.textRenderer, Text.literal("§bOption 1: Keep Builds Published"), winX + 20, winY + 51, 0xFFFFFF);
			context.drawTextWithShadow(
				this.textRenderer,
				Text.literal("§7Removes only the folder; all " + this.buildCount + " " + nounLower + " stay ungrouped."),
				winX + 20, winY + 64, 0xCCCCCC
			);

			// Option 2: Delete Folder & N Blueprint(s)
			context.fill(winX + 12, winY + 112, winX + WINDOW_WIDTH - 12, winY + 214, 0x55220F14);
			context.drawBorder(winX + 12, winY + 112, WINDOW_WIDTH - 24, 102, 0xFFAA3344);
			context.drawTextWithShadow(
				this.textRenderer,
				Text.literal("§c⚠ Option 2: Permanently Delete Builds Inside"),
				winX + 20, winY + 118, 0xFF7777
			);
			context.drawTextWithShadow(
				this.textRenderer,
				Text.literal("§7Removes this folder AND permanently deletes all " + this.buildCount + " " + nounLower + "."),
				winX + 20, winY + 131, 0xDDDDDD
			);
			String phrase = MarketplaceConfig.buildBundleDeleteConfirmPhrase(this.buildCount);
			String prompt = "§7Type: §f" + phrase;
			if (this.textRenderer.getWidth(prompt) > WINDOW_WIDTH - 40) {
				prompt = this.textRenderer.trimToWidth(prompt, WINDOW_WIDTH - 46) + "…";
			}
			context.drawTextWithShadow(this.textRenderer, Text.literal(prompt), winX + 20, winY + 150, 0xFFFFFF);
		}

		if (!this.statusText.isEmpty()) {
			int statusX = this.buildCount == 0 ? (winX + 12) : (winX + 86);
			int statusY = this.buildCount == 0 ? (winY + 100) : (winY + winH - 25);
			int statusW = this.buildCount == 0 ? (WINDOW_WIDTH - 24) : (WINDOW_WIDTH - 98);
			List<OrderedText> lines = this.textRenderer.wrapLines(Text.literal(this.statusText), statusW);
			context.enableScissor(statusX, statusY - 2, statusX + statusW, statusY + 22);
			for (int i = 0; i < Math.min(2, lines.size()); i++) {
				context.drawTextWithShadow(this.textRenderer, lines.get(i), statusX, statusY + i * 10, 0xFFFFFF);
			}
			context.disableScissor();
		}

		super.render(context, mouseX, mouseY, delta);
	}
}
