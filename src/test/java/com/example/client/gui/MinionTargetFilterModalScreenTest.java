package com.example.client.gui;

import com.example.client.targeting.ClientTargetFilterTracker;
import com.example.targeting.MinionTargetFilterManager;
import com.example.targeting.TargetFilterPresetManager;
import java.util.List;
import java.util.Set;
import net.minecraft.util.Identifier;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit tests validating MinionTargetFilterModalScreen selection logic:
 * - Initial checkbox state derived from the disabled set
 * - Toggle, Select All, Clear All
 * - Disabled-set computation for Submit
 * - Cancel discards, close/pause contract
 */
public class MinionTargetFilterModalScreenTest {

	private static final Identifier ZOMBIE = Identifier.ofVanilla("zombie");
	private static final Identifier CREEPER = Identifier.ofVanilla("creeper");
	private static final Identifier SKELETON = Identifier.ofVanilla("skeleton");
	private static final List<Identifier> CANDIDATES = List.of(ZOMBIE, CREEPER, SKELETON);

	@org.junit.jupiter.api.BeforeAll
	static void initBootstrap() {
		try {
			net.minecraft.SharedConstants.createGameVersion();
			net.minecraft.Bootstrap.initialize();
		} catch (Throwable ignored) {}
	}

	@org.junit.jupiter.api.io.TempDir
	java.nio.file.Path tempDir;

	@BeforeEach
	void setUp() {
		ClientTargetFilterTracker.clear();
		TargetFilterPresetManager.getInstance().setStoragePath(this.tempDir.resolve("presets.json"));
		TargetFilterPresetManager.getInstance().clear();
	}

	@Test
	@DisplayName("Modal checks every candidate that is not in the disabled set")
	void testInitialState() {
		MinionTargetFilterModalScreen modal = new MinionTargetFilterModalScreen(null, CANDIDATES, Set.of(CREEPER));

		Assertions.assertTrue(modal.isAllowed(ZOMBIE));
		Assertions.assertFalse(modal.isAllowed(CREEPER));
		Assertions.assertTrue(modal.isAllowed(SKELETON));
		Assertions.assertEquals(2, modal.getAllowedCount());
		Assertions.assertEquals(3, modal.getTotalCount());
		Assertions.assertEquals(List.of(CREEPER), modal.computeDisabled());
	}

	@Test
	@DisplayName("Toggle flips a single mob and ignores unknown ids")
	void testToggle() {
		MinionTargetFilterModalScreen modal = new MinionTargetFilterModalScreen(null, CANDIDATES, Set.of());

		modal.toggle(ZOMBIE);
		Assertions.assertFalse(modal.isAllowed(ZOMBIE));
		Assertions.assertEquals(List.of(ZOMBIE), modal.computeDisabled());

		modal.toggle(ZOMBIE);
		Assertions.assertTrue(modal.isAllowed(ZOMBIE));
		Assertions.assertTrue(modal.computeDisabled().isEmpty());

		modal.toggle(Identifier.ofVanilla("cow"));
		modal.toggle(null);
		Assertions.assertEquals(3, modal.getAllowedCount());
	}

	@Test
	@DisplayName("Select All and Clear All update every checkbox")
	void testSelectAndClearAll() {
		MinionTargetFilterModalScreen modal = new MinionTargetFilterModalScreen(null, CANDIDATES, Set.of(ZOMBIE, CREEPER));

		modal.selectAll();
		Assertions.assertEquals(3, modal.getAllowedCount());
		Assertions.assertTrue(modal.computeDisabled().isEmpty());

		modal.clearAll();
		Assertions.assertEquals(0, modal.getAllowedCount());
		Assertions.assertEquals(CANDIDATES, modal.computeDisabled());
	}

