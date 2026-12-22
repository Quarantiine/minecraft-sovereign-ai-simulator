package com.example.entity.ai.logistics;

import com.example.construction.ConstructionSession;
import com.example.entity.custom.MinionEntity;
import com.example.item.ModItems;
import com.example.mixin.SmithingTransformRecipeAccessor;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.recipe.AbstractCookingRecipe;
import net.minecraft.recipe.BlastingRecipe;
import net.minecraft.recipe.CraftingRecipe;
import net.minecraft.recipe.Ingredient;
import net.minecraft.recipe.Recipe;
import net.minecraft.recipe.RecipeEntry;
import net.minecraft.recipe.RecipeManager;
import net.minecraft.recipe.RecipeType;
import net.minecraft.recipe.SmeltingRecipe;
import net.minecraft.recipe.SmithingRecipe;
import net.minecraft.recipe.SmithingTrimRecipe;
import net.minecraft.recipe.SmokingRecipe;
import net.minecraft.recipe.StonecuttingRecipe;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;

/**
 * Dynamic modded auto-crafting fallback backed by Minecraft's live {@link RecipeManager}.
 * Enables Builder minions to craft modded blocks and items via Crafting Table, Stonecutter,
 * and Furnace (Smelting) recipes, including up to 2-step ingredient chaining with cycle protection.
 * <p>
 * Maintains an O(1) output-item recipe index per {@link RecipeManager} (invalidated on
 * datapack {@code /reload} and server shutdown) to avoid linear recipe scans in large modpacks.
 */
public final class ModRecipeCraftHelper {

	/** Maximum recursive recipe chaining depth (e.g. cobble -> stone -> smooth_stone -> smooth_stone_slab). */
	public static final int MAX_CRAFT_DEPTH = 5;

	/** Maximum number of distinct candidate ingredients returned for container scavenging. */
	public static final int MAX_SCAVENGE_INGREDIENTS = 32;

	/** Standard furnace fuel ticks consumed per smelt operation (1 Coal = 1600 ticks = 8 smelts). */
	public static final int DEFAULT_SMELT_COST_TICKS = 200;

	private static final Map<RecipeManager, RecipeIndex> RECIPE_INDEX_CACHE =
		Collections.synchronizedMap(new WeakHashMap<>());

	private static volatile Map<Item, Integer> cachedFuelBurnTimes;

	public enum RecipeKind {
		CRAFTING,
		STONECUTTING,
		SMELTING,
		BLASTING,
		SMOKING,
		SMITHING
	}

	/**
	 * Output-indexed snapshot of a {@link RecipeManager}'s crafting, stonecutting, smelting,
	 * blasting, smoking, and smithing recipes (intentionally excluding campfire cooking).
	 */
	public static final class RecipeIndex {
		private final Map<Item, List<CraftingRecipe>> craftingByOutput;
		private final Map<Item, List<StonecuttingRecipe>> stonecuttingByOutput;
		private final Map<Item, List<SmeltingRecipe>> smeltingByOutput;
		private final Map<Item, List<BlastingRecipe>> blastingByOutput;
		private final Map<Item, List<SmokingRecipe>> smokingByOutput;
		private final Map<Item, List<SmithingRecipe>> smithingByOutput;

		private RecipeIndex(
			Map<Item, List<CraftingRecipe>> craftingByOutput,
			Map<Item, List<StonecuttingRecipe>> stonecuttingByOutput,
			Map<Item, List<SmeltingRecipe>> smeltingByOutput,
			Map<Item, List<BlastingRecipe>> blastingByOutput,
			Map<Item, List<SmokingRecipe>> smokingByOutput,
			Map<Item, List<SmithingRecipe>> smithingByOutput
		) {
			this.craftingByOutput = craftingByOutput;
			this.stonecuttingByOutput = stonecuttingByOutput;
			this.smeltingByOutput = smeltingByOutput;
			this.blastingByOutput = blastingByOutput;
			this.smokingByOutput = smokingByOutput;
			this.smithingByOutput = smithingByOutput;
		}

		public List<CraftingRecipe> getCrafting(Item target) {
			return this.craftingByOutput.getOrDefault(target, Collections.emptyList());
		}

		public List<StonecuttingRecipe> getStonecutting(Item target) {
			return this.stonecuttingByOutput.getOrDefault(target, Collections.emptyList());
		}

		public List<SmeltingRecipe> getSmelting(Item target) {
			return this.smeltingByOutput.getOrDefault(target, Collections.emptyList());
		}

		public List<BlastingRecipe> getBlasting(Item target) {
			return this.blastingByOutput.getOrDefault(target, Collections.emptyList());
		}

		public List<SmokingRecipe> getSmoking(Item target) {
			return this.smokingByOutput.getOrDefault(target, Collections.emptyList());
		}

		public List<SmithingRecipe> getSmithing(Item target) {
			return this.smithingByOutput.getOrDefault(target, Collections.emptyList());
		}

		public static RecipeIndex build(
			List<CraftingRecipe> crafting,
			List<StonecuttingRecipe> stonecutting,
			List<SmeltingRecipe> smelting,
			RegistryWrapper.WrapperLookup registryLookup
		) {
			return build(
				crafting,
				stonecutting,
				smelting,
				Collections.emptyList(),
				Collections.emptyList(),
				Collections.emptyList(),
				registryLookup
			);
		}

		public static RecipeIndex build(
			List<CraftingRecipe> crafting,
			List<StonecuttingRecipe> stonecutting,
			List<SmeltingRecipe> smelting,
			List<BlastingRecipe> blasting,
			List<SmokingRecipe> smoking,
			List<SmithingRecipe> smithing,
			RegistryWrapper.WrapperLookup registryLookup
		) {
			return new RecipeIndex(
				indexByOutput(crafting, registryLookup),
				indexByOutput(stonecutting, registryLookup),
				indexByOutput(smelting, registryLookup),
				indexByOutput(blasting, registryLookup),
				indexByOutput(smoking, registryLookup),
				indexByOutput(smithing, registryLookup)
			);
		}

		private static <T extends Recipe<?>> Map<Item, List<T>> indexByOutput(
			List<T> recipes,
			RegistryWrapper.WrapperLookup registryLookup
		) {
			if (recipes == null || recipes.isEmpty()) {
				return Collections.emptyMap();
			}
			Map<Item, List<T>> byOutput = new HashMap<>();
			for (T recipe : recipes) {
				if (recipe == null || recipe.isIgnoredInRecipeBook() || recipe instanceof SmithingTrimRecipe) {
					continue;
				}
				try {
					ItemStack result = recipe.getResult(registryLookup);
					if (result != null && !result.isEmpty()) {
						Item outItem = result.getItem();
						if (outItem != null && outItem != Items.AIR) {
							byOutput.computeIfAbsent(outItem, k -> new ArrayList<>(2)).add(recipe);
						}
					}
				} catch (Throwable ignored) {}
			}
			return byOutput;
		}
	}

	private ModRecipeCraftHelper() {}

	/**
	 * Clears the cached per-{@link RecipeManager} recipe indices.
	 * Invoked on datapack {@code /reload} and server shutdown so modified recipes take effect immediately.
	 */
	public static void clearCache() {
		RECIPE_INDEX_CACHE.clear();
	}

	/**
	 * Returns the current number of cached {@link RecipeManager} indices (primarily for diagnostics/tests).
	 */
	public static int getCacheSize() {
		return RECIPE_INDEX_CACHE.size();
	}

