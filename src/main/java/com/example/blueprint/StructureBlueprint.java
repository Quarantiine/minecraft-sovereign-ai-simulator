package com.example.blueprint;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.block.BedBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.item.Item;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;

/**
 * Represents a complete multiblock structure blueprint for minion construction.
 * Contains topologically ordered {@link BlueprintBlock} specifications, metadata,
 * bounding geometry, and material requirement aggregations.
 */
public class StructureBlueprint {

	private final String id;
	private final String name;
	private final String description;
	private final int sizeX;
	private final int sizeY;
	private final int sizeZ;
	private final List<BlueprintBlock> blocks;
	private final List<BlockPos> doorOffsets;
	private final Map<Item, Integer> requiredItems;
	private final BlockBox boundingBox;
	private final BlockRotation rotation;

	private StructureBlueprint(
		String id,
		String name,
		String description,
		int sizeX,
		int sizeY,
		int sizeZ,
		List<BlueprintBlock> blocks,
		Map<Item, Integer> requiredItems,
		BlockBox boundingBox
	) {
		this(id, name, description, sizeX, sizeY, sizeZ, blocks, requiredItems, boundingBox, BlockRotation.NONE);
	}

	public StructureBlueprint(
		String id,
		String name,
		String description,
		int sizeX,
		int sizeY,
		int sizeZ,
		List<BlueprintBlock> blocks,
		Map<Item, Integer> requiredItems,
		BlockBox boundingBox,
		BlockRotation rotation
	) {
		this.id = id;
		this.name = name;
		this.description = description;
		this.sizeX = sizeX;
		this.sizeY = sizeY;
		this.sizeZ = sizeZ;
		this.blocks = Collections.unmodifiableList(blocks);
		this.requiredItems = Collections.unmodifiableMap(requiredItems);
		this.boundingBox = boundingBox;
		this.rotation = rotation != null ? rotation : BlockRotation.NONE;

		List<BlockPos> doors = new ArrayList<>();
		for (BlueprintBlock block : blocks) {
			BlockState state = block.state();
			try {
				if (state != null && state.getBlock() instanceof DoorBlock) {
					if (!state.contains(DoorBlock.HALF) || state.get(DoorBlock.HALF) == DoubleBlockHalf.LOWER) {
						doors.add(block.offset());
					}
				}
			} catch (Throwable ignored) {}
		}
		this.doorOffsets = Collections.unmodifiableList(doors);
	}

	public String getId() {
		return this.id;
	}

	public String getName() {
		return this.name;
	}

	public String getDescription() {
		return this.description;
	}

	public int getSizeX() {
		return this.sizeX;
	}

	public int getSizeY() {
		return this.sizeY;
	}

	public int getSizeZ() {
		return this.sizeZ;
	}

	/**
	 * Returns the unmodifiable list of blueprint blocks sorted in bottom-up
	 * topological construction order.
	 *
	 * @return Topologically sorted blueprint blocks.
	 */
	public List<BlueprintBlock> getBlocks() {
		return this.blocks;
	}

	/**
	 * Returns the total number of blocks in this blueprint.
	 *
	 * @return Count of blocks to be placed.
	 */
	public int getBlockCount() {
		return this.blocks.size();
	}

	/**
	 * Returns an unmodifiable map of required items and their required counts.
	 *
	 * @return Mapping of Item to total quantity needed.
	 */
	public Map<Item, Integer> getRequiredItems() {
		return this.requiredItems;
	}

	/**
	 * Returns the local bounding box enclosing all blocks in this blueprint.
	 *
	 * @return BlockBox relative to blueprint origin (0, 0, 0).
	 */
	public BlockBox getBoundingBox() {
		return this.boundingBox;
	}

	/**
	 * Computes all local empty (non-blueprint) coordinates strictly enclosed inside this blueprint's
	 * bounding volume via a 6-connected exterior flood-fill from a 1-block padded outer shell.
	 * Open air outside walls, under roof eaves/overhangs, and exterior corners remain excluded.
	 *
	 * @return List of enclosed interior local {@link BlockPos} offsets in top-down order.
	 */
	public List<BlockPos> findEnclosedInteriorOffsets() {
		if (this.blocks == null || this.blocks.isEmpty() || this.boundingBox == null) {
			return Collections.emptyList();
		}
		int minX = this.boundingBox.getMinX();
		int minY = this.boundingBox.getMinY();
		int minZ = this.boundingBox.getMinZ();
		int maxX = this.boundingBox.getMaxX();
		int maxY = this.boundingBox.getMaxY();
		int maxZ = this.boundingBox.getMaxZ();

		int spanX = maxX - minX + 1;
		int spanY = maxY - minY + 1;
		int spanZ = maxZ - minZ + 1;
		if (spanX < 3 || spanY < 3 || spanZ < 3) {
			return Collections.emptyList();
		}

		int padX = spanX + 2;
		int padY = spanY + 2;
		int padZ = spanZ + 2;
		long totalCellsLong = (long) padX * (long) padY * (long) padZ;
		if (totalCellsLong <= 0L || totalCellsLong > 2_000_000L) {
			return Collections.emptyList();
		}
		int totalCells = (int) totalCellsLong;
		boolean[] occupied = new boolean[totalCells];
		boolean[] visited = new boolean[totalCells];

		for (BlueprintBlock block : this.blocks) {
			if (block == null || block.offset() == null || block.state() == null || block.state().isAir()) {
				continue;
			}
			int gx = block.offset().getX() - minX + 1;
			int gy = block.offset().getY() - minY + 1;
			int gz = block.offset().getZ() - minZ + 1;
			if (gx >= 1 && gx <= spanX && gy >= 1 && gy <= spanY && gz >= 1 && gz <= spanZ) {
				occupied[(gx * padY + gy) * padZ + gz] = true;
			}
		}

		int[] queue = new int[totalCells];
		int head = 0;
		int tail = 0;
		visited[0] = true;
		queue[tail++] = 0;

		final int strideX = padY * padZ;
		final int strideY = padZ;

		while (head < tail) {
			int idx = queue[head++];
			int gx = idx / strideX;
			int rem = idx - (gx * strideX);
			int gy = rem / strideY;
			int gz = rem - (gy * strideY);

			if (gx > 0) {
				int n = idx - strideX;
				if (!occupied[n] && !visited[n]) { visited[n] = true; queue[tail++] = n; }
			}
			if (gx + 1 < padX) {
				int n = idx + strideX;
				if (!occupied[n] && !visited[n]) { visited[n] = true; queue[tail++] = n; }
			}
			if (gy > 0) {
				int n = idx - strideY;
				if (!occupied[n] && !visited[n]) { visited[n] = true; queue[tail++] = n; }
			}
			if (gy + 1 < padY) {
				int n = idx + strideY;
				if (!occupied[n] && !visited[n]) { visited[n] = true; queue[tail++] = n; }
			}
			if (gz > 0) {
				int n = idx - 1;
				if (!occupied[n] && !visited[n]) { visited[n] = true; queue[tail++] = n; }
			}
			if (gz + 1 < padZ) {
				int n = idx + 1;
				if (!occupied[n] && !visited[n]) { visited[n] = true; queue[tail++] = n; }
			}
		}

		List<BlockPos> interior = new ArrayList<>();
		for (int gy = padY - 2; gy >= 1; gy--) {
			for (int gx = 1; gx <= spanX; gx++) {
				for (int gz = 1; gz <= spanZ; gz++) {
					int idx = (gx * padY + gy) * padZ + gz;
					if (!occupied[idx] && !visited[idx]) {
						interior.add(new BlockPos(minX + gx - 1, minY + gy - 1, minZ + gz - 1));
					}
				}
			}
		}
		return interior;
	}

