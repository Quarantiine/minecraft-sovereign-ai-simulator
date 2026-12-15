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
	private final BlockBox worldBoundingBox;
	private final Set<Identifier> curatedBlockIds;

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
		Map<BlockPos, BlockState> blocksToMine = new java.util.LinkedHashMap<>();

		if (isTargetedExactDismantle()) {
			for (BlueprintBlock bpBlock : this.blueprint.getBlocks()) {
				BlockPos pos = this.anchorPos.add(bpBlock.offset().getX(), bpBlock.offset().getY(), bpBlock.offset().getZ());
				addDismantleCandidateIfEligible(world, pos, blocksToMine, true);
			}
		} else {
			// 1. Scan the full worldBoundingBox from top to bottom (highest Y to lowest Y)
			for (int y = this.worldBoundingBox.getMaxY(); y >= this.worldBoundingBox.getMinY(); y--) {
				for (int x = this.worldBoundingBox.getMinX(); x <= this.worldBoundingBox.getMaxX(); x++) {
					for (int z = this.worldBoundingBox.getMinZ(); z <= this.worldBoundingBox.getMaxZ(); z++) {
						BlockPos pos = new BlockPos(x, y, z);
						addDismantleCandidateIfEligible(world, pos, blocksToMine, false);
					}
				}
			}

			// 2. Also ensure any non-air blocks specified in blueprint are included if outside box
			for (BlueprintBlock bpBlock : this.blueprint.getBlocks()) {
				BlockPos pos = this.anchorPos.add(bpBlock.offset().getX(), bpBlock.offset().getY(), bpBlock.offset().getZ());
				addDismantleCandidateIfEligible(world, pos, blocksToMine, true);
			}
		}

		// Sort strictly top-down (highest Y first, then X and Z)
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
			BlockPos localOffset = pos.subtract(this.anchorPos);
			BlueprintBlock bpBlock = new BlueprintBlock(localOffset, state);
			scanned.add(new ConstructionTask(i, bpBlock, this.anchorPos));
		}
		return scanned;
	}

	private void addDismantleCandidateIfEligible(
		World world,
		BlockPos pos,
		Map<BlockPos, BlockState> blocksToMine,
		boolean putIfAbsent
	) {
		BlockState state = world.getBlockState(pos);
		if (state.isAir() || isIndestructible(state, world, pos)) {
			return;
		}
		if (isFluid(state) && !state.getFluidState().isStill()) {
			return;
		}
		boolean allowed = this.curatedBlockIds.isEmpty();
		if (!allowed) {
			try {
				Identifier blockId = net.minecraft.registry.Registries.BLOCK.getId(state.getBlock());
				allowed = blockId != null && this.curatedBlockIds.contains(blockId);
			} catch (Throwable ignored) {
				allowed = false;
			}
		}
		if (allowed) {
			if (putIfAbsent) {
				blocksToMine.putIfAbsent(pos, state);
			} else {
				blocksToMine.put(pos, state);
			}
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
		if (this.tasks != null) {
			for (ConstructionTask task : this.tasks) {
				if (task.getWorldPos().equals(pos)) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * Checks whether any non-air, destructible blocks still remain within this session's
	 * 3D bounding box in the world. Used by DISMANTLE mode to verify complete area clearance.
	 *
	 * @param world The world to inspect.
	 * @return True if at least one non-air, non-indestructible block remains; false if completely cleared.
	 */
	public static boolean isFluid(BlockState state) {
		return state != null && (state.isLiquid() || state.getBlock() instanceof net.minecraft.block.FluidBlock || !state.getFluidState().isEmpty());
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
		for (int y = this.worldBoundingBox.getMinY(); y <= this.worldBoundingBox.getMaxY(); y++) {
			for (int x = this.worldBoundingBox.getMinX(); x <= this.worldBoundingBox.getMaxX(); x++) {
				for (int z = this.worldBoundingBox.getMinZ(); z <= this.worldBoundingBox.getMaxZ(); z++) {
					BlockPos pos = new BlockPos(x, y, z);
					BlockState state = world.getBlockState(pos);
					if (!state.isAir() && !isIndestructible(state, world, pos)) {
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

	/**
	 * Attempts to claim the next available task in topological order for a minion worker.
	 *
	 * @param minionUuid  UUID of the minion requesting work.
	 * @param currentTick Current server world tick.
	 * @param world       The server world instance for structural support validation.
	 * @return The claimed ConstructionTask, or null if no tasks are currently ready or available.
	 */
	public synchronized ConstructionTask claimNextTask(UUID minionUuid, long currentTick, World world) {
		if (this.status != SessionStatus.ACTIVE) {
			return null;
		}

		if (ConstructionManager.getInstance().isBlockedByOverlappingOlderSession(this)) {
			return null;
		}

		// First check if this minion already has a claimed task in this session
		for (ConstructionTask task : this.tasks) {
			if (task.isClaimed() && Objects.equals(task.getClaimedBy(), minionUuid)) {
				return task;
			}
		}

		net.minecraft.entity.Entity requester = (world instanceof ServerWorld sw) ? sw.getEntity(minionUuid) : null;
		// Proximity gate: distant minions commute to the job site without locking a block lease while far away.
		if (requester != null && !isMinionWithinOnSiteRadius(requester)) {
			return null;
		}

		// Collect currently active peer task positions for spatial workspace spreading
		List<BlockPos> peerClaimedPositions = null;
		if (requester != null) {
			peerClaimedPositions = new ArrayList<>();
			for (ConstructionTask activeTask : this.tasks) {
				if (activeTask.isClaimed() && !activeTask.isClaimedBy(minionUuid)) {
					peerClaimedPositions.add(activeTask.getWorldPos());
				}
			}
		}

		ConstructionTask bestCandidate = null;
		int bestLayer = (this.mode == SessionMode.DISMANTLE) ? Integer.MIN_VALUE : Integer.MAX_VALUE;
		double bestScore = Double.MAX_VALUE;

		// Find the next ready pending task in topological sequence
		for (ConstructionTask task : this.tasks) {
			if (task.isPending()) {
				// Strict safeguard: if the target block is already air or indestructible/bedrock in DISMANTLE mode,
				// auto-complete it immediately so minions never mine empty air and the session completes cleanly!
				if (this.mode == SessionMode.DISMANTLE) {
					BlueprintBlock bpBlock = task.getBlueprintBlock();
					BlockPos targetPos = task.getWorldPos();
					if (world != null) {
						if (!world.isChunkLoaded(targetPos.getX() >> 4, targetPos.getZ() >> 4)) {
							// Chunk is unloaded; do not inspect or auto-complete based on virtual air
							continue;
						}
						BlockState worldState = world.getBlockState(targetPos);
						boolean isFlowing = isFluid(worldState) && !worldState.getFluidState().isStill();
						boolean isNotCurated = !this.curatedBlockIds.isEmpty() && !this.curatedBlockIds.contains(net.minecraft.registry.Registries.BLOCK.getId(worldState.getBlock()));
						if (worldState.isAir() || isFlowing || isIndestructible(worldState, world, targetPos) || isNotCurated) {
							task.complete();
							this.completedCount++;
							if (this.completedCount >= this.tasks.size() || !hasRemainingBlocksInWorld(world)) {
								this.status = SessionStatus.COMPLETED;
								if (world instanceof ServerWorld serverWorld) {
									ConstructionManager.getInstance().completeSession(this, serverWorld);
								}
								return null;
							}
							continue;
						}
					} else if (isIndestructible(bpBlock.state(), null, targetPos) || (isFluid(bpBlock.state()) && !bpBlock.state().getFluidState().isStill())) {
						task.complete();
						this.completedCount++;
						if (this.completedCount >= this.tasks.size()) {
							this.status = SessionStatus.COMPLETED;
							return null;
						}
						continue;
					}
				}

				// BUILD mode: if the block is already in place (placed by a peer minion, the player, or a
				// stolen task finished elsewhere), mark it done so nobody walks over to re-place it.
				boolean isChunkLoaded = world != null && world.isChunkLoaded(task.getWorldPos().getX() >> 4, task.getWorldPos().getZ() >> 4);
				boolean isMatchingBlock = isChunkLoaded && (
					world.getBlockState(task.getWorldPos()).equals(task.getBlueprintBlock().state())
					|| (isConnectableBlock(task.getBlueprintBlock().state()) && isConnectableMatching(world.getBlockState(task.getWorldPos()), task.getBlueprintBlock().state()))
					|| isSatisfiedBlockState(world.getBlockState(task.getWorldPos()), task.getBlueprintBlock().state())
				);
				boolean isMatchingFluid = isChunkLoaded && task.getBlueprintBlock().isFluid() && (
					(task.getBlueprintBlock().state().isOf(Blocks.WATER) && world.getBlockState(task.getWorldPos()).isOf(Blocks.WATER) && world.getFluidState(task.getWorldPos()).isStill())
					|| (task.getBlueprintBlock().state().isOf(Blocks.LAVA) && world.getBlockState(task.getWorldPos()).isOf(Blocks.LAVA) && world.getFluidState(task.getWorldPos()).isStill())
				);
				if (this.mode == SessionMode.BUILD && isChunkLoaded && (isMatchingBlock || isMatchingFluid)) {
					task.complete();
					this.completedCount++;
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

				if (isTaskReady(task, world)) {
					// Non-blocking survival queue: if this minion recently lacked materials for this task,
					// skip it temporarily to let other ready tasks proceed without deadlocking the session!
					if (task.hasDeficiencyCooldown(minionUuid, currentTick)) {
						continue;
					}
					if (requester == null) {
						if (task.claim(minionUuid, currentTick)) {
							this.lastActivityTick = currentTick;
							this.participatingMinions.add(minionUuid);
							return task;
						}
					} else {
						int taskLayer = (this.mode == SessionMode.DISMANTLE)
							? task.getWorldPos().getY()
							: task.getBlueprintBlock().getEffectiveY();
						boolean strictlyBetterLayer = (this.mode == SessionMode.DISMANTLE)
							? (taskLayer > bestLayer)
							: (taskLayer < bestLayer);
						boolean worseLayer = (this.mode == SessionMode.DISMANTLE)
							? (taskLayer < bestLayer)
							: (taskLayer > bestLayer);
						if (worseLayer) {
							continue;
						}
						double score = scoreCandidateTaskForMinion(
							requester.getX(),
							requester.getY(),
							requester.getZ(),
							task.getWorldPos(),
							peerClaimedPositions
						);
						if (strictlyBetterLayer || score < bestScore) {
							bestLayer = taskLayer;
							bestScore = score;
							bestCandidate = task;
						}
					}
				}
			}
		}

		if (bestCandidate != null && bestCandidate.claim(minionUuid, currentTick)) {
			this.lastActivityTick = currentTick;
			this.participatingMinions.add(minionUuid);
			return bestCandidate;
		}

		// No free task: take over a ready task whose claimant is absent, stalled, or far away.
		// The original claimant forgets the task on its next tick as if it had completed it.
		if (world instanceof ServerWorld serverWorld && requester != null) {
			ConstructionTask bestTakeover = null;
			double bestTakeoverDistSq = Double.MAX_VALUE;
			for (ConstructionTask task : this.tasks) {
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
			if (bestTakeover != null && bestTakeover.reassign(minionUuid, currentTick)) {
				this.lastActivityTick = currentTick;
				this.participatingMinions.add(minionUuid);
				return bestTakeover;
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
		for (ConstructionTask task : this.tasks) {
			if (!task.isCompleted()) {
				double dSq = entity.squaredDistanceTo(task.getWorldPos().toCenterPos());
				if (dSq < bestDistSq) {
					bestDistSq = dSq;
					nearest = task.getWorldPos();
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

		// Check if any unfinished structural tasks exist at strictly lower effective Y offsets
		int targetEffectiveY = bpBlock.getEffectiveY();
		for (ConstructionTask other : this.tasks) {
			if (other.getBlueprintBlock().getEffectiveY() < targetEffectiveY && !other.isCompleted()) {
				// Non-structural interior furniture/decorations and attached details do not block structural layers
				if (isNonStructuralDetail(other.getBlueprintBlock().state())) {
					continue;
				}
				return false;
			}
		}

		return true;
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
				if (task.reopenIfBroken(2)) {
					this.completedCount = Math.max(0, this.completedCount - 1);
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
		// we cannot dismantle this supporting block.
		if (!bpBlock.isHanging()) {
			BlockPos abovePos = targetPos.up();
			for (ConstructionTask other : this.tasks) {
				if (!other.isCompleted() && !other.getBlueprintBlock().isHanging() && other.getWorldPos().equals(abovePos)) {
					if (world != null) {
						BlockState aboveState = world.getBlockState(abovePos);
						boolean isFlowingAbove = isFluid(world.getBlockState(abovePos)) && !aboveState.getFluidState().isStill();
						boolean isNotCuratedAbove = !this.curatedBlockIds.isEmpty() && !this.curatedBlockIds.contains(net.minecraft.registry.Registries.BLOCK.getId(aboveState.getBlock()));
						if (aboveState.isAir() || isFlowingAbove || isIndestructible(world, abovePos) || isNotCuratedAbove) {
							other.complete();
							this.completedCount++;
							continue;
						}
					}
					return false;
				}
			}
		}

		// 2. If any hanging block (e.g. lantern) is attached underneath this block and not yet dismantled,
		// the hanging decoration must be removed first before the ceiling block is broken.
		BlockPos belowPos = targetPos.down();
		for (ConstructionTask other : this.tasks) {
			if (!other.isCompleted() && other.getBlueprintBlock().isHanging() && other.getWorldPos().equals(belowPos)) {
				if (world != null) {
					BlockState belowState = world.getBlockState(belowPos);
					boolean isFlowingBelow = isFluid(world.getBlockState(belowPos)) && !belowState.getFluidState().isStill();
					boolean isNotCuratedBelow = !this.curatedBlockIds.isEmpty() && !this.curatedBlockIds.contains(net.minecraft.registry.Registries.BLOCK.getId(belowState.getBlock()));
					if (belowState.isAir() || isFlowingBelow || isIndestructible(world, belowPos) || isNotCuratedBelow) {
						other.complete();
						this.completedCount++;
						continue;
					}
				}
				return false;
			}
		}

		// 3. Enforce top-down column clearance:
		// Any unfinished tasks directly above in the same vertical column must be completed first.
		// Minions working in independent columns do not stall waiting for peers to finish the entire layer.
		int targetEffectiveY = bpBlock.getEffectiveY();
		for (ConstructionTask other : this.tasks) {
			if (!other.isCompleted()
					&& other.getWorldPos().getX() == targetPos.getX()
					&& other.getWorldPos().getZ() == targetPos.getZ()
					&& other.getWorldPos().getY() > targetPos.getY()) {
				if (world != null) {
					BlockState otherState = world.getBlockState(other.getWorldPos());
					boolean isFlowingOther = isFluid(otherState) && !otherState.getFluidState().isStill();
					boolean isNotCuratedOther = !this.curatedBlockIds.isEmpty() && !this.curatedBlockIds.contains(net.minecraft.registry.Registries.BLOCK.getId(otherState.getBlock()));
					if (otherState.isAir() || isFlowingOther || isIndestructible(world, other.getWorldPos()) || isNotCuratedOther) {
						other.complete();
						this.completedCount++;
						continue;
					}
				}
				return false;
			}
		}

		// 4. On the same effective Y layer, hanging blocks must be dismantled before non-hanging ceiling blocks
		if (!bpBlock.isHanging()) {
			for (ConstructionTask other : this.tasks) {
				if (!other.isCompleted() && other.getBlueprintBlock().isHanging()
						&& other.getBlueprintBlock().getEffectiveY() == targetEffectiveY) {
					if (other.getWorldPos().getX() == targetPos.getX() && other.getWorldPos().getZ() == targetPos.getZ()) {
						if (world != null) {
							BlockState otherPosState = world.getBlockState(other.getWorldPos());
							boolean isFlowingOtherPos = isFluid(world.getBlockState(other.getWorldPos())) && !otherPosState.getFluidState().isStill();
							boolean isNotCuratedOtherPos = !this.curatedBlockIds.isEmpty() && !this.curatedBlockIds.contains(net.minecraft.registry.Registries.BLOCK.getId(otherPosState.getBlock()));
							if (otherPosState.isAir() || isFlowingOtherPos || isIndestructible(world, other.getWorldPos()) || isNotCuratedOtherPos) {
								other.complete();
								this.completedCount++;
								continue;
							}
						}
						return false;
					}
				}
			}
		}

		return true;
	}

	/**
	 * Releases a previously claimed task back to the pending queue.
	 *
	 * @param task The task to release.
	 */
	public synchronized void releaseTask(ConstructionTask task) {
		if (task != null && this.tasks.contains(task)) {
			task.release();
		}
	}

	/**
	 * Releases a task only if the given minion still holds its lease (a peer may have taken it over).
	 *
	 * @param task       The task to release.
	 * @param minionUuid The minion releasing it.
	 */
	public synchronized void releaseTask(ConstructionTask task, UUID minionUuid) {
		if (task != null && this.tasks.contains(task)) {
			task.releaseIfOwnedBy(minionUuid);
		}
	}

	/**
	 * Marks a construction task as completed and checks for overall session completion.
	 *
	 * @param task  The completed construction task.
	 * @param world The server world where construction occurred.
	 */
	public synchronized void completeTask(ConstructionTask task, ServerWorld world) {
		if (task != null && this.tasks.contains(task) && !task.isCompleted()) {
			net.minecraft.item.Item completedReqItem = task.getBlueprintBlock().getRequiredItem();
			if (completedReqItem != null && completedReqItem != net.minecraft.item.Items.AIR) {
				clearMissingResource(completedReqItem);
			}
			if (task.getClaimedBy() != null) {
				this.participatingMinions.add(task.getClaimedBy());
			}
			task.complete();
			this.completedCount++;
			this.lastActivityTick = world.getTime();
			this.awaitingResources = false;
			this.stallWaitStartTick = -1L;
			this.awaitingNoticeSent = false;

			// If completing the lower half of a door, auto-complete the corresponding upper half task
			BlockState state = task.getBlueprintBlock().state();
			if (this.mode == SessionMode.BUILD && state.getBlock() instanceof DoorBlock && state.contains(DoorBlock.HALF) && state.get(DoorBlock.HALF) == DoubleBlockHalf.LOWER) {
				BlockPos upperPos = task.getWorldPos().up();
				for (ConstructionTask other : this.tasks) {
					if (!other.isCompleted() && other.getWorldPos().equals(upperPos)) {
						BlockState otherState = other.getBlueprintBlock().state();
						if (otherState.getBlock() instanceof DoorBlock && otherState.contains(DoorBlock.HALF) && otherState.get(DoorBlock.HALF) == DoubleBlockHalf.UPPER) {
							other.complete();
							this.completedCount++;
							break;
						}
					}
				}
			}

			// If completing a bed part, auto-complete the corresponding other bed part task
			if (state.getBlock() instanceof BedBlock && state.contains(BedBlock.PART)) {
				Direction facing = state.get(BedBlock.FACING);
				net.minecraft.block.enums.BedPart part = state.get(BedBlock.PART);
				BlockPos otherPos = (part == net.minecraft.block.enums.BedPart.FOOT) ? task.getWorldPos().offset(facing) : task.getWorldPos().offset(facing.getOpposite());
				for (ConstructionTask other : this.tasks) {
					if (!other.isCompleted() && other.getWorldPos().equals(otherPos)) {
						BlockState otherState = other.getBlueprintBlock().state();
						if (otherState.getBlock() instanceof BedBlock) {
							other.complete();
							this.completedCount++;
							break;
						}
					}
				}
			}

			boolean allDone = this.completedCount >= this.tasks.size();
			if (!allDone && this.mode == SessionMode.DISMANTLE) {
				allDone = !hasRemainingBlocksInWorld(world);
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
	 *
	 * @param currentTick  Current server world tick.
	 * @param timeoutTicks Maximum tick lease before reclaiming (e.g. 300 ticks = 15s).
	 */
	public synchronized void cleanStaleClaims(long currentTick, long timeoutTicks) {
		if (this.status != SessionStatus.ACTIVE) {
			return;
		}

		for (ConstructionTask task : this.tasks) {
			if (task.isClaimed() && (currentTick - task.getClaimTick() > timeoutTicks)) {
				task.release();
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
		for (ConstructionTask task : this.tasks) {
			if (task.isClaimed()) {
				task.release();
			}
		}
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

	public boolean hasAnyClaimedTask() {
		for (ConstructionTask task : this.tasks) {
			if (task.isClaimed()) {
				return true;
			}
		}
		return false;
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
		boolean anyClaimed = false;
		for (ConstructionTask task : this.tasks) {
			if (task.isClaimed()) {
				anyClaimed = true;
				if (Objects.equals(task.getClaimedBy(), minionUuid)) {
					return true;
				}
			} else if (task.isPending() && isTaskReady(task, world)) {
				if (minionUuid == null || !task.hasDeficiencyCooldown(minionUuid, currentTick)) {
					return true;
				}
			}
		}
		return anyClaimed;
	}

	/**
	 * Advances the 30-second stall wait timer when a Survival BUILD session has unfinished tasks
	 * but no currently workable tasks (all ready tasks are on deficiency cooldown and no peer holds a task).
	 *
	 * @return true if the session is now in {@code awaitingResources} mode (30s elapsed).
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
		for (ConstructionTask task : this.tasks) {
			if (task.isPending() && isTaskReady(task, world)) {
				if (task.hasAnyDeficiencyCooldown(currentTick)) {
					anyReadyOnCooldown = true;
				} else {
					anyReadyWithoutCooldown = true;
					break;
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
		for (ConstructionTask task : this.tasks) {
			if (!task.isCompleted()) {
				task.clearAllDeficiencyCooldowns();
			}
		}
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
			com.example.entity.ai.logistics.MinionInventoryStorageHelper.countItemsInNearbyContainers(world, this.anchorPos, 48, 32)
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
		Set<net.minecraft.item.Item> readyRequired = new java.util.LinkedHashSet<>();
		for (ConstructionTask task : this.tasks) {
			if (task.isPending() && isTaskReady(task, world)) {
				net.minecraft.item.Item req = task.getBlueprintBlock().getRequiredItem();
				if (req != null && req != net.minecraft.item.Items.AIR) {
					readyRequired.add(req);
				} else {
					return true;
				}
			}
		}
		if (hasAnyAvailableItemInPool(readyRequired, available)) {
			return true;
		}
		int sig = available.hashCode() ^ readyRequired.hashCode();
		if (sig != this.lastStallProbeSignature) {
			this.lastStallProbeSignature = sig;
			for (net.minecraft.item.Item req : readyRequired) {
				for (net.minecraft.item.Item ing : com.example.entity.ai.logistics.MinionBlockTransformHelper.getCraftingIngredients(req)) {
					if (ing != null && available.getOrDefault(ing, 0) > 0) {
						return true;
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
			com.example.entity.ai.logistics.MinionInventoryStorageHelper.countItemsInNearbyContainers(world, this.anchorPos, 48, 32)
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
		java.util.Iterator<Map.Entry<net.minecraft.item.Item, Long>> expiryIt = this.missingResourceExpiryTicks.entrySet().iterator();
		boolean preserveWhileStalled = this.awaitingResources || this.stallWaitStartTick >= 0L;
		while (expiryIt.hasNext()) {
			if (!preserveWhileStalled && currentTick > expiryIt.next().getValue()) {
				expiryIt.remove();
			} else {
				expiryIt.next();
			}
		}
		if (this.missingResourceExpiryTicks.isEmpty()) {
			return Collections.emptyList();
		}

		Map<net.minecraft.item.Item, Integer> remainingByItem = new java.util.LinkedHashMap<>();
		for (ConstructionTask task : this.tasks) {
			if (task.isCompleted()) {
				continue;
			}
			BlueprintBlock bpBlock = task.getBlueprintBlock();
			net.minecraft.item.Item req = bpBlock.getRequiredItem();
			if (req == null || req == net.minecraft.item.Items.AIR || !this.missingResourceExpiryTicks.containsKey(req)) {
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
		for (ConstructionTask task : this.tasks) {
			if (task.isClaimed() && minionUuid.equals(task.getClaimedBy())) {
				return true;
			}
		}
		return false;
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