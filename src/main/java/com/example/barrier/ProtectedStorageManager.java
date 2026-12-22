package com.example.barrier;

import com.example.entity.ai.logistics.MinionInventoryStorageHelper;
import com.example.entity.ai.logistics.ModStorageCompat;
import com.example.network.SyncProtectedStoragePayload;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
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
import net.minecraft.inventory.Inventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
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

	public record ToggleDrainResult(boolean eligible, boolean enabled) {}

	private static final ProtectedStorageManager INSTANCE = new ProtectedStorageManager();
	public static final int MAX_FILTER_ITEMS_PER_CONTAINER = 256;

	/** Map of dimensionId -> (ownerUuid -> Map<BlockPos, StorageAccessMode>) */
	private final Map<String, Map<UUID, Map<BlockPos, StorageAccessMode>>> modesByDim = new ConcurrentHashMap<>();
	/** Map of dimensionId -> (ownerUuid -> Map<BlockPos, Set<Identifier>>) */
	private final Map<String, Map<UUID, Map<BlockPos, Set<Identifier>>>> filtersByDim = new ConcurrentHashMap<>();
	/** Map of dimensionId -> (ownerUuid -> Set<BlockPos>) for containers marked Drain on Organize */
	private final Map<String, Map<UUID, Set<BlockPos>>> drainByDim = new ConcurrentHashMap<>();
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
		this.filtersByDim.clear();
		this.drainByDim.clear();
		if (state == null) return;
		for (Map.Entry<String, Map<UUID, Map<BlockPos, StorageAccessMode>>> dimEntry : state.data.entrySet()) {
			Map<UUID, Map<BlockPos, StorageAccessMode>> owners = new ConcurrentHashMap<>();
			for (Map.Entry<UUID, Map<BlockPos, StorageAccessMode>> ownerEntry : dimEntry.getValue().entrySet()) {
				owners.put(ownerEntry.getKey(), Collections.synchronizedMap(new LinkedHashMap<>(ownerEntry.getValue())));
			}
			this.modesByDim.put(dimEntry.getKey(), owners);
		}
		for (Map.Entry<String, Map<UUID, Map<BlockPos, Set<Identifier>>>> dimEntry : state.filterData.entrySet()) {
			Map<UUID, Map<BlockPos, Set<Identifier>>> owners = new ConcurrentHashMap<>();
			for (Map.Entry<UUID, Map<BlockPos, Set<Identifier>>> ownerEntry : dimEntry.getValue().entrySet()) {
				Map<BlockPos, Set<Identifier>> posFilters = Collections.synchronizedMap(new LinkedHashMap<>());
				for (Map.Entry<BlockPos, Set<Identifier>> posEntry : ownerEntry.getValue().entrySet()) {
					if (posEntry.getValue() != null && !posEntry.getValue().isEmpty()) {
						posFilters.put(posEntry.getKey().toImmutable(), new LinkedHashSet<>(posEntry.getValue()));
					}
				}
				if (!posFilters.isEmpty()) {
					owners.put(ownerEntry.getKey(), posFilters);
				}
			}
			if (!owners.isEmpty()) {
				this.filtersByDim.put(dimEntry.getKey(), owners);
			}
		}
		for (Map.Entry<String, Map<UUID, Set<BlockPos>>> dimEntry : state.drainData.entrySet()) {
			Map<UUID, Set<BlockPos>> owners = new ConcurrentHashMap<>();
			for (Map.Entry<UUID, Set<BlockPos>> ownerEntry : dimEntry.getValue().entrySet()) {
				if (ownerEntry.getValue() != null && !ownerEntry.getValue().isEmpty()) {
					Set<BlockPos> posSet = Collections.synchronizedSet(new LinkedHashSet<>());
					for (BlockPos p : ownerEntry.getValue()) {
						if (p != null) posSet.add(p.toImmutable());
					}
					if (!posSet.isEmpty()) {
						owners.put(ownerEntry.getKey(), posSet);
					}
				}
			}
			if (!owners.isEmpty()) {
				this.drainByDim.put(dimEntry.getKey(), owners);
			}
		}
	}

	public synchronized void markDirty() {
		com.example.entity.ai.logistics.MinionInventoryStorageHelper.invalidateStorageCache();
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
		this.persistentState.filterData.clear();
		for (Map.Entry<String, Map<UUID, Map<BlockPos, Set<Identifier>>>> dimEntry : this.filtersByDim.entrySet()) {
			Map<UUID, Map<BlockPos, Set<Identifier>>> ownersCopy = new ConcurrentHashMap<>();
			for (Map.Entry<UUID, Map<BlockPos, Set<Identifier>>> ownerEntry : dimEntry.getValue().entrySet()) {
				synchronized (ownerEntry.getValue()) {
					Map<BlockPos, Set<Identifier>> posCopy = new LinkedHashMap<>();
					for (Map.Entry<BlockPos, Set<Identifier>> posEntry : ownerEntry.getValue().entrySet()) {
						if (posEntry.getValue() != null && !posEntry.getValue().isEmpty()) {
							posCopy.put(posEntry.getKey().toImmutable(), new LinkedHashSet<>(posEntry.getValue()));
						}
					}
					if (!posCopy.isEmpty()) {
						ownersCopy.put(ownerEntry.getKey(), posCopy);
					}
				}
			}
			if (!ownersCopy.isEmpty()) {
				this.persistentState.filterData.put(dimEntry.getKey(), ownersCopy);
			}
		}
		this.persistentState.drainData.clear();
		for (Map.Entry<String, Map<UUID, Set<BlockPos>>> dimEntry : this.drainByDim.entrySet()) {
			Map<UUID, Set<BlockPos>> ownersCopy = new ConcurrentHashMap<>();
			for (Map.Entry<UUID, Set<BlockPos>> ownerEntry : dimEntry.getValue().entrySet()) {
				synchronized (ownerEntry.getValue()) {
					if (!ownerEntry.getValue().isEmpty()) {
						ownersCopy.put(ownerEntry.getKey(), new LinkedHashSet<>(ownerEntry.getValue()));
					}
				}
			}
			if (!ownersCopy.isEmpty()) {
				this.persistentState.drainData.put(dimEntry.getKey(), ownersCopy);
			}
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
		return applyOrCycleContainerMode(world, player, pos, -1);
	}

	/**
	 * When {@code targetModeOrdinal < 0}, cycles {@code OPEN -> TAKE_ONLY -> LOCKED -> OPEN}.
	 * When {@code targetModeOrdinal} matches {@code TAKE_ONLY} or {@code LOCKED}, toggles that mode directly with {@code OPEN}.
	 */
	public synchronized StorageAccessMode applyOrCycleContainerMode(
		ServerWorld world,
		ServerPlayerEntity player,
		BlockPos pos,
		int targetModeOrdinal
	) {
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
			StorageAccessMode next;
			if (targetModeOrdinal == StorageAccessMode.OPEN.ordinal()) {
				next = StorageAccessMode.OPEN;
			} else if (targetModeOrdinal == StorageAccessMode.TAKE_ONLY.ordinal()) {
				next = (current == StorageAccessMode.TAKE_ONLY) ? StorageAccessMode.OPEN : StorageAccessMode.TAKE_ONLY;
			} else if (targetModeOrdinal == StorageAccessMode.LOCKED.ordinal()) {
				next = (current == StorageAccessMode.LOCKED) ? StorageAccessMode.OPEN : StorageAccessMode.LOCKED;
			} else {
				next = current.next();
			}
			if (next == StorageAccessMode.OPEN) {
				for (BlockPos p : targets) {
					ownerMap.remove(p);
				}
			} else {
				for (BlockPos p : targets) {
					ownerMap.put(p, next);
				}
			}
			if (next == StorageAccessMode.LOCKED) {
				clearDrainPositionsForOwner(dim, owner, targets);
			}
			markDirty();
			syncToPlayer(player);
			return next;
		}
	}

	private void clearDrainPositionsForOwner(String dim, UUID owner, List<BlockPos> targets) {
		if (dim == null || owner == null || targets == null || targets.isEmpty()) return;
		Map<UUID, Set<BlockPos>> drainDimMap = this.drainByDim.get(dim);
		Set<BlockPos> drainSet = drainDimMap != null ? drainDimMap.get(owner) : null;
		if (drainSet != null) {
			synchronized (drainSet) {
				for (BlockPos p : targets) {
					drainSet.remove(p);
				}
			}
		}
	}

	/**
	 * Toggles the per-container Organize Drain flag on {@code pos} (and paired double-chest half).
	 * Drain is allowed on {@link StorageAccessMode#TAKE_ONLY} and {@link StorageAccessMode#OPEN}
	 * (unfiltered or filtered) containers—including Shulker Boxes—excluding {@link StorageAccessMode#LOCKED}.
	 * Returns {@code null} if {@code pos} is not a valid storage container.
	 */
	public synchronized ToggleDrainResult toggleContainerDrain(
		ServerWorld world,
		ServerPlayerEntity player,
		BlockPos pos
	) {
		if (world == null || player == null || pos == null) return null;
		String dim = dimKey(world);
		UUID owner = player.getUuid();
		BlockEntity be = world.getBlockEntity(pos);
		if (!MinionInventoryStorageHelper.isAllowedStorageBlockEntity(world, pos, be)) {
			Map<UUID, Set<BlockPos>> dimMap = this.drainByDim.get(dim);
			Set<BlockPos> existingSet = dimMap != null ? dimMap.get(owner) : null;
			if (existingSet != null) {
				boolean removed;
				synchronized (existingSet) {
					removed = existingSet.remove(pos.toImmutable());
				}
				if (removed) {
					markDirty();
					syncToPlayer(player);
				}
			}
			return null;
		}
		List<BlockPos> targets = resolveContainerPositions(world, pos);
		if (!isDrainEligible(world, pos)) {
			clearDrainPositionsForOwner(dim, owner, targets);
			markDirty();
			syncToPlayer(player);
			return new ToggleDrainResult(false, false);
		}

		Map<UUID, Set<BlockPos>> dimMap = this.drainByDim.computeIfAbsent(dim, k -> new ConcurrentHashMap<>());
		Set<BlockPos> ownerSet = dimMap.computeIfAbsent(owner, k -> Collections.synchronizedSet(new LinkedHashSet<>()));
		boolean currentlyEnabled = false;
		synchronized (ownerSet) {
			for (BlockPos p : targets) {
				if (ownerSet.contains(p)) {
					currentlyEnabled = true;
					break;
				}
			}
			boolean nextEnabled = !currentlyEnabled;
			if (nextEnabled) {
				for (BlockPos p : targets) {
					ownerSet.add(p.toImmutable());
				}
			} else {
				for (BlockPos p : targets) {
					ownerSet.remove(p);
				}
			}
			markDirty();
			syncToPlayer(player);
			return new ToggleDrainResult(true, nextEnabled);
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
	 * Sets (or clears when empty) the allowed-item filter for {@code pos} and any paired double-chest partner.
	 * <p>
	 * When a non-empty allowlist is applied, the player's own {@code LOCKED} or {@code TAKE_ONLY} access mode
	 * on that container (and paired double-chest half) is automatically switched to {@link StorageAccessMode#OPEN}
	 * so minions can immediately store the allowed items. Any existing Drain flag is preserved on filtered
	 * containers. Clearing a filter (empty list) preserves any existing lock/take-only/drain state, and toggling
	 * {@code LOCKED}/{@code TAKE_ONLY} later preserves the saved filter.
	 *
	 * @return The sanitized set of allowed item IDs, or {@code null} if {@code pos} is not a valid container.
	 */
	public synchronized List<Identifier> setContainerItemFilter(
		ServerWorld world,
		ServerPlayerEntity player,
		BlockPos pos,
		List<Identifier> rawAllowedItems
	) {
		if (world == null || player == null || pos == null) return null;
		String dim = dimKey(world);
		UUID owner = player.getUuid();
		BlockEntity be = world.getBlockEntity(pos);
		if (!MinionInventoryStorageHelper.isAllowedStorageBlockEntity(world, pos, be)) {
			Map<UUID, Map<BlockPos, Set<Identifier>>> dimMap = this.filtersByDim.get(dim);
			Map<BlockPos, Set<Identifier>> existingMap = dimMap != null ? dimMap.get(owner) : null;
			if (existingMap != null && existingMap.remove(pos.toImmutable()) != null) {
				markDirty();
				syncToPlayer(player);
			}
			return null;
		}

		Set<Identifier> sanitized = new LinkedHashSet<>();
		if (rawAllowedItems != null) {
			for (Identifier id : rawAllowedItems) {
				if (id == null) continue;
				if ("minecraft".equals(id.getNamespace()) && "air".equals(id.getPath())) continue;
				if (Registries.ITEM.containsId(id)) {
					Item item = Registries.ITEM.get(id);
					if (item == Items.AIR) continue;
				}
				sanitized.add(id);
				if (sanitized.size() >= MAX_FILTER_ITEMS_PER_CONTAINER) {
					break;
				}
			}
		}

		List<BlockPos> targets = resolveContainerPositions(world, pos);
		Map<UUID, Map<BlockPos, Set<Identifier>>> dimMap = this.filtersByDim.computeIfAbsent(dim, k -> new ConcurrentHashMap<>());
		Map<BlockPos, Set<Identifier>> ownerMap = dimMap.computeIfAbsent(owner, k -> Collections.synchronizedMap(new LinkedHashMap<>()));
		synchronized (ownerMap) {
			if (sanitized.isEmpty()) {
				for (BlockPos p : targets) {
					ownerMap.remove(p);
				}
			} else {
				for (BlockPos p : targets) {
					ownerMap.put(p, new LinkedHashSet<>(sanitized));
				}
			}
		}

		if (!sanitized.isEmpty()) {
			Map<UUID, Map<BlockPos, StorageAccessMode>> modeDimMap = this.modesByDim.get(dim);
			Map<BlockPos, StorageAccessMode> modeOwnerMap = modeDimMap != null ? modeDimMap.get(owner) : null;
			if (modeOwnerMap != null) {
				synchronized (modeOwnerMap) {
					for (BlockPos p : targets) {
						modeOwnerMap.remove(p);
					}
				}
			}
		}

		markDirty();
		syncToPlayer(player);
		return List.copyOf(sanitized);
	}

	/**
	 * Reads the authoritative server-side unique item IDs currently inside the container at {@code pos}
	 * (supporting both halves of Double Chests and Fabric Transfer API modded storage, even on {@code LOCKED} chests)
	 * without modifying or saving any filter or access state.
	 *
	 * @return Unique item IDs found, empty list if empty, or {@code null} if not a valid storage container.
	 */
	public synchronized List<Identifier> readContainerContents(ServerWorld world, BlockPos pos) {
		if (world == null || pos == null) return null;
		BlockEntity be = world.getBlockEntity(pos);
		if (!MinionInventoryStorageHelper.isAllowedStorageBlockEntity(world, pos, be)) {
			return null;
		}
		Set<Identifier> found = new LinkedHashSet<>();
		Inventory vanillaInv = MinionInventoryStorageHelper.getRawVanillaContainerInventory(world, pos);
		if (vanillaInv != null) {
			for (int i = 0; i < vanillaInv.size(); i++) {
				ItemStack stack = vanillaInv.getStack(i);
				if (stack != null && !stack.isEmpty() && stack.getItem() != Items.AIR) {
					found.add(Registries.ITEM.getId(stack.getItem()));
					if (found.size() >= MAX_FILTER_ITEMS_PER_CONTAINER) {
						break;
					}
				}
			}
		} else if (ModStorageCompat.isModdedStorage(world, pos, be)) {
			Map<Item, Integer> moddedCounts = new LinkedHashMap<>();
			ModStorageCompat.countItemsInStorage(world, pos, moddedCounts);
			for (Map.Entry<Item, Integer> e : moddedCounts.entrySet()) {
				if (e.getKey() != null && e.getKey() != Items.AIR && e.getValue() != null && e.getValue() > 0) {
					found.add(Registries.ITEM.getId(e.getKey()));
					if (found.size() >= MAX_FILTER_ITEMS_PER_CONTAINER) {
						break;
					}
				}
			}
		}
		return new ArrayList<>(found);
	}

	/**
	 * Reads the authoritative server-side contents of the container at {@code pos} and immediately saves
	 * them as the container's allowlist (unless empty).
	 *
	 * @return Matched item IDs, empty list if container is empty, or {@code null} if not a valid container.
	 */
	public synchronized List<Identifier> matchContainerContents(ServerWorld world, ServerPlayerEntity player, BlockPos pos) {
		if (world == null || player == null || pos == null) return null;
		List<Identifier> found = readContainerContents(world, pos);
		if (found == null) return null;
		if (found.isEmpty()) {
			return List.of();
		}
		return setContainerItemFilter(world, player, pos, found);
	}

	/**
	 * Removes stale entries whenever a block is broken or destroyed.
	 */
	public synchronized void onBlockBroken(ServerWorld world, BlockPos pos) {
		if (world == null || pos == null) return;
		String dim = dimKey(world);
		boolean changed = false;
		Set<UUID> notifyOwners = new LinkedHashSet<>();
		BlockPos imm = pos.toImmutable();

		Map<UUID, Map<BlockPos, StorageAccessMode>> dimMap = this.modesByDim.get(dim);
		if (dimMap != null && !dimMap.isEmpty()) {
			for (Map.Entry<UUID, Map<BlockPos, StorageAccessMode>> entry : dimMap.entrySet()) {
				synchronized (entry.getValue()) {
					if (entry.getValue().remove(imm) != null) {
						changed = true;
						notifyOwners.add(entry.getKey());
					}
				}
			}
		}

		Map<UUID, Map<BlockPos, Set<Identifier>>> filterDimMap = this.filtersByDim.get(dim);
		if (filterDimMap != null && !filterDimMap.isEmpty()) {
			for (Map.Entry<UUID, Map<BlockPos, Set<Identifier>>> entry : filterDimMap.entrySet()) {
				synchronized (entry.getValue()) {
					if (entry.getValue().remove(imm) != null) {
						changed = true;
						notifyOwners.add(entry.getKey());
					}
				}
			}
		}

		Map<UUID, Set<BlockPos>> drainDimMap = this.drainByDim.get(dim);
		if (drainDimMap != null && !drainDimMap.isEmpty()) {
			for (Map.Entry<UUID, Set<BlockPos>> entry : drainDimMap.entrySet()) {
				synchronized (entry.getValue()) {
					if (entry.getValue().remove(imm)) {
						changed = true;
						notifyOwners.add(entry.getKey());
					}
				}
			}
		}

		if (changed) {
			markDirty();
			if (world.getServer() != null) {
				for (UUID ownerId : notifyOwners) {
					ServerPlayerEntity owner = world.getServer().getPlayerManager().getPlayer(ownerId);
					if (owner != null) {
						syncToPlayer(owner);
					}
				}
			}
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

	/**
	 * Returns all allowed item IDs configured for {@code pos} across all owners (unioned across paired double-chest halves).
	 * An empty set means no item filter is configured ("Allow Any").
	 */
	public synchronized Set<Identifier> getAllowedItems(World world, BlockPos pos) {
		return getAllowedItems(world, pos, null);
	}

	/**
	 * Returns allowed item IDs configured for {@code pos} (unioned across paired double-chest halves).
	 * When {@code ownerUuid} is non-null, returns only that owner's filter entries; when {@code null},
	 * merges filters across all owners.
	 */
	public synchronized Set<Identifier> getAllowedItems(World world, BlockPos pos, UUID ownerUuid) {
		if (world == null || pos == null) return Set.of();
		String dim = dimKey(world);
		Map<UUID, Map<BlockPos, Set<Identifier>>> dimMap = this.filtersByDim.get(dim);
		if (dimMap == null || dimMap.isEmpty()) return Set.of();

		List<BlockPos> candidates = resolveContainerPositions(world, pos);
		Set<Identifier> merged = new LinkedHashSet<>();
		if (ownerUuid != null) {
			Map<BlockPos, Set<Identifier>> ownerMap = dimMap.get(ownerUuid);
			if (ownerMap != null) {
				synchronized (ownerMap) {
					for (BlockPos candidate : candidates) {
						Set<Identifier> configured = ownerMap.get(candidate);
						if (configured != null && !configured.isEmpty()) {
							merged.addAll(configured);
						}
					}
				}
			}
		} else {
			for (Map<BlockPos, Set<Identifier>> ownerMap : dimMap.values()) {
				synchronized (ownerMap) {
					for (BlockPos candidate : candidates) {
						Set<Identifier> configured = ownerMap.get(candidate);
						if (configured != null && !configured.isEmpty()) {
							merged.addAll(configured);
						}
					}
				}
			}
		}
		return merged.isEmpty() ? Set.of() : Collections.unmodifiableSet(merged);
	}

	/**
	 * Returns true if any owner <em>other</em> than {@code ownerUuid} has configured a non-empty item filter
	 * on {@code pos} (or its paired double-chest partner).
	 */
	public synchronized boolean hasItemFilterForOtherOwner(World world, BlockPos pos, UUID ownerUuid) {
		if (world == null || pos == null || ownerUuid == null) return false;
		String dim = dimKey(world);
		Map<UUID, Map<BlockPos, Set<Identifier>>> dimMap = this.filtersByDim.get(dim);
		if (dimMap == null || dimMap.isEmpty()) return false;

		List<BlockPos> candidates = resolveContainerPositions(world, pos);
		for (Map.Entry<UUID, Map<BlockPos, Set<Identifier>>> entry : dimMap.entrySet()) {
			if (ownerUuid.equals(entry.getKey())) continue;
			Map<BlockPos, Set<Identifier>> ownerMap = entry.getValue();
			if (ownerMap == null) continue;
			synchronized (ownerMap) {
				for (BlockPos candidate : candidates) {
					Set<Identifier> configured = ownerMap.get(candidate);
					if (configured != null && !configured.isEmpty()) {
						return true;
					}
				}
			}
		}
		return false;
	}

	public boolean hasItemFilter(World world, BlockPos pos) {
		return !getAllowedItems(world, pos).isEmpty();
	}

	public boolean hasItemFilter(World world, BlockPos pos, UUID ownerUuid) {
		return !getAllowedItems(world, pos, ownerUuid).isEmpty();
	}

	/**
	 * Returns true if minions are allowed to store {@code item} inside the container at {@code pos}:
	 * requires {@link StorageAccessMode#OPEN} and either no item filter or {@code item}'s registry ID in the allowlist.
	 */
	public boolean canStoreItem(World world, BlockPos pos, Item item) {
		return canStoreItem(world, pos, item, null);
	}

	/**
	 * Owner-aware variant of {@link #canStoreItem(World, BlockPos, Item)}:
	 * enforces global {@code LOCKED}/{@code TAKE_ONLY} modes, uses only {@code ownerUuid}'s own filter when present,
	 * and refuses dumping into a container filtered exclusively by another owner.
	 */
	public boolean canStoreItem(World world, BlockPos pos, Item item, UUID ownerUuid) {
		if (!canStore(world, pos)) {
			return false;
		}
		Set<Identifier> allowed = getAllowedItems(world, pos, ownerUuid);
		if (allowed.isEmpty()) {
			return ownerUuid == null || !hasItemFilterForOtherOwner(world, pos, ownerUuid);
		}
		if (item == null || item == Items.AIR) {
			return false;
		}
		return allowed.contains(Registries.ITEM.getId(item));
	}

	/**
	 * Returns true if {@code pos} is either non-storable ({@code LOCKED} or {@code TAKE_ONLY}) OR has an active
	 * item filter, so autonomous minion chest deployment must never fuse onto it into a double chest.
	 */
	public boolean isRestrictedForAutoMerge(World world, BlockPos pos) {
		return !canStore(world, pos) || hasItemFilter(world, pos);
	}

	/**
	 * Returns true if {@code pos} may be marked as Drain during Organize
	 * ({@link StorageAccessMode#TAKE_ONLY} or {@link StorageAccessMode#OPEN}, unfiltered or filtered,
	 * including Shulker Boxes; excludes {@link StorageAccessMode#LOCKED}).
	 */
	public boolean isDrainEligible(World world, BlockPos pos) {
		if (world == null || pos == null) return false;
		if (getAccessMode(world, pos) == StorageAccessMode.LOCKED) return false;
		if (world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) {
			if (world.getBlockState(pos).getBlock() instanceof net.minecraft.block.ComposterBlock) {
				return false;
			}
			BlockEntity be = world.getBlockEntity(pos);
			if (world instanceof ServerWorld serverWorld) {
				if (!MinionInventoryStorageHelper.isAllowedStorageBlockEntity(serverWorld, pos, be)) {
					return false;
				}
			} else if (be == null
				|| (!MinionInventoryStorageHelper.isAllowedVanillaStorage(be)
					&& !com.example.entity.ai.logistics.ModStorageCompat.isModdedStorage(world, pos, be))) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Returns true if {@code pos} (or its paired double-chest half) has Drain enabled by any owner and is currently eligible.
	 */
	public synchronized boolean isDrainEnabled(World world, BlockPos pos) {
		return isDrainEnabled(world, pos, null);
	}

	/**
	 * Owner-scoped Drain check: when {@code ownerUuid} is non-null, returns true only if {@code ownerUuid}
	 * marked {@code pos} (or its paired double-chest half) as Drain and the container is currently eligible.
	 */
	public synchronized boolean isDrainEnabled(World world, BlockPos pos, UUID ownerUuid) {
		if (!isDrainEligible(world, pos)) return false;
		String dim = dimKey(world);
		Map<UUID, Set<BlockPos>> dimMap = this.drainByDim.get(dim);
		if (dimMap == null || dimMap.isEmpty()) return false;
		List<BlockPos> candidates = resolveContainerPositions(world, pos);
		if (ownerUuid != null) {
			Set<BlockPos> ownerSet = dimMap.get(ownerUuid);
			if (ownerSet != null) {
				synchronized (ownerSet) {
					for (BlockPos candidate : candidates) {
						if (ownerSet.contains(candidate)) {
							return true;
						}
					}
				}
			}
			return false;
		}
		for (Set<BlockPos> ownerSet : dimMap.values()) {
			synchronized (ownerSet) {
				for (BlockPos candidate : candidates) {
					if (ownerSet.contains(candidate)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/**
	 * Returns all Drain-enabled positions configured by {@code ownerUuid} in {@code world},
	 * pruning stale entries in loaded chunks or entries that became ineligible (e.g. locked).
	 */
	public synchronized List<BlockPos> getDrainPositionsForPlayer(World world, UUID ownerUuid) {
		if (world == null || ownerUuid == null) return List.of();
		String dim = dimKey(world);
		Map<UUID, Set<BlockPos>> dimMap = this.drainByDim.get(dim);
		if (dimMap == null) return List.of();
		Set<BlockPos> ownerSet = dimMap.get(ownerUuid);
		if (ownerSet == null || ownerSet.isEmpty()) return List.of();

		if (world instanceof ServerWorld serverWorld) {
			boolean pruned = false;
			synchronized (ownerSet) {
				var it = ownerSet.iterator();
				while (it.hasNext()) {
					BlockPos p = it.next();
					if (p == null) {
						it.remove();
						pruned = true;
						continue;
					}
					if (!isDrainEligible(serverWorld, p)) {
						it.remove();
						pruned = true;
						continue;
					}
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
		synchronized (ownerSet) {
			for (BlockPos p : ownerSet) {
				if (p != null && isDrainEligible(world, p)) {
					result.add(p);
				}
			}
		}
		return result;
	}

	public synchronized List<SyncProtectedStoragePayload.FilterEntry> getItemFiltersForPlayer(World world, UUID ownerUuid) {
		if (world == null || ownerUuid == null) return List.of();
		String dim = dimKey(world);
		Map<UUID, Map<BlockPos, Set<Identifier>>> dimMap = this.filtersByDim.get(dim);
		if (dimMap == null) return List.of();
		Map<BlockPos, Set<Identifier>> ownerMap = dimMap.get(ownerUuid);
		if (ownerMap == null || ownerMap.isEmpty()) return List.of();

		if (world instanceof ServerWorld serverWorld) {
			boolean pruned = false;
			synchronized (ownerMap) {
				var it = ownerMap.entrySet().iterator();
				while (it.hasNext()) {
					Map.Entry<BlockPos, Set<Identifier>> entry = it.next();
					BlockPos p = entry.getKey();
					if (entry.getValue() == null || entry.getValue().isEmpty()) {
						it.remove();
						pruned = true;
						continue;
					}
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

		List<SyncProtectedStoragePayload.FilterEntry> result = new ArrayList<>();
		synchronized (ownerMap) {
			for (Map.Entry<BlockPos, Set<Identifier>> entry : ownerMap.entrySet()) {
				if (entry.getValue() != null && !entry.getValue().isEmpty()) {
					result.add(new SyncProtectedStoragePayload.FilterEntry(entry.getKey(), List.copyOf(entry.getValue())));
				}
			}
		}
		return result;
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
		List<SyncProtectedStoragePayload.FilterEntry> itemFilters = getItemFiltersForPlayer(player.getWorld(), player.getUuid());
		List<BlockPos> drainPositions = getDrainPositionsForPlayer(player.getWorld(), player.getUuid());
		ServerPlayNetworking.send(player, new SyncProtectedStoragePayload(lockedPositions, takeOnlyPositions, itemFilters, drainPositions));
	}

	public static class ProtectedStorageState extends PersistentState {
		public static final String KEY = "sovereign_protected_storage";
		final Map<String, Map<UUID, Map<BlockPos, StorageAccessMode>>> data = new ConcurrentHashMap<>();
		final Map<String, Map<UUID, Map<BlockPos, Set<Identifier>>>> filterData = new ConcurrentHashMap<>();
		final Map<String, Map<UUID, Set<BlockPos>>> drainData = new ConcurrentHashMap<>();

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

			NbtCompound filterDims = nbt.getCompound("Filters");
			for (String dim : filterDims.getKeys()) {
				NbtCompound players = filterDims.getCompound(dim);
				Map<UUID, Map<BlockPos, Set<Identifier>>> ownerMap = new ConcurrentHashMap<>();
				for (String uuidStr : players.getKeys()) {
					try {
						UUID uuid = UUID.fromString(uuidStr);
						NbtList list = players.getList(uuidStr, NbtElement.COMPOUND_TYPE);
						Map<BlockPos, Set<Identifier>> posFilters = Collections.synchronizedMap(new LinkedHashMap<>());
						for (int i = 0; i < list.size(); i++) {
							NbtCompound c = list.getCompound(i);
							BlockPos pos = new BlockPos(c.getInt("x"), c.getInt("y"), c.getInt("z"));
							NbtList itemList = c.getList("items", NbtElement.STRING_TYPE);
							Set<Identifier> items = new LinkedHashSet<>();
							for (int j = 0; j < itemList.size(); j++) {
								Identifier id = Identifier.tryParse(itemList.getString(j));
								if (id != null && !("minecraft".equals(id.getNamespace()) && "air".equals(id.getPath()))) {
									items.add(id);
									if (items.size() >= MAX_FILTER_ITEMS_PER_CONTAINER) {
										break;
									}
								}
							}
							if (!items.isEmpty()) {
								posFilters.put(pos, items);
							}
						}
						if (!posFilters.isEmpty()) {
							ownerMap.put(uuid, posFilters);
						}
					} catch (Exception ignored) {}
				}
				if (!ownerMap.isEmpty()) {
					state.filterData.put(dim, ownerMap);
				}
			}
			if (nbt.contains("Drains", NbtElement.COMPOUND_TYPE)) {
				NbtCompound drainDims = nbt.getCompound("Drains");
				for (String dim : drainDims.getKeys()) {
					NbtCompound players = drainDims.getCompound(dim);
					Map<UUID, Set<BlockPos>> ownerMap = new ConcurrentHashMap<>();
					for (String uuidStr : players.getKeys()) {
						try {
							UUID uuid = UUID.fromString(uuidStr);
							NbtList list = players.getList(uuidStr, NbtElement.COMPOUND_TYPE);
							Set<BlockPos> posSet = Collections.synchronizedSet(new LinkedHashSet<>());
							for (int i = 0; i < list.size(); i++) {
								NbtCompound c = list.getCompound(i);
								posSet.add(new BlockPos(c.getInt("x"), c.getInt("y"), c.getInt("z")));
							}
							if (!posSet.isEmpty()) {
								ownerMap.put(uuid, posSet);
							}
						} catch (Exception ignored) {}
					}
					if (!ownerMap.isEmpty()) {
						state.drainData.put(dim, ownerMap);
					}
				}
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

			NbtCompound filterDims = new NbtCompound();
			for (Map.Entry<String, Map<UUID, Map<BlockPos, Set<Identifier>>>> dimEntry : this.filterData.entrySet()) {
				NbtCompound players = new NbtCompound();
				for (Map.Entry<UUID, Map<BlockPos, Set<Identifier>>> ownerEntry : dimEntry.getValue().entrySet()) {
					NbtList list = new NbtList();
					synchronized (ownerEntry.getValue()) {
						for (Map.Entry<BlockPos, Set<Identifier>> p : ownerEntry.getValue().entrySet()) {
							if (p.getValue() == null || p.getValue().isEmpty()) continue;
							NbtCompound c = new NbtCompound();
							c.putInt("x", p.getKey().getX());
							c.putInt("y", p.getKey().getY());
							c.putInt("z", p.getKey().getZ());
							NbtList itemList = new NbtList();
							for (Identifier id : p.getValue()) {
								if (id != null) {
									itemList.add(NbtString.of(id.toString()));
								}
							}
							c.put("items", itemList);
							list.add(c);
						}
					}
					if (!list.isEmpty()) {
						players.put(ownerEntry.getKey().toString(), list);
					}
				}
				if (!players.isEmpty()) {
					filterDims.put(dimEntry.getKey(), players);
				}
			}
			nbt.put("Filters", filterDims);

			NbtCompound drainDims = new NbtCompound();
			for (Map.Entry<String, Map<UUID, Set<BlockPos>>> dimEntry : this.drainData.entrySet()) {
				NbtCompound players = new NbtCompound();
				for (Map.Entry<UUID, Set<BlockPos>> ownerEntry : dimEntry.getValue().entrySet()) {
					NbtList list = new NbtList();
					synchronized (ownerEntry.getValue()) {
						for (BlockPos p : ownerEntry.getValue()) {
							if (p == null) continue;
							NbtCompound c = new NbtCompound();
							c.putInt("x", p.getX());
							c.putInt("y", p.getY());
							c.putInt("z", p.getZ());
							list.add(c);
						}
					}
					if (!list.isEmpty()) {
						players.put(ownerEntry.getKey().toString(), list);
					}
				}
				if (!players.isEmpty()) {
					drainDims.put(dimEntry.getKey(), players);
				}
			}
			nbt.put("Drains", drainDims);
			return nbt;
		}
	}
}
