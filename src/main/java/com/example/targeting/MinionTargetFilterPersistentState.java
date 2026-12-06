package com.example.targeting;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.util.Identifier;
import net.minecraft.world.PersistentState;

/**
 * World-saved persistent state holding each commander's disabled mob-type set,
 * opt-in targeted rival player UUID set, and last-known player usernames
 * for minion on-sight targeting (data/minion_target_filter.dat).
 * Only players who have customized their filter have an entry; everyone else
 * uses {@link MinionTargetFilterManager#DEFAULT_DISABLED} with no targeted players.
 */
public class MinionTargetFilterPersistentState extends PersistentState {

	public static final String KEY = "minion_target_filter";

	private final Map<UUID, Set<Identifier>> disabledByOwner = new ConcurrentHashMap<>();
	private final Map<UUID, Set<UUID>> targetedPlayersByOwner = new ConcurrentHashMap<>();
	private final Map<UUID, String> knownPlayerNames = new ConcurrentHashMap<>();
	private final Map<UUID, Long> customClearEpochByOwner = new ConcurrentHashMap<>();
	private volatile long customClearEpochAll = 0L;

	public MinionTargetFilterPersistentState() {}

	public static final Type<MinionTargetFilterPersistentState> TYPE = new Type<>(
		MinionTargetFilterPersistentState::new,
		MinionTargetFilterPersistentState::fromNbt,
		null
	);

	public static MinionTargetFilterPersistentState fromNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
		MinionTargetFilterPersistentState state = new MinionTargetFilterPersistentState();
		if (nbt == null) {
			return state;
		}

		// Handle root wrapper if present ("data" tag used by PersistentStateManager)
		NbtCompound dataCompound = nbt.contains("data", NbtElement.COMPOUND_TYPE) ? nbt.getCompound("data") : nbt;
		if (dataCompound.contains("Players", NbtElement.COMPOUND_TYPE)) {
			NbtCompound playersNbt = dataCompound.getCompound("Players");
			for (String uuidKey : playersNbt.getKeys()) {
				try {
					UUID ownerUuid = UUID.fromString(uuidKey);
					NbtList idList = playersNbt.getList(uuidKey, NbtElement.STRING_TYPE);
					Set<Identifier> disabled = new HashSet<>();
					for (int i = 0; i < idList.size(); i++) {
						Identifier id = Identifier.tryParse(idList.getString(i));
						if (id != null) {
							disabled.add(id);
						}
					}
					state.disabledByOwner.put(ownerUuid, disabled);
				} catch (Exception e) {
					System.err.println("[MinionTargetFilterPersistentState] Failed to deserialize target filter for " + uuidKey + ": " + e.getMessage());
				}
			}
		}

		if (dataCompound.contains("TargetedPlayers", NbtElement.COMPOUND_TYPE)) {
			NbtCompound targetsNbt = dataCompound.getCompound("TargetedPlayers");
			for (String uuidKey : targetsNbt.getKeys()) {
				try {
					UUID ownerUuid = UUID.fromString(uuidKey);
					NbtList targetList = targetsNbt.getList(uuidKey, NbtElement.STRING_TYPE);
					Set<UUID> targets = new HashSet<>();
					for (int i = 0; i < targetList.size(); i++) {
						try {
							UUID targetUuid = UUID.fromString(targetList.getString(i));
							if (!ownerUuid.equals(targetUuid)) {
								targets.add(targetUuid);
							}
						} catch (IllegalArgumentException ignored) {}
					}
					if (!targets.isEmpty()) {
						state.targetedPlayersByOwner.put(ownerUuid, targets);
					}
				} catch (Exception e) {
					System.err.println("[MinionTargetFilterPersistentState] Failed to deserialize targeted players for " + uuidKey + ": " + e.getMessage());
				}
			}
		}

