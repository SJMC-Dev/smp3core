package club.sjmc.smp3.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import club.sjmc.smp3.advancement.ExplosionChain;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.monster.cubemob.SulfurCube;

@Mixin(SulfurCube.class)
abstract class SulfurCubeMixin {
	@WrapOperation(method = "hurtServer",
	               at = @At(value = "INVOKE",
	                        target = "Lnet/minecraft/world/entity/monster/cubemob/SulfurCube;primeTime(Z)Z"))
	private boolean
	smp3$prime(SulfurCube cube, boolean imminent, Operation<Boolean> original, ServerLevel level, DamageSource source,
	           float amount) {
		boolean primed = original.call(cube, imminent);
		if (primed && imminent)
			ExplosionChain.inherit(source.getDirectEntity(), cube);
		return primed;
	}
}
