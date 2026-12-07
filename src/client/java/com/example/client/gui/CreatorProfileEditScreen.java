package com.example.client.gui;

import com.example.client.marketplace.MarketplaceApiClient;
import com.example.client.marketplace.MarketplaceAuthManager;
import com.example.marketplace.MarketplaceConfig;
import com.example.marketplace.MarketplaceModels;
import com.example.marketplace.MarketplaceSocialPlatform;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/**
 * Allows verified creators to edit their Bio, 7 allowlisted social handles, and 📌 Top 3 Pinned Blueprints.
 * Mojang username is strictly read-only and never editable. Changes update CreatorProfileScreen in real time.
 */
public class CreatorProfileEditScreen extends Screen {

	private static final int WINDOW_WIDTH = 408;
	private static final int WINDOW_HEIGHT = 282;

	private final CreatorProfileScreen parentScreen;
	private final MarketplaceModels.CreatorProfile initialProfile;

	private TextFieldWidget bioField;
	private final Map<MarketplaceSocialPlatform, TextFieldWidget> handleFields = new EnumMap<>(MarketplaceSocialPlatform.class);
	private final List<String> selectedPins = new ArrayList<>();
	private ButtonWidget saveBtn;
	private String statusText = "";
	private boolean saving = false;

	public CreatorProfileEditScreen(CreatorProfileScreen parentScreen, MarketplaceModels.CreatorProfile profile) {
		super(Text.literal("Edit Creator Profile"));
		this.parentScreen = parentScreen;
		this.initialProfile = profile;
		if (profile != null && profile.pinnedBlueprintIds() != null) {
			List<MarketplaceModels.BlueprintSummary> activeBuilds = getPinnableBuilds();
			for (String id : profile.pinnedBlueprintIds()) {
				boolean isActive = false;
				for (MarketplaceModels.BlueprintSummary b : activeBuilds) {
					if (b.id().equals(id)) {
						isActive = true;
						break;
					}
				}
				if (isActive && this.selectedPins.size() < MarketplaceConfig.MAX_PINNED_BUILDS) {
					this.selectedPins.add(id);
				}
			}
		}
	}

	private List<MarketplaceModels.BlueprintSummary> getPinnableBuilds() {
		if (this.initialProfile == null || this.initialProfile.builds() == null) {
			return List.of();
		}
		List<MarketplaceModels.BlueprintSummary> out = new ArrayList<>();
		for (MarketplaceModels.BlueprintSummary b : this.initialProfile.builds()) {
			if (!b.archived()) {
				out.add(b);
			}
		}
		return out;
	}

