package com.example.client.gui;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Language;
import org.lwjgl.glfw.GLFW;

/**
 * Unblurred modal for searching, previewing, applying, and deleting saved custom Chest Item Filter
 * presets ({@link ClientChestPresetManager}) by preset title or included item names/IDs.
 */
public class ChestPresetSearchModalScreen extends Screen {

	public static final int WINDOW_WIDTH = 340;
	public static final int WINDOW_HEIGHT = 244;
	private static final int PAGE_SIZE = 5;
	private static final int ROW_HEIGHT = 28;

	private record RowWidgets(ButtonWidget applyBtn, ButtonWidget deleteBtn) {}

	private final ChestItemFilterModalScreen parentScreen;
	private String searchQuery = "";
	private int page = 0;

	private List<ClientChestPresetManager.ChestPreset> allPresets = List.of();
	private List<ClientChestPresetManager.ChestPreset> filteredPresets = List.of();

	private TextFieldWidget searchField;
	private ButtonWidget clearSearchBtn;
	private ButtonWidget prevPageBtn;
	private ButtonWidget nextPageBtn;
	private ButtonWidget closeBtn;
	private final List<RowWidgets> rowWidgets = new ArrayList<>();

	private int winX;
	private int winY;

	public ChestPresetSearchModalScreen(ChestItemFilterModalScreen parentScreen) {
		super(Text.literal("Search Saved Chest Presets"));
		this.parentScreen = parentScreen;
	}

	@Override
	protected void init() {
		super.init();
		this.rowWidgets.clear();
		this.winX = (this.width - WINDOW_WIDTH) / 2;
		this.winY = (this.height - WINDOW_HEIGHT) / 2;

		int searchY = this.winY + 29;
		this.searchField = new TextFieldWidget(
			this.textRenderer,
			this.winX + 12,
			searchY,
			WINDOW_WIDTH - 46,
			18,
			Text.literal("Search saved presets")
		);
		this.searchField.setMaxLength(64);
		this.searchField.setPlaceholder(Text.literal("§8Search preset title or included item name..."));
		this.searchField.setText(this.searchQuery);
		this.searchField.setChangedListener(q -> {
			this.searchQuery = q != null ? q : "";
			this.page = 0;
			refreshList();
		});
		this.addSelectableChild(this.searchField);
		this.setFocused(this.searchField);

		this.clearSearchBtn = ButtonWidget.builder(Text.literal("§7✕"), b -> {
			if (this.searchField != null) {
				this.searchField.setText("");
			}
		})
			.dimensions(this.winX + WINDOW_WIDTH - 30, searchY, 18, 18)
			.tooltip(Tooltip.of(Text.literal("Clear Search")))
			.build();
		this.addDrawableChild(this.clearSearchBtn);

		int listStartY = this.winY + 62;
		for (int i = 0; i < PAGE_SIZE; i++) {
			final int slot = i;
			int ry = listStartY + i * ROW_HEIGHT;
			ButtonWidget applyBtn = ButtonWidget.builder(Text.literal("§a+ Apply"), b -> applyRow(slot))
				.dimensions(this.winX + WINDOW_WIDTH - 98, ry + 5, 64, 18)
				.build();
			ButtonWidget deleteBtn = ButtonWidget.builder(Text.literal("§c✕"), b -> deleteRow(slot))
				.dimensions(this.winX + WINDOW_WIDTH - 32, ry + 5, 18, 18)
				.build();
			this.rowWidgets.add(new RowWidgets(applyBtn, deleteBtn));
			this.addDrawableChild(applyBtn);
			this.addDrawableChild(deleteBtn);
		}

		int footerY = this.winY + WINDOW_HEIGHT - 28;
		this.prevPageBtn = ButtonWidget.builder(Text.literal("◀ Prev"), b -> {
			if (this.page > 0) {
				this.page--;
				updateRowWidgets();
			}
		})
			.dimensions(this.winX + 12, footerY, 54, 18)
			.build();
		this.addDrawableChild(this.prevPageBtn);

		this.nextPageBtn = ButtonWidget.builder(Text.literal("Next ▶"), b -> {
			int totalPages = Math.max(1, (this.filteredPresets.size() + PAGE_SIZE - 1) / PAGE_SIZE);
			if (this.page + 1 < totalPages) {
				this.page++;
				updateRowWidgets();
			}
		})
			.dimensions(this.winX + 132, footerY, 54, 18)
			.build();
		this.addDrawableChild(this.nextPageBtn);

		this.closeBtn = ButtonWidget.builder(Text.literal("✕ Close"), b -> this.close())
			.dimensions(this.winX + WINDOW_WIDTH - 78, footerY, 66, 18)
			.build();
		this.addDrawableChild(this.closeBtn);

		refreshList();
	}

	private void refreshList() {
		this.allPresets = ClientChestPresetManager.getPresets();
		this.filteredPresets = ClientChestPresetManager.searchPresets(this.searchQuery);
		int totalPages = Math.max(1, (this.filteredPresets.size() + PAGE_SIZE - 1) / PAGE_SIZE);
		if (this.page >= totalPages) {
			this.page = totalPages - 1;
		}
		if (this.page < 0) {
			this.page = 0;
		}
		updateRowWidgets();
	}

