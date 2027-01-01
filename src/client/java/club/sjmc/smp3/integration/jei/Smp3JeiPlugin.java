package club.sjmc.smp3.integration.jei;

import java.util.Arrays;
import java.util.List;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;

import club.sjmc.smp3.anvil.AnvilRecipe.Kind;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.Blocks;

@JeiPlugin
public final class Smp3JeiPlugin implements IModPlugin {
	private List<AnvilProcessCategory> categories;

	@Override
	public Identifier getPluginUid() {
		return Identifier.fromNamespaceAndPath("smp3", "jei");
	}

	@Override
	public void registerCategories(IRecipeCategoryRegistration registration) {
		categories = Arrays.stream(Kind.values())
		                 .map(kind -> new AnvilProcessCategory(registration.getJeiHelpers(), kind))
		                 .toList();
		categories.forEach(category -> registration.addRecipeCategories(category));
	}

	@Override
	public void registerRecipes(IRecipeRegistration registration) {
		var recipes = Minecraft.getInstance().getConnection().recipes().getSynchronizedRecipes();
		for (var category : categories)
			registration.addRecipes(category.getRecipeType(),
			                        recipes.getAllOfType(category.kind).stream().map(RecipeHolder::value).toList());
	}

	@Override
	public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
		for (var category : categories)
			registration.addCraftingStation(category.getRecipeType(), Blocks.ANVIL);
	}
}