		if (dataCompound.contains("KnownPlayerNames", NbtElement.COMPOUND_TYPE)) {
			NbtCompound namesNbt = dataCompound.getCompound("KnownPlayerNames");
			for (String uuidKey : namesNbt.getKeys()) {
				try {
					UUID playerUuid = UUID.fromString(uuidKey);
					String name = namesNbt.getString(uuidKey);
					if (name != null && !name.isBlank()) {
						state.knownPlayerNames.put(playerUuid, name);
					}
				} catch (Exception ignored) {}
			}
		}
		if (dataCompound.contains("CustomClearEpochAll", NbtElement.LONG_TYPE)) {
			state.customClearEpochAll = Math.max(0L, dataCompound.getLong("CustomClearEpochAll"));
		}
		if (dataCompound.contains("CustomClearEpochs", NbtElement.COMPOUND_TYPE)) {
			NbtCompound epochsNbt = dataCompound.getCompound("CustomClearEpochs");
			for (String uuidKey : epochsNbt.getKeys()) {
				try {
					state.customClearEpochByOwner.put(UUID.fromString(uuidKey), Math.max(0L, epochsNbt.getLong(uuidKey)));
				} catch (Exception ignored) {}
			}
		}
		return state;
	}

	@Override
	public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
		NbtCompound playersNbt = new NbtCompound();
		for (Map.Entry<UUID, Set<Identifier>> entry : this.disabledByOwner.entrySet()) {
			NbtList idList = new NbtList();
			for (Identifier id : entry.getValue()) {
				idList.add(NbtString.of(id.toString()));
			}
			playersNbt.put(entry.getKey().toString(), idList);
		}
		nbt.put("Players", playersNbt);

		NbtCompound targetsNbt = new NbtCompound();
		for (Map.Entry<UUID, Set<UUID>> entry : this.targetedPlayersByOwner.entrySet()) {
			if (entry.getValue() == null || entry.getValue().isEmpty()) {
				continue;
			}
			NbtList targetList = new NbtList();
			for (UUID targetUuid : entry.getValue()) {
				if (targetUuid != null && !entry.getKey().equals(targetUuid)) {
					targetList.add(NbtString.of(targetUuid.toString()));
				}
			}
			targetsNbt.put(entry.getKey().toString(), targetList);
		}
		nbt.put("TargetedPlayers", targetsNbt);

		NbtCompound namesNbt = new NbtCompound();
		for (Map.Entry<UUID, String> entry : this.knownPlayerNames.entrySet()) {
			if (entry.getKey() != null && entry.getValue() != null && !entry.getValue().isBlank()) {
				namesNbt.putString(entry.getKey().toString(), entry.getValue());
			}
		}
		nbt.put("KnownPlayerNames", namesNbt);
		nbt.putLong("CustomClearEpochAll", this.customClearEpochAll);
		NbtCompound epochsNbt = new NbtCompound();
		for (Map.Entry<UUID, Long> entry : this.customClearEpochByOwner.entrySet()) {
			if (entry.getKey() != null && entry.getValue() != null && entry.getValue() > 0L) {
				epochsNbt.putLong(entry.getKey().toString(), entry.getValue());
			}
		}
		nbt.put("CustomClearEpochs", epochsNbt);
		return nbt;
	}

	public Map<UUID, Set<Identifier>> getDisabledByOwner() {
		return this.disabledByOwner;
	}

	public Map<UUID, Set<UUID>> getTargetedPlayersByOwner() {
		return this.targetedPlayersByOwner;
	}

	public Map<UUID, String> getKnownPlayerNames() {
		return this.knownPlayerNames;
	}

	public long getCustomClearEpochAll() {
		return this.customClearEpochAll;
	}

	public void setCustomClearEpochAll(long epoch) {
		this.customClearEpochAll = Math.max(0L, epoch);
	}

	public Map<UUID, Long> getCustomClearEpochByOwner() {
		return this.customClearEpochByOwner;
	}
}
