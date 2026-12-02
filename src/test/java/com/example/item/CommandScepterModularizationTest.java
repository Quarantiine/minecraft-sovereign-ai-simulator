package com.example.item;

import com.example.component.SquadGroup;
import com.example.item.custom.CommandScepterItem;
import java.io.IOException;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Verifies the modularization of {@link CommandScepterItem} into cohesive subsystem
 * helpers while preserving its public API facade, constants, and null-safe behavior.
 */
public class CommandScepterModularizationTest {

	private static final Path CUSTOM_ITEM_DIR = Path.of("src/main/java/com/example/item/custom");

	@Test
	@DisplayName("Architecture: CommandScepterItem is a concise facade (< 850 lines) backed by 6 bounded subsystem helpers")
	void testModularFileSizesAndStructure() throws IOException {
		Path facadePath = CUSTOM_ITEM_DIR.resolve("CommandScepterItem.java");
		Assertions.assertTrue(Files.exists(facadePath), "CommandScepterItem.java must exist");
		long facadeLines = Files.readAllLines(facadePath).size();
		Assertions.assertTrue(facadeLines < 850,
			"CommandScepterItem.java facade must remain concise (< 850 lines), found: " + facadeLines);

		List<String> extractedModules = List.of(
			"ScepterStateHelper.java",
			"ScepterAreaSelectionHelper.java",
			"ScepterChargeAttackHelper.java",
			"ScepterWorldInteractionHelper.java",
			"ScepterTargetingAndRaycastHelper.java",
			"ScepterCommandDirectiveHelper.java"
		);

		for (String moduleFile : extractedModules) {
			Path modulePath = CUSTOM_ITEM_DIR.resolve(moduleFile);
			Assertions.assertTrue(Files.exists(modulePath), moduleFile + " must exist");
			long lineCount = Files.readAllLines(modulePath).size();
			Assertions.assertTrue(lineCount > 0 && lineCount < 1000,
				moduleFile + " must stay well-bounded (< 1000 lines), found: " + lineCount);
		}
	}

	@Test
	@DisplayName("Facade contract: constants, null-safe delegation, debounce round-trips, and reflective API remain intact")
	void testFacadeConstantsDelegationAndDebounce() throws NoSuchMethodException {
		Assertions.assertEquals(64.0D, CommandScepterItem.MINION_COMMAND_RADIUS);
		Assertions.assertEquals(350L, CommandScepterItem.DESIGN_CLICK_DEBOUNCE_MS);
		Assertions.assertEquals(350L, CommandScepterItem.MINE_CLICK_DEBOUNCE_MS);
		Assertions.assertEquals(350L, CommandScepterItem.BUILD_CLICK_DEBOUNCE_MS);
		Assertions.assertEquals(Identifier.of("c", "bosses"), CommandScepterItem.C_BOSSES.id());

		// Null-safe delegating predicates
		Assertions.assertFalse(CommandScepterItem.isBossEntity(null));
		Assertions.assertFalse(CommandScepterItem.isRecruitableMob(null));
		Assertions.assertFalse(CommandScepterItem.isTargetableEntity(null, null));
		Assertions.assertFalse(CommandScepterItem.isSectorTargetableEntity(null, null));
		Assertions.assertFalse(CommandScepterItem.isRaycastInteractableEntity(null, null));
		Assertions.assertFalse(CommandScepterItem.isPlayerOverWater(null, null));
		Assertions.assertFalse(CommandScepterItem.isClientWaypoint(null, null));

		// Debounce round-trips via facade
		CommandScepterItem.resetDesignClickDebounce();
		Assertions.assertFalse(CommandScepterItem.isDesignClickDebounced());
		CommandScepterItem.recordDesignClick();
		Assertions.assertTrue(CommandScepterItem.isDesignClickDebounced());
		CommandScepterItem.resetDesignClickDebounce();
		Assertions.assertFalse(CommandScepterItem.isDesignClickDebounced());

		CommandScepterItem.resetMineClickDebounce();
		Assertions.assertFalse(CommandScepterItem.isMineClickDebounced());
		CommandScepterItem.recordMineClick();
		Assertions.assertTrue(CommandScepterItem.isMineClickDebounced());
		CommandScepterItem.resetMineClickDebounce();
		Assertions.assertFalse(CommandScepterItem.isMineClickDebounced());

		CommandScepterItem.resetBuildClickDebounce();
		Assertions.assertFalse(CommandScepterItem.isBuildClickDebounced());
		CommandScepterItem.recordBuildClick();
		Assertions.assertTrue(CommandScepterItem.isBuildClickDebounced());
		CommandScepterItem.resetBuildClickDebounce();
		Assertions.assertFalse(CommandScepterItem.isBuildClickDebounced());

		// Reflective surface verification for methods that depend on World/ItemStack/Entity types
		assertPublicStatic("getMode", ItemStack.class);
		assertPublicStatic("getDesignPos1", ItemStack.class);
		assertPublicStatic("getMinePos1", ItemStack.class);
		assertPublicStatic("getBuildPos1", ItemStack.class);
		assertPublicStatic("isWithinSector", LivingEntity.class, double.class, double.class, double.class);
		assertPublicStatic("isPlayerOverWater", World.class, PlayerEntity.class);
		assertPublicStatic("isSectorTargetableEntity", PlayerEntity.class, Entity.class);
		assertPublicStatic("executeRetreat", PlayerEntity.class, World.class);
		assertPublicStatic("executeGroundWaypointPing", PlayerEntity.class, World.class, BlockPos.class, SquadGroup.class);
	}

	private static void assertPublicStatic(String name, Class<?>... params) throws NoSuchMethodException {
		var method = CommandScepterItem.class.getMethod(name, params);
		Assertions.assertTrue(Modifier.isPublic(method.getModifiers()) && Modifier.isStatic(method.getModifiers()),
			"CommandScepterItem." + name + " must remain public static");
	}
}
