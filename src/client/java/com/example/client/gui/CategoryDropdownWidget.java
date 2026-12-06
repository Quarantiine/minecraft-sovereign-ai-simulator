package com.example.client.gui;

import com.example.marketplace.MarketplaceCategory;
import com.example.marketplace.MarketplaceCategoryRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/**
 * Reusable searchable dropdown over curated SBM categories/tags.
 * Guarantees Z-order overlay rendering and strict click/scroll/ESC input isolation when expanded.
 */
public class CategoryDropdownWidget {

	private static final int ROW_HEIGHT = 16;
	private static final int MAX_VISIBLE_ROWS = 7;

	private final int x;
	private final int y;
	private final int width;
	private final int height;
	private final boolean includeAllOption;
	private final String prefixLabel;
	private final Consumer<String> onSelect;

	private boolean expanded = false;
	private String selectedSlug = "";
	private String searchQuery = "";
	private int scrollOffset = 0;
	private TextFieldWidget searchField;
	private final List<MarketplaceCategory> filtered = new ArrayList<>();

	public CategoryDropdownWidget(
		int x, int y, int width, int height,
		boolean includeAllOption,
		String prefixLabel,
		String initialSlug,
		Consumer<String> onSelect
	) {
		this.x = x;
		this.y = y;
		this.width = width;
		this.height = height;
		this.includeAllOption = includeAllOption;
		this.prefixLabel = prefixLabel != null ? prefixLabel : "🏷 Category: ";
		this.selectedSlug = initialSlug != null ? initialSlug : "";
		this.onSelect = onSelect;
		rebuildFiltered();
	}

	public void initSearchField(TextRenderer textRenderer) {
		int popW = getPopupWidth();
		int popX = this.x;
		int popY = this.y + this.height + 2;
		this.searchField = new TextFieldWidget(textRenderer, popX + 4, popY + 4, popW - 8, 16, Text.literal("Search category"));
		this.searchField.setPlaceholder(Text.literal("§8🔍 Search curated tags..."));
		this.searchField.setText(this.searchQuery);
		this.searchField.setChangedListener(q -> {
			this.searchQuery = q != null ? q : "";
			this.scrollOffset = 0;
			rebuildFiltered();
		});
		this.searchField.visible = this.expanded;
	}

	public boolean isExpanded() {
		return this.expanded;
	}

	public boolean isButtonHovered(double mouseX, double mouseY) {
		return mouseX >= this.x && mouseX < this.x + this.width
			&& mouseY >= this.y && mouseY < this.y + this.height;
	}

	public void close() {
		this.expanded = false;
		if (this.searchField != null) {
			this.searchField.setFocused(false);
			this.searchField.visible = false;
		}
	}

	public void open() {
		this.expanded = true;
		this.searchQuery = "";
		this.scrollOffset = 0;
		rebuildFiltered();
		if (this.searchField != null) {
			this.searchField.setText("");
			this.searchField.visible = true;
			this.searchField.setFocused(true);
		}
	}

	public String getSelectedSlug() {
		return this.selectedSlug;
	}

	public void setSelectedSlug(String slug) {
		this.selectedSlug = slug != null ? slug : "";
	}

	private void rebuildFiltered() {
		this.filtered.clear();
		if (this.includeAllOption && (this.searchQuery == null || this.searchQuery.isBlank())) {
			this.filtered.add(new MarketplaceCategory("", "All Categories (" + MarketplaceCategoryRegistry.getInstance().getActiveCategories().size() + ")", "All", 0, true));
		}
		this.filtered.addAll(MarketplaceCategoryRegistry.getInstance().searchActive(this.searchQuery));
	}

	private int getPopupWidth() {
		return Math.max(this.width, 196);
	}

	private int getPopupHeight() {
		int rows = Math.max(1, Math.min(MAX_VISIBLE_ROWS, this.filtered.size()));
		return 24 + rows * ROW_HEIGHT + 6;
	}

	public boolean isPopupHovered(double mouseX, double mouseY) {
		if (!this.expanded) return false;
		int popW = getPopupWidth();
		int popH = getPopupHeight();
		int popX = this.x;
		int popY = this.y + this.height + 2;
		return mouseX >= popX && mouseX < popX + popW && mouseY >= popY && mouseY < popY + popH;
	}

