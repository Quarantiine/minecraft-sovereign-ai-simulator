package com.example.network;

import java.util.List;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

/**
 * S2C payload synchronizing a player's configured storage container access modes in the current dimension:
 * locked containers (red: no take, no store) and take-only containers (amber: take allowed, no storing).
 */
public record SyncProtectedStoragePayload(
	List<BlockPos> positions,
	List<BlockPos> takeOnlyPositions
) implements CustomPayload {

	public SyncProtectedStoragePayload(List<BlockPos> positions) {
		this(positions, List.of());
	}

	public static final CustomPayload.Id<SyncProtectedStoragePayload> ID = new CustomPayload.Id<>(
		Identifier.of("modid-mmcli-agent-modding", "sync_protected_storage")
	);

	public static final PacketCodec<RegistryByteBuf, SyncProtectedStoragePayload> PACKET_CODEC = PacketCodec.tuple(
		BlockPos.PACKET_CODEC.collect(PacketCodecsListCompat.toList()),
		SyncProtectedStoragePayload::positions,
		BlockPos.PACKET_CODEC.collect(PacketCodecsListCompat.toList()),
		SyncProtectedStoragePayload::takeOnlyPositions,
		SyncProtectedStoragePayload::new
	);

	public SyncProtectedStoragePayload {
		positions = positions != null ? List.copyOf(positions) : List.of();
		takeOnlyPositions = takeOnlyPositions != null ? List.copyOf(takeOnlyPositions) : List.of();
	}

	@Override
	public Id<? extends CustomPayload> getId() {
		return ID;
	}

	private static final class PacketCodecsListCompat {
		private static <B extends io.netty.buffer.ByteBuf, V> net.minecraft.network.codec.PacketCodec.ResultFunction<B, V, List<V>> toList() {
			return net.minecraft.network.codec.PacketCodecs.toList();
		}
	}
}
