package com.example.client.gui;

import java.util.Collection;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Language;
import org.lwjgl.glfw.GLFW;

/**
 * Unblurred modal prompting the player to title and save their currently selected chest filter
 * items as a reusable custom preset ({@link ClientChestPresetManager}), plus an inline delete
 * confirmation modal preventing accidental deletion of saved custom presets.
 */
public class ChestPresetTitleModalScreen extends Screen {

	private static final int WINDOW_WIDTH = 264;
	private static final int WINDOW_HEIGHT = 114;

	private final ChestItemFilterModalScreen parentScreen;
	private final Collection<Identifier> selectedItemsSnapshot;

	private TextFieldWidget nameField;
	private ButtonWidget saveBtn;
	private ButtonWidget cancelBtn;
	private String currentInput = "";
	private boolean isDuplicateUpdate = false;
	private boolean isReservedError = false;

	public ChestPresetTitleModalScreen(
		ChestItemFilterModalScreen parentScreen,
		Collection<Identifier> selectedItems
	) {
		super(Text.literal("Save Custom Chest Preset"));
		this.parentScreen = parentScreen;
		this.selectedItemsSnapshot = ClientChestPresetManager.sanitizeItems(selectedItems);
	}

	@Override
	protected void init() {
		super.init();
		int winX = (this.width - WINDOW_WIDTH) / 2;
		int winY = (this.height - WINDOW_HEIGHT) / 2;

		this.nameField = new TextFieldWidget(
			this.textRenderer,
			winX + 12,
			winY + 38,
			WINDOW_WIDTH - 24,
			18,
			Text.literal("Preset Title")
		);
		this.nameField.setMaxLength(ClientChestPresetManager.MAX_PRESET_NAME_LENGTH);
		this.nameField.setPlaceholder(Text.literal("§8e.g., Redstone, Armory, Deepslate..."));
		this.nameField.setText(this.currentInput);
		this.nameField.setChangedListener(text -> {
			this.currentInput = text != null ? text : "";
			refreshValidationState();
		});
		this.addSelectableChild(this.nameField);
		this.setFocused(this.nameField);

		int footerY = winY + WINDOW_HEIGHT - 28;
		this.saveBtn = ButtonWidget.builder(Text.literal("§a✔ Save"), b -> handleSave())
			.dimensions(winX + 12, footerY, 114, 18)
			.build();
		this.addDrawableChild(this.saveBtn);

		this.cancelBtn = ButtonWidget.builder(Text.literal("Cancel"), b -> this.close())
			.dimensions(winX + WINDOW_WIDTH - 126, footerY, 114, 18)
			.build();
		this.addDrawableChild(this.cancelBtn);

		refreshValidationState();
	}

	private void refreshValidationState() {
		String norm = ClientChestPresetManager.normalizeTitle(this.currentInput);
		this.isReservedError = ClientChestPresetManager.isReservedBuiltinName(norm);
		this.isDuplicateUpdate = !norm.isEmpty()
			&& !this.isReservedError
			&& ClientChestPresetManager.findPreset(norm) != null;

		boolean valid = !norm.isEmpty() && !this.isReservedError && !this.selectedItemsSnapshot.isEmpty();
		if (this.saveBtn != null) {
			this.saveBtn.active = valid;
			this.saveBtn.setMessage(Text.literal(this.isDuplicateUpdate ? "§e✔ Update" : "§a✔ Save"));
		}
	}

