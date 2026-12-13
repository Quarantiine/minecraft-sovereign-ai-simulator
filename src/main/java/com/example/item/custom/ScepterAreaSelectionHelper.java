package com.example.item.custom;

import static com.example.item.custom.CommandScepterItem.*;

import com.example.component.BuildingMode;
import com.example.component.ModDataComponents;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * Manages corner selection state, debouncing, and click/reset handlers for
 * Design, Mine Area, and Build Area modes on the Command Scepter.
 */
public final class ScepterAreaSelectionHelper {

	private static volatile long lastDesignClickTimestamp = 0L;
	private static volatile long lastMineClickTimestamp = 0L;
	static volatile long lastBuildClickTimestamp = 0L;

	private ScepterAreaSelectionHelper() {}

	/**
	 * Resolves the active DESIGN mode corner 1 (Pos1) stored on the scepter stack.
	 *
	 * @param stack The scepter ItemStack.
	 * @return The first corner BlockPos, or null if unassigned.
	 */
	public static BlockPos getDesignPos1(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return null;
		return stack.get(ModDataComponents.DESIGN_POS1);
	}

	/**
	 * Sets or clears the active DESIGN mode corner 1 (Pos1) on the scepter stack.
	 *
	 * @param stack The scepter ItemStack.
	 * @param pos   The corner position to assign, or null to clear.
	 */
	public static void setDesignPos1(ItemStack stack, BlockPos pos) {
		if (stack == null || stack.isEmpty()) return;
		if (pos == null) {
			stack.remove(ModDataComponents.DESIGN_POS1);
		} else {
			stack.set(ModDataComponents.DESIGN_POS1, pos.toImmutable());
		}
	}

	/**
	 * Resolves the active DESIGN mode corner 2 (Pos2) stored on the scepter stack.
	 *
	 * @param stack The scepter ItemStack.
	 * @return The second corner BlockPos, or null if unassigned.
	 */
	public static BlockPos getDesignPos2(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return null;
		return stack.get(ModDataComponents.DESIGN_POS2);
	}

	/**
	 * Sets or clears the active DESIGN mode corner 2 (Pos2) on the scepter stack.
	 *
	 * @param stack The scepter ItemStack.
	 * @param pos   The corner position to assign, or null to clear.
	 */
	public static void setDesignPos2(ItemStack stack, BlockPos pos) {
		if (stack == null || stack.isEmpty()) return;
		if (pos == null) {
			stack.remove(ModDataComponents.DESIGN_POS2);
		} else {
			stack.set(ModDataComponents.DESIGN_POS2, pos.toImmutable());
		}
	}

	/**
	 * Sets both DESIGN mode corners on the scepter stack.
	 *
	 * @param stack The scepter ItemStack.
	 * @param p1    The first corner BlockPos, or null to clear.
	 * @param p2    The second corner BlockPos, or null to clear.
	 */
	public static void setDesignCorners(ItemStack stack, BlockPos p1, BlockPos p2) {
		setDesignPos1(stack, p1);
		setDesignPos2(stack, p2);
	}

	/**
	 * Clears both DESIGN mode corners on the scepter stack.
	 *
	 * @param stack The scepter ItemStack.
	 */
	public static void clearDesignCorners(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return;
		stack.remove(ModDataComponents.DESIGN_POS1);
		stack.remove(ModDataComponents.DESIGN_POS2);
	}

	/**
	 * Checks if both Pos1 and Pos2 are selected on the scepter.
	 *
	 * @param stack The scepter ItemStack.
	 * @return true if both corner coordinates are non-null.
	 */
	public static boolean hasCompleteDesignSelection(ItemStack stack) {
		return getDesignPos1(stack) != null && getDesignPos2(stack) != null;
	}

