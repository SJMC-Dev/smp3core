package club.sjmc.smp3.anvil;

import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.fabricmc.fabric.api.recipe.v1.sync.RecipeSynchronization;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.codec.RegistryCodecs;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeBookCategories;
import net.minecraft.world.item.crafting.RecipeBookCategory;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public record AnvilRecipe(Kind kind, HolderSet<Block> target, HolderSet<Block> upper, Optional<Ingredient> ingredient,
                          int count, Block result) implements Recipe<AnvilRecipe.Input> {
	private static final Codec<HolderSet<Block>> BLOCKS = RegistryCodecs.holderSet(Registries.BLOCK);
	private static final Codec<Block> RESULT = BuiltInRegistries.BLOCK.byNameCodec().validate(
	    block
	    -> block.defaultBlockState().isAir() ? DataResult.error(() -> "Anvil result cannot be air")
		                                     : DataResult.success(block));

	public enum Kind implements RecipeType<AnvilRecipe> {
		COMPACTION("compaction", "input_b", "input_a"),
		DAUB("daub", "target", "medium"),
		ITEM_INJECT("item_inject", "target", null),
		BLOCK_SMASH("block_smash", "input", null);

		public final Identifier id;
		private final String targetKey;
		private final String upperKey;
		private RecipeSerializer<AnvilRecipe> serializer;

		Kind(String name, String targetKey, String upperKey) {
			id = Identifier.fromNamespaceAndPath("smp3", "anvil/" + name);
			this.targetKey = targetKey;
			this.upperKey = upperKey;
		}

		public boolean stacked() { return upperKey != null; }

		void register() {
			var codec = codec(this);
			Registry.register(BuiltInRegistries.RECIPE_TYPE, id, this);
			serializer =
			    Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, id,
				                  new RecipeSerializer<>(codec, ByteBufCodecs.fromCodecWithRegistries(codec.codec())));
			RecipeSynchronization.synchronizeRecipeSerializer(serializer);
		}
	}

	private static MapCodec<AnvilRecipe> codec(Kind kind) {
		MapCodec<HolderSet<Block>> upper =
		    kind.stacked() ? BLOCKS.fieldOf(kind.upperKey) : MapCodec.unit(HolderSet.empty());
		MapCodec<Optional<Ingredient>> item =
		    kind == Kind.ITEM_INJECT ? Ingredient.CODEC.fieldOf("ingredient").xmap(Optional::of, Optional::orElseThrow)
			                         : MapCodec.unit(Optional.empty());
		var count = kind == Kind.ITEM_INJECT ? ExtraCodecs.POSITIVE_INT.optionalFieldOf("count", 1) : MapCodec.unit(1);
		return RecordCodecBuilder.mapCodec(
		    i
		    -> i.group(BLOCKS.fieldOf(kind.targetKey).forGetter(AnvilRecipe::target),
			           upper.forGetter(AnvilRecipe::upper), item.forGetter(AnvilRecipe::ingredient),
			           count.forGetter(AnvilRecipe::count), RESULT.fieldOf("result").forGetter(AnvilRecipe::result))
		           .apply(i,
				          (target, above, input, amount,
				           result) -> new AnvilRecipe(kind, target, above, input, amount, result)));
	}

	public record Input(BlockState target, BlockState upper, ItemStack item) implements RecipeInput {
		@Override
		public int size() {
			return 1;
		}
		@Override
		public ItemStack getItem(int index) {
			return item;
		}
		@Override
		public boolean isEmpty() {
			return target.isAir();
		}
	}

	@Override
	public boolean matches(Input input, Level level) {
		return input.target.is(target) && !input.target.is(result) && (!kind.stacked() || input.upper.is(upper)) &&
		    (ingredient.isEmpty() || input.item.getCount() >= count && ingredient.get().test(input.item));
	}

	@Override
	public ItemStack assemble(Input input) {
		return new ItemStack(result);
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
		return kind.id.getPath();
	}
	@Override
	public RecipeSerializer<AnvilRecipe> getSerializer() {
		return kind.serializer;
	}
	@Override
	public RecipeType<AnvilRecipe> getType() {
		return kind;
	}
	@Override
	public PlacementInfo placementInfo() {
		return PlacementInfo.NOT_PLACEABLE;
	}
	@Override
	public RecipeBookCategory recipeBookCategory() {
		return RecipeBookCategories.CRAFTING_MISC;
	}
}
