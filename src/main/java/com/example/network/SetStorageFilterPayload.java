package com.example.network;

import com.example.ExampleMod;
import java.util.List;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

/**
 * C2S payload sent from {@code BUILD -> BARRIER} (via {@code Cmd/Ctrl + Right-Click} on a storage
 * container or the storage filter modal) to set or clear a container's allowed-item filter,
 * or to match the container's current server-side contents.
 *
 * @param pos           Target container position (auto-paired with any double-chest half on server).
 * @param allowedItems  Allowed item registry IDs (empty clears filter unless {@code matchContents} is true).
 * @param matchContents When true, server reads authoritative container contents for preview without applying until {@code Apply}.
 */
public record SetStorageFilterPayload(
	BlockPos pos,
	List<Identifier> allowedItems,
	boolean matchContents
) implements CustomPayload {

	public static final CustomPayload.Id<SetStorageFilterPayload> ID = new CustomPayload.Id<>(
		Identifier.of(ExampleMod.MOD_ID, "set_storage_filter")
	);

	public static final PacketCodec<RegistryByteBuf, SetStorageFilterPayload> PACKET_CODEC = PacketCodec.tuple(
		BlockPos.PACKET_CODEC,
		SetStorageFilterPayload::pos,
		Identifier.PACKET_CODEC.collect(PacketCodecs.toList()),
		SetStorageFilterPayload::allowedItems,
		PacketCodecs.BOOL,
		SetStorageFilterPayload::matchContents,
		SetStorageFilterPayload::new
	);

	public SetStorageFilterPayload {
		allowedItems = allowedItems != null ? List.copyOf(allowedItems) : List.of();
	}

	public SetStorageFilterPayload(BlockPos pos, List<Identifier> allowedItems) {
		this(pos, allowedItems, false);
	}

	@Override
	public Id<? extends CustomPayload> getId() {
		return ID;
	}
}
