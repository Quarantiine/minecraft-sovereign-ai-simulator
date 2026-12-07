package com.example.client.renderer;

import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit tests validating ClientBuildCaptureTracker state management,
 * unified height/depth adjustments, underground transitions, and orientation controls.
 */
public class ClientBuildCaptureTrackerTest {

	@BeforeEach
	void setUp() {
		ClientBuildCaptureTracker.clear();
	}

	@Test
	@DisplayName("Tracker initializes empty with incomplete selection")
	void testInitialState() {
		Assertions.assertNull(ClientBuildCaptureTracker.getPos1());
		Assertions.assertNull(ClientBuildCaptureTracker.getPos2());
		Assertions.assertFalse(ClientBuildCaptureTracker.hasPos1());
		Assertions.assertFalse(ClientBuildCaptureTracker.hasPos2());
		Assertions.assertFalse(ClientBuildCaptureTracker.hasCompleteSelection());
		Assertions.assertEquals(0, ClientBuildCaptureTracker.getSizeX());
		Assertions.assertEquals(0, ClientBuildCaptureTracker.getSizeY());
		Assertions.assertEquals(0, ClientBuildCaptureTracker.getSizeZ());
		Assertions.assertEquals(0L, ClientBuildCaptureTracker.getVolume());
		Assertions.assertNull(ClientBuildCaptureTracker.getBlockBox());
		Assertions.assertNull(ClientBuildCaptureTracker.getBox());
		Assertions.assertFalse(ClientBuildCaptureTracker.isUnderground());
		Assertions.assertEquals(0, ClientBuildCaptureTracker.getUndergroundDepth());
		Assertions.assertEquals("Incomplete Selection", ClientBuildCaptureTracker.getDimensionString());
	}

	@Test
	@DisplayName("Unified height adjustment expands above ground and transitions underground when decreasing past 1")
	void testUnifiedHeightAndUndergroundAdjustment() {
		BlockPos p1 = new BlockPos(10, 64, 10);
		BlockPos p2 = new BlockPos(20, 64, 20); // Height = 1 at baseline 64

		ClientBuildCaptureTracker.setPos1(p1);
		ClientBuildCaptureTracker.setPos2(p2);

		Assertions.assertEquals(1, ClientBuildCaptureTracker.getSizeY());
		Assertions.assertFalse(ClientBuildCaptureTracker.isUnderground());
		Assertions.assertEquals(0, ClientBuildCaptureTracker.getUndergroundDepth());

		// Expand upward by 5 -> height = 6
		int hAbove = ClientBuildCaptureTracker.adjustHeight(5);
		Assertions.assertEquals(6, hAbove);
		Assertions.assertEquals(6, ClientBuildCaptureTracker.getSizeY());
		Assertions.assertFalse(ClientBuildCaptureTracker.isUnderground());
		Assertions.assertEquals(0, ClientBuildCaptureTracker.getUndergroundDepth());

		// Shrink down by 5 -> back to baseline height 1 (Y: 64 -> 64)
		int hBase = ClientBuildCaptureTracker.adjustHeight(-5);
		Assertions.assertEquals(1, hBase);
		Assertions.assertEquals(1, ClientBuildCaptureTracker.getSizeY());
		Assertions.assertFalse(ClientBuildCaptureTracker.isUnderground());

		// First downward press past 1 shifts the 1-block plane onto the top ground layer (Y: 63 -> 63)
		int hUnder1 = ClientBuildCaptureTracker.adjustHeight(-1);
		Assertions.assertEquals(1, hUnder1);
		Assertions.assertEquals(1, ClientBuildCaptureTracker.getSizeY());
		Assertions.assertEquals(63, ClientBuildCaptureTracker.getPos1().getY());
		Assertions.assertEquals(63, ClientBuildCaptureTracker.getPos2().getY());
		Assertions.assertTrue(ClientBuildCaptureTracker.isUnderground());
		Assertions.assertEquals(1, ClientBuildCaptureTracker.getUndergroundDepth());

		// Subsequent downward presses keep top anchored at 63 and expand bottom deeper (Y: 59 -> 63, height 5)
		int hUnder5 = ClientBuildCaptureTracker.adjustHeight(-4);
		Assertions.assertEquals(5, hUnder5);
		Assertions.assertEquals(5, ClientBuildCaptureTracker.getSizeY());
		Assertions.assertEquals(63, Math.max(ClientBuildCaptureTracker.getPos1().getY(), ClientBuildCaptureTracker.getPos2().getY()));
		Assertions.assertEquals(59, Math.min(ClientBuildCaptureTracker.getPos1().getY(), ClientBuildCaptureTracker.getPos2().getY()));
		Assertions.assertTrue(ClientBuildCaptureTracker.isUnderground());
		Assertions.assertEquals(5, ClientBuildCaptureTracker.getUndergroundDepth());

		// Pull back up by 5 blocks -> 4 pull to [63..63], 1 pops back onto baseline [64..64]
		int hPullBase = ClientBuildCaptureTracker.adjustHeight(5);
		Assertions.assertEquals(1, hPullBase);
		Assertions.assertEquals(1, ClientBuildCaptureTracker.getSizeY());
		Assertions.assertEquals(64, ClientBuildCaptureTracker.getPos1().getY());
		Assertions.assertFalse(ClientBuildCaptureTracker.isUnderground());
		Assertions.assertEquals(0, ClientBuildCaptureTracker.getUndergroundDepth());

		// Pull up further by 3 blocks -> expands above ground (height = 4, Y: 64 -> 67)
		int hAboveCross = ClientBuildCaptureTracker.adjustHeight(3);
		Assertions.assertEquals(4, hAboveCross);
		Assertions.assertEquals(4, ClientBuildCaptureTracker.getSizeY());
		Assertions.assertFalse(ClientBuildCaptureTracker.isUnderground());
	}

