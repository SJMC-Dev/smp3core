package club.sjmc.anvilcraft.blocksmash;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import club.sjmc.anvilcraft.compaction.BlockMatcher;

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

public record BlockSmashRecipe(BlockMatcher input, BlockMatcher result) implements Recipe<BlockSmashInput> {
	public static final MapCodec<BlockSmashRecipe> CODEC = RecordCodecBuilder.mapCodec(
	    instance
	    -> instance
	           .group(BlockMatcher.CODEC.fieldOf("input").forGetter(BlockSmashRecipe::input),
			          BlockMatcher.CODEC.fieldOf("result").forGetter(BlockSmashRecipe::result))
	           .apply(instance, BlockSmashRecipe::new));

	public static final StreamCodec<RegistryFriendlyByteBuf, BlockSmashRecipe> STREAM_CODEC =
	    StreamCodec.composite(BlockMatcher.STREAM_CODEC, BlockSmashRecipe::input, BlockMatcher.STREAM_CODEC,
		                      BlockSmashRecipe::result, BlockSmashRecipe::new);

	@Override
	public boolean matches(BlockSmashInput input, Level level) {
		return this.input.matches(input.block());
	}

	@Override
	public ItemStack assemble(BlockSmashInput input) {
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
		return "block_smash";
	}

	@Override
	public RecipeSerializer<? extends Recipe<BlockSmashInput>> getSerializer() {
		return BlockSmashRecipes.serializer();
	}

	@Override
	public RecipeType<? extends Recipe<BlockSmashInput>> getType() {
		return BlockSmashRecipes.type();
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
