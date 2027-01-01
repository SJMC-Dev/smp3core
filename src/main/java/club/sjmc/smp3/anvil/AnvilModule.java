package club.sjmc.smp3.anvil;

import club.sjmc.smp3.anvil.AnvilRecipe.Input;
import club.sjmc.smp3.anvil.AnvilRecipe.Kind;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

public final class AnvilModule {
	private AnvilModule() {}

	public static void register() {
		for (var kind : Kind.values())
			kind.register();
	}

	public static void land(ServerLevel level, BlockPos anvil) {
		var top = anvil.below();
		var upper = level.getBlockState(top);
		if (upper.isAir())
			return;

		var base = top.below();
		var lower = level.getBlockState(base);
		var recipes = level.recipeAccess();
		if (!lower.isAir()) {
			var stacked = new Input(lower, upper, ItemStack.EMPTY);
			var compact = recipes.getRecipeFor(Kind.COMPACTION, stacked, level);
			if (compact.isPresent()) {
				// Keep the input until the output is in place. Roll back if the upper block cannot be consumed.
				if (replace(level, base, compact.get().value()) &&
				    !level.setBlockAndUpdate(top, Blocks.AIR.defaultBlockState()))
					level.setBlockAndUpdate(base, lower);
				return;
			}
			var daub = recipes.getRecipeFor(Kind.DAUB, stacked, level);
			if (daub.isPresent()) {
				replace(level, base, daub.get().value());
				return;
			}
		}

		if (inject(level, anvil, upper))
			return;
		recipes.getRecipeFor(Kind.BLOCK_SMASH, new Input(upper, Blocks.AIR.defaultBlockState(), ItemStack.EMPTY), level)
		    .ifPresent(recipe -> replace(level, top, recipe.value()));
	}

	private static boolean inject(ServerLevel level, BlockPos anvil, BlockState target) {
		var recipes = level.recipeAccess();
		if (recipes.getAllOfType(Kind.ITEM_INJECT).stream().noneMatch(r -> target.is(r.value().target())))
			return false;
		for (var drop : level.getEntitiesOfClass(ItemEntity.class, new AABB(anvil))) {
			var input = new Input(target, Blocks.AIR.defaultBlockState(), drop.getItem());
			var match = recipes.getRecipeFor(Kind.ITEM_INJECT, input, level);
			if (match.isEmpty())
				continue;
			var recipe = match.get().value();
			if (replace(level, anvil.below(), recipe)) {
				var remaining = drop.getItem().copy();
				remaining.shrink(recipe.count());
				if (remaining.isEmpty())
					drop.discard();
				else
					drop.setItem(remaining);
			}
			return true;
		}
		return false;
	}

	private static boolean replace(ServerLevel level, BlockPos pos, AnvilRecipe recipe) {
		return level.setBlockAndUpdate(pos, recipe.result().defaultBlockState());
	}
}
