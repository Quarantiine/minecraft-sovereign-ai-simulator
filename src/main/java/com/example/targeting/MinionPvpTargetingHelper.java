package com.example.targeting;

import com.example.config.SovereignPermissions;
import com.example.config.SovereignServerConfig;
import com.example.entity.custom.FrostGrenadeEntity;
import com.example.entity.custom.MinionEntity;
import com.example.entity.custom.MinionRole;
import com.example.entity.custom.TntProjectileEntity;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.TntEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.scoreboard.AbstractTeam;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * Centralized server-authoritative evaluator for player-vs-player and minion-vs-rival-minion
 * engagement, damage gating, scoreboard team alliances, Creative/Spectator protection, and
 * rate-limited commander raid alerts.
 */
public final class MinionPvpTargetingHelper {

	public static final long RAID_ALERT_COOLDOWN_MS = 15_000L;

	private static final Map<String, Long> LAST_RAID_ALERT_MS = new ConcurrentHashMap<>();

	private MinionPvpTargetingHelper() {}

	/**
	 * Returns {@code true} when {@code target} is a tamed {@link MinionEntity} belonging to
	 * {@code attackerOrOwner} (or belonging to the same commander as an allied minion), so
	 * melee swings and player/squad projectiles pass harmlessly through friendly minions.
	 */
	public static boolean isSameCommanderMinion(Entity attackerOrOwner, Entity target) {
		if (!(target instanceof MinionEntity targetMinion) || !targetMinion.isTamed()) {
			return false;
		}
		UUID targetOwnerUuid = targetMinion.getOwnerUuid();
		if (targetOwnerUuid == null || attackerOrOwner == null) {
			return false;
		}
		if (targetOwnerUuid.equals(attackerOrOwner.getUuid())) {
			return true;
		}
		return attackerOrOwner instanceof MinionEntity allyMinion
			&& allyMinion.isTamed()
			&& targetOwnerUuid.equals(allyMinion.getOwnerUuid());
	}

	/**
	 * Returns {@code true} when {@code projectile} belongs to the same commander force as {@code target}
	 * (targeting a friendly minion, or an ally-minion projectile passing harmlessly through its own commander),
	 * safely falling back to {@link ProjectileEntityAccessor} when the owner minion died mid-flight or the
	 * commander is offline, in another dimension, or untracked on the client.
	 */
	public static boolean isSameCommanderProjectile(ProjectileEntity projectile, Entity target) {
		if (projectile == null || target == null) {
			return false;
		}
		Entity resolvedOwner = projectile.getOwner();
		if (resolvedOwner == null && projectile instanceof com.example.mixin.ProjectileEntityAccessor accessor) {
			resolvedOwner = accessor.getSovereignCachedOwner();
		}
		if (isSameCommanderMinion(resolvedOwner, target)) {
			return true;
		}
		if (target instanceof PlayerEntity targetPlayer
				&& resolvedOwner instanceof MinionEntity allyMinion
				&& allyMinion.isTamed()
				&& targetPlayer.getUuid().equals(allyMinion.getOwnerUuid())) {
			return true;
		}
		if (target instanceof MinionEntity targetMinion
				&& targetMinion.isTamed()
				&& targetMinion.getOwnerUuid() != null
				&& projectile instanceof com.example.mixin.ProjectileEntityAccessor accessor) {
			UUID projectileOwnerUuid = accessor.getSovereignOwnerUuid();
			return targetMinion.getOwnerUuid().equals(projectileOwnerUuid);
		}
		return false;
	}

	/**
	 * Checks whether PvP (player and rival-minion combat) is currently enabled on both the
	 * Minecraft server ({@code server.isPvpEnabled()}) and {@link SovereignServerConfig}.
	 */
	public static boolean isPvpAllowed(World world) {
		if (!(world instanceof ServerWorld serverWorld)) {
			return false;
		}
		MinecraftServer server = serverWorld.getServer();
		return server != null
			&& server.isPvpEnabled()
			&& SovereignServerConfig.getInstance().isAllowPlayerAndMinionPvp();
	}

