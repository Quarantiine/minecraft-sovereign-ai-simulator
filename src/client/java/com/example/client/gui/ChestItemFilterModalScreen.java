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
 * Unblurred modal screen opened via {@code Cmd/Ctrl + Right-Click} on any storage container in
 * {@code BUILD -> BARRIER} mode (or from {@link BarrierOverviewModalScreen}) allowing the player
 * to configure which specific items minions are allowed to store inside that container.
 */
public class ChestItemFilterModalScreen extends Screen {

	public static final int WINDOW_WIDTH = 408;
	public static final int WINDOW_HEIGHT = 264;

	private static final int COLUMNS = 14;
	private static final int VISIBLE_ROWS = 5;
	private static final int SLOT_SIZE = 24;
	private static final int ICON_INSET = 4;
	private static final int SCROLLBAR_WIDTH = 6;

	public record ItemEntry(Identifier id, Item item, ItemStack stack, String displayName, String searchKey) {}

	private static List<ItemEntry> cachedAllItems = null;

	private final BlockPos targetPos;
	private final Screen parentScreen;
	private final Set<Identifier> selectedItems = new LinkedHashSet<>();

	private String searchQuery = "";
	private boolean selectedOnly = false;
	private final List<ItemEntry> filteredEntries = new ArrayList<>();

	private TextFieldWidget searchField;
	private ButtonWidget clearSearchBtn;
	private ButtonWidget selectedOnlyBtn;
	private ButtonWidget matchContentsBtn;
	private ButtonWidget clearFilterBtn;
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

		// Quick Category Preset Row
		int presetY = this.winY + 56;
		int px = this.winX + 12;
		String[] presetNames = { "Ores", "Stone", "Wood", "Tools", "Food", "Drops" };
		int[] presetWidths = { 58, 60, 58, 60, 58, 62 };
		for (int i = 0; i < presetNames.length; i++) {
			final String preset = presetNames[i];
			int pw = presetWidths[i];
			ButtonWidget presetBtn = ButtonWidget.builder(Text.literal("§e+ " + preset), b -> addPresetItems(preset))
				.dimensions(px, presetY, pw, 16)
				.tooltip(Tooltip.of(Text.literal("§eAdd " + preset + " Preset\n§7Adds common " + preset.toLowerCase(Locale.ROOT) + " items to this chest's allowlist.")))
				.build();
			this.addDrawableChild(presetBtn);
			px += pw + 5;
		}

		// Grid viewport geometry
		this.gridX = this.winX + 12;
		this.gridY = this.winY + 78;
		this.gridW = COLUMNS * SLOT_SIZE;
		this.gridH = VISIBLE_ROWS * SLOT_SIZE;

		// Footer buttons
		int footerY = this.winY + WINDOW_HEIGHT - 28;
		this.matchContentsBtn = ButtonWidget.builder(Text.literal("§b📦 Match Contents"), b -> triggerMatchContents())
			.dimensions(this.winX + 12, footerY, 118, 18)
			.tooltip(Tooltip.of(Text.literal(
				"§b📦 Match Chest Contents\n§7Reads what is currently inside this container on the server\n§7(including both halves of a double chest) and sets them as its filter.")))
			.build();
		this.addDrawableChild(this.matchContentsBtn);

		this.clearFilterBtn = ButtonWidget.builder(Text.literal("§c✖ Clear Filter"), b -> {
			this.selectedItems.clear();
			playClickSound(0.9F);
			applyFilter();
		})
			.dimensions(this.winX + 134, footerY, 92, 18)
			.tooltip(Tooltip.of(Text.literal("§cClear Allowed Items\n§7Clears all selections so clicking Apply restores Allow Any.")))
			.build();
		this.addDrawableChild(this.clearFilterBtn);

		this.applyBtn = ButtonWidget.builder(Text.literal("§a✔ Apply"), b -> saveAndClose())
			.dimensions(this.winX + WINDOW_WIDTH - 144, footerY, 68, 18)
			.build();
		this.addDrawableChild(this.applyBtn);

		this.cancelBtn = ButtonWidget.builder(Text.literal("Cancel"), b -> this.close())
			.dimensions(this.winX + WINDOW_WIDTH - 72, footerY, 60, 18)
			.build();
		this.addDrawableChild(this.cancelBtn);

