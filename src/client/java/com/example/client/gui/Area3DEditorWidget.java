package com.example.client.gui;

import com.example.network.StartCustomAreaEditPayload;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.FluidBlock;
import net.minecraft.block.StainedGlassPaneBlock;
import net.minecraft.block.TranslucentBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.color.world.BiomeColors;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.block.BlockRenderManager;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.client.render.model.BakedQuad;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.Sprite;
import net.minecraft.registry.Registries;
import net.minecraft.resource.Resource;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.World;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

/**
 * Interactive 3D voxel area editor for {@code BUILD -> AREA} mode.
 * <p>
 * Renders non-air world blocks in their actual Minecraft textures/biome tints (leaving air invisible
 * unless {@link #setFillAirEnabled(boolean, BlockState)} is enabled), supports click-and-drag voxel
 * multi-selection on blocks (while dragging on empty space orbits), block-type checklist filtering,
 * Y-layer slicing, and Place / Leave Untouched / Remove (Air) assignments per cell.
 */
public class Area3DEditorWidget {

	public static final byte ACTION_UNTOUCHED = 0;
	public static final byte ACTION_REMOVE = 1;
	public static final byte ACTION_PLACE = 2;

	private static final int[][] NORMALS = {
		{0, 1, 0}, {0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}
	};

	private static final Direction[] FACE_DIRS = {
		Direction.UP, Direction.DOWN, Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH
	};

	private static final Map<Identifier, Integer> SPRITE_AVG_ARGB_CACHE = new ConcurrentHashMap<>();

	public static final class BlockTypeEntry {
		public final Block block;
		public final Identifier id;
		public final String displayName;
		public final int count;
		public boolean checked;

		BlockTypeEntry(Block block, Identifier id, String displayName, int count) {
			this.block = block;
			this.id = id;
			this.displayName = displayName;
			this.count = count;
		}
	}

	private final int minX, minY, minZ;
	private final int sizeX, sizeY, sizeZ;
	private final int totalCells;
	private final World world;

	private final BlockState[] worldStates;
	private final byte[] actions;
	private final BlockState[] targetStates;
	private final boolean[] selected;
	private final List<BlockTypeEntry> blockTypes;
	private final int worldAirCount;

	private boolean fillAirEnabled = false;
	private int sliceY;

	private static final int MAX_UNDO_HISTORY = 32;
	private final Deque<EditorSnapshot> undoStack = new ArrayDeque<>();
	private final Deque<EditorSnapshot> redoStack = new ArrayDeque<>();

	private record EditorSnapshot(byte[] actions, BlockState[] targetStates, boolean[] selected, boolean fillAirEnabled) {}

	private boolean meshDirty = true;
	private int meshVersion = 0;
	private boolean useTexturedAtlas = false;
	private Face[] cachedFaces = new Face[0];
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
	private int[] survivorCellIndices = new int[2048];
	private Face[] survivorFaces = new Face[2048];
	private float[] survivorBrightness = new float[2048];
	private int lastSurvivorCount = 0;
	private int lastVpX, lastVpY, lastVpW, lastVpH;

	private int cachedProjMeshVersion = -1;
	private float cachedProjYaw = Float.NaN;
	private float cachedProjPitch = Float.NaN;
	private float cachedProjZoom = Float.NaN;
	private float cachedProjPanX = Float.NaN;
	private float cachedProjPanY = Float.NaN;
	private int cachedProjVpX = -1, cachedProjVpY = -1, cachedProjVpW = -1, cachedProjVpH = -1;
	private int cachedProjHoveredCell = Integer.MIN_VALUE;

	private float yaw = 0.785F;
	private float pitch = 0.48F;
	private float zoom = 1.0F;
	private float panX = 0.0F;
	private float panY = 0.0F;
	private boolean orbiting = false;
	private boolean panning = false;

	private boolean dragSelecting = false;
	private boolean dragTargetValue = true;
	private double dragPrevX = 0.0D;
	private double dragPrevY = 0.0D;

	public Area3DEditorWidget(BlockPos pos1, BlockPos pos2, World world, BlockState defaultFillState) {
		this.world = world;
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

		BlockState safeFill = defaultFillState != null ? defaultFillState : safeDefaultBrickState();
		BlockState safeAir = safeDefaultAirState();
		Map<Block, Integer> counts = new LinkedHashMap<>();
		int airCount = 0;
		BlockPos.Mutable mut = new BlockPos.Mutable();
		for (int y = 0; y < this.sizeY; y++) {
			for (int x = 0; x < this.sizeX; x++) {
				for (int z = 0; z < this.sizeZ; z++) {
					int idx = cellIndex(x, y, z);
					BlockState ws = safeAir;
					if (world != null) {
						mut.set(this.minX + x, this.minY + y, this.minZ + z);
						BlockState s = world.getBlockState(mut);
						if (s != null) {
							ws = s;
						}
					}
					this.worldStates[idx] = ws;
					this.actions[idx] = ACTION_UNTOUCHED;
					this.targetStates[idx] = safeFill;
					if (isAirState(ws)) {
						airCount++;
					} else {
						counts.merge(ws.getBlock(), 1, Integer::sum);
					}
				}
			}
		}
		this.worldAirCount = airCount;
		this.blockTypes = new ArrayList<>();
		rebuildBlockTypes();
	}

	private Block effectiveListBlock(int idx) {
		byte act = this.actions[idx];
		if (act == ACTION_PLACE && this.targetStates[idx] != null && !isAirState(this.targetStates[idx])) {
			try {
				return this.targetStates[idx].getBlock();
			} catch (Throwable ignored) {
				return null;
			}
		}
		if (!isAirState(this.worldStates[idx])) {
			try {
				return this.worldStates[idx].getBlock();
			} catch (Throwable ignored) {
				return null;
			}
		}
		return null;
	}

	private void rebuildBlockTypes() {
		Map<Block, Integer> counts = new LinkedHashMap<>();
		for (int i = 0; i < this.totalCells; i++) {
			Block b = effectiveListBlock(i);
			if (b != null) {
				counts.merge(b, 1, Integer::sum);
			}
		}
		List<BlockTypeEntry> scanned = new ArrayList<>(counts.size());
		for (Map.Entry<Block, Integer> entry : counts.entrySet()) {
			Block block = entry.getKey();
			Identifier id = null;
			try {
				id = Registries.BLOCK.getId(block);
			} catch (Throwable ignored) {}
			String name;
			try {
				name = block.getName().getString();
			} catch (Throwable ignored) {
				name = id != null ? id.getPath() : "Block";
			}
			BlockTypeEntry item = new BlockTypeEntry(block, id, name, entry.getValue());
			boolean hasMatch = false;
			boolean allSelected = true;
			for (int i = 0; i < this.totalCells; i++) {
				if (effectiveListBlock(i) == block) {
					hasMatch = true;
					if (!this.selected[i]) {
						allSelected = false;
						break;
					}
				}
			}
			item.checked = hasMatch && allSelected;
			scanned.add(item);
		}
		scanned.sort(Comparator.comparingInt((BlockTypeEntry e) -> e.count).reversed()
			.thenComparing(e -> e.displayName));
		this.blockTypes.clear();
		this.blockTypes.addAll(scanned);
	}