	/**
	 * Resolves the owning player UUID for a {@link PlayerEntity} or {@link MinionEntity}.
	 */
	public static UUID resolveOwnerPlayerUuid(Entity entity) {
		if (entity instanceof PlayerEntity player) {
			return player.getUuid();
		}
		if (entity instanceof MinionEntity minion && minion.isTamed()) {
			return minion.getOwnerUuid();
		}
		return null;
	}

	/**
	 * Traces a damage source (including projectiles and TNT owned by a player or minion)
	 * back to the commanding player's UUID if applicable.
	 */
	public static UUID resolveAttackerOwnerUuid(DamageSource source) {
		if (source == null) {
			return null;
		}
		UUID fromAttacker = resolveFromProjectileOrEntity(source.getAttacker());
		if (fromAttacker != null) {
			return fromAttacker;
		}
		return resolveFromProjectileOrEntity(source.getSource());
	}

	public static UUID resolveFromProjectileOrEntity(Entity entity) {
		if (entity == null) {
			return null;
		}
		UUID direct = resolveOwnerPlayerUuid(entity);
		if (direct != null) {
			return direct;
		}
		if (entity instanceof ProjectileEntity projectile) {
			Entity owner = projectile.getOwner();
			if (owner == null && projectile instanceof com.example.mixin.ProjectileEntityAccessor accessor) {
				owner = accessor.getSovereignCachedOwner();
			}
			if (owner != null && owner != entity) {
				return resolveFromProjectileOrEntity(owner);
			}
			if (projectile instanceof com.example.mixin.ProjectileEntityAccessor accessor) {
				UUID rawOwnerUuid = accessor.getSovereignOwnerUuid();
				if (rawOwnerUuid != null && isKnownPlayerUuid(projectile.getWorld(), rawOwnerUuid)) {
					return rawOwnerUuid;
				}
			}
		}
		if (entity instanceof TntEntity tnt) {
			Entity owner = tnt.getOwner();
			if (owner != null && owner != entity) {
				return resolveFromProjectileOrEntity(owner);
			}
		}
		return null;
	}

	public static boolean isAttackableRivalPlayer(PlayerEntity target) {
		return target != null && target.isAlive() && !target.isCreative() && !target.isSpectator();
	}

	/**
	 * Returns true if {@code ownerA} and {@code ownerB} share a vanilla scoreboard team with
	 * friendly fire disabled, and team alliance protection is enabled in config.
	 */
	public static boolean areScoreboardAllies(ServerWorld world, UUID ownerA, UUID ownerB) {
		if (world == null || ownerA == null || ownerB == null || ownerA.equals(ownerB)) {
			return false;
		}
		if (!SovereignServerConfig.getInstance().isRespectVanillaTeamAlliances()) {
			return false;
		}
		MinecraftServer server = world.getServer();
		if (server == null) {
			return false;
		}
		AbstractTeam teamA = resolveTeam(server, ownerA);
		AbstractTeam teamB = resolveTeam(server, ownerB);
		return teamA != null && teamA.equals(teamB) && !teamA.isFriendlyFireAllowed();
	}

	private static boolean isKnownPlayerUuid(World world, UUID uuid) {
		if (uuid == null) {
			return false;
		}
		if (world instanceof ServerWorld serverWorld && serverWorld.getServer() != null
				&& serverWorld.getServer().getPlayerManager().getPlayer(uuid) != null) {
			return true;
		}
		return MinionTargetFilterManager.getInstance().getKnownPlayerName(uuid) != null;
	}

	private static AbstractTeam resolveTeam(MinecraftServer server, UUID playerUuid) {
		ServerPlayerEntity online = server.getPlayerManager().getPlayer(playerUuid);
		if (online != null) {
			return online.getScoreboardTeam();
		}
		String knownName = MinionTargetFilterManager.getInstance().getKnownPlayerName(playerUuid);
		if (knownName != null && !knownName.isBlank()) {
			return server.getScoreboard().getScoreHolderTeam(knownName);
		}
		return null;
	}

