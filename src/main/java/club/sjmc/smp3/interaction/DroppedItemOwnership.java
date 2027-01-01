package club.sjmc.smp3.interaction;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import club.sjmc.smp3.daily.BarterAttribution;
import club.sjmc.smp3.gacha.GachaModule;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;

import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class DroppedItemOwnership {
	record Sender(Identifier rule, UUID uuid, String name) {}
	private static final AttachmentType<Sender> SENDER = AttachmentRegistry.createPersistent(
	    Identifier.fromNamespaceAndPath("smp3", "gift_sender"),
	    RecordCodecBuilder.create(i
		                          -> i.group(Identifier.CODEC.fieldOf("rule").forGetter(Sender::rule),
		                                     UUIDUtil.CODEC.fieldOf("uuid").forGetter(Sender::uuid),
		                                     Codec.STRING.fieldOf("name").forGetter(Sender::name))
		                                 .apply(i, Sender::new)));

	private DroppedItemOwnership() {}
	static void register() {}

	public static void dropped(ItemEntity entity, ServerPlayer player) {
		var stack = entity.getItem();
		if (GachaModule.draws(stack) != 0)
			entity.setAttached(GachaModule.TICKET_OWNER, player.getUUID());
		if (stack.is(Items.GOLD_INGOT))
			entity.setAttached(BarterAttribution.OWNER, player.getUUID());
		var rule = InteractionRules.gift(player.level(), stack);
		if (rule != null)
			entity.setAttached(SENDER, new Sender(rule.id(), player.getUUID(), player.getGameProfile().name()));
	}

	public static boolean canMerge(ItemEntity first, ItemEntity second) {
		var stack = first.getItem();
		if (GachaModule.draws(stack) != 0)
			return false;
		if (stack.is(Items.GOLD_INGOT) &&
		    !Objects.equals(first.getAttached(BarterAttribution.OWNER), second.getAttached(BarterAttribution.OWNER)))
			return false;
		if (!stack.has(DataComponents.CUSTOM_DATA))
			return true;
		Sender a = first.getAttached(SENDER), b = second.getAttached(SENDER);
		return a == b || a != null && b != null && a.uuid.equals(b.uuid) && a.rule.equals(b.rule);
	}

	public static boolean pickup(ItemEntity entity, ServerPlayer player, ItemStack stack, Predicate<ItemStack> insert) {
		var from = entity.getAttached(SENDER);
		if (from == null || from.uuid.equals(player.getUUID()))
			return insert.test(stack);
		var rule = InteractionRules.gift(player.level(), stack);
		if (rule == null || !from.rule.equals(rule.id()))
			return insert.test(stack);

		// Creative can discard overflow, and a partial insertion can return false.
		var inventory = player.getInventory();
		ItemStack input = stack.copy();
		int before = count(inventory, stack);
		insert.test(input);
		int received = count(inventory, stack) - before;
		if (received <= 0)
			return false;
		stack.shrink(received);
		if (!stack.isEmpty())
			entity.setItem(stack.copy());
		rule.received(from, player, received);
		return stack.isEmpty();
	}

	private static int count(Inventory inventory, ItemStack stack) {
		int total = 0;
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			var slot = inventory.getItem(i);
			if (ItemStack.isSameItemSameComponents(stack, slot))
				total += slot.getCount();
		}
		return total;
	}
}
