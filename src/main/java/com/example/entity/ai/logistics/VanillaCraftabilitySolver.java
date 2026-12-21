package com.example.entity.ai.logistics;

import com.example.entity.ai.logistics.ModRecipeCraftHelper.RecipeIndex;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.recipe.AbstractCookingRecipe;
import net.minecraft.recipe.CraftingRecipe;
import net.minecraft.recipe.Ingredient;
import net.minecraft.recipe.StonecuttingRecipe;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;

/**
 * Unified recursive vanilla craftability solver backed by Minecraft's live {@link RecipeIndex}.
 * Computes exact craftable quantities (with zero double-counting across shared ingredients),
 * treats logs as plank equivalents, tracks furnace fuel for smelted blocks/ores, exempts
 * renewable raw blocks from blocking crafts on exact-stock reservations, and produces concise
 * missing-ingredient hints for the BOM and Unfinished Blueprint modals.
 * <p>
 * Modded namespaces ({@code != minecraft}) remain handled by {@link ModRecipeCraftHelper}.
 */
public final class VanillaCraftabilitySolver {

	public static final int MAX_SOLVE_DEPTH = 4;
	public static final int SMELT_FUEL_COST = ModRecipeCraftHelper.DEFAULT_SMELT_COST_TICKS;

	private VanillaCraftabilitySolver() {}

	public record CraftEstimate(int craftableCount, String missingHint, Set<Item> pullableIngredients) {
		public static final CraftEstimate NONE = new CraftEstimate(0, "", Set.of());
	}

	/**
	 * Renewable raw materials that minions can mine/chop infinitely, so exact-stock direct
	 * blueprint reservations must not deadlock crafting recipes (e.g. Pistons, Repeaters, Glass).
	 */
	public static boolean isRenewableRawExemptFromReservation(Item item) {
		if (item == null || item == Items.AIR) return false;
		if (item == Items.COBBLESTONE
			|| item == Items.COBBLED_DEEPSLATE
			|| item == Items.STONE
			|| item == Items.DEEPSLATE
			|| item == Items.SAND
			|| item == Items.RED_SAND
			|| item == Items.DIRT
			|| item == Items.GRAVEL
			|| item == Items.NETHERRACK
			|| item == Items.BASALT
			|| item == Items.CLAY_BALL
			|| item == Items.CLAY
			|| item == Items.BAMBOO_BLOCK
			|| item == Items.STRIPPED_BAMBOO_BLOCK) {
			return true;
		}
		ItemStack stack = item.getDefaultStack();
		return stack.isIn(ItemTags.PLANKS) || stack.isIn(ItemTags.LOGS);
	}

	public static boolean isVanillaItem(Item item) {
		if (item == null || item == Items.AIR) return false;
		Identifier id = Registries.ITEM.getId(item);
		return id != null && "minecraft".equals(id.getNamespace());
	}

	/** Counts planks plus log equivalents (4 planks per standard log/stem, 2 per bamboo block). */
	public static int countPlanksEquivalent(SimpleInventory inv, Map<Item, Integer> storage) {
		int total = 0;
		if (inv != null) {
			for (int i = 0; i < inv.size(); i++) {
				ItemStack st = inv.getStack(i);
				if (st.isEmpty()) continue;
				total += plankYield(st.getItem()) * st.getCount();
			}
		}
		if (storage != null) {
			for (Map.Entry<Item, Integer> e : storage.entrySet()) {
				int count = e.getValue() != null ? e.getValue() : 0;
				if (count > 0 && e.getKey() != null) {
					total += plankYield(e.getKey()) * count;
				}
			}
		}
		return total;
	}

	public static int plankYield(Item item) {
		if (item == null) return 0;
		if (item == Items.BAMBOO_BLOCK || item == Items.STRIPPED_BAMBOO_BLOCK) return 2;
		ItemStack stack = item.getDefaultStack();
		if (stack.isIn(ItemTags.PLANKS)) return 1;
		if (stack.isIn(ItemTags.LOGS)
			|| item == Items.CRIMSON_STEM || item == Items.STRIPPED_CRIMSON_STEM
			|| item == Items.WARPED_STEM || item == Items.STRIPPED_WARPED_STEM) {
			return 4;
		}
		return 0;
	}

