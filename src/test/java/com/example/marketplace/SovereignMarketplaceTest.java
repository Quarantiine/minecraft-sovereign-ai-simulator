package com.example.marketplace;

import static org.junit.jupiter.api.Assertions.*;

import com.example.blueprint.BlueprintBlock;
import com.example.blueprint.BlueprintRegistry;
import com.example.blueprint.StructureBlueprint;
import com.example.client.gui.BundleDropdownWidget;
import com.example.client.gui.CreatorPinBuildsModalScreen;
import com.example.client.gui.CreatorProfileEditScreen;
import com.example.client.gui.CreatorProfileScreen;
import com.example.client.gui.CreatorFolderDeleteModalScreen;
import com.example.client.gui.CreatorFoldersModalScreen;
import com.example.client.gui.MarketplaceDisclaimerModalScreen;
import com.example.client.gui.MarketplacePublishModalScreen;
import com.example.client.gui.MarketplaceReportModalScreen;
import com.example.client.gui.MarketplaceScreen;
import com.example.client.gui.NotificationDetailScreen;
import com.example.client.gui.RequiredModsModalScreen;
import com.example.client.marketplace.MarketplaceApiClient;
import com.example.client.marketplace.MarketplaceSessionCache;
import com.example.network.BlueprintChunkReassembler;
import com.example.network.ChunkedBlueprintUploadPayload;
import com.example.network.CustomBlueprintSyncReassembler;
import com.example.network.SyncCustomBlueprintsChunkPayload;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Automated unit & contract tests for the Blueprint Marketplace (SBM).
 * Uses headless-safe Unsafe dummy BlockState tokens + injected codecs and source contract verification,
 * matching the repository's JUnit pattern without requiring full Fabric Loom game bootstrap.
 */
public class SovereignMarketplaceTest {

	@BeforeAll
	static void ensureBootstrapFlagSet() {
		try {
			SharedConstants.createGameVersion();
			Bootstrap.initialize();
		} catch (Throwable ignored) {
			// Sets Bootstrap.initialized = true before registry clinit checks even in split headless JUnit
		}
	}

	@AfterEach
	void resetSingletons() {
		BlueprintRegistry.clearCustomBlueprints();
		MarketplaceSessionCache.getInstance().resetClockForTest();
		MarketplaceSessionCache.getInstance().resetContentHasherForTest();
		MarketplaceSessionCache.getInstance().clearAll();
		MarketplaceSessionCache.getInstance().setDiskCacheDir(null);
		MarketplaceCategoryRegistry.getInstance().loadBundledDefaults();
		MarketplaceServerConfig.getInstance().resetToDefaults();
		com.example.client.marketplace.MarketplaceAuthManager.getInstance().clearSessionForTest();
	}

	private static BlockState allocateDummyBlockState() {
		try {
			Field field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
			field.setAccessible(true);
			sun.misc.Unsafe unsafe = (sun.misc.Unsafe) field.get(null);
			return (BlockState) unsafe.allocateInstance(BlockState.class);
		} catch (Throwable t) {
			throw new AssertionError("Failed to allocate dummy BlockState via Unsafe", t);
		}
	}

	private static StructureBlueprint buildSampleTower(int blockCount, BlockState stateA, BlockState stateB) {
		StructureBlueprint.Builder builder = StructureBlueprint.builder("test_watchtower", "Watchtower")
			.description("Compact stone and oak watchtower");
		for (int i = 0; i < blockCount; i++) {
			int x = i % 4;
			int y = i / 16;
			int z = (i / 4) % 4;
			builder.addBlock(new BlockPos(x, y, z), (i % 3 == 0) ? stateA : stateB);
		}
		return builder.build();
	}

	private static MarketplaceModels.BlueprintSummary sampleSummary(String id, String title, String authorUuid, int downloads) {
		return new MarketplaceModels.BlueprintSummary(
			id,
			title,
			"A fine build",
			"castle",
			List.of("medieval", "stone"),
			4,
			3,
			4,
			32,
			List.of(new MarketplaceModels.PaletteEntry("minecraft:stone_bricks", 32)),
			downloads,
			"1.21.1",
			false,
			authorUuid,
			"BuilderAlex",
			false,
			false,
			"2026-11-27T00:00:00Z",
			null
		);
	}

	@Test
	@DisplayName("1. Config production URL, placeholder override, compat tier normalization, and compact counters")
	void testConfigAndModels() {
		assertEquals("https://sovereign-simulator.vercel.app", MarketplaceConfig.getApiBaseUrl());
		assertFalse(MarketplaceConfig.isPlaceholderUrl());
		assertEquals("https://sovereign-simulator.vercel.app/feedback", MarketplaceConfig.getFeedbackUrl());

		String prevOverride = System.getProperty("sbm.apiUrl");
		try {
			System.setProperty("sbm.apiUrl", "https://sovereign-simulator.vercel.app/");
			assertEquals("https://sovereign-simulator.vercel.app", MarketplaceConfig.getApiBaseUrl());
			assertFalse(MarketplaceConfig.isPlaceholderUrl());

			System.setProperty("sbm.apiUrl", "https://YOUR_VERCEL_APP.vercel.app");
			assertTrue(MarketplaceConfig.isPlaceholderUrl());
		} finally {
			if (prevOverride == null) {
				System.clearProperty("sbm.apiUrl");
			} else {
				System.setProperty("sbm.apiUrl", prevOverride);
			}
		}
		assertEquals(12100, MarketplaceConfig.resolveCompatTier("1.21"));
		assertEquals(12100, MarketplaceConfig.resolveCompatTier("1.21.1"));
		assertEquals(12102, MarketplaceConfig.resolveCompatTier("1.21.2"));
		assertEquals(12004, MarketplaceConfig.resolveCompatTier("1.20.4"));
		assertEquals(MarketplaceConfig.MC_COMPAT_TIER, MarketplaceConfig.resolveCompatTier(null));

		assertEquals(64, MarketplaceConfig.MAX_DIM);
		assertEquals(96, MarketplaceConfig.MAX_HEIGHT);
		assertEquals(15, MarketplaceConfig.MIN_PUBLISH_BLOCKS);
		assertEquals(25000, MarketplaceConfig.MAX_BLOCKS);
		assertEquals(4, MarketplaceConfig.MAX_SECONDARY_TAGS);
		assertEquals(3, MarketplaceConfig.MAX_PINNED_BUILDS);

		assertEquals("42", MarketplaceModels.formatCompactCount(42));
		assertEquals("1k", MarketplaceModels.formatCompactCount(1000));
		assertEquals("1.4k", MarketplaceModels.formatCompactCount(1420));
		assertEquals("1.2m", MarketplaceModels.formatCompactCount(1_240_000));
	}

	@Test
	@DisplayName("2. Category registry loads 51 bundled categories, searches, and updates remotely")
	void testCategoryRegistry() {
		MarketplaceCategoryRegistry registry = MarketplaceCategoryRegistry.getInstance();
		List<MarketplaceCategory> active = registry.getActiveCategories();
		assertEquals(51, active.size(), "Expected 51 curated bundled SBM categories");
		assertTrue(registry.isActiveSlug("castle"));
		assertTrue(registry.isActiveSlug("auto_farm"));
		assertTrue(registry.isActiveSlug("crop_farm"));
		assertFalse(registry.isActiveSlug("nonexistent_slug_xyz"));
		assertEquals("Sky Island Port", MarketplaceCategory.formatFallbackDisplayName("sky_island_port"));
		assertEquals("Sky Island Port", registry.getDisplayName("sky_island_port"));

		List<MarketplaceCategory> castleHits = registry.searchActive("castle");
		assertTrue(castleHits.stream().anyMatch(c -> c.slug().equals("castle")));

		registry.setRemoteCategories(List.of(
			new MarketplaceCategory("floating_citadel", "Floating Citadel", "Styles & Landmarks", 1, true),
			new MarketplaceCategory("castle", "Castle", "Defense & Military", 2, false)
		));
		assertTrue(registry.isActiveSlug("floating_citadel"));
		assertFalse(registry.isActiveSlug("castle"));
		assertEquals("Floating Citadel", registry.getDisplayName("floating_citadel"));
	}

	@Test
	@DisplayName("3. Social platform regex validation allows valid handles and blocks URLs/shorteners")
	void testSocialHandleValidation() {
		assertTrue(MarketplaceSocialPlatform.YOUTUBE.isValidHandle("@BuildMaster_1"));
		assertTrue(MarketplaceSocialPlatform.TWITCH.isValidHandle("build_master"));
		assertTrue(MarketplaceSocialPlatform.BUYMEACOFFEE.isValidHandle("sovereign.dev"));
		assertTrue(MarketplaceSocialPlatform.CURSEFORGE.isValidHandle("MinoCraft99"));
		assertTrue(MarketplaceSocialPlatform.X.isValidHandle("mino_mc"));
		assertTrue(MarketplaceSocialPlatform.TIKTOK.isValidHandle("mino.builds"));
		assertTrue(MarketplaceSocialPlatform.INSTAGRAM.isValidHandle("mino.builds_mc"));

		// Blank returns false for individual handle syntax (cleared at UI/save layer)
		assertFalse(MarketplaceSocialPlatform.YOUTUBE.isValidHandle(""));

		// URLs, slashes, shorteners, Discord invites, and scripts must be rejected
		assertFalse(MarketplaceSocialPlatform.YOUTUBE.isValidHandle("https://youtube.com/@test"));
		assertFalse(MarketplaceSocialPlatform.TWITCH.isValidHandle("twitch.tv/user"));
		assertFalse(MarketplaceSocialPlatform.X.isValidHandle("user/path"));
		assertFalse(MarketplaceSocialPlatform.BUYMEACOFFEE.isValidHandle("discord.gg/abc"));
		assertFalse(MarketplaceSocialPlatform.CURSEFORGE.isValidHandle("<script>alert(1)</script>"));
		assertFalse(MarketplaceSocialPlatform.TWITCH.isValidHandle("ab"));

		assertEquals("https://www.youtube.com/@Mino", MarketplaceSocialPlatform.YOUTUBE.buildCanonicalUrl("Mino"));
		assertEquals("https://buymeacoffee.com/Mino", MarketplaceSocialPlatform.BUYMEACOFFEE.buildCanonicalUrl("@Mino"));
		assertEquals("Mino", MarketplaceSocialPlatform.normalizeHandleInput(" @Mino "));
		assertEquals(MarketplaceSocialPlatform.CURSEFORGE, MarketplaceSocialPlatform.fromKey("curseforge"));
		assertEquals(MarketplaceSocialPlatform.BUYMEACOFFEE, MarketplaceSocialPlatform.fromKey("buymeacoffee"));
		assertNull(MarketplaceSocialPlatform.fromKey("modrinth"), "Modrinth handle option must be removed");
	}

	@Test
	@DisplayName("4. BlueprintJsonCodec lossless indexed round-trip, unknown block skip, bounds, hash & sbm_ IDs")
	void testBlueprintJsonCodecRuntimeAndContracts() throws IOException {
		BlockState stairState = allocateDummyBlockState();
		BlockState stoneState = allocateDummyBlockState();
		Function<BlockState, String> encoder = s -> s == stairState
			? "minecraft:oak_stairs[facing=east,half=top]"
			: (s == stoneState ? "minecraft:stone_bricks" : "minecraft:air");
		Function<String, BlockState> decoder = spec -> {
			if ("minecraft:oak_stairs[facing=east,half=top]".equals(spec)) return stairState;
			if ("minecraft:stone_bricks".equals(spec)) return stoneState;
			return null;
		};

		StructureBlueprint original = buildSampleTower(20, stairState, stoneState);
		JsonObject payloadObj = BlueprintJsonCodec.encodePayloadObject(original, encoder);
		assertEquals(2, payloadObj.getAsJsonArray("palette").size());
		assertEquals(20, payloadObj.getAsJsonArray("blocks").size());

		// Inject unknown modded block + duplicate coordinate + out-of-bounds coordinate
		JsonObject injected = payloadObj.deepCopy();
		JsonArray palette = injected.getAsJsonArray("palette");
		int unknownIdx = palette.size();
		palette.add("somemod:nonexistent_block");
		JsonArray unknownTuple = new JsonArray();
		unknownTuple.add(9);
		unknownTuple.add(9);
		unknownTuple.add(9);
		unknownTuple.add(unknownIdx);
		injected.getAsJsonArray("blocks").add(unknownTuple);

		JsonArray dupTuple = new JsonArray();
		dupTuple.add(0);
		dupTuple.add(0);
		dupTuple.add(0);
		dupTuple.add(1);
		injected.getAsJsonArray("blocks").add(dupTuple);

		StructureBlueprint decoded = BlueprintJsonCodec.decodeBlueprint(
			injected, "rt_id", "Watchtower", "desc", decoder, s -> s != null
		);
		assertEquals("rt_id", decoded.getId());
		assertEquals("Watchtower", decoded.getName());
		assertEquals(20, decoded.getBlockCount());
		assertEquals(stairState, decoded.getBlocks().stream().filter(b -> b.offset().equals(new BlockPos(0, 0, 0))).findFirst().orElseThrow().state());

		// 64x96x64 bounds validation: reject X > 64 and Y > 96, accept Y == 96
		JsonObject oversized = new JsonObject();
		JsonArray p2 = new JsonArray();
		p2.add("minecraft:stone_bricks");
		oversized.add("palette", p2);
		JsonArray b2 = new JsonArray();
		JsonArray tA = new JsonArray();
		tA.add(0); tA.add(0); tA.add(0); tA.add(0);
		JsonArray tB = new JsonArray();
		tB.add(70); tB.add(0); tB.add(0); tB.add(0);
		b2.add(tA); b2.add(tB);
		oversized.add("blocks", b2);
		assertThrows(IllegalArgumentException.class, () ->
			BlueprintJsonCodec.decodeBlueprint(oversized, "big", "Big", "", decoder, s -> s != null));

		JsonObject tallValid = new JsonObject();
		tallValid.add("palette", p2);
		JsonArray bTallValid = new JsonArray();
		JsonArray tvA = new JsonArray(); tvA.add(0); tvA.add(0); tvA.add(0); tvA.add(0);
		JsonArray tvB = new JsonArray(); tvB.add(0); tvB.add(95); tvB.add(0); tvB.add(0);
		bTallValid.add(tvA); bTallValid.add(tvB);
		tallValid.add("blocks", bTallValid);
		StructureBlueprint tallDecoded = BlueprintJsonCodec.decodeBlueprint(tallValid, "tall_ok", "Tall", "", decoder, s -> s != null);
		assertEquals(96, tallDecoded.getBoundingBox().getBlockCountY());

		JsonObject tallInvalid = new JsonObject();
		tallInvalid.add("palette", p2);
		JsonArray bTallInvalid = new JsonArray();
		JsonArray tiA = new JsonArray(); tiA.add(0); tiA.add(0); tiA.add(0); tiA.add(0);
		JsonArray tiB = new JsonArray(); tiB.add(0); tiB.add(96); tiB.add(0); tiB.add(0);
		bTallInvalid.add(tiA); bTallInvalid.add(tiB);
		tallInvalid.add("blocks", bTallInvalid);
		assertThrows(IllegalArgumentException.class, () ->
			BlueprintJsonCodec.decodeBlueprint(tallInvalid, "tall_bad", "TooTall", "", decoder, s -> s != null));

		// Deterministic SHA-256 content hash across different block insertion order
		StructureBlueprint bpA = StructureBlueprint.builder("a", "N1")
			.addBlock(new BlockPos(0, 0, 0), stairState)
			.addBlock(new BlockPos(1, 0, 0), stoneState)
			.build();
		StructureBlueprint bpB = StructureBlueprint.builder("b", "N2")
			.addBlock(new BlockPos(1, 0, 0), stoneState)
			.addBlock(new BlockPos(0, 0, 0), stairState)
			.build();
		assertEquals(
			BlueprintJsonCodec.computeContentHash(bpA, encoder),
			BlueprintJsonCodec.computeContentHash(bpB, encoder)
		);

		// Deterministic canonical sbm_ ID + collision-safe sbm_ import IDs
		assertEquals("sbm_watchtower", BlueprintJsonCodec.canonicalImportId("Watchtower"));
		assertEquals("sbm_watchtower", BlueprintJsonCodec.canonicalImportId("sbm_watchtower"));
		List<StructureBlueprint> existing = List.of(
			StructureBlueprint.builder("sbm_watchtower", "Watchtower").build(),
			StructureBlueprint.builder("sbm_watchtower_2", "Watchtower").build()
		);
		assertEquals("sbm_watchtower_3", BlueprintJsonCodec.resolveUniqueImportId("watchtower", existing));

		// Verify source contracts for real registry-backed methods (Bed OCCUPIED, unknown check, modded stripping)
		String codecSrc = Files.readString(Path.of("src/main/java/com/example/marketplace/BlueprintJsonCodec.java"), StandardCharsets.UTF_8);
		assertTrue(codecSrc.contains("BedBlock.OCCUPIED"));
		assertTrue(codecSrc.contains("Registries.BLOCK.containsId"));
		assertTrue(codecSrc.contains("MarketplaceConfig.MIN_PUBLISH_BLOCKS"));
		assertTrue(codecSrc.contains("MarketplaceConfig.MAX_BLOCKS"));
		assertTrue(codecSrc.contains("MarketplaceModCompat.isOwnOrVanillaNamespace(id.getNamespace())"));
		assertTrue(codecSrc.contains("BlueprintBlock.isSurvivalPlaceableBlock"));
	}

