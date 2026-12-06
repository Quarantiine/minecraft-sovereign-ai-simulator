package com.example.config;

import com.example.barrier.BarrierManager;
import java.util.UUID;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/**
 * Central world-modification protection guard for autonomous minion block edits and
 * terrain-altering projectiles (e.g. Frost Grenades).
 *
 * <p>Always enforces Sovereign Barriers belonging to other players. When
 * {@link SovereignServerConfig#isRespectLandClaimProtection()} is enabled and the owning
 * player is online, also honors vanilla spawn protection ({@code world.canPlayerModifyAt})
 * and Fabric {@link PlayerBlockBreakEvents#BEFORE} listeners (used by land-claim mods).
 */
public final class MinionWorldProtectionHelper {

	private MinionWorldProtectionHelper() {}

	/**
	 * Checks whether the given owner (or their minion/projectile) is permitted to modify or break
	 * the block at {@code pos}.
	 */
	public static boolean canModifyBlock(ServerWorld world, UUID ownerUuid, BlockPos pos) {
		if (world == null || pos == null) {
			return false;
		}
		if (BarrierManager.getInstance().isPositionProtected(world, pos, ownerUuid)) {
			return false;
		}
		return canModifyClaimOrSpawn(world, ownerUuid, pos);
	}

	/**
	 * Checks vanilla spawn protection and Fabric block-modification claim hooks without rejecting
	 * intentional construction/quarry orders inside a player's own Sovereign Barrier.
	 */
	public static boolean canModifyClaimOrSpawn(ServerWorld world, UUID ownerUuid, BlockPos pos) {
		if (world == null || pos == null) {
			return false;
		}
		if (!SovereignServerConfig.getInstance().isRespectLandClaimProtection()) {
			return true;
		}
		if (world.getServer() == null) {
			return true;
		}
		ServerPlayerEntity owner = ownerUuid != null ? world.getServer().getPlayerManager().getPlayer(ownerUuid) : null;
		if (owner == null) {
			if (world.getRegistryKey() == net.minecraft.world.World.OVERWORLD
					&& world.getServer().isDedicated()
					&& world.getServer().getSpawnProtectionRadius() > 0) {
				BlockPos spawnPos = world.getSpawnPos();
				int dx = Math.abs(pos.getX() - spawnPos.getX());
				int dz = Math.abs(pos.getZ() - spawnPos.getZ());
				if (Math.max(dx, dz) <= world.getServer().getSpawnProtectionRadius()) {
					return false;
				}
			}
			return true;
		}
		if (!world.canPlayerModifyAt(owner, pos)) {
			return false;
		}
		try {
			return PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(
				world,
				owner,
				pos,
				world.getBlockState(pos),
				world.getBlockEntity(pos)
			);
		} catch (Throwable ignored) {
			return true;
		}
	}
}