	/**
	 * Returns an unmodifiable list of relative BlockPos offsets for lower door blocks in this blueprint.
	 * Used for door beacon particle alignment and entrance guide indicators.
	 *
	 * @return Unmodifiable list of door base offsets relative to blueprint origin.
	 */
	public List<BlockPos> getDoorOffsets() {
		return this.doorOffsets;
	}

	/**
	 * Returns the applied block rotation of this blueprint.
	 *
	 * @return The BlockRotation applied to this blueprint, or NONE if unrotated.
	 */
	public BlockRotation getRotation() {
		return this.rotation != null ? this.rotation : BlockRotation.NONE;
	}

	/**
	 * Returns the integer quadrant index of this blueprint's rotation (0 = 0°, 1 = 90°, 2 = 180°, 3 = 270°).
	 *
	 * @return Rotation index modulo 4.
	 */
	public int getRotationIndex() {
		if (this.rotation == null) return 0;
		if (this.rotation == BlockRotation.CLOCKWISE_90) return 1;
		if (this.rotation == BlockRotation.CLOCKWISE_180) return 2;
		if (this.rotation == BlockRotation.COUNTERCLOCKWISE_90) return 3;
		return 0;
	}

	/**
	 * Rotates this blueprint around the origin (0, 0) by the specified {@link BlockRotation}.
	 * Transforms coordinates according to standard rotation matrices:
	 * - NONE: (x, y, z)
	 * - CLOCKWISE_90: (-z, y, x)
	 * - CLOCKWISE_180: (-x, y, -z)
	 * - COUNTERCLOCKWISE_90: (z, y, -x)
	 * Rotates block states via {@link BlockState#rotate(BlockRotation)} (orienting stairs, doors, etc.),
	 * recomputes bounding box and dimensions, and re-sorts blocks in bottom-up topological order.
	 *
	 * @param rotation The BlockRotation to apply.
	 * @return A new rotated StructureBlueprint, or this if rotation is NONE or null.
	 */
	public StructureBlueprint rotate(BlockRotation rotation) {
		if (rotation == null || rotation == BlockRotation.NONE || this.blocks.isEmpty()) {
			return this;
		}

		List<BlueprintBlock> rotatedBlocks = new ArrayList<>(this.blocks.size());
		int minX = 0, minY = 0, minZ = 0;
		int maxX = 0, maxY = 0, maxZ = 0;
		boolean first = true;

		for (BlueprintBlock block : this.blocks) {
			BlockPos oldPos = block.offset();
			int newX;
			int newZ;
			int newY = oldPos.getY();

			if (rotation == BlockRotation.CLOCKWISE_90) {
				newX = -oldPos.getZ();
				newZ = oldPos.getX();
			} else if (rotation == BlockRotation.CLOCKWISE_180) {
				newX = -oldPos.getX();
				newZ = -oldPos.getZ();
			} else if (rotation == BlockRotation.COUNTERCLOCKWISE_90) {
				newX = oldPos.getZ();
				newZ = -oldPos.getX();
			} else {
				newX = oldPos.getX();
				newZ = oldPos.getZ();
			}

			BlockPos newPos = new BlockPos(newX, newY, newZ);
			BlockState rotatedState = null;
			try {
				if (block.state() != null) {
					rotatedState = block.state().rotate(rotation);
				}
			} catch (Throwable ignored) {}
			if (rotatedState == null) {
				rotatedState = block.state();
			}

			rotatedBlocks.add(new BlueprintBlock(newPos, rotatedState));

			if (first) {
				minX = newX;
				maxX = newX;
				minY = newY;
				maxY = newY;
				minZ = newZ;
				maxZ = newZ;
				first = false;
			} else {
				minX = Math.min(minX, newX);
				maxX = Math.max(maxX, newX);
				minY = Math.min(minY, newY);
				maxY = Math.max(maxY, newY);
				minZ = Math.min(minZ, newZ);
				maxZ = Math.max(maxZ, newZ);
			}
		}

		// Normalize rotated blocks so the occupied bounding box starts at (0, 0, 0) at the placement cursor
		List<BlueprintBlock> normalizedRotated = new ArrayList<>(rotatedBlocks.size());
		if (!first && (minX != 0 || minY != 0 || minZ != 0)) {
			for (BlueprintBlock rb : rotatedBlocks) {
				normalizedRotated.add(new BlueprintBlock(
					new BlockPos(rb.offset().getX() - minX, rb.offset().getY() - minY, rb.offset().getZ() - minZ),
					rb.state()
				));
			}
			maxX -= minX;
			maxY -= minY;
			maxZ -= minZ;
			minX = 0;
			minY = 0;
			minZ = 0;
		} else {
			normalizedRotated.addAll(rotatedBlocks);
		}

		// Topologically re-sort rotated blocks (bottom-up vertical layers, then Manhattan distance)
		Collections.sort(normalizedRotated);

		int sizeX = first ? 0 : (maxX - minX + 1);
		int sizeY = first ? 0 : (maxY - minY + 1);
		int sizeZ = first ? 0 : (maxZ - minZ + 1);
		BlockBox box = first ? new BlockBox(0, 0, 0, 0, 0, 0) : new BlockBox(minX, minY, minZ, maxX, maxY, maxZ);

		return new StructureBlueprint(
			this.id,
			this.name,
			this.description,
			sizeX,
			sizeY,
			sizeZ,
			normalizedRotated,
			this.requiredItems,
			box,
			rotation
		);
	}

