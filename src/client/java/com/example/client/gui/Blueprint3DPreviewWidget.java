package com.example.client.gui;

import com.example.blueprint.BlueprintBlock;
import com.example.blueprint.StructureBlueprint;
import com.example.marketplace.MarketplaceModCompat;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.registry.Registries;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

/**
 * Standalone reusable 3D isometric voxel preview viewport for Sovereign GUIs (used by MarketplaceScreen).
 * Supports 6-directional interior culling, floor cutaway slicing, left-drag rotation, right-drag pan,
 * scroll zoom, cardinal compass overlay, and explicit {@link #clearMesh()} cleanup on screen close.
 */
public class Blueprint3DPreviewWidget {

	private static final int[][] NORMALS = {
		{0, 1, 0}, {0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}
	};

	private StructureBlueprint blueprint;
	private MeshCache meshCache;
	private long[] sortBuffer = new long[2048];
	private float[] projQuadX = new float[2048 * 4];
	private float[] projQuadY = new float[2048 * 4];
	private float[] projU = new float[2048 * 4];
	private float[] projV = new float[2048 * 4];
	private int[] projColor = new int[2048];
	private int[] projColorV0 = new int[2048];
	private int[] projColorV1 = new int[2048];
	private int[] projColorV2 = new int[2048];
	private int[] projColorV3 = new int[2048];
	private BlockState[] survivorStates = new BlockState[2048];
	private int lastSurvivorCount = 0;
	private int lastVpX = 0;
	private int lastVpY = 0;
	private int lastVpW = 0;
	private int lastVpH = 0;

	private MeshCache cachedProjMesh = null;
	private float cachedProjYaw = Float.NaN;
	private float cachedProjPitch = Float.NaN;
	private float cachedProjZoom = Float.NaN;
	private float cachedProjPanX = Float.NaN;
	private float cachedProjPanY = Float.NaN;
	private int cachedProjSlice = Integer.MIN_VALUE;
	private int cachedProjVpX = -1;
	private int cachedProjVpY = -1;
	private int cachedProjVpW = -1;
	private int cachedProjVpH = -1;

	private float yaw = 0.785F;
	private float pitch = 0.45F;
	private float zoom = 1.0F;
	private float panX = 0.0F;
	private float panY = 0.0F;
	private boolean autoSpin = true;
	private boolean dragging = false;
	private boolean panning = false;
	private int sliceY = Integer.MAX_VALUE;
	private String emptyMessage = "§8[ Select a blueprint to preview ]";

	public void setBlueprint(StructureBlueprint bp, String emptyPlaceholder) {
		this.blueprint = bp;
		this.emptyMessage = emptyPlaceholder != null ? emptyPlaceholder : "§8[ No 3D Structure Data ]";
		if (bp == null) {
			this.meshCache = null;
		} else if (this.meshCache == null || this.meshCache.blueprint != bp) {
			this.meshCache = MeshCache.build(bp);
			resetCamera();
		}
	}

	public void setEmptyMessage(String msg) {
		this.emptyMessage = msg != null ? msg : "§8[ Loading 3D Preview... ]";
	}

	public StructureBlueprint getBlueprint() {
		return this.blueprint;
	}

	public void clearMesh() {
		this.blueprint = null;
		this.meshCache = null;
		this.lastSurvivorCount = 0;
		this.cachedProjMesh = null;
	}

	/**
	 * Picks the front-most rendered block face under {@code (mouseX, mouseY)} inside the 3D viewport.
	 */
	public BlockState pickHoveredBlockState(double mouseX, double mouseY) {
		if (this.dragging || this.panning || this.lastSurvivorCount <= 0) {
			return null;
		}
		if (mouseX < this.lastVpX + 1 || mouseX >= this.lastVpX + this.lastVpW - 1
				|| mouseY < this.lastVpY + 21 || mouseY >= this.lastVpY + this.lastVpH - 1) {
			return null;
		}
		return pickHoveredQuad(mouseX, mouseY, this.sortBuffer, this.lastSurvivorCount,
				this.projQuadX, this.projQuadY, this.survivorStates);
	}

	/**
	 * Walks a depth-sorted quad buffer front-to-back and returns the first {@link BlockState} under the cursor.
	 */
	public static BlockState pickHoveredQuad(
		double mouseX, double mouseY,
		long[] sortBuffer, int survivorCount,
		float[] projQuadX, float[] projQuadY,
		BlockState[] survivorStates
	) {
		if (sortBuffer == null || projQuadX == null || projQuadY == null || survivorStates == null) {
			return null;
		}
		for (int i = survivorCount - 1; i >= 0; i--) {
			int sIdx = (int) (sortBuffer[i] & 0xFFFFFFFFL);
			int bv = sIdx * 4;
			if (isPointInQuad(
					mouseX, mouseY,
					projQuadX[bv], projQuadY[bv],
					projQuadX[bv + 1], projQuadY[bv + 1],
					projQuadX[bv + 2], projQuadY[bv + 2],
					projQuadX[bv + 3], projQuadY[bv + 3])) {
				return survivorStates[sIdx];
			}
		}
		return null;
	}

