package com.example.client.renderer;

import com.example.blueprint.BlockJoiningHelper;
import com.example.blueprint.BlockOrientationHelper;
import com.example.blueprint.BlueprintBlock;
import com.example.blueprint.BlueprintRegistry;
import com.example.blueprint.StructureBlueprint;
import com.example.client.camera.TacticalBuildCameraController;
import com.example.component.BuildingMode;
import com.example.component.CommandMode;
import com.example.component.MiningMode;
import com.example.item.ModItems;
import com.example.item.custom.CommandScepterItem;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.block.AnvilBlock;
import net.minecraft.block.BedBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CampfireBlock;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.EndRodBlock;
import net.minecraft.block.FenceBlock;
import net.minecraft.block.FenceGateBlock;
import net.minecraft.block.LanternBlock;
import net.minecraft.block.PaneBlock;
import net.minecraft.block.RedstoneLampBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.StainedGlassBlock;
import net.minecraft.block.StairsBlock;
import net.minecraft.block.TintedGlassBlock;
import net.minecraft.block.TorchBlock;
import net.minecraft.block.WallBlock;
import net.minecraft.block.WallTorchBlock;
import net.minecraft.block.enums.BlockHalf;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.block.enums.StairShape;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.state.property.Properties;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.EmptyBlockView;

/**
 * Client-side holographic 3D wireframe preview renderer for architectural blueprints and DESIGN mode spatial capture.
 * Features semantic color-coded ghost block outlines:
 * - 🚪 Doors & Entrances: Bright Emerald Green 2-block portal box.
 * - 🏮 Lighting: Warm Amber Gold.
 * - 📦 Containers, Beds & Workstations: Arcane Purple.
 * - 🧱 Structural Walls & Pillars: Neon Cyan Blue.
 * - 🏠 Roofing & Stairs: Soft Ice Blue (with outer blue cell box and bright yellow inner slab/stair/partial covering shapes in BUILD mode).
 * - 📐 In-World DESIGN Mode: Holographic spatial bounding volume with Pos1/Pos2 corner markers and live vertex guides.
 */
public class BlueprintHologramRenderer {

	private static final double MAX_PREVIEW_REACH = 24.0D;
	private static final double MAX_MISSING_INSPECT_DISTANCE = 96.0D;
	private static final long BUILD_AREA_OUTER_CAGE_MAX_VOLUME = 8192L;
	private static final long BUILD_AREA_SHAPE_DETAIL_MAX_VOLUME = 16384L;
	private static final long GHOST_GRID_FULL_CELL_MAX_VOLUME = 8192L;
	private static final int MAX_DRAW_BOXES_PER_SECTOR = 512;
	private static final double MAX_GHOST_CELL_RENDER_DISTANCE_SQ = 80.0D * 80.0D;
	private static final long SECTOR_CACHE_REFRESH_TICKS = 15L;
	private static final int MAX_SECTOR_CACHE_ENTRIES = 1024;
	private static final int MAX_COVERING_CACHE_ENTRIES = 8192;
	private static final Map<BlockState, List<Box>> BLUEPRINT_SHAPE_CACHE = new ConcurrentHashMap<>();
	private static final Map<BlockState, List<Box>> AREA_SHAPE_CACHE = new ConcurrentHashMap<>();
	private static final Map<String, CachedMiningSector> MINING_SECTOR_CACHE = new ConcurrentHashMap<>();
	private static final Map<String, CachedBuildSector> BUILD_SECTOR_CACHE = new ConcurrentHashMap<>();

	private record CachedMiningCell(int x, int y, int z, float r, float g, float b, float a) {}
	private record CachedMiningSector(long expiryTick, List<CachedMiningCell> cells) {}
	private record CachedBuildBox(double x1, double y1, double z1, double x2, double y2, double z2, float r, float g, float b, float a, boolean missing, int cellX, int cellY, int cellZ) {}
	private record CachedBuildSector(long expiryTick, List<CachedBuildBox> boxes) {}

	/** Clears cached client mining & build hologram sector wireframes (e.g. on disconnect, session, or filter change). */
	public static void invalidateSectorCaches() {
		MINING_SECTOR_CACHE.clear();
		BUILD_SECTOR_CACHE.clear();
	}

	public static void register() {
		WorldRenderEvents.AFTER_TRANSLUCENT.register(BlueprintHologramRenderer::render);
	}

