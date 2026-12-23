package com.example.client.gui;

import com.example.blueprint.BlueprintRegistry;
import com.example.blueprint.StructureBlueprint;
import com.example.client.ExampleModClient;
import com.example.client.marketplace.MarketplaceSessionCache;
import com.example.client.network.ModClientNetworking;
import com.example.client.renderer.ClientBuildCaptureTracker;
import com.example.client.renderer.ClientDesignCaptureTracker;
import com.example.client.renderer.ClientMiningCaptureTracker;
import com.example.client.resource.ClientResourceEstimatorTracker;
import com.example.component.BuildingMode;
import com.example.component.CommandMode;
import com.example.network.SyncResourceEstimationPayload;
import com.example.component.MiningMode;
import com.example.component.SquadGroup;
import com.example.entity.custom.MinionEntity;
import com.example.entity.custom.MinionRole;
import com.example.item.custom.CommandScepterItem;
import com.example.marketplace.MarketplaceConfig;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ConfirmLinkScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.util.InputUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import org.lwjgl.glfw.GLFW;

/**
 * Interactive Client GUI for the Loki Command Scepter.
 * Allows switching scepter operating modes, inspecting/selecting architectural
 * blueprints,
 * observing nearby minions, configuring DESIGN spatial capture, and
 * broadcasting tactical directives via C2S packets.
 */
public class CommandScepterScreen extends Screen {

	private static final int WINDOW_WIDTH = 436;
	private static final int WINDOW_HEIGHT = 288;
	private static final int BLUEPRINT_PAGE_SIZE = 3;
	public static final int PATHWAY_PAGE_SIZE = 4;

	private Hand hand;
	private ItemStack scepterStack;
	private CommandMode selectedMode;
	private MiningMode selectedMiningMode = MiningMode.AREA;
	private BuildingMode selectedBuildingMode = BuildingMode.BLUEPRINT;
	private String selectedBlueprintId;
	private SquadGroup selectedSquad;
	private MinionRole selectedRole;
	private int nearbyThralls = 0;
	private int nearbySelectedThralls = 0;
	private int blueprintPage = 0;
	private int pathwayPage = 0;

	private int selectedRotation = 0;
	private int activePatrolRouteId = 0;

	private final List<ButtonWidget> squadButtons = new ArrayList<>();
	private final List<ButtonWidget> roleButtons = new ArrayList<>();
	private final List<ButtonWidget> modeButtons = new ArrayList<>();
	private final List<ButtonWidget> blueprintButtons = new ArrayList<>();
	private final List<ButtonWidget> blueprintDeleteButtons = new ArrayList<>();
	private final List<ButtonWidget> pathwayWidgets = new ArrayList<>();
	private final List<ButtonWidget> pathwaySelectButtons = new ArrayList<>();
	private final List<ButtonWidget> pathwayModeButtons = new ArrayList<>();
	private final List<ButtonWidget> pathwayEditButtons = new ArrayList<>();
	private final List<ButtonWidget> pathwayClearButtons = new ArrayList<>();
	private final List<ButtonWidget> pathwayDeleteButtons = new ArrayList<>();
	private ButtonWidget addRouteBtn;
	private ButtonWidget searchRoutesBtn;
	private ButtonWidget unselectRouteBtn;
	private ButtonWidget prevPathwayPageBtn;
	private ButtonWidget nextPathwayPageBtn;

	public static final int BARRIER_PAGE_SIZE = 4;
	private int barrierPage = 0;
	private final List<ButtonWidget> barrierDashboardWidgets = new ArrayList<>();
	private final List<ButtonWidget> barrierSelectButtons = new ArrayList<>();
	private final List<ButtonWidget> barrierEditButtons = new ArrayList<>();
	private final List<ButtonWidget> barrierDeleteButtons = new ArrayList<>();
	private ButtonWidget prevBarrierPageBtn;
	private ButtonWidget nextBarrierPageBtn;
	private ButtonWidget rotateBtn;
	private ButtonWidget materialBomBtn;
	private ButtonWidget buildingModeBtn;
	private ButtonWidget subTabBlueprintBtn;
	private ButtonWidget subTabAreaBtn;
	private ButtonWidget subTabBarrierBtn;
	private ButtonWidget buildConfirmModalBtn;
	private ButtonWidget clearBuildCornersBtn;
	private ButtonWidget sealBarrierBtn;
	private ButtonWidget barrierSearchBtn;
	private ButtonWidget clearBarrierBtn;
	private ButtonWidget barrierEditModeBtn;
	private ButtonWidget takeOnlyChestsBtn;
	private ButtonWidget lockChestsBtn;
	private ButtonWidget captureModalBtn;
	private ButtonWidget clearCornersBtn;
	private ButtonWidget miningModeBtn;
	private ButtonWidget miningConfirmModalBtn;
	private ButtonWidget clearMineCornersBtn;
	private ButtonWidget prevPageBtn;
	private ButtonWidget nextPageBtn;
	private ButtonWidget unselectBlueprintBtn;
	private ButtonWidget targetFilterBtn;
	private ButtonWidget quickGuideBtn;
	private ButtonWidget activeBuildGridBtn;
	private ButtonWidget explorerBtn;
	private ButtonWidget marketplaceBtn;

	public enum ConfirmationType {
		NONE,
		DELETE_BLUEPRINT,
		DISMISS_MINIONS
	}

	private ConfirmationType pendingConfirmation = ConfirmationType.NONE;
	private StructureBlueprint pendingBlueprintToDelete = null;

	private ButtonWidget confirmDeleteBpBtn;
	private ButtonWidget confirmDismissSelectedBtn;
	private ButtonWidget confirmDismissAllBtn;
	private ButtonWidget cancelModalBtn;

	private boolean shiftHeldOnOpen = false;
	private boolean initializedOpenState = false;
	private boolean closed = false;

	public CommandScepterScreen(Hand hand, ItemStack scepterStack) {
		super(Text.translatable("gui.modid-mmcli-agent-modding.command_hub.title"));
		this.hand = hand;
		this.scepterStack = scepterStack;
		if (scepterStack != null && !scepterStack.isEmpty()) {
			this.selectedMode = CommandScepterItem.getMode(scepterStack);
			this.selectedMiningMode = CommandScepterItem.getMiningMode(scepterStack);
			this.selectedBuildingMode = CommandScepterItem.getBuildingMode(scepterStack);
			this.selectedBlueprintId = CommandScepterItem.getBlueprintId(scepterStack);
			if (this.selectedBlueprintId == null) {
				this.selectedBlueprintId = "";
			}
			this.selectedSquad = CommandScepterItem.getTargetSquad(scepterStack);
			this.selectedRole = CommandScepterItem.getTargetRole(scepterStack);
			this.selectedRotation = CommandScepterItem.getRotationIndex(scepterStack);
			int heldRoute = CommandScepterItem.getActivePatrolRoute(scepterStack);
			List<com.example.patrol.PatrolRoute> existingRoutes = com.example.client.renderer.ClientPatrolRouteTracker
					.getAllRoutesList();
			if (heldRoute < 0) {
				// Preserve explicit unselected state (-1)
				this.activePatrolRouteId = -1;
			} else if (!existingRoutes.isEmpty()) {
				boolean found = false;
				for (com.example.patrol.PatrolRoute r : existingRoutes) {
					if (r.routeId() == heldRoute) {
						found = true;
						break;
					}
				}
				this.activePatrolRouteId = found ? heldRoute : existingRoutes.get(0).routeId();
			} else {
				this.activePatrolRouteId = heldRoute;
			}
		} else {
			this.selectedMode = CommandMode.FOLLOW;
			this.selectedMiningMode = MiningMode.AREA;
			this.selectedBuildingMode = BuildingMode.BLUEPRINT;
			this.selectedBlueprintId = "";
			this.selectedSquad = SquadGroup.ALL;
			this.selectedRole = null;
			this.selectedRotation = 0;
			List<com.example.patrol.PatrolRoute> existingRoutes = com.example.client.renderer.ClientPatrolRouteTracker
					.getAllRoutesList();
			this.activePatrolRouteId = existingRoutes.isEmpty() ? 0 : existingRoutes.get(0).routeId();
		}
		this.shiftHeldOnOpen = isShiftOrSneakDown();
	}

	public CommandScepterScreen() {
		this(Hand.MAIN_HAND, null);
	}

