package com.example.marketplace;

import java.util.Locale;

/**
 * Centralized configuration and validation constants for the Blueprint Marketplace (SBM).
 *
 * <p>Live Vercel Base URL defaults to {@link #DEFAULT_API_BASE_URL} and can be overridden via
 * {@code -Dsbm.apiUrl=...} for local or staging runs without touching database keys or client secrets.
 */
public final class MarketplaceConfig {

	/**
	 * Production Vercel Web App & API base URL for Blueprint Marketplace.
	 * Overridable at launch via {@code -Dsbm.apiUrl=http://localhost:3000} for local development.
	 */
	public static final String DEFAULT_API_BASE_URL = "https://sovereign-simulator.vercel.app";

	public static final String CLIENT_VERSION = "2.0.0";
	public static final int DISCLAIMER_VERSION = 1;
	public static final String MC_VERSION = "1.21";
	public static final int MC_COMPAT_TIER = 12100;

	public static final int MAX_DIM = 64;
	public static final int MAX_HEIGHT = 96;
	public static final int MIN_PUBLISH_BLOCKS = 15;
	public static final int MAX_BLOCKS = 25000;
	public static final int MAX_REQUIRED_MODS = 32;
	public static final int MAX_SECONDARY_TAGS = 4;
	public static final int MAX_PINNED_BUILDS = 3;
	public static final int MIN_BUNDLE_NAME_LEN = 2;
	public static final int MAX_BUNDLE_NAME_LEN = 60;
	public static final int MAX_TITLE_LEN = 100;
	public static final int MAX_DESC_LEN = 500;
	public static final int MAX_BIO_LEN = 240;
	public static final int MAX_REPORT_REASON_LEN = 200;
	public static final int MAX_PAYLOAD_BYTES = 512 * 1024;

	public static final int PAGE_SIZE = 15;
	public static final int CREATORS_PAGE_SIZE = 15;
	public static final int MAX_RAM_FEED_PAGES = 100;
	public static final int MAX_RAM_CREATOR_PAGES = 20;
	public static final int MAX_RAM_PROFILES = 40;
	public static final int MAX_RAM_PAYLOADS = 5;
	public static final long FEED_CACHE_TTL_MS = 60L * 60L * 1000L;
	public static final int MAX_DISK_CACHE_FILES = 200;
	public static final long MAX_DISK_CACHE_BYTES = 50L * 1024L * 1024L;
	public static final long HTTP_TIMEOUT_SECONDS = 8L;
	public static final int MAX_HTTP_RESPONSE_BYTES = 2 * 1024 * 1024;

	private MarketplaceConfig() {}

	/**
	 * Resolves the active SBM Web App base URL, honoring {@code -Dsbm.apiUrl=...} for local/staging runs.
	 */
	public static String getApiBaseUrl() {
		String override = System.getProperty("sbm.apiUrl");
		String raw = (override != null && !override.isBlank()) ? override.trim() : DEFAULT_API_BASE_URL;
		while (raw.endsWith("/")) {
			raw = raw.substring(0, raw.length() - 1);
		}
		return raw;
	}

	/**
	 * Returns true if the active URL is still set to the unconfigured placeholder domain.
	 * When true, network features gracefully operate in Offline/Local mode without DNS errors.
	 */
	public static boolean isPlaceholderUrl() {
		String url = getApiBaseUrl().toLowerCase(Locale.ROOT);
		return url.isBlank() || url.contains("your_vercel_app");
	}

	/**
	 * Returns the public feedback & category request web form URL hosted by the Vercel web app.
	 */
	public static String getFeedbackUrl() {
		return getApiBaseUrl() + "/feedback";
	}

	/**
	 * Returns the public Terms of Service URL hosted by the Vercel web app.
	 */
	public static String getTermsUrl() {
		return getApiBaseUrl() + "/terms-of-service";
	}

	/**
	 * Returns the public Privacy Policy URL hosted by the Vercel web app.
	 */
	public static String getPrivacyPolicyUrl() {
		return getApiBaseUrl() + "/privacy-policy";
	}

	/**
	 * Returns the interactive Quick Start guide URL hosted by the Vercel web app.
	 */
	public static String getQuickGuideUrl() {
		return getApiBaseUrl() + "/guide/quick-start";
	}

	/**
	 * Maps a Minecraft version string (e.g. {@code "1.21"}, {@code "1.21.1"}, {@code "1.21.4"})
	 * into a normalized block-registry compatibility tier so block-compatible minor releases share builds safely.
	 */
	public static int resolveCompatTier(String mcVersion) {
		if (mcVersion == null || mcVersion.isBlank()) {
			return MC_COMPAT_TIER;
		}
		String clean = mcVersion.trim().toLowerCase(Locale.ROOT);
		// Strip pre-release/snapshot suffixes like "-pre1"
		int dash = clean.indexOf('-');
		if (dash > 0) {
			clean = clean.substring(0, dash);
		}
		String[] parts = clean.split("\\.");
		int major = parseSafeInt(parts, 0, 1);
		int minor = parseSafeInt(parts, 1, 21);
		int patch = parseSafeInt(parts, 2, 0);

		// 1.21 and 1.21.1 share the exact same block registry -> normalized tier 12100
		if (major == 1 && minor == 21 && (patch == 0 || patch == 1)) {
			return 12100;
		}
		return (major * 10000) + (minor * 100) + Math.min(99, Math.max(0, patch));
	}

	private static int parseSafeInt(String[] parts, int idx, int fallback) {
		if (parts == null || idx >= parts.length) {
			return fallback;
		}
		try {
			return Integer.parseInt(parts[idx].replaceAll("[^0-9]", ""));
		} catch (Exception ignored) {
			return fallback;
		}
	}

	/**
	 * Normalizes user-entered folder/bundle names by trimming edges and collapsing internal whitespace.
	 */
	public static String normalizeBundleName(String raw) {
		if (raw == null) {
			return "";
		}
		return raw.trim().replaceAll("\\s+", " ");
	}

	/**
	 * Returns null when a normalized folder name satisfies length constraints, or an actionable error message.
	 */
	public static String validateBundleName(String raw) {
		String clean = normalizeBundleName(raw);
		if (clean.length() < MIN_BUNDLE_NAME_LEN) {
			return "Folder name must be at least " + MIN_BUNDLE_NAME_LEN + " characters.";
		}
		if (clean.length() > MAX_BUNDLE_NAME_LEN) {
			return "Folder name cannot exceed " + MAX_BUNDLE_NAME_LEN + " characters.";
		}
		return null;
	}

	/**
	 * Builds the exact typed confirmation phrase required before deleting a folder together with its blueprints.
	 */
	public static String buildBundleDeleteConfirmPhrase(int blueprintCount) {
		int safe = Math.max(0, blueprintCount);
		return "I am deleting this folder and " + safe + (safe == 1 ? " blueprint" : " blueprints");
	}

	/**
	 * Returns true if the typed confirmation matches the expected destructive folder-delete phrase for {@code blueprintCount}.
	 */
	public static boolean matchesBundleDeleteConfirm(String typed, int blueprintCount) {
		if (typed == null || blueprintCount < 0) {
			return false;
		}
		String normalized = typed.trim().replaceAll("\\s+", " ");
		return normalized.equals(buildBundleDeleteConfirmPhrase(blueprintCount));
	}
}