		applyFilter();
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

	public static boolean matchesPreset(String preset, ItemEntry entry) {
		if (preset == null || entry == null || entry.id() == null) return false;
		Item item = entry.item();
		ItemStack stack = entry.stack();
		String path = entry.id().getPath().toLowerCase(Locale.ROOT);
		return switch (preset) {
			case "Ores" -> path.endsWith("_ore") || path.startsWith("raw_") || path.endsWith("_ingot")
				|| path.endsWith("_nugget") || path.equals("coal") || path.equals("charcoal")
				|| path.equals("diamond") || path.equals("emerald") || path.equals("lapis_lazuli")
				|| path.equals("redstone") || path.equals("quartz") || path.equals("amethyst_shard")
				|| path.equals("netherite_scrap") || path.equals("ancient_debris");
			case "Stone" -> (stack != null && (stack.isIn(ItemTags.STONE_CRAFTING_MATERIALS) || stack.isIn(ItemTags.STONE_BRICKS)))
				|| path.equals("stone") || path.equals("cobblestone") || path.equals("cobbled_deepslate")
				|| path.equals("deepslate") || path.equals("andesite") || path.equals("diorite")
				|| path.equals("granite") || path.equals("tuff") || path.equals("calcite")
				|| path.equals("sandstone") || path.equals("red_sandstone") || path.equals("smooth_stone")
				|| path.equals("netherrack") || path.equals("basalt") || path.equals("blackstone")
				|| path.equals("gravel") || path.equals("sand") || path.equals("red_sand") || path.equals("dirt");
			case "Wood" -> (stack != null && (stack.isIn(ItemTags.LOGS) || stack.isIn(ItemTags.PLANKS)
				|| stack.isIn(ItemTags.SAPLINGS) || stack.isIn(ItemTags.WOODEN_SLABS)
				|| stack.isIn(ItemTags.WOODEN_STAIRS) || stack.isIn(ItemTags.WOODEN_FENCES)
				|| stack.isIn(ItemTags.WOODEN_DOORS)))
				|| path.endsWith("_log") || path.endsWith("_wood") || path.endsWith("_planks")
				|| path.endsWith("_sapling") || path.equals("stick") || path.equals("bamboo") || path.equals("bamboo_block");
			case "Tools" -> (item != null && (item instanceof ToolItem || item instanceof ArmorItem))
				|| (stack != null && ModEquipmentCompat.isProtectedGear(stack))
				|| path.endsWith("_pickaxe") || path.endsWith("_axe") || path.endsWith("_shovel")
				|| path.endsWith("_hoe") || path.endsWith("_sword")
				|| path.equals("shears") || path.equals("flint_and_steel") || path.equals("bucket")
				|| path.equals("water_bucket") || path.equals("lava_bucket") || path.equals("fishing_rod");
			case "Food" -> (item != null && item.getComponents().contains(DataComponentTypes.FOOD))
				|| path.equals("bread") || path.equals("apple") || path.equals("golden_apple")
				|| path.equals("cooked_beef") || path.equals("cooked_porkchop") || path.equals("cooked_chicken")
				|| path.equals("wheat") || path.equals("wheat_seeds") || path.equals("beetroot_seeds")
				|| path.equals("pumpkin_seeds") || path.equals("melon_seeds") || path.equals("sugar_cane")
				|| path.equals("nether_wart") || path.equals("cocoa_beans");
			case "Drops" -> (stack != null && stack.isIn(ItemTags.WOOL))
				|| path.equals("rotten_flesh") || path.equals("bone") || path.equals("string")
				|| path.equals("spider_eye") || path.equals("gunpowder") || path.equals("ender_pearl")
				|| path.equals("slime_ball") || path.equals("blaze_rod") || path.equals("ghast_tear")
				|| path.equals("magma_cream") || path.equals("leather") || path.equals("feather")
				|| path.equals("ink_sac") || path.equals("glow_ink_sac") || path.equals("prismarine_shard")
				|| path.equals("prismarine_crystals") || path.equals("phantom_membrane") || path.endsWith("_wool");
			default -> false;
		};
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

		// Surface already-selected items first when no search text is typed so edits are immediate
		if (q.isEmpty() && !this.selectedOnly && !this.selectedItems.isEmpty()) {
			this.filteredEntries.sort((a, b) -> {
				boolean sa = this.selectedItems.contains(a.id());
				boolean sb = this.selectedItems.contains(b.id());
				if (sa != sb) return sa ? -1 : 1;
				return a.displayName().compareToIgnoreCase(b.displayName());
			});
		}

		if (this.selectedOnlyBtn != null) {
			this.selectedOnlyBtn.setMessage(getSelectedOnlyText());
		}
		clampScroll();
	}

