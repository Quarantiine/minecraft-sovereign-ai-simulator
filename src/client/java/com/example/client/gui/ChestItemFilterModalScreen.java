package com.example.client.gui;

import com.example.barrier.ProtectedStorageManager;
import com.example.client.network.ModClientNetworking;
import com.example.client.renderer.ClientProtectedStorageTracker;
import com.example.entity.custom.ModEquipmentCompat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.block.BlockState;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.enums.ChestType;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.ArmorItem;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.ToolItem;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import org.lwjgl.glfw.GLFW;

/**
 * Unblurred modal screen opened via {@code Cmd/Ctrl + Left-Click} on any storage container in
 * {@code BUILD -> BARRIER} mode (or from {@link BarrierOverviewModalScreen}) allowing the player
 * to configure which specific items minions are allowed to store inside that container.
 */
public class ChestItemFilterModalScreen extends Screen {

	public static final int WINDOW_WIDTH = 408;
	public static final int WINDOW_HEIGHT = 284;

	private static final int COLUMNS = 14;
	private static final int VISIBLE_ROWS = 5;
	private static final int SLOT_SIZE = 24;
	private static final int ICON_INSET = 4;
	private static final int SCROLLBAR_WIDTH = 6;
	private static final int CUSTOM_PRESETS_PER_PAGE = 2;

	public record ItemEntry(Identifier id, Item item, ItemStack stack, String displayName, String searchKey) {}

	/** Visual grid row: either a full-width world section header or up to {@link #COLUMNS} item slots. */
	public record DisplayRow(boolean isHeader, String headerLabel, int accentColor, List<ItemEntry> items) {}

	private static final Set<String> NETHER_ITEM_EXACT_PATHS = Set.of(
		"netherrack", "nether_bricks", "nether_brick", "nether_brick_fence", "nether_brick_slab",
		"nether_brick_stairs", "nether_brick_wall", "chiseled_nether_bricks", "cracked_nether_bricks",
		"red_nether_bricks", "red_nether_brick_slab", "red_nether_brick_stairs", "red_nether_brick_wall",
		"nether_gold_ore", "nether_quartz_ore", "quartz", "quartz_block", "quartz_bricks", "quartz_pillar",
		"quartz_slab", "quartz_stairs", "chiseled_quartz_block", "smooth_quartz", "smooth_quartz_slab",
		"smooth_quartz_stairs", "nether_sprouts", "nether_star", "nether_wart", "nether_wart_block",
		"soul_sand", "soul_soil", "soul_torch", "soul_lantern", "soul_campfire",
		"basalt", "polished_basalt", "smooth_basalt",
		"blackstone", "blackstone_slab", "blackstone_stairs", "blackstone_wall",
		"polished_blackstone", "polished_blackstone_bricks", "polished_blackstone_brick_slab",
		"polished_blackstone_brick_stairs", "polished_blackstone_brick_wall", "polished_blackstone_button",
		"polished_blackstone_pressure_plate", "polished_blackstone_slab", "polished_blackstone_stairs",
		"polished_blackstone_wall", "chiseled_polished_blackstone", "cracked_polished_blackstone_bricks",
		"gilded_blackstone", "glowstone", "glowstone_dust", "shroomlight",
		"magma_block", "magma_cream", "blaze_rod", "blaze_powder", "ghast_tear",
		"ancient_debris", "netherite_scrap", "netherite_ingot", "netherite_block",
		"netherite_upgrade_smithing_template", "respawn_anchor", "lodestone",
		"weeping_vines", "twisting_vines", "crimson_fungus", "warped_fungus",
		"warped_fungus_on_a_stick", "warped_wart_block", "crimson_roots", "warped_roots",
		"music_disc_pigstep", "snout_armor_trim_smithing_template", "rib_armor_trim_smithing_template",
		"piglin_head", "piglin_banner_pattern", "piglin_spawn_egg", "piglin_brute_spawn_egg",
		"hoglin_spawn_egg", "zoglin_spawn_egg", "zombified_piglin_spawn_egg",
		"blaze_spawn_egg", "ghast_spawn_egg", "magma_cube_spawn_egg", "strider_spawn_egg",
		"wither_skeleton_skull", "wither_skeleton_spawn_egg", "wither_rose"
	);

	private static final Set<String> END_ITEM_EXACT_PATHS = Set.of(
		"end_stone", "end_stone_bricks", "end_stone_brick_slab", "end_stone_brick_stairs", "end_stone_brick_wall",
		"end_rod", "end_crystal", "ender_pearl", "ender_eye", "ender_chest",
		"purpur_block", "purpur_pillar", "purpur_slab", "purpur_stairs",
		"chorus_plant", "chorus_flower", "chorus_fruit", "popped_chorus_fruit",
		"shulker_shell", "shulker_box", "shulker_spawn_egg",
		"enderman_spawn_egg", "endermite_spawn_egg", "ender_dragon_spawn_egg",
		"dragon_egg", "dragon_head", "dragon_breath", "elytra",
		"spire_armor_trim_smithing_template"
	);

	/**
	 * Classifies an item ID into its primary world section ({@code Overworld}, {@code The Nether},
	 * {@code The End}, or {@code Modded / Other}), matching {@link MinionTargetFilterModalScreen}.
	 */
	public static MinionTargetFilterModalScreen.WorldSection classifyWorldSection(Identifier id) {
		if (id == null || !"minecraft".equals(id.getNamespace())) {
			return MinionTargetFilterModalScreen.WorldSection.OTHER;
		}
		String path = id.getPath();
		if (path == null) {
			return MinionTargetFilterModalScreen.WorldSection.OVERWORLD;
		}
		if (END_ITEM_EXACT_PATHS.contains(path) || path.endsWith("_shulker_box")) {
			return MinionTargetFilterModalScreen.WorldSection.END;
		}
		if (NETHER_ITEM_EXACT_PATHS.contains(path)
			|| path.startsWith("crimson_")
			|| path.startsWith("warped_")
			|| path.startsWith("netherite_")
			|| path.startsWith("polished_blackstone")
			|| path.startsWith("red_nether_brick")) {
			return MinionTargetFilterModalScreen.WorldSection.NETHER;
		}
		return MinionTargetFilterModalScreen.WorldSection.OVERWORLD;
	}

	/**
	 * Builds ordered visual grid rows grouped by world section ({@code Overworld}, {@code The Nether},
	 * {@code The End}, {@code Modded / Other}), optionally pinning currently selected items at the top.
	 */
	public static List<DisplayRow> buildDisplayRows(
		List<ItemEntry> entries,
		Set<Identifier> selectedItems,
		boolean pinSelectedFirst
	) {
		List<DisplayRow> rows = new ArrayList<>();
		if (entries == null || entries.isEmpty()) {
			return rows;
		}

		List<ItemEntry> pinned = new ArrayList<>();
		List<ItemEntry> overworld = new ArrayList<>();
		List<ItemEntry> nether = new ArrayList<>();
		List<ItemEntry> end = new ArrayList<>();
		List<ItemEntry> other = new ArrayList<>();

		for (ItemEntry entry : entries) {
			if (pinSelectedFirst && selectedItems != null && selectedItems.contains(entry.id())) {
				pinned.add(entry);
				continue;
			}
			switch (classifyWorldSection(entry.id())) {
				case NETHER -> nether.add(entry);
				case END -> end.add(entry);
				case OTHER -> other.add(entry);
				default -> overworld.add(entry);
			}
		}

		if (!pinned.isEmpty()) {
			appendSectionRows(rows, "§b✔ Selected", 0xFF0E7490, pinned);
		}
		appendSectionRows(rows, MinionTargetFilterModalScreen.WorldSection.OVERWORLD, overworld);
		appendSectionRows(rows, MinionTargetFilterModalScreen.WorldSection.NETHER, nether);
		appendSectionRows(rows, MinionTargetFilterModalScreen.WorldSection.END, end);
		appendSectionRows(rows, MinionTargetFilterModalScreen.WorldSection.OTHER, other);
		return rows;
	}

