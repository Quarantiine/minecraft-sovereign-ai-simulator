package com.example.command;

import com.example.ExampleMod;
import com.example.barrier.BarrierManager;
import com.example.config.SovereignPermissions;
import com.example.config.SovereignServerConfig;
import com.example.construction.ConstructionManager;
import com.example.entity.ModEntities;
import com.example.entity.custom.MinionEntity;
import com.example.marketplace.MarketplaceServerConfig;
import com.example.network.SyncServerConfigPayload;
import com.example.targeting.MinionPvpTargetingHelper;
import com.example.targeting.MinionTargetFilterManager;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.command.CommandRegistryAccess;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;

/**
 * Registers the {@code /sovereign} server administrator command suite for inspecting
 * and tuning runtime limits, PvP rules, barriers, active sessions, and player minions.
 * All mutating commands write structured audit entries to the server log.
 */
public final class SovereignAdminCommands {

	private static final SuggestionProvider<ServerCommandSource> CONFIG_KEY_SUGGESTIONS = (context, builder) -> {
		String rem = builder.getRemainingLowerCase();
		for (SovereignServerConfig.KeyMetadata meta : getAllCombinedMetadata()) {
			if (meta.key().toLowerCase(Locale.ROOT).startsWith(rem)) {
				builder.suggest(meta.key(), Text.literal("[" + meta.category() + "] " + meta.formatRangeHint()));
			}
		}
		return builder.buildFuture();
	};

	private static final SuggestionProvider<ServerCommandSource> CONFIG_CATEGORY_SUGGESTIONS = (context, builder) -> {
		String rem = builder.getRemainingLowerCase();
		Set<String> categories = new LinkedHashSet<>();
		for (SovereignServerConfig.KeyMetadata meta : getAllCombinedMetadata()) {
			categories.add(meta.category().toLowerCase(Locale.ROOT));
		}
		for (String cat : categories) {
			if (cat.startsWith(rem)) {
				builder.suggest(cat);
			}
		}
		return builder.buildFuture();
	};

	private static final SuggestionProvider<ServerCommandSource> CONFIG_VALUE_SUGGESTIONS = (context, builder) -> {
		String rem = builder.getRemainingLowerCase();
		String key = null;
		try {
			key = StringArgumentType.getString(context, "key");
		} catch (IllegalArgumentException ignored) {}
		SovereignServerConfig.KeyMetadata meta = findAnyMetadata(key);
		if (meta == null) {
			return builder.buildFuture();
		}
		Text tip = Text.literal(meta.formatRangeHint());
		if (meta.isBoolean()) {
			if ("true".startsWith(rem)) builder.suggest("true", tip);
			if ("false".startsWith(rem)) builder.suggest("false", tip);
			return builder.buildFuture();
		}
		Set<String> candidates = new LinkedHashSet<>();
		candidates.add(meta.defaultValue());
		candidates.add(String.valueOf(meta.min()));
		for (int preset : new int[] {0, 8, 12, 16, 24, 25, 30, 32, 48, 50, 60, 64, 96, 100, 150, 200, 300, 400, 1024, 4096, 16384, 32768}) {
			if (preset >= meta.min() && preset <= meta.max()) {
				candidates.add(String.valueOf(preset));
			}
		}
		candidates.add(String.valueOf(meta.max()));
		for (String candidate : candidates) {
			if (candidate.toLowerCase(Locale.ROOT).startsWith(rem)) {
				builder.suggest(candidate, tip);
			}
		}
		return builder.buildFuture();
	};

	private static final SuggestionProvider<ServerCommandSource> PLAYER_OR_ALL_SUGGESTIONS = (context, builder) -> {
		String rem = builder.getRemainingLowerCase();
		if ("all".startsWith(rem)) {
			builder.suggest("all");
		}
		MinecraftServer server = context.getSource().getServer();
		if (server != null) {
			for (String name : server.getPlayerNames()) {
				if (name.toLowerCase().startsWith(rem)) {
					builder.suggest(name);
				}
			}
		}
		return builder.buildFuture();
	};

