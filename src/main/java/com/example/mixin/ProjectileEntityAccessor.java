package com.example.mixin;

import java.util.UUID;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.ProjectileEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes {@link ProjectileEntity}'s cached {@code owner} reference and persistent {@code ownerUuid}
 * so friendly-fire immunity and pass-through still work when the owner minion dies mid-flight
 * or when the commander player is offline, in another dimension, or untracked on the client.
 */
@Mixin(ProjectileEntity.class)
public interface ProjectileEntityAccessor {

	@Accessor("owner")
	Entity getSovereignCachedOwner();

	@Accessor("ownerUuid")
	UUID getSovereignOwnerUuid();
}
