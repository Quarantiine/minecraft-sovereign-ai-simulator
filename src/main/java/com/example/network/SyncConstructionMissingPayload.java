package com.example.network;

import com.example.ExampleMod;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.Uuids;

/**
 * Server-to-client (S2C) payload broadcasting active missing-resource shortages for an in-world
 * {@link com.example.construction.ConstructionSession} so the client highlights deficient blocks in red
 * and displays the targeted look-at missing card when the commander aims at them.
 */
public record SyncConstructionMissingPayload(
	UUID sessionId,
	String blueprintName,
	List<MissingEntry> missingItems
) implements CustomPayload {

	public record MissingEntry(Identifier itemId, int missingCount) {
		public static final PacketCodec<RegistryByteBuf, MissingEntry> PACKET_CODEC = new PacketCodec<>() {
			@Override
			public void encode(RegistryByteBuf buf, MissingEntry entry) {
				Identifier.PACKET_CODEC.encode(buf, entry.itemId());
				PacketCodecs.VAR_INT.encode(buf, Math.max(0, entry.missingCount()));
			}

			@Override
			public MissingEntry decode(RegistryByteBuf buf) {
				Identifier itemId = Identifier.PACKET_CODEC.decode(buf);
				int count = Math.max(0, PacketCodecs.VAR_INT.decode(buf));
				return new MissingEntry(itemId, count);
			}
		};
	}

	public SyncConstructionMissingPayload {
		blueprintName = blueprintName != null ? blueprintName : "";
		missingItems = missingItems != null ? List.copyOf(missingItems) : List.of();
	}

	public static final CustomPayload.Id<SyncConstructionMissingPayload> ID = new CustomPayload.Id<>(
		Identifier.of(ExampleMod.MOD_ID, "sync_construction_missing")
	);

	public static final PacketCodec<RegistryByteBuf, SyncConstructionMissingPayload> PACKET_CODEC = new PacketCodec<>() {
		@Override
		public void encode(RegistryByteBuf buf, SyncConstructionMissingPayload payload) {
			Uuids.PACKET_CODEC.encode(buf, payload.sessionId());
			PacketCodecs.STRING.encode(buf, payload.blueprintName());
			MissingEntry.PACKET_CODEC.collect(PacketCodecs.toList()).encode(buf, payload.missingItems());
		}

		@Override
		public SyncConstructionMissingPayload decode(RegistryByteBuf buf) {
			return new SyncConstructionMissingPayload(
				Uuids.PACKET_CODEC.decode(buf),
				PacketCodecs.STRING.decode(buf),
				MissingEntry.PACKET_CODEC.collect(PacketCodecs.toList()).decode(buf)
			);
		}
	};

	@Override
	public CustomPayload.Id<? extends CustomPayload> getId() {
		return ID;
	}
}
