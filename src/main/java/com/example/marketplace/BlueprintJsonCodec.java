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
import net.minecraft.block.BlockEntityProvider;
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
		List<MarketplaceModels.RequiredMod> requiredMods,
		int moddedBlockCount,
		int strippedIllegalCount,
		boolean hasModdedBlockEntities
	) {
		public PublishValidationResult {
			moddedBlockIds = moddedBlockIds != null ? List.copyOf(moddedBlockIds) : List.of();
			requiredMods = requiredMods != null ? List.copyOf(requiredMods) : List.of();
			moddedBlockCount = Math.max(0, moddedBlockCount);
			strippedIllegalCount = Math.max(0, strippedIllegalCount);
		}

		public PublishValidationResult(
			boolean valid,
			String errorMessage,
			List<String> moddedBlockIds,
			int strippedIllegalCount
		) {
			this(
				valid,
				errorMessage,
				moddedBlockIds,
				deriveRequiredModsFromBlockIds(moddedBlockIds),
				moddedBlockIds != null ? moddedBlockIds.size() : 0,
				strippedIllegalCount,
				false
			);
		}

		public boolean hasModdedBlocks() {
			return !this.requiredMods.isEmpty() || !this.moddedBlockIds.isEmpty() || this.moddedBlockCount > 0;
		}

		public boolean hasRestrictedBlocks() {
			return this.strippedIllegalCount > 0;
		}

		public boolean hasStrippableBlocks() {
			return hasRestrictedBlocks();
		}
	}

	public record DecodedBlueprintResult(
		StructureBlueprint blueprint,
		int totalSourceBlocks,
		int missingBlockCount,
		List<String> missingBlockIds,
		List<String> missingNamespaces,
		Map<String, Integer> missingNamespaceCounts,
		List<String> paletteColors
	) {
		public DecodedBlueprintResult {
			missingBlockIds = missingBlockIds != null ? List.copyOf(missingBlockIds) : List.of();
			missingNamespaces = missingNamespaces != null ? List.copyOf(missingNamespaces) : List.of();
			missingNamespaceCounts = missingNamespaceCounts != null ? Map.copyOf(missingNamespaceCounts) : Map.of();
			paletteColors = paletteColors != null ? List.copyOf(paletteColors) : List.of();
		}

		public boolean hasMissingBlocks() {
			return this.missingBlockCount > 0;
		}

		public boolean isComplete() {
			return this.missingBlockCount == 0 && this.blueprint != null && this.blueprint.getBlockCount() > 0;
		}
	}

	public record ModInspection(
		boolean modded,
		List<MarketplaceModels.RequiredMod> requiredMods,
		int moddedBlockCount
	) {
		public ModInspection {
			requiredMods = requiredMods != null ? List.copyOf(requiredMods) : List.of();
			moddedBlockCount = Math.max(0, moddedBlockCount);
			modded = modded || !requiredMods.isEmpty() || moddedBlockCount > 0;
		}
	}

	private static List<MarketplaceModels.RequiredMod> deriveRequiredModsFromBlockIds(List<String> blockIds) {
		if (blockIds == null || blockIds.isEmpty()) {
			return List.of();
		}
		Set<String> seen = new LinkedHashSet<>();
		List<MarketplaceModels.RequiredMod> out = new ArrayList<>();
		for (String idStr : blockIds) {
			String ns = MarketplaceModCompat.extractNamespaceFromStateSpec(idStr);
			if (!MarketplaceModCompat.isOwnOrVanillaNamespace(ns) && seen.add(ns)) {
				out.add(new MarketplaceModels.RequiredMod(ns, MarketplaceModCompat.resolveInstalledModDisplayName(ns), ""));
			}
		}
		return List.copyOf(out);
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
	 * Encodes the compact payload JSON object ({@code formatVersion}, {@code palette}, {@code paletteColors}, {@code blocks}).
	 */
	public static JsonObject encodePayloadObject(StructureBlueprint blueprint) {
		return encodePayloadObject(
			blueprint,
			state -> (state == null || state.isAir()) ? "minecraft:air" : encodeBlockState(state),
			BlueprintJsonCodec::resolvePaletteHexColor
		);
	}

	public static JsonObject encodePayloadObject(StructureBlueprint blueprint, Function<BlockState, String> stateEncoder) {
		return encodePayloadObject(blueprint, stateEncoder, null);
	}

	public static JsonObject encodePayloadObject(
		StructureBlueprint blueprint,
		Function<BlockState, String> stateEncoder,
		Function<BlockState, String> colorEncoder
	) {
		JsonObject obj = new JsonObject();
		obj.addProperty("formatVersion", FORMAT_VERSION);

		Map<String, Integer> paletteIndex = new LinkedHashMap<>();
		List<String> palette = new ArrayList<>();
		List<String> paletteColors = colorEncoder != null ? new ArrayList<>() : null;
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
					if (paletteColors != null) {
						String hex = colorEncoder.apply(b.state());
						paletteColors.add((hex != null && hex.matches("^#[0-9A-Fa-f]{6}$")) ? hex : "#7F8C8D");
					}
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
		if (paletteColors != null) {
			JsonArray colorsArr = new JsonArray();
			for (String hex : paletteColors) {
				colorsArr.add(hex);
			}
			obj.add("paletteColors", colorsArr);
		}
		obj.add("blocks", blocksArr);
		return obj;
	}

	/**
	 * Resolves a block's map color as an {@code #RRGGBB} hex string for lightweight web 3D previews.
	 */
	public static String resolvePaletteHexColor(BlockState state) {
		if (state == null || state.getBlock() == null) {
			return "#7F8C8D";
		}
		try {
			int rgb = state.getBlock().getDefaultMapColor().color & 0xFFFFFF;
			if (rgb != 0) {
				return String.format(Locale.ROOT, "#%06X", rgb);
			}
		} catch (Throwable ignored) {
		}
		return "#7F8C8D";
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
		return decodeBlueprintWithReport(obj, overrideId, overrideName, overrideDesc).blueprint();
	}

	public static StructureBlueprint decodeBlueprint(
		JsonObject obj,
		String overrideId,
		String overrideName,
		String overrideDesc,
		Function<String, BlockState> stateDecoder,
		Predicate<BlockState> blockFilter
	) {
		return decodeBlueprintWithReport(obj, overrideId, overrideName, overrideDesc, stateDecoder, blockFilter).blueprint();
	}

	/**
	 * Decodes a blueprint JSON object and returns a detailed compatibility report tracking any missing/uninstalled
	 * block IDs and namespaces (including mod version mismatches where the mod is loaded but a block is missing).
	 */
	public static DecodedBlueprintResult decodeBlueprintWithReport(
		JsonObject obj,
		String overrideId,
		String overrideName,
		String overrideDesc
	) {
		return decodeBlueprintWithReport(
			obj,
			overrideId,
			overrideName,
			overrideDesc,
			BlueprintJsonCodec::decodeBlockState,
			state -> state != null && !state.isAir() && BlueprintBlock.isSurvivalPlaceableBlock(state.getBlock())
		);
	}

	public static DecodedBlueprintResult decodeBlueprintWithReport(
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

		List<String> paletteColors = new ArrayList<>();
		if (payloadSrc.has("paletteColors") && payloadSrc.get("paletteColors").isJsonArray()) {
			for (JsonElement elem : payloadSrc.getAsJsonArray("paletteColors")) {
				paletteColors.add(elem.getAsString());
			}
		}

		List<BlueprintBlock> parsedBlocks = new ArrayList<>();
		Set<BlockPos> seenCoords = new HashSet<>();
		int totalSourceBlocks = 0;
		int missingBlockCount = 0;
		Set<String> missingBlockIds = new LinkedHashSet<>();
		Set<String> missingNamespaces = new LinkedHashSet<>();
		Map<String, Integer> missingNamespaceCounts = new LinkedHashMap<>();
		int rawMinX = Integer.MAX_VALUE, rawMaxX = Integer.MIN_VALUE;
		int rawMinY = Integer.MAX_VALUE, rawMaxY = Integer.MIN_VALUE;
		int rawMinZ = Integer.MAX_VALUE, rawMaxZ = Integer.MIN_VALUE;

		if (payloadSrc.has("blocks") && payloadSrc.get("blocks").isJsonArray()) {
			JsonArray blocksArr = payloadSrc.getAsJsonArray("blocks");
			for (JsonElement elem : blocksArr) {
				if (totalSourceBlocks >= MarketplaceConfig.MAX_BLOCKS) {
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
				if (Math.abs(x) > MarketplaceConfig.MAX_DIM * 2 || Math.abs(y) > MarketplaceConfig.MAX_HEIGHT * 2 || Math.abs(z) > MarketplaceConfig.MAX_DIM * 2) {
					continue;
				}
				BlockPos pos = new BlockPos(x, y, z);
				if (!seenCoords.add(pos)) {
					continue;
				}
				if (stateSpec == null || stateSpec.isBlank() || "minecraft:air".equalsIgnoreCase(stateSpec.trim())) {
					continue;
				}
				totalSourceBlocks++;
				if (x < rawMinX) rawMinX = x; if (x > rawMaxX) rawMaxX = x;
				if (y < rawMinY) rawMinY = y; if (y > rawMaxY) rawMaxY = y;
				if (z < rawMinZ) rawMinZ = z; if (z > rawMaxZ) rawMaxZ = z;

				BlockState state = stateDecoder.apply(stateSpec);
				if (state == null) {
					missingBlockCount++;
					String blockId = MarketplaceModCompat.extractBlockIdFromStateSpec(stateSpec);
					if (!blockId.isEmpty() && missingBlockIds.size() < 64) {
						missingBlockIds.add(blockId);
					}
					String ns = MarketplaceModCompat.extractNamespaceFromStateSpec(stateSpec);
					if (!MarketplaceModCompat.isOwnOrVanillaNamespace(ns)) {
						missingNamespaces.add(ns);
						missingNamespaceCounts.merge(ns, 1, Integer::sum);
					}
					continue;
				}
				if (!blockFilter.test(state)) {
					continue;
				}
				parsedBlocks.add(new BlueprintBlock(pos, state));
			}
		}

		if (totalSourceBlocks > 0) {
			if ((rawMaxX - rawMinX + 1) > MarketplaceConfig.MAX_DIM
				|| (rawMaxY - rawMinY + 1) > MarketplaceConfig.MAX_HEIGHT
				|| (rawMaxZ - rawMinZ + 1) > MarketplaceConfig.MAX_DIM) {
				throw new IllegalArgumentException("Blueprint dimensions exceed 64x96x64 safety limit");
			}
		}

		List<BlueprintBlock> normalized = StructureBlueprint.normalizeBlocks(parsedBlocks);
		StructureBlueprint.Builder builder = StructureBlueprint.builder(rawId, rawName).description(rawDesc);
		for (BlueprintBlock block : normalized) {
			builder.addBlock(block.offset(), block.state());
		}
		StructureBlueprint built = builder.build();
		if (!parsedBlocks.isEmpty()) {
			BlockBox box = built.getBoundingBox();
			if (box.getBlockCountX() > MarketplaceConfig.MAX_DIM
				|| box.getBlockCountY() > MarketplaceConfig.MAX_HEIGHT
				|| box.getBlockCountZ() > MarketplaceConfig.MAX_DIM) {
				throw new IllegalArgumentException("Blueprint dimensions exceed 64x96x64 safety limit");
			}
		}
		return new DecodedBlueprintResult(
			built,
			totalSourceBlocks,
			missingBlockCount,
			List.copyOf(missingBlockIds),
			List.copyOf(missingNamespaces),
			missingNamespaceCounts,
			paletteColors
		);
	}

	/**
	 * Scans raw JSON palette & blocks without requiring modded blocks to be registered in the running game.
	 */
	public static ModInspection inspectRawPayloadMods(JsonObject obj) {
		if (obj == null) {
			return new ModInspection(false, List.of(), 0);
		}
		JsonObject payloadSrc = obj.has("payload") && obj.get("payload").isJsonObject()
			? obj.getAsJsonObject("payload")
			: obj;
		List<String> palette = new ArrayList<>();
		if (payloadSrc.has("palette") && payloadSrc.get("palette").isJsonArray()) {
			for (JsonElement elem : payloadSrc.getAsJsonArray("palette")) {
				palette.add(elem.getAsString());
			}
		}

		Set<String> namespaces = new LinkedHashSet<>();
		int moddedBlockCount = 0;
		if (payloadSrc.has("blocks") && payloadSrc.get("blocks").isJsonArray()) {
			for (JsonElement elem : payloadSrc.getAsJsonArray("blocks")) {
				String stateSpec = null;
				if (elem.isJsonArray()) {
					JsonArray tuple = elem.getAsJsonArray();
					if (tuple.size() >= 4) {
						int idx = tuple.get(3).getAsInt();
						if (idx >= 0 && idx < palette.size()) {
							stateSpec = palette.get(idx);
						}
					}
				} else if (elem.isJsonObject()) {
					JsonObject bObj = elem.getAsJsonObject();
					if (bObj.has("stateIndex")) {
						int idx = bObj.get("stateIndex").getAsInt();
						if (idx >= 0 && idx < palette.size()) {
							stateSpec = palette.get(idx);
						}
					} else if (bObj.has("id")) {
						stateSpec = bObj.get("id").getAsString();
					}
				}
				String ns = MarketplaceModCompat.extractNamespaceFromStateSpec(stateSpec);
				if (!MarketplaceModCompat.isOwnOrVanillaNamespace(ns)) {
					namespaces.add(ns);
					moddedBlockCount++;
				}
			}
		}
		if (namespaces.isEmpty() && !palette.isEmpty()) {
			for (String spec : palette) {
				String ns = MarketplaceModCompat.extractNamespaceFromStateSpec(spec);
				if (!MarketplaceModCompat.isOwnOrVanillaNamespace(ns)) {
					namespaces.add(ns);
				}
			}
		}
		List<MarketplaceModels.RequiredMod> reqMods = new ArrayList<>(namespaces.size());
		for (String ns : namespaces) {
			reqMods.add(new MarketplaceModels.RequiredMod(ns, MarketplaceModCompat.resolveInstalledModDisplayName(ns), ""));
		}
		return new ModInspection(!reqMods.isEmpty() || moddedBlockCount > 0, reqMods, moddedBlockCount);
	}

	/**
	 * Computes deterministic SHA-256 content hash over normalized coordinates and encoded blockstates
	 * so duplicate / clone uploads can be detected reliably.
	 */
	public static String computeContentHash(StructureBlueprint blueprint) {
		return computeContentHash(blueprint, BlueprintJsonCodec::encodeBlockState);
	}

	/**
	 * Null- and dummy-safe wrapper around {@link #computeContentHash(StructureBlueprint)} returning
	 * {@code ""} for empty blueprints or non-registry test placeholders.
	 */
	public static String computeContentHashSafe(StructureBlueprint blueprint) {
		if (blueprint == null || blueprint.getBlocks().isEmpty()) {
			return "";
		}
		try {
			return computeContentHash(blueprint);
		} catch (Throwable ignored) {
			return "";
		}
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
	 * Validates a blueprint before publishing to SBM cloud: checks bounds ({@code <= 64x96x64}),
	 * block count ({@code 15..25000}), survival-safe blocks, and automatically detects required mods.
	 */
	public static PublishValidationResult validateForPublish(StructureBlueprint blueprint) {
		return validateForPublish(
			blueprint,
			BlockState::isAir,
			state -> BlueprintBlock.isSurvivalPlaceableBlock(state.getBlock()),
			state -> Registries.BLOCK.getId(state.getBlock()),
			state -> formatBlockLabel(null, state.getBlock()),
			state -> state != null && state.getBlock() instanceof BlockEntityProvider,
			MarketplaceModCompat::resolveInstalledModDisplayName
		);
	}

	public static PublishValidationResult validateForPublish(
		StructureBlueprint blueprint,
		Predicate<BlockState> isAirPredicate,
		Predicate<BlockState> survivalPlaceablePredicate,
		Function<BlockState, Identifier> idResolver,
		Function<BlockState, String> fallbackLabelResolver
	) {
		return validateForPublish(
			blueprint,
			isAirPredicate,
			survivalPlaceablePredicate,
			idResolver,
			fallbackLabelResolver,
			state -> false,
			MarketplaceModCompat::formatFallbackModName
		);
	}

	public static PublishValidationResult validateForPublish(
		StructureBlueprint blueprint,
		Predicate<BlockState> isAirPredicate,
		Predicate<BlockState> survivalPlaceablePredicate,
		Function<BlockState, Identifier> idResolver,
		Function<BlockState, String> fallbackLabelResolver,
		Predicate<BlockState> blockEntityPredicate,
		Function<String, String> modNameResolver
	) {
		if (blueprint == null || blueprint.getBlocks().isEmpty()) {
			return new PublishValidationResult(false, "Blueprint contains zero blocks.", List.of(), List.of(), 0, 0, false);
		}
		BlockBox box = blueprint.getBoundingBox();
		if (box.getBlockCountX() > MarketplaceConfig.MAX_DIM
			|| box.getBlockCountY() > MarketplaceConfig.MAX_HEIGHT
			|| box.getBlockCountZ() > MarketplaceConfig.MAX_DIM) {
			return new PublishValidationResult(
				false,
				"Max dimensions are 64×96×64 (this build is " + box.getBlockCountX() + "×" + box.getBlockCountY() + "×" + box.getBlockCountZ() + ").",
				List.of(),
				List.of(),
				0,
				0,
				false
			);
		}

		Set<String> moddedIds = new LinkedHashSet<>();
		Set<String> requiredModNamespaces = new LinkedHashSet<>();
		Set<String> restrictedNames = new LinkedHashSet<>();
		int moddedBlockCount = 0;
		int illegalCount = 0;
		int validCount = 0;
		boolean hasModdedBlockEntities = false;
		for (BlueprintBlock b : blueprint.getBlocks()) {
			if (b == null || b.state() == null || isAirPredicate.test(b.state())) continue;
			BlockState state = b.state();
			Identifier id = idResolver.apply(state);
			if (!survivalPlaceablePredicate.test(state) || isCloudForbiddenVanillaBlock(id)) {
				illegalCount++;
				restrictedNames.add(id != null ? formatBlockLabel(id, null) : fallbackLabelResolver.apply(state));
				continue;
			}
			validCount++;
			if (id != null && !MarketplaceModCompat.isOwnOrVanillaNamespace(id.getNamespace())) {
				moddedIds.add(id.toString());
				moddedBlockCount++;
				requiredModNamespaces.add(id.getNamespace().toLowerCase(Locale.ROOT));
				if (blockEntityPredicate != null && blockEntityPredicate.test(state)) {
					hasModdedBlockEntities = true;
				}
			}
		}

		List<MarketplaceModels.RequiredMod> requiredMods = new ArrayList<>(requiredModNamespaces.size());
		for (String ns : requiredModNamespaces) {
			String display = modNameResolver != null ? modNameResolver.apply(ns) : MarketplaceModCompat.formatFallbackModName(ns);
			requiredMods.add(new MarketplaceModels.RequiredMod(ns, display, ""));
		}

		if (blueprint.getBlockCount() < MarketplaceConfig.MIN_PUBLISH_BLOCKS) {
			return new PublishValidationResult(
				false,
				"Minimum " + MarketplaceConfig.MIN_PUBLISH_BLOCKS + " blocks required to publish.",
				List.copyOf(moddedIds),
				requiredMods,
				moddedBlockCount,
				illegalCount,
				hasModdedBlockEntities
			);
		}
		if (validCount < MarketplaceConfig.MIN_PUBLISH_BLOCKS) {
			String msg = illegalCount > 0
				? "Only " + validCount + " valid block(s) remain after excluding " + illegalCount
					+ " non-survival/restricted block(s) (" + formatSampleList(restrictedNames) + ") — min "
					+ MarketplaceConfig.MIN_PUBLISH_BLOCKS + " required."
				: "Minimum " + MarketplaceConfig.MIN_PUBLISH_BLOCKS + " blocks required to publish.";
			return new PublishValidationResult(
				false,
				msg,
				List.copyOf(moddedIds),
				requiredMods,
				moddedBlockCount,
				illegalCount,
				hasModdedBlockEntities
			);
		}
		if (blueprint.getBlockCount() > MarketplaceConfig.MAX_BLOCKS) {
			return new PublishValidationResult(
				false,
				"Maximum block limit is " + MarketplaceConfig.MAX_BLOCKS + " blocks.",
				List.copyOf(moddedIds),
				requiredMods,
				moddedBlockCount,
				illegalCount,
				hasModdedBlockEntities
			);
		}
		if (requiredMods.size() > MarketplaceConfig.MAX_REQUIRED_MODS) {
			return new PublishValidationResult(
				false,
				"Too many required mods (" + requiredMods.size() + ") — maximum " + MarketplaceConfig.MAX_REQUIRED_MODS + " allowed per blueprint.",
				List.copyOf(moddedIds),
				requiredMods,
				moddedBlockCount,
				illegalCount,
				hasModdedBlockEntities
			);
		}
		if (illegalCount > 0) {
			return new PublishValidationResult(
				false,
				"Contains " + illegalCount + " non-survival/restricted block(s) (" + formatSampleList(restrictedNames) + "). Strip restricted blocks to publish!",
				List.copyOf(moddedIds),
				requiredMods,
				moddedBlockCount,
				illegalCount,
				hasModdedBlockEntities
			);
		}
		return new PublishValidationResult(true, "", List.copyOf(moddedIds), requiredMods, moddedBlockCount, 0, hasModdedBlockEntities);
	}

	/**
	 * Strips only creative/restricted/non-survival blocks while keeping all survival-placeable vanilla and modded blocks intact.
	 */
	public static StructureBlueprint stripRestrictedBlocks(StructureBlueprint blueprint) {
		return stripRestrictedBlocks(
			blueprint,
			BlockState::isAir,
			state -> BlueprintBlock.isSurvivalPlaceableBlock(state.getBlock()),
			state -> Registries.BLOCK.getId(state.getBlock())
		);
	}

	public static StructureBlueprint stripRestrictedBlocks(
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
			if (!isCloudForbiddenVanillaBlock(id)) {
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
	 * Returns true if the given world catalog blueprint ID originated from a Marketplace or local-file import
	 * ({@code sbm_*} prefix).
	 */
	public static boolean isMarketplaceImportId(String id) {
		return id != null && id.trim().toLowerCase(Locale.ROOT).startsWith("sbm_");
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
