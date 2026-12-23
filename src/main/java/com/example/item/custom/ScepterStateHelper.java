package com.example.item.custom;

import static com.example.item.custom.CommandScepterItem.*;

import com.example.blueprint.BlueprintRegistry;
import com.example.blueprint.StructureBlueprint;
import com.example.component.BuildingMode;
import com.example.component.CommandMode;
import com.example.component.MiningMode;
import com.example.component.ModDataComponents;
import com.example.component.SquadGroup;
import com.example.entity.custom.MinionRole;
import com.example.patrol.PatrolRoute;
import com.example.patrol.PatrolRouteManager;
import java.util.List;
import java.util.Objects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.BlockRotation;
import net.minecraft.world.World;

/**
 * Manages {@link CommandScepterItem} data-component state accessors, mode cyclers,
 * squad/role selection, patrol route selection, blueprint selection, and rotation state.
 */
public final class ScepterStateHelper {

	private ScepterStateHelper() {}

	/**
	 * Resolves the active {@link CommandMode} stored in the item's data component.
	 *
	 * @param stack The scepter ItemStack.
	 * @return The active CommandMode, defaulting to {@link CommandMode#FOLLOW}.
	 */
	public static CommandMode getMode(ItemStack stack) {
		return stack.getOrDefault(ModDataComponents.COMMAND_MODE, CommandMode.FOLLOW);
	}

	/**
	 * Sets the active {@link CommandMode} on the item stack.
	 *
	 * @param stack The scepter ItemStack.
	 * @param mode  The CommandMode to assign.
	 */
	public static void setMode(ItemStack stack, CommandMode mode) {
		stack.set(ModDataComponents.COMMAND_MODE, Objects.requireNonNull(mode, "mode cannot be null"));
	}

	/**
	 * Cycles to the next {@link CommandMode} in sequence, playing a pitch-shifted chime sound
	 * and projecting an action-bar overlay notification.
	 *
	 * @param stack  The scepter ItemStack.
	 * @param player The commanding player.
	 * @param world  The world instance.
	 * @return The newly assigned CommandMode.
	 */
	public static CommandMode cycleMode(ItemStack stack, PlayerEntity player, World world) {
		CommandMode nextMode = getMode(stack).next();
		setMode(stack, nextMode);

		world.playSound(
			null,
			player.getX(),
			player.getY(),
			player.getZ(),
			SoundEvents.BLOCK_NOTE_BLOCK_CHIME,
			SoundCategory.PLAYERS,
			1.0F,
			nextMode.getPitch()
		);

		player.sendMessage(Text.literal("§6✦ Scepter Mode: §r" + nextMode.getFormattedName()), true);
		return nextMode;
	}

	/**
	 * Resolves the active target {@link SquadGroup} filter stored in the item's data component.
	 *
	 * @param stack The scepter ItemStack.
	 * @return The active SquadGroup, defaulting to {@link SquadGroup#ALL}.
	 */
	public static SquadGroup getTargetSquad(ItemStack stack) {
		return stack.getOrDefault(ModDataComponents.TARGET_SQUAD, SquadGroup.ALL);
	}

	/**
	 * Sets the active target {@link SquadGroup} filter on the item stack.
	 *
	 * @param stack The scepter ItemStack.
	 * @param squad The SquadGroup filter to assign.
	 */
	public static void setTargetSquad(ItemStack stack, SquadGroup squad) {
		stack.set(ModDataComponents.TARGET_SQUAD, Objects.requireNonNull(squad, "squad cannot be null"));
	}

	/**
	 * Resolves the active {@link MiningMode} stored in the item's data component.
	 *
	 * @param stack The scepter ItemStack.
	 * @return The active MiningMode, defaulting to {@link MiningMode#AREA}.
	 */
	public static MiningMode getMiningMode(ItemStack stack) {
		return MiningMode.AREA;
	}

