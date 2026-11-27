package com.example.marketplace;

import java.util.Locale;

/**
 * Curated SBM blueprint category/tag definition sourced from Neon or offline fallback JSON.
 */
public record MarketplaceCategory(
	String slug,
	String displayName,
	String groupName,
	int sortOrder,
	boolean active
) {

	public MarketplaceCategory {
		slug = slug != null ? slug.trim().toLowerCase(Locale.ROOT) : "";
		displayName = (displayName != null && !displayName.isBlank()) ? displayName.trim() : formatFallbackDisplayName(slug);
		groupName = (groupName != null && !groupName.isBlank()) ? groupName.trim() : "General";
	}

	/**
	 * Converts an unseen category slug (e.g. {@code "nordic_viking"}) into a clean display label
	 * so older or offline clients never break when admins add new categories in Neon.
	 */
	public static String formatFallbackDisplayName(String slug) {
		if (slug == null || slug.isBlank()) {
			return "Uncategorized";
		}
		String[] words = slug.trim().toLowerCase(Locale.ROOT).split("[_\\-]+");
		StringBuilder sb = new StringBuilder();
		for (String word : words) {
			if (word.isEmpty()) continue;
			if (!sb.isEmpty()) sb.append(' ');
			sb.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
		}
		return sb.isEmpty() ? slug : sb.toString();
	}
}
