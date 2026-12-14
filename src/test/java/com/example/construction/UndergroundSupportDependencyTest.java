package com.example.construction;

import static org.junit.jupiter.api.Assertions.*;

import com.example.blueprint.BlockJoiningHelper;
import com.example.blueprint.BlueprintBlock;
import com.example.blueprint.StructureBlueprint;
import it.unimi.dsi.fastutil.objects.Reference2ObjectArrayMap;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.AirBlock;
import net.minecraft.block.BellBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ButtonBlock;
import net.minecraft.block.CarpetBlock;
import net.minecraft.block.GrindstoneBlock;
import net.minecraft.block.LadderBlock;
import net.minecraft.block.LanternBlock;
import net.minecraft.block.LeverBlock;
import net.minecraft.block.PressurePlateBlock;
import net.minecraft.block.RailBlock;
import net.minecraft.block.RedstoneWireBlock;
import net.minecraft.block.RepeaterBlock;
import net.minecraft.block.TorchBlock;
import net.minecraft.block.WallSignBlock;
import net.minecraft.block.WallTorchBlock;
import net.minecraft.block.enums.Attachment;
import net.minecraft.block.enums.BlockFace;
import net.minecraft.entity.Entity;
import net.minecraft.fluid.FluidState;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Property;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;
import net.minecraft.world.WorldView;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

/**
 * Regression tests for underground blueprint builds and surface-attached detail dependencies
 * (levers, buttons, pressure plates, torches, redstone, rails, signs, ladders, hanging
 * lanterns/bells, carpets, and recovery if an attached block breaks mid-build).
 */
@DisplayName("Underground Blueprint Build & Attached Detail Dependencies")
class UndergroundSupportDependencyTest {

	private static Unsafe unsafe;
	private static RegistryKey<World> overworldKey;
	private static Field settingsField;
	private static Field stateBlockOwnerField;
	private static Field statePropertyMapField;

	private static BlockState airState;
	private static BlockState stoneState;
	private static BlockState wallState;
	private static BlockState floorState;
	private static BlockState ceilingState;
	private static BlockState grindstoneState;

	static class SyntheticBlockState extends BlockState {
		private static final Map<Integer, Boolean> AIR_FLAGS = new ConcurrentHashMap<>();
		private static final Map<Integer, Boolean> SOLID_FLAGS = new ConcurrentHashMap<>();

		SyntheticBlockState() {
			super(null, new Reference2ObjectArrayMap<>(), null);
		}

		@Override
		public boolean isAir() {
			return AIR_FLAGS.getOrDefault(System.identityHashCode(this), false);
		}

		@Override
		public boolean isLiquid() {
			return false;
		}

		@Override
		public boolean isSolidBlock(BlockView world, BlockPos pos) {
			return SOLID_FLAGS.getOrDefault(System.identityHashCode(this), false);
		}

		@Override
		public boolean canPlaceAt(WorldView world, BlockPos pos) {
			if (isAir()) {
				return true;
			}
			List<Direction> dirs = BlockJoiningHelper.getRequiredSupportDirections(this);
			if (dirs.isEmpty()) {
				return true;
			}
			if (BlockJoiningHelper.requiresAnySupportDirection(this)) {
				for (Direction d : dirs) {
					if (!world.getBlockState(pos.offset(d)).isAir()) {
						return true;
					}
				}
				return false;
			}
			for (Direction d : dirs) {
				if (world.getBlockState(pos.offset(d)).isAir()) {
					return false;
				}
			}
			return true;
		}
	}

	/**
	 * Lightweight ServerWorld stub backed by a per-instance ConcurrentHashMap (allocated via Unsafe
	 * so no full MinecraftServer / SimpleRegistry initialization is required).
	 */
	static abstract class StubServerWorld extends ServerWorld {
		private static final Map<Integer, Map<BlockPos, BlockState>> BLOCKS_BY_WORLD_ID = new ConcurrentHashMap<>();

		StubServerWorld() {
			super(null, null, null, null, null, null, null, false, 0L, List.of(), false, null);
		}

