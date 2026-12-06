package com.example.client.renderer;

import com.example.barrier.BarrierZone;
import com.example.network.ModifyBarrierZonePayload;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.util.math.BlockPos;

/**
 * Client-side singleton tracker for dynamic spatial barrier zones (Sovereign Wards).
 * Stores pending multi-node boundary points (Pos 1, 2, 3.. N), manages vertical height adjustments,
 * maintains confirmed zones synced from server, and dispatches mutation packets.
 */
public class ClientBarrierTracker {

	private static final List<BlockPos> pendingNodes = Collections.synchronizedList(new ArrayList<>());
	private static final List<BarrierZone> confirmedZones = Collections.synchronizedList(new ArrayList<>());
	private static int heightAdjustment = 0;
	private static int cachedMinY = -64;
	private static int cachedMaxY = 320;

	// Live waypoint-move state (when relocating an existing sealed waypoint)
	private static volatile int movingZoneId = 0;
	private static volatile int movingNodeIndex = -1;
	private static volatile BlockPos movingOriginalPos = null;

	public enum MoveCommitResult {
		NOT_MOVING,
		SAME_POS,
		DUPLICATE_IN_ZONE,
		ZONE_MISSING,
		MOVED
	}

	public enum SpliceStatus {
		NO_MATCH,
		FIRST_ANCHOR_ATTACHED,
		SAME_ANCHOR,
		MERGED
	}

	public record SpliceResult(SpliceStatus status, BarrierZone zone, BlockPos anchorPos) {
		public static SpliceResult noMatch() {
			return new SpliceResult(SpliceStatus.NO_MATCH, null, null);
		}
	}

	public static synchronized List<BlockPos> getPendingNodes() {
		return new ArrayList<>(pendingNodes);
	}

	public static synchronized int getPendingNodeCount() {
		return pendingNodes.size();
	}

	public static synchronized boolean hasPendingNodes() {
		return !pendingNodes.isEmpty();
	}

	public static synchronized int addNode(BlockPos pos) {
		if (pos == null) return pendingNodes.size();
		BlockPos imm = pos.toImmutable();

		// Prevent consecutive duplicate clicks on the exact same block
		if (!pendingNodes.isEmpty() && pendingNodes.get(pendingNodes.size() - 1).equals(imm)) {
			return pendingNodes.size();
		}

		pendingNodes.add(imm);
		recalculateBounds();

		try {
			if (ClientPlayNetworking.canSend(ModifyBarrierZonePayload.ID)) {
				ClientPlayNetworking.send(new ModifyBarrierZonePayload(
					ModifyBarrierZonePayload.Action.ADD_NODE,
					0,
					imm,
					cachedMinY,
					cachedMaxY,
					""
				));
			}
		} catch (Throwable ignored) {
			// Unit test / mock safety
		}

		return pendingNodes.size();
	}

	public static synchronized BlockPos removeLastNode() {
		if (pendingNodes.isEmpty()) return null;
		BlockPos removed = pendingNodes.remove(pendingNodes.size() - 1);
		recalculateBounds();

		try {
			if (ClientPlayNetworking.canSend(ModifyBarrierZonePayload.ID)) {
				ClientPlayNetworking.send(new ModifyBarrierZonePayload(
					ModifyBarrierZonePayload.Action.REMOVE_LAST_NODE,
					0,
					removed != null ? removed : BlockPos.ORIGIN,
					cachedMinY,
					cachedMaxY,
					""
				));
			}
		} catch (Throwable ignored) {}

		return removed;
	}

	public static synchronized void clear() {
		pendingNodes.clear();
		heightAdjustment = 0;
		cachedMinY = -64;
		cachedMaxY = 320;
		cancelMovingNode();

		try {
			if (ClientPlayNetworking.canSend(ModifyBarrierZonePayload.ID)) {
				ClientPlayNetworking.send(new ModifyBarrierZonePayload(
					ModifyBarrierZonePayload.Action.CLEAR_ACTIVE,
					0,
					BlockPos.ORIGIN,
					cachedMinY,
					cachedMaxY,
					""
				));
			}
		} catch (Throwable ignored) {}
	}

	public static synchronized boolean seal(String customName) {
		if (pendingNodes.size() < 2) return false;
		recalculateBounds();

		String finalName = (customName != null && !customName.isBlank()) ? customName.trim() : "";

		try {
			if (ClientPlayNetworking.canSend(ModifyBarrierZonePayload.ID)) {
				ClientPlayNetworking.send(new ModifyBarrierZonePayload(
					ModifyBarrierZonePayload.Action.SEAL_ZONE,
					0,
					BlockPos.ORIGIN,
					cachedMinY,
					cachedMaxY,
					finalName
				));
			}
		} catch (Throwable ignored) {}

		pendingNodes.clear();
		heightAdjustment = 0;
		return true;
	}

	public static synchronized boolean seal() {
		return seal("");
	}

