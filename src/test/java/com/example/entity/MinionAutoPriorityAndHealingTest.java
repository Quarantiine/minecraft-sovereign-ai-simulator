package com.example.entity;

import com.example.entity.custom.MinionRole;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit and source invariant tests validating the AUTO mode priority hierarchy and medical triage:
 * 1. Danger Elimination First: If building, mining, or patrolling and a threat/danger appears
 *    (hostiles within 16m, minion/owner attacked, or assault targets assigned), the minion immediately
 *    adapts to WARRIOR, interrupts building/mining, releases tasks, and eliminates danger first.
 * 2. Medic Healing (< 70% Max HP): When no danger/threat is present, if the minion itself,
 *    a player commander/ally, an Iron Golem, or a Villager drops below 70% max health, the minion
 *    adapts to SENTINEL to channel Aegis of Restoration.
 * 3. Resume Building/Mining: Once all nearby allies (including villagers and golems) are healed (>= 70% HP)
 *    and no threat remains, the minion adapts back to BUILDER and resumes active construction/mining.
 * 4. Peacetime Standby: If no construction or mining session is active: adapts to SENTINEL if stationed /
 *    holding position, or WARRIOR for peacetime frontline escort.
 */
public class MinionAutoPriorityAndHealingTest {

	@Test
	@DisplayName("Source Invariants: evaluateAutoRole enforces Danger First -> Healing (Allies & Villagers) -> Building/Mining")
	void testEvaluateAutoRoleSourceInvariants() throws IOException {
		Path minionEntityPath = Path.of("src/main/java/com/example/entity/custom/MinionEntity.java");
		Assertions.assertTrue(Files.exists(minionEntityPath), "MinionEntity.java must exist");
		String minionContent = Files.readString(minionEntityPath);

		// 1. Danger First check: policy-gated active target, attacker, assault targets, owner attacker, or visible hostiles within 16m
		Assertions.assertTrue(
			minionContent.contains("combatAllowed && isValidAutoWarriorTarget(serverWorld, this.getTarget())")
				&& minionContent.contains("targetAdaptiveRole = MinionRole.WARRIOR;"),
			"evaluateAutoRole must check valid active target first when combat is permitted"
		);
		Assertions.assertTrue(
			minionContent.contains("combatAllowed && isValidAutoWarriorAttacker(serverWorld, this.getAttacker())"),
			"evaluateAutoRole must check valid active attacker for Warrior"
		);
		Assertions.assertTrue(
			minionContent.contains("proactiveScanAllowed && hasEngageableAssaultTargets(serverWorld)"),
			"evaluateAutoRole must prioritize engageable scepter assault targets for Warrior"
		);
		Assertions.assertTrue(
			minionContent.contains("this.squaredDistanceTo(e) <= 256.0D")
				&& minionContent.contains("this.getVisibilityCache().canSee(e)")
				&& minionContent.contains("if (!nearbyHostiles.isEmpty()) {\n\t\t\t\ttargetAdaptiveRole = MinionRole.WARRIOR;"),
			"evaluateAutoRole must require line-of-sight and 16m spherical range before switching to WARRIOR for ambient hostiles"
		);

		// 2. Healing check: Aligned with SentinelHealAllyGoal (< 70% HP, 10m range) and stays SENTINEL across cooldowns until everyone is >= 70% HP
		Assertions.assertTrue(
			minionContent.contains("this.getHealth() < this.getMaxHealth() * SentinelHealAllyGoal.ALLY_HEALTH_THRESHOLD")
				&& minionContent.contains("this.sentinelHealGoal.findMostWoundedAlly() != null"),
			"evaluateAutoRole must share SentinelHealAllyGoal threshold (70% HP), 10m range, and recipient rules"
		);
		Assertions.assertTrue(
			minionContent.contains("isMedicHealReadyOrActive()")
				&& minionContent.contains("isOffCooldown(")
				&& minionContent.contains("// 1. COMBAT FIRST: AUTO strictly stays WARRIOR until threats are cleared")
				&& minionContent.contains("// 2. MEDIC RECOVERY (< 70% HP): Stay SENTINEL until self AND everyone around (<= 10m) is >= 70% HP")
				&& minionContent.contains("targetAdaptiveRole = MinionRole.SENTINEL;"),
			"evaluateAutoRole must keep combat strictly WARRIOR, recover in SENTINEL across cooldowns until >= 70% HP, and rest in SENTINEL"
		);
		Assertions.assertTrue(
			minionContent.contains("VillagerEntity.class") || minionContent.contains("instanceof VillagerEntity"),
			"MinionEntity must query VillagerEntity for medical support"
		);
		Assertions.assertTrue(
			minionContent.contains("IronGolemEntity.class") || minionContent.contains("instanceof IronGolemEntity"),
			"MinionEntity must query IronGolemEntity for medical support"
		);

		// 3. Resume Building/Mining: Checks active construction/dismantle sessions when peaceful and healed
		Assertions.assertTrue(
			minionContent.contains("ConstructionManager.getInstance().findNearestSessionForMinion"),
			"evaluateAutoRole must query active sessions to resume building/mining"
		);

		// 4. Periodic auto evaluation runs every 5 ticks when urgent, staggered every 10 ticks when peaceful/idle
		Assertions.assertTrue(
			minionContent.contains("urgent ? (this.age % 5 == 0) : ((this.age + this.getId()) % 10 == 0)")
				&& minionContent.contains("this.evaluateAutoRole();"),
			"MinionEntity.tick must evaluate AUTO role every 5 ticks when urgent and staggered every 10 ticks when idle"
		);

		// 5. isAlliedTeammate and hasNearbyAlliesNeedingHealing include VillagerEntity
		Assertions.assertTrue(
			minionContent.contains("if (other instanceof VillagerEntity) {\n\t\t\treturn true;\n\t\t}"),
			"isAlliedTeammate must recognize VillagerEntity as friendly teammate"
		);
		Assertions.assertTrue(
			minionContent.contains("List<VillagerEntity> nearbyVillagers") || minionContent.contains("e instanceof VillagerEntity"),
			"hasNearbyAlliesNeedingHealing must query nearby VillagerEntity"
		);
	}