	/**
	 * Convenience overload to rotate this blueprint by an integer index:
	 * 0 -> 0° (NONE), 1 -> 90° (CLOCKWISE_90), 2 -> 180° (CLOCKWISE_180), 3 -> 270° (COUNTERCLOCKWISE_90).
	 *
	 * @param rotationIndex The rotation index modulo 4.
	 * @return A new rotated StructureBlueprint.
	 */
	public StructureBlueprint rotate(int rotationIndex) {
		int normalized = Math.floorMod(rotationIndex, 4);
		return switch (normalized) {
			case 1 -> rotate(BlockRotation.CLOCKWISE_90);
			case 2 -> rotate(BlockRotation.CLOCKWISE_180);
			case 3 -> rotate(BlockRotation.COUNTERCLOCKWISE_90);
			default -> rotate(BlockRotation.NONE);
		};
	}

	/**
	 * Returns a new StructureBlueprint with an updated user-facing display name,
	 * retaining all other properties (id, description, geometry, blocks, required items, rotation).
	 *
	 * @param newName The new display name. If null or blank, the current name is preserved.
	 * @return A new StructureBlueprint instance with the updated name.
	 */
	public StructureBlueprint withName(String newName) {
		String validName = (newName != null && !newName.isBlank()) ? newName.trim() : this.name;
		return new StructureBlueprint(
			this.id,
			validName,
			this.description,
			this.sizeX,
			this.sizeY,
			this.sizeZ,
			this.blocks,
			this.requiredItems,
			this.boundingBox,
			this.rotation
		);
	}

	/**
	 * Returns a new StructureBlueprint with an updated user-facing display name and description,
	 * retaining all other properties (id, geometry, blocks, required items, rotation).
	 *
	 * @param newName        The new display name. If null or blank, the current name is preserved.
	 * @param newDescription The new description.
	 * @return A new StructureBlueprint instance with the updated metadata.
	 */
	public StructureBlueprint withNameAndDescription(String newName, String newDescription) {
		String validName = (newName != null && !newName.isBlank()) ? newName.trim() : this.name;
		String validDesc = newDescription != null ? newDescription.trim() : "";
		return new StructureBlueprint(
			this.id,
			validName,
			validDesc,
			this.sizeX,
			this.sizeY,
			this.sizeZ,
			this.blocks,
			this.requiredItems,
			this.boundingBox,
			this.rotation
		);
	}

	public static final int MAX_SPATIAL_DIMENSION = 64;
	public static final int MAX_SPATIAL_HEIGHT = 96;
	public static final int MAX_SPATIAL_VOLUME = 393216;

	/**
	 * Captures and normalizes in-world spatial blocks enclosed between two corner coordinates into a {@link StructureBlueprint}.
	 * Translates the bounding region so the lowest corner (minX, minY, minZ) aligns with relative origin (0, 0, 0),
	 * filters out air blocks, and deterministically sorts blocks in bottom-up topological construction order.
	 *
	 * @param world       World/BlockView instance to sample blocks from.
	 * @param pos1        First corner of the bounding volume.
	 * @param pos2        Second corner of the bounding volume.
	 * @param id          Unique blueprint identifier.
	 * @param name        User-facing blueprint display name.
	 * @param description User-facing blueprint description.
	 * @return Topologically sorted and normalized StructureBlueprint.
	 */
	public static StructureBlueprint captureFromWorld(
		net.minecraft.world.BlockView world,
		BlockPos pos1,
		BlockPos pos2,
		String id,
		String name,
		String description
	) {
		return captureFromWorld(world, pos1, pos2, id, name, description, Collections.emptyMap());
	}