	private static void appendSectionRows(
		List<DisplayRow> out,
		MinionTargetFilterModalScreen.WorldSection section,
		List<ItemEntry> items
	) {
		appendSectionRows(out, section.styledHeader(), section.accentColor(), items);
	}

	private static void appendSectionRows(List<DisplayRow> out, String label, int accentColor, List<ItemEntry> items) {
		if (items.isEmpty()) {
			return;
		}
		out.add(new DisplayRow(true, label + " §8(" + items.size() + ")", accentColor, List.of()));
		for (int i = 0; i < items.size(); i += COLUMNS) {
			out.add(new DisplayRow(false, "", 0, items.subList(i, Math.min(items.size(), i + COLUMNS))));
		}
	}

	private static List<ItemEntry> cachedAllItems = null;

	private final BlockPos targetPos;
	private final Screen parentScreen;
	private final Set<Identifier> selectedItems = new LinkedHashSet<>();

	private String searchQuery = "";
	private boolean selectedOnly = false;
	private final List<ItemEntry> filteredEntries = new ArrayList<>();
	private final List<DisplayRow> displayRows = new ArrayList<>();

	private TextFieldWidget searchField;
	private ButtonWidget clearSearchBtn;
	private ButtonWidget selectedOnlyBtn;
	private ButtonWidget savePresetBtn;
	private ButtonWidget searchPresetsBtn;
	private ButtonWidget customPrevBtn;
	private ButtonWidget customNextBtn;
	private final List<ButtonWidget> customApplyButtons = new ArrayList<>();
	private final List<ButtonWidget> customDeleteButtons = new ArrayList<>();
	private int customPresetPage = 0;
	private String transientNotice = null;
	private long transientNoticeUntilMs = 0L;
	private ButtonWidget matchContentsBtn;
	private ButtonWidget clearFilterBtn;
	private ButtonWidget drainBtn;
	private ButtonWidget applyBtn;
	private ButtonWidget cancelBtn;

	private int winX;
	private int winY;
	private int gridX;
	private int gridY;
	private int gridW;
	private int gridH;

	private double scrollOffset = 0.0D;
	private boolean draggingScrollbar = false;

	public ChestItemFilterModalScreen(BlockPos targetPos, Screen parentScreen) {
		super(Text.literal("Chest Item Filter"));
		this.targetPos = targetPos != null ? targetPos.toImmutable() : BlockPos.ORIGIN;
		this.parentScreen = parentScreen;
		initItemCache();
		loadInitialSelection();
	}

	private void loadInitialSelection() {
		this.selectedItems.clear();
		net.minecraft.world.World world = (this.client != null) ? this.client.world : net.minecraft.client.MinecraftClient.getInstance().world;
		this.selectedItems.addAll(ClientProtectedStorageTracker.getAllowedItems(world, this.targetPos));
	}

	/**
	 * Called by {@link ModClientNetworking} when {@code SyncProtectedStoragePayload} arrives while this screen is open
	 * (for example, right after clicking {@code Match Contents} so server-side contents immediately populate checkboxes).
	 */
	public void onStorageSyncUpdated() {
		loadInitialSelection();
		applyFilter();
		updateDrainButton();
	}

	/**
	 * Populates checkbox selections from a read-only server Match Chest query without saving or
	 * applying changes until the player explicitly clicks Apply.
	 */
	public void onMatchedContentsPreview(BlockPos syncedPos, List<Identifier> matchedItems) {
		if (syncedPos != null && !this.targetPos.equals(syncedPos)) {
			return;
		}
		if (matchedItems == null || matchedItems.isEmpty()) {
			this.transientNotice = "§e⚠ Container is empty — put items inside or pick manually";
			this.transientNoticeUntilMs = System.currentTimeMillis() + 3500L;
			return;
		}
		this.selectedItems.clear();
		for (Identifier id : matchedItems) {
			if (id != null && this.selectedItems.size() < ProtectedStorageManager.MAX_FILTER_ITEMS_PER_CONTAINER) {
				this.selectedItems.add(id);
			}
		}
		this.transientNotice = "§b📦 Matched " + this.selectedItems.size() + " item(s) — click ✔ Apply to save";
		this.transientNoticeUntilMs = System.currentTimeMillis() + 4000L;
		this.scrollOffset = 0.0D;
		applyFilter();
	}

	/**
	 * Called by {@link ChestPresetTitleModalScreen} right after saving/updating a custom preset
	 * so it immediately appears at Slot 1 of the Custom Presets bar without losing selections.
	 */
	public void onCustomPresetSaved(String savedName) {
		this.customPresetPage = 0;
		this.transientNotice = "§a✔ Saved preset \"§f" + savedName + "§a\"";
		this.transientNoticeUntilMs = System.currentTimeMillis() + 3500L;
		updateCustomPresetWidgets();
	}

	/**
	 * Called when a saved custom preset is deleted from the confirmation modal or Shift+Click.
	 */
	public void onCustomPresetDeleted() {
		this.transientNotice = "§e🗑 Deleted custom preset";
		this.transientNoticeUntilMs = System.currentTimeMillis() + 3000L;
		updateCustomPresetWidgets();
	}

	private static void initItemCache() {
		if (cachedAllItems != null) return;
		List<ItemEntry> entries = new ArrayList<>();
		for (Item item : Registries.ITEM) {
			if (item == null || item == Items.AIR) continue;
			Identifier id = Registries.ITEM.getId(item);
			if (id == null) continue;
			ItemStack stack = new ItemStack(item);
			if (stack.isEmpty()) continue;
			String name = item.getName().getString();
			String searchKey = (name + " " + id + " " + id.getPath().replace('_', ' ')).toLowerCase(Locale.ROOT);
			entries.add(new ItemEntry(id, item, stack, name, searchKey));
		}
		entries.sort(Comparator.comparing(e -> e.displayName().toLowerCase(Locale.ROOT)));
		cachedAllItems = entries;
	}

