package com.example.item.custom;

import static com.example.item.custom.CommandScepterItem.*;

import com.example.blueprint.BlueprintBlock;
import com.example.blueprint.BlueprintRegistry;
import com.example.blueprint.StructureBlueprint;
import com.example.component.BuildingMode;
import com.example.component.CommandMode;
import com.example.component.MiningMode;
import com.example.component.SquadGroup;
import com.example.construction.ConstructionManager;
import com.example.construction.ConstructionSession;
import com.example.entity.custom.MinionEntity;
import com.example.patrol.PatrolRoute;
import com.example.patrol.PatrolRouteManager;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.block.DoorBlock;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

/**
 * Handles world-level interactions for {@link CommandScepterItem}: inventory tick
 * (build/mine flight & perimeter particles), block clicks, blueprint/mine anchoring,
 * air usage, and entity interaction routing.
 */
public final class ScepterWorldInteractionHelper {

	private static final java.util.Set<java.util.UUID> ACTIVE_SERVER_BUILD_FLIERS = java.util.concurrent.ConcurrentHashMap.newKeySet();

	/** Optional client-side resolver supplying the current staged blueprint anchor position while locked. */
	public static java.util.function.Function<PlayerEntity, BlockPos> CLIENT_STAGED_ANCHOR_RESOLVER = null;

	/** Optional client-side callback cancelling an active Barrier waypoint move on Right-Click. */
	public static java.util.function.BooleanSupplier BARRIER_MOVE_CANCELLER = null;
	/** Optional client-side callback handling Barrier waypoint move pickup/drop and Option A seam splicing. */
	public static CommandScepterItem.BarrierCloser BARRIER_NODE_MOVER = null;
	/** Optional client-side callback cancelling an active Pathway waypoint move on Right-Click. */
	public static java.util.function.BooleanSupplier PATHWAY_MOVE_CANCELLER = null;
	/** Optional client-side callback handling Pathway waypoint move pickup/drop and Option A seam splicing. */
	public static CommandScepterItem.BarrierCloser PATHWAY_NODE_MOVER = null;
	/** Optional client-side supplier reporting whether {@code BUILD -> BARRIER} Lock/Take-Only chest mode is active. */
	public static java.util.function.BooleanSupplier STORAGE_LOCK_MODE_ACTIVE = null;
	/** Optional client-side supplier providing mode-specific paused-barrier prompt text ({@code Take-Only} vs {@code Lock Chests}). */
	public static java.util.function.Supplier<String> STORAGE_LOCK_PAUSED_MESSAGE_SUPPLIER = null;
	/** Optional client-side handler toggling Protected Storage ("Do Not Touch") locks on Left-Click when Lock Chests mode is ON. */
	public static java.util.function.Predicate<BlockPos> STORAGE_LOCK_HANDLER = null;
	/** Optional client-side supplier reporting whether Cmd/Ctrl reset/action modifier is held during left-clicks. */
	public static java.util.function.BooleanSupplier CLIENT_COMMAND_MODIFIER_CHECKER = null;
	/** Optional client-side predicate reporting whether server config permits Sovereign flight for a mode. */
	public static java.util.function.Predicate<CommandMode> CLIENT_FLIGHT_ALLOWED_CHECKER = null;
	/** Optional client-side supplier reporting whether local BuildFlightManager survival flight is active. */
	public static java.util.function.BooleanSupplier CLIENT_FLIGHT_ACTIVE_CHECKER = null;

	private ScepterWorldInteractionHelper() {}

	/**
	 * Pure helper evaluating whether vanilla's 5x airborne block-breaking penalty should be waived
	 * for the given state flags (shared by {@link com.example.mixin.PlayerEntityMixin} and headless tests).
	 */
	public static boolean isAirborneMiningPenaltyWaived(
		boolean isCreativeOrSpectator,
		boolean isSubmergedInWater,
		boolean isFlightMode,
		boolean flightPermitted,
		boolean isFlyingOrTracked
	) {
		return !isCreativeOrSpectator
			&& !isSubmergedInWater
			&& isFlightMode
			&& flightPermitted
			&& isFlyingOrTracked;
	}

	/**
	 * Returns true when {@code player} is actively using Sovereign Arcane Flight in a flight-enabled
	 * scepter mode ({@code BUILD}, {@code MINE}, {@code DESIGN}) outside water, so client and server
	 * agree on normal ground block-breaking speed without rubber-banding.
	 */
	public static boolean shouldIgnoreAirborneMiningPenalty(PlayerEntity player) {
		if (player == null) {
			return false;
		}
		boolean creativeOrSpec = player.isCreative() || player.isSpectator();
		if (creativeOrSpec || player.isSubmergedIn(net.minecraft.registry.tag.FluidTags.WATER)) {
			return false;
		}
		ItemStack held = CommandScepterItem.getHeldScepter(player);
		if (held.isEmpty()) {
			return false;
		}
		CommandMode mode = getMode(held);
		boolean isFlightMode = mode == CommandMode.BUILD || mode == CommandMode.MINE || mode == CommandMode.DESIGN;
		if (!isFlightMode) {
			return false;
		}
		boolean flightPermitted;
		boolean isFlyingOrTracked;
		if (player instanceof ServerPlayerEntity serverPlayer) {
			flightPermitted = com.example.config.SovereignPermissions.canUseFlight(serverPlayer, mode);
			isFlyingOrTracked = serverPlayer.getAbilities().flying || ACTIVE_SERVER_BUILD_FLIERS.contains(serverPlayer.getUuid());
		} else {
			flightPermitted = CLIENT_FLIGHT_ALLOWED_CHECKER == null || CLIENT_FLIGHT_ALLOWED_CHECKER.test(mode);
			isFlyingOrTracked = player.getAbilities().flying
				|| (CLIENT_FLIGHT_ACTIVE_CHECKER != null && CLIENT_FLIGHT_ACTIVE_CHECKER.getAsBoolean());
		}
		return isAirborneMiningPenaltyWaived(creativeOrSpec, false, isFlightMode, flightPermitted, isFlyingOrTracked);
	}

