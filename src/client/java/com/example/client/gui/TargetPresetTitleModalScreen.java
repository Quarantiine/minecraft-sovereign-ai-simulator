package com.example.client.gui;

import com.example.targeting.TargetFilterPresetManager;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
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
 * Unblurred modal prompting the player to enter a required custom title when saving
 * the currently selected mob target filter as a reusable preset ({@link TargetFilterPresetManager}).
 */
public class TargetPresetTitleModalScreen extends Screen {

	private static final int WINDOW_WIDTH = 264;
	private static final int WINDOW_HEIGHT = 114;
	public static final int MAX_PRESET_NAME_LENGTH = 32;

	private final MinionTargetFilterModalScreen parentScreen;
	private final Set<Identifier> allowedIdsSnapshot;
	private final List<Identifier> candidateIdsSnapshot;

	private TextFieldWidget nameField;
	private ButtonWidget saveBtn;
	private ButtonWidget cancelBtn;
	private String currentInput = "";
	private String titleConflict = null;
	private String selectionConflict = null;

	public TargetPresetTitleModalScreen(
		MinionTargetFilterModalScreen parentScreen,
		Collection<Identifier> allowedIds,
		List<Identifier> candidateIds
	) {
		super(Text.literal("Save Target Filter Preset"));
		this.parentScreen = parentScreen;
		this.allowedIdsSnapshot = allowedIds != null ? Set.copyOf(new LinkedHashSet<>(allowedIds)) : Set.of();
		this.candidateIdsSnapshot = candidateIds != null ? List.copyOf(candidateIds) : List.of();
	}

	/** Pure validation helper returning a conflict preset title if the title or mob selection already exists. */
	public static Optional<String> validatePresetTitle(
		String rawTitle,
		Set<Identifier> allowedIds,
		List<Identifier> candidateIds
	) {
		String trimmed = normalizeTitle(rawTitle);
		if (trimmed.isEmpty()) {
			return Optional.empty();
		}
		return TargetFilterPresetManager.getInstance().findDuplicateTitleOrSelection(
			trimmed,
			allowedIds != null ? allowedIds : Set.of(),
			candidateIds != null ? candidateIds : List.of()
		);
	}

	/** Pure title normalizer: strips formatting/control chars, trims, collapses whitespace, and caps length at {@link #MAX_PRESET_NAME_LENGTH}. */
	public static String normalizeTitle(String rawTitle) {
		if (rawTitle == null) {
			return "";
		}
		String stripped = rawTitle.replaceAll("§.", "").replaceAll("[\\p{Cntrl}]", "");
		String collapsed = stripped.trim().replaceAll("\\s+", " ");
		if (collapsed.length() > MAX_PRESET_NAME_LENGTH) {
			collapsed = collapsed.substring(0, MAX_PRESET_NAME_LENGTH).trim();
		}
		return collapsed;
	}

	/** Pure check returning true if {@code rawTitle} matches an existing user or built-in preset title (case-insensitive). */
	private static Optional<String> findTitleConflict(
		String normalizedTitle,
		List<Identifier> candidateIds
	) {
		if (normalizedTitle == null || normalizedTitle.isEmpty()) {
			return Optional.empty();
		}
		TargetFilterPresetManager manager = TargetFilterPresetManager.getInstance();
		for (var existing : manager.getUserPresets()) {
			if (existing.title().trim().replaceAll("\\s+", " ").equalsIgnoreCase(normalizedTitle)) {
				return Optional.of(existing.title());
			}
		}
		for (var builtIn : TargetFilterPresetManager.getBuiltInPresets(candidateIds != null ? candidateIds : List.of())) {
			if (builtIn.title().trim().replaceAll("\\s+", " ").equalsIgnoreCase(normalizedTitle)) {
				return Optional.of(builtIn.title());
			}
		}
		return Optional.empty();
	}