	/**
	 * Sets the active {@link MiningMode} on the item stack.
	 *
	 * @param stack The scepter ItemStack.
	 * @param mode  The MiningMode to assign.
	 */
	public static void setMiningMode(ItemStack stack, MiningMode mode) {
		if (stack == null || stack.isEmpty()) return;
		stack.set(ModDataComponents.MINING_MODE, MiningMode.AREA);
	}

	/**
	 * Cycles mining mode (strictly Custom Area Selection).
	 *
	 * @param stack  The scepter ItemStack.
	 * @param player The commanding player.
	 * @param world  The world instance.
	 * @return Always MiningMode.AREA.
	 */
	public static MiningMode cycleMiningMode(ItemStack stack, PlayerEntity player, World world) {
		setMiningMode(stack, MiningMode.AREA);

		if (world != null && player != null) {
			world.playSound(
				null,
				player.getX(),
				player.getY(),
				player.getZ(),
				SoundEvents.BLOCK_NOTE_BLOCK_HARP.value(),
				SoundCategory.PLAYERS,
				1.0F,
				1.4F
			);

			player.sendMessage(Text.literal("§6✦ Mining Mode: §eCustom Area Selection"), true);
		}
		return MiningMode.AREA;
	}

	/**
	 * Resolves the active {@link BuildingMode} stored in the item's data component.
	 *
	 * @param stack The scepter ItemStack.
	 * @return The active BuildingMode, defaulting to {@link BuildingMode#BLUEPRINT}.
	 */
	public static BuildingMode getBuildingMode(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return BuildingMode.BLUEPRINT;
		return stack.getOrDefault(ModDataComponents.BUILDING_MODE, BuildingMode.BLUEPRINT);
	}

	/**
	 * Sets the active {@link BuildingMode} on the item stack.
	 *
	 * @param stack The scepter ItemStack.
	 * @param mode  The BuildingMode to assign.
	 */
	public static void setBuildingMode(ItemStack stack, BuildingMode mode) {
		if (stack == null || stack.isEmpty()) return;
		stack.set(ModDataComponents.BUILDING_MODE, Objects.requireNonNull(mode, "building mode cannot be null"));
	}

	/**
	 * Cycles to the next {@link BuildingMode} in sequence (BLUEPRINT -> AREA -> BLUEPRINT),
	 * playing audio feedback and projecting an action-bar overlay notification.
	 *
	 * @param stack  The scepter ItemStack.
	 * @param player The commanding player.
	 * @param world  The world instance.
	 * @return The newly assigned BuildingMode.
	 */
	public static BuildingMode cycleBuildingMode(ItemStack stack, PlayerEntity player, World world) {
		BuildingMode nextMode = getBuildingMode(stack).next();
		setBuildingMode(stack, nextMode);

		if (world != null && player != null) {
			world.playSound(
				null,
				player.getX(),
				player.getY(),
				player.getZ(),
				SoundEvents.BLOCK_NOTE_BLOCK_HARP.value(),
				SoundCategory.PLAYERS,
				1.0F,
				nextMode == BuildingMode.AREA ? 1.4F : 1.0F
			);

			player.sendMessage(Text.literal("§3✦ Building Sub-Mode: §r" + nextMode.getFormattedName()), true);
		}
		return nextMode;
	}

	/**
	 * Cycles to the next target {@link SquadGroup} filter channel in sequence,
	 * playing harp audio feedback and projecting an action-bar notification.
	 *
	 * @param stack  The scepter ItemStack.
	 * @param player The commanding player.
	 * @param world  The world instance.
	 * @return The newly assigned target SquadGroup.
	 */
	public static SquadGroup cycleTargetSquad(ItemStack stack, PlayerEntity player, World world) {
		SquadGroup nextSquad = getTargetSquad(stack).next();
		setTargetSquad(stack, nextSquad);

		world.playSound(
			null,
			player.getX(),
			player.getY(),
			player.getZ(),
			SoundEvents.BLOCK_NOTE_BLOCK_HARP,
			SoundCategory.PLAYERS,
			1.0F,
			1.0F + (nextSquad.getId() * 0.15F)
		);

		player.sendMessage(Text.literal("§6✦ Target Squad: §r" + nextSquad.getFormattedName()), true);
		return nextSquad;
	}