	@Override
	protected void init() {
		super.init();
		this.winX = (this.width - WINDOW_WIDTH) / 2;
		this.winY = (this.height - WINDOW_HEIGHT) / 2;

		// Search field + clear + Selected Only toggle
		int searchY = this.winY + 34;
		this.searchField = new TextFieldWidget(
			this.textRenderer,
			this.winX + 12,
			searchY,
			254,
			18,
			Text.literal("Search items")
		);
		this.searchField.setMaxLength(64);
		this.searchField.setPlaceholder(Text.literal("§8Search any item, block, ore, tool, or mod..."));
		this.searchField.setText(this.searchQuery);
		this.searchField.setChangedListener(q -> {
			this.searchQuery = q != null ? q : "";
			this.scrollOffset = 0.0D;
			applyFilter();
		});
		this.addSelectableChild(this.searchField);
		this.setFocused(this.searchField);

		this.clearSearchBtn = ButtonWidget.builder(Text.literal("§7✕"), b -> {
			if (this.searchField != null) {
				this.searchField.setText("");
			}
		})
			.dimensions(this.winX + 270, searchY, 18, 18)
			.tooltip(Tooltip.of(Text.literal("Clear Search")))
			.build();
		this.addDrawableChild(this.clearSearchBtn);

		this.selectedOnlyBtn = ButtonWidget.builder(getSelectedOnlyText(), b -> {
			this.selectedOnly = !this.selectedOnly;
			this.scrollOffset = 0.0D;
			b.setMessage(getSelectedOnlyText());
			applyFilter();
		})
			.dimensions(this.winX + 292, searchY, 104, 18)
			.tooltip(Tooltip.of(Text.literal("Show only currently allowed items in the grid")))
			.build();
		this.addDrawableChild(this.selectedOnlyBtn);

		// Quick Category Preset Row (5 accurate presets aligned across 384px workspace)
		int presetY = this.winY + 56;
		int px = this.winX + 12;
		String[] presetNames = { "Ores", "Stone", "Wood", "Tools", "Food" };
		int presetW = 72;
		int presetGap = 6;
		for (String preset : presetNames) {
			ButtonWidget presetBtn = ButtonWidget.builder(Text.literal("§e+ " + preset), b -> addPresetItems(preset))
				.dimensions(px, presetY, presetW, 16)
				.tooltip(Tooltip.of(Text.literal("§eAdd " + preset + " Preset\n§7Adds " + preset.toLowerCase(Locale.ROOT) + " items to this chest's allowlist.")))
				.build();
			this.addDrawableChild(presetBtn);
			px += presetW + presetGap;
		}

		// Custom User Presets Bar (Row 3)
		int customY = this.winY + 75;
		this.customApplyButtons.clear();
		this.customDeleteButtons.clear();

		this.savePresetBtn = ButtonWidget.builder(Text.literal("§b💾 Save"), b -> openSavePresetModal())
			.dimensions(this.winX + 12, customY, 66, 16)
			.build();
		this.addDrawableChild(this.savePresetBtn);

		this.searchPresetsBtn = ButtonWidget.builder(Text.literal("§b🔍 Presets"), b -> openSearchPresetsModal())
			.dimensions(this.winX + 82, customY, 72, 16)
			.tooltip(Tooltip.of(Text.literal("§b🔍 Search Saved Presets\n§7Search, preview, apply, or delete saved custom presets.")))
			.build();
		this.addDrawableChild(this.searchPresetsBtn);

		this.customPrevBtn = ButtonWidget.builder(Text.literal("◀"), b -> {
			if (this.customPresetPage > 0) {
				this.customPresetPage--;
				updateCustomPresetWidgets();
			}
		})
			.dimensions(this.winX + 158, customY, 15, 16)
			.tooltip(Tooltip.of(Text.literal("Previous Custom Presets")))
			.build();
		this.addDrawableChild(this.customPrevBtn);

		int[] slotX = { this.winX + 176, this.winX + 279 };
		for (int i = 0; i < CUSTOM_PRESETS_PER_PAGE; i++) {
			final int slot = i;
			ButtonWidget applyPresetBtn = ButtonWidget.builder(Text.empty(), b -> applyCustomPresetSlot(slot))
				.dimensions(slotX[i], customY, 84, 16)
				.build();
			ButtonWidget delPresetBtn = ButtonWidget.builder(Text.literal("§c✕"), b -> deleteCustomPresetSlot(slot))
				.dimensions(slotX[i] + 85, customY, 15, 16)
				.build();
			this.customApplyButtons.add(applyPresetBtn);
			this.customDeleteButtons.add(delPresetBtn);
			this.addDrawableChild(applyPresetBtn);
			this.addDrawableChild(delPresetBtn);
		}

		this.customNextBtn = ButtonWidget.builder(Text.literal("▶"), b -> {
			List<ClientChestPresetManager.ChestPreset> allCustom = ClientChestPresetManager.getPresets();
			int totalPages = Math.max(1, (allCustom.size() + CUSTOM_PRESETS_PER_PAGE - 1) / CUSTOM_PRESETS_PER_PAGE);
			if (this.customPresetPage + 1 < totalPages) {
				this.customPresetPage++;
				updateCustomPresetWidgets();
			}
		})
			.dimensions(this.winX + 382, customY, 14, 16)
			.tooltip(Tooltip.of(Text.literal("Next Custom Presets")))
			.build();
		this.addDrawableChild(this.customNextBtn);

		// Grid viewport geometry
		this.gridX = this.winX + 12;
		this.gridY = this.winY + 96;
		this.gridW = COLUMNS * SLOT_SIZE;
		this.gridH = VISIBLE_ROWS * SLOT_SIZE;

		// Footer buttons (384px workspace: 104 + 4 + 72 + 4 + 76 + 4 + 62 + 4 + 54 = 384)
		int footerY = this.winY + WINDOW_HEIGHT - 28;
		this.matchContentsBtn = ButtonWidget.builder(Text.literal("§b📦 Match Chest"), b -> triggerMatchContents())
			.dimensions(this.winX + 12, footerY, 104, 18)
			.tooltip(Tooltip.of(Text.literal(
				"§b📦 Match Chest Contents\n§7Loads items currently inside this container into your\n§7selection preview (not saved until you click ✔ Apply).")))
			.build();
		this.addDrawableChild(this.matchContentsBtn);

		this.clearFilterBtn = ButtonWidget.builder(Text.literal("§c✖ Clear"), b -> {
			this.selectedItems.clear();
			playClickSound(0.9F);
			applyFilter();
		})
			.dimensions(this.winX + 120, footerY, 72, 18)
			.tooltip(Tooltip.of(Text.literal("§cClear Allowed Items\n§7Clears all selections so clicking Apply restores Allow Any.")))
			.build();
		this.addDrawableChild(this.clearFilterBtn);

		this.drainBtn = ButtonWidget.builder(Text.literal("§7🪣 Drain"), b -> toggleDrain())
			.dimensions(this.winX + 196, footerY, 76, 18)
			.build();
		this.addDrawableChild(this.drainBtn);

		this.applyBtn = ButtonWidget.builder(Text.literal("§a✔ Apply"), b -> saveAndClose())
			.dimensions(this.winX + 276, footerY, 62, 18)
			.build();
		this.addDrawableChild(this.applyBtn);

		this.cancelBtn = ButtonWidget.builder(Text.literal("Cancel"), b -> this.close())
			.dimensions(this.winX + 342, footerY, 54, 18)
			.build();
		this.addDrawableChild(this.cancelBtn);

		applyFilter();
		updateCustomPresetWidgets();
		updateDrainButton();
	}

