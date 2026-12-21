package com.example.client.gui;

import com.example.marketplace.MarketplaceConfig;
import com.example.marketplace.MarketplaceModels;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/**
 * Searchable, folder-filterable, sortable, and paginated modal for choosing and ordering
 * a creator's Top 3 pinned builds across their entire active (non-archived) catalog.
 *
 * <p>Operates on a draft copy of {@code selectedPins} and invokes {@code onConfirm} only when
 * the creator clicks {@code Done}, so {@code Cancel} / {@code Esc} cleanly discards edits.
 */
public class CreatorPinBuildsModalScreen extends Screen {

	public enum SortMode {
		MOST_INSTALLS("Installs"),
		NEWEST("Newest"),
		TITLE("A-Z"),
		PINNED_FIRST("Pinned");

		private final String label;

		SortMode(String label) {
			this.label = label;
		}

		public String getLabel() {
			return this.label;
		}

		public SortMode next() {
			SortMode[] values = values();
			return values[(this.ordinal() + 1) % values.length];
		}
	}

	private static final int WINDOW_WIDTH = 408;
	private static final int WINDOW_HEIGHT = 268;
	private static final int PAGE_SIZE = 5;
	private static final int SLOT_W = 124;
	private static final int SLOT_GAP = 6;
	private static final int SLOT_H = 34;

	private final Screen parentScreen;
	private final List<MarketplaceModels.BlueprintSummary> pinnableBuilds;
	private final Map<String, MarketplaceModels.BlueprintSummary> buildsById;
	private final List<MarketplaceModels.CreatorBundle> bundles;
	private final Consumer<List<String>> onConfirm;

	private final List<String> draftPins;
	private TextFieldWidget searchField;
	private ButtonWidget clearSearchBtn;
	private BundleDropdownWidget bundleDropdown;
	private ButtonWidget sortBtn;
	private ButtonWidget prevPageBtn;
	private ButtonWidget nextPageBtn;
	private final List<ButtonWidget> dynamicButtons = new ArrayList<>();

	private String searchQuery = "";
	private String selectedBundleId = "";
	private SortMode sortMode = SortMode.MOST_INSTALLS;
	private int page = 0;
	private String statusText = "";

	public CreatorPinBuildsModalScreen(
		Screen parentScreen,
		List<MarketplaceModels.BlueprintSummary> allActiveBuilds,
		List<MarketplaceModels.CreatorBundle> bundles,
		List<String> currentPinnedIds,
		Consumer<List<String>> onConfirm
	) {
		super(Text.literal("Choose Pinned Builds"));
		this.parentScreen = parentScreen;
		this.bundles = bundles != null ? List.copyOf(bundles) : List.of();
		this.pinnableBuilds = enrichBundleNames(extractPinnableBuilds(allActiveBuilds), this.bundles);
		this.buildsById = new HashMap<>();
		for (MarketplaceModels.BlueprintSummary b : this.pinnableBuilds) {
			this.buildsById.put(b.id(), b);
		}
		this.draftPins = new ArrayList<>(normalizePinnedIds(currentPinnedIds, this.pinnableBuilds));
		this.onConfirm = onConfirm;
	}

	/**
	 * Returns all unique non-null, non-archived builds eligible for pinning (preserving first occurrence order).
	 */
	public static List<MarketplaceModels.BlueprintSummary> extractPinnableBuilds(
		List<MarketplaceModels.BlueprintSummary> builds
	) {
		if (builds == null || builds.isEmpty()) {
			return List.of();
		}
		List<MarketplaceModels.BlueprintSummary> out = new ArrayList<>();
		Set<String> seenIds = new LinkedHashSet<>();
		for (MarketplaceModels.BlueprintSummary b : builds) {
			if (b != null && b.id() != null && !b.id().isBlank() && !b.archived()) {
				String id = b.id().trim();
				if (seenIds.add(id)) {
					out.add(b);
				}
			}
		}
		return out;
	}

