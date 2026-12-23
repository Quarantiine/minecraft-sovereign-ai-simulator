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
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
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
	private static boolean lastSentPathwayCustomizing = false;

	private static boolean isPathwayCustomizationScreen(net.minecraft.client.gui.screen.Screen screen) {
		return screen instanceof com.example.client.gui.PathwayConfirmModalScreen
			|| screen instanceof com.example.client.gui.PatrolRouteEditModalScreen
			|| screen instanceof com.example.client.gui.PatrolRouteSearchModalScreen
			|| (screen instanceof com.example.client.gui.CommandScepterScreen cs
				&& cs.getSelectedMode() == CommandMode.PATHWAY);
	}

	private static boolean isClientCustomizingPathway(MinecraftClient client) {
		return com.example.client.renderer.ClientPatrolRouteTracker.hasPendingNodes()
			|| com.example.client.renderer.ClientPatrolRouteTracker.isMovingNode()
			|| (client != null && isPathwayCustomizationScreen(client.currentScreen));
	}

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
		com.example.client.renderer.SectorCallHologramRenderer.register();

		// Register live client keybind label resolver for HUDs, holograms, screens, and tooltips
		com.example.item.custom.ScepterKeybindLabels.registerClientResolver(() -> ClientKeybindLabels.captureCurrent(MinecraftClient.getInstance()));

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
				String atk = ClientKeybindLabels.get().attackFull();
				player.sendMessage(Text.literal("§c✦ " + atk + " two blocks to set Pos1 and Pos2 before capturing!§r"), true);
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
				String atk = ClientKeybindLabels.get().attackFull();
				player.sendMessage(Text.literal("§c✦ " + atk + " two blocks to set Pos1 and Pos2 before confirming mining area!§r"), true);
			}
		};

		// Register the Build Area Confirm Modal opener callback for CommandScepterItem right-click in BUILD AREA mode
		CommandScepterItem.BUILD_MODAL_OPENER = (player, hand, stack, p1, p2) -> {
			MinecraftClient client = MinecraftClient.getInstance();
			if (tryOpenUnfinishedBlueprintModal(client, player, stack)) {
				return;
			}
			if (com.example.client.renderer.ClientBuildCaptureTracker.hasCompleteSelection()) {
				p1 = com.example.client.renderer.ClientBuildCaptureTracker.getPos1();
				p2 = com.example.client.renderer.ClientBuildCaptureTracker.getPos2();
			} else {
				if (p1 == null) p1 = com.example.client.renderer.ClientBuildCaptureTracker.getPos1();
				if (p2 == null) p2 = com.example.client.renderer.ClientBuildCaptureTracker.getPos2();
			}
			if (p1 != null && p2 != null) {
				client.setScreen(new com.example.client.gui.BuildAreaConfirmModalScreen(p1, p2, stack, null));
			} else if (player != null) {
				String atk = ClientKeybindLabels.get().attackFull();
				player.sendMessage(Text.literal("§c✦ " + atk + " two blocks to set Pos1 and Pos2 before confirming area fill!§r"), true);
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
		CommandScepterItem.BUILD_CORNER_ORIGIN_RECORDER = com.example.client.renderer.ClientBuildCaptureTracker::recordCornerClickOrigin;
		CommandScepterItem.CLIENT_BUILD_FILL_BLOCK_SUPPLIER = () -> {
			net.minecraft.util.Identifier selId = com.example.client.renderer.ClientBuildCaptureTracker.getLastSelectedBlockId();
			return selId != null ? net.minecraft.registry.Registries.BLOCK.getOrEmpty(selId).orElse(null) : null;
		};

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
						String use = ClientKeybindLabels.get().useFull();
						client.player.sendMessage(
							Text.literal("§a✦ Connected to " + splice.zone().getName() + "! Click a 2nd waypoint on it to merge/expand, or " + use + " to seal separately."),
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
					String atk = ClientKeybindLabels.get().attackFull();
					client.player.sendMessage(
						Text.literal("§b✦ Moving Waypoint #" + (idx + 1) + " — " + atk + " new block to place, Esc to cancel."),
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
		com.example.item.custom.ScepterWorldInteractionHelper.CLIENT_FLIGHT_ALLOWED_CHECKER =
			com.example.client.config.ClientServerConfigTracker::isFlightAllowed;
		com.example.item.custom.ScepterWorldInteractionHelper.CLIENT_FLIGHT_ACTIVE_CHECKER =
			BuildFlightManager::isFlightActive;
		com.example.item.custom.ScepterWorldInteractionHelper.STORAGE_LOCK_MODE_ACTIVE =
			com.example.client.renderer.ClientProtectedStorageTracker::isLockChestsMode;
		com.example.item.custom.ScepterWorldInteractionHelper.STORAGE_LOCK_PAUSED_MESSAGE_SUPPLIER = () -> {
			String atk = ClientKeybindLabels.get().attackFull();
			return com.example.client.renderer.ClientProtectedStorageTracker.getChestInteractMode()
				== com.example.client.renderer.ClientProtectedStorageTracker.ChestInteractMode.TAKE_ONLY
				? "§6📥 Take-Only Mode ON: §7" + atk + " a Chest, Barrel, Shulker, or storage block (select Off in Hub to edit barriers)."
				: "§c🔒 Lock Chests ON: §7" + atk + " a Chest, Barrel, Shulker, or storage block (select Off in Hub to edit barriers).";
		};
		com.example.item.custom.ScepterWorldInteractionHelper.STORAGE_LOCK_HANDLER = clickedPos -> {
			if (clickedPos == null) return false;
			com.example.client.renderer.ClientProtectedStorageTracker.ChestInteractMode brushMode =
				com.example.client.renderer.ClientProtectedStorageTracker.getChestInteractMode();
			if (brushMode == com.example.client.renderer.ClientProtectedStorageTracker.ChestInteractMode.OFF
					&& com.example.client.renderer.ClientBarrierTracker.isMovingNode()) {
				return false;
			}
			MinecraftClient client = MinecraftClient.getInstance();
			if (client.world == null) return false;
			net.minecraft.block.entity.BlockEntity be = client.world.getBlockEntity(clickedPos);
			boolean isStorage = com.example.entity.ai.logistics.MinionInventoryStorageHelper.isAllowedVanillaStorage(be)
				|| com.example.entity.ai.logistics.ModStorageCompat.isModdedStorage(client.world, clickedPos, be);
			if (!isStorage) return false;
			java.util.List<BlockPos> targets = com.example.barrier.ProtectedStorageManager.resolveContainerPositions(client.world, clickedPos);
			com.example.barrier.ProtectedStorageManager.StorageAccessMode nextMode =
				com.example.client.renderer.ClientProtectedStorageTracker.applyBrushOptimistic(targets, brushMode);
			int targetOrdinal = switch (brushMode) {
				case OFF -> com.example.barrier.ProtectedStorageManager.StorageAccessMode.OPEN.ordinal();
				case TAKE_ONLY -> com.example.barrier.ProtectedStorageManager.StorageAccessMode.TAKE_ONLY.ordinal();
				case LOCKED -> com.example.barrier.ProtectedStorageManager.StorageAccessMode.LOCKED.ordinal();
			};
			ModClientNetworking.sendToggleProtectedStorage(clickedPos, targetOrdinal);
			if (client.player != null) {
				String feedback = switch (nextMode) {
					case TAKE_ONLY -> "§6📥 Container Take-Only — Minions may take, NEVER store [" + clickedPos.toShortString() + "]";
					case LOCKED -> "§c🔒 Container Locked — Minions will NOT touch [" + clickedPos.toShortString() + "]";
					case OPEN -> "§a🔓 Container Open — Minions may take & store [" + clickedPos.toShortString() + "]";
				};
				client.player.sendMessage(Text.literal(feedback), true);
				net.minecraft.sound.SoundEvent sound = switch (nextMode) {
					case TAKE_ONLY -> SoundEvents.BLOCK_IRON_TRAPDOOR_CLOSE;
					case LOCKED -> SoundEvents.BLOCK_IRON_DOOR_CLOSE;
					case OPEN -> SoundEvents.BLOCK_IRON_DOOR_OPEN;
				};
				float pitch = switch (nextMode) {
					case TAKE_ONLY -> 1.25F;
					case LOCKED -> 1.4F;
					case OPEN -> 1.3F;
				};
				client.player.playSound(sound, 0.85F, pitch);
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
						String atk = ClientKeybindLabels.get().attackFull();
						client.player.sendMessage(Text.literal("§6✦ Started barrier extension from [" + matchedNode.toShortString() + "]. " + atk + " to place points and close on any waypoint to Seal!§r"), true);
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

		// Hook client-side patrol route callbacks into CommandScepterItem for Option A PATHWAY parity
		CommandScepterItem.PATHWAY_NODE_APPENDER = com.example.client.renderer.ClientPatrolRouteTracker::addPendingNode;
		CommandScepterItem.PATHWAY_RESETTER = com.example.client.renderer.ClientPatrolRouteTracker::clearPendingNodes;
		CommandScepterItem.PATHWAY_PENDING_COUNT = com.example.client.renderer.ClientPatrolRouteTracker::getPendingNodeCount;
		CommandScepterItem.PATHWAY_MODAL_OPENER = (player, hand, stack) -> {
			MinecraftClient client = MinecraftClient.getInstance();
			client.execute(() -> {
				if (com.example.client.renderer.ClientPatrolRouteTracker.getPendingNodeCount() >= 2) {
					if (client.player != null) {
						client.player.clearActiveItem();
					}
					if (client.options != null) {
						client.options.useKey.setPressed(false);
					}
					ModClientNetworking.sendSetPathwayCustomizing(true);
					lastSentPathwayCustomizing = true;
					client.setScreen(new com.example.client.gui.PathwayConfirmModalScreen(stack));
				}
			});
		};
		com.example.item.custom.ScepterWorldInteractionHelper.PATHWAY_NODE_MOVER = (targetPos, clickedPos) -> {
			MinecraftClient client = MinecraftClient.getInstance();
			if (com.example.client.renderer.ClientPatrolRouteTracker.isMovingNode()) {
				BlockPos dest = targetPos != null ? targetPos : clickedPos;
				com.example.client.renderer.ClientBarrierTracker.MoveCommitResult res =
					com.example.client.renderer.ClientPatrolRouteTracker.commitMoveNode(dest);
				if (client.player != null) {
					switch (res) {
						case MOVED -> {
							client.player.sendMessage(Text.literal("§a✦ Patrol waypoint moved to [" + dest.toShortString() + "]!"), true);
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

			if (com.example.client.renderer.ClientPatrolRouteTracker.hasPendingNodes()) {
				com.example.client.renderer.ClientPatrolRouteTracker.SpliceResult splice =
					com.example.client.renderer.ClientPatrolRouteTracker.trySpliceWithConfirmedRoute(targetPos, clickedPos);
				if (splice.status() == com.example.client.renderer.ClientBarrierTracker.SpliceStatus.FIRST_ANCHOR_ATTACHED) {
					if (client.player != null) {
						String use = ClientKeybindLabels.get().useFull();
						client.player.sendMessage(
							Text.literal("§a✦ Connected to " + splice.route().getFormattedName() + "§a! Click a 2nd waypoint on it to splice/expand, or " + use + " to seal separately."),
							true
						);
						client.player.playSound(SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 1.0F, 1.2F);
					}
					return true;
				}
				if (splice.status() == com.example.client.renderer.ClientBarrierTracker.SpliceStatus.SAME_ANCHOR) {
					if (client.player != null) {
						client.player.sendMessage(
							Text.literal("§e⚠ Click a DIFFERENT waypoint on " + splice.route().getFormattedName() + "§e to merge!"),
							true
						);
						client.player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.8F, 0.8F);
					}
					return true;
				}
				if (splice.status() == com.example.client.renderer.ClientBarrierTracker.SpliceStatus.MERGED) {
					if (client.player != null) {
						client.player.sendMessage(
							Text.literal("§3✦ Spliced into " + splice.route().getFormattedName() + "§3 (" + splice.route().waypoints().size() + " waypoints)!"),
							true
						);
						client.player.playSound(SoundEvents.BLOCK_BEACON_ACTIVATE, 1.0F, 1.4F);
					}
					return true;
				}
				return false;
			}

			if (com.example.client.renderer.ClientPatrolRouteTracker.tryStartMoveConfirmedNode(targetPos, clickedPos)) {
				if (client.player != null) {
					int idx = com.example.client.renderer.ClientPatrolRouteTracker.getMovingNodeIndex();
					String atk = ClientKeybindLabels.get().attackFull();
					client.player.sendMessage(
						Text.literal("§b✦ Moving Patrol Waypoint #" + (idx + 1) + " — " + atk + " new block to place, Esc to cancel."),
						true
					);
					client.player.playSound(SoundEvents.BLOCK_AMETHYST_BLOCK_HIT, 0.9F, 1.3F);
				}
				return true;
			}
			return false;
		};
		com.example.item.custom.ScepterWorldInteractionHelper.PATHWAY_MOVE_CANCELLER = () -> {
			if (com.example.client.renderer.ClientPatrolRouteTracker.isMovingNode()) {
				com.example.client.renderer.ClientPatrolRouteTracker.cancelMovingNode();
				MinecraftClient client = MinecraftClient.getInstance();
				if (client.player != null) {
					client.player.sendMessage(Text.literal("§e✦ Waypoint move cancelled."), true);
					client.player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.7F, 0.8F);
				}
				return true;
			}
			return false;
		};
		CommandScepterItem.PATHWAY_CLOSER = (targetPos, clickedPos) -> {
			BlockPos closeTarget = com.example.client.renderer.ClientPatrolRouteTracker.findCloseTarget(targetPos, clickedPos);
			if (closeTarget != null) {
				if (!com.example.client.renderer.ClientPatrolRouteTracker.containsPendingNode(closeTarget)) {
					com.example.client.renderer.ClientPatrolRouteTracker.addPendingNode(closeTarget);
				}
				return true;
			}
			return false;
		};
		CommandScepterItem.PATHWAY_REMOVER = (targetPos, clickedPos) -> {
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

			BlockPos removedNode = com.example.client.renderer.ClientPatrolRouteTracker.removeNodeFromAnyRoute(targetPos, clickedPos, eyePos, lookVec, tactical ? 96.0D : 16.0D);
			if (removedNode != null) {
				if (client.player != null) {
					client.player.sendMessage(Text.literal("§c✦ Removed Patrol Waypoint at [" + removedNode.toShortString() + "]§r"), true);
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
		com.example.item.custom.ScepterChargeAttackHelper.CLIENT_PATHWAY_CUSTOMIZING_CHECKER =
			player -> isClientCustomizingPathway(MinecraftClient.getInstance());

		com.example.item.custom.ScepterWorldInteractionHelper.CLIENT_STAGED_ANCHOR_RESOLVER = (player) ->
			ClientStagedBlueprintTracker.isActiveForPlayer(player)
				? ClientStagedBlueprintTracker.getEffectiveAnchorPos()
				: null;

		StagedBlueprintHudRenderer.register();
		com.example.client.renderer.MissingResourceHudRenderer.register();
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
				&& CommandScepterItem.getBuildingMode(stack) == com.example.component.BuildingMode.AREA) {
				if (!hasCompleteBuildAreaSelection(stack) && hitResult != null && com.example.item.custom.ScepterWorldInteractionHelper.isInteractiveBlock(world, hitResult.getBlockPos())) {
					return ActionResult.PASS;
				}
				if (!player.getItemCooldownManager().isCoolingDown(stack.getItem())
					&& tryOpenUnfinishedBlueprintModal(client, player, stack)) {
					return ActionResult.SUCCESS;
				}
				return ActionResult.PASS;
			}
			if (CommandScepterItem.getMode(stack) == CommandMode.BUILD
				&& CommandScepterItem.getBuildingMode(stack) == com.example.component.BuildingMode.BLUEPRINT) {
				String bpId = CommandScepterItem.getBlueprintId(stack);
				if ((bpId == null || bpId.isBlank()) && !ClientStagedBlueprintTracker.isActiveForPlayer(player)) {
					if (hitResult != null && com.example.item.custom.ScepterWorldInteractionHelper.isInteractiveBlock(world, hitResult.getBlockPos())) {
						return ActionResult.PASS;
					}
					if (!player.getItemCooldownManager().isCoolingDown(stack.getItem())
						&& tryOpenUnfinishedBlueprintModal(client, player, stack)) {
						return ActionResult.SUCCESS;
					}
					return ActionResult.PASS;
				}
				if (player.getItemCooldownManager().isCoolingDown(stack.getItem())) {
					return ActionResult.CONSUME;
				}
				handleClientBlueprintRightClick(client, player, hand, stack, hitResult);
				return ActionResult.SUCCESS;
			}
			if (CommandScepterItem.getMode(stack) == CommandMode.PATHWAY && hitResult != null) {
				BlockPos clickedPos = hitResult.getBlockPos();
				BlockPos targetPos = world.getBlockState(clickedPos).isReplaceable()
					? clickedPos
					: (hitResult.getSide() != null ? clickedPos.offset(hitResult.getSide()) : clickedPos.up());
				if (tryHandleClientPathwayRightClick(player, hand, stack, targetPos, clickedPos)) {
					player.clearActiveItem();
					player.getItemCooldownManager().set(stack.getItem(), 4);
					return ActionResult.CONSUME;
				}
			}
			return ActionResult.PASS;
		});

		// Prevent right-clicking owned minions while actively moving/drafting a PATHWAY route
		// from assigning them on the server before client cancels/seals.
		UseEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
			if (!world.isClient()) {
				return ActionResult.PASS;
			}
			ItemStack stack = player.getStackInHand(hand);
			if (!stack.isOf(ModItems.COMMAND_SCEPTER) || CommandScepterItem.getMode(stack) != CommandMode.PATHWAY) {
				return ActionResult.PASS;
			}
			boolean isSneakDown = player.isSneaking() || MinecraftClient.getInstance().options.sneakKey.isPressed();
			if (isSneakDown) {
				return ActionResult.PASS;
			}
			if (com.example.client.renderer.ClientPatrolRouteTracker.isMovingNode()
				|| com.example.client.renderer.ClientPatrolRouteTracker.hasPendingNodes()) {
				BlockPos ePos = entity != null ? entity.getBlockPos() : null;
				if (tryHandleClientPathwayRightClick(player, hand, stack, ePos, ePos)) {
					player.clearActiveItem();
					player.getItemCooldownManager().set(stack.getItem(), 4);
					return ActionResult.CONSUME;
				}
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
			boolean isSneakDown = player.isSneaking() || MinecraftClient.getInstance().options.sneakKey.isPressed();
			if (isSneakDown) {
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
					String atk = ClientKeybindLabels.get().attackFull();
					player.sendMessage(Text.literal("§c✦ " + atk + " two blocks to set Pos1 and Pos2 before capturing!§r"), true);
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
					String atk = ClientKeybindLabels.get().attackFull();
					player.sendMessage(Text.literal("§c✦ " + atk + " two blocks to set Pos1 and Pos2 before confirming mining area!§r"), true);
					player.getItemCooldownManager().set(stack.getItem(), 4);
					return TypedActionResult.success(stack);
				}
			}

			if (mode == CommandMode.BUILD) {
				if (CommandScepterItem.getBuildingMode(stack) == com.example.component.BuildingMode.AREA) {
					MinecraftClient client = MinecraftClient.getInstance();
					if (tryOpenUnfinishedBlueprintModal(client, player, stack)) {
						return TypedActionResult.success(stack);
					}
					BlockPos p1 = CommandScepterItem.getBuildPos1(stack);
					if (p1 == null) p1 = com.example.client.renderer.ClientBuildCaptureTracker.getPos1();
					BlockPos p2 = CommandScepterItem.getBuildPos2(stack);
					if (p2 == null) p2 = com.example.client.renderer.ClientBuildCaptureTracker.getPos2();
					if (p1 != null && p2 != null) {
						if (CommandScepterItem.BUILD_MODAL_OPENER != null) {
							CommandScepterItem.BUILD_MODAL_OPENER.openBuildModal(player, hand, stack, p1, p2);
						} else {
							client.setScreen(new com.example.client.gui.BuildAreaConfirmModalScreen(p1, p2, stack, null));
						}
						player.getItemCooldownManager().set(stack.getItem(), 4);
						player.swingHand(hand);
						return TypedActionResult.success(stack);
					} else {
						String atk = ClientKeybindLabels.get().attackFull();
						player.sendMessage(Text.literal("§c✦ " + atk + " two blocks to set Pos1 and Pos2 before confirming area fill!§r"), true);
						player.getItemCooldownManager().set(stack.getItem(), 4);
						return TypedActionResult.success(stack);
					}
				} else if (CommandScepterItem.getBuildingMode(stack) == com.example.component.BuildingMode.BARRIER) {
					return TypedActionResult.pass(stack);
				} else {
					String bpId = CommandScepterItem.getBlueprintId(stack);
					if ((bpId == null || bpId.isBlank()) && !ClientStagedBlueprintTracker.isActiveForPlayer(player)) {
						MinecraftClient client = MinecraftClient.getInstance();
						if (!player.isSneaking()
							&& !player.getItemCooldownManager().isCoolingDown(stack.getItem())
							&& tryOpenUnfinishedBlueprintModal(client, player, stack)) {
							return TypedActionResult.success(stack);
						}
						return TypedActionResult.pass(stack);
					}
					// Strictly BLUEPRINT mode: two-step staging then confirm
					handleClientBlueprintRightClick(MinecraftClient.getInstance(), player, hand, stack, null);
					return TypedActionResult.success(stack);
				}
			}
			if (mode == CommandMode.PATHWAY) {
				BlockHitResult tacticalHit = CommandScepterItem.CLIENT_TARGET_RESOLVER != null
					? CommandScepterItem.CLIENT_TARGET_RESOLVER.getTarget(player)
					: null;
				BlockPos clickedPos = null;
				BlockPos targetPos = null;
				if (tacticalHit != null && tacticalHit.getType() == HitResult.Type.BLOCK) {
					clickedPos = tacticalHit.getBlockPos();
					targetPos = world.getBlockState(clickedPos).isReplaceable()
						? clickedPos
						: (tacticalHit.getSide() != null ? clickedPos.offset(tacticalHit.getSide()) : clickedPos.up());
				}
				if (tryHandleClientPathwayRightClick(player, hand, stack, targetPos, clickedPos)) {
					player.clearActiveItem();
					player.getItemCooldownManager().set(stack.getItem(), 4);
					MinecraftClient.getInstance().options.useKey.setPressed(false);
					return TypedActionResult.fail(stack);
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
			if (client.player == null) {
				lastSentPathwayCustomizing = false;
			} else {
				boolean customizingPathway = isClientCustomizingPathway(client);
				if (customizingPathway) {
					ItemStack active = client.player.getActiveItem();
					if (active != null && active.isOf(ModItems.COMMAND_SCEPTER)
						&& CommandScepterItem.getMode(active) == CommandMode.PATHWAY) {
						client.player.clearActiveItem();
					}
				}
				if (customizingPathway != lastSentPathwayCustomizing) {
					ModClientNetworking.sendSetPathwayCustomizing(customizingPathway);
					lastSentPathwayCustomizing = customizingPathway;
				}
			}
			if (com.example.client.renderer.ClientBarrierTracker.isMovingNode()) {
				ItemStack held = client.player != null ? CommandScepterItem.getHeldScepter(client.player) : ItemStack.EMPTY;
				boolean inBarrier = !held.isEmpty()
					&& CommandScepterItem.getMode(held) == CommandMode.BUILD
					&& CommandScepterItem.getBuildingMode(held) == com.example.component.BuildingMode.BARRIER;
				if (client.player == null || !client.player.isAlive() || client.player.isSpectator() || !inBarrier) {
					com.example.client.renderer.ClientBarrierTracker.cancelMovingNode();
				}
			}
			if (com.example.client.renderer.ClientPatrolRouteTracker.isMovingNode()) {
				ItemStack held = client.player != null ? CommandScepterItem.getHeldScepter(client.player) : ItemStack.EMPTY;
				boolean inPathway = !held.isEmpty()
					&& CommandScepterItem.getMode(held) == CommandMode.PATHWAY;
				if (client.player == null || !client.player.isAlive() || client.player.isSpectator() || !inPathway) {
					com.example.client.renderer.ClientPatrolRouteTracker.cancelMovingNode();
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
						// In BUILD (AREA) mode: plain R cycles block facing 90° clockwise; Top/Bottom half is adjusted strictly via the Area menu buttons.
						if (!isCommandOrControlModifierDown(client)) {
							com.example.client.renderer.ClientBuildCaptureTracker.cycleFacing();
							net.minecraft.util.math.Direction facing = com.example.client.renderer.ClientBuildCaptureTracker.getFacing();
							net.minecraft.util.Identifier selId = com.example.client.renderer.ClientBuildCaptureTracker.getLastSelectedBlockId();
							net.minecraft.block.Block selBlock = selId != null ? net.minecraft.registry.Registries.BLOCK.get(selId) : null;
							net.minecraft.block.BlockState selState = selBlock != null ? selBlock.getDefaultState() : null;
							net.minecraft.util.math.Direction playerLook = client.player.getHorizontalFacing();
							String summary = com.example.blueprint.BlockOrientationHelper.formatOrientationSummaryLine(
								selState,
								facing,
								com.example.client.renderer.ClientBuildCaptureTracker.isInvertedHalf(),
								playerLook
							);
							if (summary.isEmpty()) {
								String rel = com.example.blueprint.BlockOrientationHelper.getRelativeDirectionLabel(facing, playerLook);
								String card = com.example.blueprint.BlockOrientationHelper.formatCardinalName(facing);
								summary = "§3⟳ Block Front: §a" + rel + " §7(" + card + ")";
							}
							client.player.sendMessage(Text.literal(summary), true);
							client.player.playSound(net.minecraft.sound.SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 0.7F, 1.4F);
						}
					} else {
						boolean isEmergency = isCommandOrControlModifierDown(client);
						com.example.component.SquadGroup squad = !heldScepter.isEmpty() ? CommandScepterItem.getTargetSquad(heldScepter) : com.example.component.SquadGroup.ALL;
						ModClientNetworking.sendRetreat(squad, isEmergency);
						com.example.client.renderer.ClientConstructionTracker.clear();
						com.example.client.renderer.BlueprintHologramRenderer.invalidateSectorCaches();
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
					} else if (CommandScepterItem.getMode(heldScepter) == CommandMode.BUILD
							&& CommandScepterItem.getBuildingMode(heldScepter) == com.example.component.BuildingMode.BARRIER
							&& !com.example.client.renderer.ClientProtectedStorageTracker.isLockChestsMode()) {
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
		});

		// Left-click tactical/open-air/Cmd+Ctrl actions are intercepted inside MinecraftClientMixin.onPreDoAttack
		// so START_CLIENT_TICK never consumes left-click input before vanilla mob attacks run.
		ClientTickEvents.START_CLIENT_TICK.register(client -> {
			if (client.player == null || client.world == null || client.currentScreen != null) {
				return;
			}
		});
	}

	/**
	 * Invoked at the head of {@link MinecraftClient#doItemUse()} to handle {@code Cmd/Ctrl + Right-Click}
	 * global mode directives exclusively in {@link CommandMode#FOLLOW} and {@link CommandMode#STAY}.
	 * Normal Right-Click, chests/containers, minion gear, and all other modes remain untouched.
	 *
	 * @return {@code true} if the action consumed the click and vanilla {@code doItemUse()} should cancel.
	 */
	public static boolean handlePreDoItemUse(MinecraftClient client) {
		if (client == null || client.player == null || client.world == null || client.currentScreen != null
				|| client.player.isSpectator() || client.player.isUsingItem()) {
			return false;
		}
		if (!isCommandOrControlModifierDown(client)) {
			return false;
		}
		boolean isSneakDown = client.player.isSneaking() || client.options.sneakKey.isPressed();
		if (isSneakDown) {
			return false;
		}
		ItemStack heldScepter = CommandScepterItem.getHeldScepter(client.player);
		if (heldScepter.isEmpty()) {
			return false;
		}
		CommandMode scepterMode = CommandScepterItem.getMode(heldScepter);
		if (!com.example.item.custom.ScepterCommandDirectiveHelper.isDirectiveModifierMode(scepterMode)) {
			return false;
		}
		if (client.player.getItemCooldownManager().isCoolingDown(heldScepter.getItem())) {
			return true;
		}
		net.minecraft.util.Hand hand = client.player.getMainHandStack().isOf(ModItems.COMMAND_SCEPTER)
			? net.minecraft.util.Hand.MAIN_HAND
			: net.minecraft.util.Hand.OFF_HAND;
		ModClientNetworking.sendExecuteDirective(scepterMode, CommandScepterItem.getTargetSquad(heldScepter));
		client.player.getItemCooldownManager().set(heldScepter.getItem(), 4);
		client.player.swingHand(hand);
		return true;
	}

	/**
	 * Invoked at the head of {@link MinecraftClient#doAttack()} to handle Command Scepter tactical camera clicks,
	 * open-air 3D Barrier/Pathway raycasts, and {@code Cmd/Ctrl + Left-Click} resets without stealing
	 * vanilla attack presses when holding anything else or attacking normal mobs/entities.
	 *
	 * @return {@code true} if a Scepter action consumed the attack and vanilla {@code doAttack()} should cancel.
	 */
	public static boolean handlePreDoAttack(MinecraftClient client) {
		if (client == null || client.player == null || client.world == null || client.currentScreen != null
				|| client.player.isSpectator()) {
			return false;
		}
		ItemStack heldScepter = CommandScepterItem.getHeldScepter(client.player);
		if (heldScepter.isEmpty()) {
			return false;
		}

		CommandMode heldMode = CommandScepterItem.getMode(heldScepter);
		boolean cmdOrCtrlDown = isCommandOrControlModifierDown(client);

		if (cmdOrCtrlDown) {
			return handleCommandModifierLeftClickReset(client, heldScepter);
		}

		// Preserve Left-Click selection / Shift-Punch Squad Leader on owned minions in all scepter modes
		// even when Tactical Camera (96m block raycast) is active.
		if (client.crosshairTarget instanceof net.minecraft.util.hit.EntityHitResult ehr
				&& com.example.targeting.MinionPvpTargetingHelper.isSameCommanderMinion(client.player, ehr.getEntity())) {
			return false;
		}

		if (heldMode == CommandMode.DESIGN) {
			if (!com.example.client.camera.TacticalBuildCameraController.isEnabled()) {
				return false;
			}
			long currentTick = client.world.getTime();
			long currentTime = System.currentTimeMillis();
			if (currentTick == lastDesignClickTick || (currentTime - lastDesignClickTime) < 350L || CommandScepterItem.isDesignClickDebounced()) {
				return true;
			}
			BlockHitResult hit = TacticalBuildCameraController.getCameraTargetedBlock(client, 96.0F);
			if (hit != null && hit.getType() == HitResult.Type.BLOCK) {
				BlockPos clicked = hit.getBlockPos();
				BlockPos effectiveClicked = com.example.blueprint.BlockJoiningHelper.resolveCaptureClickPos(client.world, clicked, hit.getSide());
				lastDesignClickTick = currentTick;
				lastDesignClickTime = currentTime;
				CommandScepterItem.handleDesignClick(client.player, client.world, heldScepter, effectiveClicked, false);
				CommandScepterItem.recordDesignClick();
			}
			return true;
		} else if (heldMode == CommandMode.MINE && CommandScepterItem.getMiningMode(heldScepter) == com.example.component.MiningMode.AREA) {
			if (!com.example.client.camera.TacticalBuildCameraController.isEnabled()) {
				return false;
			}
			long currentTick = client.world.getTime();
			long currentTime = System.currentTimeMillis();
			if (currentTick == lastMineClickTick || (currentTime - lastMineClickTime) < 350L || CommandScepterItem.isMineClickDebounced()) {
				return true;
			}
			BlockHitResult hit = TacticalBuildCameraController.getCameraTargetedBlock(client, 96.0F);
			if (hit != null && hit.getType() == HitResult.Type.BLOCK) {
				BlockPos clicked = hit.getBlockPos();
				BlockPos effectiveClicked = com.example.blueprint.BlockJoiningHelper.resolveCaptureClickPos(client.world, clicked, hit.getSide());
				lastMineClickTick = currentTick;
				lastMineClickTime = currentTime;
				CommandScepterItem.handleMineClick(client.player, client.world, heldScepter, effectiveClicked, false);
				CommandScepterItem.recordMineClick();
			}
			return true;
		} else if (heldMode.ordinal() == CommandMode.BUILD.ordinal() && CommandScepterItem.getBuildingMode(heldScepter) == com.example.component.BuildingMode.BARRIER) {
			long currentTick = client.world.getTime();
			long currentTime = System.currentTimeMillis();
			boolean tacticalActive = com.example.client.camera.TacticalBuildCameraController.isEnabled();
			boolean lockChests = com.example.client.renderer.ClientProtectedStorageTracker.isLockChestsMode();

			if (lockChests) {
				if (tacticalActive || client.crosshairTarget == null || client.crosshairTarget.getType() == HitResult.Type.MISS) {
					if (currentTick == lastBuildClickTick || (currentTime - lastBuildClickTime) < 350L || CommandScepterItem.isBuildClickDebounced()) {
						return true;
					}
					BlockHitResult hit = tacticalActive
						? TacticalBuildCameraController.getCameraTargetedBlock(client, 96.0F)
						: null;
					lastBuildClickTick = currentTick;
					lastBuildClickTime = currentTime;
					boolean handled = hit != null && hit.getType() == HitResult.Type.BLOCK
						&& com.example.item.custom.ScepterWorldInteractionHelper.STORAGE_LOCK_HANDLER != null
						&& com.example.item.custom.ScepterWorldInteractionHelper.STORAGE_LOCK_HANDLER.test(hit.getBlockPos());
					CommandScepterItem.recordBuildClick();
					if (!handled) {
						com.example.client.renderer.ClientProtectedStorageTracker.ChestInteractMode modeNow =
							com.example.client.renderer.ClientProtectedStorageTracker.getChestInteractMode();
						String atk = ClientKeybindLabels.get().attackFull();
						String prompt = (modeNow == com.example.client.renderer.ClientProtectedStorageTracker.ChestInteractMode.TAKE_ONLY)
							? "§6📥 Take-Only Mode ON: §7" + atk + " a Chest, Barrel, Shulker, or storage block (switch to Off in Hub to edit barriers)."
							: "§c🔒 Lock Chests ON: §7" + atk + " a Chest, Barrel, Shulker, or storage block (switch to Off in Hub to edit barriers).";
						client.player.sendMessage(Text.literal(prompt), true);
					}
					return true;
				}
				return false;
			}

			if (tacticalActive) {
				if (currentTick == lastBuildClickTick || (currentTime - lastBuildClickTime) < 350L || CommandScepterItem.isBuildClickDebounced()) {
					return true;
				}
				BlockHitResult hit = TacticalBuildCameraController.getCameraTargetedBlock(client, 96.0F);
				lastBuildClickTick = currentTick;
				lastBuildClickTime = currentTime;
				if (hit != null && hit.getType() == HitResult.Type.BLOCK
						&& com.example.item.custom.ScepterWorldInteractionHelper.STORAGE_LOCK_HANDLER != null
						&& com.example.item.custom.ScepterWorldInteractionHelper.STORAGE_LOCK_HANDLER.test(hit.getBlockPos())) {
					CommandScepterItem.recordBuildClick();
					return true;
				}
				if (hit != null && hit.getType() == HitResult.Type.BLOCK) {
					BlockPos clicked = hit.getBlockPos();
					BlockPos effectiveClicked = client.world.getBlockState(clicked).isReplaceable()
						? clicked
						: (hit.getSide() != null ? clicked.offset(hit.getSide()) : clicked.up());
					CommandScepterItem.handleBuildClick(client.player, client.world, heldScepter, effectiveClicked, clicked, false);
				} else {
					CommandScepterItem.handleBuildClick(client.player, client.world, heldScepter, null, null, false);
				}
				CommandScepterItem.recordBuildClick();
				return true;
			} else if (client.crosshairTarget == null || client.crosshairTarget.getType() == HitResult.Type.MISS) {
				if (currentTick == lastBuildClickTick || (currentTime - lastBuildClickTime) < 350L || CommandScepterItem.isBuildClickDebounced()) {
					return true;
				}
				// Open-air Left-Click in BARRIER mode: allow picking floating 3D waypoint boxes directly
				lastBuildClickTick = currentTick;
				lastBuildClickTime = currentTime;
				CommandScepterItem.handleBuildClick(client.player, client.world, heldScepter, null, null, false);
				CommandScepterItem.recordBuildClick();
				return true;
			}
		} else if (heldMode == CommandMode.PATHWAY) {
			long currentTick = client.world.getTime();
			long currentTime = System.currentTimeMillis();
			boolean tacticalActive = com.example.client.camera.TacticalBuildCameraController.isEnabled();
			if (tacticalActive) {
				if (currentTick == lastBuildClickTick || (currentTime - lastBuildClickTime) < 350L || CommandScepterItem.isBuildClickDebounced()) {
					return true;
				}
				BlockHitResult hit = TacticalBuildCameraController.getCameraTargetedBlock(client, 96.0F);
				lastBuildClickTick = currentTick;
				lastBuildClickTime = currentTime;
				if (hit != null && hit.getType() == HitResult.Type.BLOCK
						&& com.example.item.custom.ScepterWorldInteractionHelper.STORAGE_LOCK_HANDLER != null
						&& com.example.item.custom.ScepterWorldInteractionHelper.STORAGE_LOCK_HANDLER.test(hit.getBlockPos())) {
					CommandScepterItem.recordBuildClick();
					return true;
				}
				if (hit != null && hit.getType() == HitResult.Type.BLOCK) {
					BlockPos clicked = hit.getBlockPos();
					BlockPos effectiveClicked = client.world.getBlockState(clicked).isReplaceable()
						? clicked
						: (hit.getSide() != null ? clicked.offset(hit.getSide()) : clicked.up());
					CommandScepterItem.handlePathwayClick(client.player, client.world, heldScepter, effectiveClicked, clicked, false);
				} else {
					CommandScepterItem.handlePathwayClick(client.player, client.world, heldScepter, null, null, false);
				}
				CommandScepterItem.recordBuildClick();
				return true;
			} else if (client.crosshairTarget == null || client.crosshairTarget.getType() == HitResult.Type.MISS) {
				if (currentTick == lastBuildClickTick || (currentTime - lastBuildClickTime) < 350L || CommandScepterItem.isBuildClickDebounced()) {
					return true;
				}
				// Open-air Left-Click in PATHWAY mode: allow picking floating 3D waypoint boxes directly,
				// while preserving HitResult.Type.ENTITY so clicking owned minions still selects/deselects them.
				lastBuildClickTick = currentTick;
				lastBuildClickTime = currentTime;
				CommandScepterItem.handlePathwayClick(client.player, client.world, heldScepter, null, null, false);
				CommandScepterItem.recordBuildClick();
				return true;
			}
		} else if (heldMode.ordinal() == CommandMode.BUILD.ordinal() && CommandScepterItem.getBuildingMode(heldScepter) == com.example.component.BuildingMode.AREA) {
			if (!com.example.client.camera.TacticalBuildCameraController.isEnabled()) {
				return false;
			}
			long currentTick = client.world.getTime();
			long currentTime = System.currentTimeMillis();
			if (currentTick == lastBuildClickTick || (currentTime - lastBuildClickTime) < 350L || CommandScepterItem.isBuildClickDebounced()) {
				return true;
			}
			BlockHitResult hit = TacticalBuildCameraController.getCameraTargetedBlock(client, 96.0F);
			if (hit != null && hit.getType() == HitResult.Type.BLOCK) {
				BlockPos clicked = hit.getBlockPos();
				BlockPos effectiveClicked = com.example.item.custom.ScepterAreaSelectionHelper.resolveBuildAreaClickPos(client.world, clicked, hit.getSide());
				lastBuildClickTick = currentTick;
				lastBuildClickTime = currentTime;
				int buildStep = CommandScepterItem.handleBuildClick(client.player, client.world, heldScepter, effectiveClicked, false);
				if (buildStep > 0) {
					com.example.client.renderer.ClientBuildCaptureTracker.recordCornerClickOrigin(buildStep, clicked, hit.getSide());
				}
				CommandScepterItem.recordBuildClick();
			}
			return true;
		}
		return false;
	}

	/**
	 * When Left-Click attacking without the Command Scepter (or while holding it in {@link CommandMode#DEFAULT}),
	 * if the crosshair currently points at one of the player's own minions, re-raycasts along the look vector
	 * skipping all owned minions so punches pass cleanly onto enemy mobs, rival players, rival minions, or blocks behind them.
	 * Right-Click ({@code doItemUse}) is never altered, keeping minion equipping and interaction intact.
	 *
	 * @return A replacement {@link HitResult} for {@code doAttack()}, or {@code null} when no pass-through repick applies.
	 */
	public static HitResult resolveMeleePassThroughTarget(MinecraftClient client) {
		if (client == null || client.player == null || client.world == null || client.player.isSpectator()) {
			return null;
		}
		ItemStack heldScepter = CommandScepterItem.getHeldScepter(client.player);
		if (!heldScepter.isEmpty() && CommandScepterItem.getMode(heldScepter) != CommandMode.DEFAULT) {
			return null;
		}
		if (!(client.crosshairTarget instanceof net.minecraft.util.hit.EntityHitResult currentHit)) {
			return null;
		}
		if (!com.example.targeting.MinionPvpTargetingHelper.isSameCommanderMinion(client.player, currentHit.getEntity())) {
			return null;
		}

		net.minecraft.entity.Entity camera = client.getCameraEntity() != null ? client.getCameraEntity() : client.player;
		net.minecraft.util.math.Vec3d eyePos = camera.getCameraPosVec(1.0F);
		net.minecraft.util.math.Vec3d lookVec = camera.getRotationVec(1.0F);
		double entityRange = client.player.getEntityInteractionRange();
		double blockRange = client.player.getBlockInteractionRange();
		double maxRayRange = Math.max(entityRange, blockRange);

		HitResult blockHit = camera.raycast(maxRayRange, 1.0F, false);
		double entityMaxDistSq = entityRange * entityRange;
		if (blockHit != null && blockHit.getType() != HitResult.Type.MISS) {
			entityMaxDistSq = Math.min(entityMaxDistSq, blockHit.getPos().squaredDistanceTo(eyePos));
		}

		net.minecraft.util.math.Vec3d endVec = eyePos.add(lookVec.multiply(entityRange));
		net.minecraft.util.math.Box searchBox = camera.getBoundingBox().stretch(lookVec.multiply(entityRange)).expand(1.0D, 1.0D, 1.0D);
		net.minecraft.util.hit.EntityHitResult enemyHit = net.minecraft.entity.projectile.ProjectileUtil.raycast(
				camera,
				eyePos,
				endVec,
				searchBox,
				candidate -> !candidate.isSpectator()
						&& candidate.canHit()
						&& !(candidate instanceof net.minecraft.entity.LivingEntity le && le.isDead())
						&& !com.example.targeting.MinionPvpTargetingHelper.isSameCommanderMinion(client.player, candidate),
				entityMaxDistSq
		);
		if (enemyHit != null) {
			return enemyHit;
		}
		if (blockHit != null && blockHit.getType() == HitResult.Type.BLOCK
				&& blockHit.getPos().squaredDistanceTo(eyePos) <= blockRange * blockRange) {
			return blockHit;
		}
		return BlockHitResult.createMissed(
				endVec,
				net.minecraft.util.math.Direction.getFacing(lookVec.x, lookVec.y, lookVec.z),
				BlockPos.ofFloored(endVec)
		);
	}

	/**
	 * Executes the two-step {@code BUILD -> BLUEPRINT} right-click flow:
	 * <ol>
	 *   <li><b>Right-Click #1 (not staged):</b> Locks the hologram preview at the targeted ground anchor so the user can fine-tune position with arrow keys.</li>
	 *   <li><b>Right-Click #2 (already staged):</b> Dispatches {@code AnchorConstructionPayload} with {@code exactAnchor = true} to start minion construction at the nudged coordinate.</li>
	 * </ol>
	 */
	private static boolean hasCompleteBuildAreaSelection(ItemStack stack) {
		if (com.example.client.renderer.ClientBuildCaptureTracker.hasCompleteSelection()) {
			return true;
		}
		BlockPos p1 = CommandScepterItem.getBuildPos1(stack);
		if (p1 == null) p1 = com.example.client.renderer.ClientBuildCaptureTracker.getPos1();
		BlockPos p2 = CommandScepterItem.getBuildPos2(stack);
		if (p2 == null) p2 = com.example.client.renderer.ClientBuildCaptureTracker.getPos2();
		return p1 != null && p2 != null;
	}

	private static boolean tryOpenUnfinishedBlueprintModal(MinecraftClient client, PlayerEntity player, ItemStack stack) {
		com.example.client.renderer.ClientConstructionTracker.ActiveSessionClientData targetSession =
			BlueprintHologramRenderer.resolveTargetedActiveBuildSession(client);
		if (targetSession == null || client == null) {
			return false;
		}
		if (player != null && stack != null) {
			player.getItemCooldownManager().set(stack.getItem(), 6);
		}
		client.setScreen(new com.example.client.gui.UnfinishedBlueprintModalScreen(targetSession));
		return true;
	}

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
			StructureBlueprint rotatedBp = bp.rotate(CommandScepterItem.getRotation(stack));
			BlockPos baseAnchor = com.example.blueprint.BlockJoiningHelper.resolveBlueprintAnchorClickPos(client.world, clickedPos, side, rotatedBp);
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
			com.example.item.custom.ScepterKeybindLabels.Snapshot labels = ClientKeybindLabels.get();
			player.sendMessage(
				Text.literal("§6✦ Blueprint staged! §eArrows §7to move, §e" + labels.modKey() + "+↑/↓ §7height, §e" + labels.useShort() + " §7confirm, §cEsc §7cancel."),
				true
			);
		}
	}

	/**
	 * Intercepts client-side PATHWAY Right-Clicks for active Option A operations
	 * (cancel move, remove single waypoint, open confirm modal >=2, or warn at 1 draft point)
	 * so vanilla block interactions and idle server route-cycling never trigger prematurely.
	 *
	 * @return {@code true} if consumed, {@code false} when completely idle (allows minion assign / route cycling).
	 */
	private static boolean tryHandleClientPathwayRightClick(
		net.minecraft.entity.player.PlayerEntity player,
		net.minecraft.util.Hand hand,
		ItemStack stack,
		BlockPos targetPos,
		BlockPos clickedPos
	) {
		if (player == null) return false;
		boolean hasActiveDraftOrMove = com.example.client.renderer.ClientPatrolRouteTracker.isMovingNode()
			|| com.example.client.renderer.ClientPatrolRouteTracker.hasPendingNodes();
		if (CommandScepterItem.isBuildClickDebounced()) {
			return hasActiveDraftOrMove;
		}
		if (com.example.item.custom.ScepterWorldInteractionHelper.PATHWAY_MOVE_CANCELLER != null
			&& com.example.item.custom.ScepterWorldInteractionHelper.PATHWAY_MOVE_CANCELLER.getAsBoolean()) {
			CommandScepterItem.recordBuildClick();
			return true;
		}
		if (!com.example.client.renderer.ClientPatrolRouteTracker.hasPendingNodes()) {
			var entityHit = com.example.item.custom.ScepterTargetingAndRaycastHelper.raycastEntityTarget(player, 128.0D);
			if (entityHit != null
				&& entityHit.getEntity() instanceof com.example.entity.custom.MinionEntity minion
				&& minion.isOwner(player)) {
				return false;
			}
		}
		if (CommandScepterItem.PATHWAY_REMOVER != null && CommandScepterItem.PATHWAY_REMOVER.removeBarrierAt(targetPos, clickedPos)) {
			CommandScepterItem.recordBuildClick();
			return true;
		}
		int count = CommandScepterItem.PATHWAY_PENDING_COUNT != null ? CommandScepterItem.PATHWAY_PENDING_COUNT.getAsInt() : 0;
		if (count >= 2 && CommandScepterItem.PATHWAY_MODAL_OPENER != null) {
			CommandScepterItem.recordBuildClick();
			CommandScepterItem.PATHWAY_MODAL_OPENER.openBarrierModal(player, hand, stack);
			return true;
		}
		if (count == 1) {
			CommandScepterItem.recordBuildClick();
			com.example.item.custom.ScepterKeybindLabels.Snapshot labels = ClientKeybindLabels.get();
			player.sendMessage(
				Text.literal("§3✦ Place at least 2 waypoints (" + labels.attackFull() + ") before sealing, or " + labels.useFull() + " Point 1 to remove."),
				true
			);
			return true;
		}
		return false;
	}

	/**
	 * Executes a {@code Cmd/Ctrl + Left-Click} reset/deselect action anywhere (sky, air, entity,
	 * distant block, or nearby block) for the held Command Scepter.
	 *
	 * @return {@code true} if the click was handled and should not pass to vanilla/callback handlers.
	 */
	public static boolean handleCommandModifierLeftClickReset(MinecraftClient client, ItemStack heldScepter) {
		if (client == null || client.player == null || client.world == null || heldScepter == null || heldScepter.isEmpty()) {
			return false;
		}
		CommandMode heldMode = CommandScepterItem.getMode(heldScepter);
		long currentTick = client.world.getTime();
		long currentTime = System.currentTimeMillis();

		if (heldMode == CommandMode.DESIGN) {
			lastDesignClickTick = currentTick;
			lastDesignClickTime = currentTime;
			CommandScepterItem.handleDesignReset(client.player, client.world, heldScepter);
			CommandScepterItem.recordDesignClick();
			return true;
		}
		if (heldMode == CommandMode.MINE && CommandScepterItem.getMiningMode(heldScepter) == com.example.component.MiningMode.AREA) {
			lastMineClickTick = currentTick;
			lastMineClickTime = currentTime;
			CommandScepterItem.handleMineReset(client.player, client.world, heldScepter);
			CommandScepterItem.recordMineClick();
			return true;
		}
		if (heldMode.ordinal() == CommandMode.BUILD.ordinal()
			&& (CommandScepterItem.getBuildingMode(heldScepter) == com.example.component.BuildingMode.AREA
				|| CommandScepterItem.getBuildingMode(heldScepter) == com.example.component.BuildingMode.BARRIER)) {
			if (CommandScepterItem.getBuildingMode(heldScepter) == com.example.component.BuildingMode.BARRIER) {
				if (!client.player.isSpectator() && !client.player.isUsingItem()) {
					BlockHitResult hit = TacticalBuildCameraController.getCameraTargetedBlock(client, 96.0F);
					if (hit == null || hit.getType() != HitResult.Type.BLOCK) {
						if (client.crosshairTarget instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) {
							hit = bhr;
						}
					}
					if (hit != null && hit.getType() == HitResult.Type.BLOCK) {
						BlockPos targetPos = hit.getBlockPos();
						net.minecraft.block.entity.BlockEntity be = client.world.getBlockEntity(targetPos);
						boolean isStorage = com.example.entity.ai.logistics.MinionInventoryStorageHelper.isAllowedVanillaStorage(be)
							|| com.example.entity.ai.logistics.ModStorageCompat.isModdedStorage(client.world, targetPos, be);
						if (isStorage) {
							lastBuildClickTick = currentTick;
							lastBuildClickTime = currentTime;
							CommandScepterItem.recordBuildClick();
							if (client.player.squaredDistanceTo(targetPos.getX() + 0.5D, targetPos.getY() + 0.5D, targetPos.getZ() + 0.5D) > 128.0D * 128.0D) {
								client.player.sendMessage(Text.literal("§c⚠ Move within 128m of container to edit its item filter."), true);
								return true;
							}
							BlockPos canonicalPos = com.example.barrier.ProtectedStorageManager.getCanonicalContainerPos(client.world, targetPos);
							client.setScreen(new com.example.client.gui.ChestItemFilterModalScreen(canonicalPos, null));
							return true;
						}
					}
				}
				if (com.example.client.renderer.ClientProtectedStorageTracker.isLockChestsMode()) {
					String modeName = com.example.client.renderer.ClientProtectedStorageTracker.getChestInteractMode()
						== com.example.client.renderer.ClientProtectedStorageTracker.ChestInteractMode.TAKE_ONLY
						? "§6📥 Take-Only ON:"
						: "§c🔒 Lock Chests ON:";
					client.player.sendMessage(Text.literal(modeName + " §7Barrier reset & edits disabled (switch to Off in Hub to edit barriers)."), true);
					return true;
				}
			}
			lastBuildClickTick = currentTick;
			lastBuildClickTime = currentTime;
			CommandScepterItem.handleBuildReset(client.player, client.world, heldScepter);
			CommandScepterItem.recordBuildClick();
			return true;
		}
		if (heldMode == CommandMode.PATHWAY) {
			lastBuildClickTick = currentTick;
			lastBuildClickTime = currentTime;
			CommandScepterItem.handlePathwayReset(client.player, client.world, heldScepter);
			CommandScepterItem.recordBuildClick();
			return true;
		}
		ModClientNetworking.sendDeselectAllMinions();
		return true;
	}

	public static KeyBinding getCommandHubKey() {
		return commandHubKey;
	}

	public static KeyBinding getRetreatKey() {
		return retreatKey;
	}

	public static KeyBinding getTacticalCameraKey() {
		return tacticalCameraKey;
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
