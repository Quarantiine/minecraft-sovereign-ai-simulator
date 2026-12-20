package com.example.entity.ai.logistics;

import com.example.construction.ConstructionSession;
import com.example.entity.custom.MinionEntity;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/**
 * Pure tree-topology and species-matching helpers supporting bounded 26-neighbor
 * 3D BFS tree felling during automatic blueprint wood gathering, plus canopy leaf
 * cleanup for trees planted and bonemealed by minions.
 */
public final class MinionTreeFellingHelper {

	public static final int MAX_TREE_FELL_LOGS = 160;
	public static final int MAX_TREE_FELL_HORIZONTAL_RADIUS = 7;
	public static final int MAX_TREE_FELL_VERTICAL_SPAN = 40;
	public static final int MAX_TREE_CLEAR_LEAVES = 320;
	public static final int MAX_TREE_LEAF_DEPTH = 6;

	private MinionTreeFellingHelper() {}

	static Item getSaplingFromLog(BlockState logState) {
		if (logState.isOf(Blocks.BIRCH_LOG) || logState.isOf(Blocks.BIRCH_WOOD) || logState.isOf(Blocks.STRIPPED_BIRCH_LOG)) return Items.BIRCH_SAPLING;
		if (logState.isOf(Blocks.SPRUCE_LOG) || logState.isOf(Blocks.SPRUCE_WOOD) || logState.isOf(Blocks.STRIPPED_SPRUCE_LOG)) return Items.SPRUCE_SAPLING;
		if (logState.isOf(Blocks.JUNGLE_LOG) || logState.isOf(Blocks.JUNGLE_WOOD) || logState.isOf(Blocks.STRIPPED_JUNGLE_LOG)) return Items.JUNGLE_SAPLING;
		if (logState.isOf(Blocks.ACACIA_LOG) || logState.isOf(Blocks.ACACIA_WOOD) || logState.isOf(Blocks.STRIPPED_ACACIA_LOG)) return Items.ACACIA_SAPLING;
		if (logState.isOf(Blocks.DARK_OAK_LOG) || logState.isOf(Blocks.DARK_OAK_WOOD) || logState.isOf(Blocks.STRIPPED_DARK_OAK_LOG)) return Items.DARK_OAK_SAPLING;
		if (logState.isOf(Blocks.MANGROVE_LOG) || logState.isOf(Blocks.MANGROVE_WOOD) || logState.isOf(Blocks.STRIPPED_MANGROVE_LOG)) return Items.MANGROVE_PROPAGULE;
		if (logState.isOf(Blocks.CHERRY_LOG) || logState.isOf(Blocks.CHERRY_WOOD) || logState.isOf(Blocks.STRIPPED_CHERRY_LOG)) return Items.CHERRY_SAPLING;
		if (logState.isOf(Blocks.WARPED_STEM) || logState.isOf(Blocks.WARPED_HYPHAE)) return Items.WARPED_FUNGUS;
		if (logState.isOf(Blocks.CRIMSON_STEM) || logState.isOf(Blocks.CRIMSON_HYPHAE)) return Items.CRIMSON_FUNGUS;
		return Items.OAK_SAPLING;
	}

	static Item getLogFromSapling(Item sapling) {
		if (sapling == Items.BIRCH_SAPLING) return Items.BIRCH_LOG;
		if (sapling == Items.SPRUCE_SAPLING) return Items.SPRUCE_LOG;
		if (sapling == Items.JUNGLE_SAPLING) return Items.JUNGLE_LOG;
		if (sapling == Items.ACACIA_SAPLING) return Items.ACACIA_LOG;
		if (sapling == Items.DARK_OAK_SAPLING) return Items.DARK_OAK_LOG;
		if (sapling == Items.MANGROVE_PROPAGULE) return Items.MANGROVE_LOG;
		if (sapling == Items.CHERRY_SAPLING) return Items.CHERRY_LOG;
		if (sapling == Items.WARPED_FUNGUS) return Items.WARPED_STEM;
		if (sapling == Items.CRIMSON_FUNGUS) return Items.CRIMSON_STEM;
		return Items.OAK_LOG;
	}