	/**
	 * Resolves the active target {@link MinionRole} archetype stored in the item's data component.
	 *
	 * @param stack The scepter ItemStack.
	 * @return The target MinionRole, or null if no archetype is selected.
	 */
	public static MinionRole getTargetRole(ItemStack stack) {
		return stack.get(ModDataComponents.TARGET_ROLE);
	}

	/**
	 * Sets or clears the active target {@link MinionRole} archetype on the item stack.
	 *
	 * @param stack The scepter ItemStack.
	 * @param role  The MinionRole archetype to assign, or null to clear.
	 */
	public static void setTargetRole(ItemStack stack, MinionRole role) {
		if (role == null) {
			stack.remove(ModDataComponents.TARGET_ROLE);
		} else {
			stack.set(ModDataComponents.TARGET_ROLE, role);
		}
	}

	/**
	 * Resolves the target role archetype from the player's held scepter.
	 *
	 * @param player The commanding player.
	 * @return The active target MinionRole archetype, or null if unassigned.
	 */
	public static MinionRole getHeldTargetRole(PlayerEntity player) {
		ItemStack stack = getHeldScepter(player);
		return stack.isEmpty() ? null : getTargetRole(stack);
	}

	/**
	 * Resolves the held Command Scepter ItemStack from player's main hand or off hand.
	 *
	 * @param player The commanding player.
	 * @return The held scepter ItemStack, or {@link ItemStack#EMPTY} if neither hand holds one.
	 */
	public static ItemStack getHeldScepter(PlayerEntity player) {
		if (player.getMainHandStack().getItem() instanceof CommandScepterItem) {
			return player.getMainHandStack();
		} else if (player.getOffHandStack().getItem() instanceof CommandScepterItem) {
			return player.getOffHandStack();
		}
		return ItemStack.EMPTY;
	}

	/**
	 * Resolves the target squad filter from the player's held scepter, defaulting to {@link SquadGroup#ALL}.
	 *
	 * @param player The commanding player.
	 * @return The active target SquadGroup.
	 */
	public static SquadGroup getHeldTargetSquad(PlayerEntity player) {
		ItemStack stack = getHeldScepter(player);
		return stack.isEmpty() ? SquadGroup.ALL : getTargetSquad(stack);
	}

	public static final int NO_ACTIVE_PATROL_ROUTE = -1;

