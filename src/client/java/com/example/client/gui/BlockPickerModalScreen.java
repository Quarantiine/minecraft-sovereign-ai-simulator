package com.example.client.gui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.block.Block;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

/**
 * Dedicated modal screen allowing the player to pick a valid placeable replacement block.
 *
 * Strict Guardrail:
 * Only items that are {@link BlockItem} and non-air blocks can be selected.
 * Non-block items (weapons, tools, armor, food, raw materials) are strictly filtered out.
 */
public class BlockPickerModalScreen extends Screen {

	public static final int WINDOW_WIDTH = 380;
	public static final int WINDOW_HEIGHT = 256;

	private static final int COLUMNS = 9;
	private static final int SLOT_SIZE = 24;
	private static final int ICON_INSET = 4;
	private static final int SCROLLBAR_WIDTH = 6;
	private static final int MAX_RECENT_BLOCKS = 10;

	public enum CategoryFilter {
		ALL("All"),
		BLOCKS("Blocks"),
		PLANTS_AND_ITEMS("Plants & Items");

		private final String label;

		CategoryFilter(String label) {
			this.label = label;
		}

		public String label() {
			return this.label;
		}
	}

	public record BlockEntry(
		Identifier id,
		Block block,
		Item item,
		ItemStack stack,
		String searchKey,
		boolean plantOrSurfaceItem,
		String surfaceHint
	) {}

	private static List<BlockEntry> cachedSurvivalBlocks = null;
	private static List<BlockEntry> cachedCreativeBlocks = null;
	private static final List<Identifier> RECENT_PICKED_BLOCKS = new ArrayList<>();

	private final Screen parentScreen;
	private final Consumer<Identifier> onSelectCallback;
	private final boolean areaMode;

	private TextFieldWidget searchField;
	private String searchQuery = "";
	private CategoryFilter activeCategory = CategoryFilter.ALL;
	private final List<BlockEntry> filteredEntries = new ArrayList<>();

	private ButtonWidget catAllBtn;
	private ButtonWidget catBlocksBtn;
	private ButtonWidget catPlantsBtn;
	private ButtonWidget cancelButton;

	private int winX;
	private int winY;
	private int gridX;
	private int gridY;
	private int gridW;
	private int gridH;

	private int recentX;
	private int recentY;
	private int recentW;
	private int recentH;

	private double scrollOffset = 0.0D;
	private boolean draggingScrollbar = false;

	public BlockPickerModalScreen(Screen parentScreen, Consumer<Identifier> onSelectCallback) {
		this(parentScreen, onSelectCallback, false);
	}

	public BlockPickerModalScreen(Screen parentScreen, Consumer<Identifier> onSelectCallback, boolean areaMode) {
		super(Text.literal(areaMode ? "Select Fill Block or Item" : "Select Replacement Block"));
		this.parentScreen = parentScreen;
		this.onSelectCallback = onSelectCallback;
		this.areaMode = areaMode;
		initBlockCache();
	}

	private static boolean isCreativeModeActive() {
		try {
			net.minecraft.client.MinecraftClient mc = net.minecraft.client.MinecraftClient.getInstance();
			return mc != null && mc.player != null && mc.player.isCreative();
		} catch (Throwable ignored) {
			return false;
		}
	}

	private boolean shouldShowCreativeBlocks() {
		return this.areaMode && isCreativeModeActive();
	}