	/**
	 * Handles selecting Corner 1 (Pos1) in DESIGN mode.
	 * Updates the data component, plays resonant chime SFX, spawns particle cues, and sends actionbar feedback.
	 *
	 * @param player The commanding player.
	 * @param world  The world instance.
	 * @param stack  The scepter ItemStack.
	 * @param pos    The selected corner position.
	 */
	public static void handleDesignPos1(PlayerEntity player, World world, ItemStack stack, BlockPos pos) {
		if (stack == null || stack.isEmpty() || pos == null) return;
		setDesignPos1(stack, pos);

		// Audio feedback
		world.playSound(
			null,
			pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D,
			SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME,
			SoundCategory.PLAYERS,
			1.2F,
			1.4F
		);
		if (player != null) {
			world.playSound(
				null,
				player.getX(), player.getY(), player.getZ(),
				SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(),
				SoundCategory.PLAYERS,
				0.8F,
				1.4F
			);
		}

		// Corner 1 particles: AMETHYST / END_ROD / ENCHANT column
		if (world instanceof ServerWorld serverWorld) {
			double cx = pos.getX() + 0.5D;
			double cy = pos.getY() + 0.5D;
			double cz = pos.getZ() + 0.5D;
			serverWorld.spawnParticles(ParticleTypes.END_ROD, cx, cy + 0.3D, cz, 6, 0.15D, 0.25D, 0.15D, 0.02D);
			serverWorld.spawnParticles(ParticleTypes.ENCHANT, cx, cy + 0.5D, cz, 12, 0.25D, 0.35D, 0.25D, 0.1D);
		} else if (world.isClient()) {
			double cx = pos.getX() + 0.5D;
			double cy = pos.getY() + 0.5D;
			double cz = pos.getZ() + 0.5D;
			for (int i = 0; i < 6; i++) {
				world.addParticle(ParticleTypes.END_ROD, cx, cy + 0.3D, cz, 0.0D, 0.02D, 0.0D);
				world.addParticle(ParticleTypes.ENCHANT, cx, cy + 0.5D, cz, 0.0D, 0.05D, 0.0D);
			}
		}

		// Actionbar feedback with dimensions if Pos2 is present
		if (player != null) {
			BlockPos pos2 = getDesignPos2(stack);
			if (pos2 != null) {
				int sx = Math.abs(pos.getX() - pos2.getX()) + 1;
				int sy = Math.abs(pos.getY() - pos2.getY()) + 1;
				int sz = Math.abs(pos.getZ() - pos2.getZ()) + 1;
				int volume = sx * sy * sz;
				player.sendMessage(
					Text.literal("§d✦ Pos1 (Corner 1) Set: §f[" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + "] §8(§e" + sx + "x" + sy + "x" + sz + " §7" + volume + "b§8) §a[" + ScepterKeybindLabels.get().useFull() + " to Capture]§r"),
					true
				);
			} else {
				player.sendMessage(
					Text.literal("§d✦ Pos1 (Corner 1) Set: §f[" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + "] §7(" + ScepterKeybindLabels.get().attackFull() + " next block for Pos2)§r"),
					true
				);
			}
		}
	}

	/**
	 * Checks whether the DESIGN mode click is currently debounced.
	 */
	public static boolean isDesignClickDebounced() {
		return System.currentTimeMillis() - lastDesignClickTimestamp < DESIGN_CLICK_DEBOUNCE_MS;
	}

	/**
	 * Records a design click timestamp to enforce debounce against held attack key repeats.
	 */
	public static void recordDesignClick() {
		lastDesignClickTimestamp = System.currentTimeMillis();
	}

	/**
	 * Resets debounce timestamp (primarily for tests).
	 */
	public static void resetDesignClickDebounce() {
		lastDesignClickTimestamp = 0L;
	}

	/**
	 * Sequentially handles selecting corners (Pos1 -> Pos2 -> restart) in DESIGN mode with a left-click.
	 * If sneaking, resets both corners and prepares for Pos1.
	 *
	 * @param player     The commanding player.
	 * @param world      The world instance.
	 * @param stack      The scepter ItemStack.
	 * @param pos        The selected corner position.
	 * @param isSneaking True if Cmd/Ctrl + Left-Click reset modifier is held.
	 * @return 1 if Pos1 was set, 2 if Pos2 was set, 0 if reset or null.
	 */
	public static int handleDesignClick(PlayerEntity player, World world, ItemStack stack, BlockPos pos, boolean isSneaking) {
		if (stack == null || stack.isEmpty()) return 0;
		if (isSneaking) {
			handleDesignReset(player, world, stack);
			return 0;
		}
		if (pos == null) return 0;

		long now = System.currentTimeMillis();
		if (now - lastDesignClickTimestamp < DESIGN_CLICK_DEBOUNCE_MS) {
			return 0; // Debounced: ignore repeated tick invocations from held attack key
		}
		lastDesignClickTimestamp = now;

		int step;
		if (DESIGN_CORNER_STEPPER != null) {
			step = DESIGN_CORNER_STEPPER.stepCorner(pos);
		} else {
			BlockPos currentPos1 = getDesignPos1(stack);
			BlockPos currentPos2 = getDesignPos2(stack);
			if (currentPos1 == null) {
				step = 1;
			} else if (currentPos2 == null) {
				step = 2;
			} else if (pos.equals(currentPos2)) {
				step = 2;
			} else {
				step = 1;
			}
		}

		if (step == 1) {
			setDesignPos2(stack, null);
			handleDesignPos1(player, world, stack, pos);
			return 1;
		} else {
			handleDesignPos2(player, world, stack, pos);
			return 2;
		}
	}

	public static int handleDesignClick(PlayerEntity player, World world, ItemStack stack, BlockPos pos) {
		return handleDesignClick(player, world, stack, pos, player != null && player.isSneaking());
	}

	/**
	 * Clears both DESIGN mode corners, plays reset audio feedback, and informs the player.
	 * Resets state so the next click will place Pos1 first.
	 *
	 * @param player The commanding player.
	 * @param world  The world instance.
	 * @param stack  The scepter ItemStack.
	 */
	public static void handleDesignReset(PlayerEntity player, World world, ItemStack stack) {
		if (DESIGN_CORNER_RESETTER != null) {
			try {
				DESIGN_CORNER_RESETTER.resetCorners();
			} catch (Throwable ignored) {}
		}
		clearDesignCorners(stack);
		notifySelectionReset(player, world, "§6✦ Cleared DESIGN corner selections (Pos1 & Pos2) - Ready for Pos1!§r");
	}