	/**
	 * Estimates total safe furnace fuel burn ticks from non-reserved fuels in {@code pool}
	 * (plus any carried minion {@code FurnaceFuelTicks}).
	 */
	public static long computeAvailableFuelTicks(Map<Item, Integer> pool, long carriedFuelTicks, Map<Item, Integer> directNeeds) {
		long total = Math.max(0L, carriedFuelTicks);
		if (pool == null || pool.isEmpty()) return total;
		for (Map.Entry<Item, Integer> e : pool.entrySet()) {
			Item item = e.getKey();
			int count = e.getValue() != null ? e.getValue() : 0;
			if (item == null || count <= 0) continue;
			if (isDedicatedFuel(item)) {
				int reserved = directNeeds != null ? directNeeds.getOrDefault(item, 0) : 0;
				int spendable = Math.max(0, count - reserved);
				if (spendable > 0) {
					int burn = ModRecipeCraftHelper.getFuelBurnTicks(new ItemStack(item));
					if (burn > 0) {
						total += (long) burn * spendable;
					}
				}
			}
		}
		return total;
	}

	private static boolean isDedicatedFuel(Item item) {
		return item == Items.COAL || item == Items.CHARCOAL || item == Items.COAL_BLOCK
			|| item == Items.BLAZE_ROD || item == Items.DRIED_KELP_BLOCK || item == Items.LAVA_BUCKET;
	}

	private static Item findFirstDedicatedFuel(Map<Item, Integer> pool) {
		if (pool == null || pool.isEmpty()) return null;
		Item[] order = { Items.COAL, Items.CHARCOAL, Items.COAL_BLOCK, Items.DRIED_KELP_BLOCK, Items.BLAZE_ROD, Items.LAVA_BUCKET };
		for (Item candidate : order) {
			if (pool.getOrDefault(candidate, 0) > 0) {
				return candidate;
			}
		}
		return null;
	}

	/**
	 * Solves craftable quantities for every item in {@code directNeeds} using ONE shared virtual
	 * stock pool so shared ingredients (e.g. Redstone between Pistons &amp; Observers) are never double-counted.
	 */
	public static Map<Item, CraftEstimate> solveAll(
		ServerWorld world,
		Map<Item, Integer> totalPool,
		long carriedFuelTicks,
		Map<Item, Integer> directNeeds
	) {
		if (world == null || directNeeds == null || directNeeds.isEmpty()) {
			return Collections.emptyMap();
		}
		RecipeIndex index = ModRecipeCraftHelper.getRecipeIndex(world);
		if (index == null) {
			return Collections.emptyMap();
		}
		return solveAll(index, world.getRegistryManager(), totalPool, carriedFuelTicks, directNeeds);
	}

	public static Map<Item, CraftEstimate> solveAll(
		RecipeIndex index,
		RegistryWrapper.WrapperLookup lookup,
		Map<Item, Integer> totalPool,
		long carriedFuelTicks,
		Map<Item, Integer> directNeeds
	) {
		if (index == null || directNeeds == null || directNeeds.isEmpty()) {
			return Collections.emptyMap();
		}
		Map<Item, Integer> pool = totalPool != null ? new HashMap<>(totalPool) : new HashMap<>();
		// 1. Reserve finite direct blueprint needs first; renewable raw blocks remain eligible for crafting
		Map<Item, Integer> shortfalls = new HashMap<>();
		for (Map.Entry<Item, Integer> e : directNeeds.entrySet()) {
			Item item = e.getKey();
			int need = e.getValue() != null ? e.getValue() : 0;
			if (item == null || need <= 0) continue;
			int have = pool.getOrDefault(item, 0);
			if (have >= need) {
				if (!isRenewableRawExemptFromReservation(item)) {
					pool.put(item, have - need);
				}
			} else {
				shortfalls.put(item, need - have);
				if (!isRenewableRawExemptFromReservation(item)) {
					pool.put(item, 0);
				}
			}
		}

		// Pool already has finite directNeeds subtracted above; pass null to avoid double-subtracting fuel reserves.
		long[] fuelBox = new long[] { computeAvailableFuelTicks(pool, carriedFuelTicks, null) };
		Map<Item, CraftEstimate> results = new HashMap<>();

		// Sort deterministically: redstone/specialty mechanisms first, then largest shortfall
		List<Map.Entry<Item, Integer>> ordered = new ArrayList<>(shortfalls.entrySet());
		ordered.sort(Comparator
			.<Map.Entry<Item, Integer>>comparingInt(e -> MinionSpecialtyCraftHelper.isRedstoneComponent(e.getKey()) ? 0 : 1)
			.thenComparingInt(e -> -e.getValue()));

		for (Map.Entry<Item, Integer> e : ordered) {
			Item target = e.getKey();
			int needed = e.getValue();
			if (!isVanillaItem(target)) {
				results.put(target, CraftEstimate.NONE);
				continue;
			}
			CraftEstimate est = solveSingleItem(index, lookup, pool, fuelBox, carriedFuelTicks, target, needed);
			results.put(target, est);
		}
		return results;
	}