	@Override
	protected void init() {
		super.init();
		this.squadButtons.clear();
		this.roleButtons.clear();
		this.modeButtons.clear();
		this.blueprintButtons.clear();
		this.blueprintDeleteButtons.clear();
		this.pathwayWidgets.clear();
		this.pathwaySelectButtons.clear();
		this.pathwayModeButtons.clear();
		this.pathwayEditButtons.clear();
		this.pathwayClearButtons.clear();
		this.pathwayDeleteButtons.clear();
		this.barrierDashboardWidgets.clear();
		this.barrierSelectButtons.clear();
		this.barrierEditButtons.clear();
		this.barrierDeleteButtons.clear();

		if (!this.initializedOpenState) {
			if (!this.shiftHeldOnOpen) {
				this.shiftHeldOnOpen = isShiftOrSneakDown();
			}
			this.initializedOpenState = true;
		}

		if (this.client != null && this.client.world != null && this.client.player != null) {
			List<MinionEntity> minions = this.client.world.getEntitiesByClass(
					MinionEntity.class,
					this.client.player.getBoundingBox().expand(CommandScepterItem.MINION_COMMAND_RADIUS),
					m -> m.isAlive() && m.isOwner(this.client.player));
			this.nearbyThralls = minions.size();
			this.nearbySelectedThralls = (int) minions.stream().filter(MinionEntity::isSelected).count();
		}

		if (this.selectedBlueprintId != null && !this.selectedBlueprintId.isBlank()) {
			ModClientNetworking.sendRequestResourceEstimation(this.selectedBlueprintId);
		}

		int startX = (this.width - WINDOW_WIDTH) / 2;
		int startY = (this.height - WINDOW_HEIGHT) / 2;

		if (this.client != null && this.client.runDirectory != null) {
			com.example.client.renderer.ClientBlueprintGridConfig.ensureLoaded(this.client.runDirectory.toPath());
		}

		// Top-left Quick Guide link button opening the hosted /guide/quick-start walkthrough
		this.quickGuideBtn = ButtonWidget.builder(
				Text.literal("§b▶ Quick Guide"),
				b -> openQuickGuide())
				.dimensions(startX + 8, startY + 4, 78, 15)
				.tooltip(Tooltip.of(Text.literal(
						"§b▶ Quick Guide\n§7Opens the interactive mod manual & screenshots\n§8" + MarketplaceConfig.getQuickGuideUrl())))
				.build();
		this.addDrawableChild(this.quickGuideBtn);

		// Top-right Active Blueprint Grid toggle (Option B: hides active minion-built blueprint holograms only)
		this.activeBuildGridBtn = ButtonWidget.builder(
				getActiveBuildGridButtonText(),
				b -> toggleActiveBuildGridFromGui())
				.dimensions(startX + WINDOW_WIDTH - 92, startY + 14, 84, 14)
				.tooltip(getActiveBuildGridTooltip())
				.build();
		this.addDrawableChild(this.activeBuildGridBtn);

		// 5 Squad Filter Buttons: ALL, ALPHA, BRAVO, CHARLIE, DELTA + right-side
		// Targets button
		SquadGroup[] squads = SquadGroup.values();
		int squadBtnWidth = 62;
		int squadGap = 4;
		int squadStartX = startX + 14;
		int squadY = startY + 45;
		for (int i = 0; i < squads.length; i++) {
			SquadGroup squad = squads[i];
			int btnX = squadStartX + i * (squadBtnWidth + squadGap);
			ButtonWidget btn = ButtonWidget.builder(
					getSquadButtonText(squad),
					b -> selectSquad(squad))
					.dimensions(btnX, squadY, squadBtnWidth, 20)
					.tooltip(getSquadTooltip(squad))
					.build();

			this.squadButtons.add(btn);
			this.addDrawableChild(btn);
		}

		// Minion Target Filter Button: aligned cleanly on the squad strip
		this.targetFilterBtn = ButtonWidget.builder(
				Text.literal("§c⚔ Targets"),
				b -> openTargetFilterModal())
				.dimensions(startX + 348, squadY, 74, 20)
				.tooltip(Tooltip.of(Text.literal(
						"§c⚔ Minion Target Filter\n§7Choose which mobs your Auto, Sentinel & Warrior\nminions are allowed to attack on sight.")))
				.build();
		this.addDrawableChild(this.targetFilterBtn);

		// 4 Minion Role Archetype Buttons inside Right Workspace (FOLLOW / STAY /
		// RECRUIT)
		MinionRole[] roles = MinionRole.values();
		int roleBtnWidth = 58;
		int roleGap = 3;
		int roleStartX = startX + 178;
		int roleY = startY + 100;
		for (int i = 0; i < roles.length; i++) {
			MinionRole role = roles[i];
			int btnX = roleStartX + i * (roleBtnWidth + roleGap);
			ButtonWidget btn = ButtonWidget.builder(
					getRoleButtonText(role),
					b -> toggleRole(role))
					.dimensions(btnX, roleY, roleBtnWidth, 20)
					.tooltip(getRoleTooltip(role))
					.build();

			this.roleButtons.add(btn);
			this.addDrawableChild(btn);
		}

		// Command Mode Buttons in a 2-column grid (8 modes) inside Left Rail
		CommandMode[] modes = CommandMode.values();
		for (int i = 0; i < modes.length; i++) {
			CommandMode mode = modes[i];
			int col = i % 2;
			int row = i / 2;
			int btnX = startX + 14 + col * 77;
			int btnY = startY + 84 + row * 21;

			ButtonWidget btn = ButtonWidget.builder(getModeButtonText(mode), b -> selectMode(mode))
					.dimensions(btnX, btnY, 73, 19)
					.build();

			this.modeButtons.add(btn);
			this.addDrawableChild(btn);
		}

		// Right Workspace BUILD Sub-Mode Tabs (Blueprint | Area Fill | Barrier)
		int subTabY = startY + 86;
		this.subTabBlueprintBtn = ButtonWidget.builder(
				getSubTabButtonText(BuildingMode.BLUEPRINT),
				b -> setSelectedBuildingMode(BuildingMode.BLUEPRINT))
				.dimensions(startX + 178, subTabY, 78, 17)
				.tooltip(Tooltip.of(Text.literal("§b🏛 Build Blueprint\n§7Construct captured or Marketplace blueprints.")))
				.build();
		this.addDrawableChild(this.subTabBlueprintBtn);

		this.subTabAreaBtn = ButtonWidget.builder(
				getSubTabButtonText(BuildingMode.AREA),
				b -> setSelectedBuildingMode(BuildingMode.AREA))
				.dimensions(startX + 259, subTabY, 78, 17)
				.tooltip(Tooltip.of(Text.literal("§3◫ Volumetric Area Fill\n§7Fill any Pos1 → Pos2 box with a chosen block or item.")))
				.build();
		this.addDrawableChild(this.subTabAreaBtn);

		this.subTabBarrierBtn = ButtonWidget.builder(
				getSubTabButtonText(BuildingMode.BARRIER),
				b -> setSelectedBuildingMode(BuildingMode.BARRIER))
				.dimensions(startX + 340, subTabY, 78, 17)
				.tooltip(Tooltip.of(Text.literal("§6🛡 Sovereign Barrier\n§7Seal territory perimeters to prevent harvesting.")))
				.build();
		this.addDrawableChild(this.subTabBarrierBtn);

		// Architectural Blueprint Catalog with fixed 3-item viewport and pagination
		// controls
		List<StructureBlueprint> blueprints = new ArrayList<>(BlueprintRegistry.getAll());
		for (int i = 0; i < blueprints.size(); i++) {
			if (blueprints.get(i).getId().equalsIgnoreCase(this.selectedBlueprintId)) {
				this.blueprintPage = i / BLUEPRINT_PAGE_SIZE;
				break;
			}
		}

		for (int slot = 0; slot < BLUEPRINT_PAGE_SIZE; slot++) {
			final int slotIndex = slot;
			int btnX = startX + 178;
			int btnY = startY + 127 + slot * 34;

			ButtonWidget btn = ButtonWidget.builder(Text.empty(), b -> {
				int index = this.blueprintPage * BLUEPRINT_PAGE_SIZE + slotIndex;
				List<StructureBlueprint> bps = new ArrayList<>(BlueprintRegistry.getAll());
				if (index >= 0 && index < bps.size()) {
					String clickedId = bps.get(index).getId();
					if (clickedId.equalsIgnoreCase(this.selectedBlueprintId)) {
						unselectBlueprint();
					} else {
						selectBlueprint(clickedId);
					}
				}
			})
					.dimensions(btnX, btnY, 240, 30)
					.build();

			this.blueprintButtons.add(btn);
			this.addDrawableChild(btn);

			ButtonWidget delBtn = ButtonWidget.builder(Text.literal("§c✕"), b -> {
				int index = this.blueprintPage * BLUEPRINT_PAGE_SIZE + slotIndex;
				List<StructureBlueprint> bps = new ArrayList<>(BlueprintRegistry.getAll());
				if (index >= 0 && index < bps.size()) {
					StructureBlueprint target = bps.get(index);
					if (BlueprintRegistry.isCustom(target.getId())) {
						requestDeleteBlueprintConfirmation(target);
					}
				}
			})
					.dimensions(startX + 396, btnY + 4, 22, 22)
					.tooltip(Tooltip
							.of(Text.literal("§c✕ Remove Custom Blueprint\n§7Delete this custom blueprint from your active catalog.")))
					.build();
			delBtn.visible = false;
			delBtn.active = false;

			this.blueprintDeleteButtons.add(delBtn);
			this.addDrawableChild(delBtn);
		}

		// Right Workspace Footer Controls
		int workspaceFooterY = startY + 230;
		this.prevPageBtn = ButtonWidget.builder(Text.literal("◀"), b -> {
			if (this.blueprintPage > 0) {
				this.blueprintPage--;
				updateBlueprintButtons();
			}
		})
				.dimensions(startX + 178, workspaceFooterY, 22, 18)
				.tooltip(Tooltip.of(Text.literal("Previous Page")))
				.build();
		this.addDrawableChild(this.prevPageBtn);

		this.unselectBlueprintBtn = ButtonWidget.builder(Text.literal("§e✖ Unselect"), b -> unselectBlueprint())
				.dimensions(startX + 308, workspaceFooterY, 84, 18)
				.tooltip(Tooltip.of(Text.literal("§e✖ Unselect Blueprint\n§7Leave BUILD -> BLUEPRINT armed with no blueprint\nso right-clicks pass through to vanilla blocks/items.")))
				.build();
		this.addDrawableChild(this.unselectBlueprintBtn);

		this.nextPageBtn = ButtonWidget.builder(Text.literal("▶"), b -> {
			int totalPages = Math.max(1, (BlueprintRegistry.getAll().size() + BLUEPRINT_PAGE_SIZE - 1) / BLUEPRINT_PAGE_SIZE);
			if (this.blueprintPage + 1 < totalPages) {
				this.blueprintPage++;
				updateBlueprintButtons();
			}
		})
				.dimensions(startX + 396, workspaceFooterY, 22, 18)
				.tooltip(Tooltip.of(Text.literal("Next Page")))
				.build();
		this.addDrawableChild(this.nextPageBtn);

		// Hidden legacy cycle button kept for compatibility with external
		// callers/getters
		this.buildingModeBtn = ButtonWidget.builder(
				getBuildingModeButtonText(),
				b -> toggleBuildingModeGui())
				.dimensions(startX + 178, startY + 86, 78, 17)
				.tooltip(getBuildingModeTooltip())
				.build();
		this.buildingModeBtn.visible = false;
		this.addDrawableChild(this.buildingModeBtn);

		// Blueprint utility row inside Right Workspace (BUILD -> BLUEPRINT): Market, 3D
		// View, Rotation, BOM
		int bpToolY = startY + 107;
		this.marketplaceBtn = ButtonWidget.builder(
				Text.literal("§a🛒 Market"),
				b -> openMarketplace())
				.dimensions(startX + 178, bpToolY, 68, 16)
				.tooltip(Tooltip.of(Text.literal(
						"§a🛒 Blueprint Marketplace (SBM)\n§7Browse, 3D preview & import community or local blueprints,\nexplore Top Creators, and manage your profile.")))
				.build();
		this.marketplaceBtn.visible = this.selectedMode == CommandMode.BUILD
				&& (this.selectedBuildingMode == BuildingMode.BLUEPRINT);
		this.addDrawableChild(this.marketplaceBtn);

		this.explorerBtn = ButtonWidget.builder(
				Text.literal("§6🔍 3D View"),
				b -> openBlueprintExplorer())
				.dimensions(startX + 249, bpToolY, 68, 16)
				.tooltip(Tooltip.of(Text.literal(
						"§6✦ 3D Architectural Blueprint Explorer\n§7Browse, search, rotate structures in 3D, and inspect specifications.")))
				.build();
		this.explorerBtn.visible = this.selectedMode == CommandMode.BUILD
				&& (this.selectedBuildingMode == BuildingMode.BLUEPRINT);
		this.addDrawableChild(this.explorerBtn);

		com.example.item.custom.ScepterKeybindLabels.Snapshot keys = com.example.client.ClientKeybindLabels.get();
		this.rotateBtn = ButtonWidget.builder(
				getRotateButtonText(),
				b -> cycleRotationGui())
				.dimensions(startX + 320, bpToolY, 46, 16)
				.tooltip(
						Tooltip.of(Text.literal("§6✦ Rotate Blueprint 90° Clockwise\n§7In-Game: Press [" + keys.retreat() + "] or " + keys.attackFull() + " with Scepter.")))
				.build();
		this.rotateBtn.visible = this.selectedMode == CommandMode.BUILD
				&& this.selectedBuildingMode == BuildingMode.BLUEPRINT;
		this.addDrawableChild(this.rotateBtn);

		this.materialBomBtn = ButtonWidget.builder(
				Text.literal("§e📋 BOM"),
				b -> openResourceEstimatorModal())
				.dimensions(startX + 369, bpToolY, 49, 16)
				.tooltip(Tooltip.of(Text.literal(
						"§e📋 Material Bill of Materials (BOM)\n§7Inspect live raw material delta across your inventory\nand nearby minion backpacks before anchoring.")))
				.build();
		this.materialBomBtn.visible = this.selectedMode == CommandMode.BUILD
				&& this.selectedBuildingMode == BuildingMode.BLUEPRINT;
		this.addDrawableChild(this.materialBomBtn);

		// Build Area Confirm & Reset inside Right Workspace (BUILD -> AREA)
		this.buildConfirmModalBtn = ButtonWidget.builder(
				Text.literal("§3✦ Open Area Fill"),
				b -> openBuildAreaConfirmModal())
				.dimensions(startX + 178, workspaceFooterY, 146, 18)
				.tooltip(Tooltip
						.of(Text.literal("§3✦ Confirm Area Fill\n§7Open modal to choose block/item and start construction.")))
				.build();
		this.buildConfirmModalBtn.visible = this.selectedMode == CommandMode.BUILD
				&& this.selectedBuildingMode == BuildingMode.AREA;
		this.addDrawableChild(this.buildConfirmModalBtn);

		this.clearBuildCornersBtn = ButtonWidget.builder(
				Text.literal("§6⌫ Reset Corners"),
				b -> clearBuildCornersGui())
				.dimensions(startX + 328, workspaceFooterY, 90, 18)
				.tooltip(Tooltip.of(Text.literal("§6⌫ Reset Build Corners\n§7Clears Pos1 and Pos2 fill selection.")))
				.build();
		this.clearBuildCornersBtn.visible = this.selectedMode == CommandMode.BUILD
				&& this.selectedBuildingMode == BuildingMode.AREA;
		this.addDrawableChild(this.clearBuildCornersBtn);

		// Seal Barrier, Manage Overview & Reset Nodes inside Right Workspace (BUILD -> BARRIER)
		this.sealBarrierBtn = ButtonWidget.builder(
				Text.literal("§6✦ Seal"),
				b -> sealBarrierGui())
				.dimensions(startX + 203, workspaceFooterY, 68, 18)
				.tooltip(Tooltip
						.of(Text.literal("§6✦ Seal Barrier\n§7Opens modal to seal perimeter.\n§7Stops minions from harvesting inside.")))
				.build();
		this.sealBarrierBtn.visible = this.selectedMode == CommandMode.BUILD
				&& this.selectedBuildingMode == BuildingMode.BARRIER;
		this.addDrawableChild(this.sealBarrierBtn);

		this.barrierSearchBtn = ButtonWidget.builder(
				Text.literal("§b⚙ Manage"),
				b -> openBarrierOverviewModal())
				.dimensions(startX + 274, workspaceFooterY, 62, 18)
				.tooltip(Tooltip.of(Text.literal(
						"§b⚙ Manage Barriers, Chests & Organize\n§7Open Manage modal for locked, take-only,\n§7filtered, drain, and open chests, plus Organize & barriers.")))
				.build();
		this.barrierSearchBtn.visible = this.selectedMode == CommandMode.BUILD
				&& this.selectedBuildingMode == BuildingMode.BARRIER;
		this.addDrawableChild(this.barrierSearchBtn);

		this.clearBarrierBtn = ButtonWidget.builder(
				Text.literal("§c⌫ Reset"),
				b -> clearBarrierNodesGui())
				.dimensions(startX + 339, workspaceFooterY, 54, 18)
				.tooltip(Tooltip.of(Text.literal("§c⌫ Reset Barrier Nodes\n§7Clears all pending boundary points.")))
				.build();
		this.clearBarrierBtn.visible = this.selectedMode == CommandMode.BUILD
				&& this.selectedBuildingMode == BuildingMode.BARRIER;
		this.addDrawableChild(this.clearBarrierBtn);

		int modeBarY = startY + 118;
		this.barrierEditModeBtn = ButtonWidget.builder(
				Text.empty(),
				b -> selectBarrierChestMode(com.example.client.renderer.ClientProtectedStorageTracker.ChestInteractMode.OFF))
				.dimensions(startX + 178, modeBarY, 78, 15)
				.tooltip(Tooltip.of(Text.literal(
						"§a🔓 Off (Barriers + Open Chests)\n§7" + keys.attackFull() + " a chest turns it §aOpen (Green)§7.\n§7Click anywhere else to place, move, or seal Barriers.")))
				.build();
		this.barrierEditModeBtn.visible = this.selectedMode == CommandMode.BUILD
				&& this.selectedBuildingMode == BuildingMode.BARRIER;
		this.addDrawableChild(this.barrierEditModeBtn);

		this.takeOnlyChestsBtn = ButtonWidget.builder(
				Text.empty(),
				b -> selectBarrierChestMode(com.example.client.renderer.ClientProtectedStorageTracker.ChestInteractMode.TAKE_ONLY))
				.dimensions(startX + 259, modeBarY, 82, 15)
				.tooltip(Tooltip.of(Text.literal(
						"§6📥 Take-Only Chests Mode\n§7" + keys.attackFull() + " on Chests, Barrels, or Shulkers\n§7toggles §6Take-Only §7(withdraw only, never store) ↔ §aOpen§7.\n§8" + keys.useFull() + " opens chests; Barrier edits pause while active.")))
				.build();
		this.takeOnlyChestsBtn.visible = this.selectedMode == CommandMode.BUILD
				&& this.selectedBuildingMode == BuildingMode.BARRIER;
		this.addDrawableChild(this.takeOnlyChestsBtn);

		this.lockChestsBtn = ButtonWidget.builder(
				Text.empty(),
				b -> selectBarrierChestMode(com.example.client.renderer.ClientProtectedStorageTracker.ChestInteractMode.LOCKED))
				.dimensions(startX + 344, modeBarY, 74, 15)
				.tooltip(Tooltip.of(Text.literal(
						"§c🔒 Lock Chests Mode\n§7" + keys.attackFull() + " on Chests, Barrels, or Shulkers\n§7toggles §cLocked §7(no take/store) ↔ §aOpen§7.\n§8" + keys.useFull() + " opens chests; Barrier edits pause while active.")))
				.build();
		this.lockChestsBtn.visible = this.selectedMode == CommandMode.BUILD
				&& this.selectedBuildingMode == BuildingMode.BARRIER;
		this.addDrawableChild(this.lockChestsBtn);
		refreshBarrierChestModeButtons();

		// Spatial Capture & Reset inside Right Workspace (DESIGN mode)
		this.captureModalBtn = ButtonWidget.builder(
				Text.literal("§d✦ Capture Blueprint"),
				b -> openCaptureModal())
				.dimensions(startX + 178, workspaceFooterY, 146, 18)
				.tooltip(Tooltip.of(
						Text.literal("§d✦ Open Blueprint Capture Modal\n§7Compile and name the in-world volume between Pos1 and Pos2.")))
				.build();
		this.captureModalBtn.visible = this.selectedMode == CommandMode.DESIGN;
		this.addDrawableChild(this.captureModalBtn);

		this.clearCornersBtn = ButtonWidget.builder(
				Text.literal("§6⌫ Reset Corners"),
				b -> clearCornersGui())
				.dimensions(startX + 328, workspaceFooterY, 90, 18)
				.tooltip(Tooltip.of(Text.literal("§6⌫ Reset Corner Points\n§7Clears Pos1 and Pos2 selection.")))
				.build();
		this.clearCornersBtn.visible = this.selectedMode == CommandMode.DESIGN;
		this.addDrawableChild(this.clearCornersBtn);

		// Mining Mode Toggle Button (hidden as mining is strictly custom area)
		this.miningModeBtn = ButtonWidget.builder(
				Text.literal("§eCustom Area"),
				b -> {
				})
				.dimensions(startX + 178, workspaceFooterY, 44, 18)
				.build();
		this.miningModeBtn.visible = false;
		this.addDrawableChild(this.miningModeBtn);

		// Mining Confirm & Reset inside Right Workspace (MINE mode)
		this.miningConfirmModalBtn = ButtonWidget.builder(
				Text.literal("§e⛏ Confirm Area"),
				b -> openMiningConfirmModal())
				.dimensions(startX + 178, workspaceFooterY, 146, 18)
				.tooltip(Tooltip
						.of(Text.literal("§e✦ Confirm Mining Area\n§7Open modal to inspect area volume and start 3D quarry excavation.")))
				.build();
		this.miningConfirmModalBtn.visible = this.selectedMode == CommandMode.MINE;
		this.addDrawableChild(this.miningConfirmModalBtn);

		this.clearMineCornersBtn = ButtonWidget.builder(
				Text.literal("§6⌫ Reset Corners"),
				b -> clearMineCornersGui())
				.dimensions(startX + 328, workspaceFooterY, 90, 18)
				.tooltip(Tooltip.of(Text.literal("§6⌫ Reset Mining Corners\n§7Clears Pos1 and Pos2 mining selection.")))
				.build();
		this.clearMineCornersBtn.visible = this.selectedMode == CommandMode.MINE;
		this.addDrawableChild(this.clearMineCornersBtn);

		// Pathway Route Dashboard Controls inside 248px Right Workspace
		for (int slot = 0; slot < PATHWAY_PAGE_SIZE; slot++) {
			final int slotIndex = slot;
			int rowY = startY + 88 + slot * 26;

			ButtonWidget selectBtn = ButtonWidget.builder(Text.empty(), b -> {
				int index = this.pathwayPage * PATHWAY_PAGE_SIZE + slotIndex;
				List<com.example.patrol.PatrolRoute> routes = com.example.client.renderer.ClientPatrolRouteTracker
						.getAllRoutesList();
				if (index >= 0 && index < routes.size()) {
					int clickedId = routes.get(index).routeId();
					if (clickedId == this.activePatrolRouteId) {
						unselectActiveRoute();
					} else {
						selectActiveRoute(clickedId);
					}
				}
			})
					.dimensions(startX + 178, rowY, 126, 20)
					.build();
			this.pathwaySelectButtons.add(selectBtn);
			this.pathwayWidgets.add(selectBtn);
			this.addDrawableChild(selectBtn);

			ButtonWidget modeBtn = ButtonWidget.builder(Text.empty(), b -> {
				int index = this.pathwayPage * PATHWAY_PAGE_SIZE + slotIndex;
				List<com.example.patrol.PatrolRoute> routes = com.example.client.renderer.ClientPatrolRouteTracker
						.getAllRoutesList();
				if (index >= 0 && index < routes.size()) {
					toggleRouteMode(routes.get(index).routeId());
				}
			})
					.dimensions(startX + 306, rowY, 34, 20)
					.build();
			this.pathwayModeButtons.add(modeBtn);
			this.pathwayWidgets.add(modeBtn);
			this.addDrawableChild(modeBtn);

			ButtonWidget editBtn = ButtonWidget.builder(Text.literal("§e✎"), b -> {
				int index = this.pathwayPage * PATHWAY_PAGE_SIZE + slotIndex;
				List<com.example.patrol.PatrolRoute> routes = com.example.client.renderer.ClientPatrolRouteTracker
						.getAllRoutesList();
				if (index >= 0 && index < routes.size()) {
					openEditRouteModal(routes.get(index));
				}
			})
					.dimensions(startX + 342, rowY, 24, 20)
					.tooltip(Tooltip.of(Text.literal("§e✎ Edit Route\n§7Configure name, hex color, and behavior.")))
					.build();
			this.pathwayEditButtons.add(editBtn);
			this.pathwayWidgets.add(editBtn);
			this.addDrawableChild(editBtn);

			ButtonWidget clearBtn = ButtonWidget.builder(Text.literal("§6⌫"), b -> {
				int index = this.pathwayPage * PATHWAY_PAGE_SIZE + slotIndex;
				List<com.example.patrol.PatrolRoute> routes = com.example.client.renderer.ClientPatrolRouteTracker
						.getAllRoutesList();
				if (index >= 0 && index < routes.size()) {
					clearRoute(routes.get(index).routeId());
				}
			})
					.dimensions(startX + 368, rowY, 24, 20)
					.tooltip(Tooltip.of(Text.literal("§6⌫ Clear Waypoints\n§7Remove all waypoints from this route.")))
					.build();
			this.pathwayClearButtons.add(clearBtn);
			this.pathwayWidgets.add(clearBtn);
			this.addDrawableChild(clearBtn);

			ButtonWidget delBtn = ButtonWidget.builder(Text.literal("§c✕"), b -> {
				int index = this.pathwayPage * PATHWAY_PAGE_SIZE + slotIndex;
				List<com.example.patrol.PatrolRoute> routes = com.example.client.renderer.ClientPatrolRouteTracker
						.getAllRoutesList();
				if (index >= 0 && index < routes.size()) {
					deleteRouteGui(routes.get(index).routeId());
				}
			})
					.dimensions(startX + 394, rowY, 24, 20)
					.tooltip(Tooltip.of(Text.literal("§c✕ Delete Route\n§7Permanently delete this patrol route.")))
					.build();
			this.pathwayDeleteButtons.add(delBtn);
			this.pathwayWidgets.add(delBtn);
			this.addDrawableChild(delBtn);
		}

		// Pathway Dashboard Pagination, Add New Route, Search & Unselect Controls (startX + 178..418 = 240px)
		this.prevPathwayPageBtn = ButtonWidget.builder(Text.literal("◀"), b -> {
			if (this.pathwayPage > 0) {
				this.pathwayPage--;
				updatePathwayButtons();
			}
		})
				.dimensions(startX + 178, workspaceFooterY, 18, 18)
				.tooltip(Tooltip.of(Text.literal("Previous Page")))
				.build();
		this.pathwayWidgets.add(this.prevPathwayPageBtn);
		this.addDrawableChild(this.prevPathwayPageBtn);

		this.addRouteBtn = ButtonWidget.builder(Text.literal("§a+ Add New Route"), b -> openAddRouteModal())
				.dimensions(startX + 198, workspaceFooterY, 102, 18)
				.tooltip(Tooltip.of(Text.literal("§a+ Add New Route\n§7Create a new custom pathway with custom hex color.")))
				.build();
		this.pathwayWidgets.add(this.addRouteBtn);
		this.addDrawableChild(this.addRouteBtn);

		this.searchRoutesBtn = ButtonWidget.builder(Text.literal("§b🔍 Search"), b -> openSearchRoutesModal())
				.dimensions(startX + 302, workspaceFooterY, 58, 18)
				.tooltip(Tooltip.of(Text.literal("§b🔍 Search Patrol Routes\n§7Filter routes by name, hex color, ID, or mode.")))
				.build();
		this.pathwayWidgets.add(this.searchRoutesBtn);
		this.addDrawableChild(this.searchRoutesBtn);

		this.unselectRouteBtn = ButtonWidget.builder(Text.literal("§7None"), b -> unselectActiveRoute())
				.dimensions(startX + 362, workspaceFooterY, 36, 18)
				.tooltip(Tooltip.of(Text.literal("§7Unselect Active Route\n§8Clears the active patrol route so no route is armed.")))
				.build();
		this.pathwayWidgets.add(this.unselectRouteBtn);
		this.addDrawableChild(this.unselectRouteBtn);

		this.nextPathwayPageBtn = ButtonWidget.builder(Text.literal("▶"), b -> {
			List<com.example.patrol.PatrolRoute> routes = com.example.client.renderer.ClientPatrolRouteTracker
					.getAllRoutesList();
			int totalPages = Math.max(1, (routes.size() + PATHWAY_PAGE_SIZE - 1) / PATHWAY_PAGE_SIZE);
			if (this.pathwayPage + 1 < totalPages) {
				this.pathwayPage++;
				updatePathwayButtons();
			}
		})
				.dimensions(startX + 400, workspaceFooterY, 18, 18)
				.tooltip(Tooltip.of(Text.literal("Next Page")))
				.build();
		this.pathwayWidgets.add(this.nextPathwayPageBtn);
		this.addDrawableChild(this.nextPathwayPageBtn);

		// Barrier Dashboard Controls (Paginated 4 Channel Rows: Select/Resume,
		// Edit/Rename, Delete)
		for (int slot = 0; slot < BARRIER_PAGE_SIZE; slot++) {
			final int slotIndex = slot;
			int rowY = startY + 136 + slot * 22;

			ButtonWidget selectBtn = ButtonWidget.builder(Text.empty(), b -> {
				int index = this.barrierPage * BARRIER_PAGE_SIZE + slotIndex;
				List<com.example.barrier.BarrierZone> zones = com.example.client.renderer.ClientBarrierTracker.getConfirmedZones();
				if (index >= 0 && index < zones.size()) {
					com.example.client.renderer.ClientBarrierTracker.resumeZone(zones.get(index).getId());
					if (this.client != null && this.client.player != null) {
						String atk = com.example.client.ClientKeybindLabels.get().attackFull();
						this.client.player.sendMessage(Text.literal("§6✦ Resumed editing " + zones.get(index).getName()
								+ ". " + atk + " points and snap to any waypoint to Seal!§r"), true);
					}
					this.close();
				}
			})
					.dimensions(startX + 178, rowY, 192, 20)
					.build();
			this.barrierSelectButtons.add(selectBtn);
			this.barrierDashboardWidgets.add(selectBtn);
			this.addDrawableChild(selectBtn);

			ButtonWidget editBtn = ButtonWidget.builder(Text.literal("§e✎"), b -> {
				int index = this.barrierPage * BARRIER_PAGE_SIZE + slotIndex;
				List<com.example.barrier.BarrierZone> zones = com.example.client.renderer.ClientBarrierTracker.getConfirmedZones();
				if (index >= 0 && index < zones.size()) {
					if (this.client != null) {
						this.client.setScreen(new BarrierEditModalScreen(zones.get(index), this));
					}
				}
			})
					.dimensions(startX + 373, rowY, 22, 20)
					.tooltip(Tooltip.of(Text.literal("§e✎ Edit Barrier\n§7Rename or inspect barrier specifications.")))
					.build();
			this.barrierEditButtons.add(editBtn);
			this.barrierDashboardWidgets.add(editBtn);
			this.addDrawableChild(editBtn);

			ButtonWidget delBtn = ButtonWidget.builder(Text.literal("§c✕"), b -> {
				int index = this.barrierPage * BARRIER_PAGE_SIZE + slotIndex;
				List<com.example.barrier.BarrierZone> zones = com.example.client.renderer.ClientBarrierTracker.getConfirmedZones();
				if (index >= 0 && index < zones.size()) {
					int zId = zones.get(index).getId();
					String zName = zones.get(index).getName();
					com.example.client.renderer.ClientBarrierTracker.deleteConfirmedZone(zId);
					if (this.client != null && this.client.player != null) {
						this.client.player.sendMessage(Text.literal("§c✦ Deleted Sovereign Barrier: " + zName + "§r"), true);
						this.client.player.playSound(SoundEvents.BLOCK_BEACON_DEACTIVATE, 1.0F, 0.9F);
					}
					updateBarrierButtons();
				}
			})
					.dimensions(startX + 397, rowY, 21, 20)
					.tooltip(
							Tooltip.of(Text.literal("§c✕ Delete Barrier\n§7Permanently removes this entire barrier and all its nodes.")))
					.build();
			this.barrierDeleteButtons.add(delBtn);
			this.barrierDashboardWidgets.add(delBtn);
			this.addDrawableChild(delBtn);
		}

		// Barrier Dashboard Pagination
		int barrierControlsY = startY + 230;
		this.prevBarrierPageBtn = ButtonWidget.builder(Text.literal("◀"), b -> {
			if (this.barrierPage > 0) {
				this.barrierPage--;
				updateBarrierButtons();
			}
		})
				.dimensions(startX + 178, barrierControlsY, 22, 18)
				.tooltip(Tooltip.of(Text.literal("Previous Page")))
				.build();
		this.barrierDashboardWidgets.add(this.prevBarrierPageBtn);
		this.addDrawableChild(this.prevBarrierPageBtn);

		this.nextBarrierPageBtn = ButtonWidget.builder(Text.literal("▶"), b -> {
			List<com.example.barrier.BarrierZone> zones = com.example.client.renderer.ClientBarrierTracker.getConfirmedZones();
			int totalPages = Math.max(1, (zones.size() + BARRIER_PAGE_SIZE - 1) / BARRIER_PAGE_SIZE);
			if (this.barrierPage + 1 < totalPages) {
				this.barrierPage++;
				updateBarrierButtons();
			}
		})
				.dimensions(startX + 396, barrierControlsY, 22, 18)
				.tooltip(Tooltip.of(Text.literal("Next Page")))
				.build();
		this.barrierDashboardWidgets.add(this.nextBarrierPageBtn);
		this.addDrawableChild(this.nextBarrierPageBtn);

		updateBlueprintButtons();
		updatePathwayButtons();
		updateBarrierButtons();
		updateControlsVisibility();

		// Action Buttons: Execute Directive, Deselect All, Teleport Minions, Dismiss
		// All Minions, & Close
		int bottomY = startY + 260;
		ButtonWidget executeBtn = ButtonWidget.builder(
				Text.translatable("gui.modid-mmcli-agent-modding.command_hub.execute"),
				b -> executeDirective()).dimensions(startX + 14, bottomY, 78, 20).build();
		this.addDrawableChild(executeBtn);

		ButtonWidget deselectBtn = ButtonWidget.builder(
				Text.literal("§e✕ Deselect"),
				b -> {
					ModClientNetworking.sendDeselectAllMinions();
					this.close();
				})
				.dimensions(startX + 96, bottomY, 82, 20)
				.tooltip(Tooltip.of(Text.literal("Deselect all nearby minions and anchor them at their posts")))
				.build();
		deselectBtn.active = this.nearbyThralls > 0;
		this.addDrawableChild(deselectBtn);

		ButtonWidget teleportBtn = ButtonWidget.builder(
				Text.literal("§d✦ Teleport"),
				b -> {
					ModClientNetworking.sendTeleportAllMinions();
					this.close();
				})
				.dimensions(startX + 182, bottomY, 80, 20)
				.tooltip(Tooltip.of(this.nearbySelectedThralls > 0
						? Text.literal("§dTeleport " + this.nearbySelectedThralls + " selected minion(s) to you")
						: Text.literal("§7Select minion(s) first to teleport")))
				.build();
		teleportBtn.active = this.nearbySelectedThralls > 0;
		this.addDrawableChild(teleportBtn);

		ButtonWidget dismissBtn = ButtonWidget.builder(
				Text.literal("§c✖ Destroy"),
				b -> requestDismissMinionsConfirmation())
				.dimensions(startX + 266, bottomY, 80, 20)
				.tooltip(Tooltip.of(this.nearbyThralls > 0
						? Text.literal("§cDecommission nearby owned minions\n§7Allows destroying Selected or All thralls.")
						: Text.translatable("message.modid-mmcli-agent-modding.no_minions_to_dismiss")))
				.build();
		dismissBtn.active = this.nearbyThralls > 0;
		this.addDrawableChild(dismissBtn);

		ButtonWidget closeBtn = ButtonWidget.builder(
				Text.translatable("gui.modid-mmcli-agent-modding.command_hub.close"),
				b -> this.close())
				.dimensions(startX + 350, bottomY, 72, 20)
				.tooltip(Tooltip.of(Text.translatable("tooltip.modid-mmcli-agent-modding.command_hub.close_desc")))
				.build();
		this.addDrawableChild(closeBtn);

		// Confirmation Modal Buttons (centered in screen)
		int modalW = 240;
		int modalH = 110;
		int modalX = (this.width - modalW) / 2;
		int modalBtnY = (this.height - modalH) / 2 + modalH - 28;

		this.confirmDeleteBpBtn = ButtonWidget.builder(Text.literal("§c✕ Delete"), b -> confirmDeleteCustomBlueprint())
				.dimensions(modalX + 24, modalBtnY, 90, 20)
				.build();
		this.confirmDeleteBpBtn.visible = false;
		this.addDrawableChild(this.confirmDeleteBpBtn);

		this.confirmDismissSelectedBtn = ButtonWidget
				.builder(Text.literal("§6Selected"), b -> confirmDismissSelectedMinions())
				.dimensions(modalX + 10, modalBtnY, 78, 20)
				.build();
		this.confirmDismissSelectedBtn.visible = false;
		this.addDrawableChild(this.confirmDismissSelectedBtn);

		this.confirmDismissAllBtn = ButtonWidget.builder(Text.literal("§cAll"), b -> confirmDismissAllMinions())
				.dimensions(modalX + 92, modalBtnY, 70, 20)
				.build();
		this.confirmDismissAllBtn.visible = false;
		this.addDrawableChild(this.confirmDismissAllBtn);

		this.cancelModalBtn = ButtonWidget.builder(Text.literal("Cancel"), b -> cancelConfirmation())
				.dimensions(modalX + 166, modalBtnY, 64, 20)
				.build();
		this.cancelModalBtn.visible = false;
		this.addDrawableChild(this.cancelModalBtn);
	}