	/**
	 * Captures non-air blocks within the spatial bounds [pos1, pos2], applies optional block replacements,
	 * normalizes coordinates relative to the minimum corner, and compiles a {@link StructureBlueprint}.
	 *
	 * @param world        World/BlockView instance to sample blocks from.
	 * @param pos1         First corner position of the bounding volume.
	 * @param pos2         Second corner position of the bounding volume.
	 * @param id           Unique blueprint identifier.
	 * @param name         User-facing blueprint display name.
	 * @param description  User-facing blueprint description.
	 * @param replacements Configured map of source block IDs to replacement block IDs (or minecraft:air).
	 * @return Topologically sorted and normalized StructureBlueprint.
	 */
	public static StructureBlueprint captureFromWorld(
		net.minecraft.world.BlockView world,
		BlockPos pos1,
		BlockPos pos2,
		String id,
		String name,
		String description,
		Map<Identifier, Identifier> replacements
	) {
		Objects.requireNonNull(world, "world cannot be null");
		Objects.requireNonNull(pos1, "pos1 cannot be null");
		Objects.requireNonNull(pos2, "pos2 cannot be null");

		String cleanId = id != null && !id.isBlank() ? id : "custom_capture_" + System.currentTimeMillis();
		String cleanName = name != null && !name.isBlank() ? name : "Captured Structure";
		String cleanDesc = (description != null && !description.isBlank()) ? description.trim() : "";

		List<BlueprintBlock> normalizedBlocks = captureBlocks(world, pos1, pos2, replacements);

		Builder builder = builder(cleanId, cleanName).description(cleanDesc);
		for (BlueprintBlock block : normalizedBlocks) {
			builder.addBlock(block.offset(), block.state());
		}
		return builder.build();
	}

	/**
	 * Creates a new StructureBlueprint derived from an existing source blueprint by applying
	 * block replacements, preserving compatible block state properties, and recomputing bounding geometry.
	 *
	 * @param source       The source blueprint to derive from.
	 * @param id           The new (or overwritten) blueprint identifier.
	 * @param name         The new (or overwritten) blueprint display name.
	 * @param description  The new (or overwritten) blueprint description.
	 * @param replacements Map of source block IDs to replacement block IDs (or minecraft:air).
	 * @return A new compiled StructureBlueprint.
	 */
	public static StructureBlueprint createRemapped(
		StructureBlueprint source,
		String id,
		String name,
		String description,
		Map<Identifier, Identifier> replacements
	) {
		Objects.requireNonNull(source, "source blueprint cannot be null");
		String cleanId = id != null && !id.isBlank() ? id : source.getId();
		String cleanName = name != null && !name.isBlank() ? name : source.getName();
		String cleanDesc = description != null ? description.trim() : source.getDescription();

		List<BlueprintBlock> remappedBlocks = new ArrayList<>();
		for (BlueprintBlock b : source.getBlocks()) {
			BlockState state = b.state();
			if (state == null || state.isAir()) {
				continue;
			}

			if (replacements != null && !replacements.isEmpty()) {
				try {
					if (state.getBlock() != null && net.minecraft.registry.Registries.BLOCK != null) {
						Identifier originalId = net.minecraft.registry.Registries.BLOCK.getId(state.getBlock());
						if (originalId != null && replacements.containsKey(originalId)) {
							Identifier targetId = replacements.get(originalId);
							if (targetId != null && targetId.equals(Identifier.of("minecraft", "air"))) {
								// Erased with Air -> omit from blueprint
								continue;
							}
							if (targetId != null && net.minecraft.registry.Registries.BLOCK.containsId(targetId)) {
								Block targetBlock = net.minecraft.registry.Registries.BLOCK.get(targetId);
								if (targetBlock != null) {
									state = transferBlockStateProperties(state, targetBlock);
								}
							}
						}
					}
				} catch (Throwable ignored) {
				}
			}
			remappedBlocks.add(new BlueprintBlock(b.offset(), state));
		}

		List<BlueprintBlock> normalized = normalizeBlocks(remappedBlocks);
		Builder builder = builder(cleanId, cleanName).description(cleanDesc);
		for (BlueprintBlock block : normalized) {
			builder.addBlock(block.offset(), block.state());
		}
		return builder.build();
	}


	/**
	 * Creates a custom area blueprint for mining/quarrying enclosing the exact volume between pos1 and pos2.
	 *
	 * @param world       World/BlockView instance to sample blocks from.
	 * @param pos1        First corner of the bounding volume.
	 * @param pos2        Second corner of the bounding volume.
	 * @param id          Unique blueprint identifier.
	 * @param name        User-facing blueprint display name.
	 * @param description User-facing blueprint description.
	/**
	 * Creates a dynamic spatial area blueprint representing the real-world destructible terrain
	 * enclosed within [pos1, pos2], optionally curated to include only specific block types.
	 *
	 * @param world           World context to read blocks from.
	 * @param pos1            Corner 1 of the spatial volume.
	 * @param pos2            Corner 2 of the spatial volume.
	 * @param id              Optional blueprint identifier.
	 * @param name            Optional blueprint display name.
	 * @param description     Optional blueprint description.
	 * @param allowedBlockIds Optional curated set of block identifiers to include (empty or null = include all).
	 * @return StructureBlueprint spanning the specified area box.
	 */
	public static StructureBlueprint createAreaBlueprint(
		net.minecraft.world.BlockView world,
		BlockPos pos1,
		BlockPos pos2,
		String id,
		String name,
		String description,
		java.util.Set<Identifier> allowedBlockIds
	) {
		Objects.requireNonNull(pos1, "pos1 cannot be null");
		Objects.requireNonNull(pos2, "pos2 cannot be null");

		int minX = Math.min(pos1.getX(), pos2.getX());
		int maxX = Math.max(pos1.getX(), pos2.getX());
		int minY = Math.min(pos1.getY(), pos2.getY());
		int maxY = Math.max(pos1.getY(), pos2.getY());
		int minZ = Math.min(pos1.getZ(), pos2.getZ());
		int maxZ = Math.max(pos1.getZ(), pos2.getZ());

		int sizeX = maxX - minX + 1;
		int sizeY = maxY - minY + 1;
		int sizeZ = maxZ - minZ + 1;

		String cleanId = id != null && !id.isBlank() ? id : "mining_area_" + System.currentTimeMillis();
		String cleanName = name != null && !name.isBlank() ? name : "Mining Area (" + sizeX + "x" + sizeY + "x" + sizeZ + ")";
		String cleanDesc = (description != null && !description.isBlank()) ? description.trim() : "";

		List<BlueprintBlock> rawBlocks = (world != null) ? captureBlocks(world, pos1, pos2) : Collections.emptyList();
		List<BlueprintBlock> blocks = new ArrayList<>();
		for (BlueprintBlock b : rawBlocks) {
			if (b.state() != null && !b.state().isAir()) {
				Identifier blockId = net.minecraft.registry.Registries.BLOCK.getId(b.state().getBlock());
				if (allowedBlockIds == null || allowedBlockIds.isEmpty() || allowedBlockIds.contains(blockId)) {
					blocks.add(b);
				}
			}
		}
		Map<Item, Integer> req = new LinkedHashMap<>();
		for (BlueprintBlock b : blocks) {
			if (b.state() != null && !b.state().isAir() && !b.state().isLiquid() && !(b.state().getBlock() instanceof net.minecraft.block.FluidBlock)) {
				Item item = b.getRequiredItem();
				if (item != null && item != net.minecraft.item.Items.AIR) {
					req.merge(item, 1, Integer::sum);
				}
			}
		}
		BlockBox box = new BlockBox(0, 0, 0, sizeX - 1, sizeY - 1, sizeZ - 1);
		return new StructureBlueprint(
			cleanId,
			cleanName,
			cleanDesc,
			sizeX,
			sizeY,
			sizeZ,
			blocks,
			req,
			box,
			BlockRotation.NONE
		);
	}