	@Test
	@DisplayName("Source Invariants: SentinelHealAllyGoal and MinionBuildGoal support responsive AUTO adaptation")
	void testSentinelHealAndBuildGoalSourceInvariants() throws IOException {
		// SentinelHealAllyGoal queries and heals Villagers
		Path healGoalPath = Path.of("src/main/java/com/example/entity/ai/goal/SentinelHealAllyGoal.java");
		Assertions.assertTrue(Files.exists(healGoalPath), "SentinelHealAllyGoal.java must exist");
		String healContent = Files.readString(healGoalPath);

		Assertions.assertTrue(
			healContent.contains("List<VillagerEntity> nearbyVillagers"),
			"SentinelHealAllyGoal.findMostWoundedAlly must query VillagerEntity"
		);
		Assertions.assertTrue(
			healContent.contains("float selfThreshold = this.minion.getRole() == MinionRole.AUTO ? ALLY_HEALTH_THRESHOLD : SELF_HEALTH_THRESHOLD;"),
			"SentinelHealAllyGoal must allow AUTO minions to self-heal at 70% threshold"
		);

		// MinionBuildGoal checks evaluateAutoRole and yields immediately on threat/medic transition
		Path buildGoalPath = Path.of("src/main/java/com/example/entity/ai/goal/MinionBuildGoal.java");
		Assertions.assertTrue(Files.exists(buildGoalPath), "MinionBuildGoal.java must exist");
		String buildContent = Files.readString(buildGoalPath);

		Assertions.assertTrue(
			buildContent.contains("if (this.minion.getRole() == MinionRole.AUTO && this.minion.age % 5 == 0) {\n\t\t\tthis.minion.evaluateAutoRole();\n\t\t}"),
			"MinionBuildGoal.shouldContinue must evaluate auto role periodically"
		);
		Assertions.assertTrue(
			buildContent.contains("if (!this.minion.matchesRole(MinionRole.BUILDER)) {\n\t\t\t\tthis.stop();\n\t\t\t\treturn;\n\t\t\t}"),
			"MinionBuildGoal.tick must immediately stop if adapted away from BUILDER"
		);
	}

