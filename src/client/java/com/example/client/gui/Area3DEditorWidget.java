package com.example.client.gui;

import com.example.network.StartCustomAreaEditPayload;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

/**
 * Interactive 3D voxel area editor for {@code BUILD -> AREA} mode.
 * <p>
 * Samples live world blocks inside {@code [pos1, pos2]} (defaulting every cell to {@link #ACTION_PLACE}),
 * supports 6-directional interior culling, Y-layer slicing, air-cell visualization, single-click and
 * 2-click sub-box multi-selection, and direct brush painting for Place / Leave Untouched / Remove (Air).
 */
public class Area3DEditorWidget {

	public static final byte ACTION_UNTOUCHED = 0;
	public static final byte ACTION_REMOVE = 1;
	public static final byte ACTION_PLACE = 2;

	public enum Tool {
		SELECT("Select"),
		BOX_SELECT("Box 2-Pt"),
		PAINT_UNTOUCHED("Untouched"),
		PAINT_PLACE("Place"),
		PAINT_REMOVE("Remove");

		private final String label;

		Tool(String label) {
			this.label = label;
		}

		public String getLabel() {
			return this.label;
		}
	}

	private static final int[][] NORMALS = {
		{0, 1, 0}, {0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}
	};

	private final int minX, minY, minZ;
	private final int sizeX, sizeY, sizeZ;
	private final int totalCells;

	private final BlockState[] worldStates;
	private final byte[] actions;
	private final BlockState[] targetStates;
	private final boolean[] selected;

	private boolean showAirCells = false;
	private int sliceY; // relative [0..sizeY-1], or sizeY-1 for all layers
	private Tool activeTool = Tool.SELECT;
	private int boxAnchorCell = -1;
	private int lastClickedCell = -1;

	private boolean meshDirty = true;
	private Face[] cachedFaces = new Face[0];
	private long[] sortBuffer = new long[2048];
	private float[] projQuadX = new float[2048 * 4];
	private float[] projQuadY = new float[2048 * 4];
	private int[] projColor = new int[2048];
	private int[] survivorCellIndices = new int[2048];
	private int lastSurvivorCount = 0;
	private int lastVpX, lastVpY, lastVpW, lastVpH;

	private float yaw = 0.785F;
	private float pitch = 0.48F;
	private float zoom = 1.0F;
	private float panX = 0.0F;
	private float panY = 0.0F;
	private boolean orbiting = false;
	private boolean panning = false;

	public Area3DEditorWidget(BlockPos pos1, BlockPos pos2, World world, BlockState defaultFillState) {
		this.minX = Math.min(pos1.getX(), pos2.getX());
		this.minY = Math.min(pos1.getY(), pos2.getY());
		this.minZ = Math.min(pos1.getZ(), pos2.getZ());
		int maxX = Math.max(pos1.getX(), pos2.getX());
		int maxY = Math.max(pos1.getY(), pos2.getY());
		int maxZ = Math.max(pos1.getZ(), pos2.getZ());
		this.sizeX = Math.max(1, maxX - this.minX + 1);
		this.sizeY = Math.max(1, maxY - this.minY + 1);
		this.sizeZ = Math.max(1, maxZ - this.minZ + 1);
		this.totalCells = this.sizeX * this.sizeY * this.sizeZ;

		this.worldStates = new BlockState[this.totalCells];
		this.actions = new byte[this.totalCells];
		this.targetStates = new BlockState[this.totalCells];
		this.selected = new boolean[this.totalCells];
		this.sliceY = this.sizeY - 1;

		BlockState safeFill = defaultFillState != null ? defaultFillState : Blocks.STONE_BRICKS.getDefaultState();
		BlockPos.Mutable mut = new BlockPos.Mutable();
		for (int y = 0; y < this.sizeY; y++) {
			for (int x = 0; x < this.sizeX; x++) {
				for (int z = 0; z < this.sizeZ; z++) {
					int idx = cellIndex(x, y, z);
					BlockState ws = Blocks.AIR.getDefaultState();
					if (world != null) {
						mut.set(this.minX + x, this.minY + y, this.minZ + z);
						BlockState s = world.getBlockState(mut);
						if (s != null) {
							ws = s;
						}
					}
					this.worldStates[idx] = ws;
					this.actions[idx] = ACTION_PLACE;
					this.targetStates[idx] = safeFill;
				}
			}
		}
	}