	public static RecipeIndex getRecipeIndex(ServerWorld world) {
		if (world == null || world.getRecipeManager() == null) {
			return null;
		}
		return getOrBuildIndex(world.getRecipeManager(), world.getRegistryManager());
	}

	private static RecipeIndex getOrBuildIndex(RecipeManager recipeManager, RegistryWrapper.WrapperLookup registryLookup) {
		RecipeIndex cached = RECIPE_INDEX_CACHE.get(recipeManager);
		if (cached != null) {
			return cached;
		}
		RecipeIndex built = RecipeIndex.build(
			unwrapRecipes(recipeManager.listAllOfType(RecipeType.CRAFTING)),
			unwrapRecipes(recipeManager.listAllOfType(RecipeType.STONECUTTING)),
			unwrapRecipes(recipeManager.listAllOfType(RecipeType.SMELTING)),
			unwrapRecipes(recipeManager.listAllOfType(RecipeType.BLASTING)),
			unwrapRecipes(recipeManager.listAllOfType(RecipeType.SMOKING)),
			unwrapRecipes(recipeManager.listAllOfType(RecipeType.SMITHING)),
			registryLookup
		);
		RECIPE_INDEX_CACHE.put(recipeManager, built);
		return built;
	}

	/**
	 * Attempts to craft {@code targetItem} from the minion's inventory using the world's {@link RecipeManager}.
	 */
	public static boolean tryCraftViaRecipeManager(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		if (minion == null || world == null || targetItem == null || targetItem == Items.AIR) {
			return false;
		}
		RecipeManager recipeManager = world.getRecipeManager();
		if (recipeManager == null) {
			return false;
		}
		RegistryWrapper.WrapperLookup registryLookup = world.getRegistryManager();
		RecipeIndex index = getOrBuildIndex(recipeManager, registryLookup);
		int[] fuelBudget = new int[] { minion.getFurnaceFuelTicks() };

		RecipeKind craftedKind = tryCraftRecursive(
			minion.getInventory(),
			index,
			registryLookup,
			targetItem,
			0,
			new HashSet<>(),
			fuelBudget
		);
		if (craftedKind == null) {
			// Prepare only strictly required tool-transformed direct ingredients (e.g., Stripped Logs for Hanging Signs,
			// Carved Pumpkin for Jack o' Lantern) — never eagerly strip logs for tag-based recipes like #minecraft:logs.
			if (tryPrepareRequiredToolTransformedIngredients(minion, world, index, registryLookup, targetItem, session, fuelBudget)) {
				craftedKind = tryCraftRecursive(
					minion.getInventory(),
					index,
					registryLookup,
					targetItem,
					0,
					new HashSet<>(),
					fuelBudget
				);
			}
		}
		if (craftedKind != null) {
			minion.setFurnaceFuelTicks(fuelBudget[0]);
			playFeedback(minion, world, craftedKind);
			return true;
		}
		return false;
	}

	private record DirectRecipeCandidate(Recipe<?> recipe, boolean requiresFuel) {}

	/**
	 * Inspects only direct recipes of {@code targetItem} and invokes {@link MinionToolTransformHelper#tryTransformBlockWithTool}
	 * strictly for ingredient slots where every valid matching item requires an in-world tool transformation
	 * (such as Hanging Signs requiring {@code stripped_*_log} or Jack o' Lanterns requiring {@code carved_pumpkin}),
	 * and only after verifying the recipe's non-transformed slots and fuel are already satisfiable.
	 * <p>
	 * Tag-based ingredients that include a normal non-transformed item (e.g. {@code #minecraft:logs} containing
	 * raw {@code oak_log}) are never treated as requiring stripping.
	 */
	private static boolean tryPrepareRequiredToolTransformedIngredients(
		MinionEntity minion,
		ServerWorld world,
		RecipeIndex index,
		RegistryWrapper.WrapperLookup registryLookup,
		Item targetItem,
		ConstructionSession session,
		int[] fuelBudget
	) {
		if (minion == null || world == null || index == null || targetItem == null || targetItem == Items.AIR) {
			return false;
		}
		List<DirectRecipeCandidate> directRecipes = new ArrayList<>();
		for (StonecuttingRecipe r : index.getStonecutting(targetItem)) {
			directRecipes.add(new DirectRecipeCandidate(r, false));
		}
		for (CraftingRecipe r : index.getCrafting(targetItem)) {
			directRecipes.add(new DirectRecipeCandidate(r, false));
		}
		for (BlastingRecipe r : index.getBlasting(targetItem)) {
			directRecipes.add(new DirectRecipeCandidate(r, true));
		}
		for (SmeltingRecipe r : index.getSmelting(targetItem)) {
			directRecipes.add(new DirectRecipeCandidate(r, true));
		}
		for (SmokingRecipe r : index.getSmoking(targetItem)) {
			directRecipes.add(new DirectRecipeCandidate(r, true));
		}
		for (SmithingRecipe r : index.getSmithing(targetItem)) {
			directRecipes.add(new DirectRecipeCandidate(r, false));
		}
		if (directRecipes.isEmpty()) {
			return false;
		}

		SimpleInventory inv = minion.getInventory();
		boolean transformedAny = false;
		for (DirectRecipeCandidate candidate : directRecipes) {
			List<Ingredient> rawIngredients = extractRecipeIngredients(candidate.recipe());
			List<Ingredient> required = new ArrayList<>();
			for (Ingredient ing : rawIngredients) {
				if (ing != null && !ing.isEmpty()) {
					required.add(ing);
				}
			}
			if (required.isEmpty()) {
				continue;
			}

			int[] simulatedCounts = new int[inv.size()];
			for (int i = 0; i < inv.size(); i++) {
				ItemStack s = inv.getStack(i);
				simulatedCounts[i] = s.isEmpty() ? 0 : s.getCount();
			}

			List<Ingredient> nonTransformMissing = new ArrayList<>();
			List<List<Item>> strictTransformMissing = new ArrayList<>();

			for (Ingredient ing : required) {
				int existingSlot = findSimulatedSlot(inv, simulatedCounts, ing);
				if (existingSlot != -1) {
					simulatedCounts[existingSlot]--;
					continue;
				}
				List<Item> matchingItems = collectDistinctMatchingItems(ing, targetItem);
				if (matchingItems.isEmpty()) {
					nonTransformMissing.add(ing);
					continue;
				}
				boolean hasNonTransformedOption = false;
				for (Item matchItem : matchingItems) {
					if (!MinionToolTransformHelper.isToolTransformableItem(matchItem)) {
						hasNonTransformedOption = true;
						break;
					}
				}
				if (hasNonTransformedOption) {
					nonTransformMissing.add(ing);
				} else {
					strictTransformMissing.add(matchingItems);
				}
			}

			if (strictTransformMissing.isEmpty()) {
				continue;
			}

			// Verify every non-transformed missing slot (and fuel, if thermal) is actually satisfiable
			// before consuming raw items, pulling from chests, or damaging tools.
			if (!canSatisfyNonTransformRequirements(
				inv, simulatedCounts, index, registryLookup, targetItem,
				nonTransformMissing, candidate.recipe(), candidate.requiresFuel(), fuelBudget[0]
			)) {
				continue;
			}

			// Aggregate exact missing counts per preferred tool-transformed candidate.
			Map<Item, Integer> extraNeededByItem = new java.util.LinkedHashMap<>();
			Map<Item, List<Item>> altOptionsByPreferred = new java.util.LinkedHashMap<>();
			for (List<Item> options : strictTransformMissing) {
				Item preferred = choosePreferredToolTransformCandidate(options, inv);
				if (preferred != null) {
					extraNeededByItem.merge(preferred, 1, Integer::sum);
					altOptionsByPreferred.putIfAbsent(preferred, options);
				}
			}
			if (extraNeededByItem.isEmpty()) {
				continue;
			}

			boolean recipeTransformedAny = false;
			for (Map.Entry<Item, Integer> entry : extraNeededByItem.entrySet()) {
				Item preferred = entry.getKey();
				int missing = Math.min(64, Math.max(1, entry.getValue()));
				int beforeCount = MinionInventoryStorageHelper.countItemInInventory(inv, preferred);
				boolean produced = MinionToolTransformHelper.tryTransformBlockWithTool(
					minion, world, preferred, session, beforeCount + missing
				);
				if (MinionInventoryStorageHelper.countItemInInventory(inv, preferred) > beforeCount) {
					recipeTransformedAny = true;
					transformedAny = true;
				} else if (!produced) {
					// Fall back to any alternate tool-transformable item in the same slot (e.g. stripped wood/log variant)
					List<Item> altOptions = altOptionsByPreferred.getOrDefault(preferred, Collections.emptyList());
					for (Item alt : altOptions) {
						if (alt == preferred || alt == null || alt == Items.AIR) {
							continue;
						}
						int altBefore = MinionInventoryStorageHelper.countItemInInventory(inv, alt);
						MinionToolTransformHelper.tryTransformBlockWithTool(
							minion, world, alt, session, altBefore + missing
						);
						if (MinionInventoryStorageHelper.countItemInInventory(inv, alt) > altBefore) {
							recipeTransformedAny = true;
							transformedAny = true;
							break;
						}
					}
				}
			}

			if (recipeTransformedAny) {
				List<ItemStack> checkSnap = snapshotInventory(inv);
				int savedFuel = fuelBudget[0];
				if (tryCraftRecursive(inv, index, registryLookup, targetItem, 0, new HashSet<>(), fuelBudget) != null) {
					// Restore so caller's tryCraftRecursive commits once and plays feedback cleanly
					restoreInventory(inv, checkSnap);
					fuelBudget[0] = savedFuel;
					return true;
				}
				restoreInventory(inv, checkSnap);
				fuelBudget[0] = savedFuel;
			}
		}
		return transformedAny;
	}

