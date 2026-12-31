package club.sjmc.smp3.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import club.sjmc.smp3.advancement.AdvancementModule;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.ItemCombinerMenu;
import net.minecraft.world.inventory.ItemCombinerMenuSlotDefinition;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

@Mixin(AnvilMenu.class)
abstract class NameTagAnvilMixin extends ItemCombinerMenu {
	protected NameTagAnvilMixin(MenuType<?> type, int id, Inventory inventory, ContainerLevelAccess access,
	                            ItemCombinerMenuSlotDefinition slots) {
		super(type, id, inventory, access, slots);
	}
	@ModifyArg(
	    method = "createResult",
	    at = @At(
	        value = "INVOKE",
	        target = "Lnet/minecraft/world/inventory/ResultContainer;setItem(ILnet/minecraft/world/item/ItemStack;)V"),
	    index = 1)
	private ItemStack
	smp3$tag(ItemStack result) {
		if (result.is(Items.NAME_TAG) && player instanceof ServerPlayer actor && AdvancementModule.unlocked(actor) &&
		    "命名牌".equals(result.getOrDefault(DataComponents.CUSTOM_NAME, Component.empty()).getString()))
			CustomData.update(DataComponents.CUSTOM_DATA, result,
			                  tag -> tag.putString("smp3:anvil_owner", actor.getStringUUID()));
		return result;
	}
}
