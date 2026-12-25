package club.sjmc.anvilcraft.daub;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

public final class DaubHandler {
	private DaubHandler() {}

	public static boolean tryDaub(ServerLevel level, BlockPos anvilPos) {
		BlockPos mediumPos = anvilPos.below();
		BlockPos targetPos = mediumPos.below();
		BlockState medium = level.getBlockState(mediumPos);
		BlockState target = level.getBlockState(targetPos);
		if (medium.isAir() || target.isAir())
			return false;
		var match = level.recipeAccess().getRecipeFor(DaubRecipes.type(), new DaubInput(medium, target), level);
		if (match.isEmpty())
			return false;
		BlockState result = match.get().value().resultState();
		if (result == null)
			return false;
		level.setBlockAndUpdate(targetPos, result);
		return true;
	}
}