	private void syncBlockTypeCheckboxes() {
		for (BlockTypeEntry item : this.blockTypes) {
			boolean hasMatch = false;
			boolean allSelected = true;
			for (int i = 0; i < this.totalCells; i++) {
				if (effectiveListBlock(i) == item.block) {
					hasMatch = true;
					if (!this.selected[i]) {
						allSelected = false;
						break;
					}
				}
			}
			item.checked = hasMatch && allSelected;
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
	public int getWorldAirCount() { return this.worldAirCount; }
	public List<BlockTypeEntry> getBlockTypes() { return this.blockTypes; }
	public boolean isFillAirEnabled() { return this.fillAirEnabled; }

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

	public boolean canUndo() { return !this.undoStack.isEmpty(); }
	public boolean canRedo() { return !this.redoStack.isEmpty(); }

	private void pushUndoSnapshot() {
		if (this.undoStack.size() >= MAX_UNDO_HISTORY) {
			this.undoStack.removeLast();
		}
		this.undoStack.push(new EditorSnapshot(
			this.actions.clone(),
			this.targetStates.clone(),
			this.selected.clone(),
			this.fillAirEnabled
		));
		this.redoStack.clear();
	}

	private void restoreSnapshot(EditorSnapshot snap) {
		System.arraycopy(snap.actions(), 0, this.actions, 0, Math.min(snap.actions().length, this.totalCells));
		System.arraycopy(snap.targetStates(), 0, this.targetStates, 0, Math.min(snap.targetStates().length, this.totalCells));
		if (snap.selected() != null) {
			System.arraycopy(snap.selected(), 0, this.selected, 0, Math.min(snap.selected().length, this.totalCells));
		} else {
			Arrays.fill(this.selected, false);
		}
		this.fillAirEnabled = snap.fillAirEnabled();
		rebuildBlockTypes();
		syncBlockTypeCheckboxes();
		this.meshDirty = true;
	}

	public boolean undo() {
		if (this.undoStack.isEmpty()) {
			return false;
		}
		this.redoStack.push(new EditorSnapshot(
			this.actions.clone(),
			this.targetStates.clone(),
			this.selected.clone(),
			this.fillAirEnabled
		));
		restoreSnapshot(this.undoStack.pop());
		return true;
	}

	public boolean redo() {
		if (this.redoStack.isEmpty()) {
			return false;
		}
		this.undoStack.push(new EditorSnapshot(
			this.actions.clone(),
			this.targetStates.clone(),
			this.selected.clone(),
			this.fillAirEnabled
		));
		restoreSnapshot(this.redoStack.pop());
		return true;
	}

	private boolean isCellAllowedForPlacement(int idx, BlockState fillState) {
		if (this.world == null || fillState == null || isAirState(fillState)) {
			return true;
		}
		int x = cellX(idx);
		int y = cellY(idx);
		int z = cellZ(idx);
		BlockPos worldPos = new BlockPos(this.minX + x, this.minY + y, this.minZ + z);
		boolean isBottomLayer = (y == 0);
		boolean isTopLayer = (y == this.sizeY - 1);
		BlockState resolved = com.example.blueprint.BlockJoiningHelper.resolveAreaFillStateAt(
			this.world, worldPos, fillState, isBottomLayer, isTopLayer, this.sizeY
		);
		return com.example.blueprint.BlockJoiningHelper.shouldIncludeAreaFillCell(
			this.world, worldPos, resolved, fillState, isBottomLayer, isTopLayer,
			this.sizeX, this.sizeY, this.sizeZ, x, y, z
		);
	}

	private BlockState resolveCellTargetState(int idx, BlockState fillState) {
		if (this.world == null || fillState == null || isAirState(fillState)) {
			return fillState;
		}
		int x = cellX(idx);
		int y = cellY(idx);
		int z = cellZ(idx);
		BlockPos worldPos = new BlockPos(this.minX + x, this.minY + y, this.minZ + z);
		BlockState resolved = com.example.blueprint.BlockJoiningHelper.resolveAreaFillStateAt(
			this.world, worldPos, fillState, (y == 0), (y == this.sizeY - 1), this.sizeY
		);
		return resolved != null ? resolved : fillState;
	}

	public void setFillAirEnabled(boolean enabled, BlockState fillState) {
		if (this.fillAirEnabled == enabled) {
			return;
		}
		pushUndoSnapshot();
		this.fillAirEnabled = enabled;
		BlockState safe = fillState != null ? fillState : safeDefaultBrickState();
		for (int i = 0; i < this.totalCells; i++) {
			if (isAirState(this.worldStates[i])) {
				if (enabled && isCellAllowedForPlacement(i, safe)) {
					this.actions[i] = ACTION_PLACE;
					this.targetStates[i] = resolveCellTargetState(i, safe);
				} else {
					this.actions[i] = ACTION_UNTOUCHED;
					this.selected[i] = false;
				}
			}
		}
		rebuildBlockTypes();
		this.meshDirty = true;
	}

	/**
	 * Re-orients all existing {@link #ACTION_PLACE} cells matching {@code orientedState.getBlock()}
	 * (plus Air-fill targets when enabled) so rotating inside the 3D Editor updates placed stairs,
	 * slabs, chests, logs, and directional blocks live in 3D without losing their coordinates.
	 */
	public void reorientPlacedBlocks(BlockState orientedState) {
		if (orientedState == null || isAirState(orientedState)) {
			return;
		}
		Block targetBlock = orientedState.getBlock();
		boolean changed = false;
		for (int i = 0; i < this.totalCells; i++) {
			if (this.actions[i] == ACTION_PLACE && this.targetStates[i] != null && this.targetStates[i].getBlock() == targetBlock) {
				if (!Objects.equals(this.targetStates[i], orientedState)) {
					if (!changed) {
						pushUndoSnapshot();
						changed = true;
					}
					this.targetStates[i] = orientedState;
				}
			}
		}
		if (changed) {
			rebuildBlockTypes();
			this.meshDirty = true;
		}
	}

	public void updateFillAirBlockState(BlockState newState) {
		if (!this.fillAirEnabled || newState == null || isAirState(newState)) {
			return;
		}
		boolean anyChange = false;
		for (int i = 0; i < this.totalCells; i++) {
			if (!isAirState(this.worldStates[i])) {
				continue;
			}
			boolean allowed = isCellAllowedForPlacement(i, newState);
			byte desiredAction = allowed ? ACTION_PLACE : ACTION_UNTOUCHED;
			BlockState desiredState = allowed ? resolveCellTargetState(i, newState) : this.targetStates[i];
			if (this.actions[i] != desiredAction || (allowed && !Objects.equals(this.targetStates[i], desiredState))) {
				anyChange = true;
				break;
			}
		}
		if (!anyChange) {
			return;
		}
		pushUndoSnapshot();
		for (int i = 0; i < this.totalCells; i++) {
			if (!isAirState(this.worldStates[i])) {
				continue;
			}
			if (isCellAllowedForPlacement(i, newState)) {
				this.actions[i] = ACTION_PLACE;
				this.targetStates[i] = resolveCellTargetState(i, newState);
			} else {
				this.actions[i] = ACTION_UNTOUCHED;
			}
		}
		rebuildBlockTypes();
		this.meshDirty = true;
	}

	public void selectCell(int idx, boolean value) {
		if (idx < 0 || idx >= this.totalCells) return;
		this.selected[idx] = value;
		syncBlockTypeCheckboxes();
		this.meshDirty = true;
	}

	/**
	 * Toggles selection state of a single cell as an undoable history step.
	 */
	public boolean toggleCellSelectionWithUndo(int idx) {
		if (idx < 0 || idx >= this.totalCells) return false;
		pushUndoSnapshot();
		this.selected[idx] = !this.selected[idx];
		syncBlockTypeCheckboxes();
		this.meshDirty = true;
		return true;
	}

	/**
	 * Applies a uniform selection change across one or more cells as a single undoable history step.
	 */
	public int selectCellsWithUndo(boolean value, int... indices) {
		if (indices == null || indices.length == 0) return 0;
		boolean anyChange = false;
		for (int idx : indices) {
			if (idx >= 0 && idx < this.totalCells && this.selected[idx] != value) {
				anyChange = true;
				break;
			}
		}
		if (!anyChange) return 0;
		pushUndoSnapshot();
		int changed = 0;
		for (int idx : indices) {
			if (idx >= 0 && idx < this.totalCells && this.selected[idx] != value) {
				this.selected[idx] = value;
				changed++;
			}
		}
		syncBlockTypeCheckboxes();
		this.meshDirty = true;
		return changed;
	}

	public void toggleBlockTypeSelection(int typeIndex) {
		if (typeIndex < 0 || typeIndex >= this.blockTypes.size()) {
			return;
		}
		BlockTypeEntry entry = this.blockTypes.get(typeIndex);
		boolean targetChecked = !entry.checked;
		boolean anyChange = false;
		for (int i = 0; i < this.totalCells; i++) {
			if (effectiveListBlock(i) == entry.block && this.selected[i] != targetChecked) {
				anyChange = true;
				break;
			}
		}
		if (anyChange) {
			pushUndoSnapshot();
		}
		entry.checked = targetChecked;
		for (int i = 0; i < this.totalCells; i++) {
			if (effectiveListBlock(i) == entry.block) {
				this.selected[i] = targetChecked;
			}
		}
		syncBlockTypeCheckboxes();
		this.meshDirty = true;
	}

	public void setCellAction(int idx, byte action, BlockState fillState) {
		if (idx < 0 || idx >= this.totalCells) return;
		this.actions[idx] = action;
		if (action == ACTION_PLACE && fillState != null) {
			this.targetStates[idx] = fillState;
		}
		rebuildBlockTypes();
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

	boolean isOrbiting() {
		return this.orbiting;
	}

	boolean isPanning() {
		return this.panning;
	}

	public void clearSelection() {
		Arrays.fill(this.selected, false);
		for (BlockTypeEntry e : this.blockTypes) {
			e.checked = false;
		}
		this.meshDirty = true;
	}

	/**
	 * Clears the active block selection as an undoable history step (no-op when nothing is selected).
	 */
	public void clearSelectionWithUndo() {
		if (getSelectedCount() <= 0) {
			return;
		}
		pushUndoSnapshot();
		clearSelection();
	}

	public int applyActionToSelection(byte action, BlockState fillState) {
		boolean anyChange = false;
		for (int i = 0; i < this.totalCells; i++) {
			if (!this.selected[i]) continue;
			if (action == ACTION_PLACE && fillState != null && !isCellAllowedForPlacement(i, fillState)) {
				continue;
			}
			BlockState desired = (action == ACTION_PLACE && fillState != null) ? resolveCellTargetState(i, fillState) : null;
			if (this.actions[i] != action || (action == ACTION_PLACE && desired != null && !Objects.equals(this.targetStates[i], desired))) {
				anyChange = true;
				break;
			}
		}
		if (!anyChange) {
			return 0;
		}
		pushUndoSnapshot();
		int updated = 0;
		for (int i = 0; i < this.totalCells; i++) {
			if (this.selected[i]) {
				if (action == ACTION_PLACE && fillState != null && !isCellAllowedForPlacement(i, fillState)) {
					continue;
				}
				this.actions[i] = action;
				if (action == ACTION_PLACE && fillState != null) {
					this.targetStates[i] = resolveCellTargetState(i, fillState);
				}
				updated++;
			}
		}
		if (updated > 0) {
			rebuildBlockTypes();
			this.meshDirty = true;
		}
		return updated;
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
				|| mouseY < this.lastVpY + 16 || mouseY >= this.lastVpY + this.lastVpH - 13) {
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
		boolean cmdOrCtrl = com.example.client.ExampleModClient.isCommandOrControlModifierDown(
			net.minecraft.client.MinecraftClient.getInstance());
		return mouseClicked(mouseX, mouseY, button, vpX, vpY, vpW, vpH, shiftDown, cmdOrCtrl, activeBrushState);
	}

	public boolean mouseClicked(
			double mouseX,
			double mouseY,
			int button,
			int vpX,
			int vpY,
			int vpW,
			int vpH,
			boolean shiftDown,
			boolean cmdOrCtrlDown,
			BlockState activeBrushState
	) {
		if (mouseX < vpX || mouseX > vpX + vpW || mouseY < vpY || mouseY > vpY + vpH) {
			return false;
		}
		if (button == GLFW.GLFW_MOUSE_BUTTON_1) {
			if (cmdOrCtrlDown) {
				this.panning = true;
				this.orbiting = false;
				this.dragSelecting = false;
				return true;
			}
			int cell = pickHoveredCell(mouseX, mouseY);
			if (cell >= 0) {
				pushUndoSnapshot();
				this.dragSelecting = true;
				this.dragTargetValue = !this.selected[cell];
				this.dragPrevX = mouseX;
				this.dragPrevY = mouseY;
				this.selected[cell] = this.dragTargetValue;
				syncBlockTypeCheckboxes();
				this.meshDirty = true;
				return true;
			}
			// Clicking empty background in viewport orbits smoothly
			this.orbiting = true;
			return true;
		}
		if (button == GLFW.GLFW_MOUSE_BUTTON_2) {
			if (shiftDown || cmdOrCtrlDown) {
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

	public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
		if (this.dragSelecting) {
			double dx = mouseX - this.dragPrevX;
			double dy = mouseY - this.dragPrevY;
			double dist = Math.hypot(dx, dy);
			int steps = Math.max(1, (int) Math.ceil(dist / 3.0D));
			boolean changed = false;
			for (int s = 1; s <= steps; s++) {
				double t = (double) s / steps;
				int cell = pickHoveredCell(this.dragPrevX + dx * t, this.dragPrevY + dy * t);
				if (cell >= 0 && this.selected[cell] != this.dragTargetValue) {
					this.selected[cell] = this.dragTargetValue;
					changed = true;
				}
			}
			this.dragPrevX = mouseX;
			this.dragPrevY = mouseY;
			if (changed) {
				syncBlockTypeCheckboxes();
				this.meshDirty = true;
			}
			return true;
		}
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

	public boolean mouseDragged(double deltaX, double deltaY) {
		return mouseDragged(this.dragPrevX, this.dragPrevY, 0, deltaX, deltaY);
	}

	public boolean mouseReleased(int button) {
		boolean handled = false;
		if (button == GLFW.GLFW_MOUSE_BUTTON_1) {
			if (this.dragSelecting) {
				this.dragSelecting = false;
				handled = true;
			}
			if (this.orbiting) {
				this.orbiting = false;
				handled = true;
			}
			if (this.panning) {
				this.panning = false;
				handled = true;
			}
			return handled;
		}
		if (button == GLFW.GLFW_MOUSE_BUTTON_2 && this.orbiting) {
			this.orbiting = false;
			handled = true;
		}
		if ((button == GLFW.GLFW_MOUSE_BUTTON_2 || button == GLFW.GLFW_MOUSE_BUTTON_3) && this.panning) {
			this.panning = false;
			handled = true;
		}
		return handled;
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
		List<Text> lines = new ArrayList<>(3);
		lines.add(Text.literal("§e[" + wx + ", " + wy + ", " + wz + "] §7World: §f" + worldName));
		lines.add(Text.literal("§7Plan: " + plan));
		if (this.selected[cell]) {
			lines.add(Text.literal("§6✔ Selected"));
		}
		return lines;
	}

	public void render(DrawContext context, TextRenderer textRenderer, int vpX, int vpY, int vpW, int vpH, int hoveredCell) {
		context.fill(vpX, vpY, vpX + vpW, vpY + vpH, 0xFF0A0F16);
		context.drawBorder(vpX, vpY, vpW, vpH, 0xFF00B4D8);
		String layerTxt = "§e" + getSliceLabel();
		int layerW = textRenderer.getWidth(layerTxt);
		String title = textRenderer.trimToWidth("§33D Area §8(" + this.sizeX + "×" + this.sizeY + "×" + this.sizeZ + ")", vpW - layerW - 18);
		context.drawTextWithShadow(textRenderer, Text.literal(title), vpX + 6, vpY + 5, 0xFFFFFF);
		context.drawTextWithShadow(textRenderer, Text.literal(layerTxt), vpX + vpW - layerW - 6, vpY + 5, 0xFFFF55);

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

		boolean geomCacheHit = this.cachedProjMeshVersion == this.meshVersion
			&& this.cachedProjYaw == this.yaw
			&& this.cachedProjPitch == this.pitch
			&& this.cachedProjZoom == this.zoom
			&& this.cachedProjPanX == this.panX
			&& this.cachedProjPanY == this.panY
			&& this.cachedProjVpX == vpX
			&& this.cachedProjVpY == vpY
			&& this.cachedProjVpW == vpW
			&& this.cachedProjVpH == vpH;

		int survivorCount;
		if (geomCacheHit) {
			survivorCount = this.lastSurvivorCount;
			if (this.cachedProjHoveredCell != hoveredCell) {
				for (int sIdx = 0; sIdx < survivorCount; sIdx++) {
					Face fRef = this.survivorFaces[sIdx];
					if (fRef == null) continue;
					int baseCol = applyHoverAndSelectionTint(fRef.baseColor, fRef.cellIndex, hoveredCell);
					float br = this.survivorBrightness[sIdx];
					int c0 = shadeColor(baseCol, br * fRef.ao0);
					this.projColor[sIdx] = c0;
					this.projColorV0[sIdx] = c0;
					this.projColorV1[sIdx] = shadeColor(baseCol, br * fRef.ao1);
					this.projColorV2[sIdx] = shadeColor(baseCol, br * fRef.ao2);
					this.projColorV3[sIdx] = shadeColor(baseCol, br * fRef.ao3);
				}
				this.cachedProjHoveredCell = hoveredCell;
			}
		} else {
			final double sunX = 0.355;
			final double sunY = 0.862;
			final double sunZ = -0.355;

			ensureBufferCapacity(this.cachedFaces.length);
			survivorCount = 0;

			for (Face face : this.cachedFaces) {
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
					brightness = (float) MathHelper.clamp(0.72 + 0.28 * Math.max(0.0, dot), 0.65, 1.12);
				}
				int baseCol = applyHoverAndSelectionTint(face.baseColor, face.cellIndex, hoveredCell);

				int bv = survivorCount * 4;
				projectVertex(bv, face.c0x, face.c0y, face.c0z, cosYaw, sinYaw, cosPitch, sinPitch, centerX, centerY, baseScale);
				projectVertex(bv + 1, face.c1x, face.c1y, face.c1z, cosYaw, sinYaw, cosPitch, sinPitch, centerX, centerY, baseScale);
				projectVertex(bv + 2, face.c2x, face.c2y, face.c2z, cosYaw, sinYaw, cosPitch, sinPitch, centerX, centerY, baseScale);
				projectVertex(bv + 3, face.c3x, face.c3y, face.c3z, cosYaw, sinYaw, cosPitch, sinPitch, centerX, centerY, baseScale);
				VoxelPreviewRenderHelper.applyTaperedSeamPad(this.projQuadX, this.projQuadY, bv, rnz2);

				this.projU[bv] = face.u0; this.projV[bv] = face.v0;
				this.projU[bv + 1] = face.u1; this.projV[bv + 1] = face.v1;
				this.projU[bv + 2] = face.u2; this.projV[bv + 2] = face.v2;
				this.projU[bv + 3] = face.u3; this.projV[bv + 3] = face.v3;

				int c0 = shadeColor(baseCol, brightness * face.ao0);
				this.projColor[survivorCount] = c0;
				this.projColorV0[survivorCount] = c0;
				this.projColorV1[survivorCount] = shadeColor(baseCol, brightness * face.ao1);
				this.projColorV2[survivorCount] = shadeColor(baseCol, brightness * face.ao2);
				this.projColorV3[survivorCount] = shadeColor(baseCol, brightness * face.ao3);
				this.survivorCellIndices[survivorCount] = face.cellIndex;
				this.survivorFaces[survivorCount] = face;
				this.survivorBrightness[survivorCount] = brightness;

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
			this.cachedProjMeshVersion = this.meshVersion;
			this.cachedProjYaw = this.yaw;
			this.cachedProjPitch = this.pitch;
			this.cachedProjZoom = this.zoom;
			this.cachedProjPanX = this.panX;
			this.cachedProjPanY = this.panY;
			this.cachedProjVpX = vpX;
			this.cachedProjVpY = vpY;
			this.cachedProjVpW = vpW;
			this.cachedProjVpH = vpH;
			this.cachedProjHoveredCell = hoveredCell;
		}

		context.enableScissor(vpX + 1, vpY + 1, vpX + vpW - 1, vpY + vpH - 1);

		VertexConsumer buffer = context.getVertexConsumers().getBuffer(RenderLayer.getGui());
		Matrix4f matrix = context.getMatrices().peek().getPositionMatrix();

		// Back edges of the 3D Area bounding box (behind blocks)
		drawProjectedBoundingBoxEdges(
			buffer, matrix,
			-0.5D - cx, -0.5D - cy, -0.5D - cz,
			(this.sizeX - 0.5D) - cx, (this.sizeY - 0.5D) - cy, (this.sizeZ - 0.5D) - cz,
			cosYaw, sinYaw, cosPitch, sinPitch, centerX, centerY, baseScale,
			0x6600B4D8, false
		);

		if (this.useTexturedAtlas) {
			context.draw();
			VoxelPreviewRenderHelper.drawTexturedBlockQuadBatch(
				matrix,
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
			buffer = context.getVertexConsumers().getBuffer(RenderLayer.getGui());
		} else {
			for (int i = 0; i < survivorCount; i++) {
				int sIdx = (int) (this.sortBuffer[i] & 0xFFFFFFFFL);
				int bv = sIdx * 4;
				buffer.vertex(matrix, this.projQuadX[bv], this.projQuadY[bv], 0.0F).color(this.projColorV0[sIdx]);
				buffer.vertex(matrix, this.projQuadX[bv + 1], this.projQuadY[bv + 1], 0.0F).color(this.projColorV1[sIdx]);
				buffer.vertex(matrix, this.projQuadX[bv + 2], this.projQuadY[bv + 2], 0.0F).color(this.projColorV2[sIdx]);
				buffer.vertex(matrix, this.projQuadX[bv + 3], this.projQuadY[bv + 3], 0.0F).color(this.projColorV3[sIdx]);
			}
		}

		// Front edges of the 3D Area bounding box (in front of blocks) + Y-slice plane highlight if sliced
		drawProjectedBoundingBoxEdges(
			buffer, matrix,
			-0.5D - cx, -0.5D - cy, -0.5D - cz,
			(this.sizeX - 0.5D) - cx, (this.sizeY - 0.5D) - cy, (this.sizeZ - 0.5D) - cz,
			cosYaw, sinYaw, cosPitch, sinPitch, centerX, centerY, baseScale,
			0xDD00E5FF, true
		);
		if (this.sliceY < this.sizeY - 1) {
			double sy = (this.sliceY + 0.5D) - cy;
			drawProjectedHorizontalRect(
				buffer, matrix,
				-0.5D - cx, sy, -0.5D - cz,
				(this.sizeX - 0.5D) - cx, (this.sizeZ - 0.5D) - cz,
				cosYaw, sinYaw, cosPitch, sinPitch, centerX, centerY, baseScale,
				0xCCFFD54F
			);
		}

		context.draw();

		String modKey = com.example.client.ClientKeybindLabels.get().modKey();
		String guide = textRenderer.trimToWidth("§8LC: Select/Orbit • " + modKey + "+LC: Move • Scroll: Zoom", vpW - 12);
		context.drawTextWithShadow(textRenderer, Text.literal(guide), vpX + 6, vpY + vpH - 12, 0x778899);

		context.disableScissor();
	}

	private static void drawProjectedBoundingBoxEdges(
		VertexConsumer buffer,
		Matrix4f matrix,
		double minX, double minY, double minZ,
		double maxX, double maxY, double maxZ,
		double cosYaw, double sinYaw,
		double cosPitch, double sinPitch,
		double centerX, double centerY, double baseScale,
		int color,
		boolean frontPass
	) {
		double[][] edges = {
			// Bottom 4
			{minX, minY, minZ, maxX, minY, minZ},
			{maxX, minY, minZ, maxX, minY, maxZ},
			{maxX, minY, maxZ, minX, minY, maxZ},
			{minX, minY, maxZ, minX, minY, minZ},
			// Top 4
			{minX, maxY, minZ, maxX, maxY, minZ},
			{maxX, maxY, minZ, maxX, maxY, maxZ},
			{maxX, maxY, maxZ, minX, maxY, maxZ},
			{minX, maxY, maxZ, minX, maxY, minZ},
			// Vertical 4
			{minX, minY, minZ, minX, maxY, minZ},
			{maxX, minY, minZ, maxX, maxY, minZ},
			{maxX, minY, maxZ, maxX, maxY, maxZ},
			{minX, minY, maxZ, minX, maxY, maxZ},
		};
		for (double[] e : edges) {
			double mx = (e[0] + e[3]) * 0.5D;
			double my = (e[1] + e[4]) * 0.5D;
			double mz = (e[2] + e[5]) * 0.5D;
			double depth = my * sinPitch + (mx * sinYaw + mz * cosYaw) * cosPitch;
			if (frontPass ? (depth > 0.0D) : (depth <= 0.0D)) {
				drawProjectedLineQuad(
					buffer, matrix,
					e[0], e[1], e[2], e[3], e[4], e[5],
					cosYaw, sinYaw, cosPitch, sinPitch, centerX, centerY, baseScale,
					0.65F, color
				);
			}
		}
	}

	private static void drawProjectedHorizontalRect(
		VertexConsumer buffer,
		Matrix4f matrix,
		double minX, double y, double minZ,
		double maxX, double maxZ,
		double cosYaw, double sinYaw,
		double cosPitch, double sinPitch,
		double centerX, double centerY, double baseScale,
		int color
	) {
		double[][] edges = {
			{minX, y, minZ, maxX, y, minZ},
			{maxX, y, minZ, maxX, y, maxZ},
			{maxX, y, maxZ, minX, y, maxZ},
			{minX, y, maxZ, minX, y, minZ},
		};
		for (double[] e : edges) {
			drawProjectedLineQuad(
				buffer, matrix,
				e[0], e[1], e[2], e[3], e[4], e[5],
				cosYaw, sinYaw, cosPitch, sinPitch, centerX, centerY, baseScale,
				0.65F, color
			);
		}
	}

	private static void drawProjectedLineQuad(
		VertexConsumer buffer,
		Matrix4f matrix,
		double x0, double y0, double z0,
		double x1, double y1, double z1,
		double cosYaw, double sinYaw,
		double cosPitch, double sinPitch,
		double centerX, double centerY, double baseScale,
		float halfThickness,
		int color
	) {
		double ax = x0 * cosYaw - z0 * sinYaw;
		double az = x0 * sinYaw + z0 * cosYaw;
		double ay = y0 * cosPitch - az * sinPitch;
		float sx0 = (float) (centerX + ax * baseScale);
		float sy0 = (float) (centerY - ay * baseScale);

		double bx = x1 * cosYaw - z1 * sinYaw;
		double bz = x1 * sinYaw + z1 * cosYaw;
		double by = y1 * cosPitch - bz * sinPitch;
		float sx1 = (float) (centerX + bx * baseScale);
		float sy1 = (float) (centerY - by * baseScale);

		float dx = sx1 - sx0;
		float dy = sy1 - sy0;
		float len = (float) Math.hypot(dx, dy);
		if (len < 0.25F) return;
		float px = (-dy / len) * halfThickness;
		float py = (dx / len) * halfThickness;

		buffer.vertex(matrix, sx0 - px, sy0 - py, 0.0F).color(color);
		buffer.vertex(matrix, sx0 + px, sy0 + py, 0.0F).color(color);
		buffer.vertex(matrix, sx1 + px, sy1 + py, 0.0F).color(color);
		buffer.vertex(matrix, sx1 - px, sy1 - py, 0.0F).color(color);
	}

	private BlockState renderedStateForCell(int idx) {
		if (this.actions[idx] == ACTION_PLACE && this.targetStates[idx] != null && !isAirState(this.targetStates[idx])) {
			return this.targetStates[idx];
		}
		return this.worldStates[idx];
	}

	private int applyHoverAndSelectionTint(int baseCol, int cellIndex, int hoveredCell) {
		if (cellIndex == hoveredCell) {
			return blendColor(baseCol, 0xFFFFFFFF, 0.38F);
		}
		if (this.selected[cellIndex]) {
			return blendColor(baseCol, 0xFFFFD54F, 0.48F);
		}
		return baseCol;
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
					// Air blocks never appear unless actively filled (ACTION_PLACE with non-air target)
					boolean vis = worldSolid || (act == ACTION_PLACE && this.targetStates[idx] != null && !isAirState(this.targetStates[idx]));
					visible[idx] = vis;
					BlockState eff = vis ? renderedStateForCell(idx) : null;
					boolean nonFullShape = eff != null && (com.example.blueprint.BlockOrientationHelper.isStairs(eff)
						|| (com.example.blueprint.BlockOrientationHelper.isSlab(eff)
							&& eff.contains(net.minecraft.state.property.Properties.SLAB_TYPE)
							&& eff.get(net.minecraft.state.property.Properties.SLAB_TYPE) != net.minecraft.block.enums.SlabType.DOUBLE));
					opaque[idx] = vis && act != ACTION_REMOVE && !nonFullShape && !isNonOpaqueOrNonFull(eff);
				}
			}
		}

		float[] whiteUv = VoxelPreviewRenderHelper.resolveFallbackWhiteUv();
		this.useTexturedAtlas = (whiteUv != null);
		Map<BlockState, VoxelPreviewRenderHelper.FaceVisual[]> visualCache = new IdentityHashMap<>();
		VoxelPreviewRenderHelper.OccluderLookup occluder = (ox, oy, oz) -> {
			if (ox < 0 || ox >= this.sizeX || oy < 0 || oy > this.sliceY || oy >= this.sizeY || oz < 0 || oz >= this.sizeZ) {
				return false;
			}
			return opaque[cellIndex(ox, oy, oz)];
		};

		BlockPos.Mutable worldMut = new BlockPos.Mutable();
		List<Face> list = new ArrayList<>(Math.min(65536, this.totalCells * 2));
		for (int y = 0; y <= this.sliceY && y < this.sizeY; y++) {
			for (int x = 0; x < this.sizeX; x++) {
				for (int z = 0; z < this.sizeZ; z++) {
					int idx = cellIndex(x, y, z);
					if (!visible[idx]) continue;

					BlockState rawSelfState = renderedStateForCell(idx);
					final int cellX = x, cellY = y, cellZ = z;
					VoxelPreviewRenderHelper.NeighborStateLookup neighborLookup = (dx, dy, dz) -> {
						int nx = cellX + dx, ny = cellY + dy, nz = cellZ + dz;
						if (nx < 0 || nx >= this.sizeX || ny < 0 || ny > this.sliceY || ny >= this.sizeY || nz < 0 || nz >= this.sizeZ) {
							return null;
						}
						int nIdx = cellIndex(nx, ny, nz);
						return (visible[nIdx] && this.actions[nIdx] != ACTION_REMOVE) ? renderedStateForCell(nIdx) : Blocks.AIR.getDefaultState();
					};
					boolean hasEditedNeighbor = this.actions[idx] != ACTION_UNTOUCHED;
					if (!hasEditedNeighbor) {
						for (int[] d : NORMALS) {
							int nx = x + d[0], ny = y + d[1], nz = z + d[2];
							if (nx >= 0 && nx < this.sizeX && ny >= 0 && ny <= this.sliceY && ny < this.sizeY && nz >= 0 && nz < this.sizeZ) {
								if (this.actions[cellIndex(nx, ny, nz)] != ACTION_UNTOUCHED) {
									hasEditedNeighbor = true;
									break;
								}
							}
						}
					}
					BlockState selfState = VoxelPreviewRenderHelper.resolveConnectedPreviewState(rawSelfState, neighborLookup, hasEditedNeighbor);
					worldMut.set(this.minX + x, this.minY + y, this.minZ + z);
					double relX = x - cx;
					double relY = y - cy;
					double relZ = z - cz;

					boolean needsPosTint = selfState != null && (selfState.isOf(Blocks.GRASS_BLOCK) || selfState.isOf(Blocks.WATER) || isTranslucentMaterial(selfState));
					VoxelPreviewRenderHelper.FaceVisual[] visuals = (needsPosTint || VoxelPreviewRenderHelper.usesBakedNonFullMesh(selfState))
						? null
						: visualCache.computeIfAbsent(selfState, st -> {
							VoxelPreviewRenderHelper.FaceVisual[] arr = new VoxelPreviewRenderHelper.FaceVisual[6];
							for (int f = 0; f < 6; f++) {
								arr[f] = VoxelPreviewRenderHelper.resolveFaceVisual(st, f, worldMut, resolveRealBlockColor(st, f, worldMut));
							}
							return arr;
						});

					// Render real seamless [-0.5, +0.5] 3D half-Slab and Stair geometry when non-Removed
					List<VoxelPreviewRenderHelper.SubBox> subBoxes = this.actions[idx] != ACTION_REMOVE
						? VoxelPreviewRenderHelper.resolveNonFullSubBoxes(selfState)
						: List.of();

					if (!subBoxes.isEmpty()) {
						boolean isSlab = VoxelPreviewRenderHelper.isSlabBottom(selfState) || VoxelPreviewRenderHelper.isSlabTop(selfState);
						for (VoxelPreviewRenderHelper.SubBox box : subBoxes) {
							float fcx = (box.x0() + box.x1()) * 0.5F;
							float fcy = (box.y0() + box.y1()) * 0.5F;
							float fcz = (box.z0() + box.z1()) * 0.5F;
							for (int f = 0; f < 6; f++) {
								if ((box.hiddenFaceMask() & (1 << f)) != 0) continue;
								int[] norm = NORMALS[f];
								int nx = x + norm[0], ny = y + norm[1], nz = z + norm[2];
								if (nx >= 0 && nx < this.sizeX && ny >= 0 && ny <= this.sliceY && ny < this.sizeY && nz >= 0 && nz < this.sizeZ) {
									int nIdx = cellIndex(nx, ny, nz);
									if (visible[nIdx] && this.actions[nIdx] != ACTION_REMOVE) {
										if (isSlab) {
											if (VoxelPreviewRenderHelper.shouldCullSlabFace(f, selfState, renderedStateForCell(nIdx), opaque[nIdx])) {
												continue;
											}
										} else if (isBoxFaceFlushOnCellBoundary(f, box) && opaque[nIdx]) {
											continue;
										}
									}
								}
								VoxelPreviewRenderHelper.FaceVisual fv = visuals != null
									? visuals[f]
									: VoxelPreviewRenderHelper.resolveFaceVisual(selfState, f, worldMut, resolveRealBlockColor(selfState, f, worldMut));
								int col = resolveAreaVisualColor(idx, f, worldMut, fv);
								float[] uvs = resolveAreaFaceUvs(fv, whiteUv, f, box.x0(), box.y0(), box.z0(), box.x1(), box.y1(), box.z1());
								float[] ao = fv.emissive()
									? new float[] { 1.0F, 1.0F, 1.0F, 1.0F }
									: (isBoxFaceFlushOnCellBoundary(f, box)
										? VoxelPreviewRenderHelper.computeFaceCornerAo(f, x, y, z, occluder)
										: new float[] { 0.94F, 0.94F, 0.94F, 0.94F });
								float[][] c = VoxelPreviewRenderHelper.getSubBoxFaceCorners(f, box.x0(), box.y0(), box.z0(), box.x1(), box.y1(), box.z1());
								list.add(new Face(
									idx, (byte) f, fv.emissive(), false, col,
									norm[0], norm[1], norm[2],
									(float) (relX + fcx + norm[0] * 0.02), (float) (relY + fcy + norm[1] * 0.02), (float) (relZ + fcz + norm[2] * 0.02),
									(float) (relX + c[0][0]), (float) (relY + c[0][1]), (float) (relZ + c[0][2]),
									(float) (relX + c[1][0]), (float) (relY + c[1][1]), (float) (relZ + c[1][2]),
									(float) (relX + c[2][0]), (float) (relY + c[2][1]), (float) (relZ + c[2][2]),
									(float) (relX + c[3][0]), (float) (relY + c[3][1]), (float) (relZ + c[3][2]),
									uvs, ao
								));
							}
						}
						continue;
					}

					if (VoxelPreviewRenderHelper.usesBakedNonFullMesh(selfState)) {
						List<VoxelPreviewRenderHelper.PreviewQuad> baked = VoxelPreviewRenderHelper.extractNonFullPreviewQuads(
							selfState, worldMut, false, x, y, z, occluder, whiteUv, (st, f) -> resolveRealBlockColor(st, f, worldMut)
						);
						float[] noAo = { 1.0F, 1.0F, 1.0F, 1.0F };
						for (VoxelPreviewRenderHelper.PreviewQuad q : baked) {
							int col = this.actions[idx] == ACTION_REMOVE
								? blendColor(q.tintArgb(), 0xFFE53935, 0.62F)
								: (this.useTexturedAtlas ? q.tintArgb() : resolveCellFaceColor(idx, 0, worldMut));
							float[] ao = q.applyAo()
								? ((q.cullFaceIndex() >= 0) ? VoxelPreviewRenderHelper.computeFaceCornerAo(q.cullFaceIndex(), x, y, z, occluder) : new float[] { 0.94F, 0.94F, 0.94F, 0.94F })
								: noAo;
							list.add(new Face(
								idx, q.cullFaceIndex() >= 0 ? q.cullFaceIndex() : (byte) 0, q.emissive(), q.doubleSided(), col,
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
						continue;
					}

					for (int f = 0; f < 6; f++) {
						int[] norm = NORMALS[f];
						int nx = x + norm[0], ny = y + norm[1], nz = z + norm[2];
						if (nx >= 0 && nx < this.sizeX && ny >= 0 && ny <= this.sliceY && ny < this.sizeY && nz >= 0 && nz < this.sizeZ) {
							int nIdx = cellIndex(nx, ny, nz);
							if (opaque[idx] && opaque[nIdx] && !this.selected[idx] && !this.selected[nIdx]
									&& this.actions[idx] == this.actions[nIdx]
									&& Objects.equals(selfState, renderedStateForCell(nIdx))) {
								continue;
							}
						}
						VoxelPreviewRenderHelper.FaceVisual fv = visuals != null
							? visuals[f]
							: VoxelPreviewRenderHelper.resolveFaceVisual(selfState, f, worldMut, resolveRealBlockColor(selfState, f, worldMut));
						int col = resolveAreaVisualColor(idx, f, worldMut, fv);
						float[] uvs = resolveAreaFaceUvs(fv, whiteUv, f, -0.5F, -0.5F, -0.5F, 0.5F, 0.5F, 0.5F);
						float[] ao = fv.emissive()
							? new float[] { 1.0F, 1.0F, 1.0F, 1.0F }
							: VoxelPreviewRenderHelper.computeFaceCornerAo(f, x, y, z, occluder);
						double[][] c = getFaceCorners(f);
						list.add(new Face(
							idx, (byte) f, fv.emissive(), false, col,
							norm[0], norm[1], norm[2],
							(float) (relX + norm[0] * 0.02), (float) (relY + norm[1] * 0.02), (float) (relZ + norm[2] * 0.02),
							(float) (relX + c[0][0]), (float) (relY + c[0][1]), (float) (relZ + c[0][2]),
							(float) (relX + c[1][0]), (float) (relY + c[1][1]), (float) (relZ + c[1][2]),
							(float) (relX + c[2][0]), (float) (relY + c[2][1]), (float) (relZ + c[2][2]),
							(float) (relX + c[3][0]), (float) (relY + c[3][1]), (float) (relZ + c[3][2]),
							uvs, ao
						));
					}
				}
			}
		}
		this.cachedFaces = list.toArray(new Face[0]);
		this.meshVersion++;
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

	private int resolveAreaVisualColor(int idx, int face, BlockPos worldPos, VoxelPreviewRenderHelper.FaceVisual fv) {
		if (!this.useTexturedAtlas || !fv.hasSprite()) {
			return resolveCellFaceColor(idx, face, worldPos);
		}
		int col = fv.tintArgb();
		if (this.actions[idx] == ACTION_REMOVE) {
			return blendColor(col, 0xFFE53935, 0.62F);
		}
		return col;
	}

	private static float[] resolveAreaFaceUvs(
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

	private int resolveCellFaceColor(int idx, int face, BlockPos worldPos) {
		byte act = this.actions[idx];
		if (act == ACTION_REMOVE) {
			int worldCol = resolveRealBlockColor(this.worldStates[idx], face, worldPos);
			return blendColor(worldCol, 0xFFE53935, 0.65F);
		}
		if (act == ACTION_PLACE && this.targetStates[idx] != null && !isAirState(this.targetStates[idx])) {
			return resolveRealBlockColor(this.targetStates[idx], face, worldPos);
		}
		return resolveRealBlockColor(this.worldStates[idx], face, worldPos);
	}

	/**
	 * Resolves a block's authentic in-world appearance by sampling its baked model sprite
	 * texture + {@code BlockColors} biome tint when running in the Minecraft client, with
	 * accurate fallback colors for headless tests.
	 */
	public int resolveRealBlockColor(BlockState state, int face, BlockPos worldPos) {
		if (state == null || isAirState(state)) {
			return 0xFF888888;
		}
		try {
			MinecraftClient client = MinecraftClient.getInstance();
			if (client != null && client.getBlockRenderManager() != null && client.getResourceManager() != null) {
				BlockRenderManager brm = client.getBlockRenderManager();
				BakedModel model = brm.getModel(state);
				if (model != null) {
					Direction dir = FACE_DIRS[MathHelper.clamp(face, 0, FACE_DIRS.length - 1)];
					VoxelPreviewRenderHelper.SampledModelFace sampled =
						VoxelPreviewRenderHelper.sampleModelFace(model, state, dir, worldPos, client);
					Sprite sprite = sampled != null ? sampled.sprite() : model.getParticleSprite();
					if (sprite != null && sprite.getContents() != null) {
						Identifier spriteId = sprite.getContents().getId();
						int argb = sampleSpriteArgb(client, spriteId);
						if (argb != 0) {
							if (sampled != null && (sampled.vertexRgb() & 0xFFFFFF) != 0xFFFFFF) {
								argb = multiplyColor(argb, 0xFF000000 | sampled.vertexRgb());
							}
							if (state.getFluidState() != null && state.getFluidState().isIn(net.minecraft.registry.tag.FluidTags.WATER)) {
								int waterTint = this.world != null ? BiomeColors.getWaterColor(this.world, worldPos) : 0x3F76E4;
								argb = (0xAA << 24) | (multiplyColor(argb, waterTint) & 0xFFFFFF);
							} else if (sampled != null && sampled.colorIndex() >= 0 && client.getBlockColors() != null) {
								int tint = client.getBlockColors().getColor(state, this.world, worldPos, sampled.colorIndex());
								if (tint != -1) {
									argb = multiplyColor(argb, tint);
								}
							}
							if ((sampled != null && sampled.translucentBlend()) || isTranslucentMaterial(state)) {
								int alpha = state.isOf(Blocks.WATER) ? 0xAA : 0xBB;
								argb = (alpha << 24) | (argb & 0xFFFFFF);
							} else {
								argb = 0xFF000000 | (argb & 0xFFFFFF);
							}
							return argb;
						}
					}
				}
			}
		} catch (Throwable ignored) {}
		return getFallbackBlockColor(state, face);
	}

	private static int sampleSpriteArgb(MinecraftClient client, Identifier spriteId) {
		if (spriteId == null) return 0;
		Integer cached = SPRITE_AVG_ARGB_CACHE.get(spriteId);
		if (cached != null) return cached;

		int computed = 0;
		try {
			Identifier texId = Identifier.of(spriteId.getNamespace(), "textures/" + spriteId.getPath() + ".png");
			Optional<Resource> res = client.getResourceManager().getResource(texId);
			if (res.isPresent()) {
				try (InputStream is = res.get().getInputStream(); NativeImage img = NativeImage.read(is)) {
					int w = img.getWidth();
					int h = Math.min(w, img.getHeight());
					long rSum = 0, gSum = 0, bSum = 0, aSum = 0;
					int count = 0;
					for (int py = 0; py < h; py++) {
						for (int px = 0; px < w; px++) {
							int a = img.getOpacity(px, py) & 0xFF;
							if (a > 24) {
								rSum += img.getRed(px, py) & 0xFF;
								gSum += img.getGreen(px, py) & 0xFF;
								bSum += img.getBlue(px, py) & 0xFF;
								aSum += a;
								count++;
							}
						}
					}
					if (count > 0) {
						int avgR = (int) (rSum / count);
						int avgG = (int) (gSum / count);
						int avgB = (int) (bSum / count);
						int avgA = MathHelper.clamp((int) (aSum / count), 150, 255);
						computed = (avgA << 24) | (avgR << 16) | (avgG << 8) | avgB;
					}
				}
			}
		} catch (Throwable ignored) {}
		if (computed != 0) {
			SPRITE_AVG_ARGB_CACHE.put(spriteId, computed);
		}
		return computed;
	}

	private static int multiplyColor(int baseArgb, int tintRgb) {
		int a = (baseArgb >> 24) & 0xFF;
		int br = (baseArgb >> 16) & 0xFF;
		int bg = (baseArgb >> 8) & 0xFF;
		int bb = baseArgb & 0xFF;
		int tr = (tintRgb >> 16) & 0xFF;
		int tg = (tintRgb >> 8) & 0xFF;
		int tb = tintRgb & 0xFF;
		return (a << 24) | (((br * tr) / 255) << 16) | (((bg * tg) / 255) << 8) | ((bb * tb) / 255);
	}

	private static int getFallbackBlockColor(BlockState state, int face) {
		if (state == null) return 0xFF888888;
		try {
			Block block = state.getBlock();
			int mapRgb = block.getDefaultMapColor().color & 0xFFFFFF;
			if (mapRgb != 0) {
				return 0xFF000000 | mapRgb;
			}
			String id = Registries.BLOCK.getId(block).getPath().toLowerCase(Locale.ROOT);
			if (id.equals("grass_block")) return face == 0 ? 0xFF5B8C32 : 0xFF866043;
			if (id.contains("dirt") || id.contains("mud")) return 0xFF866043;
			if (id.contains("leaves") || id.contains("moss")) return id.contains("cherry") ? 0xFFF48FB1 : 0xE63E7525;
			if (id.contains("sandstone") || id.contains("sand")) return id.contains("red") ? 0xFFD9651E : 0xFFD8CB9B;
			if (id.contains("spruce")) return 0xFF6B5030;
			if (id.contains("birch")) return 0xFFD7C58D;
			if (id.contains("oak") || id.contains("plank") || id.contains("log")) return 0xFFB8945F;
			if (id.contains("glass")) return 0xAA80D8FF;
			if (id.contains("water")) return 0xAA1E88E5;
			if (id.contains("lava")) return 0xFFFF5722;
			if (id.contains("torch") || id.contains("lantern") || id.contains("glowstone")) return 0xFFFFD54F;
			if (id.contains("redstone")) return 0xFFD50000;
			if (id.contains("amethyst")) return 0xFF9C27B0;
			if (id.contains("brick")) return 0xFF964C3B;
			if (id.contains("rail") || id.contains("ladder") || id.contains("scaffolding")) return 0xFFB8945F;
			if (id.contains("flower") || id.contains("poppy") || id.contains("rose")) return 0xFFE53935;
			if (id.contains("dandelion") || id.contains("sunflower")) return 0xFFFDD835;
			if (id.contains("sapling") || id.contains("vine") || id.contains("kelp") || id.contains("seagrass")) return 0xFF43A047;
		} catch (Throwable ignored) {}
		return 0xFF888888;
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
			this.projU = new float[newCap * 4];
			this.projV = new float[newCap * 4];
			this.projColor = new int[newCap];
			this.projColorV0 = new int[newCap];
			this.projColorV1 = new int[newCap];
			this.projColorV2 = new int[newCap];
			this.projColorV3 = new int[newCap];
			this.survivorCellIndices = new int[newCap];
			this.survivorFaces = new Face[newCap];
			this.survivorBrightness = new float[newCap];
		}
	}

	private static boolean isNonOpaqueOrNonFull(BlockState state) {
		return state != null && !VoxelPreviewRenderHelper.isFullOpaqueBlock(state);
	}

	private static boolean isTranslucentMaterial(BlockState state) {
		return VoxelPreviewRenderHelper.isTranslucentMaterial(state);
	}

	private static BlockState safeDefaultAirState() {
		try {
			return Blocks.AIR.getDefaultState();
		} catch (Throwable ignored) {
			return null;
		}
	}

	private static BlockState safeDefaultBrickState() {
		try {
			return Blocks.STONE_BRICKS.getDefaultState();
		} catch (Throwable ignored) {
			return null;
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
			case 0 -> new double[][]{{-0.50, 0.50, -0.50}, {-0.50, 0.50, 0.50}, {0.50, 0.50, 0.50}, {0.50, 0.50, -0.50}};
			case 1 -> new double[][]{{-0.50, -0.50, 0.50}, {-0.50, -0.50, -0.50}, {0.50, -0.50, -0.50}, {0.50, -0.50, 0.50}};
			case 2 -> new double[][]{{0.50, -0.50, -0.50}, {0.50, 0.50, -0.50}, {0.50, 0.50, 0.50}, {0.50, -0.50, 0.50}};
			case 3 -> new double[][]{{-0.50, -0.50, 0.50}, {-0.50, 0.50, 0.50}, {-0.50, 0.50, -0.50}, {-0.50, -0.50, -0.50}};
			case 4 -> new double[][]{{-0.50, -0.50, 0.50}, {0.50, -0.50, 0.50}, {0.50, 0.50, 0.50}, {-0.50, 0.50, 0.50}};
			default -> new double[][]{{0.50, -0.50, -0.50}, {-0.50, -0.50, -0.50}, {-0.50, 0.50, -0.50}, {0.50, 0.50, -0.50}};
		};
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
		final boolean emissive;
		final boolean doubleSided;
		final int baseColor;
		final float nx, ny, nz;
		final float fcX, fcY, fcZ;
		final float c0x, c0y, c0z, c1x, c1y, c1z, c2x, c2y, c2z, c3x, c3y, c3z;
		final float u0, v0, u1, v1, u2, v2, u3, v3;
		final float ao0, ao1, ao2, ao3;

		Face(int cellIndex, byte faceIndex, boolean emissive, boolean doubleSided, int baseColor,
			float nx, float ny, float nz,
			float fcX, float fcY, float fcZ,
			float c0x, float c0y, float c0z, float c1x, float c1y, float c1z,
			float c2x, float c2y, float c2z, float c3x, float c3y, float c3z,
			float[] uvs, float[] ao) {
			this.cellIndex = cellIndex;
			this.faceIndex = faceIndex;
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
}
