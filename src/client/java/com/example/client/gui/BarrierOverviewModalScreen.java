package com.example.client.gui;

import com.example.barrier.BarrierZone;
import com.example.barrier.ProtectedStorageManager;
import com.example.client.network.ModClientNetworking;
import com.example.client.renderer.ClientBarrierTracker;
import com.example.client.renderer.ClientProtectedStorageTracker;
import com.example.entity.ai.logistics.MinionInventoryStorageHelper;
import com.example.entity.ai.logistics.ModStorageCompat;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.enums.ChestType;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Language;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.WorldChunk;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Searchable modal overview of all sealed Barriers, pending boundary waypoints,
 * locked/protected storage containers, and nearby unlocked storage containers.
 */
public class BarrierOverviewModalScreen extends Screen {

	public static final int WINDOW_WIDTH = 448;
	public static final int WINDOW_HEIGHT = 256;
	public static final int PAGE_SIZE = 5;
	private static final int ROW_HEIGHT = 26;
	private static final int SCAN_HORIZONTAL_RADIUS = 32;
	private static final int SCAN_VERTICAL_RADIUS = 32;

	public enum FilterMode {
		ALL("All"),
		BARRIERS("Zones"),
		LOCKED("Locked"),
		TAKE_ONLY("Take-Only"),
		UNLOCKED("Open"),
		DRAFT("Draft");

		private final String label;

		FilterMode(String label) {
			this.label = label;
		}

		public String getLabel() {
			return this.label;
		}
	}

	public enum EntryType {
		BARRIER,
		LOCKED_CHEST,
		TAKE_ONLY_CHEST,
		UNLOCKED_CHEST,
		PENDING_NODE
	}

	public record OverviewEntry(
		EntryType type,
		int orderHint,
		BarrierZone zone,
		BlockPos pos,
		int nodeIndex,
		String title,
		String subtitle,
		String searchBlob,
		boolean chunkLoaded,
		boolean doubleChest
	) {}

	private static final class RowWidgets {
		ButtonWidget selectBtn;
		ButtonWidget editBtn;
		ButtonWidget deleteBtn;
		ButtonWidget filterBtn;
		ButtonWidget lockToggleBtn;
		ButtonWidget sealBtn;
		ButtonWidget clearDraftBtn;
	}

	private final ItemStack scepterStack;
	private final Screen parentScreen;

	private String searchQuery = "";
	private FilterMode filterMode = FilterMode.ALL;
	private int page = 0;

	private final List<OverviewEntry> allEntries = new ArrayList<>();
	private final List<OverviewEntry> filteredEntries = new ArrayList<>();
	private final List<RowWidgets> rowWidgets = new ArrayList<>();
	private final List<ButtonWidget> filterButtons = new ArrayList<>();

	private TextFieldWidget searchField;
	private ButtonWidget clearSearchBtn;
	private ButtonWidget modeOffBtn;
	private ButtonWidget modeTakeOnlyBtn;
	private ButtonWidget modeLockBtn;
	private ButtonWidget prevPageBtn;
	private ButtonWidget nextPageBtn;
	private ButtonWidget organizeBtn;
	private ButtonWidget refreshBtn;
	private ButtonWidget closeBtn;

	private int countAll;
	private int countBarriers;
	private int countLocked;
	private int countTakeOnly;
	private int countUnlocked;
	private int countFiltered;
	private int countDrain;
	private int countDraft;

	public BarrierOverviewModalScreen(ItemStack scepterStack, Screen parentScreen) {
		super(Text.literal("Barriers & Storage Manage"));
		this.scepterStack = scepterStack == null ? ItemStack.EMPTY : scepterStack;
		this.parentScreen = parentScreen;
	}

	/**
	 * Called by {@link com.example.client.network.ModClientNetworking} when server-synced
	 * storage locks or item filters arrive so this screen reflects in-world or modal changes live.
	 */
	public void onStorageSyncUpdated() {
		if (this.client != null) {
			rebuildEntries();
		}
	}

	/**
	 * Called by {@link com.example.client.network.ModClientNetworking} when server-synced
	 * Organize status changes so the Organize button immediately updates live.
	 */
	public void onOrganizeStatusUpdated() {
		if (this.client != null) {
			refreshOrganizeButton();
		}
	}

	public static String formatContainerLabel(String blockName, boolean doubleChest) {
		String base = (blockName == null || blockName.isBlank()) ? "Storage Container" : blockName.trim();
		return doubleChest ? (base + " (Double)") : base;
	}

	public static boolean matchesSearch(OverviewEntry entry, String rawQuery) {
		if (entry == null) return false;
		if (rawQuery == null || rawQuery.isBlank()) return true;
		String haystack = normalizeSearchText(entry.searchBlob());
		String[] tokens = normalizeSearchText(rawQuery).split("\\s+");
		for (String token : tokens) {
			if (!token.isEmpty() && !haystack.contains(token)) {
				return false;
			}
		}
		return true;
	}

	private static String normalizeSearchText(String text) {
		if (text == null) return "";
		return text.replace(",", " ").trim().toLowerCase(Locale.ROOT);
	}

