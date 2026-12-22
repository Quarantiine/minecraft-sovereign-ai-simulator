package com.example.entity.custom;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.item.ItemStack;
import org.joml.Vector3f;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Unit and source-contract tests for {@link MinionCombatWeaponsHelper} and its integration into
 * {@link MinionEntity} and {@code MinionRangedAttackGoal}.
 */
@DisplayName("Minion Combat Weapons: Crossbows, Loyalty/Riptide Tridents, Blast Awareness & Curses")
class MinionCombatWeaponsHelperTest {

	@Test
	@DisplayName("computeMultishotYawOffsets computes symmetric fan angles for single and multi-shot projectiles")
	void testMultishotYawOffsets() {
		assertArrayEquals(new float[] { 0.0F }, MinionCombatWeaponsHelper.computeMultishotYawOffsets(1, 10.0F), 1.0E-5F);
		assertArrayEquals(new float[] { 0.0F }, MinionCombatWeaponsHelper.computeMultishotYawOffsets(3, 0.0F), 1.0E-5F);
		assertArrayEquals(new float[] { -10.0F, 0.0F, 10.0F }, MinionCombatWeaponsHelper.computeMultishotYawOffsets(3, 10.0F), 1.0E-5F);
		assertArrayEquals(new float[] { -10.0F, -5.0F, 0.0F, 5.0F, 10.0F }, MinionCombatWeaponsHelper.computeMultishotYawOffsets(5, 10.0F), 1.0E-5F);
		assertArrayEquals(new float[] { 0.0F }, MinionCombatWeaponsHelper.computeMultishotYawOffsets(0, 10.0F), 1.0E-5F);
	}

	@Test
	@DisplayName("rotateYaw rotates projectile direction accurately around the vertical Y axis")
	void testRotateYaw() {
		Vector3f same = MinionCombatWeaponsHelper.rotateYaw(0.0D, 0.5D, 1.0D, 0.0F);
		assertEquals(0.0F, same.x, 1.0E-5F);
		assertEquals(0.5F, same.y, 1.0E-5F);
		assertEquals(1.0F, same.z, 1.0E-5F);

		Vector3f right = MinionCombatWeaponsHelper.rotateYaw(0.0D, 0.0D, 1.0D, 90.0F);
		assertEquals(-1.0F, right.x, 1.0E-5F);
		assertEquals(0.0F, right.z, 1.0E-5F);

		Vector3f back = MinionCombatWeaponsHelper.rotateYaw(0.0D, 0.25D, 1.0D, 180.0F);
		assertEquals(0.0F, back.x, 1.0E-5F);
		assertEquals(0.25F, back.y, 1.0E-5F);
		assertEquals(-1.0F, back.z, 1.0E-5F);
	}

	@Test
	@DisplayName("Curse and firework helpers stay null/empty-safe in headless test environments")
	void testHeadlessSafety() {
		assertFalse(MinionCombatWeaponsHelper.isExplosiveFirework(null));
		assertFalse(MinionCombatWeaponsHelper.isExplosiveFirework(ItemStack.EMPTY));
		assertFalse(MinionCombatWeaponsHelper.isCurseOfBinding(null));
		assertFalse(MinionCombatWeaponsHelper.isCurseOfBinding(ItemStack.EMPTY));
		assertFalse(MinionCombatWeaponsHelper.isCurseOfVanishing(null));
		assertFalse(MinionCombatWeaponsHelper.isCurseOfVanishing(ItemStack.EMPTY));
		assertFalse(MinionCombatWeaponsHelper.isCrossbow(null));
		assertFalse(MinionCombatWeaponsHelper.isTrident(null));
		assertFalse(MinionCombatWeaponsHelper.isCrossbowCharged(null));
	}