	/**
	 * Normalizes a block registry ID down to {@code namespace:wood_family} so log, wood,
	 * hyphae, stem, and stripped variants of the same vanilla, Nether, or modded tree match.
	 */
	public static String normalizeLogFamilyId(String registryId) {
		if (registryId == null || registryId.isBlank()) {
			return "";
		}
		int colon = registryId.indexOf(':');
		String namespace = colon >= 0 ? registryId.substring(0, colon) : "minecraft";
		String path = colon >= 0 ? registryId.substring(colon + 1) : registryId;
		if (path.startsWith("stripped_")) {
			path = path.substring("stripped_".length());
		}
		if (path.endsWith("_log")) {
			path = path.substring(0, path.length() - "_log".length());
		} else if (path.endsWith("_wood")) {
			path = path.substring(0, path.length() - "_wood".length());
		} else if (path.endsWith("_hyphae")) {
			path = path.substring(0, path.length() - "_hyphae".length());
		} else if (path.endsWith("_stem")) {
			path = path.substring(0, path.length() - "_stem".length());
		}
		return namespace + ":" + path;
	}

	public static boolean isSameLogFamilyId(String originId, String candidateId) {
		if (originId == null || candidateId == null || originId.isBlank() || candidateId.isBlank()) {
			return false;
		}
		if (originId.equals(candidateId)) {
			return true;
		}
		String a = normalizeLogFamilyId(originId);
		String b = normalizeLogFamilyId(candidateId);
		return !a.isEmpty() && a.equals(b);
	}

	static boolean isMatchingTreeLogBlock(Block originBlock, Block candidateBlock) {
		if (originBlock == null || candidateBlock == null) {
			return false;
		}
		if (originBlock == candidateBlock) {
			return true;
		}
		Identifier originId = Registries.BLOCK.getId(originBlock);
		Identifier candidateId = Registries.BLOCK.getId(candidateBlock);
		return originId != null && candidateId != null && isSameLogFamilyId(originId.toString(), candidateId.toString());
	}

	public static boolean isWithinTreeFellBounds(BlockPos base, BlockPos candidate) {
		if (base == null || candidate == null) {
			return false;
		}
		return Math.abs(candidate.getX() - base.getX()) <= MAX_TREE_FELL_HORIZONTAL_RADIUS
			&& Math.abs(candidate.getZ() - base.getZ()) <= MAX_TREE_FELL_HORIZONTAL_RADIUS
			&& Math.abs(candidate.getY() - base.getY()) <= MAX_TREE_FELL_VERTICAL_SPAN;
	}

	static BlockPos traceTreeBaseLog(ServerWorld world, BlockPos pos, Block originBlock) {
		BlockPos base = pos.toImmutable();
		int downSteps = 0;
		while (base.getY() > world.getBottomY() && downSteps < MAX_TREE_FELL_VERTICAL_SPAN) {
			BlockPos below = base.down();
			if (!world.isChunkLoaded(below.getX() >> 4, below.getZ() >> 4)) {
				break;
			}
			BlockState belowState = world.getBlockState(below);
			if (!belowState.isIn(BlockTags.LOGS) || !isMatchingTreeLogBlock(originBlock, belowState.getBlock())) {
				break;
			}
			base = below;
			downSteps++;
		}
		return base;
	}

	static void enqueueLogNeighbors(
		ServerWorld world,
		BlockPos startPos,
		BlockPos current,
		Block originBlock,
		Deque<BlockPos> queue,
		Set<BlockPos> visited
	) {
		for (int dx = -1; dx <= 1; dx++) {
			for (int dy = -1; dy <= 1; dy++) {
				for (int dz = -1; dz <= 1; dz++) {
					if (dx == 0 && dy == 0 && dz == 0) continue;
					BlockPos neighbor = current.add(dx, dy, dz);
					if (!isWithinTreeFellBounds(startPos, neighbor) || !visited.add(neighbor)) continue;
					if (neighbor.getY() < world.getBottomY() || neighbor.getY() >= world.getTopY()) continue;
					if (!world.isChunkLoaded(neighbor.getX() >> 4, neighbor.getZ() >> 4)) continue;
					BlockState neighborState = world.getBlockState(neighbor);
					if (neighborState.isIn(BlockTags.LOGS) && isMatchingTreeLogBlock(originBlock, neighborState.getBlock())) {
						queue.add(neighbor);
					}
				}
			}
		}
	}

	public static boolean isWithinTreeLeafDepth(int depth) {
		return depth >= 0 && depth <= MAX_TREE_LEAF_DEPTH;
	}

	static boolean isClearableTreeLeaf(BlockState state) {
		if (state == null || state.isAir()) return false;
		if (state.contains(Properties.PERSISTENT) && Boolean.TRUE.equals(state.get(Properties.PERSISTENT))) {
			return false;
		}
		return state.isIn(BlockTags.LEAVES)
			|| state.isIn(BlockTags.WART_BLOCKS)
			|| state.isOf(Blocks.SHROOMLIGHT);
	}

