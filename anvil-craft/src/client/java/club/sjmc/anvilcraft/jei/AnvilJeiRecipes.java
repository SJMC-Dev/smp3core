package club.sjmc.anvilcraft.jei;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import club.sjmc.anvilcraft.blocksmash.BlockSmashRecipe;
import club.sjmc.anvilcraft.compaction.CompactionRecipe;
import club.sjmc.anvilcraft.daub.DaubRecipe;
import club.sjmc.anvilcraft.iteminject.ItemInjectRecipe;
import club.sjmc.anvilcraft.recipe.BlockMatcher;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.block.Block;

final class AnvilJeiRecipes {
	private static final String NAMESPACE = "anvilcraft";

	private AnvilJeiRecipes() {}

	static List<AnvilJeiRecipe> load(String folder) {
		// 客户端资源管理器只暴露 assets，不包含模组内置的服务端 data。
		String path = "data/" + NAMESPACE + "/recipe/" + folder;
		var mod = FabricLoader.getInstance().getModContainer(NAMESPACE).orElseThrow();
		Path directory = mod.findPath(path).orElseThrow(() -> new IllegalStateException("Missing recipe path " + path));
		List<AnvilJeiRecipe> recipes = new ArrayList<>();
		try (var files = Files.walk(directory)) {
			var jsonFiles = files.filter(Files::isRegularFile).filter(p -> p.toString().endsWith(".json"));
			for (Path file : jsonFiles.sorted().toList()) {
				try (var reader = Files.newBufferedReader(file)) {
					recipes.add(decode(folder, JsonParser.parseReader(reader)));
				} catch (IOException | RuntimeException exception) {
					throw new IllegalStateException("Failed to load AnvilCraft JEI recipe " + file, exception);
				}
			}
		} catch (IOException exception) {
			throw new IllegalStateException("Failed to enumerate AnvilCraft JEI recipes in " + directory, exception);
		}
		return recipes;
	}

	private static AnvilJeiRecipe decode(String folder, JsonElement json) {
		Recipe<?> recipe = decodeRecipe(json);
		return switch (recipe) {
			case BlockSmashRecipe r -> blockRecipe(r);
			case CompactionRecipe r -> blockRecipe(r);
			case DaubRecipe r -> daubRecipe(r);
			case ItemInjectRecipe r -> itemInjectRecipe(r);
			default ->
				throw new IllegalArgumentException("Unknown anvil recipe type " + recipe.getType() + " in folder " +
				                                   folder);
		};
	}

	private static Recipe<?> decodeRecipe(JsonElement json) {
		RegistryAccess registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
		return Recipe.DIRECT_CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, registries), json)
		    .getOrThrow(IllegalArgumentException::new);
	}

	private static AnvilJeiRecipe blockRecipe(BlockSmashRecipe recipe) {
		return new AnvilJeiRecipe(blockStacks(recipe.input()), List.of(), blockStacks(recipe.result()), List.of());
	}

	private static AnvilJeiRecipe blockRecipe(CompactionRecipe recipe) {
		return new AnvilJeiRecipe(blockStacks(recipe.inputA()), blockStacks(recipe.inputB()),
		                          blockStacks(recipe.result()), List.of());
	}

	private static AnvilJeiRecipe daubRecipe(DaubRecipe recipe) {
		return new AnvilJeiRecipe(blockStacks(recipe.medium()), blockStacks(recipe.target()),
		                          blockStacks(recipe.result()), List.of());
	}

	@SuppressWarnings("deprecation")
	private static AnvilJeiRecipe itemInjectRecipe(ItemInjectRecipe recipe) {
		List<ItemStack> inputs =
		    recipe.ingredient().items().map(holder -> new ItemStack(holder.value(), recipe.count())).toList();
		return new AnvilJeiRecipe(List.of(), blockStacks(recipe.target()), blockStacks(recipe.result()), inputs);
	}

	private static List<ItemStack> blockStacks(BlockMatcher matcher) {
		var blocks = new ArrayList<Block>();
		if (matcher.tag()) {
			TagKey<Block> key = TagKey.create(Registries.BLOCK, matcher.id());
			BuiltInRegistries.BLOCK.getTagOrEmpty(key).forEach(holder -> blocks.add(holder.value()));
		} else {
			BuiltInRegistries.BLOCK.getOptional(matcher.id()).ifPresent(blocks::add);
		}
		return blocks.stream().map(Block::asItem).filter(item -> item != Items.AIR).map(ItemStack::new).toList();
	}
}