	public static boolean isPointInQuad(
		double px, double py,
		float x0, float y0, float x1, float y1,
		float x2, float y2, float x3, float y3
	) {
		float minX = Math.min(Math.min(x0, x1), Math.min(x2, x3));
		float maxX = Math.max(Math.max(x0, x1), Math.max(x2, x3));
		float minY = Math.min(Math.min(y0, y1), Math.min(y2, y3));
		float maxY = Math.max(Math.max(y0, y1), Math.max(y2, y3));
		if (px < minX || px > maxX || py < minY || py > maxY) {
			return false;
		}
		if ((maxX - minX) < 0.25F || (maxY - minY) < 0.25F) {
			return false;
		}
		double c0 = (x1 - x0) * (py - y0) - (y1 - y0) * (px - x0);
		double c1 = (x2 - x1) * (py - y1) - (y2 - y1) * (px - x1);
		double c2 = (x3 - x2) * (py - y2) - (y3 - y2) * (px - x2);
		double c3 = (x0 - x3) * (py - y3) - (y0 - y3) * (px - x3);
		boolean allNonNeg = c0 >= -1e-3 && c1 >= -1e-3 && c2 >= -1e-3 && c3 >= -1e-3;
		boolean allNonPos = c0 <= 1e-3 && c1 <= 1e-3 && c2 <= 1e-3 && c3 <= 1e-3;
		return allNonNeg || allNonPos;
	}

	public static List<Text> buildBlockHoverTooltip(BlockState state) {
		if (state == null || state.isAir()) {
			return List.of();
		}
		Block block = state.getBlock();
		Identifier id = Registries.BLOCK.getId(block);
		List<Text> lines = new ArrayList<>(2);
		lines.add(block.getName().copy().formatted(Formatting.WHITE));
		if (id != null && !MarketplaceModCompat.isOwnOrVanillaNamespace(id.getNamespace())) {
			String modName = MarketplaceModCompat.resolveInstalledModDisplayName(id.getNamespace());
			lines.add(Text.literal("§7Mod: §d" + modName + " §8(" + id + ")"));
		} else if (id != null) {
			lines.add(Text.literal("§8" + id));
		}
		return lines;
	}

	public void resetCamera() {
		this.yaw = 0.785F;
		this.pitch = 0.45F;
		this.zoom = 1.0F;
		this.panX = 0.0F;
		this.panY = 0.0F;
		this.sliceY = Integer.MAX_VALUE;
	}

	public boolean isAutoSpin() {
		return this.autoSpin;
	}

	float getYaw() {
		return this.yaw;
	}

	float getPitch() {
		return this.pitch;
	}

	float getPanX() {
		return this.panX;
	}

	float getPanY() {
		return this.panY;
	}

	boolean isDragging() {
		return this.dragging;
	}

	boolean isPanning() {
		return this.panning;
	}

	public void toggleAutoSpin() {
		this.autoSpin = !this.autoSpin;
	}

	public void stepLayer(int delta) {
		if (this.meshCache == null) return;
		int minY = this.meshCache.minY;
		int maxY = this.meshCache.maxY;
		if (this.sliceY == Integer.MAX_VALUE || this.sliceY > maxY) {
			this.sliceY = maxY;
		}
		this.sliceY = MathHelper.clamp(this.sliceY + delta, minY, maxY);
		if (this.sliceY == maxY && delta > 0) {
			this.sliceY = Integer.MAX_VALUE;
		}
	}

	public void resetLayerSlice() {
		this.sliceY = Integer.MAX_VALUE;
	}

	public String getSliceLabel() {
		if (this.meshCache == null || this.sliceY == Integer.MAX_VALUE || this.sliceY >= this.meshCache.maxY) {
			return "All";
		}
		int cur = Math.max(1, this.sliceY - this.meshCache.minY + 1);
		int total = Math.max(1, this.meshCache.maxY - this.meshCache.minY + 1);
		return "L" + cur + "/" + total;
	}

	public void tick() {
		if (this.autoSpin && !this.dragging && !this.panning) {
			this.yaw += 0.012F;
			float twoPi = (float) (Math.PI * 2);
			if (this.yaw > twoPi) {
				this.yaw -= twoPi;
			}
		}
	}

	public boolean mouseClicked(double mouseX, double mouseY, int button, int vpX, int vpY, int vpW, int vpH) {
		boolean cmdOrCtrl = com.example.client.ExampleModClient.isCommandOrControlModifierDown(
			net.minecraft.client.MinecraftClient.getInstance());
		return mouseClicked(mouseX, mouseY, button, vpX, vpY, vpW, vpH, cmdOrCtrl);
	}

	public boolean mouseClicked(
			double mouseX,
			double mouseY,
			int button,
			int vpX,
			int vpY,
			int vpW,
			int vpH,
			boolean cmdOrCtrlDown
	) {
		if (mouseX < vpX || mouseX > vpX + vpW || mouseY < vpY || mouseY > vpY + vpH) {
			return false;
		}
		if (button == GLFW.GLFW_MOUSE_BUTTON_1) {
			if (cmdOrCtrlDown) {
				this.panning = true;
				this.dragging = false;
			} else {
				this.dragging = true;
				this.panning = false;
			}
			this.autoSpin = false;
			return true;
		}
		if (button == GLFW.GLFW_MOUSE_BUTTON_2) {
			this.panning = true;
			this.dragging = false;
			this.autoSpin = false;
			return true;
		}
		if (button == GLFW.GLFW_MOUSE_BUTTON_3) {
			resetCamera();
			return true;
		}
		return false;
	}

	public boolean mouseDragged(double deltaX, double deltaY) {
		if (this.dragging) {
			this.yaw += (float) (deltaX * 0.02F);
			float twoPi = (float) (Math.PI * 2);
			if (this.yaw > twoPi) this.yaw -= twoPi;
			else if (this.yaw < 0.0F) this.yaw += twoPi;
			this.pitch = MathHelper.clamp(this.pitch + (float) (deltaY * 0.02F), -1.35F, 1.35F);
			return true;
		}
		if (this.panning) {
			this.panX += (float) deltaX;
			this.panY += (float) deltaY;
			return true;
		}
		return false;
	}

	public boolean mouseReleased(int button) {
		if (button == GLFW.GLFW_MOUSE_BUTTON_1 && (this.dragging || this.panning)) {
			this.dragging = false;
			this.panning = false;
			return true;
		}
		if (button == GLFW.GLFW_MOUSE_BUTTON_2 && this.panning) {
			this.panning = false;
			return true;
		}
		return false;
	}

