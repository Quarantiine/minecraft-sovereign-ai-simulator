package com.example.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/**
 * S2C payload synchronizing whether the player currently has an active Organize pass
 * and whether Organize is currently blocked by an active build or mine session.
 */
public record SyncOrganizeStatusPayload(
	boolean organizingActive,
	boolean blockedByConstruction
) implements CustomPayload {

	public static final CustomPayload.Id<SyncOrganizeStatusPayload> ID = new CustomPayload.Id<>(
		Identifier.of("modid-mmcli-agent-modding", "sync_organize_status")
	);

	public static final PacketCodec<RegistryByteBuf, SyncOrganizeStatusPayload> PACKET_CODEC = PacketCodec.tuple(
		PacketCodecs.BOOL,
		SyncOrganizeStatusPayload::organizingActive,
		PacketCodecs.BOOL,
		SyncOrganizeStatusPayload::blockedByConstruction,
		SyncOrganizeStatusPayload::new
	);

	@Override
	public Id<? extends CustomPayload> getId() {
		return ID;
	}
}
