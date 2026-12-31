package club.sjmc.smp3.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;

import club.sjmc.smp3.advancement.AdvancementModule;

import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BannerPatternLayers;

@Mixin(Pillager.class)
abstract class PillagerPickupMixin {
	@WrapMethod(method = "pickUpItem")
	private void smp3$pickup(ServerLevel level, ItemEntity drop, Operation<Void> original) {
		var pillager = (Pillager)(Object)this;
		var stack = drop.getItem();
		if (stack.is(Items.BANNER.white()) && pillager.getMainHandItem().isEmpty() &&
		    pillager.getOffhandItem().isEmpty() &&
		    stack.getOrDefault(DataComponents.BANNER_PATTERNS, BannerPatternLayers.EMPTY).layers().isEmpty() &&
		    drop.getOwner() instanceof ServerPlayer player) {
			int count = stack.getCount();
			original.call(level, drop);
			if (stack.getCount() < count)
				AdvancementModule.award(player, "challenge/surrender");
		} else
			original.call(level, drop);
	}
}
