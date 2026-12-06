package com.example.network;

import com.example.ExampleMod;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.Uuids;

/**
 * Client-to-server (C2S) payload submitting the commander's minion combat target filter
 * from the Target Filter modal: disabled hostile mob types and opted-in targeted player UUIDs.
 *
 * @param disabledTypes   Entity type identifiers minions must NOT attack on sight.
 * @param targetedPlayers Player UUIDs minions ARE authorized to attack (plus all their minions).
 */
public record UpdateTargetFilterPayload(
	List<Identifier> disabledTypes,
	List<UUID> targetedPlayers
) implements CustomPayload {

	public UpdateTargetFilterPayload(List<Identifier> disabledTypes) {
		this(disabledTypes, List.of());
	}

	public static final CustomPayload.Id<UpdateTargetFilterPayload> ID = new CustomPayload.Id<>(
		Identifier.of(ExampleMod.MOD_ID, "update_target_filter")
	);

	public static final PacketCodec<RegistryByteBuf, UpdateTargetFilterPayload> PACKET_CODEC = PacketCodec.tuple(
		Identifier.PACKET_CODEC.collect(PacketCodecs.toList()),
		UpdateTargetFilterPayload::disabledTypes,
		PacketCodecs.collection(ArrayList::new, Uuids.PACKET_CODEC.cast()),
		UpdateTargetFilterPayload::targetedPlayers,
		UpdateTargetFilterPayload::new
	);

	@Override
	public CustomPayload.Id<? extends CustomPayload> getId() {
		return ID;
	}
}
