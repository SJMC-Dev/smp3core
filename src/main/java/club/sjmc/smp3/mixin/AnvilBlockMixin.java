package club.sjmc.smp3.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import club.sjmc.smp3.anvil.AnvilModule;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.state.BlockState;

@Mixin(AnvilBlock.class)
abstract class AnvilBlockMixin {
	@Inject(method = "onLand", at = @At("HEAD"))
	private void smp3$land(Level level, BlockPos pos, BlockState state, BlockState oldState, FallingBlockEntity entity,
	                       CallbackInfo ci) {
		if (level instanceof ServerLevel server)
			AnvilModule.land(server, pos);
	}
}