	/**
	 * Returns true if the block at {@code pos} is an interactive storage container, door, redstone switch,
	 * workstation, or utility block that players should still be able to open/use when crouching with the scepter.
	 */
	public static boolean isInteractiveBlock(World world, BlockPos pos) {
		if (world == null || pos == null) {
			return false;
		}
		net.minecraft.block.entity.BlockEntity be = world.getBlockEntity(pos);
		if (be instanceof net.minecraft.inventory.Inventory
			|| com.example.entity.ai.logistics.ModStorageCompat.isModdedStorage(world, pos, be)) {
			return true;
		}
		net.minecraft.block.Block block = world.getBlockState(pos).getBlock();
		return block instanceof net.minecraft.block.DoorBlock
			|| block instanceof net.minecraft.block.TrapdoorBlock
			|| block instanceof net.minecraft.block.FenceGateBlock
			|| block instanceof net.minecraft.block.ButtonBlock
			|| block instanceof net.minecraft.block.LeverBlock
			|| block instanceof net.minecraft.block.CraftingTableBlock
			|| block instanceof net.minecraft.block.AnvilBlock
			|| block instanceof net.minecraft.block.BedBlock
			|| block instanceof net.minecraft.block.AbstractFurnaceBlock
			|| block instanceof net.minecraft.block.EnchantingTableBlock
			|| block instanceof net.minecraft.block.StonecutterBlock
			|| block instanceof net.minecraft.block.LoomBlock
			|| block instanceof net.minecraft.block.CartographyTableBlock
			|| block instanceof net.minecraft.block.SmithingTableBlock
			|| block instanceof net.minecraft.block.GrindstoneBlock
			|| block instanceof net.minecraft.block.LecternBlock
			|| block instanceof net.minecraft.block.BellBlock
			|| block instanceof net.minecraft.block.NoteBlock
			|| block instanceof net.minecraft.block.ComposterBlock;
	}

	/**
	 * Checks if the player is currently touching deep water or flying directly above deep water.
	 * If the water column is 5 blocks high or less (shallow water <= 5 blocks deep), the player
	 * is permitted to fly over it in BUILD mode.
	 *
	 * @param world  The world instance.
	 * @param player The player entity.
	/**
	 * Determines whether the player is over an unbuildable hazard.
	 * Flying over water and underwater is fully permitted for marine and aquatic construction.
	 *
	 * @return false always, enabling building and flight over water bodies of any depth and underwater.
	 */
	public static boolean isPlayerOverWater(World world, PlayerEntity player) {
		// Flight over water and underwater is fully supported for construction
		return false;
	}