	@Test
	@DisplayName("Underground depth clamps to MAX_HEIGHT (96) and transitions cleanly")
	void testUndergroundClampingAndCrossover() {
		BlockPos p1 = new BlockPos(0, 64, 0);
		BlockPos p2 = new BlockPos(10, 64, 10);
		ClientBuildCaptureTracker.setCorners(p1, p2);

		// Dig deeply underground by 500 blocks -> drops top to 63, clamped to MAX_HEIGHT (96): [-32..63]
		int deepClamped = ClientBuildCaptureTracker.adjustHeight(-500);
		Assertions.assertEquals(ClientBuildCaptureTracker.MAX_HEIGHT, deepClamped);
		Assertions.assertTrue(ClientBuildCaptureTracker.isUnderground());
		Assertions.assertEquals(96, ClientBuildCaptureTracker.getUndergroundDepth());
		Assertions.assertEquals(63, Math.max(ClientBuildCaptureTracker.getPos1().getY(), ClientBuildCaptureTracker.getPos2().getY()));

		// Pull back up by 100 -> 95 to [63..63], 1 to [64..64], 4 above ground -> [64..68] (height 5)
		int pulledUp = ClientBuildCaptureTracker.adjustHeight(100);
		Assertions.assertEquals(5, pulledUp);
		Assertions.assertFalse(ClientBuildCaptureTracker.isUnderground());
		Assertions.assertEquals(0, ClientBuildCaptureTracker.getUndergroundDepth());

		// Explicit setHeight clamps to 1 minimum
		int clampedMin = ClientBuildCaptureTracker.setHeight(0);
		Assertions.assertEquals(1, clampedMin);
		Assertions.assertEquals(1, ClientBuildCaptureTracker.getSizeY());
	}

