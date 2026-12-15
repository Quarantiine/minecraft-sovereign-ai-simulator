package com.example.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

/**
 * C2S payload toggling or setting protected storage access mode on a container in {@code BUILD -> BARRIER} mode.
 * {@code targetModeOrdinal < 0} performs the 3-step cycle ({@code OPEN -> TAKE_ONLY -> LOCKED -> OPEN});
 * {@code targetModeOrdinal == 0} ({@code OPEN}) sets the container directly to {@code OPEN} (Green);
 * {@code targetModeOrdinal == 1} ({@code TAKE_ONLY}) or {@code 2} ({@code LOCKED}) toggles that mode with {@code OPEN}.
 */
public record ToggleProtectedStoragePayload(BlockPos pos, int targetModeOrdinal) implements CustomPayload {

	public ToggleProtectedStoragePayload(BlockPos pos) {
		this(pos, -1);
	}

	public static final CustomPayload.Id<ToggleProtectedStoragePayload> ID = new CustomPayload.Id<>(
		Identifier.of("modid-mmcli-agent-modding", "toggle_protected_storage")
	);

	public static final PacketCodec<RegistryByteBuf, ToggleProtectedStoragePayload> PACKET_CODEC = PacketCodec.tuple(
		BlockPos.PACKET_CODEC,
		ToggleProtectedStoragePayload::pos,
		PacketCodecs.VAR_INT,
		ToggleProtectedStoragePayload::targetModeOrdinal,
		ToggleProtectedStoragePayload::new
	);

	@Override
	public Id<? extends CustomPayload> getId() {
		return ID;
	}
}
