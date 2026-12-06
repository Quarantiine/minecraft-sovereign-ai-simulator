package com.example.targeting;

import com.example.network.SyncTargetFilterPayload;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.world.PersistentStateManager;

/**
 * Server-side singleton managing each commander's minion combat target filter, which controls:
 * <ol>
 *   <li>Which hostile mob types AUTO, SENTINEL, and WARRIOR minions may attack on sight
 *       (stored as an opt-out set of <b>disabled</b> entity types defaulting to {@link #DEFAULT_DISABLED}).</li>
 *   <li>Which rival players' accounts and armies a commander's minions are authorized to engage on sight
 *       in PvP worlds (stored as an opt-in set of <b>targeted</b> player UUIDs defaulting to empty).</li>
 * </ol>
 * <p>
 * Targeted player selections persist across disconnects in {@link MinionTargetFilterPersistentState}
 * so rivals cannot remove themselves from another commander's target list by logging out.
 */
public class MinionTargetFilterManager {

	/**
	 * Monster-group mobs that legacy minion AI never engaged on sight (they do not extend
	 * {@code HostileEntity}). They stay unchecked until the commander opts in.
	 */
	public static final Set<Identifier> DEFAULT_DISABLED = Set.of(
		Identifier.ofVanilla("slime"),
		Identifier.ofVanilla("magma_cube"),
		Identifier.ofVanilla("ghast"),
		Identifier.ofVanilla("phantom"),
		Identifier.ofVanilla("shulker"),
		Identifier.ofVanilla("hoglin"),
		Identifier.ofVanilla("ender_dragon")
	);

	/** Hard cap on accepted identifiers per update to bound packet processing. */
	public static final int MAX_FILTER_ENTRIES = 1024;

	/** Hard cap on opted-in targeted player UUIDs per commander. */
	public static final int MAX_TARGETED_PLAYERS = 128;

	private static final MinionTargetFilterManager INSTANCE = new MinionTargetFilterManager();

	private final Map<UUID, Set<Identifier>> disabledByOwner = new ConcurrentHashMap<>();
	private final Map<UUID, Set<UUID>> targetedPlayersByOwner = new ConcurrentHashMap<>();
	private final Map<UUID, String> knownPlayerNames = new ConcurrentHashMap<>();
	private final Map<UUID, Long> customClearEpochByOwner = new ConcurrentHashMap<>();
	private volatile long customClearEpochAll = 0L;
	private MinionTargetFilterPersistentState persistentState = null;
	private PersistentStateManager stateManager = null;

	private MinionTargetFilterManager() {}

	public static MinionTargetFilterManager getInstance() {
		return INSTANCE;
	}

	/**
	 * Initializes the manager with the world's PersistentStateManager on server startup/load.
	 *
	 * @param overworld The server overworld instance.
	 */
	public void init(ServerWorld overworld) {
		if (overworld == null) return;
		this.stateManager = overworld.getPersistentStateManager();
		this.persistentState = this.stateManager.getOrCreate(
			MinionTargetFilterPersistentState.TYPE,
			MinionTargetFilterPersistentState.KEY
		);
		this.disabledByOwner.clear();
		for (Map.Entry<UUID, Set<Identifier>> entry : this.persistentState.getDisabledByOwner().entrySet()) {
			this.disabledByOwner.put(entry.getKey(), new HashSet<>(entry.getValue()));
		}
		this.targetedPlayersByOwner.clear();
		for (Map.Entry<UUID, Set<UUID>> entry : this.persistentState.getTargetedPlayersByOwner().entrySet()) {
			if (entry.getValue() != null && !entry.getValue().isEmpty()) {
				this.targetedPlayersByOwner.put(entry.getKey(), ConcurrentHashMap.newKeySet());
				this.targetedPlayersByOwner.get(entry.getKey()).addAll(entry.getValue());
			}
		}
		this.knownPlayerNames.clear();
		this.knownPlayerNames.putAll(this.persistentState.getKnownPlayerNames());
		this.customClearEpochAll = this.persistentState.getCustomClearEpochAll();
		this.customClearEpochByOwner.clear();
		this.customClearEpochByOwner.putAll(this.persistentState.getCustomClearEpochByOwner());
	}