	private void openSavePresetModal() {
		if (this.client == null || this.selectedItems.isEmpty()) {
			return;
		}
		this.client.setScreen(new ChestPresetTitleModalScreen(this, this.selectedItems));
	}

	private void openSearchPresetsModal() {
		if (this.client == null) {
			return;
		}
		this.client.setScreen(new ChestPresetSearchModalScreen(this));
	}

	private ClientChestPresetManager.ChestPreset getVisibleCustomPreset(int slot) {
		List<ClientChestPresetManager.ChestPreset> all = ClientChestPresetManager.getPresets();
		int idx = this.customPresetPage * CUSTOM_PRESETS_PER_PAGE + slot;
		return (idx >= 0 && idx < all.size()) ? all.get(idx) : null;
	}

	private void applyCustomPresetSlot(int slot) {
		applyCustomPreset(getVisibleCustomPreset(slot));
	}

	/**
	 * Returns an immutable snapshot of the currently selected allowlist items (for child modals such
	 * as {@link ChestPresetSearchModalScreen} to display Applied preset badges accurately).
	 */
	public Set<Identifier> getSelectedItemsSnapshot() {
		return java.util.Collections.unmodifiableSet(new LinkedHashSet<>(this.selectedItems));
	}

	/**
	 * Merges a saved custom preset into this screen's current item selection and displays feedback.
	 */
	public void applyCustomPreset(ClientChestPresetManager.ChestPreset preset) {
		if (preset == null) return;
		int[] counts = ClientChestPresetManager.mergePresetIntoSelection(preset, this.selectedItems);
		int added = counts[0];
		int missing = counts[1];
		int capped = counts[2];
		playClickSound(added > 0 ? 1.3F : 0.9F);
		if (missing > 0) {
			this.transientNotice = "§e+ " + preset.name() + ": added " + added + " (" + missing + " missing mod item(s) skipped)";
		} else if (capped > 0) {
			this.transientNotice = "§e+ " + preset.name() + ": 256-item cap reached (" + capped + " skipped)";
		} else {
			this.transientNotice = "§b★ Applied \"" + preset.name() + "\" (" + preset.items().size() + " items)";
		}
		this.transientNoticeUntilMs = System.currentTimeMillis() + 3500L;
		applyFilter();
	}

	private void deleteCustomPresetSlot(int slot) {
		ClientChestPresetManager.ChestPreset preset = getVisibleCustomPreset(slot);
		if (preset == null || this.client == null) return;
		if (hasShiftDown()) {
			ClientChestPresetManager.deletePreset(preset.name());
			playClickSound(0.85F);
			onCustomPresetDeleted();
		} else {
			this.client.setScreen(new ChestPresetTitleModalScreen.DeleteConfirmScreen(this, preset.name()));
		}
	}

	private void updateCustomPresetWidgets() {
		if (this.savePresetBtn != null) {
			boolean canSave = !this.selectedItems.isEmpty();
			this.savePresetBtn.active = canSave;
			this.savePresetBtn.setTooltip(Tooltip.of(Text.literal(
				canSave
					? "§b💾 Save Custom Preset\n§7Save your §e" + this.selectedItems.size() + "§7 selected item(s) under a custom title."
					: "§7Select 1 or more items below first to save as a custom preset."
			)));
		}

		List<ClientChestPresetManager.ChestPreset> all = ClientChestPresetManager.getPresets();
		if (this.searchPresetsBtn != null) {
			boolean hasAny = !all.isEmpty();
			this.searchPresetsBtn.active = hasAny;
			this.searchPresetsBtn.setTooltip(Tooltip.of(Text.literal(
				hasAny
					? "§b🔍 Search Saved Presets (" + all.size() + ")\n§7Search by preset title or included item name."
					: "§7No saved custom presets yet — pick items & click Save first."
			)));
		}
		int totalPages = Math.max(1, (all.size() + CUSTOM_PRESETS_PER_PAGE - 1) / CUSTOM_PRESETS_PER_PAGE);
		if (this.customPresetPage >= totalPages) {
			this.customPresetPage = totalPages - 1;
		}
		if (this.customPresetPage < 0) {
			this.customPresetPage = 0;
		}

		boolean showPager = all.size() > CUSTOM_PRESETS_PER_PAGE;
		if (this.customPrevBtn != null) {
			this.customPrevBtn.visible = showPager;
			this.customPrevBtn.active = this.customPresetPage > 0;
		}
		if (this.customNextBtn != null) {
			this.customNextBtn.visible = showPager;
			this.customNextBtn.active = (this.customPresetPage + 1) < totalPages;
		}

		for (int slot = 0; slot < CUSTOM_PRESETS_PER_PAGE; slot++) {
			ButtonWidget applyBtnWidget = slot < this.customApplyButtons.size() ? this.customApplyButtons.get(slot) : null;
			ButtonWidget delBtnWidget = slot < this.customDeleteButtons.size() ? this.customDeleteButtons.get(slot) : null;
			ClientChestPresetManager.ChestPreset preset = getVisibleCustomPreset(slot);
			if (applyBtnWidget != null && delBtnWidget != null) {
				if (preset == null) {
					applyBtnWidget.visible = false;
					delBtnWidget.visible = false;
				} else {
					applyBtnWidget.visible = true;
					delBtnWidget.visible = true;
					String countBadge = " §8(" + preset.items().size() + ")";
					int maxLabelW = Math.max(24, applyBtnWidget.getWidth() - 16 - this.textRenderer.getWidth(countBadge));
					String trimmed = this.textRenderer.trimToWidth(preset.name(), maxLabelW);
					if (!trimmed.equals(preset.name())) {
						trimmed = trimmed + "…";
					}
					applyBtnWidget.setMessage(Text.literal("§d★ " + trimmed + countBadge));
					applyBtnWidget.setTooltip(Tooltip.of(Text.literal(buildCustomPresetTooltip(preset))));
					delBtnWidget.setTooltip(Tooltip.of(Text.literal(
						"§c✕ Delete Preset \"" + preset.name() + "\"\n§7Click to confirm §8(Shift+Click: delete immediately)"
					)));
				}
			}
		}
	}

	static String buildCustomPresetTooltip(ClientChestPresetManager.ChestPreset preset) {
		StringBuilder sb = new StringBuilder("§d★ " + preset.name() + " §8(" + preset.items().size() + " items)\n§7Click to add items:");
		int shown = 0;
		for (Identifier id : preset.items()) {
			if (shown >= 5) {
				sb.append("\n§8  + ").append(preset.items().size() - shown).append(" more...");
				break;
			}
			String name;
			try {
				name = Registries.ITEM.containsId(id) ? Registries.ITEM.get(id).getName().getString() : (id.toString() + " (Unloaded)");
			} catch (Throwable ignored) {
				name = id.toString();
			}
			sb.append("\n§7  • ").append(name);
			shown++;
		}
		return sb.toString();
	}

	private Text getSelectedOnlyText() {
		return Text.literal(this.selectedOnly ? "§b✔ Allowed (" + this.selectedItems.size() + ")" : "§7Filter: All");
	}

