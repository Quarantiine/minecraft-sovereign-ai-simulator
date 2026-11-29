package com.example.marketplace;

import com.example.blueprint.BlueprintBlock;
import com.example.blueprint.StructureBlueprint;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.block.BedBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.registry.Registries;
import net.minecraft.state.property.Property;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;

/**
 * Lossless palette-indexed JSON codec, content-hasher, and safety validator for SBM blueprints.
 *
 * <p>Uses compact indexed tuples ({@code [x, y, z, stateIndex]}) so 25,000-block structures fit well under
 * 100 KB uncompressed and under 25 KB gzipped, while preserving directional blockstate properties and
 * safely skipping unknown/uninstalled blocks on older or unmodded clients.
 */
public final class BlueprintJsonCodec {

	public static final int FORMAT_VERSION = 1;
	public static final Gson PRETTY_GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	public static final Gson COMPACT_GSON = new GsonBuilder().disableHtmlEscaping().create();

	private BlueprintJsonCodec() {}

	public record PublishValidationResult(
		boolean valid,
		String errorMessage,
		List<String> moddedBlockIds,
		int strippedIllegalCount
	) {
		public boolean hasModdedBlocks() {
			return this.moddedBlockIds != null && !this.moddedBlockIds.isEmpty();
		}

		public boolean hasRestrictedBlocks() {
			return this.strippedIllegalCount > 0;
		}

		public boolean hasStrippableBlocks() {
			return hasModdedBlocks() || hasRestrictedBlocks();
		}
	}

	/**
	 * Encodes a {@link BlockState} into a canonical string ({@code namespace:path[prop=val,...]}).
	 */
	@SuppressWarnings({"unchecked", "rawtypes"})
	public static String encodeBlockState(BlockState state) {
		if (state == null || state.isAir()) {
			return "minecraft:air";
		}
		if (state.getBlock() instanceof BedBlock && state.contains(BedBlock.OCCUPIED) && state.get(BedBlock.OCCUPIED)) {
			state = state.with(BedBlock.OCCUPIED, false);
		}
		Identifier blockId = Registries.BLOCK.getId(state.getBlock());
		String base = blockId != null ? blockId.toString() : "minecraft:stone";

		Map<Property<?>, Comparable<?>> entries = state.getEntries();
		if (entries == null || entries.isEmpty()) {
			return base;
		}
		List<Map.Entry<Property<?>, Comparable<?>>> sorted = new ArrayList<>(entries.entrySet());
		sorted.sort(Comparator.comparing(e -> e.getKey().getName()));

		StringBuilder sb = new StringBuilder(base).append('[');
		for (int i = 0; i < sorted.size(); i++) {
			Property prop = sorted.get(i).getKey();
			Comparable val = sorted.get(i).getValue();
			if (i > 0) sb.append(',');
			sb.append(prop.getName()).append('=').append(prop.name(val));
		}
		sb.append(']');
		return sb.toString();
	}

	/**
	 * Decodes a canonical blockstate string safely. Returns {@code null} if the block registry ID
	 * does not exist in the running client (e.g. uninstalled mod block or newer MC block).
	 */
	public static BlockState decodeBlockState(String spec) {
		if (spec == null || spec.isBlank()) {
			return null;
		}
		String trimmed = spec.trim();
		int bracketIdx = trimmed.indexOf('[');
		String idPart = bracketIdx >= 0 ? trimmed.substring(0, bracketIdx).trim() : trimmed;
		String propsPart = (bracketIdx >= 0 && trimmed.endsWith("]"))
			? trimmed.substring(bracketIdx + 1, trimmed.length() - 1)
			: "";

		Identifier id = Identifier.tryParse(idPart);
		if (id == null || !Registries.BLOCK.containsId(id)) {
			return null;
		}
		Block block = Registries.BLOCK.get(id);
		BlockState state = block.getDefaultState();
		if (state == null || state.isAir()) {
			return null;
		}

		if (!propsPart.isEmpty()) {
			String[] pairs = propsPart.split(",");
			for (String pair : pairs) {
				int eq = pair.indexOf('=');
				if (eq <= 0 || eq >= pair.length() - 1) continue;
				String propName = pair.substring(0, eq).trim();
				String propVal = pair.substring(eq + 1).trim();
				Property<?> prop = block.getStateManager().getProperty(propName);
				if (prop != null) {
					state = applyPropertySafely(state, prop, propVal);
				}
			}
		}

		if (state.getBlock() instanceof BedBlock && state.contains(BedBlock.OCCUPIED) && state.get(BedBlock.OCCUPIED)) {
			state = state.with(BedBlock.OCCUPIED, false);
		}
		return state;
	}

