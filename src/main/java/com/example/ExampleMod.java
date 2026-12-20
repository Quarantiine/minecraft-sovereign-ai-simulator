package com.example;

import com.example.block.ModBlocks;
import com.example.component.CommandMode;
import com.example.component.ModDataComponents;
import com.example.construction.ConstructionManager;
import com.example.entity.ModEntities;
import com.example.item.ModItems;
import com.example.item.custom.CommandScepterItem;
import com.example.network.ModNetworking;
import com.example.screen.ModScreenHandlers;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import com.example.entity.custom.MinionDimensionFollowHelper;
import com.example.entity.custom.MinionEntity;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Common entrypoint for the mod, loaded on both client and dedicated server
 * environments. Handles core entity, item, and block registration lifecycle.
 */
public class ExampleMod implements ModInitializer {
	public static final String MOD_ID = "modid-mmcli-agent-modding";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		LOGGER.info("Initializing Fabric 1.21 Example Mod: {}", MOD_ID);

		ModDataComponents.registerDataComponents();
		ModItems.registerModItems();
		ModBlocks.registerModBlocks();
		ModEntities.registerModEntities();
		ModScreenHandlers.registerScreenHandlers();
		ModNetworking.registerC2SPayloads();
		ModNetworking.registerServerReceivers();
		net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback.EVENT.register(com.example.command.SovereignAdminCommands::register);
		net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DAMAGE.register(com.example.targeting.MinionPvpTargetingHelper::allowServerDamage);

		// Register server world load event to initialize persistent patrol routes and custom blueprints
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents.LOAD.register((server, world) -> {
			if (world.getRegistryKey().equals(net.minecraft.world.World.OVERWORLD)) {
				LOGGER.info("Initializing PatrolRouteManager, CustomBlueprintManager, and BarrierManager persistent state for overworld: {}", world.getRegistryKey().getValue());
				com.example.patrol.PatrolRouteManager.getInstance().init(world);
				com.example.blueprint.CustomBlueprintManager.getInstance().init(world);
				com.example.targeting.MinionTargetFilterManager.getInstance().init(world);
				com.example.barrier.BarrierManager.getInstance().init(world);
				com.example.barrier.ProtectedStorageManager.getInstance().init(world);
			}
		});

