package com.example.client.marketplace;

import com.example.marketplace.BlueprintJsonCodec;
import com.example.marketplace.MarketplaceConfig;
import com.example.marketplace.MarketplaceModels;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.exceptions.AuthenticationException;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.session.Session;

/**
 * Performs Zero-Login Silent Mojang Session Verification on behalf of SBM write actions
 * ({@code publish}, {@code patch}, {@code delete}, {@code follow}, {@code edit profile}, {@code report}).
 *
 * <p>Security guarantees:
 * <ul>
 *   <li>Players never register or enter credentials for Neon.</li>
 *   <li>The Mojang {@code accessToken} is passed strictly to Mojang's official {@code MinecraftSessionService.joinServer()}
 *       and is NEVER transmitted to Vercel or Neon.</li>
 *   <li>Caches the exchanged 30-minute SBM Session JWT strictly in RAM (never persisted to disk).</li>
 * </ul>
 */
public final class MarketplaceAuthManager {

	public static final String SUSPENDED_WRITE_NOTICE =
		"§c⚠ Your SBM account is suspended. Check 🔔 Notifications or 👤 Profile to appeal.";

	public static final String OFFLINE_SESSION_REQUIRED_NOTICE =
		"Sign in with an online Minecraft/Microsoft account to use cloud SBM features.";

	public static final class OfflineAccountException extends Exception {
		public OfflineAccountException(String message) {
			super(message);
		}
	}

	private static final MarketplaceAuthManager INSTANCE = new MarketplaceAuthManager();

	private volatile String sessionJwt = null;
	private volatile long expiresAtMillis = 0L;
	private volatile UUID verifiedUuid = null;
	private volatile String verifiedUsername = "";
	private volatile boolean accountBanned = false;
	private volatile String banReason = "";
	private volatile String bannedAt = "";
	private volatile boolean accountDeleted = false;
	private volatile String deletionCooldownUntil = "";
	private volatile MarketplaceModels.CreatorDeletionStatus deletionStatus = null;

	private MarketplaceAuthManager() {}

	public static MarketplaceAuthManager getInstance() {
		return INSTANCE;
	}

	public synchronized void invalidateToken() {
		this.sessionJwt = null;
		this.expiresAtMillis = 0L;
	}

	/**
	 * Resets all in-memory session state (used by unit tests).
	 */
	public synchronized void clearSessionForTest() {
		this.sessionJwt = null;
		this.expiresAtMillis = 0L;
		this.verifiedUuid = null;
		this.verifiedUsername = "";
		this.accountBanned = false;
		this.banReason = "";
		this.bannedAt = "";
		this.accountDeleted = false;
		this.deletionCooldownUntil = "";
		this.deletionStatus = null;
	}

	/**
	 * Returns true if the player already holds a valid in-RAM SBM JWT for this game session.
	 */
	public boolean hasActiveSession() {
		String jwt = this.sessionJwt;
		return jwt != null && !jwt.isBlank() && System.currentTimeMillis() < (this.expiresAtMillis - 30_000L);
	}

	/**
	 * Returns true if the player already completed a Mojang session verification earlier in this game launch
	 * (even if the 30-minute JWT has since expired). Used to silently renew the session for the personal
	 * notification inbox without ever authenticating a player who has not opted in via an SBM action.
	 */
	public boolean hasAuthenticatedThisSession() {
		return this.verifiedUuid != null;
	}

	/**
	 * Returns true if the last {@code /api/v1/auth/verify} response reported {@code banned: true}.
	 * Banned accounts still receive a read-only JWT for notifications and appeal status, while write endpoints return 403.
	 */
	public boolean isAccountBanned() {
		return this.accountBanned;
	}

	public String getBanReason() {
		return this.banReason != null ? this.banReason : "";
	}

	public String getBannedAt() {
		return this.bannedAt != null ? this.bannedAt : "";
	}

	public boolean isAccountDeleted() {
		return this.accountDeleted;
	}

	public String getDeletionCooldownUntil() {
		return this.deletionCooldownUntil != null ? this.deletionCooldownUntil : "";
	}

	public MarketplaceModels.CreatorDeletionStatus getDeletionStatus() {
		return this.deletionStatus;
	}

	public synchronized void setDeletionStatus(MarketplaceModels.CreatorDeletionStatus status) {
		this.deletionStatus = status;
	}

