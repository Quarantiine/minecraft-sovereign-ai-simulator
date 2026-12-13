package com.example.network;

import java.util.List;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

/**
 * S2C payload synchronizing a player's configured storage container access modes and per-container
 * allowed-item filters in the current dimension:
 * locked containers (red: no take, no store), take-only containers (amber: take allowed, no storing),
 * and item allowlists (independent of access mode; empty = Allow Any).
 */
public record SyncProtectedStoragePayload(
	List<BlockPos> positions,
	List<BlockPos> takeOnlyPositions,
	List<FilterEntry> itemFilters
) implements CustomPayload {

	public record FilterEntry(
		BlockPos pos,
		List<Identifier> allowedItems
	) {
		public static final PacketCodec<RegistryByteBuf, FilterEntry> PACKET_CODEC = PacketCodec.tuple(
			BlockPos.PACKET_CODEC,
			FilterEntry::pos,
			Identifier.PACKET_CODEC.collect(PacketCodecsListCompat.toList()),
			FilterEntry::allowedItems,
			FilterEntry::new
		);

		public FilterEntry {
			allowedItems = allowedItems != null ? List.copyOf(allowedItems) : List.of();
		}
	}

	public SyncProtectedStoragePayload(List<BlockPos> positions) {
		this(positions, List.of(), List.of());
	}

	public SyncProtectedStoragePayload(List<BlockPos> positions, List<BlockPos> takeOnlyPositions) {
		this(positions, takeOnlyPositions, List.of());
	}

	public static final CustomPayload.Id<SyncProtectedStoragePayload> ID = new CustomPayload.Id<>(
		Identifier.of("modid-mmcli-agent-modding", "sync_protected_storage")
	);

	public static final PacketCodec<RegistryByteBuf, SyncProtectedStoragePayload> PACKET_CODEC = PacketCodec.tuple(
		BlockPos.PACKET_CODEC.collect(PacketCodecsListCompat.toList()),
		SyncProtectedStoragePayload::positions,
		BlockPos.PACKET_CODEC.collect(PacketCodecsListCompat.toList()),
		SyncProtectedStoragePayload::takeOnlyPositions,
		FilterEntry.PACKET_CODEC.collect(PacketCodecsListCompat.toList()),
		SyncProtectedStoragePayload::itemFilters,
		SyncProtectedStoragePayload::new
	);

	public SyncProtectedStoragePayload {
		positions = positions != null ? List.copyOf(positions) : List.of();
		takeOnlyPositions = takeOnlyPositions != null ? List.copyOf(takeOnlyPositions) : List.of();
		itemFilters = itemFilters != null ? List.copyOf(itemFilters) : List.of();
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