	/**
	 * Backfills blank {@code bundleName} values from the creator's bundle list when {@code bundleId} matches,
	 * so folder badges and folder-name search work even on partially hydrated cached profiles.
	 */
	public static List<MarketplaceModels.BlueprintSummary> enrichBundleNames(
		List<MarketplaceModels.BlueprintSummary> builds,
		List<MarketplaceModels.CreatorBundle> bundles
	) {
		if (builds == null || builds.isEmpty() || bundles == null || bundles.isEmpty()) {
			return builds != null ? builds : List.of();
		}
		Map<String, String> namesById = new HashMap<>();
		for (MarketplaceModels.CreatorBundle bundle : bundles) {
			if (bundle != null && !bundle.id().isBlank() && !bundle.name().isBlank()) {
				namesById.put(bundle.id(), bundle.name());
			}
		}
		if (namesById.isEmpty()) {
			return builds;
		}
		List<MarketplaceModels.BlueprintSummary> out = new ArrayList<>(builds.size());
		for (MarketplaceModels.BlueprintSummary b : builds) {
			if (b != null && !b.bundleId().isBlank() && b.bundleName().isBlank()) {
				String resolved = namesById.get(b.bundleId());
				if (resolved != null && !resolved.isBlank()) {
					out.add(b.withBundle(b.bundleId(), resolved));
					continue;
				}
			}
			out.add(b);
		}
		return out;
	}

	/**
	 * Builds a rich multi-line tooltip showing full title, stats, and optional folder for a pinned slot.
	 */
	public static Text buildPinSlotTooltip(int slotNumber, MarketplaceModels.BlueprintSummary pb) {
		if (pb == null) {
			return Text.literal("§e#" + slotNumber + " §7Unavailable build");
		}
		StringBuilder sb = new StringBuilder();
		sb.append("§e#").append(slotNumber).append(" §f").append(pb.title())
			.append("\n§b📥 ").append(MarketplaceModels.formatCompactCount(pb.downloads()))
			.append(" installs §8• §7").append(pb.totalBlocks()).append(" blocks");
		if (!pb.bundleName().isBlank()) {
			sb.append("\n§6📁 ").append(pb.bundleName());
		}
		return Text.literal(sb.toString());
	}

	/**
	 * Preserves order of valid active pinned IDs, removes duplicates/archived/missing entries,
	 * and caps the result at {@link MarketplaceConfig#MAX_PINNED_BUILDS}.
	 */
	public static List<String> normalizePinnedIds(
		List<String> candidateIds,
		List<MarketplaceModels.BlueprintSummary> activeBuilds
	) {
		if (candidateIds == null || candidateIds.isEmpty() || activeBuilds == null || activeBuilds.isEmpty()) {
			return List.of();
		}
		Set<String> validIds = new LinkedHashSet<>();
		for (MarketplaceModels.BlueprintSummary b : activeBuilds) {
			if (b != null && b.id() != null && !b.id().isBlank() && !b.archived()) {
				validIds.add(b.id());
			}
		}
		List<String> out = new ArrayList<>(MarketplaceConfig.MAX_PINNED_BUILDS);
		Set<String> seen = new LinkedHashSet<>();
		for (String rawId : candidateIds) {
			if (rawId == null || rawId.isBlank()) continue;
			String id = rawId.trim();
			if (validIds.contains(id) && seen.add(id)) {
				out.add(id);
				if (out.size() >= MarketplaceConfig.MAX_PINNED_BUILDS) {
					break;
				}
			}
		}
		return out;
	}