	public static StructureBlueprint createAreaBlueprint(
		net.minecraft.world.BlockView world,
		BlockPos pos1,
		BlockPos pos2,
		String id,
		String name,
		String description
	) {
		return createAreaBlueprint(world, pos1, pos2, id, name, description, java.util.Collections.emptySet());
	}

	/**
	 * Creates a volumetric fill blueprint spanning the rectangular 3D box between pos1 and pos2,
	 * where all voxels are assigned the specified fillBlockState in bottom-to-top layer order.
	 *
	 * @param pos1           First corner position.
	 * @param pos2           Second corner position.
	 * @param fillBlockState Block state to fill the volume with.
	 * @param id             Optional blueprint ID (generated if null/blank).
	 * @param name           Optional display name (generated if null/blank).
	 * @param description    Optional description text.
	 * @return StructureBlueprint spanning the specified area box filled with the block state.
	 */
	public static StructureBlueprint createAreaFillBlueprint(
		BlockPos pos1,
		BlockPos pos2,
		BlockState fillBlockState,
		String id,
		String name,
		String description
	) {
		return createAreaFillBlueprint(null, pos1, pos2, fillBlockState, id, name, description);
	}

	/**
	 * Dynamically constructs a bottom-up, layer-by-layer cuboid {@link StructureBlueprint}
	 * between {@code pos1} and {@code pos2}, resolving multi-layer block joining and existing-world merges.
	 */
	public static StructureBlueprint createAreaFillBlueprint(
		net.minecraft.world.World world,
		BlockPos pos1,
		BlockPos pos2,
		BlockState fillBlockState,
		String id,
		String name,
		String description
	) {
		Objects.requireNonNull(pos1, "pos1 cannot be null");
		Objects.requireNonNull(pos2, "pos2 cannot be null");
		Objects.requireNonNull(fillBlockState, "fillBlockState cannot be null");

		int minX = Math.min(pos1.getX(), pos2.getX());
		int maxX = Math.max(pos1.getX(), pos2.getX());
		int minY = Math.min(pos1.getY(), pos2.getY());
		int maxY = Math.max(pos1.getY(), pos2.getY());
		int minZ = Math.min(pos1.getZ(), pos2.getZ());
		int maxZ = Math.max(pos1.getZ(), pos2.getZ());

		int sizeX = maxX - minX + 1;
		int sizeY = maxY - minY + 1;
		int sizeZ = maxZ - minZ + 1;

		String cleanId = id != null && !id.isBlank() ? id : "build_area_" + System.currentTimeMillis();
		String cleanName = name != null && !name.isBlank() ? name : "Area Fill (" + sizeX + "x" + sizeY + "x" + sizeZ + ")";
		String cleanDesc = (description != null && !description.isBlank()) ? description.trim() : "";

		List<BlueprintBlock> blocks = new ArrayList<>(sizeX * sizeY * sizeZ);
		Item requiredItem = null;
		try {
			if (fillBlockState != null && fillBlockState.getBlock() != null) {
				if (fillBlockState.isOf(net.minecraft.block.Blocks.WATER)) {
					requiredItem = net.minecraft.item.Items.WATER_BUCKET;
				} else if (fillBlockState.isOf(net.minecraft.block.Blocks.LAVA)) {
					requiredItem = net.minecraft.item.Items.LAVA_BUCKET;
				} else {
					BlueprintBlock dummy = new BlueprintBlock(BlockPos.ORIGIN, fillBlockState);
					Item candidate = dummy.getRequiredItem();
					if (candidate != null && candidate != net.minecraft.item.Items.AIR) {
						requiredItem = candidate;
					}
				}
			}
		} catch (Throwable ignored) {}
		if (requiredItem == null) {
			try {
				requiredItem = net.minecraft.item.Items.AIR;
			} catch (Throwable ignored) {}
		}

		Map<Item, Integer> req = new LinkedHashMap<>();
		// Layer by layer (bottom to top) for natural construction order
		for (int y = 0; y < sizeY; y++) {
			boolean isBottomLayer = (y == 0);
			boolean isTopLayer = (y == sizeY - 1);
			for (int x = 0; x < sizeX; x++) {
				for (int z = 0; z < sizeZ; z++) {
					BlockPos worldCellPos = new BlockPos(minX + x, minY + y, minZ + z);
					BlockState cellState = BlockJoiningHelper.resolveAreaFillStateAt(
						world,
						worldCellPos,
						fillBlockState,
						isBottomLayer,
						isTopLayer,
						sizeY
					);
					if (cellState == null) {
						cellState = fillBlockState;
					}
					if (!BlockJoiningHelper.shouldIncludeAreaFillCell(
						world,
						worldCellPos,
						cellState,
						fillBlockState,
						isBottomLayer,
						isTopLayer,
						sizeX,
						sizeY,
						sizeZ,
						x,
						y,
						z
					)) {
						continue;
					}
					blocks.add(new BlueprintBlock(new BlockPos(x, y, z), cellState));
					int cellDelta;
					if (world != null) {
						BlockState existingWorld = world.getBlockState(worldCellPos);
						if (cellState.isOf(net.minecraft.block.Blocks.WATER)
							&& existingWorld.contains(net.minecraft.state.property.Properties.WATERLOGGED)
							&& !existingWorld.get(net.minecraft.state.property.Properties.WATERLOGGED)) {
							cellDelta = 1;
						} else {
							cellDelta = BlockJoiningHelper.getAdditionalItemCount(existingWorld, cellState);
						}
					} else {
						cellDelta = Math.max(1, BlockJoiningHelper.getRequiredItemCountForState(cellState));
					}
					Item cellItem = requiredItem;
					try {
						if (cellState.getBlock() != fillBlockState.getBlock()) {
							BlueprintBlock cellBp = new BlueprintBlock(BlockPos.ORIGIN, cellState);
							Item resolvedCellItem = cellBp.getRequiredItem();
							if (resolvedCellItem != null && resolvedCellItem != net.minecraft.item.Items.AIR) {
								cellItem = resolvedCellItem;
							}
						}
					} catch (Throwable ignored) {}
					if (cellItem != null && cellDelta > 0) {
						req.merge(cellItem, cellDelta, Integer::sum);
					}
				}
			}
		}

		BlockBox box = new BlockBox(0, 0, 0, sizeX - 1, sizeY - 1, sizeZ - 1);
		return new StructureBlueprint(
			cleanId,
			cleanName,
			cleanDesc,
			sizeX,
			sizeY,
			sizeZ,
			blocks,
			req,
			box,
			BlockRotation.NONE
		);
	}