	/**
	 * Handles selecting Corner 2 (Pos2) in DESIGN mode.
	 * Updates the data component, plays resonant chime SFX, spawns particle cues, and sends actionbar feedback.
	 *
	 * @param player The commanding player.
	 * @param world  The world instance.
	 * @param stack  The scepter ItemStack.
	 * @param pos    The selected corner position.
	 */
	public static void handleDesignPos2(PlayerEntity player, World world, ItemStack stack, BlockPos pos) {
		if (stack == null || stack.isEmpty() || pos == null) return;
		setDesignPos2(stack, pos);

		// Audio feedback
		world.playSound(
			null,
			pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D,
			SoundEvents.BLOCK_AMETHYST_BLOCK_RESONATE,
			SoundCategory.PLAYERS,
			1.2F,
			1.6F
		);
		if (player != null) {
			world.playSound(
				null,
				player.getX(), player.getY(), player.getZ(),
				SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(),
				SoundCategory.PLAYERS,
				0.8F,
				1.6F
			);
		}

		// Corner 2 particles: HAPPY_VILLAGER / GLOW / PORTAL column
		if (world instanceof ServerWorld serverWorld) {
			double cx = pos.getX() + 0.5D;
			double cy = pos.getY() + 0.5D;
			double cz = pos.getZ() + 0.5D;
			serverWorld.spawnParticles(ParticleTypes.HAPPY_VILLAGER, cx, cy + 0.3D, cz, 6, 0.15D, 0.25D, 0.15D, 0.02D);
			serverWorld.spawnParticles(ParticleTypes.GLOW, cx, cy + 0.5D, cz, 10, 0.25D, 0.35D, 0.25D, 0.05D);
		} else if (world.isClient()) {
			double cx = pos.getX() + 0.5D;
			double cy = pos.getY() + 0.5D;
			double cz = pos.getZ() + 0.5D;
			for (int i = 0; i < 6; i++) {
				world.addParticle(ParticleTypes.HAPPY_VILLAGER, cx, cy + 0.3D, cz, 0.0D, 0.02D, 0.0D);
				world.addParticle(ParticleTypes.GLOW, cx, cy + 0.5D, cz, 0.0D, 0.05D, 0.0D);
			}
		}

		// Actionbar feedback with dimensions if Pos1 is present
		if (player != null) {
			BlockPos pos1 = getDesignPos1(stack);
			if (pos1 != null) {
				int sx = Math.abs(pos1.getX() - pos.getX()) + 1;
				int sy = Math.abs(pos1.getY() - pos.getY()) + 1;
				int sz = Math.abs(pos1.getZ() - pos.getZ()) + 1;
				int volume = sx * sy * sz;
				player.sendMessage(
					Text.literal("§d✦ Pos2 (Corner 2) Set: §f[" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + "] §8(§e" + sx + "x" + sy + "x" + sz + " §7" + volume + "b§8) §a[" + ScepterKeybindLabels.get().useFull() + " to Capture]§r"),
					true
				);
			} else {
				player.sendMessage(
					Text.literal("§d✦ Pos2 (Corner 2) Set: §f[" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + "] §7(" + ScepterKeybindLabels.get().attackFull() + " block for Pos1)§r"),
					true
				);
			}
		}
	}

	/**
	 * Resolves the active MINE mode corner 1 (Pos1) stored on the scepter stack.
	 *
	 * @param stack The scepter ItemStack.
	 * @return The first corner BlockPos, or null if unassigned.
	 */
	public static BlockPos getMinePos1(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return null;
		return stack.get(ModDataComponents.MINE_POS1);
	}

	/**
	 * Sets or clears the active MINE mode corner 1 (Pos1) on the scepter stack.
	 *
	 * @param stack The scepter ItemStack.
	 * @param pos   The corner position to assign, or null to clear.
	 */
	public static void setMinePos1(ItemStack stack, BlockPos pos) {
		if (stack == null || stack.isEmpty()) return;
		if (pos == null) {
			stack.remove(ModDataComponents.MINE_POS1);
		} else {
			stack.set(ModDataComponents.MINE_POS1, pos.toImmutable());
		}
	}

	/**
	 * Resolves the active MINE mode corner 2 (Pos2) stored on the scepter stack.
	 *
	 * @param stack The scepter ItemStack.
	 * @return The second corner BlockPos, or null if unassigned.
	 */
	public static BlockPos getMinePos2(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return null;
		return stack.get(ModDataComponents.MINE_POS2);
	}

	/**
	 * Sets or clears the active MINE mode corner 2 (Pos2) on the scepter stack.
	 *
	 * @param stack The scepter ItemStack.
	 * @param pos   The corner position to assign, or null to clear.
	 */
	public static void setMinePos2(ItemStack stack, BlockPos pos) {
		if (stack == null || stack.isEmpty()) return;
		if (pos == null) {
			stack.remove(ModDataComponents.MINE_POS2);
		} else {
			stack.set(ModDataComponents.MINE_POS2, pos.toImmutable());
		}
	}

