package com.example.client.gui;

import com.example.client.marketplace.MarketplaceApiClient;
import com.example.client.marketplace.MarketplaceAuthManager;
import com.example.marketplace.MarketplaceConfig;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/**
 * Clean modal screen allowing verified players to report an inappropriate SBM blueprint or creator profile.
 */
public class MarketplaceReportModalScreen extends Screen {

	private static final int WINDOW_WIDTH = 280;
	private static final int WINDOW_HEIGHT = 186;

	private final Screen parentScreen;
	private final boolean isCreatorReport;
	private final String targetId;
	private final String targetLabel;
	private final String targetAuthorUuid;

	private TextFieldWidget reasonField;
	private ButtonWidget submitBtn;
	private String statusText = "";
	private boolean submitting = false;

	public MarketplaceReportModalScreen(Screen parentScreen, boolean isCreatorReport, String targetId, String targetLabel) {
		this(parentScreen, isCreatorReport, targetId, targetLabel, isCreatorReport ? targetId : "");
	}

	public MarketplaceReportModalScreen(
		Screen parentScreen,
		boolean isCreatorReport,
		String targetId,
		String targetLabel,
		String targetAuthorUuid
	) {
		super(Text.literal(isCreatorReport ? "Report Creator Profile" : "Report Blueprint"));
		this.parentScreen = parentScreen;
		this.isCreatorReport = isCreatorReport;
		this.targetId = targetId != null ? targetId : "";
		this.targetLabel = targetLabel != null ? targetLabel : "Target";
		this.targetAuthorUuid = targetAuthorUuid != null ? targetAuthorUuid : "";
	}

	@Override
	protected void init() {
		super.init();
		int winX = (this.width - WINDOW_WIDTH) / 2;
		int winY = (this.height - WINDOW_HEIGHT) / 2;

		String[] presets = {"Inappropriate Content", "Spam / Broken Build", "Stolen / Impersonation", "Unsafe Links / Bio"};
		for (int i = 0; i < presets.length; i++) {
			final String reason = presets[i];
			int col = i % 2;
			int row = i / 2;
			this.addDrawableChild(ButtonWidget.builder(Text.literal("§7" + reason), b -> {
				if (this.reasonField != null) this.reasonField.setText(reason);
			}).dimensions(winX + 12 + col * 130, winY + 46 + row * 22, 124, 18).build());
		}

		this.reasonField = new TextFieldWidget(this.textRenderer, winX + 12, winY + 98, WINDOW_WIDTH - 24, 20, Text.literal("Reason"));
		this.reasonField.setMaxLength(MarketplaceConfig.MAX_REPORT_REASON_LEN);
		this.reasonField.setPlaceholder(Text.literal("§8Describe the issue (required)..."));
		this.addDrawableChild(this.reasonField);

		this.submitBtn = ButtonWidget.builder(Text.literal("§c⚑ Submit Report"), b -> submitReport())
			.dimensions(winX + WINDOW_WIDTH - 122, winY + WINDOW_HEIGHT - 30, 110, 20)
			.build();
		this.addDrawableChild(this.submitBtn);

		this.addDrawableChild(ButtonWidget.builder(Text.literal("§7Cancel"), b -> closeScreen())
			.dimensions(winX + 12, winY + WINDOW_HEIGHT - 30, 74, 20)
			.build());

		String sessionIssue = MarketplaceAuthManager.getInstance().getOnlineSessionIssue();
		if (isSelfReportTarget()) {
			this.statusText = this.isCreatorReport
				? "§cYou cannot report your own creator profile."
				: "§cYou cannot report your own blueprint.";
			this.submitBtn.active = false;
		} else if (MarketplaceConfig.isPlaceholderUrl()) {
			this.statusText = "§eOffline mode: connect Live Vercel URL to submit reports.";
		} else if (sessionIssue != null) {
			this.statusText = "§c⚠ " + sessionIssue;
		} else if (MarketplaceAuthManager.getInstance().isAccountBanned() && this.statusText.isEmpty()) {
			this.statusText = MarketplaceAuthManager.SUSPENDED_WRITE_NOTICE;
		}
	}

