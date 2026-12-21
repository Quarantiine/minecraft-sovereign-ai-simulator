package com.example.client.renderer;

import com.example.barrier.BarrierZone;
import com.example.component.BuildingMode;
import com.example.component.CommandMode;
import com.example.item.ModItems;
import com.example.item.custom.CommandScepterItem;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import org.joml.Matrix4f;

/**
 * Client-side 3D holographic wireframe and forcefield renderer for Sovereign Barriers (Barrier Mode).
 * Features:
 * - Ping-pong open chain polyline drafting with dynamic crosshair ghost tether.
 * - Snap-to-close loop detection on Point #1 with vibrant emerald highlight.
 * - Dynamic High-in-the-Sky territory crest billboard (+64 blocks above ground, dynamically higher if build > 50b).
 * - Corner waypoint index badges matching the uniform gold aesthetic.
 */
public class BarrierHologramRenderer {

	private static final float GOLD_R = 1.0F;
	private static final float GOLD_G = 0.75F;
	private static final float GOLD_B = 0.15F;

	public static void register() {
		WorldRenderEvents.AFTER_TRANSLUCENT.register(BarrierHologramRenderer::render);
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

		ClientPlayerEntity player = client.player;
		ItemStack scepterStack = null;
		if (player.getMainHandStack().isOf(ModItems.COMMAND_SCEPTER)) {
			scepterStack = player.getMainHandStack();
		} else if (player.getOffHandStack().isOf(ModItems.COMMAND_SCEPTER)) {
			scepterStack = player.getOffHandStack();
		}

		if (scepterStack == null) {
			return;
		}

		CommandMode mode = CommandScepterItem.getMode(scepterStack);
		BuildingMode bMode = CommandScepterItem.getBuildingMode(scepterStack);
		boolean isBarrierMode = (mode == CommandMode.BUILD && bMode == BuildingMode.BARRIER);
		if (!isBarrierMode) {
			return;
		}

		Vec3d cameraPos = camera.getPos();
		VertexConsumerProvider consumers = context.consumers();
		if (consumers == null) {
			consumers = client.getBufferBuilders().getEntityVertexConsumers();
		}

		matrices.push();
		matrices.translate(-cameraPos.x, -cameraPos.y, -cameraPos.z);

		VertexConsumer lineBuffer = consumers.getBuffer(RenderLayer.getLines());
		MatrixStack.Entry entry = matrices.peek();
		TextRenderer textRenderer = client.textRenderer;

		float pulse = MathHelper.sin(player.age * 0.12F) * 0.15F;
		float alpha = MathHelper.clamp(0.85F + pulse, 0.50F, 1.0F);

		boolean lockChestsMode = ClientProtectedStorageTracker.isLockChestsMode();

		// -------------------------------------------------------------
		// PASS 1: Wireframe and Line Geometry (RenderLayer.getLines)
		// -------------------------------------------------------------
		BlockPos movingCursorTarget = null;
		boolean isMovingNode = !lockChestsMode && ClientBarrierTracker.isMovingNode();
		if (isMovingNode) {
			HitResult moveHit = com.example.client.camera.TacticalBuildCameraController.getCameraTargetedBlock(client, 96.0F);
			if (!(moveHit instanceof BlockHitResult bhr) || bhr.getType() != HitResult.Type.BLOCK) {
				moveHit = client.crosshairTarget;
			}
			if (moveHit instanceof BlockHitResult bHit && bHit.getType() == HitResult.Type.BLOCK) {
				BlockPos clicked = bHit.getBlockPos();
				movingCursorTarget = (client.world != null && client.world.getBlockState(clicked).isReplaceable())
					? clicked
					: (bHit.getSide() != null ? clicked.offset(bHit.getSide()) : clicked.up());
			}
		}

		List<BarrierZone> confirmed = ClientBarrierTracker.getConfirmedZones();
		for (BarrierZone zone : confirmed) {
			if (zone.isSealed() && zone.getNodeCount() >= 2) {
				if (isMovingNode && zone.getId() == ClientBarrierTracker.getMovingZoneId() && movingCursorTarget != null) {
					java.util.List<BlockPos> previewNodes = new java.util.ArrayList<>(zone.getNodes());
					int moveIdx = ClientBarrierTracker.getMovingNodeIndex();
					if (moveIdx >= 0 && moveIdx < previewNodes.size()) {
						previewNodes.set(moveIdx, movingCursorTarget);
					}
					renderZoneWireframe(entry, lineBuffer, matrices, previewNodes, zone.getMinY(), zone.getMaxY(), true, 0.90F);
					WorldRenderer.drawBox(matrices, lineBuffer, new Box(movingCursorTarget).expand(0.06D), 0.20F, 0.95F, 1.0F, 1.0F);
					BlockPos origPos = ClientBarrierTracker.getMovingOriginalPos();
					if (origPos != null) {
						WorldRenderer.drawBox(matrices, lineBuffer, new Box(origPos).expand(0.02D), 1.0F, 0.35F, 0.35F, 0.65F);
					}
				} else {
					renderZoneWireframe(entry, lineBuffer, matrices, zone.getNodes(), zone.getMinY(), zone.getMaxY(), true, isBarrierMode ? 0.65F : 0.35F);
				}
			}
		}

		List<BlockPos> pending = isBarrierMode ? ClientBarrierTracker.getPendingNodes() : java.util.Collections.emptyList();
		boolean snapToClose = false;
		Vec3d ghostTarget = null;
		BlockPos p0 = null;

		if (isBarrierMode && !pending.isEmpty()) {
			int minY = ClientBarrierTracker.getMinY();
			int maxY = ClientBarrierTracker.getMaxY();
			// Open chain drafting (closedLoop = false)
			renderZoneWireframe(entry, lineBuffer, matrices, pending, minY, maxY, false, alpha);

			// Render Crosshair Ghost Line Tether (Ping-Pong Ghost View) unless Lock Chests mode disables barrier placement
			if (!lockChestsMode) {
				BlockPos lastPos = pending.get(pending.size() - 1);
				HitResult crossHit = client.crosshairTarget;

				if (crossHit instanceof BlockHitResult bHit && bHit.getType() == HitResult.Type.BLOCK) {
					BlockPos clicked = bHit.getBlockPos();
					BlockPos target = (client.world != null && client.world.getBlockState(clicked).isReplaceable())
						? clicked
						: (bHit.getSide() != null ? clicked.offset(bHit.getSide()) : clicked.up());
					ghostTarget = new Vec3d(target.getX() + 0.5D, target.getY() + 0.05D, target.getZ() + 0.5D);

					BlockPos closeTarget = ClientBarrierTracker.findCloseTarget(target, clicked);
					if (closeTarget != null) {
						snapToClose = true;
						p0 = closeTarget;
						ghostTarget = new Vec3d(p0.getX() + 0.5D, p0.getY() + 0.05D, p0.getZ() + 0.5D);
					}
				} else if (player != null) {
					Vec3d eye = player.getEyePos();
					Vec3d rot = player.getRotationVec(1.0F);
					ghostTarget = eye.add(rot.multiply(6.0D));
				}

				if (ghostTarget != null) {
					Vec3d start = new Vec3d(lastPos.getX() + 0.5D, lastPos.getY() + 0.05D, lastPos.getZ() + 0.5D);
					if (snapToClose && p0 != null) {
						// Vibrant emerald pulse when snapping onto Point 1 to seal
						float snapAlpha = MathHelper.clamp(0.85F + MathHelper.sin(player.age * 0.25F) * 0.2F, 0.4F, 1.0F);
						drawVectorLine(entry, lineBuffer, start, ghostTarget, 0.2F, 1.0F, 0.4F, snapAlpha);

						// Snap indicator beacon on Point 1
						Box snapBox = new Box(p0).expand(0.08D);
						WorldRenderer.drawBox(matrices, lineBuffer, snapBox, 0.2F, 1.0F, 0.4F, snapAlpha);
					} else {
						// Soft gold ghost line showing next wall segment
						drawVectorLine(entry, lineBuffer, start, ghostTarget, GOLD_R, GOLD_G, GOLD_B, 0.55F + pulse * 0.2F);
					}
				}
			}
		}

		BlockPos hoveredConfirmed = null;
		if (isBarrierMode && !lockChestsMode && pending.isEmpty()) {
			BlockPos clicked = null;
			BlockPos target = null;
			if (client.crosshairTarget instanceof BlockHitResult bHit && bHit.getType() == HitResult.Type.BLOCK) {
				clicked = bHit.getBlockPos();
				target = (client.world != null && client.world.getBlockState(clicked).isReplaceable())
					? clicked
					: (bHit.getSide() != null ? clicked.offset(bHit.getSide()) : clicked.up());
			}
			hoveredConfirmed = ClientBarrierTracker.findConfirmedNodeAt(target, clicked);
			if (hoveredConfirmed != null) {
				Box hoverBox = new Box(hoveredConfirmed).expand(0.08D);
				WorldRenderer.drawBox(matrices, lineBuffer, hoverBox, 1.0F, 0.65F, 0.0F, 0.85F);
			}
		}

		// Locked (red), Take-Only (amber), & Open (green) Storage Containers
		java.util.Set<BlockPos> rawLockedContainers = ClientProtectedStorageTracker.getLockedPositions();
		java.util.Set<BlockPos> lockedContainers = new java.util.HashSet<>();
		for (BlockPos lockedPos : rawLockedContainers) {
			if (client.world == null || client.world.getChunkManager().getWorldChunk(lockedPos.getX() >> 4, lockedPos.getZ() >> 4, false) == null) {
				continue;
			}
			lockedContainers.addAll(com.example.barrier.ProtectedStorageManager.resolveContainerPositions(client.world, lockedPos));
		}
		for (BlockPos lockedPos : lockedContainers) {
			Box lockBox = new Box(lockedPos).expand(0.03D);
			WorldRenderer.drawBox(matrices, lineBuffer, lockBox, 1.0F, 0.22F, 0.22F, alpha);
			WorldRenderer.drawBox(matrices, lineBuffer, lockBox.shrink(0.08D, 0.08D, 0.08D), 1.0F, 0.55F, 0.20F, alpha * 0.75F);
		}
		java.util.Set<BlockPos> rawTakeOnlyContainers = ClientProtectedStorageTracker.getTakeOnlyPositions();
		java.util.Set<BlockPos> takeOnlyContainers = new java.util.HashSet<>();
		for (BlockPos takeOnlyPos : rawTakeOnlyContainers) {
			if (client.world == null || client.world.getChunkManager().getWorldChunk(takeOnlyPos.getX() >> 4, takeOnlyPos.getZ() >> 4, false) == null) {
				continue;
			}
			for (BlockPos resolved : com.example.barrier.ProtectedStorageManager.resolveContainerPositions(client.world, takeOnlyPos)) {
				if (!lockedContainers.contains(resolved)) {
					takeOnlyContainers.add(resolved);
				}
			}
		}
		for (BlockPos takeOnlyPos : takeOnlyContainers) {
			Box takeOnlyBox = new Box(takeOnlyPos).expand(0.03D);
			WorldRenderer.drawBox(matrices, lineBuffer, takeOnlyBox, 1.0F, 0.78F, 0.12F, alpha);
			WorldRenderer.drawBox(matrices, lineBuffer, takeOnlyBox.shrink(0.08D, 0.08D, 0.08D), 1.0F, 0.90F, 0.35F, alpha * 0.70F);
		}
		// Filtered containers (cyan outer accent ring; independent of Open / Take-Only / Locked)
		java.util.Set<BlockPos> rawFilteredContainers = ClientProtectedStorageTracker.getFilteredPositions();
		java.util.Set<BlockPos> filteredContainers = new java.util.HashSet<>();
		java.util.Set<BlockPos> filteredOpenContainers = new java.util.HashSet<>();
		for (BlockPos filteredPos : rawFilteredContainers) {
			if (client.world == null || client.world.getChunkManager().getWorldChunk(filteredPos.getX() >> 4, filteredPos.getZ() >> 4, false) == null) {
				continue;
			}
			for (BlockPos resolved : com.example.barrier.ProtectedStorageManager.resolveContainerPositions(client.world, filteredPos)) {
				filteredContainers.add(resolved);
				if (!lockedContainers.contains(resolved) && !takeOnlyContainers.contains(resolved)) {
					filteredOpenContainers.add(resolved);
				}
			}
		}
		for (BlockPos filteredOpenPos : filteredOpenContainers) {
			Box openFilteredBox = new Box(filteredOpenPos).expand(0.02D);
			WorldRenderer.drawBox(matrices, lineBuffer, openFilteredBox, 0.20F, 0.85F, 0.45F, alpha * 0.78F);
		}
		for (BlockPos filteredPos : filteredContainers) {
			Box filterHalo = new Box(filteredPos).expand(0.048D);
			WorldRenderer.drawBox(matrices, lineBuffer, filterHalo, 0.20F, 0.88F, 1.0F, alpha * 0.88F);
		}
		java.util.Set<BlockPos> drainOpenContainers = new java.util.HashSet<>();
		java.util.Set<BlockPos> drainIconRoots = new java.util.LinkedHashSet<>();
		java.util.Set<BlockPos> seenDrainIcons = new java.util.HashSet<>();
		for (BlockPos drainPos : ClientProtectedStorageTracker.getDrainPositions()) {
			if (client.world == null || client.world.getChunkManager().getWorldChunk(drainPos.getX() >> 4, drainPos.getZ() >> 4, false) == null) {
				continue;
			}
			for (BlockPos resolved : com.example.barrier.ProtectedStorageManager.resolveContainerPositions(client.world, drainPos)) {
				if (!lockedContainers.contains(resolved) && !takeOnlyContainers.contains(resolved) && !filteredContainers.contains(resolved)) {
					drainOpenContainers.add(resolved);
				}
			}
			if (!seenDrainIcons.contains(drainPos) && ClientProtectedStorageTracker.isDrainEnabled(client.world, drainPos)) {
				java.util.List<BlockPos> group = com.example.barrier.ProtectedStorageManager.resolveContainerPositions(client.world, drainPos);
				seenDrainIcons.addAll(group);
				drainIconRoots.add(drainPos);
			}
		}
		if (client.world != null) {
			float drainAnimTicks = player.age;
			for (BlockPos drainRoot : drainIconRoots) {
				java.util.List<BlockPos> group = com.example.barrier.ProtectedStorageManager.resolveContainerPositions(client.world, drainRoot);
				double sumX = 0.0D, sumZ = 0.0D, maxTopY = Double.NEGATIVE_INFINITY;
				for (BlockPos p : group) {
					sumX += p.getX() + 0.5D;
					sumZ += p.getZ() + 0.5D;
					net.minecraft.block.BlockState st = client.world.getBlockState(p);
					double shapeTop = 1.0D;
					try {
						net.minecraft.util.shape.VoxelShape shape = st.getOutlineShape(client.world, p);
						if (!shape.isEmpty()) {
							shapeTop = MathHelper.clamp(shape.getMax(net.minecraft.util.math.Direction.Axis.Y), 0.5D, 1.0D);
						}
					} catch (Throwable ignored) {
					}
					maxTopY = Math.max(maxTopY, p.getY() + shapeTop);
				}
				int n = Math.max(1, group.size());
				double topY = (maxTopY == Double.NEGATIVE_INFINITY ? (drainRoot.getY() + 1.0D) : maxTopY) + 0.03D;
				renderDrainFunnelIcon(entry, lineBuffer, sumX / n, topY, sumZ / n, drainAnimTicks, alpha);
			}
		}
		if (client.world != null) {
			BlockPos camCenter = BlockPos.ofFloored(cameraPos);
			int centerChunkX = camCenter.getX() >> 4;
			int centerChunkZ = camCenter.getZ() >> 4;
			for (int cx = centerChunkX - 2; cx <= centerChunkX + 2; cx++) {
				for (int cz = centerChunkZ - 2; cz <= centerChunkZ + 2; cz++) {
					net.minecraft.world.chunk.WorldChunk chunk = client.world.getChunkManager().getWorldChunk(cx, cz, false);
					if (chunk == null) continue;
					for (java.util.Map.Entry<BlockPos, net.minecraft.block.entity.BlockEntity> beEntry : chunk.getBlockEntities().entrySet()) {
						BlockPos pos = beEntry.getKey();
						if (lockedContainers.contains(pos) || takeOnlyContainers.contains(pos) || filteredOpenContainers.contains(pos)) continue;
						int dx = pos.getX() - camCenter.getX();
						int dy = pos.getY() - camCenter.getY();
						int dz = pos.getZ() - camCenter.getZ();
						if (dx * dx + dz * dz > 32 * 32 || Math.abs(dy) > 32) continue;
						net.minecraft.block.entity.BlockEntity be = beEntry.getValue();
						boolean isStorage = com.example.entity.ai.logistics.MinionInventoryStorageHelper.isAllowedVanillaStorage(be)
							|| com.example.entity.ai.logistics.ModStorageCompat.isModdedStorage(client.world, pos, be);
						if (isStorage) {
							Box unlockedBox = new Box(pos).expand(0.02D);
							WorldRenderer.drawBox(matrices, lineBuffer, unlockedBox, 0.20F, 0.85F, 0.45F, alpha * 0.70F);
						}
					}
				}
			}
		}

		BlockPos hoveredStoragePos = null;
		com.example.barrier.ProtectedStorageManager.StorageAccessMode hoveredStorageMode = com.example.barrier.ProtectedStorageManager.StorageAccessMode.OPEN;
		if (client.world != null) {
			HitResult lockHit = com.example.client.camera.TacticalBuildCameraController.getCameraTargetedBlock(client, 96.0F);
			if (!(lockHit instanceof BlockHitResult bhr) || bhr.getType() != HitResult.Type.BLOCK) {
				lockHit = client.crosshairTarget;
			}
			if (lockHit instanceof BlockHitResult bHit && bHit.getType() == HitResult.Type.BLOCK) {
				BlockPos candidate = bHit.getBlockPos();
				net.minecraft.block.entity.BlockEntity be = client.world.getBlockEntity(candidate);
				boolean isStorage = com.example.entity.ai.logistics.MinionInventoryStorageHelper.isAllowedVanillaStorage(be)
					|| com.example.entity.ai.logistics.ModStorageCompat.isModdedStorage(client.world, candidate, be);
				if (isStorage) {
					hoveredStoragePos = candidate;
					hoveredStorageMode = lockedContainers.contains(candidate)
						? com.example.barrier.ProtectedStorageManager.StorageAccessMode.LOCKED
						: (takeOnlyContainers.contains(candidate)
							? com.example.barrier.ProtectedStorageManager.StorageAccessMode.TAKE_ONLY
							: com.example.barrier.ProtectedStorageManager.StorageAccessMode.OPEN);
					if (lockChestsMode) {
						float hr = hoveredStorageMode == com.example.barrier.ProtectedStorageManager.StorageAccessMode.OPEN ? 0.25F : 1.0F;
						float hg = switch (hoveredStorageMode) {
							case LOCKED -> 0.35F;
							case TAKE_ONLY -> 0.85F;
							case OPEN -> 0.95F;
						};
						float hb = switch (hoveredStorageMode) {
							case LOCKED -> 0.20F;
							case TAKE_ONLY -> 0.15F;
							case OPEN -> 0.45F;
						};
						WorldRenderer.drawBox(matrices, lineBuffer, new Box(candidate).expand(0.06D), hr, hg, hb, 0.95F);
					}
				}
			}
		}

		// Flush line rendering before text rendering starts
		if (consumers instanceof VertexConsumerProvider.Immediate immediate) {
			immediate.draw(RenderLayer.getLines());
		}

		// -------------------------------------------------------------
		// PASS 2: Floating Billboards and Holographic Text (TextRenderer)
		// -------------------------------------------------------------
		// 1. Confirmed sealed barrier labels & crests
		for (BarrierZone zone : confirmed) {
			if (zone.isSealed() && zone.getNodeCount() >= 2) {
				List<BlockPos> zNodes = zone.getNodes();
				for (int i = 0; i < zNodes.size(); i++) {
					BlockPos pos = zNodes.get(i);
					String tag = "§6[ " + zone.getName() + " #" + (i + 1) + " ]";
					renderBillboardTag(matrices, camera, consumers, textRenderer, tag, pos.getX() + 0.5D, pos.getY() + 1.4D, pos.getZ() + 0.5D);
				}
			}
		}

		com.example.item.custom.ScepterKeybindLabels.Snapshot keys = com.example.client.ClientKeybindLabels.captureCurrent(client);
		if (hoveredConfirmed != null && isBarrierMode) {
			renderBillboardTag(matrices, camera, consumers, textRenderer, "§6✦ [ " + keys.attackFull() + ": Extend | " + keys.useFull() + ": Remove ] ✦", hoveredConfirmed.getX() + 0.5D, hoveredConfirmed.getY() + 1.85D, hoveredConfirmed.getZ() + 0.5D);
		}

		// 2. Active pending barrier node badges
		if (isBarrierMode && !pending.isEmpty()) {
			for (int i = 0; i < pending.size(); i++) {
				BlockPos pos = pending.get(i);
				String tag = (i == 0) ? "§6[ Point 1 • Start ]" : ("§6[ Point " + (i + 1) + " ]");
				renderBillboardTag(matrices, camera, consumers, textRenderer, tag, pos.getX() + 0.5D, pos.getY() + 1.4D, pos.getZ() + 0.5D);
			}

			if (snapToClose && p0 != null) {
				renderBillboardTag(matrices, camera, consumers, textRenderer, "§a✦ [ " + keys.attackFull() + " to Close & Seal ] ✦", p0.getX() + 0.5D, p0.getY() + 1.85D, p0.getZ() + 0.5D);
			}
		}

		// 3. Locked / Take-Only / Filtered-Open / Drain-Open / hovered storage container badges (only in loaded chunks, once per double chest)
		renderContainerStatusBadges(matrices, camera, consumers, textRenderer, client.world, lockedContainers, "§c[🔒 Locked", "§c]");
		renderContainerStatusBadges(matrices, camera, consumers, textRenderer, client.world, takeOnlyContainers, "§6[📥 Take Only", "§6]");
		renderContainerStatusBadges(matrices, camera, consumers, textRenderer, client.world, filteredOpenContainers, "§a[🔓 Open", "§a]");
		renderContainerStatusBadges(matrices, camera, consumers, textRenderer, client.world, drainOpenContainers, "§a[🔓 Open", "§a]");
		if (hoveredStoragePos != null) {
			String modKey = keys.modKey();
			boolean hoveredHasFilter = ClientProtectedStorageTracker.hasItemFilter(client.world, hoveredStoragePos);
			boolean hoveredHasDrain = ClientProtectedStorageTracker.isDrainEnabled(client.world, hoveredStoragePos);
			boolean hoveredIsLocked = hoveredStorageMode == com.example.barrier.ProtectedStorageManager.StorageAccessMode.LOCKED;
			boolean hoveredIsShulker = client.world.getBlockEntity(hoveredStoragePos) instanceof net.minecraft.block.entity.ShulkerBoxBlockEntity;
			boolean hoveredHasStaticBadge = hoveredStorageMode != com.example.barrier.ProtectedStorageManager.StorageAccessMode.OPEN
				|| hoveredHasFilter
				|| hoveredHasDrain;
			String filterHintAction;
			if (hoveredHasFilter) {
				filterHintAction = (hoveredIsLocked || hoveredIsShulker) ? "Edit Filter" : "Edit Filter / Drain";
			} else if (hoveredIsLocked || hoveredIsShulker) {
				filterHintAction = "Filter Items";
			} else if (hoveredHasDrain) {
				filterHintAction = "Filter / Edit Drain";
			} else {
				filterHintAction = "Filter / Drain";
			}
			String filterHintTag = "§b[" + modKey + "+" + keys.attackShort() + " → " + filterHintAction + "]";
			if (lockChestsMode) {
				ClientProtectedStorageTracker.ChestInteractMode brushMode = ClientProtectedStorageTracker.getChestInteractMode();
				String actionTag;
				if (brushMode == ClientProtectedStorageTracker.ChestInteractMode.TAKE_ONLY) {
					actionTag = hoveredStorageMode == com.example.barrier.ProtectedStorageManager.StorageAccessMode.TAKE_ONLY
						? "§a[" + keys.attackFull() + " → Open]"
						: "§6[" + keys.attackFull() + " → Take Only]";
				} else {
					actionTag = hoveredStorageMode == com.example.barrier.ProtectedStorageManager.StorageAccessMode.LOCKED
						? "§a[" + keys.attackFull() + " → Open]"
						: "§c[" + keys.attackFull() + " → Lock]";
				}
				double actionY = hoveredHasStaticBadge ? 1.55D : 1.25D;
				renderBillboardTag(matrices, camera, consumers, textRenderer, actionTag,
					hoveredStoragePos.getX() + 0.5D, hoveredStoragePos.getY() + actionY, hoveredStoragePos.getZ() + 0.5D);
				renderBillboardTag(matrices, camera, consumers, textRenderer, filterHintTag,
					hoveredStoragePos.getX() + 0.5D, hoveredStoragePos.getY() + actionY + 0.30D, hoveredStoragePos.getZ() + 0.5D);
			} else {
				if (hoveredStorageMode != com.example.barrier.ProtectedStorageManager.StorageAccessMode.OPEN) {
					double actionY = hoveredHasStaticBadge ? 1.55D : 1.25D;
					renderBillboardTag(matrices, camera, consumers, textRenderer, "§a[" + keys.attackFull() + " → Open]",
						hoveredStoragePos.getX() + 0.5D, hoveredStoragePos.getY() + actionY, hoveredStoragePos.getZ() + 0.5D);
					renderBillboardTag(matrices, camera, consumers, textRenderer, filterHintTag,
						hoveredStoragePos.getX() + 0.5D, hoveredStoragePos.getY() + actionY + 0.30D, hoveredStoragePos.getZ() + 0.5D);
				} else {
					if (!hoveredHasStaticBadge) {
						renderBillboardTag(matrices, camera, consumers, textRenderer, "§a[🔓 Open]",
							hoveredStoragePos.getX() + 0.5D, hoveredStoragePos.getY() + 1.25D, hoveredStoragePos.getZ() + 0.5D);
					}
					renderBillboardTag(matrices, camera, consumers, textRenderer, filterHintTag,
						hoveredStoragePos.getX() + 0.5D, hoveredStoragePos.getY() + 1.55D, hoveredStoragePos.getZ() + 0.5D);
				}
			}
		}

		matrices.pop();

		// CRITICAL: Flush all vertex consumers so text and geometry render to screen
		if (consumers instanceof VertexConsumerProvider.Immediate immediate) {
			immediate.draw();
		}
	}

