package club.sjmc.anvilcraft.compaction;

import club.sjmc.anvilcraft.AnvilCraft;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;

public final class CompactionRecipes {
	private static RecipeType<CompactionRecipe> type;
	private static RecipeSerializer<CompactionRecipe> serializer;

	private CompactionRecipes() {}

	public static RecipeType<CompactionRecipe> type() { return type; }

	public static RecipeSerializer<CompactionRecipe> serializer() { return serializer; }

	public static void register() {
		Identifier id = Identifier.fromNamespaceAndPath(AnvilCraft.MOD_ID, "compaction");
		type = Registry.register(BuiltInRegistries.RECIPE_TYPE, id, new RecipeType<>() {});
		serializer = Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, id,
		                               new RecipeSerializer<>(CompactionRecipe.CODEC, CompactionRecipe.STREAM_CODEC));
	}
}