	public boolean mouseScrolled(double mouseX, double mouseY, double verticalAmount, int vpX, int vpY, int vpW, int vpH) {
		if (mouseX >= vpX && mouseX <= vpX + vpW && mouseY >= vpY && mouseY <= vpY + vpH) {
			this.zoom = MathHelper.clamp(this.zoom + (float) (verticalAmount * 0.18F), 0.25F, 8.0F);
			return true;
		}
		return false;
	}

	public void render(DrawContext context, TextRenderer textRenderer, int vpX, int vpY, int vpW, int vpH) {
		context.fill(vpX, vpY, vpX + vpW, vpY + vpH, 0xFF0A0F16);
		context.drawBorder(vpX, vpY, vpW, vpH, 0xFF2A3D54);
		context.drawTextWithShadow(textRenderer, Text.literal("§b3D Preview"), vpX + 6, vpY + 5, 0x55FFFF);

		if (this.blueprint == null || this.blueprint.getBlocks().isEmpty() || this.meshCache == null || this.meshCache.faces.length == 0) {
			this.lastSurvivorCount = 0;
			int textBoxY = vpY + 22;
			int textBoxH = Math.max(16, vpH - 26);
			int maxTextW = Math.max(24, vpW - 16);
			List<OrderedText> lines = textRenderer.wrapLines(Text.literal(this.emptyMessage), maxTextW);
			int lineStep = textRenderer.fontHeight + 2;
			int maxLines = Math.max(1, textBoxH / lineStep);
			int drawCount = Math.min(lines.size(), maxLines);
			int startTextY = textBoxY + Math.max(0, (textBoxH - drawCount * lineStep) / 2);

			context.enableScissor(vpX + 2, vpY + 20, vpX + vpW - 2, vpY + vpH - 2);
			for (int i = 0; i < drawCount; i++) {
				OrderedText line = lines.get(i);
				int lineX = vpX + (vpW - textRenderer.getWidth(line)) / 2;
				context.drawTextWithShadow(textRenderer, line, lineX, startTextY + i * lineStep, 0x888888);
			}
			context.disableScissor();
			return;
		}

		MeshCache mesh = this.meshCache;
		int currentSlice = (this.sliceY == Integer.MAX_VALUE || this.sliceY > mesh.maxY)
			? mesh.maxY : Math.max(mesh.minY, Math.min(mesh.maxY, this.sliceY));

		double baseScale = Math.min((vpW - 28) / (mesh.maxDim * 1.5), (vpH - 28) / (mesh.maxDim * 1.4)) * this.zoom;
		baseScale = Math.max(1.5, Math.min(64.0, baseScale));

		double cosYaw = Math.cos(this.yaw);
		double sinYaw = Math.sin(this.yaw);
		double cosPitch = Math.cos(this.pitch);
		double sinPitch = Math.sin(this.pitch);
		double centerX = vpX + vpW / 2.0 + this.panX;
		double centerY = vpY + vpH / 2.0 + this.panY;

		boolean cacheHit = this.cachedProjMesh == mesh
			&& this.cachedProjYaw == this.yaw
			&& this.cachedProjPitch == this.pitch
			&& this.cachedProjZoom == this.zoom
			&& this.cachedProjPanX == this.panX
			&& this.cachedProjPanY == this.panY
			&& this.cachedProjSlice == currentSlice
			&& this.cachedProjVpX == vpX
			&& this.cachedProjVpY == vpY
			&& this.cachedProjVpW == vpW
			&& this.cachedProjVpH == vpH;

		int survivorCount;
		if (cacheHit) {
			survivorCount = this.lastSurvivorCount;
		} else {
			final double sunX = 0.355;
			final double sunY = 0.862;
			final double sunZ = -0.355;

			ensureBufferCapacity(mesh.faces.length);
			survivorCount = 0;

			for (CachedFace face : mesh.faces) {
				if (face.blockY > currentSlice) continue;
				if (face.occludedUnlessSliced && face.blockY + 1 <= currentSlice) continue;

				int bv = survivorCount * 4;
				double rnz1 = face.nx * sinYaw + face.nz * cosYaw;
				double rnz2 = face.ny * sinPitch + rnz1 * cosPitch;
				if (face.doubleSided) {
					if (Math.abs(rnz2) <= 0.001) continue;
				} else if (rnz2 <= 0.001) {
					continue;
				}

				float brightness;
				if (face.emissive) {
					brightness = 1.12F;
				} else {
					double dot = face.nx * sunX + face.ny * sunY + face.nz * sunZ;
					if (face.doubleSided && rnz2 < 0.0) {
						dot = -dot;
					}
					brightness = (float) MathHelper.clamp(0.58 + 0.42 * Math.max(0.0, dot), 0.46, 1.15);
				}

				projectVertex(bv, face.c0x, face.c0y, face.c0z, cosYaw, sinYaw, cosPitch, sinPitch, centerX, centerY, baseScale);
				projectVertex(bv + 1, face.c1x, face.c1y, face.c1z, cosYaw, sinYaw, cosPitch, sinPitch, centerX, centerY, baseScale);
				projectVertex(bv + 2, face.c2x, face.c2y, face.c2z, cosYaw, sinYaw, cosPitch, sinPitch, centerX, centerY, baseScale);
				projectVertex(bv + 3, face.c3x, face.c3y, face.c3z, cosYaw, sinYaw, cosPitch, sinPitch, centerX, centerY, baseScale);
				VoxelPreviewRenderHelper.applyTaperedSeamPad(this.projQuadX, this.projQuadY, bv, rnz2);

				this.projU[bv] = face.u0; this.projV[bv] = face.v0;
				this.projU[bv + 1] = face.u1; this.projV[bv + 1] = face.v1;
				this.projU[bv + 2] = face.u2; this.projV[bv + 2] = face.v2;
				this.projU[bv + 3] = face.u3; this.projV[bv + 3] = face.v3;

				int c0 = shadeColor(face.baseColor, brightness * face.ao0);
				int c1 = shadeColor(face.baseColor, brightness * face.ao1);
				int c2 = shadeColor(face.baseColor, brightness * face.ao2);
				int c3 = shadeColor(face.baseColor, brightness * face.ao3);
				this.projColor[survivorCount] = c0;
				this.projColorV0[survivorCount] = c0;
				this.projColorV1[survivorCount] = c1;
				this.projColorV2[survivorCount] = c2;
				this.projColorV3[survivorCount] = c3;
				this.survivorStates[survivorCount] = face.state;

				double cz1 = face.fcX * sinYaw + face.fcZ * cosYaw;
				float depth = (float) (face.fcY * sinPitch + cz1 * cosPitch);
				this.sortBuffer[survivorCount] = (((long) Float.floatToIntBits(depth + 100000.0F)) << 32) | (survivorCount & 0xFFFFFFFFL);
				survivorCount++;
			}

			Arrays.sort(this.sortBuffer, 0, survivorCount);
			this.lastSurvivorCount = survivorCount;
			this.lastVpX = vpX;
			this.lastVpY = vpY;
			this.lastVpW = vpW;
			this.lastVpH = vpH;
			this.cachedProjMesh = mesh;
			this.cachedProjYaw = this.yaw;
			this.cachedProjPitch = this.pitch;
			this.cachedProjZoom = this.zoom;
			this.cachedProjPanX = this.panX;
			this.cachedProjPanY = this.panY;
			this.cachedProjSlice = currentSlice;
			this.cachedProjVpX = vpX;
			this.cachedProjVpY = vpY;
			this.cachedProjVpW = vpW;
			this.cachedProjVpH = vpH;
		}

		context.enableScissor(vpX + 1, vpY + 1, vpX + vpW - 1, vpY + vpH - 1);

		renderGroundPedestal(context, mesh, cosYaw, sinYaw, cosPitch, sinPitch, centerX, centerY, baseScale);

		if (mesh.useTexturedAtlas) {
			context.draw();
			VoxelPreviewRenderHelper.drawTexturedBlockQuadBatch(
				context.getMatrices().peek().getPositionMatrix(),
				survivorCount,
				this.sortBuffer,
				this.projQuadX,
				this.projQuadY,
				this.projU,
				this.projV,
				this.projColorV0,
				this.projColorV1,
				this.projColorV2,
				this.projColorV3
			);
			RenderSystem.disableBlend();
		} else {
			VertexConsumer buffer = context.getVertexConsumers().getBuffer(RenderLayer.getGui());
			Matrix4f matrix = context.getMatrices().peek().getPositionMatrix();
			for (int i = 0; i < survivorCount; i++) {
				int sIdx = (int) (this.sortBuffer[i] & 0xFFFFFFFFL);
				int bv = sIdx * 4;
				buffer.vertex(matrix, this.projQuadX[bv], this.projQuadY[bv], 0.0F).color(this.projColorV0[sIdx]);
				buffer.vertex(matrix, this.projQuadX[bv + 1], this.projQuadY[bv + 1], 0.0F).color(this.projColorV1[sIdx]);
				buffer.vertex(matrix, this.projQuadX[bv + 2], this.projQuadY[bv + 2], 0.0F).color(this.projColorV2[sIdx]);
				buffer.vertex(matrix, this.projQuadX[bv + 3], this.projQuadY[bv + 3], 0.0F).color(this.projColorV3[sIdx]);
			}
			context.draw();
		}

		renderHud(context, textRenderer, vpX, vpY, vpW, vpH, currentSlice, mesh.minY, mesh.maxY);
		context.disableScissor();
	}

