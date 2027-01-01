package club.sjmc.smp3.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import club.sjmc.smp3.advancement.AdvancementModule;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.CombatTracker;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.level.Level;

@Mixin(CombatTracker.class)
abstract class CombatTrackerMixin {
	@Shadow
	@Final
	private LivingEntity mob;

	// Record actual health damage before a fatal fall can dismount the rider.
	@Inject(method = "recordDamage", at = @At("HEAD"))
	private void smp3$damage(DamageSource source, float damage, CallbackInfo ci) {
		if (mob instanceof Pig pig && damage >= 2 && source.is(DamageTypes.FALL) && pig.isSaddled() &&
		    pig.getFirstPassenger() instanceof ServerPlayer rider)
			AdvancementModule.award(rider, "challenge/flying_pig");
		if (mob instanceof ServerPlayer player && source.is(DamageTypes.FREEZE) &&
		    player.level().dimension() == Level.NETHER)
			AdvancementModule.award(player, "challenge/freeze", "frozen");
	}
}
