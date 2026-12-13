package com.example.client.renderer;

import com.example.component.BuildingMode;
import com.example.component.CommandMode;
import com.example.component.MiningMode;
import com.example.item.custom.CommandScepterItem;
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
		if (mode == null) {
			return List.of();
		}
		ClientProtectedStorageTracker.ChestInteractMode barrierInteractMode =
			(chestInteractMode != null) ? chestInteractMode : ClientProtectedStorageTracker.ChestInteractMode.OFF;
		String modKey = isMac ? "Cmd" : "Ctrl";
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
						lines.add("§7RC passes through to vanilla");
						lines.add("§eV / Shift+RC §7Pick Blueprint");
					} else {
						lines.add("§b✦ BUILD: BLUEPRINT");
						lines.add("§aRC §7Stage Preview   §eR §7Rotate");
						lines.add("§e" + modKey + "+G §7Grid   §eV §7Hub / Unselect");
					}
				}
				case AREA -> {
					lines.add("§3✦ BUILD: AREA MODE");
					lines.add("§eLC §7Set Pos1/Pos2   §c" + modKey + "+LC §7Reset");
					lines.add("§eArrows §7Move XZ   §e" + modKey + "+↑↓ §7Move Y");
					lines.add("§e[ / ] §7Height ±1   §e" + modKey + "+[ ] §7±5");
					lines.add("§eR §7Rotate Facing   §aRC §7Confirm & 3D");
				}
				case BARRIER -> {
					if (barrierInteractMode == ClientProtectedStorageTracker.ChestInteractMode.TAKE_ONLY) {
						lines.add("§6📥 BARRIER: TAKE-ONLY");
						lines.add("§eLC §7Toggle Take-Only ↔ Open");
						lines.add("§eRC §7Open Chest Normally");
						lines.add("§b" + modKey + "+RC Chest §7Filter Allowed Items");
						lines.add("§aGreen §7Open  §6Amber §7Take-Only  §cRed §7Locked");
						lines.add("§8Barrier edits paused (Switch to Off in Hub)");
					} else if (barrierInteractMode == ClientProtectedStorageTracker.ChestInteractMode.LOCKED) {
						lines.add("§c🔒 BARRIER: LOCK CHESTS");
						lines.add("§eLC §7Toggle Locked ↔ Open");
						lines.add("§eRC §7Open Chest Normally");
						lines.add("§b" + modKey + "+RC Chest §7Filter Allowed Items");
						lines.add("§aGreen §7Open  §6Amber §7Take-Only  §cRed §7Locked");
						lines.add("§8Barrier edits paused (Switch to Off in Hub)");
					} else {
						lines.add("§6✦ BUILD: BARRIER");
						lines.add("§eLC §7Place / Move   §c" + modKey + "+LC §7Reset Nodes");
						lines.add("§eRC §7Remove / Seal (≥2)   §e[ / ] §7±1 / ±5");
						lines.add("§b" + modKey + "+RC Chest §7Filter Allowed Items");
					}
				}
			}
		} else if (mode == CommandMode.DESIGN) {
			lines.add("§d✦ DESIGN CAPTURE");
			lines.add("§eLC §7Set Pos1/Pos2   §c" + modKey + "+LC §7Reset");
			lines.add("§eArrows §7Move XZ   §e" + modKey + "+↑↓ §7Move Y");
			lines.add("§e[ / ] §7Height ±1   §e" + modKey + "+[ ] §7±5");
			lines.add("§aRC §7Capture Blueprint");
		} else if (mode == CommandMode.MINE && miningMode == MiningMode.AREA) {
			lines.add("§e✦ MINE: AREA QUARRY");
			lines.add("§eLC §7Set Pos1/Pos2   §c" + modKey + "+LC §7Reset");
			lines.add("§eArrows §7Move XZ   §e" + modKey + "+↑↓ §7Move Y");
			lines.add("§e[ / ] §7Height ±1   §e" + modKey + "+[ ] §7±5");
			lines.add("§aRC §7Curate & Confirm Quarry");
		} else if (mode == CommandMode.PATHWAY) {
			lines.add("§3✦ PATHWAY: PATROL ROUTE");
			lines.add("§eLC §7Place / Click Box to Move");
			lines.add("§c" + modKey + "+LC §7Reset   §eRC §7Remove / Seal (≥2)");
			lines.add("§eMinion RC §7Assign Route   §eIdle RC Air §7Cycle");
		} else if (mode == CommandMode.FOLLOW) {
			lines.add("§a✦ FOLLOW MODE");
			lines.add("§a" + modKey + "+RC §7Follow Squad   §c" + modKey + "+LC §7Deselect");
			lines.add("§eRC Block §7Waypoint Ping   §eHold RC §7Rally / Attack");
			lines.add("§eShift+RC / V §7Command Hub");
		} else if (mode == CommandMode.STAY) {
			lines.add("§e✦ STAY MODE");
			lines.add("§e" + modKey + "+RC §7Hold Squad     §c" + modKey + "+LC §7Deselect");
			lines.add("§eRC Block §7Waypoint Ping   §eHold RC §7Rally / Attack");
			lines.add("§eShift+RC / V §7Command Hub");
		}

		if (!lines.isEmpty()) {
			String modDesc = isMac ? "Cmd=Command/Ctrl" : "Ctrl=Control Key";
			lines.add("§8LC=Left Click  RC=Right Click  " + modDesc);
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
			mode, buildingMode, miningMode, hasBp, isStaged, MinecraftClient.IS_SYSTEM_MAC,
			ClientProtectedStorageTracker.getChestInteractMode()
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
