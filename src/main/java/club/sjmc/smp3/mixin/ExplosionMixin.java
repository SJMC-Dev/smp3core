package club.sjmc.smp3.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import club.sjmc.smp3.advancement.ExplosionChain;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ServerExplosion;

@Mixin(ServerExplosion.class)
abstract class ExplosionMixin {
	@Shadow
	public abstract Entity getDirectSourceEntity();

	@Inject(method = "explode", at = @At("HEAD"))
	private void smp3$explode(CallbackInfoReturnable<Integer> ci) {
		ExplosionChain.explode(getDirectSourceEntity());
	}
}