	private void handleSave() {
		ClientChestPresetManager.SaveResult res = ClientChestPresetManager.savePreset(
			this.currentInput,
			this.selectedItemsSnapshot
		);
		if (res.status() == ClientChestPresetManager.SaveStatus.SAVED
				|| res.status() == ClientChestPresetManager.SaveStatus.UPDATED) {
			playSound(1.3F);
			if (this.parentScreen != null && res.preset() != null) {
				this.parentScreen.onCustomPresetSaved(res.preset().name());
			}
			this.close();
		} else {
			if (this.client != null) {
				this.client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.7F));
			}
			refreshValidationState();
		}
	}

	private void playSound(float pitch) {
		if (this.client != null) {
			this.client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, pitch));
		}
	}

	@Override
	public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		context.fill(0, 0, this.width, this.height, 0xA0000000);
		int winX = (this.width - WINDOW_WIDTH) / 2;
		int winY = (this.height - WINDOW_HEIGHT) / 2;

		context.fill(winX, winY, winX + WINDOW_WIDTH, winY + WINDOW_HEIGHT, 0xF510141E);
		context.drawBorder(winX, winY, WINDOW_WIDTH, WINDOW_HEIGHT, 0xFF00BCD4);
		context.fill(winX + 1, winY + 1, winX + WINDOW_WIDTH - 1, winY + 24, 0xFF172130);

		context.drawTextWithShadow(
			this.textRenderer,
			Text.literal("§b💾 Save Chest Preset"),
			winX + 10,
			winY + 7,
			0xFFFFFF
		);

		String countText = "§e" + this.selectedItemsSnapshot.size() + " item" + (this.selectedItemsSnapshot.size() == 1 ? "" : "s");
		int countW = this.textRenderer.getWidth(countText);
		context.drawTextWithShadow(this.textRenderer, countText, winX + WINDOW_WIDTH - countW - 10, winY + 7, 0xFFD700);

		context.drawTextWithShadow(this.textRenderer, "§7Preset Title:", winX + 12, winY + 27, 0xCCCCCC);

		if (this.nameField != null) {
			this.nameField.render(context, mouseX, mouseY, delta);
		}

		String norm = ClientChestPresetManager.normalizeTitle(this.currentInput);
		String statusLine;
		if (this.selectedItemsSnapshot.isEmpty()) {
			statusLine = "§cSelect at least 1 item first.";
		} else if (norm.isEmpty()) {
			statusLine = "§7Enter a unique preset title (up to " + ClientChestPresetManager.MAX_PRESET_NAME_LENGTH + " chars).";
		} else if (this.isReservedError) {
			statusLine = "§cReserved built-in name — choose another title.";
		} else if (this.isDuplicateUpdate) {
			statusLine = "§e⚠ Exists — saving replaces the existing preset.";
		} else {
			statusLine = "§a✔ Ready to save custom preset.";
		}
		context.drawTextWithShadow(
			this.textRenderer,
			Language.getInstance().reorder(this.textRenderer.trimToWidth(Text.literal(statusLine), WINDOW_WIDTH - 24)),
			winX + 12,
			winY + 62,
			0xCCCCCC
		);

		super.render(context, mouseX, mouseY, delta);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			this.close();
			return true;
		}
		if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
			handleSave();
			return true;
		}
		if (this.nameField != null && this.nameField.isFocused() && this.nameField.keyPressed(keyCode, scanCode, modifiers)) {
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

	/**
	 * Lightweight delete confirmation modal so clicking {@code [✕]} on a saved preset never
	 * silently destroys a user's curated list without confirmation (Shift+Click still deletes directly).
	 */
	public static class DeleteConfirmScreen extends Screen {
		private static final int BOX_W = 248;
		private static final int BOX_H = 92;

		private final Screen parentScreen;
		private final String presetName;
		private final Runnable onDeleted;

		public DeleteConfirmScreen(ChestItemFilterModalScreen parentScreen, String presetName) {
			this(parentScreen, presetName, parentScreen != null ? parentScreen::onCustomPresetDeleted : null);
		}

		public DeleteConfirmScreen(Screen parentScreen, String presetName, Runnable onDeleted) {
			super(Text.literal("Delete Custom Preset"));
			this.parentScreen = parentScreen;
			this.presetName = presetName != null ? presetName : "";
			this.onDeleted = onDeleted;
		}

		@Override
		protected void init() {
			super.init();
			int winX = (this.width - BOX_W) / 2;
			int winY = (this.height - BOX_H) / 2;
			int footerY = winY + BOX_H - 26;

			this.addDrawableChild(ButtonWidget.builder(Text.literal("§c🗑 Delete"), b -> {
				ClientChestPresetManager.deletePreset(this.presetName);
				if (this.client != null) {
					this.client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK, 0.85F));
				}
				if (this.onDeleted != null) {
					this.onDeleted.run();
				}
				this.close();
			}).dimensions(winX + 12, footerY, 108, 18).build());

			this.addDrawableChild(ButtonWidget.builder(Text.literal("Cancel"), b -> this.close())
				.dimensions(winX + BOX_W - 120, footerY, 108, 18)
				.build());
		}

		@Override
		public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
		}

		@Override
		public void render(DrawContext context, int mouseX, int mouseY, float delta) {
			context.fill(0, 0, this.width, this.height, 0xA0000000);
			int winX = (this.width - BOX_W) / 2;
			int winY = (this.height - BOX_H) / 2;
			context.fill(winX, winY, winX + BOX_W, winY + BOX_H, 0xF51A1014);
			context.drawBorder(winX, winY, BOX_W, BOX_H, 0xFFFF5555);
			context.drawTextWithShadow(this.textRenderer, Text.literal("§c🗑 Delete Custom Preset?"), winX + 12, winY + 10, 0xFFFFFF);
			String line = "§7Remove \"§f" + this.presetName + "§7\" from your saved presets?";
			context.drawTextWithShadow(
				this.textRenderer,
				Language.getInstance().reorder(this.textRenderer.trimToWidth(Text.literal(line), BOX_W - 24)),
				winX + 12,
				winY + 32,
				0xDDDDDD
			);
			super.render(context, mouseX, mouseY, delta);
		}

		@Override
		public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
			if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
				this.close();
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
}
