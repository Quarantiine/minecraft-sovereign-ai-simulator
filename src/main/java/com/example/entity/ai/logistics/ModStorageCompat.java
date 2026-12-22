package com.example.entity.ai.logistics;

import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/**
 * Compatibility bridge between Sovereign's minion logistics and Fabric Transfer API
 * ({@link ItemStorage#SIDED}), enabling minions to count, withdraw from, and deposit into
 * modded storage blocks (Storage Drawers, Sophisticated Storage, AE2/Tom's Simple Storage, etc.)
 * that do not implement vanilla {@link Inventory}.
 */
public final class ModStorageCompat {

	private static final Direction[] SIDED_PROBE_ORDER = new Direction[] {
		Direction.UP,
		Direction.NORTH,
		Direction.SOUTH,
		Direction.EAST,
		Direction.WEST,
		Direction.DOWN
	};

	private ModStorageCompat() {}

	/**
	 * Queries Fabric Transfer API {@link ItemStorage#SIDED} at the given world position.
	 * Probes unsided access ({@code null}) first, then falls back to directional faces.
	 */
	public static Storage<ItemVariant> findItemStorage(net.minecraft.world.World world, BlockPos pos) {
		if (world == null || pos == null) {
			return null;
		}
		try {
			Storage<ItemVariant> unsided = ItemStorage.SIDED.find(world, pos, null);
			if (unsided != null) {
				return unsided;
			}
			for (Direction dir : SIDED_PROBE_ORDER) {
				Storage<ItemVariant> sided = ItemStorage.SIDED.find(world, pos, dir);
				if (sided != null) {
					return sided;
				}
			}
		} catch (Throwable ignored) {
			// Safe fallback for headless test environments or misbehaving modded block entities
		}
		return null;
	}

	/**
	 * Returns true if the block entity is a non-vanilla storage block exposed via Fabric Transfer API.
	 * Rejects stateless blocks with no {@link BlockEntity} (such as Composters) to match server storage validation.
	 */
	public static boolean isModdedStorage(net.minecraft.world.World world, BlockPos pos, BlockEntity be) {
		if (world == null || pos == null || be == null || be instanceof Inventory) {
			return false;
		}
		return findItemStorage(world, pos) != null;
	}

	/**
	 * Returns true if the block entity is either a vanilla {@link Inventory} or a modded Fabric Transfer API storage.
	 */
	public static boolean isAnyStorage(ServerWorld world, BlockPos pos, BlockEntity be) {
		return MinionInventoryStorageHelper.isAllowedStorageBlockEntity(world, pos, be);
	}