	private static final SuggestionProvider<ServerCommandSource> PLAYER_NAME_SUGGESTIONS = (context, builder) -> {
		String rem = builder.getRemainingLowerCase();
		MinecraftServer server = context.getSource().getServer();
		if (server != null) {
			for (String name : server.getPlayerNames()) {
				if (name.toLowerCase().startsWith(rem)) {
					builder.suggest(name);
				}
			}
		}
		return builder.buildFuture();
	};

	private SovereignAdminCommands() {}

	public static void register(
		CommandDispatcher<ServerCommandSource> dispatcher,
		CommandRegistryAccess registryAccess,
		CommandManager.RegistrationEnvironment environment
	) {
		dispatcher.register(
			CommandManager.literal("sovereign")
				.requires(SovereignPermissions::isAdmin)
				.executes(SovereignAdminCommands::execHelp)
				.then(CommandManager.literal("help").executes(SovereignAdminCommands::execHelp))
				.then(CommandManager.literal("config")
					.then(CommandManager.literal("show")
						.executes(ctx -> execConfigShow(ctx, null))
						.then(CommandManager.argument("category", StringArgumentType.word())
							.suggests(CONFIG_CATEGORY_SUGGESTIONS)
							.executes(ctx -> execConfigShow(ctx, StringArgumentType.getString(ctx, "category")))))
					.then(CommandManager.literal("get")
						.then(CommandManager.argument("key", StringArgumentType.word())
							.suggests(CONFIG_KEY_SUGGESTIONS)
							.executes(SovereignAdminCommands::execConfigGet)))
					.then(CommandManager.literal("reload").executes(SovereignAdminCommands::execConfigReload))
					.then(CommandManager.literal("reset").executes(SovereignAdminCommands::execConfigReset))
					.then(CommandManager.literal("set")
						.then(CommandManager.argument("key", StringArgumentType.word())
							.suggests(CONFIG_KEY_SUGGESTIONS)
							.then(CommandManager.argument("value", StringArgumentType.word())
								.suggests(CONFIG_VALUE_SUGGESTIONS)
								.executes(SovereignAdminCommands::execConfigSet)))))
				.then(CommandManager.literal("status")
					.executes(ctx -> execStatus(ctx, null))
					.then(CommandManager.argument("player", StringArgumentType.word())
						.suggests(PLAYER_NAME_SUGGESTIONS)
						.executes(ctx -> execStatus(ctx, StringArgumentType.getString(ctx, "player")))))
				.then(CommandManager.literal("sessions")
					.then(CommandManager.literal("clear")
						.then(CommandManager.argument("target", StringArgumentType.word())
							.suggests(PLAYER_OR_ALL_SUGGESTIONS)
							.executes(SovereignAdminCommands::execSessionsClear))))
				.then(CommandManager.literal("barriers")
					.then(CommandManager.literal("clear")
						.then(CommandManager.argument("target", StringArgumentType.word())
							.suggests(PLAYER_OR_ALL_SUGGESTIONS)
							.executes(SovereignAdminCommands::execBarriersClear))))
				.then(CommandManager.literal("targets")
					.then(CommandManager.literal("clear")
						.then(CommandManager.argument("target", StringArgumentType.word())
							.suggests(PLAYER_OR_ALL_SUGGESTIONS)
							.executes(SovereignAdminCommands::execTargetsClear))))
				.then(CommandManager.literal("minions")
					.then(CommandManager.literal("dismiss")
						.then(CommandManager.argument("player", StringArgumentType.word())
							.suggests(PLAYER_NAME_SUGGESTIONS)
							.executes(SovereignAdminCommands::execMinionsDismiss))))
		);
	}