	private static void initBlockCache() {
		if (cachedSurvivalBlocks != null && cachedCreativeBlocks != null) {
			return;
		}
		List<BlockEntry> survivalList = new ArrayList<>();
		List<BlockEntry> creativeList = new ArrayList<>();
		if (Registries.BLOCK != null && Registries.ITEM != null) {
			for (Block block : Registries.BLOCK) {
				if (block == null || block.getDefaultState().isAir()
						|| com.example.blueprint.BlueprintBlock.isAreaPickerHiddenInternalVariant(block)) {
					continue;
				}
				Identifier id = Registries.BLOCK.getId(block);
				if (id == null) continue;

				Item item = block.asItem();
				ItemStack stack;
				String name;

				if (block == net.minecraft.block.Blocks.FARMLAND) {
					item = net.minecraft.item.Items.DIRT;
					stack = new ItemStack(net.minecraft.item.Items.DIRT);
					name = "Farmland (Tilled Dirt)";
				} else if (block == net.minecraft.block.Blocks.DIRT_PATH) {
					item = net.minecraft.item.Items.DIRT;
					stack = new ItemStack(net.minecraft.item.Items.DIRT);
					name = "Dirt Path (Flattened Dirt)";
				} else if (block == net.minecraft.block.Blocks.WATER) {
					item = net.minecraft.item.Items.WATER_BUCKET;
					stack = new ItemStack(net.minecraft.item.Items.WATER_BUCKET);
					name = "Water (Water Bucket)";
				} else if (block == net.minecraft.block.Blocks.LAVA) {
					item = net.minecraft.item.Items.LAVA_BUCKET;
					stack = new ItemStack(net.minecraft.item.Items.LAVA_BUCKET);
					name = "Lava (Lava Bucket)";
				} else if (block == net.minecraft.block.Blocks.POWDER_SNOW) {
					item = net.minecraft.item.Items.POWDER_SNOW_BUCKET;
					stack = new ItemStack(net.minecraft.item.Items.POWDER_SNOW_BUCKET);
					name = "Powder Snow (Powder Snow Bucket)";
				} else if (block instanceof net.minecraft.block.FluidBlock
						&& block.getDefaultState().getFluidState().isStill()
						&& block.getDefaultState().getFluidState().getFluid().getBucketItem() != net.minecraft.item.Items.AIR) {
					item = block.getDefaultState().getFluidState().getFluid().getBucketItem();
					stack = new ItemStack(item);
					name = block.getName().getString() + " (" + item.getName().getString() + ")";
				} else if (block == net.minecraft.block.Blocks.TRIPWIRE) {
					item = net.minecraft.item.Items.STRING;
					stack = new ItemStack(net.minecraft.item.Items.STRING);
					name = "Tripwire (String)";
				} else if (item instanceof BlockItem blockItem && !blockItem.getBlock().getDefaultState().isAir()) {
					stack = new ItemStack(item);
					String bName = block.getName().getString();
					String iName = item.getName().getString();
					name = bName.equalsIgnoreCase(iName) ? iName : (bName + " (" + iName + ")");
				} else {
					Item resolved = com.example.blueprint.BlueprintBlock.of(block.getDefaultState()).getRequiredItem();
					if (resolved == null || resolved == net.minecraft.item.Items.AIR) {
						continue;
					}
					item = resolved;
					stack = new ItemStack(item);
					String bName = block.getName().getString();
					String iName = item.getName().getString();
					name = bName.equalsIgnoreCase(iName) ? iName : (bName + " (" + iName + ")");
				}
				if (stack.isEmpty()) continue;

				boolean plantOrSurface = com.example.blueprint.BlueprintBlock.isPlantOrSurfaceRestrictedBlock(block);
				String surfaceHint = com.example.blueprint.BlueprintBlock.describeSurfaceRequirement(block);
				String searchKey = (id.toString() + " " + name + " " + block.getName().getString() + " " + item.getName().getString()
					+ (plantOrSurface ? " plant flora crop seed item" : "")
					+ (surfaceHint != null ? " " + surfaceHint : "")).toLowerCase(Locale.ROOT);
				BlockEntry entry = new BlockEntry(id, block, item, stack, searchKey, plantOrSurface, surfaceHint);
				creativeList.add(entry);
				if (!(block instanceof net.minecraft.block.InfestedBlock)
					&& com.example.blueprint.BlueprintBlock.isSurvivalPlaceableBlock(block)) {
					survivalList.add(entry);
				}
			}
			survivalList.sort((a, b) -> a.stack().getName().getString().compareToIgnoreCase(b.stack().getName().getString()));
			creativeList.sort((a, b) -> a.stack().getName().getString().compareToIgnoreCase(b.stack().getName().getString()));
		}
		cachedSurvivalBlocks = Collections.unmodifiableList(survivalList);
		cachedCreativeBlocks = Collections.unmodifiableList(creativeList);
	}