	/**
	 * Lightweight client-side helper wrapping synced active Area Fill cells for wireframe rendering.
	 */
	public static StructureBlueprint createFromClientCells(
		String id,
		int sizeX,
		int sizeY,
		int sizeZ,
		List<BlueprintBlock> cells
	) {
		int sx = Math.max(1, sizeX);
		int sy = Math.max(1, sizeY);
		int sz = Math.max(1, sizeZ);
		return new StructureBlueprint(
			id != null && !id.isBlank() ? id : "area_session",
			"Area Build",
			"",
			sx,
			sy,
			sz,
			cells != null ? List.copyOf(cells) : List.of(),
			Collections.emptyMap(),
			new BlockBox(0, 0, 0, sx - 1, sy - 1, sz - 1),
			BlockRotation.NONE
		);
	}

	/**
	 * Captures non-air blocks within the specified spatial volume and normalizes coordinates
	 * relative to the minimum corner (minX, minY, minZ), sorting in bottom-up topological order.
	 *
	 * @param world World/BlockView to sample from.
	 * @param pos1  First corner position.
	 * @param pos2  Second corner position.
	 * @return List of normalized, topologically sorted BlueprintBlock entries.
	 */
	public static List<BlueprintBlock> captureBlocks(
		net.minecraft.world.BlockView world,
		BlockPos pos1,
		BlockPos pos2
	) {
		return captureBlocks(world, pos1, pos2, Collections.emptyMap());
	}

	/**
	 * Captures non-air blocks within the specified spatial volume with optional block replacements,
	 * normalizes coordinates relative to the minimum corner, and sorts in bottom-up topological order.
	 *
	 * @param world        World/BlockView to sample from.
	 * @param pos1         First corner position.
	 * @param pos2         Second corner position.
	 * @param replacements Configured map of source block IDs to replacement block IDs (or minecraft:air).
	 * @return List of normalized, topologically sorted BlueprintBlock entries.
	 */
	public static List<BlueprintBlock> captureBlocks(
		net.minecraft.world.BlockView world,
		BlockPos pos1,
		BlockPos pos2,
		Map<Identifier, Identifier> replacements
	) {
		int minX = Math.min(pos1.getX(), pos2.getX());
		int maxX = Math.max(pos1.getX(), pos2.getX());
		int minY = Math.min(pos1.getY(), pos2.getY());
		int maxY = Math.max(pos1.getY(), pos2.getY());
		int minZ = Math.min(pos1.getZ(), pos2.getZ());
		int maxZ = Math.max(pos1.getZ(), pos2.getZ());

		int sizeX = maxX - minX + 1;
		int sizeY = maxY - minY + 1;
		int sizeZ = maxZ - minZ + 1;

		if (sizeX > MAX_SPATIAL_DIMENSION || sizeY > MAX_SPATIAL_HEIGHT || sizeZ > MAX_SPATIAL_DIMENSION) {
			throw new IllegalArgumentException(
				"Spatial capture dimensions exceed maximum limit of " + MAX_SPATIAL_DIMENSION + "x" + MAX_SPATIAL_HEIGHT + "x" + MAX_SPATIAL_DIMENSION + " (" + sizeX + "x" + sizeY + "x" + sizeZ + ")"
			);
		}

		long volume = (long) sizeX * sizeY * sizeZ;
		if (volume > MAX_SPATIAL_VOLUME) {
			throw new IllegalArgumentException(
				"Spatial capture volume exceeds maximum limit of " + MAX_SPATIAL_VOLUME + " blocks (" + volume + " voxels)"
			);
		}

		if (world == null) {
			return Collections.emptyList();
		}

		List<BlueprintBlock> captured = new ArrayList<>();
		BlockPos.Mutable mutablePos = new BlockPos.Mutable();

		for (int y = minY; y <= maxY; y++) {
			for (int x = minX; x <= maxX; x++) {
				for (int z = minZ; z <= maxZ; z++) {
					mutablePos.set(x, y, z);
					BlockState state = world.getBlockState(mutablePos);
					if (state != null && !state.isAir()) {
						if (state.getBlock() instanceof net.minecraft.block.FluidBlock) {
							// Only capture static fluid sources (e.g. water source block). Skip flowing water/lava.
							if (!state.getFluidState().isStill()) {
								continue;
							}
						}
						if (replacements != null && !replacements.isEmpty()) {
							try {
								if (state.getBlock() != null && net.minecraft.registry.Registries.BLOCK != null) {
									Identifier originalId = net.minecraft.registry.Registries.BLOCK.getId(state.getBlock());
									if (originalId != null && replacements.containsKey(originalId)) {
										Identifier targetId = replacements.get(originalId);
										if (targetId != null && targetId.equals(Identifier.of("minecraft", "air"))) {
											// Erased with Air -> omit completely from blueprint
											continue;
										}
										if (targetId != null && net.minecraft.registry.Registries.BLOCK.containsId(targetId)) {
											Block targetBlock = net.minecraft.registry.Registries.BLOCK.get(targetId);
											if (targetBlock != null) {
												state = transferBlockStateProperties(state, targetBlock);
											}
										}
									}
								}
							} catch (Throwable ignored) {
							}
						}
						if (state != null && state.getBlock() instanceof BedBlock && state.contains(BedBlock.OCCUPIED) && state.get(BedBlock.OCCUPIED)) {
							state = state.with(BedBlock.OCCUPIED, false);
						}
						BlockPos normalizedOffset = new BlockPos(x - minX, y - minY, z - minZ);
						captured.add(new BlueprintBlock(normalizedOffset, state));
					}
				}
			}
		}

		return normalizeBlocks(captured);
	}

