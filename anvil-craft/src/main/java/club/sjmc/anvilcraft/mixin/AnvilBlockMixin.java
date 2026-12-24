package club.sjmc.anvilcraft.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import club.sjmc.anvilcraft.compaction.CompactionHandler;
import club.sjmc.anvilcraft.daub.DaubHandler;
import club.sjmc.anvilcraft.blocksmash.BlockSmashHandler;
import club.sjmc.anvilcraft.iteminject.ItemInjectHandler;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.state.BlockState;

@Mixin(AnvilBlock.class)
public abstract class AnvilBlockMixin {
	@Inject(method = "onLand", at = @At("HEAD"))
	private void anvilcraft$compact(Level level, BlockPos pos, BlockState state, BlockState oldState,
	                                FallingBlockEntity entity, CallbackInfo callback) {
		if (!(level instanceof ServerLevel serverLevel))
			return;
		if (CompactionHandler.tryCompact(serverLevel, pos))
			return;
		if (DaubHandler.tryDaub(serverLevel, pos))
			return;
		if (ItemInjectHandler.tryInject(serverLevel, pos))
			return;
		BlockSmashHandler.trySmash(serverLevel, pos);
	}
}
