package club.sjmc.smp3.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import club.sjmc.smp3.daily.DailyQuestEvents;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BrushableBlockEntity;

@Mixin(BrushableBlockEntity.class)
public abstract class ArchaeologyQuestMixin {
	@WrapOperation(
	    method = "dropContent",
	    at = @At(
	        value = "INVOKE",
	        target = "Lnet/minecraft/server/level/ServerLevel;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
	private boolean
	smp3$extracted(ServerLevel level, Entity entity, Operation<Boolean> original, ServerLevel ignored,
	               LivingEntity actor, ItemStack tool) {
		boolean spawned = original.call(level, entity);
		if (spawned && actor instanceof ServerPlayer player && entity instanceof ItemEntity drop)
			DailyQuestEvents.archaeology(player, ((BrushableBlockEntity)(Object)this).getBlockPos(), drop.getItem());
		return spawned;
	}
}
