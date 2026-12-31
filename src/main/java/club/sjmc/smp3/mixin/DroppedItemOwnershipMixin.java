package club.sjmc.smp3.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import club.sjmc.smp3.interaction.DroppedItemOwnership;

import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

@Mixin(ItemEntity.class)
public abstract class DroppedItemOwnershipMixin {
	@Inject(method = "setThrower", at = @At("TAIL"))
	private void smp3$owner(Entity thrower, CallbackInfo ci) {
		if (thrower instanceof ServerPlayer player)
			DroppedItemOwnership.dropped((ItemEntity)(Object)this, player);
	}

	@Inject(method = "tryToMerge", at = @At("HEAD"), cancellable = true)
	private void smp3$merge(ItemEntity other, CallbackInfo ci) {
		if (!DroppedItemOwnership.canMerge((ItemEntity)(Object)this, other))
			ci.cancel();
	}

	@WrapOperation(
	    method = "playerTouch",
	    at = @At(value = "INVOKE",
		         target = "Lnet/minecraft/world/entity/player/Inventory;add(Lnet/minecraft/world/item/ItemStack;)Z"))
	private boolean
	smp3$pickup(Inventory inventory, ItemStack stack, Operation<Boolean> original) {
		if (stack.has(DataComponents.CUSTOM_DATA) && inventory.player instanceof ServerPlayer player)
			return DroppedItemOwnership.pickup((ItemEntity)(Object)this, player, stack,
			                                   item -> original.call(inventory, item));
		return original.call(inventory, stack);
	}
}
