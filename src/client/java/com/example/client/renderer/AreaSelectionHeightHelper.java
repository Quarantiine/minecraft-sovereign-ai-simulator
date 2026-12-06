package com.example.client.renderer;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;

/**
 * Shared vertical bounds calculation helpers for Build Area and Mine Area selections.
 * Supports bi-directional height adjustment where stepping downward past the 1-block baseline
 * layer shifts the top plane down once onto {@code baseY - 1} before expanding downward,
 * letting players cleanly target, skim, or replace the top ground layer on its own.
 */
public final class AreaSelectionHeightHelper {

	private AreaSelectionHeightHelper() {}

	record CornerPair(BlockPos pos1, BlockPos pos2) {}

	public static boolean isWithinConfiguredAreaLimits(int sizeX, int sizeY, int sizeZ, long volume) {
		int maxDim = Math.min(ClientBuildCaptureTracker.MAX_DIMENSION, com.example.client.config.ClientServerConfigTracker.getMaxAreaDimension());
		int maxH = Math.min(ClientBuildCaptureTracker.MAX_HEIGHT, com.example.client.config.ClientServerConfigTracker.getMaxAreaHeight());
		int maxVol = Math.min(ClientBuildCaptureTracker.MAX_VOLUME, com.example.client.config.ClientServerConfigTracker.getMaxAreaVolume());
		return sizeX <= maxDim && sizeY <= maxH && sizeZ <= maxDim && volume <= maxVol;
	}

	static int getWorldBottomY() {
		try {
			MinecraftClient mc = MinecraftClient.getInstance();
			if (mc != null && mc.world != null) {
				return mc.world.getBottomY();
			}
		} catch (Throwable ignored) {
		}
		return -64;
	}

	static int getWorldTopY() {
		try {
			MinecraftClient mc = MinecraftClient.getInstance();
			if (mc != null && mc.world != null) {
				return mc.world.getTopY() - 1;
			}
		} catch (Throwable ignored) {
		}
		return 319;
	}

	static CornerPair adjustHeight(BlockPos pos1, BlockPos pos2, int baseY, int delta, int maxHeight) {
		return adjustHeight(pos1, pos2, baseY, delta, maxHeight, getWorldBottomY(), getWorldTopY());
	}

