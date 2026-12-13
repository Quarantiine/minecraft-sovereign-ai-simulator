package com.example.client;

import com.example.item.custom.ScepterKeybindLabels;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.Locale;

/**
 * Resolves live Minecraft and mod keybindings into concise, human-readable UI labels
 * for HUD overlays, world holograms, tooltips, actionbars, and modal screens.
 */
public final class ClientKeybindLabels {

	/**
	 * Pair of compact HUD shorthand (e.g., {@code LC}, {@code MB4}, {@code F}) and full prose label
	 * (e.g., {@code Left-Click}, {@code MB4}, {@code F}).
	 */
	public record KeyPair(String shortLabel, String fullLabel) {
	}

	private ClientKeybindLabels() {
	}

	/**
	 * Captures the current keybind labels from the active {@link MinecraftClient} instance,
	 * safely falling back to defaults when client options or mod keybinds are unavailable.
	 */
	public static ScepterKeybindLabels.Snapshot captureCurrent(MinecraftClient client) {
		boolean isMac = MinecraftClient.IS_SYSTEM_MAC;
		ScepterKeybindLabels.Snapshot fallback = ScepterKeybindLabels.defaults(isMac);
		if (client == null || client.options == null) {
			return fallback;
		}

		KeyPair attack = resolvePair(client.options.attackKey, fallback.attackShort(), fallback.attackFull());
		KeyPair use = resolvePair(client.options.useKey, fallback.useShort(), fallback.useFull());
		String sneak = resolveSingle(client.options.sneakKey, fallback.sneak());
		String jump = resolveSingle(client.options.jumpKey, fallback.jump());
		String hub = resolveSingle(ExampleModClient.getCommandHubKey(), fallback.hub());
		String retreat = resolveSingle(ExampleModClient.getRetreatKey(), fallback.retreat());
		String tacticalCamera = resolveSingle(ExampleModClient.getTacticalCameraKey(), fallback.tacticalCamera());

		return new ScepterKeybindLabels.Snapshot(
			attack.shortLabel(),
			attack.fullLabel(),
			use.shortLabel(),
			use.fullLabel(),
			sneak,
			jump,
			hub,
			retreat,
			tacticalCamera,
			isMac ? "Cmd" : "Ctrl",
			isMac
		);
	}

	/**
	 * Convenience accessor returning live client labels via {@link MinecraftClient#getInstance()}.
	 */
	public static ScepterKeybindLabels.Snapshot get() {
		MinecraftClient client = null;
		try {
			client = MinecraftClient.getInstance();
		} catch (Throwable ignored) {
		}
		return captureCurrent(client);
	}

	/**
	 * Resolves both compact and full labels from a live {@link KeyBinding}.
	 */
	public static KeyPair resolvePair(KeyBinding binding, String defaultShort, String defaultFull) {
		if (binding == null) {
			return new KeyPair(defaultShort, defaultFull);
		}
		try {
			if (binding.isUnbound()) {
				return new KeyPair("Unbound", "Unbound");
			}
			InputUtil.Key bound = KeyBindingHelper.getBoundKeyOf(binding);
			Text localized = binding.getBoundKeyLocalizedText();
			String localizedStr = localized != null ? localized.getString() : "";
			return formatKeyLabels(
				bound != null ? bound.getCategory() : InputUtil.Type.KEYSYM,
				bound != null ? bound.getCode() : GLFW.GLFW_KEY_UNKNOWN,
				localizedStr
			);
		} catch (Throwable ignored) {
			return new KeyPair(defaultShort, defaultFull);
		}
	}

	/**
	 * Resolves a single normalized label for keyboard-oriented bindings (e.g., {@code Shift}, {@code Space}, {@code V}, {@code R}, {@code MB4}).
	 */
	public static String resolveSingle(KeyBinding binding, String fallback) {
		if (binding == null) {
			return fallback;
		}
		KeyPair pair = resolvePair(binding, fallback, fallback);
		return pair.shortLabel();
	}

	/**
	 * Formats an input binding category, GLFW code, and localized display text into concise
	 * {@code (shortLabel, fullLabel)} strings.
	 *
	 * <p>Package-public and pure so JUnit tests can verify all mouse, keyboard, modifier,
	 * and unbound permutations without requiring a GLFW window.
	 */
	public static KeyPair formatKeyLabels(InputUtil.Type type, int code, String localizedName) {
		if (code == GLFW.GLFW_KEY_UNKNOWN) {
			return new KeyPair("Unbound", "Unbound");
		}
		if (type == InputUtil.Type.MOUSE) {
			return switch (code) {
				case GLFW.GLFW_MOUSE_BUTTON_LEFT -> new KeyPair("LC", "Left-Click");
				case GLFW.GLFW_MOUSE_BUTTON_RIGHT -> new KeyPair("RC", "Right-Click");
				case GLFW.GLFW_MOUSE_BUTTON_MIDDLE -> new KeyPair("MC", "Middle-Click");
				default -> {
					String mb = "MB" + (code + 1);
					yield new KeyPair(mb, mb);
				}
			};
		}

		String normalized = normalizeKeyName(type, code, localizedName);
		return new KeyPair(normalized, normalized);
	}

	private static String normalizeKeyName(InputUtil.Type type, int code, String localizedName) {
		if (type == InputUtil.Type.KEYSYM) {
			switch (code) {
				case GLFW.GLFW_KEY_LEFT_SHIFT, GLFW.GLFW_KEY_RIGHT_SHIFT -> {
					return "Shift";
				}
				case GLFW.GLFW_KEY_SPACE -> {
					return "Space";
				}
				case GLFW.GLFW_KEY_ESCAPE -> {
					return "Esc";
				}
				default -> {
				}
			}
		}

		String trimmed = localizedName != null ? localizedName.trim() : "";
		if (trimmed.isEmpty() || trimmed.startsWith("key.keyboard.") || trimmed.startsWith("key.mouse.") || trimmed.startsWith("scancode.")) {
			if (type == InputUtil.Type.KEYSYM && code >= GLFW.GLFW_KEY_A && code <= GLFW.GLFW_KEY_Z) {
				return String.valueOf((char) ('A' + (code - GLFW.GLFW_KEY_A)));
			}
			if (type == InputUtil.Type.KEYSYM && code >= GLFW.GLFW_KEY_0 && code <= GLFW.GLFW_KEY_9) {
				return String.valueOf((char) ('0' + (code - GLFW.GLFW_KEY_0)));
			}
			if (!trimmed.isEmpty()) {
				int lastDot = trimmed.lastIndexOf('.');
				if (lastDot >= 0 && lastDot + 1 < trimmed.length()) {
					trimmed = trimmed.substring(lastDot + 1);
				}
			}
		}

		if (trimmed.isEmpty()) {
			return "Unbound";
		}
		if (trimmed.equalsIgnoreCase("Left Shift") || trimmed.equalsIgnoreCase("Right Shift")) {
			return "Shift";
		}
		if (trimmed.equalsIgnoreCase("Left Control") || trimmed.equalsIgnoreCase("Right Control")) {
			return "Ctrl";
		}
		if (trimmed.equalsIgnoreCase("Left Alt") || trimmed.equalsIgnoreCase("Right Alt")) {
			return "Alt";
		}
		if (trimmed.length() == 1) {
			return trimmed.toUpperCase(Locale.ROOT);
		}
		return trimmed;
	}
}
