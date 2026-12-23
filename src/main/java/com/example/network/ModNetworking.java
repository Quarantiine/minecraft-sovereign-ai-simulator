package com.example.network;

import com.example.ExampleMod;
import com.example.blueprint.BlueprintRegistry;
import com.example.component.CommandMode;
import com.example.component.SquadGroup;
import com.example.entity.custom.MinionEntity;
import com.example.entity.custom.MinionRole;
import com.example.item.ModItems;
import com.example.item.custom.CommandScepterItem;
import com.example.screen.MinionScreenHandler;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

/**
 * Central networking registry for Fabric C2S / S2C payloads and server receivers.
 * Handles server-side synchronization of Command Scepter configurations and directives.
 */
public class ModNetworking {

	/**
	 * Registers custom payload types for client-to-server and server-to-client networking.
	 * Must be invoked during common mod initialization.
	 */
	public static void registerC2SPayloads() {
		ExampleMod.LOGGER.info("Registering networking payloads for {}", ExampleMod.MOD_ID);
		PayloadTypeRegistry.playC2S().register(UpdateScepterPayload.ID, UpdateScepterPayload.PACKET_CODEC);
		PayloadTypeRegistry.playC2S().register(UpdateMinionConfigPayload.ID, UpdateMinionConfigPayload.PACKET_CODEC);
		PayloadTypeRegistry.playC2S().register(DismissMinionPayload.ID, DismissMinionPayload.PACKET_CODEC);
		PayloadTypeRegistry.playC2S().register(TeleportMinionPayload.ID, TeleportMinionPayload.PACKET_CODEC);
		PayloadTypeRegistry.playC2S().register(DeselectMinionsPayload.ID, DeselectMinionsPayload.PACKET_CODEC);
		PayloadTypeRegistry.playC2S().register(ExecuteDirectivePayload.ID, ExecuteDirectivePayload.PACKET_CODEC);
		PayloadTypeRegistry.playC2S().register(MassRolePayload.ID, MassRolePayload.PACKET_CODEC);
		PayloadTypeRegistry.playC2S().register(RetreatPayload.ID, RetreatPayload.PACKET_CODEC);
		PayloadTypeRegistry.playC2S().register(AnchorConstructionPayload.ID, AnchorConstructionPayload.PACKET_CODEC);
		PayloadTypeRegistry.playC2S().register(ModifyPatrolRoutePayload.ID, ModifyPatrolRoutePayload.PACKET_CODEC);
		PayloadTypeRegistry.playC2S().register(SealPatrolRoutePayload.ID, SealPatrolRoutePayload.PACKET_CODEC);
		PayloadTypeRegistry.playC2S().register(ConfigurePatrolRoutePayload.ID, ConfigurePatrolRoutePayload.PACKET_CODEC);
		PayloadTypeRegistry.playC2S().register(SetPathwayCustomizingPayload.ID, SetPathwayCustomizingPayload.PACKET_CODEC);
		PayloadTypeRegistry.playC2S().register(CreateCustomBlueprintPayload.ID, CreateCustomBlueprintPayload.PACKET_CODEC);
		PayloadTypeRegistry.playC2S().register(ChunkedBlueprintUploadPayload.ID, ChunkedBlueprintUploadPayload.PACKET_CODEC);
		PayloadTypeRegistry.playC2S().register(CaptureSpatialBlueprintPayload.ID, CaptureSpatialBlueprintPayload.PACKET_CODEC);
		PayloadTypeRegistry.playC2S().register(DeleteCustomBlueprintPayload.ID, DeleteCustomBlueprintPayload.PACKET_CODEC);
		PayloadTypeRegistry.playC2S().register(StartMiningAreaPayload.ID, StartMiningAreaPayload.PACKET_CODEC);
		PayloadTypeRegistry.playC2S().register(StartBuildAreaPayload.ID, StartBuildAreaPayload.PACKET_CODEC);
		PayloadTypeRegistry.playC2S().register(StartCustomAreaEditPayload.ID, StartCustomAreaEditPayload.PACKET_CODEC);
		PayloadTypeRegistry.playC2S().register(RequestResourceEstimationPayload.ID, RequestResourceEstimationPayload.PACKET_CODEC);
		PayloadTypeRegistry.playC2S().register(UpdateTargetFilterPayload.ID, UpdateTargetFilterPayload.PACKET_CODEC);
		PayloadTypeRegistry.playC2S().register(UpdateMinionCombatPolicyPayload.ID, UpdateMinionCombatPolicyPayload.PACKET_CODEC);
		PayloadTypeRegistry.playC2S().register(ModifyBarrierZonePayload.ID, ModifyBarrierZonePayload.PACKET_CODEC);
		PayloadTypeRegistry.playC2S().register(ToggleProtectedStoragePayload.ID, ToggleProtectedStoragePayload.PACKET_CODEC);
		PayloadTypeRegistry.playC2S().register(SetStorageFilterPayload.ID, SetStorageFilterPayload.PACKET_CODEC);
		PayloadTypeRegistry.playC2S().register(ToggleDrainStoragePayload.ID, ToggleDrainStoragePayload.PACKET_CODEC);
		PayloadTypeRegistry.playC2S().register(OrganizeStoragePayload.ID, OrganizeStoragePayload.PACKET_CODEC);
		PayloadTypeRegistry.playC2S().register(QueryOrganizeStatusPayload.ID, QueryOrganizeStatusPayload.PACKET_CODEC);
		PayloadTypeRegistry.playC2S().register(ManageConstructionSessionPayload.ID, ManageConstructionSessionPayload.PACKET_CODEC);

		// S2C Payloads for active blueprint wireframe and patrol route synchronization
		PayloadTypeRegistry.playS2C().register(SyncConstructionSessionPayload.ID, SyncConstructionSessionPayload.PACKET_CODEC);
		PayloadTypeRegistry.playS2C().register(SyncConstructionMissingPayload.ID, SyncConstructionMissingPayload.PACKET_CODEC);
		PayloadTypeRegistry.playS2C().register(SyncConstructionSessionDetailPayload.ID, SyncConstructionSessionDetailPayload.PACKET_CODEC);
		PayloadTypeRegistry.playS2C().register(EndConstructionSessionPayload.ID, EndConstructionSessionPayload.PACKET_CODEC);
		PayloadTypeRegistry.playS2C().register(SyncPatrolRoutesPayload.ID, SyncPatrolRoutesPayload.PACKET_CODEC);
		PayloadTypeRegistry.playS2C().register(SyncCustomBlueprintsPayload.ID, SyncCustomBlueprintsPayload.PACKET_CODEC);
		PayloadTypeRegistry.playS2C().register(SyncCustomBlueprintsChunkPayload.ID, SyncCustomBlueprintsChunkPayload.PACKET_CODEC);
		PayloadTypeRegistry.playS2C().register(SyncResourceEstimationPayload.ID, SyncResourceEstimationPayload.PACKET_CODEC);
		PayloadTypeRegistry.playS2C().register(SyncTargetFilterPayload.ID, SyncTargetFilterPayload.PACKET_CODEC);
		PayloadTypeRegistry.playS2C().register(SyncBarrierZonesPayload.ID, SyncBarrierZonesPayload.PACKET_CODEC);
		PayloadTypeRegistry.playS2C().register(SyncProtectedStoragePayload.ID, SyncProtectedStoragePayload.PACKET_CODEC);
		PayloadTypeRegistry.playS2C().register(SyncMatchedContainerItemsPayload.ID, SyncMatchedContainerItemsPayload.PACKET_CODEC);
		PayloadTypeRegistry.playS2C().register(SyncOrganizeStatusPayload.ID, SyncOrganizeStatusPayload.PACKET_CODEC);
		PayloadTypeRegistry.playS2C().register(SyncServerConfigPayload.ID, SyncServerConfigPayload.PACKET_CODEC);
	}