	public static void handleInventoryTick(ItemStack stack, World world, Entity entity, int slot, boolean selected) {
		if (!(entity instanceof PlayerEntity player)) {
			return;
		}

		boolean isHeld = selected || player.getOffHandStack() == stack;
		boolean isFlightMode = isHeld && (getMode(stack) == CommandMode.BUILD || getMode(stack) == CommandMode.MINE || getMode(stack) == CommandMode.DESIGN);

		if (entity instanceof net.minecraft.server.network.ServerPlayerEntity serverPlayer) {
			java.util.UUID uuid = serverPlayer.getUuid();
			boolean flightPermitted = !isFlightMode || com.example.config.SovereignPermissions.canUseFlight(serverPlayer, getMode(stack));
			if (isFlightMode && flightPermitted) {
				// Water Flight Check: If player is flying or hovering over deep water in flight mode, exit flight mode (minions continue tasks)
				if (isPlayerOverWater(world, serverPlayer)) {
					setMode(stack, CommandMode.FOLLOW);

					if (!serverPlayer.isCreative() && !serverPlayer.isSpectator()) {
						serverPlayer.getAbilities().flying = false;
						serverPlayer.getAbilities().allowFlying = false;
						serverPlayer.sendAbilitiesUpdate();
					}
					// Keep in ACTIVE_SERVER_BUILD_FLIERS to ensure fall distance is zeroed until touching ground/water
					ACTIVE_SERVER_BUILD_FLIERS.add(uuid);

					serverPlayer.sendMessage(Text.literal("§c⚠ Flight mode cancelled: Flying over deep water is prohibited!§r"), true);
					serverPlayer.getServerWorld().playSound(null, serverPlayer.getBlockPos(), SoundEvents.ENTITY_GENERIC_EXTINGUISH_FIRE, SoundCategory.PLAYERS, 1.0F, 1.0F);
					serverPlayer.getServerWorld().spawnParticles(ParticleTypes.SPLASH, serverPlayer.getX(), serverPlayer.getY(), serverPlayer.getZ(), 20, 0.4D, 0.2D, 0.4D, 0.1D);
					return;
				}

				if (!serverPlayer.getAbilities().allowFlying || !serverPlayer.getAbilities().flying) {
					serverPlayer.getAbilities().allowFlying = true;
					serverPlayer.getAbilities().flying = true;
					serverPlayer.sendAbilitiesUpdate();
				}
				serverPlayer.fallDistance = 0.0F;
				ACTIVE_SERVER_BUILD_FLIERS.add(uuid);
			} else if (ACTIVE_SERVER_BUILD_FLIERS.contains(uuid)) {
				if (!serverPlayer.isCreative() && !serverPlayer.isSpectator()) {
					serverPlayer.getAbilities().flying = false;
					serverPlayer.getAbilities().allowFlying = false;
					serverPlayer.sendAbilitiesUpdate();
				}
				serverPlayer.fallDistance = 0.0F;
				if (serverPlayer.isOnGround() || serverPlayer.isTouchingWater()) {
					ACTIVE_SERVER_BUILD_FLIERS.remove(uuid);
				}
			}
			return;
		}

		if (!world.isClient()) {
			return;
		}

		// Active only when the scepter is held in main hand or off hand
		if (!isHeld) {
			return;
		}

		// Active only in BUILD mode (and strictly for BLUEPRINT mode, not AREA or BARRIER mode)
		if (getMode(stack) != CommandMode.BUILD || getBuildingMode(stack) != BuildingMode.BLUEPRINT) {
			return;
		}

		// Throttle particle and HUD updates to every 4 ticks
		if (player.age % 4 != 0) {
			return;
		}

		// Perform 64-block crosshair raycast against terrain (or use locked staged anchor when staging is active)
		BlockPos stagedAnchor = CLIENT_STAGED_ANCHOR_RESOLVER != null ? CLIENT_STAGED_ANCHOR_RESOLVER.apply(player) : null;
		final BlockPos anchorPos;
		final boolean isStaged;
		String bpId = getBlueprintId(stack);
		if (bpId == null || bpId.isBlank()) {
			return;
		}
		StructureBlueprint blueprint = BlueprintRegistry.get(bpId).orElse(null);
		if (blueprint == null || blueprint.getBlockCount() == 0) {
			return;
		}

		BlockRotation rotation = getRotation(stack);
		StructureBlueprint rotatedBlueprint = blueprint.rotate(rotation);

		if (stagedAnchor != null) {
			anchorPos = stagedAnchor;
			isStaged = true;
		} else {
			BlockHitResult hitResult = raycastBlockTarget(player, MINION_COMMAND_RADIUS);
			if (hitResult == null || hitResult.getType() != HitResult.Type.BLOCK) {
				return;
			}
			BlockPos clickedPos = hitResult.getBlockPos();
			Direction side = hitResult.getSide();
			anchorPos = com.example.blueprint.BlockJoiningHelper.resolveBlueprintAnchorClickPos(world, clickedPos, side, rotatedBlueprint);
			isStaged = false;
		}

		// Render perimeter ground bounding particles
		renderPerimeterParticles(world, anchorPos, rotatedBlueprint);

		// Project real-time HUD action-bar readout
		int angle = getRotationIndex(stack) * 90;
		String doorDir = resolveDoorDirection(rotatedBlueprint, rotation);
		if (isStaged) {
			ScepterKeybindLabels.Snapshot keys = ScepterKeybindLabels.get();
			player.sendMessage(
				Text.literal("§6✦ STAGED: " + rotatedBlueprint.getName() + " §8| §bRot: " + angle + "° §8| §eArrows Nudge · " + keys.useShort() + " Confirm · Esc Cancel"),
				true
			);
		} else {
			player.sendMessage(
				Text.literal("§6🏗 " + rotatedBlueprint.getName() + " §8| §bRotation: " + angle + "° §8| §a🚪 Door: " + doorDir),
				true
			);
		}
	}

	private static void renderPerimeterParticles(World world, BlockPos anchorPos, StructureBlueprint blueprint) {
		BlockBox box = blueprint.getBoundingBox();
		double minX = anchorPos.getX() + box.getMinX();
		double minY = anchorPos.getY() + box.getMinY() + 0.05D;
		double minZ = anchorPos.getZ() + box.getMinZ();
		double maxX = anchorPos.getX() + box.getMaxX() + 1.0D;
		double maxZ = anchorPos.getZ() + box.getMaxZ() + 1.0D;

		for (double x = minX; x <= maxX; x += 1.0D) {
			world.addParticle(ParticleTypes.WAX_ON, x, minY, minZ, 0.0D, 0.01D, 0.0D);
			world.addParticle(ParticleTypes.WAX_ON, x, minY, maxZ, 0.0D, 0.01D, 0.0D);
		}
		for (double z = minZ; z <= maxZ; z += 1.0D) {
			world.addParticle(ParticleTypes.WAX_ON, minX, minY, z, 0.0D, 0.01D, 0.0D);
			world.addParticle(ParticleTypes.WAX_ON, maxX, minY, z, 0.0D, 0.01D, 0.0D);
		}
	}

	private static String resolveDoorDirection(StructureBlueprint blueprint, BlockRotation rotation) {
		for (BlueprintBlock block : blueprint.getBlocks()) {
			if (block.state().getBlock() instanceof DoorBlock && block.state().contains(DoorBlock.FACING)) {
				return block.state().get(DoorBlock.FACING).getName().toUpperCase();
			}
		}
		final Direction frontDir;
		if (rotation == BlockRotation.CLOCKWISE_90) {
			frontDir = Direction.WEST;
		} else if (rotation == BlockRotation.CLOCKWISE_180) {
			frontDir = Direction.NORTH;
		} else if (rotation == BlockRotation.COUNTERCLOCKWISE_90) {
			frontDir = Direction.EAST;
		} else {
			frontDir = Direction.SOUTH;
		}
		return frontDir.getName().toUpperCase();
	}