	/**
	 * Evaluates whether {@code attacker} minion may actively target/engage {@code target}
	 * (where {@code target} is another player or another player's minion).
	 *
	 * @param attacker           The attacking minion.
	 * @param target             Candidate player or minion target.
	 * @param requireFilterOptIn True for proactive on-sight / leader-assist acquisition (checks commander's
	 *                           opt-in player list); false for direct self-defense retaliation or explicit scepter pings.
	 */
	public static boolean canEngageRivalEntity(MinionEntity attacker, LivingEntity target, boolean requireFilterOptIn) {
		if (attacker == null || target == null || !target.isAlive() || target.isRemoved()) {
			return false;
		}
		if (attacker.matchesRole(MinionRole.BUILDER)) {
			return false;
		}
		UUID attackerOwnerUuid = attacker.getOwnerUuid();
		if (attackerOwnerUuid == null) {
			return false;
		}
		UUID targetOwnerUuid = resolveOwnerPlayerUuid(target);
		if (targetOwnerUuid == null || attackerOwnerUuid.equals(targetOwnerUuid)) {
			return false;
		}
		if (!(attacker.getWorld() instanceof ServerWorld serverWorld)) {
			return false;
		}
		if (!canCommanderUsePvp(serverWorld, attackerOwnerUuid)) {
			return false;
		}
		if (areScoreboardAllies(serverWorld, attackerOwnerUuid, targetOwnerUuid)) {
			return false;
		}
		if (target instanceof PlayerEntity rivalPlayer) {
			if (!isAttackableRivalPlayer(rivalPlayer)) {
				return false;
			}
		} else if (target instanceof MinionEntity rivalMinion) {
			if (!canEngageRivalMinion(serverWorld, rivalMinion)) {
				return false;
			}
		} else {
			return false;
		}

		return !requireFilterOptIn || attacker.isPlayerTargeted(targetOwnerUuid);
	}

	/**
	 * Evaluates whether a commander's force (direct ping or minion combat) is permitted to attack a
	 * rival entity on PvP/permission/alliance grounds (without requiring prior Target Filter opt-in).
	 */
	public static boolean canDamageRivalEntity(World world, UUID attackerOwnerUuid, Entity target) {
		if (!(world instanceof ServerWorld serverWorld) || attackerOwnerUuid == null || target == null) {
			return false;
		}
		UUID targetOwnerUuid = resolveOwnerPlayerUuid(target);
		if (targetOwnerUuid == null) {
			return true;
		}
		if (attackerOwnerUuid.equals(targetOwnerUuid)) {
			// Friendly fire on same-owner minions is always blocked
			return !(target instanceof MinionEntity);
		}
		if (!canCommanderUsePvp(serverWorld, attackerOwnerUuid)) {
			return false;
		}
		if (areScoreboardAllies(serverWorld, attackerOwnerUuid, targetOwnerUuid)) {
			return false;
		}
		if (target instanceof PlayerEntity rivalPlayer) {
			return isAttackableRivalPlayer(rivalPlayer);
		}
		if (target instanceof MinionEntity rivalMinion) {
			return canEngageRivalMinion(serverWorld, rivalMinion);
		}
		return true;
	}

	private static boolean canCommanderUsePvp(ServerWorld world, UUID ownerUuid) {
		if (!isPvpAllowed(world)) {
			return false;
		}
		MinecraftServer server = world.getServer();
		if (server != null) {
			ServerPlayerEntity onlineOwner = server.getPlayerManager().getPlayer(ownerUuid);
			if (onlineOwner != null && !SovereignPermissions.canUsePvp(onlineOwner)) {
				return false;
			}
		}
		return true;
	}