	@Override
	protected void init() {
		super.init();
		this.handleFields.clear();
		int winX = (this.width - WINDOW_WIDTH) / 2;
		int winY = (this.height - WINDOW_HEIGHT) / 2;

		this.bioField = new TextFieldWidget(this.textRenderer, winX + 12, winY + 46, WINDOW_WIDTH - 24, 18, Text.literal("Bio"));
		this.bioField.setMaxLength(MarketplaceConfig.MAX_BIO_LEN);
		this.bioField.setPlaceholder(Text.literal("§8Describe your building style (max 240 chars)..."));
		this.bioField.setText(this.initialProfile != null ? this.initialProfile.bio() : "");
		this.addDrawableChild(this.bioField);

		// 7 allowlisted social handle fields in 2 columns (never raw URLs)
		MarketplaceSocialPlatform[] platforms = MarketplaceSocialPlatform.values();
		for (int i = 0; i < platforms.length; i++) {
			MarketplaceSocialPlatform p = platforms[i];
			int col = i % 2;
			int row = i / 2;
			int fx = winX + 102 + col * 194;
			int fy = winY + 80 + row * 22;
			TextFieldWidget hf = new TextFieldWidget(this.textRenderer, fx, fy, 92, 16, Text.literal(p.getDisplayName()));
			hf.setMaxLength(32);
			hf.setPlaceholder(Text.literal("§8@handle"));
			if (this.initialProfile != null && this.initialProfile.socialHandles().containsKey(p)) {
				hf.setText(this.initialProfile.socialHandles().get(p));
			}
			this.handleFields.put(p, hf);
			this.addDrawableChild(hf);
		}

		// Pin Top 3 selector pills from own active non-archived builds (first 6 builds quick toggle)
		List<MarketplaceModels.BlueprintSummary> ownBuilds = getPinnableBuilds();
		int maxShown = Math.min(6, ownBuilds.size());
		for (int i = 0; i < maxShown; i++) {
			final MarketplaceModels.BlueprintSummary b = ownBuilds.get(i);
			int col = i % 3;
			int row = i / 3;
			int px = winX + 12 + col * 130;
			int py = winY + 184 + row * 20;
			boolean isPinned = this.selectedPins.contains(b.id());
			String shortTitle = b.title();
			if (this.textRenderer.getWidth(shortTitle) > 96) {
				shortTitle = this.textRenderer.trimToWidth(shortTitle, 90) + "…";
			}
			final String trimmedTitle = shortTitle;
			ButtonWidget pb = ButtonWidget.builder(Text.literal((isPinned ? "§e📌 " : "§7+ ") + trimmedTitle), btn -> {
				togglePin(b.id(), btn, trimmedTitle);
			}).dimensions(px, py, 124, 17).build();
			this.addDrawableChild(pb);
		}

		this.saveBtn = ButtonWidget.builder(Text.literal("§a✔ Save Profile"), b -> saveChanges())
			.dimensions(winX + WINDOW_WIDTH - 116, winY + WINDOW_HEIGHT - 26, 104, 18)
			.build();
		this.addDrawableChild(this.saveBtn);

		this.addDrawableChild(ButtonWidget.builder(Text.literal("§7Cancel"), b -> closeScreen())
			.dimensions(winX + 12, winY + WINDOW_HEIGHT - 26, 70, 18)
			.build());

		String sessionIssue = MarketplaceAuthManager.getInstance().getOnlineSessionIssue();
		if (MarketplaceConfig.isPlaceholderUrl()) {
			this.statusText = "§eOffline mode: connect Live Vercel URL to save cloud profiles.";
		} else if (sessionIssue != null) {
			this.statusText = "§c⚠ " + sessionIssue;
		} else if (MarketplaceAuthManager.getInstance().isAccountBanned() && this.statusText.isEmpty()) {
			this.statusText = MarketplaceAuthManager.SUSPENDED_WRITE_NOTICE;
		}
	}

	private void togglePin(String id, ButtonWidget btn, String shortTitle) {
		if (this.selectedPins.contains(id)) {
			this.selectedPins.remove(id);
			btn.setMessage(Text.literal("§7+ " + shortTitle));
			this.statusText = "";
		} else {
			if (this.selectedPins.size() >= MarketplaceConfig.MAX_PINNED_BUILDS) {
				this.statusText = "§eMax 3 builds can be pinned at once.";
				return;
			}
			this.selectedPins.add(id);
			btn.setMessage(Text.literal("§e📌 " + shortTitle));
			this.statusText = "";
		}
	}