	/**
	 * Filters and sorts active builds by search query, folder selection, and sort mode.
	 */
	public static List<MarketplaceModels.BlueprintSummary> filterAndSortBuilds(
		List<MarketplaceModels.BlueprintSummary> activeBuilds,
		String query,
		String bundleFilterId,
		SortMode sortMode,
		List<String> pinnedIds
	) {
		if (activeBuilds == null || activeBuilds.isEmpty()) {
			return List.of();
		}
		String q = query != null ? query.trim().toLowerCase(Locale.ROOT) : "";
		String bf = bundleFilterId != null ? bundleFilterId.trim() : "";

		List<MarketplaceModels.BlueprintSummary> filtered = new ArrayList<>();
		for (MarketplaceModels.BlueprintSummary b : activeBuilds) {
			if (b == null || b.archived()) continue;
			if (!bf.isEmpty()) {
				if (BundleDropdownWidget.UNGROUPED_FILTER_ID.equals(bf)) {
					if (!b.bundleId().isBlank()) continue;
				} else if (!bf.equals(b.bundleId())) {
					continue;
				}
			}
			if (!q.isEmpty()) {
				String title = b.title() != null ? b.title().toLowerCase(Locale.ROOT) : "";
				String folder = b.bundleName() != null ? b.bundleName().toLowerCase(Locale.ROOT) : "";
				if (!title.contains(q) && !folder.contains(q)) {
					continue;
				}
			}
			filtered.add(b);
		}

		Map<String, Integer> pinRank = new HashMap<>();
		if (pinnedIds != null) {
			for (int i = 0; i < pinnedIds.size(); i++) {
				pinRank.putIfAbsent(pinnedIds.get(i), i);
			}
		}

		SortMode mode = sortMode != null ? sortMode : SortMode.MOST_INSTALLS;
		Comparator<MarketplaceModels.BlueprintSummary> byDownloadsDesc =
			(a, b) -> Integer.compare(b.downloads(), a.downloads());
		Comparator<MarketplaceModels.BlueprintSummary> byNewestFirst =
			Comparator.comparing(CreatorPinBuildsModalScreen::safeCreatedAt, Comparator.reverseOrder());
		Comparator<MarketplaceModels.BlueprintSummary> byTitleAsc =
			Comparator.comparing(CreatorPinBuildsModalScreen::safeTitle, String.CASE_INSENSITIVE_ORDER);

		Comparator<MarketplaceModels.BlueprintSummary> comparator = switch (mode) {
			case MOST_INSTALLS -> byDownloadsDesc
				.thenComparing(byNewestFirst)
				.thenComparing(byTitleAsc);
			case NEWEST -> byNewestFirst
				.thenComparing(byDownloadsDesc)
				.thenComparing(byTitleAsc);
			case TITLE -> byTitleAsc
				.thenComparing(byDownloadsDesc);
			case PINNED_FIRST -> Comparator
				.comparingInt((MarketplaceModels.BlueprintSummary b) -> pinRank.getOrDefault(b.id(), Integer.MAX_VALUE))
				.thenComparing(byDownloadsDesc)
				.thenComparing(byTitleAsc);
		};

		filtered.sort(comparator);
		return filtered;
	}

	/**
	 * Moves the pin at {@code index} by {@code delta} ({@code -1} left, {@code +1} right).
	 * Returns true if the list order changed.
	 */
	public static boolean movePin(List<String> pins, int index, int delta) {
		if (pins == null) return false;
		int target = index + delta;
		if (index < 0 || index >= pins.size() || target < 0 || target >= pins.size() || target == index) {
			return false;
		}
		String item = pins.remove(index);
		pins.add(target, item);
		return true;
	}

	private static String safeTitle(MarketplaceModels.BlueprintSummary b) {
		return b != null && b.title() != null ? b.title() : "";
	}

	private static String safeCreatedAt(MarketplaceModels.BlueprintSummary b) {
		return b != null && b.createdAt() != null ? b.createdAt() : "";
	}

	private List<MarketplaceModels.BlueprintSummary> getFilteredBuilds() {
		return filterAndSortBuilds(
			this.pinnableBuilds, this.searchQuery, this.selectedBundleId, this.sortMode, this.draftPins
		);
	}

