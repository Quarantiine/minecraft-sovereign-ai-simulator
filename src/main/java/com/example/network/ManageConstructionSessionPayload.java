package com.example.network;

import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.Uuids;

/**
 * C2S payload sent when a player right-clicks an active unfinished blueprint
 * (while unselected in {@code BUILD -> BLUEPRINT}) to inspect its status, force-continue,
 * or cancel it while preserving already-placed blocks.
 */
public record ManageConstructionSessionPayload(
	UUID sessionId,
	Action action
) implements CustomPayload {

	public enum Action {
		QUERY_STATUS,
		CONTINUE,
		CANCEL;

		public static final PacketCodec<ByteBuf, Action> PACKET_CODEC = PacketCodecs.indexed(
			i -> (i >= 0 && i < values().length) ? values()[i] : QUERY_STATUS,
			Enum::ordinal
		);
	}

	public static final CustomPayload.Id<ManageConstructionSessionPayload> ID = new CustomPayload.Id<>(
		Identifier.of("modid-mmcli-agent-modding", "manage_construction_session")
	);

	public static final PacketCodec<RegistryByteBuf, ManageConstructionSessionPayload> PACKET_CODEC = PacketCodec.tuple(
		Uuids.PACKET_CODEC,
		ManageConstructionSessionPayload::sessionId,
		Action.PACKET_CODEC,
		ManageConstructionSessionPayload::action,
		ManageConstructionSessionPayload::new
	);

	@Override
	public Id<? extends CustomPayload> getId() {
		return ID;
	}
}