	public static ActionResult handleUseOnBlock(ItemUsageContext context) {
		PlayerEntity player = context.getPlayer();
		if (player == null) {
			return ActionResult.PASS;
		}

		World world = context.getWorld();
		ItemStack stack = context.getStack();
		BlockPos clickedPos = context.getBlockPos();
		Direction side = context.getSide();
		CommandMode mode = getMode(stack);
		SquadGroup squad = getTargetSquad(stack);

		// Sneak + Right-Click: Preserve normal opening/toggling on interactive blocks (doors, chests, etc.);
		// otherwise open the Command Hub GUI on client (matching Barrier & all other modes).
		if (player.isSneaking()) {
			if (!player.isSpectator() && isInteractiveBlock(world, clickedPos)) {
				BlockHitResult hit = new BlockHitResult(context.getHitPos(), side, clickedPos, context.hitsInsideBlock());
				ActionResult blockResult = world.getBlockState(clickedPos).onUse(world, player, hit);
				if (blockResult.isAccepted()) {
					return blockResult;
				}
				// Prevent falling through to Item.use() (which would open the Command Hub on e.g. Iron Doors)
				return ActionResult.CONSUME;
			}
			if (world.isClient() && SCREEN_OPENER != null) {
				SCREEN_OPENER.openScreen(player, context.getHand(), stack);
			}
			return ActionResult.success(world.isClient());
		}

		// DEFAULT Mode: Standby mode. Pass through all block interactions so default Minecraft actions execute.
		if (mode == CommandMode.DEFAULT) {
			return ActionResult.PASS;
		}

		// 1. Crosshair Entity Check: if an entity is aligned with the cursor (including high-altitude views)
		// (and not obstructed by terrain), prioritize entity interaction over ground waypoint.
		if (mode == CommandMode.PATHWAY && ScepterChargeAttackHelper.isPlayerCustomizingPathway(player, stack)) {
			// Skip entity assignment/ping when actively customizing a pathway route
		} else {
		EntityHitResult cursorEntityHit = raycastEntityTarget(player, Math.max(MINION_COMMAND_RADIUS, 128.0D));
		if (cursorEntityHit != null && cursorEntityHit.getEntity() instanceof LivingEntity targetEntity) {
			// Individual Minion Follow or Pathway Assignment: Raycast hitting an owned minion
			if (targetEntity instanceof MinionEntity minion && minion.isOwner(player)) {
				if (mode == CommandMode.PATHWAY) {
					if (!player.isSneaking()) {
						assignMinionToActivePatrolRoute(player, minion, stack);
					}
					return ActionResult.success(world.isClient());
				}
				commandIndividualMinionFollow(player, minion);
				return ActionResult.success(world.isClient());
			}

			if (mode == CommandMode.RECRUIT) {
				if (isRecruitableMob(targetEntity)) {
					if (!world.isClient() && world instanceof ServerWorld serverWorld) {
						transfigureEntityToMinion(serverWorld, player, (MobEntity) targetEntity);
					}
					return ActionResult.success(world.isClient());
				} else {
					if (!world.isClient()) {
						if (isBossEntity(targetEntity)) {
							player.sendMessage(Text.literal("§c✦ Boss entities are too powerful to enthrall!§r"), true);
						} else {
							player.sendMessage(Text.literal("§c✦ Cannot enthrall this entity! Only living non-minion mobs can be recruited.§r"), true);
						}
					}
					return ActionResult.FAIL;
				}
			} else if (ScepterCommandDirectiveHelper.tryPingTargetEntity(player, world, targetEntity, squad)) {
				return ActionResult.success(world.isClient());
			}
		}
		}

		// BUILD Mode: Anchor construction session at clicked block face or open confirm modal (AREA)
		if (mode == CommandMode.BUILD) {
			BuildingMode buildingMode = getBuildingMode(stack);
			if (buildingMode == BuildingMode.BARRIER) {
				if (world.isClient() && STORAGE_LOCK_MODE_ACTIVE != null && STORAGE_LOCK_MODE_ACTIVE.getAsBoolean()) {
					// Lock Chests mode disables barrier controls so right-click opens chests/containers normally.
					return ActionResult.PASS;
				}

				BlockPos targetPos = world.getBlockState(clickedPos).isReplaceable()
					? clickedPos
					: (side != null ? clickedPos.offset(side) : clickedPos.up());

				if (world.isClient()) {
					long now = System.currentTimeMillis();
					if (now - ScepterAreaSelectionHelper.lastBuildClickTimestamp < BUILD_CLICK_DEBOUNCE_MS) {
						return ActionResult.SUCCESS;
					}
					ScepterAreaSelectionHelper.lastBuildClickTimestamp = now;

					// 0. Right-clicking while moving a waypoint cancels the move cleanly instead of deleting another node
					if (BARRIER_MOVE_CANCELLER != null && BARRIER_MOVE_CANCELLER.getAsBoolean()) {
						return ActionResult.SUCCESS;
					}

					// 1. Right-click on a barrier waypoint (or its beam) -> Remove it!
					if (BARRIER_REMOVER != null && BARRIER_REMOVER.removeBarrierAt(targetPos, clickedPos)) {
						return ActionResult.SUCCESS;
					}

					// 2. Right-click on non-waypoint ground -> Open Seal modal ONLY if at least 2 waypoints are placed!
					int count = BARRIER_PENDING_COUNT != null ? BARRIER_PENDING_COUNT.getAsInt() : 0;
					if (count >= 2 && BARRIER_MODAL_OPENER != null) {
						BARRIER_MODAL_OPENER.openBarrierModal(player, context.getHand(), stack);
					}
				}
				return ActionResult.success(world.isClient());
			}
			if (buildingMode == BuildingMode.AREA) {
				if (world.isClient() && BUILD_MODAL_OPENER != null) {
					BlockPos p1 = getBuildPos1(stack);
					BlockPos p2 = getBuildPos2(stack);
					BUILD_MODAL_OPENER.openBuildModal(player, context.getHand(), stack, p1, p2);
				}
				return ActionResult.success(world.isClient());
			}
			String activeBpId = getBlueprintId(stack);
			if (activeBpId == null || activeBpId.isBlank()) {
				return ActionResult.PASS;
			}
			if (player.getItemCooldownManager().isCoolingDown(stack.getItem())) {
				return ActionResult.success(world.isClient());
			}
			// Client UseBlockCallback + UseItemCallback own the two-step blueprint staging & confirmation flow
			// and dispatch AnchorConstructionPayload to the server upon the second (confirm) right-click.
			return ActionResult.success(world.isClient());
		}

		// PATHWAY Mode: Option A Barrier workflow (Right-Click cancels move, removes single waypoint, or opens Confirm modal >=2)
		if (mode == CommandMode.PATHWAY) {
			BlockPos targetPos = world.getBlockState(clickedPos).isReplaceable()
				? clickedPos
				: (side != null ? clickedPos.offset(side) : clickedPos.up());
			if (world.isClient()) {
				long now = System.currentTimeMillis();
				if (now - ScepterAreaSelectionHelper.lastBuildClickTimestamp < BUILD_CLICK_DEBOUNCE_MS) {
					return ActionResult.SUCCESS;
				}
				ScepterAreaSelectionHelper.lastBuildClickTimestamp = now;

				if (PATHWAY_MOVE_CANCELLER != null && PATHWAY_MOVE_CANCELLER.getAsBoolean()) {
					return ActionResult.SUCCESS;
				}
				if (PATHWAY_REMOVER != null && PATHWAY_REMOVER.removeBarrierAt(targetPos, clickedPos)) {
					return ActionResult.SUCCESS;
				}
				int count = PATHWAY_PENDING_COUNT != null ? PATHWAY_PENDING_COUNT.getAsInt() : 0;
				if (count >= 2 && PATHWAY_MODAL_OPENER != null) {
					PATHWAY_MODAL_OPENER.openBarrierModal(player, context.getHand(), stack);
					return ActionResult.SUCCESS;
				}
				if (count == 1) {
					ScepterKeybindLabels.Snapshot keys = ScepterKeybindLabels.get();
					player.sendMessage(Text.literal("§3✦ Place at least 2 waypoints (" + keys.attackFull() + ") before sealing, or " + keys.useFull() + " Point 1 to remove."), true);
					return ActionResult.SUCCESS;
				}
			}
			if (ScepterChargeAttackHelper.isPlayerCustomizingPathway(player, stack)) {
				return ActionResult.CONSUME;
			}
			// Idle with 0 draft nodes and no waypoint hit: fall through cleanly for route cycling / hold rally
			return ActionResult.PASS;
		}

		// DESIGN Mode: Right-click triggers custom blueprint capture modal if corners are set
		if (mode == CommandMode.DESIGN) {
			if (world.isClient() && CAPTURE_MODAL_OPENER != null) {
				BlockPos p1 = getDesignPos1(stack);
				BlockPos p2 = getDesignPos2(stack);
				CAPTURE_MODAL_OPENER.openCaptureModal(player, context.getHand(), stack, p1, p2);
			}
			return ActionResult.success(world.isClient());
		}

		// MINE Mode: Open confirm modal (Custom Area Selection)
		if (mode == CommandMode.MINE) {
			if (world.isClient() && MINE_MODAL_OPENER != null) {
				BlockPos p1 = getMinePos1(stack);
				BlockPos p2 = getMinePos2(stack);
				MINE_MODAL_OPENER.openMineModal(player, context.getHand(), stack, p1, p2);
			}
			return ActionResult.success(world.isClient());
		}

		// Point-and-Click Waypoint Ping:
		// Right-clicking ground places a temporary beacon marker:
		// Squad marches to and holds that position.
		BlockPos waypointPos = world.getBlockState(clickedPos).isReplaceable() ? clickedPos : clickedPos.offset(side);
		executeGroundWaypointPing(player, world, waypointPos, squad);
		return ActionResult.success(world.isClient());
	}