	private void projectVertex(
		int slot, float vx, float vy, float vz,
		double cosYaw, double sinYaw, double cosPitch, double sinPitch,
		double centerX, double centerY, double baseScale
	) {
		double x1 = vx * cosYaw - vz * sinYaw;
		double z1 = vx * sinYaw + vz * cosYaw;
		double y1 = vy * cosPitch - z1 * sinPitch;
		projQuadX[slot] = (float) (centerX + x1 * baseScale);
		projQuadY[slot] = (float) (centerY - y1 * baseScale);
	}

	private void renderGroundPedestal(
		DrawContext context, MeshCache mesh,
		double cosYaw, double sinYaw, double cosPitch, double sinPitch,
		double centerX, double centerY, double baseScale
	) {
		double gY = (mesh.minY - 0.5D) - mesh.cy;
		double gMinX = (mesh.minX - 0.5D) - mesh.cx;
		double gMaxX = (mesh.maxX + 0.5D) - mesh.cx;
		double gMinZ = (mesh.minZ - 0.5D) - mesh.cz;
		double gMaxZ = (mesh.maxZ + 0.5D) - mesh.cz;

		double[][] corners = {
			{gMinX, gY, gMinZ}, {gMinX, gY, gMaxZ}, {gMaxX, gY, gMaxZ}, {gMaxX, gY, gMinZ}
		};
		float[] sx = new float[4];
		float[] sy = new float[4];
		for (int i = 0; i < 4; i++) {
			double x1 = corners[i][0] * cosYaw - corners[i][2] * sinYaw;
			double z1 = corners[i][0] * sinYaw + corners[i][2] * cosYaw;
			double y1 = corners[i][1] * cosPitch - z1 * sinPitch;
			sx[i] = (float) (centerX + x1 * baseScale);
			sy[i] = (float) (centerY - y1 * baseScale);
		}
		VertexConsumer buffer = context.getVertexConsumers().getBuffer(RenderLayer.getGui());
		Matrix4f matrix = context.getMatrices().peek().getPositionMatrix();
		int groundCol = 0x2A101C28;
		buffer.vertex(matrix, sx[0], sy[0], 0.0F).color(groundCol);
		buffer.vertex(matrix, sx[1], sy[1], 0.0F).color(groundCol);
		buffer.vertex(matrix, sx[2], sy[2], 0.0F).color(groundCol);
		buffer.vertex(matrix, sx[3], sy[3], 0.0F).color(groundCol);
		context.draw();
	}

