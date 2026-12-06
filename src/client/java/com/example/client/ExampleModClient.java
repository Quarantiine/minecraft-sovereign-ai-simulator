package com.example.client;

import com.example.client.camera.TacticalBuildCameraController;
import com.example.client.gui.BlueprintCaptureModalScreen;
import com.example.client.gui.CommandScepterScreen;
import com.example.client.gui.MinionScreen;
import com.example.client.network.ModClientNetworking;
import com.example.client.renderer.BlueprintHologramRenderer;
import com.example.client.renderer.ClientDesignCaptureTracker;
import com.example.client.renderer.ClientMiningCaptureTracker;
import com.example.client.renderer.ClientBuildCaptureTracker;
import com.example.client.renderer.ClientStagedBlueprintTracker;
import com.example.client.renderer.MinionEntityRenderer;
import com.example.client.renderer.StagedBlueprintHudRenderer;
import com.example.client.renderer.TntProjectileRenderer;
import com.example.blueprint.BlueprintRegistry;
import com.example.blueprint.StructureBlueprint;
import com.example.component.CommandMode;
import com.example.entity.ModEntities;
import com.example.item.ModItems;
import com.example.item.custom.CommandScepterItem;
import com.example.screen.ModScreenHandlers;
import java.util.Optional;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreens;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.entity.FlyingItemEntityRenderer;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Client-specific entrypoint for the mod, loaded only on the physical Minecraft client.
 * Registers client-side entity renderers, visual hologram handlers, input hooks, and GUI screens.
 */
public class ExampleModClient implements ClientModInitializer {
	public static final Logger LOGGER = LoggerFactory.getLogger("modid-client");

	public static KeyBinding commandHubKey;
	public static KeyBinding retreatKey;
	public static KeyBinding tacticalCameraKey;

	public static long lastDesignClickTime = 0L;
	public static long lastDesignClickTick = -1L;
	public static long lastMineClickTime = 0L;
	public static long lastMineClickTick = -1L;
	public static long lastBuildClickTime = 0L;
	public static long lastBuildClickTick = -1L;
	public static long lastHeightKeyTime = 0L;

	@Override
	public void onInitializeClient() {
		LOGGER.info("Initializing Fabric 1.21 Example Mod Client");

		// Register the custom projectile renderer so the projectile renders as a spinning 3D TNT item in flight
		EntityRendererRegistry.register(ModEntities.TNT_PROJECTILE, TntProjectileRenderer::new);

		// Register cryogenic frost projectile renderer
		EntityRendererRegistry.register(ModEntities.FROST_PROJECTILE, FlyingItemEntityRenderer::new);

		// Register the Minion entity renderer with biped model, armor, and held item support
		EntityRendererRegistry.register(ModEntities.MINION, MinionEntityRenderer::new);

		// Register client-side handled screens
		HandledScreens.register(ModScreenHandlers.MINION_SCREEN_HANDLER, MinionScreen::new);

		// Wire client-side networking
		ModClientNetworking.registerClientNetworking();

		// Register 3D holographic blueprint wireframe renderer for WorldRenderEvents.AFTER_TRANSLUCENT
		MinecraftClient initClient = MinecraftClient.getInstance();
		com.example.client.renderer.ClientBlueprintGridConfig.ensureLoaded(
			initClient != null && initClient.runDirectory != null ? initClient.runDirectory.toPath() : null
		);
		BlueprintHologramRenderer.register();
		com.example.client.renderer.PathwayHologramRenderer.register();
		com.example.client.renderer.BarrierHologramRenderer.register();

		// Register the Command Hub GUI opener callback for CommandScepterItem sneak-right-click
		CommandScepterItem.SCREEN_OPENER = (player, hand, stack) -> {
			MinecraftClient.getInstance().setScreen(new CommandScepterScreen(hand, stack));
		};

		// Register the Blueprint Capture Modal opener callback for CommandScepterItem right-click in DESIGN mode
		CommandScepterItem.CAPTURE_MODAL_OPENER = (player, hand, stack, p1, p2) -> {
			if (ClientDesignCaptureTracker.hasCompleteSelection()) {
				p1 = ClientDesignCaptureTracker.getPos1();
				p2 = ClientDesignCaptureTracker.getPos2();
			} else {
				if (p1 == null) p1 = ClientDesignCaptureTracker.getPos1();
				if (p2 == null) p2 = ClientDesignCaptureTracker.getPos2();
			}
			if (p1 != null && p2 != null) {
				MinecraftClient.getInstance().setScreen(new BlueprintCaptureModalScreen(p1, p2, stack, null));
			} else if (player != null) {
				player.sendMessage(Text.literal("§c✦ Left-click two blocks to set Pos1 and Pos2 before capturing!§r"), true);
			}
		};

		// Register the Mining Area Confirm Modal opener callback for CommandScepterItem right-click in MINE AREA mode
		CommandScepterItem.MINE_MODAL_OPENER = (player, hand, stack, p1, p2) -> {
			if (ClientMiningCaptureTracker.hasCompleteSelection()) {
				p1 = ClientMiningCaptureTracker.getPos1();
				p2 = ClientMiningCaptureTracker.getPos2();
			} else {
				if (p1 == null) p1 = ClientMiningCaptureTracker.getPos1();
				if (p2 == null) p2 = ClientMiningCaptureTracker.getPos2();
			}
			if (p1 != null && p2 != null) {
				MinecraftClient.getInstance().setScreen(new com.example.client.gui.MiningConfirmModalScreen(p1, p2, stack, null));
			} else if (player != null) {
				player.sendMessage(Text.literal("§c✦ Left-click two blocks to set Pos1 and Pos2 before confirming mining area!§r"), true);
			}
		};

		// Register the Build Area Confirm Modal opener callback for CommandScepterItem right-click in BUILD AREA mode
		CommandScepterItem.BUILD_MODAL_OPENER = (player, hand, stack, p1, p2) -> {
			if (com.example.client.renderer.ClientBuildCaptureTracker.hasCompleteSelection()) {
				p1 = com.example.client.renderer.ClientBuildCaptureTracker.getPos1();
				p2 = com.example.client.renderer.ClientBuildCaptureTracker.getPos2();
			} else {
				if (p1 == null) p1 = com.example.client.renderer.ClientBuildCaptureTracker.getPos1();
				if (p2 == null) p2 = com.example.client.renderer.ClientBuildCaptureTracker.getPos2();
			}
			if (p1 != null && p2 != null) {
				MinecraftClient.getInstance().setScreen(new com.example.client.gui.BuildAreaConfirmModalScreen(p1, p2, stack, null));
			} else if (player != null) {
				player.sendMessage(Text.literal("§c✦ Left-click two blocks to set Pos1 and Pos2 before confirming area fill!§r"), true);
			}
		};

		// Hook client-side design corner stepper and resetter into CommandScepterItem for DESIGN mode
		CommandScepterItem.DESIGN_CORNER_STEPPER = ClientDesignCaptureTracker::stepCorner;
		CommandScepterItem.DESIGN_CORNER_RESETTER = ClientDesignCaptureTracker::clear;

		// Hook client-side mining corner stepper and resetter into CommandScepterItem for MINE AREA mode
		CommandScepterItem.MINE_CORNER_STEPPER = ClientMiningCaptureTracker::stepCorner;
		CommandScepterItem.MINE_CORNER_RESETTER = ClientMiningCaptureTracker::clear;

		// Hook client-side build corner stepper and resetter into CommandScepterItem for BUILD AREA mode
		CommandScepterItem.BUILD_CORNER_STEPPER = com.example.client.renderer.ClientBuildCaptureTracker::stepCorner;
		CommandScepterItem.BUILD_CORNER_RESETTER = com.example.client.renderer.ClientBuildCaptureTracker::clear;

		// Hook client-side barrier node appender, sealer, resetter, and remover into CommandScepterItem for BUILD BARRIER mode
		CommandScepterItem.BARRIER_NODE_APPENDER = com.example.client.renderer.ClientBarrierTracker::addNode;
		CommandScepterItem.BARRIER_ZONE_SEALER = com.example.client.renderer.ClientBarrierTracker::seal;
		CommandScepterItem.BARRIER_RESETTER = com.example.client.renderer.ClientBarrierTracker::clear;
		CommandScepterItem.BARRIER_PENDING_COUNT = com.example.client.renderer.ClientBarrierTracker::getPendingNodeCount;
		CommandScepterItem.BARRIER_MODAL_OPENER = (player, hand, stack) -> {
			MinecraftClient client = MinecraftClient.getInstance();
			client.execute(() -> {
				if (com.example.client.renderer.ClientBarrierTracker.getPendingNodeCount() >= 2) {
					client.setScreen(new com.example.client.gui.BarrierConfirmModalScreen(stack, null));
				}
			});
		};
		com.example.item.custom.ScepterWorldInteractionHelper.BARRIER_NODE_MOVER = (targetPos, clickedPos) -> {
			MinecraftClient client = MinecraftClient.getInstance();
			if (com.example.client.renderer.ClientBarrierTracker.isMovingNode()) {
				BlockPos dest = targetPos != null ? targetPos : clickedPos;
				com.example.client.renderer.ClientBarrierTracker.MoveCommitResult res =
					com.example.client.renderer.ClientBarrierTracker.commitMoveNode(dest);
				if (client.player != null) {
					switch (res) {
						case MOVED -> {
							client.player.sendMessage(Text.literal("§a✦ Barrier waypoint moved to [" + dest.toShortString() + "]!"), true);
							client.player.playSound(SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 1.0F, 1.25F);
						}
						case SAME_POS -> {
							client.player.sendMessage(Text.literal("§7✦ Waypoint kept at original position."), true);
							client.player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.7F, 0.9F);
						}
						case DUPLICATE_IN_ZONE -> {
							client.player.sendMessage(Text.literal("§c⚠ Another waypoint already exists there! Pick a different block or press Esc to cancel."), true);
							client.player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.8F, 0.7F);
						}
						default -> {}
					}
				}
				return true;
			}