	/**
	 * Anchors a construction or dismantle session on the server at the specified clicked position and face.
	 * Resolves category blueprints, procedural seeds, rotations, dynamic organic weathering, and foundation snapping.
	 */
	public static boolean executeBuildPlacement(
		ServerWorld serverWorld,
		PlayerEntity player,
		ItemStack stack,
		BlockPos clickedPos,
		Direction side,
		boolean isDismantle
	) {
		return executeBuildPlacement(serverWorld, player, stack, clickedPos, side, isDismantle, false);
	}

	/**
	 * Anchors a construction or dismantle session on the server at the specified clicked position and face.
	 * When {@code exactAnchor} is {@code true}, {@code clickedPos} is treated directly as the final anchor coordinate
	 * without re-applying replaceable-block or face-offset adjustments (used by client staged blueprint nudging).
	 */
	public static boolean executeBuildPlacement(
		ServerWorld serverWorld,
		PlayerEntity player,
		ItemStack stack,
		BlockPos clickedPos,
		Direction side,
		boolean isDismantle,
		boolean exactAnchor
	) {
		// Direct blueprint-based dismantle mode is removed.
		// Mining is exclusively handled via area selection (two-corner marking).
		if (isDismantle) {
			player.sendMessage(Text.literal("§e⚠ Use the area mining tool to mark two corners for miners.§r"), true);
			return false;
		}

		if (player.getItemCooldownManager().isCoolingDown(stack.getItem())) {
			return false;
		}
		player.getItemCooldownManager().set(stack.getItem(), 10);

		BlockPos anchorPos = exactAnchor
			? clickedPos
			: (serverWorld.getBlockState(clickedPos).isReplaceable() ? clickedPos : clickedPos.offset(side));
		String bpId = getBlueprintId(stack);

		StructureBlueprint blueprint = com.example.blueprint.BlueprintRegistry.get(bpId).orElse(null);
		if (blueprint == null || blueprint.getBlockCount() == 0) {
			player.sendMessage(Text.literal("§c⚠ No valid custom blueprint selected! Capture a structure in DESIGN mode first.§r"), true);
			return false;
		}

		// Rotate to commander's orientation with 100% exact captured blocks
		blueprint = blueprint.rotate(getRotation(stack));
		ConstructionManager.getInstance().startSession(serverWorld, anchorPos, blueprint, player);

		if (!player.isCreative()) {
			Box searchBox = player.getBoundingBox().expand(MINION_COMMAND_RADIUS);
			List<MinionEntity> nearbyMinions = serverWorld.getEntitiesByClass(
				MinionEntity.class,
				searchBox,
				m -> m.isAlive() && m.isOwner(player)
			);
			int totalReq = blueprint.getBlockCount();
			int totalAvail = 0;
			java.util.Map<net.minecraft.item.Item, Integer> containerCounts = com.example.entity.ai.logistics.MinionHarvestingHelper.countItemsInNearbyContainers(
				serverWorld, anchorPos, com.example.entity.ai.logistics.MinionHarvestingHelper.VILLAGE_CONTAINER_SEARCH_RADIUS, com.example.entity.ai.logistics.MinionHarvestingHelper.VILLAGE_CONTAINER_VERTICAL_RADIUS, null, player.getUuid()
			);
			java.util.Map<net.minecraft.item.Item, Integer> requiredItems = blueprint.getRequiredItems();
			java.util.Map<net.minecraft.item.Item, Integer> sharedPool = new java.util.HashMap<>(containerCounts);
			for (int i = 0; i < player.getInventory().size(); i++) {
				ItemStack s = player.getInventory().getStack(i);
				if (!s.isEmpty()) sharedPool.merge(s.getItem(), s.getCount(), Integer::sum);
			}
			long carriedFuel = 0L;
			for (MinionEntity m : nearbyMinions) {
				carriedFuel += Math.max(0, m.getFurnaceFuelTicks());
				net.minecraft.inventory.SimpleInventory inv = m.getInventory();
				for (int s = 0; s < inv.size(); s++) {
					ItemStack st = inv.getStack(s);
					if (!st.isEmpty()) sharedPool.merge(st.getItem(), st.getCount(), Integer::sum);
				}
			}
			java.util.Map<net.minecraft.item.Item, com.example.entity.ai.logistics.VanillaCraftabilitySolver.CraftEstimate> craftEstimates =
				com.example.entity.ai.logistics.VanillaCraftabilitySolver.solveAll(serverWorld, sharedPool, carriedFuel, requiredItems);
			for (java.util.Map.Entry<net.minecraft.item.Item, Integer> entry : requiredItems.entrySet()) {
				net.minecraft.item.Item item = entry.getKey();
				int req = entry.getValue();
				int count = 0;
				for (int i = 0; i < player.getInventory().size(); i++) {
					ItemStack s = player.getInventory().getStack(i);
					if (!s.isEmpty() && s.isOf(item)) count += s.getCount();
				}
				for (MinionEntity m : nearbyMinions) {
					net.minecraft.inventory.SimpleInventory inv = m.getInventory();
					for (int s = 0; s < inv.size(); s++) {
						ItemStack st = inv.getStack(s);
						if (!st.isEmpty() && st.isOf(item)) count += st.getCount();
					}
				}
				count += containerCounts.getOrDefault(item, 0);
				count += craftEstimates.getOrDefault(item, com.example.entity.ai.logistics.VanillaCraftabilitySolver.CraftEstimate.NONE).craftableCount();
				totalAvail += Math.min(req, count);
			}
			int pct = totalReq > 0 ? (int) Math.round((double) totalAvail / (double) totalReq * 100.0D) : 100;
			String readinessText = (pct >= 100)
				? "§a✔ 100% Ready (All materials in bags or nearby chests)"
				: "§e" + pct + "% Ready §7(" + totalAvail + "/" + totalReq + "b in bags/chests & " + nearbyMinions.size() + " minions)";
			player.sendMessage(Text.literal("§6📋 BOM Delta: " + readinessText), true);
		}

		return true;
	}