	@Override
	protected void init() {
		super.init();

		this.winX = (this.width - WINDOW_WIDTH) / 2;
		this.winY = (this.height - WINDOW_HEIGHT) / 2;

		this.gridX = this.winX + 16;
		this.gridY = this.winY + 74;
		this.gridW = COLUMNS * SLOT_SIZE;
		this.gridH = 140;

		this.recentX = this.winX + 252;
		this.recentY = this.winY + 74;
		this.recentW = 112;
		this.recentH = 140;

		// 1. Search bar
		this.searchField = new TextFieldWidget(
			this.textRenderer,
			this.winX + 16,
			this.winY + 29,
			WINDOW_WIDTH - 32,
			18,
			Text.literal("Search Blocks")
		);
		this.searchField.setMaxLength(32);
		this.searchField.setPlaceholder(Text.literal("§8🔍 Search blocks, plants, seeds, modded items..."));
		this.searchField.setChangedListener(this::setSearchQuery);
		this.addSelectableChild(this.searchField);
		this.setInitialFocus(this.searchField);

		// 1.5 Category filter tabs (All | Blocks | Plants & Items)
		int tabY = this.winY + 52;
		this.catAllBtn = ButtonWidget.builder(Text.literal(""), b -> selectCategory(CategoryFilter.ALL))
			.dimensions(this.winX + 16, tabY, 64, 16)
			.tooltip(Tooltip.of(Text.literal("Show all blocks, plants, and placeable items")))
			.build();
		this.addDrawableChild(this.catAllBtn);

		this.catBlocksBtn = ButtonWidget.builder(Text.literal(""), b -> selectCategory(CategoryFilter.BLOCKS))
			.dimensions(this.winX + 84, tabY, 80, 16)
			.tooltip(Tooltip.of(Text.literal("Show building & structural blocks only")))
			.build();
		this.addDrawableChild(this.catBlocksBtn);

		this.catPlantsBtn = ButtonWidget.builder(Text.literal(""), b -> selectCategory(CategoryFilter.PLANTS_AND_ITEMS))
			.dimensions(this.winX + 168, tabY, 114, 16)
			.tooltip(Tooltip.of(Text.literal("§a🌱 Show vanilla & modded plants, crops, seeds, vines, coral & surface items")))
			.build();
		this.addDrawableChild(this.catPlantsBtn);
		refreshCategoryButtons();

		// 2. Action buttons at bottom tray
		this.cancelButton = ButtonWidget.builder(Text.literal("§c✖ Cancel"), b -> this.close())
			.dimensions(this.winX + WINDOW_WIDTH - 96, this.winY + WINDOW_HEIGHT - 28, 80, 20)
			.tooltip(Tooltip.of(Text.literal("Cancel and return")))
			.build();
		this.addDrawableChild(this.cancelButton);

		refilter();
	}

	private void selectCategory(CategoryFilter cat) {
		this.activeCategory = cat != null ? cat : CategoryFilter.ALL;
		this.scrollOffset = 0.0D;
		refreshCategoryButtons();
		refilter();
	}

	private void refreshCategoryButtons() {
		if (this.catAllBtn != null) {
			boolean sel = this.activeCategory == CategoryFilter.ALL;
			this.catAllBtn.setMessage(Text.literal((sel ? "§b" : "§7") + CategoryFilter.ALL.label()));
		}
		if (this.catBlocksBtn != null) {
			boolean sel = this.activeCategory == CategoryFilter.BLOCKS;
			this.catBlocksBtn.setMessage(Text.literal((sel ? "§b" : "§7") + CategoryFilter.BLOCKS.label()));
		}
		if (this.catPlantsBtn != null) {
			boolean sel = this.activeCategory == CategoryFilter.PLANTS_AND_ITEMS;
			this.catPlantsBtn.setMessage(Text.literal((sel ? "§a" : "§7") + "🌱 " + CategoryFilter.PLANTS_AND_ITEMS.label()));
		}
	}

	public void setSearchQuery(String query) {
		this.searchQuery = query != null ? query.trim().toLowerCase(Locale.ROOT) : "";
		this.scrollOffset = 0.0D;
		refilter();
	}