	private List<MarketplaceModels.CreatorBundle> computeActiveBundles() {
		if (this.bundles.isEmpty()) {
			return List.of();
		}
		Map<String, Integer> activeCounts = new LinkedHashMap<>();
		for (MarketplaceModels.BlueprintSummary b : this.pinnableBuilds) {
			if (!b.bundleId().isBlank()) {
				activeCounts.merge(b.bundleId(), 1, Integer::sum);
			}
		}
		List<MarketplaceModels.CreatorBundle> out = new ArrayList<>(this.bundles.size());
		for (MarketplaceModels.CreatorBundle bundle : this.bundles) {
			out.add(bundle.withBuildCount(activeCounts.getOrDefault(bundle.id(), 0)));
		}
		return out;
	}

	private int countUngroupedActiveBuilds() {
		int count = 0;
		for (MarketplaceModels.BlueprintSummary b : this.pinnableBuilds) {
			if (b.bundleId().isBlank()) {
				count++;
			}
		}
		return count;
	}

	@Override
	protected void init() {
		super.init();
		if (this.searchField != null) {
			this.searchQuery = this.searchField.getText();
		}
		this.clearChildren();
		this.dynamicButtons.clear();

		int winX = (this.width - WINDOW_WIDTH) / 2;
		int winY = (this.height - WINDOW_HEIGHT) / 2;

		// Search bar
		this.searchField = new TextFieldWidget(
			this.textRenderer, winX + 12, winY + 79, 158, 17, Text.literal("Search Builds")
		);
		this.searchField.setMaxLength(MarketplaceConfig.MAX_TITLE_LEN);
		this.searchField.setPlaceholder(Text.literal("§8🔍 Search title or folder..."));
		this.searchField.setText(this.searchQuery);
		this.searchField.setChangedListener(s -> {
			String next = s != null ? s : "";
			if (!next.equals(this.searchQuery)) {
				this.searchQuery = next;
				this.page = 0;
				rebuildDynamicWidgets(winX, winY);
			}
		});
		this.addDrawableChild(this.searchField);

		this.clearSearchBtn = ButtonWidget.builder(Text.literal("§7✕"), b -> {
			this.searchQuery = "";
			this.page = 0;
			if (this.searchField != null) {
				this.searchField.setText("");
				this.setFocused(this.searchField);
				this.searchField.setFocused(true);
			}
			rebuildDynamicWidgets(winX, winY);
		}).dimensions(winX + 172, winY + 79, 16, 17)
			.tooltip(Tooltip.of(Text.literal("Clear search")))
			.build();
		this.addDrawableChild(this.clearSearchBtn);

		// Folder filter dropdown
		this.bundleDropdown = new BundleDropdownWidget(
			winX + 192, winY + 79, 106, 17,
			true, "", "All Folders", this.selectedBundleId,
			nextId -> {
				this.selectedBundleId = nextId != null ? nextId : "";
				this.page = 0;
				rebuildDynamicWidgets(winX, winY);
			}
		);
		this.bundleDropdown.setBundles(computeActiveBundles(), this.pinnableBuilds.size(), countUngroupedActiveBuilds());
		this.bundleDropdown.initSearchField(this.textRenderer);

		// Sort cycle button
		this.sortBtn = ButtonWidget.builder(Text.literal(getSortButtonLabel()), b -> {
			this.sortMode = this.sortMode.next();
			this.page = 0;
			b.setMessage(Text.literal(getSortButtonLabel()));
			rebuildDynamicWidgets(winX, winY);
		}).dimensions(winX + 302, winY + 79, 94, 17)
			.tooltip(Tooltip.of(Text.literal("Cycle sort order: Installs, Newest, A-Z, Pinned")))
			.build();
		this.addDrawableChild(this.sortBtn);

		// Footer buttons
		int botY = winY + WINDOW_HEIGHT - 25;
		this.prevPageBtn = ButtonWidget.builder(Text.literal("◀"), b -> {
			if (this.page > 0) {
				this.page--;
				rebuildDynamicWidgets(winX, winY);
			}
		}).dimensions(winX + 12, botY, 22, 18).build();
		this.addDrawableChild(this.prevPageBtn);

		this.nextPageBtn = ButtonWidget.builder(Text.literal("▶"), b -> {
			int totalPages = getTotalPages(getFilteredBuilds().size());
			if (this.page + 1 < totalPages) {
				this.page++;
				rebuildDynamicWidgets(winX, winY);
			}
		}).dimensions(winX + 102, botY, 22, 18).build();
		this.addDrawableChild(this.nextPageBtn);

		this.addDrawableChild(ButtonWidget.builder(Text.literal("§7Cancel"), b -> closeScreen())
			.dimensions(winX + WINDOW_WIDTH - 126, botY, 54, 18)
			.build());

		this.addDrawableChild(ButtonWidget.builder(Text.literal("§a✔ Done"), b -> {
			if (this.onConfirm != null) {
				this.onConfirm.accept(List.copyOf(this.draftPins));
			}
			closeScreen();
		}).dimensions(winX + WINDOW_WIDTH - 68, botY, 56, 18)
			.tooltip(Tooltip.of(Text.literal("Apply pinned selection to Edit Profile draft")))
			.build());

		rebuildDynamicWidgets(winX, winY);
	}

