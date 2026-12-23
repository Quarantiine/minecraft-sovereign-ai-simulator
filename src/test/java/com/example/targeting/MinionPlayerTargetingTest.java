package com.example.targeting;

import com.example.client.targeting.ClientTargetFilterTracker;
import com.example.entity.custom.MinionCombatPolicy;
import com.example.network.SyncTargetFilterPayload;
import com.example.network.UpdateMinionCombatPolicyPayload;
import com.example.network.UpdateTargetFilterPayload;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.util.Identifier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit and source-contract tests validating opt-in per-player PvP targeting:
 * - Unselected by default, self-targeting rejection, UUID sanitization
 * - Disconnect-resistant NBT persistence ("TargetedPlayers", "KnownPlayerNames")
 * - Network payload codecs (including legacy constructors)
 * - Rate-limited raid alerts
 * - Server PvP / team / universal damage callback / scepter ping / renderer contracts
 */
public class MinionPlayerTargetingTest {

	@AfterEach
	void cleanUp() {
		MinionTargetFilterManager.getInstance().clearAllTargetedPlayers();
		ClientTargetFilterTracker.clear();
		MinionPvpTargetingHelper.clearAlertCache();
	}

	@Test
	@DisplayName("Targeted players default to empty opt-in set and block self-targeting")
	void testOptInDefaultAndSelfExclusion() {
		MinionTargetFilterManager manager = MinionTargetFilterManager.getInstance();
		UUID alice = UUID.randomUUID();
		UUID bob = UUID.randomUUID();
		UUID charlie = UUID.randomUUID();

		Assertions.assertTrue(manager.getTargetedPlayers(alice).isEmpty());
		Assertions.assertFalse(manager.isPlayerTargeted(alice, bob));
		Assertions.assertFalse(manager.isPlayerTargeted(alice, alice));

		// Self-targeting and unknown arbitrary offline UUIDs are rejected
		List<UUID> sanitized = manager.sanitizeTargetedPlayers(
			alice,
			List.of(alice, bob, bob, charlie),
			List.of(alice, bob) // only bob is in the same game
		);
		Assertions.assertEquals(List.of(bob), sanitized);

		manager.setTargetedPlayers(alice, List.of(alice, bob));
		Assertions.assertEquals(Set.of(bob), manager.getTargetedPlayers(alice));
		Assertions.assertTrue(manager.isPlayerTargeted(alice, bob));
		Assertions.assertFalse(manager.isPlayerTargeted(bob, alice));

		// Even after Bob disconnects (not in online list), previously saved Bob stays keepable/removable
		List<UUID> keptWhileBobOffline = manager.sanitizeTargetedPlayers(alice, List.of(bob, charlie), List.of(alice));
		Assertions.assertEquals(List.of(bob), keptWhileBobOffline);
	}

	@Test
	@DisplayName("Anti-logout NBT persistence saves TargetedPlayers & KnownPlayerNames and stays compatible with legacy saves")
	void testNbtPersistenceAndLegacyCompat() {
		UUID alice = UUID.randomUUID();
		UUID bob = UUID.randomUUID();

		MinionTargetFilterPersistentState original = new MinionTargetFilterPersistentState();
		original.getDisabledByOwner().put(alice, Set.of(Identifier.ofVanilla("creeper")));
		original.getTargetedPlayersByOwner().put(alice, Set.of(bob));
		original.getKnownPlayerNames().put(bob, "BobBuilder");

		NbtCompound nbt = original.writeNbt(new NbtCompound(), null);
		MinionTargetFilterPersistentState loaded = MinionTargetFilterPersistentState.fromNbt(nbt, null);

		Assertions.assertEquals(Set.of(Identifier.ofVanilla("creeper")), loaded.getDisabledByOwner().get(alice));
		Assertions.assertEquals(Set.of(bob), loaded.getTargetedPlayersByOwner().get(alice));
		Assertions.assertEquals("BobBuilder", loaded.getKnownPlayerNames().get(bob));

		// Legacy NBT without TargetedPlayers/KnownPlayerNames loads cleanly with empty sets
		NbtCompound legacyNbt = new NbtCompound();
		NbtCompound legacyPlayers = new NbtCompound();
		legacyNbt.put("Players", legacyPlayers);
		MinionTargetFilterPersistentState legacyLoaded = MinionTargetFilterPersistentState.fromNbt(legacyNbt, null);
		Assertions.assertTrue(legacyLoaded.getTargetedPlayersByOwner().isEmpty());
		Assertions.assertTrue(legacyLoaded.getKnownPlayerNames().isEmpty());
	}