	private void renderHud(DrawContext context, TextRenderer textRenderer, int vpX, int vpY, int vpW, int vpH, int currentSlice, int minY, int maxY) {
		float deg = (float) Math.toDegrees(this.yaw) % 360.0F;
		if (deg < 0) deg += 360.0F;
		String facing = (deg >= 315.0F || deg < 45.0F) ? "§bN" : (deg < 135.0F ? "§eE" : (deg < 225.0F ? "§cS" : "§aW"));
		context.drawTextWithShadow(textRenderer, Text.literal("§6Dir: " + facing), vpX + 6, vpY + 18, 0xFFFFFF);
		if (currentSlice < maxY) {
			int cur = currentSlice - minY + 1;
			int tot = maxY - minY + 1;
			context.drawTextWithShadow(textRenderer, Text.literal("§eL" + cur + "/" + tot), vpX + 6, vpY + 29, 0xFFFF55);
		}
		String modKey = com.example.client.ClientKeybindLabels.get().modKey();
		String guide = "§8L-Drag: Rotate • " + modKey + "+L-Drag: Move • Scroll: Zoom";
		if (textRenderer.getWidth(guide) > vpW - 12) {
			guide = textRenderer.trimToWidth("§8L-Drag: Rotate • " + modKey + "+LC: Move • Scroll: Zoom", vpW - 12);
		}
		context.drawTextWithShadow(textRenderer, Text.literal(guide), vpX + vpW - textRenderer.getWidth(guide) - 6, vpY + vpH - 12, 0x667788);
	}

	private void ensureBufferCapacity(int count) {
		if (this.sortBuffer.length < count) {
			int newCap = Math.max(this.sortBuffer.length * 2, count);
			this.sortBuffer = new long[newCap];
			this.projQuadX = new float[newCap * 4];
			this.projQuadY = new float[newCap * 4];
			this.projU = new float[newCap * 4];
			this.projV = new float[newCap * 4];
			this.projColor = new int[newCap];
			this.projColorV0 = new int[newCap];
			this.projColorV1 = new int[newCap];
			this.projColorV2 = new int[newCap];
			this.projColorV3 = new int[newCap];
			this.survivorStates = new BlockState[newCap];
		}
	}

	private static class CachedFace {
		final BlockState state;
		final byte faceIndex;
		final int blockY;
		final boolean occludedUnlessSliced;
		final boolean emissive;
		final boolean doubleSided;
		final int baseColor;
		final float nx, ny, nz;
		final float fcX, fcY, fcZ;
		final float c0x, c0y, c0z, c1x, c1y, c1z, c2x, c2y, c2z, c3x, c3y, c3z;
		final float u0, v0, u1, v1, u2, v2, u3, v3;
		final float ao0, ao1, ao2, ao3;

		CachedFace(
			BlockState state,
			byte faceIndex, int blockY, boolean occludedUnlessSliced, boolean emissive, boolean doubleSided, int baseColor,
			float nx, float ny, float nz,
			float fcX, float fcY, float fcZ,
			float c0x, float c0y, float c0z, float c1x, float c1y, float c1z,
			float c2x, float c2y, float c2z, float c3x, float c3y, float c3z,
			float[] uvs,
			float[] ao
		) {
			this.state = state;
			this.faceIndex = faceIndex;
			this.blockY = blockY;
			this.occludedUnlessSliced = occludedUnlessSliced;
			this.emissive = emissive;
			this.doubleSided = doubleSided;
			this.baseColor = baseColor;
			this.nx = nx; this.ny = ny; this.nz = nz;
			this.fcX = fcX; this.fcY = fcY; this.fcZ = fcZ;
			this.c0x = c0x; this.c0y = c0y; this.c0z = c0z;
			this.c1x = c1x; this.c1y = c1y; this.c1z = c1z;
			this.c2x = c2x; this.c2y = c2y; this.c2z = c2z;
			this.c3x = c3x; this.c3y = c3y; this.c3z = c3z;
			this.u0 = uvs[0]; this.v0 = uvs[1];
			this.u1 = uvs[2]; this.v1 = uvs[3];
			this.u2 = uvs[4]; this.v2 = uvs[5];
			this.u3 = uvs[6]; this.v3 = uvs[7];
			this.ao0 = ao[0]; this.ao1 = ao[1]; this.ao2 = ao[2]; this.ao3 = ao[3];
		}
	}

	private static class MeshCache {
		final StructureBlueprint blueprint;
		final int minX, maxX, minY, maxY, minZ, maxZ;
		final double cx, cy, cz, maxDim;
		final boolean useTexturedAtlas;
		final CachedFace[] faces;

		MeshCache(StructureBlueprint bp, int minX, int maxX, int minY, int maxY, int minZ, int maxZ, double cx, double cy, double cz, double maxDim, boolean useTexturedAtlas, CachedFace[] faces) {
			this.blueprint = bp;
			this.minX = minX; this.maxX = maxX; this.minY = minY; this.maxY = maxY; this.minZ = minZ; this.maxZ = maxZ;
			this.cx = cx; this.cy = cy; this.cz = cz; this.maxDim = maxDim;
			this.useTexturedAtlas = useTexturedAtlas;
			this.faces = faces;
		}