	public static synchronized boolean renameZone(int zoneId, String newName) {
		if (newName == null || newName.isBlank()) return false;
		String trimmed = newName.trim();
		for (BarrierZone z : confirmedZones) {
			if (z.getId() == zoneId) {
				z.setName(trimmed);
				try {
					if (ClientPlayNetworking.canSend(ModifyBarrierZonePayload.ID)) {
						ClientPlayNetworking.send(new ModifyBarrierZonePayload(
							ModifyBarrierZonePayload.Action.RENAME_ZONE,
							zoneId,
							BlockPos.ORIGIN,
							z.getMinY(),
							z.getMaxY(),
							trimmed
						));
					}
				} catch (Throwable ignored) {}
				return true;
			}
		}
		return false;
	}

	public static synchronized boolean resumeZone(int zoneId) {
		return resumeZoneAt(zoneId, null, null);
	}

	public static synchronized boolean resumeZoneAt(int zoneId, BlockPos targetPos, BlockPos clickedPos) {
		BarrierZone target = null;
		for (BarrierZone z : confirmedZones) {
			if (z.getId() == zoneId) {
				target = z;
				break;
			}
		}
		if (target == null) return false;

		List<BlockPos> orig = target.getNodes();
		if (orig.isEmpty()) return false;

		// Identify which waypoint within the zone was targeted/clicked
		int clickedIdx = -1;
		if (targetPos != null || clickedPos != null) {
			for (int i = 0; i < orig.size(); i++) {
				if (isNodeMatch(orig.get(i), targetPos, clickedPos)) {
					clickedIdx = i;
					break;
				}
			}
		}

		pendingNodes.clear();
		int n = orig.size();
		if (clickedIdx >= 0) {
			// Rotate loop cycle so the clicked waypoint is the LAST node (active extension head/tail)
			// The next node in the cycle (clickedIdx + 1) becomes Point #1 to snap back to when closing & sealing
			for (int i = 0; i < n; i++) {
				int idx = (clickedIdx + 1 + i) % n;
				pendingNodes.add(orig.get(idx));
			}
		} else {
			for (BlockPos p : orig) {
				pendingNodes.add(p);
			}
		}

		cachedMinY = target.getMinY();
		cachedMaxY = target.getMaxY();
		heightAdjustment = 0;

		try {
			if (ClientPlayNetworking.canSend(ModifyBarrierZonePayload.ID)) {
				ClientPlayNetworking.send(new ModifyBarrierZonePayload(
					ModifyBarrierZonePayload.Action.RESUME_ZONE,
					target.getId(),
					BlockPos.ORIGIN,
					cachedMinY,
					cachedMaxY,
					target.getName()
				));
			}
		} catch (Throwable ignored) {}

		return true;
	}

	public static synchronized int findPendingNodeIndex(BlockPos targetPos, BlockPos clickedPos) {
		for (int i = 0; i < pendingNodes.size(); i++) {
			if (isNodeMatch(pendingNodes.get(i), targetPos, clickedPos)) {
				return i;
			}
		}
		return -1;
	}

	public static synchronized boolean truncatePendingTo(int index) {
		if (index >= 0 && index < pendingNodes.size()) {
			while (pendingNodes.size() > index + 1) {
				pendingNodes.remove(pendingNodes.size() - 1);
			}
			recalculateBounds();
			return true;
		}
		return false;
	}

	public static synchronized BarrierZone findConfirmedZoneAt(BlockPos targetPos, BlockPos clickedPos) {
		for (BarrierZone z : confirmedZones) {
			for (BlockPos p : z.getNodes()) {
				if (isNodeMatch(p, targetPos, clickedPos)) {
					return z;
				}
			}
		}
		return null;
	}

	private static net.minecraft.util.math.Vec3d[] resolveClientRay() {
		try {
			net.minecraft.client.MinecraftClient mc = net.minecraft.client.MinecraftClient.getInstance();
			if (mc == null || mc.player == null) {
				return null;
			}
			if (com.example.client.camera.TacticalBuildCameraController.isEnabled()
					&& mc.gameRenderer != null && mc.gameRenderer.getCamera() != null && mc.gameRenderer.getCamera().isReady()) {
				net.minecraft.client.render.Camera cam = mc.gameRenderer.getCamera();
				float pitch = cam.getPitch();
				float yaw = cam.getYaw();
				net.minecraft.util.math.Vec3d dir = net.minecraft.util.math.Vec3d.fromPolar(pitch, yaw);
				return new net.minecraft.util.math.Vec3d[] { cam.getPos(), dir };
			}
			return new net.minecraft.util.math.Vec3d[] { mc.player.getEyePos(), mc.player.getRotationVec(1.0F) };
		} catch (Throwable ignored) {
			return null;
		}
	}

	private static double resolveClientRayReach() {
		try {
			return com.example.client.camera.TacticalBuildCameraController.isEnabled() ? 96.0D : 16.0D;
		} catch (Throwable ignored) {
			return 16.0D;
		}
	}

