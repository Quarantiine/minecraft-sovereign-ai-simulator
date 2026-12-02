package com.example.network;

import com.example.ExampleMod;
import io.netty.buffer.ByteBuf;
import java.util.function.IntFunction;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.function.ValueLists;
import net.minecraft.util.math.BlockPos;

/**
 * Client-to-server (C2S) payload dispatched when modifying a barrier zone (Sovereign Ward):
 * adding nodes, removing nodes, clearing active editing, sealing, expanding, or deleting zones.
 */
public record ModifyBarrierZonePayload(
	Action action,
	int zoneId,
	BlockPos pos,
	int minY,
	int maxY,
	String name
) implements CustomPayload {

	public enum Action {
		ADD_NODE,
		REMOVE_LAST_NODE,
		CLEAR_ACTIVE,
		SEAL_ZONE,
		EXPAND_ZONE,
		DELETE_ZONE,
		RESUME_ZONE,
		REMOVE_NODE,
		RENAME_ZONE,
		MOVE_NODE,
		SPLICE_ZONE;

		private static final IntFunction<Action> BY_ID = ValueLists.createIdToValueFunction(
			Action::ordinal,
			values(),
			ValueLists.OutOfBoundsHandling.ZERO
		);

		public static final PacketCodec<ByteBuf, Action> PACKET_CODEC = PacketCodecs.indexed(
			BY_ID,
			Action::ordinal
		);
	}

	public static final CustomPayload.Id<ModifyBarrierZonePayload> ID = new CustomPayload.Id<>(
		Identifier.of(ExampleMod.MOD_ID, "modify_barrier_zone")
	);

	public static final PacketCodec<RegistryByteBuf, ModifyBarrierZonePayload> PACKET_CODEC = PacketCodec.tuple(
		Action.PACKET_CODEC, ModifyBarrierZonePayload::action,
		PacketCodecs.VAR_INT, ModifyBarrierZonePayload::zoneId,
		BlockPos.PACKET_CODEC, ModifyBarrierZonePayload::pos,
		PacketCodecs.VAR_INT, ModifyBarrierZonePayload::minY,
		PacketCodecs.VAR_INT, ModifyBarrierZonePayload::maxY,
		PacketCodecs.STRING, ModifyBarrierZonePayload::name,
		ModifyBarrierZonePayload::new
	);

	@Override
	public CustomPayload.Id<? extends CustomPayload> getId() {
		return ID;
	}

	/**
	 * Encodes a list of {@link BlockPos} nodes as a compact semicolon-separated coordinate string
	 * for {@link Action#SPLICE_ZONE}.
	 */
	public static String encodeNodes(java.util.List<BlockPos> nodes) {
		if (nodes == null || nodes.isEmpty()) {
			return "";
		}
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < nodes.size(); i++) {
			BlockPos p = nodes.get(i);
			if (p == null) continue;
			if (!sb.isEmpty()) {
				sb.append(';');
			}
			sb.append(p.getX()).append(',').append(p.getY()).append(',').append(p.getZ());
		}
		return sb.toString();
	}

	/**
	 * Decodes a semicolon-separated coordinate string produced by {@link #encodeNodes(java.util.List)}.
	 */
	public static java.util.List<BlockPos> decodeNodes(String encoded) {
		java.util.List<BlockPos> result = new java.util.ArrayList<>();
		if (encoded == null || encoded.isBlank()) {
			return result;
		}
		String[] parts = encoded.split(";");
		for (String part : parts) {
			String[] coords = part.trim().split(",");
			if (coords.length != 3) continue;
			try {
				int x = Integer.parseInt(coords[0].trim());
				int y = Integer.parseInt(coords[1].trim());
				int z = Integer.parseInt(coords[2].trim());
				result.add(new BlockPos(x, y, z));
			} catch (NumberFormatException ignored) {
			}
		}
		return result;
	}
}