	private ClientChestPresetManager.ChestPreset getVisiblePreset(int slot) {
		int idx = this.page * PAGE_SIZE + slot;
		return (idx >= 0 && idx < this.filteredPresets.size()) ? this.filteredPresets.get(idx) : null;
	}

	private boolean isPresetApplied(ClientChestPresetManager.ChestPreset preset) {
		return this.parentScreen != null
			&& ClientChestPresetManager.isPresetApplied(preset, this.parentScreen.getSelectedItemsSnapshot());
	}

	private void updateRowWidgets() {
		if (this.clearSearchBtn != null) {
			this.clearSearchBtn.active = !this.searchQuery.isEmpty();
		}
		int totalPages = Math.max(1, (this.filteredPresets.size() + PAGE_SIZE - 1) / PAGE_SIZE);
		if (this.prevPageBtn != null) {
			this.prevPageBtn.active = this.page > 0;
		}
		if (this.nextPageBtn != null) {
			this.nextPageBtn.active = (this.page + 1) < totalPages;
		}

		for (int i = 0; i < this.rowWidgets.size(); i++) {
			RowWidgets rw = this.rowWidgets.get(i);
			ClientChestPresetManager.ChestPreset preset = getVisiblePreset(i);
			if (preset == null) {
				rw.applyBtn.visible = false;
				rw.deleteBtn.visible = false;
			} else {
				boolean applied = isPresetApplied(preset);
				rw.applyBtn.visible = true;
				rw.applyBtn.active = !applied;
				rw.applyBtn.setMessage(Text.literal(applied ? "§a✔ Applied" : "§a+ Apply"));
				rw.deleteBtn.visible = true;
				rw.applyBtn.setTooltip(Tooltip.of(Text.literal(
					applied
						? ("§a✔ \"" + preset.name() + "\" is Applied\n§7All available items from this preset are already\n§7in your chest filter allowlist.")
						: ChestItemFilterModalScreen.buildCustomPresetTooltip(preset)
				)));
				rw.deleteBtn.setTooltip(Tooltip.of(Text.literal(
					"§c✕ Delete Preset \"" + preset.name() + "\"\n§7Click to confirm §8(Shift+Click: delete immediately)"
				)));
			}
		}
	}

	private void applyRow(int slot) {
		ClientChestPresetManager.ChestPreset preset = getVisiblePreset(slot);
		if (preset == null) return;
		if (this.parentScreen != null) {
			this.parentScreen.applyCustomPreset(preset);
		}
		this.close();
	}