	public static BlockPos raycastBestNode(
		List<BlockPos> candidates,
		BlockPos clickedBlockPos,
		net.minecraft.util.math.Vec3d rayOrigin,
		net.minecraft.util.math.Vec3d rayDir,
		double maxReach
	) {
		if (candidates == null || candidates.isEmpty() || rayOrigin == null || rayDir == null || maxReach <= 0.0D) {
			return null;
		}
		net.minecraft.util.math.Vec3d rayEnd = rayOrigin.add(rayDir.multiply(maxReach));
		double maxAllowedDistSq = Double.MAX_VALUE;
		if (clickedBlockPos != null) {
			java.util.Optional<net.minecraft.util.math.Vec3d> bgHit = new net.minecraft.util.math.Box(clickedBlockPos).raycast(rayOrigin, rayEnd);
			if (bgHit.isPresent()) {
				maxAllowedDistSq = bgHit.get().squaredDistanceTo(rayOrigin) + 0.25D;
			}
		}
		BlockPos closest = null;
		double closestDistSq = Double.MAX_VALUE;
		for (BlockPos p : candidates) {
			if (p == null) continue;
			java.util.Optional<net.minecraft.util.math.Vec3d> hit = new net.minecraft.util.math.Box(p).raycast(rayOrigin, rayEnd);
			if (hit.isPresent()) {
				double distSq = hit.get().squaredDistanceTo(rayOrigin);
				if (distSq <= maxAllowedDistSq && distSq < closestDistSq) {
					closestDistSq = distSq;
					closest = p;
				}
			}
		}
		return closest;
	}

	public static synchronized BlockPos findConfirmedNodeAt(BlockPos targetPos, BlockPos clickedPos) {
		net.minecraft.util.math.Vec3d[] ray = resolveClientRay();
		return findConfirmedNodeAt(targetPos, clickedPos, ray != null ? ray[0] : null, ray != null ? ray[1] : null, ray != null ? resolveClientRayReach() : 0.0D);
	}

	public static synchronized BlockPos findConfirmedNodeAt(
		BlockPos targetPos,
		BlockPos clickedPos,
		net.minecraft.util.math.Vec3d rayOrigin,
		net.minecraft.util.math.Vec3d rayDir,
		double maxReach
	) {
		if (rayOrigin != null && rayDir != null && maxReach > 0.0D && !confirmedZones.isEmpty()) {
			List<BlockPos> allNodes = new ArrayList<>();
			for (BarrierZone z : confirmedZones) {
				allNodes.addAll(z.getNodes());
			}
			BlockPos rayHit = raycastBestNode(allNodes, clickedPos, rayOrigin, rayDir, maxReach);
			if (rayHit != null) {
				return rayHit;
			}
		}
		for (BarrierZone z : confirmedZones) {
			for (BlockPos p : z.getNodes()) {
				if (isNodeMatch(p, targetPos, clickedPos)) {
					return p;
				}
			}
		}
		return null;
	}

	public static synchronized boolean containsPendingNode(BlockPos pos) {
		if (pos == null) return false;
		for (BlockPos p : pendingNodes) {
			if (p.equals(pos)) {
				return true;
			}
		}
		return false;
	}

	public static synchronized boolean startExtensionFrom(BlockPos node) {
		if (node == null) return false;
		clear();
		addNode(node);
		return true;
	}

	public static synchronized BlockPos findCloseTarget(BlockPos targetPos, BlockPos clickedPos) {
		net.minecraft.util.math.Vec3d[] ray = resolveClientRay();
		return findCloseTarget(targetPos, clickedPos, ray != null ? ray[0] : null, ray != null ? ray[1] : null, ray != null ? resolveClientRayReach() : 0.0D);
	}

	public static synchronized BlockPos findCloseTarget(
		BlockPos targetPos,
		BlockPos clickedPos,
		net.minecraft.util.math.Vec3d rayOrigin,
		net.minecraft.util.math.Vec3d rayDir,
		double maxReach
	) {
		if (pendingNodes.isEmpty()) return null;

		BlockPos lastNode = pendingNodes.get(pendingNodes.size() - 1);
		List<BlockPos> closeCandidates = new ArrayList<>();
		if (pendingNodes.size() >= 2) {
			closeCandidates.add(pendingNodes.get(0));
		}
		if (pendingNodes.size() >= 3) {
			for (int i = 1; i < pendingNodes.size() - 1; i++) {
				closeCandidates.add(pendingNodes.get(i));
			}
		}
		for (BarrierZone zone : confirmedZones) {
			for (BlockPos p : zone.getNodes()) {
				if (!p.equals(lastNode)) {
					closeCandidates.add(p);
				}
			}
		}

		if (rayOrigin != null && rayDir != null && maxReach > 0.0D) {
			BlockPos rayHit = raycastBestNode(closeCandidates, clickedPos, rayOrigin, rayDir, maxReach);
			if (rayHit != null) {
				return rayHit;
			}
		}

		for (BlockPos candidate : closeCandidates) {
			if (isNodeMatch(candidate, targetPos, clickedPos)) {
				return candidate;
			}
		}

		return null;
	}