	public synchronized void updateLifecycleFromStanding(MarketplaceModels.CreatorStanding standing) {
		if (standing == null) {
			return;
		}
		this.accountBanned = standing.banned();
		this.banReason = standing.banReason() != null ? standing.banReason() : "";
		this.bannedAt = standing.bannedAt() != null ? standing.bannedAt() : "";
		this.accountDeleted = standing.accountDeleted();
		this.deletionCooldownUntil = standing.deletionCooldownUntil() != null ? standing.deletionCooldownUntil() : "";
		this.deletionStatus = standing.deletion();
	}

	/**
	 * Forces the next authenticated call to re-verify {@code /api/v1/auth/verify} when the session was previously
	 * flagged as banned or in post-deletion cooldown, allowing unbanned or cooldown-elapsed players to recover in real time.
	 */
	public void refreshBanStatusOnWriteRetry() {
		if (this.accountBanned || this.accountDeleted) {
			invalidateToken();
		}
	}

	/**
	 * Checks whether the current Minecraft launcher session looks ready for online Mojang verification
	 * without making any network calls. Returns {@code null} when ready, or a concise user-facing reason
	 * when the client is running offline/unauthenticated.
	 */
	public String getOnlineSessionIssue() {
		if (this.verifiedUuid != null && hasActiveSession()) {
			return null;
		}
		try {
			MinecraftClient client = MinecraftClient.getInstance();
			if (client == null || client.getSession() == null || client.getSessionService() == null) {
				return OFFLINE_SESSION_REQUIRED_NOTICE;
			}
			return validateSessionForOnlineAuth(client.getSession());
		} catch (Throwable ignored) {
			return OFFLINE_SESSION_REQUIRED_NOTICE;
		}
	}

	/**
	 * Validates a Minecraft {@link Session} for online Mojang {@code joinServer} proof.
	 * Returns {@code null} if valid, or a clear user-facing error message otherwise.
	 */
	public static String validateSessionForOnlineAuth(Session session) {
		if (session == null) {
			return OFFLINE_SESSION_REQUIRED_NOTICE;
		}
		UUID uuid = session.getUuidOrNull();
		String username = session.getUsername();
		String accessToken = session.getAccessToken();
		if (uuid == null
			|| username == null || username.isBlank()
			|| accessToken == null || accessToken.isBlank()
			|| "0".equals(accessToken)
			|| session.getAccountType() == Session.AccountType.LEGACY) {
			return OFFLINE_SESSION_REQUIRED_NOTICE;
		}
		return null;
	}

	public UUID getCurrentSessionUuidOrNull() {
		if (this.verifiedUuid != null) {
			return this.verifiedUuid;
		}
		try {
			MinecraftClient client = MinecraftClient.getInstance();
			if (client != null && client.getSession() != null) {
				return client.getSession().getUuidOrNull();
			}
		} catch (Throwable ignored) {}
		return null;
	}

	public String getCurrentUsername() {
		if (this.verifiedUsername != null && !this.verifiedUsername.isBlank()) {
			return this.verifiedUsername;
		}
		try {
			MinecraftClient client = MinecraftClient.getInstance();
			if (client != null && client.getSession() != null && client.getSession().getUsername() != null) {
				return client.getSession().getUsername();
			}
		} catch (Throwable ignored) {}
		return "Player";
	}

	/**
	 * Compares two Minecraft/SBM profile UUID strings ignoring case and optional hyphens.
	 */
	public static boolean sameUuid(String a, String b) {
		if (a == null || b == null || a.isBlank() || b.isBlank()) {
			return false;
		}
		return a.trim().replace("-", "").equalsIgnoreCase(b.trim().replace("-", ""));
	}

	/**
	 * Returns true if {@code uuid} matches the currently active Minecraft/SBM session UUID.
	 */
	public boolean isOwnProfileUuid(String uuid) {
		UUID own = getCurrentSessionUuidOrNull();
		return own != null && sameUuid(own.toString(), uuid);
	}

