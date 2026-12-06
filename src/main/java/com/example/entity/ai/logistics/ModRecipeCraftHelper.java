package com.example.entity.ai.logistics;

import com.example.construction.ConstructionSession;
import com.example.entity.custom.MinionEntity;
import com.example.item.ModItems;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.recipe.CraftingRecipe;
import net.minecraft.recipe.Ingredient;
import net.minecraft.recipe.Recipe;
import net.minecraft.recipe.RecipeEntry;
import net.minecraft.recipe.RecipeManager;
import net.minecraft.recipe.RecipeType;
import net.minecraft.recipe.SmeltingRecipe;
import net.minecraft.recipe.StonecuttingRecipe;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;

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

	private static final Map<RecipeManager, RecipeIndex> RECIPE_INDEX_CACHE =
		Collections.synchronizedMap(new WeakHashMap<>());

	public enum RecipeKind {
		CRAFTING,
		STONECUTTING,
		SMELTING
	}

	/**
	 * Output-indexed snapshot of a {@link RecipeManager}'s crafting, stonecutting, and smelting recipes.
	 */
	public static final class RecipeIndex {
		private final Map<Item, List<CraftingRecipe>> craftingByOutput;
		private final Map<Item, List<StonecuttingRecipe>> stonecuttingByOutput;
		private final Map<Item, List<SmeltingRecipe>> smeltingByOutput;

		private RecipeIndex(
			Map<Item, List<CraftingRecipe>> craftingByOutput,
			Map<Item, List<StonecuttingRecipe>> stonecuttingByOutput,
			Map<Item, List<SmeltingRecipe>> smeltingByOutput
		) {
			this.craftingByOutput = craftingByOutput;
			this.stonecuttingByOutput = stonecuttingByOutput;
			this.smeltingByOutput = smeltingByOutput;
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

		public static RecipeIndex build(
			List<CraftingRecipe> crafting,
			List<StonecuttingRecipe> stonecutting,
			List<SmeltingRecipe> smelting,
			RegistryWrapper.WrapperLookup registryLookup
		) {
			return new RecipeIndex(
				indexByOutput(crafting, registryLookup),
				indexByOutput(stonecutting, registryLookup),
				indexByOutput(smelting, registryLookup)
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
				if (recipe == null || recipe.isIgnoredInRecipeBook()) {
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

	private static RecipeIndex getOrBuildIndex(RecipeManager recipeManager, RegistryWrapper.WrapperLookup registryLookup) {
		RecipeIndex cached = RECIPE_INDEX_CACHE.get(recipeManager);
		if (cached != null) {
			return cached;
		}
		RecipeIndex built = RecipeIndex.build(
			unwrapRecipes(recipeManager.listAllOfType(RecipeType.CRAFTING)),
			unwrapRecipes(recipeManager.listAllOfType(RecipeType.STONECUTTING)),
			unwrapRecipes(recipeManager.listAllOfType(RecipeType.SMELTING)),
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

		RecipeKind craftedKind = tryCraftRecursive(
			minion.getInventory(),
			index,
			registryLookup,
			targetItem,
			0,
			new HashSet<>()
		);
		if (craftedKind != null) {
			playFeedback(minion, world, craftedKind);
			return true;
		}
		return false;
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
		if (inv == null || targetItem == null || targetItem == Items.AIR) {
			return false;
		}
		RecipeIndex index = RecipeIndex.build(
			craftingRecipes != null ? craftingRecipes : Collections.emptyList(),
			stonecuttingRecipes != null ? stonecuttingRecipes : Collections.emptyList(),
			smeltingRecipes != null ? smeltingRecipes : Collections.emptyList(),
			registryLookup
		);
		return tryCraftRecursive(inv, index, registryLookup, targetItem, 0, new HashSet<>()) != null;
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
		if (targetItem == null || targetItem == Items.AIR) {
			return Collections.emptyList();
		}
		RecipeIndex index = RecipeIndex.build(craftingRecipes, stonecuttingRecipes, smeltingRecipes, registryLookup);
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
		boolean sawSmelting = false;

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
			if (smeltList != null && !smeltList.isEmpty()) {
				sawSmelting = true;
			}
			collectFromRecipeList(smeltList, current, hop);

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

		if (sawSmelting && candidates.size() < MAX_SCAVENGE_INGREDIENTS) {
			Item[] fuels = { Items.COAL, Items.CHARCOAL, Items.STICK, Items.OAK_PLANKS, Items.OAK_LOG };
			for (Item fuel : fuels) {
				if (candidates.size() >= MAX_SCAVENGE_INGREDIENTS) break;
				if (fuel != targetItem) {
					candidates.add(fuel);
				}
			}
		}
		return new ArrayList<>(candidates);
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
			for (Ingredient ing : recipe.getIngredients()) {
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
		Set<Item> visited
	) {
		if (depth >= MAX_CRAFT_DEPTH || !visited.add(targetItem)) {
			return null;
		}
		try {
			// Pass 1: Direct single-step craft (Stonecutting -> Crafting -> Smelting)
			RecipeKind direct = tryDirectCraft(inv, index, registryLookup, targetItem);
			if (direct != null) {
				return direct;
			}

			// Pass 2: Multi-step & quantity-aware transactional crafting across recipe types
			if (depth + 1 < MAX_CRAFT_DEPTH) {
				for (StonecuttingRecipe r : index.getStonecutting(targetItem)) {
					if (tryCraftRecipeWithSubSteps(inv, index, registryLookup, r, false, depth, visited)) {
						return RecipeKind.STONECUTTING;
					}
				}
				for (CraftingRecipe r : index.getCrafting(targetItem)) {
					if (tryCraftRecipeWithSubSteps(inv, index, registryLookup, r, false, depth, visited)) {
						return RecipeKind.CRAFTING;
					}
				}
				for (SmeltingRecipe r : index.getSmelting(targetItem)) {
					if (tryCraftRecipeWithSubSteps(inv, index, registryLookup, r, true, depth, visited)) {
						return RecipeKind.SMELTING;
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
		Set<Item> visited
	) {
		List<Ingredient> rawIngredients = recipe.getIngredients();
		if (rawIngredients == null || rawIngredients.isEmpty()) return false;
		List<Ingredient> required = new ArrayList<>();
		for (Ingredient ing : rawIngredients) {
			if (ing != null && !ing.isEmpty()) {
				required.add(ing);
			}
		}
		if (required.isEmpty()) return false;

		List<ItemStack> snapshot = snapshotInventory(inv);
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
					if (tryCraftRecursive(inv, index, registryLookup, matchItem, depth + 1, visited) != null) {
						// Sync new items added to inv into simulatedCounts
						int newTotal = countItemExact(inv, matchItem);
						int oldTotal = countItemExact(snapshot, matchItem);
						if (newTotal > beforeTotal || newTotal > 0) {
							resyncSimulatedCounts(inv, snapshot, simulatedCounts);
							int afterSlot = findSimulatedSlot(inv, simulatedCounts, ing);
							if (afterSlot != -1) {
								simulatedCounts[afterSlot]--;
								snapshot = snapshotInventory(inv);
								craftedOne = true;
								break;
							}
						}
					}
				}
			}
			if (!craftedOne) {
				restoreInventory(inv, snapshot);
				return false;
			}
		}

		if (requiresFuel && findFuelSlot(inv, simulatedCounts) == -1) {
			Item[] craftableFuels = { Items.CHARCOAL, Items.STICK, Items.OAK_PLANKS };
			boolean craftedFuel = false;
			for (Item fuelItem : craftableFuels) {
				if (visited.contains(fuelItem)) continue;
				if (tryCraftRecursive(inv, index, registryLookup, fuelItem, depth + 1, visited) != null) {
					resyncSimulatedCounts(inv, snapshot, simulatedCounts);
					if (findFuelSlot(inv, simulatedCounts) != -1) {
						craftedFuel = true;
						break;
					}
				}
			}
			if (!craftedFuel) {
				restoreInventory(inv, snapshot);
				return false;
			}
		}

		if (executeRecipe(inv, recipe, registryLookup, requiresFuel)) {
			return true;
		}
		restoreInventory(inv, snapshot);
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

	private static int countItemExact(List<ItemStack> snapshot, Item item) {
		int sum = 0;
		for (ItemStack s : snapshot) {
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
		Item targetItem
	) {
		// 1. Stonecutting (typically cheapest 1:1 / 1:2 material ratio for modded stone/brick derivatives)
		for (StonecuttingRecipe recipe : index.getStonecutting(targetItem)) {
			if (executeRecipe(inv, recipe, registryLookup, false)) {
				return RecipeKind.STONECUTTING;
			}
		}

		// 2. Crafting Table (shaped & shapeless)
		for (CraftingRecipe recipe : index.getCrafting(targetItem)) {
			if (executeRecipe(inv, recipe, registryLookup, false)) {
				return RecipeKind.CRAFTING;
			}
		}

		// 3. Furnace Smelting (requires 1 fuel item)
		for (SmeltingRecipe recipe : index.getSmelting(targetItem)) {
			if (executeRecipe(inv, recipe, registryLookup, true)) {
				return RecipeKind.SMELTING;
			}
		}

		return null;
	}

	private static boolean executeRecipe(
		SimpleInventory inv,
		Recipe<?> recipe,
		RegistryWrapper.WrapperLookup registryLookup,
		boolean requiresFuel
	) {
		List<Ingredient> rawIngredients = recipe.getIngredients();
		if (rawIngredients == null || rawIngredients.isEmpty()) {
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

		int fuelSlot = -1;
		if (requiresFuel) {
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

		if (fuelSlot != -1) {
			ItemStack fuel = inv.getStack(fuelSlot);
			fuel.decrement(1);
			if (fuel.isEmpty()) {
				inv.setStack(fuelSlot, ItemStack.EMPTY);
			}
		}

		inv.addStack(output.copy());
		for (ItemStack rem : remainders) {
			inv.addStack(rem);
		}
		inv.markDirty();
		return true;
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

	private static int findFuelSlot(SimpleInventory inv, int[] simulatedCounts) {
		// Prefer coal/charcoal first, then planks/logs
		for (int i = 0; i < inv.size(); i++) {
			if (simulatedCounts[i] <= 0) continue;
			ItemStack s = inv.getStack(i);
			if (s.isOf(Items.COAL) || s.isOf(Items.CHARCOAL)) {
				return i;
			}
		}
		for (int i = 0; i < inv.size(); i++) {
			if (simulatedCounts[i] <= 0) continue;
			ItemStack s = inv.getStack(i);
			try {
				if (s.isIn(ItemTags.PLANKS) || s.isIn(ItemTags.LOGS)) {
					return i;
				}
			} catch (Throwable ignored) {}
		}
		return -1;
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
			switch (kind) {
				case STONECUTTING -> world.playSound(null, minion.getBlockPos(), SoundEvents.UI_STONECUTTER_TAKE_RESULT, SoundCategory.BLOCKS, 0.8F, 1.0F);
				case SMELTING -> world.playSound(null, minion.getBlockPos(), SoundEvents.BLOCK_FURNACE_FIRE_CRACKLE, SoundCategory.BLOCKS, 0.8F, 1.0F);
				case CRAFTING -> world.playSound(null, minion.getBlockPos(), SoundEvents.BLOCK_WOOD_PLACE, SoundCategory.BLOCKS, 0.7F, 1.2F);
			}
		} catch (Throwable ignored) {}
	}
}