	/**
	 * Sets both MINE mode corners on the scepter stack.
	 *
	 * @param stack The scepter ItemStack.
	 * @param p1    The first corner BlockPos, or null to clear.
	 * @param p2    The second corner BlockPos, or null to clear.
	 */
	public static void setMineCorners(ItemStack stack, BlockPos p1, BlockPos p2) {
		setMinePos1(stack, p1);
		setMinePos2(stack, p2);
	}

	/**
	 * Clears both MINE mode corners on the scepter stack.
	 *
	 * @param stack The scepter ItemStack.
	 */
	public static void clearMineCorners(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return;
		stack.remove(ModDataComponents.MINE_POS1);
		stack.remove(ModDataComponents.MINE_POS2);
	}

	/**
	 * Checks if both Pos1 and Pos2 are selected for MINE mode on the scepter.
	 *
	 * @param stack The scepter ItemStack.
	 * @return true if both corner coordinates are non-null.
	 */
	public static boolean hasCompleteMineSelection(ItemStack stack) {
		return getMinePos1(stack) != null && getMinePos2(stack) != null;
	}

	/**
	 * Handles selecting Corner 1 (Pos1) in MINE AREA mode.
	 * Updates the data component, plays resonant chime SFX, spawns particle cues, and sends actionbar feedback.
	 *
	 * @param player The commanding player.
	 * @param world  The world instance.
	 * @param stack  The scepter ItemStack.
	 * @param pos    The selected corner position.
	 */
	public static void handleMinePos1(PlayerEntity player, World world, ItemStack stack, BlockPos pos) {
		if (stack == null || stack.isEmpty() || pos == null) return;
		setMinePos1(stack, pos);

		// Audio feedback
		world.playSound(
			null,
			pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D,
			SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME,
			SoundCategory.PLAYERS,
			1.2F,
			1.2F
		);
		if (player != null) {
			world.playSound(
				null,
				player.getX(), player.getY(), player.getZ(),
				SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(),
				SoundCategory.PLAYERS,
				0.8F,
				1.2F
			);
		}

		// Corner 1 particles: FLAME / CRIT column
		if (world instanceof ServerWorld serverWorld) {
			double cx = pos.getX() + 0.5D;
			double cy = pos.getY() + 0.5D;
			double cz = pos.getZ() + 0.5D;
			serverWorld.spawnParticles(ParticleTypes.FLAME, cx, cy + 0.3D, cz, 6, 0.15D, 0.25D, 0.15D, 0.02D);
			serverWorld.spawnParticles(ParticleTypes.CRIT, cx, cy + 0.5D, cz, 10, 0.25D, 0.35D, 0.25D, 0.05D);
		} else if (world.isClient()) {
			double cx = pos.getX() + 0.5D;
			double cy = pos.getY() + 0.5D;
			double cz = pos.getZ() + 0.5D;
			for (int i = 0; i < 6; i++) {
				world.addParticle(ParticleTypes.FLAME, cx, cy + 0.3D, cz, 0.0D, 0.02D, 0.0D);
				world.addParticle(ParticleTypes.CRIT, cx, cy + 0.5D, cz, 0.0D, 0.05D, 0.0D);
			}
		}

		// Actionbar feedback with dimensions if Pos2 is present
		if (player != null) {
			BlockPos pos2 = getMinePos2(stack);
			if (pos2 != null) {
				int sx = Math.abs(pos.getX() - pos2.getX()) + 1;
				int sy = Math.abs(pos.getY() - pos2.getY()) + 1;
				int sz = Math.abs(pos.getZ() - pos2.getZ()) + 1;
				int volume = sx * sy * sz;
				player.sendMessage(
					Text.literal("§6✦ Mine Pos1 (Corner 1) Set: §f[" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + "] §8(§e" + sx + "x" + sy + "x" + sz + " §7" + volume + "b§8) §a[" + ScepterKeybindLabels.get().useFull() + " to Confirm Area]§r"),
					true
				);
			} else {
				player.sendMessage(
					Text.literal("§6✦ Mine Pos1 (Corner 1) Set: §f[" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + "] §7(" + ScepterKeybindLabels.get().attackFull() + " next block for Pos2)§r"),
					true
				);
			}
		}
	}

