package com.example.client.renderer;

import com.example.client.renderer.ClientConstructionTracker.TargetedMissingBlock;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;

/**
 * Renders a tiny top-left HUD inspector card ONLY while the player is aiming directly at a
 * red missing-resource wireframe cell inside an active placed blueprint (even from afar),
 * showing only that exact targeted block's icon, name, missing count, and blueprint name.
 */
public final class MissingResourceHudRenderer {

	private static final int HUD_X = 8;
	private static final int BASE_HUD_Y = 8;
	private static final int STACK_GAP = 5;
	private static final int PADDING_X = 7;
	private static final int PADDING_Y = 5;
	private static final int ICON_GAP = 5;
	private static final int MAX_PANEL_WIDTH = 220;
	public static final int PANEL_HEIGHT = PADDING_Y * 2 + 20;

	private MissingResourceHudRenderer() {
	}

	public static void register() {
		HudRenderCallback.EVENT.register(MissingResourceHudRenderer::render);
	}

	/**
	 * Returns the top Y coordinate for this card (right beneath {@link StagedBlueprintHudRenderer} when visible).
	 */
	public static int computeHudY(MinecraftClient client) {
		int stagedBottom = StagedBlueprintHudRenderer.getVisibleBottomY(client);
		return stagedBottom > 0 ? (stagedBottom + STACK_GAP) : BASE_HUD_Y;
	}

	/**
	 * Returns the bottom Y pixel of this card when currently visible, or {@code 0}.
	 */
	public static int getVisibleBottomY(MinecraftClient client) {
		if (client == null || client.player == null || client.options.hudHidden || client.currentScreen != null) {
			return 0;
		}
		TargetedMissingBlock targeted = ClientConstructionTracker.getTargetedMissingBlock();
		if (targeted == null || targeted.itemId() == null || targeted.missingCount() <= 0) {
			return 0;
		}
		if (ClientConstructionTracker.getSession(targeted.sessionId()) == null
			|| ClientConstructionTracker.getMissingData(targeted.sessionId()) == null) {
			return 0;
		}
		Item item = Registries.ITEM.getOrEmpty(targeted.itemId()).orElse(Items.AIR);
		if (item == Items.AIR) {
			return 0;
		}
		return computeHudY(client) + PANEL_HEIGHT;
	}

	public static String formatMissingCountLine(int missingCount, String blueprintName) {
		int safeCount = Math.max(1, missingCount);
		String bp = (blueprintName != null && !blueprintName.isBlank()) ? blueprintName : "Blueprint";
		return "§c×" + safeCount + " missing §8· §7" + bp;
	}

	public static float computeMissingPulse() {
		return 0.5F + 0.5F * (float) Math.sin((System.currentTimeMillis() % 1400L) / 1400.0D * Math.PI * 2.0D);
	}

	private static void render(DrawContext context, RenderTickCounter tickCounter) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client == null || client.player == null || client.options.hudHidden || client.currentScreen != null) {
			return;
		}

		TargetedMissingBlock targeted = ClientConstructionTracker.getTargetedMissingBlock();
		if (targeted == null || targeted.itemId() == null || targeted.missingCount() <= 0) {
			return;
		}
		if (ClientConstructionTracker.getSession(targeted.sessionId()) == null
			|| ClientConstructionTracker.getMissingData(targeted.sessionId()) == null) {
			return;
		}

		Item item = Registries.ITEM.getOrEmpty(targeted.itemId()).orElse(Items.AIR);
		if (item == Items.AIR) {
			return;
		}
		ItemStack iconStack = new ItemStack(item);
		String itemTitle = "§f" + item.getName().getString();
		String detailLine = formatMissingCountLine(targeted.missingCount(), targeted.blueprintName());

		TextRenderer tr = client.textRenderer;
		int maxTextWidth = MAX_PANEL_WIDTH - (PADDING_X * 2 + 16 + ICON_GAP);
		int titleW = Math.min(maxTextWidth, tr.getWidth(Text.literal(itemTitle)));
		int detailW = Math.min(maxTextWidth, tr.getWidth(Text.literal(detailLine)));
		int contentW = Math.max(92, Math.max(titleW, detailW));

		int hudY = computeHudY(client);
		int panelW = PADDING_X * 2 + 16 + ICON_GAP + contentW;
		int panelH = PANEL_HEIGHT;

		float pulse = computeMissingPulse();
		int accentR = 255;
		int accentG = Math.round((0.16F + 0.30F * pulse) * 255.0F);
		int accentB = 22;
		int accentSolid = (0xFF << 24) | (accentR << 16) | (accentG << 8) | accentB;
		int borderColor = (0xBB << 24) | (accentR << 16) | (accentG << 8) | accentB;

		// Tiny dark obsidian panel with pulsing crimson/amber accent matching the 3D hologram
		context.fill(HUD_X, hudY, HUD_X + panelW, hudY + panelH, 0xD410131C);
		context.fill(HUD_X, hudY, HUD_X + panelW, hudY + 2, accentSolid);
		context.fill(HUD_X, hudY, HUD_X + 2, hudY + panelH, accentSolid);
		context.drawBorder(HUD_X, hudY, panelW, panelH, borderColor);

		int iconX = HUD_X + PADDING_X;
		int iconY = hudY + (panelH - 16) / 2;
		context.drawItem(iconStack, iconX, iconY);

		int textX = iconX + 16 + ICON_GAP;
		String clampedTitle = clampText(tr, itemTitle, maxTextWidth);
		String clampedDetail = clampText(tr, detailLine, maxTextWidth);
		context.drawTextWithShadow(tr, Text.literal(clampedTitle), textX, hudY + PADDING_Y + 1, 0xFFFFFF);
		context.drawTextWithShadow(tr, Text.literal(clampedDetail), textX, hudY + PADDING_Y + 11, 0xFFFFFF);
	}

	private static String clampText(TextRenderer tr, String raw, int maxWidth) {
		if (tr.getWidth(raw) <= maxWidth) {
			return raw;
		}
		return tr.trimToWidth(raw, Math.max(16, maxWidth - tr.getWidth("..."))) + "...";
	}
}