	@Test
	@DisplayName("5. BlueprintFileIO sanitizes filenames and safely ignores corrupt local .blueprint.json files")
	void testBlueprintFileIO(@TempDir Path tempDir) throws IOException {
		assertEquals("my_castle_v2", BlueprintFileIO.sanitizeFilename("My Castle v2!!"));
		assertEquals("blueprint", BlueprintFileIO.sanitizeFilename("   "));
		assertTrue(BlueprintFileIO.scanLocalBlueprints(tempDir.resolve("missing")).isEmpty());

		Files.writeString(tempDir.resolve("broken.blueprint.json"), "{not-valid-json", StandardCharsets.UTF_8);
		Files.writeString(tempDir.resolve("ignored.txt"), "hello", StandardCharsets.UTF_8);
		assertTrue(BlueprintFileIO.scanLocalBlueprints(tempDir).isEmpty(), "Corrupt JSON must be skipped safely");

		// Safe local .blueprint.json deletion guards
		Path targetFile = tempDir.resolve("broken.blueprint.json");
		assertTrue(BlueprintFileIO.deleteLocalBlueprint(targetFile, tempDir));
		assertFalse(Files.exists(targetFile));
		assertFalse(BlueprintFileIO.deleteLocalBlueprint(targetFile, tempDir), "Deleting already-missing file returns false");
		assertFalse(BlueprintFileIO.deleteLocalBlueprint(null, tempDir));
		assertThrows(IllegalArgumentException.class,
			() -> BlueprintFileIO.deleteLocalBlueprint(tempDir.resolve("ignored.txt"), tempDir),
			"Non-.blueprint.json files must be rejected");
		Path outsideFile = tempDir.getParent().resolve("outside.blueprint.json");
		assertThrows(IllegalArgumentException.class,
			() -> BlueprintFileIO.deleteLocalBlueprint(outsideFile, tempDir),
			"Path traversal outside blueprints directory must be rejected");

		String ioSrc = Files.readString(Path.of("src/main/java/com/example/marketplace/BlueprintFileIO.java"), StandardCharsets.UTF_8);
		assertTrue(ioSrc.contains("FILE_EXTENSION = \".blueprint.json\""));
		assertTrue(ioSrc.contains("BlueprintJsonCodec.encodeFullFileObject"));
		assertTrue(ioSrc.contains("BlueprintJsonCodec.decodeBlueprint"));

		String marketSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/MarketplaceScreen.java"), StandardCharsets.UTF_8);
		assertTrue(marketSrc.contains("deleteLocalBtn")
			&& marketSrc.contains("confirmDeleteLocalBtn")
			&& marketSrc.contains("BlueprintFileIO.deleteLocalBlueprint(")
			&& marketSrc.contains("renderDeleteLocalFileModal("));
	}

	@Test
	@DisplayName("6. Session cache enforces bounded LRU and applies real-time optimistic writes")
	void testSessionCacheLruAndRealTimeWrites(@TempDir Path diskDir) throws IOException {
		MarketplaceSessionCache cache = MarketplaceSessionCache.getInstance();
		cache.setDiskCacheDir(diskDir);

		// Bounded LRU on feedPages (max 100)
		for (int i = 0; i < 105; i++) {
			MarketplaceSessionCache.FeedQueryKey k = new MarketplaceSessionCache.FeedQueryKey(
				MarketplaceModels.FeedTab.TRENDING, "", "q" + i, "", 0, 5);
			cache.putFeedPage(k, MarketplaceModels.PagedBlueprints.empty(0, 5));
		}
		assertNull(cache.getFeedPage(new MarketplaceSessionCache.FeedQueryKey(
			MarketplaceModels.FeedTab.TRENDING, "", "q0", "", 0, 5)), "Oldest LRU feed entry should be evicted");
		assertNotNull(cache.getFeedPage(new MarketplaceSessionCache.FeedQueryKey(
			MarketplaceModels.FeedTab.TRENDING, "", "q104", "", 0, 5)));

		// Bounded LRU on payload RAM cache (max 5) + disk cache file persistence
		BlockState dummyA = allocateDummyBlockState();
		BlockState dummyB = allocateDummyBlockState();
		StructureBlueprint bp0 = buildSampleTower(16, dummyA, dummyB);
		JsonObject dummyRaw = new JsonObject();
		dummyRaw.addProperty("formatVersion", 1);
		cache.putCachedPayload("bp_0", dummyRaw, bp0);
		assertTrue(Files.isRegularFile(diskDir.resolve("bp_0.json")));

		cache.setDiskCacheDir(null);
		for (int i = 1; i <= 5; i++) {
			StructureBlueprint b = buildSampleTower(16, dummyA, dummyB);
			cache.putCachedPayload("bp_" + i, dummyRaw, b);
		}
		assertNull(cache.getCachedPayload("bp_0", null), "Oldest RAM payload should be evicted after 5 newer puts");
		assertNotNull(cache.getCachedPayload("bp_5", null), "Most recent RAM payload should stay cached");

		// Real-time optimistic write updates (publish -> patch -> install -> follow -> delete)
		String authorUuid = "11111111-1111-1111-1111-111111111111";
		MarketplaceSessionCache.FeedQueryKey newestKey = new MarketplaceSessionCache.FeedQueryKey(
			MarketplaceModels.FeedTab.NEWEST, "", "", "", 0, 5);
		cache.putFeedPage(newestKey, MarketplaceModels.PagedBlueprints.empty(0, 5));
		MarketplaceSessionCache.FeedQueryKey followingKey = new MarketplaceSessionCache.FeedQueryKey(
			MarketplaceModels.FeedTab.FOLLOWING, "", "", "", 0, 5);
		cache.putFeedPage(followingKey, MarketplaceModels.PagedBlueprints.empty(0, 5));

		cache.putCreatorProfile(new MarketplaceModels.CreatorProfile(
			authorUuid, "BuilderAlex", "Old bio", false, Map.of(), List.of("bp_new"),
			10, 5, 0, false, true, false, List.of()
		));
		assertTrue(cache.getCreatorProfile(authorUuid).founder());

		MarketplaceModels.BlueprintSummary published = sampleSummary("bp_new", "Sky Keep", authorUuid, 0);
		cache.onOwnBlueprintPublished(published);
		assertEquals(1, cache.getFeedPage(newestKey).items().size());
		assertEquals("Sky Keep", cache.getCreatorProfile(authorUuid).builds().get(0).title());

		MarketplaceModels.BlueprintSummary patched = sampleSummary("bp_new", "Sky Keep v2", authorUuid, 0);
		cache.onOwnBlueprintUpdated(patched);
		assertEquals("Sky Keep v2", cache.getFeedPage(newestKey).items().get(0).title());
		assertEquals("Sky Keep v2", cache.getCreatorProfile(authorUuid).builds().get(0).title());

		cache.onBlueprintInstalled("bp_new", 42);
		assertTrue(cache.hasInstalledThisSession("bp_new"));
		assertEquals(42, cache.getFeedPage(newestKey).items().get(0).downloads());

		cache.onFollowToggled(authorUuid, true, 11);
		assertTrue(cache.getCreatorProfile(authorUuid).viewerFollowing());
		assertEquals(11, cache.getCreatorProfile(authorUuid).followerCount());
		assertNull(cache.getFeedPage(followingKey), "Following feed should invalidate on follow toggle");

		cache.onOwnBlueprintDeleted("bp_new", authorUuid);
		assertTrue(cache.getFeedPage(newestKey).items().isEmpty());
		assertTrue(cache.getCreatorProfile(authorUuid).pinnedBlueprintIds().isEmpty());
		assertEquals(0, cache.getCreatorProfile(authorUuid).blueprintCount());
	}

	@Test
	@DisplayName("7. SBM screens disable blur & mod maintains CurseForge/Modrinth startup privacy + server packet guards")
	void testScreensBlurAndComplianceContracts() throws NoSuchMethodException, IOException {
		Class<?>[] sbmScreens = {
			MarketplaceScreen.class,
			CreatorProfileScreen.class,
			CreatorProfileEditScreen.class,
			CreatorPinBuildsModalScreen.class,
			MarketplacePublishModalScreen.class,
			MarketplaceReportModalScreen.class,
			RequiredModsModalScreen.class,
			CreatorFoldersModalScreen.class,
			CreatorFolderDeleteModalScreen.class,
			MarketplaceDisclaimerModalScreen.class
		};
		for (Class<?> screenClass : sbmScreens) {
			Method method = screenClass.getDeclaredMethod("applyBlur", float.class);
			assertNotNull(method, screenClass.getSimpleName() + " must override applyBlur(float)");
		}

		String modMain = Files.readString(Path.of("src/main/java/com/example/ExampleMod.java"), StandardCharsets.UTF_8);
		String modClient = Files.readString(Path.of("src/client/java/com/example/client/ExampleModClient.java"), StandardCharsets.UTF_8);
		for (String src : List.of(modMain, modClient)) {
			assertFalse(src.contains("HttpClient"), "Mod startup entrypoint must never instantiate HttpClient");
			assertFalse(src.contains("HttpURLConnection"), "Mod startup entrypoint must never open HTTP connections");
			assertFalse(src.contains("joinServer"), "Mod startup entrypoint must never invoke Mojang joinServer");
			assertFalse(src.contains("MarketplaceApiClient"), "Mod startup entrypoint must never call MarketplaceApiClient");
		}

		String modNet = Files.readString(Path.of("src/main/java/com/example/network/ModNetworking.java"), StandardCharsets.UTF_8);
		assertTrue(modNet.contains("BlueprintBlock.isSurvivalPlaceableBlock"), "Server packet handler must sanitize blocks");
		assertTrue(modNet.contains("MarketplaceConfig.MAX_BLOCKS"), "Server packet handler must enforce MAX_BLOCKS");
		assertTrue(modNet.contains("MarketplaceConfig.MAX_DIM"), "Server packet handler must enforce MAX_DIM");
		assertTrue(modNet.contains("MarketplaceConfig.MAX_HEIGHT"), "Server packet handler must enforce MAX_HEIGHT");
		assertTrue(modNet.contains("ChunkedBlueprintUploadPayload.ID"), "ModNetworking must register chunked upload C2S payload");
		assertTrue(modNet.contains("MarketplaceServerConfig"), "ModNetworking must enforce server admin kill switches");
	}

	@Test
	@DisplayName("8. Chunked GZIP C2S upload stays beneath 32 KB Netty cap, reassembles out-of-order, and blocks zip-bombs")
	void testChunkedBlueprintUploadAndReassembler() throws IOException {
		BlockState stoneState = allocateDummyBlockState();
		BlockState oakState = allocateDummyBlockState();
		Function<BlockState, String> encoder = s -> s == stoneState
			? "minecraft:stone_bricks"
			: (s == oakState ? "minecraft:oak_planks" : "minecraft:air");
		Function<String, BlockState> decoder = spec -> {
			if ("minecraft:stone_bricks".equals(spec)) return stoneState;
			if ("minecraft:oak_planks".equals(spec)) return oakState;
			return null;
		};

		// Build a 10,000-block structure (25x16x25) — far larger than raw 32 KB C2S single-packet limit
		StructureBlueprint.Builder bigBuilder = StructureBlueprint.builder("sbm_grand_fortress", "Grand Fortress")
			.description("10k block stress structure");
		for (int x = 0; x < 25; x++) {
			for (int y = 0; y < 16; y++) {
				for (int z = 0; z < 25; z++) {
					bigBuilder.addBlock(new BlockPos(x, y, z), ((x + y + z) % 2 == 0) ? stoneState : oakState);
				}
			}
		}
		StructureBlueprint bigBp = bigBuilder.build();
		assertEquals(10_000, bigBp.getBlockCount());

		List<ChunkedBlueprintUploadPayload> chunks = ChunkedBlueprintUploadPayload.encodeToChunks(bigBp, true, encoder);
		assertFalse(chunks.isEmpty());
		for (ChunkedBlueprintUploadPayload chunk : chunks) {
			assertTrue(chunk.data().length <= ChunkedBlueprintUploadPayload.MAX_CHUNK_BYTES,
				"Every chunk must stay well beneath Minecraft 1.21's 32,767-byte C2S Netty limit");
			assertTrue(chunk.marketplaceImport());
		}

		// Reassemble in reverse order to verify out-of-order safety
		BlueprintChunkReassembler reassembler = new BlueprintChunkReassembler();
		java.util.UUID playerUuid = java.util.UUID.randomUUID();
		BlueprintChunkReassembler.AcceptResult finalResult = null;
		for (int i = chunks.size() - 1; i >= 0; i--) {
			finalResult = reassembler.acceptChunk(playerUuid, chunks.get(i), decoder, s -> s != null);
			if (i > 0) {
				assertEquals(BlueprintChunkReassembler.Status.IN_PROGRESS, finalResult.status());
			}
		}
		assertNotNull(finalResult);
		assertEquals(BlueprintChunkReassembler.Status.COMPLETED, finalResult.status());
		assertEquals(10_000, finalResult.completed().blueprint().getBlockCount());
		assertEquals("sbm_grand_fortress", finalResult.completed().blueprint().getId());
		assertTrue(finalResult.completed().marketplaceImport());
		assertEquals(0, reassembler.getActiveTransferCount(), "Completed transfer must release player buffer");

		// Zip-bomb protection: >1 MB decompressed payload must be rejected cleanly
		byte[] hugeZeros = new byte[ChunkedBlueprintUploadPayload.MAX_UNCOMPRESSED_BYTES + 4096];
		byte[] zipBomb = ChunkedBlueprintUploadPayload.compressGzip(hugeZeros);
		assertTrue(zipBomb.length < ChunkedBlueprintUploadPayload.MAX_CHUNK_BYTES, "Sanity: bomb fits in 1 chunk compressed");
		assertThrows(IOException.class, () ->
			ChunkedBlueprintUploadPayload.decompressGzipBounded(zipBomb, ChunkedBlueprintUploadPayload.MAX_UNCOMPRESSED_BYTES));

		BlueprintChunkReassembler.AcceptResult bombRes = reassembler.acceptChunk(
			playerUuid,
			new ChunkedBlueprintUploadPayload(java.util.UUID.randomUUID(), 0, 1, true, zipBomb),
			decoder,
			s -> s != null
		);
		assertEquals(BlueprintChunkReassembler.Status.REJECTED, bombRes.status());

		// Disconnect cleanup frees partial buffers
		if (chunks.size() == 1) {
			ChunkedBlueprintUploadPayload half = new ChunkedBlueprintUploadPayload(java.util.UUID.randomUUID(), 0, 2, true, new byte[]{1, 2, 3});
			assertEquals(BlueprintChunkReassembler.Status.IN_PROGRESS, reassembler.acceptChunk(playerUuid, half, decoder, s -> s != null).status());
		} else {
			assertEquals(BlueprintChunkReassembler.Status.IN_PROGRESS, reassembler.acceptChunk(playerUuid, chunks.get(0), decoder, s -> s != null).status());
		}
		assertEquals(1, reassembler.getActiveTransferCount());
		reassembler.clearPlayer(playerUuid);
		assertEquals(0, reassembler.getActiveTransferCount());
	}

