package com.example.client.gui;

import com.example.marketplace.MarketplaceModels;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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
 * Reusable searchable/scrollable dropdown over a creator's folder bundles.
 * Supports both Marketplace profile filtering ("All Builds" / folder / "Ungrouped")
 * and Publish/Edit folder assignment ("(None)" / folder).
 */
public class BundleDropdownWidget {

	public static final String UNGROUPED_FILTER_ID = "__ungrouped__";
	private static final int ROW_HEIGHT = 16;
	private static final int MAX_VISIBLE_ROWS = 6;

	public record Option(String id, String label, String countText) {}

	private final int x;
	private final int y;
	private final int width;
	private final int height;
	private final boolean filterMode;
	private final String prefixLabel;
	private final String emptyOptionLabel;
	private final Consumer<String> onSelect;

	private boolean visible = true;
	private boolean active = true;
	private boolean expanded = false;
	private String selectedId = "";
	private String searchQuery = "";
	private int scrollOffset = 0;
	private TextFieldWidget searchField;

	private final List<MarketplaceModels.CreatorBundle> bundles = new ArrayList<>();
	private int totalBuildCount = 0;
	private int ungroupedBuildCount = 0;
	private final List<Option> filtered = new ArrayList<>();

	public BundleDropdownWidget(
		int x, int y, int width, int height,
		boolean filterMode,
		String prefixLabel,
		String emptyOptionLabel,
		String initialId,
		Consumer<String> onSelect
	) {
		this.x = x;
		this.y = y;
		this.width = width;
		this.height = height;
		this.filterMode = filterMode;
		this.prefixLabel = prefixLabel != null ? prefixLabel : "";
		this.emptyOptionLabel = emptyOptionLabel != null ? emptyOptionLabel : "(None)";
		this.selectedId = initialId != null ? initialId.trim() : "";
		this.onSelect = onSelect;
		rebuildFiltered();
	}

	public void initSearchField(TextRenderer textRenderer) {
		int popW = getPopupWidth();
		int popX = this.x;
		int popY = this.y + this.height + 2;
		this.searchField = new TextFieldWidget(textRenderer, popX + 4, popY + 4, popW - 8, 16, Text.literal("Search folders"));
		this.searchField.setPlaceholder(Text.literal("§8🔍 Search folders..."));
		this.searchField.setText(this.searchQuery);
		this.searchField.setChangedListener(q -> {
			this.searchQuery = q != null ? q : "";
			this.scrollOffset = 0;
			rebuildFiltered();
		});
		this.searchField.visible = this.expanded;
	}

	public void setBundles(List<MarketplaceModels.CreatorBundle> nextBundles, int totalBuildCount, int ungroupedBuildCount) {
		this.bundles.clear();
		if (nextBundles != null) {
			this.bundles.addAll(nextBundles);
		}
		this.totalBuildCount = Math.max(0, totalBuildCount);
		this.ungroupedBuildCount = Math.max(0, ungroupedBuildCount);
		this.scrollOffset = 0;
		rebuildFiltered();
	}

	public void setVisible(boolean visible) {
		this.visible = visible;
		if (!visible) {
			close();
		}
	}

	public boolean isVisible() {
		return this.visible;
	}

	public void setActive(boolean active) {
		this.active = active;
		if (!active) {
			close();
		}
	}

	public boolean isExpanded() {
		return this.expanded && this.visible;
	}

	public boolean isButtonHovered(double mouseX, double mouseY) {
		return this.visible
			&& mouseX >= this.x && mouseX < this.x + this.width
			&& mouseY >= this.y && mouseY < this.y + this.height;
	}

	public boolean isPopupHovered(double mouseX, double mouseY) {
		if (!isExpanded()) return false;
		int popW = getPopupWidth();
		int popH = getPopupHeight();
		int popX = this.x;
		int popY = this.y + this.height + 2;
		return mouseX >= popX && mouseX < popX + popW && mouseY >= popY && mouseY < popY + popH;
	}

	public void close() {
		this.expanded = false;
		if (this.searchField != null) {
			this.searchField.setFocused(false);
			this.searchField.visible = false;
		}
	}

