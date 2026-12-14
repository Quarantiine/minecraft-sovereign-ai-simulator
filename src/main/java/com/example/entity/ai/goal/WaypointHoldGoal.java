package com.example.entity.ai.goal;

import com.example.construction.ConstructionManager;
import com.example.entity.custom.MinionEntity;
import com.example.entity.custom.MinionRole;
import java.util.EnumSet;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * AI goal allowing any minion thrall (regardless of archetype role) to march to
 * and maintain position at a designated tactical ground waypoint ping.
 * <p>
 * If the minion is assigned a {@link MinionEntity#getGuardAnchorPos()}, this goal moves the
 * thrall towards the waypoint station and holds position within a 2-block arrival tolerance.
 * During combat, hostiles within 12 blocks may be engaged, but if lured beyond 12 blocks
 * from the waypoint anchor, aggro is broken and the minion returns to its post at 1.35D sprint speed.
 */
public class WaypointHoldGoal extends Goal {

	private final MinionEntity minion;
	private int stuckTicks = 0;
	private static final double ARRIVAL_TOLERANCE_SQ = 4.0D; // 2.0 blocks
	private static final double LEASH_DISTANCE = 128.0D;
	private static final double LEASH_DISTANCE_SQ = LEASH_DISTANCE * LEASH_DISTANCE;
	private static final double SPRINT_SPEED = 1.35D;
	private static final int STUCK_TELEPORT_TICKS = 80;

	public WaypointHoldGoal(MinionEntity minion) {
		this.minion = minion;
		this.setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
	}

	private boolean shouldYieldForRole() {
		if (this.minion.matchesRole(MinionRole.SENTINEL) || this.minion.matchesRole(MinionRole.BUILDER)) {
			if (this.minion.matchesRole(MinionRole.SENTINEL)) {
				return true;
			}
			// Idle Builders (with no active construction/mining work) march to and hold waypoints via WaypointHoldGoal.
			return this.minion.isActivelyBuilding()
				|| this.minion.isActivelyOrganizing()
				|| this.minion.isPhasingBlocks()
				|| ConstructionManager.getInstance().isMinionEngagedInConstruction(this.minion);
		}
		return false;
	}

	@Override
	public boolean canStart() {
		if (!this.minion.isAlive() || !this.minion.isTamed() || this.minion.isSitting() || this.minion.hasLeader()) {
			return false;
		}
		if (shouldYieldForRole()) {
			return false;
		}

		BlockPos anchor = this.minion.getGuardAnchorPos();
		if (anchor == null) {
			return false;
		}

		double anchorCenterX = anchor.getX() + 0.5D;
		double anchorCenterY = anchor.getY();
		double anchorCenterZ = anchor.getZ() + 0.5D;

		LivingEntity target = this.minion.getTarget();
		if (target != null && target.isAlive()) {
			double targetDistSq = target.squaredDistanceTo(anchorCenterX, anchorCenterY, anchorCenterZ);
			double minionDistSq = this.minion.squaredDistanceTo(anchorCenterX, anchorCenterY, anchorCenterZ);
			return targetDistSq > LEASH_DISTANCE_SQ || minionDistSq > LEASH_DISTANCE_SQ;
		}

		double distSq = this.minion.squaredDistanceTo(anchorCenterX, anchorCenterY, anchorCenterZ);
		return distSq > ARRIVAL_TOLERANCE_SQ;
	}

	@Override
	public boolean shouldContinue() {
		if (!this.minion.isAlive() || !this.minion.isTamed() || this.minion.isSitting() || this.minion.hasLeader()) {
			return false;
		}
		if (shouldYieldForRole()) {
			return false;
		}

		BlockPos anchor = this.minion.getGuardAnchorPos();
		if (anchor == null) {
			return false;
		}

		double anchorCenterX = anchor.getX() + 0.5D;
		double anchorCenterY = anchor.getY();
		double anchorCenterZ = anchor.getZ() + 0.5D;

		LivingEntity target = this.minion.getTarget();
		if (target != null && target.isAlive()) {
			double targetDistSq = target.squaredDistanceTo(anchorCenterX, anchorCenterY, anchorCenterZ);
			double minionDistSq = this.minion.squaredDistanceTo(anchorCenterX, anchorCenterY, anchorCenterZ);
			if (targetDistSq > LEASH_DISTANCE_SQ || minionDistSq > LEASH_DISTANCE_SQ) {
				this.minion.setTarget(null);
				return true;
			}
			return false;
		}

		double distSq = this.minion.squaredDistanceTo(anchorCenterX, anchorCenterY, anchorCenterZ);
		return distSq > ARRIVAL_TOLERANCE_SQ;
	}

	@Override
	public void start() {
		this.stuckTicks = 0;
		BlockPos anchor = this.minion.getGuardAnchorPos();
		if (anchor != null) {
			if (this.minion.getTarget() != null) {
				this.minion.setTarget(null);
			}
			Vec3d anchorVec = new Vec3d(anchor.getX() + 0.5D, anchor.getY(), anchor.getZ() + 0.5D);
			this.minion.setActiveTraversalDestination(anchorVec);
			this.minion.getNavigation().startMovingTo(
				anchorVec.x,
				anchorVec.y,
				anchorVec.z,
				SPRINT_SPEED
			);
		}
	}

	@Override
	public void tick() {
		BlockPos anchor = this.minion.getGuardAnchorPos();
		if (anchor == null) {
			return;
		}
		Vec3d anchorVec = new Vec3d(anchor.getX() + 0.5D, anchor.getY(), anchor.getZ() + 0.5D);
		this.minion.setActiveTraversalDestination(anchorVec);
		this.stuckTicks = tickMoveToAnchor(this.minion, anchor, this.stuckTicks);
	}

	/**
	 * Shared waypoint/guard anchor navigation step used by both {@link WaypointHoldGoal} and
	 * {@link SentinelGuardGoal}. Handles intermediate stepping past the 64m vanilla follow range,
	 * obstacle jump nudges, and safe teleport catch-up when terrain blocks pathfinding completely.
	 */
	public static int tickMoveToAnchor(MinionEntity minion, BlockPos anchor, int currentStuckTicks) {
		double anchorCenterX = anchor.getX() + 0.5D;
		double anchorCenterY = anchor.getY();
		double anchorCenterZ = anchor.getZ() + 0.5D;

		LivingEntity target = minion.getTarget();
		if (target != null) {
			double targetDistSq = target.squaredDistanceTo(anchorCenterX, anchorCenterY, anchorCenterZ);
			double minionDistSq = minion.squaredDistanceTo(anchorCenterX, anchorCenterY, anchorCenterZ);
			if (targetDistSq > LEASH_DISTANCE_SQ || minionDistSq > LEASH_DISTANCE_SQ) {
				minion.setTarget(null);
			}
		}

		double distSq = minion.squaredDistanceTo(anchorCenterX, anchorCenterY, anchorCenterZ);
		if (distSq <= ARRIVAL_TOLERANCE_SQ) {
			minion.getNavigation().stop();
			minion.getLookControl().lookAt(anchorCenterX, anchorCenterY + 1.0D, anchorCenterZ);
			return 0;
		}

		boolean navIdle = minion.getNavigation().isIdle();
		if (navIdle || (distSq > 1024.0D && minion.age % 20 == 0)) {
			boolean started = false;
			if (distSq <= 2304.0D) {
				started = minion.getNavigation().startMovingTo(anchorCenterX, anchorCenterY, anchorCenterZ, SPRINT_SPEED);
			}
			if (!started) {
				double dist = Math.sqrt(distSq);
				double stepDist = Math.min(28.0D, dist);
				double dx = (anchorCenterX - minion.getX()) / dist;
				double dz = (anchorCenterZ - minion.getZ()) / dist;
				double stepX = minion.getX() + dx * stepDist;
				double stepZ = minion.getZ() + dz * stepDist;
				double stepY = MinionFormationFollowGoal.resolveWalkableY(minion.getWorld(), stepX, anchorCenterY, stepZ);
				started = minion.getNavigation().startMovingTo(stepX, stepY, stepZ, SPRINT_SPEED);
				if (!started && minion.isOnGround() && minion.horizontalCollision) {
					minion.getJumpControl().setActive();
				}
			}
		}
		minion.getLookControl().lookAt(anchorCenterX, anchorCenterY + 1.0D, anchorCenterZ);

		boolean blocked = minion.getNavigation().isIdle() || minion.horizontalCollision;
		int nextStuck = blocked ? (currentStuckTicks + 1) : Math.max(0, currentStuckTicks - 1);
		if (nextStuck >= STUCK_TELEPORT_TICKS && minion.getWorld() instanceof ServerWorld serverWorld
				&& serverWorld.isChunkLoaded(anchor.getX() >> 4, anchor.getZ() >> 4)) {
			BlockPos safePos = MinionEntity.findNearestSafeStandingPosition(serverWorld, anchor, 4);
			if (safePos == null) {
				safePos = anchor;
			}
			double destX = safePos.getX() + 0.5D;
			double destY = safePos.getY();
			double destZ = safePos.getZ() + 0.5D;
			serverWorld.spawnParticles(ParticleTypes.PORTAL, minion.getX(), minion.getY() + 0.5D, minion.getZ(), 8, 0.2D, 0.3D, 0.2D, 0.05D);
			minion.requestTeleport(destX, destY, destZ);
			minion.setVelocity(0.0D, 0.0D, 0.0D);
			minion.velocityModified = true;
			minion.fallDistance = 0.0F;
			minion.getNavigation().stop();
			serverWorld.spawnParticles(ParticleTypes.PORTAL, destX, destY + 0.5D, destZ, 12, 0.2D, 0.3D, 0.2D, 0.05D);
			serverWorld.playSound(null, destX, destY, destZ, SoundEvents.ENTITY_ENDERMAN_TELEPORT, SoundCategory.NEUTRAL, 0.4F, 1.2F);
			return 0;
		}
		return nextStuck;
	}

	@Override
	public void stop() {
		this.stuckTicks = 0;
		this.minion.clearActiveTraversalDestination();
		this.minion.getNavigation().stop();
	}
}