	@Test
	@DisplayName("Target filter & combat policy payloads round-trip player UUIDs and known names")
	void testPayloadCodecsWithPlayers() {
		UUID bob = UUID.randomUUID();
		Identifier creeper = Identifier.ofVanilla("creeper");

		UpdateTargetFilterPayload update = new UpdateTargetFilterPayload(List.of(creeper), List.of(bob));
		SyncTargetFilterPayload sync = new SyncTargetFilterPayload(List.of(creeper), List.of(bob), Map.of(bob, "Bob"));
		UpdateMinionCombatPolicyPayload policyPayload = new UpdateMinionCombatPolicyPayload(
			42,
			MinionCombatPolicy.CUSTOM,
			List.of(creeper),
			List.of(bob)
		);

		RegistryByteBuf buf = new RegistryByteBuf(Unpooled.buffer(), null);
		try {
			UpdateTargetFilterPayload.PACKET_CODEC.encode(buf, update);
			Assertions.assertEquals(update, UpdateTargetFilterPayload.PACKET_CODEC.decode(buf));

			SyncTargetFilterPayload.PACKET_CODEC.encode(buf, sync);
			Assertions.assertEquals(sync, SyncTargetFilterPayload.PACKET_CODEC.decode(buf));

			UpdateMinionCombatPolicyPayload.PACKET_CODEC.encode(buf, policyPayload);
			Assertions.assertEquals(policyPayload, UpdateMinionCombatPolicyPayload.PACKET_CODEC.decode(buf));

			Assertions.assertEquals(0, buf.readableBytes());
		} finally {
			buf.release();
		}

		// Legacy convenience constructors stay compatible
		UpdateTargetFilterPayload legacyUpdate = new UpdateTargetFilterPayload(List.of(creeper));
		Assertions.assertTrue(legacyUpdate.targetedPlayers().isEmpty());
		SyncTargetFilterPayload legacySync = new SyncTargetFilterPayload(List.of(creeper));
		Assertions.assertTrue(legacySync.targetedPlayers().isEmpty());
		Assertions.assertTrue(legacySync.knownPlayerNames().isEmpty());
		UpdateMinionCombatPolicyPayload legacyPolicy = new UpdateMinionCombatPolicyPayload(1, MinionCombatPolicy.GLOBAL, List.of());
		Assertions.assertTrue(legacyPolicy.targetedPlayers().isEmpty());
	}

	@Test
	@DisplayName("Raid alert cooldown rate-limits repeated alerts per defender/attacker pair")
	void testRaidAlertRateLimit() {
		Map<String, Long> map = new HashMap<>();
		UUID defender = UUID.randomUUID();
		UUID attacker1 = UUID.randomUUID();
		UUID attacker2 = UUID.randomUUID();

		Assertions.assertTrue(MinionPvpTargetingHelper.shouldSendRaidAlert(map, defender, attacker1, 1_000L, 15_000L));
		Assertions.assertFalse(MinionPvpTargetingHelper.shouldSendRaidAlert(map, defender, attacker1, 10_000L, 15_000L));
		Assertions.assertTrue(MinionPvpTargetingHelper.shouldSendRaidAlert(map, defender, attacker2, 10_000L, 15_000L),
			"Different attacker must trigger its own alert");
		Assertions.assertTrue(MinionPvpTargetingHelper.shouldSendRaidAlert(map, defender, attacker1, 16_001L, 15_000L),
			"Alert must resume once cooldown elapses");
	}

