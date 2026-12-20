package com.example.entity.ai.logistics;

import com.example.construction.ConstructionSession;
import com.example.entity.custom.MinionEntity;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

/**
 * Manages peer-to-peer item sharing and resource redistribution among allied minions.
 */
public final class MinionLogisticsHelper {

	private static final double SHARING_RADIUS = 24.0D;

	private MinionLogisticsHelper() {}

	public static boolean requestItemFromAllies(MinionEntity requester, ServerWorld world, Item requiredItem) {
		return requestItemFromAllies(requester, world, requiredItem, null);
	}

	/**
	 * Scans nearby allied minions for the required item and transfers 1 item from an ally's inventory
	 * to the requesting minion's inventory, displaying particle beams and sound effects.
	 * Respects {@code session} reservations and rolls back borrowed ingredients if crafting fails
	 * so minions never ping-pong uncraftable items or spam pickup sounds.
	 */
	public static boolean requestItemFromAllies(MinionEntity requester, ServerWorld world, Item requiredItem, ConstructionSession session) {
		if (requester == null || world == null || requiredItem == null) {
			return false;
		}
		UUID ownerUuid = requester.getOwnerUuid();
		if (ownerUuid == null) {
			return false;
		}

		Box searchBox = requester.getBoundingBox().expand(SHARING_RADIUS);
		List<MinionEntity> allies = world.getEntitiesByClass(
			MinionEntity.class,
			searchBox,
			ally -> ally != requester
				&& ally.isAlive()
				&& ownerUuid.equals(ally.getOwnerUuid())
		);

		SimpleInventory requesterInv = requester.getInventory();
		List<Item> ingredients = MinionHarvestingHelper.getCraftingIngredients(world, requiredItem);

		for (MinionEntity ally : allies) {
			SimpleInventory allyInv = ally.getInventory();
			// First check direct item match
			for (int slot = 0; slot < allyInv.size(); slot++) {
				ItemStack stack = allyInv.getStack(slot);
				if (!stack.isEmpty() && stack.isOf(requiredItem) && stack.getCount() > 0) {
					ItemStack transferred = stack.split(1);
					allyInv.markDirty();
					requesterInv.addStack(transferred);
					requesterInv.markDirty();
					spawnSharingBeam(world, ally.getEyePos(), requester.getEyePos());
					world.playSound(null, requester.getX(), requester.getY(), requester.getZ(), SoundEvents.ENTITY_ITEM_PICKUP, SoundCategory.NEUTRAL, 0.8F, 1.2F + (world.random.nextFloat() * 0.2F));
					return true;
				}
			}

			// Second check: check if ally can craft the item from raw materials or blocks
			if (MinionHarvestingHelper.tryCraftBlockFromInventory(ally, world, requiredItem, session)) {
				for (int slot = 0; slot < allyInv.size(); slot++) {
					ItemStack stack = allyInv.getStack(slot);
					if (!stack.isEmpty() && stack.isOf(requiredItem) && stack.getCount() > 0) {
						ItemStack transferred = stack.split(1);
						allyInv.markDirty();
						requesterInv.addStack(transferred);
						requesterInv.markDirty();
						spawnSharingBeam(world, ally.getEyePos(), requester.getEyePos());
						world.playSound(null, requester.getX(), requester.getY(), requester.getZ(), SoundEvents.ENTITY_ITEM_PICKUP, SoundCategory.NEUTRAL, 0.8F, 1.2F + (world.random.nextFloat() * 0.2F));
						return true;
					}
				}
			}

			// Third check: check if ally can synthesize the item from raw materials
			if (MinionHarvestingHelper.isMobProcurementResource(requiredItem)) {
				if (MinionHarvestingHelper.synthesizeMaterial(allyInv, requiredItem)) {
					for (int slot = 0; slot < allyInv.size(); slot++) {
						ItemStack stack = allyInv.getStack(slot);
						if (!stack.isEmpty() && stack.isOf(requiredItem) && stack.getCount() > 0) {
							ItemStack transferred = stack.split(1);
							allyInv.markDirty();
							requesterInv.addStack(transferred);
							requesterInv.markDirty();
							spawnSharingBeam(world, ally.getEyePos(), requester.getEyePos());
							world.playSound(null, requester.getX(), requester.getY(), requester.getZ(), SoundEvents.ENTITY_ITEM_PICKUP, SoundCategory.NEUTRAL, 0.8F, 1.2F + (world.random.nextFloat() * 0.2F));
							return true;
						}
					}
				}
			}

			// Fourth check: borrow crafting ingredients only if craftable, rolling back on failure to stop Item-plop ping-pong
			if (ingredients.isEmpty()) continue;
			if (MinionSpecialtyCraftHelper.isRedstoneComponent(requiredItem)) {
				Map<Item, Integer> allyCounts = new HashMap<>();
				for (int slot = 0; slot < allyInv.size(); slot++) {
					ItemStack s = allyInv.getStack(slot);
					if (!s.isEmpty()) allyCounts.merge(s.getItem(), s.getCount(), Integer::sum);
				}
				if (!MinionSpecialtyCraftHelper.hasRequiredRedstoneIngredients(requesterInv, allyCounts, session, requiredItem)) {
					continue;
				}
			}

			List<ItemStack> borrowed = new ArrayList<>();
			for (Item ing : ingredients) {
				if (session != null && !VanillaCraftabilitySolver.isRenewableRawExemptFromReservation(ing)
					&& session.getRemainingDirectCountForItem(ing) > 0) {
					int totalAvail = MinionInventoryStorageHelper.countItemInInventory(requesterInv, ing)
						+ MinionInventoryStorageHelper.countItemInInventory(allyInv, ing);
					if (totalAvail <= session.getRemainingDirectCountForItem(ing)) {
						continue;
					}
				}
				for (int slot = 0; slot < allyInv.size(); slot++) {
					ItemStack stack = allyInv.getStack(slot);
					if (!stack.isEmpty() && stack.isOf(ing) && stack.getCount() > 0) {
						int room = getAvailableInventoryRoom(requesterInv, ing);
						int transferCount = Math.min(stack.getMaxCount(), Math.min(room, stack.getCount()));
						if (transferCount <= 0) {
							continue;
						}
						ItemStack transferred = stack.split(transferCount);
						borrowed.add(transferred.copy());
						allyInv.markDirty();
						requesterInv.addStack(transferred);
						requesterInv.markDirty();
					}
				}
			}

			if (!borrowed.isEmpty()) {
				if (MinionHarvestingHelper.tryCraftBlockFromInventory(requester, world, requiredItem, session)) {
					spawnSharingBeam(world, ally.getEyePos(), requester.getEyePos());
					world.playSound(null, requester.getX(), requester.getY(), requester.getZ(), SoundEvents.ENTITY_ITEM_PICKUP, SoundCategory.NEUTRAL, 0.8F, 1.2F + (world.random.nextFloat() * 0.2F));
					return true;
				}
				// Roll back borrowed ingredients that weren't consumed so allies never ping-pong stacks
				for (ItemStack b : borrowed) {
					int remainingInReq = MinionInventoryStorageHelper.countItemInInventory(requesterInv, b.getItem());
					int toReturn = Math.min(b.getCount(), remainingInReq);
					if (toReturn > 0) {
						MinionInventoryStorageHelper.consumeItemFromInventory(requesterInv, b.getItem(), toReturn);
						ItemStack back = b.copyWithCount(toReturn);
						ItemStack leftover = allyInv.addStack(back);
						if (!leftover.isEmpty()) {
							requesterInv.addStack(leftover);
						}
					}
				}
				allyInv.markDirty();
				requesterInv.markDirty();
			}
		}

		return false;
	}

