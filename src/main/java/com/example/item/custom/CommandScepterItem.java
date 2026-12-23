package com.example.item.custom;

import com.example.blueprint.BlueprintRegistry;
import com.example.blueprint.StructureBlueprint;
import com.example.component.BuildingMode;
import com.example.component.CommandMode;
import com.example.component.MiningMode;
import com.example.component.SquadGroup;
import com.example.entity.custom.MinionEntity;
import com.example.entity.custom.MinionRole;
import com.example.patrol.PatrolRoute;
import java.util.List;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.util.Identifier;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.UseAction;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/**
 * The Loki Command Scepter: A high-tier tactical relic allowing the player to orchestrate
 * minion thralls and multiblock construction.
 * <p>
 * Acts as the {@link Item} entrypoint and backwards-compatible public API facade delegating to:
 * <ul>
 *   <li>{@link ScepterStateHelper} — mode, squad, role, route, blueprint, and rotation state</li>
 *   <li>{@link ScepterAreaSelectionHelper} — Design, Mine Area, and Build Area corners &amp; debouncing</li>
 *   <li>{@link ScepterChargeAttackHelper} — Banner of Courage 90° sector charge &amp; mass assault</li>
 *   <li>{@link ScepterWorldInteractionHelper} — world tick flight/particles, block placement, air &amp; entity use</li>
 *   <li>{@link ScepterTargetingAndRaycastHelper} — recruitment/boss guards and crosshair raycasting</li>
 *   <li>{@link ScepterCommandDirectiveHelper} — selection, escort tethering, pings, broadcasts, and retreat</li>
 * </ul>
 */
public class CommandScepterItem extends Item {

	public static final double MINION_COMMAND_RADIUS = 64.0D;

	@FunctionalInterface
	public interface ScreenOpener {
		void openScreen(PlayerEntity player, Hand hand, ItemStack stack);
	}

	public static ScreenOpener SCREEN_OPENER = null;

	@FunctionalInterface
	public interface CaptureModalOpener {
		void openCaptureModal(PlayerEntity player, Hand hand, ItemStack stack, BlockPos pos1, BlockPos pos2);
	}

	public static CaptureModalOpener CAPTURE_MODAL_OPENER = null;

	@FunctionalInterface
	public interface MineModalOpener {
		void openMineModal(PlayerEntity player, Hand hand, ItemStack stack, BlockPos pos1, BlockPos pos2);
	}

	public static MineModalOpener MINE_MODAL_OPENER = null;

	@FunctionalInterface
	public interface BuildModalOpener {
		void openBuildModal(PlayerEntity player, Hand hand, ItemStack stack, BlockPos pos1, BlockPos pos2);
	}

	public static BuildModalOpener BUILD_MODAL_OPENER = null;

	@FunctionalInterface
	public interface DesignCornerStepper {
		int stepCorner(BlockPos pos);
	}

	public static DesignCornerStepper DESIGN_CORNER_STEPPER = null;

	@FunctionalInterface
	public interface DesignCornerResetter {
		void resetCorners();
	}

	public static DesignCornerResetter DESIGN_CORNER_RESETTER = null;
	public static Runnable DESIGN_CLICK_CONSUMER = null;

	@FunctionalInterface
	public interface MineCornerStepper {
		int stepCorner(BlockPos pos);
	}

	public static MineCornerStepper MINE_CORNER_STEPPER = null;

	@FunctionalInterface
	public interface MineCornerResetter {
		void resetCorners();
	}

	public static MineCornerResetter MINE_CORNER_RESETTER = null;
	public static Runnable MINE_CLICK_CONSUMER = null;

	@FunctionalInterface
	public interface BuildCornerStepper {
		int stepCorner(BlockPos pos);
	}

	public static BuildCornerStepper BUILD_CORNER_STEPPER = null;

	@FunctionalInterface
	public interface BuildCornerResetter {
		void resetCorners();
	}

	public static BuildCornerResetter BUILD_CORNER_RESETTER = null;
	public static Runnable BUILD_CLICK_CONSUMER = null;
	public static java.util.function.Supplier<net.minecraft.block.Block> CLIENT_BUILD_FILL_BLOCK_SUPPLIER = null;

	@FunctionalInterface
	public interface BuildCornerOriginRecorder {
		void recordOrigin(int step, BlockPos clickedBlock, net.minecraft.util.math.Direction side);
	}

	public static BuildCornerOriginRecorder BUILD_CORNER_ORIGIN_RECORDER = null;

	@FunctionalInterface
	public interface BarrierNodeAppender {
		int addNode(BlockPos pos);
	}

	@FunctionalInterface
	public interface BarrierZoneSealer {
		boolean seal();
	}

	@FunctionalInterface
	public interface BarrierResetter {
		void clear();
	}