	@Override
	protected void init() {
		super.init();
		this.filterButtons.clear();
		this.rowWidgets.clear();

		int startX = (this.width - WINDOW_WIDTH) / 2;
		int startY = (this.height - WINDOW_HEIGHT) / 2;

		String atk = com.example.client.ClientKeybindLabels.get().attackFull();
		this.modeOffBtn = ButtonWidget.builder(
				Text.empty(),
				b -> selectChestInteractMode(ClientProtectedStorageTracker.ChestInteractMode.OFF))
				.dimensions(startX + 218, startY + 4, 58, 16)
				.tooltip(Tooltip.of(Text.literal("§a🔓 Off (Barriers + Open Chests)\n§7" + atk + " chests to turn §aOpen (Green)§7.\n§7Click elsewhere to edit Barrier waypoints.")))
				.build();
		this.addDrawableChild(this.modeOffBtn);

		this.modeTakeOnlyBtn = ButtonWidget.builder(
				Text.empty(),
				b -> selectChestInteractMode(ClientProtectedStorageTracker.ChestInteractMode.TAKE_ONLY))
				.dimensions(startX + 279, startY + 4, 86, 16)
				.tooltip(Tooltip.of(Text.literal("§6📥 Take-Only Mode\n§7" + atk + " containers in-world to toggle §6Take-Only §7↔ §aOpen§7.")))
				.build();
		this.addDrawableChild(this.modeTakeOnlyBtn);

		this.modeLockBtn = ButtonWidget.builder(
				Text.empty(),
				b -> selectChestInteractMode(ClientProtectedStorageTracker.ChestInteractMode.LOCKED))
				.dimensions(startX + 368, startY + 4, 68, 16)
				.tooltip(Tooltip.of(Text.literal("§c🔒 Lock Chests Mode\n§7" + atk + " containers in-world to toggle §cLocked §7↔ §aOpen§7.")))
				.build();
		this.addDrawableChild(this.modeLockBtn);
		refreshModeOptionButtons();

		this.searchField = new TextFieldWidget(
				this.textRenderer,
				startX + 12,
				startY + 27,
				WINDOW_WIDTH - 46,
				18,
				Text.literal("Search barriers & chests"));
		this.searchField.setMaxLength(64);
		this.searchField.setPlaceholder(Text.literal("§8Search barriers, chests, filtered items, drain, or x y z..."));
		this.searchField.setText(this.searchQuery);
		this.searchField.setChangedListener(q -> {
			this.searchQuery = q != null ? q : "";
			this.page = 0;
			applyFilterAndUpdateRows();
		});
		this.addSelectableChild(this.searchField);
		this.setFocused(this.searchField);

		this.clearSearchBtn = ButtonWidget.builder(Text.literal("§7✕"), b -> {
			if (this.searchField != null) {
				this.searchField.setText("");
			} else {
				this.searchQuery = "";
				this.page = 0;
				applyFilterAndUpdateRows();
			}
		})
				.dimensions(startX + WINDOW_WIDTH - 30, startY + 27, 18, 18)
				.tooltip(Tooltip.of(Text.literal("Clear Search")))
				.build();
		this.addDrawableChild(this.clearSearchBtn);

		// Category Filter Tabs
		FilterMode[] modes = FilterMode.values();
		int[] tabWidths = { 46, 60, 68, 78, 60, 60 };
		int tabX = startX + 12;
		int tabY = startY + 49;
		for (int i = 0; i < modes.length; i++) {
			final FilterMode mode = modes[i];
			int w = tabWidths[i];
			ButtonWidget tabBtn = ButtonWidget.builder(Text.literal(mode.getLabel()), b -> {
				this.filterMode = mode;
				this.page = 0;
				applyFilterAndUpdateRows();
			})
					.dimensions(tabX, tabY, w, 16)
					.build();
			this.filterButtons.add(tabBtn);
			this.addDrawableChild(tabBtn);
			tabX += w + 3;
		}

		// Paginated Result Row Widgets
		int listX = startX + 12;
		int listY = startY + 81;
		int listRight = listX + WINDOW_WIDTH - 24;
		for (int i = 0; i < PAGE_SIZE; i++) {
			final int slot = i;
			int rowY = listY + i * ROW_HEIGHT;
			RowWidgets rw = new RowWidgets();

			rw.selectBtn = ButtonWidget.builder(Text.literal("§6Select"), b -> handleSelectBarrier(slot))
					.dimensions(listRight - 94, rowY + 3, 46, 19)
					.build();
			rw.editBtn = ButtonWidget.builder(Text.literal("§e✎"), b -> handleEditBarrier(slot))
					.dimensions(listRight - 46, rowY + 3, 21, 19)
					.tooltip(Tooltip.of(Text.literal("§e✎ Edit Barrier\n§7Rename or delete this barrier.")))
					.build();
			rw.deleteBtn = ButtonWidget.builder(Text.literal("§c✕"), b -> handleDeleteBarrier(slot))
					.dimensions(listRight - 23, rowY + 3, 21, 19)
					.tooltip(Tooltip.of(Text.literal("§c✕ Delete Barrier")))
					.build();
			rw.filterBtn = ButtonWidget.builder(Text.literal("§7⚙"), b -> handleEditItemFilter(slot))
					.dimensions(listRight - 94, rowY + 3, 20, 19)
					.build();
			rw.lockToggleBtn = ButtonWidget.builder(Text.literal("§c🔒 Lock"), b -> handleToggleContainer(slot))
					.dimensions(listRight - 72, rowY + 3, 70, 19)
					.build();
			rw.sealBtn = ButtonWidget.builder(Text.literal("§6✦ Seal"), b -> handleSealDraft())
					.dimensions(listRight - 72, rowY + 3, 48, 19)
					.build();
			rw.clearDraftBtn = ButtonWidget.builder(Text.literal("§c⌫"), b -> handleClearDraft())
					.dimensions(listRight - 22, rowY + 3, 20, 19)
					.tooltip(Tooltip.of(Text.literal("§c⌫ Clear Pending Draft Waypoints")))
					.build();

			this.addDrawableChild(rw.selectBtn);
			this.addDrawableChild(rw.editBtn);
			this.addDrawableChild(rw.deleteBtn);
			this.addDrawableChild(rw.filterBtn);
			this.addDrawableChild(rw.lockToggleBtn);
			this.addDrawableChild(rw.sealBtn);
			this.addDrawableChild(rw.clearDraftBtn);
			this.rowWidgets.add(rw);
		}

		int footerY = startY + WINDOW_HEIGHT - 28;
		this.prevPageBtn = ButtonWidget.builder(Text.literal("◀"), b -> {
			if (this.page > 0) {
				this.page--;
				updateVisibleRows();
			}
		})
				.dimensions(startX + 12, footerY, 22, 18)
				.tooltip(Tooltip.of(Text.literal("Previous Page")))
				.build();
		this.addDrawableChild(this.prevPageBtn);

		this.nextPageBtn = ButtonWidget.builder(Text.literal("▶"), b -> {
			int totalPages = Math.max(1, (this.filteredEntries.size() + PAGE_SIZE - 1) / PAGE_SIZE);
			if (this.page + 1 < totalPages) {
				this.page++;
				updateVisibleRows();
			}
		})
				.dimensions(startX + 94, footerY, 22, 18)
				.tooltip(Tooltip.of(Text.literal("Next Page")))
				.build();
		this.addDrawableChild(this.nextPageBtn);

		this.organizeBtn = ButtonWidget.builder(Text.literal("§b✦ Organize"), b -> handleOrganizeButton())
				.dimensions(startX + 196, footerY, 96, 18)
				.build();
		this.addDrawableChild(this.organizeBtn);
		refreshOrganizeButton();

		this.refreshBtn = ButtonWidget.builder(Text.literal("§b↻ Scan"), b -> {
					ModClientNetworking.sendQueryOrganizeStatus();
					rebuildEntries();
				})
				.dimensions(startX + WINDOW_WIDTH - 148, footerY, 64, 18)
				.tooltip(Tooltip.of(Text.literal("Rescan nearby containers, locks, and barriers")))
				.build();
		this.addDrawableChild(this.refreshBtn);

		this.closeBtn = ButtonWidget.builder(Text.literal("✕ Close"), b -> this.close())
				.dimensions(startX + WINDOW_WIDTH - 80, footerY, 68, 18)
				.build();
		this.addDrawableChild(this.closeBtn);

		ModClientNetworking.sendQueryOrganizeStatus();
		rebuildEntries();
	}