	/**
	 * Anchors a dismantle session on the server at the specified clicked position.
	 */
	public static boolean executeMinePlacement(
		ServerWorld serverWorld,
		PlayerEntity player,
		ItemStack stack,
		BlockPos clickedPos
	) {
		if (player.getItemCooldownManager().isCoolingDown(stack.getItem())) {
			return false;
		}
		player.getItemCooldownManager().set(stack.getItem(), 10);

		BlockPos anchorPos = clickedPos;
		Optional<ConstructionSession> existing = ConstructionManager.getInstance().getSessionAt(anchorPos);
		if (existing.isEmpty()) {
			for (ConstructionSession s : ConstructionManager.getInstance().getSessionsForOwner(player.getUuid())) {
				if (s.isActive() && s.getWorldBoundingBox().contains(clickedPos)) {
					existing = Optional.of(s);
					break;
				}
			}
		}
		String bpId = getBlueprintId(stack);
		StructureBlueprint blueprint = existing.map(ConstructionSession::getBlueprint).orElseGet(() -> {
			StructureBlueprint raw = BlueprintRegistry.getOrDefault(bpId);
			return raw != null ? raw.rotate(getRotation(stack)) : null;
		});
		BlockPos targetAnchor = existing.map(ConstructionSession::getAnchorPos).orElse(anchorPos);
		ConstructionManager.getInstance().startDismantleSession(serverWorld, targetAnchor, blueprint, player);
		return true;
	}

