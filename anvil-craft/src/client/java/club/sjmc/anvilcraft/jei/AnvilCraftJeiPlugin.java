package club.sjmc.anvilcraft.jei;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.recipe.types.IRecipeType;

import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;

@JeiPlugin
public final class AnvilCraftJeiPlugin implements IModPlugin {
	static final IRecipeType<AnvilJeiRecipe> BLOCK_SMASH = type("block_smash");
	static final IRecipeType<AnvilJeiRecipe> COMPACTION = type("compaction");
	static final IRecipeType<AnvilJeiRecipe> DAUB = type("daub");
	static final IRecipeType<AnvilJeiRecipe> ITEM_INJECT = type("item_inject");

	@Override
	public Identifier getPluginUid() {
		return Identifier.fromNamespaceAndPath("anvilcraft", "jei_plugin");
	}

	@Override
	public void registerCategories(IRecipeCategoryRegistration registration) {
		var helpers = registration.getJeiHelpers();
		registration.addRecipeCategories(
		    new AnvilProcessCategory(helpers, BLOCK_SMASH, "category.anvilcraft.block_smash",
			                         AnvilProcessCategory.Layout.BLOCK_SMASH),
		    new AnvilProcessCategory(helpers, COMPACTION, "category.anvilcraft.compaction",
			                         AnvilProcessCategory.Layout.COMPACTION),
		    new AnvilProcessCategory(helpers, DAUB, "category.anvilcraft.daub", AnvilProcessCategory.Layout.DAUB),
		    new AnvilProcessCategory(helpers, ITEM_INJECT, "category.anvilcraft.item_inject",
			                         AnvilProcessCategory.Layout.ITEM_INJECT));
	}

	@Override
	public void registerRecipes(IRecipeRegistration registration) {
		registration.addRecipes(BLOCK_SMASH, AnvilJeiRecipes.load("block_smash"));
		registration.addRecipes(COMPACTION, AnvilJeiRecipes.load("compaction"));
		registration.addRecipes(DAUB, AnvilJeiRecipes.load("daub"));
		registration.addRecipes(ITEM_INJECT, AnvilJeiRecipes.load("item_inject"));
	}

	@Override
	public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
		registration.addCraftingStation(BLOCK_SMASH, Blocks.ANVIL);
		registration.addCraftingStation(COMPACTION, Blocks.ANVIL);
		registration.addCraftingStation(DAUB, Blocks.ANVIL);
		registration.addCraftingStation(ITEM_INJECT, Blocks.ANVIL);
	}

	private static IRecipeType<AnvilJeiRecipe> type(String path) {
		return IRecipeType.create(Identifier.fromNamespaceAndPath("anvilcraft", path), AnvilJeiRecipe.class);
	}
}