	private void rebuildEntries() {
		this.allEntries.clear();

		// 1. Confirmed Sealed Barriers
		List<BarrierZone> zones = new ArrayList<>(ClientBarrierTracker.getConfirmedZones());
		zones.removeIf(z -> z == null || z.getNodeCount() < 2);
		this.countBarriers = zones.size();
		for (int i = 0; i < zones.size(); i++) {
			BarrierZone z = zones.get(i);
			BlockPos anchor = z.getNodes().isEmpty() ? BlockPos.ORIGIN : z.getNodes().get(0);
			int height = z.getMaxY() - z.getMinY() + 1;
			StringBuilder coords = new StringBuilder();
			for (BlockPos n : z.getNodes()) {
				coords.append(n.getX()).append(' ').append(n.getY()).append(' ').append(n.getZ()).append(' ');
			}
			String title = "§6✦ " + z.getName() + " §8(#" + z.getId() + ")";
			String subtitle = "§7Nodes: §f" + z.getNodeCount() + " §8• §eH: §f" + height + "b (Y:" + z.getMinY() + "→" + z.getMaxY()
					+ ") §8• §7Start: " + anchor.getX() + "," + anchor.getY() + "," + anchor.getZ();
			String searchBlob = "barrier zone #" + z.getId() + " " + z.getName() + " " + coords;
			this.allEntries.add(new OverviewEntry(EntryType.BARRIER, i, z, anchor, -1, title, subtitle, searchBlob, true, false));
		}

		// 2. Locked & Take-Only Containers (deduplicated per double chest when loaded)
		Set<BlockPos> lockedSet = ClientProtectedStorageTracker.getLockedPositions();
		Set<BlockPos> takeOnlySet = ClientProtectedStorageTracker.getTakeOnlyPositions();
		Set<BlockPos> seenConfigured = new HashSet<>();
		List<OverviewEntry> lockedEntries = buildConfiguredChestEntries(lockedSet, EntryType.LOCKED_CHEST, seenConfigured);
		this.countLocked = lockedEntries.size();
		this.allEntries.addAll(lockedEntries);

		List<OverviewEntry> takeOnlyEntries = buildConfiguredChestEntries(takeOnlySet, EntryType.TAKE_ONLY_CHEST, seenConfigured);
		this.countTakeOnly = takeOnlyEntries.size();
		this.allEntries.addAll(takeOnlyEntries);

		// 3. Nearby Open Storage Containers (32m horizontal / 16m vertical) + any Open Filtered Containers (deduplicated per double chest)
		List<BlockPos> unlockedPositions = new ArrayList<>();
		Set<BlockPos> seenUnlocked = new HashSet<>();
		if (this.client != null && this.client.world != null && this.client.player != null) {
			BlockPos origin = this.client.gameRenderer != null && this.client.gameRenderer.getCamera() != null
					? BlockPos.ofFloored(this.client.gameRenderer.getCamera().getPos())
					: this.client.player.getBlockPos();
			int cX = origin.getX() >> 4;
			int cZ = origin.getZ() >> 4;
			for (int cx = cX - 2; cx <= cX + 2; cx++) {
				for (int cz = cZ - 2; cz <= cZ + 2; cz++) {
					WorldChunk chunk = this.client.world.getChunkManager().getWorldChunk(cx, cz, false);
					if (chunk == null) continue;
					for (Map.Entry<BlockPos, BlockEntity> entry : chunk.getBlockEntities().entrySet()) {
						BlockPos pos = entry.getKey();
						if (lockedSet.contains(pos) || takeOnlySet.contains(pos) || seenConfigured.contains(pos) || seenUnlocked.contains(pos)) continue;
						int dx = pos.getX() - origin.getX();
						int dy = pos.getY() - origin.getY();
						int dz = pos.getZ() - origin.getZ();
						if (dx * dx + dz * dz > SCAN_HORIZONTAL_RADIUS * SCAN_HORIZONTAL_RADIUS
								|| Math.abs(dy) > SCAN_VERTICAL_RADIUS) {
							continue;
						}
						BlockEntity be = entry.getValue();
						if (MinionInventoryStorageHelper.isAllowedVanillaStorage(be)
								|| ModStorageCompat.isModdedStorage(this.client.world, pos, be)) {
							List<BlockPos> group = ProtectedStorageManager.resolveContainerPositions(this.client.world, pos);
							boolean anyHalfConfigured = false;
							for (BlockPos member : group) {
								if (lockedSet.contains(member) || takeOnlySet.contains(member) || seenConfigured.contains(member)) {
									anyHalfConfigured = true;
									break;
								}
							}
							seenUnlocked.addAll(group);
							if (!anyHalfConfigured) {
								BlockPos canonical = ProtectedStorageManager.getCanonicalContainerPos(this.client.world, pos);
								unlockedPositions.add(isPosChunkLoaded(canonical) ? canonical : pos.toImmutable());
							}
						}
					}
				}
			}
		}
		for (BlockPos filteredPos : ClientProtectedStorageTracker.getFilteredPositions()) {
			if (filteredPos == null || lockedSet.contains(filteredPos) || takeOnlySet.contains(filteredPos)
					|| seenConfigured.contains(filteredPos) || seenUnlocked.contains(filteredPos)) {
				continue;
			}
			boolean loaded = isPosChunkLoaded(filteredPos);
			if (loaded && this.client != null && this.client.world != null) {
				List<BlockPos> group = ProtectedStorageManager.resolveContainerPositions(this.client.world, filteredPos);
				boolean anyHalfConfigured = false;
				for (BlockPos member : group) {
					if (lockedSet.contains(member) || takeOnlySet.contains(member) || seenConfigured.contains(member) || seenUnlocked.contains(member)) {
						anyHalfConfigured = true;
						break;
					}
				}
				seenUnlocked.addAll(group);
				if (!anyHalfConfigured) {
					BlockPos canonical = ProtectedStorageManager.getCanonicalContainerPos(this.client.world, filteredPos);
					unlockedPositions.add(isPosChunkLoaded(canonical) ? canonical : filteredPos.toImmutable());
				}
			} else {
				seenUnlocked.add(filteredPos);
				unlockedPositions.add(filteredPos.toImmutable());
			}
		}
		unlockedPositions.sort(Comparator.comparingInt(BlockPos::getX).thenComparingInt(BlockPos::getZ).thenComparingInt(BlockPos::getY));
		this.countUnlocked = unlockedPositions.size();
		for (int i = 0; i < unlockedPositions.size(); i++) {
			BlockPos pos = unlockedPositions.get(i);
			boolean loaded = isPosChunkLoaded(pos);
			String blockName = loaded ? resolveBlockName(pos) : "Filtered Storage (Unloaded)";
			boolean hasLoadedContainer = loaded && !blockName.equals("Protected Storage (Unloaded)") && !blockName.equals("Filtered Storage (Unloaded)");
			boolean isDouble = hasLoadedContainer && isDoubleChestAt(pos);
			String label = formatContainerLabel(blockName, isDouble);
			String filterSummary = formatFilterSummary(pos);
			boolean drainOn = hasLoadedContainer && ClientProtectedStorageTracker.isDrainEnabled(this.client.world, pos);
			String drainTag = drainOn ? " §e🪣" : "";
			String drainSub = drainOn ? " §8• §eDrain ON" : "";
			String title = "§a🔓 " + label + (filterSummary.isEmpty() ? "" : " §b⚙") + drainTag;
			String statusText = hasLoadedContainer
					? (filterSummary.isEmpty() ? (" §8• §aOpen: take + store (32m)" + drainSub) : (" §8• §aOpen" + filterSummary + drainSub))
					: (" §8• §7Chunk unloaded" + filterSummary + drainSub);
			String subtitle = "§7Pos: §f" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + statusText;
			StringBuilder groupCoords = new StringBuilder();
			if (hasLoadedContainer && this.client != null && this.client.world != null) {
				for (BlockPos gp : ProtectedStorageManager.resolveContainerPositions(this.client.world, pos)) {
					groupCoords.append(' ').append(gp.getX()).append(' ').append(gp.getY()).append(' ').append(gp.getZ());
				}
			} else {
				groupCoords.append(' ').append(pos.getX()).append(' ').append(pos.getY()).append(' ').append(pos.getZ());
			}
			String searchBlob = "open unlocked nearby take store storage " + (drainOn ? "drain " : "") + label + groupCoords + buildFilterSearchTokens(pos);
			this.allEntries.add(new OverviewEntry(EntryType.UNLOCKED_CHEST, i, null, pos, -1, title, subtitle, searchBlob, hasLoadedContainer, isDouble));
		}

		this.countFiltered = ClientProtectedStorageTracker.countUniqueFilteredContainers(
				this.client != null ? this.client.world : null);
		this.countDrain = ClientProtectedStorageTracker.countUniqueDrainContainers(
				this.client != null ? this.client.world : null);

		// 4. Pending Draft Barrier Waypoints
		List<BlockPos> pending = ClientBarrierTracker.getPendingNodes();
		this.countDraft = pending.size();
		int minY = ClientBarrierTracker.getMinY();
		int maxY = ClientBarrierTracker.getMaxY();
		String readyLabel = pending.size() >= 3 ? "Ready to Seal" : (pending.size() >= 2 ? "Can Seal (2+)" : "Need more points");
		for (int i = 0; i < pending.size(); i++) {
			BlockPos pos = pending.get(i);
			String title = "§e◆ Pending Waypoint #" + (i + 1) + (i == 0 ? " (Start)" : "");
			String subtitle = "§7Pos: §f" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ()
					+ " §8• §6Y:" + minY + "→" + maxY + " §8• §7" + readyLabel;
			String searchBlob = "pending draft waypoint node #" + (i + 1) + " " + readyLabel + " " + pos.getX() + " " + pos.getY() + " " + pos.getZ();
			this.allEntries.add(new OverviewEntry(EntryType.PENDING_NODE, i, null, pos, i + 1, title, subtitle, searchBlob, true, false));
		}

		this.countAll = this.allEntries.size();
		applyFilterAndUpdateRows();
	}