	private static List<Item> collectDistinctMatchingItems(Ingredient ing, Item excludeTarget) {
		if (ing == null || ing.isEmpty()) {
			return Collections.emptyList();
		}
		ItemStack[] matching = ing.getMatchingStacks();
		if (matching == null || matching.length == 0) {
			return Collections.emptyList();
		}
		Set<Item> distinct = new LinkedHashSet<>();
		for (ItemStack stack : matching) {
			if (stack == null || stack.isEmpty()) continue;
			Item item = stack.getItem();
			if (item != null && item != Items.AIR && item != excludeTarget) {
				distinct.add(item);
			}
		}
		return distinct.isEmpty() ? Collections.emptyList() : new ArrayList<>(distinct);
	}

	private static Item choosePreferredToolTransformCandidate(List<Item> options, SimpleInventory inv) {
		if (options == null || options.isEmpty()) {
			return null;
		}
		// 1. Prefer an option whose direct raw stripped source (exact 1:1) is already in the backpack
		for (Item option : options) {
			Item directStrippedSrc = MinionToolTransformHelper.resolveStrippedSourceItem(option);
			if (directStrippedSrc != null && MinionInventoryStorageHelper.countItemInInventory(inv, directStrippedSrc) > 0) {
				return option;
			}
		}
		// 2. Prefer an option whose other tool-transform source is already in the minion's backpack
		for (Item option : options) {
			for (Item src : MinionToolTransformHelper.getToolTransformSourceItems(option)) {
				if (MinionInventoryStorageHelper.countItemInInventory(inv, src) > 0) {
					return option;
				}
			}
		}
		// 2. Prefer direct raw log/stem/bamboo stripped blocks over 4->3 wood/hyphae stripped variants
		for (Item option : options) {
			Item strippedSrc = MinionToolTransformHelper.resolveStrippedSourceItem(option);
			if (strippedSrc != null && MinionToolTransformHelper.resolveWoodLogPrecursorItem(strippedSrc) == null) {
				return option;
			}
		}
		// 3. Fallback to first matching option
		return options.get(0);
	}

	private static boolean canSatisfyNonTransformRequirements(
		SimpleInventory inv,
		int[] remainingCounts,
		RecipeIndex index,
		RegistryWrapper.WrapperLookup registryLookup,
		Item targetItem,
		List<Ingredient> nonTransformMissing,
		Recipe<?> recipe,
		boolean requiresFuel,
		int currentFuelTicks
	) {
		SimpleInventory dryRun = new SimpleInventory(inv.size());
		for (int i = 0; i < inv.size(); i++) {
			int rem = remainingCounts[i];
			if (rem > 0) {
				ItemStack copy = inv.getStack(i).copy();
				copy.setCount(rem);
				dryRun.setStack(i, copy);
			}
		}
		int[] dryFuel = new int[] { currentFuelTicks };
		int[] dryCounts = new int[dryRun.size()];
		for (int i = 0; i < dryRun.size(); i++) {
			ItemStack s = dryRun.getStack(i);
			dryCounts[i] = s.isEmpty() ? 0 : s.getCount();
		}

		Set<Item> visited = new HashSet<>();
		visited.add(targetItem);

		for (Ingredient ing : nonTransformMissing) {
			int existing = findSimulatedSlot(dryRun, dryCounts, ing);
			if (existing != -1) {
				dryCounts[existing]--;
				continue;
			}
			boolean craftedOne = false;
			for (Item matchItem : collectDistinctMatchingItems(ing, targetItem)) {
				if (visited.contains(matchItem)) continue;
				List<ItemStack> snap = snapshotInventory(dryRun);
				int savedFuel = dryFuel[0];
				if (tryCraftRecursive(dryRun, index, registryLookup, matchItem, 1, visited, dryFuel) != null) {
					resyncSimulatedCounts(dryRun, snap, dryCounts);
					int afterSlot = findSimulatedSlot(dryRun, dryCounts, ing);
					if (afterSlot != -1) {
						dryCounts[afterSlot]--;
						craftedOne = true;
						break;
					}
				}
				restoreInventory(dryRun, snap);
				dryFuel[0] = savedFuel;
			}
			if (!craftedOne) {
				return false;
			}
		}

		if (requiresFuel) {
			int smeltCost = getThermalCostTicks(recipe);
			if (dryFuel[0] < smeltCost && findFuelSlot(dryRun, dryCounts) == -1) {
				Item[] craftableFuels = { Items.CHARCOAL, Items.STICK, Items.OAK_PLANKS };
				boolean hasFuel = false;
				for (Item fuelItem : craftableFuels) {
					if (visited.contains(fuelItem)) continue;
					List<ItemStack> snap = snapshotInventory(dryRun);
					int savedFuel = dryFuel[0];
					if (tryCraftRecursive(dryRun, index, registryLookup, fuelItem, 1, visited, dryFuel) != null) {
						resyncSimulatedCounts(dryRun, snap, dryCounts);
						if (dryFuel[0] >= smeltCost || findFuelSlot(dryRun, dryCounts) != -1) {
							hasFuel = true;
							break;
						}
					}
					restoreInventory(dryRun, snap);
					dryFuel[0] = savedFuel;
				}
				if (!hasFuel) {
					return false;
				}
			}
		}
		return true;
	}