	/**
	 * Returns a valid SBM Session JWT from RAM or silently obtains one via Mojang {@code joinServer} +
	 * backend {@code hasJoined} verification. Never runs on mod startup.
	 */
	public synchronized String ensureSessionToken(HttpClient http, String baseUrl) throws OfflineAccountException, IOException, InterruptedException {
		long now = System.currentTimeMillis();
		if (this.sessionJwt != null && now < (this.expiresAtMillis - 30_000L)) {
			return this.sessionJwt;
		}

		MinecraftClient client = MinecraftClient.getInstance();
		if (client == null || client.getSession() == null || client.getSessionService() == null) {
			throw new OfflineAccountException(OFFLINE_SESSION_REQUIRED_NOTICE);
		}
		Session session = client.getSession();
		String sessionIssue = validateSessionForOnlineAuth(session);
		if (sessionIssue != null) {
			throw new OfflineAccountException(sessionIssue);
		}
		UUID uuid = session.getUuidOrNull();
		String username = session.getUsername();
		String accessToken = session.getAccessToken();

		// 1. Request short-lived stateless challenge nonce from Vercel API
		String challengeUrl = MarketplaceApiClient.resolveApiUrl("/api/v1/auth/challenge?username=" + URLEncoder.encode(username, StandardCharsets.UTF_8));
		HttpRequest challengeReq = HttpRequest.newBuilder()
			.uri(URI.create(challengeUrl))
			.timeout(Duration.ofSeconds(MarketplaceConfig.HTTP_TIMEOUT_SECONDS))
			.header("X-SBM-Client-Version", MarketplaceConfig.CLIENT_VERSION)
			.header("X-MC-Version", MarketplaceConfig.MC_VERSION)
			.GET()
			.build();
		MarketplaceApiClient.BoundedHttpResponse challengeRes = MarketplaceApiClient.sendBounded(
			http, challengeReq, MarketplaceConfig.MAX_HTTP_RESPONSE_BYTES
		);
		if (challengeRes.statusCode() < 200 || challengeRes.statusCode() >= 300) {
			throw statusException("Auth challenge failed", challengeRes.statusCode(), challengeRes.body());
		}
		JsonObject challengeJson = JsonParser.parseString(challengeRes.body()).getAsJsonObject();
		String serverId = challengeJson.get("serverId").getAsString();
		String challengeToken = challengeJson.get("challengeToken").getAsString();

		// 2. Silently prove session ownership directly to official sessionserver.mojang.com
		try {
			client.getSessionService().joinServer(uuid, accessToken, serverId);
		} catch (AuthenticationException e) {
			throw new OfflineAccountException("Could not verify Mojang session (" + e.getMessage() + "). Make sure you are logged into an online Microsoft/Minecraft account.");
		}

		// 3. Exchange serverId proof for a 30-minute SBM Session JWT (including local disclaimer proof if accepted)
		JsonObject verifyBody = buildVerifyRequestJson(username, serverId, challengeToken, uuid);

		HttpRequest verifyReq = HttpRequest.newBuilder()
			.uri(URI.create(MarketplaceApiClient.resolveApiUrl("/api/v1/auth/verify")))
			.timeout(Duration.ofSeconds(MarketplaceConfig.HTTP_TIMEOUT_SECONDS))
			.header("Content-Type", "application/json")
			.header("X-SBM-Client-Version", MarketplaceConfig.CLIENT_VERSION)
			.header("X-MC-Version", MarketplaceConfig.MC_VERSION)
			.POST(HttpRequest.BodyPublishers.ofString(BlueprintJsonCodec.COMPACT_GSON.toJson(verifyBody)))
			.build();
		MarketplaceApiClient.BoundedHttpResponse verifyRes = MarketplaceApiClient.sendBounded(
			http, verifyReq, MarketplaceConfig.MAX_HTTP_RESPONSE_BYTES
		);
		if (verifyRes.statusCode() < 200 || verifyRes.statusCode() >= 300) {
			throw statusException("Mojang session verification failed", verifyRes.statusCode(), verifyRes.body());
		}

		JsonObject resJson = JsonParser.parseString(verifyRes.body()).getAsJsonObject();
		return applyVerifyResponseJson(resJson, uuid, username);
	}

	/**
	 * Builds the {@code /api/v1/auth/verify} request body and attaches any unsynced local disclaimer
	 * acknowledgment for {@code uuid} so the backend can audit it immediately during session verification.
	 */
	public static JsonObject buildVerifyRequestJson(String username, String serverId, String challengeToken, UUID uuid) {
		JsonObject verifyBody = new JsonObject();
		verifyBody.addProperty("username", username);
		verifyBody.addProperty("serverId", serverId);
		verifyBody.addProperty("challengeToken", challengeToken);
		if (uuid != null) {
			MarketplaceSessionCache.DisclaimerRecord rec = MarketplaceSessionCache.getInstance().getDisclaimerRecord(uuid);
			if (rec != null && rec.acceptedVersion() >= MarketplaceConfig.DISCLAIMER_VERSION) {
				verifyBody.addProperty("disclaimerAcceptedVersion", rec.acceptedVersion());
				if (rec.acceptedAtMs() > 0L) {
					verifyBody.addProperty("disclaimerAcceptedAtMs", rec.acceptedAtMs());
				}
			}
		}
		return verifyBody;
	}

