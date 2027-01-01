package club.sjmc.smp3.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import club.sjmc.smp3.advancement.CollectionTrigger;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.painting.Painting;
import net.minecraft.world.item.HangingEntityItem;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

@Mixin(HangingEntityItem.class)
abstract class PaintingPlacementMixin {
	@WrapOperation(
	    method = "useOn",
	    at = @At(value = "INVOKE",
		         target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
	private boolean
	smp3$placed(Level level, Entity entity, Operation<Boolean> original, UseOnContext context) {
		boolean placed = original.call(level, entity);
		if (placed && entity instanceof Painting painting && context.getPlayer() instanceof ServerPlayer player)
			painting.getVariant().unwrapKey().ifPresent(
			    key -> CollectionTrigger.PAINTING.collect(player, key.identifier()));
		return placed;
	}
}