	/**
	 * Headless/testable entry point that attempts to craft {@code targetItem} into {@code inv}
	 * using explicit recipe lists across Crafting, Stonecutting, and Smelting types.
	 */
	public static boolean tryCraftFromRecipes(
		SimpleInventory inv,
		List<CraftingRecipe> craftingRecipes,
		List<StonecuttingRecipe> stonecuttingRecipes,
		List<SmeltingRecipe> smeltingRecipes,
		RegistryWrapper.WrapperLookup registryLookup,
		Item targetItem
	) {
		return tryCraftFromRecipes(
			inv,
			craftingRecipes,
			stonecuttingRecipes,
			smeltingRecipes,
			Collections.emptyList(),
			Collections.emptyList(),
			Collections.emptyList(),
			registryLookup,
			targetItem,
			new int[] { 0 }
		);
	}

	/**
	 * Full headless/testable entry point across Crafting, Stonecutting, Smelting, Blasting, Smoking,
	 * and Smithing recipes with smelt-charge fuel budget tracking.
	 */
	public static boolean tryCraftFromRecipes(
		SimpleInventory inv,
		List<CraftingRecipe> craftingRecipes,
		List<StonecuttingRecipe> stonecuttingRecipes,
		List<SmeltingRecipe> smeltingRecipes,
		List<BlastingRecipe> blastingRecipes,
		List<SmokingRecipe> smokingRecipes,
		List<SmithingRecipe> smithingRecipes,
		RegistryWrapper.WrapperLookup registryLookup,
		Item targetItem,
		int[] fuelBudget
	) {
		if (inv == null || targetItem == null || targetItem == Items.AIR) {
			return false;
		}
		int[] safeBudget = (fuelBudget != null && fuelBudget.length > 0) ? fuelBudget : new int[] { 0 };
		RecipeIndex index = RecipeIndex.build(
			craftingRecipes != null ? craftingRecipes : Collections.emptyList(),
			stonecuttingRecipes != null ? stonecuttingRecipes : Collections.emptyList(),
			smeltingRecipes != null ? smeltingRecipes : Collections.emptyList(),
			blastingRecipes != null ? blastingRecipes : Collections.emptyList(),
			smokingRecipes != null ? smokingRecipes : Collections.emptyList(),
			smithingRecipes != null ? smithingRecipes : Collections.emptyList(),
			registryLookup
		);
		return tryCraftRecursive(inv, index, registryLookup, targetItem, 0, new HashSet<>(), safeBudget) != null;
	}

	/**
	 * Queries the world's {@link RecipeManager} (via O(1) cached index) for candidate raw ingredient items
	 * capable of crafting {@code targetItem}, allowing builders and peer logistics to scavenge modded ingredients.
	 */
	public static List<Item> getRecipeManagerIngredients(ServerWorld world, Item targetItem) {
		if (world == null || targetItem == null || targetItem == Items.AIR) {
			return Collections.emptyList();
		}
		RecipeManager recipeManager = world.getRecipeManager();
		if (recipeManager == null) {
			return Collections.emptyList();
		}
		RegistryWrapper.WrapperLookup registryLookup = world.getRegistryManager();
		RecipeIndex index = getOrBuildIndex(recipeManager, registryLookup);
		return collectCandidateIngredients(index, targetItem);
	}

	/**
	 * Headless/testable ingredient collector across explicit recipe lists.
	 */
	public static List<Item> collectCandidateIngredients(
		List<CraftingRecipe> craftingRecipes,
		List<StonecuttingRecipe> stonecuttingRecipes,
		List<SmeltingRecipe> smeltingRecipes,
		RegistryWrapper.WrapperLookup registryLookup,
		Item targetItem
	) {
		return collectCandidateIngredients(
			craftingRecipes,
			stonecuttingRecipes,
			smeltingRecipes,
			Collections.emptyList(),
			Collections.emptyList(),
			Collections.emptyList(),
			registryLookup,
			targetItem
		);
	}

	/**
	 * Headless/testable ingredient collector across Crafting, Stonecutting, Smelting, Blasting, Smoking, and Smithing recipes.
	 */
	public static List<Item> collectCandidateIngredients(
		List<CraftingRecipe> craftingRecipes,
		List<StonecuttingRecipe> stonecuttingRecipes,
		List<SmeltingRecipe> smeltingRecipes,
		List<BlastingRecipe> blastingRecipes,
		List<SmokingRecipe> smokingRecipes,
		List<SmithingRecipe> smithingRecipes,
		RegistryWrapper.WrapperLookup registryLookup,
		Item targetItem
	) {
		if (targetItem == null || targetItem == Items.AIR) {
			return Collections.emptyList();
		}
		RecipeIndex index = RecipeIndex.build(
			craftingRecipes,
			stonecuttingRecipes,
			smeltingRecipes,
			blastingRecipes,
			smokingRecipes,
			smithingRecipes,
			registryLookup
		);
		return collectCandidateIngredients(index, targetItem);
	}

	private static List<Item> collectCandidateIngredients(RecipeIndex index, Item targetItem) {
		if (index == null || targetItem == null || targetItem == Items.AIR) {
			return Collections.emptyList();
		}
		Set<Item> candidates = new LinkedHashSet<>();
		java.util.ArrayDeque<Item> queue = new java.util.ArrayDeque<>();
		java.util.Map<Item, Integer> depthMap = new HashMap<>();
		queue.add(targetItem);
		depthMap.put(targetItem, 0);
		boolean sawThermal = false;

		while (!queue.isEmpty() && candidates.size() < MAX_SCAVENGE_INGREDIENTS) {
			Item current = queue.poll();
			int depth = depthMap.getOrDefault(current, 0);
			if (depth >= 4) {
				continue;
			}
			List<Item> hop = new ArrayList<>();
			collectFromRecipeList(index.getCrafting(current), current, hop);
			collectFromRecipeList(index.getStonecutting(current), current, hop);
			List<SmeltingRecipe> smeltList = index.getSmelting(current);
			List<BlastingRecipe> blastList = index.getBlasting(current);
			List<SmokingRecipe> smokeList = index.getSmoking(current);
			if ((smeltList != null && !smeltList.isEmpty())
				|| (blastList != null && !blastList.isEmpty())
				|| (smokeList != null && !smokeList.isEmpty())) {
				sawThermal = true;
			}
			collectFromRecipeList(smeltList, current, hop);
			collectFromRecipeList(blastList, current, hop);
			collectFromRecipeList(smokeList, current, hop);
			collectFromRecipeList(index.getSmithing(current), current, hop);
			if (depth == 0 || MinionToolTransformHelper.isStrictToolTransformIngredient(current)) {
				hop.addAll(MinionToolTransformHelper.getToolTransformSourceItems(current));
			}

			for (Item ing : hop) {
				if (ing == null || ing == Items.AIR || ing == targetItem) continue;
				if (candidates.add(ing) && candidates.size() >= MAX_SCAVENGE_INGREDIENTS) {
					break;
				}
				if (!depthMap.containsKey(ing) && depth + 1 < 4) {
					depthMap.put(ing, depth + 1);
					queue.add(ing);
				}
			}
		}

		if (sawThermal && candidates.size() < MAX_SCAVENGE_INGREDIENTS) {
			Item[] fuels = {
				Items.COAL, Items.CHARCOAL, Items.COAL_BLOCK, Items.BLAZE_ROD,
				Items.DRIED_KELP_BLOCK, Items.STICK, Items.OAK_PLANKS, Items.OAK_LOG, Items.LAVA_BUCKET
			};
			for (Item fuel : fuels) {
				if (candidates.size() >= MAX_SCAVENGE_INGREDIENTS) break;
				if (fuel != targetItem) {
					candidates.add(fuel);
				}
			}
		}
		return new ArrayList<>(candidates);
	}

