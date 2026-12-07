package com.example.barrier;

import com.example.entity.ai.logistics.MinionInventoryStorageHelper;
import com.example.network.SyncProtectedStoragePayload;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
 * World-saved persistent registry of player-locked storage containers ("Do Not Touch" chests/barrels/shulkers).
 * Prevents minions from withdrawing from or depositing into locked containers, auto-pairs double chests,
 * and prunes stale entries when containers are broken or replaced.
 */
public class ProtectedStorageManager {

	private static final ProtectedStorageManager INSTANCE = new ProtectedStorageManager();

	/** Map of dimensionId -> (ownerUuid -> Set<BlockPos>) */
	private final Map<String, Map<UUID, Set<BlockPos>>> lockedByDim = new ConcurrentHashMap<>();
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
		this.lockedByDim.clear();
		if (state == null) return;
		for (Map.Entry<String, Map<UUID, Set<BlockPos>>> dimEntry : state.data.entrySet()) {
			Map<UUID, Set<BlockPos>> owners = new ConcurrentHashMap<>();
			for (Map.Entry<UUID, Set<BlockPos>> ownerEntry : dimEntry.getValue().entrySet()) {
				owners.put(ownerEntry.getKey(), Collections.synchronizedSet(new LinkedHashSet<>(ownerEntry.getValue())));
			}
			this.lockedByDim.put(dimEntry.getKey(), owners);
		}
	}

	public synchronized void markDirty() {
		if (this.persistentState == null) return;
		this.persistentState.data.clear();
		for (Map.Entry<String, Map<UUID, Set<BlockPos>>> dimEntry : this.lockedByDim.entrySet()) {
			Map<UUID, Set<BlockPos>> ownersCopy = new ConcurrentHashMap<>();
			for (Map.Entry<UUID, Set<BlockPos>> ownerEntry : dimEntry.getValue().entrySet()) {
				synchronized (ownerEntry.getValue()) {
					ownersCopy.put(ownerEntry.getKey(), new LinkedHashSet<>(ownerEntry.getValue()));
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
	 * Toggles protected lock state for the storage container at {@code pos} (including double-chest partner).
	 *
	 * @return {@code true} if locked, {@code false} if unlocked, or {@code null} if not a valid storage container.
	 */
	public synchronized Boolean toggleContainer(ServerWorld world, ServerPlayerEntity player, BlockPos pos) {
		if (world == null || player == null || pos == null) return null;
		String dim = dimKey(world);
		UUID owner = player.getUuid();
		BlockEntity be = world.getBlockEntity(pos);
		if (!MinionInventoryStorageHelper.isAllowedStorageBlockEntity(world, pos, be)) {
			Map<UUID, Set<BlockPos>> dimMap = this.lockedByDim.get(dim);
			Set<BlockPos> existingSet = dimMap != null ? dimMap.get(owner) : null;
			if (existingSet != null && existingSet.remove(pos.toImmutable())) {
				markDirty();
				syncToPlayer(player);
				return false;
			}
			return null;
		}
		Map<UUID, Set<BlockPos>> dimMap = this.lockedByDim.computeIfAbsent(dim, k -> new ConcurrentHashMap<>());
		Set<BlockPos> set = dimMap.computeIfAbsent(owner, k -> Collections.synchronizedSet(new LinkedHashSet<>()));

		List<BlockPos> targets = resolveContainerPositions(world, pos);
		boolean currentlyLocked = false;
		for (BlockPos p : targets) {
			if (set.contains(p)) {
				currentlyLocked = true;
				break;
			}
		}
		if (currentlyLocked) {
			for (BlockPos p : targets) {
				set.remove(p);
			}
		} else {
			set.addAll(targets);
		}
		markDirty();
		syncToPlayer(player);
		return !currentlyLocked;
	}

	/**
	 * Removes stale lock entries whenever a block is broken or destroyed.
	 */
	public synchronized void onBlockBroken(ServerWorld world, BlockPos pos) {
		if (world == null || pos == null) return;
		String dim = dimKey(world);
		Map<UUID, Set<BlockPos>> dimMap = this.lockedByDim.get(dim);
		if (dimMap == null || dimMap.isEmpty()) return;

		boolean changed = false;
		BlockPos imm = pos.toImmutable();
		for (Map.Entry<UUID, Set<BlockPos>> entry : dimMap.entrySet()) {
			synchronized (entry.getValue()) {
				if (entry.getValue().remove(imm)) {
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

	public synchronized boolean isPositionProtected(World world, BlockPos pos) {
		if (world == null || pos == null) return false;
		String dim = dimKey(world);
		Map<UUID, Set<BlockPos>> dimMap = this.lockedByDim.get(dim);
		if (dimMap == null || dimMap.isEmpty()) return false;
		List<BlockPos> candidates = resolveContainerPositions(world, pos);
		for (Set<BlockPos> set : dimMap.values()) {
			for (BlockPos candidate : candidates) {
				if (set.contains(candidate)) {
					return true;
				}
			}
		}
		return false;
	}

	public synchronized List<BlockPos> getLockedPositionsForPlayer(World world, UUID ownerUuid) {
		if (world == null || ownerUuid == null) return List.of();
		String dim = dimKey(world);
		Map<UUID, Set<BlockPos>> dimMap = this.lockedByDim.get(dim);
		if (dimMap == null) return List.of();
		Set<BlockPos> set = dimMap.get(ownerUuid);
		if (set == null || set.isEmpty()) return List.of();

		// Prune stale positions whose block entities were destroyed while unloaded or via non-player events
		if (world instanceof ServerWorld serverWorld) {
			boolean pruned = false;
			synchronized (set) {
				var it = set.iterator();
				while (it.hasNext()) {
					BlockPos p = it.next();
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
		synchronized (set) {
			return new ArrayList<>(set);
		}
	}

	public void syncToPlayer(ServerPlayerEntity player) {
		if (player == null) return;
		List<BlockPos> positions = getLockedPositionsForPlayer(player.getWorld(), player.getUuid());
		ServerPlayNetworking.send(player, new SyncProtectedStoragePayload(positions));
	}

	public static class ProtectedStorageState extends PersistentState {
		public static final String KEY = "sovereign_protected_storage";
		final Map<String, Map<UUID, Set<BlockPos>>> data = new ConcurrentHashMap<>();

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
				Map<UUID, Set<BlockPos>> ownerMap = new ConcurrentHashMap<>();
				for (String uuidStr : players.getKeys()) {
					try {
						UUID uuid = UUID.fromString(uuidStr);
						NbtList list = players.getList(uuidStr, NbtElement.COMPOUND_TYPE);
						Set<BlockPos> set = Collections.synchronizedSet(new LinkedHashSet<>());
						for (int i = 0; i < list.size(); i++) {
							NbtCompound c = list.getCompound(i);
							set.add(new BlockPos(c.getInt("x"), c.getInt("y"), c.getInt("z")));
						}
						ownerMap.put(uuid, set);
					} catch (Exception ignored) {}
				}
				state.data.put(dim, ownerMap);
			}
			return state;
		}

		@Override
		public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
			NbtCompound dims = new NbtCompound();
			for (Map.Entry<String, Map<UUID, Set<BlockPos>>> dimEntry : this.data.entrySet()) {
				NbtCompound players = new NbtCompound();
				for (Map.Entry<UUID, Set<BlockPos>> ownerEntry : dimEntry.getValue().entrySet()) {
					NbtList list = new NbtList();
					synchronized (ownerEntry.getValue()) {
						for (BlockPos p : ownerEntry.getValue()) {
							NbtCompound c = new NbtCompound();
							c.putInt("x", p.getX());
							c.putInt("y", p.getY());
							c.putInt("z", p.getZ());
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