	private static boolean canEngageRivalMinion(ServerWorld world, MinionEntity rivalMinion) {
		SovereignServerConfig cfg = SovereignServerConfig.getInstance();
		if (!cfg.isAllowAttackingRivalBuilders() && rivalMinion.matchesRole(MinionRole.BUILDER)) {
			return false;
		}
		if (!cfg.isAllowAttackingOfflinePlayerMinions()) {
			UUID rivalOwnerUuid = rivalMinion.getOwnerUuid();
			MinecraftServer server = world.getServer();
			if (rivalOwnerUuid == null || server == null || server.getPlayerManager().getPlayer(rivalOwnerUuid) == null) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Server-authoritative {@code ServerLivingEntityEvents.ALLOW_DAMAGE} guard enforcing
	 * PvP, scoreboard team alliance, and friendly-fire rules across melee, arrows, tridents,
	 * Frost Grenades, and TNT projectiles, and dispatching rate-limited raid alerts.
	 */
	public static boolean allowServerDamage(LivingEntity victim, DamageSource source, float amount) {
		if (victim == null || source == null || !(victim.getWorld() instanceof ServerWorld serverWorld)) {
			return true;
		}
		UUID victimOwnerUuid = resolveOwnerPlayerUuid(victim);
		if (victimOwnerUuid == null) {
			return true;
		}
		UUID attackerOwnerUuid = resolveAttackerOwnerUuid(source);
		if (attackerOwnerUuid == null) {
			if (source.getSource() instanceof ProjectileEntity proj && isSameCommanderProjectile(proj, victim)) {
				return false;
			}
			return true;
		}

		boolean isMinionOrModProjectile = isMinionOrModCombatSource(source);
		if (attackerOwnerUuid.equals(victimOwnerUuid)) {
			if (victim instanceof MinionEntity) {
				return false;
			}
			// A player's own minions may never injure their commander, though vanilla self-TNT stays intact
			return !(victim instanceof PlayerEntity && isMinionDirectOrOwnedProjectile(source));
		}

		if (victim instanceof PlayerEntity && !isMinionOrModProjectile) {
			// Pure player-vs-player vanilla hits are handled by vanilla server PvP/team checks
			return true;
		}

		if (!canDamageRivalEntity(serverWorld, attackerOwnerUuid, victim)) {
			return false;
		}

		if (victim instanceof MinionEntity victimMinion) {
			notifyDefendingCommanderIfUnderRaid(serverWorld, attackerOwnerUuid, victimMinion);
		} else if (victim instanceof PlayerEntity rivalPlayer && isMinionOrModProjectile) {
			notifyPlayerOfMinionRaid(serverWorld, attackerOwnerUuid, rivalPlayer);
		}
		return true;
	}

	private static boolean isMinionOrModCombatSource(DamageSource source) {
		Entity src = source.getSource();
		Entity atk = source.getAttacker();
		return isMinionDirectOrOwnedProjectile(source)
			|| src instanceof FrostGrenadeEntity
			|| src instanceof TntProjectileEntity
			|| atk instanceof FrostGrenadeEntity
			|| atk instanceof TntProjectileEntity;
	}

	private static boolean isMinionDirectOrOwnedProjectile(DamageSource source) {
		Entity src = source.getSource();
		Entity atk = source.getAttacker();
		if (src instanceof MinionEntity || atk instanceof MinionEntity) {
			return true;
		}
		if (src instanceof ProjectileEntity proj
				&& (proj.getOwner() instanceof MinionEntity
					|| (proj instanceof com.example.mixin.ProjectileEntityAccessor accessor
						&& accessor.getSovereignCachedOwner() instanceof MinionEntity))) {
			return true;
		}
		return src instanceof TntEntity tnt && tnt.getOwner() instanceof MinionEntity;
	}

	public static void notifyDefendingCommanderIfUnderRaid(ServerWorld world, UUID attackerOwnerUuid, MinionEntity victimMinion) {
		if (world == null || attackerOwnerUuid == null || victimMinion == null) {
			return;
		}
		if (!SovereignServerConfig.getInstance().isNotifyDefendingCommanderOnRaid()) {
			return;
		}
		UUID defenderUuid = victimMinion.getOwnerUuid();
		if (defenderUuid == null || defenderUuid.equals(attackerOwnerUuid) || world.getServer() == null) {
			return;
		}
		ServerPlayerEntity defender = world.getServer().getPlayerManager().getPlayer(defenderUuid);
		if (defender == null) {
			return;
		}
		if (!shouldSendRaidAlert(LAST_RAID_ALERT_MS, defenderUuid, attackerOwnerUuid, System.currentTimeMillis(), RAID_ALERT_COOLDOWN_MS)) {
			return;
		}
		String attackerName = resolvePlayerDisplayName(world.getServer(), attackerOwnerUuid);
		BlockPos pos = victimMinion.getBlockPos();
		defender.sendMessage(
			Text.literal("§c⚠ Raid Alert: §f" + attackerName + "§c's forces are attacking your minions at §e[" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + "]§c!§r"),
			false
		);
		world.playSound(null, defender.getX(), defender.getY(), defender.getZ(), SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), SoundCategory.PLAYERS, 0.9F, 0.65F);
	}

	private static void notifyPlayerOfMinionRaid(ServerWorld world, UUID attackerOwnerUuid, PlayerEntity victimPlayer) {
		if (!SovereignServerConfig.getInstance().isNotifyDefendingCommanderOnRaid() || world.getServer() == null) {
			return;
		}
		if (!(victimPlayer instanceof ServerPlayerEntity defender)) {
			return;
		}
		if (!shouldSendRaidAlert(LAST_RAID_ALERT_MS, defender.getUuid(), attackerOwnerUuid, System.currentTimeMillis(), RAID_ALERT_COOLDOWN_MS)) {
			return;
		}
		String attackerName = resolvePlayerDisplayName(world.getServer(), attackerOwnerUuid);
		defender.sendMessage(
			Text.literal("§c⚠ Warning: §f" + attackerName + "§c's minions are engaging you!§r"),
			true
		);
	}

	/**
	 * Pure cooldown helper for raid alerts, separated for deterministic unit testing.
	 */
	public static boolean shouldSendRaidAlert(
		Map<String, Long> alertMap,
		UUID defenderUuid,
		UUID attackerOwnerUuid,
		long nowMs,
		long cooldownMs
	) {
		if (alertMap == null || defenderUuid == null || attackerOwnerUuid == null) {
			return false;
		}
		String key = defenderUuid + "->" + attackerOwnerUuid;
		Long last = alertMap.get(key);
		if (last != null && (nowMs - last) < cooldownMs) {
			return false;
		}
		alertMap.put(key, nowMs);
		return true;
	}

	public static String resolvePlayerDisplayName(MinecraftServer server, UUID playerUuid) {
		if (playerUuid == null) return "Unknown";
		if (server != null) {
			ServerPlayerEntity online = server.getPlayerManager().getPlayer(playerUuid);
			if (online != null) {
				return online.getGameProfile().getName();
			}
		}
		String known = MinionTargetFilterManager.getInstance().getKnownPlayerName(playerUuid);
		return (known != null && !known.isBlank()) ? known : playerUuid.toString().substring(0, 8);
	}

	/**
	 * Clears active target and queued assault entries on loaded minions owned by {@code ownerUuid}
	 * if they belong to a rival player no longer opted into (used when a commander unchecks a player).
	 */
	public static int pruneUncheckedPlayerTargetsForOwner(MinecraftServer server, UUID ownerUuid) {
		return pruneUncheckedPlayerTargetsForOwner(server, ownerUuid, false);
	}

	/**
	 * Clears active target and queued assault entries on loaded minions matching {@code ownerUuid}
	 * (or all loaded minions when {@code ownerUuid == null}). When {@code clearCustomPolicies} is
	 * {@code true} (e.g. admin peacemaker resets), {@code CUSTOM}-policy minions also have their
	 * per-minion targeted-player lists and rival targets cleared.
	 */
	public static int pruneUncheckedPlayerTargetsForOwner(MinecraftServer server, UUID ownerUuid, boolean clearCustomPolicies) {
		if (clearCustomPolicies) {
			MinionTargetFilterManager.getInstance().bumpCustomClearEpoch(ownerUuid);
		}
		if (server == null) {
			return 0;
		}
		if (!clearCustomPolicies && ownerUuid == null) {
			return 0;
		}
		int cleared = 0;
		for (ServerWorld sw : server.getWorlds()) {
			for (MinionEntity minion : sw.getEntitiesByType(com.example.entity.ModEntities.MINION, m -> m.isAlive() && (ownerUuid == null || Objects.equals(ownerUuid, m.getOwnerUuid())))) {
				if (minion.getCombatPolicy() == com.example.entity.custom.MinionCombatPolicy.CUSTOM) {
					if (!clearCustomPolicies) {
						continue;
					}
					minion.setIndividualTargetedPlayers(java.util.List.of());
				}
				LivingEntity current = minion.getTarget();
				UUID currentTargetOwner = resolveOwnerPlayerUuid(current);
				UUID minionOwner = minion.getOwnerUuid();
				if (currentTargetOwner != null && !Objects.equals(minionOwner, currentTargetOwner)
						&& (clearCustomPolicies || !minion.isPlayerTargeted(currentTargetOwner))) {
					minion.setTarget(null);
					cleared++;
				}
				minion.pruneAssaultTargetsForUncheckedPlayers();
			}
		}
		return cleared;
	}

	public static void clearAlertCache() {
		LAST_RAID_ALERT_MS.clear();
	}

	/**
	 * Checks whether a commander's scepter ping on a rival player or minion is permitted,
	 * sending the appropriate server actionbar rejection feedback if blocked.
	 */
	public static boolean checkScepterPingAllowed(World world, PlayerEntity player, LivingEntity targetEntity) {
		UUID rivalOwner = resolveOwnerPlayerUuid(targetEntity);
		if (rivalOwner == null || canDamageRivalEntity(world, player.getUuid(), targetEntity)) {
			return true;
		}
		if (!world.isClient()) {
			if (!isPvpAllowed(world)) {
				player.sendMessage(Text.literal("§c✦ PvP targeting is disabled on this server!§r"), true);
			} else if (player instanceof ServerPlayerEntity sp && !SovereignPermissions.canUsePvp(sp)) {
				player.sendMessage(Text.literal("§c✦ You do not have permission for PvP targeting!§r"), true);
			} else {
				player.sendMessage(Text.literal("§c✦ Cannot target this allied, protected, or Creative/Spectator entity!§r"), true);
			}
		}
		return false;
	}

	/**
	 * Predicate deciding whether a nearby entity should join clustered assault chaining around a pinged target.
	 */
	public static boolean matchesClusteredAssaultTarget(ServerWorld serverWorld, PlayerEntity player, LivingEntity primaryTarget, LivingEntity candidate) {
		if (candidate == null || !candidate.isAlive() || candidate.isRemoved() || candidate == primaryTarget) {
			return false;
		}
		UUID rivalOwner = resolveOwnerPlayerUuid(primaryTarget);
		if (rivalOwner != null) {
			return rivalOwner.equals(resolveOwnerPlayerUuid(candidate))
				&& canDamageRivalEntity(serverWorld, player.getUuid(), candidate);
		}
		return (candidate instanceof net.minecraft.entity.mob.HostileEntity || candidate instanceof net.minecraft.entity.mob.Monster)
			&& !(candidate instanceof MinionEntity)
			&& !(candidate instanceof net.minecraft.entity.passive.TameableEntity tameable && tameable.isTamed())
			&& MinionTargetFilterManager.getInstance().isAllowed(player.getUuid(), candidate.getType());
	}
}
