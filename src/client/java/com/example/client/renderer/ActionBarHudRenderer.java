package com.example.client.renderer;

import java.util.List;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

/**
 * Renders Minecraft / Sovereign Action Bar pop-up messages as a compact, dark obsidian
 * card in the top-left corner, automatically stacked below {@link StagedBlueprintHudRenderer}
 * and {@link MissingResourceHudRenderer} whenever either is active.
 */
public final class ActionBarHudRenderer {

	public static final int HUD_X = 8;
	public static final int BASE_HUD_Y = 8;
	public static final int STACK_GAP = 5;
	private static final int PADDING_X = 7;
	private static final int PADDING_Y = 5;
	private static final int LINE_STEP = 10;
	private static final int MAX_LINES = 4;
	private static final int MAX_PANEL_WIDTH = 232;
	private static final long FLIGHT_SUPPRESS_DURATION_MS = 3500L;

	private static long suppressFlightStatusUntilMs = 0L;

	private ActionBarHudRenderer() {
	}

	/**
	 * Computes the top Y coordinate so this card cleanly stacks underneath any active
	 * top-left {@link StagedBlueprintHudRenderer} or {@link MissingResourceHudRenderer} panel.
	 */
	public static int computeStackTopY(int stagedBottomY, int missingBottomY) {
		int below = Math.max(stagedBottomY, missingBottomY);
		return below > 0 ? (below + STACK_GAP) : BASE_HUD_Y;
	}

	/**
	 * Returns true when {@code msg} is an ambient periodic flight status banner from
	 * {@link com.example.client.BuildFlightManager} (which must yield to real alerts/notices).
	 */
	public static boolean isFlightStatusMessage(Text msg) {
		if (msg == null) return false;
		String raw = msg.getString();
		return raw.contains("Arcane Build Flight")
			|| raw.contains("Quarry Aerial Surveyor")
			|| raw.contains("Architect Aerial Surveyor");
	}

	/**
	 * Returns true when {@code msg} is a benign flight-exit transition notice ("Safe Descent Engaged")
	 * that should display without blocking a subsequent re-entry flight banner if the player lands and flies again quickly.
	 */
	public static boolean isFlightTransitionNotice(Text msg) {
		if (msg == null) return false;
		return msg.getString().contains("Safe Descent Engaged");
	}

	/**
	 * Called before {@code InGameHud.setOverlayMessage} applies a new message.
	 * Real alerts temporarily pause ambient flight banners so confirmations and warnings stay visible.
	 *
	 * @return {@code true} if the message should be accepted, {@code false} if an ambient flight banner should yield.
	 */
	public static boolean shouldAcceptOverlayMessage(Text message) {
		return shouldAcceptOverlayMessageAt(message, System.currentTimeMillis());
	}

	public static boolean shouldAcceptOverlayMessageAt(Text message, long nowMs) {
		if (message == null || message.getString().isBlank()) {
			return true;
		}
		if (isFlightStatusMessage(message)) {
			return nowMs >= suppressFlightStatusUntilMs;
		}
		if (isFlightTransitionNotice(message)) {
			return true;
		}
		suppressFlightStatusUntilMs = nowMs + FLIGHT_SUPPRESS_DURATION_MS;
		return true;
	}

	public static void resetFlightSuppressionForTesting() {
		suppressFlightStatusUntilMs = 0L;
	}

	/**
	 * Resolves a semantic accent ARGB color from the message content or vanilla record tint flag.
	 */
	public static int resolveAccentColor(Text message, boolean overlayTinted, long nowMs) {
		if (overlayTinted) {
			float hue = ((nowMs % 3000L) / 3000.0F);
			return 0xFF000000 | MathHelper.hsvToRgb(hue, 0.72F, 1.0F);
		}
		if (message == null) {
			return 0xFF38BDF8;
		}
		String s = message.getString();
		if (s.contains("⚠") || s.contains("§c") || s.contains("Deleted") || s.contains("Cleared") || s.contains("Cannot")) {
			return 0xFFEF4444;
		}
		if (s.contains("✔") || s.contains("§a") || s.contains("Safe Descent") || s.contains("Sealed")) {
			return 0xFF22C55E;
		}
		if (s.contains("§6") || s.contains("§e") || s.contains("Quarry") || s.contains("Barrier")) {
			return 0xFFE2B007;
		}
		if (s.contains("§d") || s.contains("Architect")) {
			return 0xFFC084FC;
		}
		return 0xFF38BDF8;
	}