	@Test
	@DisplayName("Source contracts enforce single Loyalty trident, Riptide dashes, Crossbow preloading, blast safety, and curse handling")
	void testSourceContracts() throws Exception {
		String helperSrc = Files.readString(Path.of("src/main/java/com/example/entity/custom/MinionCombatWeaponsHelper.java"));
		assertTrue(helperSrc.contains("DataComponentTypes.FIREWORKS"));
		assertTrue(helperSrc.contains("!fw.explosions().isEmpty()"), "Must skip flight-only firework rockets");
		assertTrue(helperSrc.contains("DataComponentTypes.CHARGED_PROJECTILES"));
		assertTrue(helperSrc.contains("CrossbowItem.getPullTime("), "Must respect Quick Charge pull time");
		assertTrue(helperSrc.contains("EnchantmentHelper.getProjectileCount("), "Must support Multishot");
		assertTrue(helperSrc.contains("EnchantmentHelper.getProjectileSpread("), "Must support Multishot spread");
		assertTrue(helperSrc.contains("PREVENT_ARMOR_CHANGE"), "Must detect Curse of Binding");
		assertTrue(helperSrc.contains("PREVENT_EQUIPMENT_DROP"), "Must detect Curse of Vanishing");
		assertTrue(helperSrc.contains("isBlastShotSafe"), "Must guard TNT/Frost/Firework blasts");
		assertTrue(helperSrc.contains("isAllowFrostGrenadeTerrainGrief"), "Must respect Frost terrain grief config");
		assertTrue(helperSrc.contains("intersectsAnyConstructedStructure"), "Must avoid blowing up blueprints");
		assertTrue(helperSrc.contains("isPositionProtected("), "Must avoid blowing up Sovereign Barriers");
		assertTrue(helperSrc.contains("isAllowedStorageBlockEntity("), "Must avoid blowing up storage containers");
		assertTrue(helperSrc.contains("hasSafeRiptideDestination"), "Must avoid Riptide dashes into lava/void/steep drops");

		String entitySrc = Files.readString(Path.of("src/main/java/com/example/entity/custom/MinionEntity.java"));
		assertTrue(entitySrc.contains("ThrownLoyaltyTrident"), "Must persist mid-flight Loyalty trident in NBT");
		assertTrue(entitySrc.contains("tickThrownLoyaltyTrident"), "Must catch/restore Loyalty trident cleanly");
		assertTrue(entitySrc.contains("SoundEvents.ITEM_TRIDENT_RETURN"));
		assertTrue(entitySrc.contains("this.equipStack(handSlot, ItemStack.EMPTY)"), "Must remove Loyalty trident from hand while in flight");
		assertTrue(entitySrc.contains("!MinionCombatWeaponsHelper.isCurseOfBinding(stack)"), "Must skip auto-equipping Curse of Binding armor");
		assertTrue(entitySrc.contains("!MinionCombatWeaponsHelper.isCurseOfVanishing(itemStack)"), "Must skip dropping Curse of Vanishing backpack items");
		assertTrue(entitySrc.contains("protected void tickRiptide("), "Must override tickRiptide to protect allies/villagers/golems");

		String goalSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/MinionRangedAttackGoal.java"));
		assertTrue(goalSrc.contains("hasRiptide("), "Ranged goal must never throw a Riptide trident");
		assertTrue(goalSrc.contains("tryExecuteRiptideDash("), "Ranged goal must launch Riptide dashes when wet");
		assertTrue(goalSrc.contains("fireChargedCrossbow("), "Ranged goal must fire preloaded crossbows immediately");
		assertTrue(goalSrc.contains("isTntShotSafe("), "Ranged goal must check TNT blast safety");
		assertTrue(goalSrc.contains("isFrostShotSafe("), "Ranged goal must check Frost blast safety");

		String mixinSrc = Files.readString(Path.of("src/main/java/com/example/mixin/TridentEntityMixin.java"));
		assertTrue(mixinSrc.contains("isTrackedLoyaltyEntity"), "TridentEntityMixin must delegate tracked Loyalty returns without duplicating");
		assertTrue(mixinSrc.contains("isBrokenLoyaltyEntity"), "TridentEntityMixin must never restore a broken Loyalty trident");
	}
}
