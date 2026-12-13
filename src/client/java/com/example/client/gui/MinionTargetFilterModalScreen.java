package com.example.client.gui;

import com.example.client.config.ClientServerConfigTracker;
import com.example.client.network.ModClientNetworking;
import com.example.client.targeting.ClientTargetFilterTracker;
import com.example.targeting.MinionTargetFilterManager;
import com.example.targeting.TargetFilterPreset;
import com.example.targeting.TargetFilterPresetManager;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ProfileComponent;
import net.minecraft.entity.EntityType;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.registry.Registries;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

/**
 * Client modal GUI screen letting the commander choose:
 * <ul>
 *   <li><b>Mobs tab</b>: Which hostile mob types AUTO, SENTINEL and WARRIOR minions may attack on sight.</li>
 *   <li><b>Players tab</b>: Which players in the same server/game (searched by username or Profile ID UUID)
 *       minions should target along with all of that player's minions (opt-in; unselected by default).</li>
 * </ul>
 */
public class MinionTargetFilterModalScreen extends Screen {

	public static final int WINDOW_WIDTH = 372;
	public static final int WINDOW_HEIGHT = 300;
	private static final int COLUMNS = 3;
	private static final int CELL_HEIGHT = 24;
	private static final int SCROLLBAR_WIDTH = 6;

	public enum Tab {
		MOBS,
		PLAYERS
	}

	public enum WorldSection {
		OVERWORLD("Overworld", "§a🌍 Overworld", 0xFF2E8B57),
		NETHER("The Nether", "§c🔥 The Nether", 0xFFB83A28),
		END("The End", "§d✦ The End", 0xFF8B47B5),
		OTHER("Modded / Other", "§b◈ Modded / Other", 0xFF3A6FA8);

		private final String label;
		private final String styledHeader;
		private final int accentColor;

		WorldSection(String label, String styledHeader, int accentColor) {
			this.label = label;
			this.styledHeader = styledHeader;
			this.accentColor = accentColor;
		}

		public String label() {
			return this.label;
		}

		public String styledHeader() {
			return this.styledHeader;
		}

		public int accentColor() {
			return this.accentColor;
		}
	}

	private static final Set<String> NETHER_MOB_PATHS = Set.of(
		"blaze", "ghast", "magma_cube", "hoglin", "piglin", "piglin_brute",
		"wither_skeleton", "zoglin", "zombified_piglin", "wither"
	);

	private static final Set<String> END_MOB_PATHS = Set.of(
		"enderman", "endermite", "shulker", "ender_dragon"
	);

	public static WorldSection classifyWorldSection(Identifier id) {
		if (id == null || !"minecraft".equals(id.getNamespace())) {
			return WorldSection.OTHER;
		}
		String path = id.getPath();
		if (NETHER_MOB_PATHS.contains(path)) {
			return WorldSection.NETHER;
		}
		if (END_MOB_PATHS.contains(path)) {
			return WorldSection.END;
		}
		return WorldSection.OVERWORLD;
	}

	public record Entry(Identifier id, Text name, ItemStack icon) {}
	private record DisplayRow(WorldSection sectionHeader, List<Integer> filteredIndices) {}
	public record PlayerEntry(UUID uuid, String name, boolean online, ItemStack headIcon) {
		public PlayerEntry(UUID uuid, String name, boolean online) {
			this(uuid, name, online, null);
		}
	}

	private final Screen parentScreen;
	private final List<Identifier> candidateIds;
	private final Set<Identifier> allowedIds = new LinkedHashSet<>();
	private final Set<UUID> targetedPlayerUuids = new LinkedHashSet<>();
	private final List<PlayerEntry> explicitPlayerCandidates;
	private final BiConsumer<List<Identifier>, List<UUID>> onSubmitCallback;

	private final List<Entry> allEntries = new ArrayList<>();
	private final List<Entry> filteredEntries = new ArrayList<>();
	private final List<DisplayRow> displayRows = new ArrayList<>();
	private final List<PlayerEntry> allPlayerEntries = new ArrayList<>();
	private final List<PlayerEntry> filteredPlayerEntries = new ArrayList<>();
	private final Set<UUID> selectablePlayerUuids = new LinkedHashSet<>();
	private boolean playerEntriesInitialized = false;

	private List<TargetFilterPreset> availablePresets = new ArrayList<>();
	private int selectedPresetIndex = 0;
	private String duplicatePresetWarning = null;
	private int duplicateWarningTicks = 0;

	private Tab activeTab = Tab.MOBS;
	private TextFieldWidget searchField;
	private String searchQuery = "";

	private ButtonWidget mobsTabButton;
	private ButtonWidget playersTabButton;
	private ButtonWidget presetCycleButton;
	private ButtonWidget savePresetButton;
	private ButtonWidget deletePresetButton;

	private ButtonWidget selectAllButton;
	private ButtonWidget clearAllButton;
	private ButtonWidget submitButton;
	private ButtonWidget cancelButton;

	private int winX;
	private int winY;
	private int winH;
	private int listX;
	private int listY;
	private int listW;
	private int listH;
	private int cellW;

	private double scrollOffset = 0.0D;
	private boolean draggingScrollbar = false;
	private boolean closed = false;
	private boolean submitted = false;

	/**
	 * Opens the modal using every registered hostile mob type and the synchronized client filter + online players.
	 */
	public MinionTargetFilterModalScreen(Screen parentScreen) {
		this(
			parentScreen,
			MinionTargetFilterManager.getCandidateIds(),
			ClientTargetFilterTracker.getDisabled(),
			ClientTargetFilterTracker.getTargetedPlayers(),
			null,
			(BiConsumer<List<Identifier>, List<UUID>>) null
		);
	}

	/**
	 * @param parentScreen Screen to return to on submit/cancel (nullable).
	 * @param candidateIds All selectable hostile mob type ids.
	 * @param disabledIds  Mob type ids currently forbidden (shown unchecked).
	 */
	public MinionTargetFilterModalScreen(Screen parentScreen, List<Identifier> candidateIds, Set<Identifier> disabledIds) {
		this(parentScreen, candidateIds, disabledIds, Set.of(), null, (BiConsumer<List<Identifier>, List<UUID>>) null);
	}