	private void applyFilterAndUpdateRows() {
		this.filteredEntries.clear();
		for (OverviewEntry entry : this.allEntries) {
			boolean typeMatches = switch (this.filterMode) {
				case ALL -> true;
				case BARRIERS -> entry.type() == EntryType.BARRIER;
				case LOCKED -> entry.type() == EntryType.LOCKED_CHEST;
				case TAKE_ONLY -> entry.type() == EntryType.TAKE_ONLY_CHEST;
				case UNLOCKED -> entry.type() == EntryType.UNLOCKED_CHEST;
				case DRAFT -> entry.type() == EntryType.PENDING_NODE;
			};
			if (typeMatches && matchesSearch(entry, this.searchQuery)) {
				this.filteredEntries.add(entry);
			}
		}

		FilterMode[] modes = FilterMode.values();
		int[] counts = { this.countAll, this.countBarriers, this.countLocked, this.countTakeOnly, this.countUnlocked, this.countDraft };
		for (int i = 0; i < Math.min(modes.length, this.filterButtons.size()); i++) {
			boolean active = modes[i] == this.filterMode;
			String color = active ? "§f§n" : "§7";
			this.filterButtons.get(i).setMessage(Text.literal(color + modes[i].getLabel() + " §8(" + counts[i] + ")"));
		}

		updateVisibleRows();
	}