	@FunctionalInterface
	public interface BarrierModalOpener {
		void openBarrierModal(PlayerEntity player, Hand hand, ItemStack stack);
	}

	public static BarrierNodeAppender BARRIER_NODE_APPENDER = null;
	public static BarrierZoneSealer BARRIER_ZONE_SEALER = null;
	public static BarrierResetter BARRIER_RESETTER = null;
	public static BarrierModalOpener BARRIER_MODAL_OPENER = null;

	@FunctionalInterface
	public interface BarrierRemover {
		boolean removeBarrierAt(BlockPos targetPos, BlockPos clickedPos);
	}

	@FunctionalInterface
	public interface BarrierCloser {
		boolean tryCloseLoop(BlockPos targetPos, BlockPos clickedPos);
	}

	@FunctionalInterface
	public interface BarrierResumer {
		boolean tryResumeAt(BlockPos targetPos, BlockPos clickedPos);
	}

	public static BarrierRemover BARRIER_REMOVER = null;
	public static BarrierCloser BARRIER_CLOSER = null;
	public static BarrierResumer BARRIER_RESUMER = null;
	public static java.util.function.IntSupplier BARRIER_PENDING_COUNT = null;

	public static BarrierNodeAppender PATHWAY_NODE_APPENDER = null;
	public static BarrierResetter PATHWAY_RESETTER = null;
	public static BarrierModalOpener PATHWAY_MODAL_OPENER = null;
	public static BarrierRemover PATHWAY_REMOVER = null;
	public static BarrierCloser PATHWAY_CLOSER = null;
	public static BarrierResumer PATHWAY_RESUMER = null;
	public static java.util.function.IntSupplier PATHWAY_PENDING_COUNT = null;

	@FunctionalInterface
	public interface ClientTargetResolver {
		BlockHitResult getTarget(PlayerEntity player);
	}

	public static ClientTargetResolver CLIENT_TARGET_RESOLVER = null;

	@FunctionalInterface
	public interface ClientWaypointChecker {
		boolean isWaypoint(int routeId, BlockPos pos);
	}

	public static ClientWaypointChecker CLIENT_WAYPOINT_CHECKER = null;

	public static boolean isClientWaypoint(ItemStack stack, BlockPos pos) {
		if (CLIENT_WAYPOINT_CHECKER != null) {
			int routeId = getActivePatrolRoute(stack);
			if (routeId < 0) {
				return false;
			}
			return CLIENT_WAYPOINT_CHECKER.isWaypoint(routeId, pos);
		}
		return false;
	}

	public CommandScepterItem(Settings settings) {
		super(settings);
	}

	public static final long DESIGN_CLICK_DEBOUNCE_MS = 350L;
	public static final long MINE_CLICK_DEBOUNCE_MS = 350L;
	public static final long BUILD_CLICK_DEBOUNCE_MS = 350L;

	@FunctionalInterface
	public interface RouteListProvider {
		List<PatrolRoute> getRoutes();
	}

	public static RouteListProvider CLIENT_ROUTE_PROVIDER = null;

	public static final TagKey<EntityType<?>> C_BOSSES = TagKey.of(RegistryKeys.ENTITY_TYPE, Identifier.of("c", "bosses"));

	public static CommandMode getMode(ItemStack stack) {
		return ScepterStateHelper.getMode(stack);
	}

	public static void setMode(ItemStack stack, CommandMode mode) {
		ScepterStateHelper.setMode(stack, mode);
	}

	public static CommandMode cycleMode(ItemStack stack, PlayerEntity player, World world) {
		return ScepterStateHelper.cycleMode(stack, player, world);
	}

	public static SquadGroup getTargetSquad(ItemStack stack) {
		return ScepterStateHelper.getTargetSquad(stack);
	}

	public static void setTargetSquad(ItemStack stack, SquadGroup squad) {
		ScepterStateHelper.setTargetSquad(stack, squad);
	}

	public static MiningMode getMiningMode(ItemStack stack) {
		return ScepterStateHelper.getMiningMode(stack);
	}

	public static void setMiningMode(ItemStack stack, MiningMode mode) {
		ScepterStateHelper.setMiningMode(stack, mode);
	}

	public static MiningMode cycleMiningMode(ItemStack stack, PlayerEntity player, World world) {
		return ScepterStateHelper.cycleMiningMode(stack, player, world);
	}

	public static BuildingMode getBuildingMode(ItemStack stack) {
		return ScepterStateHelper.getBuildingMode(stack);
	}

	public static void setBuildingMode(ItemStack stack, BuildingMode mode) {
		ScepterStateHelper.setBuildingMode(stack, mode);
	}

	public static BuildingMode cycleBuildingMode(ItemStack stack, PlayerEntity player, World world) {
		return ScepterStateHelper.cycleBuildingMode(stack, player, world);
	}

	public static SquadGroup cycleTargetSquad(ItemStack stack, PlayerEntity player, World world) {
		return ScepterStateHelper.cycleTargetSquad(stack, player, world);
	}