	@Test
	@DisplayName("9. MarketplaceServerConfig persists admin kill switches and clamps out-of-range values")
	void testMarketplaceServerConfig(@TempDir Path tempDir) throws IOException {
		Path cfgFile = tempDir.resolve("marketplace_server.json");
		MarketplaceServerConfig cfg = MarketplaceServerConfig.getInstance();

		// Auto-creates defaults if missing
		cfg.loadOrCreate(cfgFile);
		assertTrue(Files.isRegularFile(cfgFile));
		assertTrue(cfg.isAllowCloudMarketplaceImports());
		assertEquals(MarketplaceConfig.MAX_BLOCKS, cfg.getMaxServerImportBlocks());
		assertEquals(0, cfg.getImportCooldownSeconds());

		// Custom SMP admin limits & clamping
		Files.writeString(cfgFile, """
			{
			  "allowCloudMarketplaceImports": false,
			  "maxServerImportBlocks": 5000,
			  "importCooldownSeconds": 120
			}
			""", StandardCharsets.UTF_8);
		cfg.loadOrCreate(cfgFile);
		assertFalse(cfg.isAllowCloudMarketplaceImports());
		assertEquals(5000, cfg.getMaxServerImportBlocks());
		assertEquals(120, cfg.getImportCooldownSeconds());

		// Clamping extreme values
		cfg.updateValues(true, 999_999, -50);
		assertEquals(MarketplaceConfig.MAX_BLOCKS, cfg.getMaxServerImportBlocks());
		assertEquals(0, cfg.getImportCooldownSeconds());
	}

	@Test
	@DisplayName("10. Chunked GZIP S2C sync handles 100,000+ block catalogs beneath 1 MB limit with order & disconnect safety")
	void testChunkedS2CCustomBlueprintSync() throws IOException {
		BlockState stoneState = allocateDummyBlockState();
		BlockState oakState = allocateDummyBlockState();
		Function<BlockState, String> encoder = s -> s == stoneState
			? "minecraft:stone_bricks"
			: (s == oakState ? "minecraft:oak_planks" : "minecraft:air");
		Function<String, BlockState> decoder = spec -> {
			if ("minecraft:stone_bricks".equals(spec)) return stoneState;
			if ("minecraft:oak_planks".equals(spec)) return oakState;
			return null;
		};

		// Five 20,000-block builds = 100,000 total blocks (would exceed Minecraft 1.21's 1 MB raw S2C cap)
		java.util.List<StructureBlueprint> catalog = new java.util.ArrayList<>();
		for (int b = 0; b < 5; b++) {
			StructureBlueprint.Builder builder = StructureBlueprint.builder("sbm_mega_" + b, "Mega Build " + b)
				.description("Catalog stress item " + b);
			for (int x = 0; x < 25; x++) {
				for (int y = 0; y < 32; y++) {
					for (int z = 0; z < 25; z++) {
						builder.addBlock(new BlockPos(x, y, z), ((x + y + z + b) % 2 == 0) ? stoneState : oakState);
					}
				}
			}
			catalog.add(builder.build());
		}
		assertEquals(100_000, SyncCustomBlueprintsChunkPayload.countTotalBlocks(catalog));
		assertTrue(SyncCustomBlueprintsChunkPayload.countTotalBlocks(catalog) > SyncCustomBlueprintsChunkPayload.CHUNKED_SYNC_BLOCK_THRESHOLD);

		List<SyncCustomBlueprintsChunkPayload> chunks = SyncCustomBlueprintsChunkPayload.encodeToChunks(catalog, encoder);
		assertFalse(chunks.isEmpty());
		for (SyncCustomBlueprintsChunkPayload chunk : chunks) {
			assertTrue(chunk.data().length <= SyncCustomBlueprintsChunkPayload.MAX_CHUNK_BYTES,
				"Every S2C chunk must stay far beneath Minecraft 1.21's 1,048,576-byte S2C limit");
		}

		// Reassemble in reverse order to verify ordering & completeness
		CustomBlueprintSyncReassembler reassembler = new CustomBlueprintSyncReassembler();
		java.util.Optional<List<StructureBlueprint>> completed = java.util.Optional.empty();
		for (int i = chunks.size() - 1; i >= 0; i--) {
			completed = reassembler.acceptChunk(chunks.get(i), decoder, s -> s != null);
			if (i > 0) {
				assertTrue(completed.isEmpty());
				assertTrue(reassembler.hasPendingSync());
			}
		}
		assertTrue(completed.isPresent());
		assertFalse(reassembler.hasPendingSync());
		assertEquals(5, completed.get().size());
		assertEquals("sbm_mega_0", completed.get().get(0).getId());
		assertEquals("sbm_mega_4", completed.get().get(4).getId());
		assertEquals(20_000, completed.get().get(0).getBlockCount());

		// Verify ModNetworking & ModClientNetworking wire S2C chunking + rejection reconciliation
		String modNet = Files.readString(Path.of("src/main/java/com/example/network/ModNetworking.java"), StandardCharsets.UTF_8);
		String clientNet = Files.readString(Path.of("src/client/java/com/example/client/network/ModClientNetworking.java"), StandardCharsets.UTF_8);
		assertTrue(modNet.contains("SyncCustomBlueprintsChunkPayload.ID"));
		assertTrue(modNet.contains("rejectCustomBlueprint"));
		assertTrue(clientNet.contains("SyncCustomBlueprintsChunkPayload.ID"));

		// Prevent HttpClient callback starvation deadlock (never share blocking fixed executor with HttpClient)
		String apiClientSrc = Files.readString(Path.of("src/client/java/com/example/client/marketplace/MarketplaceApiClient.java"), StandardCharsets.UTF_8);
		assertFalse(apiClientSrc.contains(".executor(this.executor)"),
			"HttpClient must not share the blocking worker pool or concurrent http.send() calls will deadlock on connect");

		// Prevent ghost deleted blueprint buttons in CommandScepterScreen
		String scepterSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/CommandScepterScreen.java"), StandardCharsets.UTF_8);
		assertTrue(scepterSrc.contains("btn.visible = showBlueprintCatalog && btn.visible;"),
			"updateControlsVisibility must preserve hidden empty blueprint slots after deletion");
	}

	@Test
	@DisplayName("11. Notifications parsing, deep/external link routing, 7-per-page cap, and local broadcast read persistence")
	void testNotificationModelsCacheAndContracts(@TempDir Path tempDir) throws Exception {
		assertEquals(7, MarketplaceScreen.NOTIF_PAGE_SIZE, "Notification dropdown must show 7 items per page");

		JsonObject root = new JsonObject();
		root.addProperty("unreadCount", 2);
		JsonArray items = new JsonArray();

		JsonObject ext = new JsonObject();
		ext.addProperty("id", 101L);
		ext.addProperty("kind", "ANNOUNCEMENT");
		ext.addProperty("senderLabel", "Quarantiine");
		ext.addProperty("senderBadge", "FOUNDER");
		ext.addProperty("title", "Patch 1.3.0");
		ext.addProperty("body", "New castle pieces are live!");
		ext.addProperty("linkUrl", "https://sovereign-simulator.vercel.app/docs");
		ext.addProperty("linkLabel", "Read Notes");
		ext.addProperty("global", true);
		ext.addProperty("pinned", true);
		ext.addProperty("read", false);
		ext.addProperty("createdAt", "2026-11-28T12:00:00Z");
		items.add(ext);

		JsonObject bp = new JsonObject();
		bp.addProperty("id", 102L);
		bp.addProperty("kind", "FEATURED");
		bp.addProperty("senderLabel", "Quarantiine");
		bp.addProperty("senderBadge", "FOUNDER");
		bp.addProperty("title", "Your Blueprint Was Featured!");
		bp.addProperty("body", "Awesome tower!");
		bp.addProperty("linkUrl", "sbm://blueprint/oak_tower_7");
		bp.addProperty("linkLabel", "View Featured Blueprint");
		bp.addProperty("global", false);
		bp.addProperty("pinned", false);
		bp.addProperty("read", false);
		bp.addProperty("createdAt", "2026-11-28T13:00:00Z");
		items.add(bp);

		JsonObject cr = new JsonObject();
		cr.addProperty("id", 103L);
		cr.addProperty("kind", "OFFICIAL");
		cr.addProperty("senderLabel", "Quarantiine");
		cr.addProperty("senderBadge", "FOUNDER");
		cr.addProperty("title", "Official Builder");
		cr.addProperty("body", "Congrats!");
		cr.addProperty("linkUrl", "sbm://creator/ee5d4219-f846-4a8c-86a6-c34cd16f072c");
		cr.addProperty("global", false);
		cr.addProperty("pinned", false);
		cr.addProperty("read", true);
		cr.addProperty("createdAt", "2026-11-28T11:00:00Z");
		items.add(cr);

		root.add("items", items);

		MarketplaceModels.NotificationFeed parsed = MarketplaceApiClient.parseNotificationFeed(root, true);
		assertEquals(3, parsed.items().size());
		assertEquals(2, parsed.unreadCount());
		assertTrue(parsed.authenticated());

		MarketplaceModels.NotificationItem n0 = parsed.items().get(0);
		assertTrue(n0.hasLink());
		assertTrue(n0.isExternalLink());
		assertFalse(n0.isBlueprintDeepLink());
		assertEquals("sovereign-simulator.vercel.app", n0.extractHostDomain());

		MarketplaceModels.NotificationItem n1 = parsed.items().get(1);
		assertTrue(n1.isBlueprintDeepLink());
		assertEquals("oak_tower_7", n1.extractDeepLinkTarget());

		MarketplaceModels.NotificationItem n2 = parsed.items().get(2);
		assertTrue(n2.isCreatorDeepLink());
		assertEquals("ee5d4219-f846-4a8c-86a6-c34cd16f072c", n2.extractDeepLinkTarget());

		// Optimistic read decrement & local broadcast persistence
		MarketplaceSessionCache cache = MarketplaceSessionCache.getInstance();
		cache.setDiskCacheDir(tempDir);
		cache.putNotifications(parsed);
		cache.markNotificationReadOptimistic(101L);
		assertEquals(1, cache.getCachedNotificationsSnapshot().unreadCount());
		cache.markAllNotificationsReadOptimistic();
		assertEquals(0, cache.getCachedNotificationsSnapshot().unreadCount());

		cache.markLocalBroadcastRead(101L);
		assertTrue(cache.isLocalBroadcastRead(101L));
		assertTrue(Files.isRegularFile(tempDir.resolve("read_broadcasts.json")));

		// NotificationDetailScreen must override applyBlur(float) to avoid MC 1.21 double-blur crash
		Method blurMethod = NotificationDetailScreen.class.getDeclaredMethod("applyBlur", float.class);
		assertNotNull(blurMethod);
		assertEquals("§6[♛ Mod Founder]", NotificationDetailScreen.formatSenderBadge("FOUNDER"));
		assertEquals("§e[★ Featured]", NotificationDetailScreen.formatKindTag("FEATURED"));
		assertTrue(NotificationDetailScreen.isAppealNotificationUrl(
				"https://sovereign-simulator.vercel.app/feedback?type=APPEAL&profileId=ee5d4219-f846-4a8c-86a6-c34cd16f072c&restriction=ACCOUNT_BAN"));
		assertFalse(NotificationDetailScreen.isAppealNotificationUrl(
				"https://sovereign-simulator.vercel.app/feedback?type=BUG"));
		assertFalse(NotificationDetailScreen.isAppealNotificationUrl("sbm://blueprint/castle_1"));
		String builtAppeal = CreatorProfileScreen.buildAppealUrl(
				"EE5D4219-F846-4A8C-86A6-C34CD16F072C", "ACCOUNT_BAN");
		assertTrue(builtAppeal.contains("/feedback?type=APPEAL&profileId=ee5d4219-f846-4a8c-86a6-c34cd16f072c&restriction=ACCOUNT_BAN"));
		assertEquals("https://sovereign-simulator.vercel.app/feedback?profileId=ee5d4219-f846-4a8c-86a6-c34cd16f072c",
				MarketplaceScreen.buildFeedbackUrlWithProfileId("EE5D4219-F846-4A8C-86A6-C34CD16F072C"));
		assertEquals(MarketplaceConfig.getFeedbackUrl(), MarketplaceScreen.buildFeedbackUrlWithProfileId(null));
	}

	@Test
	@DisplayName("12. Authenticated requests resolve root-relative API paths against the SBM base URL and never leak the JWT to foreign hosts")
	void testAuthorizedRequestUrlResolution() throws Exception {
		String base = MarketplaceConfig.getApiBaseUrl();

		// Regression: notification endpoints were passed as bare "/api/v1/..." paths -> URI.create() threw.
		assertEquals(base + "/api/v1/notifications?filter=all",
				MarketplaceApiClient.resolveApiUrl("/api/v1/notifications?filter=all"));
		assertEquals(base + "/api/v1/notifications/read",
				MarketplaceApiClient.resolveApiUrl("  /api/v1/notifications/read  "));

		// Already-absolute URLs on the configured origin pass through unchanged
		assertEquals(base + "/api/v1/blueprints/publish",
				MarketplaceApiClient.resolveApiUrl(base + "/api/v1/blueprints/publish"));

		// Foreign origins, look-alike hosts, schemeless hosts, blanks and nulls are rejected
		assertThrows(IOException.class, () -> MarketplaceApiClient.resolveApiUrl("https://evil.example.com/api/v1/notifications"));
		assertThrows(IOException.class, () -> MarketplaceApiClient.resolveApiUrl(base + ".evil.example.com/api/v1/notifications"));
		assertThrows(IOException.class, () -> MarketplaceApiClient.resolveApiUrl("api/v1/notifications"));
		assertThrows(IOException.class, () -> MarketplaceApiClient.resolveApiUrl("   "));
		assertThrows(IOException.class, () -> MarketplaceApiClient.resolveApiUrl(null));

		// Nobody is considered authenticated until they explicitly complete a Mojang session proof
		assertFalse(com.example.client.marketplace.MarketplaceAuthManager.getInstance().hasAuthenticatedThisSession());
	}

	@Test
	@DisplayName("13. Auth verify parses banned status cleanly without dead 403 rejection and allows live unban re-verification")
	void testAuthVerifyBannedFlagAndSessionRenewal() throws Exception {
		var auth = com.example.client.marketplace.MarketplaceAuthManager.getInstance();
		java.util.UUID testUuid = java.util.UUID.fromString("ee5d4219-f846-4a8c-86a6-c34cd16f072c");

		assertFalse(auth.isAccountBanned());
		assertFalse(auth.hasActiveSession());
		assertFalse(auth.hasAuthenticatedThisSession());

		// Banned user receives 200 OK with read-only JWT + banned=true
		JsonObject bannedVerify = new JsonObject();
		bannedVerify.addProperty("token", "jwt-read-only-token");
		bannedVerify.addProperty("expiresInSeconds", 1800);
		bannedVerify.addProperty("username", "BuilderAlex");
		bannedVerify.addProperty("banned", true);
		assertEquals("jwt-read-only-token", auth.applyVerifyResponseJson(bannedVerify, testUuid, "Fallback"));
		assertTrue(auth.hasActiveSession());
		assertTrue(auth.hasAuthenticatedThisSession());
		assertTrue(auth.isAccountBanned());
		assertEquals(testUuid, auth.getCurrentSessionUuidOrNull());
		assertEquals("BuilderAlex", auth.getCurrentUsername());

		// Write retry while banned invalidates cached JWT so backend /auth/verify is re-checked live,
		// while preserving hasAuthenticatedThisSession() for read-only personal notifications.
		auth.refreshBanStatusOnWriteRetry();
		assertFalse(auth.hasActiveSession());
		assertTrue(auth.hasAuthenticatedThisSession());
		assertTrue(auth.isAccountBanned());

		// After admin unbans, fresh verify response clears accountBanned
		JsonObject unbannedVerify = new JsonObject();
		unbannedVerify.addProperty("token", "jwt-full-token");
		unbannedVerify.addProperty("expiresInSeconds", 1800);
		unbannedVerify.addProperty("banned", false);
		assertEquals("jwt-full-token", auth.applyVerifyResponseJson(unbannedVerify, testUuid, "BuilderAlex"));
		assertTrue(auth.hasActiveSession());
		assertFalse(auth.isAccountBanned());

		// Dead 403 branch in MarketplaceAuthManager.ensureSessionToken must be removed
		String authSrc = Files.readString(
				Path.of("src/client/java/com/example/client/marketplace/MarketplaceAuthManager.java"),
				StandardCharsets.UTF_8);
		assertFalse(authSrc.contains("verifyRes.statusCode() == 403"),
				"Dead 403 check on /api/v1/auth/verify must be removed since backend returns 200 with banned: true");
	}

