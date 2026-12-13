package com.example.mixin.client;

import com.example.client.ExampleModClient;
import com.example.client.renderer.ClientBarrierTracker;
import com.example.client.renderer.ClientBuildCaptureTracker;
import com.example.client.renderer.ClientDesignCaptureTracker;
import com.example.client.renderer.ClientMiningCaptureTracker;
import com.example.client.renderer.ClientProtectedStorageTracker;
import com.example.component.BuildingMode;
import com.example.component.CommandMode;
import com.example.component.MiningMode;
import com.example.item.custom.CommandScepterItem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.Mouse;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.util.InputUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Injects into mouse button & scroll handling so Cmd/Ctrl + Left-Click resets / Barrier chest-filter opens work anywhere
 * (even in open air, beyond block reach, or on macOS where Ctrl+Click is remapped to Right-Click)
 * and Cmd/Ctrl + Scroll adjusts selection height without cycling hotbar slots.
 */
@Mixin(Mouse.class)
public class MouseMixin {

	@Inject(method = "onMouseButton", at = @At("HEAD"), cancellable = true)
	private void onMouseButton(long window, int button, int action, int mods, CallbackInfo ci) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client == null || client.player == null || client.world == null || client.currentScreen != null) {
			return;
		}
		boolean isAttackMouse = client.options != null && client.options.attackKey != null
			? client.options.attackKey.matchesMouse(button)
			: button == GLFW.GLFW_MOUSE_BUTTON_LEFT;
		if (window != client.getWindow().getHandle()
			|| action != GLFW.GLFW_PRESS
			|| !isAttackMouse
			|| !client.mouse.isCursorLocked()) {
			return;
		}

		ItemStack heldScepter = CommandScepterItem.getHeldScepter(client.player);
		if (heldScepter.isEmpty()) {
			return;
		}

		boolean cmdOrCtrlPressed = (mods & GLFW.GLFW_MOD_CONTROL) != 0
			|| (MinecraftClient.IS_SYSTEM_MAC && (mods & GLFW.GLFW_MOD_SUPER) != 0)
			|| ExampleModClient.isCommandOrControlModifierDown(client);
		if (cmdOrCtrlPressed && ExampleModClient.handleCommandModifierLeftClickReset(client, heldScepter)) {
			ci.cancel();
		}
	}

	@Inject(method = "onMouseScroll", at = @At("HEAD"), cancellable = true)
	private void onMouseScroll(long window, double horizontal, double vertical, CallbackInfo ci) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client == null || client.player == null || client.currentScreen != null) {
			return;
		}

		if (window == client.getWindow().getHandle() && vertical != 0.0D) {
			ItemStack stack = CommandScepterItem.getHeldScepter(client.player);
			if (!stack.isEmpty()) {
				CommandMode mode = CommandScepterItem.getMode(stack);
				boolean cmdOrCtrlPressed = InputUtil.isKeyPressed(window, GLFW.GLFW_KEY_LEFT_CONTROL)
					|| InputUtil.isKeyPressed(window, GLFW.GLFW_KEY_RIGHT_CONTROL)
					|| InputUtil.isKeyPressed(window, GLFW.GLFW_KEY_LEFT_SUPER)
					|| InputUtil.isKeyPressed(window, GLFW.GLFW_KEY_RIGHT_SUPER)
					|| Screen.hasControlDown();

				if (cmdOrCtrlPressed) {
					if (mode == CommandMode.DESIGN) {
						int step = (vertical > 0.0D) ? 1 : -1;
						if (Screen.hasShiftDown()) {
							step *= 5;
						}

						int newHeight = ClientDesignCaptureTracker.adjustHeight(step);
						if (newHeight > 0 && ClientDesignCaptureTracker.getPos1() != null && ClientDesignCaptureTracker.getPos2() != null) {
							int minY = Math.min(ClientDesignCaptureTracker.getPos1().getY(), ClientDesignCaptureTracker.getPos2().getY());
							int maxY = Math.max(ClientDesignCaptureTracker.getPos1().getY(), ClientDesignCaptureTracker.getPos2().getY());
							client.player.sendMessage(
								Text.literal("§d✦ Design Box Height: §f" + newHeight + " blocks §8(Y: " + minY + " → " + maxY + ") §8| §7" + ClientDesignCaptureTracker.getDimensionString()),
								true
							);
							client.player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 0.7F, 1.2F);
						}

						ci.cancel(); // Prevent cycling hotbar slots!
					} else if (mode == CommandMode.MINE && CommandScepterItem.getMiningMode(stack) == MiningMode.AREA) {
						int step = (vertical > 0.0D) ? 1 : -1;
						if (Screen.hasShiftDown()) {
							step *= 5;
						}

						int newHeight = ClientMiningCaptureTracker.adjustHeight(step);
						if (newHeight > 0 && ClientMiningCaptureTracker.getPos1() != null && ClientMiningCaptureTracker.getPos2() != null) {
							int minY = Math.min(ClientMiningCaptureTracker.getPos1().getY(), ClientMiningCaptureTracker.getPos2().getY());
							int maxY = Math.max(ClientMiningCaptureTracker.getPos1().getY(), ClientMiningCaptureTracker.getPos2().getY());
							String depthStr = ClientMiningCaptureTracker.isUnderground() ? " §c[↓ " + ClientMiningCaptureTracker.getUndergroundDepth() + "b deep]" : "";
							client.player.sendMessage(
								Text.literal("§6✦ Mining Box Height: §f" + newHeight + " blocks §8(Y: " + minY + " → " + maxY + ")" + depthStr + " §8| §e" + ClientMiningCaptureTracker.getDimensionString()),
								true
							);
							client.player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 0.7F, 1.4F);
						}

						ci.cancel(); // Prevent cycling hotbar slots!
					} else if (mode == CommandMode.BUILD && CommandScepterItem.getBuildingMode(stack) == BuildingMode.AREA) {
						int step = (vertical > 0.0D) ? 1 : -1;
						if (Screen.hasShiftDown()) {
							step *= 5;
						}

						int newHeight = ClientBuildCaptureTracker.adjustHeight(step);
						if (newHeight > 0 && ClientBuildCaptureTracker.getPos1() != null && ClientBuildCaptureTracker.getPos2() != null) {
							int minY = Math.min(ClientBuildCaptureTracker.getPos1().getY(), ClientBuildCaptureTracker.getPos2().getY());
							int maxY = Math.max(ClientBuildCaptureTracker.getPos1().getY(), ClientBuildCaptureTracker.getPos2().getY());
							String depthStr = ClientBuildCaptureTracker.isUnderground() ? " §c[↓ " + ClientBuildCaptureTracker.getUndergroundDepth() + "b deep]" : "";
							client.player.sendMessage(
								Text.literal("§3✦ Build Box Height: §f" + newHeight + " blocks §8(Y: " + minY + " → " + maxY + ")" + depthStr + " §8| §e" + ClientBuildCaptureTracker.getDimensionString()),
								true
							);
							client.player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 0.7F, 1.4F);
						}

						ci.cancel(); // Prevent cycling hotbar slots!
					} else if (mode == CommandMode.BUILD
							&& CommandScepterItem.getBuildingMode(stack) == BuildingMode.BARRIER
							&& !ClientProtectedStorageTracker.isLockChestsMode()) {
						int step = (vertical > 0.0D) ? 1 : -1;
						if (Screen.hasShiftDown()) {
							step *= 5;
						}
						int newHeight = ClientBarrierTracker.adjustHeight(step);
						if (ClientBarrierTracker.hasPendingNodes()) {
							client.player.sendMessage(
								Text.literal("§6✦ Barrier Height: §f" + newHeight + " blocks §8(Y: " + ClientBarrierTracker.getMinY() + " → " + ClientBarrierTracker.getMaxY() + ")"),
								true
							);
							client.player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 0.7F, 1.3F);
						}
						ci.cancel();
					}
				}
			}
		}
	}
}