	/** Called during server shutdown to flush the persistent state. */
	public void onServerStopping() {
		if (this.persistentState != null) {
			flushTargetsToPersistentState();
			this.persistentState.markDirty();
			if (this.stateManager != null) {
				try {
					this.stateManager.save();
				} catch (Exception e) {
					System.err.println("[MinionTargetFilterManager] Failed to flush persistent state to disk: " + e.getMessage());
				}
			}
		}
	}

	public long getEffectiveCustomClearEpoch(UUID ownerUuid) {
		if (ownerUuid == null) {
			return this.customClearEpochAll;
		}
		return Math.max(this.customClearEpochAll, this.customClearEpochByOwner.getOrDefault(ownerUuid, 0L));
	}

	public long bumpCustomClearEpoch(UUID ownerUuid) {
		long next;
		if (ownerUuid == null) {
			next = ++this.customClearEpochAll;
			if (this.persistentState != null) {
				this.persistentState.setCustomClearEpochAll(next);
				this.persistentState.markDirty();
			}
		} else {
			next = getEffectiveCustomClearEpoch(ownerUuid) + 1L;
			this.customClearEpochByOwner.put(ownerUuid, next);
			if (this.persistentState != null) {
				this.persistentState.getCustomClearEpochByOwner().put(ownerUuid, next);
				this.persistentState.markDirty();
			}
		}
		return next;
	}

	public UUID findKnownPlayerUuidByName(String name) {
		if (name == null || name.isBlank()) {
			return null;
		}
		for (Map.Entry<UUID, String> entry : this.knownPlayerNames.entrySet()) {
			if (entry.getValue() != null && entry.getValue().equalsIgnoreCase(name.trim())) {
				return entry.getKey();
			}
		}
		return null;
	}

	private void flushTargetsToPersistentState() {
		if (this.persistentState == null) return;
		this.persistentState.getTargetedPlayersByOwner().clear();
		for (Map.Entry<UUID, Set<UUID>> entry : this.targetedPlayersByOwner.entrySet()) {
			if (entry.getValue() != null && !entry.getValue().isEmpty()) {
				this.persistentState.getTargetedPlayersByOwner().put(entry.getKey(), new HashSet<>(entry.getValue()));
			}
		}
		this.persistentState.getKnownPlayerNames().clear();
		this.persistentState.getKnownPlayerNames().putAll(this.knownPlayerNames);
	}

	public void recordPlayerName(UUID playerUuid, String username) {
		if (playerUuid == null || username == null || username.isBlank()) {
			return;
		}
		String previous = this.knownPlayerNames.put(playerUuid, username.trim());
		if (!username.trim().equals(previous) && this.persistentState != null) {
			this.persistentState.getKnownPlayerNames().put(playerUuid, username.trim());
			this.persistentState.markDirty();
		}
	}

	public String getKnownPlayerName(UUID playerUuid) {
		if (playerUuid == null) return null;
		return this.knownPlayerNames.get(playerUuid);
	}

	/**
	 * @param ownerUuid Commander UUID (nullable).
	 * @return Snapshot of opted-in targeted player UUIDs for this commander (empty by default).
	 */
	public Set<UUID> getTargetedPlayers(UUID ownerUuid) {
		if (ownerUuid == null) {
			return Collections.emptySet();
		}
		Set<UUID> targets = this.targetedPlayersByOwner.get(ownerUuid);
		return targets != null ? new LinkedHashSet<>(targets) : Collections.emptySet();
	}

	/**
	 * @return Total number of distinct targeted-player entries across all commanders.
	 */
	public int getTotalTargetedPlayerRelations() {
		int count = 0;
		for (Set<UUID> targets : this.targetedPlayersByOwner.values()) {
			if (targets != null) count += targets.size();
		}
		return count;
	}

	/**
	 * Checks whether {@code ownerUuid} has opted in to targeting {@code targetPlayerUuid}.
	 */
	public boolean isPlayerTargeted(UUID ownerUuid, UUID targetPlayerUuid) {
		if (ownerUuid == null || targetPlayerUuid == null || ownerUuid.equals(targetPlayerUuid)) {
			return false;
		}
		Set<UUID> targets = this.targetedPlayersByOwner.get(ownerUuid);
		return targets != null && targets.contains(targetPlayerUuid);
	}