	/**
	 * Handles selecting Corner 2 (Pos2) in MINE AREA mode.
	 * Updates the data component, plays resonant chime SFX, spawns particle cues, and sends actionbar feedback.
	 *
	 * @param player The commanding player.
	 * @param world  The world instance.
	 * @param stack  The scepter ItemStack.
	 * @param pos    The selected corner position.
	 */
	public static void handleMinePos2(PlayerEntity player, World world, ItemStack stack, BlockPos pos) {
		if (stack == null || stack.isEmpty() || pos == null) return;
		setMinePos2(stack, pos);

		// Audio feedback
		playCornerChimes(player, world, pos, SoundEvents.BLOCK_AMETHYST_BLOCK_RESONATE, SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 1.4F);

		// Corner 2 particles: LAVA / FLAME column
		if (world instanceof ServerWorld serverWorld) {
			double cx = pos.getX() + 0.5D;
			double cy = pos.getY() + 0.5D;
			double cz = pos.getZ() + 0.5D;
			serverWorld.spawnParticles(ParticleTypes.FLAME, cx, cy + 0.3D, cz, 8, 0.15D, 0.25D, 0.15D, 0.02D);
			serverWorld.spawnParticles(ParticleTypes.LAVA, cx, cy + 0.5D, cz, 4, 0.25D, 0.35D, 0.25D, 0.02D);
		} else if (world.isClient()) {
			double cx = pos.getX() + 0.5D;
			double cy = pos.getY() + 0.5D;
			double cz = pos.getZ() + 0.5D;
			for (int i = 0; i < 6; i++) {
				world.addParticle(ParticleTypes.FLAME, cx, cy + 0.3D, cz, 0.0D, 0.02D, 0.0D);
				world.addParticle(ParticleTypes.LAVA, cx, cy + 0.5D, cz, 0.0D, 0.02D, 0.0D);
			}
		}

		// Actionbar feedback with dimensions if Pos1 is present
		if (player != null) {
			BlockPos pos1 = getMinePos1(stack);
			if (pos1 != null) {
				int sx = Math.abs(pos1.getX() - pos.getX()) + 1;
				int sy = Math.abs(pos1.getY() - pos.getY()) + 1;
				int sz = Math.abs(pos1.getZ() - pos.getZ()) + 1;
				int volume = sx * sy * sz;
				player.sendMessage(
					Text.literal("§6✦ Mine Pos2 (Corner 2) Set: §f[" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + "] §8(§e" + sx + "x" + sy + "x" + sz + " §7" + volume + "b§8) §a[" + ScepterKeybindLabels.get().useFull() + " to Confirm Area]§r"),
					true
				);
			} else {
				player.sendMessage(
					Text.literal("§6✦ Mine Pos2 (Corner 2) Set: §f[" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + "] §7(" + ScepterKeybindLabels.get().attackFull() + " block for Pos1)§r"),
					true
				);
			}
		}
	}

	/**
	 * Checks whether the MINE AREA click is currently debounced.
	 */
	public static boolean isMineClickDebounced() {
		return System.currentTimeMillis() - lastMineClickTimestamp < MINE_CLICK_DEBOUNCE_MS;
	}

	/**
	 * Records a mine click timestamp to enforce debounce against held attack key repeats.
	 */
	public static void recordMineClick() {
		lastMineClickTimestamp = System.currentTimeMillis();
	}

	/**
	 * Resets mine debounce timestamp (primarily for tests).
	 */
	public static void resetMineClickDebounce() {
		lastMineClickTimestamp = 0L;
	}

	/**
	 * Sequentially handles selecting corners (Pos1 -> Pos2 -> restart) in MINE AREA mode with a left-click.
	 * If sneaking, resets both corners and prepares for Pos1.
	 *
	 * @param player     The commanding player.
	 * @param world      The world instance.
	 * @param stack      The scepter ItemStack.
	 * @param pos        The selected corner position.
	 * @param isSneaking True if Cmd/Ctrl + Left-Click reset modifier is held.
	 * @return 1 if Pos1 was set, 2 if Pos2 was set, 0 if reset or null.
	 */
	public static int handleMineClick(PlayerEntity player, World world, ItemStack stack, BlockPos pos, boolean isSneaking) {
		if (stack == null || stack.isEmpty()) return 0;
		if (isSneaking) {
			handleMineReset(player, world, stack);
			return 0;
		}
		if (pos == null) return 0;

		long now = System.currentTimeMillis();
		if (now - lastMineClickTimestamp < MINE_CLICK_DEBOUNCE_MS) {
			return 0; // Debounced: ignore repeated tick invocations from held attack key
		}
		lastMineClickTimestamp = now;

		int step;
		if (MINE_CORNER_STEPPER != null) {
			step = MINE_CORNER_STEPPER.stepCorner(pos);
		} else {
			BlockPos currentPos1 = getMinePos1(stack);
			BlockPos currentPos2 = getMinePos2(stack);
			if (currentPos1 == null) {
				step = 1;
			} else if (currentPos2 == null) {
				step = 2;
			} else if (pos.equals(currentPos2)) {
				step = 2;
			} else {
				step = 1;
			}
		}

		if (step == 1) {
			setMinePos2(stack, null);
			handleMinePos1(player, world, stack, pos);
			return 1;
		} else {
			handleMinePos2(player, world, stack, pos);
			return 2;
		}
	}

	public static int handleMineClick(PlayerEntity player, World world, ItemStack stack, BlockPos pos) {
		return handleMineClick(player, world, stack, pos, player != null && player.isSneaking());
	}

	/**
	 * Clears both MINE mode corners, plays reset audio feedback, and informs the player.
	 * Resets state so the next click will place Pos1 first.
	 *
	 * @param player The commanding player.
	 * @param world  The world instance.
	 * @param stack  The scepter ItemStack.
	 */
	public static void handleMineReset(PlayerEntity player, World world, ItemStack stack) {
		if (MINE_CORNER_RESETTER != null) {
			try {
				MINE_CORNER_RESETTER.resetCorners();
			} catch (Throwable ignored) {}
		}
		clearMineCorners(stack);
		notifySelectionReset(player, world, "§6✦ Cleared MINE corner selections (Pos1 & Pos2) - Ready for Pos1!§r");
	}

