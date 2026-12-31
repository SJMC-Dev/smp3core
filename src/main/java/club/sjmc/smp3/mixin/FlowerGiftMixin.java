package club.sjmc.smp3.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import club.sjmc.smp3.advancement.AdvancementModule;

import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.OfferFlowerGoal;

@Mixin(OfferFlowerGoal.class)
abstract class FlowerGiftMixin {
	@Shadow
	private LivingEntity entity;

	@Inject(
	    method = "stop",
	    at = @At(
	        value = "INVOKE",
	        target = "Lnet/minecraft/world/entity/Mob;setGuaranteedDrop(Lnet/minecraft/world/entity/EquipmentSlot;)V"))
	private void
	smp3$gift(CallbackInfo ci) {
		if (entity.is(EntityTypes.COPPER_GOLEM))
			AdvancementModule.witnesses(entity, "challenge/poppy");
	}
}
