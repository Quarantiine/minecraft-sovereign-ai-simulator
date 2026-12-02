package com.example.client.renderer;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Client-side persistent preference controlling whether active {@code BLUEPRINT} construction
 * sessions (currently being built by minions) render their in-world 3D hologram/ghost grid.
 *
 * <p>Crosshair placement previews, staged blueprint previews, {@code AREA} fill grids,
 * and {@code MINE} quarry grids remain unaffected.</p>
 */
public final class ClientBlueprintGridConfig {

	private static final String CONFIG_DIR = "config";
	private static final String CONFIG_FILE = "sovereign-sim-client.json";
	private static final String KEY_SHOW_ACTIVE_BUILD_GRID = "showActiveBuildGrid";
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private static volatile boolean showActiveBuildGrid = true;
	private static volatile boolean loaded = false;

	private ClientBlueprintGridConfig() {
	}

	/**
	 * Returns {@code true} if active minion-built blueprint holograms should be rendered.
	 */
	public static boolean isShowActiveBuildGrid() {
		return showActiveBuildGrid;
	}

	/**
	 * Loads persisted client preferences once from {@code <runDir>/config/sovereign-sim-client.json}.
	 */
	public static synchronized void ensureLoaded(Path runDir) {
		if (loaded || runDir == null) {
			return;
		}
		Path configPath = resolveConfigPath(runDir);
		if (Files.isRegularFile(configPath)) {
			try {
				String raw = Files.readString(configPath, StandardCharsets.UTF_8);
				JsonObject json = JsonParser.parseString(raw).getAsJsonObject();
				if (json.has(KEY_SHOW_ACTIVE_BUILD_GRID) && json.get(KEY_SHOW_ACTIVE_BUILD_GRID).isJsonPrimitive()) {
					showActiveBuildGrid = json.get(KEY_SHOW_ACTIVE_BUILD_GRID).getAsBoolean();
				}
			} catch (Exception ignored) {
				// Keep default value if file is malformed or unreadable
			}
		}
		loaded = true;
	}

	/**
	 * Updates and persists whether active minion-built blueprint holograms should be rendered.
	 */
	public static synchronized boolean setShowActiveBuildGrid(boolean show, Path runDir) {
		showActiveBuildGrid = show;
		loaded = true;
		save(runDir);
		return showActiveBuildGrid;
	}

	/**
	 * Flips the active blueprint build grid visibility flag, persists it, and returns the new state.
	 */
	public static synchronized boolean toggleShowActiveBuildGrid(Path runDir) {
		ensureLoaded(runDir);
		return setShowActiveBuildGrid(!showActiveBuildGrid, runDir);
	}

	/**
	 * Resets in-memory state for isolated unit tests.
	 */
	public static synchronized void resetForTesting() {
		showActiveBuildGrid = true;
		loaded = false;
	}

	private static Path resolveConfigPath(Path runDir) {
		return runDir.resolve(CONFIG_DIR).resolve(CONFIG_FILE);
	}

	private static void save(Path runDir) {
		if (runDir == null) {
			return;
		}
		try {
			Path configPath = resolveConfigPath(runDir);
			Files.createDirectories(configPath.getParent());
			JsonObject json = new JsonObject();
			if (Files.isRegularFile(configPath)) {
				try {
					String existing = Files.readString(configPath, StandardCharsets.UTF_8);
					JsonObject parsed = JsonParser.parseString(existing).getAsJsonObject();
					if (parsed != null) {
						json = parsed;
					}
				} catch (Exception ignored) {
				}
			}
			json.addProperty(KEY_SHOW_ACTIVE_BUILD_GRID, showActiveBuildGrid);
			Files.writeString(configPath, GSON.toJson(json), StandardCharsets.UTF_8);
		} catch (Exception ignored) {
		}
	}
}