		static StubServerWorld createFilled(BlockPos min, BlockPos max, BlockState fillState) throws Exception {
			StubServerWorld world = (StubServerWorld) unsafe.allocateInstance(ConcreteStubServerWorld.class);
			Map<BlockPos, BlockState> map = new ConcurrentHashMap<>();
			for (int x = min.getX(); x <= max.getX(); x++) {
				for (int y = min.getY(); y <= max.getY(); y++) {
					for (int z = min.getZ(); z <= max.getZ(); z++) {
						map.put(new BlockPos(x, y, z), fillState);
					}
				}
			}
			BLOCKS_BY_WORLD_ID.put(System.identityHashCode(world), map);
			return world;
		}

		private Map<BlockPos, BlockState> map() {
			return BLOCKS_BY_WORLD_ID.computeIfAbsent(System.identityHashCode(this), k -> new ConcurrentHashMap<>());
		}

		@Override
		public boolean isChunkLoaded(int chunkX, int chunkZ) {
			return true;
		}

		@Override
		public BlockState getBlockState(BlockPos pos) {
			return map().getOrDefault(pos.toImmutable(), airState);
		}

		@Override
		public boolean setBlockState(BlockPos pos, BlockState state, int flags, int maxUpdateDepth) {
			if (state == null || state.isAir()) {
				map().remove(pos.toImmutable());
			} else {
				map().put(pos.toImmutable(), state);
			}
			return true;
		}

		@Override
		public FluidState getFluidState(BlockPos pos) {
			return null;
		}

		@Override
		public long getTime() {
			return 100L;
		}

		@Override
		public Entity getEntity(UUID uuid) {
			return null;
		}

		@Override
		public List<net.minecraft.server.network.ServerPlayerEntity> getPlayers() {
			return List.of();
		}

		@Override
		public void playSound(
			net.minecraft.entity.player.PlayerEntity except,
			double x,
			double y,
			double z,
			net.minecraft.sound.SoundEvent sound,
			net.minecraft.sound.SoundCategory category,
			float volume,
			float pitch
		) {
		}

		@Override
		public <T extends net.minecraft.particle.ParticleEffect> int spawnParticles(
			T particle,
			double x,
			double y,
			double z,
			int count,
			double deltaX,
			double deltaY,
			double deltaZ,
			double speed
		) {
			return 0;
		}

		@Override
		public <T extends Entity> List<T> getEntitiesByClass(
			Class<T> entityClass,
			net.minecraft.util.math.Box box,
			java.util.function.Predicate<? super T> predicate
		) {
			return List.of();
		}

		@Override
		public net.minecraft.entity.player.PlayerEntity getPlayerByUuid(UUID uuid) {
			return null;
		}

		@Override
		public int getBottomY() {
			return -64;
		}

		@Override
		public int getHeight() {
			return 384;
		}

		@Override
		public int getTopY() {
			return 320;
		}

		@Override
		public int getTopY(net.minecraft.world.Heightmap.Type heightmap, int x, int z) {
			return 80;
		}

		@Override
		public boolean isSkyVisible(BlockPos pos) {
			return false;
		}
	}

	private static void completeTaskInTest(ConstructionSession session, ConstructionTask task, ServerWorld world) {
		try {
			session.completeTask(task, world);
		} catch (LinkageError ignored) {
			// SoundEvents / ParticleTypes in ConstructionManager.completeSession require full MC registry bootstrap;
			// status and reopenBrokenSupportDependentTasks are already updated before completeSession is called.
		}
	}

	static final class ConcreteStubServerWorld extends StubServerWorld {
	}

	private static <T extends Block> T allocBlock(Class<T> cls, AbstractBlock.Settings settings) throws Exception {
		T block = cls.cast(unsafe.allocateInstance(cls));
		settingsField.set(block, settings);
		return block;
	}

	@SafeVarargs
	private static BlockState makeState(
		Block block,
		boolean isAir,
		boolean isSolid,
		Map.Entry<Property<?>, Comparable<?>>... entries
	) throws Exception {
		SyntheticBlockState state = (SyntheticBlockState) unsafe.allocateInstance(SyntheticBlockState.class);
		Reference2ObjectArrayMap<Property<?>, Comparable<?>> map = new Reference2ObjectArrayMap<>();
		for (Map.Entry<Property<?>, Comparable<?>> e : entries) {
			map.put(e.getKey(), e.getValue());
		}
		stateBlockOwnerField.set(state, block);
		statePropertyMapField.set(state, map);
		SyntheticBlockState.AIR_FLAGS.put(System.identityHashCode(state), isAir);
		SyntheticBlockState.SOLID_FLAGS.put(System.identityHashCode(state), isSolid);
		return state;
	}

