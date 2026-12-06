package com.example.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

/**
 * C2S payload toggling protected "Do Not Touch" lock status on a storage container in {@code BUILD -> BARRIER} mode.
 */
public record ToggleProtectedStoragePayload(BlockPos pos) implements CustomPayload {

	public static final CustomPayload.Id<ToggleProtectedStoragePayload> ID = new CustomPayload.Id<>(
		Identifier.of("modid-mmcli-agent-modding", "toggle_protected_storage")
	);

	public static final PacketCodec<RegistryByteBuf, ToggleProtectedStoragePayload> PACKET_CODEC = PacketCodec.tuple(
		BlockPos.PACKET_CODEC,
		ToggleProtectedStoragePayload::pos,
		ToggleProtectedStoragePayload::new
	);

	@Override
	public Id<? extends CustomPayload> getId() {
		return ID;
	}
}