	public static void render(WorldRenderContext context) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client == null || client.world == null || client.player == null) {
			return;
		}

		MatrixStack matrices = context.matrixStack();
		Camera camera = context.camera();
		if (matrices == null || camera == null) {
			return;
		}

		Collection<ClientConstructionTracker.ActiveSessionClientData> activeSessions = ClientConstructionTracker.getActiveSessions();

		ClientPlayerEntity player = client.player;
		ItemStack scepterStack = null;
		if (player.getMainHandStack().isOf(ModItems.COMMAND_SCEPTER)) {
			scepterStack = player.getMainHandStack();
		} else if (player.getOffHandStack().isOf(ModItems.COMMAND_SCEPTER)) {
			scepterStack = player.getOffHandStack();
		}

		boolean showPreview = false;
		boolean isStagedPreview = false;
		BlockPos previewAnchorPos = null;
		StructureBlueprint previewBlueprint = null;
		boolean isMineMode = scepterStack != null && CommandScepterItem.getMode(scepterStack) == CommandMode.MINE;
		boolean isBuildMode = scepterStack != null && CommandScepterItem.getMode(scepterStack) == CommandMode.BUILD;
		boolean isDesignMode = scepterStack != null && CommandScepterItem.getMode(scepterStack) == CommandMode.DESIGN;
		MiningMode miningMode = scepterStack != null ? CommandScepterItem.getMiningMode(scepterStack) : MiningMode.AREA;
		boolean isMineAreaMode = isMineMode && miningMode == MiningMode.AREA;
		boolean isMineDirectMode = isMineMode && miningMode == MiningMode.DIRECT;
		BuildingMode buildingMode = scepterStack != null ? CommandScepterItem.getBuildingMode(scepterStack) : BuildingMode.BLUEPRINT;
		boolean isBuildBlueprintMode = isBuildMode && buildingMode == BuildingMode.BLUEPRINT;
		boolean isBuildAreaMode = isBuildMode && buildingMode == BuildingMode.AREA;

		if (isBuildBlueprintMode && ClientStagedBlueprintTracker.isActiveForPlayer(player)) {
			BlockPos stagedPos = ClientStagedBlueprintTracker.getEffectiveAnchorPos();
			String stagedBpId = ClientStagedBlueprintTracker.getStagedBlueprintId();
			StructureBlueprint bp = BlueprintRegistry.get(stagedBpId).orElse(null);
			if (stagedPos != null && bp != null && bp.getBlockCount() > 0) {
				previewAnchorPos = stagedPos;
				previewBlueprint = bp.rotate(CommandScepterItem.getRotation(scepterStack));
				showPreview = true;
				isStagedPreview = true;
			}
		} else if (isBuildBlueprintMode || isMineDirectMode) {
			BlockHitResult hitResult = TacticalBuildCameraController.getCameraTargetedBlock(client, 96.0F);
			if (hitResult == null || hitResult.getType() != HitResult.Type.BLOCK) {
				if (client.crosshairTarget instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) {
					hitResult = bhr;
				}
			}

			if (hitResult != null && hitResult.getType() == HitResult.Type.BLOCK) {
				BlockPos clickedPos = hitResult.getBlockPos();
				Direction side = hitResult.getSide();
				String blueprintId = CommandScepterItem.getBlueprintId(scepterStack);
				StructureBlueprint bp = BlueprintRegistry.get(blueprintId).orElse(null);

				if (bp != null && bp.getBlockCount() > 0) {
					previewBlueprint = bp.rotate(CommandScepterItem.getRotation(scepterStack));
					showPreview = true;
				}
				if (isMineDirectMode) {
					previewAnchorPos = clickedPos;
				} else {
					previewAnchorPos = BlockJoiningHelper.resolveBlueprintAnchorClickPos(client.world, clickedPos, side, previewBlueprint);
				}
			}
		}

		BlockPos p1 = ClientDesignCaptureTracker.getPos1();
		BlockPos p2 = ClientDesignCaptureTracker.getPos2();
		boolean hasDesignHologram = isDesignMode && (p1 != null || p2 != null);

		BlockHitResult designTargetHit = null;
		if (isDesignMode && p1 != null && p2 == null) {
			BlockHitResult hit = TacticalBuildCameraController.getCameraTargetedBlock(client, 96.0F);
			if (hit == null || hit.getType() != HitResult.Type.BLOCK) {
				if (client.crosshairTarget instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) {
					hit = bhr;
				}
			}
			if (hit != null && hit.getType() == HitResult.Type.BLOCK) {
				designTargetHit = hit;
			}
		}

		BlockPos mineP1 = ClientMiningCaptureTracker.getPos1();
		BlockPos mineP2 = ClientMiningCaptureTracker.getPos2();
		boolean hasMiningHologram = isMineAreaMode && (mineP1 != null || mineP2 != null);

		BlockHitResult miningTargetHit = null;
		if (isMineAreaMode && mineP1 != null && mineP2 == null) {
			BlockHitResult hit = TacticalBuildCameraController.getCameraTargetedBlock(client, 96.0F);
			if (hit == null || hit.getType() != HitResult.Type.BLOCK) {
				if (client.crosshairTarget instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) {
					hit = bhr;
				}
			}
			if (hit != null && hit.getType() == HitResult.Type.BLOCK) {
				miningTargetHit = hit;
			}
		}

		BlockPos buildP1 = ClientBuildCaptureTracker.getPos1();
		BlockPos buildP2 = ClientBuildCaptureTracker.getPos2();
		boolean hasBuildHologram = isBuildAreaMode && (buildP1 != null || buildP2 != null);

		BlockHitResult buildTargetHit = null;
		if (isBuildAreaMode && buildP1 != null && buildP2 == null) {
			BlockHitResult hit = TacticalBuildCameraController.getCameraTargetedBlock(client, 96.0F);
			if (hit == null || hit.getType() != HitResult.Type.BLOCK) {
				if (client.crosshairTarget instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) {
					hit = bhr;
				}
			}
			if (hit != null && hit.getType() == HitResult.Type.BLOCK) {
				buildTargetHit = hit;
			}
		}

		if (activeSessions.isEmpty() && !showPreview && !hasDesignHologram && !hasMiningHologram && !hasBuildHologram) {
			ClientConstructionTracker.setTargetedMissingBlock(null);
			return;
		}

		ClientConstructionTracker.TargetedMissingBlock targetedMissing = resolveTargetedMissingBlock(client, camera, activeSessions);
		ClientConstructionTracker.setTargetedMissingBlock(targetedMissing);

		Vec3d cameraPos = camera.getPos();
		VertexConsumerProvider consumers = context.consumers();
		if (consumers == null) {
			consumers = client.getBufferBuilders().getEntityVertexConsumers();
		}
		VertexConsumer buffer = consumers.getBuffer(RenderLayer.getLines());

		matrices.push();
		matrices.translate(-cameraPos.x, -cameraPos.y, -cameraPos.z);

		// 1. In-world active construction sessions
		ClientBlueprintGridConfig.ensureLoaded(client.runDirectory != null ? client.runDirectory.toPath() : null);
		boolean showActiveBlueprintGrid = ClientBlueprintGridConfig.isShowActiveBuildGrid();
		for (ClientConstructionTracker.ActiveSessionClientData sessionData : activeSessions) {
			ClientConstructionTracker.MissingSessionData missingData = ClientConstructionTracker.getMissingData(sessionData.sessionId());
			boolean hasMissing = !sessionData.isDismantle() && missingData != null && missingData.hasAnyMissing();
			BlockPos targetedPosForSession = (targetedMissing != null && sessionData.sessionId().equals(targetedMissing.sessionId()))
				? targetedMissing.pos()
				: null;

			StructureBlueprint bp = BlueprintRegistry.get(sessionData.blueprintId()).orElse(null);
			if (bp != null && bp.getBlockCount() > 0) {
				StructureBlueprint rotatedBp = bp.rotate(sessionData.rotation());
				if (sessionData.isDismantle()) {
					if (showActiveBlueprintGrid) {
						renderStructureHologram(matrices, buffer, sessionData.anchorPos(), rotatedBp, 1.0F, 0.35F, 0.10F, 0.85F, true, client.world, true, true, null, null);
					}
				} else if (showActiveBlueprintGrid) {
					renderStructureHologram(matrices, buffer, sessionData.anchorPos(), rotatedBp, 0.0F, 0.85F, 1.0F, 0.85F, true, client.world, false, true, missingData, targetedPosForSession);
				} else if (hasMissing) {
					renderStructureHologram(matrices, buffer, sessionData.anchorPos(), rotatedBp, 0.0F, 0.85F, 1.0F, 0.85F, true, client.world, false, false, missingData, targetedPosForSession);
				}
			} else if (sessionData.isDismantle() && sessionData.sizeX() > 0 && sessionData.sizeY() > 0 && sessionData.sizeZ() > 0
					&& (sessionData.blueprintId() == null || !sessionData.blueprintId().startsWith("blueprint_interior_clear_"))) {
				// Persistent fiery quarry wireframe outline & ghost grid for active area mining sessions
				if (showActiveBlueprintGrid) {
					int minX = sessionData.anchorPos().getX();
					int minY = sessionData.anchorPos().getY();
					int minZ = sessionData.anchorPos().getZ();
					int maxX = minX + sessionData.sizeX() - 1;
					int maxY = minY + sessionData.sizeY() - 1;
					int maxZ = minZ + sessionData.sizeZ() - 1;
					Box quarryBox = new Box(minX, minY, minZ, maxX + 1.0D, maxY + 1.0D, maxZ + 1.0D);
					renderMiningBoundingBox(matrices, buffer, quarryBox, 1.0F, 0.45F, 0.05F, 0.85F, sessionData.anchorPos(), new BlockPos(maxX, maxY, maxZ));
					renderMiningGhostGrid(matrices, buffer, client.world, minX, minY, minZ, maxX, maxY, maxZ, 1.0F, sessionData.curatedBlockIds());
				}
			} else if (!sessionData.isDismantle() && sessionData.sizeX() > 0 && sessionData.sizeY() > 0 && sessionData.sizeZ() > 0) {
				// Persistent cyan/aqua wireframe & ghost grid for active area construction sessions
				StructureBlueprint areaBp = ClientConstructionTracker.getAreaBlueprint(sessionData.sessionId());
				if (areaBp != null && areaBp.getBlockCount() > 0) {
					if (showActiveBlueprintGrid) {
						boolean onlySurfaceBlocks = isAllSurfaceRestrictedBlueprint(areaBp);
						if (!onlySurfaceBlocks) {
							int minX = sessionData.anchorPos().getX();
							int minY = sessionData.anchorPos().getY();
							int minZ = sessionData.anchorPos().getZ();
							int maxX = minX + sessionData.sizeX() - 1;
							int maxY = minY + sessionData.sizeY() - 1;
							int maxZ = minZ + sessionData.sizeZ() - 1;
							Box buildBox = new Box(minX, minY, minZ, maxX + 1.0D, maxY + 1.0D, maxZ + 1.0D);
							renderBuildBoundingBox(matrices, buffer, buildBox, 0.0F, 0.85F, 1.0F, 0.85F, sessionData.anchorPos(), new BlockPos(maxX, maxY, maxZ));
						}
						renderStructureHologram(matrices, buffer, sessionData.anchorPos(), areaBp, 0.0F, 0.85F, 1.0F, 0.85F, true, client.world, false, true, missingData, targetedPosForSession);
					} else if (hasMissing) {
						renderStructureHologram(matrices, buffer, sessionData.anchorPos(), areaBp, 0.0F, 0.85F, 1.0F, 0.85F, true, client.world, false, false, missingData, targetedPosForSession);
					}
				} else if (showActiveBlueprintGrid) {
					int minX = sessionData.anchorPos().getX();
					int minY = sessionData.anchorPos().getY();
					int minZ = sessionData.anchorPos().getZ();
					int maxX = minX + sessionData.sizeX() - 1;
					int maxY = minY + sessionData.sizeY() - 1;
					int maxZ = minZ + sessionData.sizeZ() - 1;
					Box buildBox = new Box(minX, minY, minZ, maxX + 1.0D, maxY + 1.0D, maxZ + 1.0D);
					renderBuildBoundingBox(matrices, buffer, buildBox, 0.0F, 0.85F, 1.0F, 0.85F, sessionData.anchorPos(), new BlockPos(maxX, maxY, maxZ));
					renderBuildGhostGrid(matrices, buffer, client.world, minX, minY, minZ, maxX, maxY, maxZ, 1.0F, null, true, missingData, targetedPosForSession);
				} else if (hasMissing) {
					int minX = sessionData.anchorPos().getX();
					int minY = sessionData.anchorPos().getY();
					int minZ = sessionData.anchorPos().getZ();
					int maxX = minX + sessionData.sizeX() - 1;
					int maxY = minY + sessionData.sizeY() - 1;
					int maxZ = minZ + sessionData.sizeZ() - 1;
					renderBuildGhostGrid(matrices, buffer, client.world, minX, minY, minZ, maxX, maxY, maxZ, 1.0F, null, false, missingData, targetedPosForSession);
				}
			}
		}

		// 2. Crosshair / Staged placement preview (BUILD & MINE)
		if (showPreview && previewAnchorPos != null && previewBlueprint != null) {
			if (isMineMode) {
				renderStructureHologram(matrices, buffer, previewAnchorPos, previewBlueprint, 1.0F, 0.35F, 0.10F, 0.90F, true, client.world, true);
			} else if (isStagedPreview) {
				// Distinct gold wireframe for locked/staged blueprint awaiting arrow nudge + confirm click
				renderStructureHologram(matrices, buffer, previewAnchorPos, previewBlueprint, 1.0F, 0.82F, 0.15F, 0.95F, true, client.world, false);
				WorldRenderer.drawBox(matrices, buffer, new Box(previewAnchorPos).expand(0.015D), 1.0F, 0.85F, 0.20F, 1.0F);
			} else {
				renderStructureHologram(matrices, buffer, previewAnchorPos, previewBlueprint, 0.0F, 0.85F, 1.0F, 0.90F, true, client.world, false);
				WorldRenderer.drawBox(matrices, buffer, new Box(previewAnchorPos).expand(0.015D), 0.20F, 1.0F, 1.0F, 0.95F);
			}
		}

		// 3. DESIGN Mode In-World Spatial Capture Hologram
		if (isDesignMode) {
			if (ClientDesignCaptureTracker.hasCompleteSelection()) {
				Box designBox = ClientDesignCaptureTracker.getBox();
				if (designBox != null) {
					renderDesignBoundingBox(matrices, buffer, designBox, 0.95F, 0.35F, 1.0F, 0.85F, p1, p2);
					int minX = Math.min(p1.getX(), p2.getX());
					int minY = Math.min(p1.getY(), p2.getY());
					int minZ = Math.min(p1.getZ(), p2.getZ());
					int maxX = Math.max(p1.getX(), p2.getX());
					int maxY = Math.max(p1.getY(), p2.getY());
					int maxZ = Math.max(p1.getZ(), p2.getZ());
					renderDesignGhostGrid(matrices, buffer, client.world, minX, minY, minZ, maxX, maxY, maxZ, 1.0F);
				}
			} else if (p1 != null) {
				if (designTargetHit != null) {
					BlockPos hitPos = designTargetHit.getBlockPos();
					BlockPos targetPos = (client.world != null && client.world.getBlockState(hitPos).isReplaceable())
						? hitPos
						: (designTargetHit.getSide() != null ? hitPos.offset(designTargetHit.getSide()) : hitPos);
					if (client.world != null && BlockJoiningHelper.shouldSnapCaptureClickOntoBlock(client.world.getBlockState(hitPos), designTargetHit.getSide())) {
						targetPos = hitPos;
					}
					int minX = Math.min(p1.getX(), targetPos.getX());
					int minY = Math.min(p1.getY(), targetPos.getY());
					int minZ = Math.min(p1.getZ(), targetPos.getZ());
					int maxX = Math.max(p1.getX(), targetPos.getX());
					int maxY = Math.max(p1.getY(), targetPos.getY());
					int maxZ = Math.max(p1.getZ(), targetPos.getZ());
					Box candidateBox = new Box(minX, minY, minZ, maxX + 1.0D, maxY + 1.0D, maxZ + 1.0D);
					renderDesignBoundingBox(matrices, buffer, candidateBox, 0.85F, 0.40F, 1.0F, 0.55F, p1, targetPos);
					renderDesignGhostGrid(matrices, buffer, client.world, minX, minY, minZ, maxX, maxY, maxZ, 0.65F);
				} else {
					// Render Pos1 anchor box (bright magenta) when awaiting target block
					WorldRenderer.drawBox(matrices, buffer, new Box(p1), 1.0F, 0.20F, 0.85F, 0.95F);
				}
			} else if (p2 != null) {
				// Render Pos2 anchor box (bright cyan)
				WorldRenderer.drawBox(matrices, buffer, new Box(p2), 0.20F, 0.90F, 1.0F, 0.95F);
			}
		}

		// 4. MINE AREA Mode In-World Quarry Bounding Volume & Fiery Ghost Grid Hologram
		if (isMineAreaMode) {
			if (ClientMiningCaptureTracker.hasCompleteSelection()) {
				Box miningBox = ClientMiningCaptureTracker.getBox();
				if (miningBox != null) {
					renderMiningBoundingBox(matrices, buffer, miningBox, 1.0F, 0.45F, 0.05F, 0.85F, mineP1, mineP2);
					int minX = Math.min(mineP1.getX(), mineP2.getX());
					int minY = Math.min(mineP1.getY(), mineP2.getY());
					int minZ = Math.min(mineP1.getZ(), mineP2.getZ());
					int maxX = Math.max(mineP1.getX(), mineP2.getX());
					int maxY = Math.max(mineP1.getY(), mineP2.getY());
					int maxZ = Math.max(mineP1.getZ(), mineP2.getZ());
					renderMiningGhostGrid(matrices, buffer, client.world, minX, minY, minZ, maxX, maxY, maxZ, 1.0F);
				}
			} else if (mineP1 != null) {
				if (miningTargetHit != null) {
					BlockPos hitPos = miningTargetHit.getBlockPos();
					BlockPos targetPos = BlockJoiningHelper.resolveCaptureClickPos(client.world, hitPos, miningTargetHit.getSide());
					int minX = Math.min(mineP1.getX(), targetPos.getX());
					int minY = Math.min(mineP1.getY(), targetPos.getY());
					int minZ = Math.min(mineP1.getZ(), targetPos.getZ());
					int maxX = Math.max(mineP1.getX(), targetPos.getX());
					int maxY = Math.max(mineP1.getY(), targetPos.getY());
					int maxZ = Math.max(mineP1.getZ(), targetPos.getZ());
					Box candidateBox = new Box(minX, minY, minZ, maxX + 1.0D, maxY + 1.0D, maxZ + 1.0D);
					renderMiningBoundingBox(matrices, buffer, candidateBox, 1.0F, 0.55F, 0.10F, 0.55F, mineP1, targetPos);
					renderMiningGhostGrid(matrices, buffer, client.world, minX, minY, minZ, maxX, maxY, maxZ, 0.65F);
				} else {
					// Render Pos1 anchor box (bright fiery orange/amber) when awaiting target block
					WorldRenderer.drawBox(matrices, buffer, new Box(mineP1), 1.0F, 0.40F, 0.05F, 0.95F);
				}
			} else if (mineP2 != null) {
				// Render Pos2 anchor box (bright amber gold)
				WorldRenderer.drawBox(matrices, buffer, new Box(mineP2), 1.0F, 0.80F, 0.10F, 0.95F);
			}
		}

		// 5. BUILD AREA Mode In-World Bounding Volume & Ghost Grid Hologram
		if (isBuildAreaMode) {
			BlockState areaPreviewState = resolveBuildAreaPreviewState();
			if (ClientBuildCaptureTracker.hasCompleteSelection()) {
				Box buildBox = ClientBuildCaptureTracker.getBox();
				if (buildBox != null) {
					renderBuildBoundingBox(matrices, buffer, buildBox, 0.0F, 0.85F, 1.0F, 0.85F, buildP1, buildP2);
					int minX = Math.min(buildP1.getX(), buildP2.getX());
					int minY = Math.min(buildP1.getY(), buildP2.getY());
					int minZ = Math.min(buildP1.getZ(), buildP2.getZ());
					int maxX = Math.max(buildP1.getX(), buildP2.getX());
					int maxY = Math.max(buildP1.getY(), buildP2.getY());
					int maxZ = Math.max(buildP1.getZ(), buildP2.getZ());
					renderBuildGhostGrid(matrices, buffer, client.world, minX, minY, minZ, maxX, maxY, maxZ, 1.0F, areaPreviewState);
				}
			} else if (buildP1 != null) {
				if (buildTargetHit != null) {
					BlockPos hitPos = buildTargetHit.getBlockPos();
					BlockPos targetPos = com.example.item.custom.ScepterAreaSelectionHelper.resolveBuildAreaClickPos(
						client.world,
						hitPos,
						buildTargetHit.getSide()
					);
					int minX = Math.min(buildP1.getX(), targetPos.getX());
					int minY = Math.min(buildP1.getY(), targetPos.getY());
					int minZ = Math.min(buildP1.getZ(), targetPos.getZ());
					int maxX = Math.max(buildP1.getX(), targetPos.getX());
					int maxY = Math.max(buildP1.getY(), targetPos.getY());
					int maxZ = Math.max(buildP1.getZ(), targetPos.getZ());
					Box candidateBox = new Box(minX, minY, minZ, maxX + 1.0D, maxY + 1.0D, maxZ + 1.0D);
					renderBuildBoundingBox(matrices, buffer, candidateBox, 0.0F, 0.75F, 0.95F, 0.55F, buildP1, targetPos);
					renderBuildGhostGrid(matrices, buffer, client.world, minX, minY, minZ, maxX, maxY, maxZ, 0.65F, areaPreviewState);
				} else {
					renderBuildSingleCornerBox(matrices, buffer, buildP1, 0.0F, 0.90F, 1.0F, 0.95F, areaPreviewState);
				}
			} else if (buildP2 != null) {
				renderBuildSingleCornerBox(matrices, buffer, buildP2, 0.20F, 0.70F, 1.0F, 0.95F, areaPreviewState);
			}
		}

		matrices.pop();

		if (consumers instanceof VertexConsumerProvider.Immediate immediate) {
			immediate.draw(RenderLayer.getLines());
		}
	}

	private static void renderDesignBoundingBox(
		MatrixStack matrices,
		VertexConsumer buffer,
		Box box,
		float r,
		float g,
		float b,
		float a,
		BlockPos p1,
		BlockPos p2
	) {
		// Main glowing bounding box
		WorldRenderer.drawBox(matrices, buffer, box, r, g, b, a);

		// Corner 1 box (Magenta)
		if (p1 != null) {
			WorldRenderer.drawBox(matrices, buffer, new Box(p1), 1.0F, 0.20F, 0.85F, 0.95F);
		}

		// Corner 2 box (Cyan)
		if (p2 != null) {
			WorldRenderer.drawBox(matrices, buffer, new Box(p2), 0.20F, 0.90F, 1.0F, 0.95F);
		}

		// Vertex corner accent boxes at all 8 corners of the bounding box
		double[][] corners = {
			{ box.minX, box.minY, box.minZ },
			{ box.maxX, box.minY, box.minZ },
			{ box.minX, box.minY, box.maxZ },
			{ box.maxX, box.minY, box.maxZ },
			{ box.minX, box.maxY, box.minZ },
			{ box.maxX, box.maxY, box.minZ },
			{ box.minX, box.maxY, box.maxZ },
			{ box.maxX, box.maxY, box.maxZ }
		};

		for (double[] c : corners) {
			Box cornerBox = new Box(c[0] - 0.05D, c[1] - 0.05D, c[2] - 0.05D, c[0] + 0.05D, c[1] + 0.05D, c[2] + 0.05D);
			WorldRenderer.drawBox(matrices, buffer, cornerBox, 1.0F, 0.85F, 0.20F, 0.80F);
		}
	}

	private static void renderMiningBoundingBox(
		MatrixStack matrices,
		VertexConsumer buffer,
		Box box,
		float r,
		float g,
		float b,
		float a,
		BlockPos p1,
		BlockPos p2
	) {
		// Main glowing fiery bounding box
		WorldRenderer.drawBox(matrices, buffer, box, r, g, b, a);

		// Corner 1 box (Fiery Blaze Orange)
		if (p1 != null) {
			WorldRenderer.drawBox(matrices, buffer, new Box(p1), 1.0F, 0.35F, 0.05F, 0.95F);
		}

		// Corner 2 box (Glowing Amber Gold)
		if (p2 != null) {
			WorldRenderer.drawBox(matrices, buffer, new Box(p2), 1.0F, 0.80F, 0.10F, 0.95F);
		}

		// Vertex corner accent boxes at all 8 corners of the bounding box
		double[][] corners = {
			{ box.minX, box.minY, box.minZ },
			{ box.maxX, box.minY, box.minZ },
			{ box.minX, box.minY, box.maxZ },
			{ box.maxX, box.minY, box.maxZ },
			{ box.minX, box.maxY, box.minZ },
			{ box.maxX, box.maxY, box.minZ },
			{ box.minX, box.maxY, box.maxZ },
			{ box.maxX, box.maxY, box.maxZ }
		};

		for (double[] c : corners) {
			Box cornerBox = new Box(c[0] - 0.05D, c[1] - 0.05D, c[2] - 0.05D, c[0] + 0.05D, c[1] + 0.05D, c[2] + 0.05D);
			WorldRenderer.drawBox(matrices, buffer, cornerBox, 1.0F, 0.60F, 0.10F, 0.80F);
		}
	}

	private static void renderBuildBoundingBox(
		MatrixStack matrices,
		VertexConsumer buffer,
		Box box,
		float r,
		float g,
		float b,
		float a,
		BlockPos p1,
		BlockPos p2
	) {
		WorldRenderer.drawBox(matrices, buffer, box, r, g, b, a);

		if (p1 != null) {
			WorldRenderer.drawBox(matrices, buffer, new Box(p1), 0.0F, 0.90F, 1.0F, 0.95F);
		}

		if (p2 != null) {
			WorldRenderer.drawBox(matrices, buffer, new Box(p2), 0.20F, 0.70F, 1.0F, 0.95F);
		}

		double[][] corners = {
			{ box.minX, box.minY, box.minZ },
			{ box.maxX, box.minY, box.minZ },
			{ box.minX, box.minY, box.maxZ },
			{ box.maxX, box.minY, box.maxZ },
			{ box.minX, box.maxY, box.minZ },
			{ box.maxX, box.maxY, box.minZ },
			{ box.minX, box.maxY, box.maxZ },
			{ box.maxX, box.maxY, box.maxZ }
		};

		for (double[] c : corners) {
			Box cornerBox = new Box(c[0] - 0.05D, c[1] - 0.05D, c[2] - 0.05D, c[0] + 0.05D, c[1] + 0.05D, c[2] + 0.05D);
			WorldRenderer.drawBox(matrices, buffer, cornerBox, 0.0F, 0.85F, 1.0F, 0.80F);
		}
	}

	/**
	 * Returns {@code true} strictly for vanilla Minecraft blocks so modded blocks stay default 1x1x1 blue boxes.
	 */
	static boolean isVanillaBlock(Block block) {
		if (block == null) {
			return false;
		}
		Identifier id = Registries.BLOCK.getId(block);
		return id != null && "minecraft".equals(id.getNamespace());
	}

	/**
	 * Resolves the oriented BlockState currently configured for BUILD (AREA) mode,
	 * or {@code null} when non-vanilla (modded) or unset so modded blocks stay default blue boxes.
	 */
	static BlockState resolveBuildAreaPreviewState() {
		Identifier blockId = ClientBuildCaptureTracker.getLastSelectedBlockId();
		if (blockId == null || !"minecraft".equals(blockId.getNamespace())) {
			return null;
		}
		Block block = Registries.BLOCK.getOrEmpty(blockId).orElse(null);
		if (block == null || block.getDefaultState().isAir() || !isVanillaBlock(block)) {
			return null;
		}
		return BlockOrientationHelper.applyOrientation(
			block.getDefaultState(),
			ClientBuildCaptureTracker.getFacing(),
			ClientBuildCaptureTracker.isInvertedHalf()
		);
	}

	/**
	 * Resolves simple unit-space [0..1]^3 wireframe covering boxes for non-full vanilla blocks
	 * (2-box L-shapes for straight stairs, tight covering bounding boxes for slabs, trapdoors, carpets,
	 * walls, fences, panes, beds, chests, lanterns, etc.). Returns empty list for full cubes or modded blocks.
	 */
	static List<Box> resolveCoveringBoxes(BlockState state) {
		return resolveCoveringBoxes(state, false);
	}

	static List<Box> resolveCoveringBoxes(BlockState state, boolean includePillarCore) {
		if (state == null || state.isAir() || !isVanillaBlock(state.getBlock())) {
			return Collections.emptyList();
		}
		Map<BlockState, List<Box>> cache = includePillarCore ? AREA_SHAPE_CACHE : BLUEPRINT_SHAPE_CACHE;
		List<Box> cached = cache.get(state);
		if (cached != null) {
			return cached;
		}
		List<Box> computed = computeCoveringBoxes(state, includePillarCore);
		if (cache.size() >= MAX_COVERING_CACHE_ENTRIES) {
			cache.clear();
		}
		cache.put(state, computed);
		return computed;
	}

	private static List<Box> computeCoveringBoxes(BlockState state, boolean includePillarCore) {
		Block blk = state.getBlock();
		if (blk instanceof net.minecraft.block.SlabBlock
			&& state.contains(Properties.SLAB_TYPE)
			&& state.get(Properties.SLAB_TYPE) == net.minecraft.block.enums.SlabType.DOUBLE) {
			return List.of(
				new Box(0.0D, 0.0D, 0.0D, 1.0D, 0.5D, 1.0D),
				new Box(0.0D, 0.5D, 0.0D, 1.0D, 1.0D, 1.0D)
			);
		}
		if (blk instanceof StairsBlock) {
			StairShape stairShape = state.contains(Properties.STAIR_SHAPE)
				? state.get(Properties.STAIR_SHAPE)
				: StairShape.STRAIGHT;
			if (stairShape != StairShape.STRAIGHT) {
				try {
					VoxelShape shape = state.getOutlineShape(EmptyBlockView.INSTANCE, BlockPos.ORIGIN);
					if (shape != null && !shape.isEmpty()) {
						List<Box> raw = shape.getBoundingBoxes();
						if (raw != null && !raw.isEmpty() && raw.size() <= 4) {
							List<Box> clamped = new ArrayList<>(raw.size());
							for (Box b : raw) {
								Box c = clampToUnitCell(b);
								if (c != null) {
									clamped.add(c);
								}
							}
							if (!clamped.isEmpty()) {
								return List.copyOf(clamped);
							}
						}
					}
				} catch (Throwable ignored) {}
			}
			Direction facing = state.contains(Properties.HORIZONTAL_FACING)
				? state.get(Properties.HORIZONTAL_FACING)
				: Direction.NORTH;
			boolean top = state.contains(Properties.BLOCK_HALF)
				&& state.get(Properties.BLOCK_HALF) == BlockHalf.TOP;
			return buildStraightStairBoxes(facing, top);
		}

		// Pillars & Logs in BUILD -> AREA mode show a centered axis bar inside the outer blue cell
		if (includePillarCore && BlockOrientationHelper.isPillar(state)) {
			Direction.Axis axis = state.contains(Properties.AXIS) ? state.get(Properties.AXIS) : Direction.Axis.Y;
			Box bar = switch (axis) {
				case X -> new Box(0.05D, 0.28D, 0.28D, 0.95D, 0.72D, 0.72D);
				case Z -> new Box(0.28D, 0.28D, 0.05D, 0.72D, 0.72D, 0.95D);
				case Y -> new Box(0.28D, 0.05D, 0.28D, 0.72D, 0.95D, 0.72D);
			};
			return List.of(bar);
		}

		try {
			VoxelShape shape = state.getOutlineShape(EmptyBlockView.INSTANCE, BlockPos.ORIGIN);
			if (shape == null || shape.isEmpty() || Block.isShapeFullCube(shape)) {
				return Collections.emptyList();
			}
			Box bb = clampToUnitCell(shape.getBoundingBox());
			if (bb == null) {
				return Collections.emptyList();
			}
			double spanX = bb.maxX - bb.minX;
			double spanY = bb.maxY - bb.minY;
			double spanZ = bb.maxZ - bb.minZ;
			// Treat full and near-full 15/16 terrain blocks (dirt path / farmland) as standard 1x1x1 cubes
			if (spanX >= 0.92D && spanY >= 0.92D && spanZ >= 0.92D) {
				return Collections.emptyList();
			}
			return List.of(bb);
		} catch (Throwable ignored) {
			return Collections.emptyList();
		}
	}

	static List<Box> buildStraightStairBoxes(Direction facing, boolean top) {
		Box base = top
			? new Box(0.0D, 0.5D, 0.0D, 1.0D, 1.0D, 1.0D)
			: new Box(0.0D, 0.0D, 0.0D, 1.0D, 0.5D, 1.0D);
		double bx0 = 0.0D;
		double bx1 = 1.0D;
		double bz0 = 0.0D;
		double bz1 = 1.0D;
		if (facing == Direction.NORTH) {
			bz1 = 0.5D;
		} else if (facing == Direction.SOUTH) {
			bz0 = 0.5D;
		} else if (facing == Direction.WEST) {
			bx1 = 0.5D;
		} else if (facing == Direction.EAST) {
			bx0 = 0.5D;
		}
		Box step = new Box(bx0, top ? 0.0D : 0.5D, bz0, bx1, top ? 0.5D : 1.0D, bz1);
		List<Box> boxes = new ArrayList<>(2);
		boxes.add(base);
		boxes.add(step);
		return Collections.unmodifiableList(boxes);
	}

	static Box clampToUnitCell(Box b) {
		if (b == null) {
			return null;
		}
		double minX = Math.max(0.0D, Math.min(1.0D, b.minX));
		double minY = Math.max(0.0D, Math.min(1.0D, b.minY));
		double minZ = Math.max(0.0D, Math.min(1.0D, b.minZ));
		double maxX = Math.max(0.0D, Math.min(1.0D, b.maxX));
		double maxY = Math.max(0.0D, Math.min(1.0D, b.maxY));
		double maxZ = Math.max(0.0D, Math.min(1.0D, b.maxZ));
		if (maxX - minX < 1.0E-3D || maxY - minY < 1.0E-3D || maxZ - minZ < 1.0E-3D) {
			return null;
		}
		return new Box(minX, minY, minZ, maxX, maxY, maxZ);
	}

	static Box contractSafe(Box unitBox, int x, int y, int z) {
		double insetX = Math.min(0.004D, (unitBox.maxX - unitBox.minX) * 0.08D);
		double insetY = Math.min(0.004D, (unitBox.maxY - unitBox.minY) * 0.08D);
		double insetZ = Math.min(0.004D, (unitBox.maxZ - unitBox.minZ) * 0.08D);
		return new Box(
			x + unitBox.minX + insetX,
			y + unitBox.minY + insetY,
			z + unitBox.minZ + insetZ,
			x + unitBox.maxX - insetX,
			y + unitBox.maxY - insetY,
			z + unitBox.maxZ - insetZ
		);
	}

	private static Box createFrontFaceMarker(int x, int y, int z, Direction frontFace) {
		double minX = x + 0.28D;
		double maxX = x + 0.72D;
		double minY = y + 0.28D;
		double maxY = y + 0.72D;
		double minZ = z + 0.28D;
		double maxZ = z + 0.72D;
		if (frontFace == Direction.NORTH) {
			minZ = z + 0.005D;
			maxZ = z + 0.025D;
		} else if (frontFace == Direction.SOUTH) {
			minZ = z + 0.975D;
			maxZ = z + 0.995D;
		} else if (frontFace == Direction.WEST) {
			minX = x + 0.005D;
			maxX = x + 0.025D;
		} else if (frontFace == Direction.EAST) {
			minX = x + 0.975D;
			maxX = x + 0.995D;
		}
		return new Box(minX, minY, minZ, maxX, maxY, maxZ);
	}

	private static void renderBuildSingleCornerBox(
		MatrixStack matrices,
		VertexConsumer buffer,
		BlockPos pos,
		float r,
		float g,
		float b,
		float a,
		BlockState previewState
	) {
		WorldRenderer.drawBox(matrices, buffer, new Box(pos), r, g, b, a);
		List<Box> covering = resolveCoveringBoxes(previewState, true);
		if (!covering.isEmpty()) {
			for (Box sub : covering) {
				WorldRenderer.drawBox(matrices, buffer, contractSafe(sub, pos.getX(), pos.getY(), pos.getZ()), 1.0F, 0.86F, 0.12F, Math.min(1.0F, a));
			}
		}
		if (previewState != null
			&& isVanillaBlock(previewState.getBlock())
			&& BlockOrientationHelper.hasFacing(previewState)
			&& !(previewState.getBlock() instanceof StairsBlock)
			&& !BlockOrientationHelper.isPillar(previewState)) {
			Direction frontFace = BlockOrientationHelper.getEffectiveFrontDirection(previewState, ClientBuildCaptureTracker.getFacing());
			if (frontFace != null && frontFace.getAxis().isHorizontal()) {
				WorldRenderer.drawBox(matrices, buffer, createFrontFaceMarker(pos.getX(), pos.getY(), pos.getZ(), frontFace), 0.20F, 1.0F, 0.65F, Math.min(1.0F, a));
			}
		}
	}

	private static void renderBuildGhostGrid(
		MatrixStack matrices,
		VertexConsumer buffer,
		net.minecraft.world.World world,
		int minX,
		int minY,
		int minZ,
		int maxX,
		int maxY,
		int maxZ,
		float alphaMultiplier
	) {
		renderBuildGhostGrid(matrices, buffer, world, minX, minY, minZ, maxX, maxY, maxZ, alphaMultiplier, null);
	}

	private static void renderBuildGhostGrid(
		MatrixStack matrices,
		VertexConsumer buffer,
		net.minecraft.world.World world,
		int minX,
		int minY,
		int minZ,
		int maxX,
		int maxY,
		int maxZ,
		float alphaMultiplier,
		BlockState previewState
	) {
		renderBuildGhostGrid(matrices, buffer, world, minX, minY, minZ, maxX, maxY, maxZ, alphaMultiplier, previewState, true, null, null);
	}

	private static void renderBuildGhostGrid(
		MatrixStack matrices,
		VertexConsumer buffer,
		net.minecraft.world.World world,
		int minX,
		int minY,
		int minZ,
		int maxX,
		int maxY,
		int maxZ,
		float alphaMultiplier,
		BlockState previewState,
		boolean renderNormalCells,
		ClientConstructionTracker.MissingSessionData missingData,
		BlockPos targetedMissingPos
	) {
		if (world == null) return;
		boolean isSurfaceRestricted = previewState != null
			&& BlueprintBlock.isPlantOrSurfaceRestrictedBlock(previewState.getBlock());
		boolean highlightMissing = missingData != null && missingData.getSingleEntryIfOnlyOne() != null;
		float pulse = highlightMissing ? MissingResourceHudRenderer.computeMissingPulse() : 0.0F;
		float missR = 1.0F;
		float missG = 0.14F + 0.28F * pulse;
		float missB = 0.08F;
		float missA = (0.65F + 0.30F * pulse) * alphaMultiplier;
		int sizeX = maxX - minX + 1;
		int sizeY = maxY - minY + 1;
		int sizeZ = maxZ - minZ + 1;
		long volume = (long) sizeX * sizeY * sizeZ;
		if (sizeX > ClientBuildCaptureTracker.MAX_DIMENSION
			|| sizeY > ClientBuildCaptureTracker.MAX_HEIGHT
			|| sizeZ > ClientBuildCaptureTracker.MAX_DIMENSION
			|| volume > ClientBuildCaptureTracker.MAX_VOLUME) {
			return;
		}

		List<Box> coveringBoxes = resolveCoveringBoxes(previewState, true);
		boolean hasShapeCovering = !coveringBoxes.isEmpty() && volume <= BUILD_AREA_SHAPE_DETAIL_MAX_VOLUME;
		boolean renderOuterCage = volume <= BUILD_AREA_OUTER_CAGE_MAX_VOLUME;
		boolean showFrontFace = previewState != null
			&& isVanillaBlock(previewState.getBlock())
			&& BlockOrientationHelper.hasFacing(previewState)
			&& !(previewState.getBlock() instanceof StairsBlock)
			&& !BlockOrientationHelper.isPillar(previewState)
			&& renderOuterCage;
		Direction frontFace = showFrontFace
			? BlockOrientationHelper.getEffectiveFrontDirection(previewState, ClientBuildCaptureTracker.getFacing())
			: null;

		// Distance culling helper (safe for null client/camera)
		Vec3d camPos = null;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc != null && mc.gameRenderer != null && mc.gameRenderer.getCamera() != null) {
			camPos = mc.gameRenderer.getCamera().getPos();
		}
		long worldTime = world.getTime();
		boolean largeVolumeLod = volume > GHOST_GRID_FULL_CELL_MAX_VOLUME;
		int previewHash = previewState != null ? previewState.hashCode() : 0;
		int facingHash = frontFace != null ? frontFace.ordinal() : -1;
		int minCX = minX >> 4;
		int maxCX = maxX >> 4;
		int minCZ = minZ >> 4;
		int maxCZ = maxZ >> 4;
		BlockPos.Mutable mutPos = new BlockPos.Mutable();

		// Mirror server 16x16 chunk-aligned sectors with cached build wireframe geometry
		for (int cx = minCX; cx <= maxCX; cx++) {
			int sMinX = Math.max(minX, cx << 4);
			int sMaxX = Math.min(maxX, (cx << 4) + 15);
			double centerX = (sMinX + sMaxX) * 0.5D + 0.5D;
			for (int cz = minCZ; cz <= maxCZ; cz++) {
				int sMinZ = Math.max(minZ, cz << 4);
				int sMaxZ = Math.min(maxZ, (cz << 4) + 15);
				double centerZ = (sMinZ + sMaxZ) * 0.5D + 0.5D;

				if (camPos != null) {
					double cdx = centerX - camPos.x;
					double cdz = centerZ - camPos.z;
					if (cdx * cdx + cdz * cdz > MAX_GHOST_CELL_RENDER_DISTANCE_SQ) {
						continue;
					}
				}

				String key = cx + "," + cz + "|" + sMinX + "," + minY + "," + sMinZ + "," + sMaxX + "," + maxY + "," + sMaxZ
					+ "|" + previewHash + "|" + facingHash + "|" + highlightMissing + "|" + renderNormalCells + "|" + largeVolumeLod;
				CachedBuildSector cached = BUILD_SECTOR_CACHE.get(key);
				List<CachedBuildBox> boxes;
				if (cached != null && worldTime < cached.expiryTick()) {
					boxes = cached.boxes();
				} else {
					boxes = new ArrayList<>();
					int step = largeVolumeLod ? 2 : 1;
					outer:
					for (int y = minY; y <= maxY; y += step) {
						boolean isBottomLayer = (y == minY);
						boolean isTopLayer = (y == maxY);
						for (int x = sMinX; x <= sMaxX; x += step) {
							for (int z = sMinZ; z <= sMaxZ; z += step) {
								if (largeVolumeLod && boxes.size() >= MAX_DRAW_BOXES_PER_SECTOR) {
									break outer;
								}
								mutPos.set(x, y, z);
								BlockState state = world.getBlockState(mutPos);
								BlockState resolvedPreview = previewState != null
									? BlockJoiningHelper.resolveAreaFillStateAt(world, mutPos, previewState, isBottomLayer, isTopLayer, sizeY)
									: null;
								if (previewState != null && resolvedPreview != null
									&& !BlockJoiningHelper.shouldIncludeAreaFillCell(
										world, mutPos, resolvedPreview, previewState,
										isBottomLayer, isTopLayer, sizeX, sizeY, sizeZ,
										x - minX, y - minY, z - minZ
									)) {
									continue;
								}
								boolean canWaterlogDry = previewState != null
									&& previewState.isOf(Blocks.WATER)
									&& state.contains(net.minecraft.state.property.Properties.WATERLOGGED)
									&& !state.get(net.minecraft.state.property.Properties.WATERLOGGED);
								boolean canJoinExisting = resolvedPreview != null
									&& previewState != null
									&& ((state.getBlock() == previewState.getBlock() && !resolvedPreview.equals(state))
										|| (state.getBlock() instanceof net.minecraft.block.SlabBlock
											&& previewState.getBlock() instanceof net.minecraft.block.SlabBlock
											&& !resolvedPreview.equals(state)));
								if (state.isAir() || state.isReplaceable() || canWaterlogDry || canJoinExisting) {
									if (highlightMissing) {
										boxes.add(new CachedBuildBox(x, y, z, x + 1.0D, y + 1.0D, z + 1.0D, 1.0F, 0.14F, 0.08F, 0.65F, true, x, y, z));
										continue;
									}
									if (!renderNormalCells) {
										continue;
									}
									List<Box> cellBoxes = coveringBoxes;
									boolean cellHasShape = hasShapeCovering;
									if (volume <= BUILD_AREA_SHAPE_DETAIL_MAX_VOLUME
										&& resolvedPreview != null
										&& !resolvedPreview.equals(previewState)) {
										cellBoxes = resolveCoveringBoxes(resolvedPreview, true);
										cellHasShape = !cellBoxes.isEmpty();
									}
									if (cellHasShape) {
										if (renderOuterCage) {
											boxes.add(new CachedBuildBox(x, y, z, x + 1.0D, y + 1.0D, z + 1.0D, 0.0F, 0.72F, 1.0F, 0.20F, false, x, y, z));
										}
										for (Box sub : cellBoxes) {
											Box c = contractSafe(sub, x, y, z);
											boxes.add(new CachedBuildBox(c.minX, c.minY, c.minZ, c.maxX, c.maxY, c.maxZ, 1.0F, 0.86F, 0.12F, 0.80F, false, x, y, z));
										}
									} else {
										boxes.add(new CachedBuildBox(x, y, z, x + 1.0D, y + 1.0D, z + 1.0D, 0.0F, 0.85F, 1.0F, 0.35F, false, x, y, z));
									}
									if (frontFace != null && frontFace.getAxis().isHorizontal()) {
										Box fm = createFrontFaceMarker(x, y, z, frontFace);
										boxes.add(new CachedBuildBox(fm.minX, fm.minY, fm.minZ, fm.maxX, fm.maxY, fm.maxZ, 0.20F, 1.0F, 0.65F, 0.72F, false, x, y, z));
									}
								} else if (renderNormalCells && !highlightMissing && !isSurfaceRestricted) {
									boxes.add(new CachedBuildBox(x, y, z, x + 1.0D, y + 1.0D, z + 1.0D, 0.2F, 0.6F, 0.8F, 0.15F, false, x, y, z));
								}
							}
						}
					}
					if (BUILD_SECTOR_CACHE.size() > MAX_SECTOR_CACHE_ENTRIES) {
						BUILD_SECTOR_CACHE.clear();
					}
					BUILD_SECTOR_CACHE.put(key, new CachedBuildSector(worldTime + SECTOR_CACHE_REFRESH_TICKS, boxes));
				}

				for (CachedBuildBox cb : boxes) {
					Box box = new Box(cb.x1, cb.y1, cb.z1, cb.x2, cb.y2, cb.z2);
					if (cb.missing) {
						WorldRenderer.drawBox(matrices, buffer, box, missR, missG, missB, missA);
						if (targetedMissingPos != null && targetedMissingPos.getX() == cb.cellX && targetedMissingPos.getY() == cb.cellY && targetedMissingPos.getZ() == cb.cellZ) {
							WorldRenderer.drawBox(matrices, buffer, box.expand(0.008D), 1.0F, 0.78F, 0.18F, 0.98F);
						}
					} else {
						WorldRenderer.drawBox(matrices, buffer, box, cb.r, cb.g, cb.b, cb.a * alphaMultiplier);
					}
				}
			}
		}
	}

	private static boolean isAllSurfaceRestrictedBlueprint(StructureBlueprint bp) {
		if (bp == null || bp.getBlocks() == null || bp.getBlocks().isEmpty()) {
			return false;
		}
		for (BlueprintBlock block : bp.getBlocks()) {
			if (block == null || block.state() == null || block.state().isAir()) {
				continue;
			}
			if (!BlueprintBlock.isPlantOrSurfaceRestrictedBlock(block.state().getBlock())) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Renders in-world fiery orange/amber holographic ghost grid blocks and wireframe outlines
	 * within a specified 3D spatial coordinate volume in MINE AREA mode.
	 *
	 * @param matrices The rendering matrix stack translated to world coordinates.
	 * @param buffer The line vertex consumer buffer.
	 * @param world The client world instance to sample block states from.
	 * @param minX Minimum X block coordinate.
	 * @param minY Minimum Y block coordinate.
	 * @param minZ Minimum Z block coordinate.
	 * @param maxX Maximum X block coordinate.
	 * @param maxY Maximum Y block coordinate.
	 * @param maxZ Maximum Z block coordinate.
	 * @param alphaMultiplier Opacity scaling factor for candidate vs confirmed selections.
	 */
	public static void renderMiningGhostGrid(
		MatrixStack matrices,
		VertexConsumer buffer,
		net.minecraft.world.World world,
		int minX,
		int minY,
		int minZ,
		int maxX,
		int maxY,
		int maxZ,
		float alphaMultiplier
	) {
		renderMiningGhostGrid(matrices, buffer, world, minX, minY, minZ, maxX, maxY, maxZ, alphaMultiplier, ClientMiningCaptureTracker.getCuratedBlockIds());
	}

	public static void renderMiningGhostGrid(
		MatrixStack matrices,
		VertexConsumer buffer,
		net.minecraft.world.World world,
		int minX,
		int minY,
		int minZ,
		int maxX,
		int maxY,
		int maxZ,
		float alphaMultiplier,
		java.util.Set<Identifier> curatedBlockIds
	) {
		if (world == null) {
			return;
		}

		int sizeX = maxX - minX + 1;
		int sizeY = maxY - minY + 1;
		int sizeZ = maxZ - minZ + 1;
		long volume = (long) sizeX * sizeY * sizeZ;
		if (sizeX > ClientMiningCaptureTracker.MAX_DIMENSION
			|| sizeY > ClientMiningCaptureTracker.MAX_HEIGHT
			|| sizeZ > ClientMiningCaptureTracker.MAX_DIMENSION
			|| volume > ClientMiningCaptureTracker.MAX_VOLUME) {
			return;
		}

		// Distance culling helper (safe for null client/camera)
		Vec3d camPos = null;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc != null && mc.gameRenderer != null && mc.gameRenderer.getCamera() != null) {
			camPos = mc.gameRenderer.getCamera().getPos();
		}
		long worldTime = world.getTime();
		int filterHash = (curatedBlockIds != null) ? curatedBlockIds.hashCode() : 0;
		boolean largeVolumeLod = volume > GHOST_GRID_FULL_CELL_MAX_VOLUME;
		int minCX = minX >> 4;
		int maxCX = maxX >> 4;
		int minCZ = minZ >> 4;
		int maxCZ = maxZ >> 4;
		BlockPos.Mutable mutPos = new BlockPos.Mutable();
		BlockPos.Mutable adjPos = new BlockPos.Mutable();

		// Mirror server 16x16 chunk-aligned sectors with cached surface-culled wireframe cells
		for (int cx = minCX; cx <= maxCX; cx++) {
			int sMinX = Math.max(minX, cx << 4);
			int sMaxX = Math.min(maxX, (cx << 4) + 15);
			double centerX = (sMinX + sMaxX) * 0.5D + 0.5D;
			for (int cz = minCZ; cz <= maxCZ; cz++) {
				int sMinZ = Math.max(minZ, cz << 4);
				int sMaxZ = Math.min(maxZ, (cz << 4) + 15);
				double centerZ = (sMinZ + sMaxZ) * 0.5D + 0.5D;

				// Camera distance culling: skip individual wireframe cells beyond 80 blocks
				if (camPos != null) {
					double cdx = centerX - camPos.x;
					double cdz = centerZ - camPos.z;
					if (cdx * cdx + cdz * cdz > MAX_GHOST_CELL_RENDER_DISTANCE_SQ) {
						continue;
					}
				}

				String key = cx + "," + cz + "|" + sMinX + "," + minY + "," + sMinZ + "," + sMaxX + "," + maxY + "," + sMaxZ + "|" + filterHash + "|" + largeVolumeLod;
				CachedMiningSector cached = MINING_SECTOR_CACHE.get(key);
				List<CachedMiningCell> cells;
				if (cached != null && worldTime < cached.expiryTick()) {
					cells = cached.cells();
				} else {
					cells = new ArrayList<>();
					int step = largeVolumeLod ? 2 : 1;
					outer:
					for (int y = minY; y <= maxY; y += step) {
						for (int x = sMinX; x <= sMaxX; x += step) {
							for (int z = sMinZ; z <= sMaxZ; z += step) {
								if (largeVolumeLod && cells.size() >= MAX_DRAW_BOXES_PER_SECTOR) {
									break outer;
								}
								mutPos.set(x, y, z);
								BlockState state = world.getBlockState(mutPos);
								if (state.isAir()) {
									continue;
								}
								if (com.example.construction.ConstructionSession.isIndestructible(state, world, mutPos)) {
									continue;
								}
								if (com.example.construction.ConstructionSession.isFluid(state) && !state.getFluidState().isStill()) {
									continue;
								}
								Block blk = state.getBlock();
								Identifier blockId = Registries.BLOCK.getId(blk);
								if (curatedBlockIds != null && !curatedBlockIds.isEmpty()) {
									if (!curatedBlockIds.contains(blockId)) {
										continue;
									}
								} else if (!ClientMiningCaptureTracker.isBlockCurated(blockId)) {
									continue;
								}

								// Exposed-surface culling: skip buried interior cubes surrounded on all 6 faces by opaque blocks
								if (x > minX && x < maxX && y > minY && y < maxY && z > minZ && z < maxZ) {
									boolean buried = true;
									for (Direction dir : Direction.values()) {
										adjPos.set(x + dir.getOffsetX(), y + dir.getOffsetY(), z + dir.getOffsetZ());
										BlockState adj = world.getBlockState(adjPos);
										if (adj.isAir() || !adj.isOpaqueFullCube(world, adjPos)) {
											buried = false;
											break;
										}
									}
									if (buried) {
										continue;
									}
								}

								if (blk == Blocks.WATER) {
									cells.add(new CachedMiningCell(x, y, z, 0.20F, 0.70F, 1.0F, 0.50F));
								} else if (blk == Blocks.LAVA) {
									cells.add(new CachedMiningCell(x, y, z, 1.0F, 0.25F, 0.05F, 0.60F));
								} else if (blk == Blocks.COAL_ORE || blk == Blocks.DEEPSLATE_COAL_ORE ||
									blk == Blocks.IRON_ORE || blk == Blocks.DEEPSLATE_IRON_ORE ||
									blk == Blocks.COPPER_ORE || blk == Blocks.DEEPSLATE_COPPER_ORE ||
									blk == Blocks.GOLD_ORE || blk == Blocks.DEEPSLATE_GOLD_ORE ||
									blk == Blocks.REDSTONE_ORE || blk == Blocks.DEEPSLATE_REDSTONE_ORE ||
									blk == Blocks.LAPIS_ORE || blk == Blocks.DEEPSLATE_LAPIS_ORE ||
									blk == Blocks.DIAMOND_ORE || blk == Blocks.DEEPSLATE_DIAMOND_ORE ||
									blk == Blocks.EMERALD_ORE || blk == Blocks.DEEPSLATE_EMERALD_ORE ||
									blk == Blocks.NETHER_QUARTZ_ORE || blk == Blocks.NETHER_GOLD_ORE ||
									blk == Blocks.ANCIENT_DEBRIS || blk == Blocks.RAW_IRON_BLOCK ||
									blk == Blocks.RAW_COPPER_BLOCK || blk == Blocks.RAW_GOLD_BLOCK) {
									cells.add(new CachedMiningCell(x, y, z, 1.0F, 0.85F, 0.10F, 0.80F));
								} else {
									cells.add(new CachedMiningCell(x, y, z, 1.0F, 0.45F, 0.05F, 0.35F));
								}
							}
						}
					}
					if (MINING_SECTOR_CACHE.size() > MAX_SECTOR_CACHE_ENTRIES) {
						MINING_SECTOR_CACHE.clear();
					}
					MINING_SECTOR_CACHE.put(key, new CachedMiningSector(worldTime + SECTOR_CACHE_REFRESH_TICKS, cells));
				}

				for (CachedMiningCell c : cells) {
					WorldRenderer.drawBox(matrices, buffer, new Box(c.x, c.y, c.z, c.x + 1.0D, c.y + 1.0D, c.z + 1.0D), c.r, c.g, c.b, c.a * alphaMultiplier);
				}
			}
		}
	}

	/**
	 * Renders in-world holographic ghost grid blocks and semantic color-coded wireframe outlines
	 * within a specified 3D spatial coordinate volume in DESIGN mode.
	 *
	 * @param matrices The rendering matrix stack translated to world coordinates.
	 * @param buffer The line vertex consumer buffer.
	 * @param world The client world instance to sample block states from.
	 * @param minX Minimum X block coordinate.
	 * @param minY Minimum Y block coordinate.
	 * @param minZ Minimum Z block coordinate.
	 * @param maxX Maximum X block coordinate.
	 * @param maxY Maximum Y block coordinate.
	 * @param maxZ Maximum Z block coordinate.
	 * @param alphaMultiplier Opacity scaling factor for candidate vs confirmed selections.
	 */
	public static void renderDesignGhostGrid(
		MatrixStack matrices,
		VertexConsumer buffer,
		net.minecraft.world.World world,
		int minX,
		int minY,
		int minZ,
		int maxX,
		int maxY,
		int maxZ,
		float alphaMultiplier
	) {
		if (world == null) {
			return;
		}

		int sizeX = maxX - minX + 1;
		int sizeY = maxY - minY + 1;
		int sizeZ = maxZ - minZ + 1;
		if (sizeX > ClientDesignCaptureTracker.MAX_DIMENSION
			|| sizeY > ClientDesignCaptureTracker.MAX_HEIGHT
			|| sizeZ > ClientDesignCaptureTracker.MAX_DIMENSION
			|| (long) sizeX * sizeY * sizeZ > ClientDesignCaptureTracker.MAX_VOLUME) {
			return;
		}

		BlockPos.Mutable mutPos = new BlockPos.Mutable();
		for (int y = minY; y <= maxY; y++) {
			for (int x = minX; x <= maxX; x++) {
				for (int z = minZ; z <= maxZ; z++) {
					mutPos.set(x, y, z);
					BlockState state = world.getBlockState(mutPos);
					if (state.isAir()) {
						continue;
					}

					Block blk = state.getBlock();

					// 🚪 DOORS: Bright Emerald Green full 2-block portal box
					if (blk instanceof DoorBlock) {
						if (state.contains(DoorBlock.HALF) && state.get(DoorBlock.HALF) == DoubleBlockHalf.LOWER) {
							Box doorPortalBox = new Box(x, y, z, x + 1.0D, y + 2.0D, z + 1.0D);
							WorldRenderer.drawBox(matrices, buffer, doorPortalBox, 0.0F, 1.0F, 0.53F, 0.90F * alphaMultiplier);
						}
						continue;
					}

					// 🏮 LIGHTING: Warm Amber Gold
					if (blk instanceof LanternBlock || blk instanceof TorchBlock || blk instanceof WallTorchBlock || blk instanceof CampfireBlock ||
						blk == Blocks.GLOWSTONE || blk == Blocks.SEA_LANTERN || blk == Blocks.OCHRE_FROGLIGHT || blk == Blocks.VERDANT_FROGLIGHT ||
						blk == Blocks.PEARLESCENT_FROGLIGHT || blk instanceof RedstoneLampBlock || blk instanceof EndRodBlock) {
						WorldRenderer.drawBox(matrices, buffer, new Box(x, y, z, x + 1.0D, y + 1.0D, z + 1.0D), 1.0F, 0.80F, 0.0F, 0.70F * alphaMultiplier);
						continue;
					}

					// 📦 CONTAINERS, BEDS & WORKSTATIONS: Arcane Purple
					if (blk instanceof BedBlock || blk == Blocks.CHEST || blk == Blocks.TRAPPED_CHEST || blk == Blocks.BARREL ||
						blk == Blocks.FURNACE || blk == Blocks.BLAST_FURNACE || blk == Blocks.SMOKER ||
						blk == Blocks.CRAFTING_TABLE || blk instanceof AnvilBlock ||
						blk == Blocks.GRINDSTONE || blk == Blocks.SMITHING_TABLE || blk == Blocks.LOOM || blk == Blocks.CARTOGRAPHY_TABLE ||
						blk == Blocks.BREWING_STAND || blk == Blocks.ENCHANTING_TABLE || blk == Blocks.ENDER_CHEST ||
						blk == Blocks.HOPPER || blk == Blocks.DISPENSER || blk == Blocks.DROPPER || blk instanceof ShulkerBoxBlock) {
						WorldRenderer.drawBox(matrices, buffer, new Box(x, y, z, x + 1.0D, y + 1.0D, z + 1.0D), 0.70F, 0.25F, 1.0F, 0.75F * alphaMultiplier);
						continue;
					}

					// 🏠 ROOFING, STAIRS & SLABS: Soft Ice Blue
					if (blk instanceof StairsBlock || blk instanceof SlabBlock) {
						WorldRenderer.drawBox(matrices, buffer, new Box(x, y, z, x + 1.0D, y + 1.0D, z + 1.0D), 0.45F, 0.75F, 1.0F, 0.40F * alphaMultiplier);
						continue;
					}

					// 🛡 DEFENSES, WALLS, FENCES & GATES: Arcane Orange-Gold
					if (blk instanceof WallBlock || blk instanceof FenceBlock || blk instanceof FenceGateBlock || blk == Blocks.IRON_BARS) {
						WorldRenderer.drawBox(matrices, buffer, new Box(x, y, z, x + 1.0D, y + 1.0D, z + 1.0D), 1.0F, 0.60F, 0.15F, 0.50F * alphaMultiplier);
						continue;
					}

					// 🪟 WINDOWS & GLASS: Crystal Cyan
					if (blk == Blocks.GLASS || blk instanceof StainedGlassBlock || blk instanceof PaneBlock || blk instanceof TintedGlassBlock) {
						WorldRenderer.drawBox(matrices, buffer, new Box(x, y, z, x + 1.0D, y + 1.0D, z + 1.0D), 0.30F, 0.95F, 0.90F, 0.35F * alphaMultiplier);
						continue;
					}

					// 🧱 GENERAL WALLS, GROUND & FOUNDATION: Vibrant Arcane Cyan-Magenta Grid
					WorldRenderer.drawBox(matrices, buffer, new Box(x, y, z, x + 1.0D, y + 1.0D, z + 1.0D), 0.85F, 0.35F, 1.0F, 0.30F * alphaMultiplier);
				}
			}
		}
	}

	private static void renderStructureHologram(
		MatrixStack matrices,
		VertexConsumer buffer,
		BlockPos anchorPos,
		StructureBlueprint blueprint,
		float r,
		float g,
		float b,
		float a,
		boolean renderGhostBlocks,
		net.minecraft.world.World world,
		boolean isDismantle
	) {
		renderStructureHologram(matrices, buffer, anchorPos, blueprint, r, g, b, a, renderGhostBlocks, world, isDismantle, true, null, null);
	}

	private static void renderStructureHologram(
		MatrixStack matrices,
		VertexConsumer buffer,
		BlockPos anchorPos,
		StructureBlueprint blueprint,
		float r,
		float g,
		float b,
		float a,
		boolean renderGhostBlocks,
		net.minecraft.world.World world,
		boolean isDismantle,
		boolean renderNormalCells,
		ClientConstructionTracker.MissingSessionData missingData,
		BlockPos targetedMissingPos
	) {
		BlockBox localBox = blueprint.getBoundingBox();
		double minX = anchorPos.getX() + localBox.getMinX();
		double minY = anchorPos.getY() + localBox.getMinY();
		double minZ = anchorPos.getZ() + localBox.getMinZ();
		double maxX = anchorPos.getX() + localBox.getMaxX() + 1.0D;
		double maxY = anchorPos.getY() + localBox.getMaxY() + 1.0D;
		double maxZ = anchorPos.getZ() + localBox.getMaxZ() + 1.0D;

		Box renderBox = new Box(minX, minY, minZ, maxX, maxY, maxZ);
		Box anchorBox = new Box(anchorPos);

		boolean hasMissing = !isDismantle && missingData != null && missingData.hasAnyMissing();
		float pulse = hasMissing ? MissingResourceHudRenderer.computeMissingPulse() : 0.0F;
		float missR = 1.0F;
		float missG = 0.14F + 0.28F * pulse;
		float missB = 0.08F;
		float missA = 0.65F + 0.30F * pulse;

		// Semantic Color-Coded Ghost Block Outlines (or Pulsing Red/Amber for missing Survival resources)
		if (renderGhostBlocks) {
			for (BlueprintBlock block : blueprint.getBlocks()) {
				if (block == null || block.state() == null || block.state().isAir()) {
					continue;
				}
				BlockPos bPos = anchorPos.add(block.offset());

				// Real-time per-block ghost grid disappearance:
				// As each block is placed in the world, its ghost wireframe box vanishes instantly!
				if (world != null) {
					BlockState worldState = world.getBlockState(bPos);
					if (isDismantle) {
						if (worldState.isAir() || worldState.isReplaceable()) {
							continue; // Already dismantled / cleared!
						}
					} else {
						if (worldState.isOf(block.state().getBlock())) {
							if (com.example.construction.ConstructionSession.isSatisfiedBlockState(worldState, block.state())) {
								continue; // Already placed and matching in world!
							}
						} else if (com.example.construction.ConstructionSession.isSatisfiedBlockState(worldState, block.state())) {
							continue; // Already satisfied by precursor/stem/waterlogged state!
						}
					}
				}

				if (isDismantle) {
					// Dismantle outline: warm red/orange box around remaining blocks to clear
					WorldRenderer.drawBox(matrices, buffer, new Box(bPos), 1.0F, 0.30F, 0.10F, 0.45F);
					continue;
				}

				net.minecraft.item.Item reqItem = hasMissing ? block.getRequiredItem() : net.minecraft.item.Items.AIR;
				boolean isMissingCell = hasMissing && missingData.getEntry(reqItem) != null;

				Block blk = block.state().getBlock();

				if (isMissingCell) {
					if (blk instanceof DoorBlock) {
						if (block.state().get(DoorBlock.HALF) == DoubleBlockHalf.LOWER) {
							Box doorPortalBox = new Box(bPos.getX(), bPos.getY(), bPos.getZ(), bPos.getX() + 1.0D, bPos.getY() + 2.0D, bPos.getZ() + 1.0D);
							WorldRenderer.drawBox(matrices, buffer, doorPortalBox, missR, missG, missB, missA);
							if (bPos.equals(targetedMissingPos)) {
								WorldRenderer.drawBox(matrices, buffer, doorPortalBox.expand(0.008D), 1.0F, 0.78F, 0.18F, 0.98F);
							}
						}
						continue;
					}
					List<Box> coveringBoxes = resolveCoveringBoxes(block.state(), false);
					if (coveringBoxes.isEmpty()) {
						WorldRenderer.drawBox(matrices, buffer, new Box(bPos), missR, missG, missB, missA);
					} else {
						WorldRenderer.drawBox(matrices, buffer, new Box(bPos), missR, missG, missB, missA * 0.45F);
						for (Box sub : coveringBoxes) {
							WorldRenderer.drawBox(matrices, buffer, contractSafe(sub, bPos.getX(), bPos.getY(), bPos.getZ()), missR, Math.min(1.0F, missG + 0.10F), missB, missA);
						}
					}
					if (bPos.equals(targetedMissingPos)) {
						WorldRenderer.drawBox(matrices, buffer, new Box(bPos).expand(0.008D), 1.0F, 0.78F, 0.18F, 0.98F);
					}
					continue;
				}

				if (!renderNormalCells) {
					continue;
				}

				// Modded blocks stay default 1x1x1 blue box only
				if (!isVanillaBlock(blk)) {
					WorldRenderer.drawBox(matrices, buffer, new Box(bPos), 0.0F, 0.72F, 0.95F, 0.30F);
					continue;
				}

				// 🚪 DOORS: Bright Emerald Green full 2-block portal box
				if (blk instanceof DoorBlock) {
					if (block.state().get(DoorBlock.HALF) == DoubleBlockHalf.LOWER) {
						Box doorPortalBox = new Box(bPos.getX(), bPos.getY(), bPos.getZ(), bPos.getX() + 1.0D, bPos.getY() + 2.0D, bPos.getZ() + 1.0D);
						WorldRenderer.drawBox(matrices, buffer, doorPortalBox, 0.0F, 1.0F, 0.53F, 0.90F);
					}
					continue;
				}

				float colR;
				float colG;
				float colB;
				float colA;

				// 🏮 LIGHTING: Warm Amber Gold
				if (blk instanceof LanternBlock || blk instanceof TorchBlock || blk instanceof WallTorchBlock || blk instanceof CampfireBlock ||
					blk == Blocks.GLOWSTONE || blk == Blocks.SEA_LANTERN || blk == Blocks.OCHRE_FROGLIGHT || blk == Blocks.VERDANT_FROGLIGHT ||
					blk == Blocks.PEARLESCENT_FROGLIGHT || blk instanceof RedstoneLampBlock || blk instanceof EndRodBlock) {
					colR = 1.0F; colG = 0.80F; colB = 0.0F; colA = 0.70F;
				}
				// 📦 CONTAINERS, BEDS & WORKSTATIONS: Arcane Purple
				else if (blk instanceof BedBlock || blk == Blocks.CHEST || blk == Blocks.TRAPPED_CHEST || blk == Blocks.BARREL ||
					blk == Blocks.FURNACE || blk == Blocks.BLAST_FURNACE || blk == Blocks.SMOKER ||
					blk == Blocks.CRAFTING_TABLE || blk instanceof AnvilBlock ||
					blk == Blocks.GRINDSTONE || blk == Blocks.SMITHING_TABLE || blk == Blocks.LOOM || blk == Blocks.CARTOGRAPHY_TABLE ||
					blk == Blocks.BREWING_STAND || blk == Blocks.ENCHANTING_TABLE || blk == Blocks.ENDER_CHEST ||
					blk == Blocks.HOPPER || blk == Blocks.DISPENSER || blk == Blocks.DROPPER || blk instanceof ShulkerBoxBlock) {
					colR = 0.70F; colG = 0.25F; colB = 1.0F; colA = 0.75F;
				}
				// 🏠 ROOFING, STAIRS & SLABS: Soft Ice Blue
				else if (blk instanceof StairsBlock || blk instanceof SlabBlock) {
					colR = 0.45F; colG = 0.75F; colB = 1.0F; colA = 0.55F;
				}
				// 🛡 DEFENSES, WALLS, FENCES & GATES: Arcane Orange-Gold
				else if (blk instanceof WallBlock || blk instanceof FenceBlock || blk instanceof FenceGateBlock || blk == Blocks.IRON_BARS) {
					colR = 1.0F; colG = 0.60F; colB = 0.15F; colA = 0.55F;
				}
				// 🪟 WINDOWS & GLASS: Crystal Cyan
				else if (blk == Blocks.GLASS || blk instanceof StainedGlassBlock || blk instanceof PaneBlock || blk instanceof TintedGlassBlock) {
					colR = 0.30F; colG = 0.95F; colB = 0.90F; colA = 0.40F;
				}
				// 🧱 GENERAL WALLS & FOUNDATION: Neon Cyan Blue
				else {
					colR = r * 0.8F; colG = g * 0.8F; colB = b * 0.8F; colA = 0.30F;
				}

				List<Box> coveringBoxes = resolveCoveringBoxes(block.state(), false);
				if (coveringBoxes.isEmpty()) {
					WorldRenderer.drawBox(matrices, buffer, new Box(bPos), colR, colG, colB, colA);
				} else {
					// Keep outer blue cell box and highlight non-full shaped blocks inside in bright yellow for clear contrast
					WorldRenderer.drawBox(matrices, buffer, new Box(bPos), 0.0F, 0.72F, 1.0F, 0.20F);
					for (Box sub : coveringBoxes) {
						WorldRenderer.drawBox(matrices, buffer, contractSafe(sub, bPos.getX(), bPos.getY(), bPos.getZ()), 1.0F, 0.86F, 0.12F, 0.80F);
					}
				}
			}
		}

		if (renderNormalCells) {
			// Gold origin anchor box
			WorldRenderer.drawBox(matrices, buffer, anchorBox, 1.0F, 0.84F, 0.0F, 0.95F);

			// Main bounding box outline
			WorldRenderer.drawBox(matrices, buffer, renderBox, r, g, b, a);
		}
	}

	/**
	 * Raycasts from the active camera through the crosshair (up to {@link #MAX_MISSING_INSPECT_DISTANCE} blocks,
	 * respecting solid world occlusion) against red missing-resource wireframe cells in active placed blueprints.
	 */
	private static ClientConstructionTracker.TargetedMissingBlock resolveTargetedMissingBlock(
		MinecraftClient client,
		Camera camera,
		Collection<ClientConstructionTracker.ActiveSessionClientData> activeSessions
	) {
		if (client == null || client.world == null || client.player == null || camera == null
			|| !ClientConstructionTracker.hasAnyMissingSession()) {
			return null;
		}
		Vec3d start = camera.getPos();
		float pitch = camera.getPitch();
		float yaw = camera.getYaw();
		double f = pitch * 0.017453292D;
		double g = -yaw * 0.017453292D;
		double cosYaw = Math.cos(g);
		double sinYaw = Math.sin(g);
		double cosPitch = Math.cos(f);
		double sinPitch = Math.sin(f);
		double dx = sinYaw * cosPitch;
		double dy = -sinPitch;
		double dz = cosYaw * cosPitch;

		Vec3d end = start.add(dx * MAX_MISSING_INSPECT_DISTANCE, dy * MAX_MISSING_INSPECT_DISTANCE, dz * MAX_MISSING_INSPECT_DISTANCE);
		net.minecraft.block.ShapeContext shapeContext = net.minecraft.block.ShapeContext.of(client.player);
		BlockHitResult worldHit = client.world.raycast(new net.minecraft.world.RaycastContext(
			start,
			end,
			net.minecraft.world.RaycastContext.ShapeType.OUTLINE,
			net.minecraft.world.RaycastContext.FluidHandling.NONE,
			shapeContext
		));
		double worldHitDist = (worldHit != null && worldHit.getType() == HitResult.Type.BLOCK)
			? Math.sqrt(worldHit.getPos().squaredDistanceTo(start))
			: MAX_MISSING_INSPECT_DISTANCE;
		BlockPos worldHitBlockPos = (worldHit != null && worldHit.getType() == HitResult.Type.BLOCK)
			? worldHit.getBlockPos()
			: null;

		ClientConstructionTracker.TargetedMissingBlock bestHit = null;
		double bestDist = MAX_MISSING_INSPECT_DISTANCE + 1.0D;

		for (ClientConstructionTracker.ActiveSessionClientData sessionData : activeSessions) {
			if (sessionData == null || sessionData.isDismantle()) {
				continue;
			}
			ClientConstructionTracker.MissingSessionData missingData = ClientConstructionTracker.getMissingData(sessionData.sessionId());
			if (missingData == null || !missingData.hasAnyMissing()) {
				continue;
			}

			StructureBlueprint bp = BlueprintRegistry.get(sessionData.blueprintId()).orElse(null);
			if (bp != null && bp.getBlockCount() > 0) {
				StructureBlueprint rotatedBp = bp.rotate(sessionData.rotation());
				BlockBox localBox = rotatedBp.getBoundingBox();
				BlockPos anchor = sessionData.anchorPos();
				double sMinX = anchor.getX() + localBox.getMinX();
				double sMinY = anchor.getY() + localBox.getMinY();
				double sMinZ = anchor.getZ() + localBox.getMinZ();
				double sMaxX = anchor.getX() + localBox.getMaxX() + 1.0D;
				double sMaxY = anchor.getY() + localBox.getMaxY() + 1.0D;
				double sMaxZ = anchor.getZ() + localBox.getMaxZ() + 1.0D;
				double boxT = intersectRayAabb(start.x, start.y, start.z, dx, dy, dz, sMinX, sMinY, sMinZ, sMaxX, sMaxY, sMaxZ, bestDist);
				if (boxT < 0.0D || boxT > worldHitDist + 1.05D) {
					continue;
				}

				for (BlueprintBlock block : rotatedBp.getBlocks()) {
					if (block == null || block.state() == null || block.state().isAir()) {
						continue;
					}
					net.minecraft.item.Item reqItem = block.getRequiredItem();
					ClientConstructionTracker.MissingEntryClientData entry = missingData.getEntry(reqItem);
					if (entry == null) {
						continue;
					}
					BlockPos bPos = anchor.add(block.offset());
					if (block.state().getBlock() instanceof DoorBlock && block.state().get(DoorBlock.HALF) == DoubleBlockHalf.UPPER) {
						continue;
					}
					BlockState worldState = client.world.getBlockState(bPos);
					if (com.example.construction.ConstructionSession.isSatisfiedBlockState(worldState, block.state())) {
						continue;
					}
					boolean isLowerDoor = (block.state().getBlock() instanceof DoorBlock && block.state().get(DoorBlock.HALF) == DoubleBlockHalf.LOWER);
					double cMaxY = isLowerDoor ? bPos.getY() + 2.0D : bPos.getY() + 1.0D;
					double hitT = intersectRayAabb(start.x, start.y, start.z, dx, dy, dz, bPos.getX(), bPos.getY(), bPos.getZ(), bPos.getX() + 1.0D, cMaxY, bPos.getZ() + 1.0D, bestDist);
					if (hitT >= 0.0D && hitT < bestDist) {
						boolean visible = hitT <= worldHitDist + 0.05D
							|| bPos.equals(worldHitBlockPos)
							|| (isLowerDoor && bPos.up().equals(worldHitBlockPos));
						if (visible) {
							bestDist = hitT;
							bestHit = new ClientConstructionTracker.TargetedMissingBlock(
								sessionData.sessionId(),
								bPos.toImmutable(),
								entry.itemId(),
								entry.missingCount(),
								missingData.blueprintName()
							);
						}
					}
				}
			} else if (sessionData.sizeX() > 0 && sessionData.sizeY() > 0 && sessionData.sizeZ() > 0) {
				ClientConstructionTracker.MissingEntryClientData singleMissing = missingData.getSingleEntryIfOnlyOne();
				if (singleMissing == null) {
					continue;
				}
				int minX = sessionData.anchorPos().getX();
				int minY = sessionData.anchorPos().getY();
				int minZ = sessionData.anchorPos().getZ();
				int maxX = minX + sessionData.sizeX() - 1;
				int maxY = minY + sessionData.sizeY() - 1;
				int maxZ = minZ + sessionData.sizeZ() - 1;
				long volume = (long) sessionData.sizeX() * sessionData.sizeY() * sessionData.sizeZ();
				if (volume > ClientBuildCaptureTracker.MAX_VOLUME) {
					continue;
				}
				double boxT = intersectRayAabb(start.x, start.y, start.z, dx, dy, dz, minX, minY, minZ, maxX + 1.0D, maxY + 1.0D, maxZ + 1.0D, bestDist);
				if (boxT < 0.0D || boxT > worldHitDist + 1.05D) {
					continue;
				}
				// Ray-march along camera ray through the bounding box instead of scanning the entire 3D volume
				double tStart = Math.max(0.0D, boxT);
				double tLimit = Math.min(bestDist, worldHitDist + 0.05D);
				int prevX = Integer.MIN_VALUE;
				int prevY = Integer.MIN_VALUE;
				int prevZ = Integer.MIN_VALUE;
				BlockPos.Mutable mut = new BlockPos.Mutable();
				for (double t = tStart; t <= tLimit; t += 0.25D) {
					int x = (int) Math.floor(start.x + dx * t);
					int y = (int) Math.floor(start.y + dy * t);
					int z = (int) Math.floor(start.z + dz * t);
					if (x == prevX && y == prevY && z == prevZ) {
						continue;
					}
					prevX = x;
					prevY = y;
					prevZ = z;
					if (x < minX || x > maxX || y < minY || y > maxY || z < minZ || z > maxZ) {
						if (t > boxT + 0.5D) {
							break;
						}
						continue;
					}
					mut.set(x, y, z);
					BlockState worldState = client.world.getBlockState(mut);
					if (!worldState.isAir() && !worldState.isReplaceable()) {
						continue;
					}
					double hitT = intersectRayAabb(start.x, start.y, start.z, dx, dy, dz, x, y, z, x + 1.0D, y + 1.0D, z + 1.0D, bestDist);
					if (hitT >= 0.0D && hitT < bestDist && hitT <= worldHitDist + 0.05D) {
						bestDist = hitT;
						bestHit = new ClientConstructionTracker.TargetedMissingBlock(
							sessionData.sessionId(),
							mut.toImmutable(),
							singleMissing.itemId(),
							singleMissing.missingCount(),
							missingData.blueprintName()
						);
						break;
					}
				}
			}
		}

		return bestHit;
	}

	/**
	 * Resolves the active non-dismantle construction session currently under the player's crosshair
	 * (checking targeted red missing-resource cells first, then active blueprint/area bounding boxes up to 96m).
	 */
	public static ClientConstructionTracker.ActiveSessionClientData resolveTargetedActiveBuildSession(MinecraftClient client) {
		if (client == null || client.world == null || client.player == null) {
			return null;
		}
		ClientConstructionTracker.TargetedMissingBlock targetedMissing = ClientConstructionTracker.getTargetedMissingBlock();
		if (targetedMissing != null) {
			ClientConstructionTracker.ActiveSessionClientData s = ClientConstructionTracker.getSession(targetedMissing.sessionId());
			if (s != null && !s.isDismantle()) {
				return s;
			}
		}

		Collection<ClientConstructionTracker.ActiveSessionClientData> sessions = ClientConstructionTracker.getActiveSessions();
		if (sessions.isEmpty()) {
			return null;
		}
		Camera camera = client.gameRenderer != null ? client.gameRenderer.getCamera() : null;
		if (camera == null) {
			return null;
		}
		Vec3d start = camera.getPos();
		float pitch = camera.getPitch();
		float yaw = camera.getYaw();
		double f = pitch * 0.017453292D;
		double g = -yaw * 0.017453292D;
		double cosYaw = Math.cos(g);
		double sinYaw = Math.sin(g);
		double cosPitch = Math.cos(f);
		double sinPitch = Math.sin(f);
		double dx = sinYaw * cosPitch;
		double dy = -sinPitch;
		double dz = cosYaw * cosPitch;

		double maxRange = 96.0D;
		Vec3d end = start.add(dx * maxRange, dy * maxRange, dz * maxRange);
		BlockHitResult worldHit = client.world.raycast(new net.minecraft.world.RaycastContext(
			start,
			end,
			net.minecraft.world.RaycastContext.ShapeType.OUTLINE,
			net.minecraft.world.RaycastContext.FluidHandling.NONE,
			net.minecraft.block.ShapeContext.of(client.player)
		));
		double worldHitDist = (worldHit != null && worldHit.getType() == HitResult.Type.BLOCK)
			? Math.sqrt(worldHit.getPos().squaredDistanceTo(start))
			: maxRange;

		ClientConstructionTracker.ActiveSessionClientData best = null;
		double bestDist = maxRange + 1.0D;
		for (ClientConstructionTracker.ActiveSessionClientData s : sessions) {
			if (s == null || s.isDismantle() || s.anchorPos() == null) continue;
			double minX, minY, minZ, maxX, maxY, maxZ;
			StructureBlueprint bp = BlueprintRegistry.get(s.blueprintId()).orElse(null);
			if (bp != null && bp.getBlockCount() > 0) {
				BlockBox localBox = bp.rotate(s.rotation()).getBoundingBox();
				minX = s.anchorPos().getX() + localBox.getMinX();
				minY = s.anchorPos().getY() + localBox.getMinY();
				minZ = s.anchorPos().getZ() + localBox.getMinZ();
				maxX = s.anchorPos().getX() + localBox.getMaxX() + 1.0D;
				maxY = s.anchorPos().getY() + localBox.getMaxY() + 1.0D;
				maxZ = s.anchorPos().getZ() + localBox.getMaxZ() + 1.0D;
			} else if (s.sizeX() > 0 && s.sizeY() > 0 && s.sizeZ() > 0) {
				minX = s.anchorPos().getX();
				minY = s.anchorPos().getY();
				minZ = s.anchorPos().getZ();
				maxX = minX + s.sizeX();
				maxY = minY + s.sizeY();
				maxZ = minZ + s.sizeZ();
			} else {
				continue;
			}
			double hitT = intersectRayAabb(start.x, start.y, start.z, dx, dy, dz, minX, minY, minZ, maxX, maxY, maxZ, bestDist);
			if (hitT >= 0.0D && hitT <= worldHitDist + 0.55D && hitT < bestDist) {
				bestDist = hitT;
				best = s;
			}
		}
		return best;
	}

	/**
	 * Pure slab ray-AABB intersection helper returning non-negative entry distance along normalized ray {@code (dx, dy, dz)},
	 * or {@code -1.0D} if there is no intersection within {@code [0, maxDist]}.
	 */
	public static double intersectRayAabb(
		double ox,
		double oy,
		double oz,
		double dx,
		double dy,
		double dz,
		double minX,
		double minY,
		double minZ,
		double maxX,
		double maxY,
		double maxZ,
		double maxDist
	) {
		double tMin = 0.0D;
		double tMax = maxDist;

		double[] o = { ox, oy, oz };
		double[] d = { dx, dy, dz };
		double[] bMin = { minX, minY, minZ };
		double[] bMax = { maxX, maxY, maxZ };

		for (int axis = 0; axis < 3; axis++) {
			if (Math.abs(d[axis]) < 1.0E-9D) {
				if (o[axis] < bMin[axis] || o[axis] > bMax[axis]) {
					return -1.0D;
				}
			} else {
				double invD = 1.0D / d[axis];
				double t1 = (bMin[axis] - o[axis]) * invD;
				double t2 = (bMax[axis] - o[axis]) * invD;
				if (t1 > t2) {
					double tmp = t1;
					t1 = t2;
					t2 = tmp;
				}
				tMin = Math.max(tMin, t1);
				tMax = Math.min(tMax, t2);
				if (tMin > tMax) {
					return -1.0D;
				}
			}
		}
		return tMin <= maxDist ? tMin : -1.0D;
	}
}
