package com.example.config;

import com.example.component.CommandMode;
import java.lang.reflect.Method;
import net.minecraft.entity.Entity;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;

/**
 * Permission resolution facade with optional reflection integration for the Fabric Permissions API
 * ({@code me.lucko.fabric.api.permissions.v0.Permissions}, used by LuckPerms and FTB Ranks).
 *
 * <p>Requires zero extra compile-time dependencies. When no permissions mod is installed,
 * admin nodes fall back to vanilla OP level 2 and feature nodes fall back to
 * {@link SovereignServerConfig}.
 */
public final class SovereignPermissions {

	public static final String NODE_ADMIN = "sovereign.admin";
	public static final String NODE_BYPASS_LIMITS = "sovereign.bypass.limits";
	public static final String NODE_FLIGHT_BUILD = "sovereign.flight.build";
	public static final String NODE_FLIGHT_MINE = "sovereign.flight.mine";
	public static final String NODE_FLIGHT_DESIGN = "sovereign.flight.design";
	public static final String NODE_PVP = "sovereign.pvp";
	public static final String NODE_AREA_MINE = "sovereign.area.mine";
	public static final String NODE_AREA_BUILD = "sovereign.area.build";
	public static final String NODE_RECRUIT = "sovereign.recruit";
	public static final String NODE_TNT = "sovereign.tnt";
	public static final String NODE_FROST_TERRAIN = "sovereign.frost_terrain";
	public static final String NODE_BARRIERS = "sovereign.barriers";
	public static final String NODE_CROSS_DIMENSION = "sovereign.cross_dimension";

	private static final Method PERM_CHECK_ENTITY_BOOL;
	private static final Method PERM_CHECK_ENTITY_INT;
	private static final Method PERM_CHECK_SOURCE_INT;

	static {
		Method entityBool = null;
		Method entityInt = null;
		Method sourceInt = null;
		try {
			Class<?> permsClass = Class.forName("me.lucko.fabric.api.permissions.v0.Permissions");
			entityBool = permsClass.getMethod("check", Entity.class, String.class, boolean.class);
			entityInt = permsClass.getMethod("check", Entity.class, String.class, int.class);
			sourceInt = permsClass.getMethod("check", ServerCommandSource.class, String.class, int.class);
		} catch (Throwable ignored) {
			// Fabric Permissions API not installed; use vanilla OP + SovereignServerConfig fallbacks
		}
		PERM_CHECK_ENTITY_BOOL = entityBool;
		PERM_CHECK_ENTITY_INT = entityInt;
		PERM_CHECK_SOURCE_INT = sourceInt;
	}

	private SovereignPermissions() {}

	public static boolean isPermissionsApiAvailable() {
		return PERM_CHECK_ENTITY_BOOL != null && PERM_CHECK_SOURCE_INT != null;
	}

	public static boolean isAdmin(ServerCommandSource source) {
		if (source == null) return false;
		if (PERM_CHECK_SOURCE_INT != null) {
			try {
				Object result = PERM_CHECK_SOURCE_INT.invoke(null, source, NODE_ADMIN, 2);
				if (result instanceof Boolean b) return b;
			} catch (Throwable ignored) {}
		}
		return source.hasPermissionLevel(2);
	}

	public static boolean isAdmin(ServerPlayerEntity player) {
		return checkWithOpFallback(player, NODE_ADMIN, 2);
	}

	public static boolean canBypassLimits(ServerPlayerEntity player) {
		return checkWithOpFallback(player, NODE_BYPASS_LIMITS, 2);
	}

	public static boolean canUseFlight(ServerPlayerEntity player, CommandMode mode) {
		if (mode == null) return false;
		SovereignServerConfig cfg = SovereignServerConfig.getInstance();
		return switch (mode) {
			case BUILD -> checkFeature(player, NODE_FLIGHT_BUILD, cfg.isAllowBuildFlight());
			case MINE -> checkFeature(player, NODE_FLIGHT_MINE, cfg.isAllowMineFlight());
			case DESIGN -> checkFeature(player, NODE_FLIGHT_DESIGN, cfg.isAllowDesignFlight());
			default -> false;
		};
	}

	public static boolean canUsePvp(ServerPlayerEntity player) {
		return checkFeature(player, NODE_PVP, SovereignServerConfig.getInstance().isAllowPlayerAndMinionPvp());
	}

	public static boolean canUseAreaMining(ServerPlayerEntity player) {
		return checkFeature(player, NODE_AREA_MINE, SovereignServerConfig.getInstance().isAllowAreaMining());
	}

	public static boolean canUseAreaBuilding(ServerPlayerEntity player) {
		return checkFeature(player, NODE_AREA_BUILD, SovereignServerConfig.getInstance().isAllowAreaBuilding());
	}

	public static boolean canRecruitMobs(ServerPlayerEntity player) {
		return checkFeature(player, NODE_RECRUIT, SovereignServerConfig.getInstance().isAllowMobRecruitment());
	}

	public static boolean canUseTnt(ServerPlayerEntity player) {
		return checkFeature(player, NODE_TNT, SovereignServerConfig.getInstance().isAllowTntProjectiles());
	}

	public static boolean canUseFrostTerrain(ServerPlayerEntity player) {
		return checkFeature(player, NODE_FROST_TERRAIN, SovereignServerConfig.getInstance().isAllowFrostGrenadeTerrainGrief());
	}

	public static boolean canUseBarriers(ServerPlayerEntity player) {
		return checkFeature(player, NODE_BARRIERS, SovereignServerConfig.getInstance().isAllowBarriers());
	}

	public static boolean canCrossDimensionFollow(ServerPlayerEntity player) {
		return checkFeature(player, NODE_CROSS_DIMENSION, SovereignServerConfig.getInstance().isAllowCrossDimensionFollow());
	}

	public static boolean checkFeature(ServerPlayerEntity player, String node, boolean configDefault) {
		if (player == null) {
			return configDefault;
		}
		if (PERM_CHECK_ENTITY_BOOL != null) {
			try {
				Object result = PERM_CHECK_ENTITY_BOOL.invoke(null, player, node, configDefault);
				if (result instanceof Boolean b) return b;
			} catch (Throwable ignored) {}
		}
		return configDefault;
	}

	private static boolean checkWithOpFallback(ServerPlayerEntity player, String node, int requiredOpLevel) {
		if (player == null) return false;
		if (PERM_CHECK_ENTITY_INT != null) {
			try {
				Object result = PERM_CHECK_ENTITY_INT.invoke(null, player, node, requiredOpLevel);
				if (result instanceof Boolean b) return b;
			} catch (Throwable ignored) {}
		}
		return player.hasPermissionLevel(requiredOpLevel);
	}
}
