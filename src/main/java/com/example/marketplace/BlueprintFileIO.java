package com.example.marketplace;

import com.example.blueprint.StructureBlueprint;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import net.minecraft.util.math.BlockBox;

/**
 * Handles exporting and importing local {@code .blueprint.json} files in {@code <gameDir>/blueprints/}.
 */
public final class BlueprintFileIO {

	public static final String FILE_EXTENSION = ".blueprint.json";

	private BlueprintFileIO() {}

	/**
	 * Exports a {@link StructureBlueprint} to {@code <dir>/<sanitized>.blueprint.json}.
	 */
	public static Path exportBlueprint(StructureBlueprint blueprint, Path blueprintsDir) throws IOException {
		if (blueprint == null) {
			throw new IllegalArgumentException("Blueprint cannot be null");
		}
		Files.createDirectories(blueprintsDir);
		String baseSlug = sanitizeFilename(blueprint.getName());
		Path target = blueprintsDir.resolve(baseSlug + FILE_EXTENSION);
		int counter = 2;
		while (Files.exists(target)) {
			target = blueprintsDir.resolve(baseSlug + "_" + counter + FILE_EXTENSION);
			counter++;
		}
		JsonObject fileObj = BlueprintJsonCodec.encodeFullFileObject(blueprint);
		Files.writeString(target, BlueprintJsonCodec.PRETTY_GSON.toJson(fileObj), StandardCharsets.UTF_8);
		return target;
	}

	/**
	 * Scans {@code blueprintsDir} for valid {@code .blueprint.json} files and extracts lightweight summaries
	 * for display in the Marketplace's Local tab. Malformed files are safely ignored.
	 */
	public static List<MarketplaceModels.BlueprintSummary> scanLocalBlueprints(Path blueprintsDir) {
		if (blueprintsDir == null || !Files.isDirectory(blueprintsDir)) {
			return List.of();
		}
		List<MarketplaceModels.BlueprintSummary> results = new ArrayList<>();
		try (Stream<Path> stream = Files.list(blueprintsDir)) {
			List<Path> files = stream
				.filter(Files::isRegularFile)
				.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(FILE_EXTENSION))
				.sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)))
				.toList();

			for (Path file : files) {
				try {
					if (Files.size(file) > MarketplaceConfig.MAX_PAYLOAD_BYTES * 2L) continue;
					String raw = Files.readString(file, StandardCharsets.UTF_8);
					JsonObject obj = JsonParser.parseString(raw).getAsJsonObject();
					StructureBlueprint decoded = BlueprintJsonCodec.decodeBlueprint(obj, null, null, null);
					if (decoded.getBlockCount() == 0) continue;

					BlockBox box = decoded.getBoundingBox();
					String category = obj.has("categorySlug") ? obj.get("categorySlug").getAsString() : "castle";
					List<MarketplaceModels.PaletteEntry> paletteSum = new ArrayList<>();
					if (obj.has("paletteSummary") && obj.get("paletteSummary").isJsonArray()) {
						for (JsonElement elem : obj.getAsJsonArray("paletteSummary")) {
							if (!elem.isJsonObject()) continue;
							JsonObject pObj = elem.getAsJsonObject();
							String bId = pObj.has("id") ? pObj.get("id").getAsString() : "";
							int cnt = pObj.has("count") ? pObj.get("count").getAsInt() : 0;
							if (!bId.isBlank() && cnt > 0) {
								paletteSum.add(new MarketplaceModels.PaletteEntry(bId, cnt));
							}
						}
					}
					if (paletteSum.isEmpty()) {
						paletteSum = BlueprintJsonCodec.computePaletteSummary(decoded, 5);
					}
					results.add(new MarketplaceModels.BlueprintSummary(
						decoded.getId(),
						decoded.getName(),
						decoded.getDescription(),
						category,
						Collections.emptyList(),
						Math.max(1, box.getBlockCountX()),
						Math.max(1, box.getBlockCountY()),
						Math.max(1, box.getBlockCountZ()),
						decoded.getBlockCount(),
						paletteSum,
						0,
						obj.has("mcVersion") ? obj.get("mcVersion").getAsString() : MarketplaceConfig.MC_VERSION,
						false,
						"",
						"Local File",
						false,
						false,
						"",
						file
					));
				} catch (Exception ignored) {
					// Skip malformed/corrupt local blueprint files cleanly
				}
			}
		} catch (IOException ignored) {}
		return results;
	}

	/**
	 * Loads a full {@link StructureBlueprint} from a {@code .blueprint.json} file with an optional ID override.
	 */
	public static StructureBlueprint loadLocalBlueprint(Path file, String overrideId) throws IOException {
		String raw = Files.readString(file, StandardCharsets.UTF_8);
		JsonObject obj = JsonParser.parseString(raw).getAsJsonObject();
		return BlueprintJsonCodec.decodeBlueprint(obj, overrideId, null, null);
	}

	static String sanitizeFilename(String name) {
		if (name == null || name.isBlank()) return "blueprint";
		String clean = name.trim().toLowerCase(Locale.ROOT)
			.replaceAll("[^a-z0-9]+", "_")
			.replaceAll("^_+|_+$", "");
		if (clean.isEmpty()) clean = "blueprint";
		return clean.length() > 48 ? clean.substring(0, 48) : clean;
	}
}