	private String getSortButtonLabel() {
		return "§7Sort: §f" + this.sortMode.getLabel();
	}

	private static int getTotalPages(int totalItems) {
		return Math.max(1, (totalItems + PAGE_SIZE - 1) / PAGE_SIZE);
	}

	private void rebuildDynamicWidgets(int winX, int winY) {
		for (ButtonWidget oldBtn : this.dynamicButtons) {
			this.remove(oldBtn);
		}
		this.dynamicButtons.clear();

		// Top 3 pinned slot controls (reorder left/right + unpin)
		for (int i = 0; i < this.draftPins.size(); i++) {
			final int slotIdx = i;
			final String pinId = this.draftPins.get(i);
			int sx = winX + 12 + i * (SLOT_W + SLOT_GAP);
			int sy = winY + 39;

			ButtonWidget unpinBtn = ButtonWidget.builder(Text.literal("§c✕"), b -> {
				this.draftPins.remove(pinId);
				this.statusText = "";
				rebuildDynamicWidgets(winX, winY);
			}).dimensions(sx + SLOT_W - 17, sy + 3, 14, 13)
				.tooltip(Tooltip.of(Text.literal("Unpin from slot #" + (slotIdx + 1))))
				.build();
			this.dynamicButtons.add(unpinBtn);
			this.addDrawableChild(unpinBtn);

			if (this.draftPins.size() > 1) {
				ButtonWidget leftBtn = ButtonWidget.builder(Text.literal("§7◀"), b -> {
					if (movePin(this.draftPins, slotIdx, -1)) {
						this.statusText = "";
						rebuildDynamicWidgets(winX, winY);
					}
				}).dimensions(sx + SLOT_W - 32, sy + 18, 14, 13)
					.tooltip(Tooltip.of(Text.literal("Move pin left")))
					.build();
				leftBtn.active = slotIdx > 0;
				this.dynamicButtons.add(leftBtn);
				this.addDrawableChild(leftBtn);

				ButtonWidget rightBtn = ButtonWidget.builder(Text.literal("§7▶"), b -> {
					if (movePin(this.draftPins, slotIdx, 1)) {
						this.statusText = "";
						rebuildDynamicWidgets(winX, winY);
					}
				}).dimensions(sx + SLOT_W - 17, sy + 18, 14, 13)
					.tooltip(Tooltip.of(Text.literal("Move pin right")))
					.build();
				rightBtn.active = slotIdx + 1 < this.draftPins.size();
				this.dynamicButtons.add(rightBtn);
				this.addDrawableChild(rightBtn);
			}
		}

		// Paginated build row toggle buttons
		List<MarketplaceModels.BlueprintSummary> filtered = getFilteredBuilds();
		int totalPages = getTotalPages(filtered.size());
		if (this.page >= totalPages) this.page = totalPages - 1;
		if (this.page < 0) this.page = 0;

		int start = this.page * PAGE_SIZE;
		for (int i = 0; i < PAGE_SIZE && (start + i) < filtered.size(); i++) {
			final MarketplaceModels.BlueprintSummary build = filtered.get(start + i);
			int ry = winY + 102 + i * 27;
			int pinIdx = this.draftPins.indexOf(build.id());
			boolean isPinned = pinIdx >= 0;
			boolean isFull = this.draftPins.size() >= MarketplaceConfig.MAX_PINNED_BUILDS;

			String btnLabel = isPinned
				? "§e📌 #" + (pinIdx + 1)
				: (isFull ? "§8Slots Full" : "§a+ Pin");
			String tip = isPinned
				? "Pinned in slot #" + (pinIdx + 1) + " — click to unpin"
				: (isFull ? "All 3 slots are full — unpin one above first" : "Pin to slot #" + (this.draftPins.size() + 1));

			ButtonWidget toggleBtn = ButtonWidget.builder(Text.literal(btnLabel), b -> {
				int existing = this.draftPins.indexOf(build.id());
				if (existing >= 0) {
					this.draftPins.remove(existing);
					this.statusText = "";
				} else if (this.draftPins.size() >= MarketplaceConfig.MAX_PINNED_BUILDS) {
					this.statusText = "§eMax 3 — unpin one above.";
					return;
				} else {
					this.draftPins.add(build.id());
					this.statusText = "";
				}
				rebuildDynamicWidgets(winX, winY);
			}).dimensions(winX + WINDOW_WIDTH - 96, ry + 3, 80, 18)
				.tooltip(Tooltip.of(Text.literal(tip)))
				.build();
			this.dynamicButtons.add(toggleBtn);
			this.addDrawableChild(toggleBtn);
		}

		if (this.clearSearchBtn != null) {
			boolean hasQuery = !this.searchQuery.isBlank();
			this.clearSearchBtn.visible = hasQuery;
			this.clearSearchBtn.active = hasQuery;
		}
		if (this.prevPageBtn != null) {
			this.prevPageBtn.active = this.page > 0;
		}
		if (this.nextPageBtn != null) {
			this.nextPageBtn.active = (this.page + 1) < totalPages;
		}
	}