	/**
	 * Replaces a commander's opt-in targeted player set (rejecting self-targeting) and persists it.
	 */
	public void setTargetedPlayers(UUID ownerUuid, Collection<UUID> targetUuids) {
		if (ownerUuid == null) return;
		Set<UUID> sanitized = ConcurrentHashMap.newKeySet();
		if (targetUuids != null) {
			for (UUID targetUuid : targetUuids) {
				if (targetUuid != null && !ownerUuid.equals(targetUuid) && sanitized.size() < MAX_TARGETED_PLAYERS) {
					sanitized.add(targetUuid);
				}
			}
		}
		if (sanitized.isEmpty()) {
			this.targetedPlayersByOwner.remove(ownerUuid);
		} else {
			this.targetedPlayersByOwner.put(ownerUuid, sanitized);
		}
		if (this.persistentState != null) {
			flushTargetsToPersistentState();
			this.persistentState.markDirty();
		}
	}

	/**
	 * Clears all opted-in targeted players for a specific commander.
	 */
	public int clearTargetedPlayers(UUID ownerUuid) {
		if (ownerUuid == null) return 0;
		Set<UUID> removed = this.targetedPlayersByOwner.remove(ownerUuid);
		if (removed == null || removed.isEmpty()) {
			return 0;
		}
		if (this.persistentState != null) {
			flushTargetsToPersistentState();
			this.persistentState.markDirty();
		}
		return removed.size();
	}

	/**
	 * Clears all opted-in targeted players for all commanders on the server.
	 */
	public int clearAllTargetedPlayers() {
		int removed = getTotalTargetedPlayerRelations();
		this.targetedPlayersByOwner.clear();
		if (this.persistentState != null) {
			flushTargetsToPersistentState();
			this.persistentState.markDirty();
		}
		return removed;
	}

	/**
	 * Sanitizes client-submitted targeted player UUIDs:
	 * removes {@code null}, duplicates, self UUID, and enforces {@link #MAX_TARGETED_PLAYERS}.
	 * When {@code onlinePlayerUuids} is non-null, rejects unknown arbitrary UUIDs unless already
	 * present in the commander's saved targeted set (enabling in-game-only selection while preserving
	 * ability to keep or uncheck disconnected targeted players).
	 */
	public List<UUID> sanitizeTargetedPlayers(
		UUID ownerUuid,
		Collection<UUID> requested,
		Collection<UUID> onlinePlayerUuids
	) {
		List<UUID> result = new ArrayList<>();
		if (ownerUuid == null || requested == null) {
			return result;
		}
		Set<UUID> existingSaved = getTargetedPlayers(ownerUuid);
		Set<UUID> onlineSet = onlinePlayerUuids != null ? new HashSet<>(onlinePlayerUuids) : null;
		Set<UUID> seen = new HashSet<>();
		for (UUID id : requested) {
			if (id == null || ownerUuid.equals(id) || result.size() >= MAX_TARGETED_PLAYERS || !seen.add(id)) {
				continue;
			}
			if (onlineSet == null || onlineSet.contains(id) || existingSaved.contains(id)) {
				result.add(id);
			}
		}
		return result;
	}

	/**
	 * @param ownerUuid Commander UUID (nullable).
	 * @return Snapshot of the entity type ids this commander's minions must not attack on sight.
	 */
	public Set<Identifier> getDisabled(UUID ownerUuid) {
		if (ownerUuid == null) {
			return new HashSet<>(DEFAULT_DISABLED);
		}
		Set<Identifier> stored = this.disabledByOwner.get(ownerUuid);
		return stored != null ? new HashSet<>(stored) : new HashSet<>(DEFAULT_DISABLED);
	}

	/**
	 * @param ownerUuid Commander UUID (nullable, e.g. unowned minion).
	 * @param typeId    Registry id of the candidate target's entity type.
	 * @return True if minions owned by this commander may attack this mob type on sight.
	 */
	public boolean isAllowed(UUID ownerUuid, Identifier typeId) {
		if (typeId == null) {
			return false;
		}
		if (ownerUuid == null) {
			return !DEFAULT_DISABLED.contains(typeId);
		}
		Set<Identifier> stored = this.disabledByOwner.get(ownerUuid);
		return stored != null ? !stored.contains(typeId) : !DEFAULT_DISABLED.contains(typeId);
	}

