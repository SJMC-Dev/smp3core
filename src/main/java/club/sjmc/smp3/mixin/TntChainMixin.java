package club.sjmc.smp3.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import club.sjmc.smp3.advancement.ExplosionChain;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.TntBlock;

@Mixin(TntBlock.class)
abstract class TntChainMixin {
	@Inject(
	    method = "wasExploded",
	    at = @At(
	        value = "INVOKE",
	        target = "Lnet/minecraft/server/level/ServerLevel;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
	private void
	smp3$prime(ServerLevel level, BlockPos pos, Explosion explosion, CallbackInfo ci, @Local PrimedTnt primed) {
		ExplosionChain.inherit(explosion.getDirectSourceEntity(), primed);
	}
}