	private static String getSquadLabel(SquadGroup squad) {
		return switch (squad) {
			case ALL -> "All";
			case ALPHA -> "Alpha";
			case BRAVO -> "Bravo";
			case CHARLIE -> "Charlie";
			case DELTA -> "Delta";
		};
	}

	private static Tooltip getSquadTooltip(SquadGroup squad) {
		String desc = switch (squad) {
			case ALL -> "Direct commands and broadcasts to all minions across all squads.";
			case ALPHA -> "Direct commands exclusively to Minions enrolled in Squad Alpha.";
			case BRAVO -> "Direct commands exclusively to Minions enrolled in Squad Bravo.";
			case CHARLIE -> "Direct commands exclusively to Minions enrolled in Squad Charlie.";
			case DELTA -> "Direct commands exclusively to Minions enrolled in Squad Delta.";
		};
		return Tooltip.of(Text
				.literal("§6✦ Channel: " + squad.getFormattedName() + "\n§7" + desc + "\n§eClick to select this squad channel."));
	}

	private Text getSquadButtonText(SquadGroup squad) {
		boolean isSelected = squad == this.selectedSquad;
		String prefix = isSelected ? "§6▶ " : "";
		return Text.literal(prefix + squad.getColorCode() + getSquadLabel(squad));
	}

	private Text getRoleButtonText(MinionRole role) {
		boolean isSelected = role == this.selectedRole;
		String prefix = isSelected ? "§6▶ " : "";
		return Text.literal(prefix + role.getColorCode() + role.getDisplayName());
	}

	private Tooltip getRoleTooltip(MinionRole role) {
		boolean isSelected = role == this.selectedRole;
		String desc = isSelected
				? "§a[Active Selection] Minions inside rally ring will transform.\n§eClick again to deselect."
				: "§7Click to select this archetype for channeled rally transfiguration.";
		return Tooltip.of(Text.literal("§6✦ Archetype: " + role.getFormattedName() + " §7(" + role.getIcon() + ")\n" + desc));
	}

	private Text getModeButtonText(CommandMode mode) {
		boolean isSelected = mode == this.selectedMode;
		String prefix = isSelected ? "§6▶ " : "";
		return Text.literal(prefix + mode.getColorCode() + mode.getDisplayName());
	}

	private boolean isCreativeMode() {
		return this.client != null && this.client.player != null && this.client.player.isCreative();
	}

	private Text getBlueprintButtonText(StructureBlueprint bp) {
		boolean isSelected = bp.getId().equalsIgnoreCase(this.selectedBlueprintId);
		BlockBox box = bp.getBoundingBox();
		int dimX = box.getBlockCountX();
		int dimY = box.getBlockCountY();
		int dimZ = box.getBlockCountZ();

		String prefix = isSelected ? "§6✦ " : "§f";
		SyncResourceEstimationPayload est = ClientResourceEstimatorTracker.getEstimation(bp.getId());
		String readinessBadge = "";
		if (isCreativeMode()) {
			if (bp.getBlockCount() > 0) {
				readinessBadge = " §b∞ Creative";
			}
		} else if (est != null && est.totalBlocks() > 0) {
			int pct = est.getReadinessPercentage();
			readinessBadge = est.isFullySatisfied() ? " §a✔100%" : (pct > 0 ? " §6" + pct + "%" : " §c0%");
		}
		return Text.literal(prefix + bp.getName() + readinessBadge + "\n§8" + dimX + "x" + dimY + "x" + dimZ + " §8| §e"
				+ bp.getBlockCount() + "b");
	}

	private Text getBlueprintTooltip(StructureBlueprint bp) {
		SyncResourceEstimationPayload est = ClientResourceEstimatorTracker.getEstimation(bp.getId());
		StringBuilder sb = new StringBuilder();
		sb.append("§6✦ ").append(bp.getName()).append(" §7(").append(bp.getBlockCount()).append(" blocks)\n");
		if (isCreativeMode()) {
			sb.append("§b✦ Creative Mode: Unlimited Materials (Ready to Build)\n");
			if (est != null && est.totalBlocks() > 0) {
				sb.append("§8Nearby Minions: §e").append(est.nearbyMinionsCount()).append("\n");
			}
		} else if (est != null && est.totalBlocks() > 0) {
			int pct = est.getReadinessPercentage();
			String color = pct >= 100 ? "§a" : (pct >= 50 ? "§6" : "§c");
			sb.append(color).append("Readiness: ").append(pct).append("% (").append(est.totalAvailable()).append("/")
					.append(est.totalBlocks()).append(" blocks)\n");
			sb.append("§8Nearby Minions Contributing: §e").append(est.nearbyMinionsCount()).append("\n");
			sb.append("§8Nearby Chests Contributing: §6").append(est.nearbyContainersCount()).append("\n");
		}
		sb.append("§7Click to select blueprint.\n§e[ 📋 Material BOM ] to inspect item delta.");
		return Text.literal(sb.toString());
	}

	private void selectSquad(SquadGroup squad) {
		this.selectedSquad = squad;
		if (this.scepterStack != null && !this.scepterStack.isEmpty()) {
			CommandScepterItem.setTargetSquad(this.scepterStack, squad);
		}
		syncToServer(false);
		refreshButtonLabels();
	}

	public void toggleRole(MinionRole role) {
		if (this.selectedRole == role) {
			this.selectedRole = null;
		} else {
			this.selectedRole = role;
		}
		if (this.scepterStack != null && !this.scepterStack.isEmpty()) {
			CommandScepterItem.setTargetRole(this.scepterStack, this.selectedRole);
		}
		if (this.client != null && this.client.player != null) {
			ItemStack held = CommandScepterItem.getHeldScepter(this.client.player);
			if (!held.isEmpty()) {
				CommandScepterItem.setTargetRole(held, this.selectedRole);
			}
		}
		syncToServer(false);
		refreshButtonLabels();
	}

	public void setSelectedRole(MinionRole role) {
		this.selectedRole = role;
		if (this.scepterStack != null && !this.scepterStack.isEmpty()) {
			CommandScepterItem.setTargetRole(this.scepterStack, this.selectedRole);
		}
		if (this.client != null && this.client.player != null) {
			ItemStack held = CommandScepterItem.getHeldScepter(this.client.player);
			if (!held.isEmpty()) {
				CommandScepterItem.setTargetRole(held, this.selectedRole);
			}
		}
		syncToServer(false);
		refreshButtonLabels();
	}

	public MinionRole getSelectedRole() {
		return this.selectedRole;
	}

	private static boolean supportsRoleSelection(CommandMode mode) {
		return mode == CommandMode.FOLLOW || mode == CommandMode.STAY || mode == CommandMode.RECRUIT;
	}