	public static MinionRole getTargetRole(ItemStack stack) {
		return ScepterStateHelper.getTargetRole(stack);
	}

	public static void setTargetRole(ItemStack stack, MinionRole role) {
		ScepterStateHelper.setTargetRole(stack, role);
	}

	public static MinionRole getHeldTargetRole(PlayerEntity player) {
		return ScepterStateHelper.getHeldTargetRole(player);
	}

	public static ItemStack getHeldScepter(PlayerEntity player) {
		return ScepterStateHelper.getHeldScepter(player);
	}

	public static SquadGroup getHeldTargetSquad(PlayerEntity player) {
		return ScepterStateHelper.getHeldTargetSquad(player);
	}

	public static BlockPos getDesignPos1(ItemStack stack) {
		return ScepterAreaSelectionHelper.getDesignPos1(stack);
	}

	public static void setDesignPos1(ItemStack stack, BlockPos pos) {
		ScepterAreaSelectionHelper.setDesignPos1(stack, pos);
	}

	public static BlockPos getDesignPos2(ItemStack stack) {
		return ScepterAreaSelectionHelper.getDesignPos2(stack);
	}

	public static void setDesignPos2(ItemStack stack, BlockPos pos) {
		ScepterAreaSelectionHelper.setDesignPos2(stack, pos);
	}

	public static void setDesignCorners(ItemStack stack, BlockPos p1, BlockPos p2) {
		ScepterAreaSelectionHelper.setDesignCorners(stack, p1, p2);
	}

