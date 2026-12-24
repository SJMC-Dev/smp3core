package club.sjmc.anvilcraft.iteminject;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.level.block.state.BlockState;

public record ItemInjectInput(BlockState block, ItemStack item) implements RecipeInput {
	@Override
	public ItemStack getItem(int index) {
		return index == 0 ? item : ItemStack.EMPTY;
	}

	@Override
	public int size() {
		return 1;
	}

	@Override
	public boolean isEmpty() {
		return item.isEmpty();
	}
}
