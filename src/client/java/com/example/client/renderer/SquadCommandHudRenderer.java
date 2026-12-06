package com.example.client.renderer;

import com.example.component.CommandMode;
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
 * Renders a persistent squad channel indicator just above the hotbar whenever the player
 * holds the Command Scepter so it is always obvious which squad is receiving commands.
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

	public static int resolveBorderColor(SquadGroup squad) {
		SquadGroup safe = squad != null ? squad : SquadGroup.ALL;
		Integer colorVal = safe.getFormatting() != null ? safe.getFormatting().getColorValue() : null;
		return colorVal != null ? (0xFF000000 | colorVal) : 0xFFFFFFFF;
	}

	private static void render(DrawContext context, RenderTickCounter tickCounter) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client == null || client.player == null || client.options.hudHidden || client.currentScreen != null) {
			return;
		}

		ItemStack scepter = CommandScepterItem.getHeldScepter(client.player);
		if (scepter.isEmpty()) {
			return;
		}
		if (CommandScepterItem.getMode(scepter) == CommandMode.DEFAULT) {
			return;
		}

		SquadGroup squad = CommandScepterItem.getTargetSquad(scepter);
		String label = formatSquadHudLabel(squad);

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
