package com.example.network;

import com.example.ExampleMod;
import com.example.config.SovereignPermissions;
import com.example.config.SovereignServerConfig;
import com.example.marketplace.MarketplaceConfig;
import com.example.marketplace.MarketplaceServerConfig;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;

/**
 * Server-to-client (S2C) payload synchronizing active {@link SovereignServerConfig} limits,
 * live server PvP state, and effective per-player flight permissions.
 */
public record SyncServerConfigPayload(
	SovereignServerConfig.Snapshot config,
	boolean serverPvpEnabled,
	boolean effectiveBuildFlight,
	boolean effectiveMineFlight,
	boolean effectiveDesignFlight,
	boolean allowCloudMarketplaceImports,
	int maxServerImportBlocks
) implements CustomPayload {

	public SyncServerConfigPayload(
		SovereignServerConfig.Snapshot config,
		boolean serverPvpEnabled,
		boolean effectiveBuildFlight,
		boolean effectiveMineFlight,
		boolean effectiveDesignFlight
	) {
		this(
			config,
			serverPvpEnabled,
			effectiveBuildFlight,
			effectiveMineFlight,
			effectiveDesignFlight,
			true,
			MarketplaceConfig.MAX_BLOCKS
		);
	}

	public static final CustomPayload.Id<SyncServerConfigPayload> ID = new CustomPayload.Id<>(
		Identifier.of(ExampleMod.MOD_ID, "sync_server_config")
	);

	public static final PacketCodec<RegistryByteBuf, SyncServerConfigPayload> PACKET_CODEC = new PacketCodec<>() {
		@Override
		public void encode(RegistryByteBuf buf, SyncServerConfigPayload payload) {
			SovereignServerConfig.Snapshot s = payload.config() != null
				? payload.config()
				: SovereignServerConfig.Snapshot.defaults();
			buf.writeBoolean(s.allowPlayerAndMinionPvp());
			buf.writeBoolean(s.respectVanillaTeamAlliances());
			buf.writeBoolean(s.allowAttackingOfflinePlayerMinions());
			buf.writeBoolean(s.allowAttackingRivalBuilders());
			buf.writeBoolean(s.notifyDefendingCommanderOnRaid());
			buf.writeVarInt(s.maxMinionsPerPlayer());
			buf.writeVarInt(s.maxMinionsServerWide());
			buf.writeVarInt(s.maxActiveSessionsPerPlayer());
			buf.writeVarInt(s.maxBarriersPerPlayer());
			buf.writeVarInt(s.maxAreaDimension());
			buf.writeVarInt(s.maxAreaHeight());
			buf.writeVarInt(s.maxAreaVolume());
			buf.writeBoolean(s.allowBuildFlight());
			buf.writeBoolean(s.allowMineFlight());
			buf.writeBoolean(s.allowDesignFlight());
			buf.writeBoolean(s.allowAreaMining());
			buf.writeBoolean(s.allowAreaBuilding());
			buf.writeBoolean(s.allowMobRecruitment());
			buf.writeBoolean(s.allowTntProjectiles());
			buf.writeBoolean(s.allowFrostGrenadeTerrainGrief());
			buf.writeBoolean(s.allowBarriers());
			buf.writeBoolean(s.allowCrossDimensionFollow());
			buf.writeBoolean(s.respectLandClaimProtection());
			buf.writeVarInt(s.minionBuildSpeedPercent());
			buf.writeVarInt(s.minionMineSpeedPercent());
			buf.writeVarInt(s.minionHarvestSpeedPercent());
			buf.writeVarInt(s.minionMoveSpeedPercent());
			buf.writeVarInt(s.minionCombatSpeedPercent());
			buf.writeBoolean(s.allowPaletteFallbackSubstitution());
			buf.writeBoolean(payload.serverPvpEnabled());
			buf.writeBoolean(payload.effectiveBuildFlight());
			buf.writeBoolean(payload.effectiveMineFlight());
			buf.writeBoolean(payload.effectiveDesignFlight());
			buf.writeBoolean(payload.allowCloudMarketplaceImports());
			buf.writeVarInt(payload.maxServerImportBlocks());
		}

		@Override
		public SyncServerConfigPayload decode(RegistryByteBuf buf) {
			SovereignServerConfig.Snapshot s = new SovereignServerConfig.Snapshot(
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readVarInt(),
				buf.readVarInt(),
				buf.readVarInt(),
				buf.readVarInt(),
				buf.readVarInt(),
				buf.readVarInt(),
				buf.readVarInt(),
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readVarInt(),
				buf.readVarInt(),
				buf.readVarInt(),
				buf.readVarInt(),
				buf.readVarInt(),
				buf.readBoolean()
			);
			return new SyncServerConfigPayload(
				s,
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readBoolean(),
				buf.readVarInt()
			);
		}
	};

	public static SyncServerConfigPayload forPlayer(ServerPlayerEntity player) {
		SovereignServerConfig.Snapshot snap = SovereignServerConfig.getInstance().getSnapshot();
		boolean pvp = player != null && player.getServer() != null && player.getServer().isPvpEnabled();
		boolean buildFlight = SovereignPermissions.canUseFlight(player, com.example.component.CommandMode.BUILD);
		boolean mineFlight = SovereignPermissions.canUseFlight(player, com.example.component.CommandMode.MINE);
		boolean designFlight = SovereignPermissions.canUseFlight(player, com.example.component.CommandMode.DESIGN);
		MarketplaceServerConfig marketCfg = MarketplaceServerConfig.getInstance();
		return new SyncServerConfigPayload(
			snap,
			pvp,
			buildFlight,
			mineFlight,
			designFlight,
			marketCfg.isAllowCloudMarketplaceImports(),
			marketCfg.getMaxServerImportBlocks()
		);
	}

	@Override
	public CustomPayload.Id<? extends CustomPayload> getId() {
		return ID;
	}
}