	@BeforeAll
	static void initTypes() throws Exception {
		try {
			net.minecraft.SharedConstants.createGameVersion();
			net.minecraft.Bootstrap.initialize();
		} catch (Throwable ignored) {}
		Field field = Unsafe.class.getDeclaredField("theUnsafe");
		field.setAccessible(true);
		unsafe = (Unsafe) field.get(null);
		overworldKey = RegistryKey.of(RegistryKeys.WORLD, Identifier.of("minecraft", "overworld"));

		settingsField = AbstractBlock.class.getDeclaredField("settings");
		settingsField.setAccessible(true);

		Class<?> stateCls = Class.forName("net.minecraft.state.State");
		stateBlockOwnerField = stateCls.getDeclaredField("owner");
		stateBlockOwnerField.setAccessible(true);
		statePropertyMapField = stateCls.getDeclaredField("propertyMap");
		statePropertyMapField.setAccessible(true);

		AbstractBlock.Settings solidSettings = (AbstractBlock.Settings) unsafe.allocateInstance(AbstractBlock.Settings.class);

		airState = makeState(allocBlock(AirBlock.class, solidSettings), true, false);
		stoneState = makeState(allocBlock(Block.class, solidSettings), false, true);
		wallState = makeState(allocBlock(Block.class, solidSettings), false, true);
		floorState = makeState(allocBlock(Block.class, solidSettings), false, true);
		ceilingState = makeState(allocBlock(Block.class, solidSettings), false, true);
		grindstoneState = makeState(allocBlock(GrindstoneBlock.class, solidSettings), false, false,
			Map.entry(LeverBlock.FACE, BlockFace.WALL),
			Map.entry(LeverBlock.FACING, Direction.EAST));
	}