	/**
	 * Legacy 4-argument constructor preserving mob-only callback compatibility.
	 */
	public MinionTargetFilterModalScreen(
		Screen parentScreen,
		List<Identifier> candidateIds,
		Set<Identifier> disabledIds,
		Consumer<List<Identifier>> onSubmitCallback
	) {
		this(
			parentScreen,
			candidateIds,
			disabledIds,
			Set.of(),
			null,
			onSubmitCallback != null ? (disabled, players) -> onSubmitCallback.accept(disabled) : null
		);
	}

	/**
	 * Full constructor supporting both hostile mob filtering and per-player PvP targeting.
	 */
	public MinionTargetFilterModalScreen(
		Screen parentScreen,
		List<Identifier> candidateIds,
		Set<Identifier> disabledIds,
		Set<UUID> initialTargetedPlayers,
		List<PlayerEntry> explicitPlayerCandidates,
		BiConsumer<List<Identifier>, List<UUID>> onSubmitCallback
	) {
		super(Text.translatable("gui.modid-mmcli-agent-modding.target_filter_modal.title"));
		this.parentScreen = parentScreen;
		this.candidateIds = new ArrayList<>(candidateIds != null ? candidateIds : List.of());
		this.explicitPlayerCandidates = explicitPlayerCandidates != null ? new ArrayList<>(explicitPlayerCandidates) : null;
		this.onSubmitCallback = onSubmitCallback;
		Set<Identifier> disabled = disabledIds != null ? disabledIds : Set.of();
		for (Identifier id : this.candidateIds) {
			if (!disabled.contains(id)) {
				this.allowedIds.add(id);
			}
		}
		if (initialTargetedPlayers != null) {
			UUID selfUuid = resolveLocalPlayerUuid();
			for (UUID uuid : initialTargetedPlayers) {
				if (uuid != null && !uuid.equals(selfUuid)) {
					this.targetedPlayerUuids.add(uuid);
				}
			}
		}
		updateAvailablePresets();
	}

	private static UUID resolveLocalPlayerUuid() {
		try {
			MinecraftClient mc = MinecraftClient.getInstance();
			if (mc != null && mc.player != null) {
				return mc.player.getUuid();
			}
		} catch (Throwable ignored) {}
		return null;
	}

	private void ensureEntriesInitialized() {
		if (!this.allEntries.isEmpty()) {
			return;
		}
		for (Identifier id : this.candidateIds) {
			Text name = null;
			ItemStack icon = null;
			try {
				icon = ItemStack.EMPTY;
				EntityType<?> type = Registries.ENTITY_TYPE.get(id);
				if (type != null) {
					name = type.getName();
					icon = iconFor(id, type);
				}
			} catch (Throwable ignored) {}
			if (name == null) {
				name = Text.literal(id.getPath());
			}
			this.allEntries.add(new Entry(id, name, icon));
		}
		this.allEntries.sort(
			Comparator.comparingInt((Entry e) -> classifyWorldSection(e.id()).ordinal())
				.thenComparing(e -> e.name().getString().toLowerCase(Locale.ROOT))
		);
		filterEntries();
	}

	private void ensurePlayerEntriesInitialized() {
		if (this.playerEntriesInitialized) {
			return;
		}
		this.playerEntriesInitialized = true;
		this.allPlayerEntries.clear();
		this.selectablePlayerUuids.clear();

		UUID selfUuid = resolveLocalPlayerUuid();
		Map<UUID, PlayerEntry> byUuid = new HashMap<>();

		if (this.explicitPlayerCandidates != null) {
			for (PlayerEntry raw : this.explicitPlayerCandidates) {
				if (raw == null || raw.uuid() == null || raw.uuid().equals(selfUuid)) {
					continue;
				}
				String safeName = (raw.name() != null && !raw.name().isBlank()) ? raw.name() : shortUuid(raw.uuid());
				byUuid.put(raw.uuid(), new PlayerEntry(raw.uuid(), safeName, raw.online(), raw.headIcon()));
			}
		} else {
			try {
				MinecraftClient mc = MinecraftClient.getInstance();
				if (mc != null && mc.getNetworkHandler() != null) {
					for (PlayerListEntry info : mc.getNetworkHandler().getPlayerList()) {
						if (info == null || info.getProfile() == null || info.getProfile().getId() == null) {
							continue;
						}
						UUID uuid = info.getProfile().getId();
						if (uuid.equals(selfUuid)) {
							continue;
						}
						String name = info.getProfile().getName();
						if (name == null || name.isBlank()) {
							name = shortUuid(uuid);
						}
						byUuid.put(uuid, new PlayerEntry(uuid, name, true, buildPlayerHead(info.getProfile())));
					}
				}
			} catch (Throwable ignored) {}
		}

		// Retain already-targeted offline players so commanders can uncheck them if they choose to make peace
		Map<UUID, String> knownNames = ClientTargetFilterTracker.getKnownPlayerNames();
		for (UUID checkedUuid : this.targetedPlayerUuids) {
			if (checkedUuid != null && !checkedUuid.equals(selfUuid) && !byUuid.containsKey(checkedUuid)) {
				String fallbackName = knownNames.getOrDefault(checkedUuid, shortUuid(checkedUuid));
				byUuid.put(checkedUuid, new PlayerEntry(checkedUuid, fallbackName, false, null));
			}
		}

		this.allPlayerEntries.addAll(byUuid.values());
		this.allPlayerEntries.sort(Comparator
			.comparing(PlayerEntry::online).reversed()
			.thenComparing(e -> e.name().toLowerCase(Locale.ROOT)));
		for (PlayerEntry entry : this.allPlayerEntries) {
			this.selectablePlayerUuids.add(entry.uuid());
		}
		filterEntries();
	}

	private static ItemStack buildPlayerHead(com.mojang.authlib.GameProfile profile) {
		try {
			ItemStack head = new ItemStack(Items.PLAYER_HEAD);
			if (profile != null) {
				head.set(DataComponentTypes.PROFILE, new ProfileComponent(profile));
			}
			return head;
		} catch (Throwable ignored) {
			return null;
		}
	}

	private static String shortUuid(UUID uuid) {
		String s = uuid.toString();
		return s.length() > 13 ? s.substring(0, 8) + "…" + s.substring(s.length() - 4) : s;
	}

	// ---- Tab & Selection / Filtering logic (pure, unit-testable) ----

	public Tab getActiveTab() {
		return this.activeTab;
	}

	public void setActiveTab(Tab tab) {
		if (tab == null || this.activeTab == tab) {
			return;
		}
		this.activeTab = tab;
		this.scrollOffset = 0.0D;
		filterEntries();
		updateTabWidgetState();
	}

