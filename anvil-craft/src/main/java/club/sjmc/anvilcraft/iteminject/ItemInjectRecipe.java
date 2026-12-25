package club.sjmc.anvilcraft.iteminject;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import club.sjmc.anvilcraft.recipe.BlockMatcher;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeBookCategories;
import net.minecraft.world.item.crafting.RecipeBookCategory;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public record ItemInjectRecipe(Ingredient ingredient, int count, BlockMatcher target, BlockMatcher result)
    implements Recipe<ItemInjectInput> {
	public static final MapCodec<ItemInjectRecipe> CODEC = RecordCodecBuilder.mapCodec(
	    instance
	    -> instance
	           .group(Ingredient.CODEC.fieldOf("ingredient").forGetter(ItemInjectRecipe::ingredient),
			          com.mojang.serialization.Codec.INT.optionalFieldOf("count", 1).forGetter(ItemInjectRecipe::count),
			          BlockMatcher.CODEC.fieldOf("target").forGetter(ItemInjectRecipe::target),
			          BlockMatcher.CODEC.fieldOf("result").forGetter(ItemInjectRecipe::result))
	           .apply(instance, ItemInjectRecipe::new));

	public static final StreamCodec<RegistryFriendlyByteBuf, ItemInjectRecipe> STREAM_CODEC =
	    StreamCodec.composite(Ingredient.CONTENTS_STREAM_CODEC, ItemInjectRecipe::ingredient, ByteBufCodecs.VAR_INT,
		                      ItemInjectRecipe::count, BlockMatcher.STREAM_CODEC, ItemInjectRecipe::target,
		                      BlockMatcher.STREAM_CODEC, ItemInjectRecipe::result, ItemInjectRecipe::new);

	public ItemInjectRecipe {
		if (count < 1)
			throw new IllegalArgumentException("Item injection count must be at least 1");
	}

	@Override
	public boolean matches(ItemInjectInput input, Level level) {
		return input.item().getCount() >= count && ingredient.test(input.item()) && target.matches(input.block());
	}

	@Override
	public ItemStack assemble(ItemInjectInput input) {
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
		return "item_inject";
	}

	@Override
	public RecipeSerializer<? extends Recipe<ItemInjectInput>> getSerializer() {
		return ItemInjectRecipes.serializer();
	}

	@Override
	public RecipeType<? extends Recipe<ItemInjectInput>> getType() {
		return ItemInjectRecipes.type();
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
