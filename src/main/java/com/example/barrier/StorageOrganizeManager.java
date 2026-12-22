package com.example.barrier;

import com.example.construction.ConstructionManager;
import com.example.entity.ai.logistics.MinionInventoryStorageHelper;
import com.example.entity.ai.logistics.ModStorageCompat;
import com.example.entity.custom.MinionEntity;
import com.example.entity.custom.MinionRole;
import com.example.network.SyncOrganizeStatusPayload;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.chunk.WorldChunk;

/**
 * Coordinates player-triggered storage chest organization by idle {@link MinionRole#BUILDER}
 * and {@link MinionRole#AUTO} minions.
 * <p>
 * Rules:
 * <ul>
 *   <li>Blocked while the owner has any active build (blueprint/area) or mining session in {@link ConstructionManager}.</li>
 *   <li>Preempted immediately if the owner starts a build or mining session (requires clicking Organize again later).</li>
 *   <li>{@code LOCKED} containers are never modified.</li>
 *   <li>Shulker Boxes participate as both Organize sources and destinations (never nesting Shulker Box items inside another Shulker Box).</li>
 *   <li>Filtered non-Drain {@code OPEN} containers keep allowed items and eject disallowed items.</li>
 *   <li>Unfiltered non-Drain {@code OPEN} containers export items that fit into a matching filtered non-Drain {@code OPEN} container,
 *       and accept fallback items from Drain or disallowed filtered containers.</li>
 *   <li>{@code Drain}-marked containers ({@code TAKE_ONLY}, unfiltered {@code OPEN}, or filtered {@code OPEN}) empty all their contents
 *       into matching non-Drain filtered {@code OPEN} containers first, then non-Drain unfiltered {@code OPEN} containers.</li>
 *   <li>If a destination container is full (or no destination has space), items are left in place without creating new chests.</li>
 * </ul>
 */
public final class StorageOrganizeManager {

	public static final int ORGANIZE_HORIZONTAL_RADIUS = 32;
	public static final int ORGANIZE_VERTICAL_RADIUS = 32;
	public static final double MINION_RECRUIT_RADIUS = 96.0D;
	private static final long CLAIM_TIMEOUT_TICKS = 400L;

	private static final StorageOrganizeManager INSTANCE = new StorageOrganizeManager();

	public record OrganizeTransfer(
		UUID claimId,
		UUID minionUuid,
		BlockPos sourcePos,
		int sourceSlot,
		BlockPos destPos,
		ItemStack plannedStack,
		boolean sourceWasDrain,
		boolean sourceWasFiltered,
		long claimedAtTick
	) {}

	/** Pure slot token used by the shared routing planner (backed by live ItemStacks or headless test IDs). */
	public static final class VirtualSlot {
		public final Identifier itemId;
		public int count;
		public final int maxStack;
		public final java.util.function.BiPredicate<Identifier, Object> variantMatcher;
		public final Object variantToken;

		public VirtualSlot(Identifier itemId, int count, int maxStack) {
			this(itemId, count, maxStack, itemId, (id, other) -> java.util.Objects.equals(id, other));
		}

		public VirtualSlot(
			Identifier itemId,
			int count,
			int maxStack,
			Object variantToken,
			java.util.function.BiPredicate<Identifier, Object> variantMatcher
		) {
			this.itemId = itemId;
			this.count = count;
			this.maxStack = Math.max(1, maxStack);
			this.variantToken = variantToken;
			this.variantMatcher = variantMatcher;
		}

		public boolean isEmpty() {
			return this.itemId == null || this.count <= 0;
		}

		public boolean matchesVariant(VirtualSlot other) {
			if (this.isEmpty() || other == null || other.isEmpty()) return false;
			if (!java.util.Objects.equals(this.itemId, other.itemId)) return false;
			return this.variantMatcher.test(other.itemId, other.variantToken);
		}

		public VirtualSlot copyWithCount(int newCount) {
			return new VirtualSlot(this.itemId, newCount, this.maxStack, this.variantToken, this.variantMatcher);
		}
	}

	public static final class VirtualContainer {
		public final BlockPos pos;
		public final ProtectedStorageManager.StorageAccessMode mode;
		public final Set<Identifier> allowedItems;
		public final boolean drain;
		public final List<VirtualSlot> slots;
		public final boolean modded;
		public final double distSqToCenter;
		public final boolean shulkerBox;

		public VirtualContainer(
			BlockPos pos,
			ProtectedStorageManager.StorageAccessMode mode,
			Set<Identifier> allowedItems,
			boolean drain,
			List<VirtualSlot> slots,
			boolean modded,
			double distSqToCenter
		) {
			this(pos, mode, allowedItems, drain, slots, modded, distSqToCenter, false);
		}

		public VirtualContainer(
			BlockPos pos,
			ProtectedStorageManager.StorageAccessMode mode,
			Set<Identifier> allowedItems,
			boolean drain,
			List<VirtualSlot> slots,
			boolean modded,
			double distSqToCenter,
			boolean shulkerBox
		) {
			this.pos = pos;
			this.mode = mode == null ? ProtectedStorageManager.StorageAccessMode.OPEN : mode;
			this.allowedItems = allowedItems == null ? Set.of() : allowedItems;
			this.drain = drain;
			this.slots = slots;
			this.modded = modded;
			this.distSqToCenter = distSqToCenter;
			this.shulkerBox = shulkerBox;
		}

		public boolean hasFilter() {
			return !this.allowedItems.isEmpty();
		}

		public boolean isOpen() {
			return this.mode == ProtectedStorageManager.StorageAccessMode.OPEN;
		}
	}

	public record VirtualTransfer(
		UUID claimId,
		UUID minionUuid,
		BlockPos sourcePos,
		int sourceSlot,
		BlockPos destPos,
		VirtualSlot plannedSlot,
		boolean sourceWasDrain,
		boolean sourceWasFiltered,
		long claimedAtTick
	) {}

	/**
	 * Lightweight container model used by the pure planning algorithm so routing rules
	 * can be verified both in live worlds and unit tests.
	 */
	public static final class PlanContainer {
		public final BlockPos pos;
		public final ProtectedStorageManager.StorageAccessMode mode;
		public final Set<Identifier> allowedItems;
		public final boolean drain;
		public final Inventory inventory;
		public final boolean modded;
		public final double distSqToCenter;

		public PlanContainer(
			BlockPos pos,
			ProtectedStorageManager.StorageAccessMode mode,
			Set<Identifier> allowedItems,
			boolean drain,
			Inventory inventory,
			boolean modded,
			double distSqToCenter
		) {
			this.pos = pos;
			this.mode = mode == null ? ProtectedStorageManager.StorageAccessMode.OPEN : mode;
			this.allowedItems = allowedItems == null ? Set.of() : allowedItems;
			this.drain = drain;
			this.inventory = inventory;
			this.modded = modded;
			this.distSqToCenter = distSqToCenter;
		}

