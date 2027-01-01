package club.sjmc.smp3.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import club.sjmc.smp3.advancement.AdvancementModule;

import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.NameTagItem;
import net.minecraft.world.item.component.CustomData;

@Mixin(NameTagItem.class)
abstract class NameTagUseMixin {
	@Inject(method = "interactLivingEntity",
	        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;shrink(I)V"))
	private void
	smp3$named(ItemStack stack, Player actor, LivingEntity target, InteractionHand hand,
	           CallbackInfoReturnable<InteractionResult> ci) {
		if (actor instanceof ServerPlayer player && target instanceof Mob &&
		    "命名牌".equals(target.getName().getString()) &&
		    stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
		        .copyTag()
		        .getString("smp3:anvil_owner")
		        .filter(player.getStringUUID()::equals)
		        .isPresent())
			AdvancementModule.award(player, "challenge/name_tag");
	}
}