	/**
	 * Resolves the active BUILD mode corner 1 (Pos1) stored on the scepter stack.
	 */
	public static BlockPos getBuildPos1(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return null;
		return stack.get(ModDataComponents.BUILD_POS1);
	}

	/**
	 * Sets or clears the active BUILD mode corner 1 (Pos1) on the scepter stack.
	 */
	public static void setBuildPos1(ItemStack stack, BlockPos pos) {
		if (stack == null || stack.isEmpty()) return;
		if (pos == null) {
			stack.remove(ModDataComponents.BUILD_POS1);
		} else {
			stack.set(ModDataComponents.BUILD_POS1, pos.toImmutable());
		}
	}

	/**
	 * Resolves the active BUILD mode corner 2 (Pos2) stored on the scepter stack.
	 */
	public static BlockPos getBuildPos2(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return null;
		return stack.get(ModDataComponents.BUILD_POS2);
	}

	/**
	 * Sets or clears the active BUILD mode corner 2 (Pos2) on the scepter stack.
	 */
	public static void setBuildPos2(ItemStack stack, BlockPos pos) {
		if (stack == null || stack.isEmpty()) return;
		if (pos == null) {
			stack.remove(ModDataComponents.BUILD_POS2);
		} else {
			stack.set(ModDataComponents.BUILD_POS2, pos.toImmutable());
		}
	}

	/**
	 * Sets both BUILD mode corners on the scepter stack.
	 */
	public static void setBuildCorners(ItemStack stack, BlockPos p1, BlockPos p2) {
		setBuildPos1(stack, p1);
		setBuildPos2(stack, p2);
	}

	/**
	 * Clears both BUILD mode corners on the scepter stack.
	 */
	public static void clearBuildCorners(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return;
		stack.remove(ModDataComponents.BUILD_POS1);
		stack.remove(ModDataComponents.BUILD_POS2);
	}

	/**
	 * Checks if both Pos1 and Pos2 are selected for BUILD mode on the scepter.
	 */
	public static boolean hasCompleteBuildSelection(ItemStack stack) {
		return getBuildPos1(stack) != null && getBuildPos2(stack) != null;
	}

	private static void playCornerChimes(
		PlayerEntity player, World world, BlockPos pos,
		net.minecraft.sound.SoundEvent worldSound, net.minecraft.sound.SoundEvent playerSound, float pitch
	) {
		world.playSound(null, pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D, worldSound, SoundCategory.PLAYERS, 1.2F, pitch);
		if (player != null) {
			world.playSound(null, player.getX(), player.getY(), player.getZ(), playerSound, SoundCategory.PLAYERS, 0.8F, pitch);
		}
	}

	/**
	 * Handles selecting Corner 1 (Pos1) in BUILD AREA mode.
	 */
	public static void handleBuildPos1(PlayerEntity player, World world, ItemStack stack, BlockPos pos) {
		if (stack == null || stack.isEmpty() || pos == null) return;
		setBuildPos1(stack, pos);
		playCornerChimes(player, world, pos, SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 1.2F);

		if (player != null) {
			BlockPos pos2 = getBuildPos2(stack);
			if (pos2 != null) {
				int sx = Math.abs(pos.getX() - pos2.getX()) + 1;
				int sy = Math.abs(pos.getY() - pos2.getY()) + 1;
				int sz = Math.abs(pos.getZ() - pos2.getZ()) + 1;
				int volume = sx * sy * sz;
				player.sendMessage(
					Text.literal("§3✦ Build Pos1 (Corner 1) Set: §f[" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + "] §8(§e" + sx + "x" + sy + "x" + sz + " §7" + volume + "b§8) §a[" + ScepterKeybindLabels.get().useFull() + " to Confirm Fill]§r"),
					true
				);
			} else {
				player.sendMessage(
					Text.literal("§3✦ Build Pos1 (Corner 1) Set: §f[" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + "] §7(" + ScepterKeybindLabels.get().attackFull() + " next block for Pos2)§r"),
					true
				);
			}
		}
	}

	/**
	 * Handles selecting Corner 2 (Pos2) in BUILD AREA mode.
	 */
	public static void handleBuildPos2(PlayerEntity player, World world, ItemStack stack, BlockPos pos) {
		if (stack == null || stack.isEmpty() || pos == null) return;
		setBuildPos2(stack, pos);
		playCornerChimes(player, world, pos, SoundEvents.BLOCK_AMETHYST_BLOCK_RESONATE, SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 1.4F);

		if (player != null) {
			BlockPos pos1 = getBuildPos1(stack);
			if (pos1 != null) {
				int sx = Math.abs(pos1.getX() - pos.getX()) + 1;
				int sy = Math.abs(pos1.getY() - pos.getY()) + 1;
				int sz = Math.abs(pos1.getZ() - pos.getZ()) + 1;
				int volume = sx * sy * sz;
				player.sendMessage(
					Text.literal("§3✦ Build Pos2 (Corner 2) Set: §f[" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + "] §8(§e" + sx + "x" + sy + "x" + sz + " §7" + volume + "b§8) §a[" + ScepterKeybindLabels.get().useFull() + " to Confirm Fill]§r"),
					true
				);
			} else {
				player.sendMessage(
					Text.literal("§3✦ Build Pos2 (Corner 2) Set: §f[" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + "] §7(" + ScepterKeybindLabels.get().attackFull() + " block for Pos1)§r"),
					true
				);
			}
		}
	}