	public int cellIndex(int x, int y, int z) {
		return (y * this.sizeX + x) * this.sizeZ + z;
	}

	public int cellX(int idx) {
		return (idx / this.sizeZ) % this.sizeX;
	}

	public int cellY(int idx) {
		return idx / (this.sizeX * this.sizeZ);
	}

	public int cellZ(int idx) {
		return idx % this.sizeZ;
	}

	public int getSizeX() { return this.sizeX; }
	public int getSizeY() { return this.sizeY; }
	public int getSizeZ() { return this.sizeZ; }
	public int getTotalCells() { return this.totalCells; }
	public int getMinX() { return this.minX; }
	public int getMinY() { return this.minY; }
	public int getMinZ() { return this.minZ; }

	public Tool getActiveTool() { return this.activeTool; }
	public void setActiveTool(Tool tool) {
		this.activeTool = tool != null ? tool : Tool.SELECT;
		this.boxAnchorCell = -1;
	}

	public boolean isShowAirCells() { return this.showAirCells; }
	public void toggleShowAirCells() {
		this.showAirCells = !this.showAirCells;
		this.meshDirty = true;
	}

	public int getSliceY() { return this.sliceY; }
	public void stepSlice(int delta) {
		this.sliceY = MathHelper.clamp(this.sliceY + delta, 0, this.sizeY - 1);
		this.meshDirty = true;
	}
	public void resetSlice() {
		this.sliceY = this.sizeY - 1;
		this.meshDirty = true;
	}
	public String getSliceLabel() {
		return (this.sliceY >= this.sizeY - 1) ? "All" : ("L" + (this.sliceY + 1) + "/" + this.sizeY);
	}

	public void resetCamera() {
		this.yaw = 0.785F;
		this.pitch = 0.48F;
		this.zoom = 1.0F;
		this.panX = 0.0F;
		this.panY = 0.0F;
	}

	public void setCellAction(int idx, byte action, BlockState fillState) {
		if (idx < 0 || idx >= this.totalCells) return;
		this.actions[idx] = action;
		if (action == ACTION_PLACE && fillState != null) {
			this.targetStates[idx] = fillState;
		}
		this.meshDirty = true;
	}

	public byte getCellAction(int idx) {
		return (idx >= 0 && idx < this.totalCells) ? this.actions[idx] : ACTION_UNTOUCHED;
	}

	public BlockState getWorldState(int idx) {
		return (idx >= 0 && idx < this.totalCells) ? this.worldStates[idx] : Blocks.AIR.getDefaultState();
	}

	public BlockState getTargetState(int idx) {
		return (idx >= 0 && idx < this.totalCells) ? this.targetStates[idx] : Blocks.AIR.getDefaultState();
	}

	public boolean isCellSelected(int idx) {
		return idx >= 0 && idx < this.totalCells && this.selected[idx];
	}

	public int getSelectedCount() {
		int c = 0;
		for (boolean b : this.selected) if (b) c++;
		return c;
	}

	public int countByAction(byte action) {
		int c = 0;
		for (byte a : this.actions) if (a == action) c++;
		return c;
	}

	public void selectAll() {
		Arrays.fill(this.selected, true);
		this.meshDirty = true;
	}

	public void clearSelection() {
		Arrays.fill(this.selected, false);
		this.boxAnchorCell = -1;
		this.meshDirty = true;
	}

	public void selectSolidWorld() {
		for (int i = 0; i < this.totalCells; i++) {
			this.selected[i] = !isAirState(this.worldStates[i]);
		}
		this.meshDirty = true;
	}

	public void selectAirWorld() {
		for (int i = 0; i < this.totalCells; i++) {
			this.selected[i] = isAirState(this.worldStates[i]);
		}
		this.meshDirty = true;
	}

