package com.example.barrier;

import com.example.entity.ai.logistics.MinionInventoryStorageHelper;
import com.example.network.SyncProtectedStoragePayload;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.BlockState;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.enums.ChestType;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.PersistentState;
import net.minecraft.world.World;

/**
 * World-saved persistent registry of player-configured storage container access modes:
 * <ul>
 *   <li>{@link StorageAccessMode#OPEN}: Minions (Builders &amp; Miners) may take from and store into container (default).</li>
 *   <li>{@link StorageAccessMode#TAKE_ONLY}: Minions may take/withdraw from container, but never store/deposit into it.</li>
 *   <li>{@link StorageAccessMode#LOCKED}: Minions may neither take from nor store into container.</li>
 * </ul>
 * Auto-pairs double chest halves and prunes stale entries when containers are broken or replaced.
 */
public class ProtectedStorageManager {

	public enum StorageAccessMode {
		OPEN,
		TAKE_ONLY,
		LOCKED;

		public StorageAccessMode next() {
			return switch (this) {
				case OPEN -> TAKE_ONLY;
				case TAKE_ONLY -> LOCKED;
				case LOCKED -> OPEN;
			};
		}

		public boolean allowsWithdraw() {
			return this != LOCKED;
		}

		public boolean allowsStore() {
			return this == OPEN;
		}

		public static StorageAccessMode fromName(String name) {
			if (name != null) {
				for (StorageAccessMode mode : values()) {
					if (mode.name().equalsIgnoreCase(name.trim())) {
						return mode;
					}
				}
			}
			return LOCKED;
		}
	}

	private static final ProtectedStorageManager INSTANCE = new ProtectedStorageManager();

	/** Map of dimensionId -> (ownerUuid -> Map<BlockPos, StorageAccessMode>) */
	private final Map<String, Map<UUID, Map<BlockPos, StorageAccessMode>>> modesByDim = new ConcurrentHashMap<>();
	private ProtectedStorageState persistentState = null;

	private ProtectedStorageManager() {}

	public static ProtectedStorageManager getInstance() {
		return INSTANCE;
	}

	public synchronized void init(ServerWorld overworld) {
		if (overworld == null) return;
		this.persistentState = overworld.getPersistentStateManager().getOrCreate(
			ProtectedStorageState.TYPE,
			ProtectedStorageState.KEY
		);
		loadFromState(this.persistentState);
	}

	private void loadFromState(ProtectedStorageState state) {
		this.modesByDim.clear();
		if (state == null) return;
		for (Map.Entry<String, Map<UUID, Map<BlockPos, StorageAccessMode>>> dimEntry : state.data.entrySet()) {
			Map<UUID, Map<BlockPos, StorageAccessMode>> owners = new ConcurrentHashMap<>();
			for (Map.Entry<UUID, Map<BlockPos, StorageAccessMode>> ownerEntry : dimEntry.getValue().entrySet()) {
				owners.put(ownerEntry.getKey(), Collections.synchronizedMap(new LinkedHashMap<>(ownerEntry.getValue())));
			}
			this.modesByDim.put(dimEntry.getKey(), owners);
		}
	}

	public synchronized void markDirty() {
		if (this.persistentState == null) return;
		this.persistentState.data.clear();
		for (Map.Entry<String, Map<UUID, Map<BlockPos, StorageAccessMode>>> dimEntry : this.modesByDim.entrySet()) {
			Map<UUID, Map<BlockPos, StorageAccessMode>> ownersCopy = new ConcurrentHashMap<>();
			for (Map.Entry<UUID, Map<BlockPos, StorageAccessMode>> ownerEntry : dimEntry.getValue().entrySet()) {
				synchronized (ownerEntry.getValue()) {
					ownersCopy.put(ownerEntry.getKey(), new LinkedHashMap<>(ownerEntry.getValue()));
				}
			}
			this.persistentState.data.put(dimEntry.getKey(), ownersCopy);
		}
		this.persistentState.markDirty();
	}

	public void onServerStopping() {
		markDirty();
	}

	private static String dimKey(World world) {
		return (world != null && world.getRegistryKey() != null)
			? world.getRegistryKey().getValue().toString()
			: "minecraft:overworld";
	}