	/** Pure check returning an existing preset title if the exact mob selection is already saved. */
	private static Optional<String> findSelectionConflict(
		Set<Identifier> allowedIds,
		List<Identifier> candidateIds
	) {
		Set<Identifier> normalized = allowedIds != null ? Set.copyOf(allowedIds) : Set.of();
		TargetFilterPresetManager manager = TargetFilterPresetManager.getInstance();
		for (var existing : manager.getUserPresets()) {
			if (existing.allowedIds().equals(normalized)) {
				return Optional.of(existing.title());
			}
		}
		for (var builtIn : TargetFilterPresetManager.getBuiltInPresets(candidateIds != null ? candidateIds : List.of())) {
			if (builtIn.allowedIds().equals(normalized)) {
				return Optional.of(builtIn.title());
			}
		}
		return Optional.empty();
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
		this.nameField.setMaxLength(MAX_PRESET_NAME_LENGTH);
		this.nameField.setPlaceholder(Text.literal("§8e.g., Night Patrol, Nether Sweep..."));
		this.nameField.setText(this.currentInput);
		this.nameField.setChangedListener(text -> {
			this.currentInput = text != null ? text : "";
			refreshValidationState();
		});
		this.addSelectableChild(this.nameField);
		this.setFocused(this.nameField);
		this.nameField.setFocused(true);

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
		String norm = normalizeTitle(this.currentInput);
		this.selectionConflict = findSelectionConflict(this.allowedIdsSnapshot, this.candidateIdsSnapshot).orElse(null);
		this.titleConflict = findTitleConflict(norm, this.candidateIdsSnapshot).orElse(null);

		boolean valid = !norm.isEmpty() && this.selectionConflict == null && this.titleConflict == null;
		if (this.saveBtn != null) {
			this.saveBtn.active = valid;
		}
	}

	private void handleSave() {
		String norm = normalizeTitle(this.currentInput);
		if (norm.isEmpty()) {
			playBass();
			refreshValidationState();
			return;
		}
		Optional<String> selDup = findSelectionConflict(this.allowedIdsSnapshot, this.candidateIdsSnapshot);
		Optional<String> titleDup = findTitleConflict(norm, this.candidateIdsSnapshot);
		if (selDup.isPresent() || titleDup.isPresent()) {
			this.selectionConflict = selDup.orElse(null);
			this.titleConflict = titleDup.orElse(null);
			playBass();
			refreshValidationState();
			return;
		}
		TargetFilterPresetManager manager = TargetFilterPresetManager.getInstance();
		int beforeCount = manager.getUserPresets().size();
		if (this.parentScreen != null) {
			this.parentScreen.saveCurrentAsPreset(norm);
		} else {
			manager.trySaveUniquePreset(norm, this.allowedIdsSnapshot, this.candidateIdsSnapshot);
		}
		if (manager.getUserPresets().size() > beforeCount) {
			playChime();
			this.close();
		} else {
			playBass();
			refreshValidationState();
		}
	}

	private void playChime() {
		if (this.client != null) {
			this.client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 1.3F));
		}
	}

	private void playBass() {
		if (this.client != null) {
			this.client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.7F));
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
		context.drawBorder(winX, winY, WINDOW_WIDTH, WINDOW_HEIGHT, 0xFFDAA520);
		context.fill(winX + 1, winY + 1, winX + WINDOW_WIDTH - 1, winY + 24, 0xFF172130);

		context.drawTextWithShadow(
			this.textRenderer,
			Text.literal("§6💾 Save Target Preset"),
			winX + 10,
			winY + 7,
			0xFFFFFF
		);

		String countText = "§e" + this.allowedIdsSnapshot.size() + " mob" + (this.allowedIdsSnapshot.size() == 1 ? "" : "s");
		int countW = this.textRenderer.getWidth(countText);
		context.drawTextWithShadow(this.textRenderer, countText, winX + WINDOW_WIDTH - countW - 10, winY + 7, 0xFFD700);

		context.drawTextWithShadow(this.textRenderer, "§7Preset Title (required):", winX + 12, winY + 27, 0xCCCCCC);

		if (this.nameField != null) {
			this.nameField.render(context, mouseX, mouseY, delta);
		}

		String norm = normalizeTitle(this.currentInput);
		String statusLine;
		if (this.selectionConflict != null) {
			statusLine = "§cSelection matches \"" + this.selectionConflict + "\" — change mobs.";
		} else if (this.titleConflict != null) {
			statusLine = "§cTitle already used by \"" + this.titleConflict + "\".";
		} else if (norm.isEmpty()) {
			statusLine = "§7Enter a required title (up to " + MAX_PRESET_NAME_LENGTH + " chars).";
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
}
