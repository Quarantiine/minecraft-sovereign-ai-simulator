package com.example.network;

import com.example.ExampleMod;
import com.example.blueprint.StructureBlueprint;
import com.example.marketplace.BlueprintJsonCodec;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.netty.handler.codec.DecoderException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.block.BlockState;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/**
 * Chunked + GZIP-compressed S2C custom payload for synchronizing large custom blueprint catalogs
 * safely beneath Minecraft 1.21's 1 MB (1,048,576-byte) server-to-client CustomPayload limit.
 */
public record SyncCustomBlueprintsChunkPayload(
	UUID syncId,
	int chunkIndex,
	int totalChunks,
	byte[] data
) implements CustomPayload {

	/** 200 KB per S2C chunk (5x headroom beneath Minecraft 1.21's 1,048,576-byte S2C Netty limit). */
	public static final int MAX_CHUNK_BYTES = 200_000;
	public static final int MAX_CHUNKS = 64;
	public static final int MAX_UNCOMPRESSED_BYTES = 16 * 1024 * 1024;

	/**
	 * Total custom block count threshold above which S2C catalog sync switches automatically from
	 * legacy {@link SyncCustomBlueprintsPayload} to chunked GZIP packets (well below ~90k-block / 1 MB limit).
	 */
	public static final int CHUNKED_SYNC_BLOCK_THRESHOLD = 30_000;

	public static final CustomPayload.Id<SyncCustomBlueprintsChunkPayload> ID = new CustomPayload.Id<>(
		Identifier.of(ExampleMod.MOD_ID, "sync_custom_blueprints_chunk")
	);

	public static final PacketCodec<RegistryByteBuf, SyncCustomBlueprintsChunkPayload> PACKET_CODEC = new PacketCodec<>() {
		@Override
		public void encode(RegistryByteBuf buf, SyncCustomBlueprintsChunkPayload payload) {
			UUID id = payload.syncId() != null ? payload.syncId() : UUID.randomUUID();
			buf.writeLong(id.getMostSignificantBits());
			buf.writeLong(id.getLeastSignificantBits());
			buf.writeVarInt(payload.chunkIndex());
			buf.writeVarInt(payload.totalChunks());
			byte[] bytes = payload.data() != null ? payload.data() : new byte[0];
			if (bytes.length > MAX_CHUNK_BYTES) {
				throw new IllegalArgumentException("S2C blueprint chunk exceeds MAX_CHUNK_BYTES (" + bytes.length + ")");
			}
			buf.writeVarInt(bytes.length);
			buf.writeBytes(bytes);
		}

		@Override
		public SyncCustomBlueprintsChunkPayload decode(RegistryByteBuf buf) {
			UUID syncId = new UUID(buf.readLong(), buf.readLong());
			int chunkIndex = buf.readVarInt();
			int totalChunks = buf.readVarInt();
			int len = buf.readVarInt();
			if (len < 0 || len > MAX_CHUNK_BYTES) {
				throw new DecoderException("Invalid S2C blueprint chunk length: " + len);
			}
			byte[] bytes = new byte[len];
			buf.readBytes(bytes);
			return new SyncCustomBlueprintsChunkPayload(syncId, chunkIndex, totalChunks, bytes);
		}
	};

	public SyncCustomBlueprintsChunkPayload {
		data = data != null ? Arrays.copyOf(data, data.length) : new byte[0];
	}

	@Override
	public byte[] data() {
		return Arrays.copyOf(this.data, this.data.length);
	}

	@Override
	public CustomPayload.Id<? extends CustomPayload> getId() {
		return ID;
	}

	public static int countTotalBlocks(List<StructureBlueprint> blueprints) {
		if (blueprints == null || blueprints.isEmpty()) return 0;
		int total = 0;
		for (StructureBlueprint bp : blueprints) {
			if (bp != null) {
				total += bp.getBlockCount();
			}
		}
		return total;
	}

	/**
	 * Serializes a list of custom blueprints into compact palette-indexed JSON, GZIP-compresses it,
	 * and slices it into sequential {@link SyncCustomBlueprintsChunkPayload} S2C packets.
	 */
	public static List<SyncCustomBlueprintsChunkPayload> encodeToChunks(
		List<StructureBlueprint> blueprints
	) throws IOException {
		return encodeToChunks(
			blueprints,
			state -> (state == null || state.isAir()) ? "minecraft:air" : BlueprintJsonCodec.encodeBlockState(state)
		);
	}

	public static List<SyncCustomBlueprintsChunkPayload> encodeToChunks(
		List<StructureBlueprint> blueprints,
		Function<BlockState, String> stateEncoder
	) throws IOException {
		JsonObject root = new JsonObject();
		JsonArray arr = new JsonArray();
		if (blueprints != null) {
			for (StructureBlueprint bp : blueprints) {
				if (bp == null) continue;
				JsonObject item = new JsonObject();
				item.addProperty("id", bp.getId());
				item.addProperty("name", bp.getName());
				item.addProperty("description", bp.getDescription() != null ? bp.getDescription() : "");
				item.add("payload", BlueprintJsonCodec.encodePayloadObject(bp, stateEncoder));
				arr.add(item);
			}
		}
		root.add("blueprints", arr);

		byte[] rawUtf8 = BlueprintJsonCodec.COMPACT_GSON.toJson(root).getBytes(StandardCharsets.UTF_8);
		if (rawUtf8.length > MAX_UNCOMPRESSED_BYTES) {
			throw new IOException("Serialized custom blueprint catalog exceeds 16 MB safety cap");
		}
		byte[] compressed = ChunkedBlueprintUploadPayload.compressGzip(rawUtf8);

		UUID syncId = UUID.randomUUID();
		int totalChunks = Math.max(1, (compressed.length + MAX_CHUNK_BYTES - 1) / MAX_CHUNK_BYTES);
		if (totalChunks > MAX_CHUNKS) {
			throw new IOException("Custom blueprint catalog requires too many S2C chunks (" + totalChunks + " > " + MAX_CHUNKS + ")");
		}

		List<SyncCustomBlueprintsChunkPayload> chunks = new ArrayList<>(totalChunks);
		for (int i = 0; i < totalChunks; i++) {
			int start = i * MAX_CHUNK_BYTES;
			int end = Math.min(compressed.length, start + MAX_CHUNK_BYTES);
			chunks.add(new SyncCustomBlueprintsChunkPayload(syncId, i, totalChunks, Arrays.copyOfRange(compressed, start, end)));
		}
		return chunks;
	}
}
