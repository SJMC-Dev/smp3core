package club.sjmc.anvilcraft.iteminject;

import club.sjmc.anvilcraft.AnvilCraft;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;

public final class ItemInjectRecipes {
	private static RecipeType<ItemInjectRecipe> type;
	private static RecipeSerializer<ItemInjectRecipe> serializer;

	private ItemInjectRecipes() {}

	public static RecipeType<ItemInjectRecipe> type() { return type; }

	public static RecipeSerializer<ItemInjectRecipe> serializer() { return serializer; }

	public static void register() {
		Identifier id = Identifier.fromNamespaceAndPath(AnvilCraft.MOD_ID, "item_inject");
		type = Registry.register(BuiltInRegistries.RECIPE_TYPE, id, new RecipeType<>() {});
		serializer = Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, id,
		                               new RecipeSerializer<>(ItemInjectRecipe.CODEC, ItemInjectRecipe.STREAM_CODEC));
	}
}
