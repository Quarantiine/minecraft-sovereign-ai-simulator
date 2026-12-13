package com.example.mixin;

import net.minecraft.recipe.Ingredient;
import net.minecraft.recipe.SmithingTransformRecipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes {@link SmithingTransformRecipe}'s template, base, and addition ingredients so
 * builder minions can resolve smithing recipes and scavenge their inputs without scanning registries.
 */
@Mixin(SmithingTransformRecipe.class)
public interface SmithingTransformRecipeAccessor {

	@Accessor("template")
	Ingredient getSovereignTemplate();

	@Accessor("base")
	Ingredient getSovereignBase();

	@Accessor("addition")
	Ingredient getSovereignAddition();
}
