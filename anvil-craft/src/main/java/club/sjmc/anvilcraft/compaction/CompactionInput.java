package club.sjmc.anvilcraft.compaction;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.level.block.state.BlockState;

public record CompactionInput(BlockState inputA, BlockState inputB) implements RecipeInput {
	@Override
	public ItemStack getItem(int index) {
		return switch (index) {
			case 0 -> inputA.getBlock().asItem().getDefaultInstance();
			case 1 -> inputB.getBlock().asItem().getDefaultInstance();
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