	private static void renderZoneWireframe(
		MatrixStack.Entry entry,
		VertexConsumer buffer,
		MatrixStack matrices,
		List<BlockPos> nodes,
		int minY,
		int maxY,
		boolean closedLoop,
		float alpha
	) {
		int count = nodes.size();
		if (count == 0) return;

		// 1. Node bounding cubes on ground
		for (BlockPos pos : nodes) {
			Box nodeBox = new Box(pos);
			WorldRenderer.drawBox(matrices, buffer, nodeBox, GOLD_R, GOLD_G, GOLD_B, alpha);

			// Inner core
			Box core = nodeBox.shrink(0.15D, 0.15D, 0.15D);
			WorldRenderer.drawBox(matrices, buffer, core, GOLD_R, GOLD_G, GOLD_B, alpha * 0.6F);

			// Vertical laser column through the node from minY to maxY
			Vec3d bottom = new Vec3d(pos.getX() + 0.5D, minY, pos.getZ() + 0.5D);
			Vec3d top = new Vec3d(pos.getX() + 0.5D, maxY + 1.0D, pos.getZ() + 0.5D);
			drawVectorLine(entry, buffer, bottom, top, GOLD_R, GOLD_G, GOLD_B, alpha * 0.7F);
		}

		// 2. Connecting laser vector perimeter segments
		if (count >= 2) {
			int segments = closedLoop ? count : (count - 1);
			for (int i = 0; i < segments; i++) {
				BlockPos p1 = nodes.get(i);
				BlockPos p2 = nodes.get((i + 1) % count);

				// Ground line
				Vec3d g1 = new Vec3d(p1.getX() + 0.5D, p1.getY() + 0.05D, p1.getZ() + 0.5D);
				Vec3d g2 = new Vec3d(p2.getX() + 0.5D, p2.getY() + 0.05D, p2.getZ() + 0.5D);
				drawVectorLine(entry, buffer, g1, g2, GOLD_R, GOLD_G, GOLD_B, alpha);

				// Ceiling line at maxY
				Vec3d c1 = new Vec3d(p1.getX() + 0.5D, maxY + 1.0D, p1.getZ() + 0.5D);
				Vec3d c2 = new Vec3d(p2.getX() + 0.5D, maxY + 1.0D, p2.getZ() + 0.5D);
				drawVectorLine(entry, buffer, c1, c2, GOLD_R, GOLD_G, GOLD_B, alpha * 0.8F);

				// Floor line at minY
				Vec3d f1 = new Vec3d(p1.getX() + 0.5D, minY, p1.getZ() + 0.5D);
				Vec3d f2 = new Vec3d(p2.getX() + 0.5D, minY, p2.getZ() + 0.5D);
				drawVectorLine(entry, buffer, f1, f2, GOLD_R, GOLD_G, GOLD_B, alpha * 0.8F);
			}
		}
	}