	public static boolean isBuildClickDebounced() {
		return System.currentTimeMillis() - lastBuildClickTimestamp < BUILD_CLICK_DEBOUNCE_MS;
	}

	public static void recordBuildClick() {
		lastBuildClickTimestamp = System.currentTimeMillis();
	}

	public static void resetBuildClickDebounce() {
		lastBuildClickTimestamp = 0L;
	}

	/**
	 * Shared Option A node-drafting left-click pipeline for BARRIER and PATHWAY modes.
	 */
	private static int handleOptionANodeClick(
		PlayerEntity player,
		World world,
		ItemStack stack,
		BlockPos targetPos,
		BlockPos clickedPos,
		BarrierCloser nodeMover,
		BarrierCloser closer,
		BarrierResumer resumer,
		BarrierNodeAppender appender,
		BarrierModalOpener modalOpener,
		String prefix,
		String label
	) {
		if (world == null || !world.isClient()) return 0;
		long now = System.currentTimeMillis();
		if (now - lastBuildClickTimestamp < BUILD_CLICK_DEBOUNCE_MS) return 0;
		lastBuildClickTimestamp = now;

		if (nodeMover != null && nodeMover.tryCloseLoop(targetPos, clickedPos)) return 0;
		if (closer != null && closer.tryCloseLoop(targetPos, clickedPos)) {
			if (modalOpener != null) {
				modalOpener.openBarrierModal(player, Hand.MAIN_HAND, stack);
			}
			return 0;
		}
		if (resumer != null && resumer.tryResumeAt(targetPos, clickedPos)) return 0;
		if (appender != null && targetPos != null) {
			int nodeCount = appender.addNode(targetPos);
			ScepterKeybindLabels.Snapshot keys = ScepterKeybindLabels.get();
			player.sendMessage(Text.literal(prefix + "✦ " + label + " Point #" + nodeCount + " set at [" + targetPos.toShortString() + "] §7(" + keys.attackFull() + " Point 1 or " + keys.useFull() + " ground to Seal | " + keys.useFull() + " waypoint to Remove)"), true);
			world.playSound(player, targetPos, SoundEvents.BLOCK_AMETHYST_BLOCK_HIT, SoundCategory.PLAYERS, 0.8F, 1.2F + (nodeCount * 0.03F));
		}
		return 0;
	}

	/**
	 * Handles PATHWAY mode left-click input using the Option A Barrier workflow.
	 */
	public static int handlePathwayClick(PlayerEntity player, World world, ItemStack stack, BlockPos targetPos, BlockPos clickedPos, boolean isSneaking) {
		if (stack == null || stack.isEmpty()) return 0;
		if (isSneaking) {
			handlePathwayReset(player, world, stack);
			return 0;
		}
		return handleOptionANodeClick(
			player, world, stack, targetPos, clickedPos,
			ScepterWorldInteractionHelper.PATHWAY_NODE_MOVER,
			PATHWAY_CLOSER, PATHWAY_RESUMER, PATHWAY_NODE_APPENDER, PATHWAY_MODAL_OPENER,
			"§3", "Pathway"
		);
	}

	public static void handlePathwayReset(PlayerEntity player, World world, ItemStack stack) {
		if (world != null && world.isClient() && PATHWAY_RESETTER != null) {
			try {
				PATHWAY_RESETTER.clear();
			} catch (Throwable ignored) {}
		}
		notifySelectionReset(player, world, "§3✦ Cleared PATHWAY draft waypoints!§r");
	}

	public static int handleBuildClick(PlayerEntity player, World world, ItemStack stack, BlockPos pos, boolean isSneaking) {
		return handleBuildClick(player, world, stack, pos, pos, isSneaking);
	}