	@Test
	@DisplayName("14. Session readiness, restricted-block error clarity, and HTTP vs offline error formatting")
	void testSessionReadinessBlockValidationAndErrorFormatting() throws Exception {
		var auth = com.example.client.marketplace.MarketplaceAuthManager.getInstance();

		// Offline/LEGACY/missing-token sessions produce a clear sign-in error before any block validation runs
		assertNotNull(com.example.client.marketplace.MarketplaceAuthManager.validateSessionForOnlineAuth(null));
		net.minecraft.client.session.Session legacySession = new net.minecraft.client.session.Session(
				"Player1",
				java.util.UUID.randomUUID(),
				"0",
				java.util.Optional.empty(),
				java.util.Optional.empty(),
				net.minecraft.client.session.Session.AccountType.LEGACY);
		assertEquals(com.example.client.marketplace.MarketplaceAuthManager.OFFLINE_SESSION_REQUIRED_NOTICE,
				com.example.client.marketplace.MarketplaceAuthManager.validateSessionForOnlineAuth(legacySession));

		net.minecraft.client.session.Session msaSession = new net.minecraft.client.session.Session(
				"BuilderAlex",
				java.util.UUID.randomUUID(),
				"valid-msa-access-token",
				java.util.Optional.empty(),
				java.util.Optional.empty(),
				net.minecraft.client.session.Session.AccountType.MSA);
		assertNull(com.example.client.marketplace.MarketplaceAuthManager.validateSessionForOnlineAuth(msaSession));

		// Error formatting distinguishes rate limits, server errors, auth failures, and real network offline errors
		assertTrue(MarketplaceApiClient.formatFetchErrorMessage(
				new MarketplaceApiClient.ApiStatusException(429, "Too many requests")).contains("Rate limited"));
		assertFalse(MarketplaceApiClient.formatFetchErrorMessage(
				new MarketplaceApiClient.ApiStatusException(500, "Database error")).contains("Offline Mode"));
		assertEquals("Blueprint not found", MarketplaceApiClient.formatFetchErrorMessage(
				new MarketplaceApiClient.ApiStatusException(404, "Blueprint not found")));
		assertTrue(MarketplaceApiClient.formatFetchErrorMessage(
				new java.net.ConnectException("Connection refused")).contains("Offline / Network unreachable"));
		assertEquals("Custom auth message", MarketplaceApiClient.formatFetchErrorMessage(
				new com.example.client.marketplace.MarketplaceAuthManager.OfflineAccountException("Custom auth message")));

		// Restricted vanilla blocks show exact sample names and expose hasStrippableBlocks() without modded blocks
		BlockState stoneToken = allocateDummyBlockState();
		BlockState barrierToken = allocateDummyBlockState();
		BlockState buddingToken = allocateDummyBlockState();
		StructureBlueprint.Builder mixedBuilder = StructureBlueprint.builder("test_mixed", "Mixed");
		for (int i = 0; i < 16; i++) {
			mixedBuilder.addBlock(new BlockPos(i % 4, 0, i / 4), stoneToken);
		}
		mixedBuilder.addBlock(new BlockPos(0, 1, 0), barrierToken);
		mixedBuilder.addBlock(new BlockPos(1, 1, 0), buddingToken);
		StructureBlueprint mixed = mixedBuilder.build();

		java.util.function.Predicate<BlockState> isAirFn = s -> false;
		java.util.function.Predicate<BlockState> survivalFn = s -> s != barrierToken;
		Function<BlockState, net.minecraft.util.Identifier> idFn = s -> {
			if (s == barrierToken) return net.minecraft.util.Identifier.of("minecraft", "barrier");
			if (s == buddingToken) return net.minecraft.util.Identifier.of("minecraft", "budding_amethyst");
			return net.minecraft.util.Identifier.of("minecraft", "stone");
		};
		Function<BlockState, String> labelFn = s -> idFn.apply(s).getPath();

		BlueprintJsonCodec.PublishValidationResult res = BlueprintJsonCodec.validateForPublish(
				mixed, isAirFn, survivalFn, idFn, labelFn);
		assertFalse(res.valid());
		assertFalse(res.hasModdedBlocks());
		assertTrue(res.hasRestrictedBlocks());
		assertTrue(res.hasStrippableBlocks(), "Strip button must be available for restricted blocks even with 0 modded blocks");
		assertEquals(2, res.strippedIllegalCount());
		assertTrue(res.errorMessage().contains("barrier"), "Error must name offending block IDs: " + res.errorMessage());
		assertTrue(res.errorMessage().contains("budding_amethyst"), "Error must flag budding_amethyst: " + res.errorMessage());

		StructureBlueprint stripped = BlueprintJsonCodec.stripNonVanillaBlocks(mixed, isAirFn, survivalFn, idFn);
		assertTrue(BlueprintJsonCodec.validateForPublish(stripped, isAirFn, survivalFn, idFn, labelFn).valid());
		assertEquals(16, stripped.getBlockCount());

		// Auth check precedes validateForPublish in Publish modal and guards Profile "offline" path
		String publishSrc = Files.readString(
				Path.of("src/client/java/com/example/client/gui/MarketplacePublishModalScreen.java"),
				StandardCharsets.UTF_8);
		int authIdx = publishSrc.indexOf("getOnlineSessionIssue()");
		int submitIdx = publishSrc.indexOf("private void submit()");
		int authInSubmitIdx = publishSrc.indexOf("getOnlineSessionIssue()", submitIdx);
		int valInSubmitIdx = publishSrc.indexOf("BlueprintJsonCodec.validateForPublish", submitIdx);
		assertTrue(authIdx > 0 && authInSubmitIdx > submitIdx && authInSubmitIdx < valInSubmitIdx,
				"MarketplacePublishModalScreen.submit() must check online session before block validation");

		String profileSrc = Files.readString(
				Path.of("src/client/java/com/example/client/gui/CreatorProfileScreen.java"),
				StandardCharsets.UTF_8);
		assertTrue(profileSrc.contains("\"offline\".equalsIgnoreCase(this.creatorUuid)"),
				"CreatorProfileScreen must handle offline UUID locally without querying /api/v1/creators/offline");

		assertNotNull(auth);
	}

	@Test
	@DisplayName("15. Auto-modded publish validation, paletteColors, decode missing-block report, safe mod URLs, and ModdedFilter caching")
	void testAutoModdedBlueprintsAndCompatibilityGating(@TempDir Path tempDir) throws IOException {
		BlockState stoneToken = allocateDummyBlockState();
		BlockState createToken = allocateDummyBlockState();
		BlockState ownModToken = allocateDummyBlockState();
		BlockState barrierToken = allocateDummyBlockState();

		StructureBlueprint.Builder moddedBuilder = StructureBlueprint.builder("modded_factory", "Create Factory");
		for (int i = 0; i < 12; i++) {
			moddedBuilder.addBlock(new BlockPos(i % 4, 0, i / 4), stoneToken);
		}
		for (int i = 0; i < 6; i++) {
			moddedBuilder.addBlock(new BlockPos(i % 3, 1, i / 3), createToken);
		}
		moddedBuilder.addBlock(new BlockPos(3, 1, 0), ownModToken);
		moddedBuilder.addBlock(new BlockPos(3, 1, 1), barrierToken);
		StructureBlueprint mixedModded = moddedBuilder.build();

		java.util.function.Predicate<BlockState> isAirFn = s -> false;
		java.util.function.Predicate<BlockState> survivalFn = s -> s != barrierToken;
		Function<BlockState, net.minecraft.util.Identifier> idFn = s -> {
			if (s == createToken) return net.minecraft.util.Identifier.of("create", "brass_casing");
			if (s == ownModToken) return net.minecraft.util.Identifier.of(com.example.ExampleMod.MOD_ID, "custom_marker");
			if (s == barrierToken) return net.minecraft.util.Identifier.of("minecraft", "barrier");
			return net.minecraft.util.Identifier.of("minecraft", "stone_bricks");
		};
		Function<BlockState, String> labelFn = s -> idFn.apply(s).toString();

		// Restricted block blocks publish, while modded blocks + own mod blocks are detected cleanly
		BlueprintJsonCodec.PublishValidationResult badRes = BlueprintJsonCodec.validateForPublish(
			mixedModded, isAirFn, survivalFn, idFn, labelFn, s -> s == createToken, MarketplaceModCompat::formatFallbackModName
		);
		assertFalse(badRes.valid());
		assertTrue(badRes.hasRestrictedBlocks());
		assertTrue(badRes.hasStrippableBlocks());
		assertTrue(badRes.hasModdedBlocks());
		assertTrue(badRes.hasModdedBlockEntities());
		assertEquals(6, badRes.moddedBlockCount());
		assertEquals(1, badRes.requiredMods().size(), "Own mod namespace must be excluded from requiredMods");
		assertEquals("create", badRes.requiredMods().get(0).modId());

		// stripRestrictedBlocks removes ONLY barrier while preserving modded Create + own mod blocks
		StructureBlueprint cleanModded = BlueprintJsonCodec.stripRestrictedBlocks(mixedModded, isAirFn, survivalFn, idFn);
		assertEquals(19, cleanModded.getBlockCount());
		BlueprintJsonCodec.PublishValidationResult okRes = BlueprintJsonCodec.validateForPublish(
			cleanModded, isAirFn, survivalFn, idFn, labelFn, s -> s == createToken, MarketplaceModCompat::formatFallbackModName
		);
		assertTrue(okRes.valid(), "Valid modded blueprint must pass publish validation without stripping modded blocks");
		assertFalse(okRes.hasStrippableBlocks());
		assertTrue(okRes.hasModdedBlocks());
		assertEquals(6, okRes.moddedBlockCount());
		assertEquals("Create", okRes.requiredMods().get(0).displayName());

		// Encode with paletteColors and decode in an environment lacking 'create'
		JsonObject encoded = BlueprintJsonCodec.encodePayloadObject(
			cleanModded,
			s -> idFn.apply(s).toString(),
			s -> s == createToken ? "#C89B3C" : "#888888"
		);
		assertEquals(encoded.getAsJsonArray("palette").size(), encoded.getAsJsonArray("paletteColors").size());

		Function<String, BlockState> vanillaOnlyDecoder = spec -> {
			if ("minecraft:stone_bricks".equals(spec)) return stoneToken;
			if ((com.example.ExampleMod.MOD_ID + ":custom_marker").equals(spec)) return ownModToken;
			return null;
		};
		BlueprintJsonCodec.DecodedBlueprintResult decodeReport = BlueprintJsonCodec.decodeBlueprintWithReport(
			encoded, "modded_factory", "Create Factory", "", vanillaOnlyDecoder, s -> s != null
		);
		assertTrue(decodeReport.hasMissingBlocks());
		assertEquals(6, decodeReport.missingBlockCount());
		assertEquals(19, decodeReport.totalSourceBlocks());
		assertEquals(List.of("create"), decodeReport.missingNamespaces());
		assertEquals(6, decodeReport.missingNamespaceCounts().get("create"));
		assertTrue(decodeReport.missingBlockIds().contains("create:brass_casing"));

		// 100%-missing modded blueprint returns 0 blocks cleanly without throwing bounds errors
		JsonObject allModded = new JsonObject();
		JsonArray pal = new JsonArray();
		pal.add("create:brass_casing");
		allModded.add("palette", pal);
		JsonArray blks = new JsonArray();
		JsonArray t = new JsonArray();
		t.add(0); t.add(0); t.add(0); t.add(0);
		blks.add(t);
		allModded.add("blocks", blks);
		allModded.addProperty("name", "Pure Create Build");
		BlueprintJsonCodec.DecodedBlueprintResult allMissing = BlueprintJsonCodec.decodeBlueprintWithReport(
			allModded, "pure_create", "Pure Create Build", "", s -> null, s -> s != null
		);
		assertEquals(0, allMissing.blueprint().getBlockCount());
		assertEquals(1, allMissing.missingBlockCount());
		assertEquals(List.of("create"), allMissing.missingNamespaces());

		// Local scanner keeps 100%-modded .blueprint.json files and tags them modded
		Files.writeString(tempDir.resolve("pure_create.blueprint.json"), BlueprintJsonCodec.COMPACT_GSON.toJson(allModded), StandardCharsets.UTF_8);
		List<MarketplaceModels.BlueprintSummary> localScanned = BlueprintFileIO.scanLocalBlueprints(tempDir);
		assertEquals(1, localScanned.size());
		assertTrue(localScanned.get(0).modded());
		assertEquals("create", localScanned.get(0).requiredMods().get(0).modId());

		// Safe mod download URL validation & query URLs
		assertTrue(MarketplaceModCompat.isAllowedModDownloadUrl("https://modrinth.com/mod/create"));
		assertTrue(MarketplaceModCompat.isAllowedModDownloadUrl("https://www.curseforge.com/minecraft/mc-mods/create"));
		assertFalse(MarketplaceModCompat.isAllowedModDownloadUrl("https://evil.example.com/create.jar"));
		assertFalse(MarketplaceModCompat.isAllowedModDownloadUrl("http://modrinth.com/mod/create"));
		assertFalse(MarketplaceModCompat.isAllowedModDownloadUrl("https://user@modrinth.com/mod/create"));
		assertTrue(MarketplaceModCompat.isKnownNonDownloadableNamespace("kubejs"));
		assertFalse(MarketplaceModCompat.isKnownNonDownloadableNamespace("create"));
		assertEquals("Biomes O Plenty", MarketplaceModCompat.formatFallbackModName("biomes_o_plenty"));

		MarketplaceModels.RequiredMod mrMod = new MarketplaceModels.RequiredMod("create", "Create", "https://evil.example.com/bad");
		assertEquals("", mrMod.downloadUrl(), "Disallowed download URLs must be stripped");
		assertTrue(MarketplaceModCompat.buildModrinthUrl(mrMod).startsWith("https://modrinth.com/mods?q=Create"));
		assertTrue(MarketplaceModCompat.buildCurseForgeUrl(mrMod).startsWith("https://www.curseforge.com/minecraft/search?"));

		// ModdedFilter matching & cache key separation
		MarketplaceSessionCache cache = MarketplaceSessionCache.getInstance();
		MarketplaceSessionCache.FeedQueryKey allKey = new MarketplaceSessionCache.FeedQueryKey(
			MarketplaceModels.FeedTab.NEWEST, MarketplaceModels.ModdedFilter.ALL, "", "", "", 0, 5);
		MarketplaceSessionCache.FeedQueryKey vanillaKey = new MarketplaceSessionCache.FeedQueryKey(
			MarketplaceModels.FeedTab.NEWEST, MarketplaceModels.ModdedFilter.VANILLA, "", "", "", 0, 5);
		MarketplaceSessionCache.FeedQueryKey moddedKey = new MarketplaceSessionCache.FeedQueryKey(
			MarketplaceModels.FeedTab.NEWEST, MarketplaceModels.ModdedFilter.MODDED, "", "", "", 0, 5);
		cache.putFeedPage(allKey, MarketplaceModels.PagedBlueprints.empty(0, 5));
		cache.putFeedPage(vanillaKey, MarketplaceModels.PagedBlueprints.empty(0, 5));
		cache.putFeedPage(moddedKey, MarketplaceModels.PagedBlueprints.empty(0, 5));

		MarketplaceModels.BlueprintSummary moddedPub = new MarketplaceModels.BlueprintSummary(
			"bp_mod_1", "Create Mill", "desc", "redstone", List.of(),
			4, 4, 4, 20, List.of(), 0, "1.21", false, "u1", "Builder", false, false, "2026-12-01",
			null, true, List.of(mrMod), 6
		);
		cache.onOwnBlueprintPublished(moddedPub);
		assertEquals(1, cache.getFeedPage(allKey).items().size());
		assertEquals(0, cache.getFeedPage(vanillaKey).items().size(), "Modded publish must not enter VANILLA feed cache");
		assertEquals(1, cache.getFeedPage(moddedKey).items().size());

		// ModNetworking rejects 0-block sanitized payloads
		String netSrc = Files.readString(Path.of("src/main/java/com/example/network/ModNetworking.java"), StandardCharsets.UTF_8);
		assertTrue(netSrc.contains("if (safeBlocks.isEmpty())"));
	}