	/**
	 * Checks whether {@code maxNeeded} (typically {@code 1}) of {@code targetItem} can be crafted
	 * recursively from {@code pool} + {@code fuelTicks} and collects raw ingredients (including fuel
	 * when smelting exceeds carried ticks) to pull from chests.
	 */
	public static CraftEstimate solveSingleItem(
		ServerWorld world,
		Map<Item, Integer> pool,
		long carriedFuelTicks,
		Item targetItem,
		int maxNeeded,
		Map<Item, Integer> directNeeds
	) {
		if (world == null || !isVanillaItem(targetItem) || maxNeeded <= 0) {
			return CraftEstimate.NONE;
		}
		RecipeIndex index = ModRecipeCraftHelper.getRecipeIndex(world);
		if (index == null) return CraftEstimate.NONE;
		Map<Item, Integer> working = pool != null ? new HashMap<>(pool) : new HashMap<>();
		if (directNeeds != null) {
			for (Map.Entry<Item, Integer> e : directNeeds.entrySet()) {
				Item item = e.getKey();
				if (item == null || item == targetItem || isRenewableRawExemptFromReservation(item)) continue;
				int reserved = e.getValue() != null ? e.getValue() : 0;
				if (reserved > 0) {
					working.put(item, Math.max(0, working.getOrDefault(item, 0) - reserved));
				}
			}
		}
		// Working already has finite directNeeds subtracted; pass null to avoid double-subtracting fuel reserves.
		long[] fuelBox = new long[] { computeAvailableFuelTicks(working, carriedFuelTicks, null) };
		return solveSingleItem(index, world.getRegistryManager(), working, fuelBox, carriedFuelTicks, targetItem, maxNeeded);
	}

	private static CraftEstimate solveSingleItem(
		RecipeIndex index,
		RegistryWrapper.WrapperLookup lookup,
		Map<Item, Integer> pool,
		long[] fuelBox,
		long carriedFuelTicks,
		Item target,
		int maxNeeded
	) {
		long initialFuel = fuelBox[0];
		Item fallbackFuel = findFirstDedicatedFuel(pool);
		int produced = 0;
		Set<Item> pulled = new LinkedHashSet<>();
		String lastHint = "";
		int cap = Math.min(maxNeeded, 256);

		while (produced < cap) {
			Map<Item, Integer> trial = new HashMap<>(pool);
			long[] trialFuel = new long[] { fuelBox[0] };
			Set<Item> trialPulled = new LinkedHashSet<>();
			String[] hintOut = new String[] { "" };
			int yielded = craftOnce(index, lookup, trial, trialFuel, target, 0, new HashSet<>(), trialPulled, hintOut);
			if (yielded <= 0) {
				lastHint = hintOut[0];
				break;
			}
			pool.clear();
			pool.putAll(trial);
			fuelBox[0] = trialFuel[0];
			pulled.addAll(trialPulled);
			// Leave any extra yielded output in the pool for subsequent needs
			int used = Math.min(yielded, cap - produced);
			int leftover = yielded - used;
			if (leftover > 0) {
				pool.merge(target, leftover, Integer::sum);
			}
			produced += used;
		}
		long fuelConsumed = Math.max(0L, initialFuel - fuelBox[0]);
		if (produced > 0 && fuelConsumed > Math.max(0L, carriedFuelTicks) && fallbackFuel != null) {
			pulled.add(fallbackFuel);
		}
		return new CraftEstimate(produced, produced >= cap ? "" : formatShortHint(lastHint), pulled);
	}

