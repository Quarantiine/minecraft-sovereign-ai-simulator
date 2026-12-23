package com.example.client.renderer;

import com.example.network.ModifyPatrolRoutePayload;
import com.example.network.SealPatrolRoutePayload;
import com.example.patrol.PatrolRoute;
import com.example.patrol.PatrolRouteManager;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * Client-side tracker storing active in-world patrol routes received from the server.
 * Allows 3D holographic wireframe and trajectory rendering while holding the Command Scepter.
 * <p>
 * Invariant: Preserves newest-first route order using an internal synchronized {@link LinkedHashMap}.
 * Newly created routes are prepended so they appear at Slide 1 Slot 1 in visual dashboards.
 * Queries via {@link #getRoute(int)} never create phantom routes, returning {@code null} if nonexistent.
 */
public class ClientPatrolRouteTracker {

	private static final Map<Integer, PatrolRoute> ACTIVE_ROUTES = Collections.synchronizedMap(new LinkedHashMap<>());
	private static final List<BlockPos> pendingNodes = Collections.synchronizedList(new ArrayList<>());
	private static volatile int movingRouteId = -1;
	private static volatile int movingNodeIndex = -1;
	private static volatile BlockPos movingOriginalPos = null;

	public record SpliceResult(ClientBarrierTracker.SpliceStatus status, PatrolRoute route, BlockPos anchorPos) {
		public static SpliceResult noMatch() {
			return new SpliceResult(ClientBarrierTracker.SpliceStatus.NO_MATCH, null, null);
		}
	}

	/**
	 * Populates tracker with routes received from server synchronization.
	 *
	 * @param routes List of synchronized patrol routes.
	 */
	public static void setRoutes(List<PatrolRoute> routes) {
		if (routes == null) return;
		synchronized (ACTIVE_ROUTES) {
			ACTIVE_ROUTES.clear();
			for (PatrolRoute r : routes) {
				if (r != null) {
					ACTIVE_ROUTES.put(r.routeId(), r);
				}
			}
			if (isMovingNode()) {
				PatrolRoute movedRoute = ACTIVE_ROUTES.get(movingRouteId);
				if (movedRoute == null
						|| movingNodeIndex < 0
						|| movingNodeIndex >= movedRoute.waypoints().size()
						|| movingOriginalPos == null
						|| !movingOriginalPos.equals(movedRoute.waypoints().get(movingNodeIndex))) {
					cancelMovingNode();
				}
			}
		}
	}

	/**
	 * Retrieves an active route by ID.
	 * NEVER creates a phantom route if absent.
	 *
	 * @param routeId Route channel identifier.
	 * @return Existing {@link PatrolRoute}, or {@code null} if route does not exist.
	 */
	public static PatrolRoute getRoute(int routeId) {
		return ACTIVE_ROUTES.get(routeId);
	}

	/**
	 * Returns an unmodifiable collection of all active routes preserving newest-first order.
	 */
	public static Collection<PatrolRoute> getAllRoutes() {
		synchronized (ACTIVE_ROUTES) {
			return new ArrayList<>(ACTIVE_ROUTES.values());
		}
	}

	/**
	 * Returns an ordered list of all active routes.
	 * Unlike legacy sorting by ascending routeId, this preserves insertion order (newest first).
	 */
	public static List<PatrolRoute> getAllRoutesList() {
		synchronized (ACTIVE_ROUTES) {
			return new ArrayList<>(ACTIVE_ROUTES.values());
		}
	}

	/**
	 * Removes a route by ID.
	 *
	 * @param routeId Channel identifier to remove.
	 */
	public static void removeRoute(int routeId) {
		ACTIVE_ROUTES.remove(routeId);
		if (isMovingNode() && movingRouteId == routeId) {
			cancelMovingNode();
		}
	}

	/**
	 * Updates an existing route in-place preserving its relative order,
	 * or prepends a newly created route to the front so it appears first (Slide 1 Slot 1).
	 *
	 * @param route Patrol route to update or prepend.
	 */
	public static void updateRoute(PatrolRoute route) {
		if (route == null) return;
		synchronized (ACTIVE_ROUTES) {
			if (ACTIVE_ROUTES.containsKey(route.routeId())) {
				// In-place update preserving relative position
				ACTIVE_ROUTES.put(route.routeId(), route);
			} else {
				// Prepend new route to the front
				prependRoute(route);
			}
		}
	}

	/**
	 * Prepends a route to the front of ACTIVE_ROUTES.
	 *
	 * @param route New patrol route to place at front.
	 */
	public static void prependRoute(PatrolRoute route) {
		if (route == null) return;
		synchronized (ACTIVE_ROUTES) {
			Map<Integer, PatrolRoute> copy = new LinkedHashMap<>();
			copy.put(route.routeId(), route);
			for (Map.Entry<Integer, PatrolRoute> entry : ACTIVE_ROUTES.entrySet()) {
				if (entry.getKey() != route.routeId()) {
					copy.put(entry.getKey(), entry.getValue());
				}
			}
			ACTIVE_ROUTES.clear();
			ACTIVE_ROUTES.putAll(copy);
		}
	}

	public static boolean isAnyWaypoint(BlockPos pos) {
		if (pos == null) return false;
		synchronized (ACTIVE_ROUTES) {
			for (PatrolRoute r : ACTIVE_ROUTES.values()) {
				if (r != null && r.waypoints().contains(pos)) {
					return true;
				}
			}
		}
		return false;
	}

	public static boolean isAnyWaypoint(BlockPos... positions) {
		if (positions == null) return false;
		for (BlockPos p : positions) {
			if (isAnyWaypoint(p)) return true;
		}
		return false;
	}

	public static PatrolRouteManager.WaypointMatch findWaypoint(BlockPos... candidatePositions) {
		if (candidatePositions == null) return null;
		synchronized (ACTIVE_ROUTES) {
			for (PatrolRoute r : ACTIVE_ROUTES.values()) {
				if (r == null) continue;
				for (BlockPos cand : candidatePositions) {
					if (cand != null && r.waypoints().contains(cand)) {
						return new PatrolRouteManager.WaypointMatch(r.routeId(), cand, r);
					}
				}
			}
		}
		return null;
	}

	public static void clear() {
		ACTIVE_ROUTES.clear();
		clearPendingNodes();
		cancelMovingNode();
	}

	// ------------------------------------------------------------------
	// Option A Barrier-Parity Drafting, Moving, Splicing & 3D Raycast
	// ------------------------------------------------------------------

	public static synchronized List<BlockPos> getPendingNodes() {
		return new ArrayList<>(pendingNodes);
	}

	public static synchronized int getPendingNodeCount() {
		return pendingNodes.size();
	}

	public static synchronized boolean hasPendingNodes() {
		return !pendingNodes.isEmpty();
	}

	public static synchronized int addPendingNode(BlockPos pos) {
		if (pos == null) return pendingNodes.size();
		BlockPos imm = pos.toImmutable();
		if (!pendingNodes.isEmpty() && pendingNodes.get(pendingNodes.size() - 1).equals(imm)) {
			return pendingNodes.size();
		}
		pendingNodes.add(imm);
		return pendingNodes.size();
	}

	public static synchronized boolean removePendingNode(BlockPos node) {
		if (node == null || pendingNodes.isEmpty()) return false;
		return pendingNodes.removeIf(p -> p.equals(node));
	}

	public static synchronized void clearPendingNodes() {
		pendingNodes.clear();
		cancelMovingNode();
	}

	public static synchronized boolean containsPendingNode(BlockPos pos) {
		if (pos == null) return false;
		for (BlockPos p : pendingNodes) {
			if (p.equals(pos)) return true;
		}
		return false;
	}

	public static synchronized boolean sealDraft(
		int targetRouteId,
		String customName,
		PatrolRoute.PatrolMode patrolMode,
		boolean createNew
	) {
		return sealDraftAndGetRoute(targetRouteId, customName, patrolMode, createNew) != null;
	}

	public static int countOverlappingPendingNodes(int targetRouteId, boolean createNew) {
		int finalId = createNew ? -1 : targetRouteId;
		int overlaps = 0;
		synchronized (ACTIVE_ROUTES) {
			for (BlockPos p : pendingNodes) {
				if (p == null) continue;
				BlockPos imm = p.toImmutable();
				for (PatrolRoute other : ACTIVE_ROUTES.values()) {
					if (other != null && other.routeId() != finalId && other.waypoints().contains(imm)) {
						overlaps++;
						break;
					}
				}
			}
		}
		return overlaps;
	}

	public static int countUniqueValidPendingNodes(int targetRouteId, boolean createNew) {
		int finalId = createNew ? -1 : targetRouteId;
		List<BlockPos> unique = new ArrayList<>();
		synchronized (ACTIVE_ROUTES) {
			for (BlockPos p : pendingNodes) {
				if (p == null) continue;
				BlockPos imm = p.toImmutable();
				boolean usedByOtherRoute = false;
				for (PatrolRoute other : ACTIVE_ROUTES.values()) {
					if (other != null && other.routeId() != finalId && other.waypoints().contains(imm)) {
						usedByOtherRoute = true;
						break;
					}
				}
				if (!usedByOtherRoute && !unique.contains(imm)) {
					unique.add(imm);
				}
			}
		}
		return unique.size();
	}

	public static synchronized PatrolRoute sealDraftAndGetRoute(
		int targetRouteId,
		String customName,
		PatrolRoute.PatrolMode patrolMode,
		boolean createNew
	) {
		return sealDraftAndGetRoute(targetRouteId, customName, -1, patrolMode, createNew);
	}

	public static synchronized PatrolRoute sealDraftAndGetRoute(
		int targetRouteId,
		String customName,
		int colorRgb,
		PatrolRoute.PatrolMode patrolMode,
		boolean createNew
	) {
		// Never silently overwrite an existing route that already has waypoints.
		// Users delete the existing route first or seal as a brand-new route (or splice in-world).
		if (!createNew) {
			PatrolRoute target = getRoute(targetRouteId);
			if (target != null && !target.waypoints().isEmpty()) {
				return null;
			}
		}

		int finalId = createNew ? findNextAvailableClientRouteId() : targetRouteId;
		PatrolRoute existing = createNew ? null : getRoute(finalId);
		List<BlockPos> nodes = new ArrayList<>();
		synchronized (ACTIVE_ROUTES) {
			for (BlockPos p : pendingNodes) {
				if (p == null) continue;
				BlockPos imm = p.toImmutable();
				boolean usedByOtherRoute = false;
				for (PatrolRoute other : ACTIVE_ROUTES.values()) {
					if (other != null && other.routeId() != finalId && other.waypoints().contains(imm)) {
						usedByOtherRoute = true;
						break;
					}
				}
				if (!usedByOtherRoute && !nodes.contains(imm)) {
					nodes.add(imm);
				}
			}
		}
		if (nodes.size() < 2) {
			return null;
		}
		String finalName = (customName != null && !customName.isBlank())
			? customName.trim()
			: (existing != null ? existing.name() : ("Patrol Route #" + (finalId + 1)));
		int finalColor = colorRgb >= 0
			? (colorRgb & 0xFFFFFF)
			: (existing != null
				? existing.colorRgb()
				: PatrolRoute.CHANNEL_COLORS[Math.floorMod(finalId, PatrolRoute.CHANNEL_COLORS.length)]);
		PatrolRoute.PatrolMode finalMode = patrolMode != null
			? patrolMode
			: (existing != null ? existing.patrolMode() : PatrolRoute.PatrolMode.PING_PONG);

		PatrolRoute sealed = new PatrolRoute(finalId, finalName, finalColor, nodes, finalMode);
		updateRoute(sealed);
		try {
			if (ClientPlayNetworking.canSend(SealPatrolRoutePayload.ID)) {
				ClientPlayNetworking.send(new SealPatrolRoutePayload(
					targetRouteId, finalName, finalColor, finalMode, nodes, createNew
				));
			}
		} catch (Throwable ignored) {}

		pendingNodes.clear();
		return sealed;
	}

	private static int findNextAvailableClientRouteId() {
		int id = 0;
		synchronized (ACTIVE_ROUTES) {
			while (ACTIVE_ROUTES.containsKey(id)) {
				id++;
			}
		}
		return id;
	}

	public static boolean isMovingNode() {
		return movingRouteId >= 0 && movingNodeIndex >= 0 && movingOriginalPos != null;
	}

	public static int getMovingRouteId() {
		return movingRouteId;
	}

	public static int getMovingNodeIndex() {
		return movingNodeIndex;
	}

	public static BlockPos getMovingOriginalPos() {
		return movingOriginalPos;
	}

	public static synchronized void cancelMovingNode() {
		movingRouteId = -1;
		movingNodeIndex = -1;
		movingOriginalPos = null;
	}

	private static List<BlockPos> collectAllConfirmedWaypoints() {
		List<BlockPos> all = new ArrayList<>();
		synchronized (ACTIVE_ROUTES) {
			for (PatrolRoute r : ACTIVE_ROUTES.values()) {
				if (r != null && r.waypoints() != null) {
					all.addAll(r.waypoints());
				}
			}
		}
		return all;
	}

	public static synchronized BlockPos findConfirmedNodeAt(BlockPos targetPos, BlockPos clickedPos) {
		Vec3d[] ray = ClientBarrierTracker.resolveClientRay();
		return findConfirmedNodeAt(targetPos, clickedPos, ray != null ? ray[0] : null, ray != null ? ray[1] : null, ray != null ? ClientBarrierTracker.resolveClientRayReach() : 0.0D);
	}

	public static synchronized BlockPos findConfirmedNodeAt(
		BlockPos targetPos,
		BlockPos clickedPos,
		Vec3d rayOrigin,
		Vec3d rayDir,
		double maxReach
	) {
		if (rayOrigin != null && rayDir != null && maxReach > 0.0D && !ACTIVE_ROUTES.isEmpty()) {
			BlockPos rayHit = ClientBarrierTracker.raycastBestNode(collectAllConfirmedWaypoints(), clickedPos, rayOrigin, rayDir, maxReach);
			if (rayHit != null) {
				return rayHit;
			}
		}
		synchronized (ACTIVE_ROUTES) {
			for (PatrolRoute r : ACTIVE_ROUTES.values()) {
				if (r == null) continue;
				for (BlockPos p : r.waypoints()) {
					if (ClientBarrierTracker.isNodeMatch(p, targetPos, clickedPos)) {
						return p;
					}
				}
			}
		}
		return null;
	}

	public static synchronized boolean tryStartMoveConfirmedNode(BlockPos targetPos, BlockPos clickedPos) {
		Vec3d[] ray = ClientBarrierTracker.resolveClientRay();
		return tryStartMoveConfirmedNode(targetPos, clickedPos, ray != null ? ray[0] : null, ray != null ? ray[1] : null, ray != null ? ClientBarrierTracker.resolveClientRayReach() : 0.0D);
	}

	public static synchronized boolean tryStartMoveConfirmedNode(
		BlockPos targetPos,
		BlockPos clickedPos,
		Vec3d rayOrigin,
		Vec3d rayDir,
		double maxReach
	) {
		if (hasPendingNodes()) {
			return false;
		}
		BlockPos rayHit = (rayOrigin != null && rayDir != null && maxReach > 0.0D && !ACTIVE_ROUTES.isEmpty())
			? ClientBarrierTracker.raycastBestNode(collectAllConfirmedWaypoints(), clickedPos, rayOrigin, rayDir, maxReach)
			: null;
		synchronized (ACTIVE_ROUTES) {
			for (PatrolRoute r : ACTIVE_ROUTES.values()) {
				if (r == null) continue;
				List<BlockPos> wps = r.waypoints();
				for (int i = 0; i < wps.size(); i++) {
					BlockPos p = wps.get(i);
					boolean matched = rayHit != null ? p.equals(rayHit) : ClientBarrierTracker.isNodeMatch(p, targetPos, clickedPos);
					if (matched) {
						movingRouteId = r.routeId();
						movingNodeIndex = i;
						movingOriginalPos = p;
						return true;
					}
				}
			}
		}
		return false;
	}

	public static synchronized ClientBarrierTracker.MoveCommitResult commitMoveNode(BlockPos newPos) {
		if (!isMovingNode() || newPos == null) {
			cancelMovingNode();
			return ClientBarrierTracker.MoveCommitResult.NOT_MOVING;
		}
		BlockPos imm = newPos.toImmutable();
		if (imm.equals(movingOriginalPos)) {
			cancelMovingNode();
			return ClientBarrierTracker.MoveCommitResult.SAME_POS;
		}
		PatrolRoute route = getRoute(movingRouteId);
		if (route == null) {
			cancelMovingNode();
			return ClientBarrierTracker.MoveCommitResult.ZONE_MISSING;
		}
		synchronized (ACTIVE_ROUTES) {
			for (PatrolRoute other : ACTIVE_ROUTES.values()) {
				if (other != null && other.routeId() != movingRouteId && other.waypoints().contains(imm)) {
					return ClientBarrierTracker.MoveCommitResult.DUPLICATE_IN_ZONE;
				}
			}
		}
		PatrolRoute moved = route.withMovedWaypoint(movingNodeIndex, imm);
		if (moved == null) {
			return ClientBarrierTracker.MoveCommitResult.DUPLICATE_IN_ZONE;
		}
		updateRoute(moved);
		int committedRouteId = movingRouteId;
		int committedIdx = movingNodeIndex;
		cancelMovingNode();

		try {
			if (ClientPlayNetworking.canSend(ModifyPatrolRoutePayload.ID)) {
				ClientPlayNetworking.send(new ModifyPatrolRoutePayload(
					ModifyPatrolRoutePayload.Action.MOVE_WAYPOINT,
					committedRouteId,
					imm,
					committedIdx,
					0
				));
			}
		} catch (Throwable ignored) {}

		return ClientBarrierTracker.MoveCommitResult.MOVED;
	}

	public static synchronized BlockPos findCloseTarget(BlockPos targetPos, BlockPos clickedPos) {
		Vec3d[] ray = ClientBarrierTracker.resolveClientRay();
		return findCloseTarget(targetPos, clickedPos, ray != null ? ray[0] : null, ray != null ? ray[1] : null, ray != null ? ClientBarrierTracker.resolveClientRayReach() : 0.0D);
	}

	public static synchronized BlockPos findCloseTarget(
		BlockPos targetPos,
		BlockPos clickedPos,
		Vec3d rayOrigin,
		Vec3d rayDir,
		double maxReach
	) {
		if (pendingNodes.size() < 2) return null;
		List<BlockPos> closeCandidates = new ArrayList<>();
		closeCandidates.add(pendingNodes.get(0));
		if (pendingNodes.size() >= 3) {
			for (int i = 1; i < pendingNodes.size() - 1; i++) {
				closeCandidates.add(pendingNodes.get(i));
			}
		}
		if (rayOrigin != null && rayDir != null && maxReach > 0.0D) {
			BlockPos rayHit = ClientBarrierTracker.raycastBestNode(closeCandidates, clickedPos, rayOrigin, rayDir, maxReach);
			if (rayHit != null) return rayHit;
		}
		for (BlockPos candidate : closeCandidates) {
			if (ClientBarrierTracker.isNodeMatch(candidate, targetPos, clickedPos)) {
				return candidate;
			}
		}
		return null;
	}

	public static synchronized SpliceResult trySpliceWithConfirmedRoute(BlockPos targetPos, BlockPos clickedPos) {
		Vec3d[] ray = ClientBarrierTracker.resolveClientRay();
		return trySpliceWithConfirmedRoute(targetPos, clickedPos, ray != null ? ray[0] : null, ray != null ? ray[1] : null, ray != null ? ClientBarrierTracker.resolveClientRayReach() : 0.0D);
	}

	public static synchronized SpliceResult trySpliceWithConfirmedRoute(
		BlockPos targetPos,
		BlockPos clickedPos,
		Vec3d rayOrigin,
		Vec3d rayDir,
		double maxReach
	) {
		if (!hasPendingNodes()) {
			return SpliceResult.noMatch();
		}
		BlockPos rayMatched = (rayOrigin != null && rayDir != null && maxReach > 0.0D)
			? ClientBarrierTracker.raycastBestNode(collectAllConfirmedWaypoints(), clickedPos, rayOrigin, rayDir, maxReach)
			: null;

		PatrolRoute matchedRoute = null;
		int matchedRouteIdx = -1;
		synchronized (ACTIVE_ROUTES) {
			for (PatrolRoute r : ACTIVE_ROUTES.values()) {
				if (r == null || r.waypoints().isEmpty()) continue;
				boolean hasPendingContact = false;
				for (BlockPos p : pendingNodes) {
					if (r.waypoints().contains(p)) {
						hasPendingContact = true;
						break;
					}
				}
				if (!hasPendingContact) continue;
				for (int i = 0; i < r.waypoints().size(); i++) {
					BlockPos wPos = r.waypoints().get(i);
					if ((rayMatched != null && wPos.equals(rayMatched))
							|| (rayMatched == null && ClientBarrierTracker.isNodeMatch(wPos, targetPos, clickedPos))) {
						matchedRoute = r;
						matchedRouteIdx = i;
						break;
					}
				}
				if (matchedRoute != null) break;
			}
			if (matchedRoute == null) {
				for (PatrolRoute r : ACTIVE_ROUTES.values()) {
					if (r == null || r.waypoints().isEmpty()) continue;
					for (int i = 0; i < r.waypoints().size(); i++) {
						BlockPos wPos = r.waypoints().get(i);
						if ((rayMatched != null && wPos.equals(rayMatched))
								|| (rayMatched == null && ClientBarrierTracker.isNodeMatch(wPos, targetPos, clickedPos))) {
							matchedRoute = r;
							matchedRouteIdx = i;
							break;
						}
					}
					if (matchedRoute != null) break;
				}
			}
		}

		if (matchedRoute == null) {
			return SpliceResult.noMatch();
		}

		List<BlockPos> routeNodes = matchedRoute.waypoints();
		BlockPos matchedPos = routeNodes.get(matchedRouteIdx);

		int firstPendingContact = -1;
		int firstRouteIdx = -1;
		for (int i = 0; i < pendingNodes.size(); i++) {
			BlockPos p = pendingNodes.get(i);
			int idx = routeNodes.indexOf(p);
			if (idx >= 0) {
				firstPendingContact = i;
				firstRouteIdx = idx;
				break;
			}
		}

		if (firstPendingContact < 0) {
			addPendingNode(matchedPos);
			return new SpliceResult(ClientBarrierTracker.SpliceStatus.FIRST_ANCHOR_ATTACHED, matchedRoute, matchedPos);
		}
		if (firstRouteIdx == matchedRouteIdx) {
			return new SpliceResult(ClientBarrierTracker.SpliceStatus.SAME_ANCHOR, matchedRoute, matchedPos);
		}
		if (routeNodes.size() < 2) {
			return SpliceResult.noMatch();
		}

		List<BlockPos> bridgeChain = new ArrayList<>();
		int idxStart;
		int idxEnd;
		if (firstPendingContact == pendingNodes.size() - 1) {
			idxStart = matchedRouteIdx;
			idxEnd = firstRouteIdx;
			bridgeChain.add(matchedPos);
			for (int i = 0; i < firstPendingContact; i++) {
				bridgeChain.add(pendingNodes.get(i));
			}
			bridgeChain.add(routeNodes.get(firstRouteIdx));
		} else {
			idxStart = firstRouteIdx;
			idxEnd = matchedRouteIdx;
			for (int i = firstPendingContact; i < pendingNodes.size(); i++) {
				bridgeChain.add(pendingNodes.get(i));
			}
			bridgeChain.add(matchedPos);
		}

		List<BlockPos> merged = ClientBarrierTracker.computeOptionASplice(routeNodes, idxStart, idxEnd, bridgeChain);
		PatrolRoute updated = matchedRoute.withWaypoints(merged);
		updateRoute(updated);
		pendingNodes.clear();

		try {
			if (ClientPlayNetworking.canSend(SealPatrolRoutePayload.ID)) {
				ClientPlayNetworking.send(new SealPatrolRoutePayload(
					updated.routeId(),
					updated.name(),
					updated.colorRgb(),
					updated.patrolMode(),
					merged,
					false
				));
			}
		} catch (Throwable ignored) {}

		return new SpliceResult(ClientBarrierTracker.SpliceStatus.MERGED, updated, matchedPos);
	}

	public static synchronized BlockPos removeNodeFromAnyRoute(
		BlockPos targetPos,
		BlockPos clickedPos,
		Vec3d rayOrigin,
		Vec3d rayDir,
		double maxReach
	) {
		if (!pendingNodes.isEmpty()) {
			BlockPos pendingHit = (rayOrigin != null && rayDir != null && maxReach > 0.0D)
				? ClientBarrierTracker.raycastBestNode(pendingNodes, clickedPos, rayOrigin, rayDir, maxReach)
				: null;
			if (pendingHit != null) {
				removePendingNode(pendingHit);
				return pendingHit;
			}
			for (BlockPos p : new ArrayList<>(pendingNodes)) {
				if (ClientBarrierTracker.isNodeMatch(p, targetPos, clickedPos)) {
					removePendingNode(p);
					return p;
				}
			}
		}

		if (rayOrigin != null && rayDir != null && maxReach > 0.0D && !ACTIVE_ROUTES.isEmpty()) {
			BlockPos rayHit = ClientBarrierTracker.raycastBestNode(collectAllConfirmedWaypoints(), clickedPos, rayOrigin, rayDir, maxReach);
			if (rayHit != null) {
				synchronized (ACTIVE_ROUTES) {
					for (PatrolRoute r : new ArrayList<>(ACTIVE_ROUTES.values())) {
						if (r != null && r.waypoints().contains(rayHit)) {
							removeConfirmedWaypoint(r, rayHit);
							return rayHit;
						}
					}
				}
			}
		}

		synchronized (ACTIVE_ROUTES) {
			for (PatrolRoute r : new ArrayList<>(ACTIVE_ROUTES.values())) {
				if (r == null) continue;
				for (BlockPos p : r.waypoints()) {
					if (ClientBarrierTracker.isNodeMatch(p, targetPos, clickedPos)) {
						removeConfirmedWaypoint(r, p);
						return p;
					}
				}
			}
		}
		return null;
	}

	private static void removeConfirmedWaypoint(PatrolRoute route, BlockPos waypoint) {
		PatrolRoute updated = route.withRemovedWaypoint(waypoint);
		updateRoute(updated);
		try {
			if (ClientPlayNetworking.canSend(ModifyPatrolRoutePayload.ID)) {
				ClientPlayNetworking.send(new ModifyPatrolRoutePayload(
					ModifyPatrolRoutePayload.Action.REMOVE_WAYPOINT,
					route.routeId(),
					waypoint,
					0,
					0
				));
			}
		} catch (Throwable ignored) {}
	}
}
