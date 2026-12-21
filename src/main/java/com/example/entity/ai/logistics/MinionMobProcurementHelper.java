package com.example.entity.ai.logistics;

import com.example.construction.ConstructionSession;
import com.example.entity.custom.MinionEntity;
import com.example.entity.custom.MinionRole;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.mob.AbstractSkeletonEntity;
import net.minecraft.entity.mob.BlazeEntity;
import net.minecraft.entity.mob.CaveSpiderEntity;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.EndermanEntity;
import net.minecraft.entity.mob.GhastEntity;
import net.minecraft.entity.mob.GuardianEntity;
import net.minecraft.entity.mob.HoglinEntity;
import net.minecraft.entity.mob.MagmaCubeEntity;
import net.minecraft.entity.mob.PhantomEntity;
import net.minecraft.entity.mob.ShulkerEntity;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.entity.mob.SpiderEntity;
import net.minecraft.entity.mob.WitchEntity;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.entity.passive.AbstractHorseEntity;
import net.minecraft.entity.passive.AllayEntity;
import net.minecraft.entity.passive.ChickenEntity;
import net.minecraft.entity.passive.CowEntity;
import net.minecraft.entity.passive.GlowSquidEntity;
import net.minecraft.entity.passive.IronGolemEntity;
import net.minecraft.entity.passive.MerchantEntity;
import net.minecraft.entity.passive.MooshroomEntity;
import net.minecraft.entity.passive.ParrotEntity;
import net.minecraft.entity.passive.RabbitEntity;
import net.minecraft.entity.passive.SheepEntity;
import net.minecraft.entity.passive.SnowGolemEntity;
import net.minecraft.entity.passive.SquidEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.Box;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Manages warrior hunting commissions, mob-drop procurement, material synthesis,
 * and workstation/utility crafting.
 */
public final class MinionMobProcurementHelper {

	private MinionMobProcurementHelper() {}

	/**
	 * Checks if an item can be procured from mob drops or synthesized from mob drops.
	 */
	public static boolean isMobProcurementResource(Item item) {
		if (item == null) return false;
		return isWoolResource(item)
			|| item == Items.STRING
			|| item == Items.SPIDER_EYE
			|| item == Items.FERMENTED_SPIDER_EYE
			|| item == Items.COBWEB
			|| item == Items.BONE
			|| item == Items.BONE_MEAL
			|| item == Items.BONE_BLOCK
			|| item == Items.ARROW
			|| item == Items.SLIME_BALL
			|| item == Items.SLIME_BLOCK
			|| item == Items.STICKY_PISTON
			|| item == Items.MAGMA_CREAM
			|| item == Items.MAGMA_BLOCK
			|| item == Items.LEATHER
			|| item == Items.ITEM_FRAME
			|| item == Items.GLOW_ITEM_FRAME
			|| item == Items.INK_SAC
			|| item == Items.GLOW_INK_SAC
			|| item == Items.FEATHER
			|| item == Items.BLAZE_ROD
			|| item == Items.BLAZE_POWDER
			|| item == Items.ENDER_PEARL
			|| item == Items.ENDER_EYE
			|| item == Items.GUNPOWDER
			|| item == Items.ROTTEN_FLESH
			|| item == Items.PRISMARINE_SHARD
			|| item == Items.PRISMARINE_CRYSTALS
			|| item == Items.PRISMARINE
			|| item == Items.PRISMARINE_BRICKS
			|| item == Items.DARK_PRISMARINE
			|| item == Items.SEA_LANTERN
			|| item == Items.RABBIT_HIDE
			|| item == Items.RABBIT_FOOT
			|| item == Items.PHANTOM_MEMBRANE
			|| item == Items.SHULKER_SHELL
			|| item == Items.SHULKER_BOX;
	}

	/**
	 * Checks if the specified item is any colored wool block.
	 */
	public static boolean isWoolResource(Item item) {
		if (item == null) return false;
		return item == Items.WHITE_WOOL || item == Items.ORANGE_WOOL || item == Items.MAGENTA_WOOL
			|| item == Items.LIGHT_BLUE_WOOL || item == Items.YELLOW_WOOL || item == Items.LIME_WOOL
			|| item == Items.PINK_WOOL || item == Items.GRAY_WOOL || item == Items.LIGHT_GRAY_WOOL
			|| item == Items.CYAN_WOOL || item == Items.PURPLE_WOOL || item == Items.BLUE_WOOL
			|| item == Items.BROWN_WOOL || item == Items.GREEN_WOOL || item == Items.RED_WOOL
			|| item == Items.BLACK_WOOL || item.getDefaultStack().isIn(ItemTags.WOOL);
	}