	/**
	 * Renders the top-left stacked Action Bar pop-up card from {@link com.example.mixin.client.InGameHudMixin}.
	 */
	public static void renderOverlayCard(
		DrawContext context,
		MinecraftClient client,
		Text overlayMessage,
		int overlayRemaining,
		boolean overlayTinted,
		RenderTickCounter tickCounter
	) {
		if (context == null || client == null || client.player == null || client.options.hudHidden) {
			return;
		}
		if (overlayMessage == null || overlayRemaining <= 0 || overlayMessage.getString().isBlank()) {
			return;
		}

		float tickDelta = tickCounter != null ? tickCounter.getTickDelta(false) : 0.0F;
		float fadeRemaining = Math.max(0.0F, (float) overlayRemaining - tickDelta);
		int alpha = MathHelper.clamp((int) (fadeRemaining * 255.0F / 20.0F), 0, 255);
		if (alpha <= 8) {
			return;
		}

		TextRenderer tr = client.textRenderer;
		int screenW = client.getWindow().getScaledWidth();
		int screenH = client.getWindow().getScaledHeight();

		int maxPanelW = Math.min(MAX_PANEL_WIDTH, Math.max(120, (screenW / 2) - 16));
		int maxTextW = Math.max(40, maxPanelW - PADDING_X * 2);
		List<OrderedText> wrapped = tr.wrapLines(overlayMessage, maxTextW);
		if (wrapped.isEmpty()) {
			return;
		}
		int shownLines = Math.min(MAX_LINES, wrapped.size());
		int widest = 84;
		for (int i = 0; i < shownLines; i++) {
			int w = tr.getWidth(wrapped.get(i));
			if (w > widest) {
				widest = w;
			}
		}

		int panelW = Math.min(maxPanelW, widest + PADDING_X * 2);
		int panelH = PADDING_Y * 2 + shownLines * LINE_STEP - 1;

		int stagedBottom = StagedBlueprintHudRenderer.getVisibleBottomY(client);
		int missingBottom = MissingResourceHudRenderer.getVisibleBottomY(client);
		int hudY = computeStackTopY(stagedBottom, missingBottom);
		hudY = Math.min(hudY, Math.max(BASE_HUD_Y, screenH - panelH - BASE_HUD_Y));

		int bgAlpha = (int) (alpha * 0.83F);
		int bgColor = (bgAlpha << 24) | 0x10131C;
		int accentRgb = resolveAccentColor(overlayMessage, overlayTinted, System.currentTimeMillis()) & 0x00FFFFFF;
		int accentSolid = (alpha << 24) | accentRgb;
		int borderAlpha = (int) (alpha * 0.72F);
		int borderColor = (borderAlpha << 24) | accentRgb;

		context.fill(HUD_X, hudY, HUD_X + panelW, hudY + panelH, bgColor);
		context.fill(HUD_X, hudY, HUD_X + panelW, hudY + 2, accentSolid);
		context.fill(HUD_X, hudY, HUD_X + 2, hudY + panelH, accentSolid);
		context.drawBorder(HUD_X, hudY, panelW, panelH, borderColor);

		int textColor = (alpha << 24) | 0x00FFFFFF;
		int curY = hudY + PADDING_Y + 1;
		for (int i = 0; i < shownLines; i++) {
			OrderedText line = wrapped.get(i);
			context.drawTextWithShadow(tr, line, HUD_X + PADDING_X, curY, textColor);
			curY += LINE_STEP;
		}
	}
}
