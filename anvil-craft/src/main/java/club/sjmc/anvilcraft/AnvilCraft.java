package club.sjmc.anvilcraft;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import club.sjmc.anvilcraft.compaction.CompactionRecipes;
import club.sjmc.anvilcraft.daub.DaubRecipes;
import club.sjmc.anvilcraft.iteminject.ItemInjectRecipes;
import club.sjmc.anvilcraft.recipe.AnvilRecipeValidator;
import club.sjmc.anvilcraft.blocksmash.BlockSmashRecipes;

import net.fabricmc.api.ModInitializer;

public final class AnvilCraft implements ModInitializer {
	public static final String MOD_ID = "anvilcraft";
	public static final Logger LOGGER = LoggerFactory.getLogger("AnvilCraft");

	@Override
	public void onInitialize() {
		CompactionRecipes.register();
		BlockSmashRecipes.register();
		DaubRecipes.register();
		ItemInjectRecipes.register();
		AnvilRecipeValidator.register();
		LOGGER.info("[AnvilCraft] 初始化完成");
	}
}
