package club.sjmc.anvilcraft.daub;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.level.block.state.BlockState;

public record DaubInput(BlockState medium, BlockState target) implements RecipeInput {
	@Override
	public ItemStack getItem(int index) {
		return switch (index) {
			case 0 -> medium.getBlock().asItem().getDefaultInstance();
			case 1 -> target.getBlock().asItem().getDefaultInstance();
			default -> ItemStack.EMPTY;
		};
	}

	@Override
	public int size() {
		return 2;
	}

	@Override
	public boolean isEmpty() {
		return false;
	}
}
