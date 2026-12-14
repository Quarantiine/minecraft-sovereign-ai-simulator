package com.example.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/**
 * C2S payload requesting builder/auto minions near the player to start or cancel
 * a storage container Organize pass.
 */
public record OrganizeStoragePayload(boolean cancelOnly) implements CustomPayload {

	public static final CustomPayload.Id<OrganizeStoragePayload> ID = new CustomPayload.Id<>(
		Identifier.of("modid-mmcli-agent-modding", "organize_storage")
	);

	public static final PacketCodec<RegistryByteBuf, OrganizeStoragePayload> PACKET_CODEC = PacketCodec.tuple(
		PacketCodecs.BOOL,
		OrganizeStoragePayload::cancelOnly,
		OrganizeStoragePayload::new
	);

	@Override
	public Id<? extends CustomPayload> getId() {
		return ID;
	}
}