			if (com.example.client.renderer.ClientBarrierTracker.hasPendingNodes()) {
				com.example.client.renderer.ClientBarrierTracker.SpliceResult splice =
					com.example.client.renderer.ClientBarrierTracker.trySpliceWithConfirmedNode(targetPos, clickedPos);
				if (splice.status() == com.example.client.renderer.ClientBarrierTracker.SpliceStatus.FIRST_ANCHOR_ATTACHED) {
					if (client.player != null) {
						client.player.sendMessage(
							Text.literal("§a✦ Connected to " + splice.zone().getName() + "! Click a 2nd waypoint on it to merge/expand, or Right-Click to seal separately."),
							true
						);
						client.player.playSound(SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 1.0F, 1.2F);
					}
					return true;
				}
				if (splice.status() == com.example.client.renderer.ClientBarrierTracker.SpliceStatus.SAME_ANCHOR) {
					if (client.player != null) {
						client.player.sendMessage(
							Text.literal("§e⚠ Click a DIFFERENT waypoint on " + splice.zone().getName() + " to merge!"),
							true
						);
						client.player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.8F, 0.8F);
					}
					return true;
				}
				if (splice.status() == com.example.client.renderer.ClientBarrierTracker.SpliceStatus.MERGED) {
					if (client.player != null) {
						client.player.sendMessage(
							Text.literal("§6✦ Expanded & merged into " + splice.zone().getName() + " (" + splice.zone().getNodeCount() + " perimeter nodes)!"),
							true
						);
						client.player.playSound(SoundEvents.BLOCK_BEACON_ACTIVATE, 1.0F, 1.4F);
					}
					return true;
				}
				return false;
			}

			if (com.example.client.renderer.ClientBarrierTracker.tryStartMoveConfirmedNode(targetPos, clickedPos)) {
				if (client.player != null) {
					int idx = com.example.client.renderer.ClientBarrierTracker.getMovingNodeIndex();
					client.player.sendMessage(
						Text.literal("§b✦ Moving Waypoint #" + (idx + 1) + " — Left-Click new block to place, Esc to cancel."),
						true
					);
					client.player.playSound(SoundEvents.BLOCK_AMETHYST_BLOCK_HIT, 0.9F, 1.3F);
				}
				return true;
			}
			return false;
		};
		com.example.item.custom.ScepterWorldInteractionHelper.BARRIER_MOVE_CANCELLER = () -> {
			if (com.example.client.renderer.ClientBarrierTracker.isMovingNode()) {
				com.example.client.renderer.ClientBarrierTracker.cancelMovingNode();
				MinecraftClient client = MinecraftClient.getInstance();
				if (client.player != null) {
					client.player.sendMessage(Text.literal("§e✦ Waypoint move cancelled."), true);
					client.player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.7F, 0.8F);
				}
				return true;
			}
			return false;
		};
		com.example.item.custom.ScepterWorldInteractionHelper.CLIENT_COMMAND_MODIFIER_CHECKER =
			() -> isCommandOrControlModifierDown(MinecraftClient.getInstance());
		com.example.item.custom.ScepterWorldInteractionHelper.STORAGE_LOCK_HANDLER = clickedPos -> {
			if (clickedPos == null) return false;
			boolean lockMode = com.example.client.renderer.ClientProtectedStorageTracker.isLockChestsMode()
				|| isCommandOrControlModifierDown(MinecraftClient.getInstance());
			if (!lockMode) return false;
			MinecraftClient client = MinecraftClient.getInstance();
			if (client.world == null) return false;
			net.minecraft.block.entity.BlockEntity be = client.world.getBlockEntity(clickedPos);
			boolean isStorage = com.example.entity.ai.logistics.MinionInventoryStorageHelper.isAllowedVanillaStorage(be)
				|| com.example.entity.ai.logistics.ModStorageCompat.isModdedStorage(client.world, clickedPos, be);
			if (!isStorage) return false;
			boolean currentlyLocked = com.example.client.renderer.ClientProtectedStorageTracker.isLocked(clickedPos);
			ModClientNetworking.sendToggleProtectedStorage(clickedPos);
			if (client.player != null) {
				client.player.playSound(
					currentlyLocked ? SoundEvents.BLOCK_IRON_DOOR_OPEN : SoundEvents.BLOCK_IRON_DOOR_CLOSE,
					0.85F,
					currentlyLocked ? 1.15F : 0.85F
				);
			}
			return true;
		};

		CommandScepterItem.BARRIER_CLOSER = (targetPos, clickedPos) -> {
			BlockPos closeTarget = com.example.client.renderer.ClientBarrierTracker.findCloseTarget(targetPos, clickedPos);
			if (closeTarget != null) {
				// If closing on an existing confirmed waypoint not yet in pendingNodes,
				// append it to complete the perimeter circuit!
				if (!com.example.client.renderer.ClientBarrierTracker.containsPendingNode(closeTarget)) {
					com.example.client.renderer.ClientBarrierTracker.addNode(closeTarget);
				}
				return true;
			}
			return false;
		};
		CommandScepterItem.BARRIER_RESUMER = (targetPos, clickedPos) -> {
			if (!com.example.client.renderer.ClientBarrierTracker.hasPendingNodes()) {
				BlockPos matchedNode = com.example.client.renderer.ClientBarrierTracker.findConfirmedNodeAt(targetPos, clickedPos);
				if (matchedNode != null) {
					com.example.client.renderer.ClientBarrierTracker.startExtensionFrom(matchedNode);
					MinecraftClient client = MinecraftClient.getInstance();
					if (client.player != null) {
						client.player.sendMessage(Text.literal("§6✦ Started barrier extension from [" + matchedNode.toShortString() + "]. Left-click to place points and close on any waypoint to Seal!§r"), true);
						client.player.playSound(SoundEvents.BLOCK_ENCHANTMENT_TABLE_USE, 1.0F, 1.2F);
					}
					return true;
				}
			}
			return false;
		};
		CommandScepterItem.BARRIER_REMOVER = (targetPos, clickedPos) -> {
			MinecraftClient client = MinecraftClient.getInstance();
			boolean tactical = com.example.client.camera.TacticalBuildCameraController.isEnabled();
			net.minecraft.util.math.Vec3d eyePos = null;
			net.minecraft.util.math.Vec3d lookVec = null;
			if (tactical && client.gameRenderer != null && client.gameRenderer.getCamera() != null && client.gameRenderer.getCamera().isReady()) {
				net.minecraft.client.render.Camera cam = client.gameRenderer.getCamera();
				eyePos = cam.getPos();
				lookVec = net.minecraft.util.math.Vec3d.fromPolar(cam.getPitch(), cam.getYaw());
			} else if (client.player != null) {
				eyePos = client.player.getEyePos();
				lookVec = client.player.getRotationVec(1.0F);
			}

			BlockPos removedNode = com.example.client.renderer.ClientBarrierTracker.removeNodeFromAnyBarrier(targetPos, clickedPos, eyePos, lookVec, tactical ? 96.0D : 16.0D);
			if (removedNode != null) {
				if (client.player != null) {
					client.player.sendMessage(Text.literal("§c✦ Removed Barrier Node at [" + removedNode.toShortString() + "]§r"), true);
					client.player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 1.0F, 0.8F);
				}
				return true;
			}
			return false;
		};

		// Hook client-side patrol route provider into CommandScepterItem for route cycling
		CommandScepterItem.CLIENT_ROUTE_PROVIDER = com.example.client.renderer.ClientPatrolRouteTracker::getAllRoutesList;

		CommandScepterItem.DESIGN_CLICK_CONSUMER = () -> {
			MinecraftClient mc = MinecraftClient.getInstance();
			while (mc.options.attackKey.wasPressed()) {}
			try {
				mc.options.attackKey.setPressed(false);
			} catch (Throwable ignored) {}
			lastDesignClickTime = System.currentTimeMillis();
			lastDesignClickTick = mc.world != null ? mc.world.getTime() : 0L;
			CommandScepterItem.recordDesignClick();
		};
		CommandScepterItem.MINE_CLICK_CONSUMER = () -> {
			MinecraftClient mc = MinecraftClient.getInstance();
			while (mc.options.attackKey.wasPressed()) {}
			try {
				mc.options.attackKey.setPressed(false);
			} catch (Throwable ignored) {}
			lastMineClickTime = System.currentTimeMillis();
			lastMineClickTick = mc.world != null ? mc.world.getTime() : 0L;
			CommandScepterItem.recordMineClick();
		};
		CommandScepterItem.BUILD_CLICK_CONSUMER = () -> {
			MinecraftClient mc = MinecraftClient.getInstance();
			while (mc.options.attackKey.wasPressed()) {}
			try {
				mc.options.attackKey.setPressed(false);
			} catch (Throwable ignored) {}
			lastBuildClickTime = System.currentTimeMillis();
			lastBuildClickTick = mc.world != null ? mc.world.getTime() : 0L;
			CommandScepterItem.recordBuildClick();
		};

		// Hook client-side camera raycast target resolver into CommandScepterItem
		CommandScepterItem.CLIENT_TARGET_RESOLVER = (player) ->
			TacticalBuildCameraController.getCameraTargetedBlock(MinecraftClient.getInstance(), 96.0F);

		// Hook client-side waypoint checker for PATHWAY mode into CommandScepterItem
		CommandScepterItem.CLIENT_WAYPOINT_CHECKER = (routeId, pos) -> {
			return com.example.client.renderer.ClientPatrolRouteTracker.isAnyWaypoint(pos);
		};

		com.example.item.custom.ScepterWorldInteractionHelper.CLIENT_STAGED_ANCHOR_RESOLVER = (player) ->
			ClientStagedBlueprintTracker.isActiveForPlayer(player)
				? ClientStagedBlueprintTracker.getEffectiveAnchorPos()
				: null;

		StagedBlueprintHudRenderer.register();
		com.example.client.renderer.BuildModeControlsHudRenderer.register();
		com.example.client.renderer.SquadCommandHudRenderer.register();

		// Handle close-range block right-clicks in BUILD -> BLUEPRINT mode cleanly on client
		// so Right-Click #1 stages/locks the preview and Right-Click #2 confirms construction at the nudged anchor.
		UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
			if (!world.isClient()) {
				return ActionResult.PASS;
			}
			ItemStack stack = player.getStackInHand(hand);
			if (!stack.isOf(ModItems.COMMAND_SCEPTER)) {
				return ActionResult.PASS;
			}
			MinecraftClient client = MinecraftClient.getInstance();
			boolean isSneakDown = player.isSneaking() || client.options.sneakKey.isPressed();
			if (isSneakDown) {
				return ActionResult.PASS;
			}
			if (CommandScepterItem.getMode(stack) == CommandMode.BUILD
				&& CommandScepterItem.getBuildingMode(stack) == com.example.component.BuildingMode.BARRIER
				&& hitResult != null
				&& com.example.item.custom.ScepterWorldInteractionHelper.STORAGE_LOCK_HANDLER != null) {
				if (com.example.item.custom.ScepterWorldInteractionHelper.STORAGE_LOCK_HANDLER.test(hitResult.getBlockPos())) {
					return ActionResult.CONSUME;
				}
			}
			if (CommandScepterItem.getMode(stack) == CommandMode.BUILD
				&& CommandScepterItem.getBuildingMode(stack) == com.example.component.BuildingMode.BLUEPRINT) {
				String bpId = CommandScepterItem.getBlueprintId(stack);
				if ((bpId == null || bpId.isBlank()) && !ClientStagedBlueprintTracker.isActiveForPlayer(player)) {
					return ActionResult.PASS;
				}
				if (player.getItemCooldownManager().isCoolingDown(stack.getItem())) {
					return ActionResult.CONSUME;
				}
				handleClientBlueprintRightClick(client, player, hand, stack, hitResult);
				return ActionResult.SUCCESS;
			}
			return ActionResult.PASS;
		});

		// Intercept right-clicks with the Command Scepter in BUILD, MINE, or DESIGN mode
		UseItemCallback.EVENT.register((player, world, hand) -> {
			if (!world.isClient()) {
				return TypedActionResult.pass(player.getStackInHand(hand));
			}

			ItemStack stack = player.getStackInHand(hand);
			if (!stack.isOf(ModItems.COMMAND_SCEPTER)) {
				return TypedActionResult.pass(stack);
			}

			// Sneak-right-click is reserved for Command Hub GUI (checks physical sneak key to work in flight)
			// Bypasses GUI if aiming directly at an existing waypoint in PATHWAY mode to allow deletion
			boolean isSneakDown = player.isSneaking() || MinecraftClient.getInstance().options.sneakKey.isPressed();
			if (isSneakDown) {
				CommandMode mode = CommandScepterItem.getMode(stack);
				if (mode == CommandMode.PATHWAY) {
					HitResult hit = MinecraftClient.getInstance().crosshairTarget;
					if (hit instanceof BlockHitResult blockHit && blockHit.getType() == HitResult.Type.BLOCK) {
						BlockPos clicked = blockHit.getBlockPos();
						BlockPos top = clicked.offset(blockHit.getSide());
						if (CommandScepterItem.isClientWaypoint(stack, clicked) || CommandScepterItem.isClientWaypoint(stack, top) || CommandScepterItem.isClientWaypoint(stack, clicked.up())) {
							return TypedActionResult.pass(stack);
						}
					}
				}
				MinecraftClient.getInstance().setScreen(new CommandScepterScreen(hand, stack));
				return TypedActionResult.success(stack);
			}

			if (player.getItemCooldownManager().isCoolingDown(stack.getItem())) {
				return TypedActionResult.pass(stack);
			}

			CommandMode mode = CommandScepterItem.getMode(stack);
			if (mode == CommandMode.DEFAULT) {
				return TypedActionResult.pass(stack);
			}
			if (mode == CommandMode.DESIGN) {
				BlockPos p1 = CommandScepterItem.getDesignPos1(stack);
				if (p1 == null) p1 = ClientDesignCaptureTracker.getPos1();
				BlockPos p2 = CommandScepterItem.getDesignPos2(stack);
				if (p2 == null) p2 = ClientDesignCaptureTracker.getPos2();
				if (p1 != null && p2 != null) {
					if (CommandScepterItem.CAPTURE_MODAL_OPENER != null) {
						CommandScepterItem.CAPTURE_MODAL_OPENER.openCaptureModal(player, hand, stack, p1, p2);
					} else {
						MinecraftClient.getInstance().setScreen(new BlueprintCaptureModalScreen(p1, p2, stack, null));
					}
					player.getItemCooldownManager().set(stack.getItem(), 4);
					player.swingHand(hand);
					return TypedActionResult.success(stack);
				} else {
					player.sendMessage(Text.literal("§c✦ Left-click two blocks to set Pos1 and Pos2 before capturing!§r"), true);
					player.getItemCooldownManager().set(stack.getItem(), 4);
					return TypedActionResult.success(stack);
				}
			}

			if (mode == CommandMode.MINE) {
				BlockPos p1 = CommandScepterItem.getMinePos1(stack);
				if (p1 == null) p1 = ClientMiningCaptureTracker.getPos1();
				BlockPos p2 = CommandScepterItem.getMinePos2(stack);
				if (p2 == null) p2 = ClientMiningCaptureTracker.getPos2();
				if (p1 != null && p2 != null) {
					if (CommandScepterItem.MINE_MODAL_OPENER != null) {
						CommandScepterItem.MINE_MODAL_OPENER.openMineModal(player, hand, stack, p1, p2);
					} else {
						MinecraftClient.getInstance().setScreen(new com.example.client.gui.MiningConfirmModalScreen(p1, p2, stack, null));
					}
					player.getItemCooldownManager().set(stack.getItem(), 4);
					player.swingHand(hand);
					return TypedActionResult.success(stack);
				} else {
					player.sendMessage(Text.literal("§c✦ Left-click two blocks to set Pos1 and Pos2 before confirming mining area!§r"), true);
					player.getItemCooldownManager().set(stack.getItem(), 4);
					return TypedActionResult.success(stack);
				}
			}

			if (mode == CommandMode.BUILD) {
				if (CommandScepterItem.getBuildingMode(stack) == com.example.component.BuildingMode.AREA) {
					BlockPos p1 = CommandScepterItem.getBuildPos1(stack);
					if (p1 == null) p1 = com.example.client.renderer.ClientBuildCaptureTracker.getPos1();
					BlockPos p2 = CommandScepterItem.getBuildPos2(stack);
					if (p2 == null) p2 = com.example.client.renderer.ClientBuildCaptureTracker.getPos2();
					if (p1 != null && p2 != null) {
						if (CommandScepterItem.BUILD_MODAL_OPENER != null) {
							CommandScepterItem.BUILD_MODAL_OPENER.openBuildModal(player, hand, stack, p1, p2);
						} else {
							MinecraftClient.getInstance().setScreen(new com.example.client.gui.BuildAreaConfirmModalScreen(p1, p2, stack, null));
						}
						player.getItemCooldownManager().set(stack.getItem(), 4);
						player.swingHand(hand);
						return TypedActionResult.success(stack);
					} else {
						player.sendMessage(Text.literal("§c✦ Left-click two blocks to set Pos1 and Pos2 before confirming area fill!§r"), true);
						player.getItemCooldownManager().set(stack.getItem(), 4);
						return TypedActionResult.success(stack);
					}
				} else if (CommandScepterItem.getBuildingMode(stack) == com.example.component.BuildingMode.BARRIER) {
					return TypedActionResult.pass(stack);
				} else {
					String bpId = CommandScepterItem.getBlueprintId(stack);
					if ((bpId == null || bpId.isBlank()) && !ClientStagedBlueprintTracker.isActiveForPlayer(player)) {
						return TypedActionResult.pass(stack);
					}
					// Strictly BLUEPRINT mode: two-step staging then confirm
					handleClientBlueprintRightClick(MinecraftClient.getInstance(), player, hand, stack, null);
					return TypedActionResult.success(stack);
				}
			}

			return TypedActionResult.pass(stack);
		});

		// Register keybind V to open Command Hub GUI
		commandHubKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
			"key.modid-mmcli-agent-modding.command_hub",
			InputUtil.Type.KEYSYM,
			GLFW.GLFW_KEY_V,
			"category.modid-mmcli-agent-modding.general"
		));

		// Register keybind R for Panic Retreat / Regroup (or Blueprint Rotation in BUILD mode)
		retreatKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
			"key.modid-mmcli-agent-modding.retreat",
			InputUtil.Type.KEYSYM,
			GLFW.GLFW_KEY_R,
			"category.modid-mmcli-agent-modding.general"
		));

		// Register keybind H for Tactical Camera Zoom & Toggle
		tacticalCameraKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
			"key.modid-mmcli-agent-modding.tactical_camera",
			InputUtil.Type.KEYSYM,
			GLFW.GLFW_KEY_H,
			"category.modid-mmcli-agent-modding.general"
		));

		// Tick handler for flight, staging validity, and keybinds
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			BuildFlightManager.tick(client);
			ClientStagedBlueprintTracker.validateOrClear(client);
			if (com.example.client.renderer.ClientBarrierTracker.isMovingNode()) {
				ItemStack held = client.player != null ? CommandScepterItem.getHeldScepter(client.player) : ItemStack.EMPTY;
				boolean inBarrier = !held.isEmpty()
					&& CommandScepterItem.getMode(held) == CommandMode.BUILD
					&& CommandScepterItem.getBuildingMode(held) == com.example.component.BuildingMode.BARRIER;
				if (client.player == null || !client.player.isAlive() || client.player.isSpectator() || !inBarrier) {
					com.example.client.renderer.ClientBarrierTracker.cancelMovingNode();
				}
			}

			while (tacticalCameraKey.wasPressed()) {
				com.example.client.camera.TacticalBuildCameraController.cycleZoomPreset();
				if (client.player != null) {
					boolean on = com.example.client.camera.TacticalBuildCameraController.isEnabled();
					client.player.sendMessage(
						Text.literal("§b📷 Tactical Camera: " + (on ? "§aACTIVE" : "§cDISABLED")),
						true
					);
				}
			}

			while (retreatKey.wasPressed()) {
				if (client.player != null) {
					ItemStack heldScepter = CommandScepterItem.getHeldScepter(client.player);
					if (!heldScepter.isEmpty() && CommandScepterItem.getMode(heldScepter) == CommandMode.BUILD && CommandScepterItem.getBuildingMode(heldScepter) == com.example.component.BuildingMode.BLUEPRINT) {
						// In BUILD (BLUEPRINT) mode: pressing R rotates the blueprint 90° clockwise!
						CommandScepterItem.cycleRotation(heldScepter, client.player);
						ModClientNetworking.sendUpdateScepter(
							CommandMode.BUILD,
							CommandScepterItem.getBlueprintId(heldScepter),
							CommandScepterItem.getTargetSquad(heldScepter),
							CommandScepterItem.getRotationIndex(heldScepter),
							false
						);
					} else if (!heldScepter.isEmpty() && CommandScepterItem.getMode(heldScepter) == CommandMode.BUILD && CommandScepterItem.getBuildingMode(heldScepter) == com.example.component.BuildingMode.AREA) {
						// In BUILD (AREA) mode: pressing R cycles block facing 90° clockwise; Cmd/Ctrl+R toggles Half/Axis!
						boolean cmdOrCtrlDown = isCommandOrControlModifierDown(client);
						if (cmdOrCtrlDown) {
							com.example.client.renderer.ClientBuildCaptureTracker.toggleInvertedHalf();
							boolean inverted = com.example.client.renderer.ClientBuildCaptureTracker.isInvertedHalf();
							client.player.sendMessage(
								Text.literal("§3⬍ Area Fill Half: " + (inverted ? "§eTop / Inverted (Roof)" : "§aBottom / Normal (Step)")),
								true
							);
						} else {
							com.example.client.renderer.ClientBuildCaptureTracker.cycleFacing();
							net.minecraft.util.math.Direction facing = com.example.client.renderer.ClientBuildCaptureTracker.getFacing();
							String dirName = facing.asString().substring(0, 1).toUpperCase() + facing.asString().substring(1);
							String arrow = com.example.blueprint.BlockOrientationHelper.getDirectionArrow(facing);
							client.player.sendMessage(
								Text.literal("§3⟳ Area Fill Facing: §e" + dirName + " " + arrow),
								true
							);
						}
						client.player.playSound(net.minecraft.sound.SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 0.7F, 1.4F);
					} else {
						boolean isEmergency = isCommandOrControlModifierDown(client);
						com.example.component.SquadGroup squad = !heldScepter.isEmpty() ? CommandScepterItem.getTargetSquad(heldScepter) : com.example.component.SquadGroup.ALL;
						ModClientNetworking.sendRetreat(squad, isEmergency);
						com.example.client.renderer.ClientConstructionTracker.clear();
					}
				}
			}

			while (commandHubKey.wasPressed()) {
				if (client.player != null) {
					ItemStack mainStack = client.player.getMainHandStack();
					ItemStack offStack = client.player.getOffHandStack();
					if (mainStack.isOf(ModItems.COMMAND_SCEPTER)) {
						client.setScreen(new CommandScepterScreen(Hand.MAIN_HAND, mainStack));
					} else if (offStack.isOf(ModItems.COMMAND_SCEPTER)) {
						client.setScreen(new CommandScepterScreen(Hand.OFF_HAND, offStack));
					} else {
						ItemStack invStack = null;
						for (int i = 0; i < client.player.getInventory().size(); i++) {
							ItemStack s = client.player.getInventory().getStack(i);
							if (s.isOf(ModItems.COMMAND_SCEPTER)) {
								invStack = s;
								break;
							}
						}
						if (invStack != null) {
							client.setScreen(new CommandScepterScreen(Hand.MAIN_HAND, invStack));
						} else {
							client.player.sendMessage(
								Text.translatable("message.modid-mmcli-agent-modding.scepter_required"),
								true
							);
						}
					}
				}
			}

			// In DESIGN and MINE AREA modes: Keyboard shortcuts for height adjustment ([ / ] and PageUp / PageDown)
			if (client.player != null && client.currentScreen == null && client.getWindow() != null) {
				ItemStack heldScepter = CommandScepterItem.getHeldScepter(client.player);
				if (!heldScepter.isEmpty()) {
					CommandMode heldMode = CommandScepterItem.getMode(heldScepter);
					if (heldMode == CommandMode.DESIGN) {
						long win = client.getWindow().getHandle();
						long now = System.currentTimeMillis();
						if (now - lastHeightKeyTime >= 150L) {
							boolean upPressed = InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_RIGHT_BRACKET)
								|| InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_PAGE_UP);
							boolean downPressed = InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_LEFT_BRACKET)
								|| InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_PAGE_DOWN);
							if (upPressed || downPressed) {
								int step = upPressed ? 1 : -1;
								boolean cmdOrCtrl = net.minecraft.client.gui.screen.Screen.hasControlDown()
									|| (MinecraftClient.IS_SYSTEM_MAC
										? (InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_LEFT_SUPER) || InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_RIGHT_SUPER))
										: (InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_LEFT_CONTROL) || InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_RIGHT_CONTROL)));
								if (cmdOrCtrl) step *= 5;
								int newH = ClientDesignCaptureTracker.adjustHeight(step);
								if (newH > 0 && ClientDesignCaptureTracker.getPos1() != null && ClientDesignCaptureTracker.getPos2() != null) {
									int minY = Math.min(ClientDesignCaptureTracker.getPos1().getY(), ClientDesignCaptureTracker.getPos2().getY());
									int maxY = Math.max(ClientDesignCaptureTracker.getPos1().getY(), ClientDesignCaptureTracker.getPos2().getY());
									client.player.sendMessage(
										Text.literal("§d✦ Design Box Height: §f" + newH + " blocks §8(Y: " + minY + " → " + maxY + ") §8| §7" + ClientDesignCaptureTracker.getDimensionString()),
										true
									);
									client.player.playSound(net.minecraft.sound.SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 0.7F, 1.2F);
								}
								lastHeightKeyTime = now;
							}
						}
					} else if (heldMode == CommandMode.MINE && CommandScepterItem.getMiningMode(heldScepter) == com.example.component.MiningMode.AREA) {
						long win = client.getWindow().getHandle();
						long now = System.currentTimeMillis();
						if (now - lastHeightKeyTime >= 150L) {
							boolean upPressed = InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_RIGHT_BRACKET)
								|| InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_PAGE_UP);
							boolean downPressed = InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_LEFT_BRACKET)
								|| InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_PAGE_DOWN);
							if (upPressed || downPressed) {
								int step = upPressed ? 1 : -1;
								boolean cmdOrCtrl = net.minecraft.client.gui.screen.Screen.hasControlDown()
									|| (MinecraftClient.IS_SYSTEM_MAC
										? (InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_LEFT_SUPER) || InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_RIGHT_SUPER))
										: (InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_LEFT_CONTROL) || InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_RIGHT_CONTROL)));
								if (cmdOrCtrl) step *= 5;
								int newH = ClientMiningCaptureTracker.adjustHeight(step);
								if (newH > 0 && ClientMiningCaptureTracker.getPos1() != null && ClientMiningCaptureTracker.getPos2() != null) {
									int minY = Math.min(ClientMiningCaptureTracker.getPos1().getY(), ClientMiningCaptureTracker.getPos2().getY());
									int maxY = Math.max(ClientMiningCaptureTracker.getPos1().getY(), ClientMiningCaptureTracker.getPos2().getY());
									String depthStr = ClientMiningCaptureTracker.isUnderground() ? " §c[↓ " + ClientMiningCaptureTracker.getUndergroundDepth() + "b deep]" : "";
									client.player.sendMessage(
										Text.literal("§6✦ Mining Box Height: §f" + newH + " blocks §8(Y: " + minY + " → " + maxY + ")" + depthStr + " §8| §e" + ClientMiningCaptureTracker.getDimensionString()),
										true
									);
									client.player.playSound(net.minecraft.sound.SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 0.7F, 1.4F);
								}
								lastHeightKeyTime = now;
							}
						}
					} else if (CommandScepterItem.getMode(heldScepter) == CommandMode.BUILD && CommandScepterItem.getBuildingMode(heldScepter) == com.example.component.BuildingMode.AREA) {
						long win = client.getWindow().getHandle();
						long now = System.currentTimeMillis();
						if (now - lastHeightKeyTime >= 150L) {
							boolean upPressed = InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_RIGHT_BRACKET)
								|| InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_PAGE_UP);
							boolean downPressed = InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_LEFT_BRACKET)
								|| InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_PAGE_DOWN);
							if (upPressed || downPressed) {
								int step = upPressed ? 1 : -1;
								boolean cmdOrCtrl = net.minecraft.client.gui.screen.Screen.hasControlDown()
									|| (MinecraftClient.IS_SYSTEM_MAC
										? (InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_LEFT_SUPER) || InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_RIGHT_SUPER))
										: (InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_LEFT_CONTROL) || InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_RIGHT_CONTROL)));
								if (cmdOrCtrl) step *= 5;
								int newH = ClientBuildCaptureTracker.adjustHeight(step);
								if (newH > 0 && ClientBuildCaptureTracker.getPos1() != null && ClientBuildCaptureTracker.getPos2() != null) {
									int minY = Math.min(ClientBuildCaptureTracker.getPos1().getY(), ClientBuildCaptureTracker.getPos2().getY());
									int maxY = Math.max(ClientBuildCaptureTracker.getPos1().getY(), ClientBuildCaptureTracker.getPos2().getY());
									String depthStr = ClientBuildCaptureTracker.isUnderground() ? " §c[↓ " + ClientBuildCaptureTracker.getUndergroundDepth() + "b deep]" : "";
									client.player.sendMessage(
										Text.literal("§b✦ Build Box Height: §f" + newH + " blocks §8(Y: " + minY + " → " + maxY + ")" + depthStr + " §8| §e" + ClientBuildCaptureTracker.getDimensionString()),
										true
									);
									client.player.playSound(net.minecraft.sound.SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 0.7F, 1.4F);
								}
								lastHeightKeyTime = now;
							}
						}
					} else if (CommandScepterItem.getMode(heldScepter) == CommandMode.BUILD && CommandScepterItem.getBuildingMode(heldScepter) == com.example.component.BuildingMode.BARRIER) {
						long win = client.getWindow().getHandle();
						long now = System.currentTimeMillis();
						if (now - lastHeightKeyTime >= 150L) {
							boolean upPressed = InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_RIGHT_BRACKET)
								|| InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_PAGE_UP);
							boolean downPressed = InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_LEFT_BRACKET)
								|| InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_PAGE_DOWN);
							if (upPressed || downPressed) {
								int step = upPressed ? 1 : -1;
								boolean cmdOrCtrl = net.minecraft.client.gui.screen.Screen.hasControlDown()
									|| (MinecraftClient.IS_SYSTEM_MAC
										? (InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_LEFT_SUPER) || InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_RIGHT_SUPER))
										: (InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_LEFT_CONTROL) || InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_RIGHT_CONTROL)));
								if (cmdOrCtrl) step *= 5;
								int newH = com.example.client.renderer.ClientBarrierTracker.adjustHeight(step);
								if (com.example.client.renderer.ClientBarrierTracker.hasPendingNodes()) {
									client.player.sendMessage(
										Text.literal("§6✦ Barrier Height: §f" + newH + " blocks §8(Y: "
											+ com.example.client.renderer.ClientBarrierTracker.getMinY() + " → "
											+ com.example.client.renderer.ClientBarrierTracker.getMaxY() + ")"),
										true
									);
									client.player.playSound(net.minecraft.sound.SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 0.7F, 1.3F);
								}
								lastHeightKeyTime = now;
							}
						}
					}
				}
			}

			// Left-click / Attack key handling:
			// In DESIGN / MINE AREA / BUILD AREA / BUILD BARRIER modes: Cmd/Ctrl + Left-Click resets corners/draft.
			// In other modes: Cmd/Ctrl + Left-Click deselects all minions.
			// In BUILD BLUEPRINT mode: standard Minecraft hit/break; rotation handled via R key or GUI.
			if (client.player != null && client.options.attackKey.wasPressed()) {
				ItemStack heldScepter = CommandScepterItem.getHeldScepter(client.player);
				if (!heldScepter.isEmpty()) {
					CommandMode heldMode = CommandScepterItem.getMode(heldScepter);
					boolean cmdOrCtrlDown = isCommandOrControlModifierDown(client);

					if (heldMode == CommandMode.DESIGN) {
						long currentTick = client.world != null ? client.world.getTime() : 0L;
						long currentTime = System.currentTimeMillis();
						if (currentTick == lastDesignClickTick || (currentTime - lastDesignClickTime) < 350L || CommandScepterItem.isDesignClickDebounced()) {
							while (client.options.attackKey.wasPressed()) {}
						} else {
							// Tactical camera extended-range raycasting (blocks beyond normal reach)
							boolean tacticalActive = com.example.client.camera.TacticalBuildCameraController.isEnabled();
							if (tacticalActive) {
								BlockHitResult hit = TacticalBuildCameraController.getCameraTargetedBlock(client, 96.0F);
								if (hit != null && hit.getType() == HitResult.Type.BLOCK) {
									BlockPos clicked = hit.getBlockPos();
									BlockPos effectiveClicked = (client.world != null && client.world.getBlockState(clicked).isReplaceable())
										? clicked
										: (hit.getSide() != null ? clicked.offset(hit.getSide()) : clicked.up());
									lastDesignClickTick = currentTick;
									lastDesignClickTime = currentTime;
									while (client.options.attackKey.wasPressed()) {}
									try {
										client.options.attackKey.setPressed(false);
									} catch (Throwable ignored) {}
									CommandScepterItem.handleDesignClick(client.player, client.world, heldScepter, effectiveClicked, cmdOrCtrlDown);
								}
							} else if (cmdOrCtrlDown) {
								// Open-air Cmd/Ctrl + Left-Click reset (AttackBlockCallback only fires for targeted blocks)
								if (client.crosshairTarget == null || client.crosshairTarget.getType() != HitResult.Type.BLOCK) {
									lastDesignClickTick = currentTick;
									lastDesignClickTime = currentTime;
									while (client.options.attackKey.wasPressed()) {}
									try {
										client.options.attackKey.setPressed(false);
									} catch (Throwable ignored) {}
									CommandScepterItem.handleDesignReset(client.player, client.world, heldScepter);
								}
							}
						}
					} else if (heldMode == CommandMode.MINE && CommandScepterItem.getMiningMode(heldScepter) == com.example.component.MiningMode.AREA) {
						long currentTick = client.world != null ? client.world.getTime() : 0L;
						long currentTime = System.currentTimeMillis();
						if (currentTick == lastMineClickTick || (currentTime - lastMineClickTime) < 350L || CommandScepterItem.isMineClickDebounced()) {
							while (client.options.attackKey.wasPressed()) {}
						} else {
							// Tactical camera extended-range raycasting (blocks beyond normal reach)
							boolean tacticalActive = com.example.client.camera.TacticalBuildCameraController.isEnabled();
							if (tacticalActive) {
								BlockHitResult hit = TacticalBuildCameraController.getCameraTargetedBlock(client, 96.0F);
								if (hit != null && hit.getType() == HitResult.Type.BLOCK) {
									BlockPos clicked = hit.getBlockPos();
									BlockPos effectiveClicked = (client.world != null && client.world.getBlockState(clicked).isReplaceable())
										? clicked
										: (hit.getSide() != null ? clicked.offset(hit.getSide()) : clicked.up());
									lastMineClickTick = currentTick;
									lastMineClickTime = currentTime;
									while (client.options.attackKey.wasPressed()) {}
									try {
										client.options.attackKey.setPressed(false);
									} catch (Throwable ignored) {}
									CommandScepterItem.handleMineClick(client.player, client.world, heldScepter, effectiveClicked, cmdOrCtrlDown);
								}
							} else if (cmdOrCtrlDown) {
								// Open-air Cmd/Ctrl + Left-Click reset (AttackBlockCallback only fires for targeted blocks)
								if (client.crosshairTarget == null || client.crosshairTarget.getType() != HitResult.Type.BLOCK) {
									lastMineClickTick = currentTick;
									lastMineClickTime = currentTime;
									while (client.options.attackKey.wasPressed()) {}
									try {
										client.options.attackKey.setPressed(false);
									} catch (Throwable ignored) {}
									CommandScepterItem.handleMineReset(client.player, client.world, heldScepter);
								}
							}
						}
					} else if (heldMode.ordinal() == CommandMode.BUILD.ordinal() && CommandScepterItem.getBuildingMode(heldScepter) == com.example.component.BuildingMode.BARRIER) {
						long currentTick = client.world != null ? client.world.getTime() : 0L;
						long currentTime = System.currentTimeMillis();
						if (currentTick == lastBuildClickTick || (currentTime - lastBuildClickTime) < 350L || CommandScepterItem.isBuildClickDebounced()) {
							while (client.options.attackKey.wasPressed()) {}
						} else {
							// Tactical camera extended-range raycasting
							boolean tacticalActive = com.example.client.camera.TacticalBuildCameraController.isEnabled();
							if (tacticalActive) {
								BlockHitResult hit = TacticalBuildCameraController.getCameraTargetedBlock(client, 96.0F);
								lastBuildClickTick = currentTick;
								lastBuildClickTime = currentTime;
								while (client.options.attackKey.wasPressed()) {}
								try {
									client.options.attackKey.setPressed(false);
								} catch (Throwable ignored) {}
								if (hit != null && hit.getType() == HitResult.Type.BLOCK) {
									BlockPos clicked = hit.getBlockPos();
									BlockPos effectiveClicked = (client.world != null && client.world.getBlockState(clicked).isReplaceable())
										? clicked
										: (hit.getSide() != null ? clicked.offset(hit.getSide()) : clicked.up());
									CommandScepterItem.handleBuildClick(client.player, client.world, heldScepter, effectiveClicked, clicked, cmdOrCtrlDown);
								} else {
									CommandScepterItem.handleBuildClick(client.player, client.world, heldScepter, null, null, cmdOrCtrlDown);
								}
							} else if (cmdOrCtrlDown || (client.crosshairTarget == null || client.crosshairTarget.getType() != HitResult.Type.BLOCK)) {
								// Open-air Left-Click:
								lastBuildClickTick = currentTick;
								lastBuildClickTime = currentTime;
								while (client.options.attackKey.wasPressed()) {}
								try {
									client.options.attackKey.setPressed(false);
								} catch (Throwable ignored) {}
								if (cmdOrCtrlDown) {
									CommandScepterItem.handleBuildReset(client.player, client.world, heldScepter);
								} else {
									CommandScepterItem.handleBuildClick(client.player, client.world, heldScepter, null, null, false);
								}
							}
						}
					} else if (heldMode.ordinal() == CommandMode.BUILD.ordinal() && CommandScepterItem.getBuildingMode(heldScepter) == com.example.component.BuildingMode.AREA) {
						long currentTick = client.world != null ? client.world.getTime() : 0L;
						long currentTime = System.currentTimeMillis();
						if (currentTick == lastBuildClickTick || (currentTime - lastBuildClickTime) < 350L || CommandScepterItem.isBuildClickDebounced()) {
							while (client.options.attackKey.wasPressed()) {}
						} else {
							// Tactical camera extended-range raycasting (blocks beyond normal reach)
							boolean tacticalActive = com.example.client.camera.TacticalBuildCameraController.isEnabled();
							if (tacticalActive) {
								BlockHitResult hit = TacticalBuildCameraController.getCameraTargetedBlock(client, 96.0F);
								if (hit != null && hit.getType() == HitResult.Type.BLOCK) {
									BlockPos clicked = hit.getBlockPos();
									BlockPos effectiveClicked = (client.world != null && client.world.getBlockState(clicked).isReplaceable())
										? clicked
										: (hit.getSide() != null ? clicked.offset(hit.getSide()) : clicked.up());
									lastBuildClickTick = currentTick;
									lastBuildClickTime = currentTime;
									while (client.options.attackKey.wasPressed()) {}
									try {
										client.options.attackKey.setPressed(false);
									} catch (Throwable ignored) {}
									CommandScepterItem.handleBuildClick(client.player, client.world, heldScepter, effectiveClicked, cmdOrCtrlDown);
								}
							} else if (cmdOrCtrlDown) {
								// Open-air Cmd/Ctrl + Left-Click reset (AttackBlockCallback only fires for targeted blocks)
								if (client.crosshairTarget == null || client.crosshairTarget.getType() != HitResult.Type.BLOCK) {
									lastBuildClickTick = currentTick;
									lastBuildClickTime = currentTime;
									while (client.options.attackKey.wasPressed()) {}
									try {
										client.options.attackKey.setPressed(false);
									} catch (Throwable ignored) {}
									CommandScepterItem.handleBuildReset(client.player, client.world, heldScepter);
								}
							}
						}
					} else if (cmdOrCtrlDown) {
						ModClientNetworking.sendDeselectAllMinions();
					}
				}
			}
		});
	}

	/**
	 * Executes the two-step {@code BUILD -> BLUEPRINT} right-click flow:
	 * <ol>
	 *   <li><b>Right-Click #1 (not staged):</b> Locks the hologram preview at the targeted ground anchor so the user can fine-tune position with arrow keys.</li>
	 *   <li><b>Right-Click #2 (already staged):</b> Dispatches {@code AnchorConstructionPayload} with {@code exactAnchor = true} to start minion construction at the nudged coordinate.</li>
	 * </ol>
	 */
	private static void handleClientBlueprintRightClick(
		MinecraftClient client,
		PlayerEntity player,
		Hand hand,
		ItemStack stack,
		BlockHitResult fallbackHit
	) {
		if (client == null || player == null || player.getItemCooldownManager().isCoolingDown(stack.getItem())) {
			return;
		}

		if (ClientStagedBlueprintTracker.isActiveForPlayer(player)) {
			// Require releasing the use key after Right-Click #1 before Right-Click #2 can confirm
			if (ClientStagedBlueprintTracker.isAwaitingReleaseAfterStage()) {
				return;
			}
			BlockPos finalAnchor = ClientStagedBlueprintTracker.getEffectiveAnchorPos();
			if (finalAnchor == null) {
				ClientStagedBlueprintTracker.clear();
				return;
			}
			double distSq = player.squaredDistanceTo(
				finalAnchor.getX() + 0.5D,
				finalAnchor.getY() + 0.5D,
				finalAnchor.getZ() + 0.5D
			);
			if (distSq > 128.0D * 128.0D) {
				player.sendMessage(Text.literal("§c⚠ Staged blueprint is too far away (>128m). Move closer or press Esc to cancel."), true);
				player.getItemCooldownManager().set(stack.getItem(), 5);
				return;
			}

			ModClientNetworking.sendAnchorConstruction(finalAnchor, Direction.UP, false, true);
			ClientStagedBlueprintTracker.clear();
			player.getItemCooldownManager().set(stack.getItem(), 10);
			player.swingHand(hand);
			if (client.world != null) {
				client.world.playSound(player, finalAnchor, SoundEvents.BLOCK_STONE_PLACE, SoundCategory.BLOCKS, 1.0F, 1.0F);
			}
			player.sendMessage(Text.literal("§a✦ Construction anchored at " + finalAnchor.toShortString() + "! Minions dispatched."), true);
			return;
		}

		String blueprintId = CommandScepterItem.getBlueprintId(stack);
		StructureBlueprint bp = BlueprintRegistry.get(blueprintId).orElse(null);
		if (bp == null || bp.getBlockCount() == 0) {
			player.sendMessage(Text.literal("§c⚠ No valid blueprint selected! Select or capture a blueprint first."), true);
			player.getItemCooldownManager().set(stack.getItem(), 5);
			return;
		}

		BlockHitResult hit = TacticalBuildCameraController.getCameraTargetedBlock(client, 96.0F);
		if (hit == null || hit.getType() != HitResult.Type.BLOCK) {
			hit = fallbackHit;
		}
		if (hit != null && hit.getType() == HitResult.Type.BLOCK && client.world != null) {
			BlockPos clickedPos = hit.getBlockPos();
			Direction side = hit.getSide();
			BlockPos baseAnchor = client.world.getBlockState(clickedPos).isReplaceable() ? clickedPos : clickedPos.offset(side);
			double distSq = player.squaredDistanceTo(
				baseAnchor.getX() + 0.5D,
				baseAnchor.getY() + 0.5D,
				baseAnchor.getZ() + 0.5D
			);
			if (distSq > 128.0D * 128.0D) {
				player.sendMessage(Text.literal("§c⚠ Target is beyond 128m command range — move closer before staging."), true);
				player.getItemCooldownManager().set(stack.getItem(), 4);
				return;
			}
			String dimKey = client.world.getRegistryKey().getValue().toString();
			ClientStagedBlueprintTracker.stage(blueprintId, baseAnchor, dimKey);
			player.getItemCooldownManager().set(stack.getItem(), 4);
			player.swingHand(hand);
			client.world.playSound(player, baseAnchor, SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.BLOCKS, 0.9F, 1.15F);
			String verticalMod = MinecraftClient.IS_SYSTEM_MAC ? "Cmd" : "Ctrl";
			player.sendMessage(
				Text.literal("§6✦ Blueprint staged! §eArrows §7to move, §e" + verticalMod + "+↑/↓ §7height, §eRMB §7confirm, §cEsc §7cancel."),
				true
			);
		}
	}

	/**
	 * Returns true if the platform command/control modifier ({@code Cmd} or {@code Ctrl} on macOS,
	 * {@code Ctrl} on Windows/Linux) is currently held.
	 */
	public static boolean isCommandOrControlModifierDown(MinecraftClient client) {
		if (client == null || client.getWindow() == null) {
			return false;
		}
		long win = client.getWindow().getHandle();
		return net.minecraft.client.gui.screen.Screen.hasControlDown()
			|| InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_LEFT_CONTROL)
			|| InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_RIGHT_CONTROL)
			|| (MinecraftClient.IS_SYSTEM_MAC
				&& (InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_LEFT_SUPER)
					|| InputUtil.isKeyPressed(win, GLFW.GLFW_KEY_RIGHT_SUPER)));
	}
}