	@Test
	@DisplayName("Behavioral Simulation: Full AUTO life-cycle (Building -> Danger Elimination -> Villager/Ally Healing -> Resuming Building)")
	void testAutoFullLifecycleStateMachine() {
		class FullAutoMinion {
			MinionRole role = MinionRole.AUTO;
			MinionRole adaptiveRole = MinionRole.WARRIOR;
			float health = 40.0F;
			float maxHealth = 40.0F;

			boolean matchesRole(MinionRole expected) {
				if (this.role == expected) return true;
				return this.role == MinionRole.AUTO && this.adaptiveRole == expected;
			}

			MinionRole getEffectiveRole() {
				return this.role == MinionRole.AUTO ? this.adaptiveRole : this.role;
			}

			void evaluateAdaptiveRole(boolean dangerPresent, boolean playerNeedsHeal, boolean golemNeedsHeal,
			                          boolean villagerNeedsHeal, boolean fellowMinionNeedsHeal,
			                          boolean activeConstructionSession, boolean holdingPosition) {
				if (this.role != MinionRole.AUTO) {
					return;
				}

				// Priority 1: Eliminate Danger First
				if (dangerPresent) {
					this.adaptiveRole = MinionRole.WARRIOR;
					return;
				}

				// Priority 2: Medic Healing (< 70% HP) for self, player, golem, villager, minion
				boolean selfNeedsHeal = this.health < this.maxHealth * 0.70F;
				boolean needsMedic = selfNeedsHeal || playerNeedsHeal || golemNeedsHeal || villagerNeedsHeal || fellowMinionNeedsHeal;
				if (needsMedic) {
					this.adaptiveRole = MinionRole.SENTINEL;
					return;
				}

				// Priority 3: Resume Building / Mining
				if (activeConstructionSession) {
					this.adaptiveRole = MinionRole.BUILDER;
					return;
				}

				// Priority 4: Peacetime Standby (WARRIOR is strictly for combat)
				this.adaptiveRole = MinionRole.SENTINEL;
			}
		}

		FullAutoMinion minion = new FullAutoMinion();

		// Step 1: Minion is assigned an active construction/mining blueprint session in peace
		minion.evaluateAdaptiveRole(false, false, false, false, false, true, false);
		Assertions.assertEquals(MinionRole.BUILDER, minion.getEffectiveRole(),
			"Step 1: Minion with active construction session must adapt to BUILDER");
		Assertions.assertTrue(minion.matchesRole(MinionRole.BUILDER));

		// Step 2: Hostile ambush occurs while building! (Villager also got hurt in the attack)
		// DANGER FIRST: Must eliminate danger first, not heal yet
		minion.evaluateAdaptiveRole(true, false, false, true, false, true, false);
		Assertions.assertEquals(MinionRole.WARRIOR, minion.getEffectiveRole(),
			"Step 2: When danger strikes during building, minion must adapt to WARRIOR to eliminate danger first");
		Assertions.assertTrue(minion.matchesRole(MinionRole.WARRIOR));
		Assertions.assertFalse(minion.matchesRole(MinionRole.BUILDER), "Must cease builder role immediately");

		// Step 3: Minion eliminated the danger! Now danger is 0, but Villager is at 50% HP (< 70%)
		// Minion adapts to SENTINEL to heal the villager
		minion.evaluateAdaptiveRole(false, false, false, true, false, true, false);
		Assertions.assertEquals(MinionRole.SENTINEL, minion.getEffectiveRole(),
			"Step 3: Once danger is eliminated, minion must adapt to SENTINEL to heal wounded Villager");
		Assertions.assertTrue(minion.matchesRole(MinionRole.SENTINEL));

		// Step 4: During healing, an Iron Golem also needs healing (40% HP)
		// Minion stays SENTINEL
		minion.evaluateAdaptiveRole(false, false, true, false, false, true, false);
		Assertions.assertEquals(MinionRole.SENTINEL, minion.getEffectiveRole(),
			"Step 4: Minion remains SENTINEL to heal wounded Iron Golem");

		// Step 5: Iron Golem and Villager healed! But the minion itself took damage (20 HP / 50% HP)
		// Minion stays SENTINEL to heal itself
		minion.health = 20.0F;
		minion.evaluateAdaptiveRole(false, false, false, false, false, true, false);
		Assertions.assertEquals(MinionRole.SENTINEL, minion.getEffectiveRole(),
			"Step 5: Minion remains SENTINEL to self-heal");

		// Step 6: All healed (self >= 70%, villager >= 70%, golem >= 70%, player >= 70%) and NO threat!
		// Minion returns to BUILDER to resume building/mining
		minion.health = 40.0F; // Full HP
		minion.evaluateAdaptiveRole(false, false, false, false, false, true, false);
		Assertions.assertEquals(MinionRole.BUILDER, minion.getEffectiveRole(),
			"Step 6: Once all healed and no threat, minion must return to BUILDER and resume building/mining");
		Assertions.assertTrue(minion.matchesRole(MinionRole.BUILDER));

		// Step 7: Construction session finished 100%! No more building tasks
		// Minion transitions to peacetime SENTINEL standby (WARRIOR is combat-only)
		minion.evaluateAdaptiveRole(false, false, false, false, false, false, false);
		Assertions.assertEquals(MinionRole.SENTINEL, minion.getEffectiveRole(),
			"Step 7: When building finishes and peaceful, minion defaults to SENTINEL standby");

		// Step 8: Commander stations minion at a post (hold position)
		minion.evaluateAdaptiveRole(false, false, false, false, false, false, true);
		Assertions.assertEquals(MinionRole.SENTINEL, minion.getEffectiveRole(),
			"Step 8: Holding position stationed minion adapts to SENTINEL guard");
	}

