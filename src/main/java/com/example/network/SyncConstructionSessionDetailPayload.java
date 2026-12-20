package com.example.network;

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
 * S2C payload synchronizing live progress, stall/wait state, and per-item availability
 * for an active unfinished blueprint when inspected via {@code UnfinishedBlueprintModalScreen}.
 */
public record SyncConstructionSessionDetailPayload(
	UUID sessionId,
	String blueprintName,
	int completedCount,
	int totalCount,
	boolean awaitingResources,
	int waitRemainingSeconds,
	List<MissingDetailEntry> missingItems
) implements CustomPayload {

	public record MissingDetailEntry(
		Identifier itemId,
		int missingCount,
		int availableCount,
		int craftableCount,
		String missingHint
	) {
		public MissingDetailEntry {
			craftableCount = Math.max(0, craftableCount);
			missingHint = missingHint != null ? missingHint : "";
		}

		public MissingDetailEntry(Identifier itemId, int missingCount, int availableCount) {
			this(itemId, missingCount, availableCount, 0, "");
		}

		public static final PacketCodec<RegistryByteBuf, MissingDetailEntry> PACKET_CODEC = PacketCodec.tuple(
			Identifier.PACKET_CODEC,
			MissingDetailEntry::itemId,
			PacketCodecs.VAR_INT,
			MissingDetailEntry::missingCount,
			PacketCodecs.VAR_INT,
			MissingDetailEntry::availableCount,
			PacketCodecs.VAR_INT,
			MissingDetailEntry::craftableCount,
			PacketCodecs.STRING,
			MissingDetailEntry::missingHint,
			MissingDetailEntry::new
		);
	}

	public static final CustomPayload.Id<SyncConstructionSessionDetailPayload> ID = new CustomPayload.Id<>(
		Identifier.of("modid-mmcli-agent-modding", "sync_construction_session_detail")
	);

	public static final PacketCodec<RegistryByteBuf, SyncConstructionSessionDetailPayload> PACKET_CODEC = PacketCodec.of(
		SyncConstructionSessionDetailPayload::write,
		SyncConstructionSessionDetailPayload::read
	);

	private static void write(SyncConstructionSessionDetailPayload payload, RegistryByteBuf buf) {
		Uuids.PACKET_CODEC.encode(buf, payload.sessionId());
		PacketCodecs.STRING.encode(buf, payload.blueprintName());
		buf.writeVarInt(payload.completedCount());
		buf.writeVarInt(payload.totalCount());
		buf.writeBoolean(payload.awaitingResources());
		buf.writeVarInt(payload.waitRemainingSeconds());
		buf.writeVarInt(payload.missingItems().size());
		for (MissingDetailEntry entry : payload.missingItems()) {
			MissingDetailEntry.PACKET_CODEC.encode(buf, entry);
		}
	}

	private static SyncConstructionSessionDetailPayload read(RegistryByteBuf buf) {
		UUID sessionId = Uuids.PACKET_CODEC.decode(buf);
		String blueprintName = PacketCodecs.STRING.decode(buf);
		int completedCount = buf.readVarInt();
		int totalCount = buf.readVarInt();
		boolean awaitingResources = buf.readBoolean();
		int waitRemainingSeconds = buf.readVarInt();
		int count = Math.max(0, buf.readVarInt());
		List<MissingDetailEntry> entries = new ArrayList<>(count);
		for (int i = 0; i < count; i++) {
			entries.add(MissingDetailEntry.PACKET_CODEC.decode(buf));
		}
		return new SyncConstructionSessionDetailPayload(
			sessionId,
			blueprintName,
			completedCount,
			totalCount,
			awaitingResources,
			waitRemainingSeconds,
			entries
		);
	}

	public SyncConstructionSessionDetailPayload {
		blueprintName = blueprintName != null ? blueprintName : "Blueprint";
		missingItems = missingItems != null ? List.copyOf(missingItems) : List.of();
	}

	@Override
	public Id<? extends CustomPayload> getId() {
		return ID;
	}
}