	private void refilter() {
		this.filteredEntries.clear();
		if (cachedSurvivalBlocks == null || cachedCreativeBlocks == null) {
			initBlockCache();
		}
		List<BlockEntry> sourceList = shouldShowCreativeBlocks() ? cachedCreativeBlocks : cachedSurvivalBlocks;
		if (sourceList != null) {
			for (BlockEntry entry : sourceList) {
				if (this.activeCategory == CategoryFilter.BLOCKS && entry.plantOrSurfaceItem()) {
					continue;
				}
				if (this.activeCategory == CategoryFilter.PLANTS_AND_ITEMS && !entry.plantOrSurfaceItem()) {
					continue;
				}
				if (this.searchQuery.isEmpty() || entry.searchKey().contains(this.searchQuery)) {
					this.filteredEntries.add(entry);
				}
			}
		}
	}

	private int rowCount() {
		return (this.filteredEntries.size() + COLUMNS - 1) / COLUMNS;
	}

	private int contentHeight() {
		return rowCount() * SLOT_SIZE;
	}

	private double maxScroll() {
		return Math.max(0, contentHeight() - this.gridH);
	}

	private void clampScroll() {
		this.scrollOffset = Math.max(0.0D, Math.min(this.scrollOffset, maxScroll()));
	}

	private boolean isInsideGrid(double mouseX, double mouseY) {
		return mouseX >= this.gridX && mouseX < this.gridX + this.gridW
			&& mouseY >= this.gridY && mouseY < this.gridY + this.gridH;
	}

	private int entryIndexAt(double mouseX, double mouseY) {
		if (!isInsideGrid(mouseX, mouseY)) {
			return -1;
		}
		int col = (int) ((mouseX - this.gridX) / SLOT_SIZE);
		int row = (int) ((mouseY - this.gridY + this.scrollOffset) / SLOT_SIZE);
		if (col < 0 || col >= COLUMNS || row < 0) {
			return -1;
		}
		int index = row * COLUMNS + col;
		return index < this.filteredEntries.size() ? index : -1;
	}

	private int getScrollbarTrackX() {
		return this.gridX + this.gridW + 4;
	}

	private int getScrollbarThumbHeight() {
		if (contentHeight() <= 0) return this.gridH;
		return Math.max(16, (int) (this.gridH * (this.gridH / (double) contentHeight())));
	}

	private int getScrollbarThumbY(int thumbH) {
		double max = maxScroll();
		if (max <= 0.0D) return this.gridY;
		return this.gridY + (int) ((this.scrollOffset / max) * (this.gridH - thumbH));
	}

	private double scrollbarGrabOffsetY = 0.0D;

	private boolean isOverScrollbar(double mouseX, double mouseY) {
		int trackX = getScrollbarTrackX();
		return maxScroll() > 0 && mouseX >= trackX - 2 && mouseX < trackX + SCROLLBAR_WIDTH + 3
			&& mouseY >= this.gridY && mouseY < this.gridY + this.gridH;
	}

	private void scrollToMouse(double mouseY) {
		int thumbH = getScrollbarThumbHeight();
		int travel = Math.max(1, this.gridH - thumbH);
		double ratio = (mouseY - this.scrollbarGrabOffsetY - this.gridY) / (double) travel;
		this.scrollOffset = Math.max(0.0D, Math.min(1.0D, ratio)) * maxScroll();
		clampScroll();
	}