		public boolean hasFilter() {
			return !this.allowedItems.isEmpty();
		}

		public boolean isOpen() {
			return this.mode == ProtectedStorageManager.StorageAccessMode.OPEN;
		}
	}

	public static final class OrganizeSession {
		private final UUID ownerUuid;
		private final String dimensionId;
		private final BlockPos anchorPos;
		private final Map<UUID, OrganizeTransfer> activeClaims = new ConcurrentHashMap<>();
		private final Set<String> fullDestItemKeys = ConcurrentHashMap.newKeySet();
		private final Map<BlockPos, Integer> unreachableFailCounts = new ConcurrentHashMap<>();
		private final Set<BlockPos> unreachableSourcePositions = ConcurrentHashMap.newKeySet();
		private volatile boolean active = true;
		private int movedStacksCount = 0;
		private int movedItemsCount = 0;
		private int skippedFullCount = 0;
		private int skippedUnreachableCount = 0;
		private long lastProgressTick = 0L;

		OrganizeSession(UUID ownerUuid, String dimensionId, BlockPos anchorPos, long worldTick) {
			this.ownerUuid = ownerUuid;
			this.dimensionId = dimensionId;
			this.anchorPos = anchorPos.toImmutable();
			this.lastProgressTick = worldTick;
		}

		public UUID getOwnerUuid() {
			return this.ownerUuid;
		}

		public String getDimensionId() {
			return this.dimensionId;
		}

		public BlockPos getAnchorPos() {
			return this.anchorPos;
		}

		public boolean isActive() {
			return this.active;
		}

		public int getMovedStacksCount() {
			return this.movedStacksCount;
		}

		public int getMovedItemsCount() {
			return this.movedItemsCount;
		}

		public int getSkippedFullCount() {
			return this.skippedFullCount;
		}
	}

	private final Map<UUID, OrganizeSession> sessionsByOwner = new ConcurrentHashMap<>();

	private StorageOrganizeManager() {}

	public static StorageOrganizeManager getInstance() {
		return INSTANCE;
	}

	public boolean hasActiveSession(UUID ownerUuid) {
		if (ownerUuid == null) return false;
		OrganizeSession session = this.sessionsByOwner.get(ownerUuid);
		return session != null && session.isActive();
	}

	public boolean hasEligibleSessionForMinion(ServerWorld world, BlockPos minionPos, UUID ownerUuid) {
		if (world == null || minionPos == null || ownerUuid == null) return false;
		if (ConstructionManager.getInstance().hasNonStalledActiveSessionForOwner(ownerUuid)) return false;
		OrganizeSession session = this.sessionsByOwner.get(ownerUuid);
		if (session == null || !session.isActive()) return false;
		if (!world.getRegistryKey().getValue().toString().equals(session.getDimensionId())) return false;
		return minionPos.getSquaredDistance(session.getAnchorPos()) <= MINION_RECRUIT_RADIUS * MINION_RECRUIT_RADIUS;
	}

	public OrganizeSession getSessionForOwner(UUID ownerUuid) {
		if (ownerUuid == null) return null;
		OrganizeSession session = this.sessionsByOwner.get(ownerUuid);
		return (session != null && session.isActive()) ? session : null;
	}