	private static List<Ingredient> extractRecipeIngredients(Recipe<?> recipe) {
		if (recipe == null) {
			return Collections.emptyList();
		}
		if (recipe instanceof SmithingTransformRecipeAccessor accessor) {
			List<Ingredient> list = new ArrayList<>(3);
			Ingredient template = accessor.getSovereignTemplate();
			Ingredient base = accessor.getSovereignBase();
			Ingredient addition = accessor.getSovereignAddition();
			if (template != null && !template.isEmpty()) list.add(template);
			if (base != null && !base.isEmpty()) list.add(base);
			if (addition != null && !addition.isEmpty()) list.add(addition);
			return list;
		}
		List<Ingredient> raw = recipe.getIngredients();
		return raw != null ? raw : Collections.emptyList();
	}

	private static <T extends Recipe<?>> void collectFromRecipeList(
		List<T> recipes,
		Item targetItem,
		java.util.Collection<Item> outCandidates
	) {
		if (recipes == null || outCandidates.size() >= MAX_SCAVENGE_INGREDIENTS) {
			return;
		}
		for (T recipe : recipes) {
			if (outCandidates.size() >= MAX_SCAVENGE_INGREDIENTS) {
				return;
			}
			for (Ingredient ing : extractRecipeIngredients(recipe)) {
				if (ing == null || ing.isEmpty()) {
					continue;
				}
				ItemStack[] matching = ing.getMatchingStacks();
				if (matching == null) {
					continue;
				}
				for (ItemStack stack : matching) {
					if (stack != null && !stack.isEmpty()) {
						Item item = stack.getItem();
						if (item != Items.AIR && item != targetItem && !outCandidates.contains(item)) {
							outCandidates.add(item);
							if (outCandidates.size() >= MAX_SCAVENGE_INGREDIENTS) {
								return;
							}
						}
					}
				}
			}
		}
	}

	private static List<ItemStack> snapshotInventory(SimpleInventory inv) {
		List<ItemStack> snapshot = new ArrayList<>(inv.size());
		for (int i = 0; i < inv.size(); i++) {
			snapshot.add(inv.getStack(i).copy());
		}
		return snapshot;
	}

	private static void restoreInventory(SimpleInventory inv, List<ItemStack> snapshot) {
		for (int i = 0; i < inv.size() && i < snapshot.size(); i++) {
			inv.setStack(i, snapshot.get(i).copy());
		}
		inv.markDirty();
	}

	private static RecipeKind tryCraftRecursive(
		SimpleInventory inv,
		RecipeIndex index,
		RegistryWrapper.WrapperLookup registryLookup,
		Item targetItem,
		int depth,
		Set<Item> visited,
		int[] fuelBudget
	) {
		if (depth >= MAX_CRAFT_DEPTH || !visited.add(targetItem)) {
			return null;
		}
		try {
			// Pass 1: Direct single-step craft (Stonecutting -> Crafting -> Blasting -> Smelting -> Smoking -> Smithing)
			RecipeKind direct = tryDirectCraft(inv, index, registryLookup, targetItem, fuelBudget);
			if (direct != null) {
				return direct;
			}

			// Pass 2: Multi-step & quantity-aware transactional crafting across recipe types
			if (depth + 1 < MAX_CRAFT_DEPTH) {
				for (StonecuttingRecipe r : index.getStonecutting(targetItem)) {
					if (tryCraftRecipeWithSubSteps(inv, index, registryLookup, r, false, depth, visited, fuelBudget)) {
						return RecipeKind.STONECUTTING;
					}
				}
				for (CraftingRecipe r : index.getCrafting(targetItem)) {
					if (tryCraftRecipeWithSubSteps(inv, index, registryLookup, r, false, depth, visited, fuelBudget)) {
						return RecipeKind.CRAFTING;
					}
				}
				for (BlastingRecipe r : index.getBlasting(targetItem)) {
					if (tryCraftRecipeWithSubSteps(inv, index, registryLookup, r, true, depth, visited, fuelBudget)) {
						return RecipeKind.BLASTING;
					}
				}
				for (SmeltingRecipe r : index.getSmelting(targetItem)) {
					if (tryCraftRecipeWithSubSteps(inv, index, registryLookup, r, true, depth, visited, fuelBudget)) {
						return RecipeKind.SMELTING;
					}
				}
				for (SmokingRecipe r : index.getSmoking(targetItem)) {
					if (tryCraftRecipeWithSubSteps(inv, index, registryLookup, r, true, depth, visited, fuelBudget)) {
						return RecipeKind.SMOKING;
					}
				}
				for (SmithingRecipe r : index.getSmithing(targetItem)) {
					if (tryCraftRecipeWithSubSteps(inv, index, registryLookup, r, false, depth, visited, fuelBudget)) {
						return RecipeKind.SMITHING;
					}
				}
			}
			return null;
		} finally {
			visited.remove(targetItem);
		}
	}