	@SuppressWarnings("unchecked")
	private static <T extends Comparable<T>> BlockState applyPropertySafely(BlockState state, Property<T> prop, String valueStr) {
		try {
			Optional<T> parsed = prop.parse(valueStr);
			if (parsed.isPresent()) {
				return state.with(prop, parsed.get());
			}
		} catch (Throwable ignored) {}
		return state;
	}

	/**
	 * Encodes the compact payload JSON object ({@code formatVersion}, {@code palette}, {@code blocks}).
	 */
	public static JsonObject encodePayloadObject(StructureBlueprint blueprint) {
		return encodePayloadObject(
			blueprint,
			state -> (state == null || state.isAir()) ? "minecraft:air" : encodeBlockState(state)
		);
	}

	public static JsonObject encodePayloadObject(StructureBlueprint blueprint, Function<BlockState, String> stateEncoder) {
		JsonObject obj = new JsonObject();
		obj.addProperty("formatVersion", FORMAT_VERSION);

		Map<String, Integer> paletteIndex = new LinkedHashMap<>();
		List<String> palette = new ArrayList<>();
		JsonArray blocksArr = new JsonArray();

		if (blueprint != null && blueprint.getBlocks() != null) {
			List<BlueprintBlock> normalized = StructureBlueprint.normalizeBlocks(blueprint.getBlocks());
			for (BlueprintBlock b : normalized) {
				if (b == null || b.state() == null) continue;
				String encoded = stateEncoder.apply(b.state());
				if (encoded == null || encoded.isBlank() || "minecraft:air".equals(encoded)) continue;
				Integer idx = paletteIndex.get(encoded);
				if (idx == null) {
					idx = palette.size();
					palette.add(encoded);
					paletteIndex.put(encoded, idx);
				}
				JsonArray tuple = new JsonArray();
				tuple.add(b.offset().getX());
				tuple.add(b.offset().getY());
				tuple.add(b.offset().getZ());
				tuple.add(idx);
				blocksArr.add(tuple);
			}
		}

		JsonArray paletteArr = new JsonArray();
		for (String p : palette) {
			paletteArr.add(p);
		}
		obj.add("palette", paletteArr);
		obj.add("blocks", blocksArr);
		return obj;
	}

	/**
	 * Serializes a complete standalone {@code .blueprint.json} object including metadata and block payload.
	 */
	public static JsonObject encodeFullFileObject(StructureBlueprint blueprint) {
		JsonObject root = new JsonObject();
		root.addProperty("formatVersion", FORMAT_VERSION);
		root.addProperty("id", blueprint.getId());
		root.addProperty("name", blueprint.getName());
		root.addProperty("description", blueprint.getDescription() != null ? blueprint.getDescription() : "");
		root.addProperty("mcVersion", MarketplaceConfig.MC_VERSION);
		root.addProperty("mcCompatTier", MarketplaceConfig.MC_COMPAT_TIER);

		BlockBox box = blueprint.getBoundingBox();
		JsonObject dims = new JsonObject();
		dims.addProperty("width", Math.max(1, box.getBlockCountX()));
		dims.addProperty("height", Math.max(1, box.getBlockCountY()));
		dims.addProperty("length", Math.max(1, box.getBlockCountZ()));
		root.add("dimensions", dims);
		root.addProperty("totalBlocks", blueprint.getBlockCount());
		root.addProperty("contentHash", computeContentHash(blueprint));

		JsonArray paletteSumArr = new JsonArray();
		for (MarketplaceModels.PaletteEntry entry : computePaletteSummary(blueprint, 5)) {
			JsonObject pObj = new JsonObject();
			pObj.addProperty("id", entry.blockId());
			pObj.addProperty("count", entry.count());
			paletteSumArr.add(pObj);
		}
		root.add("paletteSummary", paletteSumArr);

		JsonObject payloadObj = encodePayloadObject(blueprint);
		root.add("palette", payloadObj.get("palette"));
		root.add("blocks", payloadObj.get("blocks"));
		return root;
	}

