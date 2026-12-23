package com.example.client.renderer;

import com.example.component.CommandMode;
import com.example.entity.custom.MinionEntity;
import com.example.item.ModItems;
import com.example.item.custom.CommandScepterItem;
import com.example.item.custom.ScepterChargeAttackHelper;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Client-side 3D holographic wireframe renderer and real-time target outline evaluator
 * for the Command Scepter's channeled 90° forward sector call (Banner of Courage / Mass Assault).
 * <p>
 * Renders an expanding dual-tier 90° wedge outline (Sovereign Gold when rallying minions,
 * Crimson Red when valid non-golem/non-villager targets are enclosed, or Cyan when sneaking
 * in PATHWAY mode) and drives instant client-side glowing outlines on enclosed targets.
 */
public final class SectorCallHologramRenderer {

	public static final int HOSTILE_OUTLINE_COLOR = 0xFF3B30;

	private static final int ARC_SEGMENTS = 36;
	private static final double INNER_RADIUS = 0.45D;
	private static final double BASE_Y_OFFSET = 0.08D;
	private static final double UPPER_Y_OFFSET = 0.88D;

	private static int cachedTick = -1;
	private static float cachedTickDelta = -1.0F;
	private static boolean cachedHasTargets = false;

	private SectorCallHologramRenderer() {}

	public static void register() {
		WorldRenderEvents.AFTER_TRANSLUCENT.register(SectorCallHologramRenderer::render);
	}

	/**
	 * Immutable snapshot of an active 90° forward sector charge on the local client.
	 */
	public record ActiveSectorSnapshot(
		ItemStack stack,
		CommandMode mode,
		double originX,
		double originY,
		double originZ,
		float yaw,
		double radius,
		Box queryBox
	) {}

	/**
	 * Resolves the active 90° sector charge snapshot for the local player, or {@code null}
	 * when the player is not actively channeling a valid sector-mode scepter call.
	 */
	public static ActiveSectorSnapshot resolveActiveSector(MinecraftClient client) {
		if (client == null || client.world == null || client.player == null || client.currentScreen != null) {
			return null;
		}
		ClientPlayerEntity player = client.player;
		if (!player.isAlive() || player.isSpectator() || !player.isUsingItem()) {
			return null;
		}
		ItemStack activeStack = player.getActiveItem();
		if (activeStack == null || !activeStack.isOf(ModItems.COMMAND_SCEPTER) || !ScepterChargeAttackHelper.isSectorChargeMode(activeStack, player)) {
			return null;
		}
		if (CommandScepterItem.getMode(activeStack) == CommandMode.PATHWAY
			&& (ClientPatrolRouteTracker.hasPendingNodes() || ClientPatrolRouteTracker.isMovingNode())) {
			return null;
		}
		int rawUseTicks = player.getItemUseTime();
		if (rawUseTicks < ScepterChargeAttackHelper.SECTOR_PREVIEW_START_TICKS) {
			return null;
		}

		float tickDelta = client.getRenderTickCounter().getTickDelta(true);
		double smoothUseTicks = rawUseTicks + tickDelta;
		double radius = ScepterChargeAttackHelper.computeSectorRadius(smoothUseTicks);
		double originX = MathHelper.lerp(tickDelta, player.prevX, player.getX());
		double originY = MathHelper.lerp(tickDelta, player.prevY, player.getY());
		double originZ = MathHelper.lerp(tickDelta, player.prevZ, player.getZ());
		float yaw = player.getYaw(tickDelta);
		Box queryBox = player.getBoundingBox().expand(radius + 1.0D);

		return new ActiveSectorSnapshot(
			activeStack,
			CommandScepterItem.getMode(activeStack),
			originX,
			originY,
			originZ,
			yaw,
			radius,
			queryBox
		);
	}

	/**
	 * Returns {@code true} if {@code entity} is a valid non-villager, non-iron-golem target
	 * enclosed inside the active 90° forward sector call.
	 */
	public static boolean isTargetHighlightedInSector(MinecraftClient client, Entity entity) {
		if (!(entity instanceof LivingEntity)) {
			return false;
		}
		ActiveSectorSnapshot snapshot = resolveActiveSector(client);
		if (snapshot == null || client.player == null) {
			return false;
		}
		if (!snapshot.queryBox().intersects(entity.getBoundingBox())) {
			return false;
		}
		if (!CommandScepterItem.isSectorTargetableEntity(client.player, entity)) {
			return false;
		}
		return ScepterChargeAttackHelper.isWithinSector(
			snapshot.originX(),
			snapshot.originZ(),
			snapshot.yaw(),
			entity.getX(),
			entity.getZ(),
			snapshot.radius()
		);
	}

