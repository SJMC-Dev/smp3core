package club.sjmc.anvilcraft.compaction;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import club.sjmc.anvilcraft.recipe.BlockMatcher;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeBookCategories;
import net.minecraft.world.item.crafting.RecipeBookCategory;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public record CompactionRecipe(BlockMatcher inputA, BlockMatcher inputB, BlockMatcher result)
    implements Recipe<CompactionInput> {
	public static final MapCodec<CompactionRecipe> CODEC = RecordCodecBuilder.mapCodec(
	    instance
	    -> instance
	           .group(BlockMatcher.CODEC.fieldOf("input_a").forGetter(CompactionRecipe::inputA),
			          BlockMatcher.CODEC.fieldOf("input_b").forGetter(CompactionRecipe::inputB),
			          BlockMatcher.CODEC.fieldOf("result").forGetter(CompactionRecipe::result))
	           .apply(instance, CompactionRecipe::new));

	public static final StreamCodec<RegistryFriendlyByteBuf, CompactionRecipe> STREAM_CODEC = StreamCodec.composite(
	    BlockMatcher.STREAM_CODEC, CompactionRecipe::inputA, BlockMatcher.STREAM_CODEC, CompactionRecipe::inputB,
	    BlockMatcher.STREAM_CODEC, CompactionRecipe::result, CompactionRecipe::new);

	@Override
	public boolean matches(CompactionInput input, Level level) {
		return inputA.matches(input.inputA()) && inputB.matches(input.inputB());
	}

	@Override
	public ItemStack assemble(CompactionInput input) {
		BlockState state = resultState();
		return state == null ? ItemStack.EMPTY : state.getBlock().asItem().getDefaultInstance();
	}

	@Override
	public boolean isSpecial() {
		return true;
	}

	@Override
	public boolean showNotification() {
		return false;
	}

	@Override
	public String group() {
		return "compaction";
	}

	@Override
	public RecipeSerializer<? extends Recipe<CompactionInput>> getSerializer() {
		return CompactionRecipes.serializer();
	}

	@Override
	public RecipeType<? extends Recipe<CompactionInput>> getType() {
		return CompactionRecipes.type();
	}

	@Override
	public PlacementInfo placementInfo() {
		return PlacementInfo.NOT_PLACEABLE;
	}

	@Override
	public RecipeBookCategory recipeBookCategory() {
		return RecipeBookCategories.CRAFTING_MISC;
	}

	public BlockState resultState() { return result.state(); }
}