	public static synchronized boolean isFirstNode(BlockPos targetPos, BlockPos clickedPos) {
		if (pendingNodes.isEmpty()) return false;
		BlockPos first = pendingNodes.get(0);
		return isNodeMatch(first, targetPos, clickedPos);
	}

	/**
	 * Loads the most recent (or nearest) sealed barrier zone's nodes into pending editing mode
	 * and dispatches a RESUME_ZONE packet to the server so players can seamlessly expand their base without starting over.
	 *
	 * @return True if a sealed zone was resumed, false if no zones exist.
	 */
	public static synchronized boolean resumeLatestZone() {
		return resumeNearestOrLatestZone(null);
	}

	public static synchronized boolean resumeNearestOrLatestZone(BlockPos playerPos) {
		if (confirmedZones.isEmpty()) return false;
		BarrierZone target = null;
		BlockPos closestNode = null;
		if (playerPos != null) {
			for (BarrierZone z : confirmedZones) {
				if (z.contains(playerPos)) {
					target = z;
					break;
				}
			}
			double closestDistSq = Double.MAX_VALUE;
			for (BarrierZone z : (target != null ? List.of(target) : confirmedZones)) {
				for (BlockPos p : z.getNodes()) {
					double d = p.getSquaredDistance(playerPos);
					if (d < closestDistSq) {
						closestDistSq = d;
						target = z;
						closestNode = p;
					}
				}
			}
		}
		if (target == null) {
			target = confirmedZones.get(confirmedZones.size() - 1);
		}

		return resumeZoneAt(target.getId(), closestNode, closestNode);
	}

	public static synchronized int adjustHeight(int step) {
		heightAdjustment += step;
		recalculateBounds();
		return cachedMaxY - cachedMinY + 1;
	}

	public static synchronized int getMinY() {
		return cachedMinY;
	}

	public static synchronized int getMaxY() {
		return cachedMaxY;
	}

	public static synchronized void recalculateBounds() {
		if (pendingNodes.isEmpty()) {
			cachedMinY = -64;
			cachedMaxY = 320;
			return;
		}
		int min = Integer.MAX_VALUE;
		int max = Integer.MIN_VALUE;
		for (BlockPos p : pendingNodes) {
			if (p.getY() < min) min = p.getY();
			if (p.getY() > max) max = p.getY();
		}
		cachedMinY = Math.max(-64, min - BarrierZone.DEFAULT_VERTICAL_EXPANSION_DOWN);
		cachedMaxY = Math.min(320, max + BarrierZone.DEFAULT_VERTICAL_EXPANSION_UP + heightAdjustment);
		if (cachedMaxY <= cachedMinY) {
			cachedMaxY = cachedMinY + 1;
		}
	}

	public static synchronized String getDimensionString() {
		int count = pendingNodes.size();
		int height = cachedMaxY - cachedMinY + 1;
		return count + " Points | Height: " + height + " blocks (Y: " + cachedMinY + " → " + cachedMaxY + ")";
	}

	public static synchronized List<BarrierZone> getConfirmedZones() {
		confirmedZones.removeIf(z -> z == null || z.getNodeCount() < 2);
		return new ArrayList<>(confirmedZones);
	}

	public static synchronized void setConfirmedZones(List<BarrierZone> zones) {
		confirmedZones.clear();
		if (zones != null) {
			for (BarrierZone z : zones) {
				if (z != null && z.getNodeCount() >= 2) {
					confirmedZones.add(z);
				}
			}
		}
		if (isMovingNode()) {
			boolean stillValid = false;
			for (BarrierZone z : confirmedZones) {
				if (z.getId() == movingZoneId && movingNodeIndex >= 0 && movingNodeIndex < z.getNodeCount()) {
					stillValid = true;
					break;
				}
			}
			if (!stillValid) {
				cancelMovingNode();
			}
		}
	}

	public static synchronized BlockPos findMatchingPendingNode(BlockPos targetPos, BlockPos clickedPos) {
		net.minecraft.util.math.Vec3d[] ray = resolveClientRay();
		return findMatchingPendingNode(targetPos, clickedPos, ray != null ? ray[0] : null, ray != null ? ray[1] : null, ray != null ? resolveClientRayReach() : 0.0D);
	}

	public static synchronized BlockPos findMatchingPendingNode(BlockPos targetPos, BlockPos clickedPos, net.minecraft.util.math.Vec3d rayOrigin, net.minecraft.util.math.Vec3d rayDir, double maxReach) {
		if (pendingNodes.isEmpty()) return null;

		// 1. Direct 3D box raycast first (handles floating waypoints even when background blocks exist behind them)
		if (rayOrigin != null && rayDir != null && maxReach > 0.0D) {
			BlockPos rayHit = raycastBestNode(pendingNodes, clickedPos, rayOrigin, rayDir, maxReach);
			if (rayHit != null) {
				return rayHit;
			}
		}

		// 2. Fallback: exact coordinate match when a block is clicked or targeted
		for (BlockPos p : pendingNodes) {
			if (isNodeMatch(p, targetPos, clickedPos)) {
				return p;
			}
		}

		return null;
	}