	/**
	 * @param ownerUuid Commander UUID (nullable, e.g. unowned minion).
	 * @param type      Candidate target's entity type.
	 * @return True if minions owned by this commander may attack this mob type on sight.
	 */
	public boolean isAllowed(UUID ownerUuid, EntityType<?> type) {
		return type != null && isAllowed(ownerUuid, Registries.ENTITY_TYPE.getId(type));
	}

	/**
	 * Replaces the commander's disabled set and persists it.
	 *
	 * @param ownerUuid     Commander UUID.
	 * @param disabledTypes Entity type ids that must not be attacked on sight.
	 */
	public void setDisabled(UUID ownerUuid, Collection<Identifier> disabledTypes) {
		if (ownerUuid == null) return;
		Set<Identifier> copy = disabledTypes != null ? new HashSet<>(disabledTypes) : new HashSet<>();
		this.disabledByOwner.put(ownerUuid, copy);
		if (this.persistentState != null) {
			this.persistentState.getDisabledByOwner().put(ownerUuid, new HashSet<>(copy));
			this.persistentState.markDirty();
		}
	}

	/**
	 * Filters raw client-supplied ids down to valid hostile candidate mob types.
	 *
	 * @param requested Ids received from the client.
	 * @return Sanitized list containing only registered candidate entity types.
	 */
	public static List<Identifier> sanitize(Collection<Identifier> requested) {
		List<Identifier> result = new ArrayList<>();
		if (requested == null) {
			return result;
		}
		Set<Identifier> seen = new HashSet<>();
		for (Identifier id : requested) {
			if (id == null || result.size() >= MAX_FILTER_ENTRIES || !seen.add(id)) {
				continue;
			}
			EntityType<?> type = Registries.ENTITY_TYPE.getOrEmpty(id).orElse(null);
			if (type != null && isCandidate(type)) {
				result.add(id);
			}
		}
		return result;
	}

	/**
	 * A candidate is any hostile (monster spawn group) mob type, excluding this mod's own entities.
	 *
	 * @param type Entity type to test.
	 * @return True if the type is selectable in the Target Filter modal.
	 */
	public static boolean isCandidate(EntityType<?> type) {
		if (type == null || type.getSpawnGroup() != SpawnGroup.MONSTER) {
			return false;
		}
		Identifier id = Registries.ENTITY_TYPE.getId(type);
		return !com.example.ExampleMod.MOD_ID.equals(id.getNamespace());
	}

	/**
	 * @return All selectable hostile mob type ids registered in the game, in registry order.
	 */
	public static List<Identifier> getCandidateIds() {
		List<Identifier> ids = new ArrayList<>();
		for (EntityType<?> type : Registries.ENTITY_TYPE) {
			if (isCandidate(type)) {
				ids.add(Registries.ENTITY_TYPE.getId(type));
			}
		}
		return ids;
	}

	/**
	 * Sends the commander's saved mob filter, targeted player UUIDs, and known usernames to their client.
	 *
	 * @param player The commander to synchronize.
	 */
	public void syncToPlayer(ServerPlayerEntity player) {
		if (player == null) return;
		List<Identifier> disabled = new ArrayList<>(getDisabled(player.getUuid()));
		List<UUID> targeted = new ArrayList<>(getTargetedPlayers(player.getUuid()));
		Map<UUID, String> names = new HashMap<>();
		MinecraftServer server = player.getServer();
		for (UUID targetUuid : targeted) {
			String name = null;
			if (server != null) {
				ServerPlayerEntity online = server.getPlayerManager().getPlayer(targetUuid);
				if (online != null) {
					name = online.getGameProfile().getName();
					recordPlayerName(targetUuid, name);
				}
			}
			if (name == null) {
				name = getKnownPlayerName(targetUuid);
			}
			if (name != null && !name.isBlank()) {
				names.put(targetUuid, name);
			}
		}
		ServerPlayNetworking.send(player, new SyncTargetFilterPayload(disabled, targeted, names));
	}
}