	public static void clearDesignCorners(ItemStack stack) { ScepterAreaSelectionHelper.clearDesignCorners(stack); }
	public static boolean hasCompleteDesignSelection(ItemStack stack) { return ScepterAreaSelectionHelper.hasCompleteDesignSelection(stack); }
	public static void handleDesignPos1(PlayerEntity player, World world, ItemStack stack, BlockPos pos) { ScepterAreaSelectionHelper.handleDesignPos1(player, world, stack, pos); }
	public static boolean isDesignClickDebounced() { return ScepterAreaSelectionHelper.isDesignClickDebounced(); }
	public static void recordDesignClick() { ScepterAreaSelectionHelper.recordDesignClick(); }
	public static void resetDesignClickDebounce() { ScepterAreaSelectionHelper.resetDesignClickDebounce(); }
	public static int handleDesignClick(PlayerEntity player, World world, ItemStack stack, BlockPos pos, boolean isSneaking) { return ScepterAreaSelectionHelper.handleDesignClick(player, world, stack, pos, isSneaking); }
	public static int handleDesignClick(PlayerEntity player, World world, ItemStack stack, BlockPos pos) { return ScepterAreaSelectionHelper.handleDesignClick(player, world, stack, pos); }
	public static void handleDesignReset(PlayerEntity player, World world, ItemStack stack) { ScepterAreaSelectionHelper.handleDesignReset(player, world, stack); }
	public static void handleDesignPos2(PlayerEntity player, World world, ItemStack stack, BlockPos pos) { ScepterAreaSelectionHelper.handleDesignPos2(player, world, stack, pos); }
	public static BlockPos getMinePos1(ItemStack stack) { return ScepterAreaSelectionHelper.getMinePos1(stack); }
	public static void setMinePos1(ItemStack stack, BlockPos pos) { ScepterAreaSelectionHelper.setMinePos1(stack, pos); }
	public static BlockPos getMinePos2(ItemStack stack) { return ScepterAreaSelectionHelper.getMinePos2(stack); }
	public static void setMinePos2(ItemStack stack, BlockPos pos) { ScepterAreaSelectionHelper.setMinePos2(stack, pos); }
	public static void setMineCorners(ItemStack stack, BlockPos p1, BlockPos p2) { ScepterAreaSelectionHelper.setMineCorners(stack, p1, p2); }
	public static void clearMineCorners(ItemStack stack) { ScepterAreaSelectionHelper.clearMineCorners(stack); }
	public static boolean hasCompleteMineSelection(ItemStack stack) { return ScepterAreaSelectionHelper.hasCompleteMineSelection(stack); }
	public static void handleMinePos1(PlayerEntity player, World world, ItemStack stack, BlockPos pos) { ScepterAreaSelectionHelper.handleMinePos1(player, world, stack, pos); }
	public static void handleMinePos2(PlayerEntity player, World world, ItemStack stack, BlockPos pos) { ScepterAreaSelectionHelper.handleMinePos2(player, world, stack, pos); }
	public static boolean isMineClickDebounced() { return ScepterAreaSelectionHelper.isMineClickDebounced(); }
	public static void recordMineClick() { ScepterAreaSelectionHelper.recordMineClick(); }
	public static void resetMineClickDebounce() { ScepterAreaSelectionHelper.resetMineClickDebounce(); }
	public static int handleMineClick(PlayerEntity player, World world, ItemStack stack, BlockPos pos, boolean isSneaking) { return ScepterAreaSelectionHelper.handleMineClick(player, world, stack, pos, isSneaking); }
	public static int handleMineClick(PlayerEntity player, World world, ItemStack stack, BlockPos pos) { return ScepterAreaSelectionHelper.handleMineClick(player, world, stack, pos); }
	public static void handleMineReset(PlayerEntity player, World world, ItemStack stack) { ScepterAreaSelectionHelper.handleMineReset(player, world, stack); }
	public static BlockPos getBuildPos1(ItemStack stack) { return ScepterAreaSelectionHelper.getBuildPos1(stack); }
	public static void setBuildPos1(ItemStack stack, BlockPos pos) { ScepterAreaSelectionHelper.setBuildPos1(stack, pos); }
	public static BlockPos getBuildPos2(ItemStack stack) { return ScepterAreaSelectionHelper.getBuildPos2(stack); }
	public static void setBuildPos2(ItemStack stack, BlockPos pos) { ScepterAreaSelectionHelper.setBuildPos2(stack, pos); }
	public static void setBuildCorners(ItemStack stack, BlockPos p1, BlockPos p2) { ScepterAreaSelectionHelper.setBuildCorners(stack, p1, p2); }
	public static void clearBuildCorners(ItemStack stack) { ScepterAreaSelectionHelper.clearBuildCorners(stack); }
	public static boolean hasCompleteBuildSelection(ItemStack stack) { return ScepterAreaSelectionHelper.hasCompleteBuildSelection(stack); }
	public static void handleBuildPos1(PlayerEntity player, World world, ItemStack stack, BlockPos pos) { ScepterAreaSelectionHelper.handleBuildPos1(player, world, stack, pos); }
	public static void handleBuildPos2(PlayerEntity player, World world, ItemStack stack, BlockPos pos) { ScepterAreaSelectionHelper.handleBuildPos2(player, world, stack, pos); }
	public static boolean isBuildClickDebounced() { return ScepterAreaSelectionHelper.isBuildClickDebounced(); }
	public static void recordBuildClick() { ScepterAreaSelectionHelper.recordBuildClick(); }
	public static void resetBuildClickDebounce() { ScepterAreaSelectionHelper.resetBuildClickDebounce(); }
	public static int handlePathwayClick(PlayerEntity player, World world, ItemStack stack, BlockPos targetPos, BlockPos clickedPos, boolean isSneaking) { return ScepterAreaSelectionHelper.handlePathwayClick(player, world, stack, targetPos, clickedPos, isSneaking); }
	public static void handlePathwayReset(PlayerEntity player, World world, ItemStack stack) { ScepterAreaSelectionHelper.handlePathwayReset(player, world, stack); }
	public static int handleBuildClick(PlayerEntity player, World world, ItemStack stack, BlockPos pos, boolean isSneaking) { return ScepterAreaSelectionHelper.handleBuildClick(player, world, stack, pos, isSneaking); }
	public static int handleBuildClick(PlayerEntity player, World world, ItemStack stack, BlockPos targetPos, BlockPos clickedPos, boolean isSneaking) { return ScepterAreaSelectionHelper.handleBuildClick(player, world, stack, targetPos, clickedPos, isSneaking); }
	public static int handleBuildClick(PlayerEntity player, World world, ItemStack stack, BlockPos pos) { return ScepterAreaSelectionHelper.handleBuildClick(player, world, stack, pos); }
	public static void handleBuildReset(PlayerEntity player, World world, ItemStack stack) { ScepterAreaSelectionHelper.handleBuildReset(player, world, stack); }
	public static int getActivePatrolRoute(ItemStack stack) { return ScepterStateHelper.getActivePatrolRoute(stack); }
	public static void setActivePatrolRoute(ItemStack stack, int routeId) { ScepterStateHelper.setActivePatrolRoute(stack, routeId); }
	public static int cyclePatrolRoute(ItemStack stack, PlayerEntity player) { return ScepterStateHelper.cyclePatrolRoute(stack, player); }

	public static void primeEscortMinion(PlayerEntity player, MinionEntity minion) {
		ScepterCommandDirectiveHelper.primeEscortMinion(player, minion);
	}

	public static boolean handlePrimedEscort(PlayerEntity player, MinionEntity targetLeader) {
		return ScepterCommandDirectiveHelper.handlePrimedEscort(player, targetLeader);
	}

	public static int assignSelectedMinionsToLeader(PlayerEntity player, MinionEntity targetLeader) {
		return ScepterCommandDirectiveHelper.assignSelectedMinionsToLeader(player, targetLeader);
	}

	public static String getBlueprintId(ItemStack stack) {
		return ScepterStateHelper.getBlueprintId(stack);
	}

