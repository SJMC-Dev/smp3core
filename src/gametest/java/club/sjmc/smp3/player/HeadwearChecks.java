package club.sjmc.smp3.player;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;

public final class HeadwearChecks {
	public static void run(GameTestHelper test, ServerPlayer player) {
		player.setGameMode(GameType.SURVIVAL);
		player.getInventory().clearContent();
		var menu = player.inventoryMenu;
		var head = menu.getSlot(5);
		var bones = new ItemStack(Items.BONE, 12);
		try {
			menu.getSlot(9).set(bones.copy());
			menu.clicked(9, 0, ContainerInput.QUICK_MOVE, player);
			test.assertTrue(!head.hasItem() && menu.getSlot(36).getItem().getCount() == 12,
			                "Shift-click equipped decorative headwear instead of moving it to the hotbar");
			menu.clicked(36, 0, ContainerInput.PICKUP, player);
			menu.clicked(5, 0, ContainerInput.PICKUP, player);
			test.assertTrue(head.getItem().getCount() == 1 && menu.getCarried().getCount() == 11 &&
			                    ItemStack.isSameItemSameComponents(head.getItem(), bones),
			                "Manual headwear placement lost items or changed their components");
			menu.clicked(9, 0, ContainerInput.PICKUP, player);
			menu.clicked(5, 0, ContainerInput.QUICK_MOVE, player);
			test.assertTrue(!head.hasItem() && menu.getSlot(9).getItem().getCount() == 12,
			                "Removing headwear did not restore the original stack");
			var restricted = bones.copy();
			restricted.set(DataComponents.EQUIPPABLE,
			               new ItemStack(Items.IRON_CHESTPLATE).get(DataComponents.EQUIPPABLE));
			test.assertTrue(!head.mayPlace(new ItemStack(Items.STONE)) && !menu.getSlot(6).mayPlace(bones) &&
			                    !head.mayPlace(restricted) && head.mayPlace(new ItemStack(Items.OAK_FENCE_GATE)),
			                "Headwear ignored the allowlist, nested tags or existing equipment restrictions");
			var helmet = new ItemStack(Items.IRON_HELMET);
			helmet.enchant(
			    player.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.BINDING_CURSE),
			    1);
			menu.getSlot(10).set(helmet);
			menu.clicked(10, 0, ContainerInput.QUICK_MOVE, player);
			test.assertTrue(head.getItem().is(Items.IRON_HELMET) && !head.mayPickup(player),
			                "Normal armor Shift-click or binding curse changed");
		} finally {
			menu.setCarried(ItemStack.EMPTY);
			player.getInventory().clearContent();
		}
	}
}