		static MeshCache build(StructureBlueprint bp) {
			List<BlueprintBlock> blocks = bp.getBlocks();
			int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
			int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
			int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
			Map<Long, BlockState> stateByPos = new HashMap<>(blocks.size() * 2);
			Set<Long> occupied = new HashSet<>(blocks.size() * 2);
			for (BlueprintBlock b : blocks) {
				BlockPos p = b.offset();
				if (p.getX() < minX) minX = p.getX(); if (p.getX() > maxX) maxX = p.getX();
				if (p.getY() < minY) minY = p.getY(); if (p.getY() > maxY) maxY = p.getY();
				if (p.getZ() < minZ) minZ = p.getZ(); if (p.getZ() > maxZ) maxZ = p.getZ();
				long key = p.asLong();
				stateByPos.put(key, b.state());
				if (isOpaque(b.state())) {
					occupied.add(key);
				}
			}
			double cx = (minX + maxX) / 2.0, cy = (minY + maxY) / 2.0, cz = (minZ + maxZ) / 2.0;
			double maxDim = Math.max(Math.max(1, maxX - minX + 1), Math.max(Math.max(1, maxY - minY + 1), Math.max(1, maxZ - minZ + 1)));

			float[] whiteUv = VoxelPreviewRenderHelper.resolveFallbackWhiteUv();
			boolean useTexturedAtlas = whiteUv != null;
			Map<BlockState, VoxelPreviewRenderHelper.FaceVisual[]> visualCache = new IdentityHashMap<>();
			VoxelPreviewRenderHelper.OccluderLookup occluder = (ox, oy, oz) -> occupied.contains(BlockPos.asLong(ox, oy, oz));

			List<CachedFace> faceList = new ArrayList<>(blocks.size() * 3);
			for (BlueprintBlock b : blocks) {
				BlockPos p = b.offset();
				BlockState rawState = b.state();
				VoxelPreviewRenderHelper.NeighborStateLookup neighborLookup = (dx, dy, dz) ->
					stateByPos.get(BlockPos.asLong(p.getX() + dx, p.getY() + dy, p.getZ() + dz));
				BlockState state = VoxelPreviewRenderHelper.resolveConnectedPreviewState(rawState, neighborLookup, false);
				double relX = p.getX() - cx, relY = p.getY() - cy, relZ = p.getZ() - cz;

				List<VoxelPreviewRenderHelper.SubBox> subBoxes = VoxelPreviewRenderHelper.resolveNonFullSubBoxes(state);
				if (!subBoxes.isEmpty()) {
					VoxelPreviewRenderHelper.FaceVisual[] visuals = visualCache.computeIfAbsent(state, st -> {
						VoxelPreviewRenderHelper.FaceVisual[] arr = new VoxelPreviewRenderHelper.FaceVisual[6];
						for (int f = 0; f < 6; f++) {
							arr[f] = VoxelPreviewRenderHelper.resolveFaceVisual(st, f, BlockPos.ORIGIN, true, getBlockColor(st, f));
						}
						return arr;
					});
					boolean isSlab = VoxelPreviewRenderHelper.isSlabBottom(state) || VoxelPreviewRenderHelper.isSlabTop(state);
					for (VoxelPreviewRenderHelper.SubBox box : subBoxes) {
						float fcx = (box.x0() + box.x1()) * 0.5F;
						float fcy = (box.y0() + box.y1()) * 0.5F;
						float fcz = (box.z0() + box.z1()) * 0.5F;
						for (int f = 0; f < 6; f++) {
							if ((box.hiddenFaceMask() & (1 << f)) != 0) continue;
							int[] norm = NORMALS[f];
							long nKey = BlockPos.asLong(p.getX() + norm[0], p.getY() + norm[1], p.getZ() + norm[2]);
							boolean nOpaque = occupied.contains(nKey);
							boolean occludedUnlessSliced = false;

							if (isSlab) {
								BlockState nState = stateByPos.get(nKey);
								if (VoxelPreviewRenderHelper.shouldCullSlabFace(f, state, nState, nOpaque)) {
									if (f == 0) occludedUnlessSliced = true;
									else continue;
								}
							} else if (isBoxFaceFlushOnCellBoundary(f, box) && nOpaque) {
								if (f == 0) occludedUnlessSliced = true;
								else continue;
							}

							VoxelPreviewRenderHelper.FaceVisual fv = visuals[f];
							float[] uvs = resolveFaceUvs(fv, whiteUv, f, box.x0(), box.y0(), box.z0(), box.x1(), box.y1(), box.z1());
							float[] ao = fv.emissive()
								? new float[] { 1.0F, 1.0F, 1.0F, 1.0F }
								: computeSubBoxCornerAo(f, p.getX(), p.getY(), p.getZ(), box, occluder);
							float[][] c = VoxelPreviewRenderHelper.getSubBoxFaceCorners(f, box.x0(), box.y0(), box.z0(), box.x1(), box.y1(), box.z1());
							int col = fv.hasSprite() ? fv.tintArgb() : getBlockColor(state, f);

							faceList.add(new CachedFace(
								rawState,
								(byte) f, p.getY(), occludedUnlessSliced, fv.emissive(), false, col,
								norm[0], norm[1], norm[2],
								(float) (relX + fcx + norm[0] * 0.02), (float) (relY + fcy + norm[1] * 0.02), (float) (relZ + fcz + norm[2] * 0.02),
								(float) (relX + c[0][0]), (float) (relY + c[0][1]), (float) (relZ + c[0][2]),
								(float) (relX + c[1][0]), (float) (relY + c[1][1]), (float) (relZ + c[1][2]),
								(float) (relX + c[2][0]), (float) (relY + c[2][1]), (float) (relZ + c[2][2]),
								(float) (relX + c[3][0]), (float) (relY + c[3][1]), (float) (relZ + c[3][2]),
								uvs,
								ao
							));
						}
					}
				} else if (VoxelPreviewRenderHelper.usesBakedNonFullMesh(state)) {
					List<VoxelPreviewRenderHelper.PreviewQuad> baked = VoxelPreviewRenderHelper.extractNonFullPreviewQuads(
						state, BlockPos.ORIGIN, true, p.getX(), p.getY(), p.getZ(), occluder, whiteUv, Blueprint3DPreviewWidget::getBlockColor
					);
					float[] noAo = { 1.0F, 1.0F, 1.0F, 1.0F };
					for (VoxelPreviewRenderHelper.PreviewQuad q : baked) {
						boolean occludedUnlessSliced = q.cullFaceIndex() == 0;
						float[] ao = q.applyAo() ? computeNonFullQuadAo(q, p.getX(), p.getY(), p.getZ(), occluder) : noAo;
						faceList.add(new CachedFace(
							rawState,
							q.cullFaceIndex() >= 0 ? q.cullFaceIndex() : (byte) 0,
							p.getY(), occludedUnlessSliced, q.emissive(), q.doubleSided(), q.tintArgb(),
							q.nx(), q.ny(), q.nz(),
							(float) (relX + q.cx()), (float) (relY + q.cy()), (float) (relZ + q.cz()),
							(float) (relX + q.x0()), (float) (relY + q.y0()), (float) (relZ + q.z0()),
							(float) (relX + q.x1()), (float) (relY + q.y1()), (float) (relZ + q.z1()),
							(float) (relX + q.x2()), (float) (relY + q.y2()), (float) (relZ + q.z2()),
							(float) (relX + q.x3()), (float) (relY + q.y3()), (float) (relZ + q.z3()),
							new float[] { q.u0(), q.v0(), q.u1(), q.v1(), q.u2(), q.v2(), q.u3(), q.v3() },
							ao
						));
					}
				} else {
					VoxelPreviewRenderHelper.FaceVisual[] visuals = visualCache.computeIfAbsent(state, st -> {
						VoxelPreviewRenderHelper.FaceVisual[] arr = new VoxelPreviewRenderHelper.FaceVisual[6];
						for (int f = 0; f < 6; f++) {
							arr[f] = VoxelPreviewRenderHelper.resolveFaceVisual(st, f, BlockPos.ORIGIN, true, getBlockColor(st, f));
						}
						return arr;
					});
					for (int f = 0; f < 6; f++) {
						int[] norm = NORMALS[f];
						boolean occludedUnlessSliced = false;
						if (occupied.contains(BlockPos.asLong(p.getX() + norm[0], p.getY() + norm[1], p.getZ() + norm[2]))) {
							if (f == 0) occludedUnlessSliced = true;
							else continue;
						}
						VoxelPreviewRenderHelper.FaceVisual fv = visuals[f];
						float[] uvs = resolveFaceUvs(fv, whiteUv, f, -0.5F, -0.5F, -0.5F, 0.5F, 0.5F, 0.5F);
						float[] ao = fv.emissive()
							? new float[] { 1.0F, 1.0F, 1.0F, 1.0F }
							: VoxelPreviewRenderHelper.computeFaceCornerAo(f, p.getX(), p.getY(), p.getZ(), occluder);
						int col = fv.hasSprite() ? fv.tintArgb() : getBlockColor(state, f);
						double[][] c = getFaceCorners(f);
						faceList.add(new CachedFace(
							rawState,
							(byte) f, p.getY(), occludedUnlessSliced, fv.emissive(), false, col,
							norm[0], norm[1], norm[2],
							(float) (relX + norm[0] * 0.02), (float) (relY + norm[1] * 0.02), (float) (relZ + norm[2] * 0.02),
							(float) (relX + c[0][0]), (float) (relY + c[0][1]), (float) (relZ + c[0][2]),
							(float) (relX + c[1][0]), (float) (relY + c[1][1]), (float) (relZ + c[1][2]),
							(float) (relX + c[2][0]), (float) (relY + c[2][1]), (float) (relZ + c[2][2]),
							(float) (relX + c[3][0]), (float) (relY + c[3][1]), (float) (relZ + c[3][2]),
							uvs,
							ao
						));
					}
				}
			}
			return new MeshCache(bp, minX, maxX, minY, maxY, minZ, maxZ, cx, cy, cz, maxDim, useTexturedAtlas, faceList.toArray(new CachedFace[0]));
		}