	private static int getAvailableInventoryRoom(SimpleInventory inv, Item item) {
		if (inv == null || item == null) return 0;
		int room = 0;
		int maxCount = new ItemStack(item).getMaxCount();
		for (int i = 0; i < inv.size(); i++) {
			ItemStack s = inv.getStack(i);
			if (s.isEmpty()) {
				room += maxCount;
			} else if (s.isOf(item) && s.getCount() < s.getMaxCount()) {
				room += (s.getMaxCount() - s.getCount());
			}
		}
		return room;
	}

	/**
	 * Spawns visual particle beams between two positions.
	 *
	 * @param world Server world.
	 * @param from  Origin position.
	 * @param to    Destination position.
	 */
	public static void spawnSharingBeam(ServerWorld world, Vec3d from, Vec3d to) {
		Vec3d diff = to.subtract(from);
		double dist = diff.length();
		if (dist < 0.1D) return;
		int steps = Math.max(3, (int) (dist * 3));
		Vec3d stepVec = diff.multiply(1.0D / steps);

		for (int i = 0; i <= steps; i++) {
			Vec3d pos = from.add(stepVec.multiply(i));
			world.spawnParticles(ParticleTypes.HAPPY_VILLAGER, pos.x, pos.y, pos.z, 1, 0.05D, 0.05D, 0.05D, 0.01D);
			world.spawnParticles(ParticleTypes.PORTAL, pos.x, pos.y, pos.z, 1, 0.02D, 0.02D, 0.02D, 0.01D);
		}
	}
}