	public static synchronized BarrierZone findMatchingConfirmedZone(BlockPos targetPos, BlockPos clickedPos) {
		net.minecraft.util.math.Vec3d[] ray = resolveClientRay();
		return findMatchingConfirmedZone(targetPos, clickedPos, ray != null ? ray[0] : null, ray != null ? ray[1] : null, ray != null ? resolveClientRayReach() : 0.0D);
	}

	public static synchronized BarrierZone findMatchingConfirmedZone(BlockPos targetPos, BlockPos clickedPos, net.minecraft.util.math.Vec3d rayOrigin, net.minecraft.util.math.Vec3d rayDir, double maxReach) {
		if (confirmedZones.isEmpty()) return null;

		// 1. Direct 3D box raycast first
		if (rayOrigin != null && rayDir != null && maxReach > 0.0D) {
			List<BlockPos> allNodes = new ArrayList<>();
			for (BarrierZone z : confirmedZones) {
				allNodes.addAll(z.getNodes());
			}
			BlockPos rayHit = raycastBestNode(allNodes, clickedPos, rayOrigin, rayDir, maxReach);
			if (rayHit != null) {
				for (BarrierZone zone : confirmedZones) {
					if (zone.getNodes().contains(rayHit)) {
						return zone;
					}
				}
			}
		}

		// 2. Direct block hit check
		for (BarrierZone zone : confirmedZones) {
			for (BlockPos p : zone.getNodes()) {
				if (isNodeMatch(p, targetPos, clickedPos)) {
					return zone;
				}
			}
		}

		return null;
	}

	/**
	 * Removes ONLY the single targeted barrier node/waypoint, keeping all other connected nodes intact.
	 *
	 * @param targetPos Target block position offset on solid ground.
	 * @param clickedPos Directly clicked block coordinate.
	 * @param rayOrigin Eye origin if raycasting floating marker.
	 * @param rayDir Eye look vector if raycasting floating marker.
	 * @param maxReach Reach distance.
	 * @return The specific BlockPos node removed, or null if no node was hit.
	 */
	public static synchronized BlockPos removeNodeFromAnyBarrier(BlockPos targetPos, BlockPos clickedPos, net.minecraft.util.math.Vec3d rayOrigin, net.minecraft.util.math.Vec3d rayDir, double maxReach) {
		// 1. Check pending nodes first
		BlockPos pending = findMatchingPendingNode(targetPos, clickedPos, rayOrigin, rayDir, maxReach);
		if (pending != null) {
			removePendingNode(pending);
			return pending;
		}

		// 2. Direct 3D box raycast against confirmed zones first (even when background blocks exist behind floating marker)
		if (rayOrigin != null && rayDir != null && maxReach > 0.0D && !confirmedZones.isEmpty()) {
			List<BlockPos> allNodes = new ArrayList<>();
			for (BarrierZone zone : confirmedZones) {
				allNodes.addAll(zone.getNodes());
			}
			BlockPos rayHit = raycastBestNode(allNodes, clickedPos, rayOrigin, rayDir, maxReach);
			if (rayHit != null) {
				for (BarrierZone zone : new ArrayList<>(confirmedZones)) {
					if (zone.getNodes().contains(rayHit)) {
						removeNodeFromConfirmedZone(zone, rayHit);
						return rayHit;
					}
				}
			}
		}

		// 3. Fallback: Check confirmed zones for matching individual node (exact coordinate match)
		for (BarrierZone zone : new ArrayList<>(confirmedZones)) {
			for (BlockPos p : new ArrayList<>(zone.getNodes())) {
				if (isNodeMatch(p, targetPos, clickedPos)) {
					removeNodeFromConfirmedZone(zone, p);
					return p;
				}
			}
		}

		return null;
	}

	public static synchronized boolean removeNodeFromConfirmedZone(BarrierZone zone, BlockPos node) {
		if (zone == null || node == null) return false;
		boolean removed = zone.removeNode(node);
		if (removed) {
			if (zone.getNodeCount() < 2) {
				confirmedZones.remove(zone);
			}
			try {
				if (ClientPlayNetworking.canSend(ModifyBarrierZonePayload.ID)) {
					ClientPlayNetworking.send(new ModifyBarrierZonePayload(
						ModifyBarrierZonePayload.Action.REMOVE_NODE,
						zone.getId(),
						node,
						zone.getMinY(),
						zone.getMaxY(),
						zone.getName()
					));
				}
			} catch (Throwable ignored) {}
		}
		return removed;
	}

	public static boolean isNodeMatch(BlockPos node, BlockPos targetPos, BlockPos clickedPos) {
		if (node == null) return false;
		if (targetPos != null && node.equals(targetPos)) {
			return true;
		}
		if (clickedPos != null && (node.equals(clickedPos) || node.equals(clickedPos.up()))) {
			return true;
		}
		return false;
	}

