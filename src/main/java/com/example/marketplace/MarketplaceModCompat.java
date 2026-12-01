package com.example.marketplace;

import com.example.ExampleMod;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

/**
 * Pure compatibility & safe download-URL helpers for modded blueprints in SBM.
 *
 * <p>All {@link FabricLoader} lookups are guarded for headless JUnit execution, and all external URLs
 * are strictly constrained to allowlisted {@code https://modrinth.com/} and
 * {@code https://www.curseforge.com/} origins (no arbitrary URLs, no auto-downloading JARs).
 */
public final class MarketplaceModCompat {

	private static final Pattern VALID_MOD_ID = Pattern.compile("^[a-z0-9_.-]{1,64}$");
	private static final int MAX_MOD_DISPLAY_LEN = 48;

	private MarketplaceModCompat() {}

	/**
	 * Returns true if {@code namespace} is vanilla Minecraft, blank, or Sovereign Simulator itself
	 * (which every SBM player already has installed).
	 */
	public static boolean isOwnOrVanillaNamespace(String namespace) {
		if (namespace == null || namespace.isBlank()) {
			return true;
		}
		String clean = namespace.trim().toLowerCase(Locale.ROOT);
		return "minecraft".equals(clean) || ExampleMod.MOD_ID.equals(clean);
	}

	/**
	 * Normalizes and validates a mod/namespace ID against {@code ^[a-z0-9_.-]{1,64}$}.
	 * Returns {@code ""} if invalid.
	 */
	public static String sanitizeModId(String raw) {
		if (raw == null) {
			return "";
		}
		String clean = raw.trim().toLowerCase(Locale.ROOT);
		return VALID_MOD_ID.matcher(clean).matches() ? clean : "";
	}

	/**
	 * Strips Minecraft formatting codes and control characters from external mod display names.
	 */
	public static String sanitizeDisplayName(String raw, String fallbackModId) {
		if (raw != null) {
			String clean = raw.replaceAll("§.", "")
				.replaceAll("[\\p{Cntrl}]", "")
				.replaceAll("\\s+", " ")
				.trim();
			if (!clean.isEmpty()) {
				return clean.length() > MAX_MOD_DISPLAY_LEN
					? clean.substring(0, MAX_MOD_DISPLAY_LEN - 1) + "…"
					: clean;
			}
		}
		return formatFallbackModName(fallbackModId);
	}

	/**
	 * Formats a mod/namespace slug (e.g. {@code biomes_o_plenty}) into a readable title.
	 */
	public static String formatFallbackModName(String modId) {
		if (modId == null || modId.isBlank()) {
			return "Unknown Mod";
		}
		String clean = modId.trim().replace('_', ' ').replace('-', ' ').replace('.', ' ').replaceAll("\\s+", " ").trim();
		if (clean.isEmpty()) {
			return "Unknown Mod";
		}
		String[] parts = clean.split(" ");
		StringBuilder sb = new StringBuilder();
		for (String part : parts) {
			if (part.isEmpty()) continue;
			if (sb.length() > 0) sb.append(' ');
			sb.append(Character.toUpperCase(part.charAt(0)));
			if (part.length() > 1) {
				sb.append(part.substring(1).toLowerCase(Locale.ROOT));
			}
		}
		String out = sb.toString();
		return out.length() > MAX_MOD_DISPLAY_LEN ? out.substring(0, MAX_MOD_DISPLAY_LEN - 1) + "…" : out;
	}

	/**
	 * Resolves a human-readable mod display name from {@link FabricLoader} if installed locally,
	 * falling back cleanly to {@link #formatFallbackModName(String)}.
	 */
	public static String resolveInstalledModDisplayName(String modId) {
		String cleanId = sanitizeModId(modId);
		if (cleanId.isEmpty()) {
			return formatFallbackModName(modId);
		}
		try {
			FabricLoader loader = FabricLoader.getInstance();
			if (loader != null) {
				Optional<ModContainer> container = loader.getModContainer(cleanId);
				if (container.isPresent() && container.get().getMetadata() != null) {
					return sanitizeDisplayName(container.get().getMetadata().getName(), cleanId);
				}
			}
		} catch (Throwable ignored) {
		}
		return formatFallbackModName(cleanId);
	}

	/**
	 * Returns true if the required mod/namespace is loaded in the running Fabric instance.
	 */
	public static boolean isModLoaded(String modId) {
		if (isOwnOrVanillaNamespace(modId)) {
			return true;
		}
		String cleanId = sanitizeModId(modId);
		if (cleanId.isEmpty()) {
			return false;
		}
		try {
			FabricLoader loader = FabricLoader.getInstance();
			return loader != null && loader.isModLoaded(cleanId);
		} catch (Throwable ignored) {
			return false;
		}
	}

