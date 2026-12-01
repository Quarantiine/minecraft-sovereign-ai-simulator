package com.example.client.gui;

import com.example.client.marketplace.MarketplaceApiClient;
import com.example.client.marketplace.MarketplaceSessionCache;
import com.example.marketplace.MarketplaceConfig;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ConfirmLinkScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/**
 * First-time Marketplace Community Content & Safety Disclaimer shown before players browse
 * or publish user-generated content in Blueprint Marketplace (SBM).
 */
public class MarketplaceDisclaimerModalScreen extends Screen {

	private static final int WINDOW_WIDTH = 408;
	private static final int WINDOW_HEIGHT = 272;

	private final Screen parentScreen;
	private final String confirmButtonLabel;
	private final Runnable onAccepted;

	private boolean acknowledged = false;
	private ButtonWidget ackCheckboxBtn;
	private ButtonWidget continueBtn;

	public MarketplaceDisclaimerModalScreen(
		Screen parentScreen,
		String confirmButtonLabel,
		Runnable onAccepted
	) {
		super(Text.literal("Marketplace Community Disclaimer"));
		this.parentScreen = parentScreen;
		this.confirmButtonLabel = (confirmButtonLabel != null && !confirmButtonLabel.isBlank())
			? confirmButtonLabel
			: "Enter Marketplace";
		this.onAccepted = onAccepted;
	}

	@Override
	protected void init() {
		super.init();
		int winX = (this.width - WINDOW_WIDTH) / 2;
		int winY = (this.height - WINDOW_HEIGHT) / 2;

		this.ackCheckboxBtn = ButtonWidget.builder(
			Text.literal(getAckCheckboxLabel()),
			b -> {
				this.acknowledged = !this.acknowledged;
				b.setMessage(Text.literal(getAckCheckboxLabel()));
				if (this.continueBtn != null) {
					this.continueBtn.active = this.acknowledged;
				}
			}
		).dimensions(winX + 14, winY + WINDOW_HEIGHT - 56, WINDOW_WIDTH - 28, 18).build();
		this.addDrawableChild(this.ackCheckboxBtn);

		int botY = winY + WINDOW_HEIGHT - 28;
		this.addDrawableChild(ButtonWidget.builder(Text.literal("§7◀ Back"), b -> closeScreen())
			.dimensions(winX + 14, botY, 64, 18)
			.build());

		this.addDrawableChild(ButtonWidget.builder(Text.literal("§b📜 Terms"), b -> {
			if (this.client != null) {
				ConfirmLinkScreen.open(this, MarketplaceConfig.getTermsUrl(), true);
			}
		}).dimensions(winX + 84, botY, 72, 18)
			.tooltip(Tooltip.of(Text.literal("Open Terms of Service in browser")))
			.build());

		this.addDrawableChild(ButtonWidget.builder(Text.literal("§b🔒 Privacy"), b -> {
			if (this.client != null) {
				ConfirmLinkScreen.open(this, MarketplaceConfig.getPrivacyPolicyUrl(), true);
			}
		}).dimensions(winX + 160, botY, 76, 18)
			.tooltip(Tooltip.of(Text.literal("Open Privacy Policy in browser")))
			.build());

		this.continueBtn = ButtonWidget.builder(Text.literal("§a✔ " + this.confirmButtonLabel), b -> acceptAndContinue())
			.dimensions(winX + WINDOW_WIDTH - 162, botY, 148, 18)
			.build();
		this.continueBtn.active = this.acknowledged;
		this.addDrawableChild(this.continueBtn);
	}

	private String getAckCheckboxLabel() {
		return this.acknowledged
			? "§a[✔] I understand user-generated content & Marketplace rules"
			: "§7[ ] I understand user-generated content & Marketplace rules";
	}

	private void acceptAndContinue() {
		if (!this.acknowledged) {
			return;
		}
		if (this.client != null && this.client.runDirectory != null) {
			MarketplaceSessionCache.getInstance().ensureDiskCacheDirFromRunDir(this.client.runDirectory.toPath());
		}
		MarketplaceSessionCache.getInstance().acceptMarketplaceDisclaimer();
		MarketplaceApiClient.getInstance().syncAcceptedDisclaimerIfSessionActive();
		if (this.onAccepted != null) {
			this.onAccepted.run();
		} else {
			closeScreen();
		}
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
		context.drawBorder(winX, winY, WINDOW_WIDTH, WINDOW_HEIGHT, 0xFFE2B007);
		context.fill(winX + 1, winY + 1, winX + WINDOW_WIDTH - 1, winY + 25, 0xDD1B2A3A);

		context.drawCenteredTextWithShadow(
			this.textRenderer,
			Text.literal("§6⚠ BLUEPRINT MARKETPLACE — COMMUNITY DISCLAIMER"),
			this.width / 2, winY + 9, 0xFFFFFF
		);

		int boxX = winX + 14;
		int boxY = winY + 32;
		int boxW = WINDOW_WIDTH - 28;
		int boxH = WINDOW_HEIGHT - 96;
		context.fill(boxX, boxY, boxX + boxW, boxY + boxH, 0x770D141F);
		context.drawBorder(boxX, boxY, boxW, boxH, 0xFF2B425B);

		List<String> notices = List.of(
			"§e1. Player-Submitted Content: §7Blueprints, titles, folders, bios, and social handles are created by community members and are not Minecraft/Mojang official content. Offensive, broken, or misleading builds may occasionally appear before moderation review.",
			"§e2. Zero Tolerance & Reporting (⚑): §7NSFW, hate speech, harassment, stolen uploads, spam, and unsafe/shortened links are prohibited. Click §c⚑ Report §7on any build or profile to flag violations; abuses incur escalating strikes up to permanent bans.",
			"§e3. External Links & Mod Packs: §7Creator social handles and Modrinth/CurseForge mod links open outside Minecraft with a confirmation prompt. Verify third-party files before installing.",
			"§e4. Privacy & Session Proof: §7Browsing is anonymous. Publishing, reporting, or viewing personal messages verifies your Mojang UUID on demand via Mojang SessionService without ever sending your account password or token."
		);

		int textW = boxW - 16;
		int cy = boxY + 8;
		context.enableScissor(boxX + 1, boxY + 1, boxX + boxW - 1, boxY + boxH - 1);
		for (String item : notices) {
			List<OrderedText> wrapped = this.textRenderer.wrapLines(Text.literal(item), textW);
			for (OrderedText line : wrapped) {
				if (cy + 10 > boxY + boxH - 4) break;
				context.drawTextWithShadow(this.textRenderer, line, boxX + 8, cy, 0xDDDDDD);
				cy += 10;
			}
			cy += 5;
		}
		context.disableScissor();

		super.render(context, mouseX, mouseY, delta);
	}
}