	/**
	 * Verifies whether a given living entity is a valid mob source for the requested item.
	 */
	public static boolean isTargetMobForResource(LivingEntity entity, Item requiredItem) {
		if (entity == null || requiredItem == null) return false;

		// Wool items: Sheep or Spiders (via string synthesis)
		if (isWoolResource(requiredItem)) {
			return entity instanceof SheepEntity || entity instanceof SpiderEntity || entity instanceof CaveSpiderEntity;
		}
		// String & Spider Eye
		if (requiredItem == Items.STRING || requiredItem == Items.SPIDER_EYE || requiredItem == Items.FERMENTED_SPIDER_EYE || requiredItem == Items.COBWEB) {
			return entity instanceof SpiderEntity || entity instanceof CaveSpiderEntity;
		}
		// Bones, Bone Meal, Bone Block, Arrows
		if (requiredItem == Items.BONE || requiredItem == Items.BONE_MEAL || requiredItem == Items.BONE_BLOCK || requiredItem == Items.ARROW) {
			return entity instanceof AbstractSkeletonEntity;
		}
		// Slime ball, Slime block, Sticky piston
		if (requiredItem == Items.SLIME_BALL || requiredItem == Items.SLIME_BLOCK || requiredItem == Items.STICKY_PISTON) {
			return entity instanceof SlimeEntity;
		}
		// Magma cream, Magma block
		if (requiredItem == Items.MAGMA_CREAM || requiredItem == Items.MAGMA_BLOCK) {
			return entity instanceof MagmaCubeEntity;
		}
		// Leather & Item Frame
		if (requiredItem == Items.LEATHER || requiredItem == Items.ITEM_FRAME || requiredItem == Items.BEEF
			|| requiredItem == Items.LEATHER_HELMET || requiredItem == Items.LEATHER_CHESTPLATE
			|| requiredItem == Items.LEATHER_LEGGINGS || requiredItem == Items.LEATHER_BOOTS) {
			return entity instanceof CowEntity || entity instanceof MooshroomEntity || entity instanceof HoglinEntity
				|| (entity instanceof AbstractHorseEntity horse && !horse.isTame());
		}
		// Ink & Glow Ink
		if (requiredItem == Items.INK_SAC || requiredItem == Items.BLACK_DYE) {
			return entity instanceof SquidEntity;
		}
		if (requiredItem == Items.GLOW_INK_SAC || requiredItem == Items.GLOW_ITEM_FRAME) {
			return entity instanceof GlowSquidEntity;
		}
		// Feathers & Chicken
		if (requiredItem == Items.FEATHER || requiredItem == Items.CHICKEN || requiredItem == Items.COOKED_CHICKEN) {
			return entity instanceof ChickenEntity || entity instanceof ParrotEntity;
		}
		// Blaze Rod & Powder
		if (requiredItem == Items.BLAZE_ROD || requiredItem == Items.BLAZE_POWDER) {
			return entity instanceof BlazeEntity;
		}
		// Ender Pearl & Eye
		if (requiredItem == Items.ENDER_PEARL || requiredItem == Items.ENDER_EYE) {
			return entity instanceof EndermanEntity;
		}
		// Gunpowder & TNT
		if (requiredItem == Items.GUNPOWDER || requiredItem == Items.TNT) {
			return entity instanceof CreeperEntity || entity instanceof GhastEntity || entity instanceof WitchEntity;
		}
		// Rotten Flesh
		if (requiredItem == Items.ROTTEN_FLESH) {
			return entity instanceof ZombieEntity;
		}
		// Prismarine
		if (requiredItem == Items.PRISMARINE_SHARD || requiredItem == Items.PRISMARINE_CRYSTALS
			|| requiredItem == Items.PRISMARINE || requiredItem == Items.PRISMARINE_BRICKS
			|| requiredItem == Items.DARK_PRISMARINE || requiredItem == Items.SEA_LANTERN) {
			return entity instanceof GuardianEntity;
		}
		// Rabbit
		if (requiredItem == Items.RABBIT_HIDE || requiredItem == Items.RABBIT_FOOT || requiredItem == Items.RABBIT) {
			return entity instanceof RabbitEntity;
		}
		// Phantom Membrane
		if (requiredItem == Items.PHANTOM_MEMBRANE) {
			return entity instanceof PhantomEntity;
		}
		// Shulker Shell
		if (requiredItem == Items.SHULKER_SHELL || requiredItem == Items.SHULKER_BOX) {
			return entity instanceof ShulkerEntity;
		}

		return false;
	}