	@Test
	@DisplayName("Replacing top layer at Y=50 isolates layer 50 from Y=51, preserves cap on setHeight, and handles edge cases")
	void testReplaceTopLayerEdgeCases() {
		// Clicking top of Y=50 sets initial box on air layer Y=51
		ClientBuildCaptureTracker.setCorners(new BlockPos(0, 51, 0), new BlockPos(10, 51, 10));

		// 1st step down targets only layer 50 ([50..50]), NOT [50..51]
		Assertions.assertEquals(1, ClientBuildCaptureTracker.adjustHeight(-1));
		Assertions.assertEquals(50, ClientBuildCaptureTracker.getPos1().getY());
		Assertions.assertEquals(50, ClientBuildCaptureTracker.getPos2().getY());
		Assertions.assertTrue(ClientBuildCaptureTracker.isUnderground());

		// setHeight while underground keeps top capped at 50 and expands downward
		Assertions.assertEquals(4, ClientBuildCaptureTracker.setHeight(4));
		Assertions.assertEquals(50, Math.max(ClientBuildCaptureTracker.getPos1().getY(), ClientBuildCaptureTracker.getPos2().getY()));
		Assertions.assertEquals(47, Math.min(ClientBuildCaptureTracker.getPos1().getY(), ClientBuildCaptureTracker.getPos2().getY()));

		// Bulk -5 shift from surface [51..51] drops to [46..50]
		ClientBuildCaptureTracker.setCorners(new BlockPos(0, 51, 0), new BlockPos(10, 51, 10));
		Assertions.assertEquals(5, ClientBuildCaptureTracker.adjustHeight(-5));
		Assertions.assertEquals(50, Math.max(ClientBuildCaptureTracker.getPos1().getY(), ClientBuildCaptureTracker.getPos2().getY()));
		Assertions.assertEquals(46, Math.min(ClientBuildCaptureTracker.getPos1().getY(), ClientBuildCaptureTracker.getPos2().getY()));

		// Partial selection (only Pos1 set at 51) stepping -1 drops cleanly to [50..50] and +1 returns to [51..51]
		ClientBuildCaptureTracker.clear();
		ClientBuildCaptureTracker.setPos1(new BlockPos(5, 51, 5));
		Assertions.assertEquals(1, ClientBuildCaptureTracker.adjustHeight(-1));
		Assertions.assertEquals(50, ClientBuildCaptureTracker.getPos1().getY());
		Assertions.assertEquals(50, ClientBuildCaptureTracker.getPos2().getY());
		Assertions.assertEquals(1, ClientBuildCaptureTracker.adjustHeight(1));
		Assertions.assertEquals(51, ClientBuildCaptureTracker.getPos1().getY());
		Assertions.assertEquals(51, ClientBuildCaptureTracker.getPos2().getY());

		// Bedrock world bottom (-64) cannot shift below -64
		ClientBuildCaptureTracker.setCorners(new BlockPos(0, -64, 0), new BlockPos(5, -64, 5));
		Assertions.assertEquals(1, ClientBuildCaptureTracker.adjustHeight(-5));
		Assertions.assertEquals(-64, ClientBuildCaptureTracker.getPos1().getY());
		Assertions.assertEquals(-64, ClientBuildCaptureTracker.getPos2().getY());

		// Sky limit (319) clamps upward expansion and spanned boxes never exceed MAX_HEIGHT
		AreaSelectionHeightHelper.CornerPair skyClamped = AreaSelectionHeightHelper.adjustHeight(
			new BlockPos(0, 315, 0),
			new BlockPos(5, 315, 5),
			315,
			20,
			ClientBuildCaptureTracker.MAX_HEIGHT,
			-64,
			319
		);
		Assertions.assertEquals(319, Math.max(skyClamped.pos1().getY(), skyClamped.pos2().getY()));

		AreaSelectionHeightHelper.CornerPair spannedClamped = AreaSelectionHeightHelper.adjustHeight(
			new BlockPos(0, 0, 0),
			new BlockPos(5, 90, 5),
			10,
			20,
			ClientBuildCaptureTracker.MAX_HEIGHT,
			-64,
			319
		);
		Assertions.assertEquals(95, Math.max(spannedClamped.pos1().getY(), spannedClamped.pos2().getY()));
	}

	@Test
	@DisplayName("Orientation and half cycle functionality preserves custom facing across modal open")
	void testOrientationAndHalfSettings() {
		ClientBuildCaptureTracker.clear();
		Assertions.assertFalse(ClientBuildCaptureTracker.hasCustomFacing());

		ClientBuildCaptureTracker.setDefaultFacingIfUnset(Direction.WEST);
		Assertions.assertEquals(Direction.WEST, ClientBuildCaptureTracker.getFacing());
		Assertions.assertFalse(ClientBuildCaptureTracker.hasCustomFacing());

		ClientBuildCaptureTracker.cycleFacing();
		Assertions.assertEquals(Direction.NORTH, ClientBuildCaptureTracker.getFacing());
		Assertions.assertTrue(ClientBuildCaptureTracker.hasCustomFacing());

		// Opening the modal when custom facing was already picked via [R] must NOT overwrite it
		ClientBuildCaptureTracker.setDefaultFacingIfUnset(Direction.SOUTH);
		Assertions.assertEquals(Direction.NORTH, ClientBuildCaptureTracker.getFacing());

		ClientBuildCaptureTracker.setInvertedHalf(false);
		Assertions.assertFalse(ClientBuildCaptureTracker.isInvertedHalf());
		ClientBuildCaptureTracker.toggleInvertedHalf();
		Assertions.assertTrue(ClientBuildCaptureTracker.isInvertedHalf());
		ClientBuildCaptureTracker.setInvertedHalf(false);
	}
}