	private Identifier recentBlockAt(double mouseX, double mouseY) {
		int startY = this.recentY + 16;
		int slotSize = 22;
		for (int i = 0; i < RECENT_PICKED_BLOCKS.size() && i < MAX_RECENT_BLOCKS; i++) {
			int col = i % 4;
			int row = i / 4;
			int sx = this.recentX + 6 + col * 26;
			int sy = startY + row * 26;
			if (mouseX >= sx && mouseX < sx + slotSize && mouseY >= sy && mouseY < sy + slotSize) {
				return RECENT_PICKED_BLOCKS.get(i);
			}
		}
		return null;
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (super.mouseClicked(mouseX, mouseY, button)) {
			return true;
		}
		if (button == 0) {
			Identifier clickedRecent = recentBlockAt(mouseX, mouseY);
			if (clickedRecent != null) {
				selectBlock(clickedRecent);
				return true;
			}
			if (isOverScrollbar(mouseX, mouseY)) {
				int thumbH = getScrollbarThumbHeight();
				int thumbY = getScrollbarThumbY(thumbH);
				if (mouseY >= thumbY && mouseY <= thumbY + thumbH) {
					this.scrollbarGrabOffsetY = mouseY - thumbY;
				} else {
					this.scrollbarGrabOffsetY = thumbH / 2.0D;
				}
				this.draggingScrollbar = true;
				scrollToMouse(mouseY);
				return true;
			}
			int index = entryIndexAt(mouseX, mouseY);
			if (index >= 0) {
				BlockEntry entry = this.filteredEntries.get(index);
				selectBlock(entry.id());
				return true;
			}
		}
		return false;
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		this.draggingScrollbar = false;
		return super.mouseReleased(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
		if (this.draggingScrollbar) {
			scrollToMouse(mouseY);
			return true;
		}
		return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		if (maxScroll() > 0) {
			this.scrollOffset -= verticalAmount * (SLOT_SIZE * 2.0D);
			clampScroll();
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
	}

	public void selectBlock(Identifier blockId) {
		if (blockId != null) {
			RECENT_PICKED_BLOCKS.remove(blockId);
			RECENT_PICKED_BLOCKS.add(0, blockId);
			while (RECENT_PICKED_BLOCKS.size() > MAX_RECENT_BLOCKS) {
				RECENT_PICKED_BLOCKS.remove(RECENT_PICKED_BLOCKS.size() - 1);
			}
		}
		if (this.client != null) {
			this.client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK, 1.0F));
		}
		if (this.onSelectCallback != null) {
			this.onSelectCallback.accept(blockId);
		}
		this.close();
	}