	@Test
	@DisplayName("16. Auth status exceptions, multi-cause unwrapping, and unified GUI write error paths")
	void testUnifiedMarketplaceErrorFormattingAndGuards() throws Exception {
		// Auth HTTP errors parse JSON "error" fields and fall back to prefix + status on non-JSON
		var auth429 = com.example.client.marketplace.MarketplaceAuthManager.statusException(
				"Auth challenge failed",
				mockHttpResponse(429, "{\"error\":\"Too many auth challenges\"}"));
		assertEquals(429, auth429.getStatusCode());
		assertEquals("Too many auth challenges", auth429.getMessage());
		assertTrue(MarketplaceApiClient.formatFetchErrorMessage(auth429).contains("Rate limited"));

		var auth502 = com.example.client.marketplace.MarketplaceAuthManager.statusException(
				"Mojang session verification failed",
				mockHttpResponse(502, "<html>Bad Gateway</html>"));
		assertEquals(502, auth502.getStatusCode());
		assertEquals("Mojang session verification failed (HTTP 502)", auth502.getMessage());
		assertTrue(MarketplaceApiClient.formatFetchErrorMessage(auth502).contains("waking up or unavailable"));

		// Deeply nested causes unwrap cleanly through CompletionException / RuntimeException
		Throwable nestedTimeout = new java.util.concurrent.CompletionException(
				new RuntimeException("outer", new java.net.http.HttpTimeoutException("request timed out")));
		String formattedTimeout = MarketplaceApiClient.formatFetchErrorMessage(nestedTimeout);
		assertTrue(formattedTimeout.contains("Offline / Network unreachable"));
		assertTrue(formattedTimeout.contains("request timed out"));

		Throwable nested403 = new java.util.concurrent.CompletionException(
				new RuntimeException(new MarketplaceApiClient.ApiStatusException(403, "Your SBM account is suspended.")));
		assertEquals("Your SBM account is suspended.", MarketplaceApiClient.formatFetchErrorMessage(nested403));

		// OfflineAccountException preserves full notice without 70-char truncation
		String offlineNotice = com.example.client.marketplace.MarketplaceAuthManager.OFFLINE_SESSION_REQUIRED_NOTICE;
		assertEquals(offlineNotice, MarketplaceApiClient.formatFetchErrorMessage(
				new java.util.concurrent.CompletionException(
						new com.example.client.marketplace.MarketplaceAuthManager.OfflineAccountException(offlineNotice))));

		// Placeholder IllegalStateException stays clear instead of claiming "Offline / Network unreachable"
		assertEquals("Not configured", MarketplaceApiClient.formatFetchErrorMessage(
				new java.util.concurrent.CompletionException(new IllegalStateException("Not configured"))));

		// Source invariants across API client & GUIs
		String apiSrc = Files.readString(
				Path.of("src/client/java/com/example/client/marketplace/MarketplaceApiClient.java"),
				StandardCharsets.UTF_8);
		assertFalse(apiSrc.contains("throw new RuntimeException(compactError(e), e);"),
				"Write/profile futures must wrap errors via formatFetchErrorMessage instead of compactError");

		String marketSrc = Files.readString(
				Path.of("src/client/java/com/example/client/gui/MarketplaceScreen.java"),
				StandardCharsets.UTF_8);
		assertFalse(marketSrc.contains("statusNotice = \"Offline Mode\""),
				"MarketplaceScreen.loadActiveView must route failures through formatFetchErrorMessage");

		String profileSrc = Files.readString(
				Path.of("src/client/java/com/example/client/gui/CreatorProfileScreen.java"),
				StandardCharsets.UTF_8);
		assertFalse(profileSrc.contains("\"Unable to load profile.\""),
				"CreatorProfileScreen error handlers must use MarketplaceApiClient.formatFetchErrorMessage");

		// Download origin detection, UUID normalization, and creator search cache isolation
		assertTrue(BlueprintJsonCodec.isMarketplaceImportId("sbm_watchtower"));
		assertTrue(BlueprintJsonCodec.isMarketplaceImportId("sbm_remix_castle_123"));
		assertFalse(BlueprintJsonCodec.isMarketplaceImportId("custom_watchtower"));
		assertFalse(BlueprintJsonCodec.isMarketplaceImportId(null));

		assertTrue(com.example.client.marketplace.MarketplaceAuthManager.sameUuid(
				"550e8400-e29b-41d4-a716-446655440000",
				"550E8400E29B41D4A716446655440000"));
		assertFalse(com.example.client.marketplace.MarketplaceAuthManager.sameUuid(
				"550e8400-e29b-41d4-a716-446655440000",
				"660e8400-e29b-41d4-a716-446655440000"));

		MarketplaceSessionCache cache = MarketplaceSessionCache.getInstance();
		cache.clearAll();
		var allCreators = new MarketplaceModels.PagedCreators(List.of(), 0, 15, 0, false);
		var searchedCreators = new MarketplaceModels.PagedCreators(
				List.of(new MarketplaceModels.CreatorSummary("550e8400-e29b-41d4-a716-446655440000", "Alex", 2, false, false, 1, 10)),
				0, 15, 1, false);
		cache.putTopCreatorsPage(0, 15, "", allCreators);
		cache.putTopCreatorsPage(0, 15, "Alex", searchedCreators);
		assertEquals(0, cache.getTopCreatorsPage(0, 15, "").items().size());
		assertEquals(1, cache.getTopCreatorsPage(0, 15, "alex").items().size());
		cache.onFollowToggled("550e8400-e29b-41d4-a716-446655440000", true, 3);
		assertNull(cache.getTopCreatorsPage(0, 15, "alex"));

		// 3D quad hit-testing picks front-most visible block face across CW/CCW windings
		BlockState backState = allocateDummyBlockState();
		BlockState frontState = allocateDummyBlockState();
		long[] sortBuf = {
			(((long) Float.floatToIntBits(1.0F)) << 32) | 0L,
			(((long) Float.floatToIntBits(5.0F)) << 32) | 1L
		};
		float[] qx = {
			10, 30, 30, 10,
			20, 20, 40, 40 // reversed winding
		};
		float[] qy = {
			10, 10, 30, 30,
			10, 30, 30, 10
		};
		BlockState[] states = { backState, frontState };
		assertSame(frontState, com.example.client.gui.Blueprint3DPreviewWidget.pickHoveredQuad(25, 20, sortBuf, 2, qx, qy, states));
		assertSame(backState, com.example.client.gui.Blueprint3DPreviewWidget.pickHoveredQuad(15, 20, sortBuf, 2, qx, qy, states));
		assertNull(com.example.client.gui.Blueprint3DPreviewWidget.pickHoveredQuad(5, 5, sortBuf, 2, qx, qy, states));

		// Personal notification delete guard & optimistic cache removal
		MarketplaceModels.NotificationItem milestone = new MarketplaceModels.NotificationItem(
			10L, "MILESTONE", "SBM", "SYSTEM", "25 Downloads", "Congrats", null, null, false, false, false, "2026-12-01T00:00:00Z", "");
		MarketplaceModels.NotificationItem announcement = new MarketplaceModels.NotificationItem(
			11L, "ANNOUNCEMENT", "Admin", "ADMIN", "News", "Body", null, null, true, false, false, "2026-12-01T00:00:00Z", "");
		MarketplaceModels.NotificationItem pinnedWarn = new MarketplaceModels.NotificationItem(
			12L, "ADMIN_MESSAGE", "Admin", "ADMIN", "Mute", "Muted", "https://sovereign-simulator.vercel.app/feedback?type=APPEAL", "Appeal", false, true, false, "2026-12-01T00:00:00Z", "");
		MarketplaceModels.NotificationItem strikeNotice = new MarketplaceModels.NotificationItem(
			13L, "MODERATION_STRIKE", "System", "SYSTEM", "Strike", "Warning", null, null, false, false, false, "2026-12-01T00:00:00Z", "");
		assertTrue(milestone.canDelete());
		assertFalse(announcement.canDelete());
		assertFalse(pinnedWarn.canDelete());
		assertFalse(strikeNotice.canDelete());

		cache.putNotifications(new MarketplaceModels.NotificationFeed(List.of(milestone, announcement), 2, true));
		cache.removeNotificationOptimistic(10L);
		assertEquals(1, cache.getCachedNotificationsSnapshot().items().size());
		assertEquals(1, cache.getCachedNotificationsSnapshot().unreadCount());

		// Standing parser (/api/v1/creators/me/status)
		JsonObject stJson = com.google.gson.JsonParser.parseString(
			"{\"strikeTier\":2,\"effectiveTier\":1,\"banned\":false,\"publishRestrictedUntil\":\"2026-12-08T00:00:00Z\"}"
		).getAsJsonObject();
		MarketplaceModels.CreatorStanding st = MarketplaceApiClient.parseCreatorStanding(stJson);
		assertEquals(2, st.strikeTier());
		assertEquals(1, st.effectiveTier());
		assertFalse(st.banned());
		assertTrue(st.hasAnyRestriction());
	}

	@Test
	@DisplayName("17. Lazy 1-hour TTL expires feeds, top creators, profiles, and categories with edge-case guards")
	void testHourlyLazyCacheTtlAndEdgeCases() throws Exception {
		assertEquals(3_600_000L, MarketplaceConfig.FEED_CACHE_TTL_MS);

		MarketplaceSessionCache cache = MarketplaceSessionCache.getInstance();
		java.util.concurrent.atomic.AtomicLong fakeNow = new java.util.concurrent.atomic.AtomicLong(1_000_000_000L);
		cache.setClockForTest(fakeNow::get);
		cache.clearAll();

		MarketplaceSessionCache.FeedQueryKey page0Key = new MarketplaceSessionCache.FeedQueryKey(
			MarketplaceModels.FeedTab.NEWEST, "", "", "", 0, 5);
		MarketplaceSessionCache.FeedQueryKey page1Key = new MarketplaceSessionCache.FeedQueryKey(
			MarketplaceModels.FeedTab.NEWEST, "", "", "", 1, 5);
		MarketplaceSessionCache.FeedQueryKey followingKey = new MarketplaceSessionCache.FeedQueryKey(
			MarketplaceModels.FeedTab.FOLLOWING, "", "", "", 0, 5);

		String authorA = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
		String authorB = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb";
		MarketplaceModels.BlueprintSummary build1 = sampleSummary("bp_1", "Build One", authorA, 3);
		MarketplaceModels.PagedBlueprints page0Data = new MarketplaceModels.PagedBlueprints(List.of(build1), 0, 5, 6, true);
		MarketplaceModels.PagedBlueprints page1Data = new MarketplaceModels.PagedBlueprints(List.of(sampleSummary("bp_2", "Build Two", authorB, 1)), 1, 5, 6, false);

		cache.putFeedPage(page0Key, page0Data);
		cache.putTopCreatorsPage(0, 15, "", new MarketplaceModels.PagedCreators(
			List.of(new MarketplaceModels.CreatorSummary(authorA, "Alpha", 5, false, false, 1, 3)), 0, 15, 1, false));
		cache.putCreatorProfile(new MarketplaceModels.CreatorProfile(
			authorA, "Alpha", "Bio A", false, Map.of(), List.of(), 5, 3, 1, false, false, false, List.of(build1)));
		cache.markCategoriesFetched();

		// At +50 minutes, page1 joins the same feed epoch while profile B gets its own later timestamp
		fakeNow.addAndGet(50L * 60L * 1000L);
		cache.putFeedPage(page1Key, page1Data);
		cache.putCreatorProfile(new MarketplaceModels.CreatorProfile(
			authorB, "Beta", "Bio B", false, Map.of(), List.of(), 2, 1, 1, false, false, false, List.of()));

		// Optimistic install patch at +55m works immediately without extending the 1-hour feed epoch
		fakeNow.addAndGet(5L * 60L * 1000L);
		cache.onBlueprintInstalled("bp_1", 10);
		assertEquals(10, cache.getFeedPage(page0Key).items().get(0).downloads());
		assertNotNull(cache.getTopCreatorsPage(0, 15, ""));
		assertNotNull(cache.getCreatorProfile(authorA));
		assertTrue(cache.isCategoriesFetchedThisSession());

		// Just before 1 hour (59m 59.999s): everything cached at t=0 is still fresh
		fakeNow.set(1_000_000_000L + MarketplaceConfig.FEED_CACHE_TTL_MS - 1L);
		assertNotNull(cache.getFeedPage(page0Key));
		assertNotNull(cache.getFeedPage(page1Key));
		assertNotNull(cache.getTopCreatorsPage(0, 15, ""));
		assertNotNull(cache.getCreatorProfile(authorA));
		assertTrue(cache.isCategoriesFetchedThisSession());

		// At exact 1-hour mark (60m 00s): feed epoch, top creators, profile A, and categories expire;
		// profile B (only 10m old) stays fresh; stale fallback still holds old pages until replaced.
		fakeNow.set(1_000_000_000L + MarketplaceConfig.FEED_CACHE_TTL_MS);
		assertNull(cache.getFeedPage(page0Key));
		assertNull(cache.getFeedPage(page1Key));
		assertNotNull(cache.getStaleFeedPage(page0Key), "Transient offline fallback should retain stale page until next fresh epoch");
		assertNull(cache.getTopCreatorsPage(0, 15, ""));
		assertNotNull(cache.getStaleTopCreatorsPage(0, 15, ""));
		assertNull(cache.getCreatorProfile(authorA));
		assertNotNull(cache.getCreatorProfile(authorB), "Per-profile TTL should keep newer profile B fresh");
		assertFalse(cache.isCategoriesFetchedThisSession());

		// Writing a fresh page in the new hour evicts old-epoch page1 so pagination stays consistent
		MarketplaceModels.PagedBlueprints freshPage0 = new MarketplaceModels.PagedBlueprints(
			List.of(sampleSummary("bp_3", "Fresh Build", authorB, 0)), 0, 5, 7, true);
		cache.putFeedPage(page0Key, freshPage0);
		assertEquals("bp_3", cache.getFeedPage(page0Key).items().get(0).id());
		assertNull(cache.getFeedPage(page1Key));
		assertNull(cache.getStaleFeedPage(page1Key));

		// Clock moving backward (NTP jump) safely expires entries instead of sticking forever
		fakeNow.set(1_000_000_000L);
		assertNull(cache.getFeedPage(page0Key));
		assertNull(cache.getCreatorProfile(authorB));

		// In-flight async guards: stale generation after clearAll() & stale followingEpoch after follow toggle
		long genBeforeClear = cache.getCacheGeneration();
		long followBeforeToggle = cache.getFollowingEpoch();
		fakeNow.set(2_000_000_000L);
		cache.clearAll();
		cache.putFeedPageIfCurrent(page0Key, freshPage0, fakeNow.get(), genBeforeClear, followBeforeToggle);
		assertNull(cache.getFeedPage(page0Key), "Stale fetch from before clearAll() must not repopulate cache");

		long genNow = cache.getCacheGeneration();
		long followNow = cache.getFollowingEpoch();
		cache.onFollowToggled(authorA, true, 6);
		cache.putFeedPageIfCurrent(followingKey, freshPage0, fakeNow.get(), genNow, followNow);
		assertNull(cache.getFeedPage(followingKey), "Stale FOLLOWING fetch from before follow toggle must be dropped");

		// Optimistic publish after feed expiry clears stale epoch instead of mutating expired data
		cache.putFeedPage(page0Key, page0Data);
		fakeNow.addAndGet(MarketplaceConfig.FEED_CACHE_TTL_MS + 1_000L);
		cache.onOwnBlueprintPublished(sampleSummary("bp_new", "Late Publish", authorA, 0));
		assertNull(cache.getFeedPage(page0Key));
		assertNull(cache.getStaleFeedPage(page0Key));

		// MarketplaceScreen banner copy reflects hourly refresh
		String screenSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/MarketplaceScreen.java"), StandardCharsets.UTF_8);
		assertTrue(screenSrc.contains("Marketplace feeds refresh every hour."));
		assertFalse(screenSrc.contains("Marketplace feeds refresh on game restart."));
	}

