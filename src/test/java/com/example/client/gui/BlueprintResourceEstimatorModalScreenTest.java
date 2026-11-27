package com.example.client.gui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Regression tests for {@link BlueprintResourceEstimatorModalScreen} pagination layout.
 */
public class BlueprintResourceEstimatorModalScreenTest {

	private static final Path SOURCE_PATH = Path.of(
		"src/client/java/com/example/client/gui/BlueprintResourceEstimatorModalScreen.java"
	);

	@Test
	@DisplayName("Page indicator is horizontally and vertically centered between prev and next buttons")
	void testPageIndicatorCenteredBetweenPaginationButtons() throws IOException {
		String source = Files.readString(SOURCE_PATH);

		Assertions.assertEquals(370, BlueprintResourceEstimatorModalScreen.WINDOW_WIDTH);
		int prevRightEdge = 130 + 20;
		int nextLeftEdge = 220;
		int midpoint = (prevRightEdge + nextLeftEdge) / 2;
		Assertions.assertEquals(BlueprintResourceEstimatorModalScreen.WINDOW_WIDTH / 2, midpoint);
		Assertions.assertTrue(
			nextLeftEdge - prevRightEdge >= 60,
			"Expected sufficient horizontal clearance between prevPageBtn and nextPageBtn"
		);

		Assertions.assertTrue(
			source.contains(".dimensions(startX + 130, pageControlsY, 20, 18)"),
			"Expected prevPageBtn at startX + 130 with size 20x18"
		);
		Assertions.assertTrue(
			source.contains(".dimensions(startX + 220, pageControlsY, 20, 18)"),
			"Expected nextPageBtn at startX + 220 with size 20x18"
		);
		Assertions.assertTrue(
			source.contains("startX + WINDOW_WIDTH / 2,\n\t\t\tstartY + 193,"),
			"Expected Page indicator to be centered at startX + WINDOW_WIDTH / 2 and startY + 193"
		);
		Assertions.assertFalse(
			source.contains("startX + 160,\n\t\t\tstartY + 190,"),
			"Buggy offset startX + 160, startY + 190 must not be present"
		);
	}
}
