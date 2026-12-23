package com.example.client.renderer;

import com.example.component.CommandMode;
import com.example.item.ModItems;
import com.example.item.custom.CommandScepterItem;
import com.example.patrol.PatrolRoute;
import java.util.Collection;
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
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

/**
 * Client-side 3D holographic wireframe and waypoint renderer for designated patrol routes.
 * <p>
 * Visual Features:
 * <ul>
 *   <li><b>Surface Tile Outlines:</b> Displays color-coded bounding wireframes hovering on top of blocks.</li>
 *   <li><b>Floating Checkpoint Tags:</b> Holographic billboarding badges (`[ 1 ]`, `[ 2 ]`, etc.) hovering above tiles.</li>
 *   <li><b>Flow Laser Vectors:</b> Direct 3D laser tether lines connecting consecutive waypoints on top of surfaces.</li>
 *   <li><b>Channel Color Identity:</b> Distinct neon palette per route channel (Gold, Cyan, Emerald, Purple, Crimson).</li>
 *   <li><b>Selective Visibility:</b> Activates exclusively while holding the Command Scepter in PATHWAY mode.</li>
 * </ul>
 */
public class PathwayHologramRenderer {

	public static void register() {
		WorldRenderEvents.AFTER_TRANSLUCENT.register(PathwayHologramRenderer::render);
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

		// Only project pathway holograms and tethers when holding the Command Scepter in PATHWAY mode
		if (scepterStack == null) {
			return;
		}

		boolean isPathwayMode = CommandScepterItem.getMode(scepterStack) == CommandMode.PATHWAY;
		if (!isPathwayMode) {
			return;
		}

		int activeRouteId = CommandScepterItem.getActivePatrolRoute(scepterStack);
		Collection<PatrolRoute> routes = ClientPatrolRouteTracker.getAllRoutes();
		List<BlockPos> pending = ClientPatrolRouteTracker.getPendingNodes();
		boolean isMovingNode = ClientPatrolRouteTracker.isMovingNode();
		List<com.example.entity.custom.MinionEntity> nearbyMinions = client.world.getEntitiesByClass(
			com.example.entity.custom.MinionEntity.class,
			player.getBoundingBox().expand(64.0D),
			m -> m.isAlive() && m.hasLeader()
		);
		if (routes.isEmpty() && pending.isEmpty() && !isMovingNode && nearbyMinions.isEmpty()) {
			return;
		}

		Vec3d cameraPos = camera.getPos();
		VertexConsumerProvider consumers = context.consumers();
		if (consumers == null) {
			consumers = client.getBufferBuilders().getEntityVertexConsumers();
		}
		matrices.push();
		matrices.translate(-cameraPos.x, -cameraPos.y, -cameraPos.z);

		// -------------------------------------------------------------
		// PASS 1: Line and Wireframe Box Geometry (RenderLayer.getLines)
		// -------------------------------------------------------------
		VertexConsumer buffer = consumers.getBuffer(RenderLayer.getLines());
		MatrixStack.Entry entry = matrices.peek();

		BlockPos movingCursorTarget = null;
		if (isMovingNode) {
			net.minecraft.util.hit.HitResult moveHit = com.example.client.camera.TacticalBuildCameraController.getCameraTargetedBlock(client, 96.0F);
			if (!(moveHit instanceof net.minecraft.util.hit.BlockHitResult bhr) || bhr.getType() != net.minecraft.util.hit.HitResult.Type.BLOCK) {
				moveHit = client.crosshairTarget;
			}
			if (moveHit instanceof net.minecraft.util.hit.BlockHitResult bHit && bHit.getType() == net.minecraft.util.hit.HitResult.Type.BLOCK) {
				BlockPos clicked = bHit.getBlockPos();
				movingCursorTarget = (client.world != null && client.world.getBlockState(clicked).isReplaceable())
					? clicked
					: (bHit.getSide() != null ? clicked.offset(bHit.getSide()) : clicked.up());
			}
		}

		for (PatrolRoute route : routes) {
			List<BlockPos> rawWaypoints = route.waypoints();
			if (rawWaypoints.isEmpty()) {
				continue;
			}

			boolean routeBeingMoved = isMovingNode
				&& route.routeId() == ClientPatrolRouteTracker.getMovingRouteId()
				&& movingCursorTarget != null;
			List<BlockPos> waypoints = rawWaypoints;
			if (routeBeingMoved) {
				List<BlockPos> preview = new java.util.ArrayList<>(rawWaypoints);
				int moveIdx = ClientPatrolRouteTracker.getMovingNodeIndex();
				if (moveIdx >= 0 && moveIdx < preview.size()) {
					preview.set(moveIdx, movingCursorTarget);
				}
				waypoints = preview;
			}

			boolean isActiveChannel = (activeRouteId >= 0 && route.routeId() == activeRouteId);

			int colorRgb = route.colorRgb();
			float r = ((colorRgb >> 16) & 0xFF) / 255.0F;
			float g = ((colorRgb >> 8) & 0xFF) / 255.0F;
			float b = (colorRgb & 0xFF) / 255.0F;

			float alpha = routeBeingMoved ? 0.92F : (isActiveChannel ? 0.90F : 0.65F);
			if (isActiveChannel) {
				float pulse = MathHelper.sin(client.player.age * 0.15F) * 0.10F;
				alpha = MathHelper.clamp(alpha + pulse, 0.40F, 1.0F);
			}

			// 1. Draw 3D Waypoint Tile Wireframes (elevated to sit on top of surface)
			for (int i = 0; i < waypoints.size(); i++) {
				BlockPos rawPos = waypoints.get(i);
				BlockPos renderPos = (client.world != null && !client.world.getBlockState(rawPos).isReplaceable()) ? rawPos.up() : rawPos;
				Box box = new Box(renderPos);

				// Draw bounding wireframe
				WorldRenderer.drawBox(matrices, buffer, box, r, g, b, alpha);

				// Draw ground landing pad outline at bottom of tile space
				Box groundPad = new Box(
					renderPos.getX() + 0.05D, renderPos.getY() + 0.02D, renderPos.getZ() + 0.05D,
					renderPos.getX() + 0.95D, renderPos.getY() + 0.10D, renderPos.getZ() + 0.95D
				);
				WorldRenderer.drawBox(matrices, buffer, groundPad, r, g, b, alpha * 0.85F);

				// Inner pulse core on active channel
				if (isActiveChannel) {
					Box coreBox = box.shrink(0.15D, 0.15D, 0.15D);
					WorldRenderer.drawBox(matrices, buffer, coreBox, r, g, b, alpha * 0.5F);
				}
			}

			if (routeBeingMoved) {
				BlockPos renderCursor = (client.world != null && !client.world.getBlockState(movingCursorTarget).isReplaceable())
					? movingCursorTarget.up()
					: movingCursorTarget;
				WorldRenderer.drawBox(matrices, buffer, new Box(renderCursor).expand(0.06D), 0.20F, 0.95F, 1.0F, 1.0F);
				BlockPos origPos = ClientPatrolRouteTracker.getMovingOriginalPos();
				if (origPos != null) {
					BlockPos renderOrig = (client.world != null && !client.world.getBlockState(origPos).isReplaceable())
						? origPos.up()
						: origPos;
					WorldRenderer.drawBox(matrices, buffer, new Box(renderOrig).expand(0.02D), 1.0F, 0.35F, 0.35F, 0.65F);
				}
			}

			// 2. Draw direct 3D laser tether lines between consecutive waypoints (elevated on top of blocks)
			if (waypoints.size() > 1) {
				boolean isLoop = (route.patrolMode() == PatrolRoute.PatrolMode.LOOP);
				int segments = isLoop ? waypoints.size() : (waypoints.size() - 1);
				for (int i = 0; i < segments; i++) {
					BlockPos p1 = waypoints.get(i);
					BlockPos p2 = waypoints.get((i + 1) % waypoints.size());

					double y1 = (client.world != null && !client.world.getBlockState(p1).isReplaceable()) ? p1.getY() + 1.15D : p1.getY() + 0.15D;
					double y2 = (client.world != null && !client.world.getBlockState(p2).isReplaceable()) ? p2.getY() + 1.15D : p2.getY() + 0.15D;

					Vec3d c1 = new Vec3d(p1.getX() + 0.5D, y1, p1.getZ() + 0.5D);
					Vec3d c2 = new Vec3d(p2.getX() + 0.5D, y2, p2.getZ() + 0.5D);

					drawVectorLine(entry, buffer, c1, c2, r, g, b, alpha * 0.85F);
				}
			}
		}

		// 2B. Render active Option A draft pending waypoints + crosshair ghost tether + snap beacon
		boolean snapToClose = false;
		BlockPos snapPoint0 = null;
		float draftPulse = MathHelper.sin(client.player.age * 0.15F);
		float draftAlpha = MathHelper.clamp(0.88F + draftPulse * 0.12F, 0.50F, 1.0F);
		if (!pending.isEmpty()) {
			PatrolRoute activeRoute = activeRouteId >= 0 ? ClientPatrolRouteTracker.getRoute(activeRouteId) : null;
			int draftRgb = (activeRoute != null)
				? activeRoute.colorRgb()
				: (activeRouteId >= 0
					? PatrolRoute.CHANNEL_COLORS[Math.floorMod(activeRouteId, PatrolRoute.CHANNEL_COLORS.length)]
					: 0x00E5FF);
			float dr = ((draftRgb >> 16) & 0xFF) / 255.0F;
			float dg = ((draftRgb >> 8) & 0xFF) / 255.0F;
			float db = (draftRgb & 0xFF) / 255.0F;

			for (int i = 0; i < pending.size(); i++) {
				BlockPos rawPos = pending.get(i);
				BlockPos renderPos = (client.world != null && !client.world.getBlockState(rawPos).isReplaceable()) ? rawPos.up() : rawPos;
				Box box = new Box(renderPos).expand(0.03D);
				WorldRenderer.drawBox(matrices, buffer, box, dr, dg, db, draftAlpha);
				Box groundPad = new Box(
					renderPos.getX() + 0.05D, renderPos.getY() + 0.02D, renderPos.getZ() + 0.05D,
					renderPos.getX() + 0.95D, renderPos.getY() + 0.10D, renderPos.getZ() + 0.95D
				);
				WorldRenderer.drawBox(matrices, buffer, groundPad, 0.2F, 0.95F, 1.0F, draftAlpha * 0.85F);
			}
			for (int i = 0; i < pending.size() - 1; i++) {
				BlockPos p1 = pending.get(i);
				BlockPos p2 = pending.get(i + 1);
				double y1 = (client.world != null && !client.world.getBlockState(p1).isReplaceable()) ? p1.getY() + 1.15D : p1.getY() + 0.15D;
				double y2 = (client.world != null && !client.world.getBlockState(p2).isReplaceable()) ? p2.getY() + 1.15D : p2.getY() + 0.15D;
				drawVectorLine(entry, buffer, new Vec3d(p1.getX() + 0.5D, y1, p1.getZ() + 0.5D), new Vec3d(p2.getX() + 0.5D, y2, p2.getZ() + 0.5D), dr, dg, db, draftAlpha);
			}

			BlockPos lastPos = pending.get(pending.size() - 1);
			double startY = (client.world != null && !client.world.getBlockState(lastPos).isReplaceable()) ? lastPos.getY() + 1.15D : lastPos.getY() + 0.15D;
			Vec3d startVec = new Vec3d(lastPos.getX() + 0.5D, startY, lastPos.getZ() + 0.5D);
			Vec3d ghostTarget = null;
			net.minecraft.util.hit.HitResult crossHit = com.example.client.camera.TacticalBuildCameraController.getCameraTargetedBlock(client, 96.0F);
			if (!(crossHit instanceof net.minecraft.util.hit.BlockHitResult bhr) || bhr.getType() != net.minecraft.util.hit.HitResult.Type.BLOCK) {
				crossHit = client.crosshairTarget;
			}
			if (crossHit instanceof net.minecraft.util.hit.BlockHitResult bHit && bHit.getType() == net.minecraft.util.hit.HitResult.Type.BLOCK) {
				BlockPos clicked = bHit.getBlockPos();
				BlockPos target = (client.world != null && client.world.getBlockState(clicked).isReplaceable())
					? clicked
					: (bHit.getSide() != null ? clicked.offset(bHit.getSide()) : clicked.up());
				double ty = (client.world != null && !client.world.getBlockState(target).isReplaceable()) ? target.getY() + 1.15D : target.getY() + 0.15D;
				ghostTarget = new Vec3d(target.getX() + 0.5D, ty, target.getZ() + 0.5D);

				BlockPos closeTarget = ClientPatrolRouteTracker.findCloseTarget(target, clicked);
				if (closeTarget != null) {
					snapToClose = true;
					snapPoint0 = closeTarget;
					double cy = (client.world != null && !client.world.getBlockState(closeTarget).isReplaceable()) ? closeTarget.getY() + 1.15D : closeTarget.getY() + 0.15D;
					ghostTarget = new Vec3d(closeTarget.getX() + 0.5D, cy, closeTarget.getZ() + 0.5D);
				}
			} else {
				Vec3d eye = player.getEyePos();
				Vec3d rot = player.getRotationVec(1.0F);
				ghostTarget = eye.add(rot.multiply(6.0D));
			}

			if (ghostTarget != null) {
				if (snapToClose && snapPoint0 != null) {
					float snapAlpha = MathHelper.clamp(0.85F + MathHelper.sin(player.age * 0.25F) * 0.2F, 0.4F, 1.0F);
					drawVectorLine(entry, buffer, startVec, ghostTarget, 0.2F, 1.0F, 0.4F, snapAlpha);
					BlockPos snapRender = (client.world != null && !client.world.getBlockState(snapPoint0).isReplaceable()) ? snapPoint0.up() : snapPoint0;
					WorldRenderer.drawBox(matrices, buffer, new Box(snapRender).expand(0.08D), 0.2F, 1.0F, 0.4F, snapAlpha);
				} else {
					drawVectorLine(entry, buffer, startVec, ghostTarget, 0.20F, 0.90F, 1.0F, 0.55F + draftPulse * 0.15F);
				}
			}
		}

		// 2C. Idle hover highlight when hovering over a confirmed patrol waypoint to move/remove
		BlockPos hoveredConfirmed = null;
		if (pending.isEmpty() && !isMovingNode) {
			BlockPos clicked = null;
			BlockPos target = null;
			net.minecraft.util.hit.HitResult hoverHit = com.example.client.camera.TacticalBuildCameraController.getCameraTargetedBlock(client, 96.0F);
			if (!(hoverHit instanceof net.minecraft.util.hit.BlockHitResult bhr) || bhr.getType() != net.minecraft.util.hit.HitResult.Type.BLOCK) {
				hoverHit = client.crosshairTarget;
			}
			if (hoverHit instanceof net.minecraft.util.hit.BlockHitResult bHit && bHit.getType() == net.minecraft.util.hit.HitResult.Type.BLOCK) {
				clicked = bHit.getBlockPos();
				target = (client.world != null && client.world.getBlockState(clicked).isReplaceable())
					? clicked
					: (bHit.getSide() != null ? clicked.offset(bHit.getSide()) : clicked.up());
			}
			hoveredConfirmed = ClientPatrolRouteTracker.findConfirmedNodeAt(target, clicked);
			if (hoveredConfirmed != null) {
				BlockPos hoverRender = (client.world != null && !client.world.getBlockState(hoveredConfirmed).isReplaceable()) ? hoveredConfirmed.up() : hoveredConfirmed;
				WorldRenderer.drawBox(matrices, buffer, new Box(hoverRender).expand(0.08D), 1.0F, 0.65F, 0.0F, 0.85F);
			}
		}

		// 3. Render Escort Arcane Tether Beams connecting escorts to their squad leaders
		for (com.example.entity.custom.MinionEntity escort : nearbyMinions) {
			java.util.UUID leaderUuid = escort.getLeaderMinionUuid();
			if (leaderUuid == null) continue;

			com.example.entity.custom.MinionEntity leader = null;
			for (com.example.entity.custom.MinionEntity candidate : client.world.getEntitiesByClass(
				com.example.entity.custom.MinionEntity.class,
				escort.getBoundingBox().expand(64.0D),
				m -> m.isAlive() && leaderUuid.equals(m.getUuid()))) {
				leader = candidate;
				break;
			}
			if (leader == null) continue;

			Vec3d startPos = escort.getPos().add(0, escort.getHeight() * 0.6D, 0);
			Vec3d endPos = leader.getPos().add(0, leader.getHeight() * 0.6D, 0);

			float tetherPulse = 0.6F + MathHelper.sin((client.player.age + escort.getId() * 7) * 0.2F) * 0.25F;
			drawVectorLine(entry, buffer, startPos, endPos, 0.2F, 0.9F, 1.0F, tetherPulse);
		}

		// Flush line rendering before text rendering starts
		if (consumers instanceof VertexConsumerProvider.Immediate immediate) {
			immediate.draw(RenderLayer.getLines());
		}

		// -------------------------------------------------------------
		// PASS 2: Floating Billboarding Number Badges & Action Prompts
		// -------------------------------------------------------------
		for (PatrolRoute route : routes) {
			List<BlockPos> rawWaypoints = route.waypoints();
			if (rawWaypoints.isEmpty()) {
				continue;
			}
			List<BlockPos> waypoints = rawWaypoints;
			if (isMovingNode && route.routeId() == ClientPatrolRouteTracker.getMovingRouteId() && movingCursorTarget != null) {
				List<BlockPos> preview = new java.util.ArrayList<>(rawWaypoints);
				int moveIdx = ClientPatrolRouteTracker.getMovingNodeIndex();
				if (moveIdx >= 0 && moveIdx < preview.size()) {
					preview.set(moveIdx, movingCursorTarget);
				}
				waypoints = preview;
			}
			int colorRgb = route.colorRgb();

			for (int i = 0; i < waypoints.size(); i++) {
				BlockPos pos = waypoints.get(i);
				double badgeY = (client.world != null && !client.world.getBlockState(pos).isReplaceable()) ? pos.getY() + 1.60D : pos.getY() + 1.25D;

				matrices.push();
				matrices.translate(pos.getX() + 0.5D, badgeY, pos.getZ() + 0.5D);
				matrices.multiply(camera.getRotation());
				matrices.scale(-0.025F, -0.025F, 0.025F);

				Matrix4f matrix = matrices.peek().getPositionMatrix();
				String badgeText = "§l[ " + (i + 1) + " ]";
				Text label = Text.literal(badgeText);
				float xOffset = -client.textRenderer.getWidth(label) / 2.0F;

				client.textRenderer.draw(
					label,
					xOffset,
					0,
					colorRgb,
					false,
					matrix,
					consumers,
					TextRenderer.TextLayerType.SEE_THROUGH,
					0x40000000,
					0xF000F0
				);

				matrices.pop();
			}
		}

		// Draft node number badges
		for (int i = 0; i < pending.size(); i++) {
			BlockPos pos = pending.get(i);
			double badgeY = (client.world != null && !client.world.getBlockState(pos).isReplaceable()) ? pos.getY() + 1.60D : pos.getY() + 1.25D;
			matrices.push();
			matrices.translate(pos.getX() + 0.5D, badgeY, pos.getZ() + 0.5D);
			matrices.multiply(camera.getRotation());
			matrices.scale(-0.025F, -0.025F, 0.025F);
			Matrix4f matrix = matrices.peek().getPositionMatrix();
			Text label = Text.literal("§b§l[ " + (i + 1) + " ]");
			float xOffset = -client.textRenderer.getWidth(label) / 2.0F;
			client.textRenderer.draw(label, xOffset, 0, 0xFF00E5FF, false, matrix, consumers, TextRenderer.TextLayerType.SEE_THROUGH, 0x40000000, 0xF000F0);
			matrices.pop();
		}

		com.example.item.custom.ScepterKeybindLabels.Snapshot keys = com.example.client.ClientKeybindLabels.captureCurrent(client);
		// Snap-to-close prompt
		if (snapToClose && snapPoint0 != null) {
			double promptY = (client.world != null && !client.world.getBlockState(snapPoint0).isReplaceable()) ? snapPoint0.getY() + 2.05D : snapPoint0.getY() + 1.70D;
			matrices.push();
			matrices.translate(snapPoint0.getX() + 0.5D, promptY, snapPoint0.getZ() + 0.5D);
			matrices.multiply(camera.getRotation());
			matrices.scale(-0.02F, -0.02F, 0.02F);
			Matrix4f matrix = matrices.peek().getPositionMatrix();
			Text prompt = Text.literal("§a✦ [ " + keys.attackFull() + " to Close & Seal ] ✦");
			float xOffset = -client.textRenderer.getWidth(prompt) / 2.0F;
			client.textRenderer.draw(prompt, xOffset, 0, 0xFF4ADE80, false, matrix, consumers, TextRenderer.TextLayerType.SEE_THROUGH, 0x70000000, 0xF000F0);
			matrices.pop();
		}

		// Idle hover action prompt on confirmed node
		if (hoveredConfirmed != null) {
			double promptY = (client.world != null && !client.world.getBlockState(hoveredConfirmed).isReplaceable()) ? hoveredConfirmed.getY() + 2.05D : hoveredConfirmed.getY() + 1.70D;
			matrices.push();
			matrices.translate(hoveredConfirmed.getX() + 0.5D, promptY, hoveredConfirmed.getZ() + 0.5D);
			matrices.multiply(camera.getRotation());
			matrices.scale(-0.018F, -0.018F, 0.018F);
			Matrix4f matrix = matrices.peek().getPositionMatrix();
			Text prompt = Text.literal("§6✦ [ " + keys.attackFull() + ": Move | " + keys.useFull() + ": Remove ] ✦");
			float xOffset = -client.textRenderer.getWidth(prompt) / 2.0F;
			client.textRenderer.draw(prompt, xOffset, 0, 0xFFFFAA00, false, matrix, consumers, TextRenderer.TextLayerType.SEE_THROUGH, 0x70000000, 0xF000F0);
			matrices.pop();
		}

		matrices.pop();
	}

	/**
	 * Draws a true 3D vector laser line between two world space coordinates with a subtle glowing aura.
	 */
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

		// Core laser beam
		buffer.vertex(entry, (float) start.x, (float) start.y, (float) start.z)
			.color(r, g, b, alpha)
			.normal(entry, nx, ny, nz);
		buffer.vertex(entry, (float) end.x, (float) end.y, (float) end.z)
			.color(r, g, b, alpha)
			.normal(entry, nx, ny, nz);

		// Slightly elevated parallel glow to ensure high visibility across surfaces
		float offset = 0.035F;
		buffer.vertex(entry, (float) start.x, (float) start.y + offset, (float) start.z)
			.color(r, g, b, alpha * 0.70F)
			.normal(entry, nx, ny, nz);
		buffer.vertex(entry, (float) end.x, (float) end.y + offset, (float) end.z)
			.color(r, g, b, alpha * 0.70F)
			.normal(entry, nx, ny, nz);
	}
}
