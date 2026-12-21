package com.example.construction;

import com.example.blueprint.BlueprintBlock;
import com.example.blueprint.StructureBlueprint;
import com.example.entity.custom.MinionEntity;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.AbstractCauldronBlock;
import net.minecraft.block.AbstractRailBlock;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.ConnectingBlock;
import net.minecraft.block.BedBlock;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.FenceGateBlock;
import net.minecraft.block.FlowerPotBlock;
import net.minecraft.block.HorizontalConnectingBlock;
import net.minecraft.block.LeavesBlock;
import net.minecraft.block.MultifaceGrowthBlock;
import net.minecraft.block.PointedDripstoneBlock;
import net.minecraft.block.RedstoneWireBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.TripwireBlock;
import net.minecraft.block.WallBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.state.property.Properties;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

/**
 * Represents an active multiblock construction session coordinated by the player.
 * Manages topological task distribution to minion thralls, dependency validation,
 * construction lifecycle status, and completion state.
 */
public class ConstructionSession {

	/**
	 * State of the construction session.
	 */
	public enum SessionStatus {
		ACTIVE,
		PAUSED,
		COMPLETED,
		CANCELLED
	}

	/**
	 * Operational mode of the construction session: erecting a structure or tearing it down.
	 */
	public enum SessionMode {
		BUILD,
		DISMANTLE
	}

	private static final java.util.concurrent.atomic.AtomicLong SEQUENCE_GENERATOR = new java.util.concurrent.atomic.AtomicLong(0L);

	private final UUID id;
	private final long sequenceNumber;
	private final UUID ownerUuid;
	private final RegistryKey<World> dimension;
	private final BlockPos anchorPos;
	private final StructureBlueprint blueprint;
	private final boolean creative;
	private final SessionMode mode;
	private volatile List<ConstructionTask> tasks;
	private volatile Map<BlockPos, List<ConstructionTask>> tasksByWorldPos = Collections.emptyMap();
	private final Set<ConstructionTask> claimedTasks = new java.util.HashSet<>();
	private volatile long taskStateVersion = 0L;
	private boolean useSectorPartitioning = false;
	private Map<Long, List<ConstructionTask>> dismantleColumns = Collections.emptyMap();
	private Map<Long, Integer> dismantleColumnTopIdx = Collections.emptyMap();
	private java.util.NavigableMap<Integer, Integer> uncompletedStructuralByLayer = new java.util.TreeMap<>();
	private java.util.NavigableMap<Integer, java.util.Map<Long, List<ConstructionTask>>> pendingByLayerAndSector = new java.util.TreeMap<>();
	private java.util.NavigableMap<Integer, List<ConstructionTask>> structuralTasksByLayer = new java.util.TreeMap<>();
	private Map<Long, Integer> uncompletedCountBySector = new java.util.HashMap<>();
	private Map<Long, Integer> claimedCountBySector = new java.util.HashMap<>();
	private Map<net.minecraft.item.Item, Integer> remainingCountByItem = new java.util.HashMap<>();
	private final BlockBox worldBoundingBox;
	private final Set<Identifier> curatedBlockIds;

	/** Minimum task count required before partitioning into internal 16x16 chunk-aligned sectors. */
	public static final int SECTOR_PARTITION_THRESHOLD = 1024;
	/** Soft cap of active minions preferred per 16x16 chunk sector before overflowing to adjacent sectors. */
	public static final int SECTOR_SOFT_MINION_CAP = 5;

	private volatile SessionStatus status = SessionStatus.ACTIVE;
	private volatile boolean pendingRescanOnUnblock = false;
	private int completedCount = 0;
	private final long createdTick;
	private long lastActivityTick;
	private final Set<UUID> participatingMinions = ConcurrentHashMap.newKeySet();
	private final Map<net.minecraft.item.Item, Long> missingResourceExpiryTicks = new ConcurrentHashMap<>();
	private volatile boolean missingResourcesSyncDirty = false;
	private volatile boolean lastBroadcastHadMissingResources = false;
	/** How long a recorded item deficiency remains active before auto-expiring if no worker hits it again. */
	public static final long MISSING_RESOURCE_EXPIRY_TICKS = 400L;
	/** How long builders wait at a resource-stalled blueprint before giving up to roam (30 seconds). */
	public static final long RESOURCE_WAIT_BEFORE_ROAM_TICKS = 600L;
	private volatile boolean awaitingResources = false;
	private volatile long stallWaitStartTick = -1L;
	private volatile boolean awaitingNoticeSent = false;
	private volatile int lastStallProbeSignature = 0;

	public record MissingResourceSummary(net.minecraft.item.Item item, int remainingCount) {}


	/**
	 * Creates a new ConstructionSession anchored at the specified world coordinate in default BUILD mode.
	 *
	 * @param ownerUuid   UUID of the player who initiated construction.
	 * @param dimension   World dimension key where construction is located.
	 * @param anchorPos   The world origin block position for this structure.
	 * @param blueprint   The structure blueprint to construct.
	 * @param creative    True if free instant placement (creative mode), false for survival inventory constraints.
	 * @param currentTick Current server tick count at session creation.
	 */
	public ConstructionSession(
		UUID ownerUuid,
		RegistryKey<World> dimension,
		BlockPos anchorPos,
		StructureBlueprint blueprint,
		boolean creative,
		long currentTick
	) {
		this(ownerUuid, dimension, anchorPos, blueprint, creative, currentTick, SessionMode.BUILD);
	}

	/**
	 * Creates a new ConstructionSession anchored at the specified world coordinate with an explicit session mode.
	 *
	 * @param ownerUuid   UUID of the player who initiated construction.
	 * @param dimension   World dimension key where construction is located.
	 * @param anchorPos   The world origin block position for this structure.
	 * @param blueprint   The structure blueprint to construct or dismantle.
	 * @param creative    True if free instant placement/breaking, false for survival inventory constraints.
	 * @param currentTick Current server tick count at session creation.
	 * @param mode        The operational mode: BUILD (bottom-up) or DISMANTLE (top-down reverse topological).
	 */
	public ConstructionSession(
		UUID ownerUuid,
		RegistryKey<World> dimension,
		BlockPos anchorPos,
		StructureBlueprint blueprint,
		boolean creative,
		long currentTick,
		SessionMode mode
	) {
		this(ownerUuid, dimension, anchorPos, blueprint, creative, currentTick, mode, null);
	}

	public ConstructionSession(
		UUID ownerUuid,
		RegistryKey<World> dimension,
		BlockPos anchorPos,
		StructureBlueprint blueprint,
		boolean creative,
		long currentTick,
		SessionMode mode,
		World world
	) {
		this(ownerUuid, dimension, anchorPos, blueprint, creative, currentTick, mode, world, Collections.emptySet());
	}

	/**
	 * Creates a new ConstructionSession anchored at the specified world coordinate with an explicit session mode,
	 * world reference for terrain inspection, and an optional curated set of target block identifiers for selective dismantling.
	 *
	 * @param ownerUuid       UUID of the player who initiated construction.
	 * @param dimension       World dimension key where construction is located.
	 * @param anchorPos       The world origin block position for this structure.
	 * @param blueprint       The structure blueprint to construct or dismantle.
	 * @param creative        True if free instant placement/breaking, false for survival inventory constraints.
	 * @param currentTick     Current server tick count at session creation.
	 * @param mode            The operational mode: BUILD (bottom-up) or DISMANTLE (top-down reverse topological).
	 * @param world           Optional server world context for block hardness inspection.
	 * @param curatedBlockIds Optional curated set of block identifiers to dismantle (empty = all non-air blocks).
	 */
	public ConstructionSession(
		UUID ownerUuid,
		RegistryKey<World> dimension,
		BlockPos anchorPos,
		StructureBlueprint blueprint,
		boolean creative,
		long currentTick,
		SessionMode mode,
		World world,
		Set<Identifier> curatedBlockIds
	) {
		this.id = UUID.randomUUID();
		this.sequenceNumber = SEQUENCE_GENERATOR.incrementAndGet();
		this.ownerUuid = Objects.requireNonNull(ownerUuid, "ownerUuid cannot be null");
		this.dimension = Objects.requireNonNull(dimension, "dimension cannot be null");
		this.anchorPos = Objects.requireNonNull(anchorPos, "anchorPos cannot be null").toImmutable();
		this.blueprint = Objects.requireNonNull(blueprint, "blueprint cannot be null");
		this.creative = creative;
		this.createdTick = currentTick;
		this.lastActivityTick = currentTick;
		this.mode = mode != null ? mode : SessionMode.BUILD;
		this.curatedBlockIds = (curatedBlockIds != null && !curatedBlockIds.isEmpty())
			? Collections.unmodifiableSet(new java.util.LinkedHashSet<>(curatedBlockIds))
			: Collections.emptySet();

		// Calculate world-space bounding box
		BlockBox localBox = blueprint.getBoundingBox();
		this.worldBoundingBox = new BlockBox(
			this.anchorPos.getX() + localBox.getMinX(),
			this.anchorPos.getY() + localBox.getMinY(),
			this.anchorPos.getZ() + localBox.getMinZ(),
			this.anchorPos.getX() + localBox.getMaxX(),
			this.anchorPos.getY() + localBox.getMaxY(),
			this.anchorPos.getZ() + localBox.getMaxZ()
		);

		List<ConstructionTask> taskList = new ArrayList<>();
		if (this.mode == SessionMode.DISMANTLE && world != null) {
			taskList.addAll(scanDismantleTasksFromWorld(world));
		} else {
			// BUILD mode or offline/mock tests where world is null
			List<BlueprintBlock> blueprintBlocks = new ArrayList<>(blueprint.getBlocks());
			if (this.mode == SessionMode.DISMANTLE) {
				Collections.reverse(blueprintBlocks);
				blueprintBlocks.removeIf(bpBlock -> {
					BlockPos targetPos = this.anchorPos.add(bpBlock.offset().getX(), bpBlock.offset().getY(), bpBlock.offset().getZ());
					if (isIndestructible(bpBlock.state(), world, targetPos)) {
						return true;
					}
					if (!this.curatedBlockIds.isEmpty() && bpBlock.state() != null && bpBlock.state().getBlock() != null) {
						try {
							Identifier blockId = net.minecraft.registry.Registries.BLOCK.getId(bpBlock.state().getBlock());
							if (blockId != null) {
								return !this.curatedBlockIds.contains(blockId);
							}
						} catch (Throwable ignored) {}
					}
					return false;
				});
			}
			for (int i = 0; i < blueprintBlocks.size(); i++) {
				taskList.add(new ConstructionTask(i, blueprintBlocks.get(i), this.anchorPos));
			}
		}

		this.tasks = Collections.unmodifiableList(taskList);
		this.tasksByWorldPos = buildTasksByWorldPos(this.tasks);
		rebuildTaskIndices();

		if (this.tasks.isEmpty() && this.mode == SessionMode.DISMANTLE) {
			this.status = SessionStatus.COMPLETED;
		}
	}

	/**
	 * Marks this dismantle session to re-scan live world blocks once any older overlapping
	 * build/mine job completes (preventing premature completion or stale air snapshots).
	 */
	public synchronized void markPendingRescanWhileBlocked() {
		if (this.mode != SessionMode.DISMANTLE || this.status == SessionStatus.CANCELLED) {
			return;
		}
		this.pendingRescanOnUnblock = true;
		if (this.status == SessionStatus.COMPLETED) {
			this.status = SessionStatus.ACTIVE;
		}
	}

	public boolean isPendingRescanOnUnblock() {
		return this.pendingRescanOnUnblock;
	}

	/**
	 * Re-scans {@code worldBoundingBox} if this dismantle session was queued behind an older
	 * overlapping job so blocks placed after creation are included in top-down mining order.
	 */
	public synchronized boolean rescanDismantleTasksIfNeeded(World world) {
		if (!this.pendingRescanOnUnblock || this.mode != SessionMode.DISMANTLE || world == null) {
			return false;
		}
		this.pendingRescanOnUnblock = false;
		List<ConstructionTask> freshTasks = scanDismantleTasksFromWorld(world);
		this.tasks = Collections.unmodifiableList(freshTasks);
		this.tasksByWorldPos = buildTasksByWorldPos(this.tasks);
		this.completedCount = 0;
		rebuildTaskIndices();
		bumpTaskStateVersion();
		this.status = freshTasks.isEmpty() ? SessionStatus.COMPLETED : SessionStatus.ACTIVE;
		return true;
	}

	public boolean isBlueprintInteriorClear() {
		return this.mode == SessionMode.DISMANTLE
			&& this.blueprint != null
			&& this.blueprint.getId() != null
			&& this.blueprint.getId().startsWith("blueprint_interior_clear_");
	}

	private boolean isTargetedExactDismantle() {
		return this.mode == SessionMode.DISMANTLE
			&& this.blueprint != null
			&& this.blueprint.getId() != null
			&& (this.blueprint.getId().startsWith("custom_area_remove_")
				|| this.blueprint.getId().startsWith("blueprint_interior_clear_"));
	}