	/**
	 * Registers server-side packet receivers for scepter updates and minion directives.
	 */
	public static void registerServerReceivers() {
		ExampleMod.LOGGER.info("Registering server network packet receivers for {}", ExampleMod.MOD_ID);
		ServerPlayNetworking.registerGlobalReceiver(AnchorConstructionPayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> handleAnchorConstruction(player, payload));
		});
		ServerPlayNetworking.registerGlobalReceiver(UpdateScepterPayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> handleUpdateScepter(player, payload));
		});
		ServerPlayNetworking.registerGlobalReceiver(UpdateMinionConfigPayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> handleUpdateMinionConfig(player, payload));
		});
		ServerPlayNetworking.registerGlobalReceiver(UpdateMinionCombatPolicyPayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> handleUpdateMinionCombatPolicy(player, payload));
		});
		ServerPlayNetworking.registerGlobalReceiver(DismissMinionPayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> handleDismissMinion(player, payload));
		});
		ServerPlayNetworking.registerGlobalReceiver(TeleportMinionPayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> handleTeleportMinion(player, payload));
		});
		ServerPlayNetworking.registerGlobalReceiver(DeselectMinionsPayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> handleDeselectMinions(player, payload));
		});
		ServerPlayNetworking.registerGlobalReceiver(ExecuteDirectivePayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> handleExecuteDirective(player, payload));
		});
		ServerPlayNetworking.registerGlobalReceiver(MassRolePayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> handleMassRole(player, payload));
		});
		ServerPlayNetworking.registerGlobalReceiver(RetreatPayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> handleRetreat(player, payload));
		});
		ServerPlayNetworking.registerGlobalReceiver(ModifyPatrolRoutePayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> handleModifyPatrolRoute(player, payload));
		});
		ServerPlayNetworking.registerGlobalReceiver(SealPatrolRoutePayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> handleSealPatrolRoute(player, payload));
		});
		ServerPlayNetworking.registerGlobalReceiver(ConfigurePatrolRoutePayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> handleConfigurePatrolRoute(player, payload));
		});
		ServerPlayNetworking.registerGlobalReceiver(CreateCustomBlueprintPayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> handleCreateCustomBlueprint(player, payload));
		});
		ServerPlayNetworking.registerGlobalReceiver(ChunkedBlueprintUploadPayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> handleChunkedBlueprintUpload(player, payload));
		});
		ServerPlayNetworking.registerGlobalReceiver(CaptureSpatialBlueprintPayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> handleCaptureSpatialBlueprint(player, payload));
		});
		ServerPlayNetworking.registerGlobalReceiver(DeleteCustomBlueprintPayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> handleDeleteCustomBlueprint(player, payload));
		});
		ServerPlayNetworking.registerGlobalReceiver(StartMiningAreaPayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> handleStartMiningArea(player, payload));
		});
		ServerPlayNetworking.registerGlobalReceiver(StartBuildAreaPayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> handleStartBuildArea(player, payload));
		});
		ServerPlayNetworking.registerGlobalReceiver(StartCustomAreaEditPayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> handleStartCustomAreaEdit(player, payload));
		});
		ServerPlayNetworking.registerGlobalReceiver(RequestResourceEstimationPayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> handleRequestResourceEstimation(player, payload));
		});
		ServerPlayNetworking.registerGlobalReceiver(UpdateTargetFilterPayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> handleUpdateTargetFilter(player, payload));
		});
		ServerPlayNetworking.registerGlobalReceiver(ModifyBarrierZonePayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> handleModifyBarrierZone(player, payload));
		});
		ServerPlayNetworking.registerGlobalReceiver(ToggleProtectedStoragePayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> {
				if (player == null || payload == null || payload.pos() == null || player.isSpectator()) return;
				ServerWorld world = player.getServerWorld();
				BlockPos pos = payload.pos();
				if (!world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) return;
				if (player.squaredDistanceTo(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) > 128.0D * 128.0D) {
					return;
				}
				if (com.example.barrier.BarrierManager.getInstance().isPositionProtectedByOtherOwner(world, pos, player.getUuid())) {
					player.sendMessage(Text.literal("§c⚠ This container is inside another player's Sovereign Barrier."), true);
					return;
				}
				com.example.barrier.ProtectedStorageManager.StorageAccessMode mode =
					com.example.barrier.ProtectedStorageManager.getInstance().applyOrCycleContainerMode(world, player, pos, payload.targetModeOrdinal());
				if (mode == null) {
					player.sendMessage(Text.literal("§e⚠ Aim at a Chest, Barrel, Shulker Box, or modded storage block to change access mode."), true);
				} else if (mode == com.example.barrier.ProtectedStorageManager.StorageAccessMode.TAKE_ONLY) {
					player.sendMessage(Text.literal("§6📥 Container Take-Only — Minions may take, NEVER store [" + pos.toShortString() + "]"), true);
					world.playSound(null, pos, SoundEvents.BLOCK_IRON_TRAPDOOR_CLOSE, SoundCategory.PLAYERS, 0.8F, 1.25F);
				} else if (mode == com.example.barrier.ProtectedStorageManager.StorageAccessMode.LOCKED) {
					player.sendMessage(Text.literal("§c🔒 Container Locked — Minions will NOT touch [" + pos.toShortString() + "]"), true);
					world.playSound(null, pos, SoundEvents.BLOCK_IRON_DOOR_CLOSE, SoundCategory.PLAYERS, 0.8F, 1.4F);
				} else {
					player.sendMessage(Text.literal("§a🔓 Container Open — Minions may take & store [" + pos.toShortString() + "]"), true);
					world.playSound(null, pos, SoundEvents.BLOCK_IRON_DOOR_OPEN, SoundCategory.PLAYERS, 0.8F, 1.3F);
				}
			});
		});
		ServerPlayNetworking.registerGlobalReceiver(SetStorageFilterPayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> {
				if (player == null || payload == null || payload.pos() == null || player.isSpectator()) return;
				ServerWorld world = player.getServerWorld();
				BlockPos pos = payload.pos();
				if (!world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) return;
				if (player.squaredDistanceTo(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) > 128.0D * 128.0D) {
					return;
				}
				if (com.example.barrier.BarrierManager.getInstance().isPositionProtectedByOtherOwner(world, pos, player.getUuid())) {
					player.sendMessage(Text.literal("§c⚠ This container is inside another player's Sovereign Barrier."), true);
					return;
				}
				com.example.barrier.ProtectedStorageManager manager = com.example.barrier.ProtectedStorageManager.getInstance();
				com.example.barrier.ProtectedStorageManager.StorageAccessMode beforeMode = manager.getAccessMode(world, pos);
				if (payload.matchContents()) {
					List<net.minecraft.util.Identifier> matched = manager.readContainerContents(world, pos);
					if (matched == null) {
						player.sendMessage(Text.literal("§e⚠ Target is not a valid Chest, Barrel, Shulker Box, or modded storage block."), true);
					} else {
						ServerPlayNetworking.send(player, new SyncMatchedContainerItemsPayload(pos, matched));
						if (matched.isEmpty()) {
							world.playSound(null, pos, SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), SoundCategory.PLAYERS, 0.7F, 0.7F);
						} else {
							world.playSound(null, pos, SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), SoundCategory.PLAYERS, 0.75F, 1.35F);
						}
					}
					return;
				}
				List<net.minecraft.util.Identifier> applied = manager.setContainerItemFilter(world, player, pos, payload.allowedItems());
				if (applied == null) {
					player.sendMessage(Text.literal("§e⚠ Target is not a valid Chest, Barrel, Shulker Box, or modded storage block."), true);
				} else if (applied.isEmpty()) {
					player.sendMessage(Text.literal("§a⚙ Container Filter Cleared — Allows any item [" + pos.toShortString() + "]"), true);
					world.playSound(null, pos, SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), SoundCategory.PLAYERS, 0.75F, 1.1F);
				} else {
					com.example.barrier.ProtectedStorageManager.StorageAccessMode afterMode = manager.getAccessMode(world, pos);
					String autoOpenSuffix = (beforeMode != com.example.barrier.ProtectedStorageManager.StorageAccessMode.OPEN
						&& afterMode == com.example.barrier.ProtectedStorageManager.StorageAccessMode.OPEN)
						? " §a(Auto-Opened)"
						: "";
					player.sendMessage(Text.literal("§b⚙ Container Filter Saved: §f" + applied.size() + " §7allowed item(s)" + autoOpenSuffix + " §7[" + pos.toShortString() + "]"), true);
					world.playSound(null, pos, SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 0.9F, 1.35F);
				}
			});
		});
		ServerPlayNetworking.registerGlobalReceiver(ToggleDrainStoragePayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> {
				if (player == null || payload == null || payload.pos() == null || player.isSpectator()) return;
				ServerWorld world = player.getServerWorld();
				BlockPos pos = payload.pos();
				if (!world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) return;
				if (player.squaredDistanceTo(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) > 128.0D * 128.0D) {
					return;
				}
				if (com.example.barrier.BarrierManager.getInstance().isPositionProtectedByOtherOwner(world, pos, player.getUuid())) {
					player.sendMessage(Text.literal("§c⚠ This container is inside another player's Sovereign Barrier."), true);
					return;
				}
				com.example.barrier.ProtectedStorageManager.ToggleDrainResult res =
					com.example.barrier.ProtectedStorageManager.getInstance().toggleContainerDrain(world, player, pos);
				if (res == null) {
					player.sendMessage(Text.literal("§e⚠ Target is not a valid Chest, Barrel, or modded storage block."), true);
				} else if (!res.eligible()) {
					player.sendMessage(Text.literal("§e⚠ Drain is only available on Open, Filtered, or Take-Only chests."), true);
					world.playSound(null, pos, SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), SoundCategory.PLAYERS, 0.7F, 0.8F);
				} else if (res.enabled()) {
					player.sendMessage(Text.literal("§e🪣 Container Drain ON — Will empty during Organize [" + pos.toShortString() + "]"), true);
					world.playSound(null, pos, SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), SoundCategory.PLAYERS, 0.8F, 1.2F);
				} else {
					player.sendMessage(Text.literal("§7🪣 Container Drain OFF [" + pos.toShortString() + "]"), true);
					world.playSound(null, pos, SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), SoundCategory.PLAYERS, 0.7F, 0.9F);
				}
			});
		});
		ServerPlayNetworking.registerGlobalReceiver(OrganizeStoragePayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> {
				if (player == null || payload == null) return;
				com.example.barrier.StorageOrganizeManager.getInstance().startOrToggleOrganize(player, payload.cancelOnly());
			});
		});
		ServerPlayNetworking.registerGlobalReceiver(QueryOrganizeStatusPayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> {
				if (player == null) return;
				com.example.barrier.StorageOrganizeManager.syncStatusToPlayer(player);
			});
		});
		ServerPlayNetworking.registerGlobalReceiver(ManageConstructionSessionPayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> {
				if (player == null || payload == null) return;
				com.example.construction.ConstructionManager.getInstance().handleManageSession(player, payload);
			});
		});
		ServerPlayNetworking.registerGlobalReceiver(SetPathwayCustomizingPayload.ID, (payload, context) -> {
			ServerPlayerEntity player = context.player();
			context.server().execute(() -> {
				if (player == null || payload == null) return;
				boolean customizing = payload.customizing();
				com.example.item.custom.ScepterChargeAttackHelper.setPathwayCustomizing(player.getUuid(), customizing);
				if (customizing) {
					player.clearActiveItem();
					com.example.item.custom.ScepterChargeAttackHelper.clearSectorPreviewGlow(player.getServerWorld(), player);
				}
			});
		});
	}

	/**
	 * Handles the minion combat target filter submitted from the Target Filter modal.
	 * Sanitizes the requested disabled mob types, persists them for the commander,
	 * and echoes the accepted filter back to the client.
	 *
	 * @param player  The commanding server player.
	 * @param payload The target filter payload containing the unchecked mob types.
	 */
	private static void handleUpdateTargetFilter(ServerPlayerEntity player, UpdateTargetFilterPayload payload) {
		if (player == null || payload == null) {
			return;
		}

		com.example.targeting.MinionTargetFilterManager manager = com.example.targeting.MinionTargetFilterManager.getInstance();
		List<net.minecraft.util.Identifier> disabled = com.example.targeting.MinionTargetFilterManager.sanitize(payload.disabledTypes());
		manager.setDisabled(player.getUuid(), disabled);

		List<java.util.UUID> onlineUuids = new ArrayList<>();
		if (player.getServer() != null) {
			for (ServerPlayerEntity online : player.getServer().getPlayerManager().getPlayerList()) {
				onlineUuids.add(online.getUuid());
				manager.recordPlayerName(online.getUuid(), online.getGameProfile().getName());
			}
		}
		List<java.util.UUID> sanitizedTargets = manager.sanitizeTargetedPlayers(
			player.getUuid(),
			payload.targetedPlayers(),
			onlineUuids
		);
		manager.setTargetedPlayers(player.getUuid(), sanitizedTargets);
		com.example.targeting.MinionPvpTargetingHelper.pruneUncheckedPlayerTargetsForOwner(player.getServer(), player.getUuid());
		manager.syncToPlayer(player);

		int total = com.example.targeting.MinionTargetFilterManager.getCandidateIds().size();
		int allowed = Math.max(0, total - disabled.size());
		player.getServerWorld().playSound(
			null, player.getX(), player.getY(), player.getZ(),
			SoundEvents.BLOCK_NOTE_BLOCK_CHIME, SoundCategory.PLAYERS, 1.0F, 1.4F
		);
		String playerSuffix = sanitizedTargets.isEmpty()
			? ""
			: " §8| §c" + sanitizedTargets.size() + " player target" + (sanitizedTargets.size() == 1 ? "" : "s");
		player.sendMessage(
			Text.literal("§a✔ Minion target filter updated: §e" + allowed + "§7/§e" + total + " §7mob types allowed on sight" + playerSuffix + ".§r"),
			true
		);
	}

	/**
	 * Processes scepter updates on the main server thread.
	 * Resolves the held or inventory scepter, applies updated modes and blueprint selections,
	 * emits audio and actionbar confirmations, and optionally executes directives.
	 *
	 * @param player  The commanding server player.
	 * @param payload The incoming scepter configuration payload.
	 */
	private static void handleUpdateScepter(ServerPlayerEntity player, UpdateScepterPayload payload) {
		if (player == null || payload == null) {
			return;
		}

		// 1. Resolve scepter ItemStack from main hand, off hand, or inventory
		ItemStack scepterStack = null;
		if (player.getMainHandStack().isOf(ModItems.COMMAND_SCEPTER)) {
			scepterStack = player.getMainHandStack();
		} else if (player.getOffHandStack().isOf(ModItems.COMMAND_SCEPTER)) {
			scepterStack = player.getOffHandStack();
		} else {
			for (int i = 0; i < player.getInventory().size(); i++) {
				ItemStack stack = player.getInventory().getStack(i);
				if (stack.isOf(ModItems.COMMAND_SCEPTER)) {
					scepterStack = stack;
					break;
				}
			}
		}

		if (scepterStack == null) {
			return;
		}

		// 2. Apply updated CommandMode, active blueprint, target squad, rotation, and active patrol route channel
		CommandMode mode = payload.mode();
		String blueprintId = payload.blueprintId();
		SquadGroup targetSquad = payload.targetSquad();
		int rotation = payload.rotation();
		int activePatrolRoute = payload.activePatrolRoute();

		if (mode != null) {
			CommandScepterItem.setMode(scepterStack, mode);
		}
		if (blueprintId != null) {
			CommandScepterItem.setBlueprintId(scepterStack, blueprintId);
		}
		if (targetSquad != null) {
			CommandScepterItem.setTargetSquad(scepterStack, targetSquad);
		}
		CommandScepterItem.setRotationIndex(scepterStack, rotation);

		// Apply active patrol route channel (-1 explicitly unselects the active route)
		CommandScepterItem.setActivePatrolRoute(scepterStack, activePatrolRoute);

		// Apply target role archetype if provided in payload
		if (payload.targetRole() != null) {
			CommandScepterItem.setTargetRole(scepterStack, payload.targetRole().orElse(null));
		}

		// Apply building mode and mining mode sub-modes if provided in payload
		if (payload.buildingMode() != null && payload.buildingMode().isPresent()) {
			CommandScepterItem.setBuildingMode(scepterStack, payload.buildingMode().get());
		}
		if (payload.miningMode() != null && payload.miningMode().isPresent()) {
			CommandScepterItem.setMiningMode(scepterStack, payload.miningMode().get());
		}


		// 3. Audio & actionbar feedback
		CommandMode currentMode = CommandScepterItem.getMode(scepterStack);
		player.getServerWorld().playSound(
			null,
			player.getX(),
			player.getY(),
			player.getZ(),
			SoundEvents.BLOCK_NOTE_BLOCK_CHIME,
			SoundCategory.PLAYERS,
			1.0F,
			currentMode.getPitch()
		);

		String bpName = BlueprintRegistry.getOrDefault(CommandScepterItem.getBlueprintId(scepterStack)).getName();
		SquadGroup currentSquad = CommandScepterItem.getTargetSquad(scepterStack);
		int currentRotDeg = CommandScepterItem.getRotationIndex(scepterStack) * 90;
		MinionRole targetRole = CommandScepterItem.getTargetRole(scepterStack);
		String roleSuffix = targetRole != null ? " §7| " + targetRole.getFormattedName() : "";
		player.sendMessage(
			Text.literal("§6✦ Scepter Updated: " + currentMode.getFormattedName() + " §7| §b" + bpName + " §7(" + currentRotDeg + "°) §7| " + currentSquad.getFormattedName() + roleSuffix),
			true
		);

		// 4. Optionally execute tactical directive
		if (payload.executeDirective()) {
			CommandScepterItem.executeDirective(player, player.getServerWorld(), currentMode, currentSquad);
		}
	}

	/**
	 * Handles minion configuration updates (archetype role and squad channel) dispatched from client management screens.
	 * Verifies commanding player ownership before updating the target minion entity.
	 *
	 * @param player  The commanding server player.
	 * @param payload The update minion configuration payload.
	 */
	private static void handleUpdateMinionConfig(ServerPlayerEntity player, UpdateMinionConfigPayload payload) {
		if (player == null || payload == null) {
			return;
		}

		ServerWorld world = player.getServerWorld();
		Entity entity = world.getEntityById(payload.minionId());
		if (entity instanceof MinionEntity minion && minion.isOwner(player)) {
			if (payload.role() != null) {
				minion.setRole(payload.role());
			}
			if (payload.squad() != null) {
				minion.setSquad(payload.squad());
			}

			world.playSound(
				null,
				minion.getX(),
				minion.getY(),
				minion.getZ(),
				SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP,
				SoundCategory.NEUTRAL,
				0.6F,
				1.2F
			);

			player.sendMessage(
				Text.literal("§a✔ Minion configuration updated: " + minion.getRole().getFormattedName() + " §7| " + minion.getSquad().getFormattedName()),
				true
			);
		}
	}

	/**
	 * Handles individual minion combat policy and custom target filter updates.
	 *
	 * @param player  The commanding server player.
	 * @param payload The payload containing entity ID, combat policy, and disabled mob IDs.
	 */
	private static void handleUpdateMinionCombatPolicy(ServerPlayerEntity player, UpdateMinionCombatPolicyPayload payload) {
		if (player == null || payload == null) {
			return;
		}

		ServerWorld world = player.getServerWorld();
		Entity entity = world.getEntityById(payload.minionId());
		if (entity instanceof MinionEntity minion && minion.isOwner(player)) {
			if (payload.policy() != null) {
				minion.setCombatPolicy(payload.policy());
			}
			if (payload.disabledTargets() != null) {
				minion.setIndividualDisabledTargets(payload.disabledTargets());
			}
			if (payload.targetedPlayers() != null) {
				List<java.util.UUID> onlineUuids = new ArrayList<>();
				if (player.getServer() != null) {
					for (ServerPlayerEntity online : player.getServer().getPlayerManager().getPlayerList()) {
						onlineUuids.add(online.getUuid());
					}
				}
				List<java.util.UUID> sanitizedTargets = com.example.targeting.MinionTargetFilterManager.getInstance()
					.sanitizeTargetedPlayers(player.getUuid(), payload.targetedPlayers(), onlineUuids);
				minion.setIndividualTargetedPlayers(sanitizedTargets);
				minion.setCustomTargetsEpoch(com.example.targeting.MinionTargetFilterManager.getInstance().getEffectiveCustomClearEpoch(player.getUuid()));
			}

			world.playSound(
				null,
				minion.getX(),
				minion.getY(),
				minion.getZ(),
				SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP,
				SoundCategory.NEUTRAL,
				0.6F,
				1.4F
			);

			player.sendMessage(
				Text.literal("§a✔ Minion rules of engagement: " + minion.getCombatPolicy().getDisplayName()),
				true
			);
		}
	}

	/**
	 * Handles minion dismissal requests from client GUIs.
	 * Can dismiss an individual minion by entity ID, or all owned minions within the command radius.
	 *
	 * @param player  The commanding server player.
	 * @param payload The dismissal payload containing target minion ID or broadcast flag.
	 */
	private static void handleDismissMinion(ServerPlayerEntity player, DismissMinionPayload payload) {
		if (player == null || payload == null) {
			return;
		}

		ServerWorld world = player.getServerWorld();
		int dismissedCount = 0;

		if (payload.minionId() == DismissMinionPayload.TARGET_SELECTED) {
			// Dismiss only selected owned minions within command radius (64 blocks)
			Box searchBox = player.getBoundingBox().expand(CommandScepterItem.MINION_COMMAND_RADIUS);
			List<MinionEntity> selectedMinions = world.getEntitiesByClass(
				MinionEntity.class,
				searchBox,
				m -> m.isAlive() && m.isOwner(player) && m.isSelected()
			);

			for (MinionEntity minion : selectedMinions) {
				minion.dismiss();
				dismissedCount++;
			}

			if (player.currentScreenHandler instanceof MinionScreenHandler) {
				player.closeHandledScreen();
			}

			if (dismissedCount > 0) {
				player.sendMessage(
					Text.literal("§c✦ Dismissed " + dismissedCount + " selected minion(s).§r"),
					true
				);
			} else {
				player.sendMessage(
					Text.literal("§e⚠ No selected minions found nearby to dismiss.§r"),
					true
				);
			}
		} else if (payload.dismissAll() || payload.minionId() < 0) {
			// Dismiss all owned minions within command radius (64 blocks)
			Box searchBox = player.getBoundingBox().expand(CommandScepterItem.MINION_COMMAND_RADIUS);
			List<MinionEntity> nearbyMinions = world.getEntitiesByClass(
				MinionEntity.class,
				searchBox,
				m -> m.isAlive() && m.isOwner(player)
			);

			for (MinionEntity minion : nearbyMinions) {
				minion.dismiss();
				dismissedCount++;
			}

			if (player.currentScreenHandler instanceof MinionScreenHandler) {
				player.closeHandledScreen();
			}

			if (dismissedCount > 0) {
				player.sendMessage(
					Text.translatable("message.modid-mmcli-agent-modding.minions_dismissed", dismissedCount),
					true
				);
			} else {
				player.sendMessage(
					Text.translatable("message.modid-mmcli-agent-modding.no_minions_to_dismiss"),
					true
				);
			}
		} else {
			// Dismiss single minion by entity ID
			Entity entity = world.getEntityById(payload.minionId());
			if (entity instanceof MinionEntity minion && minion.isOwner(player)) {
				minion.dismiss();
				if (player.currentScreenHandler instanceof MinionScreenHandler handler && handler.getMinionId() == payload.minionId()) {
					player.closeHandledScreen();
				}
				player.sendMessage(
					Text.translatable("message.modid-mmcli-agent-modding.minion_dismissed"),
					true
				);
			}
		}
	}

	/**
	 * Handles minion teleportation requests from client GUIs.
	 * Can teleport an individual minion by entity ID, or all owned minions within the command radius.
	 * Safe landing checks, particle effects, and audio are executed on the minion thralls.
	 *
	 * @param player  The commanding server player.
	 * @param payload The teleport payload containing target minion ID or broadcast flag.
	 */
	private static void handleTeleportMinion(ServerPlayerEntity player, TeleportMinionPayload payload) {
		if (player == null || payload == null) {
			return;
		}

		ServerWorld world = player.getServerWorld();
		int teleportedCount = 0;

		if (payload.teleportAll() || payload.minionId() < 0) {
			// Teleport selected owned minions within command radius (64 blocks) in current dimension
			Box searchBox = player.getBoundingBox().expand(CommandScepterItem.MINION_COMMAND_RADIUS);
			List<MinionEntity> nearbyMinions = world.getEntitiesByClass(
				MinionEntity.class,
				searchBox,
				m -> m.isAlive() && m.isOwner(player) && m.isSelected()
			);

			int recallTotal = Math.max(1, nearbyMinions.size());
			for (int i = 0; i < nearbyMinions.size(); i++) {
				MinionEntity minion = nearbyMinions.get(i);
				MinionEntity moved;
				MinionEntity.beginExactRecall(i, recallTotal);
				try {
					moved = minion.teleportToPlayerAndResolve(player);
				} finally {
					MinionEntity.clearExactRecall();
				}
				if (moved != null) {
					moved.setSitting(false);
					moved.setGuardAnchorPos(null);
					moved.setSelected(true);
					teleportedCount++;
				}
			}

			// Flush any deferred cross-dimension followers (e.g. player previously arrived over lava/void)
			teleportedCount += com.example.entity.custom.MinionDimensionFollowHelper.flushPendingForPlayer(player, true);

			// Also pull any selected owned minions currently loaded in other dimensions
			if (player.getServer() != null) {
				for (ServerWorld otherWorld : player.getServer().getWorlds()) {
					if (otherWorld == null || otherWorld.getRegistryKey().equals(world.getRegistryKey())) {
						continue;
					}
					List<? extends MinionEntity> crossWorldSelected = otherWorld.getEntitiesByType(
						com.example.entity.ModEntities.MINION,
						m -> m.isAlive() && m.isOwner(player) && m.isSelected()
					);
					for (int i = 0; i < crossWorldSelected.size(); i++) {
						MinionEntity minion = crossWorldSelected.get(i);
						MinionEntity moved;
						MinionEntity.beginExactRecall(i, Math.max(1, crossWorldSelected.size()));
						try {
							moved = minion.teleportToPlayerAndResolve(player);
						} finally {
							MinionEntity.clearExactRecall();
						}
						if (moved != null) {
							moved.setSitting(false);
							moved.setGuardAnchorPos(null);
							moved.setSelected(true);
							teleportedCount++;
						}
					}
				}
			}

			if (teleportedCount > 0) {
				player.sendMessage(
					Text.translatable("message.modid-mmcli-agent-modding.minions_teleported", teleportedCount),
					true
				);
			} else {
				player.sendMessage(
					Text.translatable("message.modid-mmcli-agent-modding.no_selected_minions_to_teleport"),
					true
				);
			}
		} else {
			// Teleport single minion by entity ID (current dimension first, then other loaded dimensions)
			Entity entity = world.getEntityById(payload.minionId());
			if (entity == null && player.getServer() != null) {
				for (ServerWorld otherWorld : player.getServer().getWorlds()) {
					if (otherWorld == null || otherWorld.getRegistryKey().equals(world.getRegistryKey())) {
						continue;
					}
					entity = otherWorld.getEntityById(payload.minionId());
					if (entity != null) {
						break;
					}
				}
			}
			if (entity instanceof MinionEntity minion && minion.isOwner(player)) {
				MinionEntity moved;
				MinionEntity.beginExactRecall(0, 1);
				try {
					moved = minion.teleportToPlayerAndResolve(player);
				} finally {
					MinionEntity.clearExactRecall();
				}
				if (moved != null) {
					moved.setSitting(false);
					moved.setGuardAnchorPos(null);
					moved.setSelected(true);
					player.sendMessage(
						Text.translatable("message.modid-mmcli-agent-modding.minion_teleported"),
						true
					);
				}
			}
		}
	}

	/**
	 * Handles minion deselection requests from client GUIs and shortcuts.
	 * Deselects all owned minions or a specific minion, anchoring them at their posts without sitting.
	 *
	 * @param player  The commanding server player.
	 * @param payload The deselection payload.
	 */
	private static void handleDeselectMinions(ServerPlayerEntity player, DeselectMinionsPayload payload) {
		if (player == null || payload == null) {
			return;
		}

		ServerWorld world = player.getServerWorld();
		if (payload.deselectAll() || payload.minionId() < 0) {
			CommandScepterItem.deselectAllMinions(player, world);
		} else {
			Entity entity = world.getEntityById(payload.minionId());
			if (entity instanceof MinionEntity minion && minion.isOwner(player)) {
				CommandScepterItem.toggleMinionSelection(player, minion);
			}
		}
	}

	/**
	 * Executes a {@code Cmd/Ctrl + Right-Click} directive broadcast from client for held
	 * {@link CommandMode#FOLLOW} or {@link CommandMode#STAY} scepter modes regardless of target/sky visibility.
	 */
	private static void handleExecuteDirective(ServerPlayerEntity player, ExecuteDirectivePayload payload) {
		if (player == null || payload == null || player.isSpectator()) {
			return;
		}
		ItemStack scepterStack = CommandScepterItem.getHeldScepter(player);
		if (scepterStack.isEmpty()) {
			return;
		}
		CommandMode authoritativeMode = CommandScepterItem.getMode(scepterStack);
		if (!com.example.item.custom.ScepterCommandDirectiveHelper.isDirectiveModifierMode(authoritativeMode)) {
			return;
		}
		SquadGroup authoritativeSquad = CommandScepterItem.getTargetSquad(scepterStack);
		CommandScepterItem.executeDirective(player, player.getServerWorld(), authoritativeMode, authoritativeSquad);
	}

	/**
	 * Handles mass role archetype assignments dispatched from the Command Hub GUI.
	 * Updates the archetype role for all selected minions or all minions in the specified squad.
	 *
	 * @param player  The commanding server player.
	 * @param payload The mass role payload containing the target role and squad channel.
	 */
	private static void handleMassRole(ServerPlayerEntity player, MassRolePayload payload) {
		if (player == null || payload == null || payload.role() == null) {
			return;
		}

		ServerWorld world = player.getServerWorld();
		SquadGroup targetSquad = payload.squad() != null ? payload.squad() : SquadGroup.ALL;
		Box searchBox = player.getBoundingBox().expand(CommandScepterItem.MINION_COMMAND_RADIUS);

		// 1. Look for actively selected minions matching the squad filter
		List<MinionEntity> targets = world.getEntitiesByClass(
			MinionEntity.class,
			searchBox,
			m -> m.isAlive() && m.isOwner(player) && m.isSelected() && targetSquad.matches(m.getSquad())
		);

		// 2. If none selected, fallback to all owned minions matching the squad filter
		if (targets.isEmpty()) {
			targets = world.getEntitiesByClass(
				MinionEntity.class,
				searchBox,
				m -> m.isAlive() && m.isOwner(player) && targetSquad.matches(m.getSquad())
			);
		}

		if (targets.isEmpty()) {
			world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLOCK_DISPENSER_FAIL, SoundCategory.PLAYERS, 0.8F, 1.2F);
			player.sendMessage(Text.literal("§e✦ No minions found matching squad " + targetSquad.getFormattedName() + "!§r"), true);
			return;
		}

		MinionRole newRole = payload.role();
		for (MinionEntity minion : targets) {
			minion.setRole(newRole);
			minion.autoEquipFromInventory();
			world.spawnParticles(ParticleTypes.HAPPY_VILLAGER, minion.getX(), minion.getY() + 1.0D, minion.getZ(), 4, 0.2, 0.2, 0.2, 0.05);
		}

		world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENTITY_PLAYER_LEVELUP, SoundCategory.PLAYERS, 0.8F, 1.3F);
		player.sendMessage(
			Text.literal("§6✦ Mass Assignment: Assigned §l" + newRole.getColorCode() + newRole.getDisplayName() + " §6to " + targets.size() + " minion(s)!§r"),
			true
		);
	}

	/**
	 * Handles tactical retreat/regroup dispatched when player presses Keybind 'R'.
	 *
	 * @param player  The commanding server player.
	 * @param payload The retreat payload containing target squad channel.
	 */
	private static void handleRetreat(ServerPlayerEntity player, RetreatPayload payload) {
		if (player == null || payload == null) {
			return;
		}
		CommandScepterItem.executeRetreat(player, player.getServerWorld(), payload.targetSquad(), payload.isEmergencyCitadelCall());
	}

	/**
	 * Handles long-range or tactical build anchor construction and dismantle directives dispatched from the client.
	 *
	 * @param player  The commanding server player.
	 * @param payload The anchor construction payload.
	 */
	private static void handleAnchorConstruction(ServerPlayerEntity player, AnchorConstructionPayload payload) {
		if (player == null || payload == null) {
			return;
		}

		ItemStack scepterStack = CommandScepterItem.getHeldScepter(player);
		if (scepterStack.isEmpty()) {
			return;
		}

		if (player.getItemCooldownManager().isCoolingDown(scepterStack.getItem())) {
			return;
		}

		// Security: verify within reasonable tactical command range (128 blocks)
		net.minecraft.util.math.BlockPos clickedPos = payload.clickedPos();
		if (player.squaredDistanceTo(clickedPos.toCenterPos()) > 128.0D * 128.0D) {
			return;
		}

		ServerWorld world = player.getServerWorld();
		if (clickedPos.getY() < world.getBottomY() || clickedPos.getY() >= world.getTopY()) {
			return;
		}
		CommandMode mode = CommandScepterItem.getMode(scepterStack);
		if (mode == CommandMode.BUILD) {
			if (CommandScepterItem.getBuildingMode(scepterStack) == com.example.component.BuildingMode.BLUEPRINT) {
				CommandScepterItem.executeBuildPlacement(
					world,
					player,
					scepterStack,
					clickedPos,
					payload.side(),
					payload.isDismantle(),
					payload.exactAnchor()
				);
			}
		} else if (mode == CommandMode.MINE) {
			if (CommandScepterItem.getMiningMode(scepterStack) == com.example.component.MiningMode.DIRECT) {
				CommandScepterItem.executeMinePlacement(world, player, scepterStack, clickedPos);
			}
		}
	}

	/**
	 * Handles C2S customizable patrol route configuration (saving name/hex color or deleting).
	 */
	private static void handleConfigurePatrolRoute(ServerPlayerEntity player, ConfigurePatrolRoutePayload payload) {
		if (player == null || payload == null) return;
		ServerWorld world = player.getServerWorld();

		if (payload.action() == ConfigurePatrolRoutePayload.Action.DELETE) {
			boolean deleted = com.example.patrol.PatrolRouteManager.getInstance().deleteRoute(
				player.getUuid(), payload.routeId(), world, player
			);
			if (deleted) {
				player.sendMessage(Text.literal("§c✦ Deleted Patrol Route: §f" + payload.name() + "§r"), true);
			}
		} else {
			com.example.patrol.PatrolRoute existing = com.example.patrol.PatrolRouteManager.getInstance().getRoute(player.getUuid(), payload.routeId());
			List<BlockPos> waypoints = existing != null ? existing.waypoints() : new ArrayList<>();
			com.example.patrol.PatrolRoute updated = new com.example.patrol.PatrolRoute(
				payload.routeId(),
				payload.name(),
				payload.colorRgb(),
				waypoints,
				payload.patrolMode() != null ? payload.patrolMode() : (existing != null ? existing.patrolMode() : com.example.patrol.PatrolRoute.PatrolMode.PING_PONG)
			);
			com.example.patrol.PatrolRouteManager.getInstance().setRoute(player.getUuid(), updated);
			com.example.patrol.PatrolRouteManager.getInstance().syncToPlayer(player);
			player.sendMessage(Text.literal("§6✦ Configured Patrol Route: §f" + updated.name() + " §8[" + com.example.patrol.PatrolRoute.toHexCode(updated.colorRgb()) + "]§r"), true);
		}
	}

	/**
	 * Handles C2S patrol route modifications and minion escort/patrol assignments.
	 */
	private static void handleModifyPatrolRoute(ServerPlayerEntity player, ModifyPatrolRoutePayload payload) {
		if (player == null || payload == null) return;
		ServerWorld world = player.getServerWorld();

		switch (payload.action()) {
			case ADD_WAYPOINT -> {
				com.example.patrol.PatrolRoute updated = com.example.patrol.PatrolRouteManager.getInstance().addWaypoint(
					player.getUuid(), payload.routeId(), payload.pos()
				);
				if (updated != null) {
					com.example.patrol.PatrolRouteManager.getInstance().syncToPlayer(player);
					player.sendMessage(Text.literal("§6✦ Added Waypoint §e#" + updated.waypoints().size() + " §6to " + updated.getFormattedName()), true);
				}
			}
			case REMOVE_WAYPOINT -> {
				com.example.patrol.PatrolRoute updated = com.example.patrol.PatrolRouteManager.getInstance().removeWaypoint(
					player.getUuid(), payload.routeId(), payload.pos()
				);
				if (updated != null) {
					com.example.patrol.PatrolRouteManager.getInstance().syncToPlayer(player);
					if (updated.waypoints().isEmpty()) {
						List<MinionEntity> routeMinions = world.getEntitiesByClass(
							MinionEntity.class,
							player.getBoundingBox().expand(256.0D),
							m -> m.isAlive() && m.isOwner(player) && m.getPatrolRouteId() == payload.routeId()
						);
						for (MinionEntity m : routeMinions) {
							m.setPatrolRouteId(-1);
							m.getNavigation().stop();
						}
					}
					player.sendMessage(Text.literal("§c✦ Removed Waypoint from " + updated.getFormattedName()), true);
				}
			}
			case CLEAR_ROUTE -> {
				com.example.patrol.PatrolRoute updated = com.example.patrol.PatrolRouteManager.getInstance().clearRoute(
					player.getUuid(), payload.routeId()
				);
				if (updated != null) {
					com.example.patrol.PatrolRouteManager.getInstance().syncToPlayer(player);
					List<MinionEntity> routeMinions = world.getEntitiesByClass(
						MinionEntity.class,
						player.getBoundingBox().expand(256.0D),
						m -> m.isAlive() && m.isOwner(player) && m.getPatrolRouteId() == payload.routeId()
					);
					for (MinionEntity m : routeMinions) {
						m.setPatrolRouteId(-1);
						m.getNavigation().stop();
					}
					player.sendMessage(Text.literal("§c✦ Cleared all waypoints for " + updated.getFormattedName()), true);
				}
			}
			case ASSIGN_MINION -> {
				Entity entity = world.getEntityById(payload.minionId());
				if (entity instanceof MinionEntity minion && minion.isOwner(player)) {
					if (minion.getPatrolRouteId() == payload.routeId()) {
						minion.setPatrolRouteId(-1);
						minion.setSelected(false);
						minion.getNavigation().stop();
						player.sendMessage(Text.literal("§e✦ " + minion.getRole().getDisplayName() + " removed from patrol duty."), true);
					} else {
						com.example.patrol.PatrolRoute route = com.example.patrol.PatrolRouteManager.getInstance().getRoute(player.getUuid(), payload.routeId());
						if (route == null || route.waypoints().isEmpty()) {
							player.sendMessage(Text.literal("§c⚠ Cannot assign to " + (route != null ? route.getFormattedName() : "Route") + " — no waypoints set! Place waypoints first."), true);
							return;
						}
						minion.setPatrolRouteId(payload.routeId());
						minion.setCurrentWaypointIndex(0);
						minion.clearLeader();
						minion.setSitting(false);
						minion.setGuardAnchorPos(null);
						minion.setSelected(false);
						minion.getNavigation().stop();
						player.sendMessage(Text.literal("§a✦ Assigned " + minion.getRole().getDisplayName() + " to " + route.getFormattedName() + " (" + route.waypoints().size() + " waypoints)!"), true);
					}
				}
			}
			case SET_ESCORT -> {
				Entity followerEntity = world.getEntityById(payload.minionId());
				Entity leaderEntity = world.getEntityById(payload.targetMinionId());
				if (followerEntity instanceof MinionEntity follower && follower.isOwner(player)
					&& leaderEntity instanceof MinionEntity leader && leader.isOwner(player)) {
					if (follower.equals(leader) || follower.getUuid().equals(leader.getUuid())) {
						return; // Minion cannot escort itself
					}
					// Break reciprocal circular escort loop if leader was escorting follower
					if (leader.getLeaderMinionUuid() != null && leader.getLeaderMinionUuid().equals(follower.getUuid())) {
						leader.clearLeader();
					}
					follower.setLeaderMinionUuid(leader.getUuid());
					follower.setSelected(false);
					follower.setPatrolRouteId(-1); // Follows leader's patrol or movements
					follower.setSitting(false);
					follower.setGuardAnchorPos(null);
					follower.getNavigation().stop();
					world.spawnParticles(
						ParticleTypes.HAPPY_VILLAGER,
						follower.getX(), follower.getY() + 1.2D, follower.getZ(),
						10, 0.3D, 0.3D, 0.3D, 0.1D
					);
					world.playSound(
						null, player.getX(), player.getY(), player.getZ(),
						SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), SoundCategory.PLAYERS, 1.8F, 1.4F
					);
					world.playSound(
						null, player.getX(), player.getY(), player.getZ(),
						SoundEvents.BLOCK_AMETHYST_BLOCK_RESONATE, SoundCategory.PLAYERS, 1.8F, 1.2F
					);
					world.playSound(
						null, follower.getX(), follower.getY(), follower.getZ(),
						SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 1.8F, 1.4F
					);
					player.sendMessage(Text.literal("§a✦ " + follower.getRole().getDisplayName() + " is now escorting " + leader.getRole().getDisplayName() + "! (Deselected from you)§r"), true);
				}
			}
			case CLEAR_ESCORT -> {
				Entity followerEntity = world.getEntityById(payload.minionId());
				if (followerEntity instanceof MinionEntity follower && follower.isOwner(player)) {
					follower.clearLeader();
					follower.setSelected(true);
					player.sendMessage(Text.literal("§e✦ Escort cleared; minion follows master."), true);
				}
			}
			case TOGGLE_PATROL_MODE -> {
				com.example.patrol.PatrolRoute updated = com.example.patrol.PatrolRouteManager.getInstance().togglePatrolMode(
					player.getUuid(), payload.routeId()
				);
				if (updated != null) {
					com.example.patrol.PatrolRouteManager.getInstance().syncToPlayer(player);
					player.sendMessage(Text.literal("§6✦ Set " + updated.getFormattedName() + " to §b" + updated.patrolMode().getFormattedLabel()), true);
				}
			}
			case MOVE_WAYPOINT -> {
				if (payload.pos() != null) {
					int wpIndex = payload.minionId();
					com.example.patrol.PatrolRoute moved = com.example.patrol.PatrolRouteManager.getInstance().moveWaypoint(
						player.getUuid(), payload.routeId(), wpIndex, payload.pos()
					);
					if (moved != null) {
						com.example.patrol.PatrolRouteManager.getInstance().syncToPlayer(player);
						world.playSound(null, payload.pos().getX(), payload.pos().getY(), payload.pos().getZ(),
							SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 1.1F, 1.25F);
						world.spawnParticles(ParticleTypes.ENCHANT, payload.pos().getX() + 0.5D, payload.pos().getY() + 1.0D, payload.pos().getZ() + 0.5D, 10, 0.2D, 0.2D, 0.2D, 0.08D);
						player.sendMessage(Text.literal("§6✦ Moved " + moved.getFormattedName() + " Waypoint #" + (wpIndex + 1) + " to [" + payload.pos().toShortString() + "]"), true);
					}
				}
			}
		}
	}

	private static void handleSealPatrolRoute(ServerPlayerEntity player, SealPatrolRoutePayload payload) {
		if (player == null || payload == null) return;
		ServerWorld world = player.getServerWorld();
		com.example.patrol.PatrolRoute saved = com.example.patrol.PatrolRouteManager.getInstance().setRouteWaypoints(
			player.getUuid(),
			payload.routeId(),
			payload.name(),
			payload.colorRgb(),
			payload.patrolMode(),
			payload.waypoints(),
			payload.createNew(),
			world
		);
		if (saved != null) {
			ItemStack held = CommandScepterItem.getHeldScepter(player);
			if (!held.isEmpty()) {
				CommandScepterItem.setActivePatrolRoute(held, saved.routeId());
			}
			com.example.patrol.PatrolRouteManager.getInstance().syncToPlayer(player);
			world.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.BLOCK_BEACON_ACTIVATE, SoundCategory.PLAYERS, 1.1F, 1.45F);
			for (BlockPos p : saved.waypoints()) {
				world.spawnParticles(ParticleTypes.TOTEM_OF_UNDYING, p.getX() + 0.5D, p.getY() + 1.0D, p.getZ() + 0.5D, 6, 0.2D, 0.2D, 0.2D, 0.05D);
			}
			player.sendMessage(
				Text.literal("§6✦ " + saved.getFormattedName() + " Sealed! (" + saved.waypoints().size() + " waypoints, " + saved.patrolMode().getFormattedLabel() + ")§r"),
				true
			);
		}
	}

	/**
	 * Handles C2S creation and saving of custom player-designed voxel blueprints.
	 *
	 * @param player  The commanding server player.
	 * @param payload The blueprint creation payload.
	 */
	private static final BlueprintChunkReassembler CHUNK_REASSEMBLER = new BlueprintChunkReassembler();
	private static final java.util.Map<java.util.UUID, Long> LAST_MARKETPLACE_IMPORT_MS = new java.util.concurrent.ConcurrentHashMap<>();
	private static final java.util.Map<java.util.UUID, Long> LAST_CUSTOM_UPLOAD_MS = new java.util.concurrent.ConcurrentHashMap<>();
	private static final long NON_ADMIN_CUSTOM_UPLOAD_COOLDOWN_MS = 2_000L;
	private static final int MAX_SERVER_CUSTOM_BLUEPRINTS_FOR_NON_ADMIN = 500;

	public static boolean canDeleteServerBlueprint(ServerPlayerEntity player) {
		if (player == null || player.getServer() == null) {
			return false;
		}
		return player.getServer().isHost(player.getGameProfile())
			|| com.example.config.SovereignPermissions.isAdmin(player);
	}

	public static void onPlayerDisconnect(java.util.UUID playerUuid) {
		if (playerUuid != null) {
			CHUNK_REASSEMBLER.clearPlayer(playerUuid);
			LAST_MARKETPLACE_IMPORT_MS.remove(playerUuid);
			LAST_CUSTOM_UPLOAD_MS.remove(playerUuid);
			com.example.item.custom.ScepterChargeAttackHelper.clearPathwayCustomizing(playerUuid);
		}
	}

	public static void onServerStopping() {
		CHUNK_REASSEMBLER.clearAll();
		LAST_MARKETPLACE_IMPORT_MS.clear();
		LAST_CUSTOM_UPLOAD_MS.clear();
		com.example.item.custom.ScepterChargeAttackHelper.clearAllPathwayCustomizing();
	}

	private static void rejectCustomBlueprint(ServerPlayerEntity player, String message) {
		player.sendMessage(Text.literal(message), true);
		// Reconcile client catalog with authoritative server state so no ghost blueprint lingers on rejection
		com.example.blueprint.CustomBlueprintManager.getInstance().syncToPlayer(player);
	}

	private static void handleChunkedBlueprintUpload(ServerPlayerEntity player, ChunkedBlueprintUploadPayload payload) {
		if (player == null || payload == null) return;
		BlueprintChunkReassembler.AcceptResult res = CHUNK_REASSEMBLER.acceptChunk(player.getUuid(), payload);
		if (res.status() == BlueprintChunkReassembler.Status.REJECTED) {
			String err = res.errorMessage() != null ? res.errorMessage() : "Invalid blueprint upload.";
			rejectCustomBlueprint(player, "§c⚠ Blueprint upload failed: " + err);
			return;
		}
		if (res.status() == BlueprintChunkReassembler.Status.COMPLETED && res.completed() != null) {
			handleVerifiedCustomBlueprint(player, res.completed().blueprint(), res.completed().marketplaceImport());
		}
	}

	private static void handleCreateCustomBlueprint(ServerPlayerEntity player, CreateCustomBlueprintPayload payload) {
		if (player == null || payload == null) return;
		if (payload.id() == null || payload.id().isBlank() || payload.name() == null || payload.name().isBlank()) {
			player.sendMessage(Text.literal("§c⚠ Invalid blueprint metadata: ID and Name are required."), true);
			return;
		}
		if (payload.blocks() != null && payload.blocks().size() > com.example.marketplace.MarketplaceConfig.MAX_BLOCKS) {
			player.sendMessage(Text.literal("§c⚠ Blueprint rejected: exceeds maximum " + com.example.marketplace.MarketplaceConfig.MAX_BLOCKS + " block safety limit."), true);
			return;
		}

		List<com.example.blueprint.BlueprintBlock> safeBlocks = new ArrayList<>();
		if (payload.blocks() != null) {
			for (com.example.blueprint.BlueprintBlock block : payload.blocks()) {
				if (block == null || block.state() == null || block.state().isAir()) continue;
				if (!com.example.blueprint.BlueprintBlock.isSurvivalPlaceableBlock(block.state().getBlock())) continue;
				safeBlocks.add(block);
			}
		}
		if (safeBlocks.isEmpty()) {
			rejectCustomBlueprint(player, "§c⚠ Blueprint rejected: no valid survival-placeable blocks found.");
			return;
		}

		com.example.network.CreateCustomBlueprintPayload sanitizedPayload = new com.example.network.CreateCustomBlueprintPayload(
			payload.id(),
			payload.name(),
			payload.description(),
			safeBlocks
		);
		com.example.blueprint.StructureBlueprint blueprint = sanitizedPayload.toStructureBlueprint();
		boolean isMarketplaceImport = payload.id().trim().toLowerCase(java.util.Locale.ROOT).startsWith("sbm_");
		handleVerifiedCustomBlueprint(player, blueprint, isMarketplaceImport);
	}

	private static void handleVerifiedCustomBlueprint(
		ServerPlayerEntity player,
		com.example.blueprint.StructureBlueprint blueprint,
		boolean marketplaceImport
	) {
		if (player == null || blueprint == null) return;
		if (blueprint.getId() == null || blueprint.getId().isBlank() || blueprint.getName() == null || blueprint.getName().isBlank()) {
			rejectCustomBlueprint(player, "§c⚠ Invalid blueprint metadata: ID and Name are required.");
			return;
		}
		if (blueprint.getBlockCount() > com.example.marketplace.MarketplaceConfig.MAX_BLOCKS) {
			rejectCustomBlueprint(player, "§c⚠ Blueprint rejected: exceeds maximum " + com.example.marketplace.MarketplaceConfig.MAX_BLOCKS + " block safety limit.");
			return;
		}

		if (marketplaceImport) {
			// Prevent duplicate spam-imports of the exact same Marketplace blueprint ID or exact block contentHash
			com.example.blueprint.StructureBlueprint existingImport =
				com.example.blueprint.CustomBlueprintManager.getInstance().getCustomBlueprint(blueprint.getId());
			if (existingImport == null) {
				String incomingHash = com.example.marketplace.BlueprintJsonCodec.computeContentHashSafe(blueprint);
				if (!incomingHash.isBlank()) {
					for (com.example.blueprint.StructureBlueprint existing : com.example.blueprint.CustomBlueprintManager.getInstance().getAllCustomBlueprints()) {
						if (existing != null && incomingHash.equals(com.example.marketplace.BlueprintJsonCodec.computeContentHashSafe(existing))) {
							existingImport = existing;
							break;
						}
					}
				}
			}
			if (existingImport != null) {
				net.minecraft.item.ItemStack mh = player.getMainHandStack();
				if (mh.getItem() instanceof com.example.item.custom.CommandScepterItem) {
					com.example.item.custom.CommandScepterItem.setBlueprintId(mh, existingImport.getId());
				} else {
					net.minecraft.item.ItemStack oh = player.getOffHandStack();
					if (oh.getItem() instanceof com.example.item.custom.CommandScepterItem) {
						com.example.item.custom.CommandScepterItem.setBlueprintId(oh, existingImport.getId());
					}
				}
				rejectCustomBlueprint(player, "§eℹ This Marketplace blueprint is already in your world catalog.");
				return;
			}
			com.example.marketplace.MarketplaceServerConfig serverCfg = com.example.marketplace.MarketplaceServerConfig.getInstance();
			if (!serverCfg.isAllowCloudMarketplaceImports()) {
				rejectCustomBlueprint(player, "§c⚠ Marketplace blueprint imports are disabled by this server's configuration.");
				return;
			}
			if (blueprint.getBlockCount() > serverCfg.getMaxServerImportBlocks()) {
				rejectCustomBlueprint(
					player,
					"§c⚠ Blueprint rejected: exceeds server import limit (" + serverCfg.getMaxServerImportBlocks() + " blocks)."
				);
				return;
			}
			int cooldownSec = serverCfg.getImportCooldownSeconds();
			if (cooldownSec > 0) {
				long now = System.currentTimeMillis();
				Long prev = LAST_MARKETPLACE_IMPORT_MS.get(player.getUuid());
				if (prev != null) {
					long elapsedMs = now - prev;
					long requiredMs = cooldownSec * 1000L;
					if (elapsedMs < requiredMs) {
						long remainingSec = Math.max(1L, (requiredMs - elapsedMs + 999L) / 1000L);
						rejectCustomBlueprint(
							player,
							"§c⚠ Please wait " + remainingSec + "s before importing another Marketplace blueprint."
						);
						return;
					}
				}
				LAST_MARKETPLACE_IMPORT_MS.put(player.getUuid(), now);
			}
		} else if (!canDeleteServerBlueprint(player)) {
			long now = System.currentTimeMillis();
			Long prevUpload = LAST_CUSTOM_UPLOAD_MS.get(player.getUuid());
			if (prevUpload != null && (now - prevUpload) < NON_ADMIN_CUSTOM_UPLOAD_COOLDOWN_MS) {
				rejectCustomBlueprint(player, "§c⚠ Please wait a moment before saving another custom blueprint.");
				return;
			}
			com.example.blueprint.CustomBlueprintManager mgr = com.example.blueprint.CustomBlueprintManager.getInstance();
			if (mgr.getCustomBlueprint(blueprint.getId()) == null
				&& mgr.getAllCustomBlueprints().size() >= MAX_SERVER_CUSTOM_BLUEPRINTS_FOR_NON_ADMIN) {
				rejectCustomBlueprint(player, "§c⚠ Server custom blueprint catalog limit reached (" + MAX_SERVER_CUSTOM_BLUEPRINTS_FOR_NON_ADMIN + "). Ask an admin to clean up old builds.");
				return;
			}
			LAST_CUSTOM_UPLOAD_MS.put(player.getUuid(), now);
		}

		net.minecraft.util.math.BlockBox box = blueprint.getBoundingBox();
		if (box != null && (box.getBlockCountX() > com.example.marketplace.MarketplaceConfig.MAX_DIM
			|| box.getBlockCountY() > com.example.marketplace.MarketplaceConfig.MAX_HEIGHT
			|| box.getBlockCountZ() > com.example.marketplace.MarketplaceConfig.MAX_DIM)) {
			rejectCustomBlueprint(player, "§c⚠ Blueprint rejected: dimensions exceed 64×96×64 safety limit.");
			return;
		}

		com.example.blueprint.CustomBlueprintManager.getInstance().saveBlueprint(player.getServer(), blueprint);

		net.minecraft.item.ItemStack mainHand = player.getMainHandStack();
		if (mainHand.getItem() instanceof com.example.item.custom.CommandScepterItem) {
			com.example.item.custom.CommandScepterItem.setBlueprintId(mainHand, blueprint.getId());
		} else {
			net.minecraft.item.ItemStack offHand = player.getOffHandStack();
			if (offHand.getItem() instanceof com.example.item.custom.CommandScepterItem) {
				com.example.item.custom.CommandScepterItem.setBlueprintId(offHand, blueprint.getId());
			}
		}

		worldSoundAndMessage(player, blueprint);
	}

	private static void worldSoundAndMessage(ServerPlayerEntity player, com.example.blueprint.StructureBlueprint blueprint) {
		player.getServerWorld().playSound(
			null, player.getX(), player.getY(), player.getZ(),
			SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 1.2F, 1.3F
		);
		player.getServerWorld().playSound(
			null, player.getX(), player.getY(), player.getZ(),
			SoundEvents.BLOCK_ENCHANTMENT_TABLE_USE, SoundCategory.PLAYERS, 0.8F, 1.1F
		);
		if (blueprint.getBlockCount() == 0) {
			player.sendMessage(
				Text.literal("§e⚠ Saved Custom Blueprint: §b" + blueprint.getName() + " §e(0 structure blocks captured - region was all air)§r"),
				true
			);
		} else {
			player.sendMessage(
				Text.literal("§6✦ Saved Custom Blueprint: §b" + blueprint.getName() + " §7(" + blueprint.getBlockCount() + " blocks)§r"),
				true
			);
		}
	}

	/**
	 * Handles C2S spatial area capture requests in DESIGN mode.
	 * Samples blocks within the bounding volume [pos1, pos2], normalizes coordinates
	 * relative to the base origin, compiles a StructureBlueprint, and saves to CustomBlueprintManager.
	 *
	 * @param player  The commanding server player.
	 * @param payload The spatial capture payload containing corner positions and metadata.
	 */
	private static void handleCaptureSpatialBlueprint(ServerPlayerEntity player, CaptureSpatialBlueprintPayload payload) {
		if (player == null || payload == null || payload.pos1() == null || payload.pos2() == null) {
			return;
		}

		ServerWorld world = player.getServerWorld();
		net.minecraft.util.math.BlockPos pos1 = payload.pos1();
		net.minecraft.util.math.BlockPos pos2 = payload.pos2();

		// Security: verify player is reasonably close to the captured bounds (within 128 blocks)
		double distSq1 = player.squaredDistanceTo(pos1.toCenterPos());
		double distSq2 = player.squaredDistanceTo(pos2.toCenterPos());
		if (distSq1 > 128.0D * 128.0D && distSq2 > 128.0D * 128.0D) {
			player.sendMessage(Text.literal("§c⚠ Cannot capture structure: Target region is too far away!§r"), true);
			return;
		}
		int capSizeX = Math.abs(pos1.getX() - pos2.getX()) + 1;
		int capSizeY = Math.abs(pos1.getY() - pos2.getY()) + 1;
		int capSizeZ = Math.abs(pos1.getZ() - pos2.getZ()) + 1;
		if (!validateServerAreaCaps(player, capSizeX, capSizeY, capSizeZ, "capture", false)) {
			return;
		}

		try {
			// Strict non-block guardrail: validate block replacements
			Map<Identifier, Identifier> validatedReplacements = new LinkedHashMap<>();
			if (payload.blockReplacements() != null && !payload.blockReplacements().isEmpty()) {
				for (Map.Entry<Identifier, Identifier> entry : payload.blockReplacements().entrySet()) {
					Identifier from = entry.getKey();
					Identifier to = entry.getValue();
					if (from == null || to == null) continue;
					if (to.equals(Identifier.of("minecraft", "air"))) {
						validatedReplacements.put(from, to);
						continue;
					}
					if (Registries.BLOCK.containsId(to)) {
						Block toBlock = Registries.BLOCK.get(to);
						if (toBlock != null && (toBlock.asItem() instanceof BlockItem) && com.example.blueprint.BlueprintBlock.isSurvivalPlaceableBlock(toBlock)) {
							validatedReplacements.put(from, to);
						}
					}
				}
			}

			com.example.blueprint.StructureBlueprint blueprint = com.example.blueprint.CustomBlueprintManager.getInstance()
				.captureAndSaveBlueprint(
					player.getServer(),
					world,
					player,
					pos1,
					pos2,
					payload.id(),
					payload.name(),
					payload.description(),
					validatedReplacements
				);

			net.minecraft.item.ItemStack mainHand = player.getMainHandStack();
			if (mainHand.getItem() instanceof com.example.item.custom.CommandScepterItem) {
				com.example.item.custom.CommandScepterItem.setBlueprintId(mainHand, blueprint.getId());
			} else {
				net.minecraft.item.ItemStack offHand = player.getOffHandStack();
				if (offHand.getItem() instanceof com.example.item.custom.CommandScepterItem) {
					com.example.item.custom.CommandScepterItem.setBlueprintId(offHand, blueprint.getId());
				}
			}

			worldSoundAndMessage(player, blueprint);
		} catch (Exception e) {
			player.sendMessage(Text.literal("§c⚠ Spatial capture failed: " + e.getMessage()), true);
		}
	}

	/**
	 * Handles C2S deletion of custom blueprints.
	 *
	 * @param player  The commanding server player.
	 * @param payload The blueprint deletion payload.
	 */
	private static void handleDeleteCustomBlueprint(ServerPlayerEntity player, DeleteCustomBlueprintPayload payload) {
		if (player == null || payload == null || payload.blueprintId() == null) return;
		if (!canDeleteServerBlueprint(player)) {
			rejectCustomBlueprint(player, "§c⚠ Only server OPs/admins can delete shared world blueprints.");
			return;
		}

		boolean deleted = com.example.blueprint.CustomBlueprintManager.getInstance().deleteBlueprint(player.getServer(), payload.blueprintId());
		if (deleted) {
			player.getServerWorld().playSound(
				null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), SoundCategory.PLAYERS, 1.0F, 0.8F
			);
			player.sendMessage(
				Text.literal("§c✦ Deleted Custom Blueprint: §f" + payload.blueprintId() + "§r"),
				true
			);
		} else {
			player.sendMessage(
				Text.literal("§e⚠ Custom Blueprint not found: §f" + payload.blueprintId() + "§r"),
				true
			);
		}
	}

	/**
	 * Handles C2S start custom mining area requests.
	 * Validates coordinates, ensures bounding limits are respected, and initiates an area dismantle session.
	 *
	 * @param player  The commanding server player.
	 * @param payload The start mining area payload containing pos1 and pos2.
	 */
	private static boolean validateServerAreaCaps(ServerPlayerEntity player, int sizeX, int sizeY, int sizeZ, String actionLabel, boolean checkSessionLimit) {
		com.example.config.SovereignServerConfig cfg = com.example.config.SovereignServerConfig.getInstance();
		if (com.example.config.SovereignPermissions.canBypassLimits(player)) {
			return true;
		}
		int maxDim = Math.min(com.example.blueprint.StructureBlueprint.MAX_SPATIAL_DIMENSION, cfg.getMaxAreaDimension());
		int maxH = Math.min(com.example.blueprint.StructureBlueprint.MAX_SPATIAL_HEIGHT, cfg.getMaxAreaHeight());
		int maxVol = Math.min(com.example.blueprint.StructureBlueprint.MAX_SPATIAL_VOLUME, cfg.getMaxAreaVolume());
		if (sizeX > maxDim || sizeY > maxH || sizeZ > maxDim) {
			player.sendMessage(Text.literal("§c⚠ Cannot " + actionLabel + ": Exceeds server max dimensions of " + maxDim + "x" + maxH + "x" + maxDim + "§r"), true);
			return false;
		}
		long volume = (long) sizeX * sizeY * sizeZ;
		if (volume > maxVol) {
			player.sendMessage(Text.literal("§c⚠ Cannot " + actionLabel + ": Volume exceeds server limit of " + maxVol + " blocks!§r"), true);
			return false;
		}
		if (checkSessionLimit && cfg.getMaxActiveSessionsPerPlayer() > 0) {
			int activeCount = com.example.construction.ConstructionManager.getInstance().getActiveSessionCountForOwner(player.getUuid());
			if (activeCount >= cfg.getMaxActiveSessionsPerPlayer()) {
				player.sendMessage(Text.literal("§c⚠ Active session limit reached (" + cfg.getMaxActiveSessionsPerPlayer() + " max)!§r"), true);
				return false;
			}
		}
		return true;
	}

	private static void handleStartMiningArea(ServerPlayerEntity player, StartMiningAreaPayload payload) {
		if (player == null || payload == null || payload.pos1() == null || payload.pos2() == null) {
			return;
		}
		if (!com.example.config.SovereignPermissions.canUseAreaMining(player)) {
			player.sendMessage(Text.literal("§c⚠ Area mining is disabled by server config!§r"), true);
			return;
		}

		ServerWorld world = player.getServerWorld();
		net.minecraft.util.math.BlockPos pos1 = payload.pos1();
		net.minecraft.util.math.BlockPos pos2 = payload.pos2();

		// Security: verify player is reasonably close to the target bounds (within 128 blocks)
		double distSq1 = player.squaredDistanceTo(pos1.toCenterPos());
		double distSq2 = player.squaredDistanceTo(pos2.toCenterPos());
		if (distSq1 > 128.0D * 128.0D && distSq2 > 128.0D * 128.0D) {
			player.sendMessage(Text.literal("§c⚠ Cannot start mining: Target area is too far away!§r"), true);
			return;
		}

		int minX = Math.min(pos1.getX(), pos2.getX());
		int maxX = Math.max(pos1.getX(), pos2.getX());
		int minY = Math.min(pos1.getY(), pos2.getY());
		int maxY = Math.max(pos1.getY(), pos2.getY());
		int minZ = Math.min(pos1.getZ(), pos2.getZ());
		int maxZ = Math.max(pos1.getZ(), pos2.getZ());

		int sizeX = maxX - minX + 1;
		int sizeY = maxY - minY + 1;
		int sizeZ = maxZ - minZ + 1;

		if (!validateServerAreaCaps(player, sizeX, sizeY, sizeZ, "start mining", true)) {
			return;
		}

		if (minY < world.getBottomY() || maxY >= world.getTopY()) {
			player.sendMessage(Text.literal("§c⚠ Mining area exceeds world height limits (Y: " +
				world.getBottomY() + " to " + (world.getTopY() - 1) + ")!§r"), true);
			return;
		}

		try {
			com.example.construction.ConstructionSession session = com.example.construction.ConstructionManager.getInstance()
				.startAreaDismantleSession(world, pos1, pos2, player, payload.curatedBlockIds());
			if (session != null && session.isActive()) {
				world.playSound(
					null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.BLOCK_ANVIL_USE, SoundCategory.PLAYERS, 1.0F, 1.0F
				);
			}
		} catch (Exception e) {
			player.sendMessage(Text.literal("§c⚠ Failed to start area mining: " + e.getMessage()), true);
		}
	}

	/**
	 * Handles C2S request from the client to initiate an Area Fill / Volumetric Construction session
	 * for the specified 3D bounding box (pos1, pos2) filled with the specified block.
	 *
	 * @param player  The commanding server player.
	 * @param payload The start build area payload containing pos1, pos2, and blockId.
	 */
	private static void handleStartBuildArea(ServerPlayerEntity player, StartBuildAreaPayload payload) {
		if (player == null || payload == null || payload.pos1() == null || payload.pos2() == null || payload.blockId() == null) {
			return;
		}
		if (!com.example.config.SovereignPermissions.canUseAreaBuilding(player)) {
			player.sendMessage(Text.literal("§c⚠ Area building is disabled by server config!§r"), true);
			return;
		}

		ServerWorld world = player.getServerWorld();
		net.minecraft.util.math.BlockPos pos1 = payload.pos1();
		net.minecraft.util.math.BlockPos pos2 = payload.pos2();
		net.minecraft.util.Identifier blockId = payload.blockId();

		// Security: verify player is reasonably close to the target bounds (within 128 blocks)
		double distSq1 = player.squaredDistanceTo(pos1.toCenterPos());
		double distSq2 = player.squaredDistanceTo(pos2.toCenterPos());
		if (distSq1 > 128.0D * 128.0D && distSq2 > 128.0D * 128.0D) {
			player.sendMessage(Text.literal("§c⚠ Cannot start building: Target area is too far away!§r"), true);
			return;
		}

		int minX = Math.min(pos1.getX(), pos2.getX());
		int maxX = Math.max(pos1.getX(), pos2.getX());
		int minY = Math.min(pos1.getY(), pos2.getY());
		int maxY = Math.max(pos1.getY(), pos2.getY());
		int minZ = Math.min(pos1.getZ(), pos2.getZ());
		int maxZ = Math.max(pos1.getZ(), pos2.getZ());

		int sizeX = maxX - minX + 1;
		int sizeY = maxY - minY + 1;
		int sizeZ = maxZ - minZ + 1;

		if (!validateServerAreaCaps(player, sizeX, sizeY, sizeZ, "start building", true)) {
			return;
		}

		if (minY < world.getBottomY() || maxY >= world.getTopY()) {
			player.sendMessage(Text.literal("§c⚠ Build area exceeds world height limits (Y: " +
				world.getBottomY() + " to " + (world.getTopY() - 1) + ")!§r"), true);
			return;
		}

		net.minecraft.block.Block block = Registries.BLOCK.get(blockId);
		boolean allowedBlock = block != null && !block.getDefaultState().isAir()
			&& (player.isCreative() || com.example.blueprint.BlueprintBlock.isSurvivalPlaceableBlock(block));
		if (!allowedBlock) {
			block = net.minecraft.block.Blocks.STONE_BRICKS;
		}
		net.minecraft.block.BlockState fillState = com.example.blueprint.BlockOrientationHelper.applyOrientation(
			block.getDefaultState(),
			payload.facing(),
			payload.invertedHalf()
		);

		try {
			com.example.construction.ConstructionSession session = com.example.construction.ConstructionManager.getInstance()
				.startAreaBuildSession(world, pos1, pos2, fillState, player);
			if (session != null && session.isActive()) {
				clearServerBuildCorners(player);
				world.playSound(
					null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 1.0F, 1.0F
				);
			}
		} catch (Exception e) {
			player.sendMessage(Text.literal("§c⚠ Failed to start area building: " + e.getMessage()), true);
		}
	}

	private static void handleStartCustomAreaEdit(ServerPlayerEntity player, StartCustomAreaEditPayload payload) {
		if (player == null || payload == null || payload.pos1() == null || payload.pos2() == null) {
			return;
		}
		if (!com.example.config.SovereignPermissions.canUseAreaBuilding(player)) {
			player.sendMessage(Text.literal("§c⚠ Area building is disabled by server config!§r"), true);
			return;
		}

		ServerWorld world = player.getServerWorld();
		net.minecraft.util.math.BlockPos pos1 = payload.pos1();
		net.minecraft.util.math.BlockPos pos2 = payload.pos2();

		double distSq1 = player.squaredDistanceTo(pos1.toCenterPos());
		double distSq2 = player.squaredDistanceTo(pos2.toCenterPos());
		if (distSq1 > 128.0D * 128.0D && distSq2 > 128.0D * 128.0D) {
			player.sendMessage(Text.literal("§c⚠ Cannot start building: Target area is too far away!§r"), true);
			return;
		}

		int minX = Math.min(pos1.getX(), pos2.getX());
		int maxX = Math.max(pos1.getX(), pos2.getX());
		int minY = Math.min(pos1.getY(), pos2.getY());
		int maxY = Math.max(pos1.getY(), pos2.getY());
		int minZ = Math.min(pos1.getZ(), pos2.getZ());
		int maxZ = Math.max(pos1.getZ(), pos2.getZ());

		int sizeX = maxX - minX + 1;
		int sizeY = maxY - minY + 1;
		int sizeZ = maxZ - minZ + 1;

		if (!validateServerAreaCaps(player, sizeX, sizeY, sizeZ, "start custom area build", true)) {
			return;
		}
		if (minY < world.getBottomY() || maxY >= world.getTopY()) {
			player.sendMessage(Text.literal("§c⚠ Build area exceeds world height limits!§r"), true);
			return;
		}

		int volume = sizeX * sizeY * sizeZ;
		int[] codes = StartCustomAreaEditPayload.decodeRle(payload.rleData(), volume);
		List<net.minecraft.block.BlockState> rawPalette = StartCustomAreaEditPayload.decodePalette(payload.paletteRawStateIds());
		List<net.minecraft.block.BlockState> validatedPalette = new ArrayList<>(rawPalette.size());
		for (net.minecraft.block.BlockState s : rawPalette) {
			boolean allowed = s != null && !s.isAir()
				&& (player.isCreative() || com.example.blueprint.BlueprintBlock.isSurvivalPlaceableBlock(s.getBlock()));
			validatedPalette.add(allowed ? s : net.minecraft.block.Blocks.STONE_BRICKS.getDefaultState());
		}

		net.minecraft.util.math.BlockPos anchorPos = new net.minecraft.util.math.BlockPos(minX, minY, minZ);
		List<com.example.blueprint.BlueprintBlock> removeBlocks = new ArrayList<>();
		List<com.example.blueprint.BlueprintBlock> placeBlocks = new ArrayList<>();
		net.minecraft.util.math.BlockPos.Mutable worldMut = new net.minecraft.util.math.BlockPos.Mutable();

		int idx = 0;
		for (int y = 0; y < sizeY; y++) {
			for (int x = 0; x < sizeX; x++) {
				for (int z = 0; z < sizeZ; z++) {
					int code = codes[idx++];
					if (code == StartCustomAreaEditPayload.CODE_REMOVE) {
						worldMut.set(minX + x, minY + y, minZ + z);
						net.minecraft.block.BlockState cur = world.getBlockState(worldMut);
						if (!cur.isAir()) {
							removeBlocks.add(new com.example.blueprint.BlueprintBlock(new net.minecraft.util.math.BlockPos(x, y, z), cur));
						}
					} else if (code >= StartCustomAreaEditPayload.CODE_PALETTE_OFFSET) {
						int pIdx = code - StartCustomAreaEditPayload.CODE_PALETTE_OFFSET;
						if (pIdx >= 0 && pIdx < validatedPalette.size()) {
							placeBlocks.add(new com.example.blueprint.BlueprintBlock(new net.minecraft.util.math.BlockPos(x, y, z), validatedPalette.get(pIdx)));
						}
					}
				}
			}
		}

		long nowMs = System.currentTimeMillis();
		try {
			if (!removeBlocks.isEmpty()) {
				com.example.blueprint.StructureBlueprint.Builder rmBuilder = com.example.blueprint.StructureBlueprint.builder(
					"custom_area_remove_" + nowMs,
					"Area Custom Clear (" + removeBlocks.size() + "b)"
				);
				for (com.example.blueprint.BlueprintBlock b : removeBlocks) {
					rmBuilder.addBlock(b.offset(), b.state());
				}
				com.example.construction.ConstructionManager.getInstance().startSession(
					world,
					anchorPos,
					rmBuilder.buildWithBounds(sizeX, sizeY, sizeZ),
					player,
					com.example.construction.ConstructionSession.SessionMode.DISMANTLE
				);
			}
			if (!placeBlocks.isEmpty()) {
				// Prefix "custom_area_sbuild_" sorts lexicographically after "custom_area_remove_" so same-tick
				// overlapping dismantle runs first before replacements are placed.
				com.example.blueprint.StructureBlueprint.Builder plBuilder = com.example.blueprint.StructureBlueprint.builder(
					"custom_area_sbuild_" + nowMs,
					"Area Custom Build (" + placeBlocks.size() + "b)"
				);
				for (com.example.blueprint.BlueprintBlock b : placeBlocks) {
					plBuilder.addBlock(b.offset(), b.state());
				}
				com.example.construction.ConstructionManager.getInstance().startSession(
					world,
					anchorPos,
					plBuilder.buildWithBounds(sizeX, sizeY, sizeZ),
					player,
					com.example.construction.ConstructionSession.SessionMode.BUILD
				);
			}
			if (!removeBlocks.isEmpty() || !placeBlocks.isEmpty()) {
				clearServerBuildCorners(player);
				world.playSound(
					null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 1.0F, 1.0F
				);
			}
		} catch (Exception e) {
			player.sendMessage(Text.literal("§c⚠ Failed to start custom area build: " + e.getMessage()), true);
		}
	}

	private static void clearServerBuildCorners(ServerPlayerEntity player) {
		if (player == null) return;
		ItemStack main = player.getMainHandStack();
		if (main.isOf(ModItems.COMMAND_SCEPTER)) {
			com.example.item.custom.CommandScepterItem.clearBuildCorners(main);
		}
		ItemStack off = player.getOffHandStack();
		if (off.isOf(ModItems.COMMAND_SCEPTER)) {
			com.example.item.custom.CommandScepterItem.clearBuildCorners(off);
		}
	}

	/**
	 * Handles C2S request for live blueprint resource estimation (Material Bill of Materials).
	 * Aggregates required materials from the blueprint against the commanding player's inventory
	 * and nearby minion backpacks within 64 meters, evaluating Builder autonomous harvestability.
	 *
	 * @param player  The commanding server player.
	 * @param payload The request payload containing target blueprintId.
	 */
	private static void handleRequestResourceEstimation(ServerPlayerEntity player, RequestResourceEstimationPayload payload) {
		if (player == null || payload == null || payload.blueprintId() == null) {
			return;
		}

		String blueprintId = payload.blueprintId();
		com.example.blueprint.StructureBlueprint blueprint = BlueprintRegistry.getOrDefault(blueprintId);
		if (blueprint == null || blueprint.getBlockCount() == 0) {
			SyncResourceEstimationPayload emptySync = new SyncResourceEstimationPayload(
				blueprintId, 0, 0, 0, 0, List.of()
			);
			ServerPlayNetworking.send(player, emptySync);
			return;
		}

		ServerWorld world = player.getServerWorld();
		Box searchBox = player.getBoundingBox().expand(CommandScepterItem.MINION_COMMAND_RADIUS);
		List<MinionEntity> nearbyMinions = world.getEntitiesByClass(
			MinionEntity.class,
			searchBox,
			m -> m.isAlive() && m.isOwner(player)
		);

		// Scan nearby containers (chests, barrels, trapped chests, shulker boxes, etc.) within village storage range (128m)
		java.util.Set<net.minecraft.util.math.BlockPos> nearbyContainers = new java.util.HashSet<>();
		java.util.Map<net.minecraft.item.Item, Integer> containerCounts = com.example.entity.ai.logistics.MinionHarvestingHelper.countItemsInNearbyContainers(
			world,
			player.getBlockPos(),
			com.example.entity.ai.logistics.MinionHarvestingHelper.VILLAGE_CONTAINER_SEARCH_RADIUS,
			com.example.entity.ai.logistics.MinionHarvestingHelper.VILLAGE_CONTAINER_VERTICAL_RADIUS,
			nearbyContainers,
			player.getUuid()
		);

		java.util.Map<net.minecraft.item.Item, Integer> requiredItems = blueprint.getRequiredItems();
		// Build one shared virtual pool across player + minions + 128x64 chests (no ingredient double-counting)
		java.util.Map<net.minecraft.item.Item, Integer> sharedPool = new java.util.HashMap<>(containerCounts);
		for (int i = 0; i < player.getInventory().size(); i++) {
			ItemStack stack = player.getInventory().getStack(i);
			if (!stack.isEmpty()) sharedPool.merge(stack.getItem(), stack.getCount(), Integer::sum);
		}
		long carriedFuel = 0L;
		for (MinionEntity minion : nearbyMinions) {
			carriedFuel += Math.max(0, minion.getFurnaceFuelTicks());
			net.minecraft.inventory.SimpleInventory inv = minion.getInventory();
			for (int s = 0; s < inv.size(); s++) {
				ItemStack stack = inv.getStack(s);
				if (!stack.isEmpty()) sharedPool.merge(stack.getItem(), stack.getCount(), Integer::sum);
			}
		}
		java.util.Map<net.minecraft.item.Item, com.example.entity.ai.logistics.VanillaCraftabilitySolver.CraftEstimate> craftEstimates =
			com.example.entity.ai.logistics.VanillaCraftabilitySolver.solveAll(world, sharedPool, carriedFuel, requiredItems);

		List<ResourceEstimateEntry> entries = new ArrayList<>();
		int totalReqBlocks = blueprint.getBlockCount();
		int totalAvailableBlocks = 0;

		for (java.util.Map.Entry<net.minecraft.item.Item, Integer> entry : requiredItems.entrySet()) {
			net.minecraft.item.Item item = entry.getKey();
			int req = entry.getValue();
			if (req <= 0) continue;

			int playerCount = 0;
			for (int i = 0; i < player.getInventory().size(); i++) {
				ItemStack stack = player.getInventory().getStack(i);
				if (!stack.isEmpty() && stack.isOf(item)) playerCount += stack.getCount();
			}
			int minionCount = 0;
			for (MinionEntity minion : nearbyMinions) {
				net.minecraft.inventory.SimpleInventory inv = minion.getInventory();
				for (int s = 0; s < inv.size(); s++) {
					ItemStack stack = inv.getStack(s);
					if (!stack.isEmpty() && stack.isOf(item)) minionCount += stack.getCount();
				}
			}
			int chestCount = containerCounts.getOrDefault(item, 0);
			boolean harvestable = com.example.entity.ai.logistics.MinionHarvestingHelper.isHarvestable(item);
			com.example.entity.ai.logistics.VanillaCraftabilitySolver.CraftEstimate est =
				craftEstimates.getOrDefault(item, com.example.entity.ai.logistics.VanillaCraftabilitySolver.CraftEstimate.NONE);

			String itemId = net.minecraft.registry.Registries.ITEM.getId(item).toString();
			entries.add(new ResourceEstimateEntry(itemId, req, playerCount, minionCount, chestCount, harvestable, est.craftableCount(), est.missingHint()));

			// Clamped contribution for overall percentage so surplus of 1 item doesn't mask shortages
			int availableForItem = playerCount + minionCount + chestCount + est.craftableCount();
			totalAvailableBlocks += Math.min(req, availableForItem);
		}

		SyncResourceEstimationPayload syncPayload = new SyncResourceEstimationPayload(
			blueprintId,
			totalReqBlocks,
			totalAvailableBlocks,
			nearbyMinions.size(),
			nearbyContainers.size(),
			entries
		);
		ServerPlayNetworking.send(player, syncPayload);
	}

	private static void handleModifyBarrierZone(ServerPlayerEntity player, ModifyBarrierZonePayload payload) {
		if (player == null || payload == null || !(player.getWorld() instanceof ServerWorld world)) {
			return;
		}
		com.example.barrier.BarrierManager manager = com.example.barrier.BarrierManager.getInstance();
		com.example.config.SovereignServerConfig cfg = com.example.config.SovereignServerConfig.getInstance();
		boolean isCreateOrExpand = payload.action() == ModifyBarrierZonePayload.Action.ADD_NODE
			|| payload.action() == ModifyBarrierZonePayload.Action.SEAL_ZONE
			|| payload.action() == ModifyBarrierZonePayload.Action.EXPAND_ZONE;
		if (isCreateOrExpand && !com.example.config.SovereignPermissions.canUseBarriers(player)) {
			player.sendMessage(Text.literal("§c⚠ Sovereign Barriers are disabled by server config!§r"), true);
			return;
		}
		if (payload.action() == ModifyBarrierZonePayload.Action.SEAL_ZONE
				&& cfg.getMaxBarriersPerPlayer() > 0
				&& !com.example.config.SovereignPermissions.canBypassLimits(player)
				&& manager.getZones(player.getUuid()).size() >= cfg.getMaxBarriersPerPlayer()) {
			player.sendMessage(Text.literal("§c⚠ Barrier limit reached (" + cfg.getMaxBarriersPerPlayer() + " max per player)!§r"), true);
			return;
		}
		switch (payload.action()) {
			case ADD_NODE -> {
				if (payload.pos() != null) {
					com.example.barrier.BarrierZone zone = manager.addNodeToActiveZone(player.getUuid(), payload.pos());
					manager.syncToPlayer(player);
					int count = zone != null ? zone.getNodeCount() : 1;
					world.playSound(null, payload.pos().getX(), payload.pos().getY(), payload.pos().getZ(),
						SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 1.2F, 1.0F + (count * 0.05F));
					world.spawnParticles(ParticleTypes.ENCHANT, payload.pos().getX() + 0.5D, payload.pos().getY() + 1.0D, payload.pos().getZ() + 0.5D, 12, 0.2D, 0.2D, 0.2D, 0.1D);
					player.sendMessage(Text.literal("§6✦ Sovereign Barrier Node #" + count + " set at [" + payload.pos().toShortString() + "] §7(" + com.example.item.custom.ScepterKeybindLabels.get().attackFull() + " or GUI to Seal)"), true);
				}
			}
			case REMOVE_LAST_NODE -> {
				BlockPos removed = manager.removeLastNodeFromActiveZone(player.getUuid());
				manager.syncToPlayer(player);
				if (removed != null) {
					world.playSound(null, removed.getX(), removed.getY(), removed.getZ(),
						SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), SoundCategory.PLAYERS, 1.0F, 0.8F);
					player.sendMessage(Text.literal("§c✦ Removed last barrier node"), true);
				}
			}
			case REMOVE_NODE -> {
				if (payload.pos() != null) {
					boolean removed = manager.removeNodeFromAnyZone(player.getUuid(), payload.zoneId(), payload.pos());
					manager.syncToPlayer(player);
					if (removed) {
						world.playSound(null, payload.pos().getX(), payload.pos().getY(), payload.pos().getZ(),
							SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), SoundCategory.PLAYERS, 1.0F, 0.8F);
						player.sendMessage(Text.literal("§c✦ Removed barrier node at [" + payload.pos().toShortString() + "]"), true);
					}
				}
			}
			case CLEAR_ACTIVE -> {
				manager.clearActiveZone(player.getUuid());
				manager.syncToPlayer(player);
				world.playSound(null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.BLOCK_BEACON_DEACTIVATE, SoundCategory.PLAYERS, 0.8F, 1.2F);
				player.sendMessage(Text.literal("§c✦ Cleared active barrier nodes"), true);
			}
			case SEAL_ZONE -> {
				com.example.barrier.BarrierZone sealed = manager.sealActiveZone(
					player.getUuid(), payload.zoneId(), payload.name(), payload.minY(), payload.maxY()
				);
				manager.syncToPlayer(player);
				if (sealed != null) {
					world.playSound(null, player.getX(), player.getY(), player.getZ(),
						SoundEvents.BLOCK_BEACON_ACTIVATE, SoundCategory.PLAYERS, 1.2F, 1.5F);
					for (BlockPos p : sealed.getNodes()) {
						world.spawnParticles(ParticleTypes.TOTEM_OF_UNDYING, p.getX() + 0.5D, p.getY() + 1.0D, p.getZ() + 0.5D, 8, 0.2D, 0.2D, 0.2D, 0.05D);
					}
					player.sendMessage(Text.literal("§6✦ " + sealed.getName() + " Sealed! (" + sealed.getNodeCount() + " boundary nodes, Y: " + sealed.getMinY() + " → " + sealed.getMaxY() + ") - Territory Protected from Harvesting!§r"), true);
				}
			}
			case EXPAND_ZONE -> {
				com.example.barrier.BarrierZone expanded = manager.expandZone(player.getUuid(), payload.zoneId(), payload.pos());
				manager.syncToPlayer(player);
				if (expanded != null) {
					world.playSound(null, payload.pos().getX(), payload.pos().getY(), payload.pos().getZ(),
						SoundEvents.BLOCK_ENCHANTMENT_TABLE_USE, SoundCategory.PLAYERS, 1.2F, 1.3F);
					world.spawnParticles(ParticleTypes.HAPPY_VILLAGER, payload.pos().getX() + 0.5D, payload.pos().getY() + 1.0D, payload.pos().getZ() + 0.5D, 10, 0.2D, 0.2D, 0.2D, 0.05D);
					player.sendMessage(Text.literal("§6✦ Expanded " + expanded.getName() + " with new perimeter node at [" + payload.pos().toShortString() + "]!§r"), true);
				}
			}
			case DELETE_ZONE -> {
				boolean deleted = manager.deleteZone(player.getUuid(), payload.zoneId());
				manager.syncToPlayer(player);
				if (deleted) {
					world.playSound(null, player.getX(), player.getY(), player.getZ(),
						SoundEvents.BLOCK_BEACON_DEACTIVATE, SoundCategory.PLAYERS, 1.0F, 0.9F);
					player.sendMessage(Text.literal("§c✦ Deleted Sovereign Barrier #" + payload.zoneId()), true);
				}
			}
			case RESUME_ZONE -> {
				com.example.barrier.BarrierZone active = manager.resumeZoneForEditing(player.getUuid(), payload.zoneId(), payload.pos());
				manager.syncToPlayer(player);
				if (active != null) {
					world.playSound(null, player.getX(), player.getY(), player.getZ(),
						SoundEvents.BLOCK_ENCHANTMENT_TABLE_USE, SoundCategory.PLAYERS, 1.2F, 1.2F);
					player.sendMessage(Text.literal("§6✦ Expanded " + active.getName() + " with new perimeter point (connected to nearest node). " + com.example.item.custom.ScepterKeybindLabels.get().attackFull() + " to Seal!§r"), true);
				}
			}
			case RENAME_ZONE -> {
				com.example.barrier.BarrierZone zone = manager.getZone(player.getUuid(), payload.zoneId());
				if (zone != null && payload.name() != null && !payload.name().isBlank()) {
					zone.setName(payload.name().trim());
					manager.markDirty();
					manager.syncToPlayer(player);
					world.playSound(null, player.getX(), player.getY(), player.getZ(),
						SoundEvents.BLOCK_ANVIL_USE, SoundCategory.PLAYERS, 0.8F, 1.2F);
					player.sendMessage(Text.literal("§6✦ Renamed Barrier #" + zone.getId() + " to '" + zone.getName() + "'§r"), true);
				}
			}
			case MOVE_NODE -> {
				if (payload.pos() != null) {
					int nodeIndex = payload.minY();
					com.example.barrier.BarrierZone moved = manager.moveNodeInZone(player.getUuid(), payload.zoneId(), nodeIndex, payload.pos());
					manager.syncToPlayer(player);
					if (moved != null) {
						world.playSound(null, payload.pos().getX(), payload.pos().getY(), payload.pos().getZ(),
							SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 1.1F, 1.25F);
						world.spawnParticles(ParticleTypes.ENCHANT, payload.pos().getX() + 0.5D, payload.pos().getY() + 1.0D, payload.pos().getZ() + 0.5D, 10, 0.2D, 0.2D, 0.2D, 0.08D);
						player.sendMessage(Text.literal("§6✦ Moved " + moved.getName() + " Node #" + (nodeIndex + 1) + " to [" + payload.pos().toShortString() + "]"), true);
					}
				}
			}
			case SPLICE_ZONE -> {
				java.util.List<BlockPos> merged = ModifyBarrierZonePayload.decodeNodes(payload.name());
				com.example.barrier.BarrierZone spliced = manager.spliceZoneNodes(
					player.getUuid(), payload.zoneId(), merged, payload.minY(), payload.maxY()
				);
				manager.syncToPlayer(player);
				if (spliced != null) {
					world.playSound(null, player.getX(), player.getY(), player.getZ(),
						SoundEvents.BLOCK_BEACON_ACTIVATE, SoundCategory.PLAYERS, 1.1F, 1.4F);
					for (BlockPos p : spliced.getNodes()) {
						world.spawnParticles(ParticleTypes.HAPPY_VILLAGER, p.getX() + 0.5D, p.getY() + 1.0D, p.getZ() + 0.5D, 6, 0.2D, 0.2D, 0.2D, 0.05D);
					}
					player.sendMessage(Text.literal("§6✦ Expanded & Merged " + spliced.getName() + " (" + spliced.getNodeCount() + " perimeter nodes)!"), true);
				}
			}
		}
	}
}