	public static void setBlueprintId(ItemStack stack, String blueprintId) {
		ScepterStateHelper.setBlueprintId(stack, blueprintId);
	}

	public static StructureBlueprint cycleBlueprint(ItemStack stack, PlayerEntity player, World world) {
		return ScepterStateHelper.cycleBlueprint(stack, player, world);
	}

	public static int getRotationIndex(ItemStack stack) {
		return ScepterStateHelper.getRotationIndex(stack);
	}

	public static void setRotationIndex(ItemStack stack, int rotationIndex) {
		ScepterStateHelper.setRotationIndex(stack, rotationIndex);
	}

	public static BlockRotation getRotation(ItemStack stack) {
		return ScepterStateHelper.getRotation(stack);
	}

	public static void setRotation(ItemStack stack, BlockRotation rotation) {
		ScepterStateHelper.setRotation(stack, rotation);
	}

	public static BlockRotation cycleRotation(ItemStack stack, PlayerEntity player) {
		return ScepterStateHelper.cycleRotation(stack, player);
	}

	public static BlockRotation cycleRotation(ItemStack stack, PlayerEntity player, World world) {
		return ScepterStateHelper.cycleRotation(stack, player, world);
	}

	@Override
	public int getMaxUseTime(ItemStack stack, LivingEntity user) {
		if (getMode(stack) == CommandMode.DEFAULT) {
			return 0;
		}
		return 72000;
	}

	@Override
	public UseAction getUseAction(ItemStack stack) {
		if (getMode(stack) == CommandMode.DEFAULT) {
			return UseAction.NONE;
		}
		return UseAction.BLOCK;
	}

	public static boolean isWithinSector(LivingEntity center, double targetX, double targetZ, double maxRadius) {
		return ScepterChargeAttackHelper.isWithinSector(center, targetX, targetZ, maxRadius);
	}

	@Override
	public void usageTick(World world, LivingEntity user, ItemStack stack, int remainingUseTicks) {
		ScepterChargeAttackHelper.handleUsageTick(world, user, stack, remainingUseTicks);
	}

	@Override
	public void onStoppedUsing(ItemStack stack, World world, LivingEntity user, int remainingUseTicks) {
		ScepterChargeAttackHelper.handleOnStoppedUsing(stack, world, user, remainingUseTicks);
	}

	public static boolean isPlayerOverWater(World world, PlayerEntity player) {
		return ScepterWorldInteractionHelper.isPlayerOverWater(world, player);
	}

	@Override
	public void inventoryTick(ItemStack stack, World world, Entity entity, int slot, boolean selected) {
		ScepterWorldInteractionHelper.handleInventoryTick(stack, world, entity, slot, selected);
	}

	@Override
	public ActionResult useOnBlock(ItemUsageContext context) {
		return ScepterWorldInteractionHelper.handleUseOnBlock(context);
	}

	public static boolean executeBuildPlacement(
		ServerWorld serverWorld,
		PlayerEntity player,
		ItemStack stack,
		BlockPos clickedPos,
		Direction side,
		boolean isDismantle
	) {
		return ScepterWorldInteractionHelper.executeBuildPlacement(serverWorld, player, stack, clickedPos, side, isDismantle, false);
	}

	public static boolean executeBuildPlacement(
		ServerWorld serverWorld,
		PlayerEntity player,
		ItemStack stack,
		BlockPos clickedPos,
		Direction side,
		boolean isDismantle,
		boolean exactAnchor
	) {
		return ScepterWorldInteractionHelper.executeBuildPlacement(serverWorld, player, stack, clickedPos, side, isDismantle, exactAnchor);
	}

	public static boolean executeMinePlacement(
		ServerWorld serverWorld,
		PlayerEntity player,
		ItemStack stack,
		BlockPos clickedPos
	) {
		return ScepterWorldInteractionHelper.executeMinePlacement(serverWorld, player, stack, clickedPos);
	}

	@Override
	public TypedActionResult<ItemStack> use(World world, PlayerEntity player, Hand hand) {
		return ScepterWorldInteractionHelper.handleUse(world, player, hand);
	}

	@Override
	public ActionResult useOnEntity(ItemStack stack, PlayerEntity user, LivingEntity entity, Hand hand) {
		return ScepterWorldInteractionHelper.handleUseOnEntity(stack, user, entity, hand);
	}

	public static boolean isBossEntity(Entity entity) {
		return ScepterTargetingAndRaycastHelper.isBossEntity(entity);
	}

	public static boolean isRecruitableMob(Entity entity) {
		return ScepterTargetingAndRaycastHelper.isRecruitableMob(entity);
	}

	public static MinionEntity transfigureEntityToMinion(ServerWorld world, PlayerEntity owner, MobEntity target) {
		return ScepterTargetingAndRaycastHelper.transfigureEntityToMinion(world, owner, target);
	}