	private List<ConstructionTask> scanDismantleTasksFromWorld(World world) {
		List<ConstructionTask> scanned = new ArrayList<>();

		if (isTargetedExactDismantle()) {
			Map<BlockPos, BlockState> blocksToMine = new java.util.LinkedHashMap<>();
			for (BlueprintBlock bpBlock : this.blueprint.getBlocks()) {
				BlockPos pos = this.anchorPos.add(bpBlock.offset().getX(), bpBlock.offset().getY(), bpBlock.offset().getZ());
				addDismantleCandidateIfEligible(world, pos, blocksToMine, true);
			}
			List<Map.Entry<BlockPos, BlockState>> sortedEntries = new ArrayList<>(blocksToMine.entrySet());
			sortedEntries.sort((a, b) -> {
				int cmpY = Integer.compare(b.getKey().getY(), a.getKey().getY());
				if (cmpY != 0) return cmpY;
				int cmpX = Integer.compare(a.getKey().getX(), b.getKey().getX());
				if (cmpX != 0) return cmpX;
				return Integer.compare(a.getKey().getZ(), b.getKey().getZ());
			});
			for (int i = 0; i < sortedEntries.size(); i++) {
				Map.Entry<BlockPos, BlockState> entry = sortedEntries.get(i);
				BlockPos pos = entry.getKey();
				BlockState state = entry.getValue();
				scanned.add(new ConstructionTask(i, new BlueprintBlock(pos.subtract(this.anchorPos), state), this.anchorPos));
			}
			return scanned;
		}

		// 1. Scan worldBoundingBox already in strict top-down (maxY..minY, minX..maxX, minZ..maxZ) order
		//    using BlockPos.Mutable and skipping empty ChunkSections on ServerWorld to avoid sorting & GC churn.
		int minX = this.worldBoundingBox.getMinX();
		int maxX = this.worldBoundingBox.getMaxX();
		int minY = this.worldBoundingBox.getMinY();
		int maxY = this.worldBoundingBox.getMaxY();
		int minZ = this.worldBoundingBox.getMinZ();
		int maxZ = this.worldBoundingBox.getMaxZ();
		BlockPos.Mutable mut = new BlockPos.Mutable();
		boolean hasBoxBlocks = !this.blueprint.getBlocks().isEmpty();
		java.util.HashSet<BlockPos> seen = hasBoxBlocks ? new java.util.HashSet<>() : null;
		int nextId = 0;

		for (int y = maxY; y >= minY; y--) {
			for (int x = minX; x <= maxX; x++) {
				int chunkX = x >> 4;
				for (int z = minZ; z <= maxZ; z++) {
					if (world instanceof ServerWorld sw) {
						int chunkZ = z >> 4;
						if (!sw.isChunkLoaded(chunkX, chunkZ)) {
							continue;
						}
						net.minecraft.world.chunk.WorldChunk chunk = sw.getChunk(chunkX, chunkZ);
						int sectionIdx = chunk.getSectionIndex(y);
						net.minecraft.world.chunk.ChunkSection[] sections = chunk.getSectionArray();
						if (sectionIdx >= 0 && sectionIdx < sections.length) {
							net.minecraft.world.chunk.ChunkSection section = sections[sectionIdx];
							if (section == null || section.isEmpty()) {
								continue;
							}
						}
					}
					mut.set(x, y, z);
					BlockState state = world.getBlockState(mut);
					if (!isEligibleDismantleState(world, mut, state)) {
						continue;
					}
					BlockPos immut = mut.toImmutable();
					if (seen != null) {
						seen.add(immut);
					}
					scanned.add(new ConstructionTask(nextId++, new BlueprintBlock(immut.subtract(this.anchorPos), state), this.anchorPos));
				}
			}
		}

		// 2. Include any extra non-air blocks specified in blueprint outside worldBoundingBox
		if (hasBoxBlocks) {
			List<ConstructionTask> extras = null;
			for (BlueprintBlock bpBlock : this.blueprint.getBlocks()) {
				BlockPos pos = this.anchorPos.add(bpBlock.offset().getX(), bpBlock.offset().getY(), bpBlock.offset().getZ());
				if (this.worldBoundingBox.contains(pos) || !seen.add(pos.toImmutable())) {
					continue;
				}
				BlockState state = world.getBlockState(pos);
				if (isEligibleDismantleState(world, pos, state)) {
					if (extras == null) extras = new ArrayList<>();
					BlockPos immut = pos.toImmutable();
					extras.add(new ConstructionTask(0, new BlueprintBlock(immut.subtract(this.anchorPos), state), this.anchorPos));
				}
			}
			if (extras != null && !extras.isEmpty()) {
				List<ConstructionTask> merged = new ArrayList<>(scanned.size() + extras.size());
				merged.addAll(scanned);
				merged.addAll(extras);
				merged.sort((a, b) -> {
					int cmpY = Integer.compare(b.getWorldPos().getY(), a.getWorldPos().getY());
					if (cmpY != 0) return cmpY;
					int cmpX = Integer.compare(a.getWorldPos().getX(), b.getWorldPos().getX());
					if (cmpX != 0) return cmpX;
					return Integer.compare(a.getWorldPos().getZ(), b.getWorldPos().getZ());
				});
				scanned.clear();
				for (int i = 0; i < merged.size(); i++) {
					ConstructionTask t = merged.get(i);
					scanned.add(new ConstructionTask(i, t.getBlueprintBlock(), this.anchorPos));
				}
			}
		}
		return scanned;
	}

	private boolean isEligibleDismantleState(World world, BlockPos pos, BlockState state) {
		if (state == null || state.isAir() || isIndestructible(state, world, pos)) {
			return false;
		}
		if (isFluid(state) && !state.getFluidState().isStill()) {
			return false;
		}
		if (this.curatedBlockIds.isEmpty()) {
			return true;
		}
		try {
			Identifier blockId = net.minecraft.registry.Registries.BLOCK.getId(state.getBlock());
			return blockId != null && this.curatedBlockIds.contains(blockId);
		} catch (Throwable ignored) {
			return false;
		}
	}

	private void addDismantleCandidateIfEligible(
		World world,
		BlockPos pos,
		Map<BlockPos, BlockState> blocksToMine,
		boolean putIfAbsent
	) {
		BlockState state = world.getBlockState(pos);
		if (!isEligibleDismantleState(world, pos, state)) {
			return;
		}
		if (putIfAbsent) {
			blocksToMine.putIfAbsent(pos.toImmutable(), state);
		} else {
			blocksToMine.put(pos.toImmutable(), state);
		}
	}

	public UUID getId() {
		return this.id;
	}

	public UUID getOwnerUuid() {
		return this.ownerUuid;
	}

	public RegistryKey<World> getDimension() {
		return this.dimension;
	}

	public BlockPos getAnchorPos() {
		return this.anchorPos;
	}

	public StructureBlueprint getBlueprint() {
		return this.blueprint;
	}

	public boolean isCreative() {
		return this.creative;
	}

	public SessionMode getMode() {
		return this.mode;
	}

	public boolean isDismantle() {
		return this.mode == SessionMode.DISMANTLE;
	}

	public boolean isBuild() {
		return this.mode == SessionMode.BUILD;
	}

	public SessionStatus getStatus() {
		return this.status;
	}

	public boolean isActive() {
		return this.status == SessionStatus.ACTIVE;
	}

	public boolean isCompleted() {
		return this.status == SessionStatus.COMPLETED;
	}

	public void markCompleted() {
		this.status = SessionStatus.COMPLETED;
	}

	public int getTotalBlocks() {
		return this.tasks.size();
	}

	public int getCompletedBlocks() {
		return this.completedCount;
	}

	public float getProgress() {
		if (this.tasks.isEmpty()) {
			return 1.0F;
		}
		return (float) this.completedCount / (float) this.tasks.size();
	}

	public int getProgressPercent() {
		return Math.round(getProgress() * 100.0F);
	}

	public List<ConstructionTask> getTasks() {
		return this.tasks;
	}

	public BlockBox getWorldBoundingBox() {
		return this.worldBoundingBox;
	}

	public boolean containsBlockPos(BlockPos pos) {
		if (pos == null) return false;
		if (this.worldBoundingBox != null && this.worldBoundingBox.contains(pos)) {
			return true;
		}
		return this.tasksByWorldPos.containsKey(pos);
	}

	/**
	 * Checks whether any non-air, destructible blocks still remain within this session's
	 * 3D bounding box in the world. Used by DISMANTLE mode to verify complete area clearance.
	 *
	 * @param world The world to inspect.
	 * @return True if at least one non-air, non-indestructible block remains; false if completely cleared.
	 */
	public static boolean isFluid(BlockState state) {
		return state != null && (state.isLiquid() || state.getBlock() instanceof net.minecraft.block.FluidBlock || (state.getFluidState() != null && !state.getFluidState().isEmpty()));
	}