	private void closeScreen() {
		if (this.client != null) {
			this.client.setScreen(this.parentScreen);
		}
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (this.bundleDropdown != null && this.bundleDropdown.mouseClicked(mouseX, mouseY, button)) {
			if (this.bundleDropdown.isExpanded() && this.searchField != null) {
				this.searchField.setFocused(false);
			}
			return true;
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		if (this.bundleDropdown != null && this.bundleDropdown.mouseScrolled(mouseX, mouseY, verticalAmount)) {
			return true;
		}
		if (verticalAmount != 0) {
			int winX = (this.width - WINDOW_WIDTH) / 2;
			int winY = (this.height - WINDOW_HEIGHT) / 2;
			int totalPages = getTotalPages(getFilteredBuilds().size());
			if (verticalAmount < 0 && this.page + 1 < totalPages) {
				this.page++;
				rebuildDynamicWidgets(winX, winY);
				return true;
			}
			if (verticalAmount > 0 && this.page > 0) {
				this.page--;
				rebuildDynamicWidgets(winX, winY);
				return true;
			}
		}
		return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (this.bundleDropdown != null && this.bundleDropdown.keyPressed(keyCode, scanCode, modifiers)) {
			return true;
		}
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			closeScreen();
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public boolean charTyped(char chr, int modifiers) {
		if (this.bundleDropdown != null && this.bundleDropdown.charTyped(chr, modifiers)) {
			return true;
		}
		return super.charTyped(chr, modifiers);
	}

	@Override
	protected void applyBlur(float delta) {}

	@Override
	public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		context.fill(0, 0, this.width, this.height, 0x99000000);
		int winX = (this.width - WINDOW_WIDTH) / 2;
		int winY = (this.height - WINDOW_HEIGHT) / 2;

		context.fill(winX, winY, winX + WINDOW_WIDTH, winY + WINDOW_HEIGHT, 0xF5111822);
		context.drawBorder(winX, winY, WINDOW_WIDTH, WINDOW_HEIGHT, 0xFF00E5FF);
		context.fill(winX + 1, winY + 1, winX + WINDOW_WIDTH - 1, winY + 23, 0xDD1B2A3A);

		context.drawCenteredTextWithShadow(
			this.textRenderer, Text.literal("§e📌 CHOOSE PINNED BUILDS"), this.width / 2, winY + 7, 0xFFFFFF
		);

		context.drawTextWithShadow(
			this.textRenderer,
			Text.literal("§ePinned Order §8(" + this.draftPins.size() + "/3 — shown left-to-right on profile):"),
			winX + 12, winY + 28, 0xFFCC00
		);

		// Render top 3 pinned slots
		for (int i = 0; i < MarketplaceConfig.MAX_PINNED_BUILDS; i++) {
			int sx = winX + 12 + i * (SLOT_W + SLOT_GAP);
			int sy = winY + 39;
			if (i < this.draftPins.size()) {
				MarketplaceModels.BlueprintSummary pb = this.buildsById.get(this.draftPins.get(i));
				context.fill(sx, sy, sx + SLOT_W, sy + SLOT_H, 0x661B2D44);
				context.drawBorder(sx, sy, SLOT_W, SLOT_H, 0xFF00A3CC);

				String title = pb != null ? pb.title() : "Unknown";
				String line1 = "§e#" + (i + 1) + " §f" + title;
				int maxTitleW = SLOT_W - 24;
				if (this.textRenderer.getWidth(line1) > maxTitleW) {
					line1 = this.textRenderer.trimToWidth(line1, Math.max(12, maxTitleW - 6)) + "…";
				}
				context.drawTextWithShadow(this.textRenderer, Text.literal(line1), sx + 4, sy + 5, 0xFFFFFF);

				if (pb != null) {
					String stat = "§b📥 " + MarketplaceModels.formatCompactCount(pb.downloads());
					int maxStatW = this.draftPins.size() > 1 ? SLOT_W - 40 : SLOT_W - 10;
					if (this.textRenderer.getWidth(stat) > maxStatW) {
						stat = this.textRenderer.trimToWidth(stat, Math.max(12, maxStatW - 6)) + "…";
					}
					context.drawTextWithShadow(this.textRenderer, Text.literal(stat), sx + 4, sy + 20, 0xCCCCCC);
				}
			} else {
				context.fill(sx, sy, sx + SLOT_W, sy + SLOT_H, 0x440D141F);
				context.drawBorder(sx, sy, SLOT_W, SLOT_H, 0xFF1E2D3E);
				context.drawCenteredTextWithShadow(
					this.textRenderer, Text.literal("§8#" + (i + 1) + " Empty Slot"),
					sx + SLOT_W / 2, sy + 13, 0x777777
				);
			}
		}

		if (this.bundleDropdown != null) {
			this.bundleDropdown.renderButton(context, this.textRenderer, mouseX, mouseY);
		}

		// Render paginated build rows
		List<MarketplaceModels.BlueprintSummary> filtered = getFilteredBuilds();
		if (filtered.isEmpty()) {
			int ex = winX + 12;
			int ey = winY + 102;
			int ew = WINDOW_WIDTH - 24;
			int eh = 132;
			context.fill(ex, ey, ex + ew, ey + eh, 0x550D141F);
			context.drawBorder(ex, ey, ew, eh, 0xFF1E2D3E);
			String emptyMsg = this.pinnableBuilds.isEmpty()
				? "§8[ No published builds available to pin yet ]"
				: "§8[ No builds match the current search / folder filter ]";
			context.drawCenteredTextWithShadow(
				this.textRenderer, Text.literal(emptyMsg), ex + ew / 2, ey + eh / 2 - 4, 0x888888
			);
		} else {
			int start = this.page * PAGE_SIZE;
			for (int i = 0; i < PAGE_SIZE && (start + i) < filtered.size(); i++) {
				MarketplaceModels.BlueprintSummary b = filtered.get(start + i);
				int ry = winY + 102 + i * 27;
				int rowW = WINDOW_WIDTH - 24;
				int pinIdx = this.draftPins.indexOf(b.id());
				boolean isPinned = pinIdx >= 0;

				context.fill(winX + 12, ry, winX + 12 + rowW, ry + 24, isPinned ? 0x661B3348 : 0x44141E28);
				context.drawBorder(winX + 12, ry, rowW, 24, isPinned ? 0xFFE2B007 : 0xFF253548);

				int textAreaW = rowW - 94;
				String titleLine = (isPinned ? "§e" : "§f") + b.title();
				if (this.textRenderer.getWidth(titleLine) > textAreaW) {
					titleLine = this.textRenderer.trimToWidth(titleLine, Math.max(16, textAreaW - 6)) + "…";
				}
				context.drawTextWithShadow(this.textRenderer, Text.literal(titleLine), winX + 18, ry + 3, 0xFFFFFF);

				StringBuilder meta = new StringBuilder();
				meta.append("§b📥 ").append(MarketplaceModels.formatCompactCount(b.downloads()))
					.append(" §8• §7").append(b.totalBlocks()).append("b");
				if (!b.bundleName().isBlank()) {
					meta.append(" §8• §6📁 ").append(b.bundleName());
				}
				String metaLine = meta.toString();
				if (this.textRenderer.getWidth(metaLine) > textAreaW) {
					metaLine = this.textRenderer.trimToWidth(metaLine, Math.max(16, textAreaW - 6)) + "…";
				}
				context.drawTextWithShadow(this.textRenderer, Text.literal(metaLine), winX + 18, ry + 13, 0xAAAAAA);
			}
		}

		// Footer page count & status
		int totalPages = getTotalPages(filtered.size());
		context.drawCenteredTextWithShadow(
			this.textRenderer,
			Text.literal("§7Page " + (this.page + 1) + "/" + totalPages),
			winX + 68, winY + WINDOW_HEIGHT - 20, 0xAAAAAA
		);

		if (!this.statusText.isEmpty()) {
			int sx = winX + 130;
			int sw = WINDOW_WIDTH - 260;
			context.enableScissor(sx, winY + WINDOW_HEIGHT - 24, sx + sw, winY + WINDOW_HEIGHT - 8);
			String disp = this.statusText;
			if (this.textRenderer.getWidth(disp) > sw) {
				disp = this.textRenderer.trimToWidth(disp, Math.max(16, sw - 6)) + "…";
			}
			context.drawTextWithShadow(this.textRenderer, Text.literal(disp), sx, winY + WINDOW_HEIGHT - 20, 0xFFFFFF);
			context.disableScissor();
		}

		super.render(context, mouseX, mouseY, delta);

		if (this.bundleDropdown != null && this.bundleDropdown.isExpanded()) {
			this.bundleDropdown.renderOverlay(context, this.textRenderer, mouseX, mouseY, delta);
		} else {
			int sy = winY + 39;
			for (int i = 0; i < this.draftPins.size(); i++) {
				int sx = winX + 12 + i * (SLOT_W + SLOT_GAP);
				if (mouseX >= sx && mouseX < sx + SLOT_W && mouseY >= sy && mouseY < sy + SLOT_H) {
					boolean overUnpin = mouseX >= sx + SLOT_W - 17 && mouseX < sx + SLOT_W - 3 && mouseY >= sy + 3 && mouseY < sy + 16;
					boolean overReorder = this.draftPins.size() > 1 && mouseX >= sx + SLOT_W - 32 && mouseX < sx + SLOT_W - 3 && mouseY >= sy + 18 && mouseY < sy + 31;
					if (!overUnpin && !overReorder) {
						MarketplaceModels.BlueprintSummary pb = this.buildsById.get(this.draftPins.get(i));
						context.drawTooltip(this.textRenderer, buildPinSlotTooltip(i + 1, pb), mouseX, mouseY);
					}
					break;
				}
			}
		}
	}
}