	public static boolean isTargetableEntity(PlayerEntity commander, Entity entity) {
		return ScepterTargetingAndRaycastHelper.isTargetableEntity(commander, entity);
	}

	public static boolean isSectorTargetableEntity(PlayerEntity commander, Entity entity) {
		return ScepterTargetingAndRaycastHelper.isSectorTargetableEntity(commander, entity);
	}

	public static boolean isRaycastInteractableEntity(PlayerEntity commander, Entity entity) {
		return ScepterTargetingAndRaycastHelper.isRaycastInteractableEntity(commander, entity);
	}

	public static Vec3d getEntityCenter(Entity entity) {
		return ScepterTargetingAndRaycastHelper.getEntityCenter(entity);
	}

	public static double calculateDistanceSqToRay(Vec3d rayStart, Vec3d rayDir, double maxRange, Vec3d point) {
		return ScepterTargetingAndRaycastHelper.calculateDistanceSqToRay(rayStart, rayDir, maxRange, point);
	}

	public static EntityHitResult raycastEntityTarget(PlayerEntity player, double range) {
		return ScepterTargetingAndRaycastHelper.raycastEntityTarget(player, range);
	}

	public static BlockHitResult raycastBlockTarget(PlayerEntity player, double range) {
		return ScepterTargetingAndRaycastHelper.raycastBlockTarget(player, range);
	}

	public static HitResult raycastTarget(PlayerEntity player, double range) {
		return ScepterTargetingAndRaycastHelper.raycastTarget(player, range);
	}

	public static MobEntity findBestHostileTargetNear(World world, PlayerEntity player, Vec3d origin, double searchRadius) {
		return ScepterTargetingAndRaycastHelper.findBestHostileTargetNear(world, player, origin, searchRadius);
	}

	public static boolean assignMinionToActivePatrolRoute(PlayerEntity player, MinionEntity targetMinion, ItemStack stack) {
		return ScepterCommandDirectiveHelper.assignMinionToActivePatrolRoute(player, targetMinion, stack);
	}

	public static void commandIndividualMinionFollow(PlayerEntity player, MinionEntity minion) {
		ScepterCommandDirectiveHelper.commandIndividualMinionFollow(player, minion);
	}

	public static void toggleMinionSelection(PlayerEntity player, MinionEntity minion) {
		ScepterCommandDirectiveHelper.toggleMinionSelection(player, minion);
	}

	public static int deselectAllMinions(PlayerEntity player, World world) {
		return ScepterCommandDirectiveHelper.deselectAllMinions(player, world);
	}

	public static void executeGroundWaypointPing(PlayerEntity player, World world, BlockPos targetPos, SquadGroup targetSquad) {
		ScepterCommandDirectiveHelper.executeGroundWaypointPing(player, world, targetPos, targetSquad);
	}

	public static BlockPos findSafeWaypointGround(World world, BlockPos pos, int baseY) {
		return ScepterCommandDirectiveHelper.findSafeWaypointGround(world, pos, baseY);
	}

	public static void executeHostileEntityPing(PlayerEntity player, World world, LivingEntity target, SquadGroup targetSquad) {
		ScepterCommandDirectiveHelper.executeHostileEntityPing(player, world, target, targetSquad);
	}

	public static void executeDirective(PlayerEntity player, World world, CommandMode mode) {
		ScepterCommandDirectiveHelper.executeDirective(player, world, mode);
	}

	public static void executeDirective(PlayerEntity player, World world, CommandMode mode, SquadGroup targetSquad) {
		ScepterCommandDirectiveHelper.executeDirective(player, world, mode, targetSquad);
	}

	public static void broadcastPathway(PlayerEntity player, World world, SquadGroup targetSquad) {
		ScepterCommandDirectiveHelper.broadcastPathway(player, world, targetSquad);
	}

	public static void broadcastFollow(PlayerEntity player, World world) {
		ScepterCommandDirectiveHelper.broadcastFollow(player, world);
	}

	public static void broadcastFollow(PlayerEntity player, World world, SquadGroup targetSquad) {
		ScepterCommandDirectiveHelper.broadcastFollow(player, world, targetSquad);
	}

	public static void broadcastStay(PlayerEntity player, World world) {
		ScepterCommandDirectiveHelper.broadcastStay(player, world);
	}

	public static void broadcastStay(PlayerEntity player, World world, SquadGroup targetSquad) {
		ScepterCommandDirectiveHelper.broadcastStay(player, world, targetSquad);
	}

	public static void broadcastAttack(PlayerEntity player, World world) {
		ScepterCommandDirectiveHelper.broadcastAttack(player, world);
	}

	public static void broadcastAttack(PlayerEntity player, World world, SquadGroup targetSquad) {
		ScepterCommandDirectiveHelper.broadcastAttack(player, world, targetSquad);
	}