	@Test
	@DisplayName("Source contracts: PvP gate, ALLOW_DAMAGE hook, owner-scoped revenge, all-role rival targeting, and renderer indicator")
	void testPvpTargetingSourceContracts() throws IOException {
		String modSource = Files.readString(Path.of("src/main/java/com/example/ExampleMod.java"));
		Assertions.assertTrue(modSource.contains("ServerLivingEntityEvents.ALLOW_DAMAGE.register"));
		Assertions.assertTrue(modSource.contains("MinionPvpTargetingHelper::allowServerDamage"));

		String pvpHelper = Files.readString(Path.of("src/main/java/com/example/targeting/MinionPvpTargetingHelper.java"));
		Assertions.assertTrue(pvpHelper.contains("server.isPvpEnabled()"));
		Assertions.assertTrue(pvpHelper.contains("isAllowPlayerAndMinionPvp()"));
		Assertions.assertTrue(pvpHelper.contains("isAttackableRivalPlayer"));
		Assertions.assertTrue(pvpHelper.contains("areScoreboardAllies"));
		Assertions.assertTrue(pvpHelper.contains("boolean clearCustomPolicies"), "Admin clears must support resetting CUSTOM-policy minion target lists");

		String activeGoal = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/MinionActiveTargetGoal.java"));
		Assertions.assertTrue(activeGoal.contains("MinionPvpTargetingHelper.canEngageRivalEntity(minion, target, true)"));
		Assertions.assertTrue(activeGoal.contains("ally.isTargetEntityAllowed(target)"), "Sentry alert rallies must honor each ally's policy and target filters");

		String patrolGoal = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/MinionPatrolGoal.java"));
		Assertions.assertTrue(patrolGoal.contains("ally.isTargetEntityAllowed(target)"), "Patrol alarm rallies must honor each ally's policy and target filters");

		String minionEntity = Files.readString(Path.of("src/main/java/com/example/entity/custom/MinionEntity.java"));
		Assertions.assertTrue(minionEntity.contains("INDIVIDUAL_TARGETED_PLAYERS"));
		Assertions.assertTrue(minionEntity.contains("callSameTypeForRevenge()"), "RevengeGoal must scope alerts strictly to same-owner allies");
		Assertions.assertTrue(minionEntity.contains("canDamageRivalEntity"));
		Assertions.assertTrue(minionEntity.contains("this.isExplicitAssaultTargetAllowed(t)"), "acquireNextAssaultTarget must validate explicit assault target filters");
		Assertions.assertTrue(minionEntity.contains("this.pruneAssaultTargetsForUncheckedPlayers()"), "Policy switches and queue acquisition must prune unchecked targets");
		Assertions.assertTrue(minionEntity.contains("isRespectVanillaTeamAlliances()"), "MinionEntity.isAlliedTeammate must respect vanilla team alliance config toggle");
		Assertions.assertTrue(minionEntity.contains("CustomTargetsEpoch"), "MinionEntity must invalidate stale unloaded CUSTOM targeted players on chunk load");

		String directiveHelper = Files.readString(Path.of("src/main/java/com/example/item/custom/ScepterCommandDirectiveHelper.java"));
		Assertions.assertTrue(directiveHelper.contains("tryPingTargetEntity"));
		Assertions.assertTrue(directiveHelper.contains("findBestCombatTargetNear"));

		String badgeRenderer = Files.readString(Path.of("src/client/java/com/example/client/renderer/MinionOverheadBadgeFeatureRenderer.java"));
		Assertions.assertTrue(badgeRenderer.contains("getHostileRivalBanner"));
	}

	@Test
	@DisplayName("Custom targets clear epoch invalidates stale owner & global CUSTOM minion targets")
	void testCustomClearEpochProgression() {
		MinionTargetFilterManager mgr = MinionTargetFilterManager.getInstance();
		UUID owner = UUID.randomUUID();
		long baseEpoch = mgr.getEffectiveCustomClearEpoch(owner);
		long bumpedOwner = mgr.bumpCustomClearEpoch(owner);
		Assertions.assertTrue(bumpedOwner > baseEpoch);
		Assertions.assertEquals(bumpedOwner, mgr.getEffectiveCustomClearEpoch(owner));
		long bumpedAll = mgr.bumpCustomClearEpoch(null);
		Assertions.assertTrue(mgr.getEffectiveCustomClearEpoch(owner) >= bumpedAll);
	}
}
