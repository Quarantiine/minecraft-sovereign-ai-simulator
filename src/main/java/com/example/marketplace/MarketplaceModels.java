package com.example.marketplace;

import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Immutable data contracts for Blueprint Marketplace (SBM) feeds, profiles, and payloads.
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

	public enum ModdedFilter {
		ALL("all", "All"),
		VANILLA("vanilla", "Vanilla"),
		MODDED("modded", "Modded");

		private final String apiParam;
		private final String label;

		ModdedFilter(String apiParam, String label) {
			this.apiParam = apiParam;
			this.label = label;
		}

		public String getApiParam() {
			return this.apiParam;
		}

		public String getLabel() {
			return this.label;
		}

		public ModdedFilter next() {
			ModdedFilter[] vals = values();
			return vals[(this.ordinal() + 1) % vals.length];
		}

		public boolean matches(boolean isModded) {
			return switch (this) {
				case ALL -> true;
				case VANILLA -> !isModded;
				case MODDED -> isModded;
			};
		}
	}

	public record PaletteEntry(String blockId, int count) {}

	public record RequiredMod(
		String modId,
		String displayName,
		String downloadUrl
	) {
		public RequiredMod {
			String cleanId = MarketplaceModCompat.sanitizeModId(modId);
			modId = cleanId.isEmpty() && modId != null ? modId.trim().toLowerCase(Locale.ROOT) : cleanId;
			displayName = MarketplaceModCompat.sanitizeDisplayName(displayName, modId);
			downloadUrl = MarketplaceModCompat.isAllowedModDownloadUrl(downloadUrl) ? downloadUrl.trim() : "";
		}
	}

	public record CreatorBundle(
		String id,
		String name,
		int buildCount,
		String createdAt
	) {
		public CreatorBundle {
			id = id != null ? id.trim() : "";
			name = name != null ? name.trim() : "";
			buildCount = Math.max(0, buildCount);
			createdAt = createdAt != null ? createdAt : "";
		}

		public CreatorBundle withBuildCount(int nextBuildCount) {
			return new CreatorBundle(this.id, this.name, nextBuildCount, this.createdAt);
		}

		public CreatorBundle withName(String nextName) {
			return new CreatorBundle(this.id, nextName, this.buildCount, this.createdAt);
		}
	}

	public enum BundleDeleteMode {
		UNGROUP("ungroup"),
		DELETE_BLUEPRINTS("delete_blueprints");

		private final String apiValue;

		BundleDeleteMode(String apiValue) {
			this.apiValue = apiValue;
		}

		public String getApiValue() {
			return this.apiValue;
		}
	}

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
		Path localFilePath,
		boolean modded,
		List<RequiredMod> requiredMods,
		int moddedBlockCount,
		String bundleId,
		String bundleName,
		String contentHash,
		boolean archived
	) {
		public BlueprintSummary {
			tagSlugs = tagSlugs != null ? List.copyOf(tagSlugs) : List.of();
			paletteSummary = paletteSummary != null ? List.copyOf(paletteSummary) : List.of();
			requiredMods = requiredMods != null ? List.copyOf(requiredMods) : List.of();
			modded = modded || !requiredMods.isEmpty() || moddedBlockCount > 0;
			moddedBlockCount = Math.max(0, moddedBlockCount);
			bundleId = bundleId != null ? bundleId.trim() : "";
			bundleName = bundleName != null ? bundleName.trim() : "";
			contentHash = contentHash != null ? contentHash.trim().toLowerCase(Locale.ROOT) : "";
		}

		public BlueprintSummary(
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
			Path localFilePath,
			boolean modded,
			List<RequiredMod> requiredMods,
			int moddedBlockCount,
			String bundleId,
			String bundleName,
			String contentHash
		) {
			this(
				id, title, description, categorySlug, tagSlugs,
				width, height, length, totalBlocks, paletteSummary,
				downloads, mcVersion, featured, authorUuid, authorName,
				authorOfficial, authorFounder, createdAt, localFilePath,
				modded, requiredMods, moddedBlockCount, bundleId, bundleName, contentHash, false
			);
		}

		public BlueprintSummary(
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
			Path localFilePath,
			boolean modded,
			List<RequiredMod> requiredMods,
			int moddedBlockCount,
			String bundleId,
			String bundleName
		) {
			this(
				id, title, description, categorySlug, tagSlugs,
				width, height, length, totalBlocks, paletteSummary,
				downloads, mcVersion, featured, authorUuid, authorName,
				authorOfficial, authorFounder, createdAt, localFilePath,
				modded, requiredMods, moddedBlockCount, bundleId, bundleName, "", false
			);
		}

		public BlueprintSummary(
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
			Path localFilePath,
			boolean modded,
			List<RequiredMod> requiredMods,
			int moddedBlockCount
		) {
			this(
				id, title, description, categorySlug, tagSlugs,
				width, height, length, totalBlocks, paletteSummary,
				downloads, mcVersion, featured, authorUuid, authorName,
				authorOfficial, authorFounder, createdAt, localFilePath,
				modded, requiredMods, moddedBlockCount, "", ""
			);
		}

		public BlueprintSummary(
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
			this(
				id, title, description, categorySlug, tagSlugs,
				width, height, length, totalBlocks, paletteSummary,
				downloads, mcVersion, featured, authorUuid, authorName,
				authorOfficial, authorFounder, createdAt, localFilePath,
				false, List.of(), 0, "", ""
			);
		}

		public boolean isLocalFile() {
			return this.localFilePath != null;
		}

		public boolean hasBundle() {
			return !this.bundleId.isBlank() || !this.bundleName.isBlank();
		}

		public BlueprintSummary withBundle(String nextBundleId, String nextBundleName) {
			return new BlueprintSummary(
				this.id, this.title, this.description, this.categorySlug, this.tagSlugs,
				this.width, this.height, this.length, this.totalBlocks, this.paletteSummary,
				this.downloads, this.mcVersion, this.featured, this.authorUuid, this.authorName,
				this.authorOfficial, this.authorFounder, this.createdAt, this.localFilePath,
				this.modded, this.requiredMods, this.moddedBlockCount, nextBundleId, nextBundleName, this.contentHash
			);
		}

		public BlueprintSummary withDownloads(int nextDownloads) {
			return new BlueprintSummary(
				this.id, this.title, this.description, this.categorySlug, this.tagSlugs,
				this.width, this.height, this.length, this.totalBlocks, this.paletteSummary,
				nextDownloads, this.mcVersion, this.featured, this.authorUuid, this.authorName,
				this.authorOfficial, this.authorFounder, this.createdAt, this.localFilePath,
				this.modded, this.requiredMods, this.moddedBlockCount, this.bundleId, this.bundleName, this.contentHash
			);
		}

		public BlueprintSummary withContentHash(String nextContentHash) {
			return new BlueprintSummary(
				this.id, this.title, this.description, this.categorySlug, this.tagSlugs,
				this.width, this.height, this.length, this.totalBlocks, this.paletteSummary,
				this.downloads, this.mcVersion, this.featured, this.authorUuid, this.authorName,
				this.authorOfficial, this.authorFounder, this.createdAt, this.localFilePath,
				this.modded, this.requiredMods, this.moddedBlockCount, this.bundleId, this.bundleName, nextContentHash
			);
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
		List<BlueprintSummary> builds,
		List<CreatorBundle> bundles
	) {
		public CreatorProfile {
			pinnedBlueprintIds = pinnedBlueprintIds != null ? List.copyOf(pinnedBlueprintIds) : List.of();
			builds = builds != null ? List.copyOf(builds) : List.of();
			bundles = bundles != null ? List.copyOf(bundles) : List.of();
		}

		public CreatorProfile(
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
		) {
			this(
				uuid, username, bio, bioHiddenPendingReview, socialHandles, pinnedBlueprintIds,
				followerCount, totalDownloads, blueprintCount, official, founder, viewerFollowing,
				builds, List.of()
			);
		}
	}

	public enum NotificationFilter {
		ALL("all", "All"),
		ANNOUNCEMENTS("announcements", "Announcements"),
		PERSONAL("personal", "Personal");

		private final String apiParam;
		private final String label;

		NotificationFilter(String apiParam, String label) {
			this.apiParam = apiParam;
			this.label = label;
		}

		public String getApiParam() {
			return this.apiParam;
		}

		public String getLabel() {
			return this.label;
		}
	}

	public record NotificationItem(
		long id,
		String kind,
		String senderLabel,
		String senderBadge,
		String title,
		String body,
		String linkUrl,
		String linkLabel,
		boolean global,
		boolean pinned,
		boolean read,
		String createdAt,
		String expiresAt
	) {
		public boolean canDelete() {
			if (this.global || this.pinned || isModerationKind(this.kind) || isAccountDeletionLink()) {
				return false;
			}
			if (this.linkUrl != null) {
				String upper = this.linkUrl.toUpperCase(Locale.ROOT);
				if (upper.contains("/FEEDBACK") && upper.contains("TYPE=APPEAL")) {
					return false;
				}
			}
			return true;
		}

		public static boolean isModerationKind(String kind) {
			if (kind == null || kind.isBlank()) return false;
			String upper = kind.trim().toUpperCase(Locale.ROOT);
			return upper.contains("MODERATION")
				|| upper.contains("STRIKE")
				|| upper.contains("WARN")
				|| upper.contains("BAN")
				|| upper.contains("MUTE")
				|| upper.contains("LOCK")
				|| upper.contains("DELETE")
				|| upper.contains("SUSPEND");
		}

		public NotificationItem withRead(boolean nextRead) {
			return new NotificationItem(
				this.id, this.kind, this.senderLabel, this.senderBadge,
				this.title, this.body, this.linkUrl, this.linkLabel,
				this.global, this.pinned, nextRead, this.createdAt, this.expiresAt
			);
		}

		public boolean hasLink() {
			return this.linkUrl != null && !this.linkUrl.isBlank();
		}

		public boolean isExternalLink() {
			return hasLink() && this.linkUrl.toLowerCase(Locale.ROOT).startsWith("https://");
		}

		public boolean isBlueprintDeepLink() {
			return hasLink() && this.linkUrl.startsWith("sbm://blueprint/")
				&& this.linkUrl.length() > "sbm://blueprint/".length();
		}

		public boolean isCreatorDeepLink() {
			return hasLink() && this.linkUrl.startsWith("sbm://creator/")
				&& this.linkUrl.length() > "sbm://creator/".length();
		}

		public boolean isAccountDeletionLink() {
			return hasLink() && this.linkUrl.toLowerCase(Locale.ROOT).startsWith("sbm://account/");
		}

		public String extractDeepLinkTarget() {
			if (isBlueprintDeepLink()) {
				return this.linkUrl.substring("sbm://blueprint/".length()).trim();
			}
			if (isCreatorDeepLink()) {
				return this.linkUrl.substring("sbm://creator/".length()).trim();
			}
			return "";
		}

		public String extractHostDomain() {
			if (!isExternalLink()) return "";
			try {
				URI uri = URI.create(this.linkUrl);
				return uri.getHost() != null ? uri.getHost() : "";
			} catch (Exception ignored) {
				return "";
			}
		}

		public String formatRelativeAge() {
			if (this.createdAt == null || this.createdAt.isBlank()) return "";
			try {
				Instant then = Instant.parse(this.createdAt);
				long secs = Math.max(0L, Duration.between(then, Instant.now()).getSeconds());
				if (secs < 60L) return "now";
				if (secs < 3600L) return (secs / 60L) + "m";
				if (secs < 86400L) return (secs / 3600L) + "h";
				long days = secs / 86400L;
				if (days < 30L) return days + "d";
				return (days / 30L) + "mo";
			} catch (Exception ignored) {
				return "";
			}
		}
	}

	public record NotificationFeed(
		List<NotificationItem> items,
		int unreadCount,
		boolean authenticated
	) {
		public static NotificationFeed empty(boolean authenticated) {
			return new NotificationFeed(List.of(), 0, authenticated);
		}
	}

	public record CreatorDeletionStatus(
		String state,
		String requestedAt,
		String confirmExpiresAt,
		String scheduledFor,
		String finalExpiresAt
	) {
		public boolean active() {
			return this.state != null && !this.state.isBlank();
		}

		public boolean isPendingConfirm() {
			return "PENDING_CONFIRM".equalsIgnoreCase(this.state);
		}

		public boolean isCountdownActive() {
			return "COUNTDOWN_ACTIVE".equalsIgnoreCase(this.state);
		}

		public boolean isFinalWindow() {
			return "FINAL_WINDOW".equalsIgnoreCase(this.state);
		}

		public String targetTimestamp() {
			if (isPendingConfirm()) return this.confirmExpiresAt != null ? this.confirmExpiresAt : "";
			if (isCountdownActive()) return this.scheduledFor != null ? this.scheduledFor : "";
			if (isFinalWindow()) return this.finalExpiresAt != null ? this.finalExpiresAt : "";
			return "";
		}
	}

	public record FinalDeletionLinkResult(
		String url,
		String tokenExpiresAt,
		String finalExpiresAt
	) {}

	public record CreatorStanding(
		int strikeTier,
		int effectiveTier,
		boolean banned,
		String banReason,
		String bannedAt,
		boolean accountDeleted,
		String deletionCooldownUntil,
		CreatorDeletionStatus deletion,
		String publishRestrictedUntil,
		String reportRestrictedUntil,
		String profileRestrictedUntil,
		String appealUrl
	) {
		public CreatorStanding(
			int strikeTier,
			int effectiveTier,
			boolean banned,
			String publishRestrictedUntil,
			String reportRestrictedUntil,
			String profileRestrictedUntil,
			String appealUrl
		) {
			this(
				strikeTier, effectiveTier, banned,
				"", "", false, "", null,
				publishRestrictedUntil, reportRestrictedUntil, profileRestrictedUntil, appealUrl
			);
		}

		public boolean hasAnyRestriction() {
			return this.banned
				|| (this.publishRestrictedUntil != null && !this.publishRestrictedUntil.isBlank())
				|| (this.reportRestrictedUntil != null && !this.reportRestrictedUntil.isBlank())
				|| (this.profileRestrictedUntil != null && !this.profileRestrictedUntil.isBlank());
		}
	}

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