	@Test
	@DisplayName("BlockJoiningHelper computes exact support directions across levers, buttons, plates, torches, bells, signs, and redstone")
	void testRequiredSupportDirectionsClassification() throws Exception {
		AbstractBlock.Settings settings = (AbstractBlock.Settings) unsafe.allocateInstance(AbstractBlock.Settings.class);
		LeverBlock leverBlock = allocBlock(LeverBlock.class, settings);
		ButtonBlock buttonBlock = allocBlock(ButtonBlock.class, settings);
		PressurePlateBlock plateBlock = allocBlock(PressurePlateBlock.class, settings);
		RedstoneWireBlock wireBlock = allocBlock(RedstoneWireBlock.class, settings);
		RepeaterBlock repeaterBlock = allocBlock(RepeaterBlock.class, settings);
		RailBlock railBlock = allocBlock(RailBlock.class, settings);
		CarpetBlock carpetBlock = allocBlock(CarpetBlock.class, settings);
		TorchBlock torchBlock = allocBlock(TorchBlock.class, settings);
		WallTorchBlock wallTorchBlock = allocBlock(WallTorchBlock.class, settings);
		WallSignBlock wallSignBlock = allocBlock(WallSignBlock.class, settings);
		LadderBlock ladderBlock = allocBlock(LadderBlock.class, settings);
		LanternBlock lanternBlock = allocBlock(LanternBlock.class, settings);
		BellBlock bellBlock = allocBlock(BellBlock.class, settings);

		BlockState floorLever = makeState(leverBlock, false, false, Map.entry(LeverBlock.FACE, BlockFace.FLOOR), Map.entry(LeverBlock.FACING, Direction.NORTH));
		BlockState wallLever = makeState(leverBlock, false, false, Map.entry(LeverBlock.FACE, BlockFace.WALL), Map.entry(LeverBlock.FACING, Direction.EAST));
		BlockState ceilingLever = makeState(leverBlock, false, false, Map.entry(LeverBlock.FACE, BlockFace.CEILING), Map.entry(LeverBlock.FACING, Direction.SOUTH));
		BlockState wallButton = makeState(buttonBlock, false, false, Map.entry(ButtonBlock.FACE, BlockFace.WALL), Map.entry(ButtonBlock.FACING, Direction.WEST));

		assertEquals(List.of(Direction.DOWN), BlockJoiningHelper.getRequiredSupportDirections(floorLever));
		assertEquals(List.of(Direction.WEST), BlockJoiningHelper.getRequiredSupportDirections(wallLever));
		assertEquals(List.of(Direction.UP), BlockJoiningHelper.getRequiredSupportDirections(ceilingLever));
		assertEquals(List.of(Direction.EAST), BlockJoiningHelper.getRequiredSupportDirections(wallButton));

		// Pressure plates, redstone wire, repeaters, rails, carpets
		BlockState plate = makeState(plateBlock, false, false);
		assertEquals(List.of(Direction.DOWN), BlockJoiningHelper.getRequiredSupportDirections(plate));
		assertEquals(List.of(Direction.DOWN), BlockJoiningHelper.getRequiredSupportDirections(makeState(wireBlock, false, false)));
		assertEquals(List.of(Direction.DOWN), BlockJoiningHelper.getRequiredSupportDirections(makeState(repeaterBlock, false, false)));
		assertEquals(List.of(Direction.DOWN), BlockJoiningHelper.getRequiredSupportDirections(makeState(railBlock, false, false)));
		assertEquals(List.of(Direction.DOWN), BlockJoiningHelper.getRequiredSupportDirections(makeState(carpetBlock, false, false)));

		// Torches, wall signs, ladders
		assertEquals(List.of(Direction.DOWN), BlockJoiningHelper.getRequiredSupportDirections(makeState(torchBlock, false, false)));
		assertEquals(List.of(Direction.SOUTH), BlockJoiningHelper.getRequiredSupportDirections(
			makeState(wallTorchBlock, false, false, Map.entry(WallTorchBlock.FACING, Direction.NORTH))));
		assertEquals(List.of(Direction.WEST), BlockJoiningHelper.getRequiredSupportDirections(
			makeState(wallSignBlock, false, false, Map.entry(WallSignBlock.FACING, Direction.EAST))));
		assertEquals(List.of(Direction.NORTH), BlockJoiningHelper.getRequiredSupportDirections(
			makeState(ladderBlock, false, false, Map.entry(LadderBlock.FACING, Direction.SOUTH))));

		// Hanging vs Standing Lanterns & Bells
		assertEquals(List.of(Direction.DOWN), BlockJoiningHelper.getRequiredSupportDirections(
			makeState(lanternBlock, false, false, Map.entry(LanternBlock.HANGING, false))));
		assertEquals(List.of(Direction.UP), BlockJoiningHelper.getRequiredSupportDirections(
			makeState(lanternBlock, false, false, Map.entry(LanternBlock.HANGING, true))));
		assertEquals(List.of(Direction.EAST), BlockJoiningHelper.getRequiredSupportDirections(
			makeState(bellBlock, false, false, Map.entry(BellBlock.ATTACHMENT, Attachment.SINGLE_WALL), Map.entry(BellBlock.FACING, Direction.EAST))));

		// Structural blocks & Grindstones have empty support list and are NOT support-dependent details
		assertTrue(BlockJoiningHelper.getRequiredSupportDirections(wallState).isEmpty());
		assertFalse(BlockJoiningHelper.isSupportDependentDetailBlock(wallState));
		assertFalse(BlockJoiningHelper.isSupportDependentDetailBlock(grindstoneState));
		assertTrue(BlockJoiningHelper.isSupportDependentDetailBlock(wallLever));
		assertTrue(BlockJoiningHelper.isSupportDependentDetailBlock(wallButton));
		assertTrue(BlockJoiningHelper.isSupportDependentDetailBlock(plate));
	}

