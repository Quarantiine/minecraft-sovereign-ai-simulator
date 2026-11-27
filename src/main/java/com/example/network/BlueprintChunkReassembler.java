package com.example.network;

import com.example.blueprint.BlueprintBlock;
import com.example.blueprint.StructureBlueprint;
import com.example.marketplace.BlueprintJsonCodec;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.block.BlockState;

/**
 * Per-player server-side reassembly buffer for {@link ChunkedBlueprintUploadPayload}.
 * Enforces strict chunk counts, byte limits, transfer expiration, and zip-bomb caps.
 */
public final class BlueprintChunkReassembler {

	public static final long TRANSFER_TIMEOUT_MS = 30_000L;

	public enum Status {
		IN_PROGRESS,
		COMPLETED,
		REJECTED
	}

	public record CompletedUpload(StructureBlueprint blueprint, boolean marketplaceImport) {}

	public record AcceptResult(Status status, CompletedUpload completed, String errorMessage) {
		public static AcceptResult inProgress() {
			return new AcceptResult(Status.IN_PROGRESS, null, null);
		}

		public static AcceptResult completed(StructureBlueprint blueprint, boolean marketplaceImport) {
			return new AcceptResult(Status.COMPLETED, new CompletedUpload(blueprint, marketplaceImport), null);
		}

		public static AcceptResult rejected(String error) {
			return new AcceptResult(Status.REJECTED, null, error);
		}
	}

	private static final class PendingTransfer {
		final UUID transferId;
		final int totalChunks;
		final boolean marketplaceImport;
		final byte[][] chunks;
		final long startedAtMs;
		int receivedCount;
		int totalCompressedBytes;

		PendingTransfer(UUID transferId, int totalChunks, boolean marketplaceImport, long nowMs) {
			this.transferId = transferId;
			this.totalChunks = totalChunks;
			this.marketplaceImport = marketplaceImport;
			this.chunks = new byte[totalChunks][];
			this.startedAtMs = nowMs;
		}
	}

	private final Map<UUID, PendingTransfer> activeByPlayer = new ConcurrentHashMap<>();

	public AcceptResult acceptChunk(UUID playerUuid, ChunkedBlueprintUploadPayload payload) {
		return acceptChunk(
			playerUuid,
			payload,
			BlueprintJsonCodec::decodeBlockState,
			state -> state != null && !state.isAir() && BlueprintBlock.isSurvivalPlaceableBlock(state.getBlock())
		);
	}

	public AcceptResult acceptChunk(
		UUID playerUuid,
		ChunkedBlueprintUploadPayload payload,
		Function<String, BlockState> stateDecoder,
		Predicate<BlockState> blockFilter
	) {
		if (playerUuid == null || payload == null || payload.transferId() == null) {
			return AcceptResult.rejected("Invalid blueprint upload chunk.");
		}
		int totalChunks = payload.totalChunks();
		int chunkIndex = payload.chunkIndex();
		if (totalChunks < 1 || totalChunks > ChunkedBlueprintUploadPayload.MAX_CHUNKS) {
			return AcceptResult.rejected("Blueprint transfer exceeds maximum chunk limit.");
		}
		if (chunkIndex < 0 || chunkIndex >= totalChunks) {
			return AcceptResult.rejected("Blueprint chunk index out of range.");
		}
		byte[] bytes = payload.data();
		if (bytes.length == 0 || bytes.length > ChunkedBlueprintUploadPayload.MAX_CHUNK_BYTES) {
			return AcceptResult.rejected("Blueprint chunk size is out of bounds.");
		}

		long now = System.currentTimeMillis();
		pruneExpired(now);

		PendingTransfer transfer = this.activeByPlayer.get(playerUuid);
		if (transfer == null
			|| !transfer.transferId.equals(payload.transferId())
			|| transfer.totalChunks != totalChunks
			|| (now - transfer.startedAtMs) > TRANSFER_TIMEOUT_MS) {
			transfer = new PendingTransfer(payload.transferId(), totalChunks, payload.marketplaceImport(), now);
			this.activeByPlayer.put(playerUuid, transfer);
		}

		if (transfer.chunks[chunkIndex] == null) {
			if (transfer.totalCompressedBytes + bytes.length > ChunkedBlueprintUploadPayload.MAX_COMPRESSED_BYTES) {
				this.activeByPlayer.remove(playerUuid);
				return AcceptResult.rejected("Blueprint transfer exceeds 512 KB compressed limit.");
			}
			transfer.chunks[chunkIndex] = bytes;
			transfer.receivedCount++;
			transfer.totalCompressedBytes += bytes.length;
		}

		if (transfer.receivedCount < transfer.totalChunks) {
			return AcceptResult.inProgress();
		}

		this.activeByPlayer.remove(playerUuid);

		try {
			ByteArrayOutputStream merged = new ByteArrayOutputStream(transfer.totalCompressedBytes);
			for (int i = 0; i < transfer.totalChunks; i++) {
				if (transfer.chunks[i] == null) {
					return AcceptResult.rejected("Missing blueprint chunk " + i + ".");
				}
				merged.write(transfer.chunks[i]);
			}

			byte[] uncompressed = ChunkedBlueprintUploadPayload.decompressGzipBounded(
				merged.toByteArray(),
				ChunkedBlueprintUploadPayload.MAX_UNCOMPRESSED_BYTES
			);
			String jsonStr = new String(uncompressed, StandardCharsets.UTF_8);
			JsonObject envelope = JsonParser.parseString(jsonStr).getAsJsonObject();

			String id = envelope.has("id") && !envelope.get("id").isJsonNull() ? envelope.get("id").getAsString() : "";
			String name = envelope.has("name") && !envelope.get("name").isJsonNull() ? envelope.get("name").getAsString() : "";
			String desc = envelope.has("description") && !envelope.get("description").isJsonNull() ? envelope.get("description").getAsString() : "";
			if (id.isBlank() || name.isBlank()) {
				return AcceptResult.rejected("Invalid blueprint metadata: ID and Name are required.");
			}

			StructureBlueprint decoded = BlueprintJsonCodec.decodeBlueprint(
				envelope,
				id,
				name,
				desc,
				stateDecoder,
				blockFilter
			);
			return AcceptResult.completed(decoded, transfer.marketplaceImport);
		} catch (IOException | IllegalArgumentException | IllegalStateException e) {
			return AcceptResult.rejected(e.getMessage() != null ? e.getMessage() : "Corrupt blueprint transfer.");
		} catch (Exception e) {
			return AcceptResult.rejected("Failed to decode blueprint transfer.");
		}
	}

	public void clearPlayer(UUID playerUuid) {
		if (playerUuid != null) {
			this.activeByPlayer.remove(playerUuid);
		}
	}

	public void clearAll() {
		this.activeByPlayer.clear();
	}

	public int getActiveTransferCount() {
		return this.activeByPlayer.size();
	}

	private void pruneExpired(long nowMs) {
		Iterator<Map.Entry<UUID, PendingTransfer>> it = this.activeByPlayer.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, PendingTransfer> entry = it.next();
			if ((nowMs - entry.getValue().startedAtMs) > TRANSFER_TIMEOUT_MS) {
				it.remove();
			}
		}
	}
}