	public static synchronized boolean removePendingNode(BlockPos node) {
		if (node == null || pendingNodes.isEmpty()) return false;
		boolean removed = pendingNodes.removeIf(p -> p.equals(node));
		if (removed) {
			recalculateBounds();
			try {
				if (ClientPlayNetworking.canSend(ModifyBarrierZonePayload.ID)) {
					ClientPlayNetworking.send(new ModifyBarrierZonePayload(
						ModifyBarrierZonePayload.Action.REMOVE_NODE,
						0,
						node,
						cachedMinY,
						cachedMaxY,
						""
					));
				}
			} catch (Throwable ignored) {}
		}
		return removed;
	}

	public static boolean isMovingNode() {
		return movingZoneId > 0 && movingNodeIndex >= 0 && movingOriginalPos != null;
	}

	public static int getMovingZoneId() {
		return movingZoneId;
	}

	public static int getMovingNodeIndex() {
		return movingNodeIndex;
	}

	public static BlockPos getMovingOriginalPos() {
		return movingOriginalPos;
	}

	public static synchronized void cancelMovingNode() {
		movingZoneId = 0;
		movingNodeIndex = -1;
		movingOriginalPos = null;
	}

	/**
	 * When idle (no pending draft), picks up a matching confirmed barrier waypoint to relocate it.
	 */
	public static synchronized boolean tryStartMoveConfirmedNode(BlockPos targetPos, BlockPos clickedPos) {
		net.minecraft.util.math.Vec3d[] ray = resolveClientRay();
		return tryStartMoveConfirmedNode(targetPos, clickedPos, ray != null ? ray[0] : null, ray != null ? ray[1] : null, ray != null ? resolveClientRayReach() : 0.0D);
	}