	public static List<BlockPos> resolveContainerPositions(World world, BlockPos pos) {
		if (pos == null) return List.of();
		List<BlockPos> result = new ArrayList<>(2);
		result.add(pos.toImmutable());
		if (world != null) {
			BlockState state = world.getBlockState(pos);
			if (state.getBlock() instanceof ChestBlock && state.contains(ChestBlock.CHEST_TYPE) && state.contains(ChestBlock.FACING)) {
				ChestType type = state.get(ChestBlock.CHEST_TYPE);
				if (type != ChestType.SINGLE) {
					Direction facing = state.get(ChestBlock.FACING);
					BlockPos otherHalf = (type == ChestType.LEFT)
						? pos.offset(facing.rotateYClockwise())
						: pos.offset(facing.rotateYCounterclockwise());
					result.add(otherHalf.toImmutable());
				}
			}
		}
		return result;
	}

	/**
	 * Returns a canonical representative {@link BlockPos} across a container and any
	 * paired double-chest partner (smallest coordinate by X, Z, then Y) so UI lists
	 * and HUD counters show one entry per double chest.
	 */
	public static BlockPos getCanonicalContainerPos(World world, BlockPos pos) {
		List<BlockPos> positions = resolveContainerPositions(world, pos);
		if (positions.isEmpty()) return pos;
		BlockPos best = positions.get(0);
		for (int i = 1; i < positions.size(); i++) {
			BlockPos cand = positions.get(i);
			if (cand.getX() < best.getX()
					|| (cand.getX() == best.getX() && (cand.getZ() < best.getZ()
							|| (cand.getZ() == best.getZ() && cand.getY() < best.getY())))) {
				best = cand;
			}
		}
		return best;
	}

	/**
	 * Cycles the storage access mode for the container at {@code pos} (and any paired double-chest partner):
	 * {@code OPEN -> TAKE_ONLY -> LOCKED -> OPEN}.
	 *
	 * @return New {@link StorageAccessMode}, or {@code null} if not a valid storage container.
	 */
	public synchronized StorageAccessMode cycleContainerMode(ServerWorld world, ServerPlayerEntity player, BlockPos pos) {
		if (world == null || player == null || pos == null) return null;
		String dim = dimKey(world);
		UUID owner = player.getUuid();
		BlockEntity be = world.getBlockEntity(pos);
		if (!MinionInventoryStorageHelper.isAllowedStorageBlockEntity(world, pos, be)) {
			Map<UUID, Map<BlockPos, StorageAccessMode>> dimMap = this.modesByDim.get(dim);
			Map<BlockPos, StorageAccessMode> existingMap = dimMap != null ? dimMap.get(owner) : null;
			if (existingMap != null && existingMap.remove(pos.toImmutable()) != null) {
				markDirty();
				syncToPlayer(player);
				return StorageAccessMode.OPEN;
			}
			return null;
		}
		Map<UUID, Map<BlockPos, StorageAccessMode>> dimMap = this.modesByDim.computeIfAbsent(dim, k -> new ConcurrentHashMap<>());
		Map<BlockPos, StorageAccessMode> ownerMap = dimMap.computeIfAbsent(owner, k -> Collections.synchronizedMap(new LinkedHashMap<>()));

		List<BlockPos> targets = resolveContainerPositions(world, pos);
		StorageAccessMode current = StorageAccessMode.OPEN;
		synchronized (ownerMap) {
			for (BlockPos p : targets) {
				StorageAccessMode mode = ownerMap.get(p);
				if (mode == StorageAccessMode.LOCKED) {
					current = StorageAccessMode.LOCKED;
					break;
				}
				if (mode == StorageAccessMode.TAKE_ONLY) {
					current = StorageAccessMode.TAKE_ONLY;
				}
			}
			StorageAccessMode next = current.next();
			if (next == StorageAccessMode.OPEN) {
				for (BlockPos p : targets) {
					ownerMap.remove(p);
				}
			} else {
				for (BlockPos p : targets) {
					ownerMap.put(p, next);
				}
			}
			markDirty();
			syncToPlayer(player);
			return next;
		}
	}