	@Test
	@DisplayName("18. Creator folder/bundle config validation, JSON parsing, cache lifecycle, and dual-mode delete phrase")
	void testCreatorBundlesConfigParsingCacheAndContracts() throws Exception {
		// Config bundle name normalization & length guards (2..60 chars, no per-creator folder count cap)
		assertEquals("Medieval Town", MarketplaceConfig.normalizeBundleName("  Medieval   Town  "));
		assertNotNull(MarketplaceConfig.validateBundleName("A"));
		assertNull(MarketplaceConfig.validateBundleName("AB"));
		assertNull(MarketplaceConfig.validateBundleName("X".repeat(MarketplaceConfig.MAX_BUNDLE_NAME_LEN)));
		assertNotNull(MarketplaceConfig.validateBundleName("X".repeat(MarketplaceConfig.MAX_BUNDLE_NAME_LEN + 1)));

		// Destructive delete typed confirmation phrase (singular/plural + strict count check)
		assertEquals("I am deleting this folder and 0 blueprints", MarketplaceConfig.buildBundleDeleteConfirmPhrase(0));
		assertEquals("I am deleting this folder and 1 blueprint", MarketplaceConfig.buildBundleDeleteConfirmPhrase(1));
		assertEquals("I am deleting this folder and 4 blueprints", MarketplaceConfig.buildBundleDeleteConfirmPhrase(4));
		assertTrue(MarketplaceConfig.matchesBundleDeleteConfirm("  I am deleting   this folder and 1 blueprint  ", 1));
		assertFalse(MarketplaceConfig.matchesBundleDeleteConfirm("I am deleting this folder and 1 blueprints", 1));
		assertFalse(MarketplaceConfig.matchesBundleDeleteConfirm("I am deleting this folder and 3 blueprints", 4));
		assertTrue(MarketplaceConfig.matchesBundleDeleteConfirm("I am deleting this folder and 4 blueprints", 4));

		// JSON parsing for BlueprintSummary (top-level & nested bundle object) and CreatorProfile (bundles + backfill)
		JsonObject bpJson = new JsonObject();
		bpJson.addProperty("id", "bp_keep");
		bpJson.addProperty("title", "Keep");
		bpJson.addProperty("bundleId", "bun_1");
		bpJson.addProperty("bundleName", "Castle Series");
		MarketplaceModels.BlueprintSummary parsedDirect = MarketplaceApiClient.parseBlueprintSummary(bpJson);
		assertEquals("bun_1", parsedDirect.bundleId());
		assertEquals("Castle Series", parsedDirect.bundleName());
		assertTrue(parsedDirect.hasBundle());

		JsonObject bpNestedJson = new JsonObject();
		bpNestedJson.addProperty("id", "bp_gate");
		bpNestedJson.addProperty("title", "Gatehouse");
		JsonObject nestedBundle = new JsonObject();
		nestedBundle.addProperty("id", "bun_1");
		nestedBundle.addProperty("name", "Castle Series");
		bpNestedJson.add("bundle", nestedBundle);
		MarketplaceModels.BlueprintSummary parsedNested = MarketplaceApiClient.parseBlueprintSummary(bpNestedJson);
		assertEquals("bun_1", parsedNested.bundleId());
		assertEquals("Castle Series", parsedNested.bundleName());

		String authorUuid = "11111111-2222-3333-4444-555555555555";
		JsonObject profJson = new JsonObject();
		profJson.addProperty("uuid", authorUuid);
		profJson.addProperty("username", "Castellan");
		JsonArray bundlesArr = new JsonArray();
		JsonObject bObj = new JsonObject();
		bObj.addProperty("id", "bun_1");
		bObj.addProperty("name", "Castle Series");
		bundlesArr.add(bObj);
		profJson.add("bundles", bundlesArr);
		JsonArray buildsArr = new JsonArray();
		JsonObject bWithoutName = new JsonObject();
		bWithoutName.addProperty("id", "bp_wall");
		bWithoutName.addProperty("title", "Curtain Wall");
		bWithoutName.addProperty("authorUuid", authorUuid);
		bWithoutName.addProperty("downloads", 12);
		bWithoutName.addProperty("bundleId", "bun_1");
		buildsArr.add(bWithoutName);
		profJson.add("builds", buildsArr);

		MarketplaceModels.CreatorProfile parsedProfile = MarketplaceApiClient.parseCreatorProfile(profJson);
		assertEquals(1, parsedProfile.bundles().size());
		assertEquals(1, parsedProfile.bundles().get(0).buildCount());
		assertEquals("Castle Series", parsedProfile.builds().get(0).bundleName(), "Should backfill bundleName from creator bundles list");

		// Session cache bundle create -> rename -> ungroup -> cascade delete lifecycle
		MarketplaceSessionCache cache = MarketplaceSessionCache.getInstance();
		cache.clearAll();
		MarketplaceModels.BlueprintSummary groupedA = sampleSummary("bp_a", "Tower A", authorUuid, 5).withBundle("bun_1", "Castle Series");
		MarketplaceModels.BlueprintSummary groupedB = sampleSummary("bp_b", "Tower B", authorUuid, 7).withBundle("bun_1", "Castle Series");
		MarketplaceModels.BlueprintSummary ungroupedC = sampleSummary("bp_c", "Cottage", authorUuid, 2);
		MarketplaceSessionCache.FeedQueryKey feedKey = new MarketplaceSessionCache.FeedQueryKey(
			MarketplaceModels.FeedTab.NEWEST, "", "", "", 0, 15);
		cache.putFeedPage(feedKey, new MarketplaceModels.PagedBlueprints(List.of(groupedA, groupedB, ungroupedC), 0, 15, 3, false));
		cache.putCreatorProfile(new MarketplaceModels.CreatorProfile(
			authorUuid, "Castellan", "", false, Map.of(), List.of("bp_a", "bp_c"),
			3, 14, 3, false, false, false,
			List.of(groupedA, groupedB, ungroupedC),
			List.of(new MarketplaceModels.CreatorBundle("bun_1", "Castle Series", 2, ""))
		));
		cache.putCachedPayload("bp_a", new JsonObject(), null);

		// Create another folder & rename existing folder
		cache.onOwnBundleCreated(authorUuid, new MarketplaceModels.CreatorBundle("bun_2", "Docks", 0, ""));
		assertEquals(2, cache.getCreatorProfile(authorUuid).bundles().size());
		cache.onOwnBundleRenamed(authorUuid, "bun_1", "Fortress Pack");
		assertEquals("Fortress Pack", cache.getCreatorProfile(authorUuid).builds().get(0).bundleName());
		assertEquals("Fortress Pack", cache.getFeedPage(feedKey).items().get(0).bundleName());

		// Ungroup delete: removes folder only, keeps all builds ungrouped
		cache.onOwnBundleDeleted("bun_2", authorUuid, MarketplaceModels.BundleDeleteMode.UNGROUP);
		assertEquals(1, cache.getCreatorProfile(authorUuid).bundles().size());
		cache.putCreatorProfile(new MarketplaceModels.CreatorProfile(
			authorUuid, "Castellan", "", false, Map.of(), List.of("bp_a", "bp_c"),
			3, 14, 3, false, false, false,
			List.of(groupedA, groupedB, ungroupedC),
			List.of(new MarketplaceModels.CreatorBundle("bun_1", "Fortress Pack", 2, ""))
		));
		cache.onOwnBundleDeleted("bun_1", authorUuid, MarketplaceModels.BundleDeleteMode.UNGROUP);
		assertTrue(cache.getCreatorProfile(authorUuid).bundles().isEmpty());
		assertEquals(3, cache.getCreatorProfile(authorUuid).builds().size());
		assertFalse(cache.getCreatorProfile(authorUuid).builds().get(0).hasBundle());
		assertFalse(cache.getFeedPage(feedKey).items().get(0).hasBundle());

		// Cascade delete: deletes folder AND all builds inside it, unpins deleted pins, updates totals
		MarketplaceModels.BlueprintSummary g1 = groupedA.withBundle("bun_9", "Keepers");
		MarketplaceModels.BlueprintSummary g2 = groupedB.withBundle("bun_9", "Keepers");
		cache.putFeedPage(feedKey, new MarketplaceModels.PagedBlueprints(List.of(g1, g2, ungroupedC), 0, 15, 3, false));
		cache.putCreatorProfile(new MarketplaceModels.CreatorProfile(
			authorUuid, "Castellan", "", false, Map.of(), List.of("bp_a", "bp_c"),
			3, 14, 3, false, false, false,
			List.of(g1, g2, ungroupedC),
			List.of(new MarketplaceModels.CreatorBundle("bun_9", "Keepers", 2, ""))
		));
		cache.onOwnBundleDeleted("bun_9", authorUuid, MarketplaceModels.BundleDeleteMode.DELETE_BLUEPRINTS);
		MarketplaceModels.CreatorProfile afterWipe = cache.getCreatorProfile(authorUuid);
		assertTrue(afterWipe.bundles().isEmpty());
		assertEquals(1, afterWipe.builds().size());
		assertEquals("bp_c", afterWipe.builds().get(0).id());
		assertEquals(List.of("bp_c"), afterWipe.pinnedBlueprintIds());
		assertEquals(2, afterWipe.totalDownloads());
		assertEquals(1, afterWipe.blueprintCount());
		assertEquals(1, cache.getFeedPage(feedKey).items().size());
		assertEquals(1, cache.getFeedPage(feedKey).totalCount());

		// UI & API contracts sanity check
		assertNotNull(Class.forName("com.example.client.gui.BundleDropdownWidget"));
		assertNotNull(Class.forName("com.example.client.gui.CreatorFoldersModalScreen"));
		assertNotNull(Class.forName("com.example.client.gui.CreatorFolderDeleteModalScreen"));
		String apiSrc = Files.readString(Path.of("src/client/java/com/example/client/marketplace/MarketplaceApiClient.java"), StandardCharsets.UTF_8);
		assertTrue(apiSrc.contains("/api/v1/creators/me/bundles"));
		assertTrue(apiSrc.contains("confirmText"));
	}

	@Test
	@DisplayName("19. Marketplace pre-access Community Disclaimer persists per-UUID, syncs to backend account, and gates entry points")
	void testMarketplaceCommunityDisclaimerPersistenceAndGating(@TempDir Path tempRunDir) throws Exception {
		assertTrue(MarketplaceConfig.DISCLAIMER_VERSION >= 1);
		assertEquals("https://sovereign-simulator.vercel.app/terms-of-service", MarketplaceConfig.getTermsUrl());
		assertEquals("https://sovereign-simulator.vercel.app/privacy-policy", MarketplaceConfig.getPrivacyPolicyUrl());

		MarketplaceSessionCache cache = MarketplaceSessionCache.getInstance();
		cache.clearAll();
		cache.ensureDiskCacheDirFromRunDir(tempRunDir);
		assertEquals(tempRunDir.resolve("cache").resolve("marketplace"), cache.getDiskCacheDir());
		assertFalse(cache.hasAcceptedMarketplaceDisclaimer(), "Fresh install must require Community Disclaimer acceptance");

		// Older disclaimer version on disk must re-prompt cleanly
		Path ackFile = tempRunDir.resolve("cache").resolve("marketplace").resolve("disclaimer_ack.json");
		Files.createDirectories(ackFile.getParent());
		Files.writeString(ackFile, "{\"acceptedVersion\":0,\"acceptedAtMs\":123}", StandardCharsets.UTF_8);
		cache.clearAll();
		cache.setDiskCacheDir(tempRunDir.resolve("cache").resolve("marketplace"));
		assertFalse(cache.hasAcceptedMarketplaceDisclaimer(), "Stale acceptedVersion < DISCLAIMER_VERSION must re-prompt");

		// Accepting persists across clearAll() / game restart reloads (both anonymous and per-UUID)
		cache.acceptMarketplaceDisclaimer();
		assertTrue(cache.hasAcceptedMarketplaceDisclaimer());
		assertTrue(Files.isRegularFile(ackFile));

		java.util.UUID accountA = java.util.UUID.fromString("aaaaaaaa-1111-2222-3333-444444444444");
		java.util.UUID accountB = java.util.UUID.fromString("bbbbbbbb-1111-2222-3333-444444444444");
		assertFalse(cache.hasAcceptedMarketplaceDisclaimer(accountA), "Account A should require its own acceptance");
		assertFalse(cache.needsBackendDisclaimerSync(accountA));

		cache.acceptMarketplaceDisclaimer(accountA);
		assertTrue(cache.hasAcceptedMarketplaceDisclaimer(accountA));
		assertFalse(cache.hasAcceptedMarketplaceDisclaimer(accountB), "Account A acceptance must not apply to Account B");
		assertTrue(cache.needsBackendDisclaimerSync(accountA), "Account A must be flagged for backend audit sync");

		// /api/v1/auth/verify attaches unsynced local proof and updates sync state from server response
		JsonObject verifyReq = com.example.client.marketplace.MarketplaceAuthManager.buildVerifyRequestJson(
			"BuilderA", "srv1", "tok1", accountA
		);
		assertEquals(MarketplaceConfig.DISCLAIMER_VERSION, verifyReq.get("disclaimerAcceptedVersion").getAsInt());
		assertTrue(verifyReq.get("disclaimerAcceptedAtMs").getAsLong() > 0L);

		JsonObject verifyResA = new JsonObject();
		verifyResA.addProperty("token", "jwt-a");
		verifyResA.addProperty("expiresInSeconds", 1800);
		verifyResA.addProperty("username", "BuilderA");
		verifyResA.addProperty("disclaimerAcceptedVersion", MarketplaceConfig.DISCLAIMER_VERSION);
		com.example.client.marketplace.MarketplaceAuthManager.getInstance().applyVerifyResponseJson(verifyResA, accountA, "BuilderA");
		assertFalse(cache.needsBackendDisclaimerSync(accountA), "Server ack in /auth/verify must clear pending sync");

		// Account B previously accepted on another PC gets hydrated locally from /auth/verify response
		JsonObject verifyResB = new JsonObject();
		verifyResB.addProperty("token", "jwt-b");
		verifyResB.addProperty("expiresInSeconds", 1800);
		verifyResB.addProperty("username", "BuilderB");
		verifyResB.addProperty("disclaimerAcceptedVersion", MarketplaceConfig.DISCLAIMER_VERSION);
		com.example.client.marketplace.MarketplaceAuthManager.getInstance().applyVerifyResponseJson(verifyResB, accountB, "BuilderB");
		assertTrue(cache.hasAcceptedMarketplaceDisclaimer(accountB));
		assertFalse(cache.needsBackendDisclaimerSync(accountB));

		cache.clearAll();
		cache.setDiskCacheDir(tempRunDir.resolve("cache").resolve("marketplace"));
		assertTrue(cache.hasAcceptedMarketplaceDisclaimer(), "Anonymous acceptance must persist across restarts");
		assertTrue(cache.hasAcceptedMarketplaceDisclaimer(accountA), "Per-UUID acceptance must persist across restarts");
		assertFalse(cache.needsBackendDisclaimerSync(accountA), "Synced state must persist across restarts");

		// Entry points and modal/API contracts
		String scepterSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/CommandScepterScreen.java"), StandardCharsets.UTF_8);
		String explorerSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/BlueprintExplorerScreen.java"), StandardCharsets.UTF_8);
		String modalSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/MarketplaceDisclaimerModalScreen.java"), StandardCharsets.UTF_8);
		String apiSrc = Files.readString(Path.of("src/client/java/com/example/client/marketplace/MarketplaceApiClient.java"), StandardCharsets.UTF_8);
		assertTrue(scepterSrc.contains("hasAcceptedMarketplaceDisclaimer()") && scepterSrc.contains("MarketplaceDisclaimerModalScreen"));
		assertTrue(explorerSrc.contains("hasAcceptedMarketplaceDisclaimer()") && explorerSrc.contains("MarketplaceDisclaimerModalScreen"));
		assertTrue(modalSrc.contains("ConfirmLinkScreen.open") && modalSrc.contains("MarketplaceConfig.getTermsUrl()") && modalSrc.contains("MarketplaceConfig.getPrivacyPolicyUrl()"));
		assertTrue(modalSrc.contains("this.continueBtn.active = this.acknowledged;"));
		assertTrue(apiSrc.contains("/api/v1/creators/me/disclaimer"));
	}