	/**
	 * Safely transfers compatible BlockState properties (facing, axis, shape, half, waterlogged, etc.)
	 * from a source block state to a target replacement block.
	 *
	 * @param sourceState The original block state being replaced.
	 * @param targetBlock The target replacement block.
	 * @return The target block state with compatible properties transferred, or default target state.
	 */
	@SuppressWarnings({"rawtypes", "unchecked"})
	public static BlockState transferBlockStateProperties(BlockState sourceState, Block targetBlock) {
		if (targetBlock == null) {
			return sourceState;
		}
		BlockState targetState = targetBlock.getDefaultState();
		if (targetState == null || sourceState == null) {
			return targetState;
		}
		try {
			for (net.minecraft.state.property.Property prop : sourceState.getProperties()) {
				if (targetState.contains(prop)) {
					try {
						Comparable value = sourceState.get(prop);
						if (prop.getValues().contains(value)) {
							targetState = targetState.with(prop, value);
						}
					} catch (Throwable ignored) {
					}
				}
			}
		} catch (Throwable ignored) {
		}
		if (targetState.getBlock() instanceof BedBlock && targetState.contains(BedBlock.OCCUPIED)) {
			targetState = targetState.with(BedBlock.OCCUPIED, false);
		}
		return targetState;
	}

	/**
	 * Normalizes an arbitrary collection of unnormalized {@link BlueprintBlock} elements
	 * so the lowest corner aligns with (0, 0, 0) and filters any air states.
	 *
	 * @param unnormalizedBlocks Collection of unnormalized blueprint blocks.
	 * @return List of normalized, topologically sorted BlueprintBlock entries.
	 */
	public static List<BlueprintBlock> normalizeBlocks(Collection<BlueprintBlock> unnormalizedBlocks) {
		if (unnormalizedBlocks == null || unnormalizedBlocks.isEmpty()) {
			return Collections.emptyList();
		}

		int minX = Integer.MAX_VALUE;
		int minY = Integer.MAX_VALUE;
		int minZ = Integer.MAX_VALUE;
		boolean foundNonAir = false;

		for (BlueprintBlock block : unnormalizedBlocks) {
			if (block != null && block.state() != null) {
				boolean isAir = false;
				try {
					isAir = block.state().isAir();
				} catch (Throwable ignored) {}
				if (!isAir) {
					BlockPos pos = block.offset();
					minX = Math.min(minX, pos.getX());
					minY = Math.min(minY, pos.getY());
					minZ = Math.min(minZ, pos.getZ());
					foundNonAir = true;
				}
			}
		}

		if (!foundNonAir) {
			return Collections.emptyList();
		}

		List<BlueprintBlock> normalized = new ArrayList<>(unnormalizedBlocks.size());
		for (BlueprintBlock block : unnormalizedBlocks) {
			if (block != null && block.state() != null) {
				boolean isAir = false;
				try {
					isAir = block.state().isAir();
				} catch (Throwable ignored) {}
				if (!isAir) {
					BlockPos oldPos = block.offset();
					BlockPos normalizedOffset = new BlockPos(oldPos.getX() - minX, oldPos.getY() - minY, oldPos.getZ() - minZ);
					normalized.add(new BlueprintBlock(normalizedOffset, block.state()));
				}
			}
		}

		Collections.sort(normalized);
		return Collections.unmodifiableList(normalized);
	}

	/**
	 * Creates a new builder for constructing a StructureBlueprint.
	 *
	 * @param id   Unique blueprint identifier.
	 * @param name User-facing display name.
	 * @return A new Builder instance.
	 */
	public static Builder builder(String id, String name) {
		return new Builder(id, name);
	}

	/**
	 * Fluent builder for creating structured blueprints with automatic
	 * topological sorting, deduplication, and bounding box computation.
	 */
	public static class Builder {
		private final String id;
		private final String name;
		private String description = "";
		private final Map<BlockPos, BlockState> blockMap = new LinkedHashMap<>();

