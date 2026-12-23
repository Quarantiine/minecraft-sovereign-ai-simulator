package com.example.client.network;

import com.example.ExampleMod;
import com.example.client.ExampleModClient;
import com.example.component.CommandMode;
import com.example.component.SquadGroup;
import com.example.entity.custom.MinionRole;
import com.example.network.DeselectMinionsPayload;
import com.example.network.DismissMinionPayload;
import com.example.network.TeleportMinionPayload;
import com.example.network.UpdateMinionConfigPayload;
import com.example.network.UpdateScepterPayload;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/**
 * Client-side networking manager for Fabric C2S / S2C payload handling.
 * Manages outgoing scepter updates, directive broadcasts, and verifies networking readiness.
 */
public class ModClientNetworking {

	private static final com.example.network.CustomBlueprintSyncReassembler S2C_BLUEPRINT_REASSEMBLER =
		new com.example.network.CustomBlueprintSyncReassembler();

	private static void applySyncedCustomBlueprints(
		net.minecraft.client.MinecraftClient client,
		List<com.example.blueprint.StructureBlueprint> blueprints
	) {
		com.example.blueprint.BlueprintRegistry.clearCustomBlueprints();
		if (blueprints != null) {
			for (com.example.blueprint.StructureBlueprint bp : blueprints) {
				com.example.blueprint.BlueprintRegistry.registerCustomBlueprint(bp, false);
			}
		}
		if (client.currentScreen instanceof com.example.client.gui.CommandScepterScreen screen) {
			screen.refreshButtonLabels();
		} else if (client.currentScreen instanceof com.example.client.gui.MarketplaceScreen marketScreen) {
			marketScreen.onWorldCatalogSynced();
		} else if (client.currentScreen instanceof com.example.client.gui.CreatorProfileScreen profileScreen) {
			profileScreen.onWorldCatalogSynced();
		} else if (client.currentScreen instanceof com.example.client.gui.BlueprintExplorerScreen explorerScreen) {
			explorerScreen.onWorldCatalogSynced();
		}
	}