	public synchronized void startOrToggleOrganize(ServerPlayerEntity player, boolean cancelOnly) {
		if (player == null || player.isSpectator()) return;
		UUID ownerUuid = player.getUuid();
		ServerWorld world = player.getServerWorld();
		boolean blockedByConstruction = ConstructionManager.getInstance().hasNonStalledActiveSessionForOwner(ownerUuid);

		OrganizeSession existing = this.sessionsByOwner.get(ownerUuid);
		if (existing != null && existing.isActive()) {
			cancelSessionInternal(existing, world, player, false);
			return;
		}
		if (cancelOnly) {
			syncStatusToPlayer(player, false, blockedByConstruction);
			return;
		}
		if (blockedByConstruction) {
			player.sendMessage(
				Text.literal("§e⚠ Cannot organize chests while builders or auto minions are actively building or mining."),
				true
			);
			world.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), SoundCategory.PLAYERS, 0.8F, 0.75F);
			syncStatusToPlayer(player, false, true);
			return;
		}

		List<PlanContainer> containers = collectOrganizableContainers(world, player.getBlockPos(), ownerUuid);
		if (containers.isEmpty()) {
			player.sendMessage(Text.literal("§e⚠ No unlocked storage chests found nearby to organize."), true);
			world.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), SoundCategory.PLAYERS, 0.7F, 0.8F);
			syncStatusToPlayer(player, false, false);
			return;
		}

		List<MinionEntity> candidates = findEligibleMinions(world, player.getBlockPos(), ownerUuid);
		Set<String> dryRunSkipped = new HashSet<>();
		OrganizeTransfer firstPreview = planNextTransfer(world, containers, Map.of(), dryRunSkipped, UUID.randomUUID(), world.getTime());
		boolean hasBackpackWork = false;
		if (firstPreview == null) {
			for (MinionEntity candidate : candidates) {
				if (planBackpackTransferForMinion(world, candidate, containers, Map.of(), dryRunSkipped, world.getTime()) != null) {
					hasBackpackWork = true;
					break;
				}
			}
		}
		if (firstPreview == null && !hasBackpackWork) {
			String msg = dryRunSkipped.isEmpty()
				? "§a✔ Nearby chests and minion bags are already organized!"
				: "§e⚠ No items can be moved right now (matching/open destination chests are full).";
			player.sendMessage(Text.literal(msg), true);
			world.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), SoundCategory.PLAYERS, 0.7F, 1.2F);
			syncStatusToPlayer(player, false, false);
			return;
		}

		if (candidates.isEmpty()) {
			player.sendMessage(
				Text.literal("§e⚠ No idle Builder or Auto minions nearby (within 96 blocks) to organize chests."),
				true
			);
			world.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), SoundCategory.PLAYERS, 0.8F, 0.8F);
			syncStatusToPlayer(player, false, false);
			return;
		}

		String dimId = world.getRegistryKey().getValue().toString();
		OrganizeSession session = new OrganizeSession(ownerUuid, dimId, player.getBlockPos(), world.getTime());
		this.sessionsByOwner.put(ownerUuid, session);
		for (MinionEntity candidate : candidates) {
			if (candidate.isSitting()) {
				candidate.setSitting(false);
			}
			if (candidate.getGuardAnchorPos() != null) {
				candidate.setGuardAnchorPos(null);
			}
		}
		player.sendMessage(
			Text.literal("§b✦ Organizing nearby chests & backpacks with §f" + candidates.size() + " §bidle Builder/Auto minion(s)..."),
			true
		);
		world.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 0.9F, 1.25F);
		syncStatusToPlayer(player, true, false);
	}

	/**
	 * Immediately cancels any active Organize pass for {@code ownerUuid} due to an emergency retreat
	 * ({@code Cmd/Ctrl + R} Citadel Call), without sending a secondary action-bar message so the
	 * Citadel Call banner remains visible.
	 *
	 * @return {@code true} if an active organize session was cancelled.
	 */
	public synchronized boolean cancelForRetreat(UUID ownerUuid, ServerWorld world) {
		if (ownerUuid == null) return false;
		OrganizeSession existing = this.sessionsByOwner.get(ownerUuid);
		if (existing == null || !existing.isActive()) {
			return false;
		}
		existing.active = false;
		existing.activeClaims.clear();
		this.sessionsByOwner.remove(existing.ownerUuid, existing);
		ServerPlayerEntity player = findOnlinePlayer(world, ownerUuid);
		if (player != null) {
			boolean blocked = ConstructionManager.getInstance().hasNonStalledActiveSessionForOwner(ownerUuid);
			syncStatusToPlayer(player, false, blocked);
		}
		return true;
	}

	/**
	 * Immediately cancels any active Organize pass for {@code ownerUuid} because a build or mining session began.
	 * The player must click Organize again later to resume.
	 */
	public synchronized void cancelForConstructionStart(UUID ownerUuid, ServerWorld world) {
		if (ownerUuid == null) return;
		OrganizeSession existing = this.sessionsByOwner.get(ownerUuid);
		ServerPlayerEntity player = findOnlinePlayer(world, ownerUuid);
		if (existing != null && existing.isActive()) {
			cancelSessionInternal(existing, world, player, true);
		} else if (player != null) {
			syncStatusToPlayer(player, false, true);
		}
	}

	public synchronized void clearForPlayerDisconnect(UUID ownerUuid) {
		if (ownerUuid == null) return;
		OrganizeSession existing = this.sessionsByOwner.remove(ownerUuid);
		if (existing != null) {
			existing.active = false;
			existing.activeClaims.clear();
		}
	}

	private void cancelSessionInternal(
		OrganizeSession session,
		ServerWorld world,
		ServerPlayerEntity player,
		boolean forConstructionStart
	) {
		if (session == null) return;
		session.active = false;
		session.activeClaims.clear();
		this.sessionsByOwner.remove(session.ownerUuid, session);
		if (player != null) {
			if (forConstructionStart) {
				player.sendMessage(
					Text.literal("§e✦ Chest organization stopped for active build/mine — click Organize again when done."),
					true
				);
			} else {
				player.sendMessage(
					Text.literal("§e✦ Chest organization stopped (§f" + session.movedStacksCount + " §estack(s) sorted)."),
					true
				);
			}
			boolean blocked = forConstructionStart || ConstructionManager.getInstance().hasNonStalledActiveSessionForOwner(session.ownerUuid);
			syncStatusToPlayer(player, false, blocked);
		}
	}

	public synchronized void tick(ServerWorld world) {
		if (world == null || this.sessionsByOwner.isEmpty()) return;
		String dimId = world.getRegistryKey().getValue().toString();
		long now = world.getTime();

		for (OrganizeSession session : new ArrayList<>(this.sessionsByOwner.values())) {
			if (!session.isActive() || !dimId.equals(session.dimensionId)) {
				continue;
			}
			if (ConstructionManager.getInstance().hasNonStalledActiveSessionForOwner(session.ownerUuid)) {
				cancelForConstructionStart(session.ownerUuid, world);
				continue;
			}

			// Expire orphaned claims (e.g., minion died, dismissed, or unloaded mid-trip)
			Iterator<Map.Entry<UUID, OrganizeTransfer>> claimIt = session.activeClaims.entrySet().iterator();
			while (claimIt.hasNext()) {
				Map.Entry<UUID, OrganizeTransfer> entry = claimIt.next();
				if (now - entry.getValue().claimedAtTick() > CLAIM_TIMEOUT_TICKS) {
					claimIt.remove();
				}
			}

			if (session.activeClaims.isEmpty() && now - session.lastProgressTick >= 20L) {
				List<PlanContainer> containers = collectOrganizableContainers(world, session.anchorPos, session.ownerUuid);
				List<MinionEntity> minions = findEligibleMinions(world, session.anchorPos, session.ownerUuid);
				OrganizeTransfer next = containers.isEmpty()
					? null
					: planNextTransfer(world, containers, session.activeClaims, session.fullDestItemKeys, session.unreachableSourcePositions, UUID.randomUUID(), now);
				boolean hasBackpackWork = false;
				if (next == null && !containers.isEmpty()) {
					for (MinionEntity m : minions) {
						if (planBackpackTransferForMinion(world, m, containers, session.activeClaims, session.fullDestItemKeys, now) != null) {
							hasBackpackWork = true;
							break;
						}
					}
				}
				if (next == null && !hasBackpackWork) {
					completeSession(session, world);
				} else {
					if (minions.isEmpty()) {
						completeSession(session, world);
					} else {
						session.lastProgressTick = now;
					}
				}
			}
		}
	}

	private void completeSession(OrganizeSession session, ServerWorld world) {
		session.active = false;
		session.activeClaims.clear();
		this.sessionsByOwner.remove(session.ownerUuid, session);
		ServerPlayerEntity player = findOnlinePlayer(world, session.ownerUuid);
		if (player != null) {
			String summary;
			if (session.movedStacksCount == 0 && (session.skippedFullCount > 0 || session.skippedUnreachableCount > 0)) {
				summary = session.skippedUnreachableCount > 0
					? "§e⚠ Organize finished: 0 stacks moved — could not reach source chest(s)."
					: "§e⚠ Organize finished: 0 stacks moved — matching/open destination chests are full.";
			} else if (session.skippedFullCount > 0 || session.skippedUnreachableCount > 0) {
				summary = "§a✔ Organize complete: sorted §f" + session.movedItemsCount + " §aitems (§f"
					+ session.movedStacksCount + " §astacks); §esome items left in place.";
			} else {
				summary = "§a✔ Organize complete: sorted §f" + session.movedItemsCount + " §aitems (§f"
					+ session.movedStacksCount + " §astacks)!";
			}
			player.sendMessage(Text.literal(summary), true);
			world.playSound(null, player.getBlockPos(), SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.PLAYERS, 0.7F, 1.25F);
			boolean blocked = ConstructionManager.getInstance().hasNonStalledActiveSessionForOwner(session.ownerUuid);
			syncStatusToPlayer(player, false, blocked);
		}
	}

	/**
	 * Claims the next concrete transfer for {@code minion} in {@code session}, reserving capacity
	 * on the target destination so parallel builders never collide on the same empty slot.
	 */
	public synchronized OrganizeTransfer claimNextTransfer(ServerWorld world, MinionEntity minion, OrganizeSession session) {
		if (world == null || minion == null || session == null || !session.isActive()) {
			return null;
		}
		if (ConstructionManager.getInstance().hasNonStalledActiveSessionForOwner(session.ownerUuid)) {
			cancelForConstructionStart(session.ownerUuid, world);
			return null;
		}
		OrganizeTransfer existing = session.activeClaims.get(minion.getUuid());
		if (existing != null) {
			return existing;
		}

		List<PlanContainer> containers = collectOrganizableContainers(world, session.anchorPos, session.ownerUuid);
		if (containers.isEmpty()) {
			return null;
		}

		// 1. Offload any non-gear items from this minion's own backpack into matching Filtered or non-Drain Open chests first
		OrganizeTransfer transfer = planBackpackTransferForMinion(
			world,
			minion,
			containers,
			session.activeClaims,
			session.fullDestItemKeys,
			world.getTime()
		);
		if (transfer == null) {
			// 2. Otherwise claim next chest-to-chest transfer
			transfer = planNextTransfer(
				world,
				containers,
				session.activeClaims,
				session.fullDestItemKeys,
				session.unreachableSourcePositions,
				minion.getUuid(),
				world.getTime()
			);
		}
		if (transfer != null) {
			session.activeClaims.put(minion.getUuid(), transfer);
			session.lastProgressTick = world.getTime();
		}
		return transfer;
	}

	/**
	 * Plans a gear-safe backpack offload transfer for {@code minion} into the highest-priority
	 * Filtered {@code OPEN} chest or non-Drain unfiltered {@code OPEN} chest with space.
	 * Returns {@code null} if the minion has no offloadable items or no chest has capacity.
	 */
	public static OrganizeTransfer planBackpackTransferForMinion(
		ServerWorld world,
		MinionEntity minion,
		List<PlanContainer> containers,
		Map<UUID, OrganizeTransfer> activeClaims,
		Set<String> fullDestItemKeys,
		long worldTick
	) {
		if (minion == null || containers == null || containers.isEmpty()) return null;
		Inventory backpack = minion.getInventory();
		if (backpack == null) return null;

		Map<BlockPos, PlanContainer> byPos = new HashMap<>();
		List<VirtualContainer> virtualContainers = new ArrayList<>(containers.size());
		for (PlanContainer c : containers) {
			byPos.put(c.pos, c);
			virtualContainers.add(toVirtualContainer(c));
		}

		Map<UUID, VirtualTransfer> virtualClaims = new HashMap<>();
		if (activeClaims != null) {
			for (Map.Entry<UUID, OrganizeTransfer> entry : activeClaims.entrySet()) {
				OrganizeTransfer t = entry.getValue();
				if (t == null || t.plannedStack() == null || t.plannedStack().isEmpty()) continue;
				virtualClaims.put(entry.getKey(), new VirtualTransfer(
					t.claimId(),
					t.minionUuid(),
					t.sourcePos(),
					t.sourceSlot(),
					t.destPos(),
					toVirtualSlot(t.plannedStack(), 64),
					t.sourceWasDrain(),
					t.sourceWasFiltered(),
					t.claimedAtTick()
				));
			}
		}

		List<VirtualSlot> bagSlots = new ArrayList<>(backpack.size());
		for (int i = 0; i < backpack.size(); i++) {
			ItemStack st = backpack.getStack(i);
			if (MinionInventoryStorageHelper.isOrganizeOffloadableBackpackItem(st)) {
				bagSlots.add(toVirtualSlot(st, backpack.getMaxCountPerStack()));
			} else {
				bagSlots.add(new VirtualSlot(null, 0, 64));
			}
		}

		VirtualTransfer vt = planVirtualBackpackOffload(
			bagSlots,
			virtualContainers,
			virtualClaims,
			fullDestItemKeys,
			minion.getUuid(),
			worldTick,
			(dest, sample) -> {
				PlanContainer liveDest = byPos.get(dest.pos);
				if (liveDest != null && liveDest.inventory == null && liveDest.modded && world != null && sample.variantToken instanceof ItemStack st) {
					return ModStorageCompat.canAcceptStack(world, liveDest.pos, st) ? sample.count : 0;
				}
				return computeVirtualInsertableCount(dest, sample, List.of());
			}
		);
		if (vt == null) return null;

		ItemStack rawStack = backpack.getStack(vt.sourceSlot());
		if (rawStack == null || rawStack.isEmpty()) return null;
		ItemStack planned = rawStack.copy();
		planned.setCount(Math.min(rawStack.getCount(), vt.plannedSlot().count));
		return new OrganizeTransfer(
			vt.claimId(),
			minion.getUuid(),
			null,
			vt.sourceSlot(),
			vt.destPos(),
			planned,
			true,
			false,
			worldTick
		);
	}

	/** Pure virtual backpack offload planner (testable headless without Minecraft registry bootstrapping). */
	public static VirtualTransfer planVirtualBackpackOffload(
		List<VirtualSlot> bagSlots,
		List<VirtualContainer> containers,
		Map<UUID, VirtualTransfer> activeClaims,
		Set<String> fullDestItemKeys,
		UUID minionUuid,
		long worldTick,
		CapacityEvaluator externalCapacityEvaluator
	) {
		if (bagSlots == null || bagSlots.isEmpty() || containers == null || containers.isEmpty()) return null;
		Map<BlockPos, List<VirtualSlot>> pendingByDest = buildPendingVirtualMap(activeClaims);
		for (int slot = 0; slot < bagSlots.size(); slot++) {
			VirtualSlot stack = bagSlots.get(slot);
			if (stack == null || stack.isEmpty()) continue;
			VirtualContainer dest = selectBestVirtualDestination(
				containers,
				null,
				stack,
				true,
				true,
				pendingByDest,
				fullDestItemKeys,
				externalCapacityEvaluator
			);
			if (dest == null) continue;
			List<VirtualSlot> pending = pendingByDest.getOrDefault(dest.pos, List.of());
			int cap = (dest.slots == null && externalCapacityEvaluator != null)
				? externalCapacityEvaluator.evaluate(dest, stack)
				: computeVirtualInsertableCount(dest, stack, pending);
			if (cap <= 0) continue;
			return new VirtualTransfer(
				UUID.randomUUID(),
				minionUuid,
				null,
				slot,
				dest.pos,
				stack.copyWithCount(Math.min(stack.count, cap)),
				true,
				false,
				worldTick
			);
		}
		return null;
	}

	public synchronized void releaseClaim(OrganizeSession session, UUID minionUuid, boolean succeeded, int movedCount, ServerWorld world) {
		if (session == null || minionUuid == null) return;
		session.activeClaims.remove(minionUuid);
		if (succeeded && movedCount > 0) {
			session.movedStacksCount++;
			session.movedItemsCount += movedCount;
		}
		if (world != null) {
			session.lastProgressTick = world.getTime();
		}
	}

	public synchronized void markDestinationFull(OrganizeSession session, BlockPos destPos, Item item, ServerWorld world) {
		if (session == null || destPos == null || item == null) return;
		Identifier id = Registries.ITEM.getId(item);
		session.fullDestItemKeys.add(destKey(destPos, id));
		session.skippedFullCount++;
		if (world != null) {
			session.lastProgressTick = world.getTime();
		}
	}

	/**
	 * Records a navigation stall trying to reach {@code sourcePos}; after repeated failures (or when no
	 * alternative minion exists), excludes that container for the remainder of the Organize session so
	 * minions never infinite-loop on walled-off chests.
	 */
	public synchronized void markSourceUnreachable(
		OrganizeSession session,
		UUID minionUuid,
		BlockPos sourcePos,
		ServerWorld world
	) {
		if (session == null) return;
		if (minionUuid != null) {
			session.activeClaims.remove(minionUuid);
		}
		if (sourcePos != null) {
			BlockPos imm = sourcePos.toImmutable();
			int fails = session.unreachableFailCounts.merge(imm, 1, Integer::sum);
			int minionCount = world != null
				? findEligibleMinions(world, session.anchorPos, session.ownerUuid).size()
				: 1;
			if (fails >= Math.min(2, Math.max(1, minionCount))) {
				if (session.unreachableSourcePositions.add(imm)) {
					session.skippedUnreachableCount++;
				}
			}
		}
		if (world != null) {
			session.lastProgressTick = world.getTime();
		}
	}

	/**
	 * Resolves a fresh fallback destination (non-Drain unfiltered {@code OPEN} container) if a Drain or
	 * disallowed-filtered source's original destination became full mid-trip.
	 */
	public synchronized BlockPos findFallbackOpenDestination(
		ServerWorld world,
		OrganizeSession session,
		BlockPos excludePos,
		ItemStack stack
	) {
		if (world == null || session == null || stack == null || stack.isEmpty()) return null;
		List<PlanContainer> containers = collectOrganizableContainers(world, session.anchorPos, session.ownerUuid);
		Map<BlockPos, PlanContainer> byPos = new HashMap<>();
		List<VirtualContainer> virtualContainers = new ArrayList<>(containers.size());
		for (PlanContainer c : containers) {
			byPos.put(c.pos, c);
			virtualContainers.add(toVirtualContainer(c));
		}
		Map<UUID, VirtualTransfer> virtualClaims = new HashMap<>();
		for (Map.Entry<UUID, OrganizeTransfer> entry : session.activeClaims.entrySet()) {
			OrganizeTransfer t = entry.getValue();
			if (t == null || t.plannedStack() == null || t.plannedStack().isEmpty()) continue;
			virtualClaims.put(entry.getKey(), new VirtualTransfer(
				t.claimId(),
				t.minionUuid(),
				t.sourcePos(),
				t.sourceSlot(),
				t.destPos(),
				toVirtualSlot(t.plannedStack(), 64),
				t.sourceWasDrain(),
				t.sourceWasFiltered(),
				t.claimedAtTick()
			));
		}
		Map<BlockPos, List<VirtualSlot>> pendingByDest = buildPendingVirtualMap(virtualClaims);
		VirtualSlot sample = toVirtualSlot(stack, 64);
		VirtualContainer dest = selectBestVirtualDestination(
			virtualContainers,
			excludePos,
			sample,
			true,
			false,
			pendingByDest,
			session.fullDestItemKeys,
			(d, s) -> {
				PlanContainer liveDest = byPos.get(d.pos);
				if (liveDest != null && liveDest.inventory == null && liveDest.modded && s.variantToken instanceof ItemStack st) {
					return ModStorageCompat.canAcceptStack(world, liveDest.pos, st) ? s.count : 0;
				}
				return computeVirtualInsertableCount(d, s, List.of());
			}
		);
		return dest != null ? dest.pos : null;
	}

	private static List<MinionEntity> findEligibleMinions(ServerWorld world, BlockPos center, UUID ownerUuid) {
		Box searchBox = new Box(center).expand(MINION_RECRUIT_RADIUS);
		List<MinionEntity> found = new ArrayList<>();
		for (MinionEntity minion : world.getEntitiesByClass(MinionEntity.class, searchBox, m ->
			m != null && m.isAlive() && m.isTamed() && ownerUuid.equals(m.getOwnerUuid())
		)) {
			if (minion.getRole() == MinionRole.BUILDER) {
				found.add(minion);
			} else if (minion.getRole() == MinionRole.AUTO && minion.getTarget() == null && minion.getPatrolRouteId() < 0) {
				found.add(minion);
			}
		}
		return found;
	}

	/**
	 * Collects all deduplicated, loaded, non-locked, barrier-permitted storage containers
	 * (including Shulker Boxes) within the Organize radius around {@code center}.
	 */
	public static List<PlanContainer> collectOrganizableContainers(ServerWorld world, BlockPos center, UUID ownerUuid) {
		if (world == null || center == null) return List.of();
		ProtectedStorageManager storageMgr = ProtectedStorageManager.getInstance();
		Set<BlockPos> visited = new HashSet<>();
		List<PlanContainer> result = new ArrayList<>();

		int minChunkX = (center.getX() - ORGANIZE_HORIZONTAL_RADIUS) >> 4;
		int maxChunkX = (center.getX() + ORGANIZE_HORIZONTAL_RADIUS) >> 4;
		int minChunkZ = (center.getZ() - ORGANIZE_HORIZONTAL_RADIUS) >> 4;
		int maxChunkZ = (center.getZ() + ORGANIZE_HORIZONTAL_RADIUS) >> 4;

		for (int cx = minChunkX; cx <= maxChunkX; cx++) {
			for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
				if (!world.isChunkLoaded(cx, cz)) continue;
				WorldChunk chunk = world.getWorldChunk(new BlockPos(cx << 4, center.getY(), cz << 4));
				if (chunk == null) continue;
				for (BlockEntity be : chunk.getBlockEntities().values()) {
					BlockPos rawPos = be.getPos();
					if (Math.abs(rawPos.getX() - center.getX()) > ORGANIZE_HORIZONTAL_RADIUS
						|| Math.abs(rawPos.getY() - center.getY()) > ORGANIZE_VERTICAL_RADIUS
						|| Math.abs(rawPos.getZ() - center.getZ()) > ORGANIZE_HORIZONTAL_RADIUS) {
						continue;
					}
					if (!MinionInventoryStorageHelper.isAllowedStorageBlockEntity(world, rawPos, be)) {
						continue;
					}
					BlockPos canonical = ProtectedStorageManager.getCanonicalContainerPos(world, rawPos).toImmutable();
					if (!visited.add(canonical)) {
						continue;
					}
					visited.addAll(ProtectedStorageManager.resolveContainerPositions(world, canonical));
					if (ownerUuid != null && BarrierManager.getInstance().isPositionProtectedByOtherOwner(world, canonical, ownerUuid)) {
						continue;
					}
					ProtectedStorageManager.StorageAccessMode mode = storageMgr.getAccessMode(world, canonical);
					if (mode == ProtectedStorageManager.StorageAccessMode.LOCKED) {
						continue;
					}
					// Never let one player's Organize eject items from or sort items into another player's filtered chest
					if (ownerUuid != null && storageMgr.hasItemFilterForOtherOwner(world, canonical, ownerUuid)) {
						continue;
					}
					Set<Identifier> allowed = storageMgr.getAllowedItems(world, canonical, ownerUuid);
					boolean drain = storageMgr.isDrainEnabled(world, canonical, ownerUuid);
					Inventory inv = MinionInventoryStorageHelper.getRawVanillaContainerInventory(world, canonical);
					boolean modded = (inv == null) && ModStorageCompat.isModdedStorage(world, canonical, be);
					if (inv == null && !modded) {
						continue;
					}
					result.add(new PlanContainer(
						canonical,
						mode,
						allowed,
						drain,
						inv,
						modded,
						canonical.getSquaredDistance(center)
					));
				}
			}
		}

		// Sort deterministically: closest first
		result.sort(Comparator.comparingDouble(c -> c.distSqToCenter));
		return result;
	}

	/**
	 * Pure planning method: selects the next valid transfer across {@code containers}, delegating to
	 * {@link #planVirtualTransfer} so live worlds and headless tests execute the identical routing logic.
	 */
	public static OrganizeTransfer planNextTransfer(
		ServerWorld world,
		List<PlanContainer> containers,
		Map<UUID, OrganizeTransfer> activeClaims,
		Set<String> fullDestItemKeys,
		UUID minionUuid,
		long worldTick
	) {
		return planNextTransfer(world, containers, activeClaims, fullDestItemKeys, Set.of(), minionUuid, worldTick);
	}

	public static OrganizeTransfer planNextTransfer(
		ServerWorld world,
		List<PlanContainer> containers,
		Map<UUID, OrganizeTransfer> activeClaims,
		Set<String> fullDestItemKeys,
		Set<BlockPos> unreachableSourcePositions,
		UUID minionUuid,
		long worldTick
	) {
		if (containers == null || containers.isEmpty()) return null;

		Map<BlockPos, PlanContainer> byPos = new HashMap<>();
		List<VirtualContainer> virtualContainers = new ArrayList<>(containers.size());
		for (PlanContainer c : containers) {
			byPos.put(c.pos, c);
			if (unreachableSourcePositions != null && c.pos != null && unreachableSourcePositions.contains(c.pos)) {
				// Still keep filtered/open destination capacity visible while skipping it as a source below
			}
			virtualContainers.add(toVirtualContainer(c));
		}

		Map<UUID, VirtualTransfer> virtualClaims = new HashMap<>();
		if (activeClaims != null) {
			for (Map.Entry<UUID, OrganizeTransfer> entry : activeClaims.entrySet()) {
				OrganizeTransfer t = entry.getValue();
				if (t == null || t.plannedStack() == null || t.plannedStack().isEmpty()) continue;
				virtualClaims.put(entry.getKey(), new VirtualTransfer(
					t.claimId(),
					t.minionUuid(),
					t.sourcePos(),
					t.sourceSlot(),
					t.destPos(),
					toVirtualSlot(t.plannedStack(), 64),
					t.sourceWasDrain(),
					t.sourceWasFiltered(),
					t.claimedAtTick()
				));
			}
		}

		VirtualTransfer vt = planVirtualTransfer(
			virtualContainers,
			virtualClaims,
			fullDestItemKeys,
			unreachableSourcePositions,
			minionUuid,
			worldTick,
			(dest, sample) -> {
				PlanContainer liveDest = byPos.get(dest.pos);
				if (liveDest != null && liveDest.inventory == null && liveDest.modded && world != null && sample.variantToken instanceof ItemStack st) {
					return ModStorageCompat.canAcceptStack(world, liveDest.pos, st) ? sample.count : 0;
				}
				return computeVirtualInsertableCount(dest, sample, List.of());
			}
		);
		if (vt == null) return null;

		PlanContainer liveSrc = byPos.get(vt.sourcePos());
		if (liveSrc == null || liveSrc.inventory == null) return null;
		ItemStack rawStack = liveSrc.inventory.getStack(vt.sourceSlot());
		if (rawStack == null || rawStack.isEmpty()) return null;
		ItemStack planned = rawStack.copy();
		planned.setCount(Math.min(rawStack.getCount(), vt.plannedSlot().count));
		return new OrganizeTransfer(
			vt.claimId(),
			vt.minionUuid(),
			vt.sourcePos(),
			vt.sourceSlot(),
			vt.destPos(),
			planned,
			vt.sourceWasDrain(),
			vt.sourceWasFiltered(),
			vt.claimedAtTick()
		);
	}

	private static boolean isShulkerBoxSlot(VirtualSlot slot) {
		if (slot == null || slot.isEmpty()) return false;
		if (slot.variantToken instanceof ItemStack st) {
			return net.minecraft.block.Block.getBlockFromItem(st.getItem()) instanceof net.minecraft.block.ShulkerBoxBlock;
		}
		if (slot.itemId != null) {
			String path = slot.itemId.getPath();
			return path != null && path.endsWith("shulker_box");
		}
		return false;
	}

	private static VirtualContainer toVirtualContainer(PlanContainer c) {
		List<VirtualSlot> slots = null;
		boolean isShulkerBox = c.inventory instanceof ShulkerBoxBlockEntity;
		if (c.inventory != null) {
			int size = c.inventory.size();
			int maxPerInv = c.inventory.getMaxCountPerStack();
			slots = new ArrayList<>(size);
			for (int i = 0; i < size; i++) {
				ItemStack st = c.inventory.getStack(i);
				if (st == null || st.isEmpty() || st.getItem() == Items.AIR) {
					slots.add(new VirtualSlot(null, 0, maxPerInv));
				} else {
					slots.add(toVirtualSlot(st, maxPerInv));
				}
			}
		}
		return new VirtualContainer(c.pos, c.mode, c.allowedItems, c.drain, slots, c.modded, c.distSqToCenter, isShulkerBox);
	}

	private static VirtualSlot toVirtualSlot(ItemStack st, int maxPerInv) {
		Identifier id = Registries.ITEM.getId(st.getItem());
		ItemStack token = st.copyWithCount(1);
		int max = Math.min(st.getMaxCount(), maxPerInv);
		return new VirtualSlot(
			id,
			st.getCount(),
			max,
			token,
			(otherId, otherToken) -> (otherToken instanceof ItemStack otherStack)
				&& ItemStack.areItemsAndComponentsEqual(token, otherStack)
		);
	}

	@FunctionalInterface
	public interface CapacityEvaluator {
		int evaluate(VirtualContainer dest, VirtualSlot sample);
	}

	public static VirtualTransfer planVirtualTransfer(
		List<VirtualContainer> containers,
		Map<UUID, VirtualTransfer> activeClaims,
		Set<String> fullDestItemKeys,
		UUID minionUuid,
		long worldTick
	) {
		return planVirtualTransfer(containers, activeClaims, fullDestItemKeys, minionUuid, worldTick, null);
	}

	/**
	 * Shared headless-capable Organize planner: prioritizes Drain and disallowed-filtered sources,
	 * routes to matching Filtered OPEN chests first and non-Drain Open chests second, skips full
	 * destinations without looping, and honors concurrent multi-minion slot reservations.
	 */
	public static VirtualTransfer planVirtualTransfer(
		List<VirtualContainer> containers,
		Map<UUID, VirtualTransfer> activeClaims,
		Set<String> fullDestItemKeys,
		UUID minionUuid,
		long worldTick,
		CapacityEvaluator externalCapacityEvaluator
	) {
		return planVirtualTransfer(containers, activeClaims, fullDestItemKeys, Set.of(), minionUuid, worldTick, externalCapacityEvaluator);
	}

	public static VirtualTransfer planVirtualTransfer(
		List<VirtualContainer> containers,
		Map<UUID, VirtualTransfer> activeClaims,
		Set<String> fullDestItemKeys,
		Set<BlockPos> unreachableSourcePositions,
		UUID minionUuid,
		long worldTick,
		CapacityEvaluator externalCapacityEvaluator
	) {
		if (containers == null || containers.isEmpty()) return null;

		Map<BlockPos, List<VirtualSlot>> pendingIncomingByDest = buildPendingVirtualMap(activeClaims);
		Map<BlockPos, Set<Integer>> reservedSourceSlots = new HashMap<>();
		if (activeClaims != null) {
			for (VirtualTransfer claim : activeClaims.values()) {
				if (claim == null) continue;
				reservedSourceSlots
					.computeIfAbsent(claim.sourcePos(), k -> new HashSet<>())
					.add(claim.sourceSlot());
			}
		}

		// Prioritize sources: (1) Drain containers, (2) Filtered containers with disallowed items, (3) Open non-Drain containers
		List<VirtualContainer> orderedSources = new ArrayList<>(containers);
		orderedSources.sort(Comparator
			.comparingInt(StorageOrganizeManager::sourcePriorityBucket)
			.thenComparingDouble(c -> c.distSqToCenter));

		for (VirtualContainer src : orderedSources) {
			if (src.slots == null) {
				continue;
			}
			if (unreachableSourcePositions != null && src.pos != null && unreachableSourcePositions.contains(src.pos)) {
				continue;
			}
			boolean srcIsDrain = src.drain;
			boolean srcHasFilter = src.hasFilter();
			// Normal TAKE_ONLY (not Drain and not Filtered) is never moved out of during Organize
			if (src.mode == ProtectedStorageManager.StorageAccessMode.TAKE_ONLY && !srcIsDrain && !srcHasFilter) {
				continue;
			}

			Set<Integer> claimedSlots = reservedSourceSlots.getOrDefault(src.pos, Set.of());
			for (int slot = 0; slot < src.slots.size(); slot++) {
				if (claimedSlots.contains(slot)) continue;
				VirtualSlot stack = src.slots.get(slot);
				if (stack == null || stack.isEmpty()) continue;

				Identifier itemId = stack.itemId;
				boolean disallowedInFiltered = srcHasFilter && !src.allowedItems.contains(itemId);
				if (srcHasFilter && !srcIsDrain && !disallowedInFiltered) {
					continue;
				}

				boolean allowOpenFallback = srcIsDrain || disallowedInFiltered;
				VirtualContainer dest = selectBestVirtualDestination(
					containers,
					src.pos,
					stack,
					allowOpenFallback,
					true,
					pendingIncomingByDest,
					fullDestItemKeys,
					externalCapacityEvaluator
				);
				if (dest == null) {
					continue;
				}

				List<VirtualSlot> pending = pendingIncomingByDest.getOrDefault(dest.pos, List.of());
				int capacity = (dest.slots == null && externalCapacityEvaluator != null)
					? externalCapacityEvaluator.evaluate(dest, stack)
					: computeVirtualInsertableCount(dest, stack, pending);
				if (capacity <= 0) {
					if (fullDestItemKeys != null) {
						fullDestItemKeys.add(destKey(dest.pos, itemId));
					}
					continue;
				}

				int plannedCount = Math.min(stack.count, capacity);
				return new VirtualTransfer(
					UUID.randomUUID(),
					minionUuid,
					src.pos,
					slot,
					dest.pos,
					stack.copyWithCount(plannedCount),
					srcIsDrain,
					srcHasFilter,
					worldTick
				);
			}
		}

		return null;
	}

	private static int sourcePriorityBucket(VirtualContainer c) {
		if (c.drain) return 0;
		if (c.hasFilter()) return 1;
		return 2;
	}

	private static Map<BlockPos, List<VirtualSlot>> buildPendingVirtualMap(Map<UUID, VirtualTransfer> activeClaims) {
		if (activeClaims == null || activeClaims.isEmpty()) return Map.of();
		Map<BlockPos, List<VirtualSlot>> map = new HashMap<>();
		for (VirtualTransfer claim : activeClaims.values()) {
			if (claim == null || claim.destPos() == null || claim.plannedSlot() == null || claim.plannedSlot().isEmpty()) {
				continue;
			}
			map.computeIfAbsent(claim.destPos(), k -> new ArrayList<>()).add(claim.plannedSlot());
		}
		return map;
	}

	private static VirtualContainer selectBestVirtualDestination(
		List<VirtualContainer> containers,
		BlockPos sourcePos,
		VirtualSlot stack,
		boolean allowOpenFallback,
		boolean allowFilteredDest,
		Map<BlockPos, List<VirtualSlot>> pendingIncomingByDest,
		Set<String> fullDestItemKeys,
		CapacityEvaluator externalCapacityEvaluator
	) {
		Identifier itemId = stack.itemId;
		String skipSuffix = "|" + itemId;

		// Pass 1: Matching Filtered OPEN containers
		if (allowFilteredDest) {
			VirtualContainer bestFilteredMerge = null;
			VirtualContainer bestFilteredAny = null;
			for (VirtualContainer cand : containers) {
				if (cand.pos != null && cand.pos.equals(sourcePos)) continue;
				if (!cand.isOpen() || cand.drain || !cand.hasFilter()) continue;
				if (!cand.allowedItems.contains(itemId)) continue;
				if (fullDestItemKeys != null && fullDestItemKeys.contains(cand.pos.asLong() + skipSuffix)) continue;

				List<VirtualSlot> pending = pendingIncomingByDest.getOrDefault(cand.pos, List.of());
				int cap = (cand.slots == null && externalCapacityEvaluator != null)
					? externalCapacityEvaluator.evaluate(cand, stack)
					: computeVirtualInsertableCount(cand, stack, pending);
				if (cap <= 0) {
					if (fullDestItemKeys != null) {
						fullDestItemKeys.add(cand.pos.asLong() + skipSuffix);
					}
					continue;
				}
				if (hasMatchingPartialVirtualStack(cand.slots, stack)) {
					if (bestFilteredMerge == null || cand.distSqToCenter < bestFilteredMerge.distSqToCenter) {
						bestFilteredMerge = cand;
					}
				} else if (bestFilteredAny == null || cand.distSqToCenter < bestFilteredAny.distSqToCenter) {
					bestFilteredAny = cand;
				}
			}
			if (bestFilteredMerge != null) return bestFilteredMerge;
			if (bestFilteredAny != null) return bestFilteredAny;
		}

		// Pass 2: Non-Drain Unfiltered OPEN fallback (ONLY for Drain or disallowed filtered items)
		if (!allowOpenFallback) {
			return null;
		}

		VirtualContainer bestOpenMerge = null;
		VirtualContainer bestOpenAny = null;
		for (VirtualContainer cand : containers) {
			if (cand.pos != null && cand.pos.equals(sourcePos)) continue;
			if (!cand.isOpen() || cand.drain || cand.hasFilter()) continue;
			if (fullDestItemKeys != null && fullDestItemKeys.contains(cand.pos.asLong() + skipSuffix)) continue;

			List<VirtualSlot> pending = pendingIncomingByDest.getOrDefault(cand.pos, List.of());
			int cap = (cand.slots == null && externalCapacityEvaluator != null)
				? externalCapacityEvaluator.evaluate(cand, stack)
				: computeVirtualInsertableCount(cand, stack, pending);
			if (cap <= 0) {
				if (fullDestItemKeys != null) {
					fullDestItemKeys.add(cand.pos.asLong() + skipSuffix);
				}
				continue;
			}
			if (hasMatchingPartialVirtualStack(cand.slots, stack)) {
				if (bestOpenMerge == null || cand.distSqToCenter < bestOpenMerge.distSqToCenter) {
					bestOpenMerge = cand;
				}
			} else if (bestOpenAny == null || cand.distSqToCenter < bestOpenAny.distSqToCenter) {
				bestOpenAny = cand;
			}
		}
		return bestOpenMerge != null ? bestOpenMerge : bestOpenAny;
	}

	private static boolean hasMatchingPartialVirtualStack(List<VirtualSlot> slots, VirtualSlot stack) {
		if (slots == null || stack == null || stack.isEmpty()) return false;
		for (VirtualSlot existing : slots) {
			if (existing != null && !existing.isEmpty() && existing.matchesVariant(stack) && existing.count < existing.maxStack) {
				return true;
			}
		}
		return false;
	}

	public static int computeVirtualInsertableCount(
		VirtualContainer dest,
		VirtualSlot sample,
		List<VirtualSlot> pendingIncoming
	) {
		if (dest == null || dest.slots == null || sample == null || sample.isEmpty()) return 0;
		// Prevent nesting Shulker Box items inside placed Shulker Box destinations
		if (dest.shulkerBox && isShulkerBoxSlot(sample)) return 0;
		int size = dest.slots.size();
		VirtualSlot[] simSlots = new VirtualSlot[size];
		for (int i = 0; i < size; i++) {
			VirtualSlot st = dest.slots.get(i);
			simSlots[i] = (st == null || st.isEmpty()) ? null : st.copyWithCount(st.count);
		}

		if (pendingIncoming != null && !pendingIncoming.isEmpty()) {
			for (VirtualSlot pending : pendingIncoming) {
				if (pending == null || pending.isEmpty()) continue;
				int rem = pending.count;
				for (int i = 0; i < size && rem > 0; i++) {
					VirtualSlot cur = simSlots[i];
					if (cur != null && cur.matchesVariant(pending) && cur.count < cur.maxStack) {
						int add = Math.min(rem, cur.maxStack - cur.count);
						cur.count += add;
						rem -= add;
					}
				}
				for (int i = 0; i < size && rem > 0; i++) {
					if (simSlots[i] == null) {
						int add = Math.min(rem, pending.maxStack);
						simSlots[i] = pending.copyWithCount(add);
						rem -= add;
					}
				}
			}
		}

		int insertable = 0;
		for (int i = 0; i < size; i++) {
			VirtualSlot cur = simSlots[i];
			if (cur == null) {
				insertable += sample.maxStack;
			} else if (cur.matchesVariant(sample) && cur.count < cur.maxStack) {
				insertable += (cur.maxStack - cur.count);
			}
			if (insertable >= sample.count) {
				return sample.count;
			}
		}
		return insertable;
	}

	private static String destKey(BlockPos pos, Identifier itemId) {
		return pos.asLong() + "|" + itemId;
	}

	private static ServerPlayerEntity findOnlinePlayer(ServerWorld world, UUID ownerUuid) {
		if (world == null || ownerUuid == null || world.getServer() == null) return null;
		return world.getServer().getPlayerManager().getPlayer(ownerUuid);
	}

	public static void syncStatusToPlayer(ServerPlayerEntity player) {
		if (player == null) return;
		UUID ownerUuid = player.getUuid();
		boolean active = INSTANCE.hasActiveSession(ownerUuid);
		boolean blocked = ConstructionManager.getInstance().hasNonStalledActiveSessionForOwner(ownerUuid);
		syncStatusToPlayer(player, active, blocked);
	}

	public static void syncStatusToPlayer(ServerPlayerEntity player, boolean organizingActive, boolean blockedByConstruction) {
		if (player == null) return;
		ServerPlayNetworking.send(player, new SyncOrganizeStatusPayload(organizingActive, blockedByConstruction));
	}

	public static void syncBlockedStatusToOwner(MinecraftServer server, UUID ownerUuid) {
		if (server == null || ownerUuid == null) return;
		ServerPlayerEntity player = server.getPlayerManager().getPlayer(ownerUuid);
		if (player != null) {
			syncStatusToPlayer(player);
		}
	}

	public static void resetForTesting() {
		INSTANCE.sessionsByOwner.clear();
	}
}