	private void addPresetItems(String preset) {
		initItemCache();
		int added = 0;
		for (ItemEntry entry : cachedAllItems) {
			if (this.selectedItems.size() >= ProtectedStorageManager.MAX_FILTER_ITEMS_PER_CONTAINER) {
				break;
			}
			if (matchesPreset(preset, entry) && this.selectedItems.add(entry.id())) {
				added++;
			}
		}
		playClickSound(added > 0 ? 1.3F : 0.85F);
		applyFilter();
	}

	private static final Set<String> ORE_EXACT_PATHS = Set.of(
		"coal", "charcoal",
		"raw_iron", "raw_copper", "raw_gold",
		"raw_iron_block", "raw_copper_block", "raw_gold_block",
		"iron_ingot", "copper_ingot", "gold_ingot", "netherite_ingot", "netherite_scrap",
		"iron_nugget", "gold_nugget",
		"diamond", "emerald", "lapis_lazuli", "redstone", "quartz", "amethyst_shard",
		"ancient_debris", "gilded_blackstone",
		"coal_block", "iron_block", "copper_block", "gold_block",
		"diamond_block", "emerald_block", "lapis_block", "redstone_block",
		"netherite_block", "quartz_block", "amethyst_block"
	);

	private static final Set<String> STONE_FAMILY_BASES = Set.of(
		"stone", "smooth_stone", "cobblestone", "mossy_cobblestone",
		"stone_brick", "mossy_stone_brick", "cracked_stone_brick", "chiseled_stone_brick",
		"granite", "polished_granite",
		"diorite", "polished_diorite",
		"andesite", "polished_andesite",
		"deepslate", "cobbled_deepslate", "polished_deepslate", "deepslate_brick", "cracked_deepslate_brick",
		"deepslate_tile", "cracked_deepslate_tile", "chiseled_deepslate",
		"tuff", "chiseled_tuff", "polished_tuff", "tuff_brick", "chiseled_tuff_brick",
		"calcite", "dripstone_block", "pointed_dripstone",
		"sandstone", "chiseled_sandstone", "cut_sandstone", "smooth_sandstone",
		"red_sandstone", "chiseled_red_sandstone", "cut_red_sandstone", "smooth_red_sandstone",
		"basalt", "polished_basalt", "smooth_basalt",
		"blackstone", "polished_blackstone", "chiseled_polished_blackstone",
		"polished_blackstone_brick", "cracked_polished_blackstone_brick", "gilded_blackstone",
		"netherrack", "nether_brick", "cracked_nether_brick", "chiseled_nether_brick", "red_nether_brick",
		"end_stone", "end_stone_brick",
		"obsidian", "crying_obsidian",
		"prismarine", "prismarine_brick", "dark_prismarine",
		"purpur_block", "purpur_pillar", "purpur_slab", "purpur_stairs"
	);

	private static final String[] WOOD_TYPE_PREFIXES = {
		"oak_", "spruce_", "birch_", "jungle_", "acacia_", "dark_oak_",
		"mangrove_", "cherry_", "bamboo_", "crimson_", "warped_"
	};

	private static final String[] WOOD_BLOCK_SUFFIXES = {
		"_log", "_wood", "_stem", "_hyphae", "_planks", "_slab", "_stairs",
		"_fence", "_fence_gate", "_door", "_trapdoor", "_pressure_plate", "_button",
		"_sign", "_hanging_sign", "_sapling", "_boat", "_chest_boat", "_raft", "_chest_raft"
	};

	private static final Set<String> WOOD_EXACT_PATHS = Set.of(
		"stick", "bamboo", "bamboo_block", "stripped_bamboo_block",
		"bamboo_mosaic", "bamboo_mosaic_slab", "bamboo_mosaic_stairs",
		"mangrove_propagule", "azalea", "flowering_azalea"
	);

	private static final Set<String> TOOL_EXACT_PATHS = Set.of(
		"shears", "flint_and_steel", "fishing_rod", "brush", "spyglass",
		"compass", "recovery_compass", "clock", "lead", "name_tag",
		"bucket", "water_bucket", "lava_bucket", "powder_snow_bucket", "milk_bucket",
		"carrot_on_a_stick", "warped_fungus_on_a_stick", "bundle"
	);

	private static final Set<String> FOOD_EXCLUDED_PATHS = Set.of(
		"rotten_flesh", "spider_eye", "poisonous_potato", "pufferfish", "ominous_bottle"
	);

	private static final Set<String> FOOD_EXACT_PATHS = Set.of(
		"apple", "baked_potato", "beef", "beetroot", "beetroot_soup", "bread", "cake",
		"carrot", "chicken", "chorus_fruit", "cod", "cooked_beef", "cooked_chicken",
		"cooked_cod", "cooked_mutton", "cooked_porkchop", "cooked_rabbit", "cooked_salmon",
		"cookie", "dried_kelp", "enchanted_golden_apple", "glow_berries", "golden_apple",
		"golden_carrot", "honey_bottle", "melon_slice", "mushroom_stew", "mutton",
		"porkchop", "potato", "pumpkin_pie", "rabbit", "rabbit_stew", "salmon",
		"suspicious_stew", "sweet_berries", "tropical_fish"
	);

	public static boolean matchesPreset(String preset, ItemEntry entry) {
		if (preset == null || entry == null || entry.id() == null) return false;
		Item item = entry.item();
		ItemStack stack = entry.stack();
		String path = entry.id().getPath().toLowerCase(Locale.ROOT);
		boolean isEdibleComponent = item != null && item.getComponents().contains(DataComponentTypes.FOOD);
		return switch (preset) {
			case "Ores" -> ORE_EXACT_PATHS.contains(path)
				|| path.endsWith("_ore")
				|| path.endsWith("_ingot")
				|| path.endsWith("_nugget")
				|| (path.startsWith("raw_") && !isEdibleComponent);
			case "Stone" -> matchesStonePreset(path, stack);
			case "Wood" -> matchesWoodPreset(path, stack);
			case "Tools" -> matchesToolsPreset(path, item, stack);
			case "Food" -> !FOOD_EXCLUDED_PATHS.contains(path)
				&& (isEdibleComponent || FOOD_EXACT_PATHS.contains(path));
			default -> false;
		};
	}

	private static boolean matchesStonePreset(String path, ItemStack stack) {
		if (path.startsWith("infested_")
			|| path.endsWith("_ore")
			|| path.endsWith("_pickaxe")
			|| path.endsWith("_axe")
			|| path.endsWith("_shovel")
			|| path.endsWith("_hoe")
			|| path.endsWith("_sword")
			|| path.equals("nether_brick")
			|| path.equals("stonecutter")
			|| path.equals("grindstone")
			|| path.equals("lodestone")
			|| path.equals("redstone")
			|| path.startsWith("redstone_")
			|| path.startsWith("glowstone")) {
			return false;
		}
		if (stack != null && (stack.isIn(ItemTags.STONE_CRAFTING_MATERIALS) || stack.isIn(ItemTags.STONE_BRICKS))) {
			return true;
		}
		String stem = path;
		for (String suf : new String[] { "_pressure_plate", "_stairs", "_slab", "_wall", "_fence", "_button" }) {
			if (path.endsWith(suf)) {
				stem = path.substring(0, path.length() - suf.length());
				break;
			}
		}
		if (STONE_FAMILY_BASES.contains(stem)) {
			return true;
		}
		// Vanilla plural block names (stone_bricks, deepslate_bricks, deepslate_tiles, nether_bricks, etc.)
		if (stem.endsWith("s") && STONE_FAMILY_BASES.contains(stem.substring(0, stem.length() - 1))) {
			return true;
		}
		return false;
	}

