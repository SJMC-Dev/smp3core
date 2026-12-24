package club.sjmc.anvilcraft.daub;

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

public record DaubRecipe(BlockMatcher medium, BlockMatcher target, BlockMatcher result) implements Recipe<DaubInput> {
	public static final MapCodec<DaubRecipe> CODEC =
	    RecordCodecBuilder.mapCodec(instance
		                            -> instance
		                                   .group(BlockMatcher.CODEC.fieldOf("medium").forGetter(DaubRecipe::medium),
		                                          BlockMatcher.CODEC.fieldOf("target").forGetter(DaubRecipe::target),
		                                          BlockMatcher.CODEC.fieldOf("result").forGetter(DaubRecipe::result))
		                                   .apply(instance, DaubRecipe::new));

	public static final StreamCodec<RegistryFriendlyByteBuf, DaubRecipe> STREAM_CODEC =
	    StreamCodec.composite(BlockMatcher.STREAM_CODEC, DaubRecipe::medium, BlockMatcher.STREAM_CODEC,
		                      DaubRecipe::target, BlockMatcher.STREAM_CODEC, DaubRecipe::result, DaubRecipe::new);

	@Override
	public boolean matches(DaubInput input, Level level) {
		return medium.matches(input.medium()) && target.matches(input.target());
	}

	@Override
	public ItemStack assemble(DaubInput input) {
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
		return "daub";
	}

	@Override
	public RecipeSerializer<? extends Recipe<DaubInput>> getSerializer() {
		return DaubRecipes.serializer();
	}

	@Override
	public RecipeType<? extends Recipe<DaubInput>> getType() {
		return DaubRecipes.type();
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