	@Test
	@DisplayName("Cancel closes without touching the cached filter")
	void testCancel() {
		ClientTargetFilterTracker.setDisabled(Set.of(CREEPER));
		MinionTargetFilterModalScreen modal = new MinionTargetFilterModalScreen(null, CANDIDATES, ClientTargetFilterTracker.getDisabled());

		modal.clearAll();
		modal.cancel();

		Assertions.assertTrue(modal.isClosed());
		Assertions.assertFalse(modal.isSubmitted());
		Assertions.assertEquals(Set.of(CREEPER), ClientTargetFilterTracker.getDisabled());
	}

	@Test
	@DisplayName("Submit caches the unchecked mobs locally and closes the modal")
	void testSubmit() {
		MinionTargetFilterModalScreen modal = new MinionTargetFilterModalScreen(null, CANDIDATES, Set.of());

		modal.toggle(SKELETON);
		Assertions.assertDoesNotThrow(modal::submit);

		Assertions.assertTrue(modal.isSubmitted());
		Assertions.assertTrue(modal.isClosed());
		Assertions.assertEquals(Set.of(SKELETON), ClientTargetFilterTracker.getDisabled());
	}

	@Test
	@DisplayName("Tracker defaults to the legacy disabled set and resets on clear")
	void testTrackerDefaults() {
		Assertions.assertEquals(MinionTargetFilterManager.DEFAULT_DISABLED, ClientTargetFilterTracker.getDisabled());

		ClientTargetFilterTracker.setDisabled(Set.of(ZOMBIE));
		Assertions.assertEquals(Set.of(ZOMBIE), ClientTargetFilterTracker.getDisabled());

		ClientTargetFilterTracker.clear();
		Assertions.assertEquals(MinionTargetFilterManager.DEFAULT_DISABLED, ClientTargetFilterTracker.getDisabled());
	}

	@Test
	@DisplayName("Modal constants and pause behavior")
	void testConstantsAndPause() {
		Assertions.assertEquals(372, MinionTargetFilterModalScreen.WINDOW_WIDTH);
		Assertions.assertEquals(300, MinionTargetFilterModalScreen.WINDOW_HEIGHT);
		MinionTargetFilterModalScreen modal = new MinionTargetFilterModalScreen(null, CANDIDATES, Set.of());
		Assertions.assertFalse(modal.shouldPause(), "Target filter modal must not pause singleplayer game");
	}

	@Test
	@DisplayName("Search query dynamically filters visible entries while preserving selection state")
	void testSearchQueryFiltering() {
		MinionTargetFilterModalScreen modal = new MinionTargetFilterModalScreen(null, CANDIDATES, Set.of());
		Assertions.assertEquals(3, modal.getFilteredEntriesCount());

		// Search for "creeper"
		modal.setSearchQuery("creeper");
		Assertions.assertEquals("creeper", modal.getSearchQuery());
		Assertions.assertEquals(1, modal.getFilteredEntriesCount());
		Assertions.assertEquals(CREEPER, modal.getFilteredEntries().get(0).id());

		// Toggle creeper while filtered
		modal.toggle(CREEPER);
		Assertions.assertFalse(modal.isAllowed(CREEPER));
		Assertions.assertTrue(modal.isAllowed(ZOMBIE));

		// Clear search query
		modal.setSearchQuery("");
		Assertions.assertEquals(3, modal.getFilteredEntriesCount());
		Assertions.assertFalse(modal.isAllowed(CREEPER));
		Assertions.assertTrue(modal.isAllowed(ZOMBIE));
	}

	@Test
	@DisplayName("Applying built-in presets automatically updates checkbox selections")
	void testPresetApplication() {
		MinionTargetFilterModalScreen modal = new MinionTargetFilterModalScreen(null, CANDIDATES, Set.of());

		// Apply None (Passive)
		modal.applyPreset("None (Passive)");
		Assertions.assertEquals(0, modal.getAllowedCount());

		// Apply All Hostiles
		modal.applyPreset("All Hostiles");
		Assertions.assertEquals(3, modal.getAllowedCount());

		// Apply Creeper Safe
		modal.applyPreset("Creeper Safe");
		Assertions.assertEquals(2, modal.getAllowedCount());
		Assertions.assertTrue(modal.isAllowed(ZOMBIE));
		Assertions.assertTrue(modal.isAllowed(SKELETON));
		Assertions.assertFalse(modal.isAllowed(CREEPER));
	}