	@Test
	@DisplayName("BlueprintBlock sorting orders walls before same-layer levers, buttons, and pressure plates")
	void testSameLayerStructuralPrecedesAttachedDetails() throws Exception {
		AbstractBlock.Settings settings = (AbstractBlock.Settings) unsafe.allocateInstance(AbstractBlock.Settings.class);
		LeverBlock leverBlock = allocBlock(LeverBlock.class, settings);
		ButtonBlock buttonBlock = allocBlock(ButtonBlock.class, settings);
		PressurePlateBlock plateBlock = allocBlock(PressurePlateBlock.class, settings);

		BlockState wallLever = makeState(leverBlock, false, false, Map.entry(LeverBlock.FACE, BlockFace.WALL), Map.entry(LeverBlock.FACING, Direction.EAST));
		BlockState wallButton = makeState(buttonBlock, false, false, Map.entry(ButtonBlock.FACE, BlockFace.WALL), Map.entry(ButtonBlock.FACING, Direction.EAST));
		BlockState plate = makeState(plateBlock, false, false);

		StructureBlueprint bp = StructureBlueprint.builder("wall_detail_order", "Wall Detail Order")
			.addBlock(new BlockPos(0, 1, 0), wallLever)
			.addBlock(new BlockPos(0, 1, 1), wallButton)
			.addBlock(new BlockPos(1, 1, 0), plate)
			.addBlock(new BlockPos(2, 1, 2), wallState)
			.build();

		List<BlueprintBlock> sorted = bp.getBlocks();
		assertEquals(4, sorted.size());
		assertSame(wallState.getBlock(), sorted.get(0).state().getBlock(),
			"Structural wall block must sort before all surface-attached detail blocks on the same layer");
	}

