package club.sjmc.smp3;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

final class GiftChecks {
	static void run(GameTestHelper test, ServerPlayer player) {
		var level = player.level();
		var state = Blocks.DIRT.defaultBlockState();
		var gift = Block.getDrops(state, level, player.blockPosition(), null, player, ItemStack.EMPTY).getFirst();
		var entity = new ItemEntity(level, 0, 0, 0, gift.copyWithCount(8));
		entity.setThrower(test.makeMockServerPlayer(GameType.SURVIVAL));
		var inventory = player.getInventory();
		inventory.clearContent();
		for (int i = 0; i < 36; i++)
			inventory.setItem(i, new ItemStack(Items.STONE, 64));
		player.getAbilities().instabuild = true;
		try {
			entity.playerTouch(player);
			test.assertTrue(entity.getItem().getCount() == 8 && !entity.isRemoved(), "Creative overflow lost the gift");
			inventory.setItem(0, gift.copyWithCount(61));
			entity.playerTouch(player);
			test.assertTrue(entity.getItem().getCount() == 5 && inventory.getItem(0).getCount() == 64,
			                "Partial pickup lost gift items");
		} finally {
			player.getAbilities().instabuild = false;
			inventory.clearContent();
		}
		entity.playerTouch(player);
		test.assertTrue(entity.isRemoved() && inventory.getItem(0).getCount() == 5, "Remainder was not collectible");
		inventory.clearContent();
	}
}
