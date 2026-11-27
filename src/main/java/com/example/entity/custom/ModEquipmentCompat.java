package com.example.entity.custom;

import com.example.item.ModItems;
import com.example.item.custom.FrostGrenadeStickItem;
import com.example.item.custom.TntStickItem;
import net.minecraft.block.Blocks;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.AttributeModifierSlot;
import net.minecraft.component.type.AttributeModifiersComponent;
import net.minecraft.component.type.ToolComponent;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.item.ArmorItem;
import net.minecraft.item.AxeItem;
import net.minecraft.item.BowItem;
import net.minecraft.item.CrossbowItem;
import net.minecraft.item.Equipment;
import net.minecraft.item.HoeItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.MaceItem;
import net.minecraft.item.MiningToolItem;
import net.minecraft.item.PickaxeItem;
import net.minecraft.item.RangedWeaponItem;
import net.minecraft.item.ShearsItem;
import net.minecraft.item.ShieldItem;
import net.minecraft.item.ShovelItem;
import net.minecraft.item.SwordItem;
import net.minecraft.item.ToolItem;
import net.minecraft.item.TridentItem;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.util.Identifier;
import net.minecraft.util.UseAction;

/**
 * Tag- and component-aware equipment classifier for cross-mod compatibility.
 * Recognizes modded weapons, tools, shields, and wearable armor that do not extend
 * vanilla item subclasses (e.g. custom drills, paxels, hammers, greatswords, modded shields)
 * via Minecraft 1.21 data components ({@link DataComponentTypes#TOOL},
 * {@link DataComponentTypes#ATTRIBUTE_MODIFIERS}), {@link UseAction#BLOCK}, {@link Equipment},
 * vanilla {@link ItemTags}, and Fabric conventional {@code c:} tags.
 */
public final class ModEquipmentCompat {

	// Common Fabric conventional item tags (c:*) used across 1.21 mods
	public static final TagKey<Item> C_MELEE_WEAPON = TagKey.of(RegistryKeys.ITEM, Identifier.of("c", "tools/melee_weapon"));
	public static final TagKey<Item> C_MELEE_WEAPONS = TagKey.of(RegistryKeys.ITEM, Identifier.of("c", "tools/melee_weapons"));
	public static final TagKey<Item> C_WEAPONS_MELEE = TagKey.of(RegistryKeys.ITEM, Identifier.of("c", "weapons/melee"));
	public static final TagKey<Item> C_SWORDS = TagKey.of(RegistryKeys.ITEM, Identifier.of("c", "swords"));
	public static final TagKey<Item> C_AXES = TagKey.of(RegistryKeys.ITEM, Identifier.of("c", "axes"));

	public static final TagKey<Item> C_RANGED_WEAPON = TagKey.of(RegistryKeys.ITEM, Identifier.of("c", "tools/ranged_weapon"));
	public static final TagKey<Item> C_RANGED_WEAPONS = TagKey.of(RegistryKeys.ITEM, Identifier.of("c", "tools/ranged_weapons"));
	public static final TagKey<Item> C_BOW = TagKey.of(RegistryKeys.ITEM, Identifier.of("c", "tools/bow"));
	public static final TagKey<Item> C_CROSSBOW = TagKey.of(RegistryKeys.ITEM, Identifier.of("c", "tools/crossbow"));

	public static final TagKey<Item> C_SHIELD = TagKey.of(RegistryKeys.ITEM, Identifier.of("c", "tools/shield"));
	public static final TagKey<Item> C_SHIELDS = TagKey.of(RegistryKeys.ITEM, Identifier.of("c", "shields"));
	public static final TagKey<Item> C_TOOLS_SHIELDS = TagKey.of(RegistryKeys.ITEM, Identifier.of("c", "tools/shields"));

