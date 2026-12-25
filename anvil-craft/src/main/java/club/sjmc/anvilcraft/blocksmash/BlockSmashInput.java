package club.sjmc.anvilcraft.blocksmash;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.level.block.state.BlockState;

public record BlockSmashInput(BlockState block) implements RecipeInput {
	@Override
	public ItemStack getItem(int index) {
		return index == 0 ? block.getBlock().asItem().getDefaultInstance() : ItemStack.EMPTY;
	}

	@Override
	public int size() {
		return 1;
	}

	@Override
	public boolean isEmpty() {
		return false;
	}
}
