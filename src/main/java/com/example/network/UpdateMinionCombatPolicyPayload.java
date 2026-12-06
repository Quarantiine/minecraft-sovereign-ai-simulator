package com.example.network;

import com.example.ExampleMod;
import com.example.entity.custom.MinionCombatPolicy;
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
 * Client-to-server payload updating an individual minion's combat policy and custom target filter.
 *
 * @param minionId        The entity ID of the minion.
 * @param policy          The assigned {@link MinionCombatPolicy} (GLOBAL, PASSIVE, DEFENSIVE, CUSTOM).
 * @param disabledTargets List of hostile mob IDs disabled for this minion when CUSTOM policy is active.
 * @param targetedPlayers List of rival player UUIDs targeted by this minion when CUSTOM policy is active.
 */
public record UpdateMinionCombatPolicyPayload(
	int minionId,
	MinionCombatPolicy policy,
	List<Identifier> disabledTargets,
	List<UUID> targetedPlayers
) implements CustomPayload {

	public UpdateMinionCombatPolicyPayload(
		int minionId,
		MinionCombatPolicy policy,
		List<Identifier> disabledTargets
	) {
		this(minionId, policy, disabledTargets, List.of());
	}

	public static final CustomPayload.Id<UpdateMinionCombatPolicyPayload> ID = new CustomPayload.Id<>(
		Identifier.of(ExampleMod.MOD_ID, "update_minion_combat_policy")
	);

	public static final PacketCodec<RegistryByteBuf, UpdateMinionCombatPolicyPayload> PACKET_CODEC = PacketCodec.tuple(
		PacketCodecs.INTEGER,
		UpdateMinionCombatPolicyPayload::minionId,
		MinionCombatPolicy.PACKET_CODEC.cast(),
		UpdateMinionCombatPolicyPayload::policy,
		PacketCodecs.collection(ArrayList::new, Identifier.PACKET_CODEC),
		UpdateMinionCombatPolicyPayload::disabledTargets,
		PacketCodecs.collection(ArrayList::new, Uuids.PACKET_CODEC.cast()),
		UpdateMinionCombatPolicyPayload::targetedPlayers,
		UpdateMinionCombatPolicyPayload::new
	);

	@Override
	public Id<? extends CustomPayload> getId() {
		return ID;
	}
}
