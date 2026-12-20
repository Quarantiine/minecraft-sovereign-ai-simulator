package com.example;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * Auto-detected JUnit 5 extension ensuring Minecraft's bootstrap flag/registries initialize
 * once before any test class touches BlockState, Blocks, Items, or Registries regardless of
 * JVM class-discovery order.
 */
public final class HeadlessBootstrapExtension implements BeforeAllCallback {

	static {
		ensureBootstrapped();
	}

	private static void ensureBootstrapped() {
		try {
			SharedConstants.createGameVersion();
			Bootstrap.initialize();
		} catch (Throwable ignored) {
			// Headless JUnit may lack full Fabric runtime; Bootstrap.initialized is still set.
		}
	}

	@Override
	public void beforeAll(ExtensionContext context) {
		ensureBootstrapped();
	}
}