	@Override
	protected void applyBlur(float delta) {
		// Suppress background world blur post-processing shader
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		this.renderBackground(context, mouseX, mouseY, delta);

		// Modal background plate & gold border
		context.fill(this.winX, this.winY, this.winX + WINDOW_WIDTH, this.winY + WINDOW_HEIGHT, 0xEE111822);
		context.drawBorder(this.winX, this.winY, WINDOW_WIDTH, WINDOW_HEIGHT, 0xFFE2B007);

		// Header plate
		context.fill(this.winX + 1, this.winY + 1, this.winX + WINDOW_WIDTH - 1, this.winY + 24, 0xDD1B2A3A);
		context.drawCenteredTextWithShadow(
			this.textRenderer,
			Text.literal(this.areaMode ? "§6✦ SELECT FILL BLOCK OR ITEM ✦" : "§6✦ SELECT REPLACEMENT BLOCK ✦"),
			this.width / 2,
			this.winY + 7,
			0xFFFFFF
		);

		Text escText = Text.literal("§e[Esc]");
		context.drawTextWithShadow(this.textRenderer, escText, this.winX + WINDOW_WIDTH - this.textRenderer.getWidth(escText) - 10, this.winY + 7, 0xAAAAAA);

		// Status info below header
		String matchUnit = this.activeCategory == CategoryFilter.PLANTS_AND_ITEMS
			? "plants & items"
			: (this.areaMode ? "blocks & items" : "placeable blocks");
		String countStr = "§7Matches: §e" + this.filteredEntries.size() + "§7 " + matchUnit;
		context.drawTextWithShadow(this.textRenderer, Text.literal(countStr), this.winX + 16, this.winY + WINDOW_HEIGHT - 22, 0xAAAAAA);

		// Search field render
		this.searchField.render(context, mouseX, mouseY, delta);

		// Render grid container background
		context.fill(this.gridX - 2, this.gridY - 2, this.gridX + this.gridW + 2, this.gridY + this.gridH + 2, 0xFF151D28);
		context.drawBorder(this.gridX - 2, this.gridY - 2, this.gridW + 4, this.gridH + 4, 0xFF3A4E63);

		// Render Recent Picked container background
		context.fill(this.recentX - 2, this.recentY - 2, this.recentX + this.recentW + 2, this.recentY + this.recentH + 2, 0xFF151D28);
		context.drawBorder(this.recentX - 2, this.recentY - 2, this.recentW + 4, this.recentH + 4, 0xFFE2B007);
		context.fill(this.recentX - 1, this.recentY - 1, this.recentX + this.recentW + 1, this.recentY + 13, 0xDD1B2A3A);
		context.drawTextWithShadow(this.textRenderer, Text.literal("§6✦ Recent Picked"), this.recentX + 4, this.recentY + 2, 0xFFFFFF);

		// Enable scissor clipping for scrollable grid
		context.enableScissor(this.gridX, this.gridY, this.gridX + this.gridW, this.gridY + this.gridH);

		BlockEntry hoveredEntry = null;
		ItemStack hoveredRecentStack = null;
		Identifier hoveredRecentId = null;

		int totalEntries = this.filteredEntries.size();
		int startRow = Math.max(0, (int) (this.scrollOffset / SLOT_SIZE));
		int endRow = Math.min(rowCount(), (int) ((this.scrollOffset + this.gridH) / SLOT_SIZE) + 1);

		for (int r = startRow; r < endRow; r++) {
			for (int c = 0; c < COLUMNS; c++) {
				int idx = r * COLUMNS + c;
				if (idx >= totalEntries) break;

				int slotX = this.gridX + c * SLOT_SIZE;
				int slotY = this.gridY + (int) (r * SLOT_SIZE - this.scrollOffset);

				boolean hovered = mouseX >= slotX && mouseX < slotX + SLOT_SIZE
					&& mouseY >= slotY && mouseY < slotY + SLOT_SIZE
					&& mouseY >= this.gridY && mouseY < this.gridY + this.gridH;

				int slotBg = hovered ? 0x883A5370 : 0x551B2A3A;
				context.fill(slotX + 1, slotY + 1, slotX + SLOT_SIZE - 1, slotY + SLOT_SIZE - 1, slotBg);
				context.drawBorder(slotX, slotY, SLOT_SIZE, SLOT_SIZE, hovered ? 0xFFE2B007 : 0xFF2A3E54);

				BlockEntry entry = this.filteredEntries.get(idx);
				context.drawItem(entry.stack(), slotX + ICON_INSET, slotY + ICON_INSET);

				if (hovered) {
					hoveredEntry = entry;
				}
			}
		}

		context.disableScissor();

		// Render Recent Picked slots
		int rStartY = this.recentY + 16;
		int rSlotSize = 22;
		if (RECENT_PICKED_BLOCKS.isEmpty()) {
			context.drawTextWithShadow(this.textRenderer, Text.literal("§8None yet"), this.recentX + 8, rStartY + 4, 0x888888);
		} else {
			for (int i = 0; i < RECENT_PICKED_BLOCKS.size() && i < MAX_RECENT_BLOCKS; i++) {
				Identifier rId = RECENT_PICKED_BLOCKS.get(i);
				Block rBlock = Registries.BLOCK.get(rId);
				ItemStack rStack = resolveDisplayStack(rBlock);

				int col = i % 4;
				int row = i / 4;
				int sx = this.recentX + 6 + col * 26;
				int sy = rStartY + row * 26;

				boolean hovered = mouseX >= sx && mouseX < sx + rSlotSize && mouseY >= sy && mouseY < sy + rSlotSize;
				int slotBg = hovered ? 0x88E2B007 : 0x551B2A3A;
				context.fill(sx, sy, sx + rSlotSize, sy + rSlotSize, slotBg);
				context.drawBorder(sx, sy, rSlotSize, rSlotSize, hovered ? 0xFFFFFF : 0xFFE2B007);
				context.drawItem(rStack, sx + 3, sy + 3);

				if (hovered) {
					hoveredRecentStack = rStack;
					hoveredRecentId = rId;
				}
			}
		}

		// Render scrollbar if content overflows
		if (maxScroll() > 0) {
			int trackX = getScrollbarTrackX();
			context.fill(trackX, this.gridY, trackX + SCROLLBAR_WIDTH, this.gridY + this.gridH, 0xFF151D28);
			int thumbH = getScrollbarThumbHeight();
			int thumbY = getScrollbarThumbY(thumbH);
			boolean thumbHighlighted = this.draggingScrollbar || isOverScrollbar(mouseX, mouseY);
			context.fill(trackX, thumbY, trackX + SCROLLBAR_WIDTH, thumbY + thumbH, thumbHighlighted ? 0xFF8AB4E8 : 0xFF5B7A9C);
		}

		super.render(context, mouseX, mouseY, delta);

		// Render tooltip for hovered item above everything
		if (hoveredEntry != null) {
			List<Text> tooltip = new ArrayList<>();
			tooltip.add(Text.literal("§f" + hoveredEntry.stack().getName().getString()));
			if (!hoveredEntry.block().getName().getString().equalsIgnoreCase(hoveredEntry.stack().getName().getString())) {
				tooltip.add(Text.literal("§7Places: §e" + hoveredEntry.block().getName().getString()));
			}
			if (hoveredEntry.surfaceHint() != null) {
				tooltip.add(Text.literal("§a🌱 Requires: §f" + hoveredEntry.surfaceHint()));
			}
			tooltip.add(Text.literal("§8" + hoveredEntry.id().toString()));
			context.drawTooltip(this.textRenderer, tooltip, mouseX, mouseY);
		} else if (hoveredRecentStack != null && hoveredRecentId != null) {
			List<Text> tooltip = new ArrayList<>();
			tooltip.add(Text.literal("§6[Recent] §f" + hoveredRecentStack.getName().getString()));
			Block recentBlock = Registries.BLOCK.get(hoveredRecentId);
			String recentHint = com.example.blueprint.BlueprintBlock.describeSurfaceRequirement(recentBlock);
			if (recentHint != null) {
				tooltip.add(Text.literal("§a🌱 Requires: §f" + recentHint));
			}
			tooltip.add(Text.literal("§8" + hoveredRecentId.toString()));
			tooltip.add(Text.literal("§eClick to pick instantly"));
			context.drawTooltip(this.textRenderer, tooltip, mouseX, mouseY);
		}
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			this.close();
			return true;
		}
		if (this.searchField != null && this.searchField.keyPressed(keyCode, scanCode, modifiers)) {
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public void close() {
		if (this.client != null) {
			if (this.parentScreen != null) {
				this.client.setScreen(this.parentScreen);
			} else {
				super.close();
			}
		}
	}

	@Override
	public boolean shouldPause() {
		return false;
	}

	private static ItemStack resolveDisplayStack(Block block) {
		if (block == net.minecraft.block.Blocks.WATER) {
			return new ItemStack(net.minecraft.item.Items.WATER_BUCKET);
		}
		if (block == net.minecraft.block.Blocks.LAVA) {
			return new ItemStack(net.minecraft.item.Items.LAVA_BUCKET);
		}
		if (block == net.minecraft.block.Blocks.FARMLAND || block == net.minecraft.block.Blocks.DIRT_PATH) {
			return new ItemStack(net.minecraft.item.Items.DIRT);
		}
		if (block == net.minecraft.block.Blocks.POWDER_SNOW) {
			return new ItemStack(net.minecraft.item.Items.POWDER_SNOW_BUCKET);
		}
		if (block == net.minecraft.block.Blocks.TRIPWIRE) {
			return new ItemStack(net.minecraft.item.Items.STRING);
		}
		if (block instanceof net.minecraft.block.FluidBlock) {
			Item bucket = block.getDefaultState().getFluidState().getFluid().getBucketItem();
			if (bucket != null && bucket != net.minecraft.item.Items.AIR) {
				return new ItemStack(bucket);
			}
		}
		if (block != null) {
			Item resolved = com.example.blueprint.BlueprintBlock.of(block.getDefaultState()).getRequiredItem();
			if (resolved != null && resolved != net.minecraft.item.Items.AIR) {
				return new ItemStack(resolved);
			}
		}
		return block != null ? new ItemStack(block) : ItemStack.EMPTY;
	}
}
