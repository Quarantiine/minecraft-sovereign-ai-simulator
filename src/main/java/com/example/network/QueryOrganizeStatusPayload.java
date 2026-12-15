package com.example.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/**
 * C2S payload requesting a live {@link SyncOrganizeStatusPayload} snapshot when the player
 * opens or refreshes the Barriers & Storage Manage modal.
 */
public record QueryOrganizeStatusPayload() implements CustomPayload {

	public static final CustomPayload.Id<QueryOrganizeStatusPayload> ID = new CustomPayload.Id<>(
		Identifier.of("modid-mmcli-agent-modding", "query_organize_status")
	);

	public static final PacketCodec<RegistryByteBuf, QueryOrganizeStatusPayload> PACKET_CODEC = PacketCodec.unit(
		new QueryOrganizeStatusPayload()
	);

	@Override
	public Id<? extends CustomPayload> getId() {
		return ID;
	}
}