	private void updateVisibleRows() {
		int totalPages = Math.max(1, (this.filteredEntries.size() + PAGE_SIZE - 1) / PAGE_SIZE);
		if (this.page >= totalPages) {
			this.page = totalPages - 1;
		}
		if (this.page < 0) {
			this.page = 0;
		}

		refreshModeOptionButtons();
		refreshOrganizeButton();

		boolean lockChestsActive = ClientProtectedStorageTracker.isLockChestsMode();
		int pendingCount = ClientBarrierTracker.getPendingNodeCount();
		for (int slot = 0; slot < PAGE_SIZE; slot++) {
			RowWidgets rw = this.rowWidgets.get(slot);
			int idx = this.page * PAGE_SIZE + slot;
			boolean has = idx < this.filteredEntries.size();
			if (!has) {
				hideRowWidgets(rw);
				continue;
			}

			OverviewEntry entry = this.filteredEntries.get(idx);
			hideRowWidgets(rw);

			switch (entry.type()) {
				case BARRIER -> {
					rw.selectBtn.visible = true;
					rw.selectBtn.active = !lockChestsActive;
					rw.selectBtn.setTooltip(Tooltip.of(Text.literal(
							lockChestsActive
									? "§cLocked while Lock Chests is ON."
									: "§eResume extending this barrier in-world.")));
					rw.editBtn.visible = true;
					rw.editBtn.active = !lockChestsActive;
					rw.deleteBtn.visible = true;
					rw.deleteBtn.active = !lockChestsActive;
				}
				case LOCKED_CHEST -> {
					configureFilterButton(rw, entry);
					rw.lockToggleBtn.visible = true;
					rw.lockToggleBtn.active = entry.chunkLoaded();
					rw.lockToggleBtn.setMessage(Text.literal(entry.chunkLoaded() ? "§a🔓 → Open" : "§8Unloaded"));
					rw.lockToggleBtn.setTooltip(Tooltip.of(Text.literal(
							entry.chunkLoaded()
									? "§aCycle to Open so minions may withdraw or store items here."
									: "§eMove closer (chunk must be loaded) to change mode.")));
				}
				case TAKE_ONLY_CHEST -> {
					configureFilterButton(rw, entry);
					rw.lockToggleBtn.visible = true;
					rw.lockToggleBtn.active = entry.chunkLoaded();
					rw.lockToggleBtn.setMessage(Text.literal(entry.chunkLoaded() ? "§c🔒 → Lock" : "§8Unloaded"));
					rw.lockToggleBtn.setTooltip(Tooltip.of(Text.literal(
							entry.chunkLoaded()
									? "§cCycle to Locked so minions cannot withdraw or store here."
									: "§eMove closer (chunk must be loaded) to change mode.")));
				}
				case UNLOCKED_CHEST -> {
					configureFilterButton(rw, entry);
					rw.lockToggleBtn.visible = true;
					rw.lockToggleBtn.active = entry.chunkLoaded();
					rw.lockToggleBtn.setMessage(Text.literal(entry.chunkLoaded() ? "§6📥 → Take" : "§8Unloaded"));
					rw.lockToggleBtn.setTooltip(Tooltip.of(Text.literal(
							entry.chunkLoaded()
									? "§6Cycle to Take-Only so minions can withdraw items, but never store."
									: "§eMove closer (chunk must be loaded) to change mode.")));
				}
				case PENDING_NODE -> {
					rw.sealBtn.visible = true;
					rw.sealBtn.active = !lockChestsActive && pendingCount >= 2;
					rw.sealBtn.setTooltip(Tooltip.of(Text.literal(
							lockChestsActive
									? "§cLocked while Lock Chests is ON."
									: (pendingCount >= 2 ? "§6Open Seal Barrier modal." : "§7Place at least 2 draft waypoints first."))));
					rw.clearDraftBtn.visible = true;
					rw.clearDraftBtn.active = !lockChestsActive;
				}
			}
		}

		if (this.prevPageBtn != null) {
			this.prevPageBtn.active = this.page > 0;
		}
		if (this.nextPageBtn != null) {
			this.nextPageBtn.active = (this.page + 1) < totalPages;
		}
		if (this.clearSearchBtn != null) {
			this.clearSearchBtn.active = !this.searchQuery.isEmpty();
		}
	}

	private void configureFilterButton(RowWidgets rw, OverviewEntry entry) {
		rw.filterBtn.visible = true;
		rw.filterBtn.active = entry.chunkLoaded();
		net.minecraft.world.World world = this.client != null ? this.client.world : null;
		Set<Identifier> allowed = entry.pos() != null
				? ClientProtectedStorageTracker.getAllowedItems(world, entry.pos())
				: Set.of();
		boolean hasFilter = !allowed.isEmpty();
		boolean drainOn = entry.pos() != null && ClientProtectedStorageTracker.isDrainEnabled(world, entry.pos());
		rw.filterBtn.setMessage(Text.literal(hasFilter ? "§b⚙" : (drainOn ? "§e⚙" : "§7⚙")));
		com.example.item.custom.ScepterKeybindLabels.Snapshot keys = com.example.client.ClientKeybindLabels.get();
		if (!entry.chunkLoaded()) {
			rw.filterBtn.setTooltip(Tooltip.of(Text.literal("§eMove closer (chunk must be loaded) to edit chest filter & Drain.")));
		} else if (hasFilter && drainOn) {
			rw.filterBtn.setTooltip(Tooltip.of(Text.literal(
					"§b⚙ Chest Filter (" + allowed.size() + " allowed) §8• §e🪣 Drain ON\n§7Click to edit allowed deposit items or toggle Drain.\n§8In-world: " + keys.modKey() + " + " + keys.attackFull() + " chest.")));
		} else if (hasFilter) {
			rw.filterBtn.setTooltip(Tooltip.of(Text.literal(
					"§b⚙ Chest Filter (" + allowed.size() + " allowed)\n§7Click to edit allowed deposit items or Drain setting.\n§8In-world: " + keys.modKey() + " + " + keys.attackFull() + " chest.")));
		} else if (drainOn) {
			rw.filterBtn.setTooltip(Tooltip.of(Text.literal(
					"§e🪣 Drain ON (No Item Filter)\n§7Click to toggle Drain or restrict deposit items.\n§8In-world: " + keys.modKey() + " + " + keys.attackFull() + " chest.")));
		} else {
			rw.filterBtn.setTooltip(Tooltip.of(Text.literal(
					"§7⚙ Chest Filter (Any item)\n§7Click to set deposit allowlist or toggle Drain.\n§8In-world: " + keys.modKey() + " + " + keys.attackFull() + " chest.")));
		}
	}

	private void selectChestInteractMode(ClientProtectedStorageTracker.ChestInteractMode mode) {
		ClientProtectedStorageTracker.setChestInteractMode(mode);
		if (mode != ClientProtectedStorageTracker.ChestInteractMode.OFF) {
			ClientBarrierTracker.cancelMovingNode();
		}
		refreshModeOptionButtons();
		updateVisibleRows();
	}