	public void updateControlsVisibility() {
		boolean isBuild = this.selectedMode == CommandMode.BUILD;
		boolean isDesign = this.selectedMode == CommandMode.DESIGN;
		boolean isMine = this.selectedMode == CommandMode.MINE;
		boolean isPathway = this.selectedMode == CommandMode.PATHWAY;
		boolean showBlueprintCatalog = isBuild && (this.selectedBuildingMode == BuildingMode.BLUEPRINT);
		boolean showRoles = supportsRoleSelection(this.selectedMode);

		for (ButtonWidget btn : this.roleButtons) {
			btn.visible = showRoles;
		}
		if (this.buildingModeBtn != null) {
			this.buildingModeBtn.visible = false;
		}
		if (this.subTabBlueprintBtn != null) {
			this.subTabBlueprintBtn.visible = isBuild;
		}
		if (this.subTabAreaBtn != null) {
			this.subTabAreaBtn.visible = isBuild;
		}
		if (this.subTabBarrierBtn != null) {
			this.subTabBarrierBtn.visible = isBuild;
		}
		if (this.rotateBtn != null) {
			this.rotateBtn.visible = showBlueprintCatalog;
		}
		if (this.materialBomBtn != null) {
			this.materialBomBtn.visible = showBlueprintCatalog;
		}
		if (this.explorerBtn != null) {
			this.explorerBtn.visible = showBlueprintCatalog;
		}
		if (this.marketplaceBtn != null) {
			this.marketplaceBtn.visible = showBlueprintCatalog;
		}
		if (this.buildConfirmModalBtn != null) {
			this.buildConfirmModalBtn.visible = isBuild && (this.selectedBuildingMode == BuildingMode.AREA);
		}
		if (this.clearBuildCornersBtn != null) {
			this.clearBuildCornersBtn.visible = isBuild && (this.selectedBuildingMode == BuildingMode.AREA);
		}
		if (this.sealBarrierBtn != null) {
			this.sealBarrierBtn.visible = isBuild && (this.selectedBuildingMode == BuildingMode.BARRIER);
		}
		if (this.barrierSearchBtn != null) {
			this.barrierSearchBtn.visible = isBuild && (this.selectedBuildingMode == BuildingMode.BARRIER);
		}
		if (this.clearBarrierBtn != null) {
			this.clearBarrierBtn.visible = isBuild && (this.selectedBuildingMode == BuildingMode.BARRIER);
		}
		if (this.barrierEditModeBtn != null) {
			this.barrierEditModeBtn.visible = isBuild && (this.selectedBuildingMode == BuildingMode.BARRIER);
		}
		if (this.takeOnlyChestsBtn != null) {
			this.takeOnlyChestsBtn.visible = isBuild && (this.selectedBuildingMode == BuildingMode.BARRIER);
		}
		if (this.lockChestsBtn != null) {
			this.lockChestsBtn.visible = isBuild && (this.selectedBuildingMode == BuildingMode.BARRIER);
		}
		if (this.captureModalBtn != null) {
			this.captureModalBtn.visible = isDesign;
		}
		if (this.clearCornersBtn != null) {
			this.clearCornersBtn.visible = isDesign;
		}
		if (this.miningModeBtn != null) {
			this.miningModeBtn.visible = false;
		}
		if (this.miningConfirmModalBtn != null) {
			this.miningConfirmModalBtn.visible = isMine;
		}
		if (this.clearMineCornersBtn != null) {
			this.clearMineCornersBtn.visible = isMine;
		}

		for (ButtonWidget btn : this.blueprintButtons) {
			btn.visible = showBlueprintCatalog && btn.visible;
		}
		for (ButtonWidget btn : this.blueprintDeleteButtons) {
			btn.visible = showBlueprintCatalog && btn.visible;
		}
		if (this.prevPageBtn != null) {
			this.prevPageBtn.visible = showBlueprintCatalog;
		}
		if (this.nextPageBtn != null) {
			this.nextPageBtn.visible = showBlueprintCatalog;
		}
		if (showBlueprintCatalog) {
			updateBlueprintButtons();
		}

		for (ButtonWidget btn : this.pathwayWidgets) {
			btn.visible = isPathway;
		}
		if (isPathway) {
			updatePathwayButtons();
		}

		boolean isBarrier = isBuild && (this.selectedBuildingMode == BuildingMode.BARRIER);
		boolean lockChestsPaused = isBarrier
				&& com.example.client.renderer.ClientProtectedStorageTracker.isLockChestsMode();
		if (this.sealBarrierBtn != null) {
			this.sealBarrierBtn.active = !lockChestsPaused && this.pendingConfirmation == ConfirmationType.NONE;
		}
		if (this.clearBarrierBtn != null) {
			this.clearBarrierBtn.active = !lockChestsPaused && this.pendingConfirmation == ConfirmationType.NONE;
		}
		for (ButtonWidget btn : this.barrierDashboardWidgets) {
			btn.visible = isBarrier;
		}
		if (isBarrier) {
			updateBarrierButtons();
		}
	}

	public List<ButtonWidget> getPathwayWidgets() {
		return this.pathwayWidgets;
	}

	private Text getRouteChannelButtonText(com.example.patrol.PatrolRoute route) {
		if (route == null)
			return Text.empty();
		boolean isActive = (route.routeId() == this.activePatrolRouteId);
		int waypointCount = route.waypoints().size();
		String prefix = isActive ? "▶ " : "";
		return Text.literal(prefix + route.name() + " §8[" + waypointCount + "]");
	}

	private Text getRouteChannelButtonText(int routeId) {
		return getRouteChannelButtonText(com.example.client.renderer.ClientPatrolRouteTracker.getRoute(routeId));
	}

	private Tooltip getRouteChannelTooltip(com.example.patrol.PatrolRoute route) {
		if (route == null)
			return Tooltip.of(Text.empty());
		int waypointCount = route.waypoints().size();
		boolean isActive = (route.routeId() == this.activePatrolRouteId);
		String status = isActive
				? "§a[Active Channel]\n§eClick to unselect this pathway.\n"
				: "§eClick to select as active pathway.\n";
		com.example.item.custom.ScepterKeybindLabels.Snapshot keys = com.example.client.ClientKeybindLabels.get();
		return Tooltip.of(Text.literal(
				"§6✦ " + route.getFormattedName() + " §8[" + com.example.patrol.PatrolRoute.toHexCode(route.colorRgb()) + "]\n" +
						status +
						"§7Waypoints: §e" + waypointCount + "\n" +
						"§7Hold Scepter & " + keys.useFull() + " blocks to append points."));
	}

	private Tooltip getRouteChannelTooltip(int routeId) {
		return getRouteChannelTooltip(com.example.client.renderer.ClientPatrolRouteTracker.getRoute(routeId));
	}

	private Text getRouteModeButtonText(com.example.patrol.PatrolRoute route) {
		com.example.patrol.PatrolRoute.PatrolMode mode = route != null ? route.patrolMode()
				: com.example.patrol.PatrolRoute.PatrolMode.PING_PONG;
		return Text.literal(mode == com.example.patrol.PatrolRoute.PatrolMode.LOOP ? "§bLoop" : "§6Ping");
	}

	private Text getRouteModeButtonText(int routeId) {
		return getRouteModeButtonText(com.example.client.renderer.ClientPatrolRouteTracker.getRoute(routeId));
	}

	private Tooltip getRouteModeTooltip(com.example.patrol.PatrolRoute route) {
		com.example.patrol.PatrolRoute.PatrolMode mode = route != null ? route.patrolMode()
				: com.example.patrol.PatrolRoute.PatrolMode.PING_PONG;
		String desc = mode == com.example.patrol.PatrolRoute.PatrolMode.LOOP
				? "§bLoop: §7Closed loop traversal (1 → 2 → 3 → 1).\n§eClick to toggle Ping-Pong."
				: "§6Ping-Pong: §7Linear traversal (1 → 2 → 3 → 2 → 1).\n§eClick to toggle Loop.";
		return Tooltip.of(Text.literal(
				"§6✦ Patrol Mode: §f" + mode.getDisplayName() + "\n" + desc));
	}

	private Tooltip getRouteModeTooltip(int routeId) {
		return getRouteModeTooltip(com.example.client.renderer.ClientPatrolRouteTracker.getRoute(routeId));
	}

	public int getActivePatrolRouteId() {
		return this.activePatrolRouteId;
	}

	public void selectActiveRoute(int routeId) {
		this.activePatrolRouteId = routeId;
		if (this.scepterStack != null && !this.scepterStack.isEmpty()) {
			CommandScepterItem.setActivePatrolRoute(this.scepterStack, routeId);
		}
		if (this.client != null && this.client.player != null) {
			com.example.patrol.PatrolRoute route = com.example.client.renderer.ClientPatrolRouteTracker.getRoute(routeId);
			String routeName = route != null ? route.getFormattedName() : ("Route " + (routeId + 1));
			this.client.player.sendMessage(Text.literal("§6✦ Active Patrol Channel: §r" + routeName), true);
		}
		syncToServer(false);
		refreshButtonLabels();
	}

	public void unselectActiveRoute() {
		this.activePatrolRouteId = -1;
		if (this.scepterStack != null && !this.scepterStack.isEmpty()) {
			CommandScepterItem.setActivePatrolRoute(this.scepterStack, -1);
		}
		if (this.client != null && this.client.player != null) {
			this.client.player.sendMessage(Text.literal("§7✦ Patrol route unselected.§r"), true);
		}
		syncToServer(false);
		refreshButtonLabels();
	}

	public void reconcileActiveRouteAfterExternalChange() {
		if (this.activePatrolRouteId >= 0
				&& com.example.client.renderer.ClientPatrolRouteTracker.getRoute(this.activePatrolRouteId) == null) {
			List<com.example.patrol.PatrolRoute> remaining = com.example.client.renderer.ClientPatrolRouteTracker
					.getAllRoutesList();
			this.activePatrolRouteId = remaining.isEmpty() ? -1 : remaining.get(0).routeId();
			if (this.scepterStack != null && !this.scepterStack.isEmpty()) {
				CommandScepterItem.setActivePatrolRoute(this.scepterStack, this.activePatrolRouteId);
			}
			syncToServer(false);
		}
	}

	public void toggleRouteMode(int routeId) {
		ModClientNetworking.sendTogglePatrolMode(routeId);
		com.example.patrol.PatrolRoute route = com.example.client.renderer.ClientPatrolRouteTracker.getRoute(routeId);
		if (route != null) {
			com.example.patrol.PatrolRoute updated = route.withPatrolMode(route.patrolMode().toggle());
			com.example.client.renderer.ClientPatrolRouteTracker.updateRoute(updated);
		}
		refreshButtonLabels();
	}

	public CommandMode getSelectedMode() {
		return this.selectedMode;
	}

	public void clearRoute(int routeId) {
		ModClientNetworking.sendClearPatrolRoute(routeId);
		com.example.patrol.PatrolRoute route = com.example.client.renderer.ClientPatrolRouteTracker.getRoute(routeId);
		if (route != null) {
			com.example.patrol.PatrolRoute cleared = route.withClearedWaypoints();
			com.example.client.renderer.ClientPatrolRouteTracker.updateRoute(cleared);
		}
		refreshButtonLabels();
	}

	public void deleteRouteGui(int routeId) {
		com.example.patrol.PatrolRoute route = com.example.client.renderer.ClientPatrolRouteTracker.getRoute(routeId);
		String name = route != null ? route.name() : ("Route " + (routeId + 1));
		com.example.client.renderer.ClientPatrolRouteTracker.removeRoute(routeId);
		ModClientNetworking.sendDeletePatrolRoute(routeId, name);

		if (this.activePatrolRouteId == routeId) {
			List<com.example.patrol.PatrolRoute> remaining = com.example.client.renderer.ClientPatrolRouteTracker
					.getAllRoutesList();
			if (!remaining.isEmpty()) {
				this.activePatrolRouteId = remaining.get(0).routeId();
			} else {
				this.activePatrolRouteId = -1;
			}
			if (this.scepterStack != null && !this.scepterStack.isEmpty()) {
				CommandScepterItem.setActivePatrolRoute(this.scepterStack, this.activePatrolRouteId);
			}
			syncToServer(false);
		}

		if (this.client != null && this.client.player != null) {
			this.client.player.sendMessage(Text.literal("§c✦ Deleted Patrol Route: §f" + name + "§r"), true);
		}
		updatePathwayButtons();
		refreshButtonLabels();
	}

	public void openEditRouteModal(com.example.patrol.PatrolRoute route) {
		if (this.client != null && route != null) {
			this.client.setScreen(new PatrolRouteEditModalScreen(route, false, this));
		}
	}

	public void openAddRouteModal() {
		if (this.client != null) {
			int nextId = getNextAvailableRouteId();
			this.client.setScreen(new PatrolRouteEditModalScreen(nextId, true, this));
		}
	}

	public void openSearchRoutesModal() {
		if (this.client != null) {
			this.client.setScreen(new PatrolRouteSearchModalScreen(this));
		}
	}

	public int getNextAvailableRouteId() {
		List<com.example.patrol.PatrolRoute> routes = com.example.client.renderer.ClientPatrolRouteTracker.getAllRoutesList();
		int id = 0;
		boolean found = true;
		while (found) {
			found = false;
			for (com.example.patrol.PatrolRoute r : routes) {
				if (r.routeId() == id) {
					id++;
					found = true;
					break;
				}
			}
		}
		return id;
	}

	public ButtonWidget getRotateButton() {
		return this.rotateBtn;
	}

	public ButtonWidget getMaterialBomBtn() {
		return this.materialBomBtn;
	}

	public void openResourceEstimatorModal() {
		if (this.client != null) {
			this.client.setScreen(new BlueprintResourceEstimatorModalScreen(this.selectedBlueprintId, this.scepterStack, this));
		}
	}

	public void openQuickGuide() {
		if (this.client != null) {
			ConfirmLinkScreen.open(this, MarketplaceConfig.getQuickGuideUrl(), true);
		}
	}

	public ButtonWidget getExplorerBtn() {
		return this.explorerBtn;
	}

	public ButtonWidget getMarketplaceBtn() {
		return this.marketplaceBtn;
	}

	public void openBlueprintExplorer() {
		if (this.client != null) {
			this.client.setScreen(new BlueprintExplorerScreen(this.selectedBlueprintId, this.scepterStack, this));
		}
	}

	public void openMarketplace() {
		if (this.client == null) {
			return;
		}
		if (this.client.runDirectory != null) {
			MarketplaceSessionCache.getInstance().ensureDiskCacheDirFromRunDir(this.client.runDirectory.toPath());
		}
		if (!MarketplaceSessionCache.getInstance().hasAcceptedMarketplaceDisclaimer()) {
			this.client.setScreen(new MarketplaceDisclaimerModalScreen(
					this,
					"Enter Marketplace",
					() -> this.client.setScreen(new MarketplaceScreen(this.scepterStack, this))));
			return;
		}
		this.client.setScreen(new MarketplaceScreen(this.scepterStack, this));
	}

	public void selectBlueprintFromExplorer(String blueprintId) {
		selectBlueprint(blueprintId);
	}

	public ButtonWidget getCaptureModalButton() {
		return this.captureModalBtn;
	}

	public ButtonWidget getClearCornersButton() {
		return this.clearCornersBtn;
	}

	public ButtonWidget getMiningModeButton() {
		return this.miningModeBtn;
	}

	public ButtonWidget getMiningConfirmModalButton() {
		return this.miningConfirmModalBtn;
	}

	public ButtonWidget getClearMineCornersButton() {
		return this.clearMineCornersBtn;
	}

	public ButtonWidget getBuildingModeButton() {
		return this.buildingModeBtn;
	}

	public ButtonWidget getBuildConfirmModalButton() {
		return this.buildConfirmModalBtn;
	}

	public ButtonWidget getClearBuildCornersButton() {
		return this.clearBuildCornersBtn;
	}

	public BuildingMode getSelectedBuildingMode() {
		return this.selectedBuildingMode;
	}

	public void setSelectedBuildingMode(BuildingMode mode) {
		this.selectedBuildingMode = mode != null ? mode : BuildingMode.BLUEPRINT;
		if (this.scepterStack != null && !this.scepterStack.isEmpty()) {
			CommandScepterItem.setBuildingMode(this.scepterStack, this.selectedBuildingMode);
		}
		if (this.client != null && this.client.player != null) {
			ItemStack held = CommandScepterItem.getHeldScepter(this.client.player);
			if (!held.isEmpty()) {
				CommandScepterItem.setBuildingMode(held, this.selectedBuildingMode);
			}
		}
		refreshButtonLabels();
		syncToServer(false);
	}

	public void toggleBuildingModeGui() {
		this.selectedBuildingMode = this.selectedBuildingMode.next();
		if (this.scepterStack != null && !this.scepterStack.isEmpty()) {
			CommandScepterItem.setBuildingMode(this.scepterStack, this.selectedBuildingMode);
		}
		if (this.client != null && this.client.player != null) {
			ItemStack held = CommandScepterItem.getHeldScepter(this.client.player);
			if (!held.isEmpty()) {
				CommandScepterItem.setBuildingMode(held, this.selectedBuildingMode);
			}
			this.client.player.sendMessage(Text.literal("§3✦ Building Mode: §r" + this.selectedBuildingMode.getFormattedName()),
					true);
		}
		refreshButtonLabels();
		syncToServer(false);
	}

	public void openBuildAreaConfirmModal() {
		if (this.client != null) {
			this.client.setScreen(new BuildAreaConfirmModalScreen(this.scepterStack, this));
		}
	}

	public void clearBuildCornersGui() {
		ClientBuildCaptureTracker.clear();
		if (this.scepterStack != null && !this.scepterStack.isEmpty()) {
			CommandScepterItem.clearBuildCorners(this.scepterStack);
		}
		if (this.client != null && this.client.player != null) {
			ItemStack held = CommandScepterItem.getHeldScepter(this.client.player);
			if (!held.isEmpty()) {
				CommandScepterItem.clearBuildCorners(held);
			}
			this.client.player.sendMessage(Text.literal("§6✦ Cleared BUILD corner selections (Pos1 & Pos2) - Ready for Pos1!§r"),
					true);
		}
		refreshButtonLabels();
	}

	public void openBarrierOverviewModal() {
		if (this.client != null) {
			this.client.setScreen(new BarrierOverviewModalScreen(this.scepterStack, this));
		}
	}

	public void sealBarrierGui() {
		if (this.client != null) {
			this.client.setScreen(new BarrierConfirmModalScreen(this.scepterStack, this));
		}
	}

	public void clearBarrierNodesGui() {
		com.example.client.renderer.ClientBarrierTracker.clear();
		if (this.client != null && this.client.player != null) {
			this.client.player.sendMessage(Text.literal("§c✦ Cleared Sovereign Barrier boundary nodes.§r"), true);
		}
		refreshButtonLabels();
	}

	private Text getSubTabButtonText(BuildingMode tabMode) {
		boolean active = tabMode == this.selectedBuildingMode;
		String prefix = active ? "§f▶ " : "§7";
		return switch (tabMode) {
			case AREA -> Text.literal(prefix + (active ? "§3◫ Area Fill" : "◫ Area Fill"));
			case BARRIER -> Text.literal(prefix + (active ? "§6🛡 Barrier" : "🛡 Barrier"));
			default -> Text.literal(prefix + (active ? "§b🏛 Blueprint" : "🏛 Blueprint"));
		};
	}

	private Text getBuildingModeButtonText() {
		if (this.selectedBuildingMode == BuildingMode.AREA) {
			return Text.literal("§3◫ Area");
		} else if (this.selectedBuildingMode == BuildingMode.BARRIER) {
			return Text.literal("§6🛡 Barrier");
		}
		return Text.literal("§b🏛 Build");
	}

	private Tooltip getBuildingModeTooltip() {
		if (this.selectedBuildingMode == BuildingMode.AREA) {
			return Tooltip
					.of(Text.literal("§3✦ Building Sub-Mode: Volumetric Area Fill\n§7Click to switch to Sovereign Barrier mode."));
		} else if (this.selectedBuildingMode == BuildingMode.BARRIER) {
			return Tooltip.of(Text.literal(
					"§6✦ Sub-Mode: Barrier\n§7Protects territory from minion harvesting.\n§7Click to switch to Blueprint mode."));
		}
		return Tooltip.of(Text.literal("§b✦ Sub-Mode: Build (Blueprint)\n§7Click to switch to Volumetric Area Fill mode."));
	}

