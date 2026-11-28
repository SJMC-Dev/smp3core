package club.sjmc.smp3.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import club.sjmc.smp3.daily.DailyQuestEvents;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

@Pseudo
@Mixin(targets = "net.blay09.mods.craftingtweaks.network.CompressMessage", remap = false)
public abstract class CraftingTweaksQuestMixin {
	@WrapOperation(
	    method = {"handle", "addCraftedItemsToInventory"},
	    at = @At(
	        value = "INVOKE",
	        target = "Lnet/minecraft/world/item/ItemStack;onCraftedBy(Lnet/minecraft/world/entity/player/Player;I)V"))
	private static void smp3$crafted(ItemStack result, Player player, int amount, Operation<Void> original) {
		original.call(result, player, amount);
		if (player instanceof ServerPlayer serverPlayer)
			DailyQuestEvents.crafted(serverPlayer, result, amount, "crafting");
	}
}
