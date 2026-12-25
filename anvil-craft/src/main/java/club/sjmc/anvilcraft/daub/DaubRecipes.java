package club.sjmc.anvilcraft.daub;

import club.sjmc.anvilcraft.AnvilCraft;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;

public final class DaubRecipes {
	private static RecipeType<DaubRecipe> type;
	private static RecipeSerializer<DaubRecipe> serializer;

	private DaubRecipes() {}

	public static RecipeType<DaubRecipe> type() { return type; }

	public static RecipeSerializer<DaubRecipe> serializer() { return serializer; }

	public static void register() {
		Identifier id = Identifier.fromNamespaceAndPath(AnvilCraft.MOD_ID, "daub");
		type = Registry.register(BuiltInRegistries.RECIPE_TYPE, id, new RecipeType<>() {});
		serializer = Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, id,
		                               new RecipeSerializer<>(DaubRecipe.CODEC, DaubRecipe.STREAM_CODEC));
	}
}