	public void open() {
		if (!this.visible || !this.active) return;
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

	public String getSelectedId() {
		return this.selectedId;
	}

	public void setSelectedId(String id) {
		this.selectedId = id != null ? id.trim() : "";
	}

	public String getSelectedDisplayName() {
		if (this.selectedId == null || this.selectedId.isBlank()) {
			return this.emptyOptionLabel;
		}
		if (this.filterMode && UNGROUPED_FILTER_ID.equals(this.selectedId)) {
			return "Ungrouped";
		}
		for (MarketplaceModels.CreatorBundle b : this.bundles) {
			if (b.id().equals(this.selectedId)) {
				return b.name();
			}
		}
		return this.emptyOptionLabel;
	}

	private void rebuildFiltered() {
		this.filtered.clear();
		String q = this.searchQuery != null ? this.searchQuery.trim().toLowerCase(Locale.ROOT) : "";
		if (q.isEmpty() || this.emptyOptionLabel.toLowerCase(Locale.ROOT).contains(q)) {
			String cnt = this.filterMode ? String.valueOf(this.totalBuildCount) : "";
			this.filtered.add(new Option("", this.emptyOptionLabel, cnt));
		}
		for (MarketplaceModels.CreatorBundle b : this.bundles) {
			if (q.isEmpty() || b.name().toLowerCase(Locale.ROOT).contains(q)) {
				String cnt = "(" + b.buildCount() + ")";
				this.filtered.add(new Option(b.id(), "📁 " + b.name(), cnt));
			}
		}
		if (this.filterMode && (q.isEmpty() || "ungrouped".contains(q))) {
			this.filtered.add(new Option(UNGROUPED_FILTER_ID, "Ungrouped Builds", "(" + this.ungroupedBuildCount + ")"));
		}
	}

	private int getPopupWidth() {
		return Math.max(this.width, 198);
	}

	private int getPopupHeight() {
		int rows = Math.max(1, Math.min(MAX_VISIBLE_ROWS, this.filtered.size()));
		return 24 + rows * ROW_HEIGHT + 6;
	}

	public void renderButton(DrawContext context, TextRenderer textRenderer, int mouseX, int mouseY) {
		if (!this.visible) return;
		boolean hovered = this.active && isButtonHovered(mouseX, mouseY);
		int bg = !this.active ? 0xFF0E141D : (this.expanded ? 0xFF1F3448 : (hovered ? 0xFF182838 : 0xFF121C28));
		int border = !this.active ? 0xFF1F2B3A : (this.expanded ? 0xFF00E5FF : (hovered ? 0xFF4A688F : 0xFF2A3D54));
		context.fill(this.x, this.y, this.x + this.width, this.y + this.height, bg);
		context.drawBorder(this.x, this.y, this.width, this.height, border);

		String valLabel = getSelectedDisplayName();
		String full = this.prefixLabel + (this.active ? "§f" : "§8") + valLabel;
		int maxW = this.width - 18;
		if (textRenderer.getWidth(full) > maxW) {
			full = textRenderer.trimToWidth(full, Math.max(12, maxW - 6)) + "…";
		}
		context.drawTextWithShadow(textRenderer, Text.literal(full), this.x + 6, this.y + (this.height - 8) / 2, 0xE0E8F0);
		context.drawTextWithShadow(textRenderer, Text.literal(this.expanded ? "▲" : "▼"),
			this.x + this.width - 11, this.y + (this.height - 8) / 2, this.active ? 0x70B8FF : 0x445566);
	}

	public void renderOverlay(DrawContext context, TextRenderer textRenderer, int mouseX, int mouseY, float delta) {
		if (!isExpanded()) return;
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
			context.drawCenteredTextWithShadow(textRenderer, Text.literal("§8No matching folders"), popX + popW / 2, listY + 6, 0x888888);
		} else {
			int visibleRows = Math.min(MAX_VISIBLE_ROWS, this.filtered.size() - this.scrollOffset);
			for (int i = 0; i < visibleRows; i++) {
				Option opt = this.filtered.get(this.scrollOffset + i);
				int rowY = listY + i * ROW_HEIGHT;
				boolean isSel = opt.id().equals(this.selectedId);
				boolean isHover = mouseX >= popX + 3 && mouseX < popX + popW - 3 && mouseY >= rowY && mouseY < rowY + ROW_HEIGHT;
				if (isSel || isHover) {
					context.fill(popX + 3, rowY, popX + popW - 3, rowY + ROW_HEIGHT, isSel ? 0x5500A3CC : 0x442A3D54);
				}
				String nameText = (isSel ? "§b✔ " : "§f") + opt.label();
				String cntText = opt.countText().isBlank() ? "" : "§7" + opt.countText();
				int cntW = textRenderer.getWidth(cntText);
				int availNameW = Math.max(40, popW - cntW - 18);
				if (textRenderer.getWidth(nameText) > availNameW) {
					nameText = textRenderer.trimToWidth(nameText, availNameW - 6) + "…";
				}
				context.drawTextWithShadow(textRenderer, Text.literal(nameText), popX + 7, rowY + 4, 0xFFFFFF);
				if (!cntText.isEmpty()) {
					context.drawTextWithShadow(textRenderer, Text.literal(cntText), popX + popW - cntW - 8, rowY + 4, 0xAABBCC);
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
		if (!this.visible || !this.active) {
			return false;
		}
		if (button == GLFW.GLFW_MOUSE_BUTTON_1 && isButtonHovered(mouseX, mouseY)) {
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
				Option picked = this.filtered.get(idx);
				this.selectedId = picked.id();
				close();
				playClick();
				if (this.onSelect != null) {
					this.onSelect.accept(picked.id());
				}
				return true;
			}
		}
		return true;
	}

	public boolean mouseScrolled(double mouseX, double mouseY, double verticalAmount) {
		if (!isExpanded()) return false;
		int maxOffset = Math.max(0, this.filtered.size() - MAX_VISIBLE_ROWS);
		this.scrollOffset = Math.max(0, Math.min(maxOffset, this.scrollOffset + (verticalAmount > 0 ? -1 : 1)));
		return true;
	}

	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (!isExpanded()) return false;
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			close();
			return true;
		}
		if (this.searchField != null && this.searchField.keyPressed(keyCode, scanCode, modifiers)) {
			return true;
		}
		return true;
	}

	public boolean charTyped(char chr, int modifiers) {
		if (!isExpanded()) return false;
		if (this.searchField != null && this.searchField.charTyped(chr, modifiers)) {
			return true;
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