	public boolean isAllowed(Identifier id) {
		return this.allowedIds.contains(id);
	}

	public void toggle(Identifier id) {
		if (id == null || !this.candidateIds.contains(id)) {
			return;
		}
		if (!this.allowedIds.remove(id)) {
			this.allowedIds.add(id);
		}
	}

	public boolean isPlayerTargeted(UUID playerUuid) {
		return playerUuid != null && this.targetedPlayerUuids.contains(playerUuid);
	}

	public void togglePlayer(UUID playerUuid) {
		ensurePlayerEntriesInitialized();
		UUID selfUuid = resolveLocalPlayerUuid();
		if (playerUuid == null || playerUuid.equals(selfUuid) || !this.selectablePlayerUuids.contains(playerUuid)) {
			return;
		}
		if (!this.targetedPlayerUuids.remove(playerUuid)) {
			this.targetedPlayerUuids.add(playerUuid);
		}
		updateTabWidgetState();
	}

	public void clearTargetedPlayers() {
		this.targetedPlayerUuids.clear();
		updateTabWidgetState();
	}

	public int getTargetedPlayerCount() {
		return this.targetedPlayerUuids.size();
	}

	public void selectAll() {
		// Always operates ONLY on MOBS — players are strictly opt-in and never auto-selected
		this.allowedIds.clear();
		this.allowedIds.addAll(this.candidateIds);
		updateTabWidgetState();
	}

	public void clearAll() {
		if (this.activeTab == Tab.PLAYERS) {
			this.targetedPlayerUuids.clear();
		} else {
			this.allowedIds.clear();
		}
		updateTabWidgetState();
	}

	public int getAllowedCount() {
		return this.allowedIds.size();
	}

	public int getTotalCount() {
		return this.candidateIds.size();
	}

	public String getSearchQuery() {
		return this.searchQuery;
	}

	public void setSearchQuery(String query) {
		this.searchQuery = query != null ? query.trim() : "";
		ensureEntriesInitialized();
		ensurePlayerEntriesInitialized();
		filterEntries();
	}

	public List<Entry> getFilteredEntries() {
		ensureEntriesInitialized();
		return Collections.unmodifiableList(this.filteredEntries);
	}

	public int getFilteredEntriesCount() {
		ensureEntriesInitialized();
		return this.filteredEntries.size();
	}

	public List<PlayerEntry> getFilteredPlayerEntries() {
		ensurePlayerEntriesInitialized();
		return Collections.unmodifiableList(this.filteredPlayerEntries);
	}

	public int getFilteredPlayerEntriesCount() {
		ensurePlayerEntriesInitialized();
		return this.filteredPlayerEntries.size();
	}

	private void filterEntries() {
		this.filteredEntries.clear();
		if (this.searchQuery.isEmpty()) {
			this.filteredEntries.addAll(this.allEntries);
		} else {
			String q = this.searchQuery.toLowerCase(Locale.ROOT);
			for (Entry entry : this.allEntries) {
				String nameStr = entry.name().getString().toLowerCase(Locale.ROOT);
				String pathStr = entry.id().getPath().toLowerCase(Locale.ROOT);
				String worldStr = classifyWorldSection(entry.id()).label().toLowerCase(Locale.ROOT);
				if (nameStr.contains(q) || pathStr.contains(q) || worldStr.contains(q)) {
					this.filteredEntries.add(entry);
				}
			}
		}
		rebuildDisplayRows();

		this.filteredPlayerEntries.clear();
		if (this.searchQuery.isEmpty()) {
			this.filteredPlayerEntries.addAll(this.allPlayerEntries);
		} else {
			String q = this.searchQuery.toLowerCase(Locale.ROOT);
			String qUndashed = q.replace("-", "");
			for (PlayerEntry entry : this.allPlayerEntries) {
				String nameLower = entry.name().toLowerCase(Locale.ROOT);
				String uuidLower = entry.uuid().toString().toLowerCase(Locale.ROOT);
				String uuidUndashed = uuidLower.replace("-", "");
				if (nameLower.contains(q)
						|| uuidLower.contains(q)
						|| (!qUndashed.isEmpty() && uuidUndashed.contains(qUndashed))) {
					this.filteredPlayerEntries.add(entry);
				}
			}
		}

		this.scrollOffset = 0.0D;
		clampScroll();
	}

	private void rebuildDisplayRows() {
		this.displayRows.clear();
		if (this.filteredEntries.isEmpty()) {
			return;
		}
		WorldSection currentSection = null;
		List<Integer> currentRowIndices = new ArrayList<>(COLUMNS);
		for (int i = 0; i < this.filteredEntries.size(); i++) {
			WorldSection sec = classifyWorldSection(this.filteredEntries.get(i).id());
			if (sec != currentSection) {
				if (!currentRowIndices.isEmpty()) {
					this.displayRows.add(new DisplayRow(null, currentRowIndices));
					currentRowIndices = new ArrayList<>(COLUMNS);
				}
				this.displayRows.add(new DisplayRow(sec, List.of()));
				currentSection = sec;
			}
			currentRowIndices.add(i);
			if (currentRowIndices.size() == COLUMNS) {
				this.displayRows.add(new DisplayRow(null, currentRowIndices));
				currentRowIndices = new ArrayList<>(COLUMNS);
			}
		}
		if (!currentRowIndices.isEmpty()) {
			this.displayRows.add(new DisplayRow(null, currentRowIndices));
		}
	}

	public void toggleWorldSection(WorldSection section) {
		if (section == null) return;
		ensureEntriesInitialized();
		List<Identifier> sectionIds = new ArrayList<>();
		boolean allAllowed = true;
		for (Entry e : this.filteredEntries) {
			if (classifyWorldSection(e.id()) == section) {
				sectionIds.add(e.id());
				if (!isAllowed(e.id())) {
					allAllowed = false;
				}
			}
		}
		if (sectionIds.isEmpty()) return;
		if (allAllowed) {
			this.allowedIds.removeAll(sectionIds);
		} else {
			this.allowedIds.addAll(sectionIds);
		}
		updateTabWidgetState();
	}

	// ---- Preset operations (MOBS tab only, pure, unit-testable) ----

