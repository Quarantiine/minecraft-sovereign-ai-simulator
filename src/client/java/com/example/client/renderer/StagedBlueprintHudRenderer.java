package com.example.client.renderer;

import com.example.blueprint.BlueprintRegistry;
import com.example.blueprint.StructureBlueprint;
import com.example.item.custom.CommandScepterItem;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/**
 * Renders the top-left HUD control & coordinate card while a blueprint is staged in
 * {@code BUILD -> BLUEPRINT} mode, waiting for arrow-key fine positioning and second-click confirmation.
 */
public final class StagedBlueprintHudRenderer {

	private static final int HUD_X = 8;
	private static final int HUD_Y = 8;
	private static final int PADDING_X = 8;
	private static final int PADDING_Y = 7;
	private static final int LINE_STEP = 11;
	private static final int LINE_COUNT = 6;
	public static final int PANEL_HEIGHT = PADDING_Y * 2 + (LINE_COUNT * LINE_STEP) + 3;

	private StagedBlueprintHudRenderer() {
	}

	/**
	 * Registers the HUD overlay callback with Fabric's {@link HudRenderCallback}.
	 */
	public static void register() {
		HudRenderCallback.EVENT.register(StagedBlueprintHudRenderer::render);
	}

	/**
	 * Returns the bottom Y pixel of the staged blueprint card when currently visible, or {@code 0}.
	 */
	public static int getVisibleBottomY(MinecraftClient client) {
		if (client == null || client.player == null || client.options.hudHidden || client.currentScreen != null) {
			return 0;
		}
		if (!ClientStagedBlueprintTracker.isActiveForPlayer(client.player)) {
			return 0;
		}
		ItemStack scepterStack = CommandScepterItem.getHeldScepter(client.player);
		if (scepterStack.isEmpty()) {
			return 0;
		}
		String bpId = ClientStagedBlueprintTracker.getStagedBlueprintId();
		if (BlueprintRegistry.get(bpId).isEmpty() || ClientStagedBlueprintTracker.getEffectiveAnchorPos() == null) {
			return 0;
		}
		return HUD_Y + PANEL_HEIGHT;
	}

	private static void render(DrawContext context, RenderTickCounter tickCounter) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client == null || client.player == null || client.options.hudHidden || client.currentScreen != null) {
			return;
		}
		if (!ClientStagedBlueprintTracker.isActiveForPlayer(client.player)) {
			return;
		}

		ItemStack scepterStack = CommandScepterItem.getHeldScepter(client.player);
		if (scepterStack.isEmpty()) {
			return;
		}

		String bpId = ClientStagedBlueprintTracker.getStagedBlueprintId();
		StructureBlueprint raw = BlueprintRegistry.get(bpId).orElse(null);
		if (raw == null) {
			return;
		}
		BlockRotation rotation = CommandScepterItem.getRotation(scepterStack);
		StructureBlueprint rotated = raw.rotate(rotation);
		int angle = CommandScepterItem.getRotationIndex(scepterStack) * 90;

		BlockPos anchor = ClientStagedBlueprintTracker.getEffectiveAnchorPos();
		if (anchor == null) {
			return;
		}

		Direction cameraFacing = client.gameRenderer != null && client.gameRenderer.getCamera() != null && client.gameRenderer.getCamera().isReady()
			? Direction.fromRotation(client.gameRenderer.getCamera().getYaw())
			: client.player.getHorizontalFacing();
		String facingName = cameraFacing.asString().toUpperCase();

		int ox = ClientStagedBlueprintTracker.getOffsetX();
		int oy = ClientStagedBlueprintTracker.getOffsetY();
		int oz = ClientStagedBlueprintTracker.getOffsetZ();

		double dist = Math.sqrt(client.player.squaredDistanceTo(
			anchor.getX() + 0.5D,
			anchor.getY() + 0.5D,
			anchor.getZ() + 0.5D
		));
		String distColor = dist > 118.0D ? "§c" : "§a";

		String lineHeader = "§6✦ STAGED BLUEPRINT  §e[LOCKED]";
		String lineName = "§f" + rotated.getName() + " §8(" + rotated.getSizeX() + "×" + rotated.getSizeY() + "×" + rotated.getSizeZ() + " | " + angle + "°)";
		String lineOffset = String.format("§bOffset: §fΔX %s%d  ΔY %s%d  ΔZ %s%d",
			ox > 0 ? "+" : "", ox,
			oy > 0 ? "+" : "", oy,
			oz > 0 ? "+" : "", oz);
		String lineAnchor = "§7Anchor: §f" + anchor.getX() + ", " + anchor.getY() + ", " + anchor.getZ()
			+ "  §8|  " + distColor + String.format("%.0fm", dist) + " §8(" + facingName + ")";
		com.example.item.custom.ScepterKeybindLabels.Snapshot keys = com.example.client.ClientKeybindLabels.captureCurrent(client);
		String verticalMod = keys.modKey();
		String lineControls1 = "§e↑↓←→ §7NudgeXZ (Facing)   §e" + verticalMod + "+↑↓ §7Height Y";
		String lineControls2 = "§e" + keys.retreat() + " §7Rotate 90°   §e" + verticalMod + "+G §7Grid   §a" + keys.useShort() + " §7Confirm   §cEsc §7Cancel";

		TextRenderer tr = client.textRenderer;
		String[] lines = new String[] {
			lineHeader,
			lineName,
			lineOffset,
			lineAnchor,
			lineControls1,
			lineControls2
		};

		int maxTextWidth = 180;
		for (String line : lines) {
			int w = tr.getWidth(Text.literal(line));
			if (w > maxTextWidth) {
				maxTextWidth = w;
			}
		}

		int panelW = maxTextWidth + PADDING_X * 2;
		int panelH = PADDING_Y * 2 + (lines.length * LINE_STEP) + 3;

		// Top-left dark slate panel with warm gold lock border
		context.fill(HUD_X, HUD_Y, HUD_X + panelW, HUD_Y + panelH, 0xD80D1420);
		context.fill(HUD_X, HUD_Y, HUD_X + panelW, HUD_Y + 2, 0xFFE2B007); // Top accent bar
		context.fill(HUD_X, HUD_Y, HUD_X + 2, HUD_Y + panelH, 0xFFE2B007); // Left accent bar
		context.drawBorder(HUD_X, HUD_Y, panelW, panelH, 0x99E2B007);

		// Subtle divider before control hints
		int dividerY = HUD_Y + PADDING_Y + (4 * LINE_STEP) - 2;
		context.fill(HUD_X + PADDING_X, dividerY, HUD_X + panelW - PADDING_X, dividerY + 1, 0x44FFFFFF);

		int textY = HUD_Y + PADDING_Y;
		for (int i = 0; i < lines.length; i++) {
			int drawY = i >= 4 ? textY + 3 : textY;
			context.drawTextWithShadow(tr, Text.literal(lines[i]), HUD_X + PADDING_X, drawY, 0xFFFFFF);
			textY += LINE_STEP;
		}
	}
}
