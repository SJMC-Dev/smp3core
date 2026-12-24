package club.sjmc.anvilcraft.iteminject;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

public final class ItemInjectHandler {
	private ItemInjectHandler() {}

	public static boolean tryInject(ServerLevel level, BlockPos anvilPos) {
		BlockPos targetPos = anvilPos.below();
		BlockState target = level.getBlockState(targetPos);
		if (target.isAir())
			return false;

		AABB bounds = new AABB(anvilPos);
		var items =
		    level.getEntities(EntityTypeTest.forClass(ItemEntity.class), bounds, entity -> !entity.getItem().isEmpty());
		for (ItemEntity entity : items) {
			var match = level.recipeAccess().getRecipeFor(ItemInjectRecipes.type(),
			                                              new ItemInjectInput(target, entity.getItem()), level);
			if (match.isEmpty())
				continue;
			ItemInjectRecipe recipe = match.get().value();
			BlockState result = recipe.resultState();
			if (result == null)
				continue;

			entity.getItem().shrink(recipe.count());
			if (entity.getItem().isEmpty())
				entity.discard();
			else
				entity.setItem(entity.getItem().copy());
			level.setBlockAndUpdate(targetPos, result);
			return true;
		}
		return false;
	}
}