	private static boolean tryCraftRecipeWithSubSteps(
		SimpleInventory inv,
		RecipeIndex index,
		RegistryWrapper.WrapperLookup registryLookup,
		Recipe<?> recipe,
		boolean requiresFuel,
		int depth,
		Set<Item> visited,
		int[] fuelBudget
	) {
		List<Ingredient> rawIngredients = extractRecipeIngredients(recipe);
		if (rawIngredients.isEmpty()) return false;
		List<Ingredient> required = new ArrayList<>();
		for (Ingredient ing : rawIngredients) {
			if (ing != null && !ing.isEmpty()) {
				required.add(ing);
			}
		}
		if (required.isEmpty()) return false;

		List<ItemStack> snapshot = snapshotInventory(inv);
		int savedBudget = fuelBudget[0];
		// Reserve already-present inventory counts per slot so we know exactly which Ingredient occurrences need crafting
		int[] simulatedCounts = new int[inv.size()];
		for (int i = 0; i < inv.size(); i++) {
			ItemStack s = inv.getStack(i);
			simulatedCounts[i] = s.isEmpty() ? 0 : s.getCount();
		}

		for (Ingredient ing : required) {
			int existingSlot = -1;
			for (int i = 0; i < inv.size(); i++) {
				if (simulatedCounts[i] <= 0) continue;
				ItemStack candidate = inv.getStack(i);
				if (isSafeCraftingIngredient(candidate) && ing.test(candidate)) {
					existingSlot = i;
					break;
				}
			}
			if (existingSlot != -1) {
				simulatedCounts[existingSlot]--;
				continue;
			}

			// Craft missing occurrence from matching items recursively
			boolean craftedOne = false;
			ItemStack[] matching = ing.getMatchingStacks();
			if (matching != null) {
				Set<Item> triedItems = new HashSet<>();
				for (ItemStack match : matching) {
					if (match == null || match.isEmpty()) continue;
					Item matchItem = match.getItem();
					if (matchItem == Items.AIR || visited.contains(matchItem) || !triedItems.add(matchItem)) continue;

					int beforeTotal = countSafeMatchingSlots(inv, simulatedCounts, matchItem);
					if (tryCraftRecursive(inv, index, registryLookup, matchItem, depth + 1, visited, fuelBudget) != null) {
						// Sync new items added to inv into simulatedCounts
						int newTotal = countItemExact(inv, matchItem);
						if (newTotal > beforeTotal || newTotal > 0) {
							resyncSimulatedCounts(inv, snapshot, simulatedCounts);
							int afterSlot = findSimulatedSlot(inv, simulatedCounts, ing);
							if (afterSlot != -1) {
								simulatedCounts[afterSlot]--;
								snapshot = snapshotInventory(inv);
								savedBudget = fuelBudget[0];
								craftedOne = true;
								break;
							}
						}
					}
				}
			}
			if (!craftedOne) {
				restoreInventory(inv, snapshot);
				fuelBudget[0] = savedBudget;
				return false;
			}
		}

		int smeltCost = getThermalCostTicks(recipe);
		if (requiresFuel && fuelBudget[0] < smeltCost && findFuelSlot(inv, simulatedCounts) == -1) {
			Item[] craftableFuels = { Items.CHARCOAL, Items.STICK, Items.OAK_PLANKS };
			boolean craftedFuel = false;
			for (Item fuelItem : craftableFuels) {
				if (visited.contains(fuelItem)) continue;
				if (tryCraftRecursive(inv, index, registryLookup, fuelItem, depth + 1, visited, fuelBudget) != null) {
					resyncSimulatedCounts(inv, snapshot, simulatedCounts);
					if (fuelBudget[0] >= smeltCost || findFuelSlot(inv, simulatedCounts) != -1) {
						craftedFuel = true;
						break;
					}
				}
			}
			if (!craftedFuel) {
				restoreInventory(inv, snapshot);
				fuelBudget[0] = savedBudget;
				return false;
			}
		}

		if (executeRecipe(inv, recipe, registryLookup, requiresFuel, fuelBudget)) {
			return true;
		}
		restoreInventory(inv, snapshot);
		fuelBudget[0] = savedBudget;
		return false;
	}

	private static int countItemExact(SimpleInventory inv, Item item) {
		int sum = 0;
		for (int i = 0; i < inv.size(); i++) {
			ItemStack s = inv.getStack(i);
			if (!s.isEmpty() && s.isOf(item)) sum += s.getCount();
		}
		return sum;
	}

	private static int countSafeMatchingSlots(SimpleInventory inv, int[] simulatedCounts, Item item) {
		int sum = 0;
		for (int i = 0; i < inv.size(); i++) {
			if (simulatedCounts[i] > 0 && inv.getStack(i).isOf(item)) sum += simulatedCounts[i];
		}
		return sum;
	}

	private static void resyncSimulatedCounts(SimpleInventory inv, List<ItemStack> oldSnapshot, int[] simulatedCounts) {
		for (int i = 0; i < inv.size(); i++) {
			ItemStack now = inv.getStack(i);
			ItemStack prev = i < oldSnapshot.size() ? oldSnapshot.get(i) : ItemStack.EMPTY;
			int nowCount = now.isEmpty() ? 0 : now.getCount();
			int prevCount = prev.isEmpty() ? 0 : prev.getCount();
			if (nowCount > prevCount) {
				simulatedCounts[i] += (nowCount - prevCount);
			} else if (nowCount < simulatedCounts[i]) {
				simulatedCounts[i] = nowCount;
			}
		}
	}

	private static int findSimulatedSlot(SimpleInventory inv, int[] simulatedCounts, Ingredient ing) {
		for (int i = 0; i < inv.size(); i++) {
			if (simulatedCounts[i] <= 0) continue;
			ItemStack candidate = inv.getStack(i);
			if (isSafeCraftingIngredient(candidate) && ing.test(candidate)) {
				return i;
			}
		}
		return -1;
	}

	private static RecipeKind tryDirectCraft(
		SimpleInventory inv,
		RecipeIndex index,
		RegistryWrapper.WrapperLookup registryLookup,
		Item targetItem,
		int[] fuelBudget
	) {
		// 1. Stonecutting (typically cheapest 1:1 / 1:2 material ratio for modded stone/brick derivatives)
		for (StonecuttingRecipe recipe : index.getStonecutting(targetItem)) {
			if (executeRecipe(inv, recipe, registryLookup, false, fuelBudget)) {
				return RecipeKind.STONECUTTING;
			}
		}

		// 2. Crafting Table (shaped & shapeless)
		for (CraftingRecipe recipe : index.getCrafting(targetItem)) {
			if (executeRecipe(inv, recipe, registryLookup, false, fuelBudget)) {
				return RecipeKind.CRAFTING;
			}
		}

		// 3. Blast Furnace Blasting
		for (BlastingRecipe recipe : index.getBlasting(targetItem)) {
			if (executeRecipe(inv, recipe, registryLookup, true, fuelBudget)) {
				return RecipeKind.BLASTING;
			}
		}

		// 4. Furnace Smelting
		for (SmeltingRecipe recipe : index.getSmelting(targetItem)) {
			if (executeRecipe(inv, recipe, registryLookup, true, fuelBudget)) {
				return RecipeKind.SMELTING;
			}
		}

		// 5. Smoker Smoking
		for (SmokingRecipe recipe : index.getSmoking(targetItem)) {
			if (executeRecipe(inv, recipe, registryLookup, true, fuelBudget)) {
				return RecipeKind.SMOKING;
			}
		}

		// 6. Smithing Table Transform
		for (SmithingRecipe recipe : index.getSmithing(targetItem)) {
			if (executeRecipe(inv, recipe, registryLookup, false, fuelBudget)) {
				return RecipeKind.SMITHING;
			}
		}

		return null;
	}

	private static int getThermalCostTicks(Recipe<?> recipe) {
		if (recipe instanceof AbstractCookingRecipe cooking) {
			return Math.max(1, cooking.getCookingTime());
		}
		return DEFAULT_SMELT_COST_TICKS;
	}

