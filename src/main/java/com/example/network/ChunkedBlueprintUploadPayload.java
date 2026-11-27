package com.example.network;

import com.example.ExampleMod;
import com.example.blueprint.StructureBlueprint;
import com.example.marketplace.BlueprintJsonCodec;
import com.google.gson.JsonObject;
import io.netty.handler.codec.DecoderException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.block.BlockState;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/**
 * Chunked + GZIP-compressed C2S custom payload for transferring blueprints safely beneath
 * Minecraft 1.21's strict 32,767-byte serverbound CustomPayload Netty ceiling.
 *
 * <p>Even a 25,000-block structure typically compresses to 15–40 KB and arrives in 1–2 chunks
 * of at most {@link #MAX_CHUNK_BYTES} bytes each.
 */
public record ChunkedBlueprintUploadPayload(
	UUID transferId,
	int chunkIndex,
	int totalChunks,
	boolean marketplaceImport,
	byte[] data
) implements CustomPayload {

	/** Strictly below Minecraft 1.21's 32,767-byte C2S payload limit with >12 KB wire margin. */
	public static final int MAX_CHUNK_BYTES = 20_000;
	public static final int MAX_CHUNKS = 40;
	public static final int MAX_COMPRESSED_BYTES = 512 * 1024;
	public static final int MAX_UNCOMPRESSED_BYTES = 1024 * 1024;

	public static final CustomPayload.Id<ChunkedBlueprintUploadPayload> ID = new CustomPayload.Id<>(
		Identifier.of(ExampleMod.MOD_ID, "chunked_blueprint_upload")
	);

	public static final PacketCodec<RegistryByteBuf, ChunkedBlueprintUploadPayload> PACKET_CODEC = new PacketCodec<>() {
		@Override
		public void encode(RegistryByteBuf buf, ChunkedBlueprintUploadPayload payload) {
			UUID id = payload.transferId() != null ? payload.transferId() : UUID.randomUUID();
			buf.writeLong(id.getMostSignificantBits());
			buf.writeLong(id.getLeastSignificantBits());
			buf.writeVarInt(payload.chunkIndex());
			buf.writeVarInt(payload.totalChunks());
			buf.writeBoolean(payload.marketplaceImport());
			byte[] bytes = payload.data() != null ? payload.data() : new byte[0];
			if (bytes.length > MAX_CHUNK_BYTES) {
				throw new IllegalArgumentException("Chunk payload exceeds MAX_CHUNK_BYTES (" + bytes.length + ")");
			}
			buf.writeVarInt(bytes.length);
			buf.writeBytes(bytes);
		}

		@Override
		public ChunkedBlueprintUploadPayload decode(RegistryByteBuf buf) {
			UUID transferId = new UUID(buf.readLong(), buf.readLong());
			int chunkIndex = buf.readVarInt();
			int totalChunks = buf.readVarInt();
			boolean marketplaceImport = buf.readBoolean();
			int len = buf.readVarInt();
			if (len < 0 || len > MAX_CHUNK_BYTES) {
				throw new DecoderException("Invalid blueprint chunk length: " + len);
			}
			byte[] bytes = new byte[len];
			buf.readBytes(bytes);
			return new ChunkedBlueprintUploadPayload(transferId, chunkIndex, totalChunks, marketplaceImport, bytes);
		}
	};

	public ChunkedBlueprintUploadPayload {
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

	/**
	 * Serializes a {@link StructureBlueprint} into compact palette-indexed JSON, GZIP-compresses it,
	 * and slices it into sequential {@link ChunkedBlueprintUploadPayload} packets.
	 */
	public static List<ChunkedBlueprintUploadPayload> encodeToChunks(
		StructureBlueprint blueprint,
		boolean marketplaceImport
	) throws IOException {
		return encodeToChunks(
			blueprint,
			marketplaceImport,
			state -> (state == null || state.isAir()) ? "minecraft:air" : BlueprintJsonCodec.encodeBlockState(state)
		);
	}

	public static List<ChunkedBlueprintUploadPayload> encodeToChunks(
		StructureBlueprint blueprint,
		boolean marketplaceImport,
		Function<BlockState, String> stateEncoder
	) throws IOException {
		if (blueprint == null) {
			throw new IllegalArgumentException("Blueprint cannot be null");
		}
		JsonObject envelope = new JsonObject();
		envelope.addProperty("id", blueprint.getId());
		envelope.addProperty("name", blueprint.getName());
		envelope.addProperty("description", blueprint.getDescription() != null ? blueprint.getDescription() : "");
		envelope.add("payload", BlueprintJsonCodec.encodePayloadObject(blueprint, stateEncoder));

		byte[] rawUtf8 = BlueprintJsonCodec.COMPACT_GSON.toJson(envelope).getBytes(StandardCharsets.UTF_8);
		if (rawUtf8.length > MAX_UNCOMPRESSED_BYTES) {
			throw new IOException("Serialized blueprint exceeds 1 MB uncompressed safety cap");
		}
		byte[] compressed = compressGzip(rawUtf8);
		if (compressed.length > MAX_COMPRESSED_BYTES) {
			throw new IOException("Compressed blueprint exceeds 512 KB transfer safety cap");
		}

		UUID transferId = UUID.randomUUID();
		int totalChunks = Math.max(1, (compressed.length + MAX_CHUNK_BYTES - 1) / MAX_CHUNK_BYTES);
		if (totalChunks > MAX_CHUNKS) {
			throw new IOException("Blueprint requires too many chunks (" + totalChunks + " > " + MAX_CHUNKS + ")");
		}

		List<ChunkedBlueprintUploadPayload> chunks = new ArrayList<>(totalChunks);
		for (int i = 0; i < totalChunks; i++) {
			int start = i * MAX_CHUNK_BYTES;
			int end = Math.min(compressed.length, start + MAX_CHUNK_BYTES);
			byte[] slice = Arrays.copyOfRange(compressed, start, end);
			chunks.add(new ChunkedBlueprintUploadPayload(transferId, i, totalChunks, marketplaceImport, slice));
		}
		return chunks;
	}

	public static byte[] compressGzip(byte[] raw) throws IOException {
		ByteArrayOutputStream baos = new ByteArrayOutputStream(Math.min(raw.length, 32_768));
		try (GZIPOutputStream gzip = new GZIPOutputStream(baos)) {
			gzip.write(raw);
		}
		return baos.toByteArray();
	}

	/**
	 * Decompresses a GZIP byte stream with a hard upper byte ceiling to defend against zip-bombs.
	 */
	public static byte[] decompressGzipBounded(byte[] compressed, int maxUncompressedBytes) throws IOException {
		if (compressed == null || compressed.length == 0) {
			throw new IOException("Empty compressed payload");
		}
		ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(maxUncompressedBytes, 65_536));
		byte[] buffer = new byte[4096];
		int total = 0;
		try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(compressed))) {
			int read;
			while ((read = gzip.read(buffer)) != -1) {
				total += read;
				if (total > maxUncompressedBytes) {
					throw new IOException("Uncompressed blueprint exceeds safety cap (" + maxUncompressedBytes + " bytes)");
				}
				out.write(buffer, 0, read);
			}
		}
		return out.toByteArray();
	}
}
