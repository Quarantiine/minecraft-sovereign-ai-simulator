package com.example.network;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

/**
 * C2S payload dispatching per-voxel custom edits from the 3D Area Mode Editor:
 * each voxel in {@code [pos1, pos2]} (in {@code y -> x -> z} ascending order) maps to:
 * <ul>
 *   <li>{@code 0}: Untouched (leave world block/air as-is)</li>
 *   <li>{@code 1}: Remove (clear to air via targeted dismantle)</li>
 *   <li>{@code 2 + i}: Place {@code palette.get(i)}</li>
 * </ul>
 * Encoded as compact varint run-length pairs {@code (runLength, code)} to handle large
 * 3D volumes well under Minecraft's C2S custom payload cap.
 */
public record StartCustomAreaEditPayload(
	BlockPos pos1,
	BlockPos pos2,
	List<Integer> paletteRawStateIds,
	byte[] rleData
) implements CustomPayload {

	public static final int CODE_UNTOUCHED = 0;
	public static final int CODE_REMOVE = 1;
	public static final int CODE_PALETTE_OFFSET = 2;

	public static final CustomPayload.Id<StartCustomAreaEditPayload> ID = new CustomPayload.Id<>(
		Identifier.of("modid-mmcli-agent-modding", "start_custom_area_edit")
	);

	public static final PacketCodec<RegistryByteBuf, StartCustomAreaEditPayload> PACKET_CODEC = PacketCodec.tuple(
		BlockPos.PACKET_CODEC,
		StartCustomAreaEditPayload::pos1,
		BlockPos.PACKET_CODEC,
		StartCustomAreaEditPayload::pos2,
		PacketCodecs.VAR_INT.collect(PacketCodecs.toList()),
		StartCustomAreaEditPayload::paletteRawStateIds,
		PacketCodecs.BYTE_ARRAY,
		StartCustomAreaEditPayload::rleData,
		StartCustomAreaEditPayload::new
	);

	public StartCustomAreaEditPayload {
		paletteRawStateIds = paletteRawStateIds != null ? List.copyOf(paletteRawStateIds) : List.of();
		rleData = rleData != null ? rleData.clone() : new byte[0];
	}

	/**
	 * Compresses an array of per-voxel action codes using varint run-length encoding.
	 */
	public static byte[] encodeRle(int[] codes) {
		if (codes == null || codes.length == 0) {
			return new byte[0];
		}
		ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(4096, codes.length));
		int current = codes[0];
		int run = 1;
		for (int i = 1; i < codes.length; i++) {
			if (codes[i] == current) {
				run++;
			} else {
				writeVarInt(out, run);
				writeVarInt(out, current);
				current = codes[i];
				run = 1;
			}
		}
		writeVarInt(out, run);
		writeVarInt(out, current);
		return out.toByteArray();
	}

	/**
	 * Decodes varint run-length encoded bytes into an array of {@code expectedLength} voxel codes.
	 */
	public static int[] decodeRle(byte[] rle, int expectedLength) {
		if (expectedLength <= 0) {
			return new int[0];
		}
		int[] result = new int[expectedLength];
		if (rle == null || rle.length == 0) {
			return result;
		}
		int[] cursor = new int[] { 0 };
		int outIdx = 0;
		while (cursor[0] < rle.length && outIdx < expectedLength) {
			int run = readVarInt(rle, cursor);
			int code = readVarInt(rle, cursor);
			if (run <= 0) {
				break;
			}
			int end = Math.min(expectedLength, outIdx + run);
			for (int i = outIdx; i < end; i++) {
				result[i] = code;
			}
			outIdx = end;
		}
		return result;
	}

	public static List<BlockState> decodePalette(List<Integer> rawIds) {
		List<BlockState> states = new ArrayList<>(rawIds != null ? rawIds.size() : 0);
		if (rawIds == null) {
			return states;
		}
		for (Integer rawId : rawIds) {
			BlockState state = rawId != null ? Block.getStateFromRawId(rawId) : null;
			states.add(state != null ? state : Blocks.AIR.getDefaultState());
		}
		return states;
	}

	private static void writeVarInt(ByteArrayOutputStream out, int value) {
		int v = value;
		while ((v & ~0x7F) != 0) {
			out.write((v & 0x7F) | 0x80);
			v >>>= 7;
		}
		out.write(v);
	}

	private static int readVarInt(byte[] data, int[] cursor) {
		int value = 0;
		int shift = 0;
		while (cursor[0] < data.length) {
			int b = data[cursor[0]++] & 0xFF;
			value |= (b & 0x7F) << shift;
			if ((b & 0x80) == 0) {
				return value;
			}
			shift += 7;
			if (shift > 35) {
				return value;
			}
		}
		return value;
	}

	@Override
	public Id<? extends CustomPayload> getId() {
		return ID;
	}
}