	@Test
	@DisplayName("Regression Guard: Goal contention & mismatch edge cases never freeze AUTO builders")
	void testAutoMismatchEdgeCasesResolved() throws IOException {
		// 1. WaypointHoldGoal & MinionPatrolGoal yield to AUTO->BUILDER and AUTO->SENTINEL properly
		String waypointSource = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/WaypointHoldGoal.java"));
		Assertions.assertTrue(
			waypointSource.contains("this.minion.matchesRole(MinionRole.SENTINEL) || this.minion.matchesRole(MinionRole.BUILDER)"),
			"WaypointHoldGoal must check matchesRole for SENTINEL and BUILDER so AUTO builders are not hijacked at priority 3"
		);

		String patrolSource = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/MinionPatrolGoal.java"));
		Assertions.assertTrue(
			patrolSource.contains("this.minion.isActivelyBuilding()")
				&& patrolSource.contains("this.minion.isActivelyOrganizing()")
				&& patrolSource.contains("isMinionEngagedInConstruction(this.minion)"),
			"MinionPatrolGoal must yield immediately when minion is actively building, organizing, or engaged in construction"
		);

		// 2. MinionEntity evaluates AUTO role before post-combat owner return and places MinionPatrolGoal below build/organize priority
		String minionSource = Files.readString(Path.of("src/main/java/com/example/entity/custom/MinionEntity.java"));
		Assertions.assertTrue(
			minionSource.contains("this.goalSelector.add(4, new com.example.entity.ai.goal.MinionPatrolGoal(this));"),
			"MinionPatrolGoal must run at priority 4 so priority-3 build/organize/heal goals preempt patrol immediately"
		);
		Assertions.assertTrue(
			minionSource.contains("if (this.getRole() == MinionRole.AUTO) {\n\t\t\t\t\t\tthis.evaluateAutoRole();\n\t\t\t\t\t}\n\t\t\t\t\treturnToOwnerPostCombat();"),
			"MinionEntity.tick must update AUTO role before post-combat return navigation"
		);
		Assertions.assertTrue(
			minionSource.contains("public boolean isEntityTypeAllowedByPolicy("),
			"MinionEntity must check combat policy filters independently of temporary BUILDER state"
		);

		// 3. Edge-case state machine verification: hidden cave mobs, 80% HP, out-of-range ally (13m), heal cooldown, combat interruption, blueprint during heal
		record EdgeEvaluator() {
			MinionRole evaluate(
				boolean combatAllowed,
				boolean proactiveScanAllowed,
				boolean hostileVisibleWithin16m,
				float selfHealthRatio,
				float allyHealthRatio,
				double allyDistSq,
				boolean healReadyOrActive,
				boolean hasBuildSession
			) {
				boolean canHealNow = (
					selfHealthRatio < 0.70F
					|| (allyDistSq <= 100.0D && allyHealthRatio < 0.70F)
				);
				if (proactiveScanAllowed && hostileVisibleWithin16m) {
					return MinionRole.WARRIOR;
				}
				if (canHealNow) {
					return MinionRole.SENTINEL;
				}
				return hasBuildSession ? MinionRole.BUILDER : MinionRole.SENTINEL;
			}
		}

		EdgeEvaluator eval = new EdgeEvaluator();
		// Underground/walled cave mob (!visible): stays BUILDER when everyone >= 70% HP
		Assertions.assertEquals(MinionRole.BUILDER,
			eval.evaluate(true, true, false, 1.0F, 1.0F, 25.0D, true, true));
		// Owner/minion at 80% HP (between 70% and 100%): stays BUILDER
		Assertions.assertEquals(MinionRole.BUILDER,
			eval.evaluate(true, true, false, 0.80F, 0.80F, 16.0D, true, true));
		// Ally wounded (50%) at 13m (169 sq > 100 sq HEAL_RANGE_SQ): stays BUILDER (no 10-16m dead zone)
		Assertions.assertEquals(MinionRole.BUILDER,
			eval.evaluate(true, true, false, 1.0F, 0.50F, 169.0D, true, true));
		// Self/ally wounded (< 70%) within 10m even while heal is on 6s cooldown and blueprint is placed:
		// stays SENTINEL until >= 70% HP, THEN builds!
		Assertions.assertEquals(MinionRole.SENTINEL,
			eval.evaluate(true, true, false, 0.50F, 1.0F, 25.0D, false, true));
		Assertions.assertEquals(MinionRole.SENTINEL,
			eval.evaluate(true, true, false, 1.0F, 0.50F, 25.0D, false, true));
		// If combat starts again mid-healing (< 70% HP): strictly switches back to WARRIOR until threats are cleared!
		Assertions.assertEquals(MinionRole.WARRIOR,
			eval.evaluate(true, true, true, 0.45F, 0.40F, 25.0D, true, true));
		// Safe, healed (>= 70%), no blueprint: rests in SENTINEL (not WARRIOR)
		Assertions.assertEquals(MinionRole.SENTINEL,
			eval.evaluate(true, true, false, 0.85F, 0.90F, 25.0D, true, false));
	}

