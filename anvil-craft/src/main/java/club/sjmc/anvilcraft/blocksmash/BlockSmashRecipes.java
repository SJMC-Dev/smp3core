package club.sjmc.anvilcraft.blocksmash;

import club.sjmc.anvilcraft.AnvilCraft;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;

public final class BlockSmashRecipes {
	private static RecipeType<BlockSmashRecipe> type;
	private static RecipeSerializer<BlockSmashRecipe> serializer;

	private BlockSmashRecipes() {}

	public static RecipeType<BlockSmashRecipe> type() { return type; }

	public static RecipeSerializer<BlockSmashRecipe> serializer() { return serializer; }

	public static void register() {
		Identifier id = Identifier.fromNamespaceAndPath(AnvilCraft.MOD_ID, "block_smash");
		type = Registry.register(BuiltInRegistries.RECIPE_TYPE, id, new RecipeType<>() {});
		serializer = Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, id,
		                               new RecipeSerializer<>(BlockSmashRecipe.CODEC, BlockSmashRecipe.STREAM_CODEC));
	}
}