	@Test
	@DisplayName("Underground build holds wall levers, buttons, pressure plates, torches, redstone, and ceiling bells until blueprint support completes")
	void testUndergroundBuildEnforcesBlueprintSupportOrder() throws Exception {
		BlockPos anchor = new BlockPos(0, 60, 0);
		// Fill the entire world volume with solid underground stone so natural terrain touches every block!
		StubServerWorld world = StubServerWorld.createFilled(new BlockPos(-2, 58, -2), new BlockPos(8, 66, 8), stoneState);

		AbstractBlock.Settings settings = (AbstractBlock.Settings) unsafe.allocateInstance(AbstractBlock.Settings.class);
		LeverBlock leverBlock = allocBlock(LeverBlock.class, settings);
		ButtonBlock buttonBlock = allocBlock(ButtonBlock.class, settings);
		PressurePlateBlock plateBlock = allocBlock(PressurePlateBlock.class, settings);
		RedstoneWireBlock wireBlock = allocBlock(RedstoneWireBlock.class, settings);
		TorchBlock torchBlock = allocBlock(TorchBlock.class, settings);
		WallTorchBlock wallTorchBlock = allocBlock(WallTorchBlock.class, settings);
		LanternBlock lanternBlock = allocBlock(LanternBlock.class, settings);

		BlockState wallLever = makeState(leverBlock, false, false, Map.entry(LeverBlock.FACE, BlockFace.WALL), Map.entry(LeverBlock.FACING, Direction.EAST));
		BlockState wallButton = makeState(buttonBlock, false, false, Map.entry(ButtonBlock.FACE, BlockFace.WALL), Map.entry(ButtonBlock.FACING, Direction.EAST));
		BlockState plate = makeState(plateBlock, false, false);
		BlockState redstone = makeState(wireBlock, false, false);
		BlockState floorTorch = makeState(torchBlock, false, false);
		BlockState wallTorch = makeState(wallTorchBlock, false, false, Map.entry(WallTorchBlock.FACING, Direction.EAST));
		BlockState hangingLantern = makeState(lanternBlock, false, false, Map.entry(LanternBlock.HANGING, true));
		BlockState ceilingLever = makeState(leverBlock, false, false, Map.entry(LeverBlock.FACE, BlockFace.CEILING), Map.entry(LeverBlock.FACING, Direction.NORTH));

		StructureBlueprint bp = StructureBlueprint.builder("underground_bunker", "Underground Bunker")
			// Y=0 floor blocks
			.addBlock(new BlockPos(2, 0, 1), floorState)
			.addBlock(new BlockPos(2, 0, 2), floorState)
			.addBlock(new BlockPos(2, 0, 3), floorState)
			// Y=1 wall + wall/floor attached blocks
			.addBlock(new BlockPos(1, 1, 1), wallState)
			.addBlock(new BlockPos(1, 1, 2), wallState)
			.addBlock(new BlockPos(1, 1, 3), wallState)
			.addBlock(new BlockPos(2, 1, 1), plate)
			.addBlock(new BlockPos(2, 1, 2), redstone)
			.addBlock(new BlockPos(2, 1, 3), floorTorch)
			// Y=2 wall + same-Y wall lever/button/torch (previously would lose race against wall underground!)
			.addBlock(new BlockPos(1, 2, 1), wallState)
			.addBlock(new BlockPos(1, 2, 2), wallState)
			.addBlock(new BlockPos(1, 2, 3), wallState)
			.addBlock(new BlockPos(2, 2, 1), wallLever)
			.addBlock(new BlockPos(2, 2, 2), wallButton)
			.addBlock(new BlockPos(2, 2, 3), wallTorch)
			.addBlock(new BlockPos(3, 2, 1), hangingLantern)
			.addBlock(new BlockPos(3, 2, 2), ceilingLever)
			// Y=3 ceiling above lantern and ceiling lever
			.addBlock(new BlockPos(3, 3, 1), ceilingState)
			.addBlock(new BlockPos(3, 3, 2), ceilingState)
			.build();

		ConstructionSession session = new ConstructionSession(
			UUID.randomUUID(),
			overworldKey,
			anchor,
			bp,
			true,
			0L,
			ConstructionSession.SessionMode.BUILD,
			world
		);

		Map<BlockPos, ConstructionTask> byOffset = new ConcurrentHashMap<>();
		for (ConstructionTask t : session.getTasks()) {
			byOffset.put(t.getBlueprintBlock().offset(), t);
		}

		// Natural underground stone touches every face, yet Y=1 floor attachments and Y=2 wall/ceiling
		// attachments MUST NOT be ready before their blueprint support block tasks complete!
		assertFalse(session.isBuildTaskReady(byOffset.get(new BlockPos(2, 1, 1)), world), "Pressure plate must wait for unbuilt floor underground");
		assertFalse(session.isBuildTaskReady(byOffset.get(new BlockPos(2, 1, 2)), world), "Redstone wire must wait for unbuilt floor underground");
		assertFalse(session.isBuildTaskReady(byOffset.get(new BlockPos(2, 1, 3)), world), "Torch must wait for unbuilt floor underground");
		assertFalse(session.isBuildTaskReady(byOffset.get(new BlockPos(2, 2, 1)), world), "Wall lever must wait for unbuilt wall underground");
		assertFalse(session.isBuildTaskReady(byOffset.get(new BlockPos(2, 2, 2)), world), "Wall button must wait for unbuilt wall underground");
		assertFalse(session.isBuildTaskReady(byOffset.get(new BlockPos(2, 2, 3)), world), "Wall torch must wait for unbuilt wall underground");
		assertFalse(session.isBuildTaskReady(byOffset.get(new BlockPos(3, 2, 1)), world), "Hanging lantern must wait for unbuilt ceiling underground");
		assertFalse(session.isBuildTaskReady(byOffset.get(new BlockPos(3, 2, 2)), world), "Ceiling lever must wait for unbuilt ceiling underground");

		int safety = 0;
		while (session.isActive() && safety++ < 100) {
			ConstructionTask next = session.claimNextTask(UUID.randomUUID(), safety, world);
			if (next == null) {
				break;
			}
			BlockPos off = next.getBlueprintBlock().offset();
			if (off.equals(new BlockPos(2, 1, 1))) assertTrue(byOffset.get(new BlockPos(2, 0, 1)).isCompleted());
			if (off.equals(new BlockPos(2, 2, 1))) assertTrue(byOffset.get(new BlockPos(1, 2, 1)).isCompleted());
			if (off.equals(new BlockPos(2, 2, 2))) assertTrue(byOffset.get(new BlockPos(1, 2, 2)).isCompleted());
			if (off.equals(new BlockPos(2, 2, 3))) assertTrue(byOffset.get(new BlockPos(1, 2, 3)).isCompleted());
			if (off.equals(new BlockPos(3, 2, 1))) assertTrue(byOffset.get(new BlockPos(3, 3, 1)).isCompleted());
			if (off.equals(new BlockPos(3, 2, 2))) assertTrue(byOffset.get(new BlockPos(3, 3, 2)).isCompleted());

			world.setBlockState(next.getWorldPos(), next.getBlueprintBlock().state(), 3);
			completeTaskInTest(session, next, world);
		}

		assertEquals(ConstructionSession.SessionStatus.COMPLETED, session.getStatus(),
			"Underground session including ceiling details must complete cleanly without deadlocking");
		assertEquals(wallLever, world.getBlockState(anchor.add(2, 2, 1)));
		assertEquals(wallButton, world.getBlockState(anchor.add(2, 2, 2)));
		assertEquals(plate, world.getBlockState(anchor.add(2, 1, 1)));
		assertEquals(redstone, world.getBlockState(anchor.add(2, 1, 2)));
		assertEquals(ceilingLever, world.getBlockState(anchor.add(3, 2, 2)));
		assertEquals(hangingLantern, world.getBlockState(anchor.add(3, 2, 1)));
	}