	private static int execHelp(CommandContext<ServerCommandSource> ctx) {
		ServerCommandSource src = ctx.getSource();
		src.sendFeedback(() -> Text.literal("§6✦ Sovereign AI Simulator — Admin Guide:§r"), false);
		src.sendFeedback(() -> Text.literal("  §e/sovereign config show [category] §7— List all or filtered settings"), false);
		src.sendFeedback(() -> Text.literal("  §e/sovereign config get <key>        §7— Inspect value, range & description"), false);
		src.sendFeedback(() -> Text.literal("  §e/sovereign config set <key> <val>  §7— Edit & live-sync (no restart)"), false);
		src.sendFeedback(() -> Text.literal("  §e/sovereign config reload | reset   §7— Reload JSON or restore defaults"), false);
		src.sendFeedback(() -> Text.literal("  §e/sovereign status [player]         §7— View loaded counts & PvP state"), false);
		src.sendFeedback(() -> Text.literal("  §e/sovereign targets clear <all|p>   §7— Clear global + CUSTOM PvP targets"), false);
		src.sendFeedback(() -> Text.literal("  §e/sovereign sessions|barriers clear <all|p> §7— Cancel jobs or clear zones"), false);
		src.sendFeedback(() -> Text.literal("  §e/sovereign minions dismiss <p>     §7— Dismiss a player's loaded minions"), false);
		src.sendFeedback(() -> Text.literal("  §7Files: §fconfig/sovereign-sim/{server_config.json, marketplace_server.json, README_SERVER_ADMIN.txt}"), false);
		return 1;
	}

	private static int execConfigShow(CommandContext<ServerCommandSource> ctx, String categoryFilter) {
		ServerCommandSource src = ctx.getSource();
		Map<String, String> gameplayValues = SovereignServerConfig.getInstance().describeAll();
		Map<String, String> marketValues = MarketplaceServerConfig.getInstance().describeAll();
		String filterLower = categoryFilter != null ? categoryFilter.trim().toLowerCase(Locale.ROOT) : null;

		src.sendFeedback(() -> Text.literal(
			filterLower == null
				? "§6✦ Sovereign AI Simulator — Server Config:§r"
				: "§6✦ Sovereign Config [§e" + filterLower + "§6]:§r"
		), false);
		String lastCat = null;
		int shown = 0;
		for (SovereignServerConfig.KeyMetadata meta : getAllCombinedMetadata()) {
			if (filterLower != null && !meta.category().toLowerCase(Locale.ROOT).equals(filterLower)) {
				continue;
			}
			if (!meta.category().equals(lastCat)) {
				String heading = meta.category();
				src.sendFeedback(() -> Text.literal("  §8[§6" + heading + "§8]"), false);
				lastCat = heading;
			}
			String val = gameplayValues.getOrDefault(meta.key(), marketValues.getOrDefault(meta.key(), "?"));
			src.sendFeedback(() -> Text.literal("    §7" + meta.key() + ": §f" + val + " §8(" + meta.formatRangeHint() + ")"), false);
			shown++;
		}
		if (shown == 0) {
			src.sendError(Text.literal("§c⚠ Unknown config category: " + categoryFilter + ". Try: pvp, caps, area, capabilities, protection, speed, building, marketplace"));
			return 0;
		}
		return shown;
	}

	private static int execConfigGet(CommandContext<ServerCommandSource> ctx) {
		ServerCommandSource src = ctx.getSource();
		String key = StringArgumentType.getString(ctx, "key");
		SovereignServerConfig.KeyMetadata meta = findAnyMetadata(key);
		if (meta == null) {
			src.sendError(Text.literal("§c⚠ Unknown config key: " + key));
			return 0;
		}
		String current = getCurrentValueForMetadata(meta);
		src.sendFeedback(() -> Text.literal("§6✦ " + meta.key() + " §8[" + meta.category() + "]"), false);
		src.sendFeedback(() -> Text.literal("  §7Current: §f" + current + " §8| " + meta.formatRangeHint()), false);
		src.sendFeedback(() -> Text.literal("  §7Info: §f" + meta.description()), false);
		return 1;
	}

