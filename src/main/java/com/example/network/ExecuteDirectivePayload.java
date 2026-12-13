package com.example.network;

import com.example.ExampleMod;
import com.example.component.CommandMode;
import com.example.component.SquadGroup;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/**
 * Client-to-server (C2S) networking payload dispatched when executing a held Command Scepter
 * mode directive via {@code Cmd/Ctrl + Right-Click} (supported for {@link CommandMode#FOLLOW}
 * and {@link CommandMode#STAY} regardless of crosshair target).
 *
 * @param mode        The scepter command mode requested on client.
 * @param targetSquad The active squad filter channel requested on client.
 */
public record ExecuteDirectivePayload(
	CommandMode mode,
	SquadGroup targetSquad
) implements CustomPayload {

	public static final CustomPayload.Id<ExecuteDirectivePayload> ID = new CustomPayload.Id<>(
		Identifier.of(ExampleMod.MOD_ID, "execute_directive")
	);

	public static final PacketCodec<RegistryByteBuf, ExecuteDirectivePayload> PACKET_CODEC = PacketCodec.tuple(
		CommandMode.PACKET_CODEC,
		ExecuteDirectivePayload::mode,
		SquadGroup.PACKET_CODEC,
		ExecuteDirectivePayload::targetSquad,
		ExecuteDirectivePayload::new
	);

	@Override
	public Id<? extends CustomPayload> getId() {
		return ID;
	}
}