	public static synchronized boolean tryStartMoveConfirmedNode(
		BlockPos targetPos,
		BlockPos clickedPos,
		net.minecraft.util.math.Vec3d rayOrigin,
		net.minecraft.util.math.Vec3d rayDir,
		double maxReach
	) {
		if (hasPendingNodes()) {
			return false;
		}
		if (rayOrigin != null && rayDir != null && maxReach > 0.0D && !confirmedZones.isEmpty()) {
			List<BlockPos> allNodes = new ArrayList<>();
			for (BarrierZone z : confirmedZones) {
				allNodes.addAll(z.getNodes());
			}
			BlockPos rayHit = raycastBestNode(allNodes, clickedPos, rayOrigin, rayDir, maxReach);
			if (rayHit != null) {
				for (BarrierZone z : confirmedZones) {
					List<BlockPos> nodes = z.getNodes();
					for (int i = 0; i < nodes.size(); i++) {
						if (nodes.get(i).equals(rayHit)) {
							movingZoneId = z.getId();
							movingNodeIndex = i;
							movingOriginalPos = rayHit;
							return true;
						}
					}
				}
			}
		}
		for (BarrierZone z : confirmedZones) {
			List<BlockPos> nodes = z.getNodes();
			for (int i = 0; i < nodes.size(); i++) {
				BlockPos p = nodes.get(i);
				if (isNodeMatch(p, targetPos, clickedPos)) {
					movingZoneId = z.getId();
					movingNodeIndex = i;
					movingOriginalPos = p;
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * Drops the currently moved waypoint at {@code newPos} and synchronizes with the server.
	 */
	public static synchronized MoveCommitResult commitMoveNode(BlockPos newPos) {
		if (!isMovingNode() || newPos == null) {
			cancelMovingNode();
			return MoveCommitResult.NOT_MOVING;
		}
		BlockPos imm = newPos.toImmutable();
		if (imm.equals(movingOriginalPos)) {
			cancelMovingNode();
			return MoveCommitResult.SAME_POS;
		}
		BarrierZone zone = null;
		for (BarrierZone z : confirmedZones) {
			if (z.getId() == movingZoneId) {
				zone = z;
				break;
			}
		}
		if (zone == null) {
			cancelMovingNode();
			return MoveCommitResult.ZONE_MISSING;
		}
		if (!zone.moveNode(movingNodeIndex, imm)) {
			return MoveCommitResult.DUPLICATE_IN_ZONE;
		}

		int committedZoneId = movingZoneId;
		int committedIdx = movingNodeIndex;
		cancelMovingNode();

		try {
			if (ClientPlayNetworking.canSend(ModifyBarrierZonePayload.ID)) {
				ClientPlayNetworking.send(new ModifyBarrierZonePayload(
					ModifyBarrierZonePayload.Action.MOVE_NODE,
					committedZoneId,
					imm,
					committedIdx,
					0,
					""
				));
			}
		} catch (Throwable ignored) {}

		return MoveCommitResult.MOVED;
	}

	/**
	 * Option A Two-Anchor Seam Splice:
	 * Replaces the shorter perimeter arc between {@code idxA} and {@code idxB} on {@code zoneNodes}
	 * with {@code bridgeChain} (which runs from {@code zoneNodes[idxA]} through new points to {@code zoneNodes[idxB]}),
	 * preserving the longer arc as one unified closed polygon.
	 */
	public static List<BlockPos> computeOptionASplice(
		List<BlockPos> zoneNodes,
		int idxA,
		int idxB,
		List<BlockPos> bridgeChain
	) {
		if (zoneNodes == null || zoneNodes.size() < 2 || bridgeChain == null || bridgeChain.size() < 2) {
			return zoneNodes != null ? new ArrayList<>(zoneNodes) : new ArrayList<>();
		}
		int n = zoneNodes.size();
		if (idxA < 0 || idxA >= n || idxB < 0 || idxB >= n || idxA == idxB) {
			return new ArrayList<>(zoneNodes);
		}

		double forwardLen = computeArcLength(zoneNodes, idxA, idxB, 1);
		double backwardLen = computeArcLength(zoneNodes, idxA, idxB, -1);
		int forwardSteps = (idxB - idxA + n) % n;
		int backwardSteps = (idxA - idxB + n) % n;

		boolean replaceForward = (forwardLen < backwardLen)
			|| (Math.abs(forwardLen - backwardLen) < 1e-6D && forwardSteps <= backwardSteps);

		List<BlockPos> merged = new ArrayList<>();
		for (BlockPos p : bridgeChain) {
			if (p == null) continue;
			BlockPos imm = p.toImmutable();
			if (merged.isEmpty() || !merged.get(merged.size() - 1).equals(imm)) {
				merged.add(imm);
			}
		}

		// Append the kept arc walking from idxB back to idxA (excluding idxB and idxA themselves)
		int step = replaceForward ? 1 : -1;
		int cur = (idxB + step + n) % n;
		int guard = 0;
		while (cur != idxA && guard < n) {
			BlockPos p = zoneNodes.get(cur).toImmutable();
			if (merged.isEmpty() || !merged.get(merged.size() - 1).equals(p)) {
				merged.add(p);
			}
			cur = (cur + step + n) % n;
			guard++;
		}

		if (merged.size() >= 2 && merged.get(0).equals(merged.get(merged.size() - 1))) {
			merged.remove(merged.size() - 1);
		}
		return merged;
	}

	private static double computeArcLength(List<BlockPos> nodes, int fromIdx, int toIdx, int step) {
		int n = nodes.size();
		double total = 0.0D;
		int cur = fromIdx;
		int guard = 0;
		while (cur != toIdx && guard < n) {
			int next = (cur + step + n) % n;
			BlockPos a = nodes.get(cur);
			BlockPos b = nodes.get(next);
			double dx = b.getX() - a.getX();
			double dz = b.getZ() - a.getZ();
			total += Math.sqrt(dx * dx + dz * dz);
			cur = next;
			guard++;
		}
		return total;
	}

	/**
	 * Connects pending waypoints onto an existing confirmed barrier using Option A (Two-Anchor Seam Splice):
	 * <ul>
	 *   <li>On first contact with a confirmed zone's waypoint {@code W_a}, attaches {@code W_a} to the active chain.</li>
	 *   <li>On second contact with a different waypoint {@code W_b} of that same zone, splices the new chain
	 *       into the zone (replacing the shorter arc between anchors) and merges them on client & server.</li>
	 * </ul>
	 */
	private static List<BlockPos> collectAllConfirmedNodes() {
		List<BlockPos> all = new ArrayList<>();
		for (BarrierZone z : confirmedZones) {
			all.addAll(z.getNodes());
		}
		return all;
	}

	public static synchronized SpliceResult trySpliceWithConfirmedNode(BlockPos targetPos, BlockPos clickedPos) {
		net.minecraft.util.math.Vec3d[] ray = resolveClientRay();
		return trySpliceWithConfirmedNode(targetPos, clickedPos, ray != null ? ray[0] : null, ray != null ? ray[1] : null, ray != null ? resolveClientRayReach() : 0.0D);
	}

	public static synchronized SpliceResult trySpliceWithConfirmedNode(
		BlockPos targetPos,
		BlockPos clickedPos,
		net.minecraft.util.math.Vec3d rayOrigin,
		net.minecraft.util.math.Vec3d rayDir,
		double maxReach
	) {
		if (!hasPendingNodes()) {
			return SpliceResult.noMatch();
		}

		BlockPos rayMatchedNode = (rayOrigin != null && rayDir != null && maxReach > 0.0D)
			? raycastBestNode(collectAllConfirmedNodes(), clickedPos, rayOrigin, rayDir, maxReach)
			: null;

		BarrierZone matchedZone = null;
		int matchedZoneIdx = -1;
		// Prefer a confirmed zone that ALREADY has an anchor inside pendingNodes (handles shared vertices cleanly)
		for (BarrierZone z : confirmedZones) {
			List<BlockPos> nodes = z.getNodes();
			boolean hasPendingContact = false;
			for (BlockPos p : pendingNodes) {
				if (nodes.contains(p)) {
					hasPendingContact = true;
					break;
				}
			}
			if (!hasPendingContact) continue;
			for (int i = 0; i < nodes.size(); i++) {
				BlockPos nPos = nodes.get(i);
				if ((rayMatchedNode != null && nPos.equals(rayMatchedNode)) || (rayMatchedNode == null && isNodeMatch(nPos, targetPos, clickedPos))) {
					matchedZone = z;
					matchedZoneIdx = i;
					break;
				}
			}
			if (matchedZone != null) {
				break;
			}
		}
		if (matchedZone == null) {
			for (BarrierZone z : confirmedZones) {
				List<BlockPos> nodes = z.getNodes();
				for (int i = 0; i < nodes.size(); i++) {
					BlockPos nPos = nodes.get(i);
					if ((rayMatchedNode != null && nPos.equals(rayMatchedNode)) || (rayMatchedNode == null && isNodeMatch(nPos, targetPos, clickedPos))) {
						matchedZone = z;
						matchedZoneIdx = i;
						break;
					}
				}
				if (matchedZone != null) {
					break;
				}
			}
		}
		if (matchedZone == null) {
			return SpliceResult.noMatch();
		}

		BlockPos matchedPos = matchedZone.getNodes().get(matchedZoneIdx);
		List<BlockPos> zoneNodes = matchedZone.getNodes();

		// Find if pendingNodes already contains an anchor from this same confirmed zone
		int firstPendingContact = -1;
		int firstZoneIdx = -1;
		for (int i = 0; i < pendingNodes.size(); i++) {
			BlockPos p = pendingNodes.get(i);
			for (int zi = 0; zi < zoneNodes.size(); zi++) {
				if (zoneNodes.get(zi).equals(p)) {
					firstPendingContact = i;
					firstZoneIdx = zi;
					break;
				}
			}
			if (firstPendingContact >= 0) {
				break;
			}
		}

		if (firstPendingContact < 0) {
			// First contact with this existing barrier: attach last pending point -> matchedPos
			addNode(matchedPos);
			return new SpliceResult(SpliceStatus.FIRST_ANCHOR_ATTACHED, matchedZone, matchedPos);
		}

		if (firstZoneIdx == matchedZoneIdx) {
			return new SpliceResult(SpliceStatus.SAME_ANCHOR, matchedZone, matchedPos);
		}

		// Build the bridge chain from idxStart -> idxEnd on matchedZone
		List<BlockPos> bridgeChain = new ArrayList<>();
		int idxStart;
		int idxEnd;
		if (firstPendingContact == pendingNodes.size() - 1) {
			// User drew [P0..Pk] in open ground, clicked W_a (last), then clicked W_b -> bridge is [W_b, P0..Pk, W_a]
			idxStart = matchedZoneIdx;
			idxEnd = firstZoneIdx;
			bridgeChain.add(matchedPos);
			for (int i = 0; i < firstPendingContact; i++) {
				bridgeChain.add(pendingNodes.get(i));
			}
			bridgeChain.add(zoneNodes.get(firstZoneIdx));
		} else {
			// User had W_a at firstPendingContact, drew [Q1..Qm], then clicked W_b -> bridge is [W_a, Q1..Qm, W_b]
			idxStart = firstZoneIdx;
			idxEnd = matchedZoneIdx;
			for (int i = firstPendingContact; i < pendingNodes.size(); i++) {
				bridgeChain.add(pendingNodes.get(i));
			}
			bridgeChain.add(matchedPos);
		}

		List<BlockPos> merged = computeOptionASplice(zoneNodes, idxStart, idxEnd, bridgeChain);
		if (!matchedZone.replaceNodes(merged, matchedZone.getMinY(), matchedZone.getMaxY())) {
			return SpliceResult.noMatch();
		}

		int zoneId = matchedZone.getId();
		int minY = matchedZone.getMinY();
		int maxY = matchedZone.getMaxY();
		String encoded = ModifyBarrierZonePayload.encodeNodes(merged);

		pendingNodes.clear();
		heightAdjustment = 0;

		try {
			if (ClientPlayNetworking.canSend(ModifyBarrierZonePayload.ID)) {
				ClientPlayNetworking.send(new ModifyBarrierZonePayload(
					ModifyBarrierZonePayload.Action.SPLICE_ZONE,
					zoneId,
					BlockPos.ORIGIN,
					minY,
					maxY,
					encoded
				));
			}
		} catch (Throwable ignored) {}

		return new SpliceResult(SpliceStatus.MERGED, matchedZone, matchedPos);
	}

	public static synchronized boolean deleteConfirmedZone(int zoneId) {
		boolean removed = confirmedZones.removeIf(z -> z.getId() == zoneId);
		try {
			if (ClientPlayNetworking.canSend(ModifyBarrierZonePayload.ID)) {
				ClientPlayNetworking.send(new ModifyBarrierZonePayload(
					ModifyBarrierZonePayload.Action.DELETE_ZONE,
					zoneId,
					BlockPos.ORIGIN,
					cachedMinY,
					cachedMaxY,
					""
				));
			}
		} catch (Throwable ignored) {}
		return removed;
	}
}