	@Test
	@DisplayName("Cycling presets steps through available presets and updates title")
	void testPresetCycling() {
		MinionTargetFilterModalScreen modal = new MinionTargetFilterModalScreen(null, CANDIDATES, Set.of());
		String firstTitle = modal.getSelectedPresetTitle();
		Assertions.assertNotNull(firstTitle);

		modal.cyclePreset(false);
		String secondTitle = modal.getSelectedPresetTitle();
		Assertions.assertNotEquals(firstTitle, secondTitle);

		modal.cyclePreset(true);
		Assertions.assertEquals(firstTitle, modal.getSelectedPresetTitle());
	}

	@Test
	@DisplayName("Saving custom preset from modal registers it and sets it as active, while rejecting duplicates")
	void testSaveCustomPresetFromModal() {
		MinionTargetFilterModalScreen modal = new MinionTargetFilterModalScreen(null, CANDIDATES, Set.of(CREEPER, SKELETON));
		modal.saveCurrentAsPreset("My Custom Setup");

		Assertions.assertEquals("My Custom Setup", modal.getSelectedPresetTitle());
		Assertions.assertTrue(modal.isCurrentPresetUserSaved());

		// Attempting to save duplicate title or identical selection is rejected
		int beforeCount = TargetFilterPresetManager.getInstance().getUserPresets().size();
		modal.saveCurrentAsPreset("My Custom Setup");
		modal.saveCurrentAsPreset("Another Title Same Mobs");
		Assertions.assertEquals(beforeCount, TargetFilterPresetManager.getInstance().getUserPresets().size());

		boolean deleted = modal.deleteCurrentPreset();
		Assertions.assertTrue(deleted);
		Assertions.assertFalse(modal.isCurrentPresetUserSaved());
	}

	@Test
	@DisplayName("TargetPresetTitleModalScreen enforces required sanitized custom titles and rejects duplicates")
	void testTargetPresetTitleRequiredAndValidation() throws Exception {
		Assertions.assertEquals("", TargetPresetTitleModalScreen.normalizeTitle(null));
		Assertions.assertEquals("", TargetPresetTitleModalScreen.normalizeTitle("   "));
		Assertions.assertEquals("", TargetPresetTitleModalScreen.normalizeTitle("§c§l"));
		Assertions.assertEquals("Night Patrol", TargetPresetTitleModalScreen.normalizeTitle("  §6Night\t  Patrol\n "));
		Assertions.assertTrue(
			TargetPresetTitleModalScreen.normalizeTitle("A".repeat(60)).length() <= TargetPresetTitleModalScreen.MAX_PRESET_NAME_LENGTH
		);

		MinionTargetFilterModalScreen modal = new MinionTargetFilterModalScreen(null, CANDIDATES, Set.of(CREEPER, SKELETON));
		int before = TargetFilterPresetManager.getInstance().getUserPresets().size();
		modal.saveCurrentAsPreset(null);
		modal.saveCurrentAsPreset("");
		modal.saveCurrentAsPreset("   ");
		modal.saveCurrentAsPreset("§c");
		Assertions.assertEquals(before, TargetFilterPresetManager.getInstance().getUserPresets().size(),
			"Blank, whitespace, or formatting-only titles must never auto-generate Preset N or save");

		modal.saveCurrentAsPreset("  Night   Patrol ");
		Assertions.assertTrue(TargetFilterPresetManager.getInstance().getUserPreset("Night Patrol").isPresent());
		Assertions.assertTrue(
			TargetPresetTitleModalScreen.validatePresetTitle("night  patrol", Set.of(ZOMBIE), CANDIDATES).isPresent(),
			"Duplicate title check must collapse internal whitespace and ignore case"
		);
		Assertions.assertTrue(
			TargetPresetTitleModalScreen.validatePresetTitle("All Hostiles", Set.of(ZOMBIE), CANDIDATES).isPresent(),
			"Built-in preset titles must be rejected"
		);

		String modalSrc = java.nio.file.Files.readString(
			java.nio.file.Path.of("src/client/java/com/example/client/gui/MinionTargetFilterModalScreen.java")
		);
		Assertions.assertTrue(modalSrc.contains("new TargetPresetTitleModalScreen("),
			"Save Preset button must open TargetPresetTitleModalScreen");
		Assertions.assertFalse(modalSrc.contains("\"Preset \" +"),
			"Save Preset must not silently fall back to auto-generated Preset N names");
	}