	public MiningMode getSelectedMiningMode() {
		return this.selectedMiningMode;
	}

	public void setSelectedMiningMode(MiningMode mode) {
		this.selectedMiningMode = MiningMode.AREA;
		if (this.scepterStack != null && !this.scepterStack.isEmpty()) {
			CommandScepterItem.setMiningMode(this.scepterStack, this.selectedMiningMode);
		}
		if (this.client != null && this.client.player != null) {
			ItemStack held = CommandScepterItem.getHeldScepter(this.client.player);
			if (!held.isEmpty()) {
				CommandScepterItem.setMiningMode(held, this.selectedMiningMode);
			}
		}
		refreshButtonLabels();
		syncToServer(false);
	}

	public void toggleMiningModeGui() {
		this.selectedMiningMode = MiningMode.AREA;
		if (this.scepterStack != null && !this.scepterStack.isEmpty()) {
			CommandScepterItem.setMiningMode(this.scepterStack, this.selectedMiningMode);
		}
		if (this.client != null && this.client.player != null) {
			ItemStack held = CommandScepterItem.getHeldScepter(this.client.player);
			if (!held.isEmpty()) {
				CommandScepterItem.setMiningMode(held, this.selectedMiningMode);
			}
			this.client.player.sendMessage(Text.literal("§6✦ Mining Mode: §r" + this.selectedMiningMode.getFormattedName()),
					true);
		}
		refreshButtonLabels();
		syncToServer(false);
	}

	public void openMiningConfirmModal() {
		if (this.client != null) {
			this.client.setScreen(new MiningConfirmModalScreen(this.scepterStack, this));
		}
	}

	public ButtonWidget getTargetFilterButton() {
		return this.targetFilterBtn;
	}

	/**
	 * Opens the Minion Target Filter modal letting the commander select which
	 * hostile mobs
	 * Auto, Sentinel, and Warrior minions may attack on sight.
	 */
	public void openTargetFilterModal() {
		if (this.client != null) {
			this.client.setScreen(new MinionTargetFilterModalScreen(this));
		}
	}

	public void clearMineCornersGui() {
		ClientMiningCaptureTracker.clear();
		if (this.scepterStack != null && !this.scepterStack.isEmpty()) {
			CommandScepterItem.clearMineCorners(this.scepterStack);
		}
		if (this.client != null && this.client.player != null) {
			ItemStack held = CommandScepterItem.getHeldScepter(this.client.player);
			if (!held.isEmpty()) {
				CommandScepterItem.clearMineCorners(held);
			}
			this.client.player.sendMessage(Text.literal("§6✦ Cleared MINE corner selections (Pos1 & Pos2) - Ready for Pos1!§r"),
					true);
		}
		refreshButtonLabels();
	}

	private Text getMiningModeButtonText() {
		if (this.selectedMiningMode == MiningMode.AREA) {
			return Text.literal("§e🔲 Area");
		}
		return Text.literal("§6⛏ Mode: Direct");
	}

	private Tooltip getMiningModeTooltip() {
		if (this.selectedMiningMode == MiningMode.AREA) {
			return Tooltip
					.of(Text.literal("§e✦ Mining Sub-Mode: Custom Area Quarry\n§7Click to switch to Direct / Structure Dismantle."));
		}
		return Tooltip
				.of(Text.literal("§6✦ Mining Sub-Mode: Direct / Structure\n§7Click to switch to Custom Area Boundary Quarry."));
	}

	public List<ButtonWidget> getBlueprintDeleteButtons() {
		return this.blueprintDeleteButtons;
	}

	public ConfirmationType getPendingConfirmation() {
		return this.pendingConfirmation;
	}

	public StructureBlueprint getPendingBlueprintToDelete() {
		return this.pendingBlueprintToDelete;
	}

	public void openCaptureModal() {
		if (this.client != null) {
			this.client.setScreen(new BlueprintCaptureModalScreen(this.scepterStack, this));
		}
	}

	public void clearCornersGui() {
		ClientDesignCaptureTracker.clear();
		if (this.scepterStack != null && !this.scepterStack.isEmpty()) {
			CommandScepterItem.clearDesignCorners(this.scepterStack);
		}
		if (this.client != null && this.client.player != null) {
			ItemStack held = CommandScepterItem.getHeldScepter(this.client.player);
			if (!held.isEmpty()) {
				CommandScepterItem.clearDesignCorners(held);
			}
			this.client.player
					.sendMessage(Text.literal("§6✦ Cleared DESIGN corner selections (Pos1 & Pos2) - Ready for Pos1!§r"), true);
		}
		refreshButtonLabels();
	}

	public void requestDeleteBlueprintConfirmation(StructureBlueprint bp) {
		if (bp == null)
			return;
		this.pendingBlueprintToDelete = bp;
		this.pendingConfirmation = ConfirmationType.DELETE_BLUEPRINT;
		updateConfirmationControls();
	}

	public void confirmDeleteCustomBlueprint() {
		if (this.pendingBlueprintToDelete != null) {
			String id = this.pendingBlueprintToDelete.getId();
			try {
				ModClientNetworking.sendDeleteCustomBlueprint(id);
			} catch (Throwable ignored) {
			}
			BlueprintRegistry.unregisterCustomBlueprint(id);

			if (this.client != null && this.client.player != null && this.client.world != null) {
				this.client.world.playSound(
						null,
						this.client.player.getX(),
						this.client.player.getY(),
						this.client.player.getZ(),
						SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(),
						SoundCategory.PLAYERS,
						0.9F,
						0.8F);
				this.client.player.sendMessage(Text.literal("§c✦ Deleted Custom Blueprint: §f" + id + "§r"), true);
			}

			if (id.equalsIgnoreCase(this.selectedBlueprintId)) {
				Collection<StructureBlueprint> all = BlueprintRegistry.getAll();
				if (!all.isEmpty()) {
					this.selectedBlueprintId = all.iterator().next().getId();
				} else {
					this.selectedBlueprintId = "";
				}
				if (this.scepterStack != null && !this.scepterStack.isEmpty()) {
					CommandScepterItem.setBlueprintId(this.scepterStack, this.selectedBlueprintId);
				}
				syncToServer(false);
			}
		}
		cancelConfirmation();
		refreshButtonLabels();
	}

	public void requestDismissMinionsConfirmation() {
		if (this.nearbyThralls <= 0)
			return;
		this.pendingConfirmation = ConfirmationType.DISMISS_MINIONS;
		updateConfirmationControls();
	}

	public void confirmDismissSelectedMinions() {
		try {
			ModClientNetworking.sendDismissSelectedMinions();
		} catch (Throwable ignored) {
		}
		cancelConfirmation();
		this.close();
	}

	public void confirmDismissAllMinions() {
		try {
			ModClientNetworking.sendDismissAllMinions();
		} catch (Throwable ignored) {
		}
		cancelConfirmation();
		this.close();
	}

	public void cancelConfirmation() {
		this.pendingConfirmation = ConfirmationType.NONE;
		this.pendingBlueprintToDelete = null;
		updateConfirmationControls();
	}

	public void updateConfirmationControls() {
		boolean isConfirming = this.pendingConfirmation != ConfirmationType.NONE;

		for (ButtonWidget b : this.squadButtons)
			b.active = !isConfirming;
		for (ButtonWidget b : this.roleButtons)
			b.active = !isConfirming;
		for (ButtonWidget b : this.modeButtons)
			b.active = !isConfirming;
		for (ButtonWidget b : this.blueprintButtons)
			b.active = !isConfirming;
		for (ButtonWidget b : this.blueprintDeleteButtons)
			b.active = !isConfirming;
		for (ButtonWidget b : this.pathwayWidgets)
			b.active = !isConfirming;
		boolean barrierLockPaused = this.selectedMode == CommandMode.BUILD
				&& this.selectedBuildingMode == BuildingMode.BARRIER
				&& com.example.client.renderer.ClientProtectedStorageTracker.isLockChestsMode();
		for (ButtonWidget b : this.barrierDashboardWidgets)
			b.active = !isConfirming && !barrierLockPaused;
		if (this.quickGuideBtn != null)
			this.quickGuideBtn.active = !isConfirming;
		if (this.activeBuildGridBtn != null)
			this.activeBuildGridBtn.active = !isConfirming;
		if (this.buildingModeBtn != null)
			this.buildingModeBtn.active = !isConfirming;
		if (this.subTabBlueprintBtn != null)
			this.subTabBlueprintBtn.active = !isConfirming;
		if (this.subTabAreaBtn != null)
			this.subTabAreaBtn.active = !isConfirming;
		if (this.subTabBarrierBtn != null)
			this.subTabBarrierBtn.active = !isConfirming;
		if (this.buildConfirmModalBtn != null)
			this.buildConfirmModalBtn.active = !isConfirming;
		if (this.clearBuildCornersBtn != null)
			this.clearBuildCornersBtn.active = !isConfirming;
		if (this.sealBarrierBtn != null)
			this.sealBarrierBtn.active = !isConfirming && !barrierLockPaused;
		if (this.barrierSearchBtn != null)
			this.barrierSearchBtn.active = !isConfirming;
		if (this.clearBarrierBtn != null)
			this.clearBarrierBtn.active = !isConfirming && !barrierLockPaused;
		if (this.barrierEditModeBtn != null)
			this.barrierEditModeBtn.active = !isConfirming;
		if (this.takeOnlyChestsBtn != null)
			this.takeOnlyChestsBtn.active = !isConfirming;
		if (this.lockChestsBtn != null)
			this.lockChestsBtn.active = !isConfirming;
		if (this.rotateBtn != null)
			this.rotateBtn.active = !isConfirming;
		if (this.materialBomBtn != null)
			this.materialBomBtn.active = !isConfirming;
		if (this.captureModalBtn != null)
			this.captureModalBtn.active = !isConfirming;
		if (this.clearCornersBtn != null)
			this.clearCornersBtn.active = !isConfirming;
		if (this.miningModeBtn != null)
			this.miningModeBtn.active = !isConfirming;
		if (this.miningConfirmModalBtn != null)
			this.miningConfirmModalBtn.active = !isConfirming;
		if (this.clearMineCornersBtn != null)
			this.clearMineCornersBtn.active = !isConfirming;
		if (this.prevPageBtn != null)
			this.prevPageBtn.active = !isConfirming && this.blueprintPage > 0;
		if (this.unselectBlueprintBtn != null)
			this.unselectBlueprintBtn.active = !isConfirming && this.selectedBlueprintId != null && !this.selectedBlueprintId.isBlank();
		if (this.nextPageBtn != null)
			this.nextPageBtn.active = !isConfirming;
		if (this.targetFilterBtn != null)
			this.targetFilterBtn.active = !isConfirming;
		if (this.explorerBtn != null) {
			this.explorerBtn.visible = this.selectedMode == CommandMode.BUILD
					&& (this.selectedBuildingMode == BuildingMode.BLUEPRINT);
			this.explorerBtn.active = !isConfirming;
		}
		if (this.marketplaceBtn != null) {
			this.marketplaceBtn.visible = this.selectedMode == CommandMode.BUILD
					&& (this.selectedBuildingMode == BuildingMode.BLUEPRINT);
			this.marketplaceBtn.active = !isConfirming;
		}

		int modalW = 240;
		int modalH = 110;
		int modalX = (this.width - modalW) / 2;
		int modalBtnY = (this.height - modalH) / 2 + modalH - 28;

		if (this.confirmDeleteBpBtn != null) {
			this.confirmDeleteBpBtn.visible = (this.pendingConfirmation == ConfirmationType.DELETE_BLUEPRINT);
			this.confirmDeleteBpBtn.active = this.confirmDeleteBpBtn.visible;
			this.confirmDeleteBpBtn.setPosition(modalX + 24, modalBtnY);
			this.confirmDeleteBpBtn.setWidth(90);
		}
		if (this.confirmDismissSelectedBtn != null) {
			boolean showSelected = (this.pendingConfirmation == ConfirmationType.DISMISS_MINIONS
					&& this.nearbySelectedThralls > 0);
			this.confirmDismissSelectedBtn.visible = showSelected;
			this.confirmDismissSelectedBtn.active = showSelected;
			if (showSelected) {
				this.confirmDismissSelectedBtn.setMessage(Text.literal("§6Selected (" + this.nearbySelectedThralls + ")"));
				this.confirmDismissSelectedBtn.setPosition(modalX + 10, modalBtnY);
				this.confirmDismissSelectedBtn.setWidth(78);
			}
		}
		if (this.confirmDismissAllBtn != null) {
			boolean showAll = (this.pendingConfirmation == ConfirmationType.DISMISS_MINIONS);
			this.confirmDismissAllBtn.visible = showAll;
			this.confirmDismissAllBtn.active = showAll;
			if (showAll) {
				this.confirmDismissAllBtn.setMessage(Text.literal("§cAll (" + this.nearbyThralls + ")"));
				if (this.nearbySelectedThralls > 0) {
					this.confirmDismissAllBtn.setPosition(modalX + 92, modalBtnY);
					this.confirmDismissAllBtn.setWidth(70);
				} else {
					this.confirmDismissAllBtn.setPosition(modalX + 34, modalBtnY);
					this.confirmDismissAllBtn.setWidth(94);
				}
			}
		}
		if (this.cancelModalBtn != null) {
			this.cancelModalBtn.visible = isConfirming;
			this.cancelModalBtn.active = isConfirming;
			if (this.pendingConfirmation == ConfirmationType.DELETE_BLUEPRINT) {
				this.cancelModalBtn.setPosition(modalX + 126, modalBtnY);
				this.cancelModalBtn.setWidth(90);
			} else if (this.nearbySelectedThralls > 0) {
				this.cancelModalBtn.setPosition(modalX + 166, modalBtnY);
				this.cancelModalBtn.setWidth(64);
			} else {
				this.cancelModalBtn.setPosition(modalX + 134, modalBtnY);
				this.cancelModalBtn.setWidth(72);
			}
		}
	}

	public int getSelectedRotation() {
		return this.selectedRotation;
	}

	public void setSelectedRotation(int rotation) {
		this.selectedRotation = Math.floorMod(rotation, 4);
		if (this.scepterStack != null && !this.scepterStack.isEmpty()) {
			CommandScepterItem.setRotationIndex(this.scepterStack, this.selectedRotation);
		}
		syncToServer(false);
		refreshButtonLabels();
	}

	public void cycleRotationGui() {
		this.selectedRotation = Math.floorMod(this.selectedRotation + 1, 4);
		if (this.scepterStack != null && !this.scepterStack.isEmpty()) {
			CommandScepterItem.setRotationIndex(this.scepterStack, this.selectedRotation);
		}
		if (this.client != null && this.client.world != null && this.client.player != null) {
			this.client.world.playSound(
					null,
					this.client.player.getX(),
					this.client.player.getY(),
					this.client.player.getZ(),
					SoundEvents.BLOCK_NOTE_BLOCK_CHIME,
					SoundCategory.PLAYERS,
					0.8F,
					1.0F + (this.selectedRotation * 0.15F));
		}
		syncToServer(false);
		refreshButtonLabels();
	}

	private Text getRotateButtonText() {
		return Text.literal("§6↻ " + (this.selectedRotation * 90) + "°");
	}

	private void selectMode(CommandMode mode) {
		this.selectedMode = mode;
		if (mode == CommandMode.PATHWAY) {
			List<com.example.patrol.PatrolRoute> routes = com.example.client.renderer.ClientPatrolRouteTracker
					.getAllRoutesList();
			if (this.activePatrolRouteId >= 0) {
				boolean activeExists = false;
				for (com.example.patrol.PatrolRoute r : routes) {
					if (r.routeId() == this.activePatrolRouteId) {
						activeExists = true;
						break;
					}
				}
				if (!activeExists && !routes.isEmpty()) {
					this.activePatrolRouteId = routes.get(0).routeId();
				} else if (routes.isEmpty()) {
					this.activePatrolRouteId = -1;
				}
			}
			if (this.scepterStack != null && !this.scepterStack.isEmpty()) {
				CommandScepterItem.setActivePatrolRoute(this.scepterStack, this.activePatrolRouteId);
			}
		}
		if (this.scepterStack != null && !this.scepterStack.isEmpty()) {
			CommandScepterItem.setMode(this.scepterStack, mode);
		}
		updateControlsVisibility();
		syncToServer(false);
		refreshButtonLabels();
	}

	private void selectBlueprint(String blueprintId) {
		this.selectedBlueprintId = blueprintId != null ? blueprintId : "";
		if (this.scepterStack != null && !this.scepterStack.isEmpty()) {
			CommandScepterItem.setBlueprintId(this.scepterStack, this.selectedBlueprintId);
		}
		if (this.client != null && this.client.player != null) {
			ItemStack held = CommandScepterItem.getHeldScepter(this.client.player);
			if (!held.isEmpty()) {
				CommandScepterItem.setBlueprintId(held, this.selectedBlueprintId);
			}
		}
		if (!this.selectedBlueprintId.isBlank()) {
			ModClientNetworking.sendRequestResourceEstimation(this.selectedBlueprintId);
		}
		syncToServer(false);
		refreshButtonLabels();
	}

	public void unselectBlueprint() {
		com.example.client.renderer.ClientStagedBlueprintTracker.clear();
		selectBlueprint("");
	}

	private void executeDirective() {
		syncToServer(true);
		this.closed = true;
		if (this.client != null) {
			super.close();
		}
	}

	private void syncToServer(boolean executeDirective) {
		try {
			ModClientNetworking.sendUpdateScepter(
					this.selectedMode,
					this.selectedBlueprintId,
					this.selectedSquad,
					this.selectedRotation,
					Optional.ofNullable(this.selectedRole),
					this.activePatrolRouteId,
					executeDirective,
					Optional.ofNullable(this.selectedBuildingMode),
					Optional.ofNullable(this.selectedMiningMode));
		} catch (Throwable ignored) {
		}
	}

