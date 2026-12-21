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
import net.minecraft.client.gui.tooltip.Tooltip;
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
	private static final int PIN_SLOT_Y_OFFSET = 186;
	private static final int PIN_SLOT_W = 124;
	private static final int PIN_SLOT_GAP = 6;
	private static final int PIN_SLOT_H = 34;

	private final CreatorProfileScreen parentScreen;
	private final MarketplaceModels.CreatorProfile initialProfile;

	private TextFieldWidget bioField;
	private final Map<MarketplaceSocialPlatform, TextFieldWidget> handleFields = new EnumMap<>(MarketplaceSocialPlatform.class);
	private String draftBio;
	private final Map<MarketplaceSocialPlatform, String> draftHandles = new EnumMap<>(MarketplaceSocialPlatform.class);
	private final List<String> selectedPins = new ArrayList<>();
	private final List<ButtonWidget> pinSlotButtons = new ArrayList<>();
	private ButtonWidget choosePinsBtn;
	private ButtonWidget saveBtn;
	private String statusText = "";
	private boolean saving = false;

	public CreatorProfileEditScreen(CreatorProfileScreen parentScreen, MarketplaceModels.CreatorProfile profile) {
		super(Text.literal("Edit Creator Profile"));
		this.parentScreen = parentScreen;
		this.initialProfile = profile;
		this.draftBio = profile != null && profile.bio() != null ? profile.bio() : "";
		if (profile != null && profile.socialHandles() != null) {
			this.draftHandles.putAll(profile.socialHandles());
		}
		if (profile != null && profile.pinnedBlueprintIds() != null) {
			this.selectedPins.addAll(
				CreatorPinBuildsModalScreen.normalizePinnedIds(profile.pinnedBlueprintIds(), getPinnableBuilds())
			);
		}
	}

	private List<MarketplaceModels.BlueprintSummary> getPinnableBuilds() {
		if (this.initialProfile == null || this.initialProfile.builds() == null) {
			return List.of();
		}
		return CreatorPinBuildsModalScreen.extractPinnableBuilds(this.initialProfile.builds());
	}

	private MarketplaceModels.BlueprintSummary findPinnableBuild(List<MarketplaceModels.BlueprintSummary> activeBuilds, String id) {
		if (id == null || id.isBlank()) return null;
		for (MarketplaceModels.BlueprintSummary b : activeBuilds) {
			if (id.equals(b.id())) {
				return b;
			}
		}
		return null;
	}

	private void captureDraftInputs() {
		if (this.bioField != null) {
			this.draftBio = this.bioField.getText();
		}
		for (Map.Entry<MarketplaceSocialPlatform, TextFieldWidget> e : this.handleFields.entrySet()) {
			String text = e.getValue().getText();
			if (text == null || text.isBlank()) {
				this.draftHandles.remove(e.getKey());
			} else {
				this.draftHandles.put(e.getKey(), text);
			}
		}
	}

	@Override
	protected void init() {
		super.init();
		if (this.bioField != null || !this.handleFields.isEmpty()) {
			captureDraftInputs();
		}
		this.handleFields.clear();
		this.pinSlotButtons.clear();
		int winX = (this.width - WINDOW_WIDTH) / 2;
		int winY = (this.height - WINDOW_HEIGHT) / 2;

		this.bioField = new TextFieldWidget(this.textRenderer, winX + 12, winY + 46, WINDOW_WIDTH - 24, 18, Text.literal("Bio"));
		this.bioField.setMaxLength(MarketplaceConfig.MAX_BIO_LEN);
		this.bioField.setPlaceholder(Text.literal("§8Describe your building style (max 240 chars)..."));
		this.bioField.setText(this.draftBio != null ? this.draftBio : "");
		this.bioField.setChangedListener(s -> this.draftBio = s != null ? s : "");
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
			String existing = this.draftHandles.get(p);
			if (existing != null) {
				hf.setText(existing);
			}
			hf.setChangedListener(s -> {
				if (s == null || s.isBlank()) {
					this.draftHandles.remove(p);
				} else {
					this.draftHandles.put(p, s);
				}
			});
			this.handleFields.put(p, hf);
			this.addDrawableChild(hf);
		}

		// Pin Top 3 header picker button + 3-slot strip
		List<MarketplaceModels.BlueprintSummary> ownBuilds = getPinnableBuilds();
		this.choosePinsBtn = ButtonWidget.builder(Text.literal("§b📌 Choose Builds…"), b -> openPinPicker())
			.dimensions(winX + WINDOW_WIDTH - 128, winY + 167, 116, 15)
			.tooltip(Tooltip.of(Text.literal(
				ownBuilds.isEmpty()
					? "No published builds available to pin yet"
					: "Search, filter by folder, sort, and reorder your Top 3 builds"
			)))
			.build();
		this.choosePinsBtn.active = !this.saving && !ownBuilds.isEmpty();
		this.addDrawableChild(this.choosePinsBtn);

		rebuildPinSlotButtons(winX, winY);

		this.saveBtn = ButtonWidget.builder(Text.literal("§a✔ Save Profile"), b -> saveChanges())
			.dimensions(winX + WINDOW_WIDTH - 116, winY + WINDOW_HEIGHT - 26, 104, 18)
			.build();
		this.saveBtn.active = !this.saving;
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

	private void rebuildPinSlotButtons(int winX, int winY) {
		for (ButtonWidget oldBtn : this.pinSlotButtons) {
			this.remove(oldBtn);
		}
		this.pinSlotButtons.clear();

		List<MarketplaceModels.BlueprintSummary> ownBuilds = getPinnableBuilds();
		if (ownBuilds.isEmpty()) {
			return;
		}
		int sy = winY + PIN_SLOT_Y_OFFSET;
		for (int i = 0; i < this.selectedPins.size(); i++) {
			final int slotIdx = i;
			final String pinId = this.selectedPins.get(i);
			int sx = winX + 12 + i * (PIN_SLOT_W + PIN_SLOT_GAP);

			ButtonWidget unpinBtn = ButtonWidget.builder(Text.literal("§c✕"), b -> {
				if (this.saving) return;
				this.selectedPins.remove(pinId);
				this.statusText = "";
				rebuildPinSlotButtons(winX, winY);
			}).dimensions(sx + PIN_SLOT_W - 17, sy + 3, 14, 13)
				.tooltip(Tooltip.of(Text.literal("Unpin from slot #" + (slotIdx + 1))))
				.build();
			unpinBtn.active = !this.saving;
			this.pinSlotButtons.add(unpinBtn);
			this.addDrawableChild(unpinBtn);

			if (this.selectedPins.size() > 1) {
				ButtonWidget leftBtn = ButtonWidget.builder(Text.literal("§7◀"), b -> {
					if (this.saving) return;
					if (CreatorPinBuildsModalScreen.movePin(this.selectedPins, slotIdx, -1)) {
						this.statusText = "";
						rebuildPinSlotButtons(winX, winY);
					}
				}).dimensions(sx + PIN_SLOT_W - 32, sy + 18, 14, 13)
					.tooltip(Tooltip.of(Text.literal("Move pin left")))
					.build();
				leftBtn.active = !this.saving && slotIdx > 0;
				this.pinSlotButtons.add(leftBtn);
				this.addDrawableChild(leftBtn);

				ButtonWidget rightBtn = ButtonWidget.builder(Text.literal("§7▶"), b -> {
					if (this.saving) return;
					if (CreatorPinBuildsModalScreen.movePin(this.selectedPins, slotIdx, 1)) {
						this.statusText = "";
						rebuildPinSlotButtons(winX, winY);
					}
				}).dimensions(sx + PIN_SLOT_W - 17, sy + 18, 14, 13)
					.tooltip(Tooltip.of(Text.literal("Move pin right")))
					.build();
				rightBtn.active = !this.saving && slotIdx + 1 < this.selectedPins.size();
				this.pinSlotButtons.add(rightBtn);
				this.addDrawableChild(rightBtn);
			}
		}
	}

	private void openPinPicker() {
		if (this.client == null || this.saving) return;
		List<MarketplaceModels.BlueprintSummary> ownBuilds = getPinnableBuilds();
		if (ownBuilds.isEmpty()) return;
		captureDraftInputs();
		List<MarketplaceModels.CreatorBundle> bundles = this.initialProfile != null ? this.initialProfile.bundles() : List.of();
		this.client.setScreen(new CreatorPinBuildsModalScreen(
			this,
			ownBuilds,
			bundles,
			List.copyOf(this.selectedPins),
			updatedPins -> {
				this.selectedPins.clear();
				this.selectedPins.addAll(CreatorPinBuildsModalScreen.normalizePinnedIds(updatedPins, ownBuilds));
				this.statusText = "";
			}
		));
	}

	private void setPinControlsActive(boolean active) {
		if (this.choosePinsBtn != null) {
			this.choosePinsBtn.active = active && !getPinnableBuilds().isEmpty();
		}
		int winX = (this.width - WINDOW_WIDTH) / 2;
		int winY = (this.height - WINDOW_HEIGHT) / 2;
		rebuildPinSlotButtons(winX, winY);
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
		setPinControlsActive(false);
		this.statusText = "§7Saving via Mojang session...";
		MarketplaceAuthManager.getInstance().refreshBanStatusOnWriteRetry();
		String bio = this.bioField != null ? this.bioField.getText().trim() : "";

		MarketplaceApiClient.getInstance().updateOwnProfile(bio, handles, List.copyOf(this.selectedPins)).whenComplete((updated, err) -> {
			if (this.client == null) return;
			this.client.execute(() -> {
				this.saving = false;
				this.saveBtn.active = true;
				setPinControlsActive(true);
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
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (button == GLFW.GLFW_MOUSE_BUTTON_1 && !this.saving) {
			List<MarketplaceModels.BlueprintSummary> ownBuilds = getPinnableBuilds();
			if (!ownBuilds.isEmpty()) {
				int winX = (this.width - WINDOW_WIDTH) / 2;
				int winY = (this.height - WINDOW_HEIGHT) / 2;
				int sy = winY + PIN_SLOT_Y_OFFSET;
				for (int i = this.selectedPins.size(); i < MarketplaceConfig.MAX_PINNED_BUILDS; i++) {
					int sx = winX + 12 + i * (PIN_SLOT_W + PIN_SLOT_GAP);
					if (mouseX >= sx && mouseX < sx + PIN_SLOT_W && mouseY >= sy && mouseY < sy + PIN_SLOT_H) {
						openPinPicker();
						return true;
					}
				}
			}
		}
		return super.mouseClicked(mouseX, mouseY, button);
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
			int pinEmptyY = winY + PIN_SLOT_Y_OFFSET;
			int pinEmptyW = WINDOW_WIDTH - 24;
			int pinEmptyH = PIN_SLOT_H;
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
		} else {
			int sy = winY + PIN_SLOT_Y_OFFSET;
			for (int i = 0; i < MarketplaceConfig.MAX_PINNED_BUILDS; i++) {
				int sx = winX + 12 + i * (PIN_SLOT_W + PIN_SLOT_GAP);
				if (i < this.selectedPins.size()) {
					MarketplaceModels.BlueprintSummary pb = findPinnableBuild(ownBuilds, this.selectedPins.get(i));
					context.fill(sx, sy, sx + PIN_SLOT_W, sy + PIN_SLOT_H, 0x661B2D44);
					context.drawBorder(sx, sy, PIN_SLOT_W, PIN_SLOT_H, 0xFF00A3CC);

					String title = pb != null ? pb.title() : "Unknown";
					String line1 = "§e#" + (i + 1) + " §f" + title;
					int maxTitleW = PIN_SLOT_W - 24;
					if (this.textRenderer.getWidth(line1) > maxTitleW) {
						line1 = this.textRenderer.trimToWidth(line1, Math.max(12, maxTitleW - 6)) + "…";
					}
					context.drawTextWithShadow(this.textRenderer, Text.literal(line1), sx + 4, sy + 5, 0xFFFFFF);

					if (pb != null) {
						String stat = "§b📥 " + MarketplaceModels.formatCompactCount(pb.downloads());
						int maxStatW = this.selectedPins.size() > 1 ? PIN_SLOT_W - 40 : PIN_SLOT_W - 10;
						if (this.textRenderer.getWidth(stat) > maxStatW) {
							stat = this.textRenderer.trimToWidth(stat, Math.max(12, maxStatW - 6)) + "…";
						}
						context.drawTextWithShadow(this.textRenderer, Text.literal(stat), sx + 4, sy + 20, 0xCCCCCC);
					}
				} else {
					boolean hovered = !this.saving && mouseX >= sx && mouseX < sx + PIN_SLOT_W && mouseY >= sy && mouseY < sy + PIN_SLOT_H;
					context.fill(sx, sy, sx + PIN_SLOT_W, sy + PIN_SLOT_H, hovered ? 0x551A2B3D : 0x440D141F);
					context.drawBorder(sx, sy, PIN_SLOT_W, PIN_SLOT_H, hovered ? 0xFF00A3CC : 0xFF1E2D3E);
					context.drawCenteredTextWithShadow(
						this.textRenderer,
						Text.literal((hovered ? "§b+ Pick #" : "§8#") + (i + 1) + (hovered ? "" : " Empty")),
						sx + PIN_SLOT_W / 2, sy + 13, hovered ? 0x70D0FF : 0x777777
					);
				}
			}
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

		if (!ownBuilds.isEmpty()) {
			int sy = winY + PIN_SLOT_Y_OFFSET;
			for (int i = 0; i < this.selectedPins.size(); i++) {
				int sx = winX + 12 + i * (PIN_SLOT_W + PIN_SLOT_GAP);
				if (mouseX >= sx && mouseX < sx + PIN_SLOT_W && mouseY >= sy && mouseY < sy + PIN_SLOT_H) {
					boolean overUnpin = mouseX >= sx + PIN_SLOT_W - 17 && mouseX < sx + PIN_SLOT_W - 3 && mouseY >= sy + 3 && mouseY < sy + 16;
					boolean overReorder = this.selectedPins.size() > 1 && mouseX >= sx + PIN_SLOT_W - 32 && mouseX < sx + PIN_SLOT_W - 3 && mouseY >= sy + 18 && mouseY < sy + 31;
					if (!overUnpin && !overReorder) {
						MarketplaceModels.BlueprintSummary pb = findPinnableBuild(ownBuilds, this.selectedPins.get(i));
						context.drawTooltip(this.textRenderer, CreatorPinBuildsModalScreen.buildPinSlotTooltip(i + 1, pb), mouseX, mouseY);
					}
					break;
				}
			}
		}
	}
}