	public void invertSelection() {
		for (int i = 0; i < this.totalCells; i++) {
			this.selected[i] = !this.selected[i];
		}
		this.meshDirty = true;
	}

	public void selectBox(int idxA, int idxB) {
		if (idxA < 0 || idxA >= this.totalCells || idxB < 0 || idxB >= this.totalCells) return;
		int x0 = Math.min(cellX(idxA), cellX(idxB));
		int x1 = Math.max(cellX(idxA), cellX(idxB));
		int y0 = Math.min(cellY(idxA), cellY(idxB));
		int y1 = Math.max(cellY(idxA), cellY(idxB));
		int z0 = Math.min(cellZ(idxA), cellZ(idxB));
		int z1 = Math.max(cellZ(idxA), cellZ(idxB));
		for (int y = y0; y <= y1; y++) {
			for (int x = x0; x <= x1; x++) {
				for (int z = z0; z <= z1; z++) {
					this.selected[cellIndex(x, y, z)] = true;
				}
			}
		}
		this.meshDirty = true;
	}

	public int applyActionToSelection(byte action, BlockState fillState) {
		int updated = 0;
		for (int i = 0; i < this.totalCells; i++) {
			if (this.selected[i]) {
				this.actions[i] = action;
				if (action == ACTION_PLACE && fillState != null) {
					this.targetStates[i] = fillState;
				}
				updated++;
			}
		}
		if (updated > 0) {
			this.meshDirty = true;
		}
		return updated;
	}

	public void applyActionToAll(byte action, BlockState fillState) {
		for (int i = 0; i < this.totalCells; i++) {
			this.actions[i] = action;
			if (action == ACTION_PLACE && fillState != null) {
				this.targetStates[i] = fillState;
			}
		}
		this.meshDirty = true;
	}

	public void fillAirOnly(BlockState fillState) {
		for (int i = 0; i < this.totalCells; i++) {
			if (isAirState(this.worldStates[i])) {
				this.actions[i] = ACTION_PLACE;
				if (fillState != null) {
					this.targetStates[i] = fillState;
				}
			} else {
				this.actions[i] = ACTION_UNTOUCHED;
			}
		}
		this.meshDirty = true;
	}

	/**
	 * Compiles the current grid edits into a compact RLE {@link StartCustomAreaEditPayload}.
	 */
	public StartCustomAreaEditPayload buildPayload() {
		BlockPos p1 = new BlockPos(this.minX, this.minY, this.minZ);
		BlockPos p2 = new BlockPos(this.minX + this.sizeX - 1, this.minY + this.sizeY - 1, this.minZ + this.sizeZ - 1);

		Map<BlockState, Integer> paletteMap = new LinkedHashMap<>();
		List<Integer> paletteRawIds = new ArrayList<>();
		int[] codes = new int[this.totalCells];

		int idx = 0;
		for (int y = 0; y < this.sizeY; y++) {
			for (int x = 0; x < this.sizeX; x++) {
				for (int z = 0; z < this.sizeZ; z++) {
					int cell = cellIndex(x, y, z);
					byte act = this.actions[cell];
					if (act == ACTION_REMOVE) {
						codes[idx++] = StartCustomAreaEditPayload.CODE_REMOVE;
					} else if (act == ACTION_PLACE) {
						BlockState ts = this.targetStates[cell];
						if (ts == null || isAirState(ts)) {
							codes[idx++] = StartCustomAreaEditPayload.CODE_REMOVE;
						} else {
							Integer pIdx = paletteMap.get(ts);
							if (pIdx == null) {
								pIdx = paletteRawIds.size();
								paletteMap.put(ts, pIdx);
								paletteRawIds.add(Block.getRawIdFromState(ts));
							}
							codes[idx++] = StartCustomAreaEditPayload.CODE_PALETTE_OFFSET + pIdx;
						}
					} else {
						codes[idx++] = StartCustomAreaEditPayload.CODE_UNTOUCHED;
					}
				}
			}
		}

		return new StartCustomAreaEditPayload(p1, p2, paletteRawIds, StartCustomAreaEditPayload.encodeRle(codes));
	}