	public void refreshButtonLabels() {
		SquadGroup[] squads = SquadGroup.values();
		for (int i = 0; i < squads.length && i < this.squadButtons.size(); i++) {
			this.squadButtons.get(i).setMessage(getSquadButtonText(squads[i]));
			this.squadButtons.get(i).setTooltip(getSquadTooltip(squads[i]));
		}

		MinionRole[] roles = MinionRole.values();
		for (int i = 0; i < roles.length && i < this.roleButtons.size(); i++) {
			this.roleButtons.get(i).setMessage(getRoleButtonText(roles[i]));
			this.roleButtons.get(i).setTooltip(getRoleTooltip(roles[i]));
		}

		if (this.rotateBtn != null) {
			this.rotateBtn.setMessage(getRotateButtonText());
		}
		if (this.activeBuildGridBtn != null) {
			this.activeBuildGridBtn.setMessage(getActiveBuildGridButtonText());
			this.activeBuildGridBtn.setTooltip(getActiveBuildGridTooltip());
		}

		if (this.buildingModeBtn != null) {
			this.buildingModeBtn.setMessage(getBuildingModeButtonText());
			this.buildingModeBtn.setTooltip(getBuildingModeTooltip());
		}
		if (this.subTabBlueprintBtn != null) {
			this.subTabBlueprintBtn.setMessage(getSubTabButtonText(BuildingMode.BLUEPRINT));
		}
		if (this.subTabAreaBtn != null) {
			this.subTabAreaBtn.setMessage(getSubTabButtonText(BuildingMode.AREA));
		}
		if (this.subTabBarrierBtn != null) {
			this.subTabBarrierBtn.setMessage(getSubTabButtonText(BuildingMode.BARRIER));
		}

		if (this.miningModeBtn != null) {
			int startX = (this.width - WINDOW_WIDTH) / 2;
			int workspaceFooterY = (this.height - WINDOW_HEIGHT) / 2 + 230;
			this.miningModeBtn.setWidth(44);
			this.miningModeBtn.setPosition(startX + 178, workspaceFooterY);
			this.miningModeBtn.setMessage(getMiningModeButtonText());
			this.miningModeBtn.setTooltip(getMiningModeTooltip());
		}

		CommandMode[] modes = CommandMode.values();
		for (int i = 0; i < modes.length && i < this.modeButtons.size(); i++) {
			this.modeButtons.get(i).setMessage(getModeButtonText(modes[i]));
		}

		if (!this.blueprintButtons.isEmpty()) {
			updateBlueprintButtons();
		}
		if (this.explorerBtn != null) {
			this.explorerBtn.visible = this.selectedMode == CommandMode.BUILD
					&& (this.selectedBuildingMode == BuildingMode.BLUEPRINT);
			this.explorerBtn.active = (this.pendingConfirmation == ConfirmationType.NONE);
		}
		if (this.marketplaceBtn != null) {
			this.marketplaceBtn.visible = this.selectedMode == CommandMode.BUILD
					&& (this.selectedBuildingMode == BuildingMode.BLUEPRINT);
			this.marketplaceBtn.active = (this.pendingConfirmation == ConfirmationType.NONE);
		}
		updatePathwayButtons();
		updateBarrierButtons();

		updateControlsVisibility();
	}

	private void updatePathwayButtons() {
		boolean isPathway = this.selectedMode == CommandMode.PATHWAY;
		if (!isPathway) {
			for (ButtonWidget btn : this.pathwayWidgets) {
				btn.visible = false;
				btn.active = false;
			}
			return;
		}

		List<com.example.patrol.PatrolRoute> routes = com.example.client.renderer.ClientPatrolRouteTracker.getAllRoutesList();
		int totalPages = Math.max(1, (routes.size() + PATHWAY_PAGE_SIZE - 1) / PATHWAY_PAGE_SIZE);
		if (this.pathwayPage >= totalPages) {
			this.pathwayPage = totalPages - 1;
		}
		if (this.pathwayPage < 0) {
			this.pathwayPage = 0;
		}

		for (int slot = 0; slot < PATHWAY_PAGE_SIZE; slot++) {
			int index = this.pathwayPage * PATHWAY_PAGE_SIZE + slot;
			boolean hasRoute = index < routes.size();

			ButtonWidget selectBtn = slot < this.pathwaySelectButtons.size() ? this.pathwaySelectButtons.get(slot) : null;
			ButtonWidget modeBtn = slot < this.pathwayModeButtons.size() ? this.pathwayModeButtons.get(slot) : null;
			ButtonWidget editBtn = slot < this.pathwayEditButtons.size() ? this.pathwayEditButtons.get(slot) : null;
			ButtonWidget clearBtn = slot < this.pathwayClearButtons.size() ? this.pathwayClearButtons.get(slot) : null;
			ButtonWidget delBtn = slot < this.pathwayDeleteButtons.size() ? this.pathwayDeleteButtons.get(slot) : null;

			if (hasRoute) {
				com.example.patrol.PatrolRoute r = routes.get(index);
				if (selectBtn != null) {
					selectBtn.visible = true;
					selectBtn.active = (this.pendingConfirmation == ConfirmationType.NONE);
					selectBtn.setMessage(getRouteChannelButtonText(r));
					selectBtn.setTooltip(getRouteChannelTooltip(r));
				}
				if (modeBtn != null) {
					modeBtn.visible = true;
					modeBtn.active = (this.pendingConfirmation == ConfirmationType.NONE);
					modeBtn.setMessage(getRouteModeButtonText(r));
					modeBtn.setTooltip(getRouteModeTooltip(r));
				}
				if (editBtn != null) {
					editBtn.visible = true;
					editBtn.active = (this.pendingConfirmation == ConfirmationType.NONE);
				}
				if (clearBtn != null) {
					clearBtn.visible = true;
					clearBtn.active = (this.pendingConfirmation == ConfirmationType.NONE);
				}
				if (delBtn != null) {
					delBtn.visible = true;
					delBtn.active = (this.pendingConfirmation == ConfirmationType.NONE) && (routes.size() > 1);
				}
			} else {
				if (selectBtn != null) {
					selectBtn.visible = false;
					selectBtn.active = false;
				}
				if (modeBtn != null) {
					modeBtn.visible = false;
					modeBtn.active = false;
				}
				if (editBtn != null) {
					editBtn.visible = false;
					editBtn.active = false;
				}
				if (clearBtn != null) {
					clearBtn.visible = false;
					clearBtn.active = false;
				}
				if (delBtn != null) {
					delBtn.visible = false;
					delBtn.active = false;
				}
			}
		}

		if (this.prevPathwayPageBtn != null) {
			this.prevPathwayPageBtn.visible = true;
			this.prevPathwayPageBtn.active = (this.pendingConfirmation == ConfirmationType.NONE) && this.pathwayPage > 0;
		}
		if (this.nextPathwayPageBtn != null) {
			this.nextPathwayPageBtn.visible = true;
			this.nextPathwayPageBtn.active = (this.pendingConfirmation == ConfirmationType.NONE)
					&& (this.pathwayPage + 1) < totalPages;
		}
		if (this.addRouteBtn != null) {
			this.addRouteBtn.visible = true;
			this.addRouteBtn.active = (this.pendingConfirmation == ConfirmationType.NONE);
		}
		if (this.searchRoutesBtn != null) {
			this.searchRoutesBtn.visible = true;
			this.searchRoutesBtn.active = (this.pendingConfirmation == ConfirmationType.NONE);
		}
		if (this.unselectRouteBtn != null) {
			this.unselectRouteBtn.visible = true;
			this.unselectRouteBtn.active = (this.pendingConfirmation == ConfirmationType.NONE)
					&& (this.activePatrolRouteId >= 0);
		}
	}

	private void updateBarrierButtons() {
		boolean isBarrier = this.selectedMode == CommandMode.BUILD && this.selectedBuildingMode == BuildingMode.BARRIER;
		if (!isBarrier) {
			for (ButtonWidget btn : this.barrierDashboardWidgets) {
				btn.visible = false;
				btn.active = false;
			}
			return;
		}

		List<com.example.barrier.BarrierZone> zones = com.example.client.renderer.ClientBarrierTracker.getConfirmedZones();
		zones.removeIf(z -> z == null || z.getNodeCount() < 2);
		int totalPages = Math.max(1, (zones.size() + BARRIER_PAGE_SIZE - 1) / BARRIER_PAGE_SIZE);
		if (this.barrierPage >= totalPages) {
			this.barrierPage = totalPages - 1;
		}
		if (this.barrierPage < 0) {
			this.barrierPage = 0;
		}

		boolean lockModePaused = isBarrier
				&& com.example.client.renderer.ClientProtectedStorageTracker.isLockChestsMode();
		boolean barrierUiActive = !lockModePaused && (this.pendingConfirmation == ConfirmationType.NONE);
		if (this.sealBarrierBtn != null) {
			this.sealBarrierBtn.active = barrierUiActive;
		}
		if (this.barrierSearchBtn != null) {
			this.barrierSearchBtn.active = (this.pendingConfirmation == ConfirmationType.NONE);
		}
		if (this.clearBarrierBtn != null) {
			this.clearBarrierBtn.active = barrierUiActive;
		}

		for (int slot = 0; slot < BARRIER_PAGE_SIZE; slot++) {
			int index = this.barrierPage * BARRIER_PAGE_SIZE + slot;
			boolean hasZone = index < zones.size();

			ButtonWidget selectBtn = slot < this.barrierSelectButtons.size() ? this.barrierSelectButtons.get(slot) : null;
			ButtonWidget editBtn = slot < this.barrierEditButtons.size() ? this.barrierEditButtons.get(slot) : null;
			ButtonWidget delBtn = slot < this.barrierDeleteButtons.size() ? this.barrierDeleteButtons.get(slot) : null;

			if (hasZone) {
				com.example.barrier.BarrierZone z = zones.get(index);
				if (selectBtn != null) {
					selectBtn.visible = true;
					selectBtn.active = barrierUiActive;
					String zSuffix = " §8[" + z.getNodeCount() + "]";
					int maxNameWidth = Math.max(24, selectBtn.getWidth() - 14 - this.textRenderer.getWidth(zSuffix));
					String zName = this.textRenderer.trimToWidth(z.getName(), maxNameWidth);
					if (!zName.equals(z.getName())) {
						zName = zName + "…";
					}
					selectBtn.setMessage(Text.literal("§6" + zName + zSuffix));
					selectBtn.setTooltip(Tooltip.of(Text.literal(
							"§6✦ " + z.getName() + "\n" +
									"§7Nodes: §f" + z.getNodeCount() + " boundary points\n" +
									"§7Height: §f" + (z.getMaxY() - z.getMinY() + 1) + " blocks (Y: " + z.getMinY() + " → " + z.getMaxY() + ")\n" +
									(lockModePaused
											? "§cLocked while Lock Chests is ON."
											: "§eClick to resume editing or expand this barrier."))));
				}
				if (editBtn != null) {
					editBtn.visible = true;
					editBtn.active = barrierUiActive;
				}
				if (delBtn != null) {
					delBtn.visible = true;
					delBtn.active = barrierUiActive;
				}
			} else {
				if (selectBtn != null) {
					selectBtn.visible = false;
					selectBtn.active = false;
				}
				if (editBtn != null) {
					editBtn.visible = false;
					editBtn.active = false;
				}
				if (delBtn != null) {
					delBtn.visible = false;
					delBtn.active = false;
				}
			}
		}

		refreshBarrierChestModeButtons();

		if (this.prevBarrierPageBtn != null) {
			this.prevBarrierPageBtn.visible = isBarrier;
			this.prevBarrierPageBtn.active = barrierUiActive && this.barrierPage > 0;
		}
		if (this.nextBarrierPageBtn != null) {
			this.nextBarrierPageBtn.visible = isBarrier;
			this.nextBarrierPageBtn.active = barrierUiActive
					&& (this.barrierPage + 1) < totalPages;
		}
	}

	private void selectBarrierChestMode(com.example.client.renderer.ClientProtectedStorageTracker.ChestInteractMode mode) {
		com.example.client.renderer.ClientProtectedStorageTracker.setChestInteractMode(mode);
		if (mode != com.example.client.renderer.ClientProtectedStorageTracker.ChestInteractMode.OFF) {
			com.example.client.renderer.ClientBarrierTracker.cancelMovingNode();
		}
		refreshBarrierChestModeButtons();
		updateBarrierButtons();
		updateConfirmationControls();
		if (this.client != null && this.client.player != null) {
			com.example.item.custom.ScepterKeybindLabels.Snapshot keys = com.example.client.ClientKeybindLabels.get();
			String msg = switch (mode) {
				case TAKE_ONLY -> "§6📥 Take-Only Mode ON: §7" + keys.attackFull() + " chests, barrels, or shulkers to toggle Take-Only ↔ Open. §8(Barrier controls paused; " + keys.useFull() + " opens chests.)";
				case LOCKED -> "§c🔒 Lock Chests Mode ON: §7" + keys.attackFull() + " chests, barrels, or shulkers to toggle Locked ↔ Open. §8(Barrier controls paused; " + keys.useFull() + " opens chests.)";
				case OFF -> "§a✔ Off (Barrier + Open Chests): §7" + keys.attackFull() + " chests → §aOpen (Green)§7; elsewhere → §7place/edit Barriers.";
			};
			this.client.player.sendMessage(Text.literal(msg), true);
		}
	}

	private void refreshBarrierChestModeButtons() {
		com.example.client.renderer.ClientProtectedStorageTracker.ChestInteractMode mode =
				com.example.client.renderer.ClientProtectedStorageTracker.getChestInteractMode();
		if (this.barrierEditModeBtn != null) {
			this.barrierEditModeBtn.setMessage(Text.literal(
					mode == com.example.client.renderer.ClientProtectedStorageTracker.ChestInteractMode.OFF
							? "§a✔ Off"
							: "§7🔓 Off"));
		}
		if (this.takeOnlyChestsBtn != null) {
			this.takeOnlyChestsBtn.setMessage(Text.literal(
					mode == com.example.client.renderer.ClientProtectedStorageTracker.ChestInteractMode.TAKE_ONLY
							? "§6✔ Take-Only"
							: "§7📥 Take-Only"));
		}
		if (this.lockChestsBtn != null) {
			this.lockChestsBtn.setMessage(Text.literal(
					mode == com.example.client.renderer.ClientProtectedStorageTracker.ChestInteractMode.LOCKED
							? "§c✔ Lock"
							: "§7🔒 Lock"));
		}
	}

	private void updateBlueprintButtons() {
		if (this.blueprintButtons.isEmpty())
			return;

		boolean showBlueprintCatalog = this.selectedMode == CommandMode.BUILD
				&& this.selectedBuildingMode == BuildingMode.BLUEPRINT;
		if (!showBlueprintCatalog) {
			for (ButtonWidget btn : this.blueprintButtons) {
				btn.visible = false;
				btn.active = false;
			}
			for (ButtonWidget btn : this.blueprintDeleteButtons) {
				btn.visible = false;
				btn.active = false;
			}
			if (this.prevPageBtn != null) {
				this.prevPageBtn.visible = false;
				this.prevPageBtn.active = false;
			}
			if (this.unselectBlueprintBtn != null) {
				this.unselectBlueprintBtn.visible = false;
				this.unselectBlueprintBtn.active = false;
			}
			if (this.nextPageBtn != null) {
				this.nextPageBtn.visible = false;
				this.nextPageBtn.active = false;
			}
			return;
		}

		List<StructureBlueprint> blueprints = new ArrayList<>(BlueprintRegistry.getAll());
		int totalPages = Math.max(1, (blueprints.size() + BLUEPRINT_PAGE_SIZE - 1) / BLUEPRINT_PAGE_SIZE);

		if (this.blueprintPage >= totalPages) {
			this.blueprintPage = totalPages - 1;
		}
		if (this.blueprintPage < 0) {
			this.blueprintPage = 0;
		}

		for (int slot = 0; slot < BLUEPRINT_PAGE_SIZE && slot < this.blueprintButtons.size(); slot++) {
			int index = this.blueprintPage * BLUEPRINT_PAGE_SIZE + slot;
			ButtonWidget btn = this.blueprintButtons.get(slot);
			ButtonWidget delBtn = slot < this.blueprintDeleteButtons.size() ? this.blueprintDeleteButtons.get(slot) : null;

			if (index < blueprints.size()) {
				StructureBlueprint bp = blueprints.get(index);
				boolean isCustom = BlueprintRegistry.isCustom(bp.getId());
				btn.visible = true;
				btn.active = (this.pendingConfirmation == ConfirmationType.NONE);
				btn.setWidth(isCustom ? 214 : 240);
				btn.setMessage(getBlueprintButtonText(bp));
				btn.setTooltip(Tooltip.of(getBlueprintTooltip(bp)));

				if (delBtn != null) {
					delBtn.visible = isCustom;
					delBtn.active = isCustom && (this.pendingConfirmation == ConfirmationType.NONE);
				}
			} else {
				btn.visible = false;
				btn.active = false;
				btn.setMessage(Text.empty());
				btn.setTooltip(null);
				if (delBtn != null) {
					delBtn.visible = false;
					delBtn.active = false;
				}
			}
		}

		if (this.prevPageBtn != null) {
			this.prevPageBtn.visible = true;
			this.prevPageBtn.active = (this.pendingConfirmation == ConfirmationType.NONE) && this.blueprintPage > 0;
		}
		if (this.unselectBlueprintBtn != null) {
			boolean hasSelected = this.selectedBlueprintId != null && !this.selectedBlueprintId.isBlank();
			this.unselectBlueprintBtn.visible = true;
			this.unselectBlueprintBtn.active = (this.pendingConfirmation == ConfirmationType.NONE) && hasSelected;
		}
		if (this.nextPageBtn != null) {
			this.nextPageBtn.visible = true;
			this.nextPageBtn.active = (this.pendingConfirmation == ConfirmationType.NONE)
					&& (this.blueprintPage + 1) < totalPages;
		}
	}