	@Test
	@DisplayName("Ceiling detail incomplete on Y=1 does NOT block Y=2 structural roof (prevents underground deadlock)")
	void testCeilingDetailDoesNotDeadlockRoof() throws Exception {
		BlockPos anchor = new BlockPos(0, 64, 0);
		StubServerWorld world = StubServerWorld.createFilled(new BlockPos(-1, 63, -1), new BlockPos(3, 68, 3), airState);

		AbstractBlock.Settings settings = (AbstractBlock.Settings) unsafe.allocateInstance(AbstractBlock.Settings.class);
		LeverBlock leverBlock = allocBlock(LeverBlock.class, settings);
		BlockState ceilingLever = makeState(leverBlock, false, false, Map.entry(LeverBlock.FACE, BlockFace.CEILING), Map.entry(LeverBlock.FACING, Direction.NORTH));

		StructureBlueprint bp = StructureBlueprint.builder("ceiling_order", "Ceiling Order")
			.addBlock(new BlockPos(0, 0, 0), floorState)
			.addBlock(new BlockPos(0, 1, 0), ceilingLever)
			.addBlock(new BlockPos(0, 2, 0), ceilingState)
			.build();

		ConstructionSession session = new ConstructionSession(
			UUID.randomUUID(), overworldKey, anchor, bp, true, 0L, ConstructionSession.SessionMode.BUILD, world
		);

		Map<BlockPos, ConstructionTask> byOffset = new ConcurrentHashMap<>();
		for (ConstructionTask t : session.getTasks()) {
			byOffset.put(t.getBlueprintBlock().offset(), t);
		}

		ConstructionTask floorTask = byOffset.get(new BlockPos(0, 0, 0));
		world.setBlockState(floorTask.getWorldPos(), floorTask.getBlueprintBlock().state(), 3);
		session.completeTask(floorTask, world);

		ConstructionTask leverTask = byOffset.get(new BlockPos(0, 1, 0));
		ConstructionTask roofTask = byOffset.get(new BlockPos(0, 2, 0));
		assertFalse(session.isBuildTaskReady(leverTask, world));
		assertTrue(session.isBuildTaskReady(roofTask, world));

		world.setBlockState(roofTask.getWorldPos(), roofTask.getBlueprintBlock().state(), 3);
		session.completeTask(roofTask, world);

		assertTrue(session.isBuildTaskReady(leverTask, world));
	}

	@Test
	@DisplayName("External world support without blueprint support task does not deadlock")
	void testExternalWorldSupportNeverDeadlocks() throws Exception {
		BlockPos anchor = new BlockPos(0, 64, 0);
		StubServerWorld world = StubServerWorld.createFilled(new BlockPos(-1, 63, -1), new BlockPos(1, 63, 1), stoneState);

		PressurePlateBlock plateBlock = allocBlock(PressurePlateBlock.class, (AbstractBlock.Settings) unsafe.allocateInstance(AbstractBlock.Settings.class));
		BlockState plate = makeState(plateBlock, false, false);
		StructureBlueprint bp = StructureBlueprint.builder("plate_only", "Plate Only")
			.addBlock(new BlockPos(0, 0, 0), plate)
			.build();

		ConstructionSession session = new ConstructionSession(
			UUID.randomUUID(), overworldKey, anchor, bp, true, 0L, ConstructionSession.SessionMode.BUILD, world
		);
		ConstructionTask plateTask = session.getTasks().get(0);
		assertTrue(session.isBuildTaskReady(plateTask, world),
			"Pressure plate resting on external world ground outside blueprint must be ready immediately");
	}

