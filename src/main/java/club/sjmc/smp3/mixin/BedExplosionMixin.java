package club.sjmc.smp3.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import club.sjmc.smp3.advancement.AdvancementModule;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;

@Mixin(BedBlock.class)
abstract class BedExplosionMixin {
	@Inject(method = "destroyOnUse", at = @At("TAIL"))
	private void smp3$bed(BlockState state, Level level, BlockPos pos, Player actor,
	                      CallbackInfoReturnable<InteractionResult> ci) {
		if (level.dimension() == Level.END && actor instanceof ServerPlayer player)
			AdvancementModule.award(player, "challenge/bed");
	}
}
