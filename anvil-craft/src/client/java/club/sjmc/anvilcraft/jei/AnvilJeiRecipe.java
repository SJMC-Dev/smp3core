package club.sjmc.anvilcraft.jei;

import java.util.List;

import net.minecraft.world.item.ItemStack;

public record AnvilJeiRecipe(List<ItemStack> topInput, List<ItemStack> bottomInput, List<ItemStack> result,
                             List<ItemStack> itemInput) {
	public AnvilJeiRecipe {
		topInput = List.copyOf(topInput);
		bottomInput = List.copyOf(bottomInput);
		result = List.copyOf(result);
		itemInput = List.copyOf(itemInput);
	}
}
