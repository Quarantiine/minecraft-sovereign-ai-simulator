package com.example.entity.ai.goal;

import com.example.barrier.ProtectedStorageManager;
import com.example.barrier.StorageOrganizeManager;
import com.example.construction.ConstructionManager;
import com.example.entity.ai.logistics.MinionInventoryStorageHelper;
import com.example.entity.ai.logistics.ModStorageCompat;
import com.example.entity.custom.MinionEntity;
import com.example.entity.custom.MinionRole;
import java.util.EnumSet;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * Autonomous storage organization AI goal for idle {@link MinionRole#BUILDER} and {@link MinionRole#AUTO} minions.
 * Executes verified chest-to-chest transfers coordinated by {@link StorageOrganizeManager}, and yields immediately
 * whenever the owner initiates any build or mining session.
 */
public class MinionOrganizeGoal extends Goal {

	private static final double INTERACT_REACH_SQ = 12.25D; // 3.5 blocks
	private static final int MAX_NAV_TICKS = 160;
	private static final double MOVE_SPEED = 1.15D;

	private final MinionEntity minion;
	private StorageOrganizeManager.OrganizeSession currentSession = null;
	private StorageOrganizeManager.OrganizeTransfer currentTransfer = null;
	private BlockPos activeTargetPos = null;
	private boolean returningRemainderToSource = false;
	private ItemStack carryingStack = ItemStack.EMPTY;
	private ItemStack savedHeldWeapon = ItemStack.EMPTY;
	private int navTicks = 0;

	public MinionOrganizeGoal(MinionEntity minion) {
		this.minion = minion;
		this.setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
	}

	@Override
	public boolean canStart() {
		if (!this.minion.isAlive() || !this.minion.isTamed() || this.minion.getOwnerUuid() == null) {
			return false;
		}
		if (!(this.minion.getWorld() instanceof ServerWorld serverWorld)) {
			return false;
		}
		if (ConstructionManager.getInstance().hasNonStalledActiveSessionForOwner(this.minion.getOwnerUuid())) {
			return false;
		}
		if (!isEligibleRoleForOrganize()) {
			return false;
		}
		if (this.minion.isActivelyBuilding() || this.minion.isPhasingBlocks() || this.minion.isArcaneLevitating()) {
			return false;
		}
		StorageOrganizeManager orgMgr = StorageOrganizeManager.getInstance();
		if (!orgMgr.hasEligibleSessionForMinion(serverWorld, this.minion.getBlockPos(), this.minion.getOwnerUuid())) {
			return false;
		}
		StorageOrganizeManager.OrganizeSession session = orgMgr.getSessionForOwner(this.minion.getOwnerUuid());
		if (session == null || !session.isActive()) {
			return false;
		}
		StorageOrganizeManager.OrganizeTransfer claimed = orgMgr.claimNextTransfer(serverWorld, this.minion, session);
		if (claimed == null) {
			return false;
		}
		if (this.minion.isSitting()) {
			this.minion.setSitting(false);
		}
		if (this.minion.getGuardAnchorPos() != null) {
			this.minion.setGuardAnchorPos(null);
		}
		this.currentSession = session;
		this.currentTransfer = claimed;
		this.returningRemainderToSource = false;
		this.carryingStack = ItemStack.EMPTY;
		this.activeTargetPos = (claimed.sourcePos() == null) ? claimed.destPos() : claimed.sourcePos();
		return true;
	}

	@Override
	public boolean shouldContinue() {
		if (!this.minion.isAlive() || !this.minion.isTamed() || this.minion.getOwnerUuid() == null) {
			return false;
		}
		if (!(this.minion.getWorld() instanceof ServerWorld)) {
			return false;
		}
		if (ConstructionManager.getInstance().hasNonStalledActiveSessionForOwner(this.minion.getOwnerUuid())) {
			return false;
		}
		if (this.currentSession == null || !this.currentSession.isActive()) {
			return false;
		}
		if (this.minion.isSitting()) {
			return false;
		}
		if (this.minion.getRole() == MinionRole.AUTO) {
			if (this.minion.getTarget() != null || this.minion.isReadyOrChannelingMedicHeal()) {
				return false;
			}
		} else if (this.minion.getRole() != MinionRole.BUILDER) {
			return false;
		}
		return this.currentTransfer != null || !this.carryingStack.isEmpty();
	}

	@Override
	public void start() {
		this.navTicks = 0;
		this.carryingStack = ItemStack.EMPTY;
		this.returningRemainderToSource = false;
		this.savedHeldWeapon = this.minion.getEquippedStack(EquipmentSlot.MAINHAND).copy();
		if (this.currentTransfer != null && this.currentTransfer.sourcePos() == null && this.minion.getWorld() instanceof ServerWorld sw) {
			if (!extractFromOwnBackpack(sw, this.currentTransfer)) {
				this.currentTransfer = null;
				this.activeTargetPos = null;
				return;
			}
		}
		this.minion.setActivelyOrganizing(true);
		if (this.activeTargetPos != null) {
			navigateTo(this.activeTargetPos);
		}
	}

	private boolean extractFromOwnBackpack(ServerWorld world, StorageOrganizeManager.OrganizeTransfer transfer) {
		Inventory bag = this.minion.getInventory();
		int slot = transfer.sourceSlot();
		if (bag != null && slot >= 0 && slot < bag.size()) {
			ItemStack inSlot = bag.getStack(slot);
			if (!inSlot.isEmpty() && ItemStack.areItemsAndComponentsEqual(inSlot, transfer.plannedStack())) {
				int take = Math.min(transfer.plannedStack().getCount(), inSlot.getCount());
				this.carryingStack = inSlot.split(take);
				bag.markDirty();
				this.minion.equipStack(EquipmentSlot.MAINHAND, this.carryingStack.copy());
				this.activeTargetPos = transfer.destPos();
				return true;
			}
		}
		StorageOrganizeManager.getInstance().releaseClaim(this.currentSession, this.minion.getUuid(), false, 0, world);
		return false;
	}

	@Override
	public void tick() {
		if (!(this.minion.getWorld() instanceof ServerWorld serverWorld)) {
			return;
		}
		if (this.currentSession == null || !this.currentSession.isActive()) {
			return;
		}

		if (this.currentTransfer == null && this.carryingStack.isEmpty()) {
			StorageOrganizeManager.OrganizeTransfer next = StorageOrganizeManager.getInstance()
				.claimNextTransfer(serverWorld, this.minion, this.currentSession);
			if (next == null) {
				return;
			}
			this.currentTransfer = next;
			this.returningRemainderToSource = false;
			this.navTicks = 0;
			if (next.sourcePos() == null) {
				if (extractFromOwnBackpack(serverWorld, next)) {
					navigateTo(this.activeTargetPos);
				} else {
					this.currentTransfer = null;
					this.activeTargetPos = null;
				}
				return;
			} else {
				this.activeTargetPos = next.sourcePos();
				navigateTo(this.activeTargetPos);
			}
		}

		if (this.activeTargetPos == null) {
			return;
		}

		Vec3d targetCenter = Vec3d.ofCenter(this.activeTargetPos);
		this.minion.getLookControl().lookAt(targetCenter.x, targetCenter.y, targetCenter.z);
		double distSq = this.minion.squaredDistanceTo(targetCenter);

		if (distSq > INTERACT_REACH_SQ) {
			this.navTicks++;
			if (this.navTicks % 15 == 1 || this.minion.getNavigation().isIdle()) {
				navigateTo(this.activeTargetPos);
			}
			if (this.navTicks > MAX_NAV_TICKS) {
				// Mark unreachable source or deliver remotely if carrying items and pathing stalled
				if (this.carryingStack.isEmpty()) {
					BlockPos unreachableSrc = this.currentTransfer != null ? this.currentTransfer.sourcePos() : null;
					StorageOrganizeManager.getInstance().markSourceUnreachable(
						this.currentSession,
						this.minion.getUuid(),
						unreachableSrc,
						serverWorld
					);
					this.currentTransfer = null;
					this.activeTargetPos = null;
					this.navTicks = 0;
				} else {
					// Perform remote handoff cleanly if pathing around dense chests stalled while carrying
					handleArriveAtDestination(serverWorld);
				}
			}
			return;
		}

		this.minion.getNavigation().stop();
		this.navTicks = 0;

		if (this.carryingStack.isEmpty()) {
			handleArriveAtSource(serverWorld);
		} else {
			handleArriveAtDestination(serverWorld);
		}
	}

	private void handleArriveAtSource(ServerWorld world) {
		StorageOrganizeManager orgMgr = StorageOrganizeManager.getInstance();
		if (this.currentTransfer == null || this.currentTransfer.sourcePos() == null) return;
		BlockPos srcPos = this.currentTransfer.sourcePos();
		BlockEntity be = world.getBlockEntity(srcPos);
		if (!MinionInventoryStorageHelper.isAccessibleStorage(world, srcPos, be)) {
			orgMgr.releaseClaim(this.currentSession, this.minion.getUuid(), false, 0, world);
			this.currentTransfer = null;
			this.activeTargetPos = null;
			return;
		}
		Inventory inv = MinionInventoryStorageHelper.getRawVanillaContainerInventory(world, srcPos);
		if (inv == null) {
			orgMgr.releaseClaim(this.currentSession, this.minion.getUuid(), false, 0, world);
			this.currentTransfer = null;
			this.activeTargetPos = null;
			return;
		}

		ItemStack expected = this.currentTransfer.plannedStack();
		int slot = this.currentTransfer.sourceSlot();
		if (slot < 0 || slot >= inv.size()) {
			slot = findMatchingSlot(inv, expected);
		} else {
			ItemStack atSlot = inv.getStack(slot);
			if (atSlot.isEmpty() || !ItemStack.areItemsAndComponentsEqual(atSlot, expected)) {
				slot = findMatchingSlot(inv, expected);
			}
		}

		if (slot < 0) {
			orgMgr.releaseClaim(this.currentSession, this.minion.getUuid(), false, 0, world);
			this.currentTransfer = null;
			this.activeTargetPos = null;
			return;
		}

		ItemStack inSlot = inv.getStack(slot);
		int takeCount = Math.min(expected.getCount(), inSlot.getCount());
		if (takeCount <= 0) {
			orgMgr.releaseClaim(this.currentSession, this.minion.getUuid(), false, 0, world);
			this.currentTransfer = null;
			this.activeTargetPos = null;
			return;
		}

		this.carryingStack = inSlot.split(takeCount);
		inv.markDirty();
		this.minion.equipStack(EquipmentSlot.MAINHAND, this.carryingStack.copy());
		this.minion.swingHand(net.minecraft.util.Hand.MAIN_HAND);
		world.playSound(null, srcPos, SoundEvents.BLOCK_CHEST_OPEN, SoundCategory.BLOCKS, 0.5F, 1.15F);
		world.spawnParticles(ParticleTypes.HAPPY_VILLAGER, srcPos.getX() + 0.5D, srcPos.getY() + 1.1D, srcPos.getZ() + 0.5D, 3, 0.2D, 0.15D, 0.2D, 0.01D);

		this.activeTargetPos = this.currentTransfer.destPos();
		this.returningRemainderToSource = false;
		navigateTo(this.activeTargetPos);
	}

	private void handleArriveAtDestination(ServerWorld world) {
		StorageOrganizeManager orgMgr = StorageOrganizeManager.getInstance();
		if (this.carryingStack.isEmpty()) {
			orgMgr.releaseClaim(this.currentSession, this.minion.getUuid(), false, 0, world);
			this.currentTransfer = null;
			this.activeTargetPos = null;
			return;
		}

		BlockPos destPos = this.activeTargetPos;
		int originalCount = this.carryingStack.getCount();
		boolean depositedAny = false;

		if (this.returningRemainderToSource) {
			// Put unplaceable remainder straight back into its original container
			Inventory rawSrc = MinionInventoryStorageHelper.getRawVanillaContainerInventory(world, destPos);
			if (rawSrc != null && ProtectedStorageManager.getInstance().getAccessMode(world, destPos) != ProtectedStorageManager.StorageAccessMode.LOCKED) {
				depositedAny = MinionInventoryStorageHelper.depositStackIntoInventory(this.carryingStack, rawSrc);
			}
			if (!this.carryingStack.isEmpty()) {
				this.carryingStack = safeAddToBackpackOrDrop(this.carryingStack);
			}
			world.playSound(null, destPos, SoundEvents.BLOCK_CHEST_CLOSE, SoundCategory.BLOCKS, 0.5F, 0.95F);
			orgMgr.releaseClaim(this.currentSession, this.minion.getUuid(), false, 0, world);
			this.currentTransfer = null;
			this.activeTargetPos = null;
			this.returningRemainderToSource = false;
			restoreHeldItem();
			return;
		}

		BlockEntity destBe = world.getBlockEntity(destPos);
		if (MinionInventoryStorageHelper.canStoreItemInStorage(world, destPos, destBe, this.carryingStack.getItem())) {
			Inventory destInv = MinionInventoryStorageHelper.getContainerInventory(world, destPos);
			if (destInv != null) {
				depositedAny = MinionInventoryStorageHelper.depositStackIntoInventory(this.carryingStack, destInv);
			} else if (ModStorageCompat.isModdedStorage(world, destPos, destBe)) {
				depositedAny = ModStorageCompat.depositStackIntoStorage(world, destPos, this.carryingStack);
			}
		}

		int movedCount = originalCount - this.carryingStack.getCount();
		if (depositedAny) {
			this.minion.swingHand(net.minecraft.util.Hand.MAIN_HAND);
			world.playSound(null, destPos, SoundEvents.BLOCK_CHEST_CLOSE, SoundCategory.BLOCKS, 0.55F, 1.05F);
			world.spawnParticles(ParticleTypes.ENCHANT, destPos.getX() + 0.5D, destPos.getY() + 1.1D, destPos.getZ() + 0.5D, 4, 0.2D, 0.2D, 0.2D, 0.02D);
		}

		if (this.carryingStack.isEmpty()) {
			orgMgr.releaseClaim(this.currentSession, this.minion.getUuid(), true, movedCount, world);
			this.currentTransfer = null;
			this.activeTargetPos = null;
			restoreHeldItem();
			return;
		}

		// Destination filled up mid-trip! Mark full so we don't loop on it, then re-route or return to source.
		orgMgr.markDestinationFull(this.currentSession, destPos, this.carryingStack.getItem(), world);
		boolean canFallbackToOpen = this.currentTransfer != null
			&& (this.currentTransfer.sourceWasDrain() || this.currentTransfer.sourceWasFiltered());
		if (canFallbackToOpen) {
			BlockPos fallback = orgMgr.findFallbackOpenDestination(world, this.currentSession, destPos, this.carryingStack);
			if (fallback != null && !fallback.equals(destPos)) {
				this.activeTargetPos = fallback;
				this.navTicks = 0;
				navigateTo(fallback);
				return;
			}
		}

		// Leave unplaceable remainder back in its source container
		if (this.currentTransfer != null && this.currentTransfer.sourcePos() != null) {
			this.activeTargetPos = this.currentTransfer.sourcePos();
			this.returningRemainderToSource = true;
			this.navTicks = 0;
			navigateTo(this.activeTargetPos);
			return;
		}

		safeAddToBackpackOrDrop(this.carryingStack);
		this.carryingStack = ItemStack.EMPTY;
		orgMgr.releaseClaim(this.currentSession, this.minion.getUuid(), movedCount > 0, movedCount, world);
		this.currentTransfer = null;
		this.activeTargetPos = null;
		restoreHeldItem();
	}

	@Override
	public void stop() {
		this.minion.getNavigation().stop();
		this.minion.setActivelyOrganizing(false);
		if (this.minion.getWorld() instanceof ServerWorld serverWorld) {
			if (!this.carryingStack.isEmpty()) {
				// Preempted mid-trip (e.g., build/mine started): return to unlocked source first, else nearby open chest, backpack, or world drop
				ItemStack rem = this.carryingStack.copy();
				if (this.currentTransfer != null && this.currentTransfer.sourcePos() != null) {
					BlockPos srcPos = this.currentTransfer.sourcePos();
					Inventory rawSrc = MinionInventoryStorageHelper.getRawVanillaContainerInventory(serverWorld, srcPos);
					if (rawSrc != null && ProtectedStorageManager.getInstance().getAccessMode(serverWorld, srcPos) != ProtectedStorageManager.StorageAccessMode.LOCKED) {
						MinionInventoryStorageHelper.depositStackIntoInventory(rem, rawSrc);
					}
				}
				if (!rem.isEmpty()) {
					rem = MinionInventoryStorageHelper.depositStackIntoNearbyContainer(
						rem,
						serverWorld,
						this.minion.getBlockPos(),
						null,
						this.minion.getOwnerUuid()
					);
				}
				if (!rem.isEmpty()) {
					safeAddToBackpackOrDrop(rem);
				}
				this.carryingStack = ItemStack.EMPTY;
			}
			if (this.currentSession != null) {
				StorageOrganizeManager.getInstance().releaseClaim(
					this.currentSession,
					this.minion.getUuid(),
					false,
					0,
					serverWorld
				);
			}
		}
		restoreHeldItem();
		this.savedHeldWeapon = ItemStack.EMPTY;
		this.currentSession = null;
		this.currentTransfer = null;
		this.activeTargetPos = null;
		this.returningRemainderToSource = false;
		this.navTicks = 0;
	}

	private boolean isEligibleRoleForOrganize() {
		MinionRole role = this.minion.getRole();
		if (role == MinionRole.BUILDER) {
			return true;
		}
		if (role == MinionRole.AUTO) {
			return this.minion.getTarget() == null
				&& this.minion.getPatrolRouteId() < 0
				&& !this.minion.isReadyOrChannelingMedicHeal();
		}
		return false;
	}

	private void navigateTo(BlockPos pos) {
		if (pos == null) return;
		this.minion.getNavigation().startMovingTo(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D, MOVE_SPEED);
	}

	private void restoreHeldItem() {
		if (this.savedHeldWeapon != null) {
			this.minion.equipStack(EquipmentSlot.MAINHAND, this.savedHeldWeapon.copy());
		}
	}

	private ItemStack safeAddToBackpackOrDrop(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return ItemStack.EMPTY;
		}
		ItemStack remainder = this.minion.getInventory().addStack(stack.copy());
		if (!remainder.isEmpty()) {
			this.minion.dropStack(remainder);
		}
		return ItemStack.EMPTY;
	}

	private static int findMatchingSlot(Inventory inv, ItemStack expected) {
		if (inv == null || expected == null || expected.isEmpty()) return -1;
		for (int i = 0; i < inv.size(); i++) {
			ItemStack s = inv.getStack(i);
			if (!s.isEmpty() && ItemStack.areItemsAndComponentsEqual(s, expected)) {
				return i;
			}
		}
		return -1;
	}
}