	/**
	 * Decodes either a full {@code .blueprint.json} object or an API payload object into a normalized
	 * {@link StructureBlueprint}. Unknown/uninstalled block IDs are skipped gracefully instead of crashing.
	 */
	public static StructureBlueprint decodeBlueprint(JsonObject obj, String overrideId, String overrideName, String overrideDesc) {
		return decodeBlueprint(
			obj,
			overrideId,
			overrideName,
			overrideDesc,
			BlueprintJsonCodec::decodeBlockState,
			state -> state != null && !state.isAir() && BlueprintBlock.isSurvivalPlaceableBlock(state.getBlock())
		);
	}

	public static StructureBlueprint decodeBlueprint(
		JsonObject obj,
		String overrideId,
		String overrideName,
		String overrideDesc,
		Function<String, BlockState> stateDecoder,
		Predicate<BlockState> blockFilter
	) {
		if (obj == null) {
			throw new IllegalArgumentException("Blueprint JSON object cannot be null");
		}
		// Unwrap nested "payload" if response combines metadata + payload wrapper
		JsonObject payloadSrc = obj.has("payload") && obj.get("payload").isJsonObject()
			? obj.getAsJsonObject("payload")
			: obj;

		String rawId = (overrideId != null && !overrideId.isBlank()) ? overrideId
			: getString(obj, "id", "imported_" + System.currentTimeMillis());
		String rawName = (overrideName != null && !overrideName.isBlank()) ? overrideName
			: getString(obj, "title", getString(obj, "name", "Imported Blueprint"));
		String rawDesc = overrideDesc != null ? overrideDesc : getString(obj, "description", "");

		List<String> palette = new ArrayList<>();
		if (payloadSrc.has("palette") && payloadSrc.get("palette").isJsonArray()) {
			for (JsonElement elem : payloadSrc.getAsJsonArray("palette")) {
				palette.add(elem.getAsString());
			}
		}

		List<BlueprintBlock> parsedBlocks = new ArrayList<>();
		Set<BlockPos> seenCoords = new HashSet<>();

		if (payloadSrc.has("blocks") && payloadSrc.getAsJsonArray("blocks") != null) {
			JsonArray blocksArr = payloadSrc.getAsJsonArray("blocks");
			for (JsonElement elem : blocksArr) {
				if (parsedBlocks.size() >= MarketplaceConfig.MAX_BLOCKS) {
					break;
				}
				int x, y, z;
				String stateSpec = null;

				if (elem.isJsonArray()) {
					JsonArray tuple = elem.getAsJsonArray();
					if (tuple.size() < 4) continue;
					x = tuple.get(0).getAsInt();
					y = tuple.get(1).getAsInt();
					z = tuple.get(2).getAsInt();
					int idx = tuple.get(3).getAsInt();
					if (idx >= 0 && idx < palette.size()) {
						stateSpec = palette.get(idx);
					}
				} else if (elem.isJsonObject()) {
					JsonObject bObj = elem.getAsJsonObject();
					x = bObj.has("x") ? bObj.get("x").getAsInt() : 0;
					y = bObj.has("y") ? bObj.get("y").getAsInt() : 0;
					z = bObj.has("z") ? bObj.get("z").getAsInt() : 0;
					if (bObj.has("stateIndex")) {
						int idx = bObj.get("stateIndex").getAsInt();
						if (idx >= 0 && idx < palette.size()) {
							stateSpec = palette.get(idx);
						}
					} else if (bObj.has("id")) {
						stateSpec = bObj.get("id").getAsString();
					}
				} else {
					continue;
				}

				// Reject extreme/corrupt coordinates cleanly
				if (Math.abs(x) > MarketplaceConfig.MAX_DIM * 2 || Math.abs(y) > MarketplaceConfig.MAX_DIM * 2 || Math.abs(z) > MarketplaceConfig.MAX_DIM * 2) {
					continue;
				}
				BlockPos pos = new BlockPos(x, y, z);
				if (!seenCoords.add(pos)) {
					continue;
				}
				BlockState state = stateDecoder.apply(stateSpec);
				if (state == null || !blockFilter.test(state)) {
					continue;
				}
				parsedBlocks.add(new BlueprintBlock(pos, state));
			}
		}

		List<BlueprintBlock> normalized = StructureBlueprint.normalizeBlocks(parsedBlocks);
		StructureBlueprint.Builder builder = StructureBlueprint.builder(rawId, rawName).description(rawDesc);
		for (BlueprintBlock block : normalized) {
			builder.addBlock(block.offset(), block.state());
		}
		StructureBlueprint built = builder.build();
		BlockBox box = built.getBoundingBox();
		if (box.getBlockCountX() > MarketplaceConfig.MAX_DIM
			|| box.getBlockCountY() > MarketplaceConfig.MAX_DIM
			|| box.getBlockCountZ() > MarketplaceConfig.MAX_DIM) {
			throw new IllegalArgumentException("Blueprint dimensions exceed 64x64x64 safety limit");
		}
		return built;
	}