	private static int execConfigSet(CommandContext<ServerCommandSource> ctx) {
		ServerCommandSource src = ctx.getSource();
		String key = StringArgumentType.getString(ctx, "key");
		String value = StringArgumentType.getString(ctx, "value");
		try {
			SovereignServerConfig.KeyMetadata meta = findAnyMetadata(key);
			String canonicalKey = meta != null ? meta.key() : key;
			String clampNotice = "";
			if (meta != null && !meta.isBoolean()) {
				int requested = SovereignServerConfig.parseInt(value);
				int clamped = Math.max(meta.min(), Math.min(meta.max(), requested));
				if (requested != clamped) {
					clampNotice = " §e(clamped from §f" + requested + " §eto §f" + meta.min() + ".." + meta.max() + "§e)";
				}
			}
			String canonicalVal;
			if (MarketplaceServerConfig.getKeyMetadata(canonicalKey) != null) {
				MarketplaceServerConfig marketCfg = MarketplaceServerConfig.getInstance();
				canonicalVal = marketCfg.setByKey(canonicalKey, value);
				marketCfg.save();
			} else {
				SovereignServerConfig cfg = SovereignServerConfig.getInstance();
				canonicalVal = cfg.setByKey(canonicalKey, value);
				cfg.save();
			}
			syncConfigToAllPlayers(src.getServer());
			ExampleMod.LOGGER.info("[SovereignAdmin] {} set config {} = {}{}", src.getName(), canonicalKey, canonicalVal, clampNotice.isEmpty() ? "" : " (clamped)");
			String finalNotice = clampNotice;
			src.sendFeedback(() -> Text.literal("§a✔ Updated §e" + canonicalKey + "§a = §f" + canonicalVal + finalNotice), true);
			return 1;
		} catch (IllegalArgumentException | IOException e) {
			src.sendError(Text.literal("§c⚠ Failed to set config: " + e.getMessage()));
			return 0;
		}
	}

	private static int execConfigReload(CommandContext<ServerCommandSource> ctx) {
		ServerCommandSource src = ctx.getSource();
		SovereignServerConfig.getInstance().reload();
		MarketplaceServerConfig.getInstance().reload();
		syncConfigToAllPlayers(src.getServer());
		ExampleMod.LOGGER.info("[SovereignAdmin] {} reloaded server_config.json and marketplace_server.json", src.getName());
		src.sendFeedback(() -> Text.literal("§a✔ Reloaded Sovereign server & marketplace configs and synced clients."), true);
		return 1;
	}

	private static int execConfigReset(CommandContext<ServerCommandSource> ctx) {
		ServerCommandSource src = ctx.getSource();
		SovereignServerConfig cfg = SovereignServerConfig.getInstance();
		MarketplaceServerConfig marketCfg = MarketplaceServerConfig.getInstance();
		cfg.resetToDefaults();
		marketCfg.resetToDefaults();
		try {
			cfg.save();
			marketCfg.save();
		} catch (IOException e) {
			src.sendError(Text.literal("§c⚠ Reset in memory, but failed saving config: " + e.getMessage()));
			return 0;
		}
		syncConfigToAllPlayers(src.getServer());
		ExampleMod.LOGGER.info("[SovereignAdmin] {} reset server_config.json and marketplace_server.json to defaults", src.getName());
		src.sendFeedback(() -> Text.literal("§a✔ Reset Sovereign server & marketplace configs to defaults and synced clients."), true);
		return 1;
	}

	private static List<SovereignServerConfig.KeyMetadata> getAllCombinedMetadata() {
		List<SovereignServerConfig.KeyMetadata> all = new ArrayList<>(SovereignServerConfig.getAllKeyMetadata());
		all.addAll(MarketplaceServerConfig.getAllKeyMetadata());
		return all;
	}

	private static SovereignServerConfig.KeyMetadata findAnyMetadata(String key) {
		SovereignServerConfig.KeyMetadata meta = SovereignServerConfig.getKeyMetadata(key);
		return meta != null ? meta : MarketplaceServerConfig.getKeyMetadata(key);
	}

	private static String getCurrentValueForMetadata(SovereignServerConfig.KeyMetadata meta) {
		if (meta == null) return "?";
		String val = SovereignServerConfig.getInstance().describeAll().get(meta.key());
		return val != null ? val : MarketplaceServerConfig.getInstance().describeAll().getOrDefault(meta.key(), "?");
	}