	private boolean isSelfReportTarget() {
		String ownerUuid = this.isCreatorReport ? this.targetId : this.targetAuthorUuid;
		return MarketplaceAuthManager.getInstance().isOwnProfileUuid(ownerUuid);
	}

	private void submitReport() {
		if (this.submitting) return;
		if (isSelfReportTarget()) {
			this.statusText = this.isCreatorReport
				? "§cYou cannot report your own creator profile."
				: "§cYou cannot report your own blueprint.";
			return;
		}
		if (MarketplaceConfig.isPlaceholderUrl()) {
			this.statusText = "§eOffline mode: connect Live Vercel URL to submit reports.";
			return;
		}
		String sessionIssue = MarketplaceAuthManager.getInstance().getOnlineSessionIssue();
		if (sessionIssue != null) {
			this.statusText = "§c" + sessionIssue;
			return;
		}
		String reason = this.reasonField != null ? this.reasonField.getText().trim() : "";
		if (reason.isBlank()) {
			this.statusText = "§cPlease choose or type a reason.";
			return;
		}
		this.submitting = true;
		this.submitBtn.active = false;
		this.statusText = "§7Submitting report via Mojang session...";
		MarketplaceAuthManager.getInstance().refreshBanStatusOnWriteRetry();

		var future = this.isCreatorReport
			? MarketplaceApiClient.getInstance().reportCreator(this.targetId, reason)
			: MarketplaceApiClient.getInstance().reportBlueprint(this.targetId, reason);

		future.whenComplete((ignored, err) -> {
			if (this.client == null) return;
			this.client.execute(() -> {
				this.submitting = false;
				this.submitBtn.active = true;
				if (err != null) {
					this.statusText = "§c" + MarketplaceApiClient.formatFetchErrorMessage(err);
				} else {
					if (this.client.player != null) {
						this.client.player.sendMessage(Text.literal("§a✔ Report submitted to SBM moderation queue. Thank you!"), true);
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
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			closeScreen();
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	protected void applyBlur(float delta) {}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		int winX = (this.width - WINDOW_WIDTH) / 2;
		int winY = (this.height - WINDOW_HEIGHT) / 2;
		context.fill(winX, winY, winX + WINDOW_WIDTH, winY + WINDOW_HEIGHT, 0xF5111822);
		context.drawBorder(winX, winY, WINDOW_WIDTH, WINDOW_HEIGHT, 0xFFE25555);
		context.fill(winX + 1, winY + 1, winX + WINDOW_WIDTH - 1, winY + 24, 0xDD28141A);

		String title = this.isCreatorReport ? "§c⚑ REPORT CREATOR PROFILE" : "§c⚑ REPORT BLUEPRINT";
		context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(title), this.width / 2, winY + 8, 0xFFFFFF);
		String target = "§7Target: §f" + this.targetLabel;
		if (this.textRenderer.getWidth(target) > WINDOW_WIDTH - 24) {
			target = this.textRenderer.trimToWidth(target, WINDOW_WIDTH - 32) + "…";
		}
		context.drawTextWithShadow(this.textRenderer, Text.literal(target), winX + 12, winY + 30, 0xCCCCCC);

		if (!this.statusText.isEmpty()) {
			int statusX = winX + 12;
			int statusY = winY + 122;
			int statusW = WINDOW_WIDTH - 24;
			List<OrderedText> statusLines = this.textRenderer.wrapLines(Text.literal(this.statusText), statusW);
			context.enableScissor(statusX, winY + 121, winX + WINDOW_WIDTH - 12, winY + 152);
			for (int i = 0; i < Math.min(3, statusLines.size()); i++) {
				context.drawTextWithShadow(this.textRenderer, statusLines.get(i), statusX, statusY + i * (this.textRenderer.fontHeight + 2), 0xFFFFFF);
			}
			context.disableScissor();
		}
		super.render(context, mouseX, mouseY, delta);
	}
}