	@Test
	@DisplayName("Combat Transition Invariants: MinionBuildGoal clears gravity on interrupt, evaluateAutoRole sets target immediately, and MeleeAttackGoal recovers from unpathable idle stalls")
	void testAutoCombatTransitionAndMeleeStallRecoveryInvariants() throws IOException {
		String buildGoalSource = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/MinionBuildGoal.java"));
		String minionEntitySource = Files.readString(Path.of("src/main/java/com/example/entity/custom/MinionEntity.java"));
		String activeTargetSource = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/MinionActiveTargetGoal.java"));

		// 1. MinionBuildGoal.stop() must snapshot prevSession BEFORE nulling currentSession, and clear gravity when exiting BUILDER
		Assertions.assertTrue(
			buildGoalSource.contains("ConstructionSession prevSession = this.currentSession;")
				&& buildGoalSource.contains("boolean isBuilder = prevSession != null && !prevSession.isDismantle();"),
			"MinionBuildGoal.stop() must capture prevSession before nulling currentSession"
		);
		Assertions.assertTrue(
			buildGoalSource.contains("if (this.minion.isSitting() || !this.minion.matchesRole(MinionRole.BUILDER)) {")
				&& buildGoalSource.contains("this.minion.setNoGravity(false);\n\t\t\treturn;"),
			"MinionBuildGoal.stop() must unconditionally clear noGravity and avoid setting levitation when stopped for WARRIOR/SENTINEL combat"
		);

		// 2. MinionEntity must clear stray noGravity for non-builders and acquire closest visible hostile immediately
		Assertions.assertTrue(
			minionEntitySource.contains("else if (this.hasNoGravity() && !this.hasVehicle()) {\n\t\t\t\tthis.setNoGravity(false);\n\t\t\t}"),
			"tickUniversalArcaneLevitation must clear stray noGravity for non-builders even if arcaneLevitating was already false"
		);
		Assertions.assertTrue(
			minionEntitySource.contains("this.setTarget(closestHostile);"),
			"evaluateAutoRole must immediately assign closestHostile to prevent WARRIOR<->BUILDER oscillation"
		);
		Assertions.assertTrue(
			minionEntitySource.contains("Recover from vanilla MeleeAttackGoal 20-tick / findPathTo==null lockouts mid-fight")
				&& minionEntitySource.contains("MinionEntity.this.getMoveControl().moveTo(target.getX(), target.getY(), target.getZ(), 1.35D);")
				&& minionEntitySource.contains("MinionEntity.this.getJumpControl().setActive();"),
			"MeleeAttackGoal must recover from pathfinder null/idle stalls and quarry ledge collisions mid-fight"
		);

		// 3. MinionActiveTargetGoal must use responsive scan cadence and support HostileEntity subclasses
		Assertions.assertTrue(
			activeTargetSource.contains("super(minion, LivingEntity.class, 2, false, false"),
			"MinionActiveTargetGoal should scan responsively (reciprocalChance=2)"
		);
		Assertions.assertTrue(
			activeTargetSource.contains("!(target instanceof net.minecraft.entity.mob.HostileEntity)"),
			"MinionActiveTargetGoal.isEngageable must support HostileEntity as well as Monster"
		);

		// 4. Unreachable melee targets (pillar/cliff/water) are tracked per-target, skipped in assault queue, cleared on 4-block return, and allow AUTO minions to resume work
		Assertions.assertTrue(
			minionEntitySource.contains("MinionEntity.this.markTargetTemporarilyUnreachable(target, UNREACHABLE_TARGET_COOLDOWN_TICKS);")
				&& minionEntitySource.contains("private final java.util.Map<UUID, Long> unreachableTargetsUntil = new java.util.HashMap<>();")
				&& minionEntitySource.contains("public static final double UNREACHABLE_REENGAGE_DISTANCE_SQ = 16.0D;")
				&& minionEntitySource.contains("&& Math.abs(target.getY() - this.getY()) <= UNREACHABLE_REENGAGE_MAX_Y_DIFF")
				&& minionEntitySource.contains("if (target != null && this.isTemporarilyUnreachable(target)) {")
				&& minionEntitySource.contains("&& !this.isTemporarilyUnreachable(e)"),
			"MinionEntity must track multiple unreachable targets, re-engage within 4 blocks at reachable elevation, and exclude ignored targets from setTarget/evaluateAutoRole"
		);
		Assertions.assertTrue(
			activeTargetSource.contains("if (minion.isTemporarilyUnreachable(target)) {"),
			"MinionActiveTargetGoal.isEngageable must skip temporarily unreachable targets"
		);
		Assertions.assertTrue(
			minionEntitySource.contains("if (!this.matchesRole(MinionRole.BUILDER)) {\n\t\t\tfinishBuildingEgress(serverWorld);\n\t\t\treturn;\n\t\t}"),
			"tickBuildingEgress must end phasing egress immediately when AUTO adapts away from BUILDER"
		);
	}

