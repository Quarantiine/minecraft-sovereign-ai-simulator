package com.example.network;

import com.example.ExampleMod;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.Uuids;

/**
 * Server-to-client (S2C) payload synchronizing the commander's saved minion combat target
 * filter (disabled mob types, opted-in targeted player UUIDs, and last-known player usernames).
 *
 * @param disabledTypes    Entity type identifiers minions are forbidden to target on sight.
 * @param targetedPlayers  Opted-in rival player UUIDs minions may target (with all their minions).
 * @param knownPlayerNames Map of targeted player UUIDs to their last known usernames.
 */
public record SyncTargetFilterPayload(
	List<Identifier> disabledTypes,
	List<UUID> targetedPlayers,
	Map<UUID, String> knownPlayerNames
) implements CustomPayload {

	public SyncTargetFilterPayload(List<Identifier> disabledTypes) {
		this(disabledTypes, List.of(), Map.of());
	}

	public static final CustomPayload.Id<SyncTargetFilterPayload> ID = new CustomPayload.Id<>(
		Identifier.of(ExampleMod.MOD_ID, "sync_target_filter")
	);

	public static final PacketCodec<RegistryByteBuf, SyncTargetFilterPayload> PACKET_CODEC = PacketCodec.tuple(
		Identifier.PACKET_CODEC.collect(PacketCodecs.toList()),
		SyncTargetFilterPayload::disabledTypes,
		PacketCodecs.collection(ArrayList::new, Uuids.PACKET_CODEC.cast()),
		SyncTargetFilterPayload::targetedPlayers,
		PacketCodecs.map(LinkedHashMap::new, Uuids.PACKET_CODEC.cast(), PacketCodecs.STRING),
		SyncTargetFilterPayload::knownPlayerNames,
		SyncTargetFilterPayload::new
	);

	@Override
	public CustomPayload.Id<? extends CustomPayload> getId() {
		return ID;
	}
}