	public void updateAvailablePresets() {
		this.availablePresets = new ArrayList<>(TargetFilterPresetManager.getInstance().getAllPresets(this.candidateIds));
		if (this.selectedPresetIndex >= this.availablePresets.size()) {
			this.selectedPresetIndex = 0;
		}
		updatePresetWidgets();
	}

	public List<TargetFilterPreset> getAllPresets() {
		if (this.availablePresets.isEmpty()) {
			updateAvailablePresets();
		}
		return Collections.unmodifiableList(this.availablePresets);
	}

	public String getSelectedPresetTitle() {
		if (this.availablePresets.isEmpty()) {
			updateAvailablePresets();
		}
		if (this.availablePresets.isEmpty()) {
			return "None";
		}
		int idx = Math.max(0, Math.min(this.selectedPresetIndex, this.availablePresets.size() - 1));
		return this.availablePresets.get(idx).title();
	}

	public boolean isCurrentPresetUserSaved() {
		if (this.availablePresets.isEmpty()) return false;
		String title = getSelectedPresetTitle();
		return TargetFilterPresetManager.getInstance().getUserPreset(title).isPresent();
	}

	public void cyclePreset(boolean backwards) {
		if (this.availablePresets.isEmpty()) {
			updateAvailablePresets();
		}
		if (this.availablePresets.isEmpty()) return;
		int size = this.availablePresets.size();
		if (backwards) {
			this.selectedPresetIndex = (this.selectedPresetIndex - 1 + size) % size;
		} else {
			this.selectedPresetIndex = (this.selectedPresetIndex + 1) % size;
		}
		TargetFilterPreset preset = this.availablePresets.get(this.selectedPresetIndex);
		applyPreset(preset);
		updatePresetWidgets();
	}

	public void applyPreset(TargetFilterPreset preset) {
		if (preset == null) return;
		this.allowedIds.clear();
		for (Identifier id : preset.allowedIds()) {
			if (this.candidateIds.contains(id)) {
				this.allowedIds.add(id);
			}
		}
		updateTabWidgetState();
	}

	public void applyPreset(String title) {
		if (title == null) return;
		if (this.availablePresets.isEmpty()) {
			updateAvailablePresets();
		}
		for (int i = 0; i < this.availablePresets.size(); i++) {
			if (this.availablePresets.get(i).title().equalsIgnoreCase(title.trim())) {
				this.selectedPresetIndex = i;
				applyPreset(this.availablePresets.get(i));
				updatePresetWidgets();
				return;
			}
		}
	}

	public void saveCurrentAsPreset(String title) {
		String cleanTitle = (title != null && !title.trim().isEmpty())
			? title.trim()
			: (!this.searchQuery.isEmpty() ? this.searchQuery : "Preset " + (TargetFilterPresetManager.getInstance().getUserPresets().size() + 1));
		TargetFilterPresetManager manager = TargetFilterPresetManager.getInstance();
		java.util.Optional<String> duplicate = manager.findDuplicateTitleOrSelection(cleanTitle, this.allowedIds, this.candidateIds);
		if (duplicate.isPresent()) {
			this.duplicatePresetWarning = "§cAlready saved as \"" + duplicate.get() + "\"!";
			this.duplicateWarningTicks = 80;
			return;
		}
		java.util.Optional<TargetFilterPreset> savedOpt = manager.trySaveUniquePreset(cleanTitle, this.allowedIds, this.candidateIds);
		if (savedOpt.isEmpty()) {
			return;
		}
		TargetFilterPreset preset = savedOpt.get();
		this.duplicatePresetWarning = null;
		this.duplicateWarningTicks = 0;
		updateAvailablePresets();
		for (int i = 0; i < this.availablePresets.size(); i++) {
			if (this.availablePresets.get(i).title().equals(preset.title())) {
				this.selectedPresetIndex = i;
				break;
			}
		}
		if (this.searchField != null && !this.searchField.getText().isEmpty()) {
			this.searchField.setText("");
			setSearchQuery("");
		}
		updatePresetWidgets();
	}

	public boolean deleteCurrentPreset() {
		if (!isCurrentPresetUserSaved()) return false;
		String title = getSelectedPresetTitle();
		boolean deleted = TargetFilterPresetManager.getInstance().deletePreset(title);
		if (deleted) {
			updateAvailablePresets();
		}
		return deleted;
	}

	private void updatePresetWidgets() {
		if (this.presetCycleButton != null) {
			String title = getSelectedPresetTitle();
			this.presetCycleButton.setMessage(Text.literal("§6📋 " + truncate(title, 14)));
			this.presetCycleButton.setTooltip(Tooltip.of(Text.literal("§6Preset: §f" + title + "\n§eClick to cycle & apply preset\n§7Shift-Click to cycle backwards")));
		}
		if (this.deletePresetButton != null) {
			boolean isUser = isCurrentPresetUserSaved();
			this.deletePresetButton.active = isUser;
			this.deletePresetButton.setTooltip(Tooltip.of(Text.literal(isUser ? "§cDelete custom preset: " + getSelectedPresetTitle() : "§8Built-in presets cannot be deleted")));
		}
	}

	private void updateTabWidgetState() {
		boolean playersTab = (this.activeTab == Tab.PLAYERS);
		if (this.mobsTabButton != null) {
			this.mobsTabButton.setMessage(Text.literal((!playersTab ? "§e▶ " : "§7") + "Mobs (" + getAllowedCount() + "/" + getTotalCount() + ")"));
		}
		if (this.playersTabButton != null) {
			int pCount = getTargetedPlayerCount();
			String countColor = pCount > 0 ? "§c" : "§7";
			this.playersTabButton.setMessage(Text.literal((playersTab ? "§e▶ " : "§7") + "Players (" + countColor + pCount + (playersTab ? "§e)" : "§7)")));
		}
		if (this.presetCycleButton != null) this.presetCycleButton.visible = !playersTab;
		if (this.savePresetButton != null) this.savePresetButton.visible = !playersTab;
		if (this.deletePresetButton != null) this.deletePresetButton.visible = !playersTab;
		if (this.selectAllButton != null) this.selectAllButton.visible = !playersTab;
		if (this.clearAllButton != null) {
			this.clearAllButton.setMessage(Text.literal(playersTab ? "§6✖ Clear Players" : "§6✖ Clear All"));
			this.clearAllButton.setX(playersTab ? this.winX + 12 : this.winX + 94);
			this.clearAllButton.setTooltip(Tooltip.of(Text.literal(
				playersTab
					? "§6Uncheck all targeted players"
					: "§6Forbid minions from attacking any listed mob on sight"
			)));
		}
		if (this.searchField != null) {
			this.searchField.setWidth(playersTab ? WINDOW_WIDTH - 24 : 110);
			this.searchField.setPlaceholder(Text.literal(
				playersTab ? "§8🔍 Search username or Profile ID..." : "§8🔍 Search mobs..."
			));
		}
	}