	@Test
	@DisplayName("Custom submit consumer is invoked with computed disabled mob IDs")
	void testCustomSubmitCallback() {
		List<Identifier> captured = new java.util.ArrayList<>();
		MinionTargetFilterModalScreen modal = new MinionTargetFilterModalScreen(null, CANDIDATES, Set.of(), captured::addAll);

		modal.toggle(ZOMBIE);
		modal.submit();

		Assertions.assertTrue(modal.isSubmitted());
		Assertions.assertTrue(modal.isClosed());
		Assertions.assertEquals(List.of(ZOMBIE), captured);
	}

	@Test
	@DisplayName("Players tab searches by username or Profile ID (UUID), keeps players unselected by default, and emits players on submit")
	void testPlayersTabSearchToggleAndSubmit() {
		java.util.UUID aliceUuid = java.util.UUID.fromString("11111111-2222-3333-4444-555555555555");
		java.util.UUID bobUuid = java.util.UUID.fromString("abcdef01-2345-6789-abcd-ef0123456789");
		java.util.UUID offlineTargetedUuid = java.util.UUID.fromString("99999999-8888-7777-6666-555555555555");

		List<MinionTargetFilterModalScreen.PlayerEntry> onlineCandidates = List.of(
			new MinionTargetFilterModalScreen.PlayerEntry(aliceUuid, "AliceKnight", true),
			new MinionTargetFilterModalScreen.PlayerEntry(bobUuid, "BobBuilder", true)
		);

		List<Identifier> capturedDisabledMobs = new java.util.ArrayList<>();
		List<java.util.UUID> capturedPlayers = new java.util.ArrayList<>();

		MinionTargetFilterModalScreen modal = new MinionTargetFilterModalScreen(
			null,
			CANDIDATES,
			Set.of(),
			Set.of(offlineTargetedUuid),
			onlineCandidates,
			(disabled, players) -> {
				capturedDisabledMobs.addAll(disabled);
				capturedPlayers.addAll(players);
			}
		);

		// Default tab is MOBS; online players default to unselected while saved offline target stays checked
		Assertions.assertEquals(MinionTargetFilterModalScreen.Tab.MOBS, modal.getActiveTab());
		Assertions.assertFalse(modal.isPlayerTargeted(aliceUuid));
		Assertions.assertFalse(modal.isPlayerTargeted(bobUuid));
		Assertions.assertTrue(modal.isPlayerTargeted(offlineTargetedUuid));

		// Selecting all mobs must never auto-select players
		modal.selectAll();
		Assertions.assertFalse(modal.isPlayerTargeted(aliceUuid));
		Assertions.assertFalse(modal.isPlayerTargeted(bobUuid));

		modal.setActiveTab(MinionTargetFilterModalScreen.Tab.PLAYERS);
		Assertions.assertEquals(MinionTargetFilterModalScreen.Tab.PLAYERS, modal.getActiveTab());
		Assertions.assertEquals(3, modal.getFilteredPlayerEntriesCount());

		// Search by partial UUID (dashed)
		modal.setSearchQuery("abcdef01-2345");
		Assertions.assertEquals(1, modal.getFilteredPlayerEntriesCount());
		Assertions.assertEquals(bobUuid, modal.getFilteredPlayerEntries().get(0).uuid());

		// Search by undashed Profile ID substring
		modal.setSearchQuery("111111112222");
		Assertions.assertEquals(1, modal.getFilteredPlayerEntriesCount());
		Assertions.assertEquals(aliceUuid, modal.getFilteredPlayerEntries().get(0).uuid());

		// Search by username (case-insensitive)
		modal.setSearchQuery("aliceknight");
		Assertions.assertEquals(1, modal.getFilteredPlayerEntriesCount());

		// Toggle Alice on and uncheck offline player
		modal.togglePlayer(aliceUuid);
		modal.togglePlayer(offlineTargetedUuid);
		Assertions.assertTrue(modal.isPlayerTargeted(aliceUuid));
		Assertions.assertFalse(modal.isPlayerTargeted(offlineTargetedUuid));

		// Submit emits disabled mobs and targeted players cleanly
		modal.submit();
		Assertions.assertTrue(modal.isSubmitted());
		Assertions.assertTrue(capturedDisabledMobs.isEmpty());
		Assertions.assertEquals(List.of(aliceUuid), capturedPlayers);
	}