	static CornerPair adjustHeight(
		BlockPos pos1,
		BlockPos pos2,
		int baseY,
		int delta,
		int maxHeight,
		int worldBottom,
		int worldTop
	) {
		if (pos1 == null && pos2 == null) {
			return new CornerPair(null, null);
		}

		BlockPos effectivePos1 = pos1 != null ? pos1 : pos2;
		BlockPos effectivePos2 = pos2 != null ? pos2 : effectivePos1;

		int minY = Math.min(effectivePos1.getY(), effectivePos2.getY());
		int maxY = Math.max(effectivePos1.getY(), effectivePos2.getY());

		if (minY >= baseY) {
			int maxAllowedAbove = Math.min(worldTop, minY + maxHeight - 1);
			if (delta > 0) {
				maxY = Math.min(maxAllowedAbove, maxY + delta);
			} else if (delta < 0) {
				int canShrinkAbove = maxY - minY;
				int absDelta = -delta;
				if (absDelta <= canShrinkAbove) {
					maxY -= absDelta;
				} else {
					int remaining = absDelta - canShrinkAbove;
					int distanceToSurface = (minY - baseY) + 1;
					if (remaining < distanceToSurface) {
						maxY = minY - remaining;
						minY = maxY;
					} else {
						int surfaceY = baseY - 1;
						if (surfaceY < worldBottom) {
							maxY = Math.max(worldBottom, Math.min(minY, worldBottom));
							minY = maxY;
						} else {
							int deeperSteps = remaining - distanceToSurface;
							maxY = surfaceY;
							int minAllowedUnderground = Math.max(worldBottom, surfaceY - maxHeight + 1);
							minY = Math.max(minAllowedUnderground, surfaceY - deeperSteps);
						}
					}
				}
			}
		} else if (maxY < baseY) {
			int surfaceY = Math.max(worldBottom, Math.min(maxY, baseY - 1));
			if (delta < 0) {
				int minAllowedUnderground = Math.max(worldBottom, surfaceY - maxHeight + 1);
				minY = Math.max(minAllowedUnderground, minY + delta);
				maxY = surfaceY;
			} else if (delta > 0) {
				int canPullUp = surfaceY - minY;
				if (delta <= canPullUp) {
					minY += delta;
					maxY = surfaceY;
				} else {
					int remaining = delta - canPullUp;
					int distanceToBase = baseY - surfaceY;
					if (remaining < distanceToBase) {
						minY = surfaceY + remaining;
						maxY = minY;
					} else {
						int aboveSteps = remaining - distanceToBase;
						minY = baseY;
						int maxAllowedAbove = Math.min(worldTop, baseY + maxHeight - 1);
						maxY = Math.min(maxAllowedAbove, baseY + aboveSteps);
					}
				}
			}
		} else {
			// Selection spans both below and above baseY
			if (delta > 0) {
				int maxAllowedAbove = Math.min(worldTop, minY + maxHeight - 1);
				maxY = Math.min(maxAllowedAbove, maxY + delta);
			} else if (delta < 0) {
				int canShrinkAbove = maxY - baseY;
				int absDelta = -delta;
				if (absDelta <= canShrinkAbove) {
					maxY -= absDelta;
				} else {
					int remaining = absDelta - canShrinkAbove;
					int droppedTop = Math.max(worldBottom, baseY - 1);
					maxY = Math.max(minY, droppedTop);
					int minAllowedUnderground = Math.max(worldBottom, maxY - maxHeight + 1);
					minY = Math.max(minAllowedUnderground, minY - (remaining - 1));
				}
			}
		}

		if (pos1 == null || pos2 == null) {
			return (delta >= 0)
				? new CornerPair(new BlockPos(effectivePos1.getX(), minY, effectivePos1.getZ()), new BlockPos(effectivePos1.getX(), maxY, effectivePos1.getZ()))
				: new CornerPair(new BlockPos(effectivePos1.getX(), maxY, effectivePos1.getZ()), new BlockPos(effectivePos1.getX(), minY, effectivePos1.getZ()));
		}

		return reassignCornerY(effectivePos1, effectivePos2, minY, maxY);
	}

	static CornerPair setHeight(BlockPos pos1, BlockPos pos2, int baseY, int targetHeight, int maxHeight) {
		return setHeight(pos1, pos2, baseY, targetHeight, maxHeight, getWorldBottomY(), getWorldTopY());
	}

	static CornerPair setHeight(
		BlockPos pos1,
		BlockPos pos2,
		int baseY,
		int targetHeight,
		int maxHeight,
		int worldBottom,
		int worldTop
	) {
		if (pos1 == null || pos2 == null) {
			return new CornerPair(pos1, pos2);
		}
		int clampedHeight = Math.max(1, Math.min(maxHeight, targetHeight));
		int currentMinY = Math.min(pos1.getY(), pos2.getY());
		int currentMaxY = Math.max(pos1.getY(), pos2.getY());
		boolean underground = currentMinY < baseY && currentMaxY <= baseY;

		int minY;
		int maxY;
		if (underground) {
			int surfaceTop = (currentMaxY < baseY) ? currentMaxY : Math.max(worldBottom, baseY - 1);
			maxY = Math.max(worldBottom, surfaceTop);
			minY = Math.max(worldBottom, maxY - clampedHeight + 1);
		} else {
			minY = Math.max(worldBottom, Math.min(baseY, currentMinY));
			maxY = Math.min(worldTop, minY + clampedHeight - 1);
		}

		return reassignCornerY(pos1, pos2, minY, maxY);
	}

	private static CornerPair reassignCornerY(BlockPos pos1, BlockPos pos2, int minY, int maxY) {
		if (pos1.getY() >= pos2.getY()) {
			return new CornerPair(
				new BlockPos(pos1.getX(), maxY, pos1.getZ()),
				new BlockPos(pos2.getX(), minY, pos2.getZ())
			);
		}
		return new CornerPair(
			new BlockPos(pos1.getX(), minY, pos1.getZ()),
			new BlockPos(pos2.getX(), maxY, pos2.getZ())
		);
	}
}