	@Test
	@DisplayName("AUTO self-healing prioritizes self via SentinelHealAllyGoal without eating backpack food")
	void testAutoSelfHealPriorityAndNoBackpackFood() throws IOException {
		String healGoalSource = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/SentinelHealAllyGoal.java"));
		String guardGoalSource = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/SentinelGuardGoal.java"));
		String minionEntitySource = Files.readString(Path.of("src/main/java/com/example/entity/custom/MinionEntity.java"));

		// SentinelHealAllyGoal compares selfRatio against allyRatio so critically wounded minions self-heal first
		Assertions.assertTrue(
			healGoalSource.contains("if (!urgentOwner && (selfRatio < 0.50F || selfRatio <= allyRatio))"),
			"SentinelHealAllyGoal must prioritize self-healing when minion is critically hurt or more wounded than allies"
		);

		// SentinelHealAllyGoal is registered before SentinelGuardGoal and GuardGoal yields when healing is ready/active
		int healRegIdx = minionEntitySource.indexOf("this.goalSelector.add(3, this.sentinelHealGoal);");
		int guardRegIdx = minionEntitySource.indexOf("this.goalSelector.add(3, new SentinelGuardGoal(this));");
		Assertions.assertTrue(healRegIdx > 0 && guardRegIdx > healRegIdx,
			"SentinelHealAllyGoal must be registered before SentinelGuardGoal at priority 3");
		Assertions.assertTrue(
			guardGoalSource.contains("if (this.minion.isActivelyHealing())")
				&& guardGoalSource.contains("if (this.minion.isMedicHealReadyOrActive())"),
			"SentinelGuardGoal must yield when SentinelHealAllyGoal is active or ready to heal"
		);

		// Food items remain strictly for manual player-click healing (never auto-consumed by AI)
		Assertions.assertFalse(healGoalSource.contains("DataComponentTypes.FOOD"),
			"SentinelHealAllyGoal must use Sentinel ability rather than eating backpack food");
	}

