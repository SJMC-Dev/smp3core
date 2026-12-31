package club.sjmc.smp3.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import club.sjmc.smp3.advancement.AdvancementModule;
import club.sjmc.smp3.advancement.TravelData;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stat;
import net.minecraft.stats.Stats;
import net.minecraft.world.item.Items;

@Mixin(ServerPlayer.class)
abstract class TravelStatMixin {
	@Inject(method = "awardStat", at = @At("TAIL"))
	private void smp3$stat(Stat<?> stat, int amount, CallbackInfo ci) {
		var player = (ServerPlayer)(Object)this;
		if (stat.getValue() == Stats.MINECART_ONE_CM && amount > 0)
			TravelData.get(player).minecart(player, amount);
		if (stat.getType() == Stats.ITEM_USED && stat.getValue() == Items.GOAT_HORN &&
		    player.level().isRaided(player.blockPosition()))
			AdvancementModule.award(player, "challenge/raid");
	}
}