	public static void directMinionsToAttack(PlayerEntity player, LivingEntity target, World world) {
		ScepterCommandDirectiveHelper.directMinionsToAttack(player, target, world);
	}

	public static void directMinionsToAttack(PlayerEntity player, LivingEntity target, World world, SquadGroup targetSquad) {
		ScepterCommandDirectiveHelper.directMinionsToAttack(player, target, world, targetSquad);
	}

	public static void executeRetreat(PlayerEntity player, World world) {
		ScepterCommandDirectiveHelper.executeRetreat(player, world);
	}

	public static void executeRetreat(PlayerEntity player, World world, SquadGroup targetSquad) {
		ScepterCommandDirectiveHelper.executeRetreat(player, world, targetSquad);
	}

	public static void executeRetreat(PlayerEntity player, World world, SquadGroup targetSquad, boolean isEmergencyCitadelCall) {
		ScepterCommandDirectiveHelper.executeRetreat(player, world, targetSquad, isEmergencyCitadelCall);
	}

	public static void broadcastMine(PlayerEntity player, World world) {
		ScepterCommandDirectiveHelper.broadcastMine(player, world);
	}

	public static void broadcastMine(PlayerEntity player, World world, SquadGroup targetSquad) {
		ScepterCommandDirectiveHelper.broadcastMine(player, world, targetSquad);
	}

	@Override
	public boolean hasGlint(ItemStack stack) {
		return true;
	}