	private void refreshModeOptionButtons() {
		ClientProtectedStorageTracker.ChestInteractMode mode = ClientProtectedStorageTracker.getChestInteractMode();
		if (this.modeOffBtn != null) {
			this.modeOffBtn.setMessage(Text.literal(
					mode == ClientProtectedStorageTracker.ChestInteractMode.OFF ? "§a✔ Off" : "§7🔓 Off"));
		}
		if (this.modeTakeOnlyBtn != null) {
			this.modeTakeOnlyBtn.setMessage(Text.literal(
					mode == ClientProtectedStorageTracker.ChestInteractMode.TAKE_ONLY ? "§6✔ Take-Only" : "§7📥 Take-Only"));
		}
		if (this.modeLockBtn != null) {
			this.modeLockBtn.setMessage(Text.literal(
					mode == ClientProtectedStorageTracker.ChestInteractMode.LOCKED ? "§c✔ Lock" : "§7🔒 Lock"));
		}
	}

	private static void hideRowWidgets(RowWidgets rw) {
		rw.selectBtn.visible = false;
		rw.selectBtn.active = false;
		rw.editBtn.visible = false;
		rw.editBtn.active = false;
		rw.deleteBtn.visible = false;
		rw.deleteBtn.active = false;
		rw.filterBtn.visible = false;
		rw.filterBtn.active = false;
		rw.lockToggleBtn.visible = false;
		rw.lockToggleBtn.active = false;
		rw.sealBtn.visible = false;
		rw.sealBtn.active = false;
		rw.clearDraftBtn.visible = false;
		rw.clearDraftBtn.active = false;
	}

	private OverviewEntry getVisibleEntry(int slot) {
		int idx = this.page * PAGE_SIZE + slot;
		return (idx >= 0 && idx < this.filteredEntries.size()) ? this.filteredEntries.get(idx) : null;
	}

	private void handleSelectBarrier(int slot) {
		if (ClientProtectedStorageTracker.isLockChestsMode()) return;
		OverviewEntry entry = getVisibleEntry(slot);
		if (entry == null || entry.zone() == null) return;
		ClientBarrierTracker.resumeZone(entry.zone().getId());
		if (this.client != null && this.client.player != null) {
			String atk = com.example.client.ClientKeybindLabels.get().attackFull();
			this.client.player.sendMessage(Text.literal(
					"§6✦ Resumed editing " + entry.zone().getName() + ". " + atk + " points and snap to any waypoint to Seal!§r"), true);
		}
		if (this.client != null) {
			this.client.setScreen(null);
		}
	}

	private void handleEditBarrier(int slot) {
		if (ClientProtectedStorageTracker.isLockChestsMode()) return;
		OverviewEntry entry = getVisibleEntry(slot);
		if (entry == null || entry.zone() == null || this.client == null) return;
		this.client.setScreen(new BarrierEditModalScreen(entry.zone(), this));
	}

	private void handleDeleteBarrier(int slot) {
		if (ClientProtectedStorageTracker.isLockChestsMode()) return;
		OverviewEntry entry = getVisibleEntry(slot);
		if (entry == null || entry.zone() == null) return;
		int id = entry.zone().getId();
		String name = entry.zone().getName();
		ClientBarrierTracker.deleteConfirmedZone(id);
		if (this.client != null && this.client.player != null) {
			this.client.player.sendMessage(Text.literal("§c✦ Deleted Sovereign Barrier: " + name + "§r"), true);
			this.client.player.playSound(SoundEvents.BLOCK_BEACON_DEACTIVATE, 1.0F, 0.9F);
		}
		rebuildEntries();
	}

	private void handleToggleContainer(int slot) {
		OverviewEntry entry = getVisibleEntry(slot);
		if (entry == null || entry.pos() == null || this.client == null || this.client.world == null) return;
		BlockPos pos = entry.pos();
		if (!isPosChunkLoaded(pos)) {
			if (this.client.player != null) {
				this.client.player.sendMessage(
						Text.literal("§e⚠ Move closer (chunk must be loaded) to toggle [" + pos.toShortString() + "]."),
						true);
			}
			return;
		}
		List<BlockPos> targets = ProtectedStorageManager.resolveContainerPositions(this.client.world, pos);
		ProtectedStorageManager.StorageAccessMode nextMode = ClientProtectedStorageTracker.cycleOptimisticPositions(targets);
		ModClientNetworking.sendToggleProtectedStorage(pos);
		if (this.client.player != null) {
			net.minecraft.sound.SoundEvent sound = switch (nextMode) {
				case TAKE_ONLY -> SoundEvents.BLOCK_IRON_TRAPDOOR_CLOSE;
				case LOCKED -> SoundEvents.BLOCK_IRON_DOOR_CLOSE;
				case OPEN -> SoundEvents.BLOCK_IRON_DOOR_OPEN;
			};
			float pitch = switch (nextMode) {
				case TAKE_ONLY -> 1.25F;
				case LOCKED -> 1.4F;
				case OPEN -> 1.3F;
			};
			this.client.player.playSound(sound, 0.8F, pitch);
		}
		rebuildEntries();
	}

	private void handleEditItemFilter(int slot) {
		OverviewEntry entry = getVisibleEntry(slot);
		if (entry == null || entry.pos() == null || this.client == null || this.client.world == null) return;
		BlockPos pos = entry.pos();
		if (!isPosChunkLoaded(pos)) {
			if (this.client.player != null) {
				this.client.player.sendMessage(
						Text.literal("§e⚠ Move closer (chunk must be loaded) to edit item filter for [" + pos.toShortString() + "]."),
						true);
			}
			return;
		}
		BlockPos canonical = ProtectedStorageManager.getCanonicalContainerPos(this.client.world, pos);
		this.client.setScreen(new ChestItemFilterModalScreen(canonical, this));
	}

	private void handleOrganizeButton() {
		if (ClientProtectedStorageTracker.isOrganizeBlockedByConstruction()) {
			refreshOrganizeButton();
			return;
		}
		boolean currentlyOrganizing = ClientProtectedStorageTracker.isOrganizingActive();
		ModClientNetworking.sendOrganizeStorage(currentlyOrganizing);
		if (!currentlyOrganizing && this.client != null) {
			this.client.setScreen(null);
		}
	}