	public int pickHoveredCell(double mouseX, double mouseY) {
		if (this.orbiting || this.panning || this.lastSurvivorCount <= 0) {
			return -1;
		}
		if (mouseX < this.lastVpX + 1 || mouseX >= this.lastVpX + this.lastVpW - 1
				|| mouseY < this.lastVpY + 18 || mouseY >= this.lastVpY + this.lastVpH - 1) {
			return -1;
		}
		for (int i = this.lastSurvivorCount - 1; i >= 0; i--) {
			int sIdx = (int) (this.sortBuffer[i] & 0xFFFFFFFFL);
			int bv = sIdx * 4;
			if (Blueprint3DPreviewWidget.isPointInQuad(
					mouseX, mouseY,
					this.projQuadX[bv], this.projQuadY[bv],
					this.projQuadX[bv + 1], this.projQuadY[bv + 1],
					this.projQuadX[bv + 2], this.projQuadY[bv + 2],
					this.projQuadX[bv + 3], this.projQuadY[bv + 3])) {
				return this.survivorCellIndices[sIdx];
			}
		}
		return -1;
	}

	public boolean mouseClicked(double mouseX, double mouseY, int button, int vpX, int vpY, int vpW, int vpH, boolean shiftDown, BlockState activeBrushState) {
		if (mouseX < vpX || mouseX > vpX + vpW || mouseY < vpY || mouseY > vpY + vpH) {
			return false;
		}
		if (button == GLFW.GLFW_MOUSE_BUTTON_1) {
			int cell = pickHoveredCell(mouseX, mouseY);
			if (cell >= 0) {
				handleCellClick(cell, shiftDown, activeBrushState);
				return true;
			}
			// Clicking empty background in viewport orbits smoothly
			this.orbiting = true;
			return true;
		}
		if (button == GLFW.GLFW_MOUSE_BUTTON_2) {
			if (shiftDown) {
				this.panning = true;
			} else {
				this.orbiting = true;
			}
			return true;
		}
		if (button == GLFW.GLFW_MOUSE_BUTTON_3) {
			this.panning = true;
			return true;
		}
		return false;
	}

	private void handleCellClick(int cell, boolean shiftDown, BlockState activeBrushState) {
		switch (this.activeTool) {
			case SELECT -> {
				if (shiftDown && this.lastClickedCell >= 0) {
					selectBox(this.lastClickedCell, cell);
				} else {
					this.selected[cell] = !this.selected[cell];
					this.meshDirty = true;
				}
				this.lastClickedCell = cell;
			}
			case BOX_SELECT -> {
				if (this.boxAnchorCell < 0) {
					this.boxAnchorCell = cell;
					this.selected[cell] = true;
					this.meshDirty = true;
				} else {
					selectBox(this.boxAnchorCell, cell);
					this.boxAnchorCell = -1;
				}
				this.lastClickedCell = cell;
			}
			case PAINT_UNTOUCHED -> {
				setCellAction(cell, ACTION_UNTOUCHED, activeBrushState);
				this.lastClickedCell = cell;
			}
			case PAINT_PLACE -> {
				setCellAction(cell, ACTION_PLACE, activeBrushState);
				this.lastClickedCell = cell;
			}
			case PAINT_REMOVE -> {
				setCellAction(cell, ACTION_REMOVE, activeBrushState);
				this.lastClickedCell = cell;
			}
		}
	}

