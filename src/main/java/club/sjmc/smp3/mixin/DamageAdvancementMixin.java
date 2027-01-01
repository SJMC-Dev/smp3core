package club.sjmc.smp3.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import club.sjmc.smp3.advancement.AdvancementModule;

import net.minecraft.advancements.triggers.PlayerHurtEntityTrigger;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Items;

@Mixin(PlayerHurtEntityTrigger.class)
abstract class DamageAdvancementMixin {
	@Inject(method = "trigger", at = @At("HEAD"))
	private void smp3$attack(ServerPlayer player, Entity target, DamageSource source, float raw, float damage,
	                         boolean blocked, CallbackInfo ci) {
		if (!blocked && raw >= 36.5f && source.is(DamageTypes.PLAYER_ATTACK) && source.getDirectEntity() == player &&
		    !player.getMainHandItem().is(Items.MACE) && !player.getMainHandItem().is(ItemTags.SPEARS))
			AdvancementModule.award(player, "challenge/damage");
	}
}
