package com.example.blueprint;

import java.util.Objects;
import net.minecraft.block.BedBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;

/**
 * Immutable representation of a single block within a structure blueprint.
 * Stores relative coordinates from the structure anchor and the target BlockState.
 *
 * Implements strict bottom-up topological sorting:
 * 1. Effective vertical height (Y coordinate, with dependent hanging blocks sorted after their ceiling anchor).
 * 2. Manhattan distance from origin (center-outward construction order).
 * 3. Lexicographical coordinate tie-breakers (X, then Z).
 */
public record BlueprintBlock(BlockPos offset, BlockState state) implements Comparable<BlueprintBlock> {

	public static final PacketCodec<RegistryByteBuf, BlueprintBlock> PACKET_CODEC = new PacketCodec<>() {
		@Override
		public void encode(RegistryByteBuf buf, BlueprintBlock block) {
			BlockPos.PACKET_CODEC.encode(buf, block.offset());
			PacketCodecs.VAR_INT.encode(buf, Block.getRawIdFromState(block.state()));
		}

		@Override
		public BlueprintBlock decode(RegistryByteBuf buf) {
			BlockPos offset = BlockPos.PACKET_CODEC.decode(buf);
			int rawId = PacketCodecs.VAR_INT.decode(buf);
			BlockState state = Block.getStateFromRawId(rawId);
			if (state == null) {
				state = net.minecraft.block.Blocks.STONE.getDefaultState();
			}
			return new BlueprintBlock(offset, state);
		}
	};

	public BlueprintBlock(BlockPos offset) {
		this(offset, null);
	}

	public static BlueprintBlock of(BlockState state) {
		return new BlueprintBlock(BlockPos.ORIGIN, state);
	}

	public BlueprintBlock {
		Objects.requireNonNull(offset, "offset cannot be null");
		if (state != null && state.getBlock() instanceof BedBlock && state.contains(BedBlock.OCCUPIED) && state.get(BedBlock.OCCUPIED)) {
			state = state.with(BedBlock.OCCUPIED, false);
		}
	}

	/**
	 * Computes the absolute world position for this blueprint block relative to an anchor point.
	 *
	 * @param anchor The origin block coordinate in world space.
	 * @return The target world position.
	 */
	public BlockPos toWorldPos(BlockPos anchor) {
		return anchor.add(this.offset);
	}