		public Builder(String id, String name) {
			this.id = Objects.requireNonNull(id, "id cannot be null");
			this.name = Objects.requireNonNull(name, "name cannot be null");
		}

		public Builder description(String description) {
			this.description = (description != null && !description.isBlank()) ? description.trim() : "";
			return this;
		}

		public Builder addBlock(int x, int y, int z, BlockState state) {
			return addBlock(new BlockPos(x, y, z), state);
		}

		public Builder addBlock(BlockPos pos, BlockState state) {
			if (!state.isAir()) {
				this.blockMap.put(pos.toImmutable(), state);
			}
			return this;
		}

		public Builder fill(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, BlockState state) {
			int startX = Math.min(minX, maxX);
			int endX = Math.max(minX, maxX);
			int startY = Math.min(minY, maxY);
			int endY = Math.max(minY, maxY);
			int startZ = Math.min(minZ, maxZ);
			int endZ = Math.max(minZ, maxZ);

			for (int y = startY; y <= endY; y++) {
				for (int x = startX; x <= endX; x++) {
					for (int z = startZ; z <= endZ; z++) {
						addBlock(x, y, z, state);
					}
				}
			}
			return this;
		}

		public Builder fillRing(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, BlockState state) {
			int startX = Math.min(minX, maxX);
			int endX = Math.max(minX, maxX);
			int startY = Math.min(minY, maxY);
			int endY = Math.max(minY, maxY);
			int startZ = Math.min(minZ, maxZ);
			int endZ = Math.max(minZ, maxZ);

			for (int y = startY; y <= endY; y++) {
				for (int x = startX; x <= endX; x++) {
					for (int z = startZ; z <= endZ; z++) {
						if (x == startX || x == endX || z == startZ || z == endZ) {
							addBlock(x, y, z, state);
						}
					}
				}
			}
			return this;
		}

		public StructureBlueprint build() {
			List<BlueprintBlock> sortedBlocks = new ArrayList<>();
			int minX = 0, minY = 0, minZ = 0;
			int maxX = 0, maxY = 0, maxZ = 0;
			boolean first = true;

			Map<Item, Integer> itemCounts = new LinkedHashMap<>();

			for (Map.Entry<BlockPos, BlockState> entry : this.blockMap.entrySet()) {
				BlockPos pos = entry.getKey();
				BlockState state = entry.getValue();

				sortedBlocks.add(new BlueprintBlock(pos, state));

				Item item = null;
				try {
					if (state != null && state.getBlock() != null) {
						if (state.isOf(net.minecraft.block.Blocks.WATER)) {
							item = net.minecraft.item.Items.WATER_BUCKET;
						} else if (state.isOf(net.minecraft.block.Blocks.LAVA)) {
							item = net.minecraft.item.Items.LAVA_BUCKET;
						} else {
							item = state.getBlock().asItem();
						}
					}
				} catch (Throwable ignored) {}
				if (item != null && item != net.minecraft.item.Items.AIR) {
					int count = Math.max(1, BlockJoiningHelper.getRequiredItemCountForState(state));
					itemCounts.merge(item, count, Integer::sum);
				}

				if (first) {
					minX = pos.getX();
					maxX = pos.getX();
					minY = pos.getY();
					maxY = pos.getY();
					minZ = pos.getZ();
					maxZ = pos.getZ();
					first = false;
				} else {
					minX = Math.min(minX, pos.getX());
					maxX = Math.max(maxX, pos.getX());
					minY = Math.min(minY, pos.getY());
					maxY = Math.max(maxY, pos.getY());
					minZ = Math.min(minZ, pos.getZ());
					maxZ = Math.max(maxZ, pos.getZ());
				}
			}

			// Sort blocks topographically: bottom-up vertical layers, then center-outward Manhattan distance
			Collections.sort(sortedBlocks);

			int sizeX = first ? 0 : (maxX - minX + 1);
			int sizeY = first ? 0 : (maxY - minY + 1);
			int sizeZ = first ? 0 : (maxZ - minZ + 1);

			BlockBox box = first ? new BlockBox(0, 0, 0, 0, 0, 0) : new BlockBox(minX, minY, minZ, maxX, maxY, maxZ);

			return new StructureBlueprint(
				this.id,
				this.name,
				this.description,
				sizeX,
				sizeY,
				sizeZ,
				sortedBlocks,
				itemCounts,
				box
			);
		}

		/**
		 * Builds the blueprint while preserving an explicit outer {@code (0, 0, 0) -> (sizeX-1, sizeY-1, sizeZ-1)}
		 * bounding volume (used by 3D Area Editor sessions so active ghost borders span the full selected area).
		 */
		public StructureBlueprint buildWithBounds(int explicitSizeX, int explicitSizeY, int explicitSizeZ) {
			int sx = Math.max(1, explicitSizeX);
			int sy = Math.max(1, explicitSizeY);
			int sz = Math.max(1, explicitSizeZ);
			return buildWithBounds(new BlockBox(0, 0, 0, sx - 1, sy - 1, sz - 1));
		}

		public StructureBlueprint buildWithBounds(BlockBox explicitBox) {
			StructureBlueprint built = build();
			if (explicitBox == null) {
				return built;
			}
			int sx = Math.max(1, explicitBox.getMaxX() - explicitBox.getMinX() + 1);
			int sy = Math.max(1, explicitBox.getMaxY() - explicitBox.getMinY() + 1);
			int sz = Math.max(1, explicitBox.getMaxZ() - explicitBox.getMinZ() + 1);
			return new StructureBlueprint(
				built.getId(),
				built.getName(),
				built.getDescription(),
				sx,
				sy,
				sz,
				built.getBlocks(),
				built.getRequiredItems(),
				explicitBox
			);
		}
	}
}