	/**
	 * Cycles protected state for {@code pos}; returns {@code true} if fully locked or {@code false} otherwise.
	 */
	public synchronized Boolean toggleContainer(ServerWorld world, ServerPlayerEntity player, BlockPos pos) {
		StorageAccessMode next = cycleContainerMode(world, player, pos);
		return next == null ? null : (next == StorageAccessMode.LOCKED);
	}

	/**
	 * Removes stale entries whenever a block is broken or destroyed.
	 */
	public synchronized void onBlockBroken(ServerWorld world, BlockPos pos) {
		if (world == null || pos == null) return;
		String dim = dimKey(world);
		Map<UUID, Map<BlockPos, StorageAccessMode>> dimMap = this.modesByDim.get(dim);
		if (dimMap == null || dimMap.isEmpty()) return;

		boolean changed = false;
		BlockPos imm = pos.toImmutable();
		for (Map.Entry<UUID, Map<BlockPos, StorageAccessMode>> entry : dimMap.entrySet()) {
			synchronized (entry.getValue()) {
				if (entry.getValue().remove(imm) != null) {
					changed = true;
					ServerPlayerEntity owner = world.getServer().getPlayerManager().getPlayer(entry.getKey());
					if (owner != null) {
						syncToPlayer(owner);
					}
				}
			}
		}
		if (changed) {
			markDirty();
		}
	}

	/**
	 * Resolves the effective {@link StorageAccessMode} at {@code pos} across any paired double-chest partner
	 * and across all registered owners (strictest wins: {@code LOCKED > TAKE_ONLY > OPEN}).
	 */
	public synchronized StorageAccessMode getAccessMode(World world, BlockPos pos) {
		if (world == null || pos == null) return StorageAccessMode.OPEN;
		String dim = dimKey(world);
		Map<UUID, Map<BlockPos, StorageAccessMode>> dimMap = this.modesByDim.get(dim);
		if (dimMap == null || dimMap.isEmpty()) return StorageAccessMode.OPEN;

		List<BlockPos> candidates = resolveContainerPositions(world, pos);
		StorageAccessMode effective = StorageAccessMode.OPEN;
		for (Map<BlockPos, StorageAccessMode> ownerMap : dimMap.values()) {
			synchronized (ownerMap) {
				for (BlockPos candidate : candidates) {
					StorageAccessMode mode = ownerMap.get(candidate);
					if (mode == StorageAccessMode.LOCKED) {
						return StorageAccessMode.LOCKED;
					}
					if (mode == StorageAccessMode.TAKE_ONLY) {
						effective = StorageAccessMode.TAKE_ONLY;
					}
				}
			}
		}
		return effective;
	}

	public boolean isPositionProtected(World world, BlockPos pos) {
		return getAccessMode(world, pos) == StorageAccessMode.LOCKED;
	}

	public boolean canWithdraw(World world, BlockPos pos) {
		return getAccessMode(world, pos).allowsWithdraw();
	}

	public boolean canStore(World world, BlockPos pos) {
		return getAccessMode(world, pos).allowsStore();
	}

	public synchronized List<BlockPos> getLockedPositionsForPlayer(World world, UUID ownerUuid) {
		return getPositionsForPlayerByMode(world, ownerUuid, StorageAccessMode.LOCKED);
	}

	public synchronized List<BlockPos> getTakeOnlyPositionsForPlayer(World world, UUID ownerUuid) {
		return getPositionsForPlayerByMode(world, ownerUuid, StorageAccessMode.TAKE_ONLY);
	}

	private synchronized List<BlockPos> getPositionsForPlayerByMode(World world, UUID ownerUuid, StorageAccessMode targetMode) {
		if (world == null || ownerUuid == null) return List.of();
		String dim = dimKey(world);
		Map<UUID, Map<BlockPos, StorageAccessMode>> dimMap = this.modesByDim.get(dim);
		if (dimMap == null) return List.of();
		Map<BlockPos, StorageAccessMode> ownerMap = dimMap.get(ownerUuid);
		if (ownerMap == null || ownerMap.isEmpty()) return List.of();

		// Prune stale positions whose block entities were destroyed while unloaded or via non-player events
		if (world instanceof ServerWorld serverWorld) {
			boolean pruned = false;
			synchronized (ownerMap) {
				var it = ownerMap.entrySet().iterator();
				while (it.hasNext()) {
					BlockPos p = it.next().getKey();
					if (serverWorld.isChunkLoaded(p.getX() >> 4, p.getZ() >> 4)) {
						BlockEntity be = serverWorld.getBlockEntity(p);
						if (!MinionInventoryStorageHelper.isAllowedStorageBlockEntity(serverWorld, p, be)) {
							it.remove();
							pruned = true;
						}
					}
				}
			}
			if (pruned) {
				markDirty();
			}
		}
		List<BlockPos> result = new ArrayList<>();
		synchronized (ownerMap) {
			for (Map.Entry<BlockPos, StorageAccessMode> e : ownerMap.entrySet()) {
				if (e.getValue() == targetMode) {
					result.add(e.getKey());
				}
			}
		}
		return result;
	}