	private static void drawVectorLine(
		MatrixStack.Entry entry,
		VertexConsumer buffer,
		Vec3d start,
		Vec3d end,
		float r,
		float g,
		float b,
		float alpha
	) {
		float dx = (float) (end.x - start.x);
		float dy = (float) (end.y - start.y);
		float dz = (float) (end.z - start.z);
		float len = MathHelper.sqrt(dx * dx + dy * dy + dz * dz);
		float nx = len > 0.0001F ? dx / len : 0.0F;
		float ny = len > 0.0001F ? dy / len : 1.0F;
		float nz = len > 0.0001F ? dz / len : 0.0F;

		buffer.vertex(entry, (float) start.x, (float) start.y, (float) start.z)
			.color(r, g, b, alpha)
			.normal(entry, nx, ny, nz);
		buffer.vertex(entry, (float) end.x, (float) end.y, (float) end.z)
			.color(r, g, b, alpha)
			.normal(entry, nx, ny, nz);
	}

	private static void renderBillboardTag(
		MatrixStack matrices,
		Camera camera,
		VertexConsumerProvider consumers,
		TextRenderer textRenderer,
		String text,
		double x,
		double y,
		double z
	) {
		matrices.push();
		matrices.translate(x, y, z);
		matrices.multiply(camera.getRotation());
		matrices.scale(-0.025F, -0.025F, 0.025F);

		float textWidth = textRenderer.getWidth(text);
		Matrix4f matrix = matrices.peek().getPositionMatrix();
		textRenderer.draw(
			Text.literal(text),
			-textWidth / 2.0F,
			0.0F,
			0xFFFFFF,
			true,
			matrix,
			consumers,
			TextRenderer.TextLayerType.SEE_THROUGH,
			0x90000000,
			15728880
		);

		matrices.pop();
	}

