package club.sjmc.anvilcraft.recipe;

import club.sjmc.anvilcraft.AnvilCraft;
import club.sjmc.anvilcraft.compaction.CompactionRecipe;
import club.sjmc.anvilcraft.daub.DaubRecipe;
import club.sjmc.anvilcraft.blocksmash.BlockSmashRecipe;
import club.sjmc.anvilcraft.iteminject.ItemInjectRecipe;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.Block;

public final class AnvilRecipeValidator {
	private AnvilRecipeValidator() {}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTED.register(AnvilRecipeValidator::validate);
		ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
			if (success)
				validate(server);
		});
	}

	private static void validate(MinecraftServer server) {
		HolderLookup.RegistryLookup<Block> blocks = server.registryAccess().lookupOrThrow(Registries.BLOCK);
		for (RecipeHolder<?> holder : server.getRecipeManager().getRecipes()) {
			String error = validate(holder, blocks);
			if (error != null)
				AnvilCraft.LOGGER.warn("[AnvilCraft] 配方 {} 无效：{}", holder.id().identifier(), error);
		}
	}

	private static String validate(RecipeHolder<?> holder, HolderLookup.RegistryLookup<Block> blocks) {
		if (holder.value() instanceof CompactionRecipe recipe) {
			String error = validate(recipe.inputA(), blocks, true);
			if (error != null)
				return "input_a " + error;
			error = validate(recipe.inputB(), blocks, true);
			if (error != null)
				return "input_b " + error;
			error = validate(recipe.result(), blocks, false);
			return error == null ? null : "result " + error;
		}
		if (holder.value() instanceof BlockSmashRecipe recipe) {
			String error = validate(recipe.input(), blocks, true);
			if (error != null)
				return "input " + error;
			error = validate(recipe.result(), blocks, false);
			return error == null ? null : "result " + error;
		}
		if (holder.value() instanceof DaubRecipe recipe) {
			String error = validate(recipe.medium(), blocks, true);
			if (error != null)
				return "medium " + error;
			error = validate(recipe.target(), blocks, true);
			if (error != null)
				return "target " + error;
			error = validate(recipe.result(), blocks, false);
			return error == null ? null : "result " + error;
		}
		if (holder.value() instanceof ItemInjectRecipe recipe) {
			String error = validate(recipe.target(), blocks, true);
			if (error != null)
				return "target " + error;
			error = validate(recipe.result(), blocks, false);
			return error == null ? null : "result " + error;
		}
		return null;
	}

	private static String validate(BlockMatcher matcher, HolderLookup.RegistryLookup<Block> blocks, boolean allowTag) {
		return matcher.validationError(blocks, allowTag);
	}
}