	public static TypedActionResult<ItemStack> handleUse(World world, PlayerEntity player, Hand hand) {
		ItemStack stack = player.getStackInHand(hand);

		// Sneak + Right-Click: Open Command Hub GUI on client
		if (player.isSneaking()) {
			if (world.isClient() && SCREEN_OPENER != null) {
				SCREEN_OPENER.openScreen(player, hand, stack);
			}
			return TypedActionResult.success(stack, world.isClient());
		}

		CommandMode mode = getMode(stack);
		if (mode == CommandMode.DEFAULT) {
			return TypedActionResult.pass(stack);
		}
		if (mode == CommandMode.DESIGN) {
			if (world.isClient() && CAPTURE_MODAL_OPENER != null) {
				BlockPos p1 = getDesignPos1(stack);
				BlockPos p2 = getDesignPos2(stack);
				CAPTURE_MODAL_OPENER.openCaptureModal(player, hand, stack, p1, p2);
			}
			return TypedActionResult.success(stack, world.isClient());
		}

		if (mode == CommandMode.MINE && getMiningMode(stack) == MiningMode.AREA) {
			if (world.isClient() && MINE_MODAL_OPENER != null) {
				BlockPos p1 = getMinePos1(stack);
				BlockPos p2 = getMinePos2(stack);
				MINE_MODAL_OPENER.openMineModal(player, hand, stack, p1, p2);
			}
			return TypedActionResult.success(stack, world.isClient());
		}

		if (mode == CommandMode.PATHWAY) {
			if (world.isClient()) {
				BlockHitResult tacticalHit = CLIENT_TARGET_RESOLVER != null ? CLIENT_TARGET_RESOLVER.getTarget(player) : null;
				BlockPos targetPos = null;
				BlockPos clickedPos = null;
				if (tacticalHit != null && tacticalHit.getType() == HitResult.Type.BLOCK) {
					clickedPos = tacticalHit.getBlockPos();
					targetPos = (world.getBlockState(clickedPos).isReplaceable())
						? clickedPos
						: (tacticalHit.getSide() != null ? clickedPos.offset(tacticalHit.getSide()) : clickedPos.up());
				}

				if (PATHWAY_MOVE_CANCELLER != null && PATHWAY_MOVE_CANCELLER.getAsBoolean()) {
					return TypedActionResult.success(stack, world.isClient());
				}
				if (PATHWAY_REMOVER != null && PATHWAY_REMOVER.removeBarrierAt(targetPos, clickedPos)) {
					return TypedActionResult.success(stack, world.isClient());
				}
				int count = PATHWAY_PENDING_COUNT != null ? PATHWAY_PENDING_COUNT.getAsInt() : 0;
				if (count >= 2 && PATHWAY_MODAL_OPENER != null) {
					PATHWAY_MODAL_OPENER.openBarrierModal(player, hand, stack);
					return TypedActionResult.success(stack, world.isClient());
				}
				if (count == 1) {
					ScepterKeybindLabels.Snapshot keys = ScepterKeybindLabels.get();
					player.sendMessage(Text.literal("§3✦ Place at least 2 waypoints (" + keys.attackFull() + ") before sealing, or " + keys.useFull() + " Point 1 to remove."), true);
					return TypedActionResult.success(stack, world.isClient());
				}
			}
			if (ScepterChargeAttackHelper.isPlayerCustomizingPathway(player, stack)) {
				player.clearActiveItem();
				return TypedActionResult.fail(stack);
			}
			// Idle with 0 draft nodes: fall through to charge / quick route cycle / sector rally
		}

		if (mode == CommandMode.BUILD && getBuildingMode(stack) == BuildingMode.BARRIER) {
			if (world.isClient() && STORAGE_LOCK_MODE_ACTIVE != null && STORAGE_LOCK_MODE_ACTIVE.getAsBoolean()) {
				// Lock Chests mode disables barrier controls so right-click behaves normally.
				return TypedActionResult.pass(stack);
			}
			if (world.isClient()) {
				BlockHitResult tacticalHit = CLIENT_TARGET_RESOLVER != null ? CLIENT_TARGET_RESOLVER.getTarget(player) : null;
				BlockPos targetPos = null;
				BlockPos clickedPos = null;
				if (tacticalHit != null && tacticalHit.getType() == HitResult.Type.BLOCK) {
					clickedPos = tacticalHit.getBlockPos();
					targetPos = (world.getBlockState(clickedPos).isReplaceable())
						? clickedPos
						: (tacticalHit.getSide() != null ? clickedPos.offset(tacticalHit.getSide()) : clickedPos.up());
				}

				// 0. Right-click while moving a waypoint cancels move cleanly
				if (BARRIER_MOVE_CANCELLER != null && BARRIER_MOVE_CANCELLER.getAsBoolean()) {
					return TypedActionResult.success(stack, world.isClient());
				}

				// 1. Right-click on a barrier waypoint (or its beam in air/from camera) -> Remove it!
				if (BARRIER_REMOVER != null && BARRIER_REMOVER.removeBarrierAt(targetPos, clickedPos)) {
					return TypedActionResult.success(stack, world.isClient());
				}

				// 2. Right-click on non-waypoint air / ground -> Open Seal modal ONLY if at least 2 waypoints are placed!
				int count = BARRIER_PENDING_COUNT != null ? BARRIER_PENDING_COUNT.getAsInt() : 0;
				if (count >= 2 && BARRIER_MODAL_OPENER != null) {
					BARRIER_MODAL_OPENER.openBarrierModal(player, hand, stack);
				}
			}
			return TypedActionResult.success(stack, world.isClient());
		}

		if (mode == CommandMode.BUILD && getBuildingMode(stack) == BuildingMode.AREA) {
			if (world.isClient() && BUILD_MODAL_OPENER != null) {
				BlockPos p1 = getBuildPos1(stack);
				BlockPos p2 = getBuildPos2(stack);
				BUILD_MODAL_OPENER.openBuildModal(player, hand, stack, p1, p2);
			}
			return TypedActionResult.success(stack, world.isClient());
		}

		if (mode == CommandMode.BUILD && getBuildingMode(stack) == BuildingMode.BLUEPRINT) {
			String bpId = getBlueprintId(stack);
			if (bpId == null || bpId.isBlank()) {
				return TypedActionResult.pass(stack);
			}
			return TypedActionResult.success(stack, world.isClient());
		}

		player.setCurrentHand(hand);
		return TypedActionResult.consume(stack);
	}