	private static boolean executeRecipe(
		SimpleInventory inv,
		Recipe<?> recipe,
		RegistryWrapper.WrapperLookup registryLookup,
		boolean requiresFuel,
		int[] fuelBudget
	) {
		List<Ingredient> rawIngredients = extractRecipeIngredients(recipe);
		if (rawIngredients.isEmpty()) {
			if (recipe instanceof SmithingRecipe smithingRecipe) {
				return executeSmithingByPredicate(inv, smithingRecipe, registryLookup);
			}
			return false;
		}

		List<Ingredient> required = new ArrayList<>();
		for (Ingredient ing : rawIngredients) {
			if (ing != null && !ing.isEmpty()) {
				required.add(ing);
			}
		}
		if (required.isEmpty()) {
			return false;
		}

		// Simulate slot consumption before mutating inventory
		int[] simulatedCounts = new int[inv.size()];
		for (int i = 0; i < inv.size(); i++) {
			ItemStack s = inv.getStack(i);
			simulatedCounts[i] = s.isEmpty() ? 0 : s.getCount();
		}

		List<Integer> matchedSlots = new ArrayList<>(required.size());
		for (Ingredient ing : required) {
			int chosenSlot = -1;
			for (int i = 0; i < inv.size(); i++) {
				if (simulatedCounts[i] <= 0) {
					continue;
				}
				ItemStack candidate = inv.getStack(i);
				if (!isSafeCraftingIngredient(candidate)) {
					continue;
				}
				if (ing.test(candidate)) {
					chosenSlot = i;
					break;
				}
			}
			if (chosenSlot == -1) {
				return false;
			}
			simulatedCounts[chosenSlot]--;
			matchedSlots.add(chosenSlot);
		}

		int smeltCost = getThermalCostTicks(recipe);
		int fuelSlot = -1;
		boolean needsFreshFuelItem = requiresFuel && fuelBudget[0] < smeltCost;
		if (needsFreshFuelItem) {
			fuelSlot = findFuelSlot(inv, simulatedCounts);
			if (fuelSlot == -1) {
				return false;
			}
			simulatedCounts[fuelSlot]--;
		}

		ItemStack output;
		try {
			output = recipe.getResult(registryLookup);
		} catch (Throwable ignored) {
			return false;
		}
		if (output == null || output.isEmpty()) {
			return false;
		}

		// Collect potential remainders and verify the inventory can fit both output and remainders before mutating
		List<ItemStack> plannedRemainders = new ArrayList<>();
		for (int slot : matchedSlots) {
			Item remainder = inv.getStack(slot).getItem().getRecipeRemainder();
			if (remainder != null && remainder != Items.AIR) {
				plannedRemainders.add(new ItemStack(remainder, 1));
			}
		}
		if (requiresFuel && fuelSlot != -1) {
			Item fuelRemainder = inv.getStack(fuelSlot).getItem().getRecipeRemainder();
			if (fuelRemainder != null && fuelRemainder != Items.AIR) {
				plannedRemainders.add(new ItemStack(fuelRemainder, 1));
			}
		}
		if (!canFitOutputsAfterConsumption(inv, matchedSlots, fuelSlot, output, plannedRemainders)) {
			return false;
		}

		// Commit consumption and collect recipe remainders (e.g. empty buckets)
		List<ItemStack> remainders = new ArrayList<>();
		for (int slot : matchedSlots) {
			ItemStack stack = inv.getStack(slot);
			Item remainder = stack.getItem().getRecipeRemainder();
			if (remainder != null && remainder != Items.AIR) {
				remainders.add(new ItemStack(remainder, 1));
			}
			stack.decrement(1);
			if (stack.isEmpty()) {
				inv.setStack(slot, ItemStack.EMPTY);
			}
		}

		if (requiresFuel) {
			if (fuelSlot != -1) {
				ItemStack fuel = inv.getStack(fuelSlot);
				int burnTicks = getFuelBurnTicks(fuel);
				Item fuelRemainder = fuel.getItem().getRecipeRemainder();
				if (fuelRemainder != null && fuelRemainder != Items.AIR) {
					remainders.add(new ItemStack(fuelRemainder, 1));
				}
				fuel.decrement(1);
				if (fuel.isEmpty()) {
					inv.setStack(fuelSlot, ItemStack.EMPTY);
				}
				fuelBudget[0] += burnTicks;
			}
			fuelBudget[0] = Math.max(0, fuelBudget[0] - smeltCost);
		}

		inv.addStack(output.copy());
		for (ItemStack rem : remainders) {
			inv.addStack(rem);
		}
		inv.markDirty();
		return true;
	}

