package com.example.client.renderer;

import com.example.client.ClientKeybindLabels;
import com.example.component.BuildingMode;
import com.example.component.CommandMode;
import com.example.component.MiningMode;
import com.example.item.custom.CommandScepterItem;
import com.example.item.custom.ScepterKeybindLabels;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;

/**
 * Renders a compact top-right HUD control & keybind reference card while holding
 * the Command Scepter in any Build, Design, or Area Mining mode prior to confirmation.
 */
public final class BuildModeControlsHudRenderer {

	private static final int MARGIN_X = 8;
	private static final int MARGIN_Y = 8;
	private static final int PADDING_X = 7;
	private static final int PADDING_Y = 6;
	private static final int LINE_STEP = 10;

	private BuildModeControlsHudRenderer() {}

	public static void register() {
		HudRenderCallback.EVENT.register(BuildModeControlsHudRenderer::render);
	}

	public static List<String> buildControlLines(
		CommandMode mode,
		BuildingMode buildingMode,
		MiningMode miningMode,
		boolean hasBlueprintSelected,
		boolean isStaged,
		boolean isMac
	) {
		return buildControlLines(mode, buildingMode, miningMode, hasBlueprintSelected, isStaged, isMac, false);
	}

	public static List<String> buildControlLines(
		CommandMode mode,
		BuildingMode buildingMode,
		MiningMode miningMode,
		boolean hasBlueprintSelected,
		boolean isStaged,
		boolean isMac,
		boolean lockChestsMode
	) {
		return buildControlLines(
			mode,
			buildingMode,
			miningMode,
			hasBlueprintSelected,
			isStaged,
			isMac,
			lockChestsMode
				? ClientProtectedStorageTracker.ChestInteractMode.LOCKED
				: ClientProtectedStorageTracker.ChestInteractMode.OFF
		);
	}

	public static List<String> buildControlLines(
		CommandMode mode,
		BuildingMode buildingMode,
		MiningMode miningMode,
		boolean hasBlueprintSelected,
		boolean isStaged,
		boolean isMac,
		ClientProtectedStorageTracker.ChestInteractMode chestInteractMode
	) {
		return buildControlLines(
			mode,
			buildingMode,
			miningMode,
			hasBlueprintSelected,
			isStaged,
			chestInteractMode,
			ScepterKeybindLabels.defaults(isMac)
		);
	}

