package com.example.network;

import com.example.ExampleMod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/**
 * Client-to-server (C2S) payload notifying the server whether the player is currently
 * customizing a Pathway route in-game (drafting pending waypoints, moving a waypoint,
 * or editing inside a Pathway customization modal).
 *
 * <p>While {@code customizing} is {@code true}, the server completely disables the 90° Cone
 * Sweep / Banner of Courage charge and cancels any active scepter use so releasing right-click
 * can never select or rally minions accidentally.
 */
public record SetPathwayCustomizingPayload(boolean customizing) implements CustomPayload {

	public static final CustomPayload.Id<SetPathwayCustomizingPayload> ID = new CustomPayload.Id<>(
		Identifier.of(ExampleMod.MOD_ID, "set_pathway_customizing")
	);

	public static final PacketCodec<RegistryByteBuf, SetPathwayCustomizingPayload> PACKET_CODEC = PacketCodec.tuple(
		PacketCodecs.BOOL,
		SetPathwayCustomizingPayload::customizing,
		SetPathwayCustomizingPayload::new
	);

	@Override
	public Id<? extends CustomPayload> getId() {
		return ID;
	}
}