	public boolean hasRemainingBlocksInWorld(World world) {
		if (world == null) {
			return this.completedCount < this.tasks.size();
		}
		int minChunkX = this.worldBoundingBox.getMinX() >> 4;
		int maxChunkX = this.worldBoundingBox.getMaxX() >> 4;
		int minChunkZ = this.worldBoundingBox.getMinZ() >> 4;
		int maxChunkZ = this.worldBoundingBox.getMaxZ() >> 4;
		for (int cx = minChunkX; cx <= maxChunkX; cx++) {
			for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
				if (!world.isChunkLoaded(cx, cz)) {
					// Chunk is unloaded; assume remaining blocks exist so session is not falsely completed
					return true;
				}
			}
		}
		if (isTargetedExactDismantle()) {
			for (BlueprintBlock bpBlock : this.blueprint.getBlocks()) {
				BlockPos pos = this.anchorPos.add(bpBlock.offset().getX(), bpBlock.offset().getY(), bpBlock.offset().getZ());
				BlockState state = world.getBlockState(pos);
				if (!state.isAir() && !isIndestructible(state, world, pos)) {
					if (!isFluid(state) || state.getFluidState().isStill()) {
						return true;
					}
				}
			}
			return false;
		}
		BlockPos.Mutable mut = new BlockPos.Mutable();
		int minX = this.worldBoundingBox.getMinX();
		int maxX = this.worldBoundingBox.getMaxX();
		int minY = this.worldBoundingBox.getMinY();
		int maxY = this.worldBoundingBox.getMaxY();
		int minZ = this.worldBoundingBox.getMinZ();
		int maxZ = this.worldBoundingBox.getMaxZ();
		for (int y = minY; y <= maxY; y++) {
			for (int x = minX; x <= maxX; x++) {
				int cx = x >> 4;
				for (int z = minZ; z <= maxZ; z++) {
					if (world instanceof ServerWorld sw) {
						net.minecraft.world.chunk.WorldChunk chunk = sw.getChunk(cx, z >> 4);
						int sectionIdx = chunk.getSectionIndex(y);
						net.minecraft.world.chunk.ChunkSection[] sections = chunk.getSectionArray();
						if (sectionIdx >= 0 && sectionIdx < sections.length) {
							net.minecraft.world.chunk.ChunkSection section = sections[sectionIdx];
							if (section == null || section.isEmpty()) {
								continue;
							}
						}
					}
					mut.set(x, y, z);
					BlockState state = world.getBlockState(mut);
					if (!state.isAir() && !isIndestructible(state, world, mut)) {
						boolean isIgnoredFluid = isFluid(state) && (!state.getFluidState().isStill() || (!this.curatedBlockIds.isEmpty() && !this.curatedBlockIds.contains(net.minecraft.registry.Registries.BLOCK.getId(state.getBlock()))));
						if (!isFluid(state) || !isIgnoredFluid) {
							if (this.curatedBlockIds.isEmpty() || this.curatedBlockIds.contains(net.minecraft.registry.Registries.BLOCK.getId(state.getBlock()))) {
								return true;
							}
						}
					}
				}
			}
		}
		return false;
	}

	/**
	 * Returns true when a DISMANTLE session has finished every queued task (no pending or claimed tasks)
	 * and either the world bounding box is empty or only refilled fluid blocks (water/lava) remain.
	 * Prevents miners from freezing indefinitely when removing water from an infinite lake or river.
	 */
	public synchronized boolean isDismantleCompleteOrOnlyRefilledFluids(World world) {
		if (this.mode != SessionMode.DISMANTLE || this.completedCount < this.tasks.size()) {
			return false;
		}
		if (world == null || !hasRemainingBlocksInWorld(world)) {
			return true;
		}
		if (!this.pendingByLayerAndSector.isEmpty() || !this.claimedTasks.isEmpty()) {
			return false;
		}
		return !hasRemainingNonFluidBlocksInWorld(world);
	}

	private boolean hasRemainingNonFluidBlocksInWorld(World world) {
		if (isTargetedExactDismantle()) {
			for (BlueprintBlock bpBlock : this.blueprint.getBlocks()) {
				BlockPos pos = this.anchorPos.add(bpBlock.offset().getX(), bpBlock.offset().getY(), bpBlock.offset().getZ());
				if (!world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) return true;
				BlockState state = world.getBlockState(pos);
				if (!state.isAir() && !isIndestructible(state, world, pos) && !isFluid(state)) {
					return true;
				}
			}
			return false;
		}
		BlockPos.Mutable mut = new BlockPos.Mutable();
		int minX = this.worldBoundingBox.getMinX(), maxX = this.worldBoundingBox.getMaxX();
		int minY = this.worldBoundingBox.getMinY(), maxY = this.worldBoundingBox.getMaxY();
		int minZ = this.worldBoundingBox.getMinZ(), maxZ = this.worldBoundingBox.getMaxZ();
		for (int y = minY; y <= maxY; y++) {
			for (int x = minX; x <= maxX; x++) {
				int cx = x >> 4;
				for (int z = minZ; z <= maxZ; z++) {
					if (world instanceof ServerWorld sw) {
						net.minecraft.world.chunk.WorldChunk chunk = sw.getChunk(cx, z >> 4);
						int sectionIdx = chunk.getSectionIndex(y);
						net.minecraft.world.chunk.ChunkSection[] sections = chunk.getSectionArray();
						if (sectionIdx >= 0 && sectionIdx < sections.length) {
							net.minecraft.world.chunk.ChunkSection section = sections[sectionIdx];
							if (section == null || section.isEmpty()) continue;
						}
					}
					mut.set(x, y, z);
					BlockState state = world.getBlockState(mut);
					if (!state.isAir() && !isIndestructible(state, world, mut) && !isFluid(state)) {
						if (this.curatedBlockIds.isEmpty() || this.curatedBlockIds.contains(net.minecraft.registry.Registries.BLOCK.getId(state.getBlock()))) {
							return true;
						}
					}
				}
			}
		}
		return false;
	}

	public Set<Identifier> getCuratedBlockIds() {
		return this.curatedBlockIds;
	}

	public long getCreatedTick() {
		return this.createdTick;
	}

	public long getSequenceNumber() {
		return this.sequenceNumber;
	}

	public long getLastActivityTick() {
		return this.lastActivityTick;
	}

	public long getTaskStateVersion() {
		return this.taskStateVersion;
	}

	private void bumpTaskStateVersion() {
		this.taskStateVersion++;
	}

	public boolean isUsingSectorPartitioning() {
		return this.useSectorPartitioning;
	}

	public synchronized Set<Long> getActiveSectorKeys() {
		return new java.util.HashSet<>(this.uncompletedCountBySector.keySet());
	}

	public synchronized List<ConstructionTask> getClaimedTasksSnapshot() {
		if (this.claimedTasks.isEmpty()) {
			return Collections.emptyList();
		}
		return new ArrayList<>(this.claimedTasks);
	}

	private static long packXZ(int x, int z) {
		return (((long) x) << 32) | (z & 0xFFFFFFFFL);
	}

	private long sectorKey(BlockPos pos) {
		if (!this.useSectorPartitioning) {
			return 0L;
		}
		return net.minecraft.util.math.ChunkPos.toLong(pos.getX() >> 4, pos.getZ() >> 4);
	}

	private int taskLayerKey(ConstructionTask task) {
		return (this.mode == SessionMode.DISMANTLE)
			? task.getWorldPos().getY()
			: task.getBlueprintBlock().getEffectiveY();
	}

	private synchronized void rebuildTaskIndices() {
		this.claimedTasks.clear();
		this.claimedCountBySector = new java.util.HashMap<>();
		this.uncompletedCountBySector = new java.util.HashMap<>();
		this.remainingCountByItem = new java.util.HashMap<>();
		this.useSectorPartitioning = this.tasks.size() > SECTOR_PARTITION_THRESHOLD;

		this.pendingByLayerAndSector = (this.mode == SessionMode.DISMANTLE)
			? new java.util.TreeMap<>(Collections.reverseOrder())
			: new java.util.TreeMap<>();
		this.uncompletedStructuralByLayer = new java.util.TreeMap<>();
		this.structuralTasksByLayer = new java.util.TreeMap<>();

		if (this.mode == SessionMode.DISMANTLE) {
			Map<Long, List<ConstructionTask>> cols = new java.util.HashMap<>();
			for (ConstructionTask task : this.tasks) {
				if (task.isCompleted()) {
					continue;
				}
				BlockPos p = task.getWorldPos();
				long colKey = packXZ(p.getX(), p.getZ());
				cols.computeIfAbsent(colKey, k -> new ArrayList<>(4)).add(task);
				long sec = sectorKey(p);
				this.uncompletedCountBySector.merge(sec, 1, Integer::sum);
				this.pendingByLayerAndSector
					.computeIfAbsent(p.getY(), k -> new java.util.HashMap<>())
					.computeIfAbsent(sec, k -> new ArrayList<>())
					.add(task);
				if (task.isClaimed()) {
					this.claimedTasks.add(task);
					this.claimedCountBySector.merge(sec, 1, Integer::sum);
				}
			}
			Map<Long, Integer> topIdx = new java.util.HashMap<>(cols.size() * 2);
			for (Map.Entry<Long, List<ConstructionTask>> e : cols.entrySet()) {
				List<ConstructionTask> col = e.getValue();
				if (col.size() > 1) {
					col.sort((a, b) -> Integer.compare(b.getWorldPos().getY(), a.getWorldPos().getY()));
				}
				topIdx.put(e.getKey(), 0);
			}
			this.dismantleColumns = cols;
			this.dismantleColumnTopIdx = topIdx;
		} else {
			this.dismantleColumns = Collections.emptyMap();
			this.dismantleColumnTopIdx = Collections.emptyMap();
			for (ConstructionTask task : this.tasks) {
				if (task.isCompleted()) {
					continue;
				}
				BlockPos p = task.getWorldPos();
				int effY = task.getBlueprintBlock().getEffectiveY();
				long sec = sectorKey(p);
				this.uncompletedCountBySector.merge(sec, 1, Integer::sum);
				this.pendingByLayerAndSector
					.computeIfAbsent(effY, k -> new java.util.HashMap<>())
					.computeIfAbsent(sec, k -> new ArrayList<>())
					.add(task);
				if (!isNonStructuralDetail(task.getBlueprintBlock().state())) {
					this.uncompletedStructuralByLayer.merge(effY, 1, Integer::sum);
					this.structuralTasksByLayer.computeIfAbsent(effY, k -> new ArrayList<>()).add(task);
				}
				net.minecraft.item.Item req = task.getBlueprintBlock().getRequiredItem();
				if (req != null && req != net.minecraft.item.Items.AIR) {
					int units = computeRemainingItemUnitsForTask(null, task.getBlueprintBlock().state());
					this.remainingCountByItem.merge(req, units, Integer::sum);
				}
				if (task.isClaimed()) {
					this.claimedTasks.add(task);
					this.claimedCountBySector.merge(sec, 1, Integer::sum);
				}
			}
		}
	}

	private void trackClaim(ConstructionTask task, UUID minionUuid) {
		if (task == null) return;
		if (this.claimedTasks.add(task)) {
			long sec = sectorKey(task.getWorldPos());
			this.claimedCountBySector.merge(sec, 1, Integer::sum);
		}
		if (minionUuid != null) {
			ConstructionManager.getInstance().registerMinionEngaged(minionUuid, this.id);
		}
		bumpTaskStateVersion();
	}

	private void trackRelease(ConstructionTask task, UUID previousOwner) {
		if (task == null) return;
		if (this.claimedTasks.remove(task)) {
			long sec = sectorKey(task.getWorldPos());
			decrementMapCount(this.claimedCountBySector, sec);
		}
		if (previousOwner != null && !isMinionEngaged(previousOwner)) {
			ConstructionManager.getInstance().unregisterMinionEngaged(previousOwner, this.id);
		}
		bumpTaskStateVersion();
	}

	private void markTaskCompletedInternal(ConstructionTask task) {
		if (task == null || task.isCompleted()) {
			return;
		}
		UUID prevOwner = task.getClaimedBy();
		boolean wasClaimed = this.claimedTasks.remove(task);
		task.complete();
		this.completedCount++;
		long sec = sectorKey(task.getWorldPos());
		if (wasClaimed) {
			decrementMapCount(this.claimedCountBySector, sec);
		}
		decrementMapCount(this.uncompletedCountBySector, sec);
		if (this.mode == SessionMode.BUILD) {
			int effY = task.getBlueprintBlock().getEffectiveY();
			if (!isNonStructuralDetail(task.getBlueprintBlock().state())) {
				decrementNavigableCount(this.uncompletedStructuralByLayer, effY);
			}
			net.minecraft.item.Item req = task.getBlueprintBlock().getRequiredItem();
			if (req != null && req != net.minecraft.item.Items.AIR) {
				int units = computeRemainingItemUnitsForTask(null, task.getBlueprintBlock().state());
				subtractRemainingItemCount(req, units);
			}
		}
		if (prevOwner != null && !isMinionEngaged(prevOwner)) {
			ConstructionManager.getInstance().unregisterMinionEngaged(prevOwner, this.id);
		}
		bumpTaskStateVersion();
	}

	private boolean reopenTaskInternal(ConstructionTask task, int maxReopens) {
		if (task == null || !task.reopenIfBroken(maxReopens)) {
			return false;
		}
		this.completedCount = Math.max(0, this.completedCount - 1);
		BlockPos p = task.getWorldPos();
		long sec = sectorKey(p);
		int layer = taskLayerKey(task);
		this.uncompletedCountBySector.merge(sec, 1, Integer::sum);
		this.pendingByLayerAndSector
			.computeIfAbsent(layer, k -> new java.util.HashMap<>())
			.computeIfAbsent(sec, k -> new ArrayList<>())
			.add(task);
		if (this.mode == SessionMode.BUILD) {
			if (!isNonStructuralDetail(task.getBlueprintBlock().state())) {
				this.uncompletedStructuralByLayer.merge(layer, 1, Integer::sum);
				this.structuralTasksByLayer.computeIfAbsent(layer, k -> new ArrayList<>()).add(task);
			}
			net.minecraft.item.Item req = task.getBlueprintBlock().getRequiredItem();
			if (req != null && req != net.minecraft.item.Items.AIR) {
				int units = computeRemainingItemUnitsForTask(null, task.getBlueprintBlock().state());
				this.remainingCountByItem.merge(req, units, Integer::sum);
			}
		}
		bumpTaskStateVersion();
		return true;
	}

	private static void decrementMapCount(Map<Long, Integer> map, long key) {
		Integer cur = map.get(key);
		if (cur == null) return;
		if (cur <= 1) {
			map.remove(key);
		} else {
			map.put(key, cur - 1);
		}
	}

	private static void decrementNavigableCount(java.util.NavigableMap<Integer, Integer> map, int key) {
		Integer cur = map.get(key);
		if (cur == null) return;
		if (cur <= 1) {
			map.remove(key);
		} else {
			map.put(key, cur - 1);
		}
	}

	private void subtractRemainingItemCount(net.minecraft.item.Item item, int units) {
		if (item == null || units <= 0) return;
		Integer cur = this.remainingCountByItem.get(item);
		if (cur == null) return;
		int next = cur - units;
		if (next <= 0) {
			this.remainingCountByItem.remove(item);
		} else {
			this.remainingCountByItem.put(item, next);
		}
	}

	private void reconcileRemainingItemCounts() {
		Map<net.minecraft.item.Item, Integer> fresh = new java.util.HashMap<>();
		for (ConstructionTask task : this.tasks) {
			if (task.isCompleted()) continue;
			net.minecraft.item.Item req = task.getBlueprintBlock().getRequiredItem();
			if (req != null && req != net.minecraft.item.Items.AIR) {
				int units = computeRemainingItemUnitsForTask(null, task.getBlueprintBlock().state());
				fresh.merge(req, units, Integer::sum);
			}
		}
		this.remainingCountByItem = fresh;
	}

	private void pruneStaleClaimedTasks() {
		if (this.claimedTasks.isEmpty()) return;
		java.util.Iterator<ConstructionTask> it = this.claimedTasks.iterator();
		while (it.hasNext()) {
			ConstructionTask t = it.next();
			if (!t.isClaimed()) {
				long sec = sectorKey(t.getWorldPos());
				decrementMapCount(this.claimedCountBySector, sec);
				it.remove();
			}
		}
	}

	/**
	 * Attempts to claim the next available task in topological order for a minion worker.
	 * Uses internal 16x16 chunk-aligned sectors with layered progression (DISMANTLE top-down,
	 * BUILD bottom-up), O(1) neighbor/column/layer readiness checks, and O(M) claimed-task tracking.
	 */
	public synchronized ConstructionTask claimNextTask(UUID minionUuid, long currentTick, World world) {
		if (this.status != SessionStatus.ACTIVE) {
			return null;
		}

		if (ConstructionManager.getInstance().isBlockedByOverlappingOlderSession(this)) {
			return null;
		}

		// First check if this minion already has a claimed task in this session (O(M))
		pruneStaleClaimedTasks();
		for (ConstructionTask task : this.claimedTasks) {
			if (Objects.equals(task.getClaimedBy(), minionUuid)) {
				return task;
			}
		}

		net.minecraft.entity.Entity requester = (world instanceof ServerWorld sw) ? sw.getEntity(minionUuid) : null;
		// Proximity gate: distant minions commute to the job site without locking a block lease while far away.
		if (requester != null && !isMinionWithinOnSiteRadius(requester)) {
			return null;
		}

		// Collect currently active peer task positions for spatial workspace spreading (O(M))
		List<BlockPos> peerClaimedPositions = null;
		if (requester != null && !this.claimedTasks.isEmpty()) {
			peerClaimedPositions = new ArrayList<>(this.claimedTasks.size());
			for (ConstructionTask activeTask : this.claimedTasks) {
				if (!activeTask.isClaimedBy(minionUuid)) {
					peerClaimedPositions.add(activeTask.getWorldPos());
				}
			}
		}

		ConstructionTask bestCandidate = null;
		int bestLayer = (this.mode == SessionMode.DISMANTLE) ? Integer.MIN_VALUE : Integer.MAX_VALUE;
		double bestScore = Double.MAX_VALUE;

		java.util.Iterator<Map.Entry<Integer, Map<Long, List<ConstructionTask>>>> layerIt =
			this.pendingByLayerAndSector.entrySet().iterator();
		while (layerIt.hasNext()) {
			Map.Entry<Integer, Map<Long, List<ConstructionTask>>> layerEntry = layerIt.next();
			int taskLayer = layerEntry.getKey();

			// Early-out across layers: once a strictly better layer yielded a ready candidate, stop!
			if (bestCandidate != null) {
				boolean worseLayer = (this.mode == SessionMode.DISMANTLE)
					? (taskLayer < bestLayer)
					: (taskLayer > bestLayer);
				if (worseLayer) {
					break;
				}
			}

			Map<Long, List<ConstructionTask>> sectorMap = layerEntry.getValue();
			java.util.Iterator<Map.Entry<Long, List<ConstructionTask>>> secIt = sectorMap.entrySet().iterator();
			while (secIt.hasNext()) {
				Map.Entry<Long, List<ConstructionTask>> secEntry = secIt.next();
				long secKey = secEntry.getKey();
				List<ConstructionTask> bucket = secEntry.getValue();

				// Unloaded-sector skipping: skip entire 16x16 chunk sector in O(1) when unloaded
				if (this.useSectorPartitioning && world != null) {
					int chunkX = net.minecraft.util.math.ChunkPos.getPackedX(secKey);
					int chunkZ = net.minecraft.util.math.ChunkPos.getPackedZ(secKey);
					if (!world.isChunkLoaded(chunkX, chunkZ)) {
						continue;
					}
				}

				int sectorClaimCount = this.useSectorPartitioning
					? this.claimedCountBySector.getOrDefault(secKey, 0)
					: 0;
				double sectorCrowdPenalty = (this.useSectorPartitioning && sectorClaimCount >= SECTOR_SOFT_MINION_CAP)
					? (sectorClaimCount - SECTOR_SOFT_MINION_CAP + 1) * 64.0D
					: 0.0D;

				for (int i = bucket.size() - 1; i >= 0; i--) {
					ConstructionTask task = bucket.get(i);
					if (task.isCompleted()) {
						// Swap-remove completed task lazily so it is never visited again
						int lastIdx = bucket.size() - 1;
						bucket.set(i, bucket.get(lastIdx));
						bucket.remove(lastIdx);
						continue;
					}
					if (!task.isPending()) {
						continue;
					}

					BlockPos targetPos = task.getWorldPos();
					if (this.mode == SessionMode.DISMANTLE) {
						BlueprintBlock bpBlock = task.getBlueprintBlock();
						if (world != null) {
							if (!this.useSectorPartitioning && !world.isChunkLoaded(targetPos.getX() >> 4, targetPos.getZ() >> 4)) {
								continue;
							}
							BlockState worldState = world.getBlockState(targetPos);
							boolean isFlowing = isFluid(worldState) && !worldState.getFluidState().isStill();
							boolean isNotCurated = !this.curatedBlockIds.isEmpty() && !this.curatedBlockIds.contains(net.minecraft.registry.Registries.BLOCK.getId(worldState.getBlock()));
							if (worldState.isAir() || isFlowing || isIndestructible(worldState, world, targetPos) || isNotCurated) {
								markTaskCompletedInternal(task);
								int lastIdx = bucket.size() - 1;
								bucket.set(i, bucket.get(lastIdx));
								bucket.remove(lastIdx);
								if (this.completedCount >= this.tasks.size()) {
									if (isDismantleCompleteOrOnlyRefilledFluids(world)) {
										this.status = SessionStatus.COMPLETED;
										if (world instanceof ServerWorld serverWorld) {
											ConstructionManager.getInstance().completeSession(this, serverWorld);
										}
										return null;
									}
								}
								continue;
							}
						} else if (isIndestructible(bpBlock.state(), null, targetPos) || (isFluid(bpBlock.state()) && !bpBlock.state().getFluidState().isStill())) {
							markTaskCompletedInternal(task);
							int lastIdx = bucket.size() - 1;
							bucket.set(i, bucket.get(lastIdx));
							bucket.remove(lastIdx);
							if (this.completedCount >= this.tasks.size()) {
								this.status = SessionStatus.COMPLETED;
								return null;
							}
							continue;
						}
					} else {
						// BUILD mode: if already in place, auto-complete and retire lazily
						boolean isChunkLoaded = world != null && (this.useSectorPartitioning || world.isChunkLoaded(targetPos.getX() >> 4, targetPos.getZ() >> 4));
						boolean isMatchingBlock = isChunkLoaded && (
							world.getBlockState(task.getWorldPos()).equals(task.getBlueprintBlock().state())
							|| (isConnectableBlock(task.getBlueprintBlock().state()) && isConnectableMatching(world.getBlockState(task.getWorldPos()), task.getBlueprintBlock().state()))
							|| isSatisfiedBlockState(world.getBlockState(task.getWorldPos()), task.getBlueprintBlock().state())
						);
						boolean isMatchingFluid = isChunkLoaded && task.getBlueprintBlock().isFluid() && (
							(task.getBlueprintBlock().state().isOf(Blocks.WATER) && world.getBlockState(task.getWorldPos()).isOf(Blocks.WATER) && world.getFluidState(task.getWorldPos()).isStill())
							|| (task.getBlueprintBlock().state().isOf(Blocks.LAVA) && world.getBlockState(task.getWorldPos()).isOf(Blocks.LAVA) && world.getFluidState(task.getWorldPos()).isStill())
						);
						if (isChunkLoaded && (isMatchingBlock || isMatchingFluid)) {
							markTaskCompletedInternal(task);
							int lastIdx = bucket.size() - 1;
							bucket.set(i, bucket.get(lastIdx));
							bucket.remove(lastIdx);
							if (this.completedCount >= this.tasks.size()) {
								if (reopenBrokenSupportDependentTasks(world) > 0) {
									return claimNextTask(minionUuid, currentTick, world);
								}
								this.status = SessionStatus.COMPLETED;
								if (world instanceof ServerWorld serverWorld) {
									ConstructionManager.getInstance().completeSession(this, serverWorld);
								}
								return null;
							}
							continue;
						}
					}

					if (task.hasDeficiencyCooldown(minionUuid, currentTick)) {
						continue;
					}

					if (requester != null) {
						double score = scoreCandidateTaskForMinion(
							requester.getX(),
							requester.getY(),
							requester.getZ(),
							targetPos,
							peerClaimedPositions
						) + sectorCrowdPenalty;
						boolean strictlyBetterLayer = (this.mode == SessionMode.DISMANTLE)
							? (taskLayer > bestLayer)
							: (taskLayer < bestLayer);
						// Skip expensive world/readiness checks if we already have a strictly closer candidate on the same layer
						if (!strictlyBetterLayer && score >= bestScore) {
							continue;
						}
						if (isTaskReady(task, world)) {
							bestLayer = taskLayer;
							bestScore = score;
							bestCandidate = task;
						}
					} else if (isTaskReady(task, world)) {
						if (task.claim(minionUuid, currentTick)) {
							this.lastActivityTick = currentTick;
							this.participatingMinions.add(minionUuid);
							trackClaim(task, minionUuid);
							return task;
						}
					}
				}

				if (bucket.isEmpty()) {
					secIt.remove();
				}
			}

			if (sectorMap.isEmpty()) {
				layerIt.remove();
			}
		}

		if (bestCandidate != null && bestCandidate.claim(minionUuid, currentTick)) {
			this.lastActivityTick = currentTick;
			this.participatingMinions.add(minionUuid);
			trackClaim(bestCandidate, minionUuid);
			return bestCandidate;
		}

		// No free task: take over a ready task whose claimant is absent, stalled, or far away (O(M)).
		if (world instanceof ServerWorld serverWorld && requester != null && !this.claimedTasks.isEmpty()) {
			ConstructionTask bestTakeover = null;
			double bestTakeoverDistSq = Double.MAX_VALUE;
			for (ConstructionTask task : this.claimedTasks) {
				if (task.isClaimed() && !task.isClaimedBy(minionUuid)
						&& !task.hasDeficiencyCooldown(minionUuid, currentTick)
						&& isClaimantAbsent(serverWorld, task, requester, currentTick)
						&& isTaskReady(task, world)) {
					double dSq = requester.squaredDistanceTo(task.getWorldPos().toCenterPos());
					if (dSq < bestTakeoverDistSq) {
						bestTakeoverDistSq = dSq;
						bestTakeover = task;
					}
				}
			}
			if (bestTakeover != null) {
				UUID previousClaimant = bestTakeover.getClaimedBy();
				if (bestTakeover.reassign(minionUuid, currentTick)) {
					this.lastActivityTick = currentTick;
					this.participatingMinions.add(minionUuid);
					if (previousClaimant != null && !isMinionEngaged(previousClaimant)) {
						ConstructionManager.getInstance().unregisterMinionEngaged(previousClaimant, this.id);
					}
					ConstructionManager.getInstance().registerMinionEngaged(minionUuid, this.id);
					bumpTaskStateVersion();
					return bestTakeover;
				}
			}
		}

		return null;
	}

	/** Minimum lease age before a task may be taken over (prevents claim thrashing). */
	public static final long STEAL_GRACE_TICKS = 60L;
	/** Lease age after which a closer peer may take over even if the claimant is still working. */
	public static final long STALLED_LEASE_TICKS = 200L;
	/** Claimants farther than this from their task are considered away from the job site. */
	public static final double ABSENT_DISTANCE = 24.0D;
	/** Distance from the session bounding box within which a minion is considered on-site and may lock block leases. */
	public static final double ON_SITE_CLAIM_RADIUS = 14.0D;
	/** Short grace period for fast proximity takeover when requester is right next to the block and claimant is far away. */
	public static final long FAST_TAKEOVER_GRACE_TICKS = 15L;
	/** Max requester distance from task for fast proximity takeover. */
	public static final double FAST_TAKEOVER_REQUESTER_RADIUS = 6.0D;
	/** Min claimant distance from task for fast proximity takeover. */
	public static final double FAST_TAKEOVER_CLAIMANT_MIN_DISTANCE = 12.0D;
	/** Crowd-avoidance distance squared between peer claimed tasks to spread builders across the workspace. */
	public static final double PEER_SPREAD_RADIUS_SQ = 6.25D;
	/** Crowd-avoidance score penalty per nearby peer task. */
	public static final double PEER_SPREAD_PENALTY = 36.0D;

	/**
	 * Computes exact squared Euclidean distance from {@code (x, y, z)} to the nearest point on {@code box}.
	 */
	public static double squaredDistanceToBoundingBox(double x, double y, double z, BlockBox box) {
		if (box == null) {
			return 0.0D;
		}
		double cx = Math.max(box.getMinX(), Math.min(x, box.getMaxX() + 1.0D));
		double cy = Math.max(box.getMinY(), Math.min(y, box.getMaxY() + 1.0D));
		double cz = Math.max(box.getMinZ(), Math.min(z, box.getMaxZ() + 1.0D));
		double dx = x - cx;
		double dy = y - cy;
		double dz = z - cz;
		return dx * dx + dy * dy + dz * dz;
	}

	/**
	 * Returns true if {@code (x, y, z)} is within {@link #ON_SITE_CLAIM_RADIUS} blocks of {@code box}.
	 */
	public static boolean isWithinOnSiteClaimRadius(double x, double y, double z, BlockBox box) {
		return squaredDistanceToBoundingBox(x, y, z, box) <= ON_SITE_CLAIM_RADIUS * ON_SITE_CLAIM_RADIUS;
	}

	/**
	 * Returns true if {@code entity} is close enough to this session's bounding box to claim block leases.
	 */
	public boolean isMinionWithinOnSiteRadius(net.minecraft.entity.Entity entity) {
		if (entity == null) {
			return true;
		}
		if (this.worldBoundingBox != null) {
			return isWithinOnSiteClaimRadius(entity.getX(), entity.getY(), entity.getZ(), this.worldBoundingBox);
		}
		return entity.squaredDistanceTo(this.anchorPos.toCenterPos()) <= ON_SITE_CLAIM_RADIUS * ON_SITE_CLAIM_RADIUS;
	}

	/**
	 * Returns true if this session is still active and has at least one uncompleted task remaining.
	 */
	public synchronized boolean hasUnfinishedTasks() {
		return this.status == SessionStatus.ACTIVE && this.completedCount < this.tasks.size();
	}

	/**
	 * Scores a candidate ready task for spatial spreading: prefers blocks closest to the requester while
	 * penalizing cells right next to blocks other builders are already working on.
	 */
	public static double scoreCandidateTaskForMinion(
		double minionX,
		double minionY,
		double minionZ,
		BlockPos candidatePos,
		List<BlockPos> peerClaimedPositions
	) {
		double dx = (candidatePos.getX() + 0.5D) - minionX;
		double dy = (candidatePos.getY() + 0.5D) - minionY;
		double dz = (candidatePos.getZ() + 0.5D) - minionZ;
		double score = dx * dx + dy * dy + dz * dz;
		if (peerClaimedPositions != null) {
			for (BlockPos peerPos : peerClaimedPositions) {
				double pdx = candidatePos.getX() - peerPos.getX();
				double pdy = candidatePos.getY() - peerPos.getY();
				double pdz = candidatePos.getZ() - peerPos.getZ();
				if (pdx * pdx + pdy * pdy + pdz * pdz <= PEER_SPREAD_RADIUS_SQ) {
					score += PEER_SPREAD_PENALTY;
				}
			}
		}
		return score;
	}

	/**
	 * Computes an approach coordinate toward the nearest unfinished task so commuting minions head straight
	 * to active work without locking a block lease while far away.
	 */
	public synchronized net.minecraft.util.math.Vec3d findApproachPointForMinion(net.minecraft.entity.Entity entity) {
		if (entity == null) {
			return this.anchorPos.toCenterPos().add(0.0D, 1.5D, 0.0D);
		}
		BlockPos nearest = null;
		double bestDistSq = Double.MAX_VALUE;
		// Scan active frontier layer first (instead of all N tasks)
		for (Map<Long, List<ConstructionTask>> sectorMap : this.pendingByLayerAndSector.values()) {
			for (List<ConstructionTask> bucket : sectorMap.values()) {
				for (ConstructionTask task : bucket) {
					if (!task.isCompleted()) {
						double dSq = entity.squaredDistanceTo(task.getWorldPos().toCenterPos());
						if (dSq < bestDistSq) {
							bestDistSq = dSq;
							nearest = task.getWorldPos();
						}
					}
				}
			}
			if (nearest != null) {
				break;
			}
		}
		if (nearest == null) {
			for (ConstructionTask task : this.claimedTasks) {
				if (!task.isCompleted()) {
					double dSq = entity.squaredDistanceTo(task.getWorldPos().toCenterPos());
					if (dSq < bestDistSq) {
						bestDistSq = dSq;
						nearest = task.getWorldPos();
					}
				}
			}
		}
		BlockPos target = nearest != null ? nearest : this.anchorPos;
		return new net.minecraft.util.math.Vec3d(target.getX() + 0.5D, target.getY() + 1.5D, target.getZ() + 0.5D);
	}

	/**
	 * Pure threshold evaluator for fast proximity takeover vs standard absent-claimant takeover.
	 */
	public static boolean shouldAllowProximityTakeover(long age, double requesterDistSq, double claimantDistSq) {
		if (age > STALLED_LEASE_TICKS) {
			return true;
		}
		if (requesterDistSq >= claimantDistSq) {
			return false;
		}
		if (age >= FAST_TAKEOVER_GRACE_TICKS
			&& requesterDistSq <= FAST_TAKEOVER_REQUESTER_RADIUS * FAST_TAKEOVER_REQUESTER_RADIUS
			&& claimantDistSq >= FAST_TAKEOVER_CLAIMANT_MIN_DISTANCE * FAST_TAKEOVER_CLAIMANT_MIN_DISTANCE) {
			return true;
		}
		return age >= STEAL_GRACE_TICKS && claimantDistSq > ABSENT_DISTANCE * ABSENT_DISTANCE;
	}

	/**
	 * Decides whether a task's current claimant is effectively absent so an on-site peer may finish it.
	 * A claimant is absent when it is unloaded/dead, no longer building (sitting, fighting, recalled),
	 * stranded far from the task, or has held the lease too long while the requester is closer.
	 */
	public static boolean isClaimantAbsent(ServerWorld world, ConstructionTask task, net.minecraft.entity.Entity requester, long currentTick) {
		long age = currentTick - task.getClaimTick();
		if (age < FAST_TAKEOVER_GRACE_TICKS) {
			return false;
		}
		UUID claimantId = task.getClaimedBy();
		if (claimantId == null) {
			return true;
		}
		net.minecraft.entity.Entity claimantEntity = world.getEntity(claimantId);
		if (!(claimantEntity instanceof MinionEntity claimant) || !claimant.isAlive()) {
			return true;
		}
		if (claimant.isSitting() || !claimant.isActivelyBuilding()) {
			return true;
		}
		// 1. If stalled for over STALLED_LEASE_TICKS (10 seconds), an active peer may take over immediately
		if (age > STALLED_LEASE_TICKS) {
			return true;
		}
		net.minecraft.util.math.Vec3d center = task.getWorldPos().toCenterPos();
		double claimantDistSq = claimant.squaredDistanceTo(center);
		double requesterDistSq = requester.squaredDistanceTo(center);
		if (requesterDistSq >= claimantDistSq) {
			return false;
		}
		if (requesterDistSq <= FAST_TAKEOVER_REQUESTER_RADIUS * FAST_TAKEOVER_REQUESTER_RADIUS
			&& claimantDistSq >= FAST_TAKEOVER_CLAIMANT_MIN_DISTANCE * FAST_TAKEOVER_CLAIMANT_MIN_DISTANCE) {
			return true;
		}
		return age >= STEAL_GRACE_TICKS && claimantDistSq > ABSENT_DISTANCE * ABSENT_DISTANCE;
	}

	/**
	 * Determines whether a construction or deconstruction task's physical prerequisites are satisfied.
	 *
	 * @param task  The task to evaluate.
	 * @param world The server world to inspect.
	 * @return True if the block can be physically operated on now.
	 */
	public boolean isTaskReady(ConstructionTask task, World world) {
		if (this.mode == SessionMode.DISMANTLE) {
			return isDismantleTaskReady(task, world);
		}
		return isBuildTaskReady(task, world);
	}

	/**
	 * Determines whether a construction task's physical prerequisites are satisfied.
	 * Ensures hanging blocks have ceiling support and elevated blocks have foundations or prior layers placed.
	 *
	 * @param task  The task to evaluate.
	 * @param world The server world to inspect.
	 * @return True if the block can be physically placed now.
	 */
	public boolean isBuildTaskReady(ConstructionTask task, World world) {
		if (world == null) {
			return true;
		}
		BlockPos targetPos = task.getWorldPos();
		if (!world.isChunkLoaded(targetPos.getX() >> 4, targetPos.getZ() >> 4)) {
			return false;
		}
		BlueprintBlock bpBlock = task.getBlueprintBlock();
		BlockState targetState = bpBlock.state();

		// 0. Blueprint support-task dependency check (handles levers, buttons, pressure plates, torches,
		// redstone, rails, signs, banners, ladders, hanging lanterns, etc. both above ground and underground):
		// Never allow an attached block to place onto natural underground dirt/stone while the blueprint's
		// own supporting wall/floor/ceiling task at that neighbor offset is still uncompleted.
		if (hasMissingRequiredBlueprintSupport(task, targetState, world)) {
			return false;
		}

		// 1. Hanging blocks MUST have overhead solid support already in the world
		if (bpBlock.isHanging()) {
			BlockPos overhead = targetPos.up();
			return !world.getBlockState(overhead).isAir();
		}

		// 1.5 Physical Support Dependencies for fragile / gravity-affected blocks
		if (targetState != null) {
			// Gravity/Falling blocks (Sand, Gravel, Concrete Powder, Anvil) must have solid support beneath
			if (targetState.getBlock() instanceof net.minecraft.block.FallingBlock) {
				BlockPos underneath = targetPos.down();
				BlockState underState = world.getBlockState(underneath);
				if (underState.isAir() || !underState.isSolidBlock(world, underneath)) {
					return false;
				}
			}

			// Double-block upper halves: require lower half placed underneath
			if (targetState.contains(net.minecraft.state.property.Properties.DOUBLE_BLOCK_HALF)
					&& targetState.get(net.minecraft.state.property.Properties.DOUBLE_BLOCK_HALF) == net.minecraft.block.enums.DoubleBlockHalf.UPPER) {
				BlockPos underneath = targetPos.down();
				if (world.getBlockState(underneath).isAir()) {
					return false;
				}
			}

			// Bed head: requires foot block placed
			if (targetState.contains(net.minecraft.block.BedBlock.PART)
					&& targetState.get(net.minecraft.block.BedBlock.PART) == net.minecraft.block.enums.BedPart.HEAD) {
				Direction facing = targetState.get(net.minecraft.block.BedBlock.FACING);
				BlockPos footPos = targetPos.offset(facing.getOpposite());
				if (world.getBlockState(footPos).isAir()) {
					return false;
				}
			}

			// Potted plants: require solid support underneath
			if (targetState.getBlock() instanceof net.minecraft.block.FlowerPotBlock) {
				BlockPos underneath = targetPos.down();
				if (world.getBlockState(underneath).isAir()) {
					return false;
				}
			}

			// Crops (Wheat, Carrots, Potatoes, Beetroots, Stems, Modded Crops) MUST have Farmland or valid modded soil directly underneath
			if (targetState.getBlock() instanceof net.minecraft.block.CropBlock
					|| targetState.getBlock() instanceof net.minecraft.block.StemBlock
					|| targetState.getBlock() instanceof net.minecraft.block.AttachedStemBlock) {
				BlockPos underneath = targetPos.down();
				if (!world.getBlockState(underneath).isOf(net.minecraft.block.Blocks.FARMLAND)
						&& !targetState.canPlaceAt(world, targetPos)) {
					return false;
				}
			}

			// Nether wart must have Soul Sand directly underneath
			if (targetState.getBlock() instanceof net.minecraft.block.NetherWartBlock && targetState.isOf(net.minecraft.block.Blocks.NETHER_WART)) {
				BlockPos underneath = targetPos.down();
				if (!world.getBlockState(underneath).isOf(net.minecraft.block.Blocks.SOUL_SAND)) {
					return false;
				}
			}

			// Cocoa Beans must have a Jungle Log/Wood on attached face
			if (targetState.getBlock() instanceof net.minecraft.block.CocoaBlock) {
				net.minecraft.util.math.Direction facing = targetState.get(net.minecraft.block.CocoaBlock.FACING);
				BlockPos logPos = targetPos.offset(facing);
				BlockState logState = world.getBlockState(logPos);
				if (!logState.isOf(net.minecraft.block.Blocks.JUNGLE_LOG)
						&& !logState.isOf(net.minecraft.block.Blocks.STRIPPED_JUNGLE_LOG)
						&& !logState.isOf(net.minecraft.block.Blocks.JUNGLE_WOOD)
						&& !logState.isOf(net.minecraft.block.Blocks.STRIPPED_JUNGLE_WOOD)) {
					return false;
				}
			}
		}

		// 2. Base layer (effective Y <= 0) can always be placed
		if (bpBlock.getEffectiveY() <= 0) {
			return true;
		}

		// 3. Elevated non-hanging blocks: either a real (non-unbuilt-blueprint) block below is solid,
		// or all structural tasks on strictly lower effective layers are completed.
		// Never let un-replaced underground dirt at an uncompleted floor/wall task bypass lower layers,
		// and never let support-dependent detail blocks skip structural layer ordering.
		if (!bpBlock.isHanging() && !com.example.blueprint.BlockJoiningHelper.isSupportDependentDetailBlock(targetState)) {
			BlockPos underneath = targetPos.down();
			if (!world.getBlockState(underneath).isAir() && !hasUncompletedTaskAt(underneath)) {
				return true;
			}
		}

		// Check if any unfinished structural tasks exist at strictly lower effective Y offsets (O(1) via layer map)
		int targetEffectiveY = bpBlock.getEffectiveY();
		return !hasUncompletedStructuralTaskBelow(targetEffectiveY);
	}

	private boolean hasUncompletedStructuralTaskBelow(int targetEffectiveY) {
		java.util.NavigableMap<Integer, Integer> lower = this.uncompletedStructuralByLayer.headMap(targetEffectiveY, false);
		if (lower.isEmpty()) {
			return false;
		}
		// Lazily verify against tasks in case a unit test mutated ConstructionTask.complete() directly
		java.util.Iterator<Map.Entry<Integer, Integer>> it = lower.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Integer, Integer> e = it.next();
			int layer = e.getKey();
			List<ConstructionTask> layerTasks = this.structuralTasksByLayer.get(layer);
			if (layerTasks == null || layerTasks.isEmpty()) {
				it.remove();
				continue;
			}
			boolean anyUncompleted = false;
			for (int i = layerTasks.size() - 1; i >= 0; i--) {
				ConstructionTask st = layerTasks.get(i);
				if (st.isCompleted()) {
					int last = layerTasks.size() - 1;
					layerTasks.set(i, layerTasks.get(last));
					layerTasks.remove(last);
				} else {
					anyUncompleted = true;
					break;
				}
			}
			if (anyUncompleted) {
				return true;
			}
			it.remove();
		}
		return false;
	}

	private static Map<BlockPos, List<ConstructionTask>> buildTasksByWorldPos(List<ConstructionTask> taskList) {
		if (taskList == null || taskList.isEmpty()) {
			return Collections.emptyMap();
		}
		Map<BlockPos, List<ConstructionTask>> map = new java.util.HashMap<>(taskList.size() * 2);
		for (ConstructionTask t : taskList) {
			map.computeIfAbsent(t.getWorldPos(), k -> new ArrayList<>(1)).add(t);
		}
		return Collections.unmodifiableMap(map);
	}

	/**
	 * Returns true if this session contains any task at {@code pos}.
	 */
	public boolean hasBlueprintTaskAt(BlockPos pos) {
		return pos != null && this.tasksByWorldPos.containsKey(pos);
	}

	/**
	 * Returns true if this session has at least one uncompleted task at {@code pos}.
	 */
	public boolean hasUncompletedTaskAt(BlockPos pos) {
		if (pos == null) {
			return false;
		}
		List<ConstructionTask> atPos = this.tasksByWorldPos.get(pos);
		if (atPos == null || atPos.isEmpty()) {
			return false;
		}
		for (ConstructionTask t : atPos) {
			if (!t.isCompleted()) {
				return true;
			}
		}
		return false;
	}

	private boolean hasTaskDependingDirectlyOn(ConstructionTask candidateSupport, BlockPos pos) {
		if (candidateSupport == null || candidateSupport.getBlueprintBlock() == null) {
			return false;
		}
		BlockState supportState = candidateSupport.getBlueprintBlock().state();
		List<Direction> backDirs = com.example.blueprint.BlockJoiningHelper.getRequiredSupportDirections(supportState);
		if (backDirs.isEmpty()) {
			return false;
		}
		BlockPos supportPos = candidateSupport.getWorldPos();
		for (Direction backDir : backDirs) {
			if (supportPos.offset(backDir).equals(pos)) {
				return true;
			}
		}
		return false;
	}

	private boolean hasMissingRequiredBlueprintSupport(ConstructionTask task, BlockState targetState, World world) {
		List<Direction> supportDirs = com.example.blueprint.BlockJoiningHelper.getRequiredSupportDirections(targetState);
		if (supportDirs.isEmpty()) {
			return false;
		}
		BlockPos targetPos = task.getWorldPos();
		if (com.example.blueprint.BlockJoiningHelper.requiresAnySupportDirection(targetState)) {
			boolean anyBlueprintFace = false;
			for (Direction dir : supportDirs) {
				BlockPos supportPos = targetPos.offset(dir);
				List<ConstructionTask> supportTasks = this.tasksByWorldPos.get(supportPos);
				if (supportTasks != null && !supportTasks.isEmpty()) {
					anyBlueprintFace = true;
					for (ConstructionTask st : supportTasks) {
						if (st.isCompleted() || hasTaskDependingDirectlyOn(st, targetPos)) {
							return false;
						}
					}
				} else if (world != null && !world.getBlockState(supportPos).isAir()) {
					return false;
				}
			}
			return anyBlueprintFace;
		}

		for (Direction dir : supportDirs) {
			BlockPos supportPos = targetPos.offset(dir);
			List<ConstructionTask> supportTasks = this.tasksByWorldPos.get(supportPos);
			if (supportTasks != null && !supportTasks.isEmpty()) {
				for (ConstructionTask st : supportTasks) {
					if (!st.isCompleted() && !hasTaskDependingDirectlyOn(st, targetPos)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	private synchronized int reopenBrokenSupportDependentTasks(World world) {
		if (this.mode != SessionMode.BUILD || world == null) {
			return 0;
		}
		int reopened = 0;
		for (ConstructionTask task : this.tasks) {
			if (!task.isCompleted() || task.getBlueprintBlock() == null) {
				continue;
			}
			BlockState targetState = task.getBlueprintBlock().state();
			if (targetState == null || targetState.isAir()
					|| !com.example.blueprint.BlockJoiningHelper.isSupportDependentDetailBlock(targetState)) {
				continue;
			}
			BlockPos pos = task.getWorldPos();
			if (!world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) {
				continue;
			}
			BlockState worldState = world.getBlockState(pos);
			if ((worldState.isAir() || worldState.isLiquid()) && targetState.canPlaceAt(world, pos)) {
				if (reopenTaskInternal(task, 2)) {
					reopened++;
				}
			}
		}
		return reopened;
	}

	private static boolean isNonStructuralDetail(BlockState state) {
		if (state == null) return false;
		if (com.example.blueprint.BlockJoiningHelper.isSupportDependentDetailBlock(state)) {
			return true;
		}
		net.minecraft.block.Block b = state.getBlock();
		return b instanceof net.minecraft.block.AnvilBlock
			|| b instanceof net.minecraft.block.CropBlock
			|| b instanceof net.minecraft.block.StemBlock
			|| b instanceof net.minecraft.block.AttachedStemBlock
			|| b instanceof net.minecraft.block.CocoaBlock
			|| b instanceof net.minecraft.block.SugarCaneBlock
			|| b instanceof net.minecraft.block.BlastFurnaceBlock
			|| b instanceof net.minecraft.block.GrindstoneBlock
			|| b instanceof net.minecraft.block.SmithingTableBlock
			|| b instanceof net.minecraft.block.ChestBlock
			|| b instanceof net.minecraft.block.BarrelBlock
			|| b instanceof net.minecraft.block.BedBlock
			|| b instanceof net.minecraft.block.CraftingTableBlock
			|| b instanceof net.minecraft.block.FurnaceBlock
			|| b instanceof net.minecraft.block.SmokerBlock
			|| b instanceof net.minecraft.block.FletchingTableBlock
			|| b instanceof net.minecraft.block.CartographyTableBlock
			|| b instanceof net.minecraft.block.BrewingStandBlock
			|| b instanceof net.minecraft.block.CauldronBlock
			|| b instanceof net.minecraft.block.LanternBlock
			|| b instanceof net.minecraft.block.TorchBlock
			|| b instanceof net.minecraft.block.FlowerPotBlock
			|| b instanceof net.minecraft.block.CampfireBlock;
	}

	/**
	 * Determines whether a block state is indestructible / unbreakable (e.g. Bedrock, barrier, end portal,
	 * or any block with negative hardness < 0.0F) and must never be broken or dismantled.
	 *
	 * @param state The block state to evaluate.
	 * @param world The world instance (may be null).
	 * @param pos   The block position (may be null).
	 * @return True if the block is indestructible or bedrock.
	 */
	public static boolean isIndestructible(BlockState state, World world, BlockPos pos) {
		if (state == null) {
			return false;
		}
		try {
			if (state.isOf(Blocks.BEDROCK)) {
				return true;
			}
		} catch (Throwable ignored) {}
		try {
			if (world != null && pos != null) {
				return state.getHardness(world, pos) < 0.0F;
			}
			return state.getBlock().getHardness() < 0.0F;
		} catch (Throwable e) {
			return false;
		}
	}

	/**
	 * Determines whether a block at the given position in the world is indestructible or bedrock.
	 *
	 * @param world The server world.
	 * @param pos   The world position to check.
	 * @return True if the block at pos is indestructible or bedrock.
	 */
	public static boolean isIndestructible(World world, BlockPos pos) {
		if (world == null || pos == null) {
			return false;
		}
		return isIndestructible(world.getBlockState(pos), world, pos);
	}

	/**
	 * Determines whether a deconstruction task's prerequisites are met.
	 * Executes in top-down reverse topological order, verifying that all upper
	 * blocks and hanging decorations are cleared before supporting structures are removed.
	 *
	 * @param task  The deconstruction task to evaluate.
	 * @param world The server world to inspect.
	 * @return True if the block is physically safe to dismantle now.
	 */
	public boolean isDismantleTaskReady(ConstructionTask task, World world) {
		if (task == null) {
			return false;
		}

		BlueprintBlock bpBlock = task.getBlueprintBlock();
		BlockPos targetPos = task.getWorldPos();

		// Safeguard: Indestructible blocks (hardness < 0.0F or Blocks.BEDROCK) and flowing fluids must never be marked ready for dismantling
		boolean isFlowingBp = isFluid(bpBlock.state()) && !bpBlock.state().getFluidState().isStill();
		if (isIndestructible(bpBlock.state(), world, targetPos) || isFlowingBp) {
			return false;
		}
		if (world != null) {
			if (!world.isChunkLoaded(targetPos.getX() >> 4, targetPos.getZ() >> 4)) {
				return false;
			}
			BlockState worldState = world.getBlockState(targetPos);
			boolean isFlowingWorld = isFluid(worldState) && !worldState.getFluidState().isStill();
			if (isIndestructible(worldState, world, targetPos) || isFlowingWorld) {
				return false;
			}
		}

		// 1. If any non-hanging block resting directly above this block in the blueprint is not yet completed (dismantled),
		// we cannot dismantle this supporting block. (O(1) via tasksByWorldPos)
		if (!bpBlock.isHanging()) {
			BlockPos abovePos = targetPos.up();
			List<ConstructionTask> aboveTasks = this.tasksByWorldPos.get(abovePos);
			if (aboveTasks != null) {
				for (ConstructionTask other : aboveTasks) {
					if (!other.isCompleted() && !other.getBlueprintBlock().isHanging()) {
						if (world != null && world.isChunkLoaded(abovePos.getX() >> 4, abovePos.getZ() >> 4)
							&& (isFluid(world.getBlockState(abovePos)) ? !world.getBlockState(abovePos).getFluidState().isStill() : isAutoCompletableDismantleWorldState(world, abovePos))) {
							markTaskCompletedInternal(other);
							continue;
						}
						return false;
					}
				}
			}
		}

		// 2. If any hanging block (e.g. lantern) is attached underneath this block and not yet dismantled,
		// the hanging decoration must be removed first before the ceiling block is broken. (O(1) via tasksByWorldPos)
		BlockPos belowPos = targetPos.down();
		List<ConstructionTask> belowTasks = this.tasksByWorldPos.get(belowPos);
		if (belowTasks != null) {
			for (ConstructionTask other : belowTasks) {
				if (!other.isCompleted() && other.getBlueprintBlock().isHanging()) {
					if (world != null && isAutoCompletableDismantleWorldState(world, belowPos)) {
						markTaskCompletedInternal(other);
						continue;
					}
					return false;
				}
			}
		}

		// 3. Enforce top-down column clearance via O(1)/O(column height) per-(X, Z) column index
		int targetEffectiveY = bpBlock.getEffectiveY();
		long colKey = packXZ(targetPos.getX(), targetPos.getZ());
		List<ConstructionTask> column = this.dismantleColumns.get(colKey);
		if (column != null && !column.isEmpty()) {
			int startIdx = this.dismantleColumnTopIdx.getOrDefault(colKey, 0);
			int newStartIdx = startIdx;
			boolean advanced = false;
			for (int i = startIdx; i < column.size(); i++) {
				ConstructionTask other = column.get(i);
				int otherY = other.getWorldPos().getY();
				if (otherY <= targetPos.getY()) {
					break;
				}
				if (other.isCompleted()) {
					if (!advanced) {
						newStartIdx = i + 1;
					}
					continue;
				}
				if (world != null && isAutoCompletableDismantleWorldState(world, other.getWorldPos())) {
					markTaskCompletedInternal(other);
					if (!advanced) {
						newStartIdx = i + 1;
					}
					continue;
				}
				advanced = true;
				if (newStartIdx != startIdx) {
					this.dismantleColumnTopIdx.put(colKey, newStartIdx);
				}
				return false;
			}
			if (newStartIdx != startIdx) {
				this.dismantleColumnTopIdx.put(colKey, newStartIdx);
			}

			// 4. On the same effective Y layer, hanging blocks in the same column must be dismantled before ceiling blocks
			if (!bpBlock.isHanging()) {
				for (int i = newStartIdx; i < column.size(); i++) {
					ConstructionTask other = column.get(i);
					if (!other.isCompleted() && other.getBlueprintBlock().isHanging()
							&& other.getBlueprintBlock().getEffectiveY() == targetEffectiveY) {
						if (world != null && isAutoCompletableDismantleWorldState(world, other.getWorldPos())) {
							markTaskCompletedInternal(other);
							continue;
						}
						return false;
					}
				}
			}
		}

		return true;
	}

	private boolean isAutoCompletableDismantleWorldState(World world, BlockPos pos) {
		if (!world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) {
			return false;
		}
		BlockState state = world.getBlockState(pos);
		boolean isFlowing = isFluid(state) && !state.getFluidState().isStill();
		boolean isNotCurated = !this.curatedBlockIds.isEmpty()
			&& !this.curatedBlockIds.contains(net.minecraft.registry.Registries.BLOCK.getId(state.getBlock()));
		return state.isAir() || isFlowing || isIndestructible(world, pos) || isNotCurated;
	}

	/**
	 * Releases a previously claimed task back to the pending queue.
	 *
	 * @param task The task to release.
	 */
	public synchronized void releaseTask(ConstructionTask task) {
		if (task != null && this.tasksByWorldPos.containsKey(task.getWorldPos())) {
			UUID prevOwner = task.getClaimedBy();
			task.release();
			trackRelease(task, prevOwner);
		}
	}

	/**
	 * Releases a task only if the given minion still holds its lease (a peer may have taken it over).
	 *
	 * @param task       The task to release.
	 * @param minionUuid The minion releasing it.
	 */
	public synchronized void releaseTask(ConstructionTask task, UUID minionUuid) {
		if (task != null && this.tasksByWorldPos.containsKey(task.getWorldPos())) {
			if (task.releaseIfOwnedBy(minionUuid)) {
				trackRelease(task, minionUuid);
			}
		}
	}

	/**
	 * Marks a construction task as completed and checks for overall session completion.
	 *
	 * @param task  The completed construction task.
	 * @param world The server world where construction occurred.
	 */
	public synchronized void completeTask(ConstructionTask task, ServerWorld world) {
		if (task != null && this.tasksByWorldPos.containsKey(task.getWorldPos()) && !task.isCompleted()) {
			net.minecraft.item.Item completedReqItem = task.getBlueprintBlock().getRequiredItem();
			if (completedReqItem != null && completedReqItem != net.minecraft.item.Items.AIR) {
				clearMissingResource(completedReqItem);
			}
			if (task.getClaimedBy() != null) {
				this.participatingMinions.add(task.getClaimedBy());
			}
			markTaskCompletedInternal(task);
			this.lastActivityTick = world.getTime();
			this.awaitingResources = false;
			this.stallWaitStartTick = -1L;
			this.awaitingNoticeSent = false;

			// If completing the lower half of a door, auto-complete the corresponding upper half task (O(1))
			BlockState state = task.getBlueprintBlock().state();
			if (this.mode == SessionMode.BUILD && state.getBlock() instanceof DoorBlock && state.contains(DoorBlock.HALF) && state.get(DoorBlock.HALF) == DoubleBlockHalf.LOWER) {
				BlockPos upperPos = task.getWorldPos().up();
				List<ConstructionTask> upperTasks = this.tasksByWorldPos.get(upperPos);
				if (upperTasks != null) {
					for (ConstructionTask other : upperTasks) {
						if (!other.isCompleted()) {
							BlockState otherState = other.getBlueprintBlock().state();
							if (otherState.getBlock() instanceof DoorBlock && otherState.contains(DoorBlock.HALF) && otherState.get(DoorBlock.HALF) == DoubleBlockHalf.UPPER) {
								markTaskCompletedInternal(other);
								break;
							}
						}
					}
				}
			}

			// If completing a bed part, auto-complete the corresponding other bed part task (O(1))
			if (state.getBlock() instanceof BedBlock && state.contains(BedBlock.PART)) {
				Direction facing = state.get(BedBlock.FACING);
				net.minecraft.block.enums.BedPart part = state.get(BedBlock.PART);
				BlockPos otherPos = (part == net.minecraft.block.enums.BedPart.FOOT) ? task.getWorldPos().offset(facing) : task.getWorldPos().offset(facing.getOpposite());
				List<ConstructionTask> otherTasks = this.tasksByWorldPos.get(otherPos);
				if (otherTasks != null) {
					for (ConstructionTask other : otherTasks) {
						if (!other.isCompleted()) {
							BlockState otherState = other.getBlueprintBlock().state();
							if (otherState.getBlock() instanceof BedBlock) {
								markTaskCompletedInternal(other);
								break;
							}
						}
					}
				}
			}

			// Only run full-world bounding-box verification when task count hits 100%, never on every single mined block
			boolean allDone = this.completedCount >= this.tasks.size();
			if (allDone && this.mode == SessionMode.DISMANTLE) {
				allDone = isDismantleCompleteOrOnlyRefilledFluids(world);
			} else if (allDone && this.mode == SessionMode.BUILD) {
				if (reopenBrokenSupportDependentTasks(world) > 0) {
					allDone = false;
				}
			}

			if (allDone) {
				this.status = SessionStatus.COMPLETED;
				ConstructionManager.getInstance().completeSession(this, world);
			}
		}
	}

	/**
	 * Re-queues tasks that have been claimed longer than the given timeout duration
	 * (e.g. minion worker was killed, fell into lava, or became unreachable).
	 */
	public synchronized void cleanStaleClaims(long currentTick, long timeoutTicks) {
		if (this.status != SessionStatus.ACTIVE || this.claimedTasks.isEmpty()) {
			return;
		}
		List<ConstructionTask> toRelease = null;
		for (ConstructionTask task : this.claimedTasks) {
			if (task.isClaimed() && (currentTick - task.getClaimTick() > timeoutTicks)) {
				if (toRelease == null) toRelease = new ArrayList<>();
				toRelease.add(task);
			}
		}
		if (toRelease != null) {
			for (ConstructionTask task : toRelease) {
				UUID prevOwner = task.getClaimedBy();
				task.release();
				trackRelease(task, prevOwner);
			}
		}
	}

	/**
	 * Cancels this construction session.
	 */
	public synchronized void cancel() {
		this.status = SessionStatus.CANCELLED;
		this.awaitingResources = false;
		this.stallWaitStartTick = -1L;
		this.awaitingNoticeSent = false;
		this.missingResourceExpiryTicks.clear();
		this.missingResourcesSyncDirty = false;
		if (!this.claimedTasks.isEmpty()) {
			List<ConstructionTask> active = new ArrayList<>(this.claimedTasks);
			this.claimedTasks.clear();
			this.claimedCountBySector.clear();
			for (ConstructionTask task : active) {
				UUID prevOwner = task.getClaimedBy();
				if (task.isClaimed()) {
					task.release();
				}
				if (prevOwner != null) {
					ConstructionManager.getInstance().unregisterMinionEngaged(prevOwner, this.id);
				}
			}
		}
		bumpTaskStateVersion();
	}

	public boolean isAwaitingResources() {
		return this.awaitingResources;
	}

	public long getStallWaitStartTick() {
		return this.stallWaitStartTick;
	}

	public boolean consumeAwaitingNoticeSent() {
		if (this.awaitingNoticeSent) {
			return false;
		}
		this.awaitingNoticeSent = true;
		return true;
	}

	public synchronized boolean hasAnyClaimedTask() {
		pruneStaleClaimedTasks();
		return !this.claimedTasks.isEmpty();
	}

	/**
	 * Returns true if this session has active work for {@code minionUuid} right now:
	 * Creative/Dismantle sessions, peer claimed tasks, or at least one ready task not on deficiency cooldown.
	 */
	public synchronized boolean hasWorkableTaskForMinion(World world, UUID minionUuid, long currentTick) {
		if (this.status != SessionStatus.ACTIVE) {
			return false;
		}
		if (this.creative || this.mode == SessionMode.DISMANTLE) {
			return true;
		}
		if (this.awaitingResources) {
			return false;
		}
		pruneStaleClaimedTasks();
		for (ConstructionTask task : this.claimedTasks) {
			if (Objects.equals(task.getClaimedBy(), minionUuid)) {
				return true;
			}
		}
		boolean anyClaimed = !this.claimedTasks.isEmpty();
		for (Map<Long, List<ConstructionTask>> sectorMap : this.pendingByLayerAndSector.values()) {
			for (List<ConstructionTask> bucket : sectorMap.values()) {
				for (ConstructionTask task : bucket) {
					if (task.isPending() && isTaskReady(task, world)) {
						if (minionUuid == null || !task.hasDeficiencyCooldown(minionUuid, currentTick)) {
							return true;
						}
					}
				}
			}
		}
		return anyClaimed;
	}

	/**
	 * Advances the 30-second stall wait timer when a Survival BUILD session has unfinished tasks
	 * but no currently workable tasks (all ready tasks are on deficiency cooldown and no peer holds a task).
	 */
	public synchronized boolean noteResourceStallIfIdle(World world, long currentTick) {
		if (this.creative || this.mode != SessionMode.BUILD || this.status != SessionStatus.ACTIVE) {
			return false;
		}
		if (this.awaitingResources) {
			return true;
		}
		if (!hasUnfinishedTasks() || hasAnyClaimedTask()) {
			return false;
		}
		boolean anyReadyWithoutCooldown = false;
		boolean anyReadyOnCooldown = false;
		outer:
		for (Map<Long, List<ConstructionTask>> sectorMap : this.pendingByLayerAndSector.values()) {
			for (List<ConstructionTask> bucket : sectorMap.values()) {
				for (ConstructionTask task : bucket) {
					if (task.isPending() && isTaskReady(task, world)) {
						if (task.hasAnyDeficiencyCooldown(currentTick)) {
							anyReadyOnCooldown = true;
						} else {
							anyReadyWithoutCooldown = true;
							break outer;
						}
					}
				}
			}
		}
		if (anyReadyWithoutCooldown) {
			this.stallWaitStartTick = -1L;
			return false;
		}
		if (!anyReadyOnCooldown && !hasTrackedMissingResources()) {
			return false;
		}
		if (this.stallWaitStartTick < 0L) {
			this.stallWaitStartTick = currentTick;
		}
		if (currentTick - this.stallWaitStartTick >= RESOURCE_WAIT_BEFORE_ROAM_TICKS) {
			this.awaitingResources = true;
			bumpTaskStateVersion();
			return true;
		}
		return false;
	}

	/**
	 * Wakes this session out of {@code awaitingResources} / deficiency cooldowns so builders immediately retry.
	 */
	public synchronized void resumeFromResourceWait(long currentTick) {
		this.awaitingResources = false;
		this.stallWaitStartTick = -1L;
		this.awaitingNoticeSent = false;
		this.lastStallProbeSignature = 0;
		this.lastActivityTick = currentTick;
		for (Map<Long, List<ConstructionTask>> sectorMap : this.pendingByLayerAndSector.values()) {
			for (List<ConstructionTask> bucket : sectorMap.values()) {
				for (ConstructionTask task : bucket) {
					if (!task.isCompleted()) {
						task.clearAllDeficiencyCooldowns();
					}
				}
			}
		}
		if (this.mode == SessionMode.BUILD) {
			reconcileRemainingItemCounts();
		}
		bumpTaskStateVersion();
	}

	/**
	 * Checks whether at least one ready pending task in this Survival BUILD session has its required item
	 * (or a newly arrived crafting/transformation ingredient) available in nearby chests or owner minion backpacks.
	 */
	public synchronized boolean hasAvailableMaterialForAnyReadyTask(ServerWorld world) {
		if (world == null || this.creative || this.mode != SessionMode.BUILD || this.status != SessionStatus.ACTIVE) {
			return false;
		}
		Map<net.minecraft.item.Item, Integer> available = new java.util.HashMap<>(
			com.example.entity.ai.logistics.MinionInventoryStorageHelper.countItemsInNearbyContainersCached(
				world,
				this.anchorPos,
				com.example.entity.ai.logistics.MinionHarvestingHelper.VILLAGE_CONTAINER_SEARCH_RADIUS,
				com.example.entity.ai.logistics.MinionHarvestingHelper.VILLAGE_CONTAINER_VERTICAL_RADIUS,
				this.ownerUuid
			)
		);
		net.minecraft.util.math.Box minionBox = new net.minecraft.util.math.Box(this.anchorPos).expand(64.0D);
		long carriedFuel = 0L;
		for (com.example.entity.custom.MinionEntity m : world.getEntitiesByClass(
			com.example.entity.custom.MinionEntity.class,
			minionBox,
			m -> m != null && m.isAlive() && m.isTamed() && Objects.equals(this.ownerUuid, m.getOwnerUuid())
		)) {
			carriedFuel += Math.max(0, m.getFurnaceFuelTicks());
			net.minecraft.inventory.SimpleInventory inv = m.getInventory();
			if (inv == null) continue;
			for (int i = 0; i < inv.size(); i++) {
				net.minecraft.item.ItemStack st = inv.getStack(i);
				if (st != null && !st.isEmpty()) {
					available.merge(st.getItem(), st.getCount(), Integer::sum);
				}
			}
		}
		Set<net.minecraft.item.Item> readyRequired = new java.util.LinkedHashSet<>();
		for (Map<Long, List<ConstructionTask>> sectorMap : this.pendingByLayerAndSector.values()) {
			for (List<ConstructionTask> bucket : sectorMap.values()) {
				for (ConstructionTask task : bucket) {
					if (task.isPending() && isTaskReady(task, world)) {
						net.minecraft.item.Item req = task.getBlueprintBlock().getRequiredItem();
						if (req != null && req != net.minecraft.item.Items.AIR) {
							readyRequired.add(req);
						} else {
							return true;
						}
					}
				}
			}
		}
		if (hasAnyAvailableItemInPool(readyRequired, available)) {
			return true;
		}
		int sig = available.hashCode() ^ readyRequired.hashCode() ^ Long.hashCode(carriedFuel);
		if (sig != this.lastStallProbeSignature) {
			this.lastStallProbeSignature = sig;
			Map<net.minecraft.item.Item, Integer> directNeeds = getRemainingDirectNeedsSnapshot();
			for (net.minecraft.item.Item req : readyRequired) {
				if (com.example.entity.ai.logistics.VanillaCraftabilitySolver.isVanillaItem(req)) {
					com.example.entity.ai.logistics.VanillaCraftabilitySolver.CraftEstimate est =
						com.example.entity.ai.logistics.VanillaCraftabilitySolver.solveSingleItem(world, available, carriedFuel, req, 1, directNeeds);
					if (est.craftableCount() > 0) {
						return true;
					}
				} else {
					for (net.minecraft.item.Item ing : com.example.entity.ai.logistics.MinionBlockTransformHelper.getCraftingIngredients(req)) {
						if (ing != null && available.getOrDefault(ing, 0) > 0) {
							return true;
						}
					}
				}
			}
		}
		return false;
	}

	/** Pure testable check: returns true if any required item is directly present in {@code available}. */
	public static boolean hasAnyAvailableItemInPool(
		Set<net.minecraft.item.Item> readyRequired,
		Map<net.minecraft.item.Item, Integer> available
	) {
		if (readyRequired == null || readyRequired.isEmpty() || available == null || available.isEmpty()) {
			return false;
		}
		for (net.minecraft.item.Item req : readyRequired) {
			if (req != null && available.getOrDefault(req, 0) > 0) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Aggregates all remaining unplaced item counts across unfinished tasks in this session.
	 */
	public synchronized Map<net.minecraft.item.Item, Integer> computeAllRemainingItemCounts(World world) {
		if (this.status != SessionStatus.ACTIVE) {
			return Collections.emptyMap();
		}
		Map<net.minecraft.item.Item, Integer> remainingByItem = new java.util.LinkedHashMap<>();
		for (ConstructionTask task : this.tasks) {
			if (task.isCompleted()) {
				continue;
			}
			BlueprintBlock bpBlock = task.getBlueprintBlock();
			net.minecraft.item.Item req = bpBlock.getRequiredItem();
			if (req == null || req == net.minecraft.item.Items.AIR) {
				continue;
			}
			BlockPos pos = task.getWorldPos();
			BlockState targetState = bpBlock.state();
			BlockState worldState = null;
			if (world != null && world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) {
				worldState = world.getBlockState(pos);
				if (targetState != null && isSatisfiedBlockState(worldState, targetState)) {
					continue;
				}
				if (targetState != null && ((targetState.isOf(Blocks.WATER) && worldState.isOf(Blocks.WATER) && world.getFluidState(pos).isStill())
					|| (targetState.isOf(Blocks.LAVA) && worldState.isOf(Blocks.LAVA) && world.getFluidState(pos).isStill()))) {
					continue;
				}
			}
			int units = computeRemainingItemUnitsForTask(worldState, targetState);
			if (units > 0) {
				remainingByItem.merge(req, units, Integer::sum);
			}
		}
		return remainingByItem;
	}

	/**
	 * Aggregates live nearby container and owner minion backpack counts for {@code anchorPos}.
	 */
	public synchronized Map<net.minecraft.item.Item, Integer> collectNearbyAvailableResourceCounts(ServerWorld world) {
		if (world == null) return Collections.emptyMap();
		Map<net.minecraft.item.Item, Integer> available = new java.util.HashMap<>(
			com.example.entity.ai.logistics.MinionInventoryStorageHelper.countItemsInNearbyContainers(
				world,
				this.anchorPos,
				com.example.entity.ai.logistics.MinionHarvestingHelper.VILLAGE_CONTAINER_SEARCH_RADIUS,
				com.example.entity.ai.logistics.MinionHarvestingHelper.VILLAGE_CONTAINER_VERTICAL_RADIUS,
				null,
				this.ownerUuid
			)
		);
		net.minecraft.util.math.Box minionBox = new net.minecraft.util.math.Box(this.anchorPos).expand(64.0D);
		for (com.example.entity.custom.MinionEntity m : world.getEntitiesByClass(
			com.example.entity.custom.MinionEntity.class,
			minionBox,
			m -> m != null && m.isAlive() && m.isTamed() && Objects.equals(this.ownerUuid, m.getOwnerUuid())
		)) {
			net.minecraft.inventory.SimpleInventory inv = m.getInventory();
			if (inv == null) continue;
			for (int i = 0; i < inv.size(); i++) {
				net.minecraft.item.ItemStack st = inv.getStack(i);
				if (st != null && !st.isEmpty()) {
					available.merge(st.getItem(), st.getCount(), Integer::sum);
				}
			}
		}
		return available;
	}

	/**
	 * Records that workers encountered a resource shortage for {@code item} during this active Survival BUILD session.
	 */
	public void recordMissingResource(net.minecraft.item.Item item, long currentTick) {
		if (this.creative || this.mode != SessionMode.BUILD || this.status != SessionStatus.ACTIVE
			|| item == null || item == net.minecraft.item.Items.AIR) {
			return;
		}
		Long prev = this.missingResourceExpiryTicks.put(item, currentTick + MISSING_RESOURCE_EXPIRY_TICKS);
		if (prev == null) {
			this.missingResourcesSyncDirty = true;
		}
	}

	/**
	 * Clears a previously recorded missing-resource flag (e.g., once a worker acquires and places that block).
	 */
	public void clearMissingResource(net.minecraft.item.Item item) {
		if (item != null && this.missingResourceExpiryTicks.remove(item) != null) {
			this.missingResourcesSyncDirty = true;
		}
	}

	public boolean hasTrackedMissingResources() {
		return !this.missingResourceExpiryTicks.isEmpty();
	}

	public boolean consumeMissingResourcesSyncDirty() {
		boolean dirty = this.missingResourcesSyncDirty;
		this.missingResourcesSyncDirty = false;
		return dirty;
	}

	public boolean wasLastBroadcastNonEmpty() {
		return this.lastBroadcastHadMissingResources;
	}

	public void markMissingBroadcastState(boolean hadAny) {
		this.lastBroadcastHadMissingResources = hadAny;
	}

	/**
	 * Computes an accurate per-item shortage summary across unfinished tasks for this session,
	 * pruning expired entries and already-satisfied blocks.
	 */
	public synchronized List<MissingResourceSummary> computeMissingResourcesSnapshot(World world, long currentTick) {
		if (this.creative || this.mode != SessionMode.BUILD || this.status != SessionStatus.ACTIVE) {
			if (!this.missingResourceExpiryTicks.isEmpty()) {
				this.missingResourceExpiryTicks.clear();
			}
			return Collections.emptyList();
		}
		boolean preserveWhileStalled = this.awaitingResources || this.stallWaitStartTick >= 0L;
		if (!preserveWhileStalled) {
			this.missingResourceExpiryTicks.entrySet().removeIf(entry -> currentTick > entry.getValue());
		}
		if (this.missingResourceExpiryTicks.isEmpty()) {
			return Collections.emptyList();
		}

		Map<net.minecraft.item.Item, Integer> remainingByItem = new java.util.LinkedHashMap<>();
		for (net.minecraft.item.Item req : this.missingResourceExpiryTicks.keySet()) {
			int count = this.remainingCountByItem.getOrDefault(req, 0);
			if (count > 0) {
				remainingByItem.put(req, count);
			}
		}

		// Drop tracked items that now have 0 unplaced tasks left
		this.missingResourceExpiryTicks.keySet().removeIf(item -> remainingByItem.getOrDefault(item, 0) <= 0);
		if (remainingByItem.isEmpty()) {
			return Collections.emptyList();
		}

		List<MissingResourceSummary> summaries = new ArrayList<>(remainingByItem.size());
		for (Map.Entry<net.minecraft.item.Item, Integer> e : remainingByItem.entrySet()) {
			if (e.getValue() > 0) {
				summaries.add(new MissingResourceSummary(e.getKey(), e.getValue()));
			}
		}
		summaries.sort((a, b) -> {
			int cmp = Integer.compare(b.remainingCount(), a.remainingCount());
			if (cmp != 0) return cmp;
			return a.item().getName().getString().compareToIgnoreCase(b.item().getName().getString());
		});
		return summaries;
	}

	private static int computeRemainingItemUnitsForTask(BlockState worldState, BlockState targetState) {
		if (targetState == null) {
			return 1;
		}
		if (targetState.getBlock() instanceof net.minecraft.block.SlabBlock
			&& targetState.contains(Properties.SLAB_TYPE)
			&& targetState.get(Properties.SLAB_TYPE) == net.minecraft.block.enums.SlabType.DOUBLE) {
			if (worldState != null
				&& com.example.blueprint.BlockJoiningHelper.canMergeHalfSlabs(worldState, targetState)) {
				return 1;
			}
			return 2;
		}
		net.minecraft.state.property.IntProperty stackProp = com.example.blueprint.BlockJoiningHelper.getStackCountProperty(targetState.getBlock());
		if (stackProp != null) {
			int targetCount = targetState.get(stackProp);
			int existingCount = (worldState != null && worldState.getBlock() == targetState.getBlock() && worldState.contains(stackProp))
				? worldState.get(stackProp)
				: 0;
			return Math.max(1, targetCount - existingCount);
		}
		return 1;
	}

	/**
	 * Pauses this construction session.
	 */
	public synchronized void pause() {
		if (this.status == SessionStatus.ACTIVE) {
			this.status = SessionStatus.PAUSED;
		}
	}

	/**
	 * Resumes a paused construction session.
	 */
	public synchronized void resume() {
		if (this.status == SessionStatus.PAUSED) {
			this.status = SessionStatus.ACTIVE;
		}
	}



	/**
	 * Checks if a minion thrall is actively engaged in this session by holding a claimed
	 * task.
	 *
	 * @param minionUuid The minion's unique ID.
	 * @return True if actively engaged in this session.
	 */
	public synchronized boolean isMinionEngaged(UUID minionUuid) {
		if (minionUuid == null || this.status != SessionStatus.ACTIVE) {
			return false;
		}
		pruneStaleClaimedTasks();
		for (ConstructionTask task : this.claimedTasks) {
			if (minionUuid.equals(task.getClaimedBy())) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Returns true if the given item is directly required by at least one remaining unfinished task
	 * in this session (used to avoid crafting away ingredients directly needed elsewhere in the build).
	 */
	public synchronized boolean hasRemainingDirectTaskForItem(net.minecraft.item.Item item) {
		if (item == null || this.mode != SessionMode.BUILD) {
			return false;
		}
		return this.remainingCountByItem.getOrDefault(item, 0) > 0;
	}

	/**
	 * Returns the live remaining count required directly for {@code item} across unfinished tasks.
	 */
	public synchronized int getRemainingDirectCountForItem(net.minecraft.item.Item item) {
		if (item == null || this.mode != SessionMode.BUILD) {
			return 0;
		}
		return this.remainingCountByItem.getOrDefault(item, 0);
	}

	/**
	 * Returns an immutable snapshot of remaining direct item counts for unfinished BUILD tasks.
	 */
	public synchronized Map<net.minecraft.item.Item, Integer> getRemainingDirectNeedsSnapshot() {
		if (this.mode != SessionMode.BUILD || this.remainingCountByItem.isEmpty()) {
			return Collections.emptyMap();
		}
		return new java.util.HashMap<>(this.remainingCountByItem);
	}

	/**
	 * Registers a minion UUID as a verified contributor/worker for this session.
	 *
	 * @param minionUuid The minion UUID to register.
	 */
	public void registerParticipant(UUID minionUuid) {
		if (minionUuid != null) {
			this.participatingMinions.add(minionUuid);
		}
	}

	/**
	 * Checks whether the specified minion actively claimed a task or contributed work to this session.
	 *
	 * @param minionUuid The minion UUID to test.
	 * @return True if the minion contributed to this session.
	 */
	public boolean isParticipant(UUID minionUuid) {
		return minionUuid != null && this.participatingMinions.contains(minionUuid);
	}

	/**
	 * Checks whether any minions have been registered as participants in this session.
	 *
	 * @return True if at least one minion participated.
	 */
	public boolean hasParticipants() {
		return !this.participatingMinions.isEmpty();
	}

	/**
	 * Returns an unmodifiable set of all minion UUIDs that participated in this session.
	 *
	 * @return The set of participant minion UUIDs.
	 */
	public Set<UUID> getParticipatingMinions() {
		return Collections.unmodifiableSet(this.participatingMinions);
	}

	/**
	 * Determines whether a block state represents a connectable structure whose shape or connections
	 * adapt dynamically to adjacent neighbors (fences, panes, walls, stairs, gates, wire).
	 *
	 * @param state The block state to evaluate.
	 * @return True if this block's connections or shapes dynamically adapt to neighbors.
	 */
	public static boolean isConnectableBlock(BlockState state) {
		if (state == null) {
			return false;
		}
		Block block = state.getBlock();
		return block instanceof HorizontalConnectingBlock
			|| block instanceof WallBlock
			|| block instanceof FenceGateBlock
			|| block instanceof StairsBlock
			|| block instanceof ConnectingBlock
			|| block instanceof RedstoneWireBlock
			|| block instanceof TripwireBlock
			|| block instanceof AbstractRailBlock
			|| block instanceof PointedDripstoneBlock
			|| block instanceof net.minecraft.block.ScaffoldingBlock;
	}

	/**
	 * Determines whether an existing world state matches the target blueprint state for a connectable block,
	 * accounting for dynamic neighbor-dependent connection properties (e.g. north/south/east/west flags,
	 * wall shapes, or stair corner shapes).
	 *
	 * @param worldState  The existing block state in the world.
	 * @param targetState The desired blueprint block state.
	 * @return True if the world block matches the target blueprint block type and required orientation.
	 */
	public static boolean isConnectableMatching(BlockState worldState, BlockState targetState) {
		if (worldState == null || targetState == null) {
			return false;
		}
		if (!worldState.isOf(targetState.getBlock())) {
			return false;
		}
		Block block = targetState.getBlock();
		if (block instanceof StairsBlock) {
			return worldState.get(StairsBlock.FACING) == targetState.get(StairsBlock.FACING)
				&& worldState.get(StairsBlock.HALF) == targetState.get(StairsBlock.HALF);
		}
		if (block instanceof FenceGateBlock) {
			return worldState.get(FenceGateBlock.FACING) == targetState.get(FenceGateBlock.FACING);
		}
		if (block instanceof PointedDripstoneBlock) {
			return worldState.get(PointedDripstoneBlock.VERTICAL_DIRECTION) == targetState.get(PointedDripstoneBlock.VERTICAL_DIRECTION);
		}
		return true;
	}

	/**
	 * Determines whether an in-world block state legitimately satisfies the required blueprint block state.
	 * Accounts for:
	 * - Exact match
	 * - Still fluid sources
	 * - Dynamic connectables (fences, walls, panes, stairs)
	 * - Organic substrates (DIRT placed for GRASS_BLOCK or MYCELIUM as growing precursor; NETHERRACK for NYLIUM)
	 * - Dynamic runtime properties (leaves distance, composter level, chest double-linkage, wire power)
	 * - Compound & two-block structures (double doors, bed heads, piston heads, flower pots)
	 */
	public static boolean isSatisfiedBlockState(BlockState worldState, BlockState blueprintState) {
		if (worldState == null || blueprintState == null) {
			return false;
		}
		if (worldState.equals(blueprintState)) {
			return true;
		}
		Block bpBlock = blueprintState.getBlock();
		try {
			if (bpBlock instanceof net.minecraft.block.FluidBlock && blueprintState.isOf(Blocks.WATER)) {
				return (worldState.isOf(Blocks.WATER) && worldState.getFluidState().isStill())
					|| (worldState.contains(Properties.WATERLOGGED) && worldState.get(Properties.WATERLOGGED));
			}
			if (bpBlock instanceof net.minecraft.block.FluidBlock && blueprintState.isOf(Blocks.LAVA)) {
				return worldState.isOf(Blocks.LAVA) && worldState.getFluidState().isStill();
			}
		} catch (LinkageError ignored) {}
		if (isConnectableBlock(blueprintState)) {
			return isConnectableMatching(worldState, blueprintState);
		}
		if (com.example.blueprint.BlockJoiningHelper.isStemSatisfyingTip(worldState, blueprintState)) {
			return true;
		}
		if (blueprintState.getBlock() instanceof MultifaceGrowthBlock && worldState.isOf(blueprintState.getBlock())) {
			for (Direction dir : MultifaceGrowthBlock.collectDirections(blueprintState)) {
				if (!MultifaceGrowthBlock.hasDirection(worldState, dir)) {
					return false;
				}
			}
			return !MultifaceGrowthBlock.collectDirections(worldState).isEmpty();
		}
		if (blueprintState.getBlock() instanceof net.minecraft.block.VineBlock && worldState.isOf(blueprintState.getBlock())) {
			for (Direction dir : Direction.values()) {
				if (dir == Direction.DOWN) continue;
				net.minecraft.state.property.BooleanProperty prop = net.minecraft.block.VineBlock.getFacingProperty(dir);
				if (prop != null && blueprintState.contains(prop) && blueprintState.get(prop)
					&& (!worldState.contains(prop) || !worldState.get(prop))) {
					return false;
				}
			}
			return com.example.blueprint.BlockJoiningHelper.countVineFaces(worldState) > 0;
		}
		if (blueprintState.getBlock() instanceof net.minecraft.block.SnowyBlock && worldState.isOf(blueprintState.getBlock())) {
			return true;
		}
		if (blueprintState.getBlock() instanceof net.minecraft.block.CampfireBlock && worldState.isOf(blueprintState.getBlock())) {
			if (blueprintState.contains(net.minecraft.block.CampfireBlock.FACING) && worldState.contains(net.minecraft.block.CampfireBlock.FACING)) {
				return worldState.get(net.minecraft.block.CampfireBlock.FACING) == blueprintState.get(net.minecraft.block.CampfireBlock.FACING);
			}
			return true;
		}

		// Living / Organic Substrates: DIRT satisfies GRASS_BLOCK and MYCELIUM (seeded precursor)
		try {
			if (bpBlock instanceof net.minecraft.block.GrassBlock && blueprintState.isOf(Blocks.GRASS_BLOCK)) {
				return worldState.isOf(Blocks.GRASS_BLOCK) || worldState.isOf(Blocks.DIRT);
			}
			if (bpBlock instanceof net.minecraft.block.MyceliumBlock && blueprintState.isOf(Blocks.MYCELIUM)) {
				return worldState.isOf(Blocks.MYCELIUM) || worldState.isOf(Blocks.DIRT);
			}
			if (bpBlock instanceof net.minecraft.block.NyliumBlock && blueprintState.isOf(Blocks.CRIMSON_NYLIUM)) {
				return worldState.isOf(Blocks.CRIMSON_NYLIUM) || worldState.isOf(Blocks.NETHERRACK);
			}
			if (bpBlock instanceof net.minecraft.block.NyliumBlock && blueprintState.isOf(Blocks.WARPED_NYLIUM)) {
				return worldState.isOf(Blocks.WARPED_NYLIUM) || worldState.isOf(Blocks.NETHERRACK);
			}
		} catch (LinkageError ignored) {}

		// Leaves: dynamic distance from logs does not invalidate placement
		if (blueprintState.getBlock() instanceof LeavesBlock && worldState.isOf(blueprintState.getBlock())) {
			return true;
		}
		// Redstone wire: dynamic power level does not invalidate placement
		if (bpBlock instanceof RedstoneWireBlock && worldState.getBlock() instanceof RedstoneWireBlock) {
			return true;
		}
		try {
			if (blueprintState.isOf(Blocks.REDSTONE_WIRE) && worldState.isOf(Blocks.REDSTONE_WIRE)) {
				return true;
			}
			// Composter: compost level does not invalidate placement
			if (bpBlock instanceof net.minecraft.block.ComposterBlock && blueprintState.isOf(Blocks.COMPOSTER) && worldState.isOf(Blocks.COMPOSTER)) {
				return true;
			}
		} catch (LinkageError ignored) {}
		// Chests: dynamic left/right double linkage does not invalidate placement
		if (blueprintState.getBlock() instanceof ChestBlock && worldState.isOf(blueprintState.getBlock())) {
			if (blueprintState.contains(ChestBlock.FACING) && worldState.contains(ChestBlock.FACING)) {
				return worldState.get(ChestBlock.FACING) == blueprintState.get(ChestBlock.FACING);
			}
			return true;
		}
		// Cauldrons: liquid level does not invalidate placement
		if (blueprintState.getBlock() instanceof AbstractCauldronBlock && worldState.getBlock() instanceof AbstractCauldronBlock) {
			return true;
		}
		// Double-block structures: upper halves
		if (blueprintState.contains(Properties.DOUBLE_BLOCK_HALF) && worldState.isOf(blueprintState.getBlock())) {
			return worldState.get(Properties.DOUBLE_BLOCK_HALF) == blueprintState.get(Properties.DOUBLE_BLOCK_HALF);
		}
		// Beds: head half
		if (blueprintState.contains(BedBlock.PART) && worldState.isOf(blueprintState.getBlock())) {
			return worldState.get(BedBlock.PART) == blueprintState.get(BedBlock.PART);
		}
		// Piston head: satisfied if piston head or extended
		try {
			if (bpBlock instanceof net.minecraft.block.PistonHeadBlock && blueprintState.isOf(Blocks.PISTON_HEAD) && (worldState.isOf(Blocks.PISTON_HEAD) || worldState.isOf(Blocks.MOVING_PISTON))) {
				return true;
			}
		} catch (LinkageError ignored) {}
		// Potted plants: satisfied if flower pot block is in place
		if (blueprintState.getBlock() instanceof FlowerPotBlock && worldState.getBlock() instanceof FlowerPotBlock) {
			return true;
		}

		return false;
	}
}