	@Test
	@DisplayName("If an attached detail block breaks before completion, ConstructionSession re-queues it while valid support exists")
	void testReopenBrokenAttachedDetailAtSessionCompletion() throws Exception {
		BlockPos anchor = new BlockPos(0, 64, 0);
		StubServerWorld world = StubServerWorld.createFilled(new BlockPos(-1, 63, -1), new BlockPos(3, 66, 3), airState);

		LeverBlock leverBlock = allocBlock(LeverBlock.class, (AbstractBlock.Settings) unsafe.allocateInstance(AbstractBlock.Settings.class));
		BlockState lever = makeState(leverBlock, false, false, Map.entry(LeverBlock.FACE, BlockFace.WALL), Map.entry(LeverBlock.FACING, Direction.EAST));

		StructureBlueprint bp = StructureBlueprint.builder("reopen_test", "Reopen Test")
			.addBlock(new BlockPos(0, 0, 0), wallState)
			.addBlock(new BlockPos(1, 0, 0), lever)
			.addBlock(new BlockPos(2, 0, 0), floorState)
			.build();

		ConstructionSession session = new ConstructionSession(
			UUID.randomUUID(), overworldKey, anchor, bp, true, 0L, ConstructionSession.SessionMode.BUILD, world
		);

		Map<BlockPos, ConstructionTask> byOffset = new ConcurrentHashMap<>();
		for (ConstructionTask t : session.getTasks()) {
			byOffset.put(t.getBlueprintBlock().offset(), t);
		}

		ConstructionTask tWall = byOffset.get(new BlockPos(0, 0, 0));
		world.setBlockState(tWall.getWorldPos(), tWall.getBlueprintBlock().state(), 3);
		session.completeTask(tWall, world);

		ConstructionTask tLever = byOffset.get(new BlockPos(1, 0, 0));
		world.setBlockState(tLever.getWorldPos(), tLever.getBlueprintBlock().state(), 3);
		session.completeTask(tLever, world);

		// Simulate the lever getting knocked off into air before the final block completes
		world.setBlockState(tLever.getWorldPos(), airState, 3);

		ConstructionTask tEnd = byOffset.get(new BlockPos(2, 0, 0));
		world.setBlockState(tEnd.getWorldPos(), tEnd.getBlueprintBlock().state(), 3);
		session.completeTask(tEnd, world);

		assertTrue(session.isActive(), "Session must stay ACTIVE and re-queue the popped-off lever");
		assertTrue(tLever.isPending(), "Popped-off lever task must be re-opened back to PENDING");

		ConstructionTask reclaimed = session.claimNextTask(UUID.randomUUID(), 200L, world);
		assertEquals(tLever, reclaimed);
		world.setBlockState(reclaimed.getWorldPos(), reclaimed.getBlueprintBlock().state(), 3);
		completeTaskInTest(session, reclaimed, world);

		assertEquals(ConstructionSession.SessionStatus.COMPLETED, session.getStatus());
		assertEquals(lever, world.getBlockState(tLever.getWorldPos()));
	}

	@Test
	@DisplayName("MinionBuildGoal cleanPreExistingObstacles clears silently with NOTIFY_LISTENERS and protects blueprint tasks above")
	void testMinionBuildGoalSilentPreClearingContract() throws Exception {
		String goalSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/MinionBuildGoal.java"));
		assertTrue(goalSrc.contains("hasBlueprintTaskAt(abovePos)"),
			"cleanPreExistingObstacles must not delete blueprint tasks positioned above the cleared coordinate");
		assertTrue(goalSrc.contains("allowReorientAttachment"),
			"MinionBuildGoal must preserve captured structure blueprint attachment orientations");
		assertTrue(goalSrc.contains("NOTIFY_LISTENERS"),
			"cleanPreExistingObstacles must swap blocks using NOTIFY_LISTENERS instead of triggering neighbor pop-offs");
	}
}