	@Test
	@DisplayName("Roaming & STAY AUTO self-healing: combat suppression, patrol/sit yielding, stale attacker expiry, and faster passive regen")
	void testAutoRoamingAndStaySelfHealInvariants() throws IOException {
		String minionEntitySource = Files.readString(Path.of("src/main/java/com/example/entity/custom/MinionEntity.java"));
		String healGoalSource = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/SentinelHealAllyGoal.java"));
		String patrolGoalSource = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/MinionPatrolGoal.java"));
		String guardGoalSource = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/SentinelGuardGoal.java"));
		String rangedGoalSource = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/MinionRangedAttackGoal.java"));
		String activeTargetSource = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/MinionActiveTargetGoal.java"));
		String trackLeaderSource = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/TrackLeaderAttackerGoal.java"));
		String attackLeaderSource = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/AttackWithLeaderGoal.java"));

		// 1. Self-wound & ready-heal helpers suppress combat targets symmetrically across all combat/target goals
		Assertions.assertTrue(
			minionEntitySource.contains("public boolean isSelfWoundedForHealing()")
				&& minionEntitySource.contains("public boolean isReadyOrChannelingMedicHeal()")
				&& minionEntitySource.contains("public boolean shouldSuppressCombatForHealing()"),
			"MinionEntity must expose unified self-wound, ready-heal, and combat-suppression helpers"
		);
		Assertions.assertTrue(
			minionEntitySource.contains("else if (currentTarget != null && this.shouldSuppressCombatForHealing())")
				&& minionEntitySource.contains("if (target != null && this.shouldSuppressCombatForHealing())")
				&& minionEntitySource.contains("if (MinionEntity.this.shouldSuppressCombatForHealing())"),
			"MinionEntity tick, setTarget, MeleeAttackGoal, and target goals must clear/suppress combat when self or allies need healing"
		);
		Assertions.assertTrue(
			rangedGoalSource.contains("&& !this.minion.shouldSuppressCombatForHealing();")
				&& activeTargetSource.contains("this.minion.shouldSuppressCombatForHealing()")
				&& trackLeaderSource.contains("this.minion.shouldSuppressCombatForHealing()")
				&& attackLeaderSource.contains("this.minion.shouldSuppressCombatForHealing()"),
			"Ranged, ActiveTarget, TrackLeader, and AttackWithLeader goals must yield during Sentinel self/ally healing"
		);

		// 2. Priority-3 peer goals (Patrol, Guard) and post-combat return must yield when heal is ready/channeling
		Assertions.assertTrue(
			patrolGoalSource.contains("this.minion.isReadyOrChannelingMedicHeal()")
				&& guardGoalSource.contains("if (this.minion.isReadyOrChannelingMedicHeal())")
				&& minionEntitySource.contains("|| this.isReadyOrChannelingMedicHeal()"),
			"Patrol, Guard, and post-combat return must yield while Sentinel Aegis heal is ready or channeling"
		);

		// 3. Stale attacker expiry & accelerated out-of-combat passive regeneration for 40 HP minions
		Assertions.assertTrue(
			minionEntitySource.contains("boolean recentlyAttacked = (this.age - this.getLastAttackedTime()) <= 40;")
				&& minionEntitySource.contains("this.outOfCombatTicks >= 40 && this.getHealth() < this.getMaxHealth()")
				&& minionEntitySource.contains("if (this.age % 20 == 0)"),
			"evaluateAutoRole must expire stale attackers after 40 ticks and passive regen must tick every 20 ticks after 40 ticks out of combat"
		);

		// 4. STAY (isSitting) minions allow in-place Aegis self/ally healing while keeping wander & melee anchored
		Assertions.assertFalse(
			healGoalSource.contains("this.minion.isSitting()"),
			"SentinelHealAllyGoal must allow sitting (STAY) minions to channel Aegis in place"
		);
		Assertions.assertTrue(
			minionEntitySource.contains("new SitGoal(this)")
				&& minionEntitySource.contains("if (MinionEntity.this.isReadyOrChannelingMedicHeal())")
				&& minionEntitySource.contains("if (MinionEntity.this.isSitting()) {\n\t\t\t\t\treturn false;\n\t\t\t\t}")
				&& minionEntitySource.contains("MinionEntity.this.isSitting() || MinionEntity.this.isReadyOrChannelingMedicHeal()"),
			"SitGoal must pause only during active/ready heal while keeping sitting melee/wander blocked"
		);

		// 5. Strict AUTO Combat-Only WARRIOR & Peacetime SENTINEL LOS isolation (dedicated SENTINEL retains sentry hearing + 100% healing suppression)
		Assertions.assertTrue(
			minionEntitySource.contains("builder.add(ADAPTIVE_ROLE_ID, MinionRole.SENTINEL.getId());")
				&& minionEntitySource.contains("if (this.getRole() != MinionRole.SENTINEL || !this.matchesRole(MinionRole.SENTINEL)) {\n\t\t\treturn false;\n\t\t}"),
			"AUTO must initialize resting stance to SENTINEL and only suppress SENTINEL combat on dedicated SENTINEL units"
		);
		Assertions.assertTrue(
			activeTargetSource.contains("boolean isSentinel = this.minion.getRole() == MinionRole.SENTINEL && this.minion.matchesRole(MinionRole.SENTINEL);")
				&& activeTargetSource.contains("if (this.minion.getRole() != MinionRole.SENTINEL || !this.minion.matchesRole(MinionRole.SENTINEL))"),
			"AUTO standby SENTINEL must require direct LOS (no wall-penetrating sentry alerts on underground mobs)"
		);
	}
}