	private static boolean matchesWoodPreset(String path, ItemStack stack) {
		if (path.equals("petrified_oak_slab")
			|| path.equals("warped_wart_block")
			|| path.equals("carrot_on_a_stick")
			|| path.equals("warped_fungus_on_a_stick")) {
			return false;
		}
		if (WOOD_EXACT_PATHS.contains(path)) {
			return true;
		}
		if (stack != null && (stack.isIn(ItemTags.LOGS) || stack.isIn(ItemTags.PLANKS)
			|| stack.isIn(ItemTags.SAPLINGS) || stack.isIn(ItemTags.WOODEN_SLABS)
			|| stack.isIn(ItemTags.WOODEN_STAIRS) || stack.isIn(ItemTags.WOODEN_FENCES)
			|| stack.isIn(ItemTags.FENCE_GATES) || stack.isIn(ItemTags.WOODEN_DOORS)
			|| stack.isIn(ItemTags.WOODEN_TRAPDOORS) || stack.isIn(ItemTags.WOODEN_PRESSURE_PLATES)
			|| stack.isIn(ItemTags.WOODEN_BUTTONS) || stack.isIn(ItemTags.SIGNS)
			|| stack.isIn(ItemTags.HANGING_SIGNS) || stack.isIn(ItemTags.BOATS))) {
			return true;
		}
		String base = path.startsWith("stripped_") ? path.substring("stripped_".length()) : path;
		for (String prefix : WOOD_TYPE_PREFIXES) {
			if (base.startsWith(prefix)) {
				for (String suffix : WOOD_BLOCK_SUFFIXES) {
					if (base.endsWith(suffix)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	private static boolean matchesToolsPreset(String path, Item item, ItemStack stack) {
		if (item instanceof net.minecraft.item.ArmorItem
			|| item instanceof net.minecraft.item.SwordItem
			|| item instanceof net.minecraft.item.BowItem
			|| item instanceof net.minecraft.item.CrossbowItem
			|| item instanceof net.minecraft.item.ShieldItem
			|| item instanceof net.minecraft.item.TridentItem
			|| item instanceof net.minecraft.item.MaceItem
			|| path.endsWith("_sword")) {
			return false;
		}
		if (TOOL_EXACT_PATHS.contains(path)
			|| path.endsWith("_pickaxe")
			|| path.endsWith("_axe")
			|| path.endsWith("_shovel")
			|| path.endsWith("_hoe")) {
			return true;
		}
		if (item instanceof net.minecraft.item.MiningToolItem) {
			return true;
		}
		if (stack != null && (stack.isIn(ItemTags.PICKAXES) || stack.isIn(ItemTags.AXES)
			|| stack.isIn(ItemTags.SHOVELS) || stack.isIn(ItemTags.HOES)
			|| ModEquipmentCompat.isMiningTool(stack))) {
			return true;
		}
		return false;
	}

	private void applyFilter() {
		this.filteredEntries.clear();
		String q = this.searchQuery == null ? "" : this.searchQuery.trim().toLowerCase(Locale.ROOT);
		String[] tokens = q.isEmpty() ? new String[0] : q.split("\\s+");

		for (ItemEntry entry : cachedAllItems) {
			if (this.selectedOnly && !this.selectedItems.contains(entry.id())) {
				continue;
			}
			boolean match = true;
			for (String tok : tokens) {
				if (!tok.isEmpty() && !entry.searchKey().contains(tok)) {
					match = false;
					break;
				}
			}
			if (match) {
				this.filteredEntries.add(entry);
			}
		}

		// Group items cleanly by World section (Overworld, The Nether, The End, Modded / Other),
		// surfacing already-selected items in a pinned group at the top when no search query is active.
		boolean pinSelected = q.isEmpty() && !this.selectedOnly && !this.selectedItems.isEmpty();
		this.displayRows.clear();
		this.displayRows.addAll(buildDisplayRows(this.filteredEntries, this.selectedItems, pinSelected));

		if (this.selectedOnlyBtn != null) {
			this.selectedOnlyBtn.setMessage(getSelectedOnlyText());
		}
		if (this.savePresetBtn != null) {
			updateCustomPresetWidgets();
		}
		updateDrainButton();
		clampScroll();
	}

	private void toggleDrain() {
		if (this.client == null || this.client.world == null) return;
		if (!ClientProtectedStorageTracker.isDrainEligible(this.client.world, this.targetPos)) {
			updateDrainButton();
			return;
		}
		List<BlockPos> targets = ProtectedStorageManager.resolveContainerPositions(this.client.world, this.targetPos);
		boolean nextEnabled = ClientProtectedStorageTracker.toggleDrainOptimistic(this.client.world, targets);
		ModClientNetworking.sendToggleDrainStorage(this.targetPos);
		playClickSound(nextEnabled ? 1.2F : 0.9F);
		this.transientNotice = nextEnabled
			? "§e🪣 Drain ON — Organize will empty this chest into matching chests"
			: "§7🪣 Drain OFF";
		this.transientNoticeUntilMs = System.currentTimeMillis() + 3000L;
		updateDrainButton();
	}

	private void updateDrainButton() {
		if (this.drainBtn == null) return;
		net.minecraft.world.World world = this.client != null ? this.client.world : null;
		ProtectedStorageManager.StorageAccessMode mode = ClientProtectedStorageTracker.getAccessMode(world, this.targetPos);
		if (mode == ProtectedStorageManager.StorageAccessMode.LOCKED) {
			this.drainBtn.active = false;
			this.drainBtn.setMessage(Text.literal("§8🪣 Drain"));
			this.drainBtn.setTooltip(Tooltip.of(Text.literal("§cLocked chests cannot be drained.\n§7Switch chest mode to Open or Take-Only first.")));
			return;
		}
		boolean enabled = ClientProtectedStorageTracker.isDrainEnabled(world, this.targetPos);
		this.drainBtn.active = true;
		this.drainBtn.setMessage(Text.literal(enabled ? "§e✔ Drain ON" : "§7🪣 Drain"));
		if (enabled) {
			this.drainBtn.setTooltip(Tooltip.of(Text.literal(
				"§e✔ Drain ON\n§7When you click Organize in Barrier Manage, minions empty\n§7this chest into matching Filtered or non-Drain Open chests.\n§8Click to turn OFF.")));
		} else {
			this.drainBtn.setTooltip(Tooltip.of(Text.literal(
				"§7Drain OFF\n§7Mark this Open, Filtered, or Take-Only chest to be emptied\n§7into matching Filtered or Open chests during Organize.")));
		}
	}

	private int getTotalRows() {
		return this.displayRows.size();
	}

	private double getMaxScrollRows() {
		return Math.max(0, getTotalRows() - VISIBLE_ROWS);
	}

	private void clampScroll() {
		double max = getMaxScrollRows();
		if (this.scrollOffset < 0.0D) this.scrollOffset = 0.0D;
		if (this.scrollOffset > max) this.scrollOffset = max;
	}

	private void triggerMatchContents() {
		playClickSound(1.2F);
		ModClientNetworking.sendSetStorageFilter(this.targetPos, List.of(), true);
	}

	private void saveAndClose() {
		List<Identifier> finalList = new ArrayList<>(this.selectedItems);
		if (this.client != null && this.client.world != null) {
			List<BlockPos> group = ProtectedStorageManager.resolveContainerPositions(this.client.world, this.targetPos);
			ClientProtectedStorageTracker.setOptimisticItemFilter(group, finalList);
		}
		ModClientNetworking.sendSetStorageFilter(this.targetPos, finalList, false);
		playClickSound(1.3F);
		this.close();
	}

	private void playClickSound(float pitch) {
		if (this.client != null) {
			this.client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK, pitch));
		}
	}

	private String resolveContainerHeader() {
		if (this.client == null || this.client.world == null) {
			return "Storage Container";
		}
		BlockState state = this.client.world.getBlockState(this.targetPos);
		String base = state.getBlock().getName().getString();
		boolean isDouble = state.getBlock() instanceof ChestBlock
			&& state.contains(ChestBlock.CHEST_TYPE)
			&& state.get(ChestBlock.CHEST_TYPE) != ChestType.SINGLE;
		return BarrierOverviewModalScreen.formatContainerLabel(base, isDouble);
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		context.fill(0, 0, this.width, this.height, 0x88000000);

		// Obsidian panel + cyan border
		context.fill(this.winX, this.winY, this.winX + WINDOW_WIDTH, this.winY + WINDOW_HEIGHT, 0xF210141E);
		context.drawBorder(this.winX, this.winY, WINDOW_WIDTH, WINDOW_HEIGHT, 0xFF00BCD4);
		context.fill(this.winX + 1, this.winY + 1, this.winX + WINDOW_WIDTH - 1, this.winY + 29, 0xFF172130);

		String containerName = resolveContainerHeader();
		net.minecraft.world.World world = this.client != null ? this.client.world : null;
		ProtectedStorageManager.StorageAccessMode accessMode = ClientProtectedStorageTracker.getAccessMode(world, this.targetPos);
		boolean drainOn = ClientProtectedStorageTracker.isDrainEnabled(world, this.targetPos);
		String modePill = switch (accessMode) {
			case LOCKED -> "§c🔒 Locked";
			case TAKE_ONLY -> "§6📥 Take-Only";
			case OPEN -> "§a🔓 Open";
		};
		String countText = this.selectedItems.isEmpty()
			? (drainOn ? "§e🪣 Drain" : "§aAllow Any")
			: ("§b" + this.selectedItems.size() + " Allowed" + (drainOn ? " §8• §e🪣 Drain" : ""));
		String rightStatus = modePill + " §8| " + countText;
		int rightW = this.textRenderer.getWidth(rightStatus);
		context.drawTextWithShadow(this.textRenderer, rightStatus, this.winX + WINDOW_WIDTH - rightW - 10, this.winY + 5, 0xFFFFFF);

		String titleText = "§b⚙ Chest Filter: §f" + containerName + " §8[" + this.targetPos.toShortString() + "]";
		int titleMaxW = Math.max(60, WINDOW_WIDTH - rightW - 26);
		context.drawTextWithShadow(
			this.textRenderer,
			net.minecraft.util.Language.getInstance().reorder(this.textRenderer.trimToWidth(Text.literal(titleText), titleMaxW)),
			this.winX + 10,
			this.winY + 5,
			0xFFFFFF
		);

		String hintLine;
		if (accessMode != ProtectedStorageManager.StorageAccessMode.OPEN && !this.selectedItems.isEmpty()) {
			hintLine = drainOn
				? "§aApply auto-opens this chest (Open Green) and keeps Drain ON."
				: "§aApply auto-opens this chest (Open Green).";
		} else if (drainOn && !this.selectedItems.isEmpty()) {
			hintLine = "§e🪣 Drain ON: keeps filter for deposits; Organize empties this chest.";
		} else if (drainOn) {
			hintLine = "§e🪣 Drain ON: Organize empties this chest into matching chests.";
		} else {
			hintLine = "§7Click items to allow storing here (Apply auto-opens chests).";
		}
		context.drawTextWithShadow(
			this.textRenderer,
			net.minecraft.util.Language.getInstance().reorder(this.textRenderer.trimToWidth(Text.literal(hintLine), WINDOW_WIDTH - 24)),
			this.winX + 12,
			this.winY + 17,
			0x99AAB8
		);

		if (ClientChestPresetManager.getPresets().isEmpty()) {
			context.drawTextWithShadow(
				this.textRenderer,
				net.minecraft.util.Language.getInstance().reorder(
					this.textRenderer.trimToWidth(Text.literal("§8No custom presets yet — pick items & click Save"), WINDOW_WIDTH - 172)
				),
				this.winX + 160,
				this.winY + 79,
				0x8899AA
			);
		}

		// Grid backing
		context.fill(this.gridX - 1, this.gridY - 1, this.gridX + this.gridW + 1, this.gridY + this.gridH + 1, 0xFF0B0E15);
		context.drawBorder(this.gridX - 1, this.gridY - 1, this.gridW + 2, this.gridH + 2, 0xFF283548);

		int firstRow = (int) Math.floor(this.scrollOffset);
		ItemEntry hoveredEntry = null;

		for (int row = 0; row < VISIBLE_ROWS; row++) {
			int dataRow = firstRow + row;
			if (dataRow < 0 || dataRow >= this.displayRows.size()) break;

			DisplayRow displayRow = this.displayRows.get(dataRow);
			int rowY = this.gridY + row * SLOT_SIZE;
			if (displayRow.isHeader()) {
				int accent = displayRow.accentColor();
				int tint = (0x33 << 24) | (accent & 0x00FFFFFF);
				context.fill(this.gridX + 1, rowY + 3, this.gridX + this.gridW - 1, rowY + SLOT_SIZE - 3, tint);
				context.fill(this.gridX + 1, rowY + 3, this.gridX + 4, rowY + SLOT_SIZE - 3, accent);
				context.drawTextWithShadow(
					this.textRenderer,
					net.minecraft.util.Language.getInstance().reorder(
						this.textRenderer.trimToWidth(Text.literal(displayRow.headerLabel()), this.gridW - 16)
					),
					this.gridX + 9,
					rowY + 8,
					0xFFFFFF
				);
				continue;
			}

			List<ItemEntry> rowItems = displayRow.items();
			for (int col = 0; col < rowItems.size(); col++) {
				ItemEntry entry = rowItems.get(col);
				int sx = this.gridX + col * SLOT_SIZE;
				int sy = rowY;
				boolean selected = this.selectedItems.contains(entry.id());
				boolean hovered = mouseX >= sx && mouseX < sx + SLOT_SIZE && mouseY >= sy && mouseY < sy + SLOT_SIZE;

				int bg = selected ? (hovered ? 0xFF1A4B56 : 0xFF133842) : (hovered ? 0xFF273244 : 0xFF161C28);
				context.fill(sx + 1, sy + 1, sx + SLOT_SIZE - 1, sy + SLOT_SIZE - 1, bg);
				if (selected) {
					context.drawBorder(sx + 1, sy + 1, SLOT_SIZE - 2, SLOT_SIZE - 2, 0xFF22D3EE);
				} else if (hovered) {
					context.drawBorder(sx + 1, sy + 1, SLOT_SIZE - 2, SLOT_SIZE - 2, 0xFF94A3B8);
				}

				context.drawItem(entry.stack(), sx + ICON_INSET, sy + ICON_INSET);
				if (selected) {
					context.fill(sx + SLOT_SIZE - 6, sy + 2, sx + SLOT_SIZE - 2, sy + 6, 0xFF34D399);
				}
				if (hovered) {
					hoveredEntry = entry;
				}
			}
		}

		if (this.filteredEntries.isEmpty()) {
			String emptyMsg = this.selectedOnly
				? "§7No items selected yet (Allow Any). Click items or presets to filter."
				: "§7No items match \"" + this.searchQuery + "\".";
			net.minecraft.text.OrderedText clippedEmpty = net.minecraft.util.Language.getInstance().reorder(
				this.textRenderer.trimToWidth(Text.literal(emptyMsg), this.gridW - 16)
			);
			int ew = this.textRenderer.getWidth(clippedEmpty);
			context.drawTextWithShadow(this.textRenderer, clippedEmpty, this.gridX + (this.gridW - ew) / 2, this.gridY + this.gridH / 2 - 4, 0xAAAAAA);
		}

		// Scrollbar
		int sbX = this.gridX + this.gridW + 4;
		context.fill(sbX, this.gridY, sbX + SCROLLBAR_WIDTH, this.gridY + this.gridH, 0xFF171E2A);
		double maxScroll = getMaxScrollRows();
		if (maxScroll > 0.0D) {
			int thumbH = Math.max(18, (int) ((double) VISIBLE_ROWS / (double) getTotalRows() * this.gridH));
			int thumbY = this.gridY + (int) ((this.scrollOffset / maxScroll) * (this.gridH - thumbH));
			context.fill(sbX, thumbY, sbX + SCROLLBAR_WIDTH, thumbY + thumbH, this.draggingScrollbar ? 0xFF38BDF8 : 0xFF00BCD4);
		}

		// Live status line above footer
		String footerInfo;
		if (this.transientNotice != null && System.currentTimeMillis() < this.transientNoticeUntilMs) {
			footerInfo = this.transientNotice;
		} else {
			footerInfo = this.selectedItems.isEmpty()
				? "§aMode: Allow Any Item §8(Unfiltered — accepts overflow deposits)"
				: ("§bMode: Allowlist (" + this.selectedItems.size() + "/" + ProtectedStorageManager.MAX_FILTER_ITEMS_PER_CONTAINER + ") §8— Priority deposit target for matching items");
		}
		context.drawTextWithShadow(
			this.textRenderer,
			net.minecraft.util.Language.getInstance().reorder(this.textRenderer.trimToWidth(Text.literal(footerInfo), WINDOW_WIDTH - 24)),
			this.winX + 12,
			this.gridY + this.gridH + 8,
			0xD0D8E8
		);

		if (this.searchField != null) {
			this.searchField.render(context, mouseX, mouseY, delta);
		}
		super.render(context, mouseX, mouseY, delta);

		if (hoveredEntry != null) {
			boolean selected = this.selectedItems.contains(hoveredEntry.id());
			List<Text> tip = List.of(
				Text.literal((selected ? "§a✔ " : "§f") + hoveredEntry.displayName()),
				Text.literal("§8" + hoveredEntry.id()),
				Text.literal(selected ? "§cClick to remove from allowlist" : "§bClick to allow in this chest")
			);
			context.drawTooltip(this.textRenderer, tip, mouseX, mouseY);
		}
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (this.searchField != null && this.searchField.mouseClicked(mouseX, mouseY, button)) {
			this.setFocused(this.searchField);
			return true;
		}
		if (button == 0) {
			int sbX = this.gridX + this.gridW + 4;
			if (mouseX >= sbX - 2 && mouseX <= sbX + SCROLLBAR_WIDTH + 2 && mouseY >= this.gridY && mouseY <= this.gridY + this.gridH) {
				this.draggingScrollbar = true;
				updateScrollFromMouseY(mouseY);
				return true;
			}
			if (mouseX >= this.gridX && mouseX < this.gridX + this.gridW && mouseY >= this.gridY && mouseY < this.gridY + this.gridH) {
				int col = (int) ((mouseX - this.gridX) / SLOT_SIZE);
				int row = (int) ((mouseY - this.gridY) / SLOT_SIZE);
				int dataRow = (int) Math.floor(this.scrollOffset) + row;
				if (dataRow >= 0 && dataRow < this.displayRows.size()) {
					DisplayRow displayRow = this.displayRows.get(dataRow);
					if (!displayRow.isHeader() && col >= 0 && col < displayRow.items().size()) {
						ItemEntry entry = displayRow.items().get(col);
						if (this.selectedItems.contains(entry.id())) {
							this.selectedItems.remove(entry.id());
							playClickSound(0.9F);
						} else if (this.selectedItems.size() < ProtectedStorageManager.MAX_FILTER_ITEMS_PER_CONTAINER) {
							this.selectedItems.add(entry.id());
							playClickSound(1.25F);
						}
						if (this.selectedOnlyBtn != null) {
							this.selectedOnlyBtn.setMessage(getSelectedOnlyText());
						}
						if (this.savePresetBtn != null) {
							updateCustomPresetWidgets();
						}
						if (this.selectedOnly) {
							applyFilter();
						}
						return true;
					}
					return true;
				}
			}
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
		if (this.draggingScrollbar && button == 0) {
			updateScrollFromMouseY(mouseY);
			return true;
		}
		return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		if (this.draggingScrollbar && button == 0) {
			this.draggingScrollbar = false;
			return true;
		}
		return super.mouseReleased(mouseX, mouseY, button);
	}

	private void updateScrollFromMouseY(double mouseY) {
		double max = getMaxScrollRows();
		if (max <= 0.0D) return;
		double ratio = (mouseY - this.gridY) / (double) this.gridH;
		this.scrollOffset = Math.max(0.0D, Math.min(max, ratio * max));
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		double max = getMaxScrollRows();
		if (max > 0.0D) {
			this.scrollOffset = Math.max(0.0D, Math.min(max, this.scrollOffset - verticalAmount * 2.0D));
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			this.close();
			return true;
		}
		if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
			saveAndClose();
			return true;
		}
		if (this.searchField != null && this.searchField.isFocused()) {
			if (this.searchField.keyPressed(keyCode, scanCode, modifiers)) {
				return true;
			}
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
		// Suppress background blur so players keep clear view of surrounding chests and base
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
