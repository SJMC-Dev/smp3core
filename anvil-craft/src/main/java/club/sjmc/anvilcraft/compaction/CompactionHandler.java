package club.sjmc.anvilcraft.compaction;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public final class CompactionHandler {
	private CompactionHandler() {}

	public static boolean tryCompact(ServerLevel level, BlockPos anvilPos) {
		BlockPos inputPos = anvilPos.below();
		BlockPos basePos = inputPos.below();
		BlockState input = level.getBlockState(inputPos);
		BlockState base = level.getBlockState(basePos);
		if (input.isAir() || base.isAir())
			return false;
		var context = new CompactionInput(input, base);
		var match = level.recipeAccess().getRecipeFor(CompactionRecipes.type(), context, level);
		if (match.isEmpty())
			return false;
		BlockState result = match.get().value().resultState();
		if (result == null)
			return false;
		level.setBlockAndUpdate(inputPos, Blocks.AIR.defaultBlockState());
		level.setBlockAndUpdate(basePos, result);
		return true;
	}
}