	/**
	 * Initializes and verifies client networking registration.
	 * Invoked during client mod initialization.
	 */
	public static void registerClientNetworking() {
		ExampleModClient.LOGGER.info("Registering Client Networking handlers for {}", ExampleMod.MOD_ID);
		ClientPlayNetworking.registerGlobalReceiver(
			com.example.network.SyncConstructionSessionPayload.ID,
			(payload, context) -> context.client().execute(() -> com.example.client.renderer.ClientConstructionTracker.addSession(payload))
		);
		ClientPlayNetworking.registerGlobalReceiver(
			com.example.network.SyncConstructionMissingPayload.ID,
			(payload, context) -> context.client().execute(() -> com.example.client.renderer.ClientConstructionTracker.updateMissingResources(payload))
		);
		ClientPlayNetworking.registerGlobalReceiver(
			com.example.network.EndConstructionSessionPayload.ID,
			(payload, context) -> context.client().execute(() -> com.example.client.renderer.ClientConstructionTracker.removeSession(payload.sessionId()))
		);
		ClientPlayNetworking.registerGlobalReceiver(
			com.example.network.SyncPatrolRoutesPayload.ID,
			(payload, context) -> context.client().execute(() -> {
				com.example.client.renderer.ClientPatrolRouteTracker.setRoutes(payload.routes());
				if (context.client().currentScreen instanceof com.example.client.gui.CommandScepterScreen screen) {
					screen.refreshButtonLabels();
				}
			})
		);
		ClientPlayNetworking.registerGlobalReceiver(
			com.example.network.SyncCustomBlueprintsPayload.ID,
			(payload, context) -> context.client().execute(() -> {
				S2C_BLUEPRINT_REASSEMBLER.clear();
				applySyncedCustomBlueprints(context.client(), payload.blueprints());
			})
		);
		ClientPlayNetworking.registerGlobalReceiver(
			com.example.network.SyncCustomBlueprintsChunkPayload.ID,
			(payload, context) -> context.client().execute(() ->
				S2C_BLUEPRINT_REASSEMBLER.acceptChunk(payload).ifPresent(list -> applySyncedCustomBlueprints(context.client(), list))
			)
		);
		ClientPlayNetworking.registerGlobalReceiver(
			com.example.network.SyncResourceEstimationPayload.ID,
			(payload, context) -> context.client().execute(() -> {
				com.example.client.resource.ClientResourceEstimatorTracker.setEstimation(payload);
				if (context.client().currentScreen instanceof com.example.client.gui.BlueprintResourceEstimatorModalScreen modal) {
					modal.onEstimationUpdated(payload);
				} else if (context.client().currentScreen instanceof com.example.client.gui.CommandScepterScreen scepterScreen) {
					scepterScreen.refreshButtonLabels();
				}
			})
		);

		ClientPlayNetworking.registerGlobalReceiver(
			com.example.network.SyncTargetFilterPayload.ID,
			(payload, context) -> context.client().execute(() ->
				com.example.client.targeting.ClientTargetFilterTracker.applySync(
					payload.disabledTypes(),
					payload.targetedPlayers(),
					payload.knownPlayerNames()
				)
			)
		);

		ClientPlayNetworking.registerGlobalReceiver(
			com.example.network.SyncServerConfigPayload.ID,
			(payload, context) -> context.client().execute(() -> com.example.client.config.ClientServerConfigTracker.apply(payload))
		);

		ClientPlayNetworking.registerGlobalReceiver(
			com.example.network.SyncBarrierZonesPayload.ID,
			(payload, context) -> context.client().execute(() -> {
				com.example.client.renderer.ClientBarrierTracker.setConfirmedZones(payload.zones());
				if (context.client().currentScreen instanceof com.example.client.gui.CommandScepterScreen screen) {
					screen.refreshButtonLabels();
				}
			})
		);

		ClientPlayNetworking.registerGlobalReceiver(
			com.example.network.SyncProtectedStoragePayload.ID,
			(payload, context) -> context.client().execute(() -> {
				com.example.client.renderer.ClientProtectedStorageTracker.setStorageState(
					payload.positions(),
					payload.takeOnlyPositions(),
					payload.itemFilters(),
					payload.drainPositions()
				);
				net.minecraft.client.gui.screen.Screen current = context.client().currentScreen;
				if (current instanceof com.example.client.gui.ChestItemFilterModalScreen filterScreen) {
					filterScreen.onStorageSyncUpdated();
				} else if (current instanceof com.example.client.gui.BarrierOverviewModalScreen overviewScreen) {
					overviewScreen.onStorageSyncUpdated();
				}
			})
		);

		ClientPlayNetworking.registerGlobalReceiver(
			com.example.network.SyncMatchedContainerItemsPayload.ID,
			(payload, context) -> context.client().execute(() -> {
				net.minecraft.client.gui.screen.Screen current = context.client().currentScreen;
				if (current instanceof com.example.client.gui.ChestItemFilterModalScreen filterScreen) {
					filterScreen.onMatchedContentsPreview(payload.pos(), payload.matchedItems());
				}
			})
		);

		ClientPlayNetworking.registerGlobalReceiver(
			com.example.network.SyncOrganizeStatusPayload.ID,
			(payload, context) -> context.client().execute(() -> {
				com.example.client.renderer.ClientProtectedStorageTracker.setOrganizeStatus(
					payload.organizingActive(),
					payload.blockedByConstruction()
				);
				if (context.client().currentScreen instanceof com.example.client.gui.BarrierOverviewModalScreen overviewScreen) {
					overviewScreen.onOrganizeStatusUpdated();
				}
			})
		);

		ClientPlayNetworking.registerGlobalReceiver(
			com.example.network.SyncConstructionSessionDetailPayload.ID,
			(payload, context) -> context.client().execute(() -> {
				if (context.client().currentScreen instanceof com.example.client.gui.UnfinishedBlueprintModalScreen modalScreen) {
					modalScreen.onDetailSynced(payload);
				}
			})
		);

		net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			S2C_BLUEPRINT_REASSEMBLER.clear();
			com.example.client.renderer.ClientPatrolRouteTracker.clear();
			com.example.blueprint.BlueprintRegistry.clearCustomBlueprints();
			com.example.client.resource.ClientResourceEstimatorTracker.clear();
			com.example.client.targeting.ClientTargetFilterTracker.clear();
			com.example.client.config.ClientServerConfigTracker.clear();
			com.example.client.renderer.ClientBarrierTracker.clear();
			com.example.client.renderer.ClientProtectedStorageTracker.clear();
			com.example.client.renderer.ClientConstructionTracker.clear();
			com.example.client.renderer.BlueprintHologramRenderer.invalidateSectorCaches();
			com.example.client.renderer.ClientStagedBlueprintTracker.clear();
		});
	}

	/**
	 * Dispatches an {@link UpdateScepterPayload} from the client GUI to the server including squad filtering, rotation, target archetype role, and active patrol route channel.
	 *
	 * @param mode              The updated {@link CommandMode}.
	 * @param blueprintId       The active architectural blueprint identifier.
	 * @param targetSquad       The active target {@link SquadGroup} filter channel.
	 * @param rotation          The structure rotation index (0 -> 0°, 1 -> 90°, 2 -> 180°, 3 -> 270°).
	 * @param targetRole        Optional target {@link MinionRole} archetype for mass role transformation.
	 * @param activePatrolRoute The active patrol route channel index, or {@code -1} when explicitly unselected.
	 * @param executeDirective  True if immediate directive execution is requested.
	 */
	public static void sendUpdateScepter(CommandMode mode, String blueprintId, SquadGroup targetSquad, int rotation, Optional<MinionRole> targetRole, int activePatrolRoute, boolean executeDirective, Optional<com.example.component.BuildingMode> buildingMode, Optional<com.example.component.MiningMode> miningMode) {
		UpdateScepterPayload payload = new UpdateScepterPayload(mode, blueprintId, targetSquad, rotation, targetRole, activePatrolRoute, executeDirective, buildingMode, miningMode);
		ClientPlayNetworking.send(payload);
	}

	public static void sendUpdateScepter(CommandMode mode, String blueprintId, SquadGroup targetSquad, int rotation, Optional<MinionRole> targetRole, int activePatrolRoute, boolean executeDirective) {
		sendUpdateScepter(mode, blueprintId, targetSquad, rotation, targetRole, activePatrolRoute, executeDirective, Optional.empty(), Optional.empty());
	}

	/**
	 * Dispatches an {@link UpdateScepterPayload} from the client GUI to the server including squad filtering, rotation, and target archetype role.
	 *
	 * @param mode             The updated {@link CommandMode}.
	 * @param blueprintId      The active architectural blueprint identifier.
	 * @param targetSquad      The active target {@link SquadGroup} filter channel.
	 * @param rotation         The structure rotation index (0 -> 0°, 1 -> 90°, 2 -> 180°, 3 -> 270°).
	 * @param targetRole       Optional target {@link MinionRole} archetype for mass role transformation.
	 * @param executeDirective True if immediate directive execution is requested.
	 */
	public static void sendUpdateScepter(CommandMode mode, String blueprintId, SquadGroup targetSquad, int rotation, Optional<MinionRole> targetRole, boolean executeDirective) {
		sendUpdateScepter(mode, blueprintId, targetSquad, rotation, targetRole, 0, executeDirective);
	}

	/**
	 * Dispatches an {@link UpdateScepterPayload} with nullable target archetype role.
	 *
	 * @param mode             The updated {@link CommandMode}.
	 * @param blueprintId      The active architectural blueprint identifier.
	 * @param targetSquad      The active target {@link SquadGroup} filter channel.
	 * @param rotation         The structure rotation index (0 -> 0°, 1 -> 90°, 2 -> 180°, 3 -> 270°).
	 * @param targetRole       Nullable target {@link MinionRole} archetype for mass role transformation.
	 * @param executeDirective True if immediate directive execution is requested.
	 */
	public static void sendUpdateScepter(CommandMode mode, String blueprintId, SquadGroup targetSquad, int rotation, MinionRole targetRole, boolean executeDirective) {
		sendUpdateScepter(mode, blueprintId, targetSquad, rotation, Optional.ofNullable(targetRole), executeDirective);
	}

	/**
	 * Dispatches an {@link UpdateScepterPayload} from the client GUI to the server including squad filtering and rotation.
	 *
	 * @param mode             The updated {@link CommandMode}.
	 * @param blueprintId      The active architectural blueprint identifier.
	 * @param targetSquad      The active target {@link SquadGroup} filter channel.
	 * @param rotation         The structure rotation index (0 -> 0°, 1 -> 90°, 2 -> 180°, 3 -> 270°).
	 * @param executeDirective True if immediate directive execution is requested.
	 */
	public static void sendUpdateScepter(CommandMode mode, String blueprintId, SquadGroup targetSquad, int rotation, boolean executeDirective) {
		UpdateScepterPayload payload = new UpdateScepterPayload(mode, blueprintId, targetSquad, rotation, executeDirective);
		ClientPlayNetworking.send(payload);
	}

	/**
	 * Dispatches an {@link UpdateScepterPayload} from the client GUI to the server including squad filtering.
	 *
	 * @param mode             The updated {@link CommandMode}.
	 * @param blueprintId      The active architectural blueprint identifier.
	 * @param targetSquad      The active target {@link SquadGroup} filter channel.
	 * @param executeDirective True if immediate directive execution is requested.
	 */
	public static void sendUpdateScepter(CommandMode mode, String blueprintId, SquadGroup targetSquad, boolean executeDirective) {
		sendUpdateScepter(mode, blueprintId, targetSquad, 0, executeDirective);
	}

	/**
	 * Dispatches an {@link UpdateScepterPayload} from the client GUI to the server with default squad wildcard (ALL).
	 *
	 * @param mode             The updated {@link CommandMode}.
	 * @param blueprintId      The active architectural blueprint identifier.
	 * @param executeDirective True if immediate directive execution is requested.
	 */
	public static void sendUpdateScepter(CommandMode mode, String blueprintId, boolean executeDirective) {
		sendUpdateScepter(mode, blueprintId, SquadGroup.ALL, executeDirective);
	}

	/**
	 * Dispatches an {@link UpdateMinionConfigPayload} to update archetype role and squad assignment of a minion.
	 *
	 * @param minionId The entity ID of the target minion.
	 * @param role     The assigned {@link MinionRole}.
	 * @param squad    The assigned {@link SquadGroup}.
	 */
	public static void sendUpdateMinionConfig(int minionId, MinionRole role, SquadGroup squad) {
		UpdateMinionConfigPayload payload = new UpdateMinionConfigPayload(minionId, role, squad);
		ClientPlayNetworking.send(payload);
	}

	/**
	 * Dispatches an {@link UpdateMinionCombatPolicyPayload} to update combat policy and custom target filter of a minion.
	 *
	 * @param minionId        The entity ID of the target minion.
	 * @param policy          The assigned {@link com.example.entity.custom.MinionCombatPolicy}.
	 * @param disabledTargets Custom disabled mob type IDs for this minion.
	 */
	public static void sendUpdateMinionCombatPolicy(int minionId, com.example.entity.custom.MinionCombatPolicy policy, List<net.minecraft.util.Identifier> disabledTargets) {
		sendUpdateMinionCombatPolicy(minionId, policy, disabledTargets, List.of());
	}

	public static void sendUpdateMinionCombatPolicy(
		int minionId,
		com.example.entity.custom.MinionCombatPolicy policy,
		List<net.minecraft.util.Identifier> disabledTargets,
		List<java.util.UUID> targetedPlayers
	) {
		com.example.network.UpdateMinionCombatPolicyPayload payload = new com.example.network.UpdateMinionCombatPolicyPayload(
			minionId,
			policy,
			disabledTargets != null ? disabledTargets : List.of(),
			targetedPlayers != null ? targetedPlayers : List.of()
		);
		ClientPlayNetworking.send(payload);
	}

	/**
	 * Dispatches a {@link DismissMinionPayload} to dismiss a single minion thrall.
	 *
	 * @param minionId The entity ID of the minion to dismiss.
	 */
	public static void sendDismissMinion(int minionId) {
		DismissMinionPayload payload = new DismissMinionPayload(minionId, false);
		ClientPlayNetworking.send(payload);
	}

	/**
	 * Dispatches a {@link DismissMinionPayload} to dismiss all owned minions within the command radius.
	 */
	public static void sendDismissAllMinions() {
		DismissMinionPayload payload = new DismissMinionPayload(DismissMinionPayload.TARGET_ALL, true);
		ClientPlayNetworking.send(payload);
	}

	/**
	 * Dispatches a {@link DismissMinionPayload} to dismiss only selected owned minions within the command radius.
	 */
	public static void sendDismissSelectedMinions() {
		DismissMinionPayload payload = new DismissMinionPayload(DismissMinionPayload.TARGET_SELECTED, false);
		ClientPlayNetworking.send(payload);
	}

	/**
	 * Dispatches a {@link TeleportMinionPayload} to teleport a single minion thrall to the player.
	 *
	 * @param minionId The entity ID of the minion to teleport.
	 */
	public static void sendTeleportMinion(int minionId) {
		TeleportMinionPayload payload = new TeleportMinionPayload(minionId, false);
		ClientPlayNetworking.send(payload);
	}

	/**
	 * Dispatches a {@link TeleportMinionPayload} to teleport all owned minions within the command radius to the player.
	 */
	public static void sendTeleportAllMinions() {
		TeleportMinionPayload payload = new TeleportMinionPayload(-1, true);
		ClientPlayNetworking.send(payload);
	}

	/**
	 * Dispatches a {@link DeselectMinionsPayload} to deselect all owned minions within the command radius.
	 */
	public static void sendDeselectAllMinions() {
		DeselectMinionsPayload payload = new DeselectMinionsPayload(-1, true);
		ClientPlayNetworking.send(payload);
	}

	/**
	 * Dispatches an {@link com.example.network.ExecuteDirectivePayload} when the player triggers
	 * {@code Cmd/Ctrl + Right-Click} in {@link CommandMode#FOLLOW} or {@link CommandMode#STAY}.
	 */
	public static void sendExecuteDirective(CommandMode mode, SquadGroup targetSquad) {
		com.example.network.ExecuteDirectivePayload payload = new com.example.network.ExecuteDirectivePayload(
			mode != null ? mode : CommandMode.FOLLOW,
			targetSquad != null ? targetSquad : SquadGroup.ALL
		);
		ClientPlayNetworking.send(payload);
	}

	/**
	 * Dispatches a {@link com.example.network.MassRolePayload} to assign an archetype role to all selected minions.
	 *
	 * @param role        The newly assigned archetype role.
	 * @param targetSquad The target squad channel filter.
	 */
	public static void sendMassRole(MinionRole role, SquadGroup targetSquad) {
		com.example.network.MassRolePayload payload = new com.example.network.MassRolePayload(role, targetSquad);
		ClientPlayNetworking.send(payload);
	}

	/**
	 * Dispatches a {@link com.example.network.RetreatPayload} to recall active minions to formation.
	/**
	 * Dispatches a {@link com.example.network.RetreatPayload} to recall active minions or trigger emergency citadel recall.
	 *
	 * @param targetSquad            The target squad channel filter.
	 * @param isEmergencyCitadelCall True to recall all units base-wide including patrol sentries.
	 */
	public static void sendRetreat(SquadGroup targetSquad, boolean isEmergencyCitadelCall) {
		com.example.network.RetreatPayload payload = new com.example.network.RetreatPayload(
			targetSquad != null ? targetSquad : SquadGroup.ALL,
			isEmergencyCitadelCall
		);
		ClientPlayNetworking.send(payload);
	}

	public static void sendRetreat(SquadGroup targetSquad) {
		sendRetreat(targetSquad, false);
	}

	/**
	 * Dispatches a {@link com.example.network.RetreatPayload} to recall all active minions to formation.
	 */
	public static void sendRetreat() {
		sendRetreat(SquadGroup.ALL);
	}

	/**
	 * Dispatches an {@link com.example.network.AnchorConstructionPayload} to anchor a construction or dismantle session.
	 *
	 * @param clickedPos  The targeted block position.
	 * @param side        The targeted block face side.
	 * @param isDismantle True if this should start a dismantle session.
	 */
	public static void sendAnchorConstruction(net.minecraft.util.math.BlockPos clickedPos, net.minecraft.util.math.Direction side, boolean isDismantle) {
		sendAnchorConstruction(clickedPos, side, isDismantle, false);
	}

	/**
	 * Dispatches an {@link com.example.network.AnchorConstructionPayload} to anchor a construction or dismantle session.
	 *
	 * @param clickedPos  The targeted or staged anchor block position.
	 * @param side        The targeted block face side.
	 * @param isDismantle True if this should start a dismantle session.
	 * @param exactAnchor True when {@code clickedPos} is already the final nudged anchor coordinate.
	 */
	public static void sendAnchorConstruction(
		net.minecraft.util.math.BlockPos clickedPos,
		net.minecraft.util.math.Direction side,
		boolean isDismantle,
		boolean exactAnchor
	) {
		com.example.network.AnchorConstructionPayload payload = new com.example.network.AnchorConstructionPayload(
			clickedPos,
			side,
			isDismantle,
			exactAnchor
		);
		ClientPlayNetworking.send(payload);
	}

	/**
	 * Dispatches a {@link com.example.network.ModifyPatrolRoutePayload} to modify in-world patrol routes or minion assignments.
	 */
	public static void sendModifyPatrolRoute(com.example.network.ModifyPatrolRoutePayload.Action action, int routeId, net.minecraft.util.math.BlockPos pos, int minionId, int targetMinionId) {
		com.example.network.ModifyPatrolRoutePayload payload = new com.example.network.ModifyPatrolRoutePayload(
			action,
			routeId,
			pos != null ? pos : net.minecraft.util.math.BlockPos.ORIGIN,
			minionId,
			targetMinionId
		);
		ClientPlayNetworking.send(payload);
	}

	public static void sendTogglePatrolMode(int routeId) {
		sendModifyPatrolRoute(com.example.network.ModifyPatrolRoutePayload.Action.TOGGLE_PATROL_MODE, routeId, net.minecraft.util.math.BlockPos.ORIGIN, -1, -1);
	}

	public static void sendClearPatrolRoute(int routeId) {
		sendModifyPatrolRoute(com.example.network.ModifyPatrolRoutePayload.Action.CLEAR_ROUTE, routeId, net.minecraft.util.math.BlockPos.ORIGIN, -1, -1);
	}

	public static void sendAssignMinionPatrol(int minionId, int routeId) {
		sendModifyPatrolRoute(com.example.network.ModifyPatrolRoutePayload.Action.ASSIGN_MINION, routeId, net.minecraft.util.math.BlockPos.ORIGIN, minionId, -1);
	}

	public static void sendSetEscort(int minionId, int leaderMinionId) {
		sendModifyPatrolRoute(com.example.network.ModifyPatrolRoutePayload.Action.SET_ESCORT, -1, net.minecraft.util.math.BlockPos.ORIGIN, minionId, leaderMinionId);
	}

	public static void sendClearEscort(int minionId) {
		sendModifyPatrolRoute(com.example.network.ModifyPatrolRoutePayload.Action.CLEAR_ESCORT, -1, net.minecraft.util.math.BlockPos.ORIGIN, minionId, -1);
	}

	public static void sendSavePatrolRoute(int routeId, String name, int colorRgb, com.example.patrol.PatrolRoute.PatrolMode mode) {
		com.example.network.ConfigurePatrolRoutePayload payload = new com.example.network.ConfigurePatrolRoutePayload(
			com.example.network.ConfigurePatrolRoutePayload.Action.SAVE,
			routeId,
			name,
			colorRgb,
			mode != null ? mode : com.example.patrol.PatrolRoute.PatrolMode.PING_PONG
		);
		ClientPlayNetworking.send(payload);
	}

	public static void sendDeletePatrolRoute(int routeId, String name) {
		com.example.network.ConfigurePatrolRoutePayload payload = new com.example.network.ConfigurePatrolRoutePayload(
			com.example.network.ConfigurePatrolRoutePayload.Action.DELETE,
			routeId,
			name != null ? name : "",
			0,
			com.example.patrol.PatrolRoute.PatrolMode.PING_PONG
		);
		ClientPlayNetworking.send(payload);
	}

	/**
	 * Block threshold above which C2S blueprint uploads automatically switch to chunked GZIP packets
	 * so Minecraft 1.21's 32,767-byte serverbound CustomPayload Netty ceiling is never exceeded.
	 */
	private static final int CHUNKED_UPLOAD_BLOCK_THRESHOLD = 1200;

	/**
	 * Dispatches a custom blueprint C2S to compile and persist on the server, automatically chunking &
	 * GZIP-compressing large structures to stay safely below Minecraft 1.21's 32 KB C2S packet limit.
	 *
	 * @param id          Unique blueprint identifier.
	 * @param name        Display name.
	 * @param description Description.
	 * @param blocks      Blueprint blocks.
	 */
	public static void sendCreateCustomBlueprint(String id, String name, String description, java.util.List<com.example.blueprint.BlueprintBlock> blocks) {
		boolean isMarketplaceImport = id != null && id.trim().toLowerCase(java.util.Locale.ROOT).startsWith("sbm_");
		if (isMarketplaceImport || (blocks != null && blocks.size() > CHUNKED_UPLOAD_BLOCK_THRESHOLD)) {
			com.example.network.CreateCustomBlueprintPayload temp = new com.example.network.CreateCustomBlueprintPayload(id, name, description, blocks);
			sendCreateCustomBlueprint(temp.toStructureBlueprint(), isMarketplaceImport);
			return;
		}
		com.example.network.CreateCustomBlueprintPayload payload = new com.example.network.CreateCustomBlueprintPayload(id, name, description, blocks);
		ClientPlayNetworking.send(payload);
	}

	/**
	 * Dispatches a compiled {@link com.example.blueprint.StructureBlueprint} C2S to save on the server.
	 *
	 * @param blueprint The StructureBlueprint to serialize and send.
	 */
	public static void sendCreateCustomBlueprint(com.example.blueprint.StructureBlueprint blueprint) {
		sendCreateCustomBlueprint(blueprint, false);
	}

	/**
	 * Dispatches a compiled {@link com.example.blueprint.StructureBlueprint} C2S, using chunked GZIP transfer
	 * for Marketplace imports and any large blueprint exceeding {@link #CHUNKED_UPLOAD_BLOCK_THRESHOLD} blocks.
	 *
	 * @param blueprint         The StructureBlueprint to serialize and send.
	 * @param marketplaceImport Whether this blueprint originated from the Blueprint Marketplace.
	 */
	public static void sendCreateCustomBlueprint(com.example.blueprint.StructureBlueprint blueprint, boolean marketplaceImport) {
		if (blueprint == null) return;
		boolean isSbmId = com.example.marketplace.BlueprintJsonCodec.isMarketplaceImportId(blueprint.getId());
		if (marketplaceImport || isSbmId || blueprint.getBlockCount() > CHUNKED_UPLOAD_BLOCK_THRESHOLD) {
			try {
				java.util.List<com.example.network.ChunkedBlueprintUploadPayload> chunks =
					com.example.network.ChunkedBlueprintUploadPayload.encodeToChunks(blueprint, marketplaceImport);
				for (com.example.network.ChunkedBlueprintUploadPayload chunk : chunks) {
					ClientPlayNetworking.send(chunk);
				}
				return;
			} catch (java.io.IOException e) {
				com.example.ExampleMod.LOGGER.error("Failed to chunk-compress blueprint {}: {}", blueprint.getId(), e.getMessage());
				return;
			}
		}
		com.example.network.CreateCustomBlueprintPayload payload = new com.example.network.CreateCustomBlueprintPayload(blueprint);
		ClientPlayNetworking.send(payload);
	}

	/**
	 * Dispatches a {@link com.example.network.CaptureSpatialBlueprintPayload} to trigger server-side
	 * in-world spatial capture and persistence.
	 *
	 * @param id          Unique blueprint identifier.
	 * @param name        Display name.
	 * @param description Description.
	 * @param pos1        First corner position.
	 * @param pos2        Second corner position.
	 */
	public static void sendCaptureSpatialBlueprint(String id, String name, String description, net.minecraft.util.math.BlockPos pos1, net.minecraft.util.math.BlockPos pos2) {
		sendCaptureSpatialBlueprint(id, name, description, pos1, pos2, java.util.Collections.emptyMap());
	}

	/**
	 * Dispatches a {@link com.example.network.CaptureSpatialBlueprintPayload} to trigger server-side
	 * spatial area capture and dynamic blueprint compilation with custom block replacements.
	 *
	 * @param id                Unique custom blueprint identifier.
	 * @param name              Display name.
	 * @param description       Description.
	 * @param pos1              First corner position.
	 * @param pos2              Second corner position.
	 * @param blockReplacements Configured source-to-target block replacement mappings.
	 */
	public static void sendCaptureSpatialBlueprint(
		String id,
		String name,
		String description,
		net.minecraft.util.math.BlockPos pos1,
		net.minecraft.util.math.BlockPos pos2,
		java.util.Map<net.minecraft.util.Identifier, net.minecraft.util.Identifier> blockReplacements
	) {
		com.example.network.CaptureSpatialBlueprintPayload payload = new com.example.network.CaptureSpatialBlueprintPayload(
			id,
			name,
			description,
			pos1,
			pos2,
			blockReplacements
		);
		ClientPlayNetworking.send(payload);
	}

	/**
	 * Dispatches a {@link com.example.network.DeleteCustomBlueprintPayload} to remove a custom blueprint.
	 *
	 * @param blueprintId Unique blueprint identifier to delete.
	 */
	public static void sendDeleteCustomBlueprint(String blueprintId) {
		com.example.network.DeleteCustomBlueprintPayload payload = new com.example.network.DeleteCustomBlueprintPayload(blueprintId);
		ClientPlayNetworking.send(payload);
	}

	/**
	 * Dispatches a {@link com.example.network.StartMiningAreaPayload} to initiate an area dismantle session on the server.
	 *
	 * @param pos1            First corner position.
	 * @param pos2            Second corner position.
	 * @param curatedBlockIds Curated list of block identifiers to dismantle (empty = all blocks).
	 */
	public static void sendStartMiningArea(
		net.minecraft.util.math.BlockPos pos1,
		net.minecraft.util.math.BlockPos pos2,
		java.util.List<net.minecraft.util.Identifier> curatedBlockIds
	) {
		com.example.network.StartMiningAreaPayload payload = new com.example.network.StartMiningAreaPayload(pos1, pos2, curatedBlockIds);
		ClientPlayNetworking.send(payload);
	}

	/**
	 * Dispatches a {@link com.example.network.StartMiningAreaPayload} to initiate an area dismantle session on the server.
	 *
	 * @param pos1 First corner position.
	 * @param pos2 Second corner position.
	 */
	public static void sendStartMiningArea(net.minecraft.util.math.BlockPos pos1, net.minecraft.util.math.BlockPos pos2) {
		sendStartMiningArea(pos1, pos2, java.util.Collections.emptyList());
	}

	/**
	 * Dispatches a {@link com.example.network.StartBuildAreaPayload} to initiate an Area Fill / Volumetric Construction session on the server.
	 *
	 * @param pos1         First corner position.
	 * @param pos2         Second corner position.
	 * @param blockId      Selected block identifier to fill the volume with.
	 * @param facing       Horizontal or general facing direction for directional blocks.
	 * @param invertedHalf Inverted half state (Top for stairs/slabs, Bottom otherwise).
	 */
	public static void sendStartBuildArea(
		net.minecraft.util.math.BlockPos pos1,
		net.minecraft.util.math.BlockPos pos2,
		net.minecraft.util.Identifier blockId,
		net.minecraft.util.math.Direction facing,
		boolean invertedHalf
	) {
		com.example.network.StartBuildAreaPayload payload = new com.example.network.StartBuildAreaPayload(
			pos1, pos2, blockId, facing, invertedHalf
		);
		ClientPlayNetworking.send(payload);
	}

	public static void sendStartBuildArea(net.minecraft.util.math.BlockPos pos1, net.minecraft.util.math.BlockPos pos2, net.minecraft.util.Identifier blockId) {
		sendStartBuildArea(pos1, pos2, blockId, net.minecraft.util.math.Direction.NORTH, false);
	}

	/**
	 * Dispatches a {@link com.example.network.StartCustomAreaEditPayload} carrying per-voxel
	 * Place / Remove / Untouched edits from the 3D Area Mode Editor.
	 */
	public static void sendStartCustomAreaEdit(com.example.network.StartCustomAreaEditPayload payload) {
		if (payload != null) {
			ClientPlayNetworking.send(payload);
		}
	}

	public static void sendToggleProtectedStorage(net.minecraft.util.math.BlockPos pos) {
		sendToggleProtectedStorage(pos, -1);
	}

	public static void sendToggleProtectedStorage(net.minecraft.util.math.BlockPos pos, int targetModeOrdinal) {
		if (pos != null) {
			ClientPlayNetworking.send(new com.example.network.ToggleProtectedStoragePayload(pos, targetModeOrdinal));
		}
	}

	public static void sendSetStorageFilter(
		net.minecraft.util.math.BlockPos pos,
		java.util.List<net.minecraft.util.Identifier> allowedItems,
		boolean matchContents
	) {
		if (pos != null) {
			ClientPlayNetworking.send(new com.example.network.SetStorageFilterPayload(
				pos,
				allowedItems != null ? allowedItems : java.util.List.of(),
				matchContents
			));
		}
	}

	public static void sendToggleDrainStorage(net.minecraft.util.math.BlockPos pos) {
		if (pos != null) {
			ClientPlayNetworking.send(new com.example.network.ToggleDrainStoragePayload(pos));
		}
	}

	public static void sendOrganizeStorage(boolean cancelOnly) {
		ClientPlayNetworking.send(new com.example.network.OrganizeStoragePayload(cancelOnly));
	}

	public static void sendQueryOrganizeStatus() {
		net.minecraft.client.MinecraftClient mc = net.minecraft.client.MinecraftClient.getInstance();
		if (mc != null && mc.getNetworkHandler() != null) {
			ClientPlayNetworking.send(new com.example.network.QueryOrganizeStatusPayload());
		}
	}

	public static void sendManageConstructionSession(
		java.util.UUID sessionId,
		com.example.network.ManageConstructionSessionPayload.Action action
	) {
		if (sessionId != null && action != null) {
			ClientPlayNetworking.send(new com.example.network.ManageConstructionSessionPayload(sessionId, action));
		}
	}

	/**
	 * Dispatches a {@link com.example.network.RequestResourceEstimationPayload} to calculate live material delta
	 * across player inventory and nearby minion backpacks.
	 *
	 * @param blueprintId Unique blueprint identifier to calculate resource requirements for.
	 */
	public static void sendRequestResourceEstimation(String blueprintId) {
		com.example.network.RequestResourceEstimationPayload payload = new com.example.network.RequestResourceEstimationPayload(blueprintId);
		ClientPlayNetworking.send(payload);
	}

	/**
	 * Dispatches a {@link com.example.network.UpdateTargetFilterPayload} submitting the commander's minion
	 * combat target filter from the Target Filter modal.
	 *
	 * @param disabledTypes Hostile mob type ids minions must NOT attack on sight (the unchecked mobs).
	 */
	public static void sendUpdateTargetFilter(java.util.List<net.minecraft.util.Identifier> disabledTypes) {
		sendUpdateTargetFilter(disabledTypes, List.of());
	}

	public static void sendUpdateTargetFilter(
		java.util.List<net.minecraft.util.Identifier> disabledTypes,
		java.util.List<java.util.UUID> targetedPlayers
	) {
		com.example.network.UpdateTargetFilterPayload payload = new com.example.network.UpdateTargetFilterPayload(
			disabledTypes != null ? disabledTypes : List.of(),
			targetedPlayers != null ? targetedPlayers : List.of()
		);
		ClientPlayNetworking.send(payload);
	}

	/**
	 * Notifies the server whether the local player is actively customizing a Pathway route
	 * so the 90° Cone Sweep is completely suppressed on both client and server.
	 */
	public static void sendSetPathwayCustomizing(boolean customizing) {
		if (ClientPlayNetworking.canSend(com.example.network.SetPathwayCustomizingPayload.ID)) {
			ClientPlayNetworking.send(new com.example.network.SetPathwayCustomizingPayload(customizing));
		}
	}
}