		private static float[] computeNonFullQuadAo(
			VoxelPreviewRenderHelper.PreviewQuad q,
			int x, int y, int z,
			VoxelPreviewRenderHelper.OccluderLookup occluder
		) {
			if (q.cullFaceIndex() == 0) {
				return VoxelPreviewRenderHelper.computeFaceCornerAo(0, x, y, z, occluder);
			}
			if (q.cullFaceIndex() == 1 || (q.ny() < -0.7F && q.cy() <= -0.45F)) {
				return VoxelPreviewRenderHelper.computeFaceCornerAo(1, x, y, z, occluder);
			}
			if (q.cullFaceIndex() >= 2 && q.cullFaceIndex() <= 5) {
				return VoxelPreviewRenderHelper.computeFaceCornerAo(q.cullFaceIndex(), x, y, z, occluder);
			}
			float s = (q.ny() >= 0.35F) ? 0.96F : (q.ny() <= -0.35F ? 0.84F : 0.92F);
			return new float[] { s, s, s, s };
		}

		private static boolean isBoxFaceFlushOnCellBoundary(int f, VoxelPreviewRenderHelper.SubBox box) {
			return switch (f) {
				case 0 -> box.y1() >= 0.499F;
				case 1 -> box.y0() <= -0.499F;
				case 2 -> box.x1() >= 0.499F;
				case 3 -> box.x0() <= -0.499F;
				case 4 -> box.z1() >= 0.499F;
				default -> box.z0() <= -0.499F;
			};
		}