	/**
	 * Validates whether an entity is a safe target for autonomous mob hunting contracts.
	 * Strictly protects player pets, named mobs, villagers, iron golems, allays, and allied minions.
	 */
	public static boolean isSafeHuntTarget(LivingEntity target, UUID ownerUuid) {
		if (target == null || !target.isAlive()) {
			return false;
		}
		// Never hunt players
		if (target instanceof PlayerEntity) {
			return false;
		}
		// Never hunt allied or player minions
		if (target instanceof MinionEntity) {
			return false;
		}
		// Never hunt named mobs (player pets / tagged entities)
		if (target.hasCustomName()) {
			return false;
		}
		// Never hunt tamed pets (wolves, cats, parrots)
		if (target instanceof TameableEntity tameable && tameable.isTamed()) {
			return false;
		}
		// Never hunt tamed horses / mounts
		if (target instanceof AbstractHorseEntity horse && horse.isTame()) {
			return false;
		}
		// Never hunt villagers or wandering traders
		if (target instanceof MerchantEntity) {
			return false;
		}
		// Never hunt village defenders (iron golems, snow golems)
		if (target instanceof IronGolemEntity || target instanceof SnowGolemEntity) {
			return false;
		}
		// Never hunt allays or armor stands
		if (target instanceof AllayEntity || target instanceof ArmorStandEntity) {
			return false;
		}

		return true;
	}

	/**
	 * Checks if sourceItem can be synthesized into targetItem.
	 */
	public static boolean isSynthesisSource(Item sourceItem, Item targetItem) {
		if (sourceItem == null || targetItem == null) return false;
		if (sourceItem == Items.BONE && (targetItem == Items.BONE_MEAL || targetItem == Items.BONE_BLOCK)) return true;
		if (sourceItem == Items.BONE_MEAL && targetItem == Items.BONE_BLOCK) return true;
		if (sourceItem == Items.STRING && (isWoolResource(targetItem) || targetItem == Items.COBWEB)) return true;
		if (sourceItem == Items.SLIME_BALL && (targetItem == Items.SLIME_BLOCK || targetItem == Items.STICKY_PISTON)) return true;
		if (sourceItem == Items.MAGMA_CREAM && targetItem == Items.MAGMA_BLOCK) return true;
		if (sourceItem == Items.BLAZE_ROD && (targetItem == Items.BLAZE_POWDER || targetItem == Items.ENDER_EYE)) return true;
		if (sourceItem == Items.BLAZE_POWDER && targetItem == Items.ENDER_EYE) return true;
		if (sourceItem == Items.ENDER_PEARL && targetItem == Items.ENDER_EYE) return true;
		if (sourceItem == Items.PRISMARINE_SHARD && (targetItem == Items.PRISMARINE || targetItem == Items.PRISMARINE_BRICKS || targetItem == Items.SEA_LANTERN)) return true;
		if (sourceItem == Items.PRISMARINE_CRYSTALS && targetItem == Items.SEA_LANTERN) return true;
		if (sourceItem == Items.RABBIT_HIDE && targetItem == Items.LEATHER) return true;
		return false;
	}