	public static ActionResult handleUseOnEntity(ItemStack stack, PlayerEntity user, LivingEntity entity, Hand hand) {
		World world = user.getWorld();
		CommandMode mode = getMode(stack);
		if (mode == CommandMode.DEFAULT) {
			return ActionResult.PASS;
		}
		SquadGroup squad = getTargetSquad(stack);

		// Check primed escort first
		if (entity instanceof MinionEntity minion && minion.isOwner(user)) {
			if (handlePrimedEscort(user, minion)) {
				return ActionResult.success(world.isClient());
			}
		}

		// Sneak + Right-Click on an owned minion passes through to open the Minion Screen GUI
		if (user.isSneaking() && entity instanceof MinionEntity minion && minion.isOwner(user)) {
			return ActionResult.PASS;
		}

		if (mode == CommandMode.PATHWAY && world.isClient() && entity instanceof MinionEntity minion && minion.isOwner(user)) {
			if (PATHWAY_MOVE_CANCELLER != null && PATHWAY_MOVE_CANCELLER.getAsBoolean()) {
				return ActionResult.SUCCESS;
			}
			int draftCount = PATHWAY_PENDING_COUNT != null ? PATHWAY_PENDING_COUNT.getAsInt() : 0;
			if (draftCount >= 2 && PATHWAY_MODAL_OPENER != null) {
				PATHWAY_MODAL_OPENER.openBarrierModal(user, hand, stack);
				return ActionResult.SUCCESS;
			}
			if (draftCount == 1) {
				ScepterKeybindLabels.Snapshot keys = ScepterKeybindLabels.get();
				user.sendMessage(Text.literal("§3✦ Place at least 2 waypoints (" + keys.attackFull() + ") before sealing, or " + keys.useFull() + " Point 1 to remove."), true);
				return ActionResult.SUCCESS;
			}
		}

		if (mode == CommandMode.PATHWAY && entity instanceof MinionEntity && ScepterChargeAttackHelper.isPlayerCustomizingPathway(user, stack)) {
			return ActionResult.CONSUME;
		}
		// PATHWAY Mode: Right-clicking an owned minion while not shifting assigns/unassigns to the active route
		if (mode == CommandMode.PATHWAY && entity instanceof MinionEntity minion && minion.isOwner(user)) {
			assignMinionToActivePatrolRoute(user, minion, stack);
			return ActionResult.success(world.isClient());
		}

		// Individual Minion Follow: Direct right-click on an owned minion
		if (entity instanceof MinionEntity minion && minion.isOwner(user)) {
			commandIndividualMinionFollow(user, minion);
			return ActionResult.success(world.isClient());
		}

		// RECRUIT Mode: Enthrall living non-boss mob into MinionEntity
		if (mode == CommandMode.RECRUIT) {
			if (!isRecruitableMob(entity)) {
				if (!world.isClient()) {
					if (isBossEntity(entity)) {
						user.sendMessage(Text.literal("§c✦ Boss entities are too powerful to enthrall!§r"), true);
					} else {
						user.sendMessage(Text.literal("§c✦ Cannot enthrall this entity! Only living non-minion mobs can be recruited.§r"), true);
					}
				}
				return ActionResult.FAIL;
			}

			if (!world.isClient() && world instanceof ServerWorld serverWorld) {
				transfigureEntityToMinion(serverWorld, user, (MobEntity) entity);
			}

			return ActionResult.success(world.isClient());
		}

		// Hostile entity focus-fire ping:
		// Right-clicking a hostile/attackable entity focus-fires that specific target
		if (isTargetableEntity(user, entity)) {
			executeHostileEntityPing(user, world, entity, squad);
			return ActionResult.success(world.isClient());
		}

		return ActionResult.PASS;
	}
}
