package com.example.network;

import com.example.ExampleMod;
import com.example.patrol.PatrolRoute;
import java.util.List;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

/**
 * C2S payload sent when sealing a newly drafted Pathway patrol route or splicing
 * newly drawn nodes into an existing patrol route.
 */
public record SealPatrolRoutePayload(
	int routeId,
	String name,
	int colorRgb,
	PatrolRoute.PatrolMode patrolMode,
	List<BlockPos> waypoints,
	boolean createNew
) implements CustomPayload {

	public static final CustomPayload.Id<SealPatrolRoutePayload> ID = new CustomPayload.Id<>(
		Identifier.of(ExampleMod.MOD_ID, "seal_patrol_route")
	);

	public static final PacketCodec<RegistryByteBuf, SealPatrolRoutePayload> PACKET_CODEC = PacketCodec.tuple(
		PacketCodecs.VAR_INT, SealPatrolRoutePayload::routeId,
		PacketCodecs.STRING, SealPatrolRoutePayload::name,
		PacketCodecs.INTEGER, SealPatrolRoutePayload::colorRgb,
		PatrolRoute.PatrolMode.PACKET_CODEC, SealPatrolRoutePayload::patrolMode,
		BlockPos.PACKET_CODEC.collect(PacketCodecs.toList()), SealPatrolRoutePayload::waypoints,
		PacketCodecs.BOOL, SealPatrolRoutePayload::createNew,
		SealPatrolRoutePayload::new
	);

	@Override
	public CustomPayload.Id<? extends CustomPayload> getId() {
		return ID;
	}
}
