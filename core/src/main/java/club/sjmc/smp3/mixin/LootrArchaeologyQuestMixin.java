package club.sjmc.smp3.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import club.sjmc.smp3.daily.DailyQuestEvents;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

@Pseudo
@Mixin(targets = "noobanidus.mods.lootr.common.block.entity.LootrBrushableBlockEntity", remap = false)
public abstract class LootrArchaeologyQuestMixin {
	@WrapOperation(
	    method = "dropContent",
	    at = @At(value = "INVOKE",
		         target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
	private boolean
	smp3$extracted(Level level, Entity entity, Operation<Boolean> original, Player actor) {
		boolean spawned = original.call(level, entity);
		if (spawned && actor instanceof ServerPlayer player && entity instanceof ItemEntity drop)
			DailyQuestEvents.archaeology(player, ((BlockEntity)(Object)this).getBlockPos(), drop.getItem());
		return spawned;
	}
}
