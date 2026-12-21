package com.example.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

/**
 * C2S payload toggling whether a {@code TAKE_ONLY} or {@code OPEN} (unfiltered or filtered)
 * storage container is marked to be drained during an Organize pass.
 */
public record ToggleDrainStoragePayload(BlockPos pos) implements CustomPayload {

	public static final CustomPayload.Id<ToggleDrainStoragePayload> ID = new CustomPayload.Id<>(
		Identifier.of("modid-mmcli-agent-modding", "toggle_drain_storage")
	);

	public static final PacketCodec<RegistryByteBuf, ToggleDrainStoragePayload> PACKET_CODEC = PacketCodec.tuple(
		BlockPos.PACKET_CODEC,
		ToggleDrainStoragePayload::pos,
		ToggleDrainStoragePayload::new
	);

	@Override
	public Id<? extends CustomPayload> getId() {
		return ID;
	}
}