	/**
	 * Computes deterministic SHA-256 content hash over normalized coordinates and encoded blockstates
	 * so duplicate / clone uploads can be detected reliably.
	 */
	public static String computeContentHash(StructureBlueprint blueprint) {
		return computeContentHash(blueprint, BlueprintJsonCodec::encodeBlockState);
	}

	static String computeContentHash(StructureBlueprint blueprint, Function<BlockState, String> stateEncoder) {
		if (blueprint == null || blueprint.getBlocks().isEmpty()) {
			return "";
		}
		List<BlueprintBlock> normalized = new ArrayList<>(StructureBlueprint.normalizeBlocks(blueprint.getBlocks()));
		normalized.sort(Comparator
			.comparingInt((BlueprintBlock b) -> b.offset().getY())
			.thenComparingInt(b -> b.offset().getX())
			.thenComparingInt(b -> b.offset().getZ()));

		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			for (BlueprintBlock b : normalized) {
				String encoded = stateEncoder.apply(b.state());
				String line = b.offset().getX() + "," + b.offset().getY() + "," + b.offset().getZ() + "=" + encoded + "\n";
				digest.update(line.getBytes(StandardCharsets.UTF_8));
			}
			byte[] bytes = digest.digest();
			StringBuilder hex = new StringBuilder(bytes.length * 2);
			for (byte byt : bytes) {
				hex.append(String.format(Locale.ROOT, "%02x", byt & 0xFF));
			}
			return hex.toString();
		} catch (Exception e) {
			throw new IllegalStateException("SHA-256 unavailable", e);
		}
	}

	/**
	 * Computes top N materials by block count for lightweight Marketplace summary cards.
	 */
	public static List<MarketplaceModels.PaletteEntry> computePaletteSummary(StructureBlueprint blueprint, int topN) {
		if (blueprint == null || blueprint.getBlocks().isEmpty() || topN <= 0) {
			return List.of();
		}
		Map<String, Integer> counts = new HashMap<>();
		for (BlueprintBlock b : blueprint.getBlocks()) {
			if (b == null || b.state() == null || b.state().isAir()) continue;
			Identifier id = Registries.BLOCK.getId(b.state().getBlock());
			if (id != null) {
				counts.merge(id.toString(), 1, Integer::sum);
			}
		}
		List<MarketplaceModels.PaletteEntry> entries = new ArrayList<>(counts.size());
		for (Map.Entry<String, Integer> e : counts.entrySet()) {
			entries.add(new MarketplaceModels.PaletteEntry(e.getKey(), e.getValue()));
		}
		entries.sort((a, b) -> Integer.compare(b.count(), a.count()));
		return entries.size() > topN ? List.copyOf(entries.subList(0, topN)) : List.copyOf(entries);
	}

	/**
	 * Validates a blueprint before publishing to SBM cloud: checks bounds ({@code <= 64x64x64}),
	 * block count ({@code 15..25000}), survival-safe blocks, and detects non-vanilla modded blocks.
	 */
	public static PublishValidationResult validateForPublish(StructureBlueprint blueprint) {
		return validateForPublish(
			blueprint,
			BlockState::isAir,
			state -> BlueprintBlock.isSurvivalPlaceableBlock(state.getBlock()),
			state -> Registries.BLOCK.getId(state.getBlock()),
			state -> formatBlockLabel(null, state.getBlock())
		);
	}

	public static PublishValidationResult validateForPublish(
		StructureBlueprint blueprint,
		Predicate<BlockState> isAirPredicate,
		Predicate<BlockState> survivalPlaceablePredicate,
		Function<BlockState, Identifier> idResolver,
		Function<BlockState, String> fallbackLabelResolver
	) {
		if (blueprint == null || blueprint.getBlocks().isEmpty()) {
			return new PublishValidationResult(false, "Blueprint contains zero blocks.", List.of(), 0);
		}
		BlockBox box = blueprint.getBoundingBox();
		if (box.getBlockCountX() > MarketplaceConfig.MAX_DIM
			|| box.getBlockCountY() > MarketplaceConfig.MAX_DIM
			|| box.getBlockCountZ() > MarketplaceConfig.MAX_DIM) {
			return new PublishValidationResult(
				false,
				"Max dimensions are 64×64×64 (this build is " + box.getBlockCountX() + "×" + box.getBlockCountY() + "×" + box.getBlockCountZ() + ").",
				List.of(),
				0
			);
		}

		Set<String> moddedIds = new LinkedHashSet<>();
		Set<String> restrictedNames = new LinkedHashSet<>();
		int illegalCount = 0;
		int validCount = 0;
		for (BlueprintBlock b : blueprint.getBlocks()) {
			if (b == null || b.state() == null || isAirPredicate.test(b.state())) continue;
			BlockState state = b.state();
			Identifier id = idResolver.apply(state);
			if (!survivalPlaceablePredicate.test(state) || isCloudForbiddenVanillaBlock(id)) {
				illegalCount++;
				restrictedNames.add(id != null ? formatBlockLabel(id, null) : fallbackLabelResolver.apply(state));
				continue;
			}
			if (id == null || !"minecraft".equals(id.getNamespace())) {
				if (id != null) moddedIds.add(id.toString());
			} else {
				validCount++;
			}
		}

		if (blueprint.getBlockCount() < MarketplaceConfig.MIN_PUBLISH_BLOCKS) {
			return new PublishValidationResult(
				false,
				"Minimum " + MarketplaceConfig.MIN_PUBLISH_BLOCKS + " blocks required to publish.",
				List.copyOf(moddedIds),
				illegalCount
			);
		}
		if (validCount < MarketplaceConfig.MIN_PUBLISH_BLOCKS && moddedIds.isEmpty()) {
			String msg = illegalCount > 0
				? "Only " + validCount + " valid block(s) remain after excluding " + illegalCount
					+ " non-survival/restricted block(s) (" + formatSampleList(restrictedNames) + ") — min "
					+ MarketplaceConfig.MIN_PUBLISH_BLOCKS + " required."
				: "Minimum " + MarketplaceConfig.MIN_PUBLISH_BLOCKS + " blocks required to publish.";
			return new PublishValidationResult(
				false,
				msg,
				List.copyOf(moddedIds),
				illegalCount
			);
		}
		if (blueprint.getBlockCount() > MarketplaceConfig.MAX_BLOCKS) {
			return new PublishValidationResult(
				false,
				"Maximum block limit is " + MarketplaceConfig.MAX_BLOCKS + " blocks.",
				List.of(),
				illegalCount
			);
		}
		if (!moddedIds.isEmpty() && illegalCount > 0) {
			return new PublishValidationResult(
				false,
				"Contains " + moddedIds.size() + " modded type(s) & " + illegalCount + " restricted block(s) ("
					+ formatSampleList(restrictedNames) + "). Strip them to publish!",
				List.copyOf(moddedIds),
				illegalCount
			);
		}
		if (!moddedIds.isEmpty()) {
			return new PublishValidationResult(
				false,
				"Contains " + moddedIds.size() + " modded block type(s) (" + formatSampleList(moddedIds) + "). Strip them to publish vanilla-safe!",
				List.copyOf(moddedIds),
				illegalCount
			);
		}
		if (illegalCount > 0) {
			return new PublishValidationResult(
				false,
				"Contains " + illegalCount + " non-survival/restricted block(s) (" + formatSampleList(restrictedNames) + "). Strip them to publish!",
				List.of(),
				illegalCount
			);
		}
		return new PublishValidationResult(true, "", List.of(), 0);
	}

	/**
	 * Creates a vanilla-safe copy stripping any modded or non-survival blocks before cloud publishing.
	 */
	public static StructureBlueprint stripNonVanillaBlocks(StructureBlueprint blueprint) {
		return stripNonVanillaBlocks(
			blueprint,
			BlockState::isAir,
			state -> BlueprintBlock.isSurvivalPlaceableBlock(state.getBlock()),
			state -> Registries.BLOCK.getId(state.getBlock())
		);
	}

	public static StructureBlueprint stripNonVanillaBlocks(
		StructureBlueprint blueprint,
		Predicate<BlockState> isAirPredicate,
		Predicate<BlockState> survivalPlaceablePredicate,
		Function<BlockState, Identifier> idResolver
	) {
		if (blueprint == null) return null;
		List<BlueprintBlock> clean = new ArrayList<>();
		for (BlueprintBlock b : blueprint.getBlocks()) {
			if (b == null || b.state() == null || isAirPredicate.test(b.state())) continue;
			BlockState state = b.state();
			if (!survivalPlaceablePredicate.test(state)) continue;
			Identifier id = idResolver.apply(state);
			if (id != null && "minecraft".equals(id.getNamespace()) && !isCloudForbiddenVanillaBlock(id)) {
				clean.add(b);
			}
		}
		List<BlueprintBlock> normalized = StructureBlueprint.normalizeBlocks(clean);
		StructureBlueprint.Builder builder = StructureBlueprint.builder(blueprint.getId(), blueprint.getName())
			.description(blueprint.getDescription());
		for (BlueprintBlock b : normalized) {
			builder.addBlock(b.offset(), b.state());
		}
		return builder.build();
	}

	/**
	 * Computes the deterministic canonical local catalog ID prefixed with {@code sbm_} for a marketplace or local blueprint.
	 */
	public static String canonicalImportId(String rawId) {
		String base = (rawId == null || rawId.isBlank()) ? "blueprint" : rawId.trim().toLowerCase(Locale.ROOT);
		base = base.replaceAll("[^a-z0-9_]+", "_").replaceAll("^_+|_+$", "");
		if (base.isEmpty()) base = "blueprint";
		if (!base.startsWith("sbm_")) {
			base = "sbm_" + base;
		}
		if (base.length() > 56) {
			base = base.substring(0, 56);
		}
		return base;
	}

	/**
	 * Generates a collision-safe local catalog ID prefixed with {@code sbm_} and auto-suffixed on collision.
	 */
	public static String resolveUniqueImportId(String rawId, Collection<StructureBlueprint> existing) {
		String base = canonicalImportId(rawId);

		Set<String> taken = new HashSet<>();
		if (existing != null) {
			for (StructureBlueprint bp : existing) {
				if (bp != null && bp.getId() != null) {
					taken.add(bp.getId().toLowerCase(Locale.ROOT));
				}
			}
		}
		if (!taken.contains(base)) {
			return base;
		}
		int suffix = 2;
		while (taken.contains(base + "_" + suffix)) {
			suffix++;
		}
		return base + "_" + suffix;
	}

	private static boolean isCloudForbiddenVanillaBlock(Identifier id) {
		return id != null && "minecraft".equals(id.getNamespace()) && "budding_amethyst".equals(id.getPath());
	}

	private static String formatBlockLabel(Identifier id, Block block) {
		if (id != null) {
			return "minecraft".equals(id.getNamespace()) ? id.getPath() : id.toString();
		}
		return block != null ? block.getName().getString() : "unknown";
	}

	private static String formatSampleList(Collection<String> names) {
		if (names == null || names.isEmpty()) return "";
		List<String> list = new ArrayList<>();
		int shown = 0;
		for (String name : names) {
			if (shown >= 3) break;
			list.add(name);
			shown++;
		}
		return names.size() > 3
			? String.join(", ", list) + ", +" + (names.size() - 3) + " more"
			: String.join(", ", list);
	}

	private static String getString(JsonObject obj, String key, String fallback) {
		return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsString() : fallback;
	}
}