	public static List<String> buildControlLines(
		CommandMode mode,
		BuildingMode buildingMode,
		MiningMode miningMode,
		boolean hasBlueprintSelected,
		boolean isStaged,
		ClientProtectedStorageTracker.ChestInteractMode chestInteractMode,
		ScepterKeybindLabels.Snapshot keyLabels
	) {
		if (mode == null) {
			return List.of();
		}
		ClientProtectedStorageTracker.ChestInteractMode barrierInteractMode =
			(chestInteractMode != null) ? chestInteractMode : ClientProtectedStorageTracker.ChestInteractMode.OFF;
		ScepterKeybindLabels.Snapshot keys = keyLabels != null ? keyLabels : ScepterKeybindLabels.defaults(false);
		String modKey = keys.modKey();
		String lc = keys.attackShort();
		String rc = keys.useShort();
		String sneak = keys.sneak();
		String hub = keys.hub();
		String rot = keys.retreat();
		List<String> lines = new ArrayList<>();

		if (mode == CommandMode.BUILD) {
			BuildingMode bMode = buildingMode != null ? buildingMode : BuildingMode.BLUEPRINT;
			switch (bMode) {
				case BLUEPRINT -> {
					if (isStaged) {
						// StagedBlueprintHudRenderer on the top-left already displays full staged status & controls;
						// suppress the top-right controls card so two redundant HUD boxes never appear together.
						return List.of();
					} else if (!hasBlueprintSelected) {
						lines.add("§b✦ BUILD: UNSELECTED");
						lines.add("§7" + rc + " unfinished blueprint: Manage");
						lines.add("§7" + rc + " elsewhere: Vanilla pass-through");
						lines.add("§e" + hub + " / " + sneak + "+" + rc + " §7Pick Blueprint");
					} else {
						lines.add("§b✦ BUILD: BLUEPRINT");
						lines.add("§a" + rc + " §7Stage Preview   §e" + rot + " §7Rotate");
						lines.add("§e" + modKey + "+G §7Grid   §e" + hub + " §7Hub / Unselect");
					}
				}
				case AREA -> {
					lines.add("§3✦ BUILD: AREA MODE");
					lines.add("§e" + lc + " §7Set Pos1/Pos2   §c" + modKey + "+" + lc + " §7Reset");
					lines.add("§eArrows §7Move XZ   §e" + modKey + "+↑↓ §7Move Y");
					lines.add("§e[ / ] §7Height ±1   §e" + modKey + "+[ ] §7±5");
					lines.add("§e" + rot + " §7Rotate Facing   §a" + rc + " §7Confirm & 3D");
				}
				case BARRIER -> {
					if (barrierInteractMode == ClientProtectedStorageTracker.ChestInteractMode.TAKE_ONLY) {
						lines.add("§6📥 BARRIER: TAKE-ONLY");
						lines.add("§e" + lc + " §7Toggle Take-Only ↔ Open");
						lines.add("§e" + rc + " §7Open Chest Normally");
						lines.add("§b" + modKey + "+" + lc + " Chest §7Filter / Drain Chests");
						lines.add("§aGreen §7Open  §6Amber §7Take-Only  §cRed §7Locked");
						lines.add("§8Barrier edits & reset paused (Off in Hub)");
					} else if (barrierInteractMode == ClientProtectedStorageTracker.ChestInteractMode.LOCKED) {
						lines.add("§c🔒 BARRIER: LOCK CHESTS");
						lines.add("§e" + lc + " §7Toggle Locked ↔ Open");
						lines.add("§e" + rc + " §7Open Chest Normally");
						lines.add("§b" + modKey + "+" + lc + " Chest §7Filter Allowed Items");
						lines.add("§aGreen §7Open  §6Amber §7Take-Only  §cRed §7Locked");
						lines.add("§8Barrier edits & reset paused (Off in Hub)");
					} else {
						lines.add("§6✦ BUILD: BARRIER");
						lines.add("§e" + lc + " §7Place / Move   §aChest " + lc + " §7→ Open");
						lines.add("§e" + rc + " §7Remove / Seal (≥2)   §c" + modKey + "+" + lc + " §7Reset");
						lines.add("§b" + modKey + "+" + lc + " Chest §7Filter / Drain Chests");
					}
				}
			}
		} else if (mode == CommandMode.DESIGN) {
			lines.add("§d✦ DESIGN CAPTURE");
			lines.add("§e" + lc + " §7Set Pos1/Pos2   §c" + modKey + "+" + lc + " §7Reset");
			lines.add("§eArrows §7Move XZ   §e" + modKey + "+↑↓ §7Move Y");
			lines.add("§e[ / ] §7Height ±1   §e" + modKey + "+[ ] §7±5");
			lines.add("§a" + rc + " §7Capture Blueprint");
		} else if (mode == CommandMode.MINE && miningMode == MiningMode.AREA) {
			lines.add("§e✦ MINE: AREA QUARRY");
			lines.add("§e" + lc + " §7Set Pos1/Pos2   §c" + modKey + "+" + lc + " §7Reset");
			lines.add("§eArrows §7Move XZ   §e" + modKey + "+↑↓ §7Move Y");
			lines.add("§e[ / ] §7Height ±1   §e" + modKey + "+[ ] §7±5");
			lines.add("§a" + rc + " §7Curate & Confirm Quarry");
		} else if (mode == CommandMode.PATHWAY) {
			lines.add("§3✦ PATHWAY: PATROL ROUTE");
			lines.add("§e" + lc + " §7Place / Click Box to Move");
			lines.add("§c" + modKey + "+" + lc + " §7Reset   §e" + rc + " §7Remove / Seal (≥2)");
			lines.add("§eMinion " + rc + " §7Assign Route   §eIdle " + rc + " Air §7Cycle");
		} else if (mode == CommandMode.FOLLOW) {
			lines.add("§a✦ FOLLOW MODE");
			lines.add("§a" + modKey + "+" + rc + " §7Follow Squad   §c" + modKey + "+" + lc + " §7Deselect");
			lines.add("§e" + rc + " Block §7Waypoint Ping   §eHold " + rc + " §7Rally / Attack");
			lines.add("§e" + sneak + "+" + rc + " / " + hub + " §7Command Hub");
		} else if (mode == CommandMode.STAY) {
			lines.add("§e✦ STAY MODE");
			lines.add("§e" + modKey + "+" + rc + " §7Hold Squad     §c" + modKey + "+" + lc + " §7Deselect");
			lines.add("§e" + rc + " Block §7Waypoint Ping   §eHold " + rc + " §7Rally / Attack");
			lines.add("§e" + sneak + "+" + rc + " / " + hub + " §7Command Hub");
		}

		if (!lines.isEmpty()) {
			if (mode != CommandMode.DEFAULT) {
				lines.add("§e" + sneak + "+" + lc + " Minion §7Follow Minion (Leader)");
			}
			List<String> legendParts = new ArrayList<>();
			if (keys.usesLcLegend()) {
				legendParts.add("LC=Left Click");
			}
			if (keys.usesRcLegend()) {
				legendParts.add("RC=Right Click");
			}
			legendParts.add(keys.isMac() ? "Cmd=Command/Ctrl" : "Ctrl=Control Key");
			lines.add("§8" + String.join("  ", legendParts));
		}

		return lines;
	}

