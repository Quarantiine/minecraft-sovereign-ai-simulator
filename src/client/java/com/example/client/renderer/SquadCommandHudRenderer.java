package com.example.client.renderer;

import com.example.component.BuildingMode;
import com.example.component.CommandMode;
import com.example.component.MiningMode;
import com.example.component.SquadGroup;
import com.example.item.custom.CommandScepterItem;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;

/**
 * Renders a persistent squad channel and active command mode indicator just above the hotbar
 * whenever the player holds the Command Scepter in an active mode.
 */
public final class SquadCommandHudRenderer {

	private SquadCommandHudRenderer() {}

	public static void register() {
		HudRenderCallback.EVENT.register(SquadCommandHudRenderer::render);
	}

	public static String formatSquadHudLabel(SquadGroup squad) {
		SquadGroup safe = squad != null ? squad : SquadGroup.ALL;
		if (safe == SquadGroup.ALL) {
			return safe.getColorCode() + "⚑ COMMANDING: ALL SQUADS";
		}
		String numeral = switch (safe) {
			case ALPHA -> "I";
			case BRAVO -> "II";
			case CHARLIE -> "III";
			case DELTA -> "IV";
			default -> "";
		};
		return safe.getColorCode() + "⚑ COMMANDING: " + safe.getDisplayName().toUpperCase() + " [" + numeral + "] §8• §eFILTERED";
	}

	public static String formatModeBadge(CommandMode mode, BuildingMode buildingMode, MiningMode miningMode) {
		CommandMode safeMode = mode != null ? mode : CommandMode.DEFAULT;
		if (safeMode == CommandMode.BUILD) {
			BuildingMode bMode = buildingMode != null ? buildingMode : BuildingMode.BLUEPRINT;
			String sub = switch (bMode) {
				case BLUEPRINT -> "BLUEPRINT";
				case AREA -> "AREA";
				case BARRIER -> "BARRIER";
			};
			return bMode.getColorCode() + "MODE: BUILD (" + sub + ")";
		}
		if (safeMode == CommandMode.MINE) {
			MiningMode mMode = miningMode != null ? miningMode : MiningMode.AREA;
			String sub = mMode == MiningMode.DIRECT ? "DIRECT" : "AREA";
			return mMode.getColorCode() + "MODE: MINE (" + sub + ")";
		}
		return safeMode.getColorCode() + "MODE: " + safeMode.getDisplayName().toUpperCase();
	}

	public static String formatSquadHudLabel(SquadGroup squad, CommandMode mode, BuildingMode buildingMode, MiningMode miningMode) {
		return formatSquadHudLabel(squad) + " §8| " + formatModeBadge(mode, buildingMode, miningMode);
	}

	public static int resolveBorderColor(SquadGroup squad) {
		SquadGroup safe = squad != null ? squad : SquadGroup.ALL;
		Integer colorVal = safe.getFormatting() != null ? safe.getFormatting().getColorValue() : null;
		return colorVal != null ? (0xFF000000 | colorVal) : 0xFFFFFFFF;
	}

	public static boolean isVisible(MinecraftClient client) {
		if (client == null || client.player == null || client.options.hudHidden || client.currentScreen != null) {
			return false;
		}
		ItemStack scepter = CommandScepterItem.getHeldScepter(client.player);
		return !scepter.isEmpty() && CommandScepterItem.getMode(scepter) != CommandMode.DEFAULT;
	}

	/**
	 * Vertical Y translation applied to vanilla's action-bar / Arcane Build Flight overlay
	 * so it sits cleanly above the Commanding Squads & Mode HUD banner.
	 */
	public static float getOverlayLiftOffset(MinecraftClient client) {
		if (!isVisible(client)) {
			return 0.0F;
		}
		boolean survivalBars = !client.player.isCreative() && !client.player.isSpectator();
		return survivalBars ? -18.0F : -10.0F;
	}

	private static void render(DrawContext context, RenderTickCounter tickCounter) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (!isVisible(client)) {
			return;
		}

		ItemStack scepter = CommandScepterItem.getHeldScepter(client.player);
		CommandMode mode = CommandScepterItem.getMode(scepter);
		BuildingMode buildingMode = CommandScepterItem.getBuildingMode(scepter);
		MiningMode miningMode = CommandScepterItem.getMiningMode(scepter);
		SquadGroup squad = CommandScepterItem.getTargetSquad(scepter);
		String label = formatSquadHudLabel(squad, mode, buildingMode, miningMode);

		TextRenderer tr = client.textRenderer;
		int textW = tr.getWidth(label);
		int boxW = textW + 14;
		int boxH = 14;

		int screenW = client.getWindow().getScaledWidth();
		int screenH = client.getWindow().getScaledHeight();
		int x = (screenW - boxW) / 2;
		boolean survivalBars = !client.player.isCreative() && !client.player.isSpectator();
		int bottomOffset = survivalBars ? 53 : 36;
		int y = screenH - bottomOffset - boxH;

		context.fill(x, y, x + boxW, y + boxH, 0xCC0D141E);
		context.drawBorder(x, y, boxW, boxH, resolveBorderColor(squad));
		context.drawTextWithShadow(tr, Text.literal(label), x + 7, y + 3, 0xFFFFFF);
	}
}
