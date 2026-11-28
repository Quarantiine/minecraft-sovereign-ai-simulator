package com.example.marketplace;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Strictly allowlisted social platforms supporting handle-only storage and canonical URL generation.
 * Freeform URLs, shorteners, slashes, and Discord invite links are rejected to protect players from phishing.
 */
public enum MarketplaceSocialPlatform {
	YOUTUBE("youtube", "YouTube", "▶", "^[A-Za-z0-9_.-]{3,30}$", "https://www.youtube.com/@%s"),
	TWITCH("twitch", "Twitch", "🟣", "^[A-Za-z0-9_]{3,25}$", "https://www.twitch.tv/%s"),
	BUYMEACOFFEE("buymeacoffee", "BuyMeACoffee", "☕", "^[A-Za-z0-9_.-]{3,30}$", "https://buymeacoffee.com/%s"),
	CURSEFORGE("curseforge", "CurseForge", "🔥", "^[A-Za-z0-9_-]{3,32}$", "https://www.curseforge.com/members/%s"),
	X("x", "X", "✖", "^[A-Za-z0-9_]{1,15}$", "https://x.com/%s"),
	TIKTOK("tiktok", "TikTok", "🎵", "^[A-Za-z0-9_.]{2,24}$", "https://www.tiktok.com/@%s"),
	INSTAGRAM("instagram", "Instagram", "📷", "^[A-Za-z0-9_.]{1,30}$", "https://www.instagram.com/%s");

	private final String key;
	private final String displayName;
	private final String badge;
	private final Pattern handlePattern;
	private final String urlTemplate;

	MarketplaceSocialPlatform(String key, String displayName, String badge, String regex, String urlTemplate) {
		this.key = key;
		this.displayName = displayName;
		this.badge = badge;
		this.handlePattern = Pattern.compile(regex);
		this.urlTemplate = urlTemplate;
	}

	public String getKey() {
		return this.key;
	}

	public String getDisplayName() {
		return this.displayName;
	}

	public String getBadge() {
		return this.badge;
	}

	/**
	 * Strips optional leading {@code @} (common when users type handles) unless unsafe characters exist,
	 * or rejects any full URLs/paths/whitespace outright.
	 */
	public static String normalizeHandleInput(String raw) {
		if (raw == null) return "";
		String trimmed = raw.trim();
		if (trimmed.startsWith("@") && trimmed.length() > 1 && !trimmed.contains("/") && !trimmed.contains(":")) {
			trimmed = trimmed.substring(1);
		}
		return trimmed;
	}

	/**
	 * Validates that a handle strictly matches this platform's character rules and contains no URLs or slashes.
	 */
	public boolean isValidHandle(String rawHandle) {
		if (rawHandle == null || rawHandle.isBlank()) {
			return false;
		}
		String clean = normalizeHandleInput(rawHandle);
		String lower = clean.toLowerCase(Locale.ROOT);
		if (lower.contains("http") || lower.contains("bit.ly") || lower.contains("tinyurl")
			|| lower.contains("youtu.be") || lower.contains("discord.gg")
			|| clean.contains("/") || clean.contains("\\") || clean.contains("?") || clean.contains("#")) {
			return false;
		}
		return this.handlePattern.matcher(clean).matches();
	}

	/**
	 * Builds the server-equivalent canonical URL for display in {@code ConfirmLinkScreen},
	 * or returns {@code null} if the handle is invalid.
	 */
	public String buildCanonicalUrl(String rawHandle) {
		if (!isValidHandle(rawHandle)) {
			return null;
		}
		return String.format(this.urlTemplate, normalizeHandleInput(rawHandle));
	}

	public static MarketplaceSocialPlatform fromKey(String key) {
		if (key == null || key.isBlank()) {
			return null;
		}
		String clean = key.trim().toLowerCase(Locale.ROOT);
		for (MarketplaceSocialPlatform p : values()) {
			if (p.key.equals(clean)) {
				return p;
			}
		}
		return null;
	}
}