	private static String truncate(String text, int maxLength) {
		if (text == null) return "";
		return text.length() <= maxLength ? text : text.substring(0, maxLength - 1) + "…";
	}

	/**
	 * @return The mob type ids that are currently unchecked (minions must NOT attack these on sight).
	 */
	public List<Identifier> computeDisabled() {
		List<Identifier> disabled = new ArrayList<>();
		for (Identifier id : this.candidateIds) {
			if (!this.allowedIds.contains(id)) {
				disabled.add(id);
			}
		}
		return disabled;
	}

	/**
	 * @return Targeted rival player UUIDs (opt-in; empty by default).
	 */
	public List<UUID> computeTargetedPlayers() {
		return new ArrayList<>(this.targetedPlayerUuids);
	}

	/**
	 * Sends the filter to the server or callback, updates local cache, and closes the modal.
	 */
	public void submit() {
		List<Identifier> disabled = computeDisabled();
		List<UUID> targetedPlayers = computeTargetedPlayers();
		this.submitted = true;
		if (this.onSubmitCallback != null) {
			this.onSubmitCallback.accept(disabled, targetedPlayers);
		} else {
			try {
				ModClientNetworking.sendUpdateTargetFilter(disabled, targetedPlayers);
			} catch (Throwable ignored) {}
			Map<UUID, String> names = ClientTargetFilterTracker.getKnownPlayerNames();
			for (PlayerEntry entry : this.allPlayerEntries) {
				if (this.targetedPlayerUuids.contains(entry.uuid())) {
					names.put(entry.uuid(), entry.name());
				}
			}
			ClientTargetFilterTracker.applySync(disabled, targetedPlayers, names);
		}
		this.close();
	}

	/**
	 * Discards any pending checkbox changes and closes the modal.
	 */
	public void cancel() {
		this.close();
	}

	// ---- Screen lifecycle ----

