package com.example.client.gui;

import com.example.marketplace.MarketplaceModels;
import java.util.function.Consumer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/**
 * Compact dropdown selector for {@link MarketplaceModels.FeedTab} discovery views.
 * Styled to match {@link CategoryDropdownWidget} with Z-order overlay rendering and
 * isolated click/scroll/ESC input handling when expanded.
 */
public class FeedTabDropdownWidget {

	private static final int ROW_HEIGHT = 16;
	private static final int PADDING_Y = 3;

	private final int x;
	private final int y;
	private final int width;
	private final int height;
	private final Consumer<MarketplaceModels.FeedTab> onSelect;

	private boolean expanded = false;
	private MarketplaceModels.FeedTab selectedTab;

	public FeedTabDropdownWidget(
		int x, int y, int width, int height,
		MarketplaceModels.FeedTab initialTab,
		Consumer<MarketplaceModels.FeedTab> onSelect
	) {
		this.x = x;
		this.y = y;
		this.width = width;
		this.height = height;
		this.selectedTab = initialTab != null ? initialTab : MarketplaceModels.FeedTab.TRENDING;
		this.onSelect = onSelect;
	}

	public boolean isExpanded() {
		return this.expanded;
	}

	public void open() {
		this.expanded = true;
	}

	public void close() {
		this.expanded = false;
	}

	public MarketplaceModels.FeedTab getSelectedTab() {
		return this.selectedTab;
	}

	public void setSelectedTab(MarketplaceModels.FeedTab tab) {
		if (tab != null) {
			this.selectedTab = tab;
		}
	}

	public boolean isButtonHovered(double mouseX, double mouseY) {
		return mouseX >= this.x && mouseX < this.x + this.width
			&& mouseY >= this.y && mouseY < this.y + this.height;
	}

	private int getPopupWidth() {
		return Math.max(this.width, 156);
	}

	private int getPopupHeight() {
		return MarketplaceModels.FeedTab.values().length * ROW_HEIGHT + PADDING_Y * 2;
	}

	public void renderButton(DrawContext context, TextRenderer textRenderer, int mouseX, int mouseY) {
		boolean hovered = isButtonHovered(mouseX, mouseY);
		int bg = this.expanded ? 0xFF1F3448 : (hovered ? 0xFF182838 : 0xFF121C28);
		int border = this.expanded ? 0xFF00E5FF : (hovered ? 0xFF4A688F : 0xFF2A3D54);
		context.fill(this.x, this.y, this.x + this.width, this.y + this.height, bg);
		context.drawBorder(this.x, this.y, this.width, this.height, border);

		String full = "§7Feed: §b" + this.selectedTab.getLabel();
		int maxW = this.width - 18;
		if (textRenderer.getWidth(full) > maxW) {
			full = textRenderer.trimToWidth(full, Math.max(12, maxW - 6)) + "…";
		}
		context.drawTextWithShadow(textRenderer, Text.literal(full), this.x + 6, this.y + (this.height - 8) / 2, 0xE0E8F0);
		context.drawTextWithShadow(textRenderer, Text.literal(this.expanded ? "▲" : "▼"), this.x + this.width - 12, this.y + (this.height - 8) / 2, 0x70B8FF);
	}

	public void renderOverlay(DrawContext context, TextRenderer textRenderer, int mouseX, int mouseY, float delta) {
		if (!this.expanded) return;
		context.getMatrices().push();
		context.getMatrices().translate(0, 0, 320.0F);

		int popW = getPopupWidth();
		int popH = getPopupHeight();
		int popX = this.x;
		int popY = this.y + this.height + 2;

		context.fill(popX, popY, popX + popW, popY + popH, 0xFA0E1622);
		context.drawBorder(popX, popY, popW, popH, 0xFF00E5FF);

		MarketplaceModels.FeedTab[] tabs = MarketplaceModels.FeedTab.values();
		int listY = popY + PADDING_Y;
		for (int i = 0; i < tabs.length; i++) {
			MarketplaceModels.FeedTab tab = tabs[i];
			int rowY = listY + i * ROW_HEIGHT;
			boolean isSel = tab == this.selectedTab;
			boolean isHover = mouseX >= popX + 3 && mouseX < popX + popW - 3 && mouseY >= rowY && mouseY < rowY + ROW_HEIGHT;
			if (isSel || isHover) {
				context.fill(popX + 3, rowY, popX + popW - 3, rowY + ROW_HEIGHT, isSel ? 0x5500A3CC : 0x442A3D54);
			}
			String label = (isSel ? "§b✔ " : "§f") + tab.getLabel();
			int availW = Math.max(24, popW - 14);
			if (textRenderer.getWidth(label) > availW) {
				label = textRenderer.trimToWidth(label, availW - 6) + "…";
			}
			context.drawTextWithShadow(textRenderer, Text.literal(label), popX + 7, rowY + 4, 0xFFFFFF);
		}

		context.getMatrices().pop();
	}

	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (button == GLFW.GLFW_MOUSE_BUTTON_1 && isButtonHovered(mouseX, mouseY)) {
			if (this.expanded) {
				close();
			} else {
				open();
			}
			playClick();
			return true;
		}
		if (!this.expanded) {
			return false;
		}

		int popW = getPopupWidth();
		int popH = getPopupHeight();
		int popX = this.x;
		int popY = this.y + this.height + 2;

		if (mouseX < popX || mouseX >= popX + popW || mouseY < popY || mouseY >= popY + popH) {
			close();
			return true;
		}

		int listY = popY + PADDING_Y;
		if (mouseY >= listY && button == GLFW.GLFW_MOUSE_BUTTON_1) {
			int row = (int) ((mouseY - listY) / ROW_HEIGHT);
			MarketplaceModels.FeedTab[] tabs = MarketplaceModels.FeedTab.values();
			if (row >= 0 && row < tabs.length) {
				MarketplaceModels.FeedTab picked = tabs[row];
				this.selectedTab = picked;
				close();
				playClick();
				if (this.onSelect != null) {
					this.onSelect.accept(picked);
				}
				return true;
			}
		}
		return true;
	}

	public boolean mouseScrolled(double mouseX, double mouseY, double verticalAmount) {
		return this.expanded;
	}

	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (!this.expanded) return false;
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			close();
			return true;
		}
		return false;
	}

	private static void playClick() {
		try {
			MinecraftClient mc = MinecraftClient.getInstance();
			if (mc != null && mc.getSoundManager() != null) {
				mc.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK, 1.0F));
			}
		} catch (Throwable ignored) {
		}
	}
}
