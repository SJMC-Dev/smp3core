package club.sjmc.smp3.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import club.sjmc.smp3.daily.DailyQuestEvents;
import club.sjmc.smp3.daily.QuestActions;
import club.sjmc.smp3.daily.QuestEventType;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CarvedPumpkinBlock;

@Mixin(CarvedPumpkinBlock.class)
public abstract class GolemQuestMixin {
	@WrapOperation(
	    method = "spawnGolemInWorld",
	    at = @At(value = "INVOKE",
		         target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
	private static boolean
	smp3$built(Level level, Entity entity, Operation<Boolean> original) {
		boolean spawned = original.call(level, entity);
		var player = QuestActions.player();
		if (spawned && player != null)
			DailyQuestEvents.entity(player, QuestEventType.ENTITY_BUILT.id(), entity);
		return spawned;
	}
}