	private static int execStatus(CommandContext<ServerCommandSource> ctx, String playerArg) {
		ServerCommandSource src = ctx.getSource();
		MinecraftServer server = src.getServer();
		if (playerArg == null) {
			int totalMinions = countLoadedMinions(server, null);
			int totalSessions = ConstructionManager.getInstance().getTotalActiveSessionCount();
			int totalBarriers = BarrierManager.getInstance().getTotalSealedZoneCount();
			int pvpRelations = MinionTargetFilterManager.getInstance().getTotalTargetedPlayerRelations();
			src.sendFeedback(() -> Text.literal(
				"§6✦ Sovereign Status: §f" + totalMinions + " §7loaded minions | §f"
				+ totalSessions + " §7active sessions | §f"
				+ totalBarriers + " §7barriers | §f"
				+ pvpRelations + " §7targeted-player rules | §7PvP: "
				+ (server.isPvpEnabled() && SovereignServerConfig.getInstance().isAllowPlayerAndMinionPvp() ? "§aON" : "§cOFF")
			), false);
			return 1;
		}
		UUID targetUuid = resolveTargetPlayerUuid(server, playerArg);
		if (targetUuid == null) {
			src.sendError(Text.literal("§c⚠ Player not found: " + playerArg));
			return 0;
		}
		String label = MinionPvpTargetingHelper.resolvePlayerDisplayName(server, targetUuid);
		int ownedMinions = countLoadedMinions(server, targetUuid);
		int ownedSessions = ConstructionManager.getInstance().getActiveSessionCountForOwner(targetUuid);
		int ownedBarriers = BarrierManager.getInstance().getZones(targetUuid).size();
		int targetCount = MinionTargetFilterManager.getInstance().getTargetedPlayers(targetUuid).size();
		src.sendFeedback(() -> Text.literal(
			"§6✦ Status for §f" + label + "§6: §f" + ownedMinions + " §7minions | §f"
			+ ownedSessions + " §7sessions | §f"
			+ ownedBarriers + " §7barriers | §f"
			+ targetCount + " §7targeted players"
		), false);
		return 1;
	}

	private static int execSessionsClear(CommandContext<ServerCommandSource> ctx) {
		ServerCommandSource src = ctx.getSource();
		MinecraftServer server = src.getServer();
		String target = StringArgumentType.getString(ctx, "target");
		ConstructionManager cm = ConstructionManager.getInstance();
		int cleared;
		if ("all".equalsIgnoreCase(target)) {
			cleared = cm.cancelAllSessions(server);
		} else {
			UUID ownerUuid = resolveTargetPlayerUuid(server, target);
			if (ownerUuid == null) {
				src.sendError(Text.literal("§c⚠ Player not found: " + target));
				return 0;
			}
			cleared = cm.cancelSessionsForOwner(ownerUuid, server);
		}
		ExampleMod.LOGGER.info("[SovereignAdmin] {} cleared {} construction/mining session(s) for target={}", src.getName(), cleared, target);
		src.sendFeedback(() -> Text.literal("§a✔ Cancelled §f" + cleared + " §aactive session(s) for §e" + target), true);
		return cleared;
	}