		// Register server started event as a guaranteed overworld init point
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			com.example.config.SovereignServerConfig.getInstance().loadOrCreate();
			com.example.marketplace.MarketplaceServerConfig.getInstance().loadOrCreate();
			net.minecraft.server.world.ServerWorld overworld = server.getOverworld();
			if (overworld != null) {
				LOGGER.info("Ensuring PatrolRouteManager, CustomBlueprintManager, and BarrierManager initialized on SERVER_STARTED for overworld");
				com.example.patrol.PatrolRouteManager.getInstance().init(overworld);
				com.example.blueprint.CustomBlueprintManager.getInstance().init(overworld);
				com.example.targeting.MinionTargetFilterManager.getInstance().init(overworld);
				com.example.barrier.BarrierManager.getInstance().init(overworld);
				com.example.barrier.ProtectedStorageManager.getInstance().init(overworld);
			}
		});

		// Register server stopping event to finalize and persist route and custom blueprint data
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			com.example.patrol.PatrolRouteManager.getInstance().onServerStopping();
			com.example.blueprint.CustomBlueprintManager.getInstance().onServerStopping();
			com.example.targeting.MinionTargetFilterManager.getInstance().onServerStopping();
			com.example.barrier.BarrierManager.getInstance().onServerStopping();
			com.example.barrier.ProtectedStorageManager.getInstance().onServerStopping();
			com.example.entity.ai.logistics.ModRecipeCraftHelper.clearCache();
			MinionDimensionFollowHelper.clearAll();
			com.example.targeting.MinionPvpTargetingHelper.clearAlertCache();
			ModNetworking.onServerStopping();
		});

		// Invalidate cached RecipeManager index whenever datapacks/recipes are reloaded (/reload)
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resourceManager, success) -> {
			com.example.entity.ai.logistics.ModRecipeCraftHelper.clearCache();
		});

		// Register player connect event to sync saved patrol routes and custom blueprints immediately on world join
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			net.minecraft.server.network.ServerPlayerEntity joinedPlayer = handler.getPlayer();
			com.example.targeting.MinionTargetFilterManager.getInstance().recordPlayerName(
				joinedPlayer.getUuid(),
				joinedPlayer.getGameProfile().getName()
			);
			com.example.patrol.PatrolRouteManager.getInstance().syncToPlayer(joinedPlayer);
			com.example.blueprint.CustomBlueprintManager.getInstance().syncToPlayer(joinedPlayer);
			com.example.targeting.MinionTargetFilterManager.getInstance().syncToPlayer(joinedPlayer);
			com.example.barrier.BarrierManager.getInstance().syncToPlayer(joinedPlayer);
			com.example.barrier.ProtectedStorageManager.getInstance().syncToPlayer(joinedPlayer);
			com.example.barrier.StorageOrganizeManager.syncStatusToPlayer(joinedPlayer);
			com.example.construction.ConstructionManager.getInstance().syncToPlayer(handler.getPlayer());
			net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(
				joinedPlayer,
				com.example.network.SyncServerConfigPayload.forPlayer(joinedPlayer)
			);
		});

		// Release per-player chunked blueprint buffers & cooldown state on disconnect
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			java.util.UUID playerUuid = handler.getPlayer().getUuid();
			ModNetworking.onPlayerDisconnect(playerUuid);
			MinionDimensionFollowHelper.clearPendingForPlayer(playerUuid);
			com.example.barrier.StorageOrganizeManager.getInstance().clearForPlayerDisconnect(playerUuid);
		});

		// Cross-dimension minion following across all dimensions (Overworld, Nether, End, modded)
		ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register(MinionDimensionFollowHelper::onPlayerChangedWorld);
		ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, origin, destination) ->
			com.example.barrier.ProtectedStorageManager.getInstance().syncToPlayer(player)
		);

		// Flush deferred cross-dimension minions once player reaches safe ground
		ServerTickEvents.END_SERVER_TICK.register(MinionDimensionFollowHelper::tickPendingTransfers);

		// Register server tick event to update construction sessions and holograms
		ServerTickEvents.END_WORLD_TICK.register(world -> {
			ConstructionManager.getInstance().tick(world);
			if (world instanceof net.minecraft.server.world.ServerWorld serverWorld) {
				com.example.barrier.StorageOrganizeManager.getInstance().tick(serverWorld);
			}
		});

		net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
			if (!world.isClient() && world instanceof net.minecraft.server.world.ServerWorld serverWorld) {
				com.example.barrier.ProtectedStorageManager.getInstance().onBlockBroken(serverWorld, pos);
				if (blockEntity != null) {
					com.example.entity.ai.logistics.MinionInventoryStorageHelper.invalidateStorageCache();
				}
			}
		});

		// Prevent right-clicking interactive blocks (chests, doors, buttons, etc.) within reach from opening on the server
		// while staging or confirming a blueprint in BUILD -> BLUEPRINT mode.
		UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
			if (world.isClient() || player == null || player.isSneaking()) {
				return ActionResult.PASS;
			}
			ItemStack stack = player.getStackInHand(hand);
			if (stack.isOf(ModItems.COMMAND_SCEPTER)
				&& CommandScepterItem.getMode(stack) == CommandMode.BUILD
				&& CommandScepterItem.getBuildingMode(stack) == com.example.component.BuildingMode.BLUEPRINT
				&& !CommandScepterItem.getBlueprintId(stack).isBlank()) {
				return ActionResult.CONSUME;
			}
			return ActionResult.PASS;
		});

		// Register attack block callback for the Command Scepter:
		// In DESIGN mode: steps corner coordinates (Pos1 -> Pos2 -> restart)
		// In PATHWAY mode: Option A Barrier workflow (left-click places draft nodes / picks up node to move / splices)
		// Deselect All Minions uses Cmd/Ctrl + Left-Click (handled before vanilla attackKey/mouse hooks) so crouching
		// with Shift (e.g. descending in Arcane Flight or sneaking on a ledge) never blocks mining/attacking in BUILD mode.
		// Note: In BUILD (BLUEPRINT) mode, left-click is standard Minecraft hit (survival) / break (creative); rotation is via 'R' or GUI.
		AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> {
			ItemStack stack = CommandScepterItem.getHeldScepter(player);
			if (!stack.isEmpty()) {
				CommandMode mode = CommandScepterItem.getMode(stack);
				if (mode == CommandMode.DEFAULT) {
					return ActionResult.PASS;
				}
				if (mode == CommandMode.DESIGN) {
					if (world.isClient()) {
						boolean resetModifier = com.example.item.custom.ScepterWorldInteractionHelper.CLIENT_COMMAND_MODIFIER_CHECKER != null
							&& com.example.item.custom.ScepterWorldInteractionHelper.CLIENT_COMMAND_MODIFIER_CHECKER.getAsBoolean();
						BlockPos effectivePos = world.getBlockState(pos).isReplaceable()
							? pos
							: ((direction != null) ? pos.offset(direction) : pos.up());
						if (com.example.blueprint.BlockJoiningHelper.shouldSnapCaptureClickOntoBlock(world.getBlockState(pos), direction)) {
							effectivePos = pos;
						}
						CommandScepterItem.handleDesignClick(player, world, stack, effectivePos, resetModifier);
						if (CommandScepterItem.DESIGN_CLICK_CONSUMER != null) {
							CommandScepterItem.DESIGN_CLICK_CONSUMER.run();
						}
					}
					return ActionResult.SUCCESS;
				} else if (mode == CommandMode.MINE && CommandScepterItem.getMiningMode(stack) == com.example.component.MiningMode.AREA) {
					if (world.isClient()) {
						boolean resetModifier = com.example.item.custom.ScepterWorldInteractionHelper.CLIENT_COMMAND_MODIFIER_CHECKER != null
							&& com.example.item.custom.ScepterWorldInteractionHelper.CLIENT_COMMAND_MODIFIER_CHECKER.getAsBoolean();
						BlockPos effectivePos = world.getBlockState(pos).isReplaceable()
							? pos
							: ((direction != null) ? pos.offset(direction) : pos.up());
						if (com.example.blueprint.BlockJoiningHelper.shouldSnapCaptureClickOntoBlock(world.getBlockState(pos), direction)) {
							effectivePos = pos;
						}
						CommandScepterItem.handleMineClick(player, world, stack, effectivePos, resetModifier);
						if (CommandScepterItem.MINE_CLICK_CONSUMER != null) {
							CommandScepterItem.MINE_CLICK_CONSUMER.run();
						}
					}
					return ActionResult.SUCCESS;
				} else if (mode == CommandMode.BUILD && (CommandScepterItem.getBuildingMode(stack) == com.example.component.BuildingMode.AREA || CommandScepterItem.getBuildingMode(stack) == com.example.component.BuildingMode.BARRIER)) {
					boolean isBarrier = CommandScepterItem.getBuildingMode(stack) == com.example.component.BuildingMode.BARRIER;
					boolean lockChestsActive = isBarrier
						&& com.example.item.custom.ScepterWorldInteractionHelper.STORAGE_LOCK_MODE_ACTIVE != null
						&& com.example.item.custom.ScepterWorldInteractionHelper.STORAGE_LOCK_MODE_ACTIVE.getAsBoolean();
					if (lockChestsActive) {
						if (world.isClient() && !com.example.item.custom.ScepterAreaSelectionHelper.isBuildClickDebounced()) {
							com.example.item.custom.ScepterAreaSelectionHelper.recordBuildClick();
							boolean handled = com.example.item.custom.ScepterWorldInteractionHelper.STORAGE_LOCK_HANDLER != null
								&& com.example.item.custom.ScepterWorldInteractionHelper.STORAGE_LOCK_HANDLER.test(pos);
							if (!handled && player != null) {
								String msg = com.example.item.custom.ScepterWorldInteractionHelper.STORAGE_LOCK_PAUSED_MESSAGE_SUPPLIER != null
									? com.example.item.custom.ScepterWorldInteractionHelper.STORAGE_LOCK_PAUSED_MESSAGE_SUPPLIER.get()
									: "§c🔒 Lock Chests ON: §7" + com.example.item.custom.ScepterKeybindLabels.get().attackFull() + " a Chest, Barrel, Shulker, or storage block (select Off in Hub to edit barriers).";
								player.sendMessage(net.minecraft.text.Text.literal(msg), true);
							}
						}
						return ActionResult.FAIL;
					}
					if (world.isClient()) {
						boolean resetModifier = com.example.item.custom.ScepterWorldInteractionHelper.CLIENT_COMMAND_MODIFIER_CHECKER != null
							&& com.example.item.custom.ScepterWorldInteractionHelper.CLIENT_COMMAND_MODIFIER_CHECKER.getAsBoolean();
						if (isBarrier && !resetModifier
								&& !com.example.item.custom.ScepterAreaSelectionHelper.isBuildClickDebounced()
								&& com.example.item.custom.ScepterWorldInteractionHelper.STORAGE_LOCK_HANDLER != null
								&& com.example.item.custom.ScepterWorldInteractionHelper.STORAGE_LOCK_HANDLER.test(pos)) {
							com.example.item.custom.ScepterAreaSelectionHelper.recordBuildClick();
							return ActionResult.FAIL;
						}
						BlockPos effectivePos = com.example.item.custom.ScepterAreaSelectionHelper.resolveBuildAreaClickPos(world, pos, direction);
						int buildStep = CommandScepterItem.handleBuildClick(player, world, stack, effectivePos, pos, resetModifier);
						if (!isBarrier && !resetModifier && buildStep > 0 && CommandScepterItem.BUILD_CORNER_ORIGIN_RECORDER != null) {
							CommandScepterItem.BUILD_CORNER_ORIGIN_RECORDER.recordOrigin(buildStep, pos, direction);
						}
						if (CommandScepterItem.BUILD_CLICK_CONSUMER != null) {
							CommandScepterItem.BUILD_CLICK_CONSUMER.run();
						}
					}
					return ActionResult.SUCCESS;
				} else if (mode == CommandMode.PATHWAY) {
					if (world.isClient()) {
						boolean resetModifier = com.example.item.custom.ScepterWorldInteractionHelper.CLIENT_COMMAND_MODIFIER_CHECKER != null
							&& com.example.item.custom.ScepterWorldInteractionHelper.CLIENT_COMMAND_MODIFIER_CHECKER.getAsBoolean();
						BlockPos effectivePos = world.getBlockState(pos).isReplaceable()
							? pos
							: ((direction != null) ? pos.offset(direction) : pos.up());
						CommandScepterItem.handlePathwayClick(player, world, stack, effectivePos, pos, resetModifier);
						if (CommandScepterItem.BUILD_CLICK_CONSUMER != null) {
							CommandScepterItem.BUILD_CLICK_CONSUMER.run();
						}
					}
					return ActionResult.SUCCESS;
				}
			}
			return ActionResult.PASS;
		});

		// Register attack entity callback:
		// 1. Prevents damaging owned minions with the Command Scepter, toggling selection instead.
		// 2. Owned minion + Shift + Left-Click assigns/clears Squad Leader escorts.
		// Note: In BUILD (BLUEPRINT) mode, left-clicking non-minion entities attacks them normally even while crouching.
		AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
			ItemStack stack = CommandScepterItem.getHeldScepter(player);
			if (!stack.isEmpty()) {
				CommandMode mode = CommandScepterItem.getMode(stack);
				if (mode == CommandMode.DEFAULT) {
					return ActionResult.PASS;
				}
				// Friendly-fire prevention: left-clicking an owned minion
				if (entity instanceof MinionEntity minion && minion.isOwner(player)) {
					if (player.isSneaking()) {
						if (!world.isClient()) {
							int assigned = CommandScepterItem.assignSelectedMinionsToLeader(player, minion);
							if (assigned == 0) {
								if (minion.hasLeader()) {
									minion.clearLeader();
									minion.setSelected(true);
									player.sendMessage(net.minecraft.text.Text.literal("§e✦ Escort cleared; minion follows master.§r"), true);
									world.playSound(null, player.getX(), player.getY(), player.getZ(), net.minecraft.sound.SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), net.minecraft.sound.SoundCategory.PLAYERS, 1.2F, 0.8F);
								} else {
									player.sendMessage(net.minecraft.text.Text.literal("§e✦ Select minions first, then Shift + Punch a minion to designate them as Squad Leader!§r"), true);
									world.playSound(null, player.getX(), player.getY(), player.getZ(), net.minecraft.sound.SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), net.minecraft.sound.SoundCategory.PLAYERS, 0.8F, 0.6F);
								}
							}
						}
						return ActionResult.SUCCESS;
					}

					if (!world.isClient()) {
						CommandScepterItem.toggleMinionSelection(player, minion);
					}
					return ActionResult.SUCCESS;
				}

				if (mode == CommandMode.DESIGN) {
					if (world.isClient()) {
						BlockPos entityPos = entity.getBlockPos();
						boolean resetModifier = com.example.item.custom.ScepterWorldInteractionHelper.CLIENT_COMMAND_MODIFIER_CHECKER != null
							&& com.example.item.custom.ScepterWorldInteractionHelper.CLIENT_COMMAND_MODIFIER_CHECKER.getAsBoolean();
						CommandScepterItem.handleDesignClick(player, world, stack, entityPos, resetModifier);
						if (CommandScepterItem.DESIGN_CLICK_CONSUMER != null) {
							CommandScepterItem.DESIGN_CLICK_CONSUMER.run();
						}
					}
					return ActionResult.SUCCESS;
				} else if (mode == CommandMode.MINE && CommandScepterItem.getMiningMode(stack) == com.example.component.MiningMode.AREA) {
					if (world.isClient()) {
						BlockPos entityPos = entity.getBlockPos();
						boolean resetModifier = com.example.item.custom.ScepterWorldInteractionHelper.CLIENT_COMMAND_MODIFIER_CHECKER != null
							&& com.example.item.custom.ScepterWorldInteractionHelper.CLIENT_COMMAND_MODIFIER_CHECKER.getAsBoolean();
						CommandScepterItem.handleMineClick(player, world, stack, entityPos, resetModifier);
						if (CommandScepterItem.MINE_CLICK_CONSUMER != null) {
							CommandScepterItem.MINE_CLICK_CONSUMER.run();
						}
					}
					return ActionResult.SUCCESS;
				} else if (mode == CommandMode.BUILD && (CommandScepterItem.getBuildingMode(stack) == com.example.component.BuildingMode.AREA || CommandScepterItem.getBuildingMode(stack) == com.example.component.BuildingMode.BARRIER)) {
					boolean isBarrierLockActive = CommandScepterItem.getBuildingMode(stack) == com.example.component.BuildingMode.BARRIER
						&& com.example.item.custom.ScepterWorldInteractionHelper.STORAGE_LOCK_MODE_ACTIVE != null
						&& com.example.item.custom.ScepterWorldInteractionHelper.STORAGE_LOCK_MODE_ACTIVE.getAsBoolean();
					if (isBarrierLockActive) {
						return ActionResult.PASS;
					}
					if (world.isClient()) {
						BlockPos entityPos = entity.getBlockPos();
						boolean resetModifier = com.example.item.custom.ScepterWorldInteractionHelper.CLIENT_COMMAND_MODIFIER_CHECKER != null
							&& com.example.item.custom.ScepterWorldInteractionHelper.CLIENT_COMMAND_MODIFIER_CHECKER.getAsBoolean();
						CommandScepterItem.handleBuildClick(player, world, stack, entityPos, entityPos, resetModifier);
						if (CommandScepterItem.BUILD_CLICK_CONSUMER != null) {
							CommandScepterItem.BUILD_CLICK_CONSUMER.run();
						}
					}
					return ActionResult.SUCCESS;
				} else if (mode == CommandMode.PATHWAY) {
					if (world.isClient()) {
						BlockPos entityPos = entity.getBlockPos();
						boolean resetModifier = com.example.item.custom.ScepterWorldInteractionHelper.CLIENT_COMMAND_MODIFIER_CHECKER != null
							&& com.example.item.custom.ScepterWorldInteractionHelper.CLIENT_COMMAND_MODIFIER_CHECKER.getAsBoolean();
						CommandScepterItem.handlePathwayClick(player, world, stack, entityPos, entityPos, resetModifier);
						if (CommandScepterItem.BUILD_CLICK_CONSUMER != null) {
							CommandScepterItem.BUILD_CLICK_CONSUMER.run();
						}
					}
					return ActionResult.SUCCESS;
				}
			}
			return ActionResult.PASS;
		});
	}
}

