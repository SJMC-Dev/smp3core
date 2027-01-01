package club.sjmc.smp3.anvil;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

public final class AnvilGameTest {
	@GameTest
	public void landing(GameTestHelper test) {
		var level = test.getLevel();
		var target = test.absolutePos(new BlockPos(1, 2, 1));
		land(test, target, Blocks.OAK_LEAVES, Blocks.DIRT);
		test.assertTrue(level.getBlockState(target.below()).is(Blocks.PODZOL) && level.getBlockState(target).isAir(),
		                "Compaction must consume the upper block");
		land(test, target, Blocks.MOSS_BLOCK, Blocks.COBBLESTONE);
		test.assertTrue(level.getBlockState(target.below()).is(Blocks.MOSSY_COBBLESTONE) &&
		                    level.getBlockState(target).is(Blocks.MOSS_BLOCK),
		                "Daubing must retain the medium");
		land(test, target, Blocks.COBBLESTONE, Blocks.BEDROCK);
		test.assertTrue(level.getBlockState(target).is(Blocks.GRAVEL), "A landing must smash only once");

		var drop = new ItemEntity(level, target.getX() + 0.5, target.getY() + 1, target.getZ() + 0.5,
		                          new ItemStack(Items.RAW_COPPER_BLOCK, 2));
		level.addFreshEntity(drop);
		land(test, target, Blocks.DEEPSLATE, Blocks.BEDROCK);
		test.assertTrue(drop.getItem().getCount() == 2 && level.getBlockState(target).is(Blocks.DEEPSLATE),
		                "Insufficient ingredients changed the world");
		drop.setItem(new ItemStack(Items.RAW_COPPER_BLOCK, 4));
		land(test, target, Blocks.DEEPSLATE, Blocks.BEDROCK);
		test.assertTrue(drop.getItem().getCount() == 1 && level.getBlockState(target).is(Blocks.DEEPSLATE_COPPER_ORE),
		                "Wrong injection cost or result");
		drop.discard();
		var invalid = JsonParser.parseString("""
            {"type":"smp3:anvil/block_smash","input":"minecraft:oak_planks","result":"#minecraft:diamond_block"}
            """);
		test.assertTrue(
		    Recipe.DIRECT_CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, level.registryAccess()), invalid).isError(),
		    "A result tag was treated as a block ID");
		test.succeed();
	}

	private static void land(GameTestHelper test, BlockPos pos, Block top, Block bottom) {
		var level = test.getLevel();
		level.setBlockAndUpdate(pos.below(), bottom.defaultBlockState());
		level.setBlockAndUpdate(pos, top.defaultBlockState());
		level.setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
		level.setBlockAndUpdate(pos.above(2), Blocks.ANVIL.defaultBlockState());
		var anvil = FallingBlockEntity.fall(level, pos.above(2), Blocks.ANVIL.defaultBlockState());
		for (int tick = 0; tick < 20 && !anvil.isRemoved(); tick++)
			anvil.tick();
	}
}