	public boolean mouseDragged(double deltaX, double deltaY) {
		if (this.orbiting) {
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
		if ((button == GLFW.GLFW_MOUSE_BUTTON_1 || button == GLFW.GLFW_MOUSE_BUTTON_2) && this.orbiting) {
			this.orbiting = false;
			return true;
		}
		if ((button == GLFW.GLFW_MOUSE_BUTTON_2 || button == GLFW.GLFW_MOUSE_BUTTON_3) && this.panning) {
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

	public List<Text> buildHoverTooltip(int cell) {
		if (cell < 0 || cell >= this.totalCells) return List.of();
		int wx = this.minX + cellX(cell);
		int wy = this.minY + cellY(cell);
		int wz = this.minZ + cellZ(cell);
		BlockState ws = this.worldStates[cell];
		String worldName = isAirState(ws) ? "Air" : ws.getBlock().getName().getString();
		byte act = this.actions[cell];
		String plan = switch (act) {
			case ACTION_PLACE -> {
				BlockState ts = this.targetStates[cell];
				String tName = ts != null && !isAirState(ts) ? ts.getBlock().getName().getString() : "Block";
				yield "§bPlace: §f" + tName;
			}
			case ACTION_REMOVE -> "§cRemove (Clear to Air)";
			default -> "§7Leave Untouched";
		};
		List<Text> lines = new ArrayList<>(4);
		lines.add(Text.literal("§e[" + wx + ", " + wy + ", " + wz + "] §7World: §f" + worldName));
		lines.add(Text.literal("§7Action: " + plan));
		if (this.selected[cell]) {
			lines.add(Text.literal("§6✔ Selected"));
		}
		if (this.activeTool == Tool.BOX_SELECT && this.boxAnchorCell >= 0) {
			lines.add(Text.literal("§eClick 2nd corner to select sub-box"));
		}
		return lines;
	}

	public void render(DrawContext context, TextRenderer textRenderer, int vpX, int vpY, int vpW, int vpH, int hoveredCell) {
		context.fill(vpX, vpY, vpX + vpW, vpY + vpH, 0xFF0A0F16);
		context.drawBorder(vpX, vpY, vpW, vpH, 0xFF2A3D54);
		String title = "§33D Area Editor §8(" + this.sizeX + "×" + this.sizeY + "×" + this.sizeZ + ")";
		context.drawTextWithShadow(textRenderer, Text.literal(title), vpX + 6, vpY + 5, 0xFFFFFF);

		if (this.meshDirty) {
			rebuildFaces();
			this.meshDirty = false;
		}

		double cx = (this.sizeX - 1) / 2.0;
		double cy = (this.sizeY - 1) / 2.0;
		double cz = (this.sizeZ - 1) / 2.0;
		double maxDim = Math.max(Math.max(1, this.sizeX), Math.max(this.sizeY, this.sizeZ));
		double baseScale = Math.min((vpW - 28) / (maxDim * 1.55), (vpH - 36) / (maxDim * 1.45)) * this.zoom;
		baseScale = Math.max(1.5, Math.min(64.0, baseScale));

		double cosYaw = Math.cos(this.yaw);
		double sinYaw = Math.sin(this.yaw);
		double cosPitch = Math.cos(this.pitch);
		double sinPitch = Math.sin(this.pitch);
		double centerX = vpX + vpW / 2.0 + this.panX;
		double centerY = vpY + vpH / 2.0 + this.panY + 4;

		final double sunX = 0.355;
		final double sunY = 0.862;
		final double sunZ = -0.355;

		ensureBufferCapacity(this.cachedFaces.length);
		int survivorCount = 0;

		for (Face face : this.cachedFaces) {
			int[] norm = NORMALS[face.faceIndex];
			int nx = norm[0], ny = norm[1], nz = norm[2];
			double rnz1 = nx * sinYaw + nz * cosYaw;
			double rnz2 = ny * sinPitch + rnz1 * cosPitch;
			if (rnz2 <= 0.001) continue;

			double dot = nx * sunX + ny * sunY + nz * sunZ;
			float brightness = (float) MathHelper.clamp(0.58 + 0.42 * Math.max(0.0, dot), 0.42, 1.25);
			int baseCol = face.baseColor;
			if (face.cellIndex == hoveredCell) {
				baseCol = blendColor(baseCol, 0xFFFFFFFF, 0.45F);
			} else if (this.selected[face.cellIndex] || face.cellIndex == this.boxAnchorCell) {
				baseCol = blendColor(baseCol, 0xFFFFD54F, 0.50F);
			}
			int shadedColor = shadeColor(baseCol, brightness);

			int bv = survivorCount * 4;
			projectVertex(bv, face.c0x, face.c0y, face.c0z, cosYaw, sinYaw, cosPitch, sinPitch, centerX, centerY, baseScale);
			projectVertex(bv + 1, face.c1x, face.c1y, face.c1z, cosYaw, sinYaw, cosPitch, sinPitch, centerX, centerY, baseScale);
			projectVertex(bv + 2, face.c2x, face.c2y, face.c2z, cosYaw, sinYaw, cosPitch, sinPitch, centerX, centerY, baseScale);
			projectVertex(bv + 3, face.c3x, face.c3y, face.c3z, cosYaw, sinYaw, cosPitch, sinPitch, centerX, centerY, baseScale);
			this.projColor[survivorCount] = shadedColor;
			this.survivorCellIndices[survivorCount] = face.cellIndex;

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

		context.enableScissor(vpX + 1, vpY + 1, vpX + vpW - 1, vpY + vpH - 1);

		VertexConsumer buffer = context.getVertexConsumers().getBuffer(RenderLayer.getGui());
		Matrix4f matrix = context.getMatrices().peek().getPositionMatrix();
		for (int i = 0; i < survivorCount; i++) {
			int sIdx = (int) (this.sortBuffer[i] & 0xFFFFFFFFL);
			int bv = sIdx * 4;
			int col = this.projColor[sIdx];
			buffer.vertex(matrix, this.projQuadX[bv], this.projQuadY[bv], 0.0F).color(col);
			buffer.vertex(matrix, this.projQuadX[bv + 1], this.projQuadY[bv + 1], 0.0F).color(col);
			buffer.vertex(matrix, this.projQuadX[bv + 2], this.projQuadY[bv + 2], 0.0F).color(col);
			buffer.vertex(matrix, this.projQuadX[bv + 3], this.projQuadY[bv + 3], 0.0F).color(col);
		}
		context.draw();

		String guide = "§8LMB: " + this.activeTool.getLabel() + " • RMB Drag: Orbit • Scroll: Zoom";
		context.drawTextWithShadow(textRenderer, Text.literal(guide), vpX + 6, vpY + vpH - 12, 0x778899);
		String layerTxt = "§e" + getSliceLabel();
		context.drawTextWithShadow(textRenderer, Text.literal(layerTxt), vpX + vpW - textRenderer.getWidth(layerTxt) - 6, vpY + 5, 0xFFFF55);

		context.disableScissor();
	}

	private void rebuildFaces() {
		double cx = (this.sizeX - 1) / 2.0;
		double cy = (this.sizeY - 1) / 2.0;
		double cz = (this.sizeZ - 1) / 2.0;

		boolean[] visible = new boolean[this.totalCells];
		boolean[] opaque = new boolean[this.totalCells];
		for (int y = 0; y <= this.sliceY && y < this.sizeY; y++) {
			for (int x = 0; x < this.sizeX; x++) {
				for (int z = 0; z < this.sizeZ; z++) {
					int idx = cellIndex(x, y, z);
					byte act = this.actions[idx];
					boolean worldSolid = !isAirState(this.worldStates[idx]);
					boolean isAirCell = !worldSolid && act == ACTION_UNTOUCHED;
					boolean showAsAirLayer = this.showAirCells && (y == this.sliceY || this.totalCells <= 4096);
					boolean vis = (act != ACTION_UNTOUCHED) || worldSolid || this.selected[idx] || idx == this.boxAnchorCell || (isAirCell && showAsAirLayer);
					visible[idx] = vis;
					opaque[idx] = vis && (act == ACTION_PLACE || (act == ACTION_UNTOUCHED && worldSolid));
				}
			}
		}

		List<Face> list = new ArrayList<>(Math.min(65536, this.totalCells * 2));
		for (int y = 0; y <= this.sliceY && y < this.sizeY; y++) {
			for (int x = 0; x < this.sizeX; x++) {
				for (int z = 0; z < this.sizeZ; z++) {
					int idx = cellIndex(x, y, z);
					if (!visible[idx]) continue;

					double relX = x - cx;
					double relY = y - cy;
					double relZ = z - cz;
					for (int f = 0; f < 6; f++) {
						int[] norm = NORMALS[f];
						int nx = x + norm[0], ny = y + norm[1], nz = z + norm[2];
						if (nx >= 0 && nx < this.sizeX && ny >= 0 && ny <= this.sliceY && nz >= 0 && nz < this.sizeZ) {
							int nIdx = cellIndex(nx, ny, nz);
							if (opaque[idx] && opaque[nIdx] && !this.selected[idx] && this.actions[idx] == this.actions[nIdx]) {
								continue;
							}
						}
						int col = resolveCellFaceColor(idx, f);
						double[][] c = getFaceCorners(f);
						list.add(new Face(
							idx, (byte) f, col,
							(float) (relX + norm[0] * 0.02), (float) (relY + norm[1] * 0.02), (float) (relZ + norm[2] * 0.02),
							(float) (relX + c[0][0]), (float) (relY + c[0][1]), (float) (relZ + c[0][2]),
							(float) (relX + c[1][0]), (float) (relY + c[1][1]), (float) (relZ + c[1][2]),
							(float) (relX + c[2][0]), (float) (relY + c[2][1]), (float) (relZ + c[2][2]),
							(float) (relX + c[3][0]), (float) (relY + c[3][1]), (float) (relZ + c[3][2])
						));
					}
				}
			}
		}
		this.cachedFaces = list.toArray(new Face[0]);
	}

	private int resolveCellFaceColor(int idx, int face) {
		byte act = this.actions[idx];
		if (act == ACTION_REMOVE) {
			return 0xDDE53935;
		}
		if (act == ACTION_PLACE) {
			int targetCol = getBlockColor(this.targetStates[idx], face);
			return blendColor(targetCol, 0xFF00E5FF, 0.14F);
		}
		BlockState ws = this.worldStates[idx];
		if (isAirState(ws)) {
			return 0x44455A64;
		}
		return blendColor(getBlockColor(ws, face), 0xFF1E293B, 0.28F);
	}

	private void projectVertex(
		int slot, float vx, float vy, float vz,
		double cosYaw, double sinYaw, double cosPitch, double sinPitch,
		double centerX, double centerY, double baseScale
	) {
		double x1 = vx * cosYaw - vz * sinYaw;
		double z1 = vx * sinYaw + vz * cosYaw;
		double y1 = vy * cosPitch - z1 * sinPitch;
		this.projQuadX[slot] = (float) (centerX + x1 * baseScale);
		this.projQuadY[slot] = (float) (centerY - y1 * baseScale);
	}

	private void ensureBufferCapacity(int count) {
		if (this.sortBuffer.length < count) {
			int newCap = Math.max(this.sortBuffer.length * 2, count);
			this.sortBuffer = new long[newCap];
			this.projQuadX = new float[newCap * 4];
			this.projQuadY = new float[newCap * 4];
			this.projColor = new int[newCap];
			this.survivorCellIndices = new int[newCap];
		}
	}

	private static boolean isAirState(BlockState state) {
		if (state == null) return true;
		try {
			return state.isAir();
		} catch (Throwable ignored) {
			return false;
		}
	}

	private static double[][] getFaceCorners(int f) {
		return switch (f) {
			case 0 -> new double[][]{{-0.48, 0.48, -0.48}, {-0.48, 0.48, 0.48}, {0.48, 0.48, 0.48}, {0.48, 0.48, -0.48}};
			case 1 -> new double[][]{{-0.48, -0.48, 0.48}, {-0.48, -0.48, -0.48}, {0.48, -0.48, -0.48}, {0.48, -0.48, 0.48}};
			case 2 -> new double[][]{{0.48, -0.48, -0.48}, {0.48, 0.48, -0.48}, {0.48, 0.48, 0.48}, {0.48, -0.48, 0.48}};
			case 3 -> new double[][]{{-0.48, -0.48, 0.48}, {-0.48, 0.48, 0.48}, {-0.48, 0.48, -0.48}, {-0.48, -0.48, -0.48}};
			case 4 -> new double[][]{{-0.48, -0.48, 0.48}, {0.48, -0.48, 0.48}, {0.48, 0.48, 0.48}, {-0.48, 0.48, 0.48}};
			default -> new double[][]{{0.48, -0.48, -0.48}, {-0.48, -0.48, -0.48}, {-0.48, 0.48, -0.48}, {0.48, 0.48, -0.48}};
		};
	}

	private static int getBlockColor(BlockState state, int face) {
		if (state == null) return 0xFF888888;
		try {
			Block block = state.getBlock();
			String id = Registries.BLOCK.getId(block).getPath().toLowerCase(Locale.ROOT);
			if (id.equals("grass_block") || id.equals("grass")) return face == 0 ? 0xFF5B8C32 : (face == 1 ? 0xFF866043 : 0xFF6A7B38);
			if (id.contains("dirt") || id.contains("mud") || id.contains("farmland")) return 0xFF866043;
			if (id.contains("leaves") || id.contains("moss")) return 0xE63E7525;
			if (id.contains("oak") || id.contains("plank") || id.contains("log")) return 0xFFB8945F;
			if (id.contains("glass")) return 0xAA80D8FF;
			if (id.contains("water")) return 0x991E88E5;
			if (id.contains("lava")) return 0xFFFF5722;
			if (id.contains("deepslate") || id.contains("blackstone")) return 0xFF3E3E42;
			if (id.contains("sand")) return 0xFFD8CB9B;
			if (id.contains("cobble") || id.contains("stone")) return 0xFF888888;
			if (id.contains("brick")) return 0xFF964C3B;
			int mapRgb = block.getDefaultMapColor().color & 0xFFFFFF;
			if (mapRgb != 0) return 0xFF000000 | mapRgb;
		} catch (Throwable ignored) {}
		return 0xFF7F8C8D;
	}

	private static int blendColor(int base, int overlay, float t) {
		int a = (base >> 24) & 0xFF;
		if (a == 0) a = 0xFF;
		int r = (int) MathHelper.lerp(t, (base >> 16) & 0xFF, (overlay >> 16) & 0xFF);
		int g = (int) MathHelper.lerp(t, (base >> 8) & 0xFF, (overlay >> 8) & 0xFF);
		int b = (int) MathHelper.lerp(t, base & 0xFF, overlay & 0xFF);
		return (a << 24) | (r << 16) | (g << 8) | b;
	}

	private static int shadeColor(int argb, float factor) {
		int a = (argb >> 24) & 0xFF;
		if (a == 0) a = 0xFF;
		int r = MathHelper.clamp((int) (((argb >> 16) & 0xFF) * factor), 0, 255);
		int g = MathHelper.clamp((int) (((argb >> 8) & 0xFF) * factor), 0, 255);
		int b = MathHelper.clamp((int) ((argb & 0xFF) * factor), 0, 255);
		return (a << 24) | (r << 16) | (g << 8) | b;
	}

	private static final class Face {
		final int cellIndex;
		final byte faceIndex;
		final int baseColor;
		final float fcX, fcY, fcZ;
		final float c0x, c0y, c0z, c1x, c1y, c1z, c2x, c2y, c2z, c3x, c3y, c3z;

		Face(int cellIndex, byte faceIndex, int baseColor,
			float fcX, float fcY, float fcZ,
			float c0x, float c0y, float c0z, float c1x, float c1y, float c1z,
			float c2x, float c2y, float c2z, float c3x, float c3y, float c3z) {
			this.cellIndex = cellIndex;
			this.faceIndex = faceIndex;
			this.baseColor = baseColor;
			this.fcX = fcX; this.fcY = fcY; this.fcZ = fcZ;
			this.c0x = c0x; this.c0y = c0y; this.c0z = c0z;
			this.c1x = c1x; this.c1y = c1y; this.c1z = c1z;
			this.c2x = c2x; this.c2y = c2y; this.c2z = c2z;
			this.c3x = c3x; this.c3y = c3y; this.c3z = c3z;
		}
	}
}