	public static final TagKey<Item> C_MINING_TOOL = TagKey.of(RegistryKeys.ITEM, Identifier.of("c", "tools/mining_tool"));
	public static final TagKey<Item> C_PICKAXE = TagKey.of(RegistryKeys.ITEM, Identifier.of("c", "tools/pickaxe"));
	public static final TagKey<Item> C_AXE = TagKey.of(RegistryKeys.ITEM, Identifier.of("c", "tools/axe"));
	public static final TagKey<Item> C_SHOVEL = TagKey.of(RegistryKeys.ITEM, Identifier.of("c", "tools/shovel"));
	public static final TagKey<Item> C_HOE = TagKey.of(RegistryKeys.ITEM, Identifier.of("c", "tools/hoe"));
	public static final TagKey<Item> C_SHEAR = TagKey.of(RegistryKeys.ITEM, Identifier.of("c", "tools/shear"));
	public static final TagKey<Item> C_SHEARS = TagKey.of(RegistryKeys.ITEM, Identifier.of("c", "tools/shears"));

	private ModEquipmentCompat() {}

	private static boolean isInTag(ItemStack stack, TagKey<Item> tag) {
		if (stack == null || stack.isEmpty() || tag == null) {
			return false;
		}
		try {
			return stack.isIn(tag);
		} catch (Throwable ignored) {
			return false;
		}
	}

	private static boolean isModInternalUtility(ItemStack stack) {
		Item item = stack.getItem();
		return item == ModItems.COMMAND_SCEPTER
			|| item instanceof FrostGrenadeStickItem
			|| item instanceof TntStickItem;
	}

	/**
	 * Returns true if the stack is a modded or vanilla mining/work tool (pickaxes, axes, shovels,
	 * hoes, drills, paxels, hammers, etc.), excluding pure swords.
	 */
	public static boolean isMiningTool(ItemStack stack) {
		if (stack == null || stack.isEmpty() || isModInternalUtility(stack)) {
			return false;
		}
		Item item = stack.getItem();
		if (item instanceof SwordItem || isInTag(stack, ItemTags.SWORDS) || isInTag(stack, C_SWORDS)) {
			return false;
		}
		if (item instanceof MiningToolItem) {
			return true;
		}
		if (isInTag(stack, ItemTags.PICKAXES)
			|| isInTag(stack, ItemTags.AXES)
			|| isInTag(stack, ItemTags.SHOVELS)
			|| isInTag(stack, ItemTags.HOES)
			|| isInTag(stack, ItemTags.MINING_ENCHANTABLE)
			|| isInTag(stack, C_MINING_TOOL)
			|| isInTag(stack, C_PICKAXE)
			|| isInTag(stack, C_AXE)
			|| isInTag(stack, C_SHOVEL)
			|| isInTag(stack, C_HOE)) {
			return true;
		}

		// Minecraft 1.21 ToolComponent check (catches modded drills, paxels, hammers, etc.)
		ToolComponent tool = stack.get(DataComponentTypes.TOOL);
		if (tool != null) {
			try {
				if (tool.isCorrectForDrops(Blocks.STONE.getDefaultState())
					|| tool.getSpeed(Blocks.STONE.getDefaultState()) > 1.0F
					|| tool.getSpeed(Blocks.DIRT.getDefaultState()) > 1.0F
					|| tool.getSpeed(Blocks.OAK_LOG.getDefaultState()) > 1.0F) {
					return true;
				}
			} catch (Throwable ignored) {}
		}
		return false;
	}

	/**
	 * Returns true if the stack is a non-axe pure mining/farming tool (pickaxe, shovel, hoe)
	 * so component-based melee weapon checks do not misclassify utility tools as frontline weapons.
	 */
	private static boolean isPureUtilityMiningTool(ItemStack stack) {
		Item item = stack.getItem();
		if (item instanceof PickaxeItem || item instanceof ShovelItem || item instanceof HoeItem) {
			return true;
		}
		if (isInTag(stack, ItemTags.PICKAXES)
			|| isInTag(stack, ItemTags.SHOVELS)
			|| isInTag(stack, ItemTags.HOES)
			|| isInTag(stack, C_PICKAXE)
			|| isInTag(stack, C_SHOVEL)
			|| isInTag(stack, C_HOE)) {
			return true;
		}
		return false;
	}

