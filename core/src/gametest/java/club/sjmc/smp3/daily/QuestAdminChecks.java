package club.sjmc.smp3.daily;

import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;

import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import club.sjmc.smp3.item.ItemDelivery;

import net.minecraft.commands.CommandSource;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

final class QuestAdminChecks {
	static void run(GameTestHelper test, ServerPlayer player) throws Exception {
		var service = DailyQuestModule.current();
		service.reset(player, 0);
		var day = service.state(player);
		var definition = new QuestDefinition(
		    "admin", "Admin", null, "test", "A", new JsonPrimitive("minecraft:diamond"),
		    List.of(new QuestDefinition.Goal(
		                "Inventory", "inventory_changed", null,
		                JsonParser.parseString("{\"item\":[\"minecraft:diamond\",\"minecraft:emerald\"]}")
		                    .getAsJsonObject(),
		                new JsonPrimitive(2), List.of(), "distinct", "any"),
			        new QuestDefinition.Goal(
		                "Craft", "item_crafted", null,
		                JsonParser.parseString("{\"item\":\"minecraft:diamond_block\"}").getAsJsonObject(),
		                new JsonPrimitive(3), List.of(), "amount", "any")),
		    "all", List.of(), List.of(), null, 1);
		var reward = new QuestReward(
		    0, 0, List.of(JsonParser.parseString("{\"id\":\"minecraft:diamond\",\"count\":2}").getAsJsonObject()));
		var task = new QuestDay.Assignment(definition, day.tier(), reward, Set.of(), new Random(1), player);
		day.assignments.set(0, task);
		for (int i = 0; i < player.getInventory().getContainerSize(); i++)
			player.getInventory().setItem(i, new ItemStack(Items.STONE, 64));
		long completed = QuestRewards.progress(player).completed();
		int rerolls = day.remaining(service.config), tier = day.tier();
		var server = player.level().getServer();
		var commands = server.getCommands().getDispatcher();
		String command = "smp3 dailyquest " + player.getGameProfile().name();
		test.assertTrue(commands.execute(command + " complete 1", server.createCommandSourceStack()) == 1 &&
		                    commands.execute(command + " complete 1", server.createCommandSourceStack()) == 0,
		                "Forced completion was rejected or repeated");
		test.assertTrue(task.complete() && task.claimed() && task.goalProgress(0) == 2 && task.goalProgress(1) == 3 &&
		                    QuestRewards.progress(player).completed() == completed + 1 &&
		                    day.remaining(service.config) == rerolls && day.tier() == tier,
		                "Forced completion changed unrelated state or missed objectives");
		test.assertTrue(ItemDelivery.pending(player)
		                        .stream()
		                        .filter(s -> s.is(Items.DIAMOND))
		                        .mapToInt(ItemStack::getCount)
		                        .sum() == 2,
		                "Full inventory lost or duplicated the forced reward");
		var output = new StringBuilder();
		var source = server.createCommandSourceStack().withSource(new CommandSource() {
			public void sendSystemMessage(Component message) { output.append(message.getString()); }
			public boolean acceptsSuccess() { return true; }
			public boolean acceptsFailure() { return true; }
			public boolean shouldInformAdmins() { return false; }
		});
		String before = DailyQuestData.JSON.toJson(day);
		double hours = player.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)) / 72000.0;
		double score = service.config.progression().score(completed + 1, hours);
		test.assertTrue(commands.execute(command + " info", source) == 1 &&
		                    output.toString().contains(String.format(Locale.ROOT, "Tier 分数：%.2f", score)) &&
		                    output.toString().contains("今日固定档位：" + tier) &&
		                    output.toString().contains("累计完成任务：" + (completed + 1)) &&
		                    before.equals(DailyQuestData.JSON.toJson(day)),
		                "Info changed tasks or displayed stale progression");
		player.getInventory().clearContent();
		ItemDelivery.deliver(player);
		test.assertTrue(ItemDelivery.pending(player).isEmpty() && player.getInventory().countItem(Items.DIAMOND) == 2,
		                "Pending forced reward did not deliver after inventory space became available");
	}
}