	/**
	 * Resolves the item needed by minions to construct this block in survival mode.
	 *
	 * @return The Item associated with this block state, or Items.AIR if not obtainable.
	 */
	public Item getRequiredItem() {
		try {
			if (this.state == null) {
				return net.minecraft.item.Items.AIR;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.WATER)) {
				return net.minecraft.item.Items.WATER_BUCKET;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.LAVA)) {
				return net.minecraft.item.Items.LAVA_BUCKET;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.POWDER_SNOW)) {
				return net.minecraft.item.Items.POWDER_SNOW_BUCKET;
			}
			// Modded liquid fluid blocks (excluding waterlogged solid blocks): resolve via Fluid.getBucketItem()
			if (this.state.isLiquid()) {
				net.minecraft.fluid.FluidState fluidState = this.state.getFluidState();
				if (fluidState != null && !fluidState.isEmpty()) {
					Item fluidBucket = fluidState.getFluid().getBucketItem();
					if (fluidBucket != null && fluidBucket != net.minecraft.item.Items.AIR) {
						return fluidBucket;
					}
				}
			}
			if (this.state.isOf(net.minecraft.block.Blocks.SKELETON_WALL_SKULL)) {
				return net.minecraft.item.Items.SKELETON_SKULL;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.WITHER_SKELETON_WALL_SKULL)) {
				return net.minecraft.item.Items.WITHER_SKELETON_SKULL;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.PLAYER_WALL_HEAD)) {
				return net.minecraft.item.Items.PLAYER_HEAD;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.ZOMBIE_WALL_HEAD)) {
				return net.minecraft.item.Items.ZOMBIE_HEAD;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.CREEPER_WALL_HEAD)) {
				return net.minecraft.item.Items.CREEPER_HEAD;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.PIGLIN_WALL_HEAD)) {
				return net.minecraft.item.Items.PIGLIN_HEAD;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.DRAGON_WALL_HEAD)) {
				return net.minecraft.item.Items.DRAGON_HEAD;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.WALL_TORCH)) {
				return net.minecraft.item.Items.TORCH;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.SOUL_WALL_TORCH)) {
				return net.minecraft.item.Items.SOUL_TORCH;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.FARMLAND) || this.state.isOf(net.minecraft.block.Blocks.DIRT_PATH)
					|| this.state.isOf(net.minecraft.block.Blocks.GRASS_BLOCK) || this.state.isOf(net.minecraft.block.Blocks.MYCELIUM)) {
				return net.minecraft.item.Items.DIRT;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.CRIMSON_NYLIUM) || this.state.isOf(net.minecraft.block.Blocks.WARPED_NYLIUM)) {
				return net.minecraft.item.Items.NETHERRACK;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.BUDDING_AMETHYST)) {
				return net.minecraft.item.Items.AMETHYST_BLOCK;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.SUSPICIOUS_SAND)) {
				return net.minecraft.item.Items.SAND;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.SUSPICIOUS_GRAVEL)) {
				return net.minecraft.item.Items.GRAVEL;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.FROSTED_ICE)) {
				return net.minecraft.item.Items.ICE;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.PETRIFIED_OAK_SLAB)) {
				return net.minecraft.item.Items.OAK_SLAB;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.INFESTED_STONE)) {
				return net.minecraft.item.Items.STONE;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.INFESTED_COBBLESTONE)) {
				return net.minecraft.item.Items.COBBLESTONE;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.INFESTED_STONE_BRICKS)) {
				return net.minecraft.item.Items.STONE_BRICKS;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.INFESTED_MOSSY_STONE_BRICKS)) {
				return net.minecraft.item.Items.MOSSY_STONE_BRICKS;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.INFESTED_CRACKED_STONE_BRICKS)) {
				return net.minecraft.item.Items.CRACKED_STONE_BRICKS;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.INFESTED_CHISELED_STONE_BRICKS)) {
				return net.minecraft.item.Items.CHISELED_STONE_BRICKS;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.INFESTED_DEEPSLATE)) {
				return net.minecraft.item.Items.DEEPSLATE;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.PISTON_HEAD)) {
				return net.minecraft.item.Items.AIR;
			}
			if (this.state.contains(net.minecraft.state.property.Properties.DOUBLE_BLOCK_HALF)
					&& this.state.get(net.minecraft.state.property.Properties.DOUBLE_BLOCK_HALF) == net.minecraft.block.enums.DoubleBlockHalf.UPPER) {
				return net.minecraft.item.Items.AIR;
			}
			if (this.state.contains(net.minecraft.block.BedBlock.PART)
					&& this.state.get(net.minecraft.block.BedBlock.PART) == net.minecraft.block.enums.BedPart.HEAD) {
				return net.minecraft.item.Items.AIR;
			}
			if (this.state.getBlock() instanceof net.minecraft.block.FlowerPotBlock) {
				return net.minecraft.item.Items.FLOWER_POT;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.WHEAT)) {
				return net.minecraft.item.Items.WHEAT_SEEDS;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.CARROTS)) {
				return net.minecraft.item.Items.CARROT;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.POTATOES)) {
				return net.minecraft.item.Items.POTATO;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.BEETROOTS)) {
				return net.minecraft.item.Items.BEETROOT_SEEDS;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.MELON_STEM) || this.state.isOf(net.minecraft.block.Blocks.ATTACHED_MELON_STEM)) {
				return net.minecraft.item.Items.MELON_SEEDS;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.PUMPKIN_STEM) || this.state.isOf(net.minecraft.block.Blocks.ATTACHED_PUMPKIN_STEM)) {
				return net.minecraft.item.Items.PUMPKIN_SEEDS;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.NETHER_WART)) {
				return net.minecraft.item.Items.NETHER_WART;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.SWEET_BERRY_BUSH)) {
				return net.minecraft.item.Items.SWEET_BERRIES;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.COCOA)) {
				return net.minecraft.item.Items.COCOA_BEANS;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.TRIPWIRE)) {
				return net.minecraft.item.Items.STRING;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.REDSTONE_WIRE)) {
				return net.minecraft.item.Items.REDSTONE;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.KELP_PLANT)) {
				return net.minecraft.item.Items.KELP;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.BAMBOO_SAPLING)) {
				return net.minecraft.item.Items.BAMBOO;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.CAVE_VINES) || this.state.isOf(net.minecraft.block.Blocks.CAVE_VINES_PLANT)) {
				return net.minecraft.item.Items.GLOW_BERRIES;
			}
			Item item = this.state.getBlock().asItem();
			if (item != null && item != net.minecraft.item.Items.AIR) {
				return item;
			}
			// Universal wall-variant mapping for unmapped block-items (wall signs, wall banners, hanging signs, torches, heads)
			try {
				net.minecraft.util.Identifier blockId = net.minecraft.registry.Registries.BLOCK.getId(this.state.getBlock());
				if (blockId != null) {
					String path = blockId.getPath();
					String targetPath = null;
					if (path.contains("_wall_hanging_sign")) {
						targetPath = path.replace("_wall_hanging_sign", "_hanging_sign");
					} else if (path.contains("_wall_sign")) {
						targetPath = path.replace("_wall_sign", "_sign");
					} else if (path.contains("_wall_banner")) {
						targetPath = path.replace("_wall_banner", "_banner");
					} else if (path.contains("_wall_fan")) {
						targetPath = path.replace("_wall_fan", "_fan");
					} else if (path.contains("_wall_head")) {
						targetPath = path.replace("_wall_head", "_head");
					} else if (path.contains("_wall_skull")) {
						targetPath = path.replace("_wall_skull", "_skull");
					} else if (path.equals("wall_torch")) {
						targetPath = "torch";
					} else if (path.equals("soul_wall_torch")) {
						targetPath = "soul_torch";
					} else if (path.equals("redstone_wall_torch")) {
						targetPath = "redstone_torch";
					}

					if (targetPath != null) {
						Item mapped = net.minecraft.registry.Registries.ITEM.get(net.minecraft.util.Identifier.of(blockId.getNamespace(), targetPath));
						if (mapped != null && mapped != net.minecraft.item.Items.AIR) {
							return mapped;
						}
					}
				}
			} catch (Throwable ignored) {}
			return item != null ? item : net.minecraft.item.Items.AIR;
		} catch (Throwable ignored) {
			return null;
		}
	}

	/**
	 * Creates a single-count ItemStack of the required item.
	 *
	 * @return An ItemStack representing one unit of the required resource.
	 */
	public ItemStack getRequiredStack() {
		return new ItemStack(getRequiredItem());
	}

	/**
	 * Determines whether this block relies on a supporting block above it (such as a hanging lantern).
	 *
	 * @return True if this block hangs from an overhead support.
	 */
	public boolean isHanging() {
		try {
			return this.state != null && this.state.contains(Properties.HANGING) && Boolean.TRUE.equals(this.state.get(Properties.HANGING));
		} catch (Throwable ignored) {
			return false;
		}
	}

	/**
	 * Returns true if this block relies on a neighboring wall, floor, or ceiling surface
	 * (including hanging blocks, levers, buttons, pressure plates, torches, redstone, rails, signs, etc.).
	 */
	public boolean isSupportDependentDetail() {
		return isHanging() || BlockJoiningHelper.isSupportDependentDetailBlock(this.state);
	}

	/**
	 * Calculates the effective vertical construction layer.
	 * Hanging blocks are shifted up one layer so their overhead ceiling support is guaranteed
	 * to be placed first during topological bottom-up execution.
	 *
	 * @return The effective vertical layer for sorting.
	 */
	public int getEffectiveY() {
		return isHanging() ? this.offset.getY() + 1 : this.offset.getY();
	}

	/**
	 * Calculates the horizontal Manhattan distance from the blueprint origin (0, 0).
	 * Used to prioritize central structural cores before building outward overhangs and buttresses.
	 *
	 * @return Manhattan distance |X| + |Z|.
	 */
	public int getManhattanDistance() {
		return Math.abs(this.offset.getX()) + Math.abs(this.offset.getZ());
	}

	/**
	 * Determines whether this block represents a fluid (such as water or lava).
	 * Uses safe inspection that functions in both live Minecraft and lightweight unit tests.
	 *
	 * @return True if this block state is liquid or a fluid block.
	 */
	public boolean isFluid() {
		try {
			if (this.state == null) {
				return false;
			}
			return this.state.isLiquid()
				|| (this.state.getBlock() instanceof net.minecraft.block.FluidBlock)
				|| (this.state.getFluidState() != null && !this.state.getFluidState().isEmpty());
		} catch (Throwable ignored) {
			return false;
		}
	}

	public enum ToolTransformationType {
		NONE,
		HOE_TILL,          // Dirt -> Farmland
		SHOVEL_FLATTEN,    // Dirt -> Dirt Path
		AXE_STRIP,         // Log -> Stripped Log
		SHEAR_CARVE,       // Pumpkin -> Carved Pumpkin
		SHOVEL_EXTINGUISH  // Campfire -> Unlit Campfire
	}

	/**
	 * Determines the tool transformation required to produce this block in survival mode.
	 */
	public ToolTransformationType getToolTransformation() {
		try {
			if (this.state == null) {
				return ToolTransformationType.NONE;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.FARMLAND)) {
				return ToolTransformationType.HOE_TILL;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.DIRT_PATH)) {
				return ToolTransformationType.SHOVEL_FLATTEN;
			}
			if (this.state.isOf(net.minecraft.block.Blocks.CARVED_PUMPKIN)) {
				return ToolTransformationType.SHEAR_CARVE;
			}
			if (this.state.getBlock() != null) {
				net.minecraft.util.Identifier blockId = net.minecraft.registry.Registries.BLOCK.getId(this.state.getBlock());
				if (blockId != null && blockId.getPath().startsWith("stripped_")) {
					return ToolTransformationType.AXE_STRIP;
				}
			}
			if ((this.state.isOf(net.minecraft.block.Blocks.CAMPFIRE) || this.state.isOf(net.minecraft.block.Blocks.SOUL_CAMPFIRE))
					&& this.state.contains(net.minecraft.state.property.Properties.LIT) && !this.state.get(net.minecraft.state.property.Properties.LIT)) {
				return ToolTransformationType.SHOVEL_EXTINGUISH;
			}
		} catch (Throwable ignored) {
		}
		return ToolTransformationType.NONE;
	}

	/**
	 * Returns the base block state that must be placed before applying the tool transformation.
	 */
	public BlockState getBaseStateForTransformation() {
		ToolTransformationType type = getToolTransformation();
		if (type == ToolTransformationType.HOE_TILL || type == ToolTransformationType.SHOVEL_FLATTEN) {
			return net.minecraft.block.Blocks.DIRT.getDefaultState();
		}
		if (type == ToolTransformationType.SHEAR_CARVE) {
			return net.minecraft.block.Blocks.PUMPKIN.getDefaultState();
		}
		if (type == ToolTransformationType.AXE_STRIP) {
			try {
				net.minecraft.util.Identifier blockId = net.minecraft.registry.Registries.BLOCK.getId(this.state.getBlock());
				if (blockId != null && blockId.getPath().startsWith("stripped_")) {
					String baseName = blockId.getPath().substring("stripped_".length());
					net.minecraft.block.Block baseBlock = net.minecraft.registry.Registries.BLOCK.get(
						net.minecraft.util.Identifier.of(blockId.getNamespace(), baseName)
					);
					if (baseBlock != null && baseBlock != net.minecraft.block.Blocks.AIR) {
						BlockState baseState = baseBlock.getDefaultState();
						if (this.state.contains(net.minecraft.state.property.Properties.AXIS) && baseState.contains(net.minecraft.state.property.Properties.AXIS)) {
							baseState = baseState.with(net.minecraft.state.property.Properties.AXIS, this.state.get(net.minecraft.state.property.Properties.AXIS));
						}
						return baseState;
					}
				}
			} catch (Throwable ignored) {
			}
			return net.minecraft.block.Blocks.OAK_LOG.getDefaultState();
		}
		if (type == ToolTransformationType.SHOVEL_EXTINGUISH) {
			return this.state.with(net.minecraft.state.property.Properties.LIT, true);
		}
		return this.state;
	}

	/**
	 * Determines whether a block can be legitimately obtained and placed in standard survival gameplay.
	 * Strictly filters out creative-only, operator-only, bedrock, technical, and unobtainable blocks.
	 */
	public static boolean isSurvivalPlaceableBlock(net.minecraft.block.Block block) {
		if (block == null) return false;
		if (block.getDefaultState().isAir()) return false;

		// Explicit survival-friendly blocks that lack a direct item form
		if (block == net.minecraft.block.Blocks.FARMLAND || block == net.minecraft.block.Blocks.DIRT_PATH
				|| block == net.minecraft.block.Blocks.WATER || block == net.minecraft.block.Blocks.LAVA
				|| block instanceof net.minecraft.block.FlowerPotBlock) {
			return true;
		}
		if (block instanceof net.minecraft.block.FluidBlock) {
			net.minecraft.fluid.FluidState fluidState = block.getDefaultState().getFluidState();
			if (fluidState != null && fluidState.isStill()) {
				net.minecraft.item.Item bucketItem = fluidState.getFluid().getBucketItem();
				if (bucketItem != null && bucketItem != net.minecraft.item.Items.AIR) {
					return true;
				}
			}
		}

		// Exclude infested blocks, creative-only/operator-only, unbreakable, and unobtainable blocks
		if (block instanceof net.minecraft.block.InfestedBlock
				|| block == net.minecraft.block.Blocks.LIGHT
				|| block == net.minecraft.block.Blocks.BARRIER
				|| block == net.minecraft.block.Blocks.STRUCTURE_BLOCK
				|| block == net.minecraft.block.Blocks.STRUCTURE_VOID
				|| block == net.minecraft.block.Blocks.JIGSAW
				|| block == net.minecraft.block.Blocks.COMMAND_BLOCK
				|| block == net.minecraft.block.Blocks.CHAIN_COMMAND_BLOCK
				|| block == net.minecraft.block.Blocks.REPEATING_COMMAND_BLOCK
				|| block == net.minecraft.block.Blocks.SPAWNER
				|| block == net.minecraft.block.Blocks.TRIAL_SPAWNER
				|| block == net.minecraft.block.Blocks.VAULT
				|| block == net.minecraft.block.Blocks.BEDROCK
				|| block == net.minecraft.block.Blocks.END_PORTAL
				|| block == net.minecraft.block.Blocks.END_PORTAL_FRAME
				|| block == net.minecraft.block.Blocks.END_GATEWAY
				|| block == net.minecraft.block.Blocks.NETHER_PORTAL
				|| block == net.minecraft.block.Blocks.REINFORCED_DEEPSLATE
				|| block == net.minecraft.block.Blocks.BUDDING_AMETHYST
				|| block == net.minecraft.block.Blocks.PETRIFIED_OAK_SLAB
				|| block == net.minecraft.block.Blocks.FROGSPAWN
				|| block == net.minecraft.block.Blocks.MOVING_PISTON
				|| block == net.minecraft.block.Blocks.PISTON_HEAD) {
			return false;
		}

		// Exclude indestructible modded and vanilla blocks (negative hardness, e.g. dungeon/progression barriers)
		try {
			if (block.getHardness() < 0.0F) {
				return false;
			}
		} catch (Throwable ignored) {}

		try {
			net.minecraft.util.Identifier id = net.minecraft.registry.Registries.BLOCK.getId(block);
			if (id != null) {
				String path = id.getPath();
				boolean isVanilla = "minecraft".equals(id.getNamespace());
				if (path.contains("command_block")
						|| path.contains("jigsaw")
						|| (isVanilla && (path.contains("structure_") || path.equals("light")))) {
					return false;
				}
			}
		} catch (Throwable ignored) {
		}

		if (block == net.minecraft.block.Blocks.POWDER_SNOW) {
			return true;
		}
		if (block == net.minecraft.block.Blocks.TRIPWIRE) {
			return true;
		}
		net.minecraft.item.Item item = block.asItem();
		if (item instanceof net.minecraft.item.BlockItem) {
			return true;
		}
		// Allow modded or special plant/crop/surface items whose asItem() resolves to a real usable Item
		// (as long as the block is breakable in survival, i.e., hardness >= 0).
		if (item != null && item != net.minecraft.item.Items.AIR) {
			try {
				return block.getDefaultState().getHardness(net.minecraft.world.EmptyBlockView.INSTANCE, net.minecraft.util.math.BlockPos.ORIGIN) >= 0.0F;
			} catch (Throwable ignored) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Returns true for internal secondary/growth plant stem or flower-pot variants that
	 * duplicate a cleaner primary item in the Block Picker (e.g., {@code kelp_plant} vs {@code kelp}).
	 */
	public static boolean isAreaPickerHiddenInternalVariant(Block block) {
		if (block == null || block == net.minecraft.block.Blocks.AIR) {
			return true;
		}
		if (block == net.minecraft.block.Blocks.KELP_PLANT
				|| block == net.minecraft.block.Blocks.TWISTING_VINES_PLANT
				|| block == net.minecraft.block.Blocks.WEEPING_VINES_PLANT
				|| block == net.minecraft.block.Blocks.CAVE_VINES_PLANT
				|| block == net.minecraft.block.Blocks.BAMBOO_SAPLING
				|| block == net.minecraft.block.Blocks.ATTACHED_MELON_STEM
				|| block == net.minecraft.block.Blocks.ATTACHED_PUMPKIN_STEM
				|| block == net.minecraft.block.Blocks.BUBBLE_COLUMN
				|| block == net.minecraft.block.Blocks.VOID_AIR
				|| block == net.minecraft.block.Blocks.CAVE_AIR
				|| block == net.minecraft.block.Blocks.MOVING_PISTON
				|| block == net.minecraft.block.Blocks.PISTON_HEAD
				|| block == net.minecraft.block.Blocks.FIRE
				|| block == net.minecraft.block.Blocks.SOUL_FIRE) {
			return true;
		}
		if (block instanceof net.minecraft.block.FlowerPotBlock pot
				&& pot.getContent() != net.minecraft.block.Blocks.AIR) {
			return true;
		}
		return false;
	}

	/**
	 * Returns true when {@code block} is a vanilla or modded plant, flora, crop, aquatic growth,
	 * vine, coral, fluid, or surface-restricted non-full attachment item.
	 */
	public static boolean isPlantOrSurfaceRestrictedBlock(Block block) {
		if (block == null) {
			return false;
		}
		return block instanceof net.minecraft.block.PlantBlock
			|| block instanceof net.minecraft.block.AbstractPlantPartBlock
			|| block instanceof net.minecraft.block.SugarCaneBlock
			|| block instanceof net.minecraft.block.CactusBlock
			|| block instanceof net.minecraft.block.BambooBlock
			|| block instanceof net.minecraft.block.BambooShootBlock
			|| block instanceof net.minecraft.block.NetherWartBlock
			|| block instanceof net.minecraft.block.CocoaBlock
			|| block instanceof net.minecraft.block.ChorusFlowerBlock
			|| block instanceof net.minecraft.block.ChorusPlantBlock
			|| block instanceof net.minecraft.block.VineBlock
			|| block instanceof net.minecraft.block.MultifaceGrowthBlock
			|| block instanceof net.minecraft.block.CoralParentBlock
			|| block instanceof net.minecraft.block.CoralBlockBlock
			|| block instanceof net.minecraft.block.TripwireBlock
			|| block instanceof net.minecraft.block.TripwireHookBlock
			|| block instanceof net.minecraft.block.RedstoneWireBlock
			|| block instanceof net.minecraft.block.AbstractRedstoneGateBlock
			|| block instanceof net.minecraft.block.AbstractRailBlock
			|| block instanceof net.minecraft.block.TorchBlock
			|| block instanceof net.minecraft.block.LanternBlock
			|| block instanceof net.minecraft.block.PointedDripstoneBlock
			|| block instanceof net.minecraft.block.CarpetBlock
			|| block instanceof net.minecraft.block.SnowBlock
			|| block instanceof net.minecraft.block.AbstractPressurePlateBlock
			|| block instanceof net.minecraft.block.ButtonBlock
			|| block instanceof net.minecraft.block.LeverBlock
			|| block instanceof net.minecraft.block.LadderBlock
			|| block instanceof net.minecraft.block.CandleBlock
			|| block instanceof net.minecraft.block.TurtleEggBlock
			|| block instanceof net.minecraft.block.SeaPickleBlock
			|| block instanceof net.minecraft.block.FluidBlock
			|| block == net.minecraft.block.Blocks.POWDER_SNOW
			|| block instanceof net.minecraft.block.AbstractSignBlock
			|| block instanceof net.minecraft.block.AbstractBannerBlock
			|| block instanceof net.minecraft.block.CampfireBlock
			|| block instanceof net.minecraft.block.AmethystClusterBlock
			|| block instanceof net.minecraft.block.SporeBlossomBlock
			|| block instanceof net.minecraft.block.HangingRootsBlock
			|| block instanceof net.minecraft.block.FlowerPotBlock
			|| (block.asItem() != net.minecraft.item.Items.AIR && !(block.asItem() instanceof net.minecraft.item.BlockItem));
	}

	/**
	 * Returns a concise human-readable surface requirement hint for plant/surface-restricted blocks,
	 * or {@code null} when the block is a standard free-placing structural block.
	 */
	public static String describeSurfaceRequirement(Block block) {
		if (block == null) {
			return null;
		}
		if (block instanceof net.minecraft.block.CropBlock
				|| block instanceof net.minecraft.block.StemBlock
				|| block == net.minecraft.block.Blocks.TORCHFLOWER_CROP
				|| block instanceof net.minecraft.block.PitcherCropBlock) {
			return "Farmland (tilled soil)";
		}
		if (block instanceof net.minecraft.block.NetherWartBlock) {
			return "Soul Sand";
		}
		if (block instanceof net.minecraft.block.CocoaBlock) {
			return "Side of Jungle Log";
		}
		if (block instanceof net.minecraft.block.LilyPadBlock) {
			return "Top of Water / Ice";
		}
		if (block instanceof net.minecraft.block.KelpBlock
				|| block instanceof net.minecraft.block.SeagrassBlock
				|| block instanceof net.minecraft.block.TallSeagrassBlock) {
			return "Submerged in Water on soil/sand";
		}
		if (block instanceof net.minecraft.block.CoralParentBlock) {
			return "Solid surface / wall face";
		}
		if (block instanceof net.minecraft.block.SugarCaneBlock) {
			return "Sand / Dirt / Mud beside Water";
		}
		if (block instanceof net.minecraft.block.CactusBlock) {
			return "Sand (checkerboard spacing)";
		}
		if (block instanceof net.minecraft.block.BambooBlock
				|| block instanceof net.minecraft.block.BambooShootBlock) {
			return "Dirt / Grass / Sand / Gravel / Mud";
		}
		if (block instanceof net.minecraft.block.MushroomPlantBlock) {
			return "Mycelium / Podzol / shaded soil";
		}
		if (block instanceof net.minecraft.block.FungusBlock
				|| block instanceof net.minecraft.block.RootsBlock
				|| block instanceof net.minecraft.block.SproutsBlock) {
			return "Nylium / Soul Soil / Dirt";
		}
		if (block instanceof net.minecraft.block.SweetBerryBushBlock
				|| block instanceof net.minecraft.block.SaplingBlock
				|| block instanceof net.minecraft.block.FlowerBlock
				|| block instanceof net.minecraft.block.ShortPlantBlock
				|| block instanceof net.minecraft.block.TallPlantBlock
				|| block instanceof net.minecraft.block.AzaleaBlock
				|| block instanceof net.minecraft.block.FlowerbedBlock
				|| block instanceof net.minecraft.block.DeadBushBlock) {
			return block instanceof net.minecraft.block.DeadBushBlock
				? "Sand / Terracotta / Dirt / Podzol"
				: "Grass / Dirt / Podzol / Moss";
		}
		if (block instanceof net.minecraft.block.BigDripleafBlock
				|| block instanceof net.minecraft.block.SmallDripleafBlock) {
			return "Clay / Moss / Dirt / submerged soil";
		}
		if (block instanceof net.minecraft.block.VineBlock
				|| block instanceof net.minecraft.block.MultifaceGrowthBlock) {
			return "Adjacent solid wall / ceiling";
		}
		if (block instanceof net.minecraft.block.CaveVines
				|| block instanceof net.minecraft.block.WeepingVinesBlock
				|| block instanceof net.minecraft.block.SporeBlossomBlock
				|| block instanceof net.minecraft.block.HangingRootsBlock) {
			return "Solid ceiling above";
		}
		if (block instanceof net.minecraft.block.TwistingVinesBlock) {
			return "Solid ground below";
		}
		if (block instanceof net.minecraft.block.ChorusFlowerBlock
				|| block instanceof net.minecraft.block.ChorusPlantBlock) {
			return "End Stone (or Chorus stem)";
		}
		if (block instanceof net.minecraft.block.TripwireBlock) {
			return "String (air or between hooks)";
		}
		if (block instanceof net.minecraft.block.AbstractRailBlock
				|| block instanceof net.minecraft.block.RedstoneWireBlock
				|| block instanceof net.minecraft.block.AbstractRedstoneGateBlock
				|| block instanceof net.minecraft.block.CarpetBlock
				|| block instanceof net.minecraft.block.SnowBlock
				|| block instanceof net.minecraft.block.AbstractPressurePlateBlock) {
			return "Solid top block face";
		}
		if (block instanceof net.minecraft.block.TorchBlock
				|| block instanceof net.minecraft.block.LanternBlock
				|| block instanceof net.minecraft.block.ButtonBlock
				|| block instanceof net.minecraft.block.LeverBlock
				|| block instanceof net.minecraft.block.LadderBlock
				|| block instanceof net.minecraft.block.PointedDripstoneBlock
				|| block instanceof net.minecraft.block.AmethystClusterBlock) {
			return "Valid solid wall / floor / ceiling";
		}
		if (isPlantOrSurfaceRestrictedBlock(block)) {
			return "Valid matching surface (auto-filtered)";
		}
		return null;
	}

	@Override
	public int compareTo(BlueprintBlock other) {
		// 1. Primary: Bottom-up layer ordering by effective Y
		int layerComp = Integer.compare(this.getEffectiveY(), other.getEffectiveY());
		if (layerComp != 0) {
			return layerComp;
		}

		// 2. Support-dependent detail guard: structural blocks precede attached/hanging detail blocks
		// (levers, buttons, pressure plates, torches, redstone, rails, signs, hanging lanterns, etc.) on the same layer
		int hangingComp = Boolean.compare(this.isSupportDependentDetail(), other.isSupportDependentDetail());
		if (hangingComp != 0) {
			return hangingComp;
		}

		// 2.5 Fluid containment guard: solid blocks precede fluid sources on the same layer
		// Ensures basins, rims, and walls are placed before pouring water or lava
		boolean thisIsFluid = this.isFluid();
		boolean otherIsFluid = other.isFluid();
		int fluidComp = Boolean.compare(thisIsFluid, otherIsFluid);
		if (fluidComp != 0) {
			return fluidComp;
		}

		// 3. Secondary: Radial Manhattan distance from center outward
		int distComp = Integer.compare(this.getManhattanDistance(), other.getManhattanDistance());
		if (distComp != 0) {
			return distComp;
		}

		// 4. Tertiary: Coordinate tie-breakers for deterministic total ordering
		int xComp = Integer.compare(this.offset.getX(), other.offset.getX());
		if (xComp != 0) {
			return xComp;
		}

		int zComp = Integer.compare(this.offset.getZ(), other.offset.getZ());
		if (zComp != 0) {
			return zComp;
		}

		// 5. Quaternary: Actual Y coordinate (in case hanging shifted the effective Y)
		int rawYComp = Integer.compare(this.offset.getY(), other.offset.getY());
		if (rawYComp != 0) {
			return rawYComp;
		}

		// 6. Block state string comparison for complete total ordering
		String s1 = this.state != null ? this.state.toString() : "";
		String s2 = other.state != null ? other.state.toString() : "";
		return s1.compareTo(s2);
	}
}