		private static float[] computeSubBoxCornerAo(
			int f, int x, int y, int z,
			VoxelPreviewRenderHelper.SubBox box,
			VoxelPreviewRenderHelper.OccluderLookup occluder
		) {
			if (isBoxFaceFlushOnCellBoundary(f, box)) {
				return VoxelPreviewRenderHelper.computeFaceCornerAo(f, x, y, z, occluder);
			}
			// Recessed horizontal faces (like TOP of bottom slab at y=0) still get soft side-wall AO from surrounding blocks
			return new float[] { 0.94F, 0.94F, 0.94F, 0.94F };
		}

		private static float[] resolveFaceUvs(
			VoxelPreviewRenderHelper.FaceVisual fv,
			float[] whiteUv,
			int f,
			float x0, float y0, float z0,
			float x1, float y1, float z1
		) {
			if (fv.hasSprite()) {
				return VoxelPreviewRenderHelper.mapSubBoxUvs(f, fv.u0(), fv.v0(), fv.u1(), fv.v1(), x0, y0, z0, x1, y1, z1);
			}
			if (whiteUv != null) {
				return new float[] { whiteUv[0], whiteUv[1], whiteUv[0], whiteUv[1], whiteUv[0], whiteUv[1], whiteUv[0], whiteUv[1] };
			}
			return new float[] { 0, 0, 0, 0, 0, 0, 0, 0 };
		}
	}

	private static boolean isOpaque(BlockState state) {
		return VoxelPreviewRenderHelper.isFullOpaqueBlock(state);
	}

	private static double[][] getFaceCorners(int f) {
		return switch (f) {
			case 0 -> new double[][]{{-0.5, 0.5, -0.5}, {-0.5, 0.5, 0.5}, {0.5, 0.5, 0.5}, {0.5, 0.5, -0.5}};
			case 1 -> new double[][]{{-0.5, -0.5, 0.5}, {-0.5, -0.5, -0.5}, {0.5, -0.5, -0.5}, {0.5, -0.5, 0.5}};
			case 2 -> new double[][]{{0.5, -0.5, -0.5}, {0.5, 0.5, -0.5}, {0.5, 0.5, 0.5}, {0.5, -0.5, 0.5}};
			case 3 -> new double[][]{{-0.5, -0.5, 0.5}, {-0.5, 0.5, 0.5}, {-0.5, 0.5, -0.5}, {-0.5, -0.5, -0.5}};
			case 4 -> new double[][]{{-0.5, -0.5, 0.5}, {0.5, -0.5, 0.5}, {0.5, 0.5, 0.5}, {-0.5, 0.5, 0.5}};
			default -> new double[][]{{0.5, -0.5, -0.5}, {-0.5, -0.5, -0.5}, {-0.5, 0.5, -0.5}, {0.5, 0.5, -0.5}};
		};
	}

	private static int getBlockColor(BlockState state, int face) {
		if (state == null) return 0xFF888888;
		Block block = state.getBlock();
		String id = Registries.BLOCK.getId(block).getPath().toLowerCase(Locale.ROOT);
		if (id.equals("grass_block") || id.equals("grass")) return face == 0 ? 0xFF5B8C32 : (face == 1 ? 0xFF866043 : 0xFF6A7B38);
		if (id.contains("dirt") || id.contains("mud") || id.contains("farmland")) return 0xFF866043;
		if (id.contains("leaves") || id.contains("moss")) return id.contains("cherry") ? 0xFFF48FB1 : 0xE63E7525;
		if (id.contains("spruce")) return 0xFF6B5030;
		if (id.contains("birch")) return 0xFFD7C58D;
		if (id.contains("dark_oak")) return 0xFF422A15;
		if (id.contains("oak") || id.contains("plank") || id.contains("log") || id.contains("fence")) return 0xFFB8945F;
		if (id.contains("glass")) return 0xAA80D8FF;
		if (id.contains("water")) return 0x991E88E5;
		if (id.contains("lava")) return 0xFFFF5722;
		if (id.contains("deepslate") || id.contains("blackstone") || id.contains("basalt")) return 0xFF3E3E42;
		if (id.contains("sandstone") || id.contains("sand")) return 0xFFD8CB9B;
		if (id.contains("cobble") || id.contains("stone")) return 0xFF888888;
		if (id.contains("brick")) return 0xFF964C3B;
		if (id.contains("gold")) return 0xFFFFD700;
		if (id.contains("iron")) return 0xFFD8D8D8;
		if (id.contains("copper")) return 0xFFC06C4C;
		if (id.contains("quartz")) return 0xFFECE6DC;
		if (id.contains("lantern") || id.contains("torch") || id.contains("glowstone")) return 0xFFFFD54F;
		if (id.contains("red")) return 0xFFB02E26;
		if (id.contains("blue")) return 0xFF3C44AA;
		if (id.contains("green")) return 0xFF5E7C16;
		if (id.contains("white")) return 0xFFF9F9F9;
		try {
			int mapRgb = block.getDefaultMapColor().color & 0xFFFFFF;
			if (mapRgb != 0) {
				return 0xFF000000 | mapRgb;
			}
		} catch (Throwable ignored) {}
		return 0xFF7F8C8D;
	}

	private static int shadeColor(int argb, float factor) {
		int a = (argb >> 24) & 0xFF;
		if (a == 0) a = 0xFF;
		int r = MathHelper.clamp((int) (((argb >> 16) & 0xFF) * factor), 0, 255);
		int g = MathHelper.clamp((int) (((argb >> 8) & 0xFF) * factor), 0, 255);
		int b = MathHelper.clamp((int) ((argb & 0xFF) * factor), 0, 255);
		return (a << 24) | (r << 16) | (g << 8) | b;
	}
}