	public static int handleBuildClick(PlayerEntity player, World world, ItemStack stack, BlockPos targetPos, BlockPos clickedPos, boolean isSneaking) {
		if (stack == null || stack.isEmpty()) return 0;
		if (getBuildingMode(stack) == BuildingMode.BARRIER) {
			if (world != null && world.isClient()) {
				if (ScepterWorldInteractionHelper.STORAGE_LOCK_MODE_ACTIVE != null
					&& ScepterWorldInteractionHelper.STORAGE_LOCK_MODE_ACTIVE.getAsBoolean()) {
					// Lock Chests mode disables all barrier drafting/moving/clearing controls.
					return 0;
				}
				if (isSneaking) {
					if (BARRIER_RESETTER != null) {
						BARRIER_RESETTER.clear();
						if (player != null) {
							player.sendMessage(Text.literal("§c✦ Cleared active barrier drafting nodes§r"), true);
							player.playSound(SoundEvents.BLOCK_BEACON_DEACTIVATE, 0.8F, 1.2F);
						}
					}
					return 0;
				}
				long now = System.currentTimeMillis();
				if (now - lastBuildClickTimestamp < BUILD_CLICK_DEBOUNCE_MS) return 0;
				lastBuildClickTimestamp = now;
				if (ScepterWorldInteractionHelper.BARRIER_NODE_MOVER != null
					&& ScepterWorldInteractionHelper.BARRIER_NODE_MOVER.tryCloseLoop(targetPos, clickedPos)) return 0;
				if (BARRIER_CLOSER != null && BARRIER_CLOSER.tryCloseLoop(targetPos, clickedPos)) {
					if (BARRIER_MODAL_OPENER != null) {
						BARRIER_MODAL_OPENER.openBarrierModal(player, Hand.MAIN_HAND, stack);
					}
					return 0;
				}
				if (BARRIER_RESUMER != null && BARRIER_RESUMER.tryResumeAt(targetPos, clickedPos)) {
					return 0;
				}
				if (BARRIER_NODE_APPENDER != null && targetPos != null) {
					int nodeCount = BARRIER_NODE_APPENDER.addNode(targetPos);
					ScepterKeybindLabels.Snapshot keys = ScepterKeybindLabels.get();
					player.sendMessage(Text.literal("§6✦ Barrier Point #" + nodeCount + " set at [" + targetPos.toShortString() + "] §7(" + keys.attackFull() + " Point 1 or " + keys.useFull() + " ground to Seal | " + keys.useFull() + " waypoint to Remove)"), true);
					world.playSound(player, targetPos, SoundEvents.BLOCK_AMETHYST_BLOCK_HIT, SoundCategory.PLAYERS, 0.8F, 1.2F);
				}
			}
			return 0;
		}

		if (isSneaking) {
			handleBuildReset(player, world, stack);
			return 0;
		}
		BlockPos pos = targetPos != null ? targetPos : clickedPos;
		if (pos == null) return 0;

		long now = System.currentTimeMillis();
		if (now - lastBuildClickTimestamp < BUILD_CLICK_DEBOUNCE_MS) {
			return 0;
		}
		lastBuildClickTimestamp = now;

		int step;
		if (BUILD_CORNER_STEPPER != null) {
			step = BUILD_CORNER_STEPPER.stepCorner(pos);
		} else {
			BlockPos currentPos1 = getBuildPos1(stack);
			BlockPos currentPos2 = getBuildPos2(stack);
			if (currentPos1 == null) {
				step = 1;
			} else if (currentPos2 == null) {
				step = 2;
			} else if (pos.equals(currentPos2)) {
				step = 2;
			} else {
				step = 1;
			}
		}

		if (step == 1) {
			setBuildPos2(stack, null);
			handleBuildPos1(player, world, stack, pos);
			return 1;
		} else {
			handleBuildPos2(player, world, stack, pos);
			return 2;
		}
	}

	public static int handleBuildClick(PlayerEntity player, World world, ItemStack stack, BlockPos pos) {
		return handleBuildClick(player, world, stack, pos, player != null && player.isSneaking());
	}

	public static void handleBuildReset(PlayerEntity player, World world, ItemStack stack) {
		if (getBuildingMode(stack) == BuildingMode.BARRIER) {
			if (world != null && world.isClient() && BARRIER_RESETTER != null) {
				try {
					BARRIER_RESETTER.clear();
				} catch (Throwable ignored) {}
			}
			notifySelectionReset(player, world, "§6✦ Cleared BARRIER draft selections!§r");
			return;
		}
		if (BUILD_CORNER_RESETTER != null) {
			try {
				BUILD_CORNER_RESETTER.resetCorners();
			} catch (Throwable ignored) {}
		}
		clearBuildCorners(stack);
		notifySelectionReset(player, world, "§6✦ Cleared BUILD corner selections (Pos1 & Pos2) - Ready for Pos1!§r");
	}

	/**
	 * Resolves the effective {@link BlockPos} for a {@code BUILD -> AREA} corner click,
	 * snapping onto compatible existing half-slabs, stackable blocks, or multiface growths.
	 */
	public static BlockPos resolveBuildAreaClickPos(World world, BlockPos clicked, net.minecraft.util.math.Direction side) {
		net.minecraft.block.Block fillBlock = CLIENT_BUILD_FILL_BLOCK_SUPPLIER != null
			? CLIENT_BUILD_FILL_BLOCK_SUPPLIER.get()
			: null;
		return com.example.blueprint.BlockJoiningHelper.resolveBuildAreaClickPos(world, clicked, side, fillBlock);
	}

	private static void notifySelectionReset(PlayerEntity player, World world, String message) {
		if (world != null && player != null) {
			world.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), SoundCategory.PLAYERS, 1.0F, 0.8F);
		}
		if (player != null) {
			player.sendMessage(Text.literal(message), true);
		}
	}
}