	private void saveChanges() {
		if (this.saving) return;
		if (MarketplaceConfig.isPlaceholderUrl()) {
			this.statusText = "§eOffline mode: connect Live Vercel URL to save cloud profiles.";
			return;
		}
		String sessionIssue = MarketplaceAuthManager.getInstance().getOnlineSessionIssue();
		if (sessionIssue != null) {
			this.statusText = "§c" + sessionIssue;
			return;
		}
		Map<MarketplaceSocialPlatform, String> handles = new EnumMap<>(MarketplaceSocialPlatform.class);
		for (Map.Entry<MarketplaceSocialPlatform, TextFieldWidget> e : this.handleFields.entrySet()) {
			String raw = e.getValue().getText();
			if (raw == null || raw.isBlank()) continue;
			if (!e.getKey().isValidHandle(raw)) {
				this.statusText = "§cInvalid " + e.getKey().getDisplayName() + " handle (handles only, no URLs).";
				return;
			}
			handles.put(e.getKey(), MarketplaceSocialPlatform.normalizeHandleInput(raw));
		}

		this.saving = true;
		this.saveBtn.active = false;
		this.statusText = "§7Saving via Mojang session...";
		MarketplaceAuthManager.getInstance().refreshBanStatusOnWriteRetry();
		String bio = this.bioField != null ? this.bioField.getText().trim() : "";

		MarketplaceApiClient.getInstance().updateOwnProfile(bio, handles, List.copyOf(this.selectedPins)).whenComplete((updated, err) -> {
			if (this.client == null) return;
			this.client.execute(() -> {
				this.saving = false;
				this.saveBtn.active = true;
				if (err != null) {
					this.statusText = "§c" + MarketplaceApiClient.formatFetchErrorMessage(err);
				} else {
					this.parentScreen.onProfileUpdatedFromChild(updated);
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
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			closeScreen();
			return true;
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
		context.drawBorder(winX, winY, WINDOW_WIDTH, WINDOW_HEIGHT, 0xFF00E5FF);
		context.fill(winX + 1, winY + 1, winX + WINDOW_WIDTH - 1, winY + 24, 0xDD1B2A3A);

		context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("§b✏ EDIT CREATOR PROFILE"), this.width / 2, winY + 8, 0xFFFFFF);
		String roUser = "§7Mojang IGN: §f" + (this.initialProfile != null ? this.initialProfile.username() : "Player") + " §8(read-only)   Bio:";
		if (this.textRenderer.getWidth(roUser) > WINDOW_WIDTH - 24) {
			roUser = this.textRenderer.trimToWidth(roUser, WINDOW_WIDTH - 30) + "…";
		}
		context.drawTextWithShadow(this.textRenderer, Text.literal(roUser), winX + 12, winY + 32, 0xCCCCCC);
		String handlesTitle = "§7Social Handles §8(usernames only — links built safely):";
		if (this.textRenderer.getWidth(handlesTitle) > WINDOW_WIDTH - 24) {
			handlesTitle = this.textRenderer.trimToWidth(handlesTitle, WINDOW_WIDTH - 30) + "…";
		}
		context.drawTextWithShadow(this.textRenderer, Text.literal(handlesTitle), winX + 12, winY + 68, 0xCCCCCC);

		MarketplaceSocialPlatform[] platforms = MarketplaceSocialPlatform.values();
		for (int i = 0; i < platforms.length; i++) {
			MarketplaceSocialPlatform p = platforms[i];
			int col = i % 2;
			int row = i / 2;
			String pLabel = "§7" + p.getBadge() + " " + p.getDisplayName();
			if (this.textRenderer.getWidth(pLabel) > 86) {
				pLabel = this.textRenderer.trimToWidth(pLabel, 80) + "…";
			}
			context.drawTextWithShadow(this.textRenderer, Text.literal(pLabel), winX + 12 + col * 194, winY + 84 + row * 22, 0xAAAAAA);
		}

		context.drawTextWithShadow(this.textRenderer, Text.literal("§e📌 Pin Top 3 Builds §8(" + this.selectedPins.size() + "/3 selected):"), winX + 12, winY + 172, 0xFFCC00);
		List<MarketplaceModels.BlueprintSummary> ownBuilds = getPinnableBuilds();
		if (ownBuilds.isEmpty()) {
			int pinEmptyX = winX + 12;
			int pinEmptyY = winY + 184;
			int pinEmptyW = WINDOW_WIDTH - 24;
			int pinEmptyH = 38;
			context.fill(pinEmptyX, pinEmptyY, pinEmptyX + pinEmptyW, pinEmptyY + pinEmptyH, 0x440D141F);
			context.drawBorder(pinEmptyX, pinEmptyY, pinEmptyW, pinEmptyH, 0xFF1E2D3E);
			List<OrderedText> emptyLines = this.textRenderer.wrapLines(
				Text.literal("§8[ No published builds available to pin yet ]"),
				Math.max(16, pinEmptyW - 12)
			);
			int lineStep = this.textRenderer.fontHeight + 2;
			int drawCount = Math.min(emptyLines.size(), 2);
			int startY = pinEmptyY + Math.max(4, (pinEmptyH - drawCount * lineStep) / 2);
			context.enableScissor(pinEmptyX + 1, pinEmptyY + 1, pinEmptyX + pinEmptyW - 1, pinEmptyY + pinEmptyH - 1);
			for (int i = 0; i < drawCount; i++) {
				OrderedText line = emptyLines.get(i);
				int lx = pinEmptyX + (pinEmptyW - this.textRenderer.getWidth(line)) / 2;
				context.drawTextWithShadow(this.textRenderer, line, lx, startY + i * lineStep, 0x888888);
			}
			context.disableScissor();
		}

		if (!this.statusText.isEmpty()) {
			int statusX = winX + 12;
			int statusY = winY + 228;
			int statusW = WINDOW_WIDTH - 24;
			List<OrderedText> statusLines = this.textRenderer.wrapLines(Text.literal(this.statusText), statusW);
			context.enableScissor(statusX, winY + 226, winX + WINDOW_WIDTH - 12, winY + 252);
			for (int i = 0; i < Math.min(2, statusLines.size()); i++) {
				context.drawTextWithShadow(this.textRenderer, statusLines.get(i), statusX, statusY + i * (this.textRenderer.fontHeight + 2), 0xFFFFFF);
			}
			context.disableScissor();
		}
		super.render(context, mouseX, mouseY, delta);
	}
}