	/**
	 * Returns {@code true} if {@code entity} should display a glowing preview outline during the
	 * active 90° forward sector call (both eligible owned minions and valid non-villager/non-golem targets).
	 */
	public static boolean isEntityHighlightedInSector(MinecraftClient client, Entity entity) {
		if (isTargetHighlightedInSector(client, entity)) {
			return true;
		}
		if (!(entity instanceof MinionEntity minion) || client == null || client.player == null) {
			return false;
		}
		if (!minion.isAlive() || !minion.isOwner(client.player)) {
			return false;
		}
		ActiveSectorSnapshot snapshot = resolveActiveSector(client);
		if (snapshot == null || !snapshot.queryBox().intersects(minion.getBoundingBox())) {
			return false;
		}
		if (!ScepterChargeAttackHelper.isWithinSector(
			snapshot.originX(),
			snapshot.originZ(),
			snapshot.yaw(),
			minion.getX(),
			minion.getZ(),
			snapshot.radius()
		)) {
			return false;
		}
		boolean hasTargets = hasEnclosedTargets(client, snapshot);
		return ScepterChargeAttackHelper.isMinionEligibleForSectorPreview(client.player, snapshot.stack(), minion, hasTargets);
	}

	/**
	 * Returns the crimson hostile outline RGB color when {@code entity} is highlighted as an attack
	 * target inside the active 90° sector, or {@code null} to preserve default/squad outline colors.
	 */
	public static Integer getSectorOutlineColorOverride(MinecraftClient client, Entity entity) {
		return isTargetHighlightedInSector(client, entity) ? HOSTILE_OUTLINE_COLOR : null;
	}

	private static boolean hasEnclosedTargets(MinecraftClient client, ActiveSectorSnapshot snapshot) {
		if (client == null || client.world == null || client.player == null || snapshot == null) {
			return false;
		}
		float tickDelta = client.getRenderTickCounter().getTickDelta(true);
		int tick = client.player.age;
		if (cachedTick == tick && Math.abs(cachedTickDelta - tickDelta) < 1.0E-4F) {
			return cachedHasTargets;
		}

		boolean found = false;
		List<LivingEntity> candidates = client.world.getEntitiesByClass(
			LivingEntity.class,
			snapshot.queryBox(),
			e -> CommandScepterItem.isSectorTargetableEntity(client.player, e)
		);
		for (LivingEntity candidate : candidates) {
			if (ScepterChargeAttackHelper.isWithinSector(
				snapshot.originX(),
				snapshot.originZ(),
				snapshot.yaw(),
				candidate.getX(),
				candidate.getZ(),
				snapshot.radius()
			)) {
				found = true;
				break;
			}
		}

		cachedTick = tick;
		cachedTickDelta = tickDelta;
		cachedHasTargets = found;
		return found;
	}

