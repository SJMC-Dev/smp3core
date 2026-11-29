package club.sjmc.smp3.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ArmorSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

@Mixin(ArmorSlot.class)
public abstract class HeadwearSlotMixin {
	@Unique
	private static final TagKey<Item> SMP3_HEADWEAR =
	    TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("smp3", "wearable_head_items"));
	@Shadow
	@Final
	private LivingEntity owner;
	@Shadow
	@Final
	private EquipmentSlot slot;

	@ModifyReturnValue(method = "mayPlace", at = @At("RETURN"))
	private boolean smp3$allowHeadwear(boolean original, ItemStack stack) {
		return original || slot == EquipmentSlot.HEAD && owner instanceof Player &&
		                       !stack.has(DataComponents.EQUIPPABLE) && stack.is(SMP3_HEADWEAR);
	}
}