	@Test
	@DisplayName("Target Filter sorts Mobs into Overworld, Nether, End, and Modded/Other world sections")
	void testWorldSectionOrderingAndToggle() {
		Identifier blaze = Identifier.ofVanilla("blaze");
		Identifier enderman = Identifier.ofVanilla("enderman");
		Identifier moddedMob = Identifier.of("custommod", "frost_golem");
		List<Identifier> mixed = List.of(enderman, moddedMob, blaze, ZOMBIE, CREEPER, Identifier.ofVanilla("shulker"));

		Assertions.assertEquals(MinionTargetFilterModalScreen.WorldSection.OVERWORLD, MinionTargetFilterModalScreen.classifyWorldSection(ZOMBIE));
		Assertions.assertEquals(MinionTargetFilterModalScreen.WorldSection.NETHER, MinionTargetFilterModalScreen.classifyWorldSection(blaze));
		Assertions.assertEquals(MinionTargetFilterModalScreen.WorldSection.END, MinionTargetFilterModalScreen.classifyWorldSection(enderman));
		Assertions.assertEquals(MinionTargetFilterModalScreen.WorldSection.OTHER, MinionTargetFilterModalScreen.classifyWorldSection(moddedMob));

		MinionTargetFilterModalScreen modal = new MinionTargetFilterModalScreen(null, mixed, Set.of());
		List<MinionTargetFilterModalScreen.Entry> ordered = modal.getFilteredEntries();
		Assertions.assertEquals(6, ordered.size());

		// Overworld (Creeper, Zombie) -> Nether (Blaze) -> End (Enderman, Shulker) -> Modded/Other
		Assertions.assertEquals(CREEPER, ordered.get(0).id());
		Assertions.assertEquals(ZOMBIE, ordered.get(1).id());
		Assertions.assertEquals(blaze, ordered.get(2).id());
		Assertions.assertEquals(enderman, ordered.get(3).id());
		Assertions.assertEquals(Identifier.ofVanilla("shulker"), ordered.get(4).id());
		Assertions.assertEquals(moddedMob, ordered.get(5).id());

		// Toggle entire End section off, then back on
		modal.toggleWorldSection(MinionTargetFilterModalScreen.WorldSection.END);
		Assertions.assertFalse(modal.isAllowed(enderman));
		Assertions.assertFalse(modal.isAllowed(Identifier.ofVanilla("shulker")));
		Assertions.assertTrue(modal.isAllowed(blaze));

		modal.toggleWorldSection(MinionTargetFilterModalScreen.WorldSection.END);
		Assertions.assertTrue(modal.isAllowed(enderman));
		Assertions.assertTrue(modal.isAllowed(Identifier.ofVanilla("shulker")));

		// Filtering by world name ("nether") shows Nether mobs
		modal.setSearchQuery("nether");
		Assertions.assertEquals(1, modal.getFilteredEntriesCount());
		Assertions.assertEquals(blaze, modal.getFilteredEntries().get(0).id());
	}
}