	private void refreshOrganizeButton() {
		if (this.organizeBtn == null) return;
		boolean organizing = ClientProtectedStorageTracker.isOrganizingActive();
		boolean blocked = ClientProtectedStorageTracker.isOrganizeBlockedByConstruction();
		if (organizing) {
			this.organizeBtn.active = true;
			this.organizeBtn.setMessage(Text.literal("§c⏹ Stop Org"));
			this.organizeBtn.setTooltip(Tooltip.of(Text.literal(
					"§c⏹ Stop Chest Organization\n§7Cancels the current Organize pass.")));
		} else if (blocked) {
			this.organizeBtn.active = false;
			this.organizeBtn.setMessage(Text.literal("§8✦ Organize"));
			this.organizeBtn.setTooltip(Tooltip.of(Text.literal(
					"§e⚠ Unavailable While Building or Mining\n§7Wait for active Builder/Auto build or mine sessions to finish.")));
		} else {
			this.organizeBtn.active = true;
			this.organizeBtn.setMessage(Text.literal("§b✦ Organize"));
			this.organizeBtn.setTooltip(Tooltip.of(Text.literal(
					"§b✦ Organize Nearby Chests\n§7Idle Builder & Auto minions empty backpack food/items\n§7and sort Drain, Open & misplaced items into Filtered/Open.\n§8Locked chests are untouched; full destinations are skipped.")));
		}
	}

	private String formatFilterSummary(BlockPos pos) {
		if (pos == null) return "";
		Set<Identifier> allowed = ClientProtectedStorageTracker.getAllowedItems(
				this.client != null ? this.client.world : null, pos);
		if (allowed.isEmpty()) return "";
		List<String> names = new ArrayList<>();
		for (Identifier id : allowed) {
			Item item = Registries.ITEM.get(id);
			names.add(item != null ? item.getName().getString() : id.getPath());
		}
		names.sort(String.CASE_INSENSITIVE_ORDER);
		String preview;
		if (names.size() <= 2) {
			preview = String.join(", ", names);
		} else {
			preview = names.get(0) + ", " + names.get(1) + " +" + (names.size() - 2);
		}
		return " §8• §b⚙ " + allowed.size() + " (" + preview + ")";
	}

	private String buildFilterSearchTokens(BlockPos pos) {
		if (pos == null) return "";
		Set<Identifier> allowed = ClientProtectedStorageTracker.getAllowedItems(
				this.client != null ? this.client.world : null, pos);
		if (allowed.isEmpty()) return "";
		StringBuilder sb = new StringBuilder(" filter filtered sorted allowlist");
		for (Identifier id : allowed) {
			sb.append(' ').append(id.getPath()).append(' ').append(id.toString());
			Item item = Registries.ITEM.get(id);
			if (item != null) {
				sb.append(' ').append(item.getName().getString());
			}
		}
		return sb.toString();
	}

	private List<OverviewEntry> buildConfiguredChestEntries(Set<BlockPos> sourceSet, EntryType entryType, Set<BlockPos> seenConfigured) {
		List<BlockPos> sorted = new ArrayList<>(sourceSet);
		sorted.sort(Comparator.comparingInt(BlockPos::getX).thenComparingInt(BlockPos::getZ).thenComparingInt(BlockPos::getY));
		List<OverviewEntry> entries = new ArrayList<>();
		boolean isLocked = entryType == EntryType.LOCKED_CHEST;
		for (BlockPos rawPos : sorted) {
			if (rawPos == null || seenConfigured.contains(rawPos)) {
				continue;
			}
			boolean loaded = isPosChunkLoaded(rawPos);
			BlockPos pos = rawPos;
			List<BlockPos> group = List.of(rawPos);
			if (loaded && this.client != null && this.client.world != null) {
				group = ProtectedStorageManager.resolveContainerPositions(this.client.world, rawPos);
				seenConfigured.addAll(group);
				BlockPos candidateCanonical = ProtectedStorageManager.getCanonicalContainerPos(this.client.world, rawPos);
				if (isPosChunkLoaded(candidateCanonical)) {
					pos = candidateCanonical;
				}
			} else {
				seenConfigured.add(rawPos);
			}
			String fallbackLabel = isLocked ? "Protected Storage (Unloaded)" : "Take-Only Storage (Unloaded)";
			String blockName = loaded ? resolveBlockName(pos) : fallbackLabel;
			boolean hasLoadedContainer = loaded && !blockName.equals("Protected Storage (Unloaded)") && !blockName.equals("Take-Only Storage (Unloaded)");
			boolean isDouble = hasLoadedContainer && isDoubleChestAt(pos);
			String label = formatContainerLabel(blockName, isDouble);
			String filterSummary = formatFilterSummary(pos);
			boolean drainOn = hasLoadedContainer && !isLocked && ClientProtectedStorageTracker.isDrainEnabled(this.client.world, pos);
			String drainTag = drainOn ? " §e🪣" : "";
			String drainSub = drainOn ? " §8• §eDrain ON" : "";
			String title = (isLocked ? "§c🔒 " : "§6📥 ") + label + (filterSummary.isEmpty() ? "" : " §b⚙") + drainTag;
			String statusText = hasLoadedContainer
				? (isLocked ? " §8• §cLocked (no access)" : (" §8• §6Take-Only (no store)" + drainSub))
				: " §8• §7Chunk unloaded";
			String subtitle = "§7Pos: §f" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + statusText + filterSummary;
			StringBuilder groupCoords = new StringBuilder();
			for (BlockPos gp : group) {
				groupCoords.append(' ').append(gp.getX()).append(' ').append(gp.getY()).append(' ').append(gp.getZ());
			}
			String keywords = (isLocked ? "locked protected lock chest storage " : "take only take-only nostore chest storage ")
					+ (drainOn ? "drain " : "");
			entries.add(new OverviewEntry(entryType, entries.size(), null, pos, -1, title, subtitle, keywords + label + groupCoords + buildFilterSearchTokens(pos), hasLoadedContainer, isDouble));
		}
		return entries;
	}

	private void handleSealDraft() {
		if (ClientProtectedStorageTracker.isLockChestsMode() || this.client == null) return;
		if (ClientBarrierTracker.getPendingNodeCount() < 2) return;
		this.client.setScreen(new BarrierConfirmModalScreen(this.scepterStack, this));
	}

	private void handleClearDraft() {
		if (ClientProtectedStorageTracker.isLockChestsMode()) return;
		ClientBarrierTracker.clear();
		if (this.client != null && this.client.player != null) {
			this.client.player.sendMessage(Text.literal("§c✦ Cleared Sovereign Barrier boundary nodes.§r"), true);
		}
		rebuildEntries();
	}