	@Test
	@DisplayName("20. Account deletion lifecycle, 3-day sbm://account notifications, banned tombstone, and 7-day cooldown auth/standing sync")
	void testAccountDeletionLifecycleBanTombstoneAndCooldownSync() throws Exception {
		var auth = com.example.client.marketplace.MarketplaceAuthManager.getInstance();
		auth.clearSessionForTest();
		try {
			java.util.UUID testUuid = java.util.UUID.fromString("11112222-3333-4444-8555-666677778888");

			// 1. Account deletion notifications cannot be dismissed via regular inbox delete
			JsonObject delNotifJson = new JsonObject();
			delNotifJson.addProperty("id", 501L);
			delNotifJson.addProperty("kind", "ADMIN_MESSAGE");
			delNotifJson.addProperty("senderLabel", "Sovereign Account Safety");
			delNotifJson.addProperty("senderBadge", "SYSTEM");
			delNotifJson.addProperty("title", "Final Step: Confirm Account Deletion");
			delNotifJson.addProperty("body", "Confirm or cancel within 3 days.");
			delNotifJson.addProperty("linkUrl", "sbm://account/delete-confirm");
			delNotifJson.addProperty("linkLabel", "Confirm or Cancel Deletion");
			delNotifJson.addProperty("global", false);
			delNotifJson.addProperty("pinned", true);
			delNotifJson.addProperty("read", false);
			MarketplaceModels.NotificationItem delNotif = MarketplaceApiClient.parseNotificationItem(delNotifJson);
			assertTrue(delNotif.isAccountDeletionLink());
			assertFalse(delNotif.canDelete(), "Deletion lifecycle prompts must stay protected from generic DELETE /notifications");

			// 2. /auth/verify hydrates banned tombstone & active 30-day deletion status
			JsonObject verifyPending = new JsonObject();
			verifyPending.addProperty("token", "jwt-pending");
			verifyPending.addProperty("expiresInSeconds", 1800);
			verifyPending.addProperty("username", "BuilderDel");
			verifyPending.addProperty("banned", false);
			verifyPending.addProperty("accountDeleted", false);
			JsonObject deletionObj = new JsonObject();
			deletionObj.addProperty("state", "FINAL_WINDOW");
			deletionObj.addProperty("scheduledFor", "2026-12-31T00:00:00Z");
			deletionObj.addProperty("finalExpiresAt", "2027-01-03T00:00:00Z");
			verifyPending.add("deletionStatus", deletionObj);
			auth.applyVerifyResponseJson(verifyPending, testUuid, "BuilderDel");
			assertFalse(auth.isAccountBanned());
			assertFalse(auth.isAccountDeleted());
			assertNotNull(auth.getDeletionStatus());
			assertTrue(auth.getDeletionStatus().isFinalWindow());
			assertEquals("2027-01-03T00:00:00Z", auth.getDeletionStatus().targetTimestamp());

			// 3. Purged clean account -> /auth/verify returns accountDeleted=true + 7-day cooldown
			JsonObject verifyCooldown = new JsonObject();
			verifyCooldown.addProperty("token", "jwt-cd");
			verifyCooldown.addProperty("expiresInSeconds", 1800);
			verifyCooldown.addProperty("username", "BuilderDel");
			verifyCooldown.addProperty("banned", false);
			verifyCooldown.addProperty("accountDeleted", true);
			verifyCooldown.addProperty("deletionCooldownUntil", "2026-12-08T12:00:00Z");
			auth.applyVerifyResponseJson(verifyCooldown, testUuid, "BuilderDel");
			assertTrue(auth.isAccountDeleted());
			assertFalse(auth.isAccountBanned());
			assertEquals("2026-12-08T12:00:00Z", auth.getDeletionCooldownUntil());

			// Refresh clears cached JWT on cooldown retry so expiry takes effect without restarting Minecraft
			auth.refreshBanStatusOnWriteRetry();
			assertFalse(auth.hasActiveSession());

			// 4. Purged banned tombstone + nested /api/v1/creators/me/status parsing
			JsonObject statusJson = com.google.gson.JsonParser.parseString(
				"{\"banned\":true,\"banReason\":\"Persistent evasion\",\"bannedAt\":\"2026-12-01T10:00:00Z\",\"accountDeleted\":true,\"deletionCooldownUntil\":null,\"strikeTier\":5,\"effectiveTier\":5,\"restrictions\":{\"publish\":{\"active\":true,\"permanent\":true,\"until\":null},\"report\":{\"active\":true,\"permanent\":false,\"until\":\"2026-12-10T00:00:00Z\"},\"profile\":{\"active\":false,\"permanent\":false,\"until\":null}}}"
			).getAsJsonObject();
			MarketplaceModels.CreatorStanding parsedStanding = MarketplaceApiClient.parseCreatorStanding(statusJson);
			assertTrue(parsedStanding.banned());
			assertTrue(parsedStanding.accountDeleted());
			assertEquals("Persistent evasion", parsedStanding.banReason());
			assertEquals("permanent", parsedStanding.publishRestrictedUntil());
			assertEquals("2026-12-10T00:00:00Z", parsedStanding.reportRestrictedUntil());

			auth.updateLifecycleFromStanding(parsedStanding);
			assertTrue(auth.isAccountBanned());
			assertTrue(auth.isAccountDeleted());
			assertEquals("Persistent evasion", auth.getBanReason());

			// 5. Verify UI wiring & endpoints in mod sources
			String notifDetailSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/NotificationDetailScreen.java"), StandardCharsets.UTF_8);
			String profileSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/CreatorProfileScreen.java"), StandardCharsets.UTF_8);
			String apiSrc = Files.readString(Path.of("src/client/java/com/example/client/marketplace/MarketplaceApiClient.java"), StandardCharsets.UTF_8);
			assertTrue(notifDetailSrc.contains("startThirtyDayDeletionCountdown") && notifDetailSrc.contains("mintFinalDeletionLink") && notifDetailSrc.contains("cancelSelfDeletionRequest"));
			assertTrue(profileSrc.contains("Account Banned") && profileSrc.contains("Account Deleted") && profileSrc.contains("handleCancelDeletionFromProfile"));
			assertTrue(apiSrc.contains("/api/v1/creators/me/delete-request"));
		} finally {
			auth.clearSessionForTest();
		}
	}

	@Test
	@DisplayName("20. Private in-world download badges & contentHash duplicate import locks unlock on delete")
	void testInWorldBadgeAndContentHashDuplicateImportGuards() throws Exception {
		MarketplaceSessionCache cache = MarketplaceSessionCache.getInstance();
		cache.clearAll();
		BlueprintRegistry.clearCustomBlueprints();

		BlockState dummyA = allocateDummyBlockState();
		BlockState dummyB = allocateDummyBlockState();
		Function<BlockState, String> encoder = s -> s == dummyA ? "minecraft:stone_bricks" : "minecraft:oak_planks";
		cache.setContentHasherForTest(bp -> BlueprintJsonCodec.computeContentHash(bp, encoder));

		long ver0 = BlueprintRegistry.getCatalogVersion();
		StructureBlueprint customCastle = buildSampleTower(16, dummyA, dummyB);
		// Rename ID to simulate a player-captured custom_* build before publishing
		StructureBlueprint.Builder customBuilder = StructureBlueprint.builder("custom_my_castle", "My Castle").description("Captured build");
		for (BlueprintBlock b : customCastle.getBlocks()) {
			customBuilder.addBlock(b.offset(), b.state());
		}
		StructureBlueprint registeredCustom = customBuilder.build();
		String customHash = BlueprintJsonCodec.computeContentHash(registeredCustom, encoder);
		assertFalse(customHash.isBlank());

		BlueprintRegistry.registerCustomBlueprint(registeredCustom, false);
		long ver1 = BlueprintRegistry.getCatalogVersion();
		assertTrue(ver1 > ver0, "Registering a custom blueprint must advance catalogVersion");

		// 1. Self-published cloud summary (different ID from custom_my_castle) matches via contentHash
		MarketplaceModels.BlueprintSummary publishedSummary = sampleSummary("alex-my-castle-a1b2", "My Castle", "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa", 0)
			.withContentHash(customHash);
		assertEquals(customHash, publishedSummary.withDownloads(9).withBundle("b1", "Forts").contentHash());
		assertTrue(cache.isBlueprintInWorld(publishedSummary), "Self-published build already in world via custom_* ID must show as in-world");

		// 2. Deleting custom_my_castle from local world catalog unlocks downloading from Marketplace
		assertTrue(BlueprintRegistry.unregisterCustomBlueprint("custom_my_castle"));
		assertTrue(BlueprintRegistry.getCatalogVersion() > ver1);
		assertFalse(cache.isBlueprintInWorld(publishedSummary), "Deleting local blueprint must unlock Marketplace download");

		// 3. Summary without contentHash matches via DecodedBlueprintResult when missingBlockCount == 0,
		//    and NEVER false-positives when missingBlockCount > 0 (uninstalled modded blocks)
		BlueprintRegistry.registerCustomBlueprint(registeredCustom, false);
		MarketplaceModels.BlueprintSummary summaryNoHash = sampleSummary("other-castle-c3d4", "Other Castle", "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb", 4);
		assertFalse(cache.isBlueprintInWorld(summaryNoHash));
		var completeDecode = new BlueprintJsonCodec.DecodedBlueprintResult(
			registeredCustom, registeredCustom.getBlockCount(), 0, List.of(), List.of(), Map.of(), List.of()
		);
		assertTrue(cache.isBlueprintInWorld(summaryNoHash, completeDecode));
		var partialModDecode = new BlueprintJsonCodec.DecodedBlueprintResult(
			registeredCustom, registeredCustom.getBlockCount() + 5, 5, List.of("create:brass_casing"), List.of("create"), Map.of("create", 5), List.of()
		);
		assertFalse(cache.isBlueprintInWorld(summaryNoHash, partialModDecode), "Partial decode with missing modded blocks must not false-match by hash");

		// 4. Canonical sbm_<id> import ID matches even without contentHash or payload
		String canonicalSbmId = BlueprintJsonCodec.canonicalImportId(summaryNoHash.id());
		assertEquals("sbm_other_castle_c3d4", canonicalSbmId);
		StructureBlueprint.Builder sbmBuilder = StructureBlueprint.builder(canonicalSbmId, "Other Castle").description("");
		for (BlueprintBlock b : customCastle.getBlocks()) {
			sbmBuilder.addBlock(b.offset(), b.state());
		}
		BlueprintRegistry.unregisterCustomBlueprint("custom_my_castle");
		BlueprintRegistry.registerCustomBlueprint(sbmBuilder.build(), false);
		assertTrue(cache.isBlueprintInWorld(summaryNoHash), "Canonical sbm_<id> import in BlueprintRegistry must match directly");
		BlueprintRegistry.clearCustomBlueprints();
		assertFalse(cache.isBlueprintInWorld(summaryNoHash));

		// 5. Empty / dummy placeholder blueprints never produce false hash matches
		assertEquals("", BlueprintJsonCodec.computeContentHashSafe(BlueprintRegistry.EMPTY));
		assertEquals("", BlueprintJsonCodec.computeContentHashSafe(null));

		// 6. UI, BlueprintFileIO & server networking wiring contracts
		String marketSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/MarketplaceScreen.java"), StandardCharsets.UTF_8);
		String profileSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/CreatorProfileScreen.java"), StandardCharsets.UTF_8);
		String clientNetSrc = Files.readString(Path.of("src/client/java/com/example/client/network/ModClientNetworking.java"), StandardCharsets.UTF_8);
		String serverNetSrc = Files.readString(Path.of("src/main/java/com/example/network/ModNetworking.java"), StandardCharsets.UTF_8);
		String fileIoSrc = Files.readString(Path.of("src/main/java/com/example/marketplace/BlueprintFileIO.java"), StandardCharsets.UTF_8);
		assertTrue(marketSrc.contains("isBlueprintInWorld(") && marketSrc.contains("pendingImportHashes") && marketSrc.contains("§a✔ "));
		assertTrue(profileSrc.contains("isBlueprintInWorld(") && profileSrc.contains("onWorldCatalogSynced()") && profileSrc.contains("§a✔"));
		assertTrue(clientNetSrc.contains("profileScreen.onWorldCatalogSynced()"));
		assertTrue(serverNetSrc.contains("computeContentHashSafe(blueprint)") && serverNetSrc.contains("computeContentHashSafe(existing)"));
		assertTrue(fileIoSrc.contains("computeContentHashSafe(decoded)") && fileIoSrc.contains("contentHash"));
	}