	@Override
	public void appendTooltip(ItemStack stack, Item.TooltipContext context, List<Text> tooltip, TooltipType type) {
		CommandMode mode = getMode(stack);
		SquadGroup squad = getTargetSquad(stack);
		MinionRole targetRole = getTargetRole(stack);
		tooltip.add(Text.literal("§7Command Mode: §r" + mode.getFormattedName()));
		tooltip.add(Text.literal("§7Target Squad: §r" + squad.getFormattedName()));
		if (targetRole != null) {
			tooltip.add(Text.literal("§7Target Archetype: §r" + targetRole.getFormattedName()));
		}

		if (mode == CommandMode.DESIGN) {
			BlockPos p1 = getDesignPos1(stack);
			BlockPos p2 = getDesignPos2(stack);
			tooltip.add(Text.literal("§7Pos1 (Corner 1): §d" + (p1 != null ? "[" + p1.toShortString() + "]" : "Not Set")));
			tooltip.add(Text.literal("§7Pos2 (Corner 2): §d" + (p2 != null ? "[" + p2.toShortString() + "]" : "Not Set")));
			if (p1 != null && p2 != null) {
				int sx = Math.abs(p1.getX() - p2.getX()) + 1;
				int sy = Math.abs(p1.getY() - p2.getY()) + 1;
				int sz = Math.abs(p1.getZ() - p2.getZ()) + 1;
				tooltip.add(Text.literal("§7Volume: §e" + sx + "x" + sy + "x" + sz + " §8(" + (sx * sy * sz) + " blocks)"));
			}
		}

		if (mode == CommandMode.MINE) {
			MiningMode miningMode = getMiningMode(stack);
			tooltip.add(Text.literal("§7Mining Mode: §r" + miningMode.getFormattedName()));
			if (miningMode == MiningMode.AREA) {
				BlockPos p1 = getMinePos1(stack);
				BlockPos p2 = getMinePos2(stack);
				tooltip.add(Text.literal("§7Mine Pos1: §e" + (p1 != null ? "[" + p1.toShortString() + "]" : "Not Set")));
				tooltip.add(Text.literal("§7Mine Pos2: §e" + (p2 != null ? "[" + p2.toShortString() + "]" : "Not Set")));
				if (p1 != null && p2 != null) {
					int sx = Math.abs(p1.getX() - p2.getX()) + 1;
					int sy = Math.abs(p1.getY() - p2.getY()) + 1;
					int sz = Math.abs(p1.getZ() - p2.getZ()) + 1;
					tooltip.add(Text.literal("§7Area Volume: §e" + sx + "x" + sy + "x" + sz + " §8(" + (sx * sy * sz) + " blocks)"));
				}
			}
		}

		if (mode == CommandMode.BUILD) {
			BuildingMode buildingMode = getBuildingMode(stack);
			tooltip.add(Text.literal("§7Building Mode: §r" + buildingMode.getFormattedName()));
			if (buildingMode == BuildingMode.AREA) {
				BlockPos p1 = getBuildPos1(stack);
				BlockPos p2 = getBuildPos2(stack);
				tooltip.add(Text.literal("§7Build Pos1: §3" + (p1 != null ? "[" + p1.toShortString() + "]" : "Not Set")));
				tooltip.add(Text.literal("§7Build Pos2: §3" + (p2 != null ? "[" + p2.toShortString() + "]" : "Not Set")));
				if (p1 != null && p2 != null) {
					int sx = Math.abs(p1.getX() - p2.getX()) + 1;
					int sy = Math.abs(p1.getY() - p2.getY()) + 1;
					int sz = Math.abs(p1.getZ() - p2.getZ()) + 1;
					tooltip.add(Text.literal("§7Fill Volume: §e" + sx + "x" + sy + "x" + sz + " §8(" + (sx * sy * sz) + " blocks)"));
				}
			} else if (buildingMode == BuildingMode.BARRIER) {
				ScepterKeybindLabels.Snapshot keys = ScepterKeybindLabels.get();
				tooltip.add(Text.literal("§7Barrier: §6Harvest Protection & Chest Controls"));
				tooltip.add(Text.literal("§8" + keys.attackFull() + ": Add/Extend | " + keys.useFull() + ": Remove/Seal"));
				tooltip.add(Text.literal("§8" + keys.modKey() + " + " + keys.attackFull() + " Chest: Filter / Drain Chests"));
			} else {
				String bpId = getBlueprintId(stack);
				StructureBlueprint bp = BlueprintRegistry.get(bpId).orElse(null);
				if (bp != null && bp.getBlockCount() > 0) {
					int degrees = getRotationIndex(stack) * 90;
					tooltip.add(Text.literal("§7Active Blueprint: §b" + bp.getName() + " §8(" + bp.getBlockCount() + " blocks)"));
					tooltip.add(Text.literal("§7Rotation: §b" + degrees + "° §7(" + getRotation(stack).name() + ")"));
				} else {
					tooltip.add(Text.literal("§7Active Blueprint: §cNone (Use DESIGN mode)"));
				}
			}
		}

		ScepterKeybindLabels.Snapshot keys = ScepterKeybindLabels.get();
		if (mode == CommandMode.PATHWAY) {
			int routeId = getActivePatrolRoute(stack);
			if (routeId < 0) {
				tooltip.add(Text.literal("§7Active Route: §8None (Unselected)"));
			} else {
				tooltip.add(Text.literal("§7Active Route: " + PatrolRoute.CHANNEL_FORMATTED_NAMES[Math.floorMod(routeId, PatrolRoute.CHANNEL_FORMATTED_NAMES.length)]));
			}
			tooltip.add(Text.literal("§8" + keys.attackFull() + ": Add/Move Waypoints | " + keys.useFull() + ": Remove/Seal"));
		}

		tooltip.add(Text.empty());
		tooltip.add(Text.literal("§8• " + keys.sneak() + " + " + keys.useFull() + " / Press [" + keys.hub() + "]: Open Command Hub GUI"));
		tooltip.add(Text.literal("§8• Hold " + keys.useFull() + ": Channel 90° Banner of Courage Outline (Rally / Attack)"));
		tooltip.add(Text.literal("§8• " + keys.useFull() + " Minion: Select / Deselect Unit (Squad Glowing Outline)"));
		tooltip.add(Text.literal("§8• " + keys.useFull() + " Ground: 128b Waypoint Ping (Selected Units Move & Hold)"));
		tooltip.add(Text.literal("§8• " + keys.useFull() + " Hostile: 32b Focus-Fire Ping (Crosshair Aiming & Drum SFX)"));
		tooltip.add(Text.literal("§8• " + keys.modKey() + " + " + keys.attackFull() + ": Deselect All Minions / Reset Draft"));
		tooltip.add(Text.literal("§8• " + keys.modKey() + " + " + keys.useFull() + ": Broadcast Follow / Stay Directive Anywhere"));
		tooltip.add(Text.literal("§8• " + keys.modKey() + " + " + keys.attackFull() + " Chest (Barrier): Filter / Drain Chests"));
		tooltip.add(Text.literal("§8• Press [" + keys.retreat() + "]: Rotate Blueprint / Area Facing 90° (Build Mode)"));
		tooltip.add(Text.literal("§8• " + keys.sneak() + " + " + keys.attackFull() + " Minion: Prime as Escort (" + keys.useFull() + " leader to bind)"));
		tooltip.add(Text.literal("§8• DESIGN: " + keys.attackFull() + " for Pos1 then Pos2, " + keys.useFull() + " to Capture Blueprint"));
		tooltip.add(Text.literal("§8• PATHWAY: " + keys.attackFull() + " to Add/Move Waypoints, " + keys.useFull() + " to Remove/Seal"));
		tooltip.add(Text.literal("§8• PATHWAY: " + keys.useFull() + " minion to assign to route, " + keys.useFull() + " air (idle) to cycle route"));
		tooltip.add(Text.literal("§8• " + keys.useFull() + " (Build Blueprint): Stage Preview, then " + keys.useFull() + " to Confirm (Retains Blueprint)"));
		tooltip.add(Text.literal("§8• " + keys.useFull() + " Mob (Recruit): Enthrall into Minion"));
	}
}