	private static void renderContainerStatusBadges(
		MatrixStack matrices,
		Camera camera,
		VertexConsumerProvider consumers,
		TextRenderer textRenderer,
		net.minecraft.world.World world,
		java.util.Set<BlockPos> positions,
		String labelPrefix,
		String labelSuffix
	) {
		if (world == null || positions == null || positions.isEmpty()) return;
		java.util.Set<BlockPos> badged = new java.util.HashSet<>();
		for (BlockPos pos : positions) {
			if (badged.contains(pos) || world.getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4, false) == null) {
				continue;
			}
			java.util.List<BlockPos> group = com.example.barrier.ProtectedStorageManager.resolveContainerPositions(world, pos);
			badged.addAll(group);
			double sumX = 0.0D, sumY = 0.0D, sumZ = 0.0D;
			for (BlockPos p : group) {
				sumX += p.getX() + 0.5D;
				sumY += p.getY() + 1.25D;
				sumZ += p.getZ() + 0.5D;
			}
			int n = Math.max(1, group.size());
			int filterCount = ClientProtectedStorageTracker.getAllowedItems(world, pos).size();
			boolean drainOn = ClientProtectedStorageTracker.isDrainEnabled(world, pos);
			String fullLabel = labelPrefix;
			if (filterCount > 0) {
				fullLabel += " §b• ⚙ " + filterCount;
			}
			if (drainOn) {
				fullLabel += " §e• 🪣 Drain";
			}
			fullLabel += labelSuffix;
			renderBillboardTag(matrices, camera, consumers, textRenderer, fullLabel, sumX / n, sumY / n, sumZ / n);
		}
	}

	/**
	 * Draws a compact, subtle 3D downward wireframe funnel icon directly above a Drain container's top lid.
	 */
	private static void renderDrainFunnelIcon(
		MatrixStack.Entry entry,
		VertexConsumer buffer,
		double cx,
		double baseY,
		double cz,
		float animAgeTicks,
		float baseAlpha
	) {
		float r = 0.80F;
		float g = 0.36F;
		float b = 1.0F;
		float frameAlpha = MathHelper.clamp(baseAlpha * 0.90F, 0.35F, 0.95F);

		double rimY = baseY + 0.22D;
		double neckY = baseY + 0.09D;
		double spoutY = baseY + 0.02D;
		double rimR = 0.19D;
		double neckR = 0.055D;

		// Top funnel rim square
		drawSquareLoop(entry, buffer, cx, rimY, cz, rimR, r, g, b, frameAlpha);
		// Narrow neck square
		drawSquareLoop(entry, buffer, cx, neckY, cz, neckR, r, g, b, frameAlpha);
		// Tapered funnel diagonals (rim corner -> neck corner) + short spout vertical tip
		int[] sx = { -1, 1, 1, -1 };
		int[] sz = { -1, -1, 1, 1 };
		for (int i = 0; i < 4; i++) {
			drawVectorLine(
				entry, buffer,
				new Vec3d(cx + sx[i] * rimR, rimY, cz + sz[i] * rimR),
				new Vec3d(cx + sx[i] * neckR, neckY, cz + sz[i] * neckR),
				r, g, b, frameAlpha
			);
			drawVectorLine(
				entry, buffer,
				new Vec3d(cx + sx[i] * neckR, neckY, cz + sz[i] * neckR),
				new Vec3d(cx + sx[i] * neckR, spoutY, cz + sz[i] * neckR),
				r, g, b, frameAlpha * 0.85F
			);
		}

		// Subtle animated downward drain pulse ring moving top -> bottom inside funnel
		float phase = (animAgeTicks % 28.0F) / 28.0F;
		double pulseY = MathHelper.lerp(phase, rimY - 0.01D, spoutY);
		double pulseR = MathHelper.lerp(phase, rimR * 0.78D, neckR * 0.75D);
		float pulseAlpha = MathHelper.sin(phase * MathHelper.PI) * MathHelper.clamp(baseAlpha * 0.85F, 0.30F, 0.90F);
		if (pulseAlpha > 0.05F) {
			drawSquareLoop(entry, buffer, cx, pulseY, cz, pulseR, 0.95F, 0.62F, 1.0F, pulseAlpha);
		}
	}

	private static void drawSquareLoop(
		MatrixStack.Entry entry,
		VertexConsumer buffer,
		double cx,
		double y,
		double cz,
		double halfSize,
		float r,
		float g,
		float b,
		float alpha
	) {
		Vec3d p1 = new Vec3d(cx - halfSize, y, cz - halfSize);
		Vec3d p2 = new Vec3d(cx + halfSize, y, cz - halfSize);
		Vec3d p3 = new Vec3d(cx + halfSize, y, cz + halfSize);
		Vec3d p4 = new Vec3d(cx - halfSize, y, cz + halfSize);
		drawVectorLine(entry, buffer, p1, p2, r, g, b, alpha);
		drawVectorLine(entry, buffer, p2, p3, r, g, b, alpha);
		drawVectorLine(entry, buffer, p3, p4, r, g, b, alpha);
		drawVectorLine(entry, buffer, p4, p1, r, g, b, alpha);
	}
}
