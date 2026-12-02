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
		if (!SovereignServerConfig.getInstance().isRespectLandClaimProtection()) {
			return true;
		}
		if (ownerUuid == null || world.getServer() == null) {
			return true;
		}
		ServerPlayerEntity owner = world.getServer().getPlayerManager().getPlayer(ownerUuid);
		if (owner == null) {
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