	@Override
	protected void init() {
		super.init();

		ensureEntriesInitialized();
		ensurePlayerEntriesInitialized();
		filterEntries();
		updateAvailablePresets();

		this.winH = Math.min(WINDOW_HEIGHT, this.height - 16);
		this.winX = (this.width - WINDOW_WIDTH) / 2;
		this.winY = (this.height - this.winH) / 2;

		int tabY = this.winY + 25;
		int controlsY = this.winY + 46;

		this.mobsTabButton = ButtonWidget.builder(Text.literal("Mobs"), b -> setActiveTab(Tab.MOBS))
			.dimensions(this.winX + 12, tabY, 118, 17)
			.build();
		this.playersTabButton = ButtonWidget.builder(Text.literal("Players"), b -> setActiveTab(Tab.PLAYERS))
			.dimensions(this.winX + 134, tabY, 118, 17)
			.tooltip(Tooltip.of(Text.literal("§cTarget rival players & all of their minions\n§7Search by username or Profile ID (UUID)")))
			.build();
		this.addDrawableChild(this.mobsTabButton);
		this.addDrawableChild(this.playersTabButton);

		// 1. Search text field
		this.searchField = new TextFieldWidget(this.textRenderer, this.winX + 12, controlsY, 110, 18, Text.literal("Search"));
		this.searchField.setPlaceholder(Text.literal("§8🔍 Search mobs..."));
		this.searchField.setText(this.searchQuery);
		this.searchField.setChangedListener(this::setSearchQuery);
		this.addDrawableChild(this.searchField);

		// 2. Preset cycler button
		this.presetCycleButton = ButtonWidget.builder(
			Text.literal("§6📋 " + truncate(getSelectedPresetTitle(), 14)),
			b -> {
				cyclePreset(Screen.hasShiftDown());
				if (this.client != null) {
					this.client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK, 1.1F));
				}
			}
		)
		.dimensions(this.winX + 126, controlsY, 140, 18)
		.build();
		this.addDrawableChild(this.presetCycleButton);

		// 3. Save current preset button
		this.savePresetButton = ButtonWidget.builder(
			Text.literal("§a💾 Save"),
			b -> {
				int beforeCount = TargetFilterPresetManager.getInstance().getUserPresets().size();
				saveCurrentAsPreset(this.searchField != null ? this.searchField.getText() : null);
				int afterCount = TargetFilterPresetManager.getInstance().getUserPresets().size();
				if (this.client != null) {
					if (afterCount > beforeCount) {
						this.client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 1.4F));
					} else {
						this.client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.7F));
					}
				}
			}
		)
		.dimensions(this.winX + 270, controlsY, 50, 18)
		.tooltip(Tooltip.of(Text.literal("§aSave current selection as a preset\n§7Uses search box as title if typed")))
		.build();
		this.addDrawableChild(this.savePresetButton);

		// 4. Delete custom preset button
		this.deletePresetButton = ButtonWidget.builder(
			Text.literal("§c✖"),
			b -> {
				if (deleteCurrentPreset() && this.client != null) {
					this.client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK, 0.8F));
				}
			}
		)
		.dimensions(this.winX + 324, controlsY, 24, 18)
		.tooltip(Tooltip.of(Text.literal("§cDelete custom preset")))
		.build();
		this.addDrawableChild(this.deletePresetButton);

		updatePresetWidgets();

		// 5. Scrollable viewport bounds
		this.listX = this.winX + 12;
		this.listY = this.winY + 78;
		this.listW = WINDOW_WIDTH - 24 - SCROLLBAR_WIDTH - 2;
		this.listH = this.winH - 78 - 36;
		this.cellW = this.listW / COLUMNS;

		// 6. Action buttons along bottom
		int btnY = this.winY + this.winH - 28;
		this.selectAllButton = ButtonWidget.builder(Text.literal("§a✔ Select All"), b -> selectAll())
			.dimensions(this.winX + 12, btnY, 78, 20)
			.tooltip(Tooltip.of(Text.literal("§aAllow minions to attack every listed mob on sight")))
			.build();
		this.clearAllButton = ButtonWidget.builder(Text.literal("§6✖ Clear All"), b -> clearAll())
			.dimensions(this.winX + 94, btnY, 88, 20)
			.build();
		this.submitButton = ButtonWidget.builder(Text.literal("§a✔ Submit"), b -> submit())
			.dimensions(this.winX + WINDOW_WIDTH - 12 - 70 - 6 - 84, btnY, 84, 20)
			.tooltip(Tooltip.of(Text.literal("§aSave target filter for minions")))
			.build();
		this.cancelButton = ButtonWidget.builder(Text.literal("§c✖ Cancel"), b -> cancel())
			.dimensions(this.winX + WINDOW_WIDTH - 12 - 70, btnY, 70, 20)
			.tooltip(Tooltip.of(Text.literal("§cDiscard changes and return")))
			.build();

		this.addDrawableChild(this.selectAllButton);
		this.addDrawableChild(this.clearAllButton);
		this.addDrawableChild(this.submitButton);
		this.addDrawableChild(this.cancelButton);

		updateTabWidgetState();
		clampScroll();
	}

	private static ItemStack iconFor(Identifier id, EntityType<?> type) {
		if (type != null) {
			SpawnEggItem egg = SpawnEggItem.forEntity(type);
			if (egg != null) {
				return new ItemStack(egg);
			}
		}
		Item fallback = switch (id.getPath()) {
			case "ender_dragon" -> Items.DRAGON_HEAD;
			case "wither" -> Items.WITHER_SKELETON_SKULL;
			case "giant" -> Items.ZOMBIE_HEAD;
			default -> Items.IRON_SWORD;
		};
		return new ItemStack(fallback);
	}

	// ---- Scrolling / hit testing ----

	private int rowCount() {
		if (this.activeTab == Tab.PLAYERS) {
			return this.filteredPlayerEntries.size();
		}
		return this.displayRows.size();
	}

	private int contentHeight() {
		return rowCount() * CELL_HEIGHT;
	}

	private double maxScroll() {
		return Math.max(0, contentHeight() - this.listH);
	}

	private void clampScroll() {
		this.scrollOffset = Math.max(0.0D, Math.min(this.scrollOffset, maxScroll()));
	}

	private boolean isInsideList(double mouseX, double mouseY) {
		return mouseX >= this.listX && mouseX < this.listX + this.listW
			&& mouseY >= this.listY && mouseY < this.listY + this.listH;
	}

	private int entryIndexAt(double mouseX, double mouseY) {
		if (!isInsideList(mouseX, mouseY)) {
			return -1;
		}
		int row = (int) ((mouseY - this.listY + this.scrollOffset) / CELL_HEIGHT);
		if (row < 0) {
			return -1;
		}
		if (this.activeTab == Tab.PLAYERS) {
			return row < this.filteredPlayerEntries.size() ? row : -1;
		}
		if (row >= this.displayRows.size()) {
			return -1;
		}
		DisplayRow rowObj = this.displayRows.get(row);
		if (rowObj.sectionHeader() != null) {
			return -1;
		}
		int col = (int) ((mouseX - this.listX) / this.cellW);
		if (col < 0 || col >= rowObj.filteredIndices().size()) {
			return -1;
		}
		return rowObj.filteredIndices().get(col);
	}

	private WorldSection sectionHeaderAt(double mouseX, double mouseY) {
		if (this.activeTab != Tab.MOBS || !isInsideList(mouseX, mouseY)) {
			return null;
		}
		int row = (int) ((mouseY - this.listY + this.scrollOffset) / CELL_HEIGHT);
		if (row < 0 || row >= this.displayRows.size()) {
			return null;
		}
		return this.displayRows.get(row).sectionHeader();
	}

	private boolean isOverScrollbar(double mouseX, double mouseY) {
		int trackX = this.listX + this.listW + 2;
		return maxScroll() > 0 && mouseX >= trackX && mouseX < trackX + SCROLLBAR_WIDTH
			&& mouseY >= this.listY && mouseY < this.listY + this.listH;
	}

	private void scrollToMouse(double mouseY) {
		double ratio = (mouseY - this.listY) / (double) this.listH;
		this.scrollOffset = Math.max(0.0D, Math.min(1.0D, ratio)) * maxScroll();
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (super.mouseClicked(mouseX, mouseY, button)) {
			return true;
		}
		if (button == 0) {
			if (isOverScrollbar(mouseX, mouseY)) {
				this.draggingScrollbar = true;
				scrollToMouse(mouseY);
				return true;
			}
			WorldSection clickedSection = sectionHeaderAt(mouseX, mouseY);
			if (clickedSection != null) {
				toggleWorldSection(clickedSection);
				if (this.client != null) {
					this.client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK, 1.0F));
				}
				return true;
			}
			int index = entryIndexAt(mouseX, mouseY);
			if (index >= 0) {
				if (this.activeTab == Tab.PLAYERS) {
					togglePlayer(this.filteredPlayerEntries.get(index).uuid());
				} else {
					toggle(this.filteredEntries.get(index).id());
					updateTabWidgetState();
				}
				if (this.client != null) {
					this.client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK, 1.0F));
				}
				return true;
			}
		}
		return false;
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
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		this.draggingScrollbar = false;
		return super.mouseReleased(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		this.scrollOffset -= verticalAmount * CELL_HEIGHT;
		clampScroll();
		return true;
	}

	// ---- Rendering ----

	@Override
	public boolean shouldPause() {
		return false;
	}

	@Override
	protected void applyBlur(float delta) {
		// Suppress background world blur shader to preserve tactical visibility
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		this.renderBackground(context, mouseX, mouseY, delta);

		// Modal background plate & amber/gold border
		context.fill(this.winX, this.winY, this.winX + WINDOW_WIDTH, this.winY + this.winH, 0xEE111822);
		context.drawBorder(this.winX, this.winY, WINDOW_WIDTH, this.winH, 0xFFE2B007);

		// Framed header
		context.fill(this.winX + 1, this.winY + 1, this.winX + WINDOW_WIDTH - 1, this.winY + 22, 0xDD1B2A3A);
		context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("§c⚔ MINION TARGET FILTER ⚔"), this.width / 2, this.winY + 7, 0xFFFFFF);
		Text escText = Text.literal("§e[Esc] §7Cancel");
		context.drawTextWithShadow(this.textRenderer, escText, this.winX + WINDOW_WIDTH - this.textRenderer.getWidth(escText) - 10, this.winY + 7, 0xE0E0E0);

		// Live status strip
		if (this.activeTab == Tab.PLAYERS) {
			String statusLine = ClientServerConfigTracker.isPlayerPvpTargetingActive()
				? "§cTargeted: §f" + getTargetedPlayerCount() + " §8| §7Engage player + all minions"
				: "§e⚠ Server PvP disabled (selections saved safely)";
			context.drawTextWithShadow(this.textRenderer, Text.literal(statusLine), this.winX + 12, this.winY + 67, 0xFFD700);
		} else {
			int allowed = getAllowedCount();
			int total = getTotalCount();
			int shown = getFilteredEntriesCount();
			String countText = "§6Allowed Mobs: " + (allowed > 0 ? "§a" : "§c") + allowed + "§7/§f" + total;
			if (shown < total) {
				countText += " §8| §eShowing: §f" + shown;
			}
			context.drawTextWithShadow(this.textRenderer, Text.literal(countText), this.winX + 12, this.winY + 67, 0xFFD700);
		}

		// List viewport
		context.fill(this.listX - 1, this.listY - 1, this.listX + this.listW + 1, this.listY + this.listH + 1, 0xFF0B1118);
		context.enableScissor(this.listX, this.listY, this.listX + this.listW, this.listY + this.listH);
		int hoveredIndex = entryIndexAt(mouseX, mouseY);
		int firstRow = (int) (this.scrollOffset / CELL_HEIGHT);
		int lastRow = (int) ((this.scrollOffset + this.listH) / CELL_HEIGHT);
		if (this.activeTab == Tab.PLAYERS) {
			if (this.filteredPlayerEntries.isEmpty()) {
				String emptyMsg = this.allPlayerEntries.isEmpty()
					? "No other players in this game."
					: "No matching players found.";
				context.drawCenteredTextWithShadow(
					this.textRenderer,
					Text.literal("§7" + emptyMsg),
					this.listX + this.listW / 2,
					this.listY + this.listH / 2 - 4,
					0x99AABB
				);
			} else {
				for (int row = firstRow; row <= lastRow && row < this.filteredPlayerEntries.size(); row++) {
					renderPlayerEntry(
						context,
						this.filteredPlayerEntries.get(row),
						row == hoveredIndex,
						this.listX,
						this.listY + row * CELL_HEIGHT - (int) this.scrollOffset
					);
				}
			}
		} else if (this.filteredEntries.isEmpty()) {
			String emptyMsg = this.allEntries.isEmpty()
				? "No hostile mob types found."
				: "No matching mobs found.";
			context.drawCenteredTextWithShadow(
				this.textRenderer,
				Text.literal("§7" + emptyMsg),
				this.listX + this.listW / 2,
				this.listY + this.listH / 2 - 4,
				0x99AABB
			);
		} else {
			WorldSection hoveredSection = sectionHeaderAt(mouseX, mouseY);
			for (int row = firstRow; row <= lastRow && row < this.displayRows.size(); row++) {
				DisplayRow rowObj = this.displayRows.get(row);
				int rowY = this.listY + row * CELL_HEIGHT - (int) this.scrollOffset;
				if (rowObj.sectionHeader() != null) {
					renderSectionHeader(context, rowObj.sectionHeader(), rowObj.sectionHeader() == hoveredSection, this.listX, rowY);
				} else {
					List<Integer> indices = rowObj.filteredIndices();
					for (int col = 0; col < indices.size(); col++) {
						int index = indices.get(col);
						renderEntry(context, this.filteredEntries.get(index), index == hoveredIndex,
							this.listX + col * this.cellW, rowY);
					}
				}
			}
		}
		context.disableScissor();

		renderScrollbar(context);

		if (this.duplicateWarningTicks > 0 && this.duplicatePresetWarning != null && this.textRenderer != null) {
			this.duplicateWarningTicks--;
			context.drawCenteredTextWithShadow(
				this.textRenderer,
				Text.literal(this.duplicatePresetWarning),
				this.winX + WINDOW_WIDTH / 2,
				this.winY + WINDOW_HEIGHT - 42,
				0xFF5555
			);
		}

		super.render(context, mouseX, mouseY, delta);

		if (hoveredIndex >= 0) {
			if (this.activeTab == Tab.PLAYERS && hoveredIndex < this.filteredPlayerEntries.size()) {
				PlayerEntry hovered = this.filteredPlayerEntries.get(hoveredIndex);
				List<Text> tooltip = new ArrayList<>();
				tooltip.add(Text.literal("§f" + hovered.name() + (hovered.online() ? " §a[Online]" : " §7[Offline]")));
				tooltip.add(Text.literal("§8Profile ID: §7" + hovered.uuid()));
				tooltip.add(Text.literal(isPlayerTargeted(hovered.uuid())
					? "§c⚔ Targeted (Player + all minions)"
					: "§7✔ Neutral / ignored"));
				tooltip.add(Text.literal("§eClick to toggle"));
				context.drawTooltip(this.textRenderer, tooltip, mouseX, mouseY);
			} else if (this.activeTab == Tab.MOBS && hoveredIndex < this.filteredEntries.size()) {
				Entry hovered = this.filteredEntries.get(hoveredIndex);
				List<Text> tooltip = new ArrayList<>();
				tooltip.add(hovered.name());
				tooltip.add(Text.literal("§8" + hovered.id() + " §7(" + classifyWorldSection(hovered.id()).label() + ")"));
				tooltip.add(Text.literal(isAllowed(hovered.id()) ? "§a✔ Attacked on sight" : "§c✖ Left alone"));
				tooltip.add(Text.literal("§eClick to toggle"));
				context.drawTooltip(this.textRenderer, tooltip, mouseX, mouseY);
			} else if (this.activeTab == Tab.MOBS) {
				WorldSection hoveredSec = sectionHeaderAt(mouseX, mouseY);
				if (hoveredSec != null) {
					List<Text> tooltip = new ArrayList<>();
					tooltip.add(Text.literal(hoveredSec.styledHeader()));
					tooltip.add(Text.literal("§eClick to toggle all mobs in " + hoveredSec.label()));
					context.drawTooltip(this.textRenderer, tooltip, mouseX, mouseY);
				}
			}
		}
	}

	private void renderSectionHeader(DrawContext context, WorldSection section, boolean hovered, int x, int y) {
		int w = this.listW - 2;
		int h = CELL_HEIGHT - 4;
		int bg = hovered ? 0xCC26384E : 0xCC162230;
		context.fill(x + 1, y + 2, x + 1 + w, y + 2 + h, bg);
		context.fill(x + 1, y + 2, x + 4, y + 2 + h, section.accentColor());
		context.drawBorder(x + 1, y + 2, w, h, hovered ? 0xFFE2B007 : 0xFF33475E);

		int secTotal = 0;
		int secAllowed = 0;
		for (Entry e : this.filteredEntries) {
			if (classifyWorldSection(e.id()) == section) {
				secTotal++;
				if (isAllowed(e.id())) {
					secAllowed++;
				}
			}
		}

		if (this.textRenderer != null) {
			context.drawTextWithShadow(this.textRenderer, Text.literal(section.styledHeader()), x + 8, y + 7, 0xFFFFFF);
			String countLabel = (secAllowed == secTotal && secTotal > 0 ? "§a" : (secAllowed == 0 ? "§c" : "§e"))
				+ secAllowed + "§7/§f" + secTotal + " §8[Toggle]";
			int cw = this.textRenderer.getWidth(countLabel);
			context.drawTextWithShadow(this.textRenderer, Text.literal(countLabel), x + w - cw - 6, y + 7, 0xFFFFFF);
		}
	}

	private void renderEntry(DrawContext context, Entry entry, boolean hovered, int x, int y) {
		boolean allowed = isAllowed(entry.id());
		int w = this.cellW - 2;
		int h = CELL_HEIGHT - 2;
		int bg = hovered ? 0xCC2A3A52 : (allowed ? 0xAA1B3A2A : 0xAA1B2230);
		context.fill(x + 1, y + 1, x + 1 + w, y + 1 + h, bg);
		context.drawBorder(x + 1, y + 1, w, h, allowed ? 0xFF2E8B57 : 0xFF3A465A);

		// Checkbox
		int cbX = x + 5;
		int cbY = y + 7;
		context.fill(cbX, cbY, cbX + 10, cbY + 10, 0xFF0B1118);
		context.drawBorder(cbX, cbY, 10, 10, allowed ? 0xFF55FF55 : 0xFF8899AA);
		if (allowed) {
			context.fill(cbX + 2, cbY + 2, cbX + 8, cbY + 8, 0xFF55FF55);
		}

		// Mob icon & name
		if (entry.icon() != null) {
			context.drawItem(entry.icon(), x + 18, y + 4);
		}
		String name = this.textRenderer != null ? this.textRenderer.trimToWidth(entry.name().getString(), this.cellW - 42) : entry.name().getString();
		if (this.textRenderer != null) {
			context.drawTextWithShadow(this.textRenderer, Text.literal((allowed ? "§f" : "§7") + name), x + 38, y + 8, 0xFFFFFF);
		}
	}

	private void renderPlayerEntry(DrawContext context, PlayerEntry entry, boolean hovered, int x, int y) {
		boolean targeted = isPlayerTargeted(entry.uuid());
		int w = this.listW - 2;
		int h = CELL_HEIGHT - 2;
		int bg = hovered ? 0xCC352630 : (targeted ? 0xAA4A1C1C : 0xAA1B2230);
		context.fill(x + 1, y + 1, x + 1 + w, y + 1 + h, bg);
		context.drawBorder(x + 1, y + 1, w, h, targeted ? 0xFFCC4444 : 0xFF3A465A);

		int cbX = x + 6;
		int cbY = y + 7;
		context.fill(cbX, cbY, cbX + 10, cbY + 10, 0xFF0B1118);
		context.drawBorder(cbX, cbY, 10, 10, targeted ? 0xFFFF5555 : 0xFF8899AA);
		if (targeted) {
			context.fill(cbX + 2, cbY + 2, cbX + 8, cbY + 8, 0xFFFF5555);
		}

		if (entry.headIcon() != null) {
			context.drawItem(entry.headIcon(), x + 20, y + 4);
		}
		if (this.textRenderer != null) {
			String statusTag = entry.online() ? "§a● " : "§8[Offline] ";
			String uuidShort = shortUuid(entry.uuid());
			String line = statusTag + (targeted ? "§c" : "§f") + entry.name() + " §8(" + uuidShort + ")";
			String trimmed = this.textRenderer.trimToWidth(line, w - 46);
			context.drawTextWithShadow(this.textRenderer, Text.literal(trimmed), x + 40, y + 8, 0xFFFFFF);
		}
	}

	private void renderScrollbar(DrawContext context) {
		int trackX = this.listX + this.listW + 2;
		context.fill(trackX, this.listY, trackX + SCROLLBAR_WIDTH, this.listY + this.listH, 0xFF0B1118);
		double max = maxScroll();
		if (max <= 0) {
			return;
		}
		int thumbH = Math.max(16, (int) ((double) this.listH * this.listH / contentHeight()));
		int thumbY = this.listY + (int) ((this.listH - thumbH) * (this.scrollOffset / max));
		context.fill(trackX, thumbY, trackX + SCROLLBAR_WIDTH, thumbY + thumbH, this.draggingScrollbar ? 0xFFFFD700 : 0xFFE2B007);
	}

	// ---- Input ----

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
			submit();
			return true;
		}
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			cancel();
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public void close() {
		this.closed = true;
		if (this.client != null) {
			if (this.parentScreen != null) {
				this.client.setScreen(this.parentScreen);
			} else {
				super.close();
			}
		}
	}

	public boolean isClosed() {
		return this.closed;
	}

	public boolean isSubmitted() {
		return this.submitted;
	}

	public ButtonWidget getSelectAllButton() {
		return this.selectAllButton;
	}

	public ButtonWidget getClearAllButton() {
		return this.clearAllButton;
	}

	public ButtonWidget getSubmitButton() {
		return this.submitButton;
	}

	public ButtonWidget getCancelButton() {
		return this.cancelButton;
	}

	public TextFieldWidget getSearchField() {
		return this.searchField;
	}

	public ButtonWidget getPresetCycleButton() {
		return this.presetCycleButton;
	}

	public ButtonWidget getSavePresetButton() {
		return this.savePresetButton;
	}

	public ButtonWidget getDeletePresetButton() {
		return this.deletePresetButton;
	}

	public ButtonWidget getMobsTabButton() {
		return this.mobsTabButton;
	}

	public ButtonWidget getPlayersTabButton() {
		return this.playersTabButton;
	}
}
