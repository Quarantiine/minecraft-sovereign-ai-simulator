package com.example.client.gui;

import com.example.marketplace.MarketplaceModels;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/**
 * Crisp confirmation modal for permanently deleting one of the player's own Marketplace blueprints.
 */
public class CreatorBlueprintDeleteModalScreen extends Screen {

	private static final int MODAL_W = 320;
	private static final int MODAL_H = 148;

	private final Screen parentScreen;
	private final MarketplaceModels.BlueprintSummary build;
	private final Runnable onConfirm;

	private int winX;
	private int winY;

	public CreatorBlueprintDeleteModalScreen(
		Screen parentScreen,
		MarketplaceModels.BlueprintSummary build,
		Runnable onConfirm
	) {
		super(Text.literal("Delete Blueprint"));
		this.parentScreen = parentScreen;
		this.build = build;
		this.onConfirm = onConfirm;
	}

	@Override
	protected void init() {
		super.init();
		this.winX = (this.width - MODAL_W) / 2;
		this.winY = (this.height - MODAL_H) / 2;

		int btnY = this.winY + MODAL_H - 30;
		int confirmW = 128;
		int cancelW = 86;
		int gap = 10;
		int startX = this.winX + (MODAL_W - (confirmW + gap + cancelW)) / 2;

		this.addDrawableChild(ButtonWidget.builder(Text.literal("§c🗑 Delete Forever"), b -> {
			close();
			if (this.onConfirm != null) {
				this.onConfirm.run();
			}
		}).dimensions(startX, btnY, confirmW, 20).build());

		this.addDrawableChild(ButtonWidget.builder(Text.literal("§7Cancel"), b -> close())
			.dimensions(startX + confirmW + gap, btnY, cancelW, 20).build());
	}

	@Override
	public void close() {
		if (this.client != null) {
			this.client.setScreen(this.parentScreen);
		}
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			close();
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	protected void applyBlur(float delta) {
	}

	@Override
	public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		context.fill(0, 0, this.width, this.height, 0x99000000);
		context.fill(this.winX, this.winY, this.winX + MODAL_W, this.winY + MODAL_H, 0xF5111722);
		context.drawBorder(this.winX, this.winY, MODAL_W, MODAL_H, 0xFFAA4444);
		context.fill(this.winX + 1, this.winY + 1, this.winX + MODAL_W - 1, this.winY + 24, 0xFF28161E);

		String titleStr = this.build != null ? this.build.title() : "Blueprint";
		int downloads = this.build != null ? this.build.downloads() : 0;

		context.drawTextWithShadow(
			this.textRenderer,
			Text.literal("§c⚠ Delete Blueprint Forever?"),
			this.winX + 12,
			this.winY + 8,
			0xFFFFFF
		);

		String blueprintLabel = "§fBlueprint: §b" + titleStr + " §8(§b📥 " + MarketplaceModels.formatCompactCount(downloads) + "§8)";
		if (this.textRenderer.getWidth(blueprintLabel) > MODAL_W - 24) {
			blueprintLabel = this.textRenderer.trimToWidth(blueprintLabel, MODAL_W - 30) + "…";
		}
		context.drawTextWithShadow(
			this.textRenderer,
			Text.literal(blueprintLabel),
			this.winX + 12,
			this.winY + 34,
			0xFFFFFF
		);

		String deleteLine = "§c🗑 Delete Forever: §7Permanently removes this build from the Marketplace and §csubtracts its "
			+ downloads + " downloads §7from your profile total. This cannot be undone.";
		int y = this.winY + 54;
		for (OrderedText line : this.textRenderer.wrapLines(Text.literal(deleteLine), MODAL_W - 24)) {
			context.drawTextWithShadow(this.textRenderer, line, this.winX + 12, y, 0xFFBBBB);
			y += 11;
		}

		context.drawTextWithShadow(
			this.textRenderer,
			Text.literal("§8Tip: Use 📦 Archive on your profile instead to only hide it."),
			this.winX + 12,
			y + 6,
			0x888888
		);

		super.render(context, mouseX, mouseY, delta);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
