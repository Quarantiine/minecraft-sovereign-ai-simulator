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
 * S2C payload returning the server-side contents of a container for preview inside
 * {@code ChestItemFilterModalScreen} when clicking {@code Match Chest} without applying
 * or saving the filter until the player explicitly clicks {@code Apply}.
 */
public record SyncMatchedContainerItemsPayload(
	BlockPos pos,
	List<Identifier> matchedItems
) implements CustomPayload {

	public static final CustomPayload.Id<SyncMatchedContainerItemsPayload> ID = new CustomPayload.Id<>(
		Identifier.of(ExampleMod.MOD_ID, "sync_matched_container_items")
	);

	public static final PacketCodec<RegistryByteBuf, SyncMatchedContainerItemsPayload> PACKET_CODEC = PacketCodec.tuple(
		BlockPos.PACKET_CODEC,
		SyncMatchedContainerItemsPayload::pos,
		Identifier.PACKET_CODEC.collect(PacketCodecs.toList()),
		SyncMatchedContainerItemsPayload::matchedItems,
		SyncMatchedContainerItemsPayload::new
	);

	public SyncMatchedContainerItemsPayload {
		pos = pos != null ? pos.toImmutable() : BlockPos.ORIGIN;
		matchedItems = matchedItems != null ? List.copyOf(matchedItems) : List.of();
	}

	@Override
	public Id<? extends CustomPayload> getId() {
		return ID;
	}
}