	public static int resolveBorderColor(CommandMode mode, BuildingMode buildingMode, boolean isStaged) {
		if (mode == CommandMode.FOLLOW) return 0xFF22C55E;
		if (mode == CommandMode.STAY) return 0xFFEAB308;
		if (mode == CommandMode.DESIGN) return 0xFFD946EF;
		if (mode == CommandMode.MINE) return 0xFFFF9800;
		if (mode == CommandMode.PATHWAY) return 0xFF00E5FF;
		if (mode == CommandMode.BUILD) {
			if (buildingMode == BuildingMode.AREA) return 0xFF00E5FF;
			if (buildingMode == BuildingMode.BARRIER) return 0xFFE2B007;
			return isStaged ? 0xFFE2B007 : 0xFF38BDF8;
		}
		return 0xFF3A4E63;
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

		CommandMode mode = CommandScepterItem.getMode(scepter);
		BuildingMode buildingMode = CommandScepterItem.getBuildingMode(scepter);
		MiningMode miningMode = CommandScepterItem.getMiningMode(scepter);
		String bpId = CommandScepterItem.getBlueprintId(scepter);
		boolean hasBp = bpId != null && !bpId.isBlank();
		boolean isStaged = ClientStagedBlueprintTracker.isActiveForPlayer(client.player);

		List<String> lines = buildControlLines(
			mode, buildingMode, miningMode, hasBp, isStaged,
			ClientProtectedStorageTracker.getChestInteractMode(),
			ClientKeybindLabels.captureCurrent(client)
		);
		if (lines.isEmpty()) {
			return;
		}

		TextRenderer tr = client.textRenderer;
		int maxW = 0;
		for (String line : lines) {
			int w = tr.getWidth(line);
			if (w > maxW) maxW = w;
		}

		int boxW = maxW + (PADDING_X * 2);
		int boxH = (lines.size() * LINE_STEP) + (PADDING_Y * 2) - 2;
		int screenW = client.getWindow().getScaledWidth();
		int x = Math.max(8, screenW - boxW - MARGIN_X);
		int y = MARGIN_Y;

		context.fill(x, y, x + boxW, y + boxH, 0xCC0D141E);
		context.drawBorder(x, y, boxW, boxH, resolveBorderColor(mode, buildingMode, isStaged));

		for (int i = 0; i < lines.size(); i++) {
			context.drawTextWithShadow(tr, Text.literal(lines.get(i)), x + PADDING_X, y + PADDING_Y + (i * LINE_STEP), 0xFFFFFF);
		}
	}
}
