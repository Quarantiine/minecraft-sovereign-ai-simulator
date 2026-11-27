package com.example.network;

import com.example.blueprint.BlueprintBlock;
import com.example.blueprint.StructureBlueprint;
import com.example.marketplace.BlueprintJsonCodec;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.block.BlockState;

/**
 * Client-side reassembler for {@link SyncCustomBlueprintsChunkPayload} S2C catalog broadcasts.
 */
public final class CustomBlueprintSyncReassembler {

	private UUID activeSyncId = null;
	private int totalChunks = 0;
	private byte[][] chunks = null;
	private int receivedCount = 0;
	private int totalCompressedBytes = 0;

	public synchronized Optional<List<StructureBlueprint>> acceptChunk(SyncCustomBlueprintsChunkPayload payload) {
		return acceptChunk(
			payload,
			BlueprintJsonCodec::decodeBlockState,
			state -> state != null && !state.isAir() && BlueprintBlock.isSurvivalPlaceableBlock(state.getBlock())
		);
	}

	public synchronized Optional<List<StructureBlueprint>> acceptChunk(
		SyncCustomBlueprintsChunkPayload payload,
		Function<String, BlockState> stateDecoder,
		Predicate<BlockState> blockFilter
	) {
		if (payload == null || payload.syncId() == null) {
			return Optional.empty();
		}
		int total = payload.totalChunks();
		int idx = payload.chunkIndex();
		if (total < 1 || total > SyncCustomBlueprintsChunkPayload.MAX_CHUNKS || idx < 0 || idx >= total) {
			return Optional.empty();
		}
		byte[] bytes = payload.data();
		if (bytes.length == 0 || bytes.length > SyncCustomBlueprintsChunkPayload.MAX_CHUNK_BYTES) {
			return Optional.empty();
		}

		if (this.activeSyncId == null || !this.activeSyncId.equals(payload.syncId()) || this.totalChunks != total) {
			this.activeSyncId = payload.syncId();
			this.totalChunks = total;
			this.chunks = new byte[total][];
			this.receivedCount = 0;
			this.totalCompressedBytes = 0;
		}

		if (this.chunks[idx] == null) {
			this.chunks[idx] = bytes;
			this.receivedCount++;
			this.totalCompressedBytes += bytes.length;
		}

		if (this.receivedCount < this.totalChunks) {
			return Optional.empty();
		}

		byte[][] completedChunks = this.chunks;
		int compressedSize = this.totalCompressedBytes;
		clear();

		try {
			ByteArrayOutputStream merged = new ByteArrayOutputStream(compressedSize);
			for (byte[] chunk : completedChunks) {
				if (chunk == null) {
					return Optional.empty();
				}
				merged.write(chunk);
			}

			byte[] uncompressed = ChunkedBlueprintUploadPayload.decompressGzipBounded(
				merged.toByteArray(),
				SyncCustomBlueprintsChunkPayload.MAX_UNCOMPRESSED_BYTES
			);
			JsonObject root = JsonParser.parseString(new String(uncompressed, StandardCharsets.UTF_8)).getAsJsonObject();
			List<StructureBlueprint> result = new ArrayList<>();
			if (root.has("blueprints") && root.get("blueprints").isJsonArray()) {
				JsonArray arr = root.getAsJsonArray("blueprints");
				for (JsonElement elem : arr) {
					if (!elem.isJsonObject()) continue;
					JsonObject item = elem.getAsJsonObject();
					String id = item.has("id") && !item.get("id").isJsonNull() ? item.get("id").getAsString() : null;
					String name = item.has("name") && !item.get("name").isJsonNull() ? item.get("name").getAsString() : null;
					String desc = item.has("description") && !item.get("description").isJsonNull() ? item.get("description").getAsString() : "";
					try {
						StructureBlueprint bp = BlueprintJsonCodec.decodeBlueprint(item, id, name, desc, stateDecoder, blockFilter);
						result.add(bp);
					} catch (Exception ignored) {
						// Skip any single corrupt entry without aborting the rest of the catalog sync
					}
				}
			}
			return Optional.of(result);
		} catch (Exception ignored) {
			return Optional.empty();
		}
	}

	public synchronized void clear() {
		this.activeSyncId = null;
		this.totalChunks = 0;
		this.chunks = null;
		this.receivedCount = 0;
		this.totalCompressedBytes = 0;
	}

	public synchronized boolean hasPendingSync() {
		return this.activeSyncId != null;
	}
}