	/**
	 * Parses a {@code 200 OK} response from {@code /api/v1/auth/verify} ({@code token}, {@code expiresInSeconds},
	 * {@code username}, {@code banned}, optional {@code disclaimerAcceptedVersion}) and updates in-memory + disclaimer sync state.
	 */
	public synchronized String applyVerifyResponseJson(JsonObject resJson, UUID uuid, String fallbackUsername) {
		this.sessionJwt = resJson.get("token").getAsString();
		long ttlSeconds = (resJson.has("expiresInSeconds") && !resJson.get("expiresInSeconds").isJsonNull())
			? resJson.get("expiresInSeconds").getAsLong()
			: 1800L;
		this.expiresAtMillis = System.currentTimeMillis() + (ttlSeconds * 1000L);
		this.verifiedUuid = uuid;
		this.verifiedUsername = (resJson.has("username") && !resJson.get("username").isJsonNull())
			? resJson.get("username").getAsString()
			: (fallbackUsername != null ? fallbackUsername : "Player");
		this.accountBanned = resJson.has("banned") && !resJson.get("banned").isJsonNull() && resJson.get("banned").getAsBoolean();
		this.banReason = (resJson.has("banReason") && !resJson.get("banReason").isJsonNull())
			? resJson.get("banReason").getAsString()
			: "";
		this.bannedAt = (resJson.has("bannedAt") && !resJson.get("bannedAt").isJsonNull())
			? resJson.get("bannedAt").getAsString()
			: "";
		this.accountDeleted = resJson.has("accountDeleted") && !resJson.get("accountDeleted").isJsonNull() && resJson.get("accountDeleted").getAsBoolean();
		this.deletionCooldownUntil = (resJson.has("deletionCooldownUntil") && !resJson.get("deletionCooldownUntil").isJsonNull())
			? resJson.get("deletionCooldownUntil").getAsString()
			: "";
		this.deletionStatus = (resJson.has("deletionStatus") && resJson.get("deletionStatus").isJsonObject())
			? MarketplaceApiClient.parseDeletionStatus(resJson.getAsJsonObject("deletionStatus"))
			: null;
		if (uuid != null) {
			int serverDisclaimerVer = 0;
			if (resJson.has("disclaimerAcceptedVersion") && !resJson.get("disclaimerAcceptedVersion").isJsonNull()) {
				serverDisclaimerVer = resJson.get("disclaimerAcceptedVersion").getAsInt();
			} else if (resJson.has("disclaimer_accepted_version") && !resJson.get("disclaimer_accepted_version").isJsonNull()) {
				serverDisclaimerVer = resJson.get("disclaimer_accepted_version").getAsInt();
			}
			long serverAcceptedAtMs = 0L;
			if (resJson.has("disclaimerAcceptedAtMs") && !resJson.get("disclaimerAcceptedAtMs").isJsonNull()) {
				serverAcceptedAtMs = resJson.get("disclaimerAcceptedAtMs").getAsLong();
			} else if (resJson.has("disclaimer_accepted_at_ms") && !resJson.get("disclaimer_accepted_at_ms").isJsonNull()) {
				serverAcceptedAtMs = resJson.get("disclaimer_accepted_at_ms").getAsLong();
			}
			if (serverDisclaimerVer > 0) {
				MarketplaceSessionCache.getInstance().markDisclaimerSyncedWithBackend(uuid, serverDisclaimerVer, serverAcceptedAtMs);
			}
		}
		return this.sessionJwt;
	}

	/**
	 * Builds an {@link MarketplaceApiClient.ApiStatusException} from an auth HTTP failure while preserving
	 * any JSON {@code error}/{@code message} returned by the server.
	 */
	public static MarketplaceApiClient.ApiStatusException statusException(String fallbackPrefix, HttpResponse<String> res) {
		return statusException(fallbackPrefix, res != null ? res.statusCode() : 500, res != null ? res.body() : "");
	}

	public static MarketplaceApiClient.ApiStatusException statusException(String fallbackPrefix, int statusCode, String body) {
		String serverDetail = MarketplaceApiClient.extractServerError(statusCode, body);
		String message = serverDetail.startsWith("HTTP ") ? (fallbackPrefix + " (" + serverDetail + ")") : serverDetail;
		return new MarketplaceApiClient.ApiStatusException(statusCode, message);
	}
}
