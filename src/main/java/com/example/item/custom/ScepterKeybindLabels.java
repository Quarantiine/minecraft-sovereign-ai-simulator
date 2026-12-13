package com.example.item.custom;

import java.util.Locale;
import java.util.function.Supplier;

/**
 * Common-safe access point for live player keybind labels used across tooltips,
 * actionbars, HUDs, world holograms, and GUI screens.
 *
 * <p>Registered by the client initializer to read Minecraft's live {@code KeyBinding}
 * state (including rebound Attack/Use/Sneak/Jump and mod hotkeys), while falling back
 * cleanly to standard defaults on dedicated servers and in headless JUnit tests.
 */
public final class ScepterKeybindLabels {

	/**
	 * Immutable snapshot of formatted control labels for UI display.
	 */
	public record Snapshot(
		String attackShort,
		String attackFull,
		String useShort,
		String useFull,
		String sneak,
		String jump,
		String hub,
		String retreat,
		String tacticalCamera,
		String modKey,
		boolean isMac
	) {
		/** Returns true if either primary action still uses the {@code LC} shorthand. */
		public boolean usesLcLegend() {
			return "LC".equals(this.attackShort) || "LC".equals(this.useShort);
		}

		/** Returns true if either primary action still uses the {@code RC} shorthand. */
		public boolean usesRcLegend() {
			return "RC".equals(this.attackShort) || "RC".equals(this.useShort);
		}
	}

	private static volatile Supplier<Snapshot> clientResolver = () -> defaults(isMacOs());

	private ScepterKeybindLabels() {
	}

	/**
	 * Registers the client-side keybind resolver (called once during client initialization).
	 */
	public static void registerClientResolver(Supplier<Snapshot> resolver) {
		clientResolver = resolver != null ? resolver : () -> defaults(isMacOs());
	}

	/**
	 * Resolves the active keybind label snapshot (live client bindings when available,
	 * otherwise platform defaults).
	 */
	public static Snapshot get() {
		try {
			Snapshot resolved = clientResolver.get();
			if (resolved != null) {
				return resolved;
			}
		} catch (Throwable ignored) {
		}
		return defaults(isMacOs());
	}

	/**
	 * Returns default keybind labels for a given platform OS flag (used for headless unit tests
	 * and dedicated server fallbacks).
	 */
	public static Snapshot defaults(boolean isMac) {
		return new Snapshot(
			"LC",
			"Left-Click",
			"RC",
			"Right-Click",
			"Shift",
			"Space",
			"V",
			"R",
			"H",
			isMac ? "Cmd" : "Ctrl",
			isMac
		);
	}

	private static boolean isMacOs() {
		String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
		return os.contains("mac");
	}
}