	/**
	 * Returns true if the stack is recognized as a modded melee weapon via tags or positive
	 * {@link EntityAttributes#GENERIC_ATTACK_DAMAGE} attribute modifiers.
	 */
	public static boolean isModdedMeleeWeapon(ItemStack stack) {
		if (stack == null || stack.isEmpty() || isModInternalUtility(stack)) {
			return false;
		}
		Item item = stack.getItem();
		if (item instanceof BowItem || item instanceof CrossbowItem || item instanceof RangedWeaponItem || item instanceof ShieldItem) {
			return false;
		}
		if (isInTag(stack, ItemTags.SWORDS)
			|| isInTag(stack, ItemTags.AXES)
			|| isInTag(stack, ItemTags.WEAPON_ENCHANTABLE)
			|| isInTag(stack, ItemTags.SHARP_WEAPON_ENCHANTABLE)
			|| isInTag(stack, C_MELEE_WEAPON)
			|| isInTag(stack, C_MELEE_WEAPONS)
			|| isInTag(stack, C_WEAPONS_MELEE)
			|| isInTag(stack, C_SWORDS)
			|| isInTag(stack, C_AXES)) {
			return true;
		}

		// Do not treat pure pickaxes/shovels/hoes/drills as combat-only melee weapons unless weapon-tagged
		if (isPureUtilityMiningTool(stack) || isMiningTool(stack)) {
			return false;
		}

		return hasPositiveAttackDamageModifier(stack);
	}

