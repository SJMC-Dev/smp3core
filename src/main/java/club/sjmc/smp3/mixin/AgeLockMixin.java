package club.sjmc.smp3.mixin;

import java.util.function.Consumer;
import java.util.function.Supplier;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import club.sjmc.smp3.advancement.CollectionTrigger;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

@Mixin(AgeableMob.class)
abstract class AgeLockMixin {
	@Inject(method = "setAgeLocked(Lnet/minecraft/world/entity/Mob;Ljava/util/function/Supplier;Lnet/minecraft/world/"
	                 + "entity/player/Player;Lnet/minecraft/world/item/ItemStack;Ljava/util/function/Consumer;)V",
	        at = @At("TAIL"))
	private static void
	smp3$lock(Mob mob, Supplier<Boolean> locked, Player actor, ItemStack item, Consumer<Mob> set, CallbackInfo ci) {
		if (actor instanceof ServerPlayer player)
			CollectionTrigger.AGE_LOCK.collect(player, BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()));
	}
}