	/**
	 * Aggregates all item counts from a Fabric Transfer API {@link Storage} into {@code outCounts}.
	 */
	public static void countItemsInStorage(Storage<ItemVariant> storage, Map<Item, Integer> outCounts) {
		if (storage == null || outCounts == null) {
			return;
		}
		try {
			for (StorageView<ItemVariant> view : storage) {
				if (view.isResourceBlank()) {
					continue;
				}
				long amount = view.getAmount();
				if (amount <= 0L) {
					continue;
				}
				Item item = view.getResource().getItem();
				if (item != null) {
					int clamped = amount > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) amount;
					outCounts.merge(item, clamped, (existing, added) -> {
						long sum = (long) existing + (long) added;
						return sum > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) sum;
					});
				}
			}
		} catch (Throwable ignored) {}
	}

	/**
	 * Aggregates all item counts from a modded storage block at {@code pos} into {@code outCounts}.
	 */
	public static void countItemsInStorage(ServerWorld world, BlockPos pos, Map<Item, Integer> outCounts) {
		countItemsInStorage(findItemStorage(world, pos), outCounts);
	}

	/**
	 * Returns true if the given Fabric Transfer API storage appears to have insertion capacity.
	 */
	public static boolean hasSpaceInStorage(Storage<ItemVariant> storage) {
		if (storage == null || !storage.supportsInsertion()) {
			return false;
		}
		try {
			for (StorageView<ItemVariant> view : storage) {
				if (view.isResourceBlank() || view.getAmount() < view.getCapacity()) {
					return true;
				}
			}
		} catch (Throwable ignored) {}
		return false;
	}

	/**
	 * Returns true if a modded storage block at {@code pos} has insertion capacity.
	 */
	public static boolean hasSpaceInStorage(ServerWorld world, BlockPos pos) {
		return hasSpaceInStorage(findItemStorage(world, pos));
	}

	/**
	 * Simulates inserting a single item of {@code stack} inside an aborted {@link Transaction}
	 * to accurately detect whether filtered/locked modded storages (such as locked Storage Drawers)
	 * will actually accept this specific item.
	 */
	public static boolean canAcceptStack(Storage<ItemVariant> storage, ItemStack stack) {
		if (storage == null || stack == null || stack.isEmpty() || !storage.supportsInsertion()) {
			return false;
		}
		try {
			ItemVariant variant = ItemVariant.of(stack);
			if (variant.isBlank()) {
				return false;
			}
			try (Transaction tx = Transaction.openOuter()) {
				return storage.insert(variant, 1L, tx) > 0L;
			}
		} catch (Throwable ignored) {}
		return false;
	}

	/**
	 * Simulates inserting a single item of {@code stack} into the modded storage at {@code pos}.
	 */
	public static boolean canAcceptStack(ServerWorld world, BlockPos pos, ItemStack stack) {
		return canAcceptStack(findItemStorage(world, pos), stack);
	}

	/**
	 * Returns true if the modded storage at {@code pos} can accept at least one stack from {@code stacks}.
	 * Falls back to {@link #hasSpaceInStorage(Storage)} when {@code stacks} is null or empty.
	 */
	public static boolean canAcceptAnyStack(ServerWorld world, BlockPos pos, List<ItemStack> stacks) {
		Storage<ItemVariant> storage = findItemStorage(world, pos);
		if (storage == null || !storage.supportsInsertion()) {
			return false;
		}
		if (stacks == null || stacks.isEmpty()) {
			return hasSpaceInStorage(storage);
		}
		for (ItemStack stack : stacks) {
			if (canAcceptStack(storage, stack)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Inserts as much of {@code stack} as possible into a Fabric Transfer API {@link Storage},
	 * decrementing {@code stack} by the inserted quantity on commit.
	 *
	 * @return True if at least one item was inserted.
	 */
	public static boolean depositStackIntoStorage(Storage<ItemVariant> storage, ItemStack stack) {
		if (storage == null || stack == null || stack.isEmpty() || !storage.supportsInsertion()) {
			return false;
		}
		try {
			ItemVariant variant = ItemVariant.of(stack);
			if (variant.isBlank()) {
				return false;
			}
			try (Transaction tx = Transaction.openOuter()) {
				long inserted = storage.insert(variant, stack.getCount(), tx);
				if (inserted > 0L) {
					tx.commit();
					stack.decrement((int) Math.min(inserted, stack.getCount()));
					return true;
				}
			}
		} catch (Throwable ignored) {}
		return false;
	}

	/**
	 * Inserts as much of {@code stack} as possible into the modded storage block at {@code pos}.
	 */
	public static boolean depositStackIntoStorage(ServerWorld world, BlockPos pos, ItemStack stack) {
		return depositStackIntoStorage(findItemStorage(world, pos), stack);
	}

	/**
	 * Computes the safe extraction cap, clamping {@code requestedAmount} against the item's
	 * maximum stack size so unstackable or 16-stack items are never returned overstacked.
	 */
	public static int clampExtractionAmount(int requestedAmount, int itemMaxCount) {
		if (requestedAmount <= 0) {
			return 0;
		}
		int maxStack = Math.max(1, itemMaxCount);
		return Math.min(requestedAmount, maxStack);
	}

	/**
	 * Extracts up to {@code maxAmount} (clamped to the item's max stack size) of {@code targetItem}
	 * from a Fabric Transfer API {@link Storage}.
	 * Tries plain {@link ItemVariant#of(net.minecraft.item.ItemConvertible)} first and falls back to
	 * scanning storage views so items carrying custom data components are also extractable.
	 *
	 * @return The extracted {@link ItemStack}, or {@link ItemStack#EMPTY} if none could be extracted.
	 */
	public static ItemStack extractItemFromStorage(Storage<ItemVariant> storage, Item targetItem, int maxAmount) {
		if (storage == null || targetItem == null || maxAmount <= 0 || !storage.supportsExtraction()) {
			return ItemStack.EMPTY;
		}
		int clampedMax = clampExtractionAmount(maxAmount, targetItem.getMaxCount());
		if (clampedMax <= 0) {
			return ItemStack.EMPTY;
		}
		try {
			ItemVariant plain = ItemVariant.of(targetItem);
			if (!plain.isBlank()) {
				try (Transaction tx = Transaction.openOuter()) {
					long extracted = storage.extract(plain, clampedMax, tx);
					if (extracted > 0L) {
						tx.commit();
						return plain.toStack((int) Math.min(extracted, clampedMax));
					}
				}
			}

			// Fallback for component-bearing modded stacks matching targetItem
			for (StorageView<ItemVariant> view : storage) {
				if (view.isResourceBlank() || view.getAmount() <= 0L) {
					continue;
				}
				ItemVariant variant = view.getResource();
				if (variant.isOf(targetItem)) {
					try (Transaction tx = Transaction.openOuter()) {
						long extracted = storage.extract(variant, clampedMax, tx);
						if (extracted > 0L) {
							tx.commit();
							return variant.toStack((int) Math.min(extracted, clampedMax));
						}
					}
				}
			}
		} catch (Throwable ignored) {}
		return ItemStack.EMPTY;
	}

	/**
	 * Extracts up to {@code maxAmount} of {@code targetItem} from the modded storage block at {@code pos}.
	 */
	public static ItemStack extractItemFromStorage(ServerWorld world, BlockPos pos, Item targetItem, int maxAmount) {
		return extractItemFromStorage(findItemStorage(world, pos), targetItem, maxAmount);
	}

	/**
	 * Returns true if the given Fabric Transfer API {@link Storage} contains at least one of any {@code targetItems}.
	 */
	public static boolean containsAnyItemInStorage(Storage<ItemVariant> storage, Item... targetItems) {
		if (storage == null || targetItems == null || targetItems.length == 0) {
			return false;
		}
		try {
			for (StorageView<ItemVariant> view : storage) {
				if (view.isResourceBlank() || view.getAmount() <= 0L) {
					continue;
				}
				ItemVariant variant = view.getResource();
				for (Item candidate : targetItems) {
					if (candidate != null && variant.isOf(candidate)) {
						return true;
					}
				}
			}
		} catch (Throwable ignored) {}
		return false;
	}

	/**
	 * Returns true if the modded storage block at {@code pos} contains at least one of any {@code targetItems}.
	 */
	public static boolean containsAnyItemInStorage(ServerWorld world, BlockPos pos, Item... targetItems) {
		return containsAnyItemInStorage(findItemStorage(world, pos), targetItems);
	}
}
