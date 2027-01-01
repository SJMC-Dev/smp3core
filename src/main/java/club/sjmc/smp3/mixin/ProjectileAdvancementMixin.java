package club.sjmc.smp3.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import club.sjmc.smp3.advancement.ArrowJourney;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.phys.EntityHitResult;

@Mixin(Projectile.class)
abstract class ProjectileAdvancementMixin {
	@Inject(method = "applyOnProjectileSpawned", at = @At("TAIL"))
	private void smp3$shot(CallbackInfo ci) {
		if ((Object)this instanceof AbstractArrow arrow && arrow.getOwner() instanceof ServerPlayer player)
			ArrowJourney.shot(arrow, player);
	}
	@Inject(method = "onHitEntity", at = @At("HEAD"))
	private void smp3$hit(EntityHitResult hit, CallbackInfo ci) {
		if ((Object)this instanceof AbstractArrow arrow && hit.getEntity() instanceof ServerPlayer player)
			ArrowJourney.hit(arrow, player);
	}
}