	private static int craftOnce(
		RecipeIndex index,
		RegistryWrapper.WrapperLookup lookup,
		Map<Item, Integer> pool,
		long[] fuelBox,
		Item target,
		int depth,
		Set<Item> visiting,
		Set<Item> pulled,
		String[] hintOut
	) {
		if (depth > MAX_SOLVE_DEPTH || !isVanillaItem(target) || !visiting.add(target)) {
			return 0;
		}
		try {
			// 1. Stonecutting (zero fuel cost, exact 1:1 / 1:2)
			for (StonecuttingRecipe sc : index.getStonecutting(target)) {
				if (sc == null || sc.getIngredients().isEmpty()) continue;
				int out = safeResultCount(sc.getResult(lookup));
				if (out <= 0) continue;
				if (tryConsumeIngredient(index, lookup, pool, fuelBox, sc.getIngredients().get(0), depth, visiting, pulled, hintOut)) {
					return out;
				}
			}

			// 2. Crafting table / 2x2 recipes (zero fuel cost)
			for (CraftingRecipe cr : index.getCrafting(target)) {
				if (cr == null || cr.getIngredients().isEmpty()) continue;
				int out = safeResultCount(cr.getResult(lookup));
				if (out <= 0) continue;
				Map<Item, Integer> trial = new HashMap<>(pool);
				long[] trialFuel = new long[] { fuelBox[0] };
				Set<Item> trialPulled = new LinkedHashSet<>();
				String[] localHint = new String[] { "" };
				boolean ok = true;
				for (Ingredient ing : cr.getIngredients()) {
					if (ing == null || ing.isEmpty()) continue;
					if (!tryConsumeIngredient(index, lookup, trial, trialFuel, ing, depth, visiting, trialPulled, localHint)) {
						ok = false;
						break;
					}
				}
				if (ok) {
					pool.clear();
					pool.putAll(trial);
					fuelBox[0] = trialFuel[0];
					pulled.addAll(trialPulled);
					return out;
				} else if (hintOut[0].isEmpty() && !localHint[0].isEmpty()) {
					hintOut[0] = localHint[0];
				}
			}

			// 3. Cooking recipes (Smelting, Blasting, Smoking — requires fuel)
			List<AbstractCookingRecipe> cooking = new ArrayList<>();
			cooking.addAll(index.getSmelting(target));
			cooking.addAll(index.getBlasting(target));
			cooking.addAll(index.getSmoking(target));
			for (AbstractCookingRecipe cook : cooking) {
				if (cook == null || cook.getIngredients().isEmpty()) continue;
				int out = safeResultCount(cook.getResult(lookup));
				if (out <= 0) continue;
				Map<Item, Integer> trial = new HashMap<>(pool);
				long[] trialFuel = new long[] { fuelBox[0] };
				Set<Item> trialPulled = new LinkedHashSet<>();
				String[] localHint = new String[] { "" };
				if (tryConsumeIngredient(index, lookup, trial, trialFuel, cook.getIngredients().get(0), depth, visiting, trialPulled, localHint)) {
					if (trialFuel[0] < SMELT_FUEL_COST) {
						if (hintOut[0].isEmpty()) hintOut[0] = "fuel";
						continue;
					}
					trialFuel[0] -= SMELT_FUEL_COST;
					pool.clear();
					pool.putAll(trial);
					fuelBox[0] = trialFuel[0];
					pulled.addAll(trialPulled);
					return out;
				} else if (hintOut[0].isEmpty() && !localHint[0].isEmpty()) {
					hintOut[0] = localHint[0];
				}
			}
			return 0;
		} finally {
			visiting.remove(target);
		}
	}

	private static boolean tryConsumeIngredient(
		RecipeIndex index,
		RegistryWrapper.WrapperLookup lookup,
		Map<Item, Integer> pool,
		long[] fuelBox,
		Ingredient ing,
		int depth,
		Set<Item> visiting,
		Set<Item> pulled,
		String[] hintOut
	) {
		ItemStack[] stacks = ing.getMatchingStacks();
		if (stacks == null || stacks.length == 0) return false;

		// Pass 1: Use directly available matching item from pool
		for (ItemStack match : stacks) {
			Item item = match.getItem();
			int avail = pool.getOrDefault(item, 0);
			if (avail > 0) {
				pool.put(item, avail - 1);
				pulled.add(item);
				return true;
			}
		}

		// Pass 2: Recursively craft a matching ingredient (capped at depth 4)
		if (depth + 1 <= MAX_SOLVE_DEPTH) {
			for (ItemStack match : stacks) {
				Item item = match.getItem();
				if (visiting.contains(item) || !isVanillaItem(item)) continue;
				Map<Item, Integer> trial = new HashMap<>(pool);
				long[] trialFuel = new long[] { fuelBox[0] };
				Set<Item> trialPulled = new LinkedHashSet<>();
				String[] localHint = new String[] { "" };
				int yielded = craftOnce(index, lookup, trial, trialFuel, item, depth + 1, visiting, trialPulled, localHint);
				if (yielded > 0) {
					pool.clear();
					pool.putAll(trial);
					fuelBox[0] = trialFuel[0];
					pulled.addAll(trialPulled);
					if (yielded > 1) {
						pool.merge(item, yielded - 1, Integer::sum);
					}
					return true;
				} else if (hintOut[0].isEmpty() && !localHint[0].isEmpty()) {
					hintOut[0] = localHint[0];
				}
			}
		}

		if (hintOut[0].isEmpty()) {
			Item first = stacks[0].getItem();
			hintOut[0] = (first != null && first != Items.AIR) ? first.getName().getString() : "";
		}
		return false;
	}

	private static int safeResultCount(ItemStack result) {
		return (result != null && !result.isEmpty()) ? result.getCount() : 0;
	}

	private static String formatShortHint(String raw) {
		if (raw == null || raw.isBlank()) return "";
		String trimmed = raw.trim();
		return trimmed.length() > 22 ? trimmed.substring(0, 21) + "…" : trimmed;
	}
}