	private void deleteRow(int slot) {
		ClientChestPresetManager.ChestPreset preset = getVisiblePreset(slot);
		if (preset == null || this.client == null) return;
		if (hasShiftDown()) {
			ClientChestPresetManager.deletePreset(preset.name());
			this.client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK, 0.85F));
			if (this.parentScreen != null) {
				this.parentScreen.onCustomPresetDeleted();
			}
			refreshList();
		} else {
			this.client.setScreen(new ChestPresetTitleModalScreen.DeleteConfirmScreen(this, preset.name(), () -> {
				if (this.parentScreen != null) {
					this.parentScreen.onCustomPresetDeleted();
				}
				refreshList();
			}));
		}
	}

	private ItemStack resolvePreviewIcon(ClientChestPresetManager.ChestPreset preset) {
		if (preset == null || preset.items().isEmpty()) {
			return ItemStack.EMPTY;
		}
		for (Identifier id : preset.items()) {
			if (id != null && Registries.ITEM.containsId(id)) {
				ItemStack stack = new ItemStack(Registries.ITEM.get(id));
				if (!stack.isEmpty() && !stack.isOf(Items.AIR)) {
					return stack;
				}
			}
		}
		return ItemStack.EMPTY;
	}

	private String formatItemsPreview(ClientChestPresetManager.ChestPreset preset) {
		List<String> names = new ArrayList<>();
		for (Identifier id : preset.items()) {
			if (id == null) continue;
			String name;
			try {
				name = Registries.ITEM.containsId(id) ? Registries.ITEM.get(id).getName().getString() : id.getPath();
			} catch (Throwable ignored) {
				name = id.getPath();
			}
			names.add(name);
			if (names.size() >= 3) break;
		}
		String preview = names.isEmpty() ? "Empty" : String.join(", ", names);
		int extra = preset.items().size() - names.size();
		if (extra > 0) {
			preview += " +" + extra;
		}
		return "§7" + preset.items().size() + " item" + (preset.items().size() == 1 ? "" : "s") + " §8• §7" + preview;
	}

	private OrderedText trimStyled(String legacyText, int maxWidth) {
		return Language.getInstance().reorder(this.textRenderer.trimToWidth(Text.literal(legacyText), maxWidth));
	}

	@Override
	public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		context.fill(0, 0, this.width, this.height, 0xA0000000);

		context.fill(this.winX, this.winY, this.winX + WINDOW_WIDTH, this.winY + WINDOW_HEIGHT, 0xF510141E);
		context.drawBorder(this.winX, this.winY, WINDOW_WIDTH, WINDOW_HEIGHT, 0xFF00BCD4);
		context.fill(this.winX + 1, this.winY + 1, this.winX + WINDOW_WIDTH - 1, this.winY + 24, 0xFF172130);

		context.drawTextWithShadow(
			this.textRenderer,
			Text.literal("§b🔍 Search Saved Chest Presets"),
			this.winX + 10,
			this.winY + 7,
			0xFFFFFF
		);

		String countText = "§e" + this.allPresets.size() + "§8/" + ClientChestPresetManager.MAX_CUSTOM_PRESETS;
		int countW = this.textRenderer.getWidth(countText);
		context.drawTextWithShadow(this.textRenderer, countText, this.winX + WINDOW_WIDTH - countW - 10, this.winY + 7, 0xFFD700);

		if (this.searchField != null) {
			this.searchField.render(context, mouseX, mouseY, delta);
		}

		String summary = this.searchQuery.isBlank()
			? ("§7Showing §f" + this.filteredPresets.size() + "§7 saved preset" + (this.filteredPresets.size() == 1 ? "" : "s"))
			: ("§7Matches: §f" + this.filteredPresets.size() + "§7 / " + this.allPresets.size() + " preset" + (this.allPresets.size() == 1 ? "" : "s"));
		context.drawTextWithShadow(this.textRenderer, trimStyled(summary, WINDOW_WIDTH - 24), this.winX + 12, this.winY + 51, 0xCCCCCC);

		int listX = this.winX + 12;
		int listY = this.winY + 62;
		int listW = WINDOW_WIDTH - 24;
		int listH = PAGE_SIZE * ROW_HEIGHT;
		context.fill(listX, listY, listX + listW, listY + listH, 0x880B0E15);
		context.drawBorder(listX, listY, listW, listH, 0x60444B57);

		if (this.filteredPresets.isEmpty()) {
			String emptyMsg = this.allPresets.isEmpty()
				? "§7No saved custom presets yet. Pick items & click Save."
				: ("§eNo saved presets matching \"" + this.textRenderer.trimToWidth(this.searchQuery, 120) + "\".");
			context.drawCenteredTextWithShadow(
				this.textRenderer,
				trimStyled(emptyMsg, listW - 16),
				this.winX + WINDOW_WIDTH / 2,
				listY + (listH / 2) - 4,
				0xAAAAAA
			);
		} else {
			int textMaxW = listW - 120;
			for (int i = 0; i < PAGE_SIZE; i++) {
				ClientChestPresetManager.ChestPreset preset = getVisiblePreset(i);
				if (preset == null) break;
				int ry = listY + i * ROW_HEIGHT;
				boolean applied = isPresetApplied(preset);
				boolean hovered = mouseX >= listX && mouseX < listX + listW && mouseY >= ry && mouseY < ry + ROW_HEIGHT;
				int bg = applied
					? (hovered ? 0xFF1A332D : 0xFF142722)
					: (hovered ? 0xFF1F2A3A : 0xFF141B26);
				context.fill(listX + 1, ry + 1, listX + listW - 1, ry + ROW_HEIGHT - 1, bg);
				if (applied) {
					context.fill(listX + 1, ry + 1, listX + 3, ry + ROW_HEIGHT - 1, 0xFF34D399);
				}

				ItemStack icon = resolvePreviewIcon(preset);
				int textX = listX + 8;
				if (!icon.isEmpty()) {
					context.drawItem(icon, listX + 5, ry + 6);
					textX = listX + 26;
				}
				int availW = textMaxW - (textX - (listX + 8));
				String titleText = (applied ? "§a✔ " : "§d★ ") + "§f" + preset.name();
				context.drawTextWithShadow(this.textRenderer, trimStyled(titleText, availW), textX, ry + 5, 0xFFFFFF);
				context.drawTextWithShadow(this.textRenderer, trimStyled(formatItemsPreview(preset), availW), textX, ry + 16, 0x99AAB8);
			}
		}

		int totalPages = Math.max(1, (this.filteredPresets.size() + PAGE_SIZE - 1) / PAGE_SIZE);
		String pageText = "§7" + (this.page + 1) + " / " + totalPages;
		context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(pageText), this.winX + 99, this.winY + WINDOW_HEIGHT - 23, 0xCCCCCC);

		super.render(context, mouseX, mouseY, delta);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			if (this.searchField != null && !this.searchQuery.isEmpty()) {
				this.searchField.setText("");
				return true;
			}
			this.close();
			return true;
		}
		if (this.searchField != null && this.searchField.isFocused() && this.searchField.keyPressed(keyCode, scanCode, modifiers)) {
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public void close() {
		if (this.client != null) {
			this.client.setScreen(this.parentScreen);
		}
	}

	@Override
	protected void applyBlur(float delta) {
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