	@Override
	protected void applyBlur(float delta) {
		// Disable background world blur post-processing shader while keeping screen
		// darkening and UI elements crisp
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		if (this.shiftHeldOnOpen && !isShiftOrSneakDown()) {
			this.shiftHeldOnOpen = false;
		}

		this.renderBackground(context, mouseX, mouseY, delta);

		int startX = (this.width - WINDOW_WIDTH) / 2;
		int startY = (this.height - WINDOW_HEIGHT) / 2;

		// Main background plate with gold border
		context.fill(startX, startY, startX + WINDOW_WIDTH, startY + WINDOW_HEIGHT, 0xEE111822);
		context.drawBorder(startX, startY, WINDOW_WIDTH, WINDOW_HEIGHT, 0xFFE2B007);

		// Header Plate
		context.fill(startX + 1, startY + 1, startX + WINDOW_WIDTH - 1, startY + 30, 0xDD1B2A3A);
		context.drawCenteredTextWithShadow(
				this.textRenderer,
				Text.literal("§6✦ SOVEREIGN COMMAND HUB ✦"),
				this.width / 2,
				startY + 6,
				0xFFFFFF);

		com.example.item.custom.ScepterKeybindLabels.Snapshot hubKeys = com.example.client.ClientKeybindLabels.get();
		Text shiftCloseText = Text.literal("§e[" + hubKeys.sneak() + "] §7Close");
		context.drawTextWithShadow(
				this.textRenderer,
				shiftCloseText,
				startX + WINDOW_WIDTH - this.textRenderer.getWidth(shiftCloseText) - 10,
				startY + 3,
				0xE0E0E0);

		context.drawCenteredTextWithShadow(
				this.textRenderer,
				Text.literal("§7Thralls: " + (this.nearbyThralls > 0 ? "§a" : "§c") + this.nearbyThralls +
						" §8| §7Selected: " + (this.nearbySelectedThralls > 0 ? "§e" : "§7") + this.nearbySelectedThralls +
						" §8| §7Channel: " + this.selectedSquad.getFormattedName()),
				this.width / 2,
				startY + 18,
				0xAAAAAA);

		// Section: Squad Channel Bar & Target Filter Header
		context.drawTextWithShadow(this.textRenderer, Text.literal("§eTarget Squad Channel:"), startX + 14, startY + 34,
				0xFFD700);
		context.drawTextWithShadow(this.textRenderer, Text.literal("§eFilter:"), startX + 348, startY + 34, 0xFFD700);

		int selectedSquadIndex = this.selectedSquad.ordinal();
		SquadGroup[] squads = SquadGroup.values();
		if (selectedSquadIndex >= 0 && selectedSquadIndex < squads.length) {
			int indX = startX + 14 + selectedSquadIndex * 66;
			Integer colorVal = this.selectedSquad.getFormatting().getColorValue();
			int barColor = colorVal != null ? (0xFF000000 | colorVal) : 0xFFFFD700;
			context.fill(indX, startY + 65, indX + 62, startY + 67, barColor);
		}

		// Two-column Headers
		context.drawTextWithShadow(this.textRenderer, Text.literal("§eCommand Mode:"), startX + 14, startY + 72, 0xFFD700);
		context.drawTextWithShadow(this.textRenderer, getWorkspaceHeading(), startX + 174, startY + 72, 0xFFFFFF);
		if (this.selectedMode == CommandMode.PATHWAY) {
			List<com.example.patrol.PatrolRoute> routes = com.example.client.renderer.ClientPatrolRouteTracker
					.getAllRoutesList();
			int totalPages = Math.max(1, (routes.size() + PATHWAY_PAGE_SIZE - 1) / PATHWAY_PAGE_SIZE);
			String pageBadge = (this.activePatrolRouteId < 0 ? "§8Unselected  " : "") + "§7P." + (this.pathwayPage + 1) + "/" + totalPages;
			int badgeW = this.textRenderer.getWidth(pageBadge);
			context.drawTextWithShadow(this.textRenderer, Text.literal(pageBadge), startX + 418 - badgeW, startY + 72, 0xAAAAAA);
		}

		// Right Context Workspace Card
		int wsCardX = startX + 174;
		int wsCardY = startY + 82;
		int wsCardW = 248;
		int wsCardH = 172;
		context.fill(wsCardX, wsCardY, wsCardX + wsCardW, wsCardY + wsCardH, 0x990D151D);
		context.drawBorder(wsCardX, wsCardY, wsCardW, wsCardH, 0xFF3A4E63);

		renderRightWorkspace(context, startX, startY, wsCardX, wsCardY, wsCardW, wsCardH);

		// Selected Mode Summary Card (Left Column Bottom)
		renderModeDescription(context, startX, startY);

		super.render(context, mouseX, mouseY, delta);

		// Render Confirmation Modal Overlay if active
		if (this.pendingConfirmation != ConfirmationType.NONE) {
			context.getMatrices().push();
			context.getMatrices().translate(0, 0, 400.0F);

			context.fill(0, 0, this.width, this.height, 0xAA080C12);

			int modalW = 240;
			int modalH = 110;
			int modalX = (this.width - modalW) / 2;
			int modalY = (this.height - modalH) / 2;

			context.fill(modalX, modalY, modalX + modalW, modalY + modalH, 0xFA141E2B);
			context.drawBorder(modalX, modalY, modalW, modalH, 0xFFE2B007);

			if (this.pendingConfirmation == ConfirmationType.DELETE_BLUEPRINT && this.pendingBlueprintToDelete != null) {
				context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("§c✦ CONFIRM DELETION ✦"), modalX + modalW / 2,
						modalY + 10, 0xFF5555);
				context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("§7Delete custom blueprint:"),
						modalX + modalW / 2, modalY + 28, 0xAAAAAA);
				context.drawCenteredTextWithShadow(this.textRenderer,
						Text.literal("§e\"" + this.pendingBlueprintToDelete.getName() + "\""), modalX + modalW / 2, modalY + 42,
						0xFFFF55);
				context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("§8This action cannot be undone."),
						modalX + modalW / 2, modalY + 58, 0x888888);
			} else if (this.pendingConfirmation == ConfirmationType.DISMISS_MINIONS) {
				context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("§c✦ DECOMMISSION MINIONS ✦"),
						modalX + modalW / 2, modalY + 10, 0xFF5555);
				context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("§7Choose scope of minions to destroy:"),
						modalX + modalW / 2, modalY + 28, 0xAAAAAA);
				if (this.nearbySelectedThralls > 0) {
					context.drawCenteredTextWithShadow(this.textRenderer,
							Text.literal("§eSelected: §f" + this.nearbySelectedThralls + " §8| §cTotal Nearby: §f" + this.nearbyThralls),
							modalX + modalW / 2, modalY + 44, 0xFFFFFF);
				} else {
					context.drawCenteredTextWithShadow(this.textRenderer,
							Text.literal("§cAll Nearby Thralls: §f" + this.nearbyThralls), modalX + modalW / 2, modalY + 44, 0xFFFFFF);
				}
				context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("§8All dropped items will fall to the ground."),
						modalX + modalW / 2, modalY + 58, 0x888888);
			}

			if (this.confirmDeleteBpBtn != null && this.confirmDeleteBpBtn.visible) {
				this.confirmDeleteBpBtn.render(context, mouseX, mouseY, delta);
			}
			if (this.confirmDismissSelectedBtn != null && this.confirmDismissSelectedBtn.visible) {
				this.confirmDismissSelectedBtn.render(context, mouseX, mouseY, delta);
			}
			if (this.confirmDismissAllBtn != null && this.confirmDismissAllBtn.visible) {
				this.confirmDismissAllBtn.render(context, mouseX, mouseY, delta);
			}
			if (this.cancelModalBtn != null && this.cancelModalBtn.visible) {
				this.cancelModalBtn.render(context, mouseX, mouseY, delta);
			}

			context.getMatrices().pop();
		}
	}

	private Text getWorkspaceHeading() {
		return switch (this.selectedMode) {
			case BUILD -> switch (this.selectedBuildingMode) {
				case BLUEPRINT -> Text.literal("§b✦ Blueprint Construction");
				case AREA -> Text.literal("§3✦ Area Fill Construction");
				case BARRIER -> Text.literal("§6✦ Sovereign Territory Barriers");
			};
			case DESIGN -> Text.literal("§d✦ In-World Spatial Design Studio");
			case MINE -> Text.literal("§e✦ Custom Area Boundary Quarry");
			case PATHWAY -> Text.literal("§d✦ Patrol Route Dashboard");
			case DEFAULT -> Text.literal("§7✦ Neutral Standby Mode");
			case FOLLOW, STAY, RECRUIT -> Text.literal("§e✦ Squad Deployment & Role");
		};
	}

	private void renderRightWorkspace(DrawContext context, int startX, int startY, int cardX, int cardY, int cardW,
			int cardH) {
		com.example.item.custom.ScepterKeybindLabels.Snapshot hubKeys = com.example.client.ClientKeybindLabels.get();
		int wsX = startX + 178;
		int wsW = 240;
		int wsCenterX = startX + 298;

		context.enableScissor(cardX + 1, cardY + 1, cardX + cardW - 1, cardY + cardH - 1);
		try {
			if (this.selectedMode == CommandMode.BUILD) {
				// Active BUILD sub-tab underline accent
				int tabIndX = switch (this.selectedBuildingMode) {
					case BLUEPRINT -> startX + 178;
					case AREA -> startX + 259;
					case BARRIER -> startX + 340;
				};
				int tabIndColor = switch (this.selectedBuildingMode) {
					case BLUEPRINT -> 0xFF55FFFF;
					case AREA -> 0xFF00E5FF;
					case BARRIER -> 0xFFFFAA00;
				};
				context.fill(tabIndX, startY + 103, tabIndX + 78, startY + 105, tabIndColor);

				if (this.selectedBuildingMode == BuildingMode.BLUEPRINT) {
					Collection<StructureBlueprint> allBlueprints = BlueprintRegistry.getAll();
					if (allBlueprints.isEmpty()) {
						drawWrappedCenteredLines(context, Text.literal("§8[ No Custom Blueprints ]"), wsCenterX, startY + 150, wsW - 12,
								0x888888);
						drawWrappedCenteredLines(context,
								Text.literal("§7Switch to §dDesign §7mode or browse the §6Marketplace §7above."), wsCenterX, startY + 166,
								wsW - 12, 0xAAAAAA);
					} else {
						int totalPages = Math.max(1, (allBlueprints.size() + BLUEPRINT_PAGE_SIZE - 1) / BLUEPRINT_PAGE_SIZE);
						// Always center Page X/Y between ◀ (startX + 178..200) and [✖ Unselect] (startX + 308..392)
						// so page numbers never overlap the Unselect button even when no blueprint is selected.
						int pageX = startX + 254;
						context.drawCenteredTextWithShadow(
								this.textRenderer,
								Text.literal("§7Page §f" + (this.blueprintPage + 1) + "§7/§f" + totalPages),
								pageX,
								startY + 235,
								0xAAAAAA);
					}
				} else if (this.selectedBuildingMode == BuildingMode.AREA) {
					int nextY = drawWrappedLines(context, Text.literal("§7Fill an in-world box volume between two selected corners."),
							wsX + 2, startY + 110, wsW - 4, 0xAAAAAA);
					BlockPos p1 = ClientBuildCaptureTracker.getPos1();
					BlockPos p2 = ClientBuildCaptureTracker.getPos2();
					String p1Str = p1 != null ? ("[" + p1.getX() + ", " + p1.getY() + ", " + p1.getZ() + "]") : "Not Set";
					String p2Str = p2 != null ? ("[" + p2.getX() + ", " + p2.getY() + ", " + p2.getZ() + "]") : "Not Set";
					nextY = drawWrappedLines(context, Text.literal("§7Pos1: §f" + p1Str), wsX + 2, nextY + 6, wsW - 4, 0xFFFFFF);
					nextY = drawWrappedLines(context, Text.literal("§7Pos2: §f" + p2Str), wsX + 2, nextY + 2, wsW - 4, 0xFFFFFF);
					if (p1 != null && p2 != null) {
						int sx = Math.abs(p1.getX() - p2.getX()) + 1;
						int sy = Math.abs(p1.getY() - p2.getY()) + 1;
						int sz = Math.abs(p1.getZ() - p2.getZ()) + 1;
						long vol = (long) sx * sy * sz;
						nextY = drawWrappedLines(context,
								Text.literal("§3Size: §f" + sx + "x" + sy + "x" + sz + " §8(§e" + vol + " blocks§8)"), wsX + 2, nextY + 6,
								wsW - 4, 0x00E5FF);
						drawWrappedLines(context, Text.literal("§a✔ Click [✦ Open Area Fill] below to choose material & build."), wsX + 2,
								nextY + 4, wsW - 4, 0x55FF55);
					} else {
						drawWrappedLines(context,
								Text.literal("§7" + hubKeys.attackFull() + " 2 corners in-world, then " + hubKeys.useFull() + " or click [✦ Open Area Fill]."), wsX + 2,
								nextY + 6, wsW - 4, 0xAAAAAA);
					}
				} else {
					List<com.example.barrier.BarrierZone> zones = com.example.client.renderer.ClientBarrierTracker.getConfirmedZones();
					zones.removeIf(z -> z == null || z.getNodeCount() < 2);
					int pendingCount = com.example.client.renderer.ClientBarrierTracker.getPendingNodeCount();
					int lockedCount = com.example.client.renderer.ClientProtectedStorageTracker.countUniqueLockedContainers(
							this.client != null ? this.client.world : null);
					int takeOnlyCount = com.example.client.renderer.ClientProtectedStorageTracker.countUniqueTakeOnlyContainers(
							this.client != null ? this.client.world : null);
					int filteredCount = com.example.client.renderer.ClientProtectedStorageTracker.countUniqueFilteredContainers(
							this.client != null ? this.client.world : null);
					com.example.client.renderer.ClientProtectedStorageTracker.ChestInteractMode interactMode =
							com.example.client.renderer.ClientProtectedStorageTracker.getChestInteractMode();
					boolean lockChestsActive = interactMode != com.example.client.renderer.ClientProtectedStorageTracker.ChestInteractMode.OFF;
					String pendingStatus = pendingCount >= 3 ? " §a(Ready)" : " §7(Need 3+)";
					int topRowMaxW = wsW - 4;

					if (zones.isEmpty()) {
						net.minecraft.text.OrderedText lockedHeader = net.minecraft.util.Language.getInstance().reorder(
								this.textRenderer.trimToWidth(
										Text.literal("§c🔒 Locked: §f" + lockedCount + " §8| §6📥 Take-Only: §f" + takeOnlyCount + " §8| §b⚙ Filter: §f" + filteredCount),
										topRowMaxW));
						context.drawTextWithShadow(this.textRenderer, lockedHeader, wsX + 2, startY + 107, 0xFFAAAA);

						if (lockChestsActive) {
							String activeTitle = interactMode == com.example.client.renderer.ClientProtectedStorageTracker.ChestInteractMode.TAKE_ONLY
									? "§6📥 Take-Only ACTIVE — Barrier edits paused."
									: "§c🔒 Lock Chests ACTIVE — Barrier edits paused.";
							String clickAction = interactMode == com.example.client.renderer.ClientProtectedStorageTracker.ChestInteractMode.TAKE_ONLY
									? "§e• " + hubKeys.attackFull() + " container: §7Toggle Take-Only ↔ Open."
									: "§e• " + hubKeys.attackFull() + " container: §7Toggle Locked ↔ Open.";
							int nextY = drawWrappedLines(context,
									Text.literal(activeTitle), wsX + 2, startY + 138,
									wsW - 4, 0xFFBB55);
							nextY = drawWrappedLines(context,
									Text.literal("§a• Green: §7Open.  §6• Amber: §7Take-Only.  §c• Red: §7Locked."), wsX + 2, nextY + 3,
									wsW - 4, 0xAAAAAA);
							nextY = drawWrappedLines(context,
									Text.literal(clickAction), wsX + 2, nextY + 3,
									wsW - 4, 0xFFD700);
							nextY = drawWrappedLines(context,
									Text.literal("§b• " + hubKeys.modKey() + "+" + hubKeys.attackShort() + " container: §7Filter allowed deposit items."), wsX + 2, nextY + 3,
									wsW - 4, 0x55FFFF);
							drawWrappedLines(context,
									Text.literal("§7• " + hubKeys.useFull() + " opens chests normally."), wsX + 2, nextY + 3,
									wsW - 4, 0x999999);
						} else {
							int nextY = drawWrappedLines(context,
									Text.literal("§7Multi-point perimeter stops minions from harvesting inside."), wsX + 2, startY + 138,
									wsW - 4, 0xAAAAAA);
							nextY = drawWrappedLines(context, Text.literal("§6Pending Nodes: §f" + pendingCount + pendingStatus),
									wsX + 2, nextY + 3, wsW - 4, 0xFFA500);
							nextY = drawWrappedLines(context, Text.literal("§7• " + hubKeys.attackFull() + " ground/nodes: §7Place/move.  §aChest: → Open."),
									wsX + 2, nextY + 3, wsW - 4, 0xAAAAAA);
							nextY = drawWrappedLines(context, Text.literal("§e• " + hubKeys.useFull() + ": §7Remove/Seal (≥2) or snap Point 1."),
									wsX + 2, nextY + 3, wsW - 4, 0xFFD700);
							drawWrappedLines(context, Text.literal("§b• " + hubKeys.modKey() + "+" + hubKeys.attackShort() + " container: §7Filter / Drain chests."), wsX + 2, nextY + 3,
									wsW - 4, 0x55FFFF);
						}
					} else {
						int totalPages = Math.max(1, (zones.size() + BARRIER_PAGE_SIZE - 1) / BARRIER_PAGE_SIZE);
						String summary = "§6Z:§f" + zones.size() + " §8| §eN:§f" + pendingCount + " §8| §c🔒§f" + lockedCount + " §6📥§f" + takeOnlyCount + " §b⚙§f" + filteredCount + " §7(" + (this.barrierPage + 1) + "/" + totalPages + ")";
						net.minecraft.text.OrderedText clippedSummary = net.minecraft.util.Language.getInstance().reorder(
								this.textRenderer.trimToWidth(Text.literal(summary), topRowMaxW));
						context.drawTextWithShadow(this.textRenderer, clippedSummary, wsX + 2, startY + 107, 0xFFA500);
					}
				}
			} else if (this.selectedMode == CommandMode.DESIGN) {
				int nextY = drawWrappedLines(context,
						Text.literal("§7Capture exact block structures into reusable custom blueprints."), wsX + 2, startY + 89, wsW - 4,
						0xAAAAAA);
				BlockPos p1 = ClientDesignCaptureTracker.getPos1();
				BlockPos p2 = ClientDesignCaptureTracker.getPos2();
				String p1Str = p1 != null ? ("[" + p1.getX() + ", " + p1.getY() + ", " + p1.getZ() + "]") : "Not Set";
				String p2Str = p2 != null ? ("[" + p2.getX() + ", " + p2.getY() + ", " + p2.getZ() + "]") : "Not Set";
				nextY = drawWrappedLines(context, Text.literal("§7Pos1: §f" + p1Str), wsX + 2, nextY + 6, wsW - 4, 0xFFFFFF);
				nextY = drawWrappedLines(context, Text.literal("§7Pos2: §f" + p2Str), wsX + 2, nextY + 2, wsW - 4, 0xFFFFFF);
				if (p1 != null && p2 != null) {
					int sx = Math.abs(p1.getX() - p2.getX()) + 1;
					int sy = Math.abs(p1.getY() - p2.getY()) + 1;
					int sz = Math.abs(p1.getZ() - p2.getZ()) + 1;
					nextY = drawWrappedLines(context, Text.literal("§dBounds: §f" + sx + "x" + sy + "x" + sz), wsX + 2, nextY + 6,
							wsW - 4, 0xFF55FF);
					drawWrappedLines(context, Text.literal("§a✔ Click [✦ Capture Blueprint] below to name and save."), wsX + 2,
							nextY + 4, wsW - 4, 0x55FF55);
				} else {
					drawWrappedLines(context,
							Text.literal("§7" + hubKeys.attackFull() + " 2 opposite corners in-world, then " + hubKeys.useFull() + " or click [✦ Capture Blueprint]."),
							wsX + 2, nextY + 6, wsW - 4, 0xAAAAAA);
				}
			} else if (this.selectedMode == CommandMode.MINE) {
				int nextY = drawWrappedLines(context, Text.literal("§7Excavate a custom 3D quarry boundary with owned thralls."),
						wsX + 2, startY + 89, wsW - 4, 0xAAAAAA);
				BlockPos p1 = ClientMiningCaptureTracker.getPos1();
				BlockPos p2 = ClientMiningCaptureTracker.getPos2();
				String p1Str = p1 != null ? ("[" + p1.getX() + ", " + p1.getY() + ", " + p1.getZ() + "]") : "Not Set";
				String p2Str = p2 != null ? ("[" + p2.getX() + ", " + p2.getY() + ", " + p2.getZ() + "]") : "Not Set";
				nextY = drawWrappedLines(context, Text.literal("§7Pos1: §f" + p1Str), wsX + 2, nextY + 6, wsW - 4, 0xFFFFFF);
				nextY = drawWrappedLines(context, Text.literal("§7Pos2: §f" + p2Str), wsX + 2, nextY + 2, wsW - 4, 0xFFFFFF);
				if (p1 != null && p2 != null) {
					int sx = Math.abs(p1.getX() - p2.getX()) + 1;
					int sy = Math.abs(p1.getY() - p2.getY()) + 1;
					int sz = Math.abs(p1.getZ() - p2.getZ()) + 1;
					long vol = (long) sx * sy * sz;
					nextY = drawWrappedLines(context,
							Text.literal("§eQuarry: §f" + sx + "x" + sy + "x" + sz + " §8(§e" + vol + " blocks§8)"), wsX + 2, nextY + 6,
							wsW - 4, 0xFFFF55);
					drawWrappedLines(context, Text.literal("§a✔ Click [⛏ Confirm Area] below to inspect & mine."), wsX + 2, nextY + 4,
							wsW - 4, 0x55FF55);
				} else {
					drawWrappedLines(context,
							Text.literal("§7" + hubKeys.attackFull() + " 2 corners in-world, then " + hubKeys.useFull() + " or click [⛏ Confirm Area]."), wsX + 2, nextY + 6,
							wsW - 4, 0xAAAAAA);
				}
			} else if (this.selectedMode == CommandMode.PATHWAY) {
				drawWrappedLines(context,
						Text.literal("§7Arm a route, " + hubKeys.attackShort() + " blocks to plot/move/splice, " + hubKeys.useShort() + " Point to remove or Seal (≥2)."), wsX + 2,
						startY + 196, wsW - 4, 0xAAAAAA);
			} else if (this.selectedMode == CommandMode.DEFAULT) {
				int nextY = drawWrappedLines(context, Text.literal("§fDefault Minecraft Interactions"), wsX + 2, startY + 90,
						wsW - 4, 0xFFFFFF);
				nextY = drawWrappedLines(context, Text.literal("§7• Scepter will not intercept clicks or block interactions."),
						wsX + 2, nextY + 6, wsW - 4, 0xAAAAAA);
				nextY = drawWrappedLines(context, Text.literal("§7• Open doors, chests, and engage mobs normally."), wsX + 2,
						nextY + 4, wsW - 4, 0xAAAAAA);
				drawWrappedLines(context, Text.literal("§e• Press [" + hubKeys.hub() + "] or " + hubKeys.sneak() + " + " + hubKeys.useFull() + " in air to reopen Command Hub."),
						wsX + 2, nextY + 6, wsW - 4, 0xFFFF55);
			} else {
				String roleLabelSuffix = this.selectedRole != null
						? " " + this.selectedRole.getFormattedName() + " §8(Rally Transform)"
						: " §7[None]";
				context.drawTextWithShadow(this.textRenderer, Text.literal("§eMass Role Archetype:" + roleLabelSuffix), wsX + 2,
						startY + 87, 0xFFD700);

				if (this.selectedRole != null) {
					int selectedRoleIndex = this.selectedRole.ordinal();
					MinionRole[] roles = MinionRole.values();
					if (selectedRoleIndex >= 0 && selectedRoleIndex < roles.length) {
						int indX = startX + 178 + selectedRoleIndex * 61;
						Integer colorVal = this.selectedRole.getFormatting().getColorValue();
						int barColor = colorVal != null ? (0xFF000000 | colorVal) : 0xFFFFD700;
						context.fill(indX, startY + 120, indX + 58, startY + 122, barColor);
					}
				}

				context.fill(wsX + 2, startY + 127, wsX + wsW - 2, startY + 128, 0xFF2B3B4B);
				if (this.selectedMode == CommandMode.FOLLOW) {
					int nextY = drawWrappedLines(context, Text.literal("§aFollow & Escort Directive"), wsX + 2, startY + 134, wsW - 4,
							0x55FF55);
					nextY = drawWrappedLines(context,
							Text.literal("§7• Thralls in your active channel rally and fight alongside you."), wsX + 2, nextY + 4, wsW - 4,
							0xAAAAAA);
					drawWrappedLines(context,
							Text.literal("§7• Choose a Mass Role above or adjust the top-right §c⚔ Targets§7 filter, then click Execute."), wsX + 2,
							nextY + 4, wsW - 4, 0xAAAAAA);
				} else if (this.selectedMode == CommandMode.STAY) {
					int nextY = drawWrappedLines(context, Text.literal("§eStationary Guard Directive"), wsX + 2, startY + 134, wsW - 4,
							0xFFFF55);
					nextY = drawWrappedLines(context,
							Text.literal("§7• Selected thralls hold position and guard their immediate perimeter."), wsX + 2, nextY + 4,
							wsW - 4, 0xAAAAAA);
					drawWrappedLines(context,
							Text.literal("§7• Assign Warrior, Sentinel, Builder, or Auto roles before clicking Execute."), wsX + 2,
							nextY + 4, wsW - 4, 0xAAAAAA);
				} else {
					int nextY = drawWrappedLines(context, Text.literal("§dEnthralment Recruitment"), wsX + 2, startY + 134, wsW - 4,
							0xFF55FF);
					nextY = drawWrappedLines(context,
							Text.literal("§7• " + hubKeys.useFull() + " any living non-boss mob in-world to enthrall it."), wsX + 2, nextY + 4,
							wsW - 4, 0xAAAAAA);
					drawWrappedLines(context, Text.literal("§7• Assign an initial Mass Role above before recruiting new thralls."),
							wsX + 2, nextY + 4, wsW - 4, 0xAAAAAA);
				}
			}
		} finally {
			context.disableScissor();
		}
	}

	private int drawWrappedLines(DrawContext context, Text text, int x, int y, int maxWidth, int color) {
		List<net.minecraft.text.OrderedText> lines = this.textRenderer.wrapLines(text, maxWidth);
		int currentY = y;
		for (net.minecraft.text.OrderedText line : lines) {
			context.drawTextWithShadow(this.textRenderer, line, x, currentY, color);
			currentY += this.textRenderer.fontHeight + 1;
		}
		return currentY;
	}

	private int drawWrappedCenteredLines(DrawContext context, Text text, int centerX, int y, int maxWidth, int color) {
		List<net.minecraft.text.OrderedText> lines = this.textRenderer.wrapLines(text, maxWidth);
		int currentY = y;
		for (net.minecraft.text.OrderedText line : lines) {
			int w = this.textRenderer.getWidth(line);
			context.drawTextWithShadow(this.textRenderer, line, centerX - w / 2, currentY, color);
			currentY += this.textRenderer.fontHeight + 1;
		}
		return currentY;
	}

	private void renderModeDescription(DrawContext context, int startX, int startY) {
		int cardX = startX + 14;
		int cardY = startY + 172;
		int cardW = 150;
		int cardH = 82;

		context.fill(cardX, cardY, cardX + cardW, cardY + cardH, 0x880D151D);
		context.drawBorder(cardX, cardY, cardW, cardH, 0xFF3A4E63);

		String modeDesc = switch (this.selectedMode) {
			case FOLLOW -> "§aMinions actively follow & guard master.";
			case STAY -> "§eMinions hold positions & guard zone.";
			case MINE -> "§6Minions harvest ores & break blocks.";
			case BUILD -> "§bMinions construct selected blueprint.";
			case DESIGN -> "§7Capture spatial volume.";
			case RECRUIT -> "§dEnthrall living mobs into thralls.";
			case PATHWAY -> "§3Define & patrol waypoint routes.";
			case DEFAULT -> "§7Neutral standby mode. Scepter will not intercept interactions.";
		};

		boolean hasBottomControls = (this.selectedMode == CommandMode.BUILD || this.selectedMode == CommandMode.DESIGN
				|| this.selectedMode == CommandMode.MINE);
		float scale = 0.85F;
		int availableWidth = (int) ((cardW - 10) / scale);

		context.enableScissor(cardX + 1, cardY + 1, cardX + cardW - 1, cardY + cardH - 1);
		context.getMatrices().push();
		try {
			context.getMatrices().translate(cardX + 5, cardY + 5, 0);

			Text headerText = Text.literal(
					"§fMode: " + this.selectedMode.getFormattedName() + " §8[" + this.selectedSquad.getFormattedName() + "§8]");
			if (hasBottomControls) {
				if (this.selectedMode == CommandMode.BUILD) {
					if (this.selectedBuildingMode == BuildingMode.AREA) {
						headerText = Text.literal("§3BUILD AREA §8| §fVolumetric Fill");
					} else if (this.selectedBuildingMode == BuildingMode.BARRIER) {
						int count = com.example.client.renderer.ClientBarrierTracker.getPendingNodeCount();
						headerText = Text.literal("§6BARRIER §8| §f" + count + " Pending Nodes");
					} else if (this.selectedBlueprintId == null || this.selectedBlueprintId.isBlank()) {
						headerText = Text.literal("§bBUILD §8| §7No Blueprint Selected");
					} else if (isCreativeMode()) {
						StructureBlueprint activeBp = BlueprintRegistry.get(this.selectedBlueprintId).orElse(null);
						int blockCount = activeBp != null ? activeBp.getBlockCount() : 0;
						headerText = blockCount > 0
								? Text.literal("§bBUILD §8| §a∞ Creative Ready §7(" + blockCount + "b)")
								: Text.literal("§bBUILD §8| §b∞ Creative Mode");
					} else {
						SyncResourceEstimationPayload est = ClientResourceEstimatorTracker.getEstimation(this.selectedBlueprintId);
						if (est != null && est.totalBlocks() > 0) {
							int pct = est.getReadinessPercentage();
							String color = pct >= 100 ? "§a" : (pct >= 50 ? "§6" : "§c");
							headerText = Text
									.literal("§bBUILD §8| " + color + pct + "% Ready §7(" + est.totalAvailable() + "/" + est.totalBlocks() + "b)");
						}
					}
				} else if (this.selectedMode == CommandMode.DESIGN) {
					headerText = Text.literal("§dDESIGN §8| §fVolume Capture");
				} else if (this.selectedMode == CommandMode.MINE) {
					headerText = Text.literal("§eMINE §8| §fArea Quarry");
				}
			}

			int rawWidth = this.textRenderer.getWidth(headerText);
			int maxBoxWidth = cardW - 10;
			float fittedScale = (rawWidth * scale > maxBoxWidth) ? ((float) maxBoxWidth / (float) rawWidth) : scale;
			context.getMatrices().push();
			context.getMatrices().scale(fittedScale, fittedScale, 1.0F);
			context.drawTextWithShadow(this.textRenderer, headerText, 0, 0, 0xFFFFFF);
			context.getMatrices().pop();

			context.getMatrices().scale(scale, scale, 1.0F);
			List<net.minecraft.text.OrderedText> lines = this.textRenderer.wrapLines(Text.literal(modeDesc), availableWidth);
			int lineY = 14;
			for (net.minecraft.text.OrderedText line : lines) {
				context.drawTextWithShadow(this.textRenderer, line, 0, lineY, 0xCCCCCC);
				lineY += this.textRenderer.fontHeight + 2;
			}
		} finally {
			context.getMatrices().pop();
			context.disableScissor();
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (this.shiftHeldOnOpen && !isShiftOrSneakDown()) {
			this.shiftHeldOnOpen = false;
		}
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (this.pendingConfirmation != ConfirmationType.NONE) {
			if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
				cancelConfirmation();
				return true;
			}
			return true;
		}

		if (isShiftOrSneakKey(keyCode, scanCode)) {
			if (this.shiftHeldOnOpen) {
				return true;
			}
			this.close();
			return true;
		}

		if (isCommandHubKey(keyCode, scanCode) || isInventoryKey(keyCode, scanCode)) {
			this.close();
			return true;
		}

		if (keyCode == GLFW.GLFW_KEY_G && Screen.hasControlDown()) {
			toggleActiveBuildGridFromGui();
			return true;
		}

		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	private static Text getActiveBuildGridButtonText() {
		boolean visible = com.example.client.renderer.ClientBlueprintGridConfig.isShowActiveBuildGrid();
		return Text.literal(visible ? "§b▦ Grid: §aON" : "§8▦ Grid: §cOFF");
	}

	private static Tooltip getActiveBuildGridTooltip() {
		boolean visible = com.example.client.renderer.ClientBlueprintGridConfig.isShowActiveBuildGrid();
		String shortcut = MinecraftClient.IS_SYSTEM_MAC ? "Cmd + G" : "Ctrl + G";
		return Tooltip.of(Text.literal(
				"§b▦ Active Build & Mine Grid: " + (visible ? "§aON" : "§cOFF") + "\n" +
						"§7Toggles the 3D hologram & ghost grid boxes for all\n" +
						"§7active Blueprint, Area Build, and Mining jobs.\n" +
						"§8Placement previews & pulsing red missing cells stay visible.\n" +
						"§eShortcut: §f" + shortcut));
	}

	private void toggleActiveBuildGridFromGui() {
		boolean visible = com.example.client.renderer.ClientBlueprintGridConfig.toggleShowActiveBuildGrid(
				this.client != null && this.client.runDirectory != null ? this.client.runDirectory.toPath() : null);
		if (this.activeBuildGridBtn != null) {
			this.activeBuildGridBtn.setMessage(getActiveBuildGridButtonText());
			this.activeBuildGridBtn.setTooltip(getActiveBuildGridTooltip());
		}
		if (this.client != null && this.client.player != null) {
			this.client.player.playSound(net.minecraft.sound.SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 0.6F,
					visible ? 1.3F : 0.85F);
		}
	}

	@Override
	public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
		if (isShiftOrSneakKey(keyCode, scanCode) || !isShiftOrSneakDown()) {
			this.shiftHeldOnOpen = false;
		}
		return super.keyReleased(keyCode, scanCode, modifiers);
	}

	@Override
	public void close() {
		this.closed = true;
		syncToServer(false);
		if (this.client != null) {
			super.close();
		}
	}

	public boolean isShiftOrSneakDown() {
		try {
			MinecraftClient mc = this.client != null ? this.client : MinecraftClient.getInstance();
			if (mc != null && mc.getWindow() != null) {
				long handle = mc.getWindow().getHandle();
				if (handle != 0L) {
					if (InputUtil.isKeyPressed(handle, GLFW.GLFW_KEY_LEFT_SHIFT)
							|| InputUtil.isKeyPressed(handle, GLFW.GLFW_KEY_RIGHT_SHIFT)) {
						return true;
					}
					if (mc.options != null && mc.options.sneakKey != null) {
						InputUtil.Key boundKey = KeyBindingHelper.getBoundKeyOf(mc.options.sneakKey);
						if (boundKey != null && boundKey.getCategory() == InputUtil.Type.KEYSYM) {
							int code = boundKey.getCode();
							if (code > 0 && InputUtil.isKeyPressed(handle, code)) {
								return true;
							}
						}
					}
				}
			}
		} catch (Throwable ignored) {
		}
		return false;
	}

	public boolean isShiftOrSneakKey(int keyCode, int scanCode) {
		if (keyCode == GLFW.GLFW_KEY_LEFT_SHIFT || keyCode == GLFW.GLFW_KEY_RIGHT_SHIFT) {
			return true;
		}
		try {
			MinecraftClient mc = this.client != null ? this.client : MinecraftClient.getInstance();
			if (mc != null && mc.options != null && mc.options.sneakKey != null
					&& mc.options.sneakKey.matchesKey(keyCode, scanCode)) {
				return true;
			}
		} catch (Throwable ignored) {
		}
		return false;
	}

	public boolean isCommandHubKey(int keyCode, int scanCode) {
		try {
			if (ExampleModClient.commandHubKey != null && ExampleModClient.commandHubKey.matchesKey(keyCode, scanCode)) {
				return true;
			}
		} catch (Throwable ignored) {
		}
		return keyCode == GLFW.GLFW_KEY_V;
	}

	public boolean isInventoryKey(int keyCode, int scanCode) {
		try {
			MinecraftClient mc = this.client != null ? this.client : MinecraftClient.getInstance();
			if (mc != null && mc.options != null && mc.options.inventoryKey != null
					&& mc.options.inventoryKey.matchesKey(keyCode, scanCode)) {
				return true;
			}
		} catch (Throwable ignored) {
		}
		return keyCode == GLFW.GLFW_KEY_E;
	}

	public boolean isShiftHeldOnOpen() {
		return this.shiftHeldOnOpen;
	}

	public void setShiftHeldOnOpen(boolean shiftHeldOnOpen) {
		this.shiftHeldOnOpen = shiftHeldOnOpen;
		this.initializedOpenState = true;
	}

	public boolean isClosed() {
		return this.closed;
	}

	public void setClosed(boolean closed) {
		this.closed = closed;
	}

	public boolean isInitializedOpenState() {
		return this.initializedOpenState;
	}

	public void setInitializedOpenState(boolean initializedOpenState) {
		this.initializedOpenState = initializedOpenState;
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}