	private static boolean canFitOutputsAfterConsumption(
		SimpleInventory inv,
		List<Integer> matchedSlots,
		int fuelSlot,
		ItemStack output,
		List<ItemStack> remainders
	) {
		SimpleInventory sim = new SimpleInventory(inv.size());
		for (int i = 0; i < inv.size(); i++) {
			sim.setStack(i, inv.getStack(i).copy());
		}
		for (int slot : matchedSlots) {
			ItemStack s = sim.getStack(slot);
			s.decrement(1);
			if (s.isEmpty()) sim.setStack(slot, ItemStack.EMPTY);
		}
		if (fuelSlot != -1) {
			ItemStack f = sim.getStack(fuelSlot);
			f.decrement(1);
			if (f.isEmpty()) sim.setStack(fuelSlot, ItemStack.EMPTY);
		}
		if (!sim.addStack(output.copy()).isEmpty()) {
			return false;
		}
		for (ItemStack rem : remainders) {
			if (!sim.addStack(rem.copy()).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	private static boolean executeSmithingByPredicate(
		SimpleInventory inv,
		SmithingRecipe recipe,
		RegistryWrapper.WrapperLookup registryLookup
	) {
		int[] simulatedCounts = new int[inv.size()];
		for (int i = 0; i < inv.size(); i++) {
			ItemStack s = inv.getStack(i);
			simulatedCounts[i] = s.isEmpty() ? 0 : s.getCount();
		}

		int templateSlot = findSmithingSlot(inv, simulatedCounts, recipe, 0);
		if (templateSlot == -1) return false;
		simulatedCounts[templateSlot]--;

		int baseSlot = findSmithingSlot(inv, simulatedCounts, recipe, 1);
		if (baseSlot == -1) return false;
		simulatedCounts[baseSlot]--;

		int additionSlot = findSmithingSlot(inv, simulatedCounts, recipe, 2);
		if (additionSlot == -1) return false;
		simulatedCounts[additionSlot]--;

		ItemStack output;
		try {
			output = recipe.getResult(registryLookup);
		} catch (Throwable ignored) {
			return false;
		}
		if (output == null || output.isEmpty()) {
			return false;
		}

		int[] slots = { templateSlot, baseSlot, additionSlot };
		List<Integer> consumedList = List.of(templateSlot, baseSlot, additionSlot);
		List<ItemStack> plannedRemainders = new ArrayList<>();
		for (int slot : slots) {
			Item remainder = inv.getStack(slot).getItem().getRecipeRemainder();
			if (remainder != null && remainder != Items.AIR) {
				plannedRemainders.add(new ItemStack(remainder, 1));
			}
		}
		if (!canFitOutputsAfterConsumption(inv, consumedList, -1, output, plannedRemainders)) {
			return false;
		}

		List<ItemStack> remainders = new ArrayList<>();
		for (int slot : slots) {
			ItemStack stack = inv.getStack(slot);
			Item remainder = stack.getItem().getRecipeRemainder();
			if (remainder != null && remainder != Items.AIR) {
				remainders.add(new ItemStack(remainder, 1));
			}
			stack.decrement(1);
			if (stack.isEmpty()) {
				inv.setStack(slot, ItemStack.EMPTY);
			}
		}

		inv.addStack(output.copy());
		for (ItemStack rem : remainders) {
			inv.addStack(rem);
		}
		inv.markDirty();
		return true;
	}

	private static int findSmithingSlot(SimpleInventory inv, int[] simulatedCounts, SmithingRecipe recipe, int kind) {
		for (int i = 0; i < inv.size(); i++) {
			if (simulatedCounts[i] <= 0) continue;
			ItemStack candidate = inv.getStack(i);
			if (!isSafeCraftingIngredient(candidate)) continue;
			boolean match = switch (kind) {
				case 0 -> recipe.testTemplate(candidate);
				case 1 -> recipe.testBase(candidate);
				default -> recipe.testAddition(candidate);
			};
			if (match) {
				return i;
			}
		}
		return -1;
	}

	/**
	 * Ensures damaged tools, enchanted gear, or command scepters are never accidentally consumed as recipe ingredients.
	 */
	public static boolean isSafeCraftingIngredient(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return false;
		}
		if (stack.isOf(ModItems.COMMAND_SCEPTER) || stack.isOf(ModItems.FROST_GRENADE_STICK) || stack.isOf(ModItems.TNT_STICK)) {
			return false;
		}
		if (stack.isDamaged() || stack.hasEnchantments()) {
			return false;
		}
		return true;
	}

	private static Map<Item, Integer> getFuelTimeMap() {
		Map<Item, Integer> existing = cachedFuelBurnTimes;
		if (existing != null) {
			return existing;
		}
		try {
			Map<Item, Integer> built = AbstractFurnaceBlockEntity.createFuelTimeMap();
			if (built != null && !built.isEmpty()) {
				cachedFuelBurnTimes = built;
				return built;
			}
		} catch (Throwable ignored) {
			// Headless / unbootstrapped test fallback
		}
		return Collections.emptyMap();
	}

	/**
	 * Resolves Minecraft's fuel burn time (in furnace ticks) for {@code stack}, returning {@code 0}
	 * for non-fuels or unsafe items (damaged tools, enchanted gear, scepters).
	 */
	public static int getFuelBurnTicks(ItemStack stack) {
		if (!isSafeCraftingIngredient(stack)) {
			return 0;
		}
		Item item = stack.getItem();
		if (item == null || item == Items.AIR) {
			return 0;
		}
		Map<Item, Integer> map = getFuelTimeMap();
		Integer mapped = map.get(item);
		if (mapped != null && mapped > 0) {
			return mapped;
		}
		return getFallbackFuelBurnTicks(stack);
	}

	private static int getFallbackFuelBurnTicks(ItemStack stack) {
		Item item = stack.getItem();
		if (item == Items.LAVA_BUCKET) return 20000;
		if (item == Items.COAL_BLOCK) return 16000;
		if (item == Items.DRIED_KELP_BLOCK) return 4000;
		if (item == Items.BLAZE_ROD) return 2400;
		if (item == Items.COAL || item == Items.CHARCOAL) return 1600;
		if (item == Items.STICK || item == Items.BOWL) return 100;
		if (item == Items.BAMBOO || item == Items.SCAFFOLDING) return 50;
		try {
			if (stack.isIn(ItemTags.WOODEN_SLABS)) return 150;
			if (stack.isIn(ItemTags.PLANKS) || stack.isIn(ItemTags.LOGS)
				|| stack.isIn(ItemTags.WOODEN_STAIRS) || stack.isIn(ItemTags.WOODEN_FENCES)
				|| stack.isIn(ItemTags.FENCE_GATES) || stack.isIn(ItemTags.WOODEN_DOORS)
				|| stack.isIn(ItemTags.WOODEN_TRAPDOORS) || stack.isIn(ItemTags.WOODEN_PRESSURE_PLATES)
				|| stack.isIn(ItemTags.WOODEN_BUTTONS) || stack.isIn(ItemTags.SAPLINGS)) {
				return 300;
			}
		} catch (Throwable ignored) {}
		return 0;
	}

	/**
	 * Finds a safe, valid fuel slot in {@code inv}, preferring standard fuels before {@link Items#LAVA_BUCKET}.
	 */
	public static int findFuelSlot(SimpleInventory inv, int[] simulatedCounts) {
		if (inv == null) return -1;
		int bucketSlot = -1;
		for (int i = 0; i < inv.size(); i++) {
			if (simulatedCounts != null && simulatedCounts[i] <= 0) continue;
			ItemStack s = inv.getStack(i);
			if (getFuelBurnTicks(s) > 0) {
				if (s.isOf(Items.LAVA_BUCKET)) {
					if (bucketSlot == -1) bucketSlot = i;
				} else {
					return i;
				}
			}
		}
		return bucketSlot;
	}

	/**
	 * Consumes {@code costTicks} of furnace fuel from {@code fuelBudget[0]}, burning 1 fuel item from {@code inv}
	 * (and returning any {@link Item#getRecipeRemainder()}, such as {@link Items#BUCKET}) only when needed.
	 */
	public static boolean consumeFuelForSmelt(SimpleInventory inv, int[] fuelBudget, int costTicks) {
		if (inv == null || fuelBudget == null || fuelBudget.length == 0) {
			return false;
		}
		int cost = Math.max(1, costTicks);
		if (fuelBudget[0] >= cost) {
			fuelBudget[0] -= cost;
			return true;
		}
		int fuelSlot = findFuelSlot(inv, null);
		if (fuelSlot == -1) {
			return false;
		}
		ItemStack fuel = inv.getStack(fuelSlot);
		int burnTicks = getFuelBurnTicks(fuel);
		if (burnTicks <= 0) {
			return false;
		}
		Item remainder = fuel.getItem().getRecipeRemainder();
		fuel.decrement(1);
		if (fuel.isEmpty()) {
			inv.setStack(fuelSlot, ItemStack.EMPTY);
		}
		if (remainder != null && remainder != Items.AIR) {
			inv.addStack(new ItemStack(remainder, 1));
		}
		inv.markDirty();
		fuelBudget[0] = Math.max(0, fuelBudget[0] + burnTicks - cost);
		return true;
	}

	private static <T extends Recipe<?>> List<T> unwrapRecipes(List<RecipeEntry<T>> entries) {
		if (entries == null || entries.isEmpty()) {
			return Collections.emptyList();
		}
		List<T> result = new ArrayList<>(entries.size());
		for (RecipeEntry<T> entry : entries) {
			if (entry != null && entry.value() != null) {
				result.add(entry.value());
			}
		}
		return result;
	}

	private static void playFeedback(MinionEntity minion, ServerWorld world, RecipeKind kind) {
		try {
			BlockPos pos = minion.getBlockPos();
			switch (kind) {
				case STONECUTTING -> {
					BlockPos cutter = MinionBlockTransformHelper.findNearbyToolBlock(world, pos, 16, Blocks.STONECUTTER);
					MinionToolCraftingHelper.playStonecutterFeedback(minion, world, cutter);
				}
				case SMELTING, BLASTING, SMOKING -> {
					BlockPos furnace = MinionFurnaceWorkstationHelper.findNearbyFurnaceBlock(world, pos, minion.getOwnerUuid());
					MinionToolCraftingHelper.playSmeltingFeedback(minion, world, furnace);
				}
				case SMITHING -> {
					BlockPos smith = MinionBlockTransformHelper.findNearbyToolBlock(world, pos, 16, Blocks.SMITHING_TABLE);
					BlockPos soundPos = smith != null ? smith : pos;
					world.playSound(null, soundPos, SoundEvents.BLOCK_SMITHING_TABLE_USE, SoundCategory.BLOCKS, 0.85F, 1.0F);
				}
				case CRAFTING -> {
					BlockPos table = MinionBlockTransformHelper.findNearbyToolBlock(world, pos, 16, Blocks.CRAFTING_TABLE);
					MinionToolCraftingHelper.playCraftingFeedback(minion, world, table);
				}
			}
		} catch (Throwable ignored) {}
	}
}