	public void syncToPlayer(ServerPlayerEntity player) {
		if (player == null) return;
		List<BlockPos> lockedPositions = getPositionsForPlayerByMode(player.getWorld(), player.getUuid(), StorageAccessMode.LOCKED);
		List<BlockPos> takeOnlyPositions = getPositionsForPlayerByMode(player.getWorld(), player.getUuid(), StorageAccessMode.TAKE_ONLY);
		ServerPlayNetworking.send(player, new SyncProtectedStoragePayload(lockedPositions, takeOnlyPositions));
	}

	public static class ProtectedStorageState extends PersistentState {
		public static final String KEY = "sovereign_protected_storage";
		final Map<String, Map<UUID, Map<BlockPos, StorageAccessMode>>> data = new ConcurrentHashMap<>();

		public static final Type<ProtectedStorageState> TYPE = new Type<>(
			ProtectedStorageState::new,
			ProtectedStorageState::fromNbt,
			null
		);

		public static ProtectedStorageState fromNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
			ProtectedStorageState state = new ProtectedStorageState();
			if (nbt == null) return state;
			NbtCompound dims = nbt.getCompound("Dimensions");
			for (String dim : dims.getKeys()) {
				NbtCompound players = dims.getCompound(dim);
				Map<UUID, Map<BlockPos, StorageAccessMode>> ownerMap = new ConcurrentHashMap<>();
				for (String uuidStr : players.getKeys()) {
					try {
						UUID uuid = UUID.fromString(uuidStr);
						NbtList list = players.getList(uuidStr, NbtElement.COMPOUND_TYPE);
						Map<BlockPos, StorageAccessMode> posMap = Collections.synchronizedMap(new LinkedHashMap<>());
						for (int i = 0; i < list.size(); i++) {
							NbtCompound c = list.getCompound(i);
							BlockPos pos = new BlockPos(c.getInt("x"), c.getInt("y"), c.getInt("z"));
							StorageAccessMode mode = c.contains("mode")
								? StorageAccessMode.fromName(c.getString("mode"))
								: StorageAccessMode.LOCKED;
							if (mode != StorageAccessMode.OPEN) {
								posMap.put(pos, mode);
							}
						}
						ownerMap.put(uuid, posMap);
					} catch (Exception ignored) {}
				}
				state.data.put(dim, ownerMap);
			}
			return state;
		}

		@Override
		public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
			NbtCompound dims = new NbtCompound();
			for (Map.Entry<String, Map<UUID, Map<BlockPos, StorageAccessMode>>> dimEntry : this.data.entrySet()) {
				NbtCompound players = new NbtCompound();
				for (Map.Entry<UUID, Map<BlockPos, StorageAccessMode>> ownerEntry : dimEntry.getValue().entrySet()) {
					NbtList list = new NbtList();
					synchronized (ownerEntry.getValue()) {
						for (Map.Entry<BlockPos, StorageAccessMode> p : ownerEntry.getValue().entrySet()) {
							if (p.getValue() == null || p.getValue() == StorageAccessMode.OPEN) continue;
							NbtCompound c = new NbtCompound();
							c.putInt("x", p.getKey().getX());
							c.putInt("y", p.getKey().getY());
							c.putInt("z", p.getKey().getZ());
							c.putString("mode", p.getValue().name());
							list.add(c);
						}
					}
					players.put(ownerEntry.getKey().toString(), list);
				}
				dims.put(dimEntry.getKey(), players);
			}
			nbt.put("Dimensions", dims);
			return nbt;
		}
	}
}