	public void renderButton(DrawContext context, TextRenderer textRenderer, int mouseX, int mouseY) {
		boolean hovered = mouseX >= this.x && mouseX < this.x + this.width && mouseY >= this.y && mouseY < this.y + this.height;
		int bg = this.expanded ? 0xFF1F3448 : (hovered ? 0xFF182838 : 0xFF121C28);
		int border = this.expanded ? 0xFF00E5FF : (hovered ? 0xFF4A688F : 0xFF2A3D54);
		context.fill(this.x, this.y, this.x + this.width, this.y + this.height, bg);
		context.drawBorder(this.x, this.y, this.width, this.height, border);

		String valLabel = (this.selectedSlug == null || this.selectedSlug.isBlank())
			? (this.includeAllOption ? "All" : "Select Category...")
			: MarketplaceCategoryRegistry.getInstance().getDisplayName(this.selectedSlug);
		String full = this.prefixLabel + "§f" + valLabel;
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

		if (this.searchField != null) {
			this.searchField.render(context, mouseX, mouseY, delta);
		}

		int listY = popY + 24;
		if (this.filtered.isEmpty()) {
			context.drawCenteredTextWithShadow(textRenderer, Text.literal("§8No matching curated tags"), popX + popW / 2, listY + 6, 0x888888);
		} else {
			int visible = Math.min(MAX_VISIBLE_ROWS, this.filtered.size() - this.scrollOffset);
			for (int i = 0; i < visible; i++) {
				MarketplaceCategory cat = this.filtered.get(this.scrollOffset + i);
				int rowY = listY + i * ROW_HEIGHT;
				boolean isSel = cat.slug().equals(this.selectedSlug);
				boolean isHover = mouseX >= popX + 3 && mouseX < popX + popW - 3 && mouseY >= rowY && mouseY < rowY + ROW_HEIGHT;
				if (isSel || isHover) {
					context.fill(popX + 3, rowY, popX + popW - 3, rowY + ROW_HEIGHT, isSel ? 0x5500A3CC : 0x442A3D54);
				}
				String nameText = (isSel ? "§b✔ " : "§f") + cat.displayName();
				String grpText = cat.slug().isEmpty() ? "" : "§8" + cat.groupName();
				int grpW = textRenderer.getWidth(grpText);
				int availNameW = Math.max(40, popW - grpW - 18);
				if (textRenderer.getWidth(nameText) > availNameW) {
					nameText = textRenderer.trimToWidth(nameText, availNameW - 6) + "…";
				}
				context.drawTextWithShadow(textRenderer, Text.literal(nameText), popX + 7, rowY + 4, 0xFFFFFF);
				if (!grpText.isEmpty()) {
					context.drawTextWithShadow(textRenderer, Text.literal(grpText), popX + popW - grpW - 8, rowY + 4, 0x8899AA);
				}
			}

			if (this.filtered.size() > MAX_VISIBLE_ROWS) {
				String scrollHint = "§7" + (this.scrollOffset + 1) + "-" + Math.min(this.filtered.size(), this.scrollOffset + MAX_VISIBLE_ROWS) + "/" + this.filtered.size();
				context.drawTextWithShadow(textRenderer, Text.literal(scrollHint), popX + popW - textRenderer.getWidth(scrollHint) - 6, popY + popH - 9, 0x778899);
			}
		}

		context.getMatrices().pop();
	}

	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (button == GLFW.GLFW_MOUSE_BUTTON_1
			&& mouseX >= this.x && mouseX < this.x + this.width
			&& mouseY >= this.y && mouseY < this.y + this.height) {
			if (this.expanded) close();
			else open();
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
		if (this.searchField != null && this.searchField.mouseClicked(mouseX, mouseY, button)) {
			this.searchField.setFocused(true);
			return true;
		}
		int listY = popY + 24;
		if (mouseY >= listY && button == GLFW.GLFW_MOUSE_BUTTON_1) {
			int row = (int) ((mouseY - listY) / ROW_HEIGHT);
			int idx = this.scrollOffset + row;
			if (idx >= 0 && idx < this.filtered.size()) {
				MarketplaceCategory picked = this.filtered.get(idx);
				this.selectedSlug = picked.slug();
				close();
				playClick();
				if (this.onSelect != null) {
					this.onSelect.accept(picked.slug());
				}
				return true;
			}
		}
		return true;
	}

	public boolean mouseScrolled(double mouseX, double mouseY, double verticalAmount) {
		if (!this.expanded) return false;
		int maxOffset = Math.max(0, this.filtered.size() - MAX_VISIBLE_ROWS);
		this.scrollOffset = Math.max(0, Math.min(maxOffset, this.scrollOffset + (verticalAmount > 0 ? -1 : 1)));
		return true;
	}

	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (!this.expanded) return false;
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			close();
			return true;
		}
		if (this.searchField != null) {
			this.searchField.keyPressed(keyCode, scanCode, modifiers);
		}
		return true;
	}

	public boolean charTyped(char chr, int modifiers) {
		if (!this.expanded) return false;
		if (this.searchField != null) {
			return this.searchField.charTyped(chr, modifiers);
		}
		return true;
	}

	private static void playClick() {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc != null && mc.getSoundManager() != null) {
			mc.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK, 1.0F));
		}
	}
}
