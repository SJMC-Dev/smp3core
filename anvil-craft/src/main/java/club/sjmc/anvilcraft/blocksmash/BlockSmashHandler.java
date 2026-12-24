package club.sjmc.anvilcraft.blocksmash;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

public final class BlockSmashHandler {
	private BlockSmashHandler() {}

	public static boolean trySmash(ServerLevel level, BlockPos anvilPos) {
		BlockPos inputPos = anvilPos.below();
		BlockState input = level.getBlockState(inputPos);
		if (input.isAir())
			return false;
		var match = level.recipeAccess().getRecipeFor(BlockSmashRecipes.type(), new BlockSmashInput(input), level);
		if (match.isEmpty())
			return false;
		BlockState result = match.get().value().resultState();
		if (result == null)
			return false;
		level.setBlockAndUpdate(inputPos, result);
		return true;
	}
}