	private static int execBarriersClear(CommandContext<ServerCommandSource> ctx) {
		ServerCommandSource src = ctx.getSource();
		MinecraftServer server = src.getServer();
		String target = StringArgumentType.getString(ctx, "target");
		BarrierManager bm = BarrierManager.getInstance();
		int removed;
		if ("all".equalsIgnoreCase(target)) {
			removed = bm.clearAllZones();
			for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
				bm.syncToPlayer(p);
			}
		} else {
			UUID ownerUuid = resolveTargetPlayerUuid(server, target);
			if (ownerUuid == null) {
				src.sendError(Text.literal("§c⚠ Player not found: " + target));
				return 0;
			}
			removed = bm.clearZonesForOwner(ownerUuid);
			ServerPlayerEntity online = server.getPlayerManager().getPlayer(ownerUuid);
			if (online != null) {
				bm.syncToPlayer(online);
			}
		}
		ExampleMod.LOGGER.info("[SovereignAdmin] {} cleared {} barrier zone(s) for target={}", src.getName(), removed, target);
		src.sendFeedback(() -> Text.literal("§a✔ Cleared §f" + removed + " §aSovereign Barrier zone(s) for §e" + target), true);
		return removed;
	}

	private static int execTargetsClear(CommandContext<ServerCommandSource> ctx) {
		ServerCommandSource src = ctx.getSource();
		MinecraftServer server = src.getServer();
		String target = StringArgumentType.getString(ctx, "target");
		MinionTargetFilterManager tm = MinionTargetFilterManager.getInstance();
		int removed;
		if ("all".equalsIgnoreCase(target)) {
			removed = tm.clearAllTargetedPlayers();
			MinionPvpTargetingHelper.pruneUncheckedPlayerTargetsForOwner(server, null, true);
			for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
				tm.syncToPlayer(p);
			}
		} else {
			UUID ownerUuid = resolveTargetPlayerUuid(server, target);
			if (ownerUuid == null) {
				src.sendError(Text.literal("§c⚠ Player not found: " + target));
				return 0;
			}
			removed = tm.clearTargetedPlayers(ownerUuid);
			MinionPvpTargetingHelper.pruneUncheckedPlayerTargetsForOwner(server, ownerUuid, true);
			ServerPlayerEntity online = server.getPlayerManager().getPlayer(ownerUuid);
			if (online != null) {
				tm.syncToPlayer(online);
			}
		}
		ExampleMod.LOGGER.info("[SovereignAdmin] {} cleared {} targeted-player entries for target={}", src.getName(), removed, target);
		src.sendFeedback(() -> Text.literal("§a✔ Cleared §f" + removed + " §atargeted-player rule(s) for §e" + target), true);
		return removed;
	}

	private static int execMinionsDismiss(CommandContext<ServerCommandSource> ctx) {
		ServerCommandSource src = ctx.getSource();
		MinecraftServer server = src.getServer();
		String playerArg = StringArgumentType.getString(ctx, "player");
		UUID ownerUuid = resolveTargetPlayerUuid(server, playerArg);
		if (ownerUuid == null) {
			src.sendError(Text.literal("§c⚠ Player not found: " + playerArg));
			return 0;
		}
		int dismissed = 0;
		for (ServerWorld sw : server.getWorlds()) {
			List<? extends MinionEntity> owned = sw.getEntitiesByType(
				ModEntities.MINION,
				m -> m.isAlive() && Objects.equals(ownerUuid, m.getOwnerUuid())
			);
			for (MinionEntity minion : owned) {
				minion.discard();
				dismissed++;
			}
		}
		ExampleMod.LOGGER.info("[SovereignAdmin] {} dismissed {} loaded minion(s) owned by {} ({})", src.getName(), dismissed, playerArg, ownerUuid);
		int finalCount = dismissed;
		src.sendFeedback(() -> Text.literal("§a✔ Dismissed §f" + finalCount + " §aloaded minion(s) owned by §e" + playerArg), true);
		return dismissed;
	}

	public static int countLoadedMinions(MinecraftServer server, UUID ownerUuid) {
		if (server == null) return 0;
		int count = 0;
		for (ServerWorld sw : server.getWorlds()) {
			if (ownerUuid == null) {
				count += sw.getEntitiesByType(ModEntities.MINION, MinionEntity::isAlive).size();
			} else {
				count += sw.getEntitiesByType(ModEntities.MINION, m -> m.isAlive() && Objects.equals(ownerUuid, m.getOwnerUuid())).size();
			}
		}
		return count;
	}

	public static void syncConfigToAllPlayers(MinecraftServer server) {
		if (server == null) return;
		for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
			ServerPlayNetworking.send(p, SyncServerConfigPayload.forPlayer(p));
		}
	}

	private static UUID resolveTargetPlayerUuid(MinecraftServer server, String input) {
		if (server == null || input == null || input.isBlank()) {
			return null;
		}
		String trimmed = input.trim();
		ServerPlayerEntity online = server.getPlayerManager().getPlayer(trimmed);
		if (online != null) {
			return online.getUuid();
		}
		try {
			return UUID.fromString(trimmed);
		} catch (IllegalArgumentException ignored) {}
		if (server.getUserCache() != null) {
			Optional<GameProfile> cached = server.getUserCache().findByName(trimmed);
			if (cached.isPresent()) {
				return cached.get().getId();
			}
		}
		return MinionTargetFilterManager.getInstance().findKnownPlayerUuidByName(trimmed);
	}
}