	@Test
	@DisplayName("22. Profile delete/archive/publish/edit evicts underfilled or shifted feed pages for full 5-card refill & blocks in-flight race overwrites")
	void testFeedRefillAfterProfileDeleteArchiveBundleAndRace() throws IOException {
		MarketplaceSessionCache cache = MarketplaceSessionCache.getInstance();
		cache.clearAll();
		String author = "22222222-2222-2222-2222-222222222222";
		List<MarketplaceModels.BlueprintSummary> all = new java.util.ArrayList<>();
		for (int i = 1; i <= 7; i++) {
			all.add(sampleSummary("bp_" + i, "Build " + i, author, i * 10));
		}

		MarketplaceSessionCache.FeedQueryKey p0 = new MarketplaceSessionCache.FeedQueryKey(
			MarketplaceModels.FeedTab.TRENDING, "", "", "", 0, 5);
		MarketplaceSessionCache.FeedQueryKey p1 = p0.withPage(1);
		cache.putFeedPage(p0, new MarketplaceModels.PagedBlueprints(all.subList(0, 5), 0, 5, 7, true));
		cache.putFeedPage(p1, new MarketplaceModels.PagedBlueprints(all.subList(5, 7), 1, 5, 7, false));
		cache.putTopCreatorsPage(0, 7, new MarketplaceModels.PagedCreators(
			List.of(new MarketplaceModels.CreatorSummary(author, "Author", 1, false, true, 7, 280)), 0, 7, 1, false
		));

		long preDeleteSeq = cache.getOwnMutationSeq();
		long gen = cache.getCacheGeneration();
		long followEpoch = cache.getFollowingEpoch();
		long startedAt = cache.currentTimeMillis();

		// 1. Delete #2 from Profile: both cached page 0 and page 1 must evict from fresh feedPages so returning to Marketplace refills all 5 cards,
		// while offline stale fallback pulls #6 forward cleanly and topCreatorsPages invalidates.
		cache.onOwnBlueprintDeleted("bp_2", author);
		assertNull(cache.getFeedPage(p0), "Underfilled 4-card page 0 must evict from fresh feedPages to refetch 5 cards from server");
		assertNull(cache.getFeedPage(p1), "Shifted page 1 must also evict so #6 is not duplicated across pages");
		assertNull(cache.getTopCreatorsPage(0, 7), "Deleting a blueprint must invalidate top creators leaderboard counts");

		MarketplaceModels.PagedBlueprints offlinePage0 = cache.getStaleFeedPage(p0);
		assertNotNull(offlinePage0);
		assertEquals(5, offlinePage0.items().size(), "Offline fallback should pull #6 into slot 5 when page 1 was cached");
		assertEquals(List.of("bp_1", "bp_3", "bp_4", "bp_5", "bp_6"),
			offlinePage0.items().stream().map(MarketplaceModels.BlueprintSummary::id).toList());
		assertTrue(offlinePage0.hasMore());

		// 2. Stale in-flight fetch started before deletion must be discarded by ownMutationSeq guard
		cache.putFeedPageIfCurrent(p0, new MarketplaceModels.PagedBlueprints(all.subList(0, 5), 0, 5, 7, true),
			startedAt, gen, followEpoch, preDeleteSeq);
		assertNull(cache.getFeedPage(p0), "Pre-delete response must not overwrite cache after mutation");

		// 3. Archive also evicts underfilled page cleanly while leaving 5-card offline backup
		cache.putFeedPage(p0, new MarketplaceModels.PagedBlueprints(all.subList(0, 5), 0, 5, 7, true));
		cache.putFeedPage(p1, new MarketplaceModels.PagedBlueprints(all.subList(5, 7), 1, 5, 7, false));
		MarketplaceModels.BlueprintSummary archived3 = new MarketplaceModels.BlueprintSummary(
			"bp_3", "Build 3", "Sample", "castle", List.of("survival"),
			16, 20, 16, 120, List.of(), 30, "1.21", false, author, "SampleCreator", false, false,
			"2026-12-01T00:00:00Z", null, false, List.of(), 0, "", "", "", true
		);
		cache.onOwnBlueprintArchivedUpdated("bp_3", author, archived3);
		assertNull(cache.getFeedPage(p0));
		assertNull(cache.getFeedPage(p1));
		assertEquals(5, cache.getStaleFeedPage(p0).items().size());

		// 4. Publishing onto a cached 5-item page 0 evicts stale shifted page 1 and marks hasMore = true
		MarketplaceSessionCache.FeedQueryKey catPage0 = new MarketplaceSessionCache.FeedQueryKey(
			MarketplaceModels.FeedTab.NEWEST, "castle", "", "", 0, 5);
		MarketplaceSessionCache.FeedQueryKey catPage1 = catPage0.withPage(1);
		cache.putFeedPage(catPage0, new MarketplaceModels.PagedBlueprints(all.subList(0, 5), 0, 5, 5, false));
		cache.putFeedPage(catPage1, new MarketplaceModels.PagedBlueprints(all.subList(5, 7), 1, 5, 7, false));
		MarketplaceModels.BlueprintSummary pub = sampleSummary("bp_new_top", "New Top", author, 0);
		cache.onOwnBlueprintPublished(pub);
		assertEquals(5, cache.getFeedPage(catPage0).items().size());
		assertEquals("bp_new_top", cache.getFeedPage(catPage0).items().get(0).id());
		assertTrue(cache.getFeedPage(catPage0).hasMore(), "Publishing 6th build must update hasMore to true");
		assertNull(cache.getFeedPage(catPage1), "Publishing onto page 0 must evict shifted page 1");

		// 5. Editing category out of cached category filter evicts that category cache
		MarketplaceModels.BlueprintSummary movedToRedstone = new MarketplaceModels.BlueprintSummary(
			"bp_1", "Build 1", "Sample", "redstone", List.of(),
			16, 20, 16, 120, List.of(), 10, "1.21", false, author, "SampleCreator", false, false,
			"2026-12-01T00:00:00Z", null, false, List.of(), 0, "", "", "", false
		);
		cache.onOwnBlueprintUpdated(movedToRedstone);
		assertNull(cache.getFeedPage(catPage0), "Editing a blueprint out of cached category must evict that category feed");

		// 6. MarketplaceScreen pagination clamp & selection drop contracts
		String marketSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/MarketplaceScreen.java"), StandardCharsets.UTF_8);
		int initStart = marketSrc.indexOf("protected void init()");
		int initEnd = marketSrc.indexOf("this.notificationsBtn", initStart);
		String initHeader = marketSrc.substring(initStart, initEnd);
		assertFalse(initHeader.contains("this.explicitExternalSelection = true;"),
			"MarketplaceScreen.init must not mark existing card selection as an external deep link");
		assertTrue(marketSrc.contains("int clampedPage = Math.max(0, (this.totalCount - 1) / FEED_PAGE_SIZE);")
				&& marketSrc.contains("(deletedInSession || (!externalFocus && archivedSinceSelection))"),
			"MarketplaceScreen must clamp empty higher pages back and always drop session-deleted selections");
	}

	@Test
	@DisplayName("22. Security Hardening: no-redirect HTTP, bounded response reads, deletion-link origin checks, JWT-only follow/install & server delete permissions")
	void testMarketplaceSecurityHardeningContracts() throws Exception {
		String base = MarketplaceConfig.getApiBaseUrl();

		// 1. resolveApiUrl rejects protocol-relative, embedded userinfo, and port-mismatch URLs
		assertThrows(IOException.class, () -> MarketplaceApiClient.resolveApiUrl("//evil.example.com/api/v1/notifications"));
		assertThrows(IOException.class, () -> MarketplaceApiClient.resolveApiUrl(base.replace("https://", "https://attacker@") + "/api/v1/notifications"));
		assertThrows(IOException.class, () -> MarketplaceApiClient.resolveApiUrl(base + ":8443/api/v1/notifications"));

		// 2. validateFinalDeletionUrl enforces SBM origin + exact /delete-account path
		assertEquals(base + "/delete-account?token=abc.sig",
				MarketplaceApiClient.validateFinalDeletionUrl(base + "/delete-account?token=abc.sig"));
		assertThrows(IOException.class, () -> MarketplaceApiClient.validateFinalDeletionUrl("https://evil.example.com/delete-account?token=abc"));
		assertThrows(IOException.class, () -> MarketplaceApiClient.validateFinalDeletionUrl(base + "/feedback?type=APPEAL"));

		// 3. readBoundedUtf8 caps oversized HTTP bodies before JSON parsing
		byte[] okBytes = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
		assertEquals("{\"ok\":true}",
				MarketplaceApiClient.readBoundedUtf8(new java.io.ByteArrayInputStream(okBytes), 1024));
		byte[] tooLarge = new byte[2048];
		java.util.Arrays.fill(tooLarge, (byte) 'a');
		assertThrows(IOException.class,
				() -> MarketplaceApiClient.readBoundedUtf8(new java.io.ByteArrayInputStream(tooLarge), 1024));

		// 4. Client network & screen hardening contracts
		String apiSrc = Files.readString(Path.of("src/client/java/com/example/client/marketplace/MarketplaceApiClient.java"), StandardCharsets.UTF_8);
		String authSrc = Files.readString(Path.of("src/client/java/com/example/client/marketplace/MarketplaceAuthManager.java"), StandardCharsets.UTF_8);
		String notifSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/NotificationDetailScreen.java"), StandardCharsets.UTF_8);
		String netSrc = Files.readString(Path.of("src/main/java/com/example/network/ModNetworking.java"), StandardCharsets.UTF_8);

		assertTrue(apiSrc.contains("HttpClient.Redirect.NEVER"), "MarketplaceApiClient must disable HTTP redirects so JWT headers cannot leak off-origin");
		assertFalse(apiSrc.contains("?viewerUuid="), "fetchCreatorProfile must not send unauthenticated viewerUuid query params");
		assertFalse(apiSrc.contains("\"downloaderUuid\""), "recordInstall must not send unauthenticated downloaderUuid in request body");
		assertTrue(apiSrc.contains("validateFinalDeletionUrl(") && notifSrc.contains("validateFinalDeletionUrl("),
			"Both MarketplaceApiClient and NotificationDetailScreen must validate final deletion URLs before ConfirmLinkScreen");
		assertTrue(authSrc.contains("MarketplaceApiClient.sendBounded("),
			"MarketplaceAuthManager must use bounded HTTP response reading");
		assertTrue(netSrc.contains("canDeleteServerBlueprint(") && netSrc.contains("SovereignPermissions.isAdmin(player)")
				&& netSrc.contains("isHost(player.getGameProfile())"),
			"ModNetworking must restrict shared server blueprint deletion to host or SovereignPermissions.isAdmin");
	}

	@Test
	@DisplayName("23. Pinned Builds Picker: normalizes pins past index 6, filters by search/folder, sorts, and reorders")
	void testPinnedBuildsPickerLogic() {
		String author = "uuid-pin-tester";
		List<MarketplaceModels.BlueprintSummary> catalog = List.of(
			pinSample("bp_1", "Alpha Keep", author, 10, "2026-12-01T00:00:00Z", "f_castles", "Castles", false),
			pinSample("bp_1", "Alpha Keep Duplicate", author, 999, "2026-12-01T00:00:00Z", "f_castles", "Castles", false),
			pinSample("bp_2", "Bravo Gate", author, 20, "2026-12-02T00:00:00Z", "f_castles", "", false),
			pinSample("bp_3", "Charlie Dock", author, 30, "2026-12-03T00:00:00Z", "f_ports", "Ports", false),
			pinSample("bp_4", "Delta Mill", author, 40, "2026-12-04T00:00:00Z", "", "", false),
			pinSample("bp_5", "Echo Spire", author, 50, "2026-12-05T00:00:00Z", "f_castles", "Castles", false),
			pinSample("bp_6", "Foxtrot Wall", author, 60, "2026-12-06T00:00:00Z", "", "", false),
			pinSample("bp_7", "Golf Citadel", author, 500, "2026-11-15T00:00:00Z", "f_castles", "Castles", false),
			pinSample("bp_8", "Hotel Lantern", author, 120, "2026-12-09T00:00:00Z", "f_ports", "Ports", false),
			pinSample("bp_arch", "Archived Fortress", author, 9999, "2026-12-10T00:00:00Z", "", "", true)
		);

		List<MarketplaceModels.BlueprintSummary> rawActive = CreatorPinBuildsModalScreen.extractPinnableBuilds(catalog);
		assertEquals(8, rawActive.size(), "Archived and duplicate-ID builds must be excluded from pinnable list");
		assertTrue(rawActive.stream().noneMatch(b -> "bp_arch".equals(b.id())));
		assertEquals("Alpha Keep", rawActive.get(0).title(), "First occurrence must win on duplicate IDs");

		List<MarketplaceModels.BlueprintSummary> active = CreatorPinBuildsModalScreen.enrichBundleNames(
			rawActive,
			List.of(new MarketplaceModels.CreatorBundle("f_castles", "Castles", 4, "2026-11-01T00:00:00Z"))
		);
		assertEquals("Castles", active.get(1).bundleName(), "Blank bundleName must backfill from creator bundles");

		// Slot tooltip includes full title, installs, blocks, and folder (handles null safely)
		String tip = CreatorPinBuildsModalScreen.buildPinSlotTooltip(2, active.get(1)).getString();
		assertTrue(tip.contains("#2") && tip.contains("Bravo Gate") && tip.contains("Castles"));
		assertTrue(CreatorPinBuildsModalScreen.buildPinSlotTooltip(1, null).getString().contains("Unavailable"));

		// Pins outside the old first-6 cap remain preserved; archived/missing/duplicates are dropped; cap is 3
		List<String> normalized = CreatorPinBuildsModalScreen.normalizePinnedIds(
			List.of("bp_8", "bp_arch", "bp_missing", "bp_8", "bp_7", "bp_1", "bp_2"),
			active
		);
		assertEquals(List.of("bp_8", "bp_7", "bp_1"), normalized);

		// Reorder moves pins left/right and clamps at bounds
		java.util.ArrayList<String> order = new java.util.ArrayList<>(normalized);
		assertFalse(CreatorPinBuildsModalScreen.movePin(order, 0, -1));
		assertTrue(CreatorPinBuildsModalScreen.movePin(order, 2, -1));
		assertEquals(List.of("bp_8", "bp_1", "bp_7"), order);
		assertTrue(CreatorPinBuildsModalScreen.movePin(order, 0, 1));
		assertEquals(List.of("bp_1", "bp_8", "bp_7"), order);
		assertFalse(CreatorPinBuildsModalScreen.movePin(order, 2, 1));

		// Default MOST_INSTALLS sort surfaces bp_7 (index 6 in catalog) at the top
		List<MarketplaceModels.BlueprintSummary> byInstalls = CreatorPinBuildsModalScreen.filterAndSortBuilds(
			active, "", "", CreatorPinBuildsModalScreen.SortMode.MOST_INSTALLS, order
		);
		assertEquals("bp_7", byInstalls.get(0).id());
		assertEquals("bp_8", byInstalls.get(1).id());

		// NEWEST sort surfaces bp_8 first
		List<MarketplaceModels.BlueprintSummary> byNewest = CreatorPinBuildsModalScreen.filterAndSortBuilds(
			active, "", "", CreatorPinBuildsModalScreen.SortMode.NEWEST, order
		);
		assertEquals("bp_8", byNewest.get(0).id());

		// TITLE sort is alphabetical
		List<MarketplaceModels.BlueprintSummary> byTitle = CreatorPinBuildsModalScreen.filterAndSortBuilds(
			active, "", "", CreatorPinBuildsModalScreen.SortMode.TITLE, order
		);
		assertEquals("bp_1", byTitle.get(0).id());
		assertEquals("bp_8", byTitle.get(byTitle.size() - 1).id());

		// PINNED_FIRST sort respects exact slot order
		List<MarketplaceModels.BlueprintSummary> byPinned = CreatorPinBuildsModalScreen.filterAndSortBuilds(
			active, "", "", CreatorPinBuildsModalScreen.SortMode.PINNED_FIRST, order
		);
		assertEquals(List.of("bp_1", "bp_8", "bp_7"), byPinned.subList(0, 3).stream().map(MarketplaceModels.BlueprintSummary::id).toList());

		// Search matches title and folder name case-insensitively
		List<MarketplaceModels.BlueprintSummary> searchHit = CreatorPinBuildsModalScreen.filterAndSortBuilds(
			active, "citadel", "", CreatorPinBuildsModalScreen.SortMode.MOST_INSTALLS, order
		);
		assertEquals(List.of("bp_7"), searchHit.stream().map(MarketplaceModels.BlueprintSummary::id).toList());

		// Folder filter supports specific folder ID and ungrouped sentinel
		List<MarketplaceModels.BlueprintSummary> portsOnly = CreatorPinBuildsModalScreen.filterAndSortBuilds(
			active, "", "f_ports", CreatorPinBuildsModalScreen.SortMode.MOST_INSTALLS, order
		);
		assertEquals(List.of("bp_8", "bp_3"), portsOnly.stream().map(MarketplaceModels.BlueprintSummary::id).toList());

		List<MarketplaceModels.BlueprintSummary> ungroupedOnly = CreatorPinBuildsModalScreen.filterAndSortBuilds(
			active, "", BundleDropdownWidget.UNGROUPED_FILTER_ID, CreatorPinBuildsModalScreen.SortMode.MOST_INSTALLS, order
		);
		assertEquals(List.of("bp_6", "bp_4"), ungroupedOnly.stream().map(MarketplaceModels.BlueprintSummary::id).toList());
	}

	private static MarketplaceModels.BlueprintSummary pinSample(
		String id, String title, String authorUuid, int downloads, String createdAt,
		String bundleId, String bundleName, boolean archived
	) {
		return new MarketplaceModels.BlueprintSummary(
			id, title, "Sample", "castle", List.of("survival"),
			16, 20, 16, 120, List.of(), downloads, "1.21", false, authorUuid, "BuilderAlex", false, false,
			createdAt, null, false, List.of(), 0, bundleId, bundleName, "", archived
		);
	}

	private static java.net.http.HttpResponse<String> mockHttpResponse(int statusCode, String body) {
		return new java.net.http.HttpResponse<>() {
			@Override public int statusCode() { return statusCode; }
			@Override public java.net.http.HttpRequest request() { return null; }
			@Override public java.util.Optional<java.net.http.HttpResponse<String>> previousResponse() { return java.util.Optional.empty(); }
			@Override public java.net.http.HttpHeaders headers() { return java.net.http.HttpHeaders.of(Map.of(), (a, b) -> true); }
			@Override public String body() { return body; }
			@Override public java.util.Optional<javax.net.ssl.SSLSession> sslSession() { return java.util.Optional.empty(); }
			@Override public java.net.URI uri() { return java.net.URI.create("https://sovereign-simulator.vercel.app"); }
			@Override public java.net.http.HttpClient.Version version() { return java.net.http.HttpClient.Version.HTTP_1_1; }
		};
	}
}
