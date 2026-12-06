package com.example.client.gui;

import com.example.marketplace.MarketplaceModels;
import java.util.function.Consumer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;

/**
 * Confirmation modal when deleting or archiving one of the player's own Marketplace blueprints.
 * Lets the creator safely archive (hide from Marketplace while preserving downloads) or permanently delete.
 */
public class CreatorBlueprintDeleteModalScreen extends Screen {

	public enum Action {
		ARCHIVE_TOGGLE,
		DELETE_PERMANENTLY
	}

	private static final int MODAL_W = 340;
	private static final int MODAL_H = 166;

	private final Screen parentScreen;
	private final MarketplaceModels.BlueprintSummary build;
	private final Consumer<Action> onConfirm;

	private int winX;
	private int winY;

	public CreatorBlueprintDeleteModalScreen(
		Screen parentScreen,
		MarketplaceModels.BlueprintSummary build,
		Consumer<Action> onConfirm
	) {
		super(Text.literal("Manage Blueprint"));
		this.parentScreen = parentScreen;
		this.build = build;
		this.onConfirm = onConfirm;
	}

	@Override
	protected void init() {
		super.init();
		this.winX = (this.width - MODAL_W) / 2;
		this.winY = (this.height - MODAL_H) / 2;

		boolean isArchived = this.build != null && this.build.archived();
		int btnY = this.winY + MODAL_H - 30;
		this.addDrawableChild(ButtonWidget.builder(
			Text.literal(isArchived ? "§a♻ Unarchive" : "§6📦 Archive"),
			b -> {
				close();
				if (this.onConfirm != null) {
					this.onConfirm.accept(Action.ARCHIVE_TOGGLE);
				}
			}
		).dimensions(this.winX + 12, btnY, 108, 20).build());

		this.addDrawableChild(ButtonWidget.builder(Text.literal("§c🗑 Delete Forever"), b -> {
			close();
			if (this.onConfirm != null) {
				this.onConfirm.accept(Action.DELETE_PERMANENTLY);
			}
		}).dimensions(this.winX + 126, btnY, 120, 20).build());

		this.addDrawableChild(ButtonWidget.builder(Text.literal("§7Cancel"), b -> close())
			.dimensions(this.winX + MODAL_W - 88, btnY, 76, 20).build());
	}

	@Override
	public void close() {
		if (this.client != null) {
			this.client.setScreen(this.parentScreen);
		}
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		this.renderBackground(context, mouseX, mouseY, delta);
		context.fill(this.winX, this.winY, this.winX + MODAL_W, this.winY + MODAL_H, 0xF5111722);
		context.drawBorder(this.winX, this.winY, MODAL_W, MODAL_H, 0xFFAA4444);
		context.fill(this.winX + 1, this.winY + 1, this.winX + MODAL_W - 1, this.winY + 24, 0xFF28161E);

		boolean isArchived = this.build != null && this.build.archived();
		String titleStr = this.build != null ? this.build.title() : "Blueprint";
		int downloads = this.build != null ? this.build.downloads() : 0;

		context.drawTextWithShadow(
			this.textRenderer,
			Text.literal("§e⚠ Confirm Blueprint Removal"),
			this.winX + 12,
			this.winY + 8,
			0xFFFFFF
		);

		context.drawTextWithShadow(
			this.textRenderer,
			Text.literal("§fBlueprint: §b" + titleStr + " §8(§b📥 " + MarketplaceModels.formatCompactCount(downloads) + "§8)"),
			this.winX + 12,
			this.winY + 34,
			0xFFFFFF
		);

		String archiveLine = isArchived
			? "§a♻ Unarchive: §7Makes this blueprint visible on the public Marketplace again while keeping all stats."
			: "§6📦 Archive: §7Hides this blueprint from the Marketplace, but §aKEEPS its " + downloads + " downloads §7and profile stats.";
		int y = this.winY + 54;
		for (OrderedText line : this.textRenderer.wrapLines(Text.literal(archiveLine), MODAL_W - 24)) {
			context.drawTextWithShadow(this.textRenderer, line, this.winX + 12, y, 0xDDDDDD);
			y += 11;
		}

		String deleteLine = "§c🗑 Delete Forever: §7Permanently deletes this build from the Marketplace and §csubtracts its downloads §7from your total.";
		y += 6;
		for (OrderedText line : this.textRenderer.wrapLines(Text.literal(deleteLine), MODAL_W - 24)) {
			context.drawTextWithShadow(this.textRenderer, line, this.winX + 12, y, 0xFFBBBB);
			y += 11;
		}

		super.render(context, mouseX, mouseY, delta);
	}
}