	private boolean isPosChunkLoaded(BlockPos pos) {
		return this.client != null
				&& this.client.world != null
				&& pos != null
				&& this.client.world.getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4, false) != null;
	}

	private String resolveBlockName(BlockPos pos) {
		if (!isPosChunkLoaded(pos)) return "Protected Storage (Unloaded)";
		BlockState state = this.client.world.getBlockState(pos);
		if (state.isAir() || state.isOf(Blocks.VOID_AIR)) {
			return "Protected Storage (Unloaded)";
		}
		return state.getBlock().getName().getString();
	}

	private OrderedText trimStyledText(String legacyText, int maxWidth) {
		return Language.getInstance().reorder(this.textRenderer.trimToWidth(Text.literal(legacyText), maxWidth));
	}

	private boolean isDoubleChestAt(BlockPos pos) {
		if (this.client == null || this.client.world == null || pos == null) return false;
		BlockState state = this.client.world.getBlockState(pos);
		if (state.contains(ChestBlock.CHEST_TYPE)) {
			ChestType type = state.get(ChestBlock.CHEST_TYPE);
			return type == ChestType.LEFT || type == ChestType.RIGHT;
		}
		return false;
	}

	@Override
	public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		context.fill(0, 0, this.width, this.height, 0x99000000);
		int startX = (this.width - WINDOW_WIDTH) / 2;
		int startY = (this.height - WINDOW_HEIGHT) / 2;

		// Outer card
		context.fill(startX, startY, startX + WINDOW_WIDTH, startY + WINDOW_HEIGHT, 0xF2101216);
		context.drawBorder(startX, startY, WINDOW_WIDTH, WINDOW_HEIGHT, 0xFFFFAA00);

		// Header bar
		context.fill(startX + 1, startY + 1, startX + WINDOW_WIDTH - 1, startY + 23, 0x40FFA500);
		context.drawBorder(startX + 1, startY + 1, WINDOW_WIDTH - 2, 22, 0x80FFA500);
		context.drawTextWithShadow(
				this.textRenderer,
				Text.literal("§6✦ Barriers & Storage Manage ✦"),
				startX + 12,
				startY + 8,
				0xFFD700);

		// Search field
		if (this.searchField != null) {
			this.searchField.render(context, mouseX, mouseY, delta);
		}

		// Summary bar (trimmed by visible glyph width, ignoring § formatting codes)
		String summaryRaw = "§7Showing §f" + this.filteredEntries.size() + "§7/§f" + this.countAll
				+ " §8| §6Z:§f" + this.countBarriers
				+ " §c🔒§f" + this.countLocked
				+ " §6📥§f" + this.countTakeOnly
				+ " §a🔓§f" + this.countUnlocked
				+ " §b⚙§f" + this.countFiltered
				+ " §e🪣§f" + this.countDrain
				+ " §eD:§f" + this.countDraft;
		context.drawTextWithShadow(this.textRenderer, trimStyledText(summaryRaw, WINDOW_WIDTH - 24), startX + 12, startY + 69, 0xCCCCCC);

		// List panel
		int listX = startX + 12;
		int listY = startY + 81;
		int listW = WINDOW_WIDTH - 24;
		int listH = PAGE_SIZE * ROW_HEIGHT;
		context.fill(listX, listY, listX + listW, listY + listH, 0x880B0D11);
		context.drawBorder(listX, listY, listW, listH, 0x60444B57);

		if (this.filteredEntries.isEmpty()) {
			String emptyMsg = this.searchQuery.isBlank()
					? "§7No barriers, locked chests, or nearby containers found."
					: "§eNo results matching \"" + this.textRenderer.trimToWidth(this.searchQuery, 120) + "\".";
			context.drawCenteredTextWithShadow(
					this.textRenderer,
					trimStyledText(emptyMsg, listW - 16),
					startX + WINDOW_WIDTH / 2,
					listY + (listH / 2) - 4,
					0xAAAAAA);
		} else {
			for (int slot = 0; slot < PAGE_SIZE; slot++) {
				OverviewEntry entry = getVisibleEntry(slot);
				if (entry == null) continue;
				int rowY = listY + slot * ROW_HEIGHT;
				int rowBg = switch (entry.type()) {
					case BARRIER -> 0x38282012;
					case LOCKED_CHEST -> 0x382B1416;
					case TAKE_ONLY_CHEST -> 0x382B2210;
					case UNLOCKED_CHEST -> 0x3812291A;
					case PENDING_NODE -> 0x38252414;
				};
				int accent = switch (entry.type()) {
					case BARRIER -> 0xFFFFAA00;
					case LOCKED_CHEST -> 0xFFFF5555;
					case TAKE_ONLY_CHEST -> 0xFFFFBB22;
					case UNLOCKED_CHEST -> 0xFF55FF88;
					case PENDING_NODE -> 0xFFFFFF55;
				};
				context.fill(listX + 1, rowY + 1, listX + listW - 1, rowY + ROW_HEIGHT - 1, rowBg);
				context.fill(listX + 1, rowY + 1, listX + 4, rowY + ROW_HEIGHT - 1, accent);

				int actionReserveW = switch (entry.type()) {
					case BARRIER, LOCKED_CHEST, TAKE_ONLY_CHEST, UNLOCKED_CHEST -> 98;
					case PENDING_NODE -> 76;
				};
				int maxTextW = listW - actionReserveW - 14;
				context.drawTextWithShadow(this.textRenderer, trimStyledText(entry.title(), maxTextW), listX + 8, rowY + 3, 0xFFFFFF);
				context.drawTextWithShadow(this.textRenderer, trimStyledText(entry.subtitle(), maxTextW), listX + 8, rowY + 14, 0xAAAAAA);
			}
		}

		// Footer Page text cleanly between ◀ (startX + 12..34) and ▶ (startX + 94..116)
		int totalPages = Math.max(1, (this.filteredEntries.size() + PAGE_SIZE - 1) / PAGE_SIZE);
		context.drawCenteredTextWithShadow(
				this.textRenderer,
				Text.literal("§7Page §f" + (this.page + 1) + "§7/§f" + totalPages),
				startX + 64,
				startY + WINDOW_HEIGHT - 23,
				0xCCCCCC);

		super.render(context, mouseX, mouseY, delta);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		int totalPages = Math.max(1, (this.filteredEntries.size() + PAGE_SIZE - 1) / PAGE_SIZE);
		if (verticalAmount < 0 && this.page + 1 < totalPages) {
			this.page++;
			updateVisibleRows();
			return true;
		}
		if (verticalAmount > 0 && this.page > 0) {
			this.page--;
			updateVisibleRows();
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (this.searchField != null && this.searchField.isFocused()) {
			if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
				if (!this.searchQuery.isEmpty()) {
					this.searchField.setText("");
				} else {
					this.close();
				}
				return true;
			}
			if (this.searchField.keyPressed(keyCode, scanCode, modifiers)) {
				return true;
			}
		}
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			this.close();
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
}