	/**
	 * Returns true if the stack carries a positive {@link EntityAttributes#GENERIC_ATTACK_DAMAGE}
	 * modifier for mainhand/any slot in its {@link DataComponentTypes#ATTRIBUTE_MODIFIERS} component.
	 */
	public static boolean hasPositiveAttackDamageModifier(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return false;
		}
		try {
			AttributeModifiersComponent modifiers = stack.get(DataComponentTypes.ATTRIBUTE_MODIFIERS);
			if (modifiers == null || modifiers.modifiers().isEmpty()) {
				return false;
			}
			for (AttributeModifiersComponent.Entry entry : modifiers.modifiers()) {
				if (entry == null || entry.attribute() == null || entry.modifier() == null) {
					continue;
				}
				AttributeModifierSlot slot = entry.slot();
				if (slot != AttributeModifierSlot.MAINHAND && slot != AttributeModifierSlot.ANY && slot != AttributeModifierSlot.HAND) {
					continue;
				}
				if (entry.attribute().equals(EntityAttributes.GENERIC_ATTACK_DAMAGE) && entry.modifier().value() > 0.0D) {
					return true;
				}
			}
		} catch (Throwable ignored) {}
		return false;
	}

	/**
	 * Returns true if the stack is recognized as a modded ranged weapon via tags.
	 */
	public static boolean isModdedRangedWeapon(ItemStack stack) {
		if (stack == null || stack.isEmpty() || isModInternalUtility(stack)) {
			return false;
		}
		return isInTag(stack, ItemTags.BOW_ENCHANTABLE)
			|| isInTag(stack, ItemTags.CROSSBOW_ENCHANTABLE)
			|| isInTag(stack, ItemTags.TRIDENT_ENCHANTABLE)
			|| isInTag(stack, C_RANGED_WEAPON)
			|| isInTag(stack, C_RANGED_WEAPONS)
			|| isInTag(stack, C_BOW)
			|| isInTag(stack, C_CROSSBOW);
	}

	/**
	 * Returns true if the stack is a modded shield via {@link UseAction#BLOCK} or conventional shield tags.
	 */
	public static boolean isModdedShield(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return false;
		}
		if (stack.getItem() instanceof ShieldItem) {
			return true;
		}
		try {
			if (stack.getUseAction() == UseAction.BLOCK) {
				return true;
			}
		} catch (Throwable ignored) {}
		return isInTag(stack, C_SHIELD) || isInTag(stack, C_SHIELDS) || isInTag(stack, C_TOOLS_SHIELDS);
	}

	/**
	 * Returns true if the stack is wearable armor or equipment (vanilla {@link ArmorItem} or any modded {@link Equipment}).
	 */
	public static boolean isWearableEquipment(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return false;
		}
		if (stack.getItem() instanceof ArmorItem) {
			return true;
		}
		try {
			return Equipment.fromStack(stack) != null;
		} catch (Throwable ignored) {
			return false;
		}
	}

	/**
	 * Returns true if the stack represents any modded or vanilla weapon, tool, shield, or armor
	 * that should be protected from creative discard or mining/hygiene offload.
	 */
	public static boolean isProtectedGear(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return false;
		}
		Item item = stack.getItem();
		if (item instanceof ToolItem
			|| item instanceof ArmorItem
			|| item instanceof SwordItem
			|| item instanceof AxeItem
			|| item instanceof PickaxeItem
			|| item instanceof ShovelItem
			|| item instanceof HoeItem
			|| item instanceof ShearsItem
			|| item instanceof MaceItem
			|| item instanceof TridentItem
			|| item instanceof RangedWeaponItem
			|| item instanceof ShieldItem) {
			return true;
		}
		return isWearableEquipment(stack)
			|| isMiningTool(stack)
			|| isModdedMeleeWeapon(stack)
			|| isModdedRangedWeapon(stack)
			|| isModdedShield(stack);
	}

	/**
	 * Checks whether {@code stack} satisfies a requested vanilla tool class, supporting both
	 * direct subclasses and modded equivalents via tags or {@link DataComponentTypes#TOOL}.
	 */
	public static boolean matchesToolClass(ItemStack stack, Class<?> toolClass) {
		if (stack == null || stack.isEmpty() || toolClass == null) {
			return false;
		}
		if (toolClass.isInstance(stack.getItem())) {
			return true;
		}
		if (stack.getItem() instanceof SwordItem || isInTag(stack, ItemTags.SWORDS)) {
			return false;
		}

		ToolComponent tool = stack.get(DataComponentTypes.TOOL);
		if (toolClass == PickaxeItem.class) {
			if (isInTag(stack, ItemTags.PICKAXES) || isInTag(stack, C_PICKAXE)) return true;
			return tool != null && (safeCorrectForDrops(tool, Blocks.STONE.getDefaultState()) || safeSpeed(tool, Blocks.STONE.getDefaultState()) > 1.0F);
		}
		if (toolClass == AxeItem.class) {
			if (isInTag(stack, ItemTags.AXES) || isInTag(stack, C_AXE) || isInTag(stack, C_AXES)) return true;
			return tool != null && safeSpeed(tool, Blocks.OAK_LOG.getDefaultState()) > 1.0F;
		}
		if (toolClass == ShovelItem.class) {
			if (isInTag(stack, ItemTags.SHOVELS) || isInTag(stack, C_SHOVEL)) return true;
			return tool != null && safeSpeed(tool, Blocks.DIRT.getDefaultState()) > 1.0F;
		}
		if (toolClass == HoeItem.class) {
			if (isInTag(stack, ItemTags.HOES) || isInTag(stack, C_HOE)) return true;
			return tool != null && safeSpeed(tool, Blocks.HAY_BLOCK.getDefaultState()) > 1.0F;
		}
		if (toolClass == ShearsItem.class) {
			if (isInTag(stack, C_SHEAR) || isInTag(stack, C_SHEARS)) return true;
			return tool != null && safeSpeed(tool, Blocks.WHITE_WOOL.getDefaultState()) > 1.0F;
		}
		return false;
	}

	private static boolean safeCorrectForDrops(ToolComponent tool, net.minecraft.block.BlockState state) {
		try {
			return tool.isCorrectForDrops(state);
		} catch (Throwable ignored) {
			return false;
		}
	}

	private static float safeSpeed(ToolComponent tool, net.minecraft.block.BlockState state) {
		try {
			return tool.getSpeed(state);
		} catch (Throwable ignored) {
			return 1.0F;
		}
	}
}
