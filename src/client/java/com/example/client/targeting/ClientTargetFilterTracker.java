package com.example.client.targeting;

import com.example.targeting.MinionTargetFilterManager;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.util.Identifier;

/**
 * Client-side cache of the commander's minion combat target filter (disabled hostile mob types,
 * opted-in targeted rival player UUIDs, and last-known player usernames), synchronized from the
 * server on join and after every update.
 */
public final class ClientTargetFilterTracker {

	private static volatile Set<Identifier> disabled = new HashSet<>(MinionTargetFilterManager.DEFAULT_DISABLED);
	private static volatile Set<UUID> targetedPlayers = new LinkedHashSet<>();
	private static volatile Map<UUID, String> knownPlayerNames = new HashMap<>();

	private ClientTargetFilterTracker() {}

	/**
	 * @return Snapshot copy of the currently disabled mob type ids.
	 */
	public static Set<Identifier> getDisabled() {
		return new HashSet<>(disabled);
	}

	/**
	 * @param types Disabled mob type ids received from the server (or submitted locally).
	 */
	public static void setDisabled(Collection<Identifier> types) {
		disabled = types != null ? new HashSet<>(types) : new HashSet<>();
	}

	/**
	 * @return Snapshot copy of opted-in targeted player UUIDs.
	 */
	public static Set<UUID> getTargetedPlayers() {
		return new LinkedHashSet<>(targetedPlayers);
	}

	/**
	 * @return Snapshot copy of last-known usernames keyed by targeted player UUID.
	 */
	public static Map<UUID, String> getKnownPlayerNames() {
		return new HashMap<>(knownPlayerNames);
	}

	/**
	 * @return True if {@code playerUuid} is currently in the commander's targeted players list.
	 */
	public static boolean isPlayerTargeted(UUID playerUuid) {
		return playerUuid != null && targetedPlayers.contains(playerUuid);
	}

	public static void setTargetedPlayers(Collection<UUID> players) {
		targetedPlayers = players != null ? new LinkedHashSet<>(players) : new LinkedHashSet<>();
	}

	public static void applySync(Collection<Identifier> types, Collection<UUID> players, Map<UUID, String> names) {
		disabled = types != null ? new HashSet<>(types) : new HashSet<>();
		targetedPlayers = players != null ? new LinkedHashSet<>(players) : new LinkedHashSet<>();
		knownPlayerNames = names != null ? new HashMap<>(names) : new HashMap<>();
	}

	/** Resets to the legacy default filter and clears targeted players (used on disconnect). */
	public static void clear() {
		disabled = new HashSet<>(MinionTargetFilterManager.DEFAULT_DISABLED);
		targetedPlayers = new LinkedHashSet<>();
		knownPlayerNames = new HashMap<>();
	}
}