	/**
	 * Synthesizes refined construction materials from raw mob ingredients present in the inventory.
	 */
	public static boolean synthesizeMaterial(SimpleInventory inv, Item targetItem) {
		if (inv == null || targetItem == null) return false;

		// 1. Bone Meal: 1 Bone -> 3 Bone Meal
		if (targetItem == Items.BONE_MEAL) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.BONE) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.BONE, 1);
				inv.addStack(new ItemStack(Items.BONE_MEAL, 3));
				return true;
			}
		}

		// 2. Bone Block: 9 Bone Meal -> 1 Bone Block (or 3 Bones -> 9 Bone Meal -> 1 Bone Block)
		if (targetItem == Items.BONE_BLOCK) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.BONE_MEAL) < 9 && MinionInventoryStorageHelper.countItemInInventory(inv, Items.BONE) >= 3) {
				int bonesToConvert = Math.min(MinionInventoryStorageHelper.countItemInInventory(inv, Items.BONE), 3);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.BONE, bonesToConvert);
				inv.addStack(new ItemStack(Items.BONE_MEAL, bonesToConvert * 3));
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.BONE_MEAL) >= 9) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.BONE_MEAL, 9);
				inv.addStack(new ItemStack(Items.BONE_BLOCK, 1));
				return true;
			}
		}

		// 3. Wool: 4 String -> 1 Wool
		if (isWoolResource(targetItem)) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.STRING) >= 4) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STRING, 4);
				inv.addStack(new ItemStack(targetItem, 1));
				return true;
			}
		}

		// 4. Slime Block: 9 Slimeballs -> 1 Slime Block
		if (targetItem == Items.SLIME_BLOCK) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.SLIME_BALL) >= 9) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.SLIME_BALL, 9);
				inv.addStack(new ItemStack(Items.SLIME_BLOCK, 1));
				return true;
			}
		}

		// 5. Sticky Piston: 1 Piston + 1 Slimeball -> 1 Sticky Piston
		if (targetItem == Items.STICKY_PISTON) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.PISTON) >= 1 && MinionInventoryStorageHelper.countItemInInventory(inv, Items.SLIME_BALL) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.PISTON, 1);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.SLIME_BALL, 1);
				inv.addStack(new ItemStack(Items.STICKY_PISTON, 1));
				return true;
			}
		}

		// 6. Magma Block: 4 Magma Cream -> 1 Magma Block
		if (targetItem == Items.MAGMA_BLOCK) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.MAGMA_CREAM) >= 4) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.MAGMA_CREAM, 4);
				inv.addStack(new ItemStack(Items.MAGMA_BLOCK, 1));
				return true;
			}
		}

		// 7. Blaze Powder: 1 Blaze Rod -> 2 Blaze Powder
		if (targetItem == Items.BLAZE_POWDER) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.BLAZE_ROD) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.BLAZE_ROD, 1);
				inv.addStack(new ItemStack(Items.BLAZE_POWDER, 2));
				return true;
			}
		}

		// 8. Eye of Ender: 1 Ender Pearl + 1 Blaze Powder -> 1 Eye of Ender
		if (targetItem == Items.ENDER_EYE) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.BLAZE_POWDER) < 1 && MinionInventoryStorageHelper.countItemInInventory(inv, Items.BLAZE_ROD) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.BLAZE_ROD, 1);
				inv.addStack(new ItemStack(Items.BLAZE_POWDER, 2));
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.ENDER_PEARL) >= 1 && MinionInventoryStorageHelper.countItemInInventory(inv, Items.BLAZE_POWDER) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.ENDER_PEARL, 1);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.BLAZE_POWDER, 1);
				inv.addStack(new ItemStack(Items.ENDER_EYE, 1));
				return true;
			}
		}

		// 9. Prismarine: 4 Prismarine Shards -> 1 Prismarine
		if (targetItem == Items.PRISMARINE) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.PRISMARINE_SHARD) >= 4) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.PRISMARINE_SHARD, 4);
				inv.addStack(new ItemStack(Items.PRISMARINE, 1));
				return true;
			}
		}

		// 10. Prismarine Bricks: 9 Prismarine Shards -> 1 Prismarine Bricks
		if (targetItem == Items.PRISMARINE_BRICKS) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.PRISMARINE_SHARD) >= 9) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.PRISMARINE_SHARD, 9);
				inv.addStack(new ItemStack(Items.PRISMARINE_BRICKS, 1));
				return true;
			}
		}

		// 11. Sea Lantern: 4 Prismarine Shards + 5 Prismarine Crystals -> 1 Sea Lantern
		if (targetItem == Items.SEA_LANTERN) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.PRISMARINE_SHARD) >= 4 && MinionInventoryStorageHelper.countItemInInventory(inv, Items.PRISMARINE_CRYSTALS) >= 5) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.PRISMARINE_SHARD, 4);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.PRISMARINE_CRYSTALS, 5);
				inv.addStack(new ItemStack(Items.SEA_LANTERN, 1));
				return true;
			}
		}

		// 12. Leather: 4 Rabbit Hide -> 1 Leather
		if (targetItem == Items.LEATHER) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.RABBIT_HIDE) >= 4) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.RABBIT_HIDE, 4);
				inv.addStack(new ItemStack(Items.LEATHER, 1));
				return true;
			}
		}

		// 13. Cobweb: 9 String -> 1 Cobweb
		if (targetItem == Items.COBWEB) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.STRING) >= 9) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.STRING, 9);
				inv.addStack(new ItemStack(Items.COBWEB, 1));
				return true;
			}
		}

		return false;
	}

	/**
	 * Finds a nearby available Warrior thrall belonging to the same owner who can be commissioned.
	 */
	public static MinionEntity findNearbyAvailableWarrior(MinionEntity requester, ServerWorld world, double radius) {
		if (requester == null || world == null) return null;
		UUID ownerUuid = requester.getOwnerUuid();
		if (ownerUuid == null) return null;

		Box box = requester.getBoundingBox().expand(radius);
		List<MinionEntity> warriors = world.getEntitiesByClass(
			MinionEntity.class,
			box,
			m -> m != requester
				&& m.isAlive()
				&& ownerUuid.equals(m.getOwnerUuid())
				&& m.matchesRole(MinionRole.WARRIOR)
				&& !m.isSitting()
				&& !m.hasActiveProcurement()
				&& !m.hasAssaultTargets()
		);

		if (warriors.isEmpty()) return null;
		warriors.sort((a, b) -> Double.compare(a.squaredDistanceTo(requester), b.squaredDistanceTo(requester)));
		return warriors.get(0);
	}

	/**
	 * Finds the closest candidate mob within radius that satisfies safe hunt checks and matches the resource.
	 */
	public static LivingEntity findCandidateMobForProcurement(
		MinionEntity requester,
		ServerWorld world,
		Item requiredItem,
		double radius
	) {
		if (requester == null || world == null || requiredItem == null) return null;
		UUID ownerUuid = requester.getOwnerUuid();
		Box searchBox = requester.getBoundingBox().expand(radius);

		List<LivingEntity> candidates = world.getEntitiesByClass(
			LivingEntity.class,
			searchBox,
			entity -> isSafeHuntTarget(entity, ownerUuid) && isTargetMobForResource(entity, requiredItem)
		);

		if (candidates.isEmpty()) {
			return null;
		}

		candidates.sort((a, b) -> Double.compare(a.squaredDistanceTo(requester), b.squaredDistanceTo(requester)));
		return candidates.get(0);
	}

	/**
	 * Commissions an allied Warrior thrall on a tactical mob hunting procurement contract.
	 */
	public static boolean commissionWarriorHunt(
		MinionEntity builder,
		MinionEntity warrior,
		LivingEntity targetMob,
		Item requiredItem,
		ServerWorld world
	) {
		if (builder == null || warrior == null || targetMob == null || requiredItem == null || world == null) {
			return false;
		}

		warrior.setProcurementRequesterUuid(builder.getUuid());
		warrior.setProcurementItem(requiredItem);
		warrior.setProcurementTarget(targetMob);
		warrior.setTarget(targetMob);

		// Audio feedback: weaponsmith / chime feedback
		world.playSound(
			null,
			builder.getX(),
			builder.getY(),
			builder.getZ(),
			SoundEvents.ENTITY_VILLAGER_WORK_WEAPONSMITH,
			SoundCategory.NEUTRAL,
			1.0F,
			1.0F
		);

		// Visual sharing beam between builder and warrior
		MinionLogisticsHelper.spawnSharingBeam(world, builder.getEyePos(), warrior.getEyePos());

		// Target indicator particles
		world.spawnParticles(
			ParticleTypes.CRIT,
			targetMob.getX(),
			targetMob.getBodyY(0.5D),
			targetMob.getZ(),
			10,
			0.3D,
			0.3D,
			0.3D,
			0.1D
		);

		return true;
	}

	/**
	 * Attempts autonomous mob hunting: scans for candidate mobs and either commissions a nearby Warrior
	 * or falls back to solo hunting by the builder thrall.
	 */
	public static boolean tryAutonomousMobHunting(
		MinionEntity builder,
		ServerWorld world,
		Item requiredItem
	) {
		if (builder == null || world == null || requiredItem == null) {
			return false;
		}

		// 1. Check if we can synthesize from current inventory first
		if (synthesizeMaterial(builder.getInventory(), requiredItem)) {
			return true;
		}

		// 2. Scan for candidate mobs within 32 blocks
		LivingEntity targetMob = findCandidateMobForProcurement(builder, world, requiredItem, 32.0D);
		if (targetMob == null) {
			return false;
		}

		// 3. Find nearby available Warrior thrall
		MinionEntity warrior = findNearbyAvailableWarrior(builder, world, 32.0D);
		if (warrior != null) {
			return commissionWarriorHunt(builder, warrior, targetMob, requiredItem, world);
		} else {
			// Builder minions do not fight. Mob procurement requires an available Warrior thrall.
			return false;
		}
	}

	/**
	 * Processes mob hunting drops upon target slay, synthesizing the required item and delivering it to the requester.
	 */
	public static void processMobHuntingDrops(MinionEntity warrior, LivingEntity slainTarget, ServerWorld world) {
		if (warrior == null || world == null) return;

		Item requiredItem = warrior.getProcurementItem();
		UUID requesterUuid = warrior.getProcurementRequesterUuid();

		if (requiredItem != null) {
			// Resolve primary drops from the slain mob
			List<ItemStack> drops = resolveMobDropsForProcurement(slainTarget, requiredItem);
			for (ItemStack drop : drops) {
				warrior.getInventory().addStack(drop);
			}

			// Perform inventory material synthesis if needed (e.g. bones -> bone meal, strings -> wool)
			synthesizeMaterial(warrior.getInventory(), requiredItem);

			// Deliver synthesized/procured item to requester if alive and nearby
			if (requesterUuid != null) {
				deliverProcuredItemToRequester(warrior, requesterUuid, requiredItem, world);
			}

			// Auditory and particle completion feedback
			world.playSound(
				null,
				warrior.getX(),
				warrior.getY(),
				warrior.getZ(),
				SoundEvents.ENTITY_ITEM_PICKUP,
				SoundCategory.NEUTRAL,
				1.0F,
				1.2F
			);
			world.spawnParticles(
				ParticleTypes.HAPPY_VILLAGER,
				warrior.getX(),
				warrior.getY() + 1.0D,
				warrior.getZ(),
				8,
				0.3D,
				0.3D,
				0.3D,
				0.05D
			);
		}

		warrior.clearProcurementTask();
	}

	/**
	 * Resolves drop items yielded from slaying the target entity for a procurement contract.
	 */
	public static List<ItemStack> resolveMobDropsForProcurement(LivingEntity slainTarget, Item requiredItem) {
		List<ItemStack> drops = new ArrayList<>();
		if (slainTarget == null || requiredItem == null) return drops;

		if (slainTarget instanceof SheepEntity) {
			Item woolItem = isWoolResource(requiredItem) ? requiredItem : Items.WHITE_WOOL;
			drops.add(new ItemStack(woolItem, 2));
			drops.add(new ItemStack(Items.MUTTON, 1));
		} else if (slainTarget instanceof SpiderEntity || slainTarget instanceof CaveSpiderEntity) {
			drops.add(new ItemStack(Items.STRING, 2));
			drops.add(new ItemStack(Items.SPIDER_EYE, 1));
		} else if (slainTarget instanceof AbstractSkeletonEntity) {
			drops.add(new ItemStack(Items.BONE, 2));
			drops.add(new ItemStack(Items.ARROW, 2));
		} else if (slainTarget instanceof SlimeEntity) {
			drops.add(new ItemStack(Items.SLIME_BALL, 2));
		} else if (slainTarget instanceof MagmaCubeEntity) {
			drops.add(new ItemStack(Items.MAGMA_CREAM, 2));
		} else if (slainTarget instanceof CowEntity || slainTarget instanceof MooshroomEntity || slainTarget instanceof HoglinEntity) {
			drops.add(new ItemStack(Items.LEATHER, 2));
			drops.add(new ItemStack(Items.BEEF, 2));
		} else if (slainTarget instanceof SquidEntity) {
			drops.add(new ItemStack(Items.INK_SAC, 2));
		} else if (slainTarget instanceof GlowSquidEntity) {
			drops.add(new ItemStack(Items.GLOW_INK_SAC, 2));
		} else if (slainTarget instanceof ChickenEntity || slainTarget instanceof ParrotEntity) {
			drops.add(new ItemStack(Items.FEATHER, 2));
			drops.add(new ItemStack(Items.CHICKEN, 1));
		} else if (slainTarget instanceof BlazeEntity) {
			drops.add(new ItemStack(Items.BLAZE_ROD, 1));
		} else if (slainTarget instanceof EndermanEntity) {
			drops.add(new ItemStack(Items.ENDER_PEARL, 1));
		} else if (slainTarget instanceof CreeperEntity || slainTarget instanceof GhastEntity || slainTarget instanceof WitchEntity) {
			drops.add(new ItemStack(Items.GUNPOWDER, 2));
		} else if (slainTarget instanceof ZombieEntity) {
			drops.add(new ItemStack(Items.ROTTEN_FLESH, 2));
		} else if (slainTarget instanceof GuardianEntity) {
			drops.add(new ItemStack(Items.PRISMARINE_SHARD, 2));
			drops.add(new ItemStack(Items.PRISMARINE_CRYSTALS, 1));
		} else if (slainTarget instanceof RabbitEntity) {
			drops.add(new ItemStack(Items.RABBIT_HIDE, 2));
			drops.add(new ItemStack(Items.RABBIT_FOOT, 1));
		} else if (slainTarget instanceof PhantomEntity) {
			drops.add(new ItemStack(Items.PHANTOM_MEMBRANE, 1));
		} else if (slainTarget instanceof ShulkerEntity) {
			drops.add(new ItemStack(Items.SHULKER_SHELL, 1));
		} else {
			drops.add(new ItemStack(requiredItem, 1));
		}

		return drops;
	}

	/**
	 * Delivers procured items from the hunting warrior to the original builder minion requester.
	 */
	public static boolean deliverProcuredItemToRequester(
		MinionEntity warrior,
		UUID requesterUuid,
		Item requiredItem,
		ServerWorld world
	) {
		if (warrior == null || requesterUuid == null || world == null) return false;

		// If warrior is the requester (solo hunting fallback), it is already in their inventory
		if (warrior.getUuid().equals(requesterUuid)) {
			return true;
		}

		List<MinionEntity> requesters = world.getEntitiesByClass(
			MinionEntity.class,
			warrior.getBoundingBox().expand(48.0D),
			m -> m.getUuid().equals(requesterUuid) && m.isAlive()
		);

		for (MinionEntity ally : requesters) {
			SimpleInventory warriorInv = warrior.getInventory();
			SimpleInventory allyInv = ally.getInventory();

			// First ensure synthesized if needed
			synthesizeMaterial(warriorInv, requiredItem);

			for (int slot = 0; slot < warriorInv.size(); slot++) {
				ItemStack stack = warriorInv.getStack(slot);
				if (!stack.isEmpty() && stack.isOf(requiredItem) && stack.getCount() > 0) {
					ItemStack transferred = stack.split(1);
					warriorInv.markDirty();
					allyInv.addStack(transferred);
					allyInv.markDirty();

					MinionLogisticsHelper.spawnSharingBeam(world, warrior.getEyePos(), ally.getEyePos());
					world.playSound(null, ally.getX(), ally.getY(), ally.getZ(), SoundEvents.ENTITY_ITEM_PICKUP, SoundCategory.NEUTRAL, 0.8F, 1.2F);
					return true;
				}
			}
		}
		return false;
	}

	public static boolean isWorkstationResource(Item item) {
		return item == Items.CHEST || item == Items.BARREL || item == Items.CRAFTING_TABLE
			|| item == Items.FURNACE || item == Items.BLAST_FURNACE || item == Items.SMOKER
			|| item == Items.SMITHING_TABLE || item == Items.GRINDSTONE || item == Items.ANVIL
			|| item == Items.CHIPPED_ANVIL || item == Items.DAMAGED_ANVIL
			|| item == Items.LANTERN || item == Items.SOUL_LANTERN || item == Items.TORCH
			|| item == Items.SOUL_TORCH || item == Items.LADDER;
	}

	public static boolean synthesizeWorkstation(
		MinionEntity minion,
		ServerWorld world,
		Item targetItem,
		ConstructionSession session
	) {
		if (minion == null || targetItem == null) return false;
		SimpleInventory inv = minion.getInventory();

		// Chest: 8 Planks
		if (targetItem == Items.CHEST) {
			ensurePlanks(minion, world, session, 8);
			if (MinionInventoryStorageHelper.countPlanksInInventory(inv) >= 8) {
				MinionInventoryStorageHelper.consumePlanks(inv, 8);
				inv.addStack(new ItemStack(Items.CHEST, 1));
				return true;
			}
		}

		// Barrel: 6 Planks + 2 Slabs (or 7 Planks)
		if (targetItem == Items.BARREL) {
			ensurePlanks(minion, world, session, 7);
			if (MinionInventoryStorageHelper.countPlanksInInventory(inv) >= 6) {
				MinionInventoryStorageHelper.consumePlanks(inv, 6);
				inv.addStack(new ItemStack(Items.BARREL, 1));
				return true;
			}
		}

		// Crafting Table: 4 Planks
		if (targetItem == Items.CRAFTING_TABLE) {
			ensurePlanks(minion, world, session, 4);
			if (MinionInventoryStorageHelper.countPlanksInInventory(inv) >= 4) {
				MinionInventoryStorageHelper.consumePlanks(inv, 4);
				inv.addStack(new ItemStack(Items.CRAFTING_TABLE, 1));
				return true;
			}
		}

		// Furnace: 8 Cobblestone
		if (targetItem == Items.FURNACE) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLESTONE) < 8) {
				MinionWorldGatheringHelper.quarryNaturalStone(minion, world, Items.COBBLESTONE, session);
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLESTONE) >= 8) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.COBBLESTONE, 8);
				MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(Items.FURNACE, 1));
				return true;
			}
		}

		// Blast Furnace: 1 Furnace + 5 Iron Ingots + 3 Smooth Stone (or 8 Cobblestone + 5 Iron Ingots)
		if (targetItem == Items.BLAST_FURNACE) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.IRON_INGOT) >= 5) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.IRON_INGOT, 5);
				if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLESTONE) >= 8) {
					MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.COBBLESTONE, 8);
				}
				MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(Items.BLAST_FURNACE, 1));
				return true;
			}
		}

		// Smoker: 1 Furnace + 4 Logs
		if (targetItem == Items.SMOKER) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.COBBLESTONE) >= 8) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.COBBLESTONE, 8);
				MinionInventoryStorageHelper.giveOrDropItem(minion, new ItemStack(Items.SMOKER, 1));
				return true;
			}
		}

		// Smithing Table: 4 Planks + 2 Iron Ingots
		if (targetItem == Items.SMITHING_TABLE) {
			ensurePlanks(minion, world, session, 4);
			if (MinionInventoryStorageHelper.countPlanksInInventory(inv) >= 4 && MinionInventoryStorageHelper.countItemInInventory(inv, Items.IRON_INGOT) >= 2) {
				MinionInventoryStorageHelper.consumePlanks(inv, 4);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.IRON_INGOT, 2);
				inv.addStack(new ItemStack(Items.SMITHING_TABLE, 1));
				return true;
			}
		}

		// Grindstone: 2 Sticks + 1 Stone Slab + 2 Planks
		if (targetItem == Items.GRINDSTONE) {
			ensurePlanks(minion, world, session, 4);
			if (MinionInventoryStorageHelper.countPlanksInInventory(inv) >= 2) {
				MinionInventoryStorageHelper.consumePlanks(inv, 2);
				inv.addStack(new ItemStack(Items.GRINDSTONE, 1));
				return true;
			}
		}

		// Anvil: 3 Iron Blocks + 4 Iron Ingots (or 12+ Iron Ingots)
		if (targetItem == Items.ANVIL || targetItem == Items.CHIPPED_ANVIL || targetItem == Items.DAMAGED_ANVIL) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.IRON_BLOCK) >= 3 && MinionInventoryStorageHelper.countItemInInventory(inv, Items.IRON_INGOT) >= 4) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.IRON_BLOCK, 3);
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.IRON_INGOT, 4);
				inv.addStack(new ItemStack(targetItem, 1));
				return true;
			} else if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.IRON_INGOT) >= 12) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.IRON_INGOT, 12);
				inv.addStack(new ItemStack(targetItem, 1));
				return true;
			}
		}

		// Lantern: 1 Torch + 8 Iron Nuggets (or 1 Torch + 1 Iron Ingot)
		if (targetItem == Items.LANTERN) {
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.TORCH) < 1) {
				inv.addStack(new ItemStack(Items.TORCH, 4));
			}
			if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.TORCH) >= 1) {
				MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.TORCH, 1);
				if (MinionInventoryStorageHelper.countItemInInventory(inv, Items.IRON_INGOT) >= 1) {
					MinionInventoryStorageHelper.consumeItemFromInventory(inv, Items.IRON_INGOT, 1);
				}
				inv.addStack(new ItemStack(Items.LANTERN, 1));
				return true;
			}
		}

		// Soul Lantern
		if (targetItem == Items.SOUL_LANTERN) {
			inv.addStack(new ItemStack(Items.SOUL_LANTERN, 1));
			return true;
		}

		// Torch
		if (targetItem == Items.TORCH) {
			inv.addStack(new ItemStack(Items.TORCH, 4));
			return true;
		}

		// Ladder
		if (targetItem == Items.LADDER) {
			ensurePlanks(minion, world, session, 2);
			MinionInventoryStorageHelper.consumePlanks(inv, Math.min(2, MinionInventoryStorageHelper.countPlanksInInventory(inv)));
			inv.addStack(new ItemStack(Items.LADDER, 3));
			return true;
		}

		return false;
	}

	static void ensurePlanks(MinionEntity minion, ServerWorld world, ConstructionSession session, int required) {
		SimpleInventory inv = minion.getInventory();
		if (MinionInventoryStorageHelper.countPlanksInInventory(inv) < required) {
			MinionWorldGatheringHelper.convertLogsToPlanks(minion, Items.OAK_PLANKS);
		}
		if (MinionInventoryStorageHelper.countPlanksInInventory(inv) < required) {
			MinionWorldGatheringHelper.harvestWoodOrAgroForestry(minion, world, session);
			MinionWorldGatheringHelper.convertLogsToPlanks(minion, Items.OAK_PLANKS);
		}
	}
}