	/**
	 * Resolves the active patrol route channel index stored on the scepter.
	 * Returns {@link #NO_ACTIVE_PATROL_ROUTE} ({@code -1}) when explicitly unselected or stack is empty.
	 */
	public static int getActivePatrolRoute(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return NO_ACTIVE_PATROL_ROUTE;
		}
		return stack.getOrDefault(ModDataComponents.ACTIVE_PATROL_ROUTE, 0);
	}

	/**
	 * Sets the active patrol route channel index on the scepter stack.
	 * Any negative value is normalized to {@link #NO_ACTIVE_PATROL_ROUTE} ({@code -1}) to represent unselected state.
	 */
	public static void setActivePatrolRoute(ItemStack stack, int routeId) {
		if (stack == null || stack.isEmpty()) {
			return;
		}
		int clamped = routeId < 0 ? NO_ACTIVE_PATROL_ROUTE : routeId;
		stack.set(ModDataComponents.ACTIVE_PATROL_ROUTE, clamped);
	}

	/**
	 * Cycles the active patrol route channel in sequence across available routes.
	 * Traverses strictly across existing routes in newest-first order, never auto-creating phantom routes.
	 */
	public static int cyclePatrolRoute(ItemStack stack, PlayerEntity player) {
		int current = getActivePatrolRoute(stack);
		List<PatrolRoute> availableRoutes = null;
		if (player != null) {
			if (!player.getWorld().isClient()) {
				availableRoutes = PatrolRouteManager.getInstance().getAllRoutes(player.getUuid());
			} else if (CLIENT_ROUTE_PROVIDER != null) {
				availableRoutes = CLIENT_ROUTE_PROVIDER.getRoutes();
			}
		}

		int next;
		if (availableRoutes != null && !availableRoutes.isEmpty()) {
			List<Integer> ids = availableRoutes.stream().map(PatrolRoute::routeId).toList();
			int idx = ids.indexOf(current);
			if (idx >= 0 && idx < ids.size() - 1) {
				next = ids.get(idx + 1);
			} else {
				next = ids.get(0);
			}
		} else {
			next = 0;
		}

		setActivePatrolRoute(stack, next);

		if (player != null) {
			player.getWorld().playSound(
				null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.BLOCK_NOTE_BLOCK_CHIME, SoundCategory.PLAYERS, 1.0F, 1.0F + (Math.floorMod(next, 5) * 0.15F)
			);
			String routeName = "Route " + (next + 1);
			if (!player.getWorld().isClient()) {
				PatrolRoute r = PatrolRouteManager.getInstance().getRoute(player.getUuid(), next);
				if (r != null) routeName = r.getFormattedName();
			} else {
				PatrolRoute r = null;
				if (availableRoutes != null) {
					for (PatrolRoute route : availableRoutes) {
						if (route.routeId() == next) {
							r = route;
							break;
						}
					}
				}
				if (r != null) {
					routeName = r.getFormattedName();
				} else if (next >= 0 && next < PatrolRoute.CHANNEL_FORMATTED_NAMES.length) {
					routeName = PatrolRoute.CHANNEL_FORMATTED_NAMES[next];
				}
			}
			player.sendMessage(Text.literal("§6✦ Active Patrol Channel: §r" + routeName), true);
		}
		return next;
	}

	/**
	 * Resolves the active blueprint identifier stored in the item's data component.
	 *
	 * @param stack The scepter ItemStack.
	 * @return The active blueprint ID string, defaulting to {@link BlueprintRegistry#WATCHTOWER_ID}.
	 */
	public static String getBlueprintId(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return "";
		}
		return stack.getOrDefault(ModDataComponents.ACTIVE_BLUEPRINT, "");
	}

	/**
	 * Sets the active blueprint identifier on the item stack.
	 *
	 * @param stack       The scepter ItemStack.
	 * @param blueprintId The blueprint identifier string.
	 */
	public static void setBlueprintId(ItemStack stack, String blueprintId) {
		if (stack != null && !stack.isEmpty()) {
			stack.set(ModDataComponents.ACTIVE_BLUEPRINT, Objects.requireNonNull(blueprintId, "blueprintId cannot be null"));
		}
	}

	/**
	 * Cycles to the next custom blueprint in catalog order, playing a bell chime sound
	 * and projecting an action-bar notification.
	 *
	 * @param stack  The scepter ItemStack.
	 * @param player The commanding player.
	 * @param world  The world instance.
	 * @return The newly selected StructureBlueprint, or null if no blueprints exist.
	 */
	public static StructureBlueprint cycleBlueprint(ItemStack stack, PlayerEntity player, World world) {
		String currentId = getBlueprintId(stack);
		StructureBlueprint next = BlueprintRegistry.getNext(currentId);
		if (next == null || next.getBlockCount() == 0) {
			if (player != null) {
				player.sendMessage(Text.literal("§c⚠ No custom blueprints captured yet! Use DESIGN mode to capture one first.§r"), true);
			}
			return null;
		}
		setBlueprintId(stack, next.getId());

		world.playSound(
			null,
			player.getX(),
			player.getY(),
			player.getZ(),
			SoundEvents.BLOCK_NOTE_BLOCK_BELL,
			SoundCategory.PLAYERS,
			1.0F,
			1.2F
		);

		player.sendMessage(
			Text.literal("§b✦ Active Blueprint: §f" + next.getName() + " §7(" + next.getBlockCount() + " blocks)§r"),
			true
		);
		return next;
	}

	/**
	 * Resolves the active blueprint rotation index stored in the item's data component.
	 *
	 * @param stack The scepter ItemStack.
	 * @return Integer rotation index modulo 4 (0 -> 0°, 1 -> 90°, 2 -> 180°, 3 -> 270°).
	 */
	public static int getRotationIndex(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return 0;
		}
		return Math.floorMod(stack.getOrDefault(ModDataComponents.STRUCTURE_ROTATION, 0), 4);
	}

	/**
	 * Sets the active blueprint rotation index on the item stack.
	 *
	 * @param stack         The scepter ItemStack.
	 * @param rotationIndex The rotation index (normalized modulo 4).
	 */
	public static void setRotationIndex(ItemStack stack, int rotationIndex) {
		if (stack != null && !stack.isEmpty()) {
			stack.set(ModDataComponents.STRUCTURE_ROTATION, Math.floorMod(rotationIndex, 4));
		}
	}

	/**
	 * Resolves the active {@link BlockRotation} from the item stack.
	 *
	 * @param stack The scepter ItemStack.
	 * @return The corresponding BlockRotation enum value.
	 */
	public static BlockRotation getRotation(ItemStack stack) {
		int index = getRotationIndex(stack);
		return switch (index) {
			case 1 -> BlockRotation.CLOCKWISE_90;
			case 2 -> BlockRotation.CLOCKWISE_180;
			case 3 -> BlockRotation.COUNTERCLOCKWISE_90;
			default -> BlockRotation.NONE;
		};
	}

	/**
	 * Sets the active {@link BlockRotation} on the item stack.
	 *
	 * @param stack    The scepter ItemStack.
	 * @param rotation The target BlockRotation.
	 */
	public static void setRotation(ItemStack stack, BlockRotation rotation) {
		int index = switch (rotation == null ? BlockRotation.NONE : rotation) {
			case CLOCKWISE_90 -> 1;
			case CLOCKWISE_180 -> 2;
			case COUNTERCLOCKWISE_90 -> 3;
			default -> 0;
		};
		setRotationIndex(stack, index);
	}

	/**
	 * Cycles to the next 90-degree structure rotation (0° -> 90° -> 180° -> 270° -> 0°),
	 * emits a chime sound, and projects an actionbar notification.
	 *
	 * @param stack  The scepter ItemStack.
	 * @param player The commanding player.
	 * @return The newly selected BlockRotation.
	 */
	public static BlockRotation cycleRotation(ItemStack stack, PlayerEntity player) {
		int nextIndex = Math.floorMod(getRotationIndex(stack) + 1, 4);
		setRotationIndex(stack, nextIndex);
		BlockRotation newRot = getRotation(stack);

		if (player != null) {
			if (player.getWorld() != null) {
				player.getWorld().playSound(
					null,
					player.getX(),
					player.getY(),
					player.getZ(),
					SoundEvents.BLOCK_NOTE_BLOCK_CHIME,
					SoundCategory.PLAYERS,
					0.8F,
					1.0F + (nextIndex * 0.15F)
				);
			}
			int degrees = nextIndex * 90;
			player.sendMessage(
				Text.literal("§6🏗 Rotation: §b" + degrees + "° §7(" + newRot.name() + ")§r"),
				true
			);
		}
		return newRot;
	}

	/**
	 * Convenience overload cycling structure rotation with world context.
	 *
	 * @param stack  The scepter ItemStack.
	 * @param player The commanding player.
	 * @param world  The interaction world.
	 * @return The newly selected BlockRotation.
	 */
	public static BlockRotation cycleRotation(ItemStack stack, PlayerEntity player, World world) {
		return cycleRotation(stack, player);
	}
}