	private int getTotalRows() {
		return (this.filteredEntries.size() + COLUMNS - 1) / COLUMNS;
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
		context.fill(this.winX + 1, this.winY + 1, this.winX + WINDOW_WIDTH - 1, this.winY + 26, 0xFF172130);

		String containerName = resolveContainerHeader();
		ProtectedStorageManager.StorageAccessMode accessMode = ClientProtectedStorageTracker.getAccessMode(this.targetPos);
		String modePill = switch (accessMode) {
			case LOCKED -> "§c🔒 Locked";
			case TAKE_ONLY -> "§6📥 Take-Only";
			case OPEN -> "§a🔓 Open";
		};
		String titleText = "§b⚙ Chest Filter: §f" + containerName + " §8[" + this.targetPos.toShortString() + "]";
		int titleMaxW = WINDOW_WIDTH - 138;
		context.drawTextWithShadow(
			this.textRenderer,
			net.minecraft.util.Language.getInstance().reorder(this.textRenderer.trimToWidth(Text.literal(titleText), titleMaxW)),
			this.winX + 10,
			this.winY + 6,
			0xFFFFFF
		);

		String countText = this.selectedItems.isEmpty()
			? "§aAllow Any"
			: ("§b" + this.selectedItems.size() + " Allowed");
		String rightStatus = modePill + " §8| " + countText;
		int rightW = this.textRenderer.getWidth(rightStatus);
		context.drawTextWithShadow(this.textRenderer, rightStatus, this.winX + WINDOW_WIDTH - rightW - 10, this.winY + 6, 0xFFFFFF);

		String hintLine = "§7Click items to allow storing into this chest (Access mode stays independent).";
		context.drawTextWithShadow(this.textRenderer, hintLine, this.winX + 12, this.winY + 20, 0x99AAB8);

		// Grid backing
		context.fill(this.gridX - 1, this.gridY - 1, this.gridX + this.gridW + 1, this.gridY + this.gridH + 1, 0xFF0B0E15);
		context.drawBorder(this.gridX - 1, this.gridY - 1, this.gridW + 2, this.gridH + 2, 0xFF283548);

		int firstRow = (int) Math.floor(this.scrollOffset);
		ItemEntry hoveredEntry = null;

		for (int row = 0; row < VISIBLE_ROWS; row++) {
			int dataRow = firstRow + row;
			for (int col = 0; col < COLUMNS; col++) {
				int idx = dataRow * COLUMNS + col;
				if (idx >= this.filteredEntries.size()) break;

				ItemEntry entry = this.filteredEntries.get(idx);
				int sx = this.gridX + col * SLOT_SIZE;
				int sy = this.gridY + row * SLOT_SIZE;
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
			int ew = this.textRenderer.getWidth(emptyMsg);
			context.drawTextWithShadow(this.textRenderer, emptyMsg, this.gridX + (this.gridW - ew) / 2, this.gridY + this.gridH / 2 - 4, 0xAAAAAA);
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
		String footerInfo = this.selectedItems.isEmpty()
			? "§aMode: Allow Any Item §8(Unfiltered — accepts overflow deposits)"
			: ("§bMode: Whitelist (" + this.selectedItems.size() + "/" + ProtectedStorageManager.MAX_FILTER_ITEMS_PER_CONTAINER + ") §8— Priority deposit target for matching items");
		context.drawTextWithShadow(this.textRenderer, footerInfo, this.winX + 12, this.gridY + this.gridH + 8, 0xD0D8E8);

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
				int idx = ((int) Math.floor(this.scrollOffset) + row) * COLUMNS + col;
				if (idx >= 0 && idx < this.filteredEntries.size()) {
					ItemEntry entry = this.filteredEntries.get(idx);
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
					if (this.selectedOnly) {
						applyFilter();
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
