package com.example.marketplace;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Immutable data contracts for Sovereign Blueprint Marketplace (SBM) feeds, profiles, and payloads.
 * Strictly downloads-only (no likes) and text-only creator identities (no head avatars).
 */
public final class MarketplaceModels {

	private MarketplaceModels() {}

	public enum FeedTab {
		TRENDING("trending", "🔥 Trending"),
		NEWEST("newest", "✨ Newest"),
		TOP_DOWNLOADED("top", "🏆 Most DL"),
		FOLLOWING("following", "👥 Following"),
		FEATURED("featured", "✦ Featured"),
		TOP_CREATORS("creators", "🏆 Creators"),
		LOCAL("local", "📂 Local");

		private final String apiParam;
		private final String label;

		FeedTab(String apiParam, String label) {
			this.apiParam = apiParam;
			this.label = label;
		}

		public String getApiParam() {
			return this.apiParam;
		}

		public String getLabel() {
			return this.label;
		}

		public boolean isBlueprintFeed() {
			return this != TOP_CREATORS && this != LOCAL;
		}
	}

	public record PaletteEntry(String blockId, int count) {}

	public record BlueprintSummary(
		String id,
		String title,
		String description,
		String categorySlug,
		List<String> tagSlugs,
		int width,
		int height,
		int length,
		int totalBlocks,
		List<PaletteEntry> paletteSummary,
		int downloads,
		String mcVersion,
		boolean featured,
		String authorUuid,
		String authorName,
		boolean authorOfficial,
		boolean authorFounder,
		String createdAt,
		Path localFilePath
	) {
		public boolean isLocalFile() {
			return this.localFilePath != null;
		}
	}

	public record PagedBlueprints(
		List<BlueprintSummary> items,
		int page,
		int limit,
		int totalCount,
		boolean hasMore
	) {
		public static PagedBlueprints empty(int page, int limit) {
			return new PagedBlueprints(List.of(), page, limit, 0, false);
		}
	}

	public record CreatorSummary(
		String uuid,
		String username,
		int followerCount,
		boolean official,
		boolean founder,
		int blueprintCount,
		int totalDownloads
	) {}

	public record PagedCreators(
		List<CreatorSummary> items,
		int page,
		int limit,
		int totalCount,
		boolean hasMore
	) {
		public static PagedCreators empty(int page, int limit) {
			return new PagedCreators(List.of(), page, limit, 0, false);
		}
	}

	public record CreatorProfile(
		String uuid,
		String username,
		String bio,
		boolean bioHiddenPendingReview,
		Map<MarketplaceSocialPlatform, String> socialHandles,
		List<String> pinnedBlueprintIds,
		int followerCount,
		int totalDownloads,
		int blueprintCount,
		boolean official,
		boolean founder,
		boolean viewerFollowing,
		List<BlueprintSummary> builds
	) {}

	/**
	 * Formats large download/follower counts cleanly for compact card badges ({@code 42}, {@code 1.2k}, {@code 14.8k}).
	 */
	public static String formatCompactCount(int count) {
		if (count < 0) return "0";
		if (count < 1000) return String.valueOf(count);
		if (count < 1_000_000) {
			double k = count / 1000.0;
			return k >= 100.0 ? String.format(Locale.ROOT, "%.0fk", k) : String.format(Locale.ROOT, "%.1fk", k).replace(".0k", "k");
		}
		double m = count / 1_000_000.0;
		return String.format(Locale.ROOT, "%.1fm", m).replace(".0m", "m");
	}
}