	/**
	 * Returns true for virtual script/datapack namespaces that have no standalone mod download page.
	 */
	public static boolean isKnownNonDownloadableNamespace(String modId) {
		String clean = sanitizeModId(modId);
		return "kubejs".equals(clean)
			|| "crafttweaker".equals(clean)
			|| "contenttweaker".equals(clean)
			|| "datapack".equals(clean);
	}

	/**
	 * Validates that an external mod download URL is strictly HTTPS on {@code modrinth.com} or {@code www.curseforge.com}.
	 */
	public static boolean isAllowedModDownloadUrl(String url) {
		if (url == null || url.isBlank()) {
			return false;
		}
		String trimmed = url.trim();
		for (int i = 0; i < trimmed.length(); i++) {
			char ch = trimmed.charAt(i);
			if (ch <= 0x20 || ch == 0x7F) {
				return false;
			}
		}
		try {
			URI uri = URI.create(trimmed);
			if (!"https".equalsIgnoreCase(uri.getScheme())) {
				return false;
			}
			if (uri.getUserInfo() != null || uri.getPort() != -1) {
				return false;
			}
			String host = uri.getHost();
			if (host == null) {
				return false;
			}
			String lowerHost = host.toLowerCase(Locale.ROOT);
			return "modrinth.com".equals(lowerHost) || "www.curseforge.com".equals(lowerHost);
		} catch (Exception ignored) {
			return false;
		}
	}

	/**
	 * Returns the verified direct Modrinth project URL if present, or a safe Fabric 1.21 Modrinth search URL.
	 */
	public static String buildModrinthUrl(MarketplaceModels.RequiredMod mod) {
		if (mod != null && isAllowedModDownloadUrl(mod.downloadUrl())
			&& mod.downloadUrl().trim().toLowerCase(Locale.ROOT).startsWith("https://modrinth.com/")) {
			return mod.downloadUrl().trim();
		}
		String query = resolveSearchQuery(mod);
		return "https://modrinth.com/mods?q=" + enc(query)
			+ "&g=categories:fabric&v=" + enc(MarketplaceConfig.MC_VERSION);
	}

	/**
	 * Returns the verified direct CurseForge project URL if present, or a safe Fabric 1.21 CurseForge search URL.
	 */
	public static String buildCurseForgeUrl(MarketplaceModels.RequiredMod mod) {
		if (mod != null && isAllowedModDownloadUrl(mod.downloadUrl())
			&& mod.downloadUrl().trim().toLowerCase(Locale.ROOT).startsWith("https://www.curseforge.com/")) {
			return mod.downloadUrl().trim();
		}
		String query = resolveSearchQuery(mod);
		return "https://www.curseforge.com/minecraft/search?page=1&class=mc-mods&search=" + enc(query)
			+ "&version=" + enc(MarketplaceConfig.MC_VERSION) + "&gameVersionTypeId=4";
	}

	/**
	 * Extracts the namespace portion from a canonical blockstate spec (e.g. {@code create:brass_casing[...]} -> {@code create}).
	 */
	public static String extractNamespaceFromStateSpec(String stateSpec) {
		String blockId = extractBlockIdFromStateSpec(stateSpec);
		int colon = blockId.indexOf(':');
		if (colon <= 0) {
			return "";
		}
		return sanitizeModId(blockId.substring(0, colon));
	}

	/**
	 * Extracts {@code namespace:path} from a canonical blockstate spec (stripping {@code [props]}).
	 */
	public static String extractBlockIdFromStateSpec(String stateSpec) {
		if (stateSpec == null || stateSpec.isBlank()) {
			return "";
		}
		String trimmed = stateSpec.trim();
		int bracketIdx = trimmed.indexOf('[');
		return (bracketIdx >= 0 ? trimmed.substring(0, bracketIdx) : trimmed).trim().toLowerCase(Locale.ROOT);
	}

	private static String resolveSearchQuery(MarketplaceModels.RequiredMod mod) {
		if (mod == null) {
			return "fabric";
		}
		if (mod.displayName() != null && !mod.displayName().isBlank()) {
			return mod.displayName().trim();
		}
		if (mod.modId() != null && !mod.modId().isBlank()) {
			return formatFallbackModName(mod.modId());
		}
		return "fabric";
	}

	private static String enc(String val) {
		return URLEncoder.encode(val != null ? val : "", StandardCharsets.UTF_8);
	}
}