	public static void render(WorldRenderContext context) {
		MinecraftClient client = MinecraftClient.getInstance();
		ActiveSectorSnapshot snapshot = resolveActiveSector(client);
		if (snapshot == null) {
			return;
		}

		MatrixStack matrices = context.matrixStack();
		Camera camera = context.camera();
		if (matrices == null || camera == null) {
			return;
		}

		boolean hasTargets = hasEnclosedTargets(client, snapshot);
		boolean isPathwayDispatch = snapshot.mode() == CommandMode.PATHWAY && client.player.isSneaking();

		float r;
		float g;
		float b;
		if (isPathwayDispatch) {
			r = 0.10F;
			g = 0.90F;
			b = 1.00F;
		} else if (hasTargets) {
			r = 1.00F;
			g = 0.24F;
			b = 0.20F;
		} else {
			r = 1.00F;
			g = 0.78F;
			b = 0.18F;
		}

		float tickDelta = context.tickCounter().getTickDelta(true);
		float pulse = MathHelper.sin((client.player.age + tickDelta) * 0.22F) * 0.08F;
		float alpha = MathHelper.clamp(0.90F + pulse, 0.70F, 1.00F);

		Vec3d cameraPos = camera.getPos();
		VertexConsumerProvider consumers = context.consumers();
		if (consumers == null) {
			consumers = client.getBufferBuilders().getEntityVertexConsumers();
		}

		matrices.push();
		matrices.translate(-cameraPos.x, -cameraPos.y, -cameraPos.z);

		VertexConsumer buffer = consumers.getBuffer(RenderLayer.getLines());
		MatrixStack.Entry entry = matrices.peek();

		double ox = snapshot.originX();
		double oz = snapshot.originZ();
		double baseY = snapshot.originY() + BASE_Y_OFFSET;
		double upperY = snapshot.originY() + UPPER_Y_OFFSET;
		double radius = snapshot.radius();
		double innerRadius = Math.min(INNER_RADIUS, radius * 0.25D);

		float yawRad = snapshot.yaw() * 0.017453292F;
		double lookX = -Math.sin(yawRad);
		double lookZ = Math.cos(yawRad);

		// 1. Left (-45°) and Right (+45°) boundary rays on both base and upper tiers
		double[] boundaryAngles = { -Math.PI / 4.0D, Math.PI / 4.0D };
		for (double angle : boundaryAngles) {
			double dirX = lookX * Math.cos(angle) - lookZ * Math.sin(angle);
			double dirZ = lookX * Math.sin(angle) + lookZ * Math.cos(angle);

			Vec3d baseStart = new Vec3d(ox + innerRadius * dirX, baseY, oz + innerRadius * dirZ);
			Vec3d baseEnd = new Vec3d(ox + radius * dirX, baseY, oz + radius * dirZ);
			drawGlowLine(entry, buffer, baseStart, baseEnd, r, g, b, alpha, true);

			Vec3d upperStart = new Vec3d(ox + innerRadius * dirX, upperY, oz + innerRadius * dirZ);
			Vec3d upperEnd = new Vec3d(ox + radius * dirX, upperY, oz + radius * dirZ);
			drawGlowLine(entry, buffer, upperStart, upperEnd, r, g, b, alpha * 0.55F, false);

			// Vertical corner struts at outer and inner tips
			drawGlowLine(entry, buffer, baseEnd, upperEnd, r, g, b, alpha * 0.80F, false);
			drawGlowLine(entry, buffer, baseStart, upperStart, r, g, b, alpha * 0.45F, false);
		}

		// Center forward tip vertical strut (0°)
		Vec3d centerBaseTip = new Vec3d(ox + radius * lookX, baseY, oz + radius * lookZ);
		Vec3d centerUpperTip = new Vec3d(ox + radius * lookX, upperY, oz + radius * lookZ);
		drawGlowLine(entry, buffer, centerBaseTip, centerUpperTip, r, g, b, alpha * 0.65F, false);

		// 2. Curved 90° arcs: outer base, outer upper rim, mid-range guide, and inner apex arc
		drawSectorArc(entry, buffer, ox, baseY, oz, lookX, lookZ, radius, r, g, b, alpha, true);
		drawSectorArc(entry, buffer, ox, upperY, oz, lookX, lookZ, radius, r, g, b, alpha * 0.55F, false);
		drawSectorArc(entry, buffer, ox, baseY, oz, lookX, lookZ, radius * 0.50D, r, g, b, alpha * 0.42F, false);
		drawSectorArc(entry, buffer, ox, baseY, oz, lookX, lookZ, innerRadius, r, g, b, alpha * 0.60F, false);

		if (consumers instanceof VertexConsumerProvider.Immediate immediate) {
			immediate.draw(RenderLayer.getLines());
		}

		matrices.pop();
	}

	private static void drawSectorArc(
		MatrixStack.Entry entry,
		VertexConsumer buffer,
		double ox,
		double y,
		double oz,
		double lookX,
		double lookZ,
		double radius,
		float r,
		float g,
		float b,
		float alpha,
		boolean doubleAura
	) {
		Vec3d prev = null;
		for (int i = 0; i <= ARC_SEGMENTS; i++) {
			double offsetAngle = (-Math.PI / 4.0D) + ((double) i / ARC_SEGMENTS) * (Math.PI / 2.0D);
			double rotX = lookX * Math.cos(offsetAngle) - lookZ * Math.sin(offsetAngle);
			double rotZ = lookX * Math.sin(offsetAngle) + lookZ * Math.cos(offsetAngle);
			Vec3d current = new Vec3d(ox + radius * rotX, y, oz + radius * rotZ);
			if (prev != null) {
				drawGlowLine(entry, buffer, prev, current, r, g, b, alpha, doubleAura);
			}
			prev = current;
		}
	}

	private static void drawGlowLine(
		MatrixStack.Entry entry,
		VertexConsumer buffer,
		Vec3d start,
		Vec3d end,
		float r,
		float g,
		float b,
		float alpha,
		boolean doubleAura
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

		if (doubleAura) {
			float offset = 0.04F;
			buffer.vertex(entry, (float) start.x, (float) start.y + offset, (float) start.z)
				.color(r, g, b, alpha * 0.70F)
				.normal(entry, nx, ny, nz);
			buffer.vertex(entry, (float) end.x, (float) end.y + offset, (float) end.z)
				.color(r, g, b, alpha * 0.70F)
				.normal(entry, nx, ny, nz);
		}
	}
}