	/**
	 * Clears non-persistent canopy leaves (and Nether wart/shroomlight canopies) connected to
	 * {@code felledLogs} using a bounded BFS up to {@link #MAX_TREE_LEAF_DEPTH} steps from the
	 * removed trunk/branches (matching vanilla leaf-decay reach) so minion-planted agro-forestry
	 * trees leave no floating canopies behind.
	 */
	static int clearPlantedTreeLeaves(
		MinionEntity minion,
		ServerWorld world,
		Set<BlockPos> felledLogs,
		ConstructionSession session
	) {
		return clearPlantedTreeLeaves(minion, world, felledLogs, session, false);
	}

	/**
	 * Clears non-persistent canopy leaves connected to {@code felledLogs}. When {@code isSelfPlantedTree}
	 * is true, uses O(1) claim/barrier/structure checks and {@code NOTIFY_LISTENERS} instead of
	 * {@code 1,521}-block {@code isProtectedBlock} scans and full breakBlock/lighting cascades.
	 */
	static int clearPlantedTreeLeaves(
		MinionEntity minion,
		ServerWorld world,
		Set<BlockPos> felledLogs,
		ConstructionSession session,
		boolean isSelfPlantedTree
	) {
		if (minion == null || world == null || felledLogs == null || felledLogs.isEmpty()) {
			return 0;
		}
		UUID ownerUuid = minion.getOwnerUuid();
		Deque<BlockPos> posQueue = new ArrayDeque<>();
		Deque<Integer> depthQueue = new ArrayDeque<>();
		Set<BlockPos> visited = new HashSet<>();

		for (BlockPos logPos : felledLogs) {
			for (Direction dir : Direction.values()) {
				BlockPos adj = logPos.offset(dir);
				if (felledLogs.contains(adj) || !visited.add(adj)) continue;
				if (adj.getY() < world.getBottomY() || adj.getY() >= world.getTopY()) continue;
				if (!world.isChunkLoaded(adj.getX() >> 4, adj.getZ() >> 4)) continue;
				if (isClearableTreeLeaf(world.getBlockState(adj))) {
					posQueue.add(adj);
					depthQueue.add(1);
				}
			}
		}

		int cleared = 0;
		while (!posQueue.isEmpty() && cleared < MAX_TREE_CLEAR_LEAVES) {
			BlockPos current = posQueue.poll();
			int depth = depthQueue.poll();
			if (!isWithinTreeLeafDepth(depth)) continue;
			if (!world.isChunkLoaded(current.getX() >> 4, current.getZ() >> 4)) continue;
			BlockState leafState = world.getBlockState(current);
			if (!isClearableTreeLeaf(leafState)) continue;
			if (isSelfPlantedTree) {
				if (com.example.barrier.BarrierManager.getInstance().isPositionProtected(world, current, ownerUuid)
					|| !com.example.config.MinionWorldProtectionHelper.canModifyBlock(world, ownerUuid, current)
					|| com.example.construction.ConstructionManager.getInstance().isPositionInAnyConstructedStructure(current)) {
					continue;
				}
			} else if (MinionWorldGatheringHelper.isProtectedBlock(world, current, session, ownerUuid)) {
				continue;
			}
			if (MinionWorldGatheringHelper.hasAdjacentLava(world, current)) continue;

			List<ItemStack> drops = Block.getDroppedStacks(leafState, world, current, null, minion, ItemStack.EMPTY);
			if (isSelfPlantedTree) {
				world.setBlockState(current, Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS);
			} else {
				world.breakBlock(current, false, minion);
			}
			for (ItemStack drop : drops) {
				if (!drop.isEmpty()) {
					MinionInventoryStorageHelper.giveOrDropItem(minion, drop);
				}
			}
			if ((cleared & (isSelfPlantedTree ? 7 : 3)) == 0) {
				world.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, leafState), current.getX() + 0.5D, current.getY() + 0.5D, current.getZ() + 0.5D, isSelfPlantedTree ? 2 : 4, 0.25D, 0.25D, 0.25D, 0.06D);
			}
			cleared++;

			int nextDepth = depth + 1;
			if (!isWithinTreeLeafDepth(nextDepth)) continue;
			for (Direction dir : Direction.values()) {
				BlockPos neighbor = current.offset(dir);
				if (!visited.add(neighbor)) continue;
				if (neighbor.getY() < world.getBottomY() || neighbor.getY() >= world.getTopY()) continue;
				if (!world.isChunkLoaded(neighbor.getX() >> 4, neighbor.getZ() >> 4)) continue;
				if (isClearableTreeLeaf(world.getBlockState(neighbor))) {
					posQueue.add(neighbor);
					depthQueue.add(nextDepth);
				}
			}
		}
		return cleared;
	}